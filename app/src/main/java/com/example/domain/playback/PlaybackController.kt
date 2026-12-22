package com.example.domain.playback

import com.example.domain.model.AdvancedAudioSettings
import com.example.domain.model.OutputAudioInfo
import com.example.domain.model.PlaybackError
import com.example.domain.model.RepeatMode
import com.example.domain.model.ReplayGainMode
import com.example.domain.model.SleepTimerMode
import com.example.domain.model.SleepTimerState
import com.example.domain.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PlaybackState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val sourceLabel: String = "Library",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val outputAudioInfo: OutputAudioInfo = OutputAudioInfo(),
    val advancedAudioSettings: AdvancedAudioSettings = AdvancedAudioSettings(),
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val error: PlaybackError? = null,
) {
    val effectiveDurationMs: Long
        get() = durationMs.takeIf { it > 0L } ?: (currentTrack?.durationMs ?: 0L)

    val progressFraction: Float
        get() {
            val dur = effectiveDurationMs
            if (dur <= 0L) return 0f
            return (positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
        }
}

/**
 * Abstraction layer for Azureus audio playback backed by Media3 / ExoPlayer in Step 03.
 */
interface PlaybackController {
    val state: StateFlow<PlaybackState>

    fun selectTrack(track: Track, queue: List<Track>, sourceLabel: String, startPlaying: Boolean = true)
    fun togglePlayPause()
    fun skipNext()
    fun skipPrevious()
    fun seekToFraction(fraction: Float)
    fun seekToMs(positionMs: Long)
    fun toggleShuffle()
    fun cycleRepeatMode()
    fun playNext(track: Track)
    fun addToQueue(track: Track)
    fun removeFromQueue(index: Int)
    fun clearQueue()
    fun moveQueueItem(fromIndex: Int, toIndex: Int)
    fun dismissError()
    fun updateTrackSnapshot(updatedTrack: Track)
    fun syncWithLibrary(tracks: List<Track>)
    // Step 04 Advanced Audio controls
    fun setGaplessEnabled(enabled: Boolean) {}
    fun setCrossfadeEnabled(enabled: Boolean) {}
    fun setCrossfadeDurationSec(seconds: Int) {}
    fun setReplayGainMode(mode: ReplayGainMode) {}
    fun setPlaybackSpeed(speed: Float) {}
    fun startSleepTimer(durationMs: Long) {}
    fun startSleepTimerEndOfTrack() {}
    fun cancelSleepTimer() {}
    fun release() {}
}

class PreviewPlaybackController(
    initialTrack: Track? = null,
    initialQueue: List<Track> = emptyList(),
) : PlaybackController {

    private val _state = MutableStateFlow(
        PlaybackState(
            currentTrack = initialTrack,
            queue = initialQueue,
            sourceLabel = initialTrack?.albumTitle ?: "Library",
            isPlaying = false,
            positionMs = 0L,
            durationMs = initialTrack?.durationMs ?: 0L,
            shuffleEnabled = false,
            repeatMode = RepeatMode.OFF,
        )
    )
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    override fun selectTrack(
        track: Track,
        queue: List<Track>,
        sourceLabel: String,
        startPlaying: Boolean,
    ) {
        _state.update {
            it.copy(
                currentTrack = track,
                queue = queue.ifEmpty { listOf(track) },
                sourceLabel = sourceLabel,
                isPlaying = startPlaying,
                positionMs = 0L,
                durationMs = track.durationMs,
                error = null,
            )
        }
    }

    override fun togglePlayPause() {
        _state.update { current ->
            if (current.currentTrack == null) current else current.copy(isPlaying = !current.isPlaying)
        }
    }

    override fun skipNext() {
        _state.update { current ->
            val list = current.queue
            if (list.isEmpty()) return@update current
            val idx = list.indexOfFirst { it.id == current.currentTrack?.id }
            val nextIdx = if (current.shuffleEnabled && list.size > 1) {
                (idx + 2) % list.size
            } else {
                if (idx == -1) 0 else (idx + 1) % list.size
            }
            val nextTrack = list[nextIdx]
            current.copy(currentTrack = nextTrack, positionMs = 0L, durationMs = nextTrack.durationMs, error = null)
        }
    }

    override fun skipPrevious() {
        _state.update { current ->
            val list = current.queue
            if (list.isEmpty()) return@update current
            if (current.positionMs > 4_000L) {
                return@update current.copy(positionMs = 0L)
            }
            val idx = list.indexOfFirst { it.id == current.currentTrack?.id }
            val prevIdx = if (idx <= 0) list.lastIndex else idx - 1
            val prevTrack = list[prevIdx]
            current.copy(currentTrack = prevTrack, positionMs = 0L, durationMs = prevTrack.durationMs, error = null)
        }
    }

    override fun seekToFraction(fraction: Float) {
        _state.update { current ->
            val duration = current.effectiveDurationMs
            if (duration <= 0L) return@update current
            val clamped = fraction.coerceIn(0f, 1f)
            current.copy(positionMs = (duration * clamped).toLong())
        }
    }

    override fun seekToMs(positionMs: Long) {
        _state.update { current ->
            val duration = current.effectiveDurationMs
            val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
            current.copy(positionMs = clamped)
        }
    }

    override fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    override fun cycleRepeatMode() {
        _state.update { current ->
            val next = when (current.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            current.copy(repeatMode = next)
        }
    }

    override fun playNext(track: Track) {
        _state.update { current ->
            if (current.queue.isEmpty() || current.currentTrack == null) {
                return@update current.copy(
                    currentTrack = track,
                    queue = listOf(track),
                    durationMs = track.durationMs,
                    positionMs = 0L,
                )
            }
            val mutable = current.queue.toMutableList()
            val curIdx = mutable.indexOfFirst { it.id == current.currentTrack.id }.coerceAtLeast(0)
            val insertAt = (curIdx + 1).coerceAtMost(mutable.size)
            mutable.add(insertAt, track)
            current.copy(queue = mutable)
        }
    }

    override fun addToQueue(track: Track) {
        _state.update { current ->
            if (current.queue.isEmpty() || current.currentTrack == null) {
                current.copy(
                    currentTrack = track,
                    queue = listOf(track),
                    durationMs = track.durationMs,
                    positionMs = 0L,
                )
            } else {
                current.copy(queue = current.queue + track)
            }
        }
    }

    override fun removeFromQueue(index: Int) {
        _state.update { current ->
            if (index !in current.queue.indices) return@update current
            val removed = current.queue[index]
            val updated = current.queue.toMutableList().apply { removeAt(index) }
            if (updated.isEmpty()) {
                return@update current.copy(
                    currentTrack = null,
                    queue = emptyList(),
                    isPlaying = false,
                    positionMs = 0L,
                    durationMs = 0L,
                )
            }
            if (removed.id == current.currentTrack?.id) {
                val nextIdx = index.coerceAtMost(updated.lastIndex)
                val nextTrack = updated[nextIdx]
                current.copy(
                    currentTrack = nextTrack,
                    queue = updated,
                    positionMs = 0L,
                    durationMs = nextTrack.durationMs,
                )
            } else {
                current.copy(queue = updated)
            }
        }
    }

    override fun clearQueue() {
        _state.update { current ->
            current.copy(
                currentTrack = null,
                queue = emptyList(),
                isPlaying = false,
                positionMs = 0L,
                durationMs = 0L,
                error = null,
            )
        }
    }

    override fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        _state.update { current ->
            if (fromIndex !in current.queue.indices || toIndex !in current.queue.indices || fromIndex == toIndex) {
                return@update current
            }
            val mutable = current.queue.toMutableList()
            val moved = mutable.removeAt(fromIndex)
            mutable.add(toIndex, moved)
            current.copy(queue = mutable)
        }
    }

    override fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    override fun updateTrackSnapshot(updatedTrack: Track) {
        _state.update { current ->
            val updatedQueue = current.queue.map { if (it.id == updatedTrack.id) updatedTrack else it }
            val updatedCurrent = if (current.currentTrack?.id == updatedTrack.id) updatedTrack else current.currentTrack
            current.copy(currentTrack = updatedCurrent, queue = updatedQueue)
        }
    }

    override fun syncWithLibrary(tracks: List<Track>) {
        _state.update { current ->
            val byId = tracks.associateBy { it.id }
            val refreshedQueue = current.queue.mapNotNull { byId[it.id] }
            val currentTrack = current.currentTrack?.let { byId[it.id] }
            if (currentTrack != null) {
                current.copy(currentTrack = currentTrack, queue = refreshedQueue.ifEmpty { tracks })
            } else {
                val fallback = tracks.firstOrNull()
                current.copy(
                    currentTrack = fallback,
                    queue = tracks,
                    sourceLabel = fallback?.albumTitle ?: "Library",
                    isPlaying = false,
                    positionMs = 0L,
                    durationMs = fallback?.durationMs ?: 0L,
                )
            }
        }
    }

    override fun setGaplessEnabled(enabled: Boolean) {
        _state.update {
            it.copy(advancedAudioSettings = it.advancedAudioSettings.copy(gaplessEnabled = enabled))
        }
    }

    override fun setCrossfadeEnabled(enabled: Boolean) {
        _state.update {
            it.copy(advancedAudioSettings = it.advancedAudioSettings.copy(crossfadeEnabled = enabled))
        }
    }

    override fun setCrossfadeDurationSec(seconds: Int) {
        val clamped = AdvancedAudioSettings.clampCrossfadeSec(seconds)
        _state.update {
            it.copy(advancedAudioSettings = it.advancedAudioSettings.copy(crossfadeDurationSec = clamped))
        }
    }

    override fun setReplayGainMode(mode: ReplayGainMode) {
        _state.update {
            it.copy(advancedAudioSettings = it.advancedAudioSettings.copy(replayGainMode = mode))
        }
    }

    override fun setPlaybackSpeed(speed: Float) {
        val clamped = AdvancedAudioSettings.clampSpeed(speed)
        _state.update {
            it.copy(advancedAudioSettings = it.advancedAudioSettings.copy(playbackSpeed = clamped))
        }
    }

    override fun startSleepTimer(durationMs: Long) {
        val safe = durationMs.coerceAtLeast(1_000L)
        _state.update {
            it.copy(sleepTimer = SleepTimerState(SleepTimerMode.DURATION, safe, safe))
        }
    }

    override fun startSleepTimerEndOfTrack() {
        _state.update {
            it.copy(sleepTimer = SleepTimerState(SleepTimerMode.END_OF_TRACK))
        }
    }

    override fun cancelSleepTimer() {
        _state.update { it.copy(sleepTimer = SleepTimerState()) }
    }
}
