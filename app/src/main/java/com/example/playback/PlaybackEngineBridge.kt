package com.example.playback

import com.example.domain.model.AdvancedAudioSettings
import com.example.domain.model.DiscordConfig
import com.example.domain.model.DiscordRuntimeState
import com.example.domain.model.EqualizerState
import com.example.domain.model.OutputAudioInfo
import com.example.domain.model.SleepTimerState
import com.example.domain.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-process bridge connecting [AzureusPlaybackService] and [Media3PlaybackController]
 * for Step 04 state & commands (Advanced Audio settings, background Sleep Timer,
 * active output route updates, and ReplayGain tag lookups).
 *
 * The service owns playback execution and the background sleep timer so countdowns
 * keep running even when the UI Activity is backgrounded or destroyed.
 */
object PlaybackEngineBridge {

    private val _advancedSettings = MutableStateFlow(AdvancedAudioSettings())
    val advancedSettings: StateFlow<AdvancedAudioSettings> = _advancedSettings.asStateFlow()

    private val _sleepTimer = MutableStateFlow(SleepTimerState())
    val sleepTimer: StateFlow<SleepTimerState> = _sleepTimer.asStateFlow()

    private val _outputInfo = MutableStateFlow(OutputAudioInfo())
    val outputInfo: StateFlow<OutputAudioInfo> = _outputInfo.asStateFlow()

    private val _equalizerState = MutableStateFlow(EqualizerState())
    val equalizerState: StateFlow<EqualizerState> = _equalizerState.asStateFlow()

    private val _discordConfig = MutableStateFlow(DiscordConfig())
    val discordConfig: StateFlow<DiscordConfig> = _discordConfig.asStateFlow()

    private val _discordRuntimeState = MutableStateFlow(DiscordRuntimeState())
    val discordRuntimeState: StateFlow<DiscordRuntimeState> = _discordRuntimeState.asStateFlow()

    @Volatile
    private var trackLookup: Map<String, Track> = emptyMap()

    @Volatile
    private var commandHandler: ServiceCommandHandler? = null

    interface ServiceCommandHandler {
        fun applySettings(settings: AdvancedAudioSettings)
        fun applyEqualizerState(state: EqualizerState) {}
        fun applyDiscordConfig(config: DiscordConfig) {}
        fun testDiscordConnection() {}
        fun clearDiscordPresence() {}
        fun startSleepTimer(durationMs: Long)
        fun startSleepTimerEndOfTrack()
        fun cancelSleepTimer()
        fun refreshOutputInfo()
    }

    fun registerServiceHandler(handler: ServiceCommandHandler) {
        commandHandler = handler
        handler.applySettings(_advancedSettings.value)
        handler.applyEqualizerState(_equalizerState.value)
        handler.applyDiscordConfig(_discordConfig.value)
        handler.refreshOutputInfo()
    }

    fun unregisterServiceHandler(handler: ServiceCommandHandler) {
        if (commandHandler === handler) {
            commandHandler = null
        }
    }

    fun updateTrackCatalog(tracksById: Map<String, Track>) {
        trackLookup = tracksById
    }

    fun findTrack(trackId: String?): Track? = trackId?.let { trackLookup[it] }

    fun publishSettings(settings: AdvancedAudioSettings) {
        _advancedSettings.value = settings
    }

    fun publishSleepTimer(state: SleepTimerState) {
        _sleepTimer.value = state
    }

    fun publishOutputInfo(info: OutputAudioInfo) {
        _outputInfo.value = info
    }

    fun requestApplySettings(settings: AdvancedAudioSettings) {
        _advancedSettings.value = settings
        commandHandler?.applySettings(settings)
    }

    fun publishEqualizerState(state: EqualizerState) {
        _equalizerState.value = state
    }

    fun requestApplyEqualizerState(state: EqualizerState) {
        _equalizerState.value = state
        commandHandler?.applyEqualizerState(state)
    }

    fun publishDiscordConfig(config: DiscordConfig) {
        _discordConfig.value = config
    }

    fun publishDiscordRuntimeState(state: DiscordRuntimeState) {
        _discordRuntimeState.value = state
    }

    fun requestApplyDiscordConfig(config: DiscordConfig) {
        _discordConfig.value = config
        commandHandler?.applyDiscordConfig(config)
    }

    fun requestDiscordTestConnection() {
        commandHandler?.testDiscordConnection()
    }

    fun requestDiscordClearPresence() {
        commandHandler?.clearDiscordPresence()
    }

    fun requestStartSleepTimer(durationMs: Long) {
        commandHandler?.startSleepTimer(durationMs) ?: run {
            // If service isn't started yet, remember request state cleanly until service binds
            _sleepTimer.value = SleepTimerState(
                mode = com.example.domain.model.SleepTimerMode.DURATION,
                totalDurationMs = durationMs.coerceAtLeast(1_000L),
                remainingMs = durationMs.coerceAtLeast(1_000L),
            )
        }
    }

    fun requestStartSleepTimerEndOfTrack() {
        commandHandler?.startSleepTimerEndOfTrack() ?: run {
            _sleepTimer.value = SleepTimerState(
                mode = com.example.domain.model.SleepTimerMode.END_OF_TRACK,
            )
        }
    }

    fun requestCancelSleepTimer() {
        commandHandler?.cancelSleepTimer()
        _sleepTimer.value = SleepTimerState()
    }
}
