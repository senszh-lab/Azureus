package com.example.domain.model

import com.example.discord.DiscordConfiguration
import kotlin.math.abs

/**
 * Real connection & initialization states for Discord Social SDK 1.10+ on Android.
 * Azureus never reports [CONNECTED] unless the native SDK and Discord client RPC confirm it.
 */
enum class DiscordConnectionStatus(val label: String) {
    DISABLED("Disabled"),
    UNCONFIGURED_APP_ID("App ID Not Set"),
    INVALID_APP_ID("Invalid App ID"),
    DISCORD_NOT_INSTALLED("Discord Not Installed"),
    NATIVE_SDK_MISSING("SDK Binaries Missing"),
    INITIALIZING("Connecting…"),
    WAITING_FOR_DISCORD("Waiting for Discord"),
    CONNECTED("Connected"),
    DISCORD_NOT_SIGNED_IN("Discord Not Signed In"),
    RPC_UNAVAILABLE("RPC Unavailable"),
    CONNECTION_LOST("Connection Lost"),
    ERROR("Error"),
}

enum class DiscordErrorCode(val userMessage: String) {
    OK("OK"),
    DISCORD_NOT_INSTALLED("Discord app is not installed on this device."),
    DISCORD_NOT_SIGNED_IN("Open Discord and sign in to your account to display Rich Presence."),
    RPC_UNAVAILABLE("Discord Rich Presence RPC is unavailable on this client version."),
    INVALID_APPLICATION_ID("Discord Application ID must be a valid numeric ID (17–20 digits)."),
    INIT_FAILED("Discord Social SDK failed to initialize."),
    NATIVE_LIBRARY_MISSING(
        "Discord Social SDK 1.10+ native libraries (libdiscord_partner_sdk.so / libazureus_discord_bridge.so) are not bundled yet."
    ),
    CONNECTION_LOST("Lost connection to the Discord client."),
    UNKNOWN("Unexpected Discord Social SDK error."),
    ;

    companion object {
        fun fromNativeCode(code: Int): DiscordErrorCode = when (code) {
            0 -> OK
            1 -> DISCORD_NOT_INSTALLED
            2 -> DISCORD_NOT_SIGNED_IN
            3 -> RPC_UNAVAILABLE
            4 -> INVALID_APPLICATION_ID
            5 -> INIT_FAILED
            6 -> NATIVE_LIBRARY_MISSING
            7 -> CONNECTION_LOST
            else -> UNKNOWN
        }
    }
}

/**
 * Persistent configuration for Discord Rich Presence.
 * Defaults to the centralized public Application ID in [DiscordConfiguration].
 * No Client Secret or private credential is stored in the app.
 */
