package com.example.domain.model

import androidx.annotation.DrawableRes

/**
 * Represents how artwork is resolved.
 * Step 02 adds [LocalUri] for extracted/cached embedded album artwork and [Placeholder]
 * for tracks with no embedded cover art.
 */
sealed interface ArtworkSpec {
    data class LocalUri(val uri: String) : ArtworkSpec
    data object Placeholder : ArtworkSpec
    data class Drawable(@DrawableRes val resId: Int) : ArtworkSpec
}

enum class AudioQualityTier(
    val title: String,
    val specLabel: String,
    val description: String,
) {
    HIGH_EFFICIENCY(
        title = "High Efficiency",
        specLabel = "AAC 256 kbps",
        description = "Balanced clarity for mobile listening and smaller cache size.",
    ),
    LOSSLESS(
        title = "Lossless",
        specLabel = "FLAC 16-bit / 44.1 kHz",
        description = "Bit-for-bit CD-quality audio preserving studio dynamics.",
    ),
    HI_RES_LOSSLESS(
        title = "Hi-Res Lossless",
        specLabel = "FLAC 24-bit / 96 kHz",
        description = "Master-grade resolution for wired headphones and external DACs.",
    ),
}

enum class AudioCodec(val displayName: String, val isLosslessCodec: Boolean) {
    FLAC("FLAC", isLosslessCodec = true),
    WAV("WAV", isLosslessCodec = true),
    ALAC("ALAC", isLosslessCodec = true),
    MP3("MP3", isLosslessCodec = false),
    AAC("AAC", isLosslessCodec = false),
    OGG("OGG", isLosslessCodec = false),
    M4A("M4A", isLosslessCodec = false),
    UNKNOWN("AUDIO", isLosslessCodec = false),
    ;

    companion object {
        fun fromStoredName(name: String?): AudioCodec =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: UNKNOWN
    }
}

/**
 * Actual source audio metadata extracted from a file header or MediaMetadataRetriever.
 * Missing fields remain null so the UI never fabricates or mislabels Hi-Res or Lossless status.
 */
data class AudioFormatSpec(
    val codec: AudioCodec,
    val bitDepth: Int? = null,
    val sampleRateHz: Int? = null,
    val bitrateKbps: Int? = null,
    val channelCount: Int? = null,
    val containerLabel: String? = null,
) {
    val isLossless: Boolean
        get() = codec.isLosslessCodec

    val isHiRes: Boolean
        get() = isLossless && (
            (bitDepth != null && bitDepth > 16) ||
                (sampleRateHz != null && sampleRateHz > 48_000)
            )

    val compactBadgeLabel: String
        get() = when {
            isHiRes -> "${codec.displayName} • HI-RES"
            isLossless -> "${codec.displayName} • LOSSLESS"
            else -> codec.displayName
        }

    val tierClassification: String
        get() = when {
            isHiRes -> "Hi-Res Lossless"
            isLossless -> "Lossless"
            codec == AudioCodec.M4A || codec == AudioCodec.UNKNOWN -> "Format Detected"
            else -> "Lossy Compressed"
        }

    val formattedBitDepth: String?
        get() = bitDepth?.takeIf { it > 0 }?.let { "$it-bit" }

    val formattedSampleRate: String?
        get() = sampleRateHz?.takeIf { it > 0 }?.let { hz ->
            if (hz % 1_000 == 0) {
                "${hz / 1_000} kHz"
            } else {
                String.format(java.util.Locale.US, "%.1f kHz", hz / 1_000.0)
            }
        }

    val formattedBitrate: String?
        get() = bitrateKbps?.takeIf { it > 0 }?.let { kbps ->
            val formatted = java.text.NumberFormat.getIntegerInstance(java.util.Locale.US).format(kbps)
            "$formatted kbps"
        }

    val formattedChannels: String?
        get() = channelCount?.takeIf { it > 0 }?.let { ch ->
            when (ch) {
                1 -> "Mono"
                2 -> "Stereo"
                3 -> "2.1"
                6 -> "5.1"
                8 -> "7.1"
                else -> "$ch ch"
            }
        }

    val specSummary: String
        get() = buildList {
            if (formattedBitDepth != null && formattedSampleRate != null) {
                add("$formattedBitDepth / $formattedSampleRate")
            } else {
                formattedBitDepth?.let(::add)
                formattedSampleRate?.let(::add)
            }
            if (!isLossless || (formattedBitDepth == null && formattedSampleRate == null)) {
                formattedBitrate?.let(::add)
            }
        }.joinToString(" • ")

    val fullFormatLine: String
        get() = buildList {
            add(codec.displayName)
            if (specSummary.isNotBlank()) add(specSummary)
        }.joinToString(" • ")

    /**
     * Pipe-separated source metadata summary (e.g., "FLAC | 24-bit | 96 kHz | Stereo").
     * Strictly omits unavailable fields rather than guessing or inventing values.
     */
    val detailedSourceLine: String
        get() = buildList {
            add(codec.displayName)
            formattedBitDepth?.let(::add)
            formattedSampleRate?.let(::add)
            formattedChannels?.let(::add)
            if (!isLossless && formattedBitrate != null) {
                add(formattedBitrate!!)
            }
        }.joinToString(" | ")
}

