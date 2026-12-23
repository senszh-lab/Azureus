package com.example.playback

import android.os.SystemClock
import com.example.domain.model.ArtworkSpec
import com.example.domain.model.ListeningSessionRecord
import com.example.domain.model.ListeningStatsCalculator
import com.example.domain.model.ListeningStatsConfig
import com.example.domain.model.Track
import java.util.UUID

/**
 * Tracks actual active listening sessions from Media3's existing [Player.Listener].
 *
 * Guarantees:
 * - Only counts monotonic wall-clock time while `isPlaying == true`.
 * - Paused time, buffering gaps, and seek jumps are strictly excluded.
 * - Unstarted sessions (never entered active playback) are never recorded.
 * - Duplicate callbacks (repeated `onIsPlayingChanged(true)` or duplicate transitions)
 *   are ignored safely.
 * - Each listening session carries a unique `sessionId`, so periodic checkpoints and
 *   final flushes upsert idempotently in Room without creating duplicate rows.
 */
class ListeningSessionTracker(
    private val persistSession: (ListeningSessionRecord) -> Unit,
    private val elapsedRealtimeMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val wallClockMs: () -> Long = { System.currentTimeMillis() },
    private val sessionIdFactory: () -> String = { UUID.randomUUID().toString() },
    initialConfig: ListeningStatsConfig = ListeningStatsConfig(),
) {

    @Volatile
    private var config: ListeningStatsConfig = initialConfig

    private data class ActiveSession(
        val sessionId: String,
        val trackId: String,
        val trackTitle: String,
        val artistId: String,
        val artistName: String,
        val albumId: String,
        val albumTitle: String,
        val genre: String?,
        val artworkUri: String?,
        val startedAtMs: Long,
        var endedAtMs: Long,
        var trackDurationMs: Long,
        var lastPositionMs: Long,
        var accumulatedListenedMs: Long = 0L,
        var lastPersistedListenedMs: Long = 0L,
        var lastPersistedPlayFlag: Boolean = false,
        var lastPersistedCompletedFlag: Boolean = false,
        var isPlayingSegmentActive: Boolean = false,
        var segmentStartedMonotonicMs: Long = 0L,
        var hasStartedPlaying: Boolean = false,
        var countedAsPlay: Boolean = false,
        var completed: Boolean = false,
        var interrupted: Boolean = false,
    ) {
        fun toRecord(): ListeningSessionRecord = ListeningSessionRecord(
            sessionId = sessionId,
            trackId = trackId,
            trackTitle = trackTitle,
            artistId = artistId,
            artistName = artistName,
            albumId = albumId,
            albumTitle = albumTitle,
            genre = genre,
            artworkUri = artworkUri,
            startedAtMs = startedAtMs,
            endedAtMs = endedAtMs.coerceAtLeast(startedAtMs),
            listenedDurationMs = accumulatedListenedMs.coerceAtLeast(0L),
            trackDurationMs = trackDurationMs.coerceAtLeast(0L),
            lastPositionMs = lastPositionMs.coerceAtLeast(0L),
            countedAsPlay = countedAsPlay,
            completed = completed,
            interrupted = interrupted,
            dateKey = ListeningStatsCalculator.formatDateKey(startedAtMs),
            yearMonthKey = ListeningStatsCalculator.formatYearMonthKey(startedAtMs),
            year = ListeningStatsCalculator.extractYear(startedAtMs),
            hourOfDay = ListeningStatsCalculator.extractHour(startedAtMs),
        )
    }

    private var active: ActiveSession? = null
    private val lock = Any()

    fun updateConfig(newConfig: ListeningStatsConfig) {
        config = newConfig
    }

    /**
     * Called from `Player.Listener.onIsPlayingChanged`.
     * Safe against duplicate callbacks.
     */
    fun onIsPlayingChanged(
        isPlaying: Boolean,
        track: Track?,
        positionMs: Long,
        durationMs: Long,
    ) = synchronized(lock) {
        if (isPlaying) {
            if (track == null) return@synchronized
            val existing = active
            if (existing != null && existing.trackId != track.id) {
                finalizeAndFlushLocked(markCompletedIfEligible = false, interrupted = false, endPositionMs = existing.lastPositionMs)
            }
            val current = active ?: createSessionLocked(track, positionMs, durationMs)
            if (durationMs > 0L && current.trackDurationMs <= 0L) {
                current.trackDurationMs = durationMs
            }
            current.lastPositionMs = positionMs.coerceAtLeast(0L)
            // Ignore duplicate isPlaying=true when segment is already running
            if (!current.isPlayingSegmentActive) {
                current.isPlayingSegmentActive = true
                current.hasStartedPlaying = true
                current.segmentStartedMonotonicMs = elapsedRealtimeMs()
                current.endedAtMs = wallClockMs()
            }
        } else {
            val current = active ?: return@synchronized
            if (!current.isPlayingSegmentActive) return@synchronized
            closeActiveSegmentLocked(positionMs)
            maybePersistLocked(current, force = true)
        }
    }

    /**
     * Called from `Player.Listener.onPositionDiscontinuity` with `DISCONTINUITY_REASON_SEEK`.
     * Closes the active segment before the jump so seeking duration is NEVER added to listening time.
     */
    fun onSeek(newPositionMs: Long, isPlaying: Boolean) = synchronized(lock) {
        val current = active ?: return@synchronized
        if (current.isPlayingSegmentActive) {
            // Accumulate only real active listening before the seek event
            accumulateSegmentDeltaLocked(current)
            current.segmentStartedMonotonicMs = elapsedRealtimeMs()
            current.endedAtMs = wallClockMs()
        }
        current.lastPositionMs = newPositionMs.coerceAtLeast(0L)
        if (!isPlaying) {
            current.isPlayingSegmentActive = false
        }
        maybePersistLocked(current, force = false)
    }

    /**
     * Called from `Player.Listener.onMediaItemTransition`.
     * Finalizes the previous track session (marking completed on natural auto transition)
     * and prepares the next session only if actively playing.
     */
    fun onTrackTransition(
        nextTrack: Track?,
        isAutoCompleted: Boolean,
        nextPositionMs: Long,
        nextDurationMs: Long,
        isPlaying: Boolean,
    ) = synchronized(lock) {
        val existing = active
        if (existing != null && nextTrack != null && existing.trackId == nextTrack.id && !isAutoCompleted) {
            // Duplicate callback for the same track without repeat/auto completion
            if (nextDurationMs > 0L && existing.trackDurationMs <= 0L) {
                existing.trackDurationMs = nextDurationMs
            }
            return@synchronized
        }

        if (existing != null) {
            val markCompleted = isAutoCompleted || isPositionNearCompletion(existing.lastPositionMs, existing.trackDurationMs)
            finalizeAndFlushLocked(
                markCompletedIfEligible = markCompleted,
                interrupted = false,
                endPositionMs = if (isAutoCompleted && existing.trackDurationMs > 0L) existing.trackDurationMs else existing.lastPositionMs,
            )
        }

        if (nextTrack != null && isPlaying) {
            val next = createSessionLocked(nextTrack, nextPositionMs, nextDurationMs)
            next.isPlayingSegmentActive = true
            next.hasStartedPlaying = true
            next.segmentStartedMonotonicMs = elapsedRealtimeMs()
        }
    }

    /**
     * Called when playback reaches `Player.STATE_ENDED`.
     */
    fun onPlaybackEnded(finalPositionMs: Long) = synchronized(lock) {
        val current = active ?: return@synchronized
        val nearEnd = current.trackDurationMs > 0L &&
            finalPositionMs >= (current.trackDurationMs * ListeningStatsConfig.COMPLETION_PERCENT) / 100L
        finalizeAndFlushLocked(
            markCompletedIfEligible = nearEnd || isPositionNearCompletion(current.lastPositionMs, current.trackDurationMs) || current.countedAsPlay,
            interrupted = false,
            endPositionMs = finalPositionMs,
        )
    }

    /**
     * Called on audio focus loss, playback error, or explicit interruption.
     */
    fun onPlaybackInterrupted(positionMs: Long) = synchronized(lock) {
        val current = active ?: return@synchronized
        if (current.isPlayingSegmentActive) {
            closeActiveSegmentLocked(positionMs)
        }
        current.interrupted = true
        maybePersistLocked(current, force = true)
    }

    /**
     * Periodic checkpoint invoked ONLY while actively playing (e.g., every 30s)
     * so process kill / service recreation preserves listening progress without writing every 250ms.
     */
    fun onPeriodicCheckpoint(currentPositionMs: Long) = synchronized(lock) {
        val current = active ?: return@synchronized
        if (!current.isPlayingSegmentActive) return@synchronized
        accumulateSegmentDeltaLocked(current)
        current.segmentStartedMonotonicMs = elapsedRealtimeMs()
        current.lastPositionMs = currentPositionMs.coerceAtLeast(0L)
        current.endedAtMs = wallClockMs()
        maybePersistLocked(current, force = false)
    }

    /**
     * Called from `Service.onDestroy()` / `Service.onTaskRemoved()` to flush the in-flight session.
     */
    fun flushAndClose(currentPositionMs: Long, interrupted: Boolean = true) = synchronized(lock) {
        val current = active ?: return@synchronized
        finalizeAndFlushLocked(
            markCompletedIfEligible = false,
            interrupted = interrupted,
            endPositionMs = currentPositionMs,
        )
    }

    private fun createSessionLocked(track: Track, positionMs: Long, durationMs: Long): ActiveSession {
        val now = wallClockMs()
        val effectiveDuration = durationMs.takeIf { it > 0L } ?: track.durationMs.coerceAtLeast(0L)
        return ActiveSession(
            sessionId = sessionIdFactory(),
            trackId = track.id,
            trackTitle = track.title.ifBlank { "Unknown Track" },
            artistId = track.artistId,
            artistName = track.artistName.ifBlank { "Unknown Artist" },
            albumId = track.albumId,
            albumTitle = track.albumTitle.ifBlank { "Unknown Album" },
            genre = track.genre?.takeIf { it.isNotBlank() },
            artworkUri = (track.artwork as? ArtworkSpec.LocalUri)?.uri,
            startedAtMs = now,
            endedAtMs = now,
            trackDurationMs = effectiveDuration,
            lastPositionMs = positionMs.coerceAtLeast(0L),
        ).also { active = it }
    }

    private fun closeActiveSegmentLocked(positionMs: Long) {
        val current = active ?: return
        accumulateSegmentDeltaLocked(current)
        current.isPlayingSegmentActive = false
        current.lastPositionMs = positionMs.coerceAtLeast(0L)
        current.endedAtMs = wallClockMs()
    }

    private fun accumulateSegmentDeltaLocked(current: ActiveSession) {
        val nowMono = elapsedRealtimeMs()
        val delta = nowMono - current.segmentStartedMonotonicMs
        // Reject negative/anomalous jumps (> 6 hours in a single continuous segment)
        if (delta in 1L..MAX_SINGLE_SEGMENT_MS) {
            current.accumulatedListenedMs += delta
            evaluatePlayThresholdLocked(current)
        }
    }

    private fun evaluatePlayThresholdLocked(current: ActiveSession) {
        if (!current.countedAsPlay && config.qualifiesAsPlay(current.accumulatedListenedMs, current.trackDurationMs)) {
            current.countedAsPlay = true
        }
    }

    private fun finalizeAndFlushLocked(
        markCompletedIfEligible: Boolean,
        interrupted: Boolean,
        endPositionMs: Long,
    ) {
        val current = active ?: return
        if (current.isPlayingSegmentActive) {
            accumulateSegmentDeltaLocked(current)
            current.isPlayingSegmentActive = false
        }
        current.lastPositionMs = endPositionMs.coerceAtLeast(current.lastPositionMs).coerceAtLeast(0L)
        current.endedAtMs = wallClockMs()
        if (markCompletedIfEligible && current.hasStartedPlaying && current.accumulatedListenedMs > 0L) {
            current.completed = true
            evaluatePlayThresholdLocked(current)
        }
        if (interrupted && !current.completed) {
            current.interrupted = true
        }
        maybePersistLocked(current, force = true)
        active = null
    }

    private fun maybePersistLocked(current: ActiveSession, force: Boolean) {
        if (!current.hasStartedPlaying) return
        if (current.accumulatedListenedMs < MIN_PERSISTABLE_LISTEN_MS) return

        val deltaSincePersist = current.accumulatedListenedMs - current.lastPersistedListenedMs
        val flagChanged = (current.countedAsPlay != current.lastPersistedPlayFlag) ||
            (current.completed != current.lastPersistedCompletedFlag)

        val shouldWrite = flagChanged ||
            (force && deltaSincePersist > 0L) ||
            deltaSincePersist >= CHECKPOINT_WRITE_DELTA_MS

        if (shouldWrite) {
            current.lastPersistedListenedMs = current.accumulatedListenedMs
            current.lastPersistedPlayFlag = current.countedAsPlay
            current.lastPersistedCompletedFlag = current.completed
            persistSession(current.toRecord())
        }
    }

    private fun isPositionNearCompletion(positionMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0L) return false
        return positionMs >= (durationMs * ListeningStatsConfig.COMPLETION_PERCENT) / 100L
    }

    companion object {
        const val MIN_PERSISTABLE_LISTEN_MS = 1_000L
        const val CHECKPOINT_WRITE_DELTA_MS = 15_000L
        private const val MAX_SINGLE_SEGMENT_MS = 6L * 60L * 60L * 1_000L
    }
}
