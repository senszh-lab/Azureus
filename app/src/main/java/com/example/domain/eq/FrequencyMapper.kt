package com.example.domain.eq

import com.example.domain.model.EqBandPoint
import com.example.domain.model.EqFilterType
import com.example.domain.model.ParametricFilter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Logarithmic frequency mapping, interpolation, and true biquad magnitude response evaluation.
 * Maps arbitrary N-band curves (5, 10, 15, 31, 64+ bands) to Azureus's 10-band ISO graphic EQ,
 * and computes accurate frequency response graphs from 20 Hz to 20 kHz.
 */
object FrequencyMapper {

    val AZUREUS_10_BAND_HZ = floatArrayOf(
        31.25f, 62.5f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f
    )

    val AZUREUS_10_BAND_LABELS = listOf(
        "31", "63", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"
    )

    const val MIN_VALID_FREQ_HZ = 10f
    const val MAX_VALID_FREQ_HZ = 24_000f
    const val MIN_GRAPHIC_GAIN_DB = -15f
    const val MAX_GRAPHIC_GAIN_DB = 15f
    const val MIN_PARAMETRIC_GAIN_DB = -24f
    const val MAX_PARAMETRIC_GAIN_DB = 24f
    const val MIN_PREAMP_DB = -24f
    const val MAX_PREAMP_DB = 12f
    const val MIN_Q_FACTOR = 0.1f
    const val MAX_Q_FACTOR = 20f

    /**
     * Logarithmically interpolates a gain value at [targetFreqHz] from sorted [points] in dB space.
     * Points outside the bounds clamp cleanly to the nearest endpoint (flat extension).
     */
    fun interpolateLogGainDb(points: List<EqBandPoint>, targetFreqHz: Float): Float {
        if (points.isEmpty()) return 0f
        val sorted = points.sortedBy { it.frequencyHz }
        val safeTarget = targetFreqHz.coerceIn(MIN_VALID_FREQ_HZ, MAX_VALID_FREQ_HZ)
        if (safeTarget <= sorted.first().frequencyHz) return sorted.first().gainDb
        if (safeTarget >= sorted.last().frequencyHz) return sorted.last().gainDb

        val logTarget = log10(safeTarget.toDouble())
        for (i in 0 until sorted.lastIndex) {
            val left = sorted[i]
            val right = sorted[i + 1]
            if (safeTarget in left.frequencyHz..right.frequencyHz) {
                val logLeft = log10(left.frequencyHz.coerceAtLeast(1f).toDouble())
                val logRight = log10(right.frequencyHz.coerceAtLeast(1f).toDouble())
                val span = logRight - logLeft
                if (span <= 1e-6) return (left.gainDb + right.gainDb) * 0.5f
                val t = ((logTarget - logLeft) / span).coerceIn(0.0, 1.0)
                return (left.gainDb + (right.gainDb - left.gainDb) * t).toFloat()
            }
        }
        return sorted.last().gainDb
    }

    /**
     * Maps any N-band graphic curve (5, 10, 15, 31, 64+ bands) to Azureus's 10-band graphic EQ
     * using logarithmic frequency interpolation.
     */
    fun mapToAzureus10Band(points: List<EqBandPoint>): List<Float> {
        if (points.isEmpty()) return List(10) { 0f }
        // Merge duplicate frequencies by averaging
        val deduped = points
            .filter { it.frequencyHz.isFinite() && it.gainDb.isFinite() && it.frequencyHz > 0f }
            .groupBy { it.frequencyHz }
            .map { (freq, group) ->
                EqBandPoint(freq, group.map { it.gainDb }.average().toFloat())
            }
            .sortedBy { it.frequencyHz }
        if (deduped.isEmpty()) return List(10) { 0f }

        return AZUREUS_10_BAND_HZ.map { centerHz ->
            interpolateLogGainDb(deduped, centerHz)
                .coerceIn(MIN_GRAPHIC_GAIN_DB, MAX_GRAPHIC_GAIN_DB)
        }
    }

