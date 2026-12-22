package com.example.playback

import android.os.SystemClock
import com.example.domain.model.SleepTimerMode
import com.example.domain.model.SleepTimerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Coroutine sleep timer designed to run inside [AzureusPlaybackService] so countdowns
 * keep ticking accurately during background playback and screen-off states.
 */
class SleepTimerManager(
    private val scope: CoroutineScope,
    private val onTimerExpired: () -> Unit,
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val tickIntervalMs: Long = 1_000L,
) {
    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private var timerJob: Job? = null

    fun startDuration(durationMs: Long) {
        cancel()
        val safeDuration = durationMs.coerceAtLeast(1_000L)
        val endTimeMs = clockMs() + safeDuration
        _state.value = SleepTimerState(
            mode = SleepTimerMode.DURATION,
            totalDurationMs = safeDuration,
            remainingMs = safeDuration,
        )

        timerJob = scope.launch {
            while (isActive) {
                val remaining = (endTimeMs - clockMs()).coerceAtLeast(0L)
                _state.value = SleepTimerState(
                    mode = SleepTimerMode.DURATION,
                    totalDurationMs = safeDuration,
                    remainingMs = remaining,
                )
                if (remaining <= 0L) {
                    _state.value = SleepTimerState()
                    onTimerExpired()
                    break
                }
                delay(minOf(tickIntervalMs, remaining))
            }
        }
    }

    fun startEndOfTrack() {
        cancel()
        _state.value = SleepTimerState(
            mode = SleepTimerMode.END_OF_TRACK,
            totalDurationMs = 0L,
            remainingMs = 0L,
        )
    }

    /**
     * Called when the active track finishes or naturally transitions to the next item.
     * Returns true if the timer triggered playback pause.
     */
    fun onTrackTransitionedOrEnded(): Boolean {
        if (_state.value.mode == SleepTimerMode.END_OF_TRACK) {
            _state.value = SleepTimerState()
            onTimerExpired()
            return true
        }
        return false
    }

    fun cancel() {
        timerJob?.cancel()
        timerJob = null
        _state.value = SleepTimerState()
    }
}
