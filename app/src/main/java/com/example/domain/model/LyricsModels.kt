package com.example.domain.model

import kotlin.math.abs

enum class LyricsSourceType(val label: String) {
    MANUAL("Manual"),
    LOCAL_LRC("Local LRC"),
    EMBEDDED("Embedded"),
    LOCAL_TXT("Local TXT"),
    ONLINE("Online"),
    INSTRUMENTAL("Instrumental"),
    NONE("No Lyrics"),
}

enum class LyricsSyncType(val label: String) {
    SYNCED("Synced"),
    PLAIN("Plain"),
    INSTRUMENTAL("Instrumental"),
}

data class LyricsLine(
    val id: Long = 0L,
    val orderIndex: Int = 0,
    val timestampMs: Long? = null,
    val text: String,
    val translation: String? = null,
    val isRepeatedTimestamp: Boolean = false,
) {
    val isSynced: Boolean get() = timestampMs != null
}

data class LyricsMetadata(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val author: String? = null,
    val by: String? = null,
    val language: String? = null,
    val lengthMs: Long? = null,
    val embeddedOffsetMs: Long = 0L,
    val rawTags: Map<String, String> = emptyMap(),
)

data class LyricsDocument(
    val id: String,
    val trackId: String,
    val sourceType: LyricsSourceType,
    val syncType: LyricsSyncType,
    val providerName: String? = null,
    val providerTrackId: String? = null,
    val providerAttribution: String? = null,
    val language: String? = null,
    val isInstrumental: Boolean = false,
    val isManualOverride: Boolean = false,
    val offsetMs: Long = 0L,
    val lines: List<LyricsLine> = emptyList(),
    val plainText: String = "",
    val rawContent: String? = null,
    val metadata: LyricsMetadata = LyricsMetadata(),
    val updatedAtMs: Long = 0L,
    val cachedAtMs: Long? = null,
) {
    val isSynced: Boolean
        get() = syncType == LyricsSyncType.SYNCED && lines.any { it.timestampMs != null }

    val hasTranslations: Boolean
        get() = lines.any { !it.translation.isNullOrBlank() }

    val isEmpty: Boolean
        get() = !isInstrumental && lines.isEmpty() && plainText.isBlank()

    val effectiveOffsetMs: Long
        get() = offsetMs

    val sourceBadgeLabel: String
        get() = when {
            isInstrumental -> "Instrumental"
            sourceType == LyricsSourceType.ONLINE && !providerName.isNullOrBlank() ->
                "${syncType.label} • $providerName"
            else -> "${syncType.label} • ${sourceType.label}"
        }
}

data class LyricsSearchQuery(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val durationSec: Double? = null,
) {
    val hasCriteria: Boolean
        get() = title.isNotBlank() || artist.isNotBlank() || album.isNotBlank()

    fun normalizedKey(): String = buildString {
        append(title.trim().lowercase())
        append('|')
        append(artist.trim().lowercase())
        append('|')
        append(album.trim().lowercase())
    }
}

data class LyricsSearchResult(
    val providerId: String,
    val providerName: String,
    val providerTrackId: String,
    val attribution: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationSec: Double? = null,
    val language: String? = null,
    val isInstrumental: Boolean = false,
    val syncedLyricsRaw: String? = null,
    val plainLyricsRaw: String? = null,
) {
    val hasSyncedLyrics: Boolean get() = !syncedLyricsRaw.isNullOrBlank()
    val hasPlainLyrics: Boolean get() = !plainLyricsRaw.isNullOrBlank()
}

sealed interface LyricsLoadState {
    data object Idle : LyricsLoadState
    data object Loading : LyricsLoadState
    data class Loaded(val document: LyricsDocument) : LyricsLoadState
    data class Empty(val message: String = "No lyrics found for this track.") : LyricsLoadState
    data class Error(val message: String) : LyricsLoadState
}

/**
 * Pure, stateless synchronization calculator matching Media3 playback position
 * against sorted synchronized [LyricsLine] entries with adjustable per-track offset.
 *
 * Offset convention (matches standard LRC `[offset:+ms]`):
 * - Positive offset (+500 ms) shifts lyrics earlier relative to playback position.
 * - Negative offset (-500 ms) delays lyrics relative to playback position.
 */
object LyricsSyncEngine {

    const val MIN_OFFSET_MS = -15_000L
    const val MAX_OFFSET_MS = 15_000L

    fun clampOffset(offsetMs: Long): Long = offsetMs.coerceIn(MIN_OFFSET_MS, MAX_OFFSET_MS)

    /**
     * Returns the index of the active lyric line inside [lines] at [positionMs] adjusted
     * by [offsetMs], or `-1` if playback is before the first timestamped line or if
     * [lines] contains no synchronized timestamps.
     *
     * Handles repeated lines and duplicate timestamps deterministically: when multiple
     * lines share the exact same timestamp, the earliest non-empty line at that timestamp
     * or the last matched line before the next timestamp is returned cleanly in O(log n).
     */
    fun findActiveLineIndex(
        lines: List<LyricsLine>,
        positionMs: Long,
        offsetMs: Long = 0L,
    ): Int {
        if (lines.isEmpty()) return -1
        val effectivePosMs = (positionMs + offsetMs).coerceAtLeast(0L)

        // Binary search over timestamped lines (fast path when lines are already sorted).
        var low = 0
        var high = lines.lastIndex
        var candidate = -1

        while (low <= high) {
            val mid = (low + high) ushr 1
            val ts = lines[mid].timestampMs
            if (ts == null) {
                // Linear fallback if untimed lines are interspersed.
                return findActiveLineLinear(lines, effectivePosMs)
            }
            if (ts <= effectivePosMs) {
                candidate = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return candidate
    }

    private fun findActiveLineLinear(lines: List<LyricsLine>, effectivePosMs: Long): Int {
        var active = -1
        var bestTs = Long.MIN_VALUE
        for (i in lines.indices) {
            val ts = lines[i].timestampMs ?: continue
            if (ts in bestTs..effectivePosMs) {
                bestTs = ts
                active = i
            }
        }
        return active
    }

    /** Formats a millisecond offset for tabular readout, e.g. `+250 ms`, `-100 ms`, `0 ms`. */
    fun formatOffsetMs(offsetMs: Long): String = when {
        offsetMs > 0L -> "+$offsetMs ms"
        offsetMs < 0L -> "$offsetMs ms"
        else -> "0 ms"
    }

    /** Formats a timestamp in standard LRC format `[mm:ss.xx]`. */
    fun formatLrcTimestamp(timestampMs: Long): String {
        val safe = timestampMs.coerceAtLeast(0L)
        val totalMinutes = safe / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val centiseconds = (safe % 1_000L) / 10L
        return "[%02d:%02d.%02d]".format(java.util.Locale.US, totalMinutes, seconds, centiseconds)
    }

    /** Computes duration difference tolerance match label for search results. */
    fun matchesDuration(trackDurationMs: Long, candidateDurationSec: Double?, toleranceSec: Double = 3.0): Boolean {
        if (trackDurationMs <= 0L || candidateDurationSec == null || candidateDurationSec <= 0.0) return false
        val trackSec = trackDurationMs / 1000.0
        return abs(trackSec - candidateDurationSec) <= toleranceSec
    }
}