    /**
     * Explicitly converts parametric EQ filters to Azureus's 10-band graphic EQ by sampling
     * the exact combined biquad magnitude response at each octave band center.
     */
    fun convertParametricToGraphic10(
        filters: List<ParametricFilter>,
        sampleRateHz: Double = 48_000.0,
    ): List<Float> {
        val active = filters.filter { it.enabled }
        if (active.isEmpty()) return List(10) { 0f }
        return AZUREUS_10_BAND_HZ.map { freq ->
            evaluateParametricResponseDb(active, freq.toDouble(), sampleRateHz)
                .coerceIn(MIN_GRAPHIC_GAIN_DB, MAX_GRAPHIC_GAIN_DB)
        }
    }

    /**
     * Generates log-spaced frequency response curve points from 20 Hz to 20 kHz
     * for graphic EQ previews and graphs.
     */
    fun buildGraphicResponseCurve(
        points: List<EqBandPoint>,
        preampDb: Float = 0f,
        curveSteps: Int = 72,
    ): List<EqBandPoint> {
        if (points.isEmpty()) {
            return logFrequencies(curveSteps).map { EqBandPoint(it, preampDb) }
        }
        val sorted = points.sortedBy { it.frequencyHz }
        return logFrequencies(curveSteps).map { freq ->
            val gain = interpolateLogGainDb(sorted, freq) + preampDb
            EqBandPoint(freq, gain.coerceIn(-30f, 30f))
        }
    }

    fun buildGraphic10ResponseCurve(
        bands10: List<Float>,
        preampDb: Float = 0f,
        curveSteps: Int = 72,
    ): List<EqBandPoint> {
        val pts = AZUREUS_10_BAND_HZ.mapIndexed { idx, hz ->
            EqBandPoint(hz, bands10.getOrElse(idx) { 0f })
        }
        return buildGraphicResponseCurve(pts, preampDb, curveSteps)
    }

    /**
     * Generates log-spaced frequency response curve points from 20 Hz to 20 kHz
     * using exact biquad transfer function magnitude evaluation for parametric filters.
     */
    fun buildParametricResponseCurve(
        filters: List<ParametricFilter>,
        preampDb: Float = 0f,
        sampleRateHz: Double = 48_000.0,
        curveSteps: Int = 72,
    ): List<EqBandPoint> {
        val active = filters.filter { it.enabled }
        return logFrequencies(curveSteps).map { freq ->
            val response = evaluateParametricResponseDb(active, freq.toDouble(), sampleRateHz) + preampDb
            EqBandPoint(freq, response.coerceIn(-30f, 30f))
        }
    }

    /**
     * Evaluates the combined dB magnitude response of [filters] at [frequencyHz]
     * using RBJ Audio EQ Cookbook biquad coefficients.
     */
    fun evaluateParametricResponseDb(
        filters: List<ParametricFilter>,
        frequencyHz: Double,
        sampleRateHz: Double = 48_000.0,
    ): Float {
        if (filters.isEmpty()) return 0f
        var totalDb = 0.0
        val w = 2.0 * PI * frequencyHz / sampleRateHz
        val cosW = cos(w)
        val sinW = sin(w)
        val cos2W = cos(2.0 * w)
        val sin2W = sin(2.0 * w)

        for (filter in filters) {
            if (!filter.enabled) continue
            val coeffs = computeBiquadCoefficients(filter, sampleRateHz) ?: continue
            val numRe = coeffs.b0 + coeffs.b1 * cosW + coeffs.b2 * cos2W
            val numIm = -(coeffs.b1 * sinW + coeffs.b2 * sin2W)
            val denRe = 1.0 + coeffs.a1 * cosW + coeffs.a2 * cos2W
            val denIm = -(coeffs.a1 * sinW + coeffs.a2 * sin2W)

            val numMagSq = numRe * numRe + numIm * numIm
            val denMagSq = max(denRe * denRe + denIm * denIm, 1e-18)
            val mag = sqrt(numMagSq / denMagSq)
            val db = 20.0 * log10(max(mag, 1e-9))
            if (db.isFinite()) totalDb += db
        }
        return totalDb.toFloat()
    }

