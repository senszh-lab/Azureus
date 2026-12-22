package com.example.discord

import com.example.domain.model.DiscordActivityPayload
import com.example.domain.model.DiscordConfig
import com.example.domain.model.DiscordConnectionStatus
import com.example.domain.model.DiscordErrorCode
import com.example.domain.model.DiscordPresenceMapper
import com.example.domain.model.DiscordRuntimeState
import com.example.domain.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Lifecycle-aware orchestrator hosted inside [com.example.playback.AzureusPlaybackService].
 * Synchronizes MediaSession playback state with Discord Social SDK 1.10+ Rich Presence
 * without blocking playback or wasting battery in the background.
 */
class DiscordPresenceManager(
    private val transport: DiscordRpcTransport,
    private val scope: CoroutineScope,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val callbackIntervalMs: Long = DEFAULT_CALLBACK_INTERVAL_MS,
) {
    private val _runtimeState = MutableStateFlow(DiscordRuntimeState())
    val runtimeState: StateFlow<DiscordRuntimeState> = _runtimeState.asStateFlow()

    @Volatile
    private var config: DiscordConfig = DiscordConfig()

    @Volatile
    private var initializedAppId: Long? = null

    @Volatile
    private var lastSentActivity: DiscordActivityPayload? = null

    @Volatile
    private var lastTrack: Track? = null

    @Volatile
    private var lastIsPlaying: Boolean = false

    @Volatile
    private var lastPositionMs: Long = 0L

    @Volatile
    private var lastDurationMs: Long = 0L

    @Volatile
    private var lastQueueIndex: Int = 0

    @Volatile
    private var lastQueueSize: Int = 0

    private var callbackPumpJob: Job? = null
    private val stateLock = Any()

    fun applyConfig(newConfig: DiscordConfig) = synchronized(stateLock) {
        val previous = config
        config = newConfig

        if (!newConfig.enabled) {
            stopCallbackPump()
            val env = safeInspectEnvironment()
            if (initializedAppId != null) {
                safeClearOnTransport()
                safeShutdown()
            }
            lastSentActivity = null
            _runtimeState.value = DiscordRuntimeState(
                status = DiscordConnectionStatus.DISABLED,
                statusDetail = "Rich Presence is disabled.",
                discordInstalled = env.discordInstalled,
                discordVersionName = env.discordVersionName,
                nativeSdkLoaded = env.nativeSdkLoaded,
                nativeSdkLoadMessage = env.nativeSdkMessage,
                lastClearedEpochMs = clockMs(),
                activeActivity = previewForCurrentTrack(newConfig),
            )
            return
        }

        // Config changed app ID -> tear down previous client cleanly
        val appIdChanged = previous.trimmedApplicationId != newConfig.trimmedApplicationId
        if (appIdChanged && initializedAppId != null) {
            stopCallbackPump()
            safeClearOnTransport()
            safeShutdown()
            lastSentActivity = null
        }

        // Push updated preview immediately; attempt real RPC sync on background scope
        val preview = previewForCurrentTrack(newConfig)
        _runtimeState.value = _runtimeState.value.copy(activeActivity = preview)

        if (validateAndEnsureReady(newConfig)) {
            syncCurrentPlayback(force = true)
        }
    }

    fun onPlaybackChanged(
        track: Track?,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
        queueIndex: Int,
        queueSize: Int,
        force: Boolean = false,
    ) = synchronized(stateLock) {
        lastTrack = track
        lastIsPlaying = isPlaying
        lastPositionMs = positionMs.coerceAtLeast(0L)
        lastDurationMs = durationMs.coerceAtLeast(0L)
        lastQueueIndex = queueIndex.coerceAtLeast(0)
        lastQueueSize = queueSize.coerceAtLeast(0)

        if (track == null) {
            onPlaybackStopped()
            return
        }

        val preview = DiscordPresenceMapper.buildActivity(
            track = track,
            isPlaying = isPlaying,
            positionMs = lastPositionMs,
            durationMs = lastDurationMs,
            queueIndex = lastQueueIndex,
            queueSize = lastQueueSize,
            config = config,
            nowEpochMs = clockMs(),
        )
        _runtimeState.value = _runtimeState.value.copy(activeActivity = preview)

        if (!config.enabled) return
        if (isPlaying) startCallbackPumpIfConnected() else stopCallbackPump()
        syncCurrentPlayback(force = force)
    }

    fun onSeek(
        track: Track?,
        isPlaying: Boolean,
        newPositionMs: Long,
        durationMs: Long,
        queueIndex: Int,
        queueSize: Int,
    ) {
        onPlaybackChanged(
            track = track,
            isPlaying = isPlaying,
            positionMs = newPositionMs,
            durationMs = durationMs,
            queueIndex = queueIndex,
            queueSize = queueSize,
            force = true,
        )
    }

    fun onQueueChanged(
        track: Track?,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
        queueIndex: Int,
        queueSize: Int,
    ) {
        onPlaybackChanged(
            track = track,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            queueIndex = queueIndex,
            queueSize = queueSize,
            force = false,
        )
    }

    fun onPlaybackStopped() = synchronized(stateLock) {
        lastTrack = null
        lastIsPlaying = false
        lastPositionMs = 0L
        lastDurationMs = 0L
        stopCallbackPump()
        if (lastSentActivity != null || _runtimeState.value.activeActivity != null) {
            clearPresence(clearPreview = true)
        }
    }

    fun testConnection() = synchronized(stateLock) {
        val env = safeInspectEnvironment()
        val cfg = config

        if (cfg.isPlaceholderAppId) {
            _runtimeState.value = DiscordRuntimeState(
                status = DiscordConnectionStatus.UNCONFIGURED_APP_ID,
                statusDetail = "Enter your Discord Application ID from the Developer Portal.",
                discordInstalled = env.discordInstalled,
                discordVersionName = env.discordVersionName,
                nativeSdkLoaded = env.nativeSdkLoaded,
                nativeSdkLoadMessage = env.nativeSdkMessage,
                lastError = DiscordErrorCode.INVALID_APPLICATION_ID.userMessage,
                activeActivity = previewForCurrentTrack(cfg),
            )
            return
        }

        val appId = cfg.parsedApplicationIdLong
        if (appId == null) {
            _runtimeState.value = DiscordRuntimeState(
                status = DiscordConnectionStatus.INVALID_APP_ID,
                statusDetail = DiscordErrorCode.INVALID_APPLICATION_ID.userMessage,
                discordInstalled = env.discordInstalled,
                discordVersionName = env.discordVersionName,
                nativeSdkLoaded = env.nativeSdkLoaded,
                nativeSdkLoadMessage = env.nativeSdkMessage,
                lastError = DiscordErrorCode.INVALID_APPLICATION_ID.userMessage,
                activeActivity = previewForCurrentTrack(cfg),
            )
            return
        }

        if (!env.discordInstalled) {
            _runtimeState.value = DiscordRuntimeState(
                status = DiscordConnectionStatus.DISCORD_NOT_INSTALLED,
                statusDetail = DiscordErrorCode.DISCORD_NOT_INSTALLED.userMessage,
                discordInstalled = false,
                discordVersionName = null,
                nativeSdkLoaded = env.nativeSdkLoaded,
                nativeSdkLoadMessage = env.nativeSdkMessage,
                lastError = DiscordErrorCode.DISCORD_NOT_INSTALLED.userMessage,
                activeActivity = previewForCurrentTrack(cfg),
            )
            return
        }

        if (!env.nativeSdkLoaded) {
            _runtimeState.value = DiscordRuntimeState(
                status = DiscordConnectionStatus.NATIVE_SDK_MISSING,
                statusDetail = "Discord app detected, but native Discord Social SDK 1.10+ binaries are not bundled yet.",
                discordInstalled = true,
                discordVersionName = env.discordVersionName,
                nativeSdkLoaded = false,
                nativeSdkLoadMessage = env.nativeSdkMessage,
                lastError = DiscordErrorCode.NATIVE_LIBRARY_MISSING.userMessage,
                activeActivity = previewForCurrentTrack(cfg),
            )
            return
        }

        _runtimeState.value = _runtimeState.value.copy(
            status = DiscordConnectionStatus.INITIALIZING,
            statusDetail = "Checking Discord Android RPC…",
            discordInstalled = true,
            discordVersionName = env.discordVersionName,
            nativeSdkLoaded = true,
            lastError = null,
        )

        val result = safeInitialize(appId)
        handleErrorOrConnected(result, env, cfg)
        if (result == DiscordErrorCode.OK && cfg.enabled && lastTrack != null) {
            syncCurrentPlayback(force = true)
        }
    }

    fun clearPresence(clearPreview: Boolean = false) = synchronized(stateLock) {
        lastSentActivity = null
        val clearResult = if (initializedAppId != null) {
            safeClearOnTransport()
        } else {
            DiscordErrorCode.OK
        }
        val now = clockMs()
        val current = _runtimeState.value
        val nextStatus = if (clearResult == DiscordErrorCode.CONNECTION_LOST) {
            DiscordConnectionStatus.CONNECTION_LOST
        } else {
            current.status
        }
        _runtimeState.value = current.copy(
            status = nextStatus,
            lastClearedEpochMs = now,
            lastError = if (clearResult == DiscordErrorCode.OK) null else clearResult.userMessage,
            activeActivity = if (clearPreview) null else current.activeActivity,
        )
    }

    fun release() = synchronized(stateLock) {
        stopCallbackPump()
        if (initializedAppId != null) {
            safeClearOnTransport()
            safeShutdown()
        }
        lastSentActivity = null
    }

    private fun validateAndEnsureReady(cfg: DiscordConfig): Boolean {
        val env = safeInspectEnvironment()
        if (cfg.isPlaceholderAppId) {
            _runtimeState.value = DiscordRuntimeState(
                status = DiscordConnectionStatus.UNCONFIGURED_APP_ID,
                statusDetail = "Enter your Discord Application ID before enabling Rich Presence.",
                discordInstalled = env.discordInstalled,
                discordVersionName = env.discordVersionName,
                nativeSdkLoaded = env.nativeSdkLoaded,
                nativeSdkLoadMessage = env.nativeSdkMessage,
                activeActivity = previewForCurrentTrack(cfg),
            )
            return false
        }
        val appId = cfg.parsedApplicationIdLong
        if (appId == null) {
            _runtimeState.value = DiscordRuntimeState(
                status = DiscordConnectionStatus.INVALID_APP_ID,
                statusDetail = DiscordErrorCode.INVALID_APPLICATION_ID.userMessage,
                discordInstalled = env.discordInstalled,
                discordVersionName = env.discordVersionName,
                nativeSdkLoaded = env.nativeSdkLoaded,
                nativeSdkLoadMessage = env.nativeSdkMessage,
                lastError = DiscordErrorCode.INVALID_APPLICATION_ID.userMessage,
                activeActivity = previewForCurrentTrack(cfg),
            )
            return false
        }
        if (!env.discordInstalled) {
            _runtimeState.value = DiscordRuntimeState(
                status = DiscordConnectionStatus.DISCORD_NOT_INSTALLED,
                statusDetail = DiscordErrorCode.DISCORD_NOT_INSTALLED.userMessage,
                discordInstalled = false,
                discordVersionName = null,
                nativeSdkLoaded = env.nativeSdkLoaded,
                nativeSdkLoadMessage = env.nativeSdkMessage,
                lastError = DiscordErrorCode.DISCORD_NOT_INSTALLED.userMessage,
                activeActivity = previewForCurrentTrack(cfg),
            )
            return false
        }
        if (!env.nativeSdkLoaded) {
            _runtimeState.value = DiscordRuntimeState(
                status = DiscordConnectionStatus.NATIVE_SDK_MISSING,
                statusDetail = "Discord app detected, but native Discord Social SDK 1.10+ binaries are not bundled yet.",
                discordInstalled = true,
                discordVersionName = env.discordVersionName,
                nativeSdkLoaded = false,
                nativeSdkLoadMessage = env.nativeSdkMessage,
                lastError = DiscordErrorCode.NATIVE_LIBRARY_MISSING.userMessage,
                activeActivity = previewForCurrentTrack(cfg),
            )
            return false
        }
        if (initializedAppId == appId) {
            return true
        }
        val result = safeInitialize(appId)
        handleErrorOrConnected(result, env, cfg)
        return result == DiscordErrorCode.OK
    }

    private fun syncCurrentPlayback(force: Boolean) {
        val cfg = config
        if (!cfg.enabled) return
        val track = lastTrack ?: return
        if (!validateAndEnsureReady(cfg)) return

        val payload = DiscordPresenceMapper.buildActivity(
            track = track,
            isPlaying = lastIsPlaying,
            positionMs = lastPositionMs,
            durationMs = lastDurationMs,
            queueIndex = lastQueueIndex,
            queueSize = lastQueueSize,
            config = cfg,
            nowEpochMs = clockMs(),
        ) ?: return

        if (!force && !DiscordPresenceMapper.shouldSendUpdate(lastSentActivity, payload)) {
            return
        }

        val result = try {
            transport.updateRichPresence(payload)
        } catch (_: Throwable) {
            DiscordErrorCode.CONNECTION_LOST
        }

        if (result == DiscordErrorCode.OK) {
            lastSentActivity = payload
            _runtimeState.value = _runtimeState.value.copy(
                status = DiscordConnectionStatus.CONNECTED,
                statusDetail = if (payload.isPlaying) {
                    "Listening synced to Discord"
                } else {
                    "Paused status synced to Discord"
                },
                lastSyncEpochMs = clockMs(),
                lastError = null,
                activeActivity = payload,
            )
            if (payload.isPlaying) startCallbackPumpIfConnected() else stopCallbackPump()
        } else {
            val env = safeInspectEnvironment()
            handleErrorOrConnected(result, env, cfg)
        }
    }

    private fun handleErrorOrConnected(
        code: DiscordErrorCode,
        env: DiscordEnvironmentCheck,
        cfg: DiscordConfig,
    ) {
        val (status, detail) = when (code) {
            DiscordErrorCode.OK ->
                DiscordConnectionStatus.CONNECTED to "Connected to Discord Android RPC."
            DiscordErrorCode.DISCORD_NOT_INSTALLED ->
                DiscordConnectionStatus.DISCORD_NOT_INSTALLED to code.userMessage
            DiscordErrorCode.DISCORD_NOT_SIGNED_IN ->
                DiscordConnectionStatus.DISCORD_NOT_SIGNED_IN to code.userMessage
            DiscordErrorCode.RPC_UNAVAILABLE ->
                DiscordConnectionStatus.RPC_UNAVAILABLE to code.userMessage
            DiscordErrorCode.INVALID_APPLICATION_ID ->
                DiscordConnectionStatus.INVALID_APP_ID to code.userMessage
            DiscordErrorCode.NATIVE_LIBRARY_MISSING ->
                DiscordConnectionStatus.NATIVE_SDK_MISSING to code.userMessage
            DiscordErrorCode.CONNECTION_LOST ->
                DiscordConnectionStatus.CONNECTION_LOST to code.userMessage
            DiscordErrorCode.INIT_FAILED, DiscordErrorCode.UNKNOWN ->
                DiscordConnectionStatus.ERROR to code.userMessage
        }

        if (code != DiscordErrorCode.OK) {
            stopCallbackPump()
            lastSentActivity = null
            if (code == DiscordErrorCode.CONNECTION_LOST || code == DiscordErrorCode.INIT_FAILED) {
                initializedAppId = null
            }
        }

        _runtimeState.value = DiscordRuntimeState(
            status = status,
            statusDetail = detail,
            discordInstalled = env.discordInstalled,
            discordVersionName = env.discordVersionName,
            nativeSdkLoaded = env.nativeSdkLoaded,
            nativeSdkLoadMessage = env.nativeSdkMessage,
            lastSyncEpochMs = if (code == DiscordErrorCode.OK) _runtimeState.value.lastSyncEpochMs else null,
            lastClearedEpochMs = _runtimeState.value.lastClearedEpochMs,
            lastError = if (code == DiscordErrorCode.OK) null else code.userMessage,
            activeActivity = previewForCurrentTrack(cfg),
        )
    }

    private fun startCallbackPumpIfConnected() {
        if (initializedAppId == null) return
        if (callbackPumpJob?.isActive == true) return
        callbackPumpJob = scope.launch {
            while (isActive && config.enabled && lastIsPlaying && initializedAppId != null) {
                delay(callbackIntervalMs)
                val res = try {
                    transport.runCallbacks()
                } catch (_: Throwable) {
                    DiscordErrorCode.CONNECTION_LOST
                }
                if (res != DiscordErrorCode.OK) {
                    synchronized(stateLock) {
                        handleErrorOrConnected(res, safeInspectEnvironment(), config)
                    }
                    break
                }
            }
        }
    }

    private fun stopCallbackPump() {
        callbackPumpJob?.cancel()
        callbackPumpJob = null
    }

    private fun previewForCurrentTrack(cfg: DiscordConfig): DiscordActivityPayload? {
        return DiscordPresenceMapper.buildActivity(
            track = lastTrack,
            isPlaying = lastIsPlaying,
            positionMs = lastPositionMs,
            durationMs = lastDurationMs,
            queueIndex = lastQueueIndex,
            queueSize = lastQueueSize,
            config = cfg,
            nowEpochMs = clockMs(),
        )
    }

    private fun safeInspectEnvironment(): DiscordEnvironmentCheck = try {
        transport.inspectEnvironment()
    } catch (_: Throwable) {
        DiscordEnvironmentCheck(discordInstalled = false, nativeSdkLoaded = false)
    }

    private fun safeInitialize(appId: Long): DiscordErrorCode = try {
        val res = transport.initialize(appId)
        if (res == DiscordErrorCode.OK) initializedAppId = appId
        res
    } catch (_: Throwable) {
        DiscordErrorCode.INIT_FAILED
    }

    private fun safeClearOnTransport(): DiscordErrorCode = try {
        transport.clearRichPresence()
    } catch (_: Throwable) {
        DiscordErrorCode.CONNECTION_LOST
    }

    private fun safeShutdown() {
        initializedAppId = null
        try {
            transport.shutdown()
        } catch (_: Throwable) {
            // Safe shutdown
        }
    }

    companion object {
        /** Low-power callback pump interval (2.5s) active only while connected & playing. */
        const val DEFAULT_CALLBACK_INTERVAL_MS = 2_500L
    }
}