data class DiscordConfig(
    val enabled: Boolean = false,
    val applicationId: String = DiscordConfiguration.DISCORD_APPLICATION_ID,
    val includeAlbumName: Boolean = true,
    val showElapsedTime: Boolean = true,
    val largeImageKey: String = DEFAULT_LARGE_IMAGE_KEY,
    val largeImageText: String = DEFAULT_LARGE_IMAGE_TEXT,
    val playingImageKey: String = DEFAULT_PLAYING_SMALL_KEY,
    val pausedImageKey: String = DEFAULT_PAUSED_SMALL_KEY,
) {
    val trimmedApplicationId: String get() = applicationId.trim()

    val isPlaceholderAppId: Boolean
        get() = trimmedApplicationId.isEmpty() ||
            trimmedApplicationId == DEFAULT_APPLICATION_ID_PLACEHOLDER ||
            trimmedApplicationId.all { it == '0' }

    val parsedApplicationIdLong: Long?
        get() = if (isValidApplicationId(trimmedApplicationId)) {
            trimmedApplicationId.toLongOrNull()
        } else {
            null
        }

    companion object {
        const val TARGET_SDK_VERSION = DiscordConfiguration.TARGET_SDK_VERSION
        const val DISCORD_PACKAGE_NAME = DiscordConfiguration.DISCORD_PACKAGE_NAME
        const val APPLICATION_NAME = DiscordConfiguration.APPLICATION_NAME
        const val DEFAULT_APPLICATION_ID = DiscordConfiguration.DISCORD_APPLICATION_ID
        const val DEFAULT_APPLICATION_ID_PLACEHOLDER = DiscordConfiguration.UNCONFIGURED_PLACEHOLDER
        const val DEFAULT_LARGE_IMAGE_KEY = DiscordConfiguration.LARGE_IMAGE_KEY
        const val DEFAULT_LARGE_IMAGE_TEXT = DiscordConfiguration.LARGE_IMAGE_TEXT
        const val DEFAULT_PLAYING_SMALL_KEY = DiscordConfiguration.PLAYING_SMALL_IMAGE_KEY
        const val DEFAULT_PAUSED_SMALL_KEY = DiscordConfiguration.PAUSED_SMALL_IMAGE_KEY

        /** Discord Application IDs (snowflakes) are unsigned 64-bit integers of 17–20 digits. */
        fun isValidApplicationId(raw: String): Boolean {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed == DEFAULT_APPLICATION_ID_PLACEHOLDER) return false
            if (trimmed.length !in 17..20) return false
            if (!trimmed.all { it.isDigit() }) return false
            val value = trimmed.toLongOrNull() ?: return false
            return value > 0L
        }
    }
}

/**
 * Structured Rich Presence activity payload matching `discordpp::Activity` fields
 * for Discord Social SDK 1.10+.
 */
data class DiscordActivityPayload(
    val applicationName: String = DiscordConfig.APPLICATION_NAME,
    /** 0 = Playing, 2 = Listening (matches discordpp::ActivityTypes::Listening). */
    val activityType: Int = ACTIVITY_TYPE_LISTENING,
    val details: String,
    val state: String,
    val albumName: String? = null,
    val artistName: String,
    val largeImageKey: String = DiscordConfig.DEFAULT_LARGE_IMAGE_KEY,
    val largeImageText: String = DiscordConfig.DEFAULT_LARGE_IMAGE_TEXT,
    val smallImageKey: String = DiscordConfig.DEFAULT_PLAYING_SMALL_KEY,
    val smallImageText: String = "Playing",
    val startTimestampEpochSec: Long? = null,
    val endTimestampEpochSec: Long? = null,
    val isPlaying: Boolean,
    val trackId: String,
    val positionMs: Long,
    val durationMs: Long,
    val queueIndex: Int = 0,
    val queueSize: Int = 0,
) {
    companion object {
        const val ACTIVITY_TYPE_PLAYING = 0
        const val ACTIVITY_TYPE_LISTENING = 2
    }
}

/**
 * Live runtime diagnostics surfaced in Settings → Discord Rich Presence.
 */
data class DiscordRuntimeState(
    val status: DiscordConnectionStatus = DiscordConnectionStatus.DISABLED,
    val statusDetail: String = "Rich Presence is disabled.",
    val discordInstalled: Boolean = false,
    val discordVersionName: String? = null,
    val nativeSdkLoaded: Boolean = false,
    val nativeSdkLoadMessage: String? = null,
    val targetSdkVersion: String = DiscordConfig.TARGET_SDK_VERSION,
    val lastSyncEpochMs: Long? = null,
    val lastClearedEpochMs: Long? = null,
    val lastError: String? = null,
    val activeActivity: DiscordActivityPayload? = null,
)

/**
 * Pure mapper converting Media3 playback state + [Track] metadata into a Discord
 * Rich Presence payload, with smart timestamp & update-deduplication rules to avoid
 * spamming RPC calls or wasting battery.
 */
object DiscordPresenceMapper {

    /** Ignore tiny sub-3s clock jitter when comparing start timestamps. */
    private const val TIMESTAMP_DRIFT_THRESHOLD_SEC = 3L
    private const val MAX_TEXT_LENGTH = 128

