package com.example.playback

import com.example.domain.model.AdvancedAudioSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class CrossfadeGains(
    val outgoing: Float,
    val incoming: Float,
)

/**
 * Pure equal-power crossfade helper and coroutine fade controller.
 * Avoids sudden volume jumps using cosine/sine power curves.
 * Strictly bypassed when crossfade is disabled so gapless playback stays untouched.
 */
class CrossfadeController(
    private val scope: CoroutineScope,
    private val stepIntervalMs: Long = 40L,
) {
    private var fadeJob: Job? = null

    val isCrossfading: Boolean
        get() = fadeJob?.isActive == true

    fun startFade(
        durationSec: Int,
        onUpdate: (CrossfadeGains) -> Unit,
        onComplete: () -> Unit,
    ) {
        cancel()
        val totalDurationMs = AdvancedAudioSettings.clampCrossfadeSec(durationSec) * 1_000L
        val steps = (totalDurationMs / stepIntervalMs).coerceAtLeast(1L)

        fadeJob = scope.launch {
            for (step in 0..steps) {
                if (!isActive) return@launch
                val progress = step.toFloat() / steps.toFloat()
                onUpdate(computeEqualPowerGains(progress))
                if (step < steps) {
                    delay(stepIntervalMs)
                }
            }
            onComplete()
        }
    }

    fun cancel() {
        fadeJob?.cancel()
        fadeJob = null
    }

    companion object {
        /**
         * Equal-power crossfade curve:
         * - At progress 0.0 -> (1.0, 0.0)
         * - At progress 0.5 -> (~0.707, ~0.707)
         * - At progress 1.0 -> (0.0, 1.0)
         */
        fun computeEqualPowerGains(progress: Float): CrossfadeGains {
            val clamped = progress.coerceIn(0f, 1f).toDouble()
            val angle = clamped * (PI / 2.0)
            return CrossfadeGains(
                outgoing = cos(angle).toFloat().coerceIn(0f, 1f),
                incoming = sin(angle).toFloat().coerceIn(0f, 1f),
            )
        }

        /**
         * Determines whether a crossfade transition should begin now.
         * Never triggers when crossfade is disabled, repeat-one is active, no next item exists,
         * or the track is too short to safely overlap.
         */
        fun shouldTriggerCrossfade(
            crossfadeEnabled: Boolean,
            crossfadeDurationSec: Int,
            remainingMs: Long,
            totalDurationMs: Long,
            hasNextItem: Boolean,
            isRepeatOne: Boolean,
        ): Boolean {
            if (!crossfadeEnabled || !hasNextItem || isRepeatOne) return false
            if (totalDurationMs <= 0L || remainingMs <= 0L) return false
            val fadeMs = AdvancedAudioSettings.clampCrossfadeSec(crossfadeDurationSec) * 1_000L
            // Require track to be at least 1.5x the crossfade window to avoid instant double-fade
            if (totalDurationMs < (fadeMs * 3L) / 2L) return false
            return remainingMs in 1L..fadeMs
        }
    }
}