    data class BiquadCoefficients(
        val b0: Double,
        val b1: Double,
        val b2: Double,
        val a1: Double,
        val a2: Double,
    )

    /**
     * Computes normalized RBJ Audio EQ Cookbook biquad coefficients (a0 divided out).
     */
    fun computeBiquadCoefficients(
        filter: ParametricFilter,
        sampleRateHz: Double,
    ): BiquadCoefficients? {
        if (sampleRateHz <= 0.0) return null
        val nyquist = sampleRateHz * 0.49
        val freq = filter.frequencyHz.toDouble().coerceIn(MIN_VALID_FREQ_HZ.toDouble(), nyquist)
        val q = filter.qFactor.toDouble().coerceIn(MIN_Q_FACTOR.toDouble(), MAX_Q_FACTOR.toDouble())
        val gainDb = filter.gainDb.toDouble().coerceIn(MIN_PARAMETRIC_GAIN_DB.toDouble(), MAX_PARAMETRIC_GAIN_DB.toDouble())

        val w0 = 2.0 * PI * freq / sampleRateHz
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q)
        val a = 10.0.pow(gainDb / 40.0)

        val b0: Double
        val b1: Double
        val b2: Double
        val a0: Double
        val a1: Double
        val a2: Double

        when (filter.type) {
            EqFilterType.PEAKING -> {
                b0 = 1.0 + alpha * a
                b1 = -2.0 * cosW0
                b2 = 1.0 - alpha * a
                a0 = 1.0 + alpha / a
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha / a
            }
            EqFilterType.LOW_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)
                b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
                b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)
                a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
                a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
                a2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha
            }
            EqFilterType.HIGH_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)
                b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
                b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)
                a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
                a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
                a2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha
            }
            EqFilterType.LOW_PASS -> {
                b0 = (1.0 - cosW0) / 2.0
                b1 = 1.0 - cosW0
                b2 = (1.0 - cosW0) / 2.0
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }
            EqFilterType.HIGH_PASS -> {
                b0 = (1.0 + cosW0) / 2.0
                b1 = -(1.0 + cosW0)
                b2 = (1.0 + cosW0) / 2.0
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }
            EqFilterType.NOTCH -> {
                b0 = 1.0
                b1 = -2.0 * cosW0
                b2 = 1.0
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }
            EqFilterType.BAND_PASS -> {
                b0 = alpha
                b1 = 0.0
                b2 = -alpha
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }
        }

        if (a0 == 0.0 || !a0.isFinite()) return null
        return BiquadCoefficients(
            b0 = b0 / a0,
            b1 = b1 / a0,
            b2 = b2 / a0,
            a1 = a1 / a0,
            a2 = a2 / a0,
        )
    }

    /**
     * Suggests a safe negative preamp (headroom) in dB to prevent digital clipping
     * when peak boost exceeds 0 dB.
     */
    fun suggestPreampDb(maxBoostDb: Float): Float {
        if (maxBoostDb <= 0f) return 0f
        return (-maxBoostDb).coerceIn(MIN_PREAMP_DB, 0f)
    }

    private fun logFrequencies(steps: Int, minHz: Double = 20.0, maxHz: Double = 20_000.0): List<Float> {
        val count = steps.coerceAtLeast(8)
        val logMin = log10(minHz)
        val logMax = log10(maxHz)
        return List(count) { i ->
            val t = i.toDouble() / (count - 1).toDouble()
            10.0.pow(logMin + (logMax - logMin) * t).toFloat()
        }
    }
}
