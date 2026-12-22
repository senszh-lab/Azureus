package com.example.playback

import androidx.annotation.OptIn
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.domain.model.ReplayGainInfo
import com.example.domain.model.ReplayGainMode

/**
 * Reserved modular DSP stage slots for future audio processing features.
 * None of the equalizer or effects stages perform processing in Step 04.
 */
enum class AudioStageSlot(val id: String, val displayName: String) {
    PREAMP("preamp", "Preamp"),
    GRAPHIC_EQ("graphic_eq", "Custom Equalizer"),
    PARAMETRIC_EQ("parametric_eq", "Parametric Equalizer"),
    AUDIO_EFFECTS("audio_effects", "Audio Effects"),
}

@OptIn(UnstableApi::class)
interface AudioProcessingStage {
    val slot: AudioStageSlot?
        get() = null
    val id: String
    val displayName: String
    val isEnabled: Boolean
    fun createProcessor(): AudioProcessor?
}

/**
 * Placeholder stage descriptor keeping the pipeline modular without altering PCM output.
 */
@OptIn(UnstableApi::class)
class PlaceholderAudioStage(
    override val slot: AudioStageSlot,
    override val isEnabled: Boolean = false,
) : AudioProcessingStage {
    override val id: String = slot.id
    override val displayName: String = slot.displayName
    override fun createProcessor(): AudioProcessor? = null
}

/**
 * Modular audio processing pipeline prepared for future Custom EQ, Parametric EQ,
 * Preamp, and Audio Effects integration.
 *
 * In Step 04, all DSP stages remain bypassed by default; only non-destructive
 * ReplayGain level scaling is applied when explicitly enabled by the user.
 */
@OptIn(UnstableApi::class)
class AudioProcessingPipeline(
    val stages: List<AudioProcessingStage> = emptyList(),
) {
    val isAnyStageActive: Boolean
        get() = stages.any { it.isEnabled && it.createProcessor() != null }

    val registeredSlots: List<AudioStageSlot>
        get() = stages.mapNotNull { it.slot }

    val statusLabel: String
        get() = if (isAnyStageActive) "Active" else "Bypassed (Off)"

    fun activeProcessors(): Array<AudioProcessor> =
        stages
            .filter { it.isEnabled }
            .mapNotNull { it.createProcessor() }
            .toTypedArray()

    companion object {
        fun defaultModular(): AudioProcessingPipeline = AudioProcessingPipeline(
            stages = AudioStageSlot.entries.map { slot ->
                PlaceholderAudioStage(slot = slot, isEnabled = false)
            }
        )

        /**
         * Combines peak-limited ReplayGain gain with an optional crossfade multiplier (0f..1f)
         * and clamps safely to Android player volume bounds (0f..1f) to prevent clipping.
         */
        fun computeOutputGain(
            replayGain: ReplayGainInfo,
            mode: ReplayGainMode,
            fadeMultiplier: Float = 1.0f,
        ): Float {
            val rgGain = replayGain.safeLinearGainFor(mode)
            val safeFade = fadeMultiplier.coerceIn(0f, 1f)
            return (rgGain * safeFade).coerceIn(0f, 1f)
        }
    }
}
