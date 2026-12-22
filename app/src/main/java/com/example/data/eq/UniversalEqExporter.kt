package com.example.data.eq

import com.example.domain.eq.FrequencyMapper
import com.example.domain.model.EqExportFormat
import com.example.domain.model.EqMode
import com.example.domain.model.EqPreset
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Exports Azureus Graphic EQ and Parametric EQ presets into:
 * - Azureus JSON (full lossless round-trip)
 * - Generic EQ CSV (clean tabular columns)
 * - Equalizer APO GraphicEQ TXT (universal compatibility)
 */
object UniversalEqExporter {

    fun export(preset: EqPreset, format: EqExportFormat): String = when (format) {
        EqExportFormat.AZUREUS_JSON -> exportAzureusJson(preset)
        EqExportFormat.GENERIC_CSV -> exportGenericCsv(preset)
        EqExportFormat.EQUALIZER_APO_GRAPHIC_EQ -> exportEqualizerApoGraphicEq(preset)
    }

    fun suggestedFileName(preset: EqPreset, format: EqExportFormat): String {
        val safeBase = preset.name
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_')
            .ifBlank { "azureus_preset" }
            .take(48)
        return "$safeBase.${format.extension}"
    }

    private fun exportAzureusJson(preset: EqPreset): String {
        val root = JSONObject().apply {
            put("format", "azureus_eq")
            put("version", 1)
            put("name", preset.name)
            put("mode", preset.mode.name)
            put("preampDb", round2(preset.preampDb))
            put("sourceApp", preset.sourceApp ?: "Azureus")
            put("sourceFormat", preset.sourceFormat?.name ?: "AZUREUS_JSON")

            val bandsArr = JSONArray()
            preset.normalizedBands10.forEach { bandsArr.put(round2(it)) }
            put("graphicBands10", bandsArr)

            val filtersArr = JSONArray()
            preset.parametricFilters.forEach { filter ->
                filtersArr.put(
                    JSONObject().apply {
                        put("id", filter.id)
                        put("frequencyHz", round2(filter.frequencyHz))
                        put("gainDb", round2(filter.gainDb))
                        put("qFactor", round3(filter.qFactor))
                        put("type", filter.type.name)
                        put("enabled", filter.enabled)
                    }
                )
            }
            put("parametricFilters", filtersArr)
            if (preset.originalConfigRaw != null) {
                put("originalBandCount", preset.originalBandCount)
            }
        }
        return root.toString(2)
    }

    private fun exportGenericCsv(preset: EqPreset): String = buildString {
        appendLine("# Name: ${preset.name}")
        appendLine("# Mode: ${preset.mode.name}")
        appendLine("# Preamp: ${String.format(Locale.US, "%.2f", preset.preampDb)} dB")
        if (preset.mode == EqMode.PARAMETRIC && preset.parametricFilters.isNotEmpty()) {
            appendLine("Frequency,Gain,Q,Type")
            preset.parametricFilters.filter { it.enabled }.forEach { f ->
                appendLine(
                    String.format(
                        Locale.US,
                        "%.2f,%.2f,%.3f,%s",
                        f.frequencyHz,
                        f.gainDb,
                        f.qFactor,
                        f.type.shortCode,
                    )
                )
            }
        } else {
            appendLine("Frequency,Gain")
            FrequencyMapper.AZUREUS_10_BAND_HZ.forEachIndexed { idx, freq ->
                val gain = preset.normalizedBands10[idx]
                appendLine(String.format(Locale.US, "%.2f,%.2f", freq, gain))
            }
        }
    }

    private fun exportEqualizerApoGraphicEq(preset: EqPreset): String = buildString {
        appendLine("# Exported from Azureus — ${preset.name}")
        appendLine("Preamp: ${String.format(Locale.US, "%.2f", preset.preampDb)} dB")
        val pairs = if (preset.mode == EqMode.PARAMETRIC && preset.parametricFilters.isNotEmpty()) {
            appendLine("# Parametric response evaluated across 31 logarithmic bands")
            val curve = FrequencyMapper.buildParametricResponseCurve(
                filters = preset.parametricFilters,
                preampDb = 0f,
                curveSteps = 31,
            )
            curve.map { pt ->
                String.format(Locale.US, "%.1f %.2f", pt.frequencyHz, pt.gainDb.coerceIn(-15f, 15f))
            }
        } else {
            FrequencyMapper.AZUREUS_10_BAND_HZ.mapIndexed { idx, freq ->
                String.format(Locale.US, "%.2f %.2f", freq, preset.normalizedBands10[idx])
            }
        }
        append("GraphicEQ: ")
        append(pairs.joinToString("; "))
        appendLine()
    }

    private fun round2(v: Float): Double = kotlin.math.round(v * 100.0) / 100.0
    private fun round3(v: Float): Double = kotlin.math.round(v * 1000.0) / 1000.0
}
