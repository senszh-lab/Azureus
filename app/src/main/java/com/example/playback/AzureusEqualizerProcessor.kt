package com.example.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.domain.eq.FrequencyMapper
import com.example.domain.model.EqFilterType
import com.example.domain.model.EqMode
import com.example.domain.model.EqualizerState
import com.example.domain.model.ParametricFilter
import java.nio.ByteBuffer
import kotlin.math.pow

/**
 * Real-time Media3 [AudioProcessor] applying Azureus Preamp + 10-band Graphic EQ
 * or arbitrary Parametric EQ biquad filters to PCM 16-bit audio.
 *
 * When [EqualizerState.isEnabled] is false, PCM buffers pass through completely untouched.
 */
@OptIn(UnstableApi::class)
class AzureusEqualizerProcessor : BaseAudioProcessor() {

    @Volatile
    private var currentState: EqualizerState = EqualizerState()

    private var lastAppliedState: EqualizerState? = null
    private var lastConfiguredSampleRateHz: Int = -1
    private var lastConfiguredChannels: Int = -1

    private var activePreampLinear: Double = 1.0
    private var activeFilters: List<FrequencyMapper.BiquadCoefficients> = emptyList()
    private var z1: Array<DoubleArray> = emptyArray()
    private var z2: Array<DoubleArray> = emptyArray()

    fun updateState(state: EqualizerState) {
        currentState = state
    }

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat,
    ): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount <= 0) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        lastAppliedState = null
        return inputAudioFormat
    }

    override fun onFlush() {
        resetDelayLines()
        lastAppliedState = null
    }

    override fun onReset() {
        z1 = emptyArray()
        z2 = emptyArray()
        activeFilters = emptyList()
        lastAppliedState = null
        lastConfiguredSampleRateHz = -1
        lastConfiguredChannels = -1
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val snapshot = currentState
        if (!snapshot.isEnabled) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val sampleRate = inputAudioFormat.sampleRate
        val channels = inputAudioFormat.channelCount
        if (snapshot !== lastAppliedState ||
            sampleRate != lastConfiguredSampleRateHz ||
            channels != lastConfiguredChannels
        ) {
            rebuildCoefficients(snapshot, sampleRate.toDouble(), channels)
            lastAppliedState = snapshot
            lastConfiguredSampleRateHz = sampleRate
            lastConfiguredChannels = channels
        }

        val filters = activeFilters
        val preamp = activePreampLinear
        if (filters.isEmpty() && kotlin.math.abs(preamp - 1.0) < 1e-4) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val out = replaceOutputBuffer(remaining)
        val filterCount = filters.size

        while (inputBuffer.remaining() >= channels * 2) {
            for (ch in 0 until channels) {
                var sample = (inputBuffer.short.toDouble() / 32768.0) * preamp
                for (f in 0 until filterCount) {
                    val c = filters[f]
                    val d1 = z1[f][ch]
                    val d2 = z2[f][ch]
                    // Direct Form II Transposed
                    val y = c.b0 * sample + d1
                    z1[f][ch] = c.b1 * sample - c.a1 * y + d2
                    z2[f][ch] = c.b2 * sample - c.a2 * y
                    sample = y
                }
                // Safe clipping guard for 16-bit PCM output
                val clamped = (sample * 32767.0).coerceIn(-32768.0, 32767.0).toInt().toShort()
                out.putShort(clamped)
            }
        }
        out.flip()
    }

    private fun rebuildCoefficients(state: EqualizerState, sampleRateHz: Double, channels: Int) {
        if (sampleRateHz <= 0.0 || channels <= 0) {
            activeFilters = emptyList()
            z1 = emptyArray()
            z2 = emptyArray()
            return
        }
        activePreampLinear = 10.0.pow(
            state.preampDb.coerceIn(FrequencyMapper.MIN_PREAMP_DB, FrequencyMapper.MAX_PREAMP_DB).toDouble() / 20.0
        )

        val filterDefs = when (state.mode) {
            EqMode.GRAPHIC -> {
                val bands = state.normalizedBands10
                FrequencyMapper.AZUREUS_10_BAND_HZ.toList().mapIndexedNotNull { idx, hz ->
                    val gain = bands[idx]
                    if (kotlin.math.abs(gain) < 0.01f) null
                    else ParametricFilter(
                        id = "g_$idx",
                        frequencyHz = hz,
                        gainDb = gain,
                        qFactor = 1.41f,
                        type = EqFilterType.PEAKING,
                        enabled = true,
                    )
                }
            }
            EqMode.PARAMETRIC -> state.parametricFilters.filter { filter ->
                filter.enabled && (!filter.type.usesGain || kotlin.math.abs(filter.gainDb) >= 0.01f)
            }
        }

        val coeffs = filterDefs.mapNotNull { FrequencyMapper.computeBiquadCoefficients(it, sampleRateHz) }
        val structureChanged = coeffs.size != activeFilters.size || z1.isEmpty() || z1[0].size != channels
        activeFilters = coeffs
        if (structureChanged) {
            z1 = Array(coeffs.size) { DoubleArray(channels) }
            z2 = Array(coeffs.size) { DoubleArray(channels) }
        }
    }

    private fun resetDelayLines() {
        for (i in z1.indices) {
            z1[i].fill(0.0)
            z2[i].fill(0.0)
        }
    }
}

/**
 * [AudioProcessingStage] wrapper plugging [AzureusEqualizerProcessor] into [AudioProcessingPipeline].
 */
@OptIn(UnstableApi::class)
class EqualizerProcessingStage(
    val processor: AzureusEqualizerProcessor,
    override val slot: AudioStageSlot = AudioStageSlot.GRAPHIC_EQ,
) : AudioProcessingStage {
    @Volatile
    override var isEnabled: Boolean = false
    override val id: String = slot.id
    override val displayName: String = slot.displayName
    override fun createProcessor(): AudioProcessor = processor
}