/**
 * Categorized Android audio output route for clear, truthful display.
 */
enum class AudioRouteType(val displayLabel: String) {
    WIRED_HEADPHONES("Wired Headphones"),
    USB_DAC("USB DAC"),
    BLUETOOTH_HEADPHONES("Bluetooth Headphones"),
    BLUETOOTH_SPEAKER("Bluetooth Speaker"),
    BUILTIN_SPEAKER("Built-in Speaker"),
    OTHER("Audio Output"),
}

data class AudioRouteSummary(
    val id: String,
    val name: String,
    val routeType: AudioRouteType,
    val typeLabel: String,
    val isActive: Boolean,
)

/**
 * Verified Android audio output route metadata exposed by AudioManager.
 * Strictly separated from source file specs so the UI never claims unverified bit-perfect
 * or native Hi-Res output.
 */
data class OutputAudioInfo(
    val deviceName: String = "Built-in Speaker",
    val deviceTypeLabel: String = "Built-in Speaker",
    val routeType: AudioRouteType = AudioRouteType.BUILTIN_SPEAKER,
    val verifiedOutputSampleRateHz: Int? = null,
    val activeChannelConfig: String? = null,
    val supportedSampleRatesHz: List<Int> = emptyList(),
    val supportedChannelCounts: List<Int> = emptyList(),
    val supportsFloatEncoding: Boolean = false,
    val processingStatus: String = "Bypassed (Off)",
    val availableRoutes: List<AudioRouteSummary> = emptyList(),
    val routeNote: String = "Android audio mixer may resample output depending on device and route.",
) {
    val formattedVerifiedOutputRate: String?
        get() = verifiedOutputSampleRateHz?.takeIf { it > 0 }?.let { hz ->
            if (hz % 1_000 == 0) "${hz / 1_000} kHz"
            else String.format(java.util.Locale.US, "%.1f kHz", hz / 1_000.0)
        }

    val supportedRateSummary: String?
        get() {
            val sorted = supportedSampleRatesHz.filter { it > 0 }.distinct().sorted()
            if (sorted.isEmpty()) return null
            val formatted = sorted.take(6).map { hz ->
                if (hz % 1_000 == 0) "${hz / 1_000} kHz"
                else String.format(java.util.Locale.US, "%.1f kHz", hz / 1_000.0)
            }
            return formatted.joinToString(", ")
        }

    val channelConfigSummary: String?
        get() = activeChannelConfig ?: supportedChannelCounts.maxOrNull()?.let { maxCh ->
            when (maxCh) {
                1 -> "Mono (1 ch)"
                2 -> "Stereo (2 ch)"
                6 -> "5.1 (6 ch)"
                8 -> "7.1 (8 ch)"
                else -> "$maxCh ch"
            }
        }
}

enum class ReplayGainMode(val label: String, val description: String) {
    OFF("Off", "Play tracks at original unmodified level."),
    TRACK("Track Gain", "Normalize each track independently without clipping."),
    ALBUM("Album Gain", "Preserve relative loudness across tracks in an album."),
}

/**
 * Optional ReplayGain metadata extracted non-destructively from file tags.
 * Original audio files are never modified.
 */