    fun buildActivity(
        track: Track?,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
        queueIndex: Int,
        queueSize: Int,
        config: DiscordConfig,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): DiscordActivityPayload? {
        if (track == null) return null

        val safePositionMs = positionMs.coerceAtLeast(0L)
        val safeDurationMs = durationMs.coerceAtLeast(track.durationMs).coerceAtLeast(0L)
        val clampedPosMs = if (safeDurationMs > 0L) safePositionMs.coerceAtMost(safeDurationMs) else safePositionMs

        val title = sanitize(track.title.ifBlank { "Unknown Track" })
        val artist = sanitize(track.artistName.ifBlank { "Unknown Artist" })
        val album = track.albumTitle.takeIf {
            it.isNotBlank() && !it.equals("Unknown Album", ignoreCase = true)
        }?.let(::sanitize)

        val stateLine = if (config.includeAlbumName && album != null) {
            sanitize("$artist — $album")
        } else {
            artist
        }

        val largeText = if (config.includeAlbumName && album != null) {
            album
        } else {
            config.largeImageText
        }

        val startEpochSec: Long?
        val endEpochSec: Long?
        if (isPlaying && config.showElapsedTime) {
            startEpochSec = ((nowEpochMs - clampedPosMs) / 1000L).coerceAtLeast(0L)
            endEpochSec = if (safeDurationMs > 0L) {
                startEpochSec + (safeDurationMs / 1000L)
            } else {
                null
            }
        } else {
            startEpochSec = null
            endEpochSec = null
        }

        return DiscordActivityPayload(
            applicationName = DiscordConfig.APPLICATION_NAME,
            activityType = DiscordActivityPayload.ACTIVITY_TYPE_LISTENING,
            details = title,
            state = stateLine,
            albumName = album,
            artistName = artist,
            largeImageKey = config.largeImageKey.ifBlank { DiscordConfig.DEFAULT_LARGE_IMAGE_KEY },
            largeImageText = sanitize(largeText),
            smallImageKey = if (isPlaying) config.playingImageKey else config.pausedImageKey,
            smallImageText = if (isPlaying) "Playing" else "Paused",
            startTimestampEpochSec = startEpochSec,
            endTimestampEpochSec = endEpochSec,
            isPlaying = isPlaying,
            trackId = track.id,
            positionMs = clampedPosMs,
            durationMs = safeDurationMs,
            queueIndex = queueIndex.coerceAtLeast(0),
            queueSize = queueSize.coerceAtLeast(0),
        )
    }

    /**
     * Returns true only when Discord actually needs a new RPC update:
     * - track changed
     * - play/pause state changed
     * - metadata (title/state/artwork/album) changed
     * - queue index/size changed
     * - elapsed start/end timestamp shifted beyond [TIMESTAMP_DRIFT_THRESHOLD_SEC] (e.g. seek/resume)
     */
    fun shouldSendUpdate(
        previous: DiscordActivityPayload?,
        next: DiscordActivityPayload,
    ): Boolean {
        if (previous == null) return true
        if (previous.trackId != next.trackId) return true
        if (previous.isPlaying != next.isPlaying) return true
        if (previous.details != next.details) return true
        if (previous.state != next.state) return true
        if (previous.largeImageKey != next.largeImageKey) return true
        if (previous.largeImageText != next.largeImageText) return true
        if (previous.smallImageKey != next.smallImageKey) return true
        if (previous.queueIndex != next.queueIndex) return true
        if (previous.queueSize != next.queueSize) return true

        val prevStart = previous.startTimestampEpochSec
        val nextStart = next.startTimestampEpochSec
        if ((prevStart == null) != (nextStart == null)) return true
        if (prevStart != null && nextStart != null && abs(prevStart - nextStart) >= TIMESTAMP_DRIFT_THRESHOLD_SEC) {
            return true
        }
        return false
    }

    private fun sanitize(input: String): String {
        val trimmed = input.trim()
        return if (trimmed.length <= MAX_TEXT_LENGTH) trimmed
        else trimmed.take(MAX_TEXT_LENGTH - 1) + "…"
    }
}