data class ReplayGainInfo(
    val trackGainDb: Float? = null,
    val albumGainDb: Float? = null,
    val trackPeak: Float? = null,
    val albumPeak: Float? = null,
) {
    val hasAnyTag: Boolean
        get() = trackGainDb != null || albumGainDb != null

    /**
     * Computes a safe linear gain multiplier (<= 1.0 when peak would clip) for the selected mode.
     * Falls back cleanly to 1.0f (unity) when ReplayGain is disabled or metadata is absent.
     */
    fun safeLinearGainFor(mode: ReplayGainMode): Float {
        if (mode == ReplayGainMode.OFF) return 1.0f
        val gainDb = when (mode) {
            ReplayGainMode.TRACK -> trackGainDb ?: albumGainDb
            ReplayGainMode.ALBUM -> albumGainDb ?: trackGainDb
            ReplayGainMode.OFF -> null
        } ?: return 1.0f

        val peak = when (mode) {
            ReplayGainMode.TRACK -> trackPeak ?: albumPeak
            ReplayGainMode.ALBUM -> albumPeak ?: trackPeak
            ReplayGainMode.OFF -> null
        }

        // Convert dB to linear amplitude, bounded strictly to avoid runaway amplification
        val rawLinear = Math.pow(10.0, gainDb.coerceIn(-24f, 12f).toDouble() / 20.0).toFloat()
        val peakLimited = if (peak != null && peak > 0f) {
            val maxSafeLinear = 1.0f / peak
            minOf(rawLinear, maxSafeLinear)
        } else {
            minOf(rawLinear, 1.0f)
        }
        return peakLimited.coerceIn(0.05f, 1.5f)
    }

    fun formattedSummary(): String = buildList {
        trackGainDb?.let { add(String.format(java.util.Locale.US, "Track %+.2f dB", it)) }
        albumGainDb?.let { add(String.format(java.util.Locale.US, "Album %+.2f dB", it)) }
    }.joinToString(" • ")
}

enum class SleepTimerMode {
    OFF,
    DURATION,
    END_OF_TRACK,
}

data class SleepTimerState(
    val mode: SleepTimerMode = SleepTimerMode.OFF,
    val totalDurationMs: Long = 0L,
    val remainingMs: Long = 0L,
) {
    val isActive: Boolean
        get() = mode != SleepTimerMode.OFF
}

data class AdvancedAudioSettings(
    val gaplessEnabled: Boolean = true,
    val crossfadeEnabled: Boolean = false,
    val crossfadeDurationSec: Int = 4,
    val replayGainMode: ReplayGainMode = ReplayGainMode.OFF,
    val playbackSpeed: Float = 1.0f,
) {
    companion object {
        const val MIN_CROSSFADE_SEC = 1
        const val MAX_CROSSFADE_SEC = 12
        val SPEED_PRESETS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

        fun clampCrossfadeSec(seconds: Int): Int =
            seconds.coerceIn(MIN_CROSSFADE_SEC, MAX_CROSSFADE_SEC)

        fun clampSpeed(speed: Float): Float =
            SPEED_PRESETS.minByOrNull { kotlin.math.abs(it - speed) } ?: 1.0f

        fun formatSpeed(speed: Float): String =
            if (speed == 1.0f || speed == 2.0f) "${speed.toInt()}.0x"
            else String.format(java.util.Locale.US, "%.2fx", speed).replace("0x", "x")
    }
}

sealed class PlaybackError(
    open val title: String,
    open val message: String,
    open val trackTitle: String? = null,
) {
    data class UnsupportedCodec(
        override val message: String,
        override val trackTitle: String? = null,
    ) : PlaybackError(
        title = "Unsupported Audio Format",
        message = message,
        trackTitle = trackTitle,
    )

    data class CorruptedOrUnreadable(
        override val message: String,
        override val trackTitle: String? = null,
    ) : PlaybackError(
        title = "Cannot Read Audio File",
        message = message,
        trackTitle = trackTitle,
    )

    data class MissingOrDenied(
        override val message: String,
        override val trackTitle: String? = null,
    ) : PlaybackError(
        title = "File Unavailable",
        message = message,
        trackTitle = trackTitle,
    )

    data class AudioOutputError(
        override val message: String,
        override val trackTitle: String? = null,
    ) : PlaybackError(
        title = "Audio Output Error",
        message = message,
        trackTitle = trackTitle,
    )

    data class Generic(
        override val message: String,
        override val trackTitle: String? = null,
    ) : PlaybackError(
        title = "Playback Error",
        message = message,
        trackTitle = trackTitle,
    )
}

enum class RepeatMode {
    OFF,
    ALL,
    ONE,
}

enum class TrackSortOption(val label: String) {
    TITLE_ASC("Title A–Z"),
    TITLE_DESC("Title Z–A"),
    RECENTLY_ADDED("Recently Added"),
    OLDEST_ADDED("Oldest Added"),
    DURATION("Duration"),
    ARTIST("Artist"),
    ALBUM("Album"),
}

enum class ScanPhase {
    IDLE,
    QUERYING,
    PROCESSING,
    CLEANING_UP,
    COMPLETED,
    ERROR,
}

data class ScanProgress(
    val isScanning: Boolean = false,
    val phase: ScanPhase = ScanPhase.IDLE,
    val totalDiscovered: Int = 0,
    val processedCount: Int = 0,
    val importedCount: Int = 0,
    val updatedCount: Int = 0,
    val skippedUnchangedCount: Int = 0,
    val duplicateCount: Int = 0,
    val unsupportedOrErrorCount: Int = 0,
    val currentFileName: String? = null,
    val lastScanTimestamp: Long? = null,
    val errorMessage: String? = null,
) {
    val progressFraction: Float
        get() = if (totalDiscovered <= 0) 0f else (processedCount.toFloat() / totalDiscovered.toFloat()).coerceIn(0f, 1f)
}

data class ScannedFolder(
    val treeUri: String,
    val displayName: String,
    val addedAt: Long,
    val lastScannedAt: Long?,
)

data class Track(
    val id: String,
    val contentUri: String,
    val title: String,
    val artistId: String,
    val artistName: String,
    val albumId: String,
    val albumTitle: String,
    val albumArtist: String? = null,
    val durationMs: Long,
    val trackNumber: Int? = null,
    val year: Int? = null,
    val genre: String? = null,
    val audioFormat: AudioFormatSpec,
    val replayGain: ReplayGainInfo = ReplayGainInfo(),
    val playCount: Int = 0,
    val dateAddedSeconds: Long = 0L,
    val lastPlayedAt: Long? = null,
    val isFavorite: Boolean = false,
    val artwork: ArtworkSpec = ArtworkSpec.Placeholder,
    val sourceFolder: String,
    val folderDisplayName: String,
    val fileSizeBytes: Long = 0L,
    val displayName: String = title,
) {
    val formatLabel: String
        get() = audioFormat.fullFormatLine
}

data class Album(
    val id: String,
    val title: String,
    val artistId: String,
    val artistName: String,
    val year: Int? = null,
    val genre: String? = null,
    val trackCount: Int,
    val totalDurationMs: Long,
    val formatLabel: String? = null,
    val isHiRes: Boolean = false,
    val latestAddedSeconds: Long = 0L,
    val playCount: Int = 0,
    val artwork: ArtworkSpec = ArtworkSpec.Placeholder,
)

data class Artist(
    val id: String,
    val name: String,
    val albumCount: Int,
    val trackCount: Int,
    val genre: String? = null,
    val artwork: ArtworkSpec = ArtworkSpec.Placeholder,
)

data class Genre(
    val id: String,
    val name: String,
    val trackCount: Int,
    val artwork: ArtworkSpec = ArtworkSpec.Placeholder,
)

data class FolderItem(
    val id: String,
    val name: String,
    val path: String,
    val trackCount: Int,
    val formatSummary: String,
    val previewArtwork: ArtworkSpec = ArtworkSpec.Placeholder,
)

data class Playlist(
    val id: String,
    val title: String,
    val subtitle: String,
    val trackIds: List<String>,
    val artwork: ArtworkSpec = ArtworkSpec.Placeholder,
    val isSystemFavorites: Boolean = false,
    val isPinned: Boolean = false,
)
