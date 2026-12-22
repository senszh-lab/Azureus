package com.example.data.eq.parsers

import com.example.data.eq.EqParsingUtils
import com.example.domain.eq.FrequencyMapper
import com.example.domain.model.EqBandPoint
import com.example.domain.model.EqFilterType
import com.example.domain.model.EqImportResult
import com.example.domain.model.EqSourceFormat
import com.example.domain.model.ParametricFilter
import org.json.JSONArray
import org.json.JSONObject

/**
 * Dedicated parser for Poweramp Equalizer JSON preset exports (both parametric & graphic).
 * Handles Poweramp's array or single-object export schemas with `name`, `preamp`, `parametric`,
 * and `bands` containing `{type, frequency, q, gain, channels}`.
 */
object PowerampEqParser {

    fun matches(trimmedText: String): Boolean {
        if (!trimmedText.startsWith("{") && !trimmedText.startsWith("[")) return false
        val lower = trimmedText.lowercase()
        val isAzureus = lower.contains("\"format\":\"azureus") || lower.contains("\"format\": \"azureus") ||
            lower.contains("azureus_eq")
        if (isAzureus) return false
        return lower.contains("\"bands\"") && (
            lower.contains("\"parametric\"") ||
                lower.contains("\"poweramp\"") ||
                lower.contains("\"frequency\"") && lower.contains("\"q\"") && lower.contains("\"type\"")
            )
    }

    fun parse(text: String, fileName: String? = null): EqImportResult {
        val warnings = mutableListOf<String>()
        val rootObj: JSONObject = try {
            val trimmed = text.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                if (arr.length() == 0) {
                    return EqImportResult.Error(
                        title = "Empty Poweramp Export",
                        message = "The JSON array contains no presets.",
                        sourceFormat = EqSourceFormat.POWERAMP_EQ,
                    )
                }
                if (arr.length() > 1) {
                    warnings.add("File contains ${arr.length()} presets; previewing the first preset.")
                }
                arr.getJSONObject(0)
            } else {
                JSONObject(trimmed)
            }
        } catch (e: Exception) {
            return EqImportResult.Error(
                title = "Malformed Poweramp JSON",
                message = "Could not parse JSON structure: ${e.message ?: "syntax error"}.",
                sourceFormat = EqSourceFormat.POWERAMP_EQ,
            )
        }

        val name = rootObj.optString("name", "").trim()
            .ifBlank { EqParsingUtils.cleanPresetNameFromFile(fileName, "Poweramp EQ Preset") }
        val preampDb = if (rootObj.has("preamp") && !rootObj.isNull("preamp")) {
            rootObj.optDouble("preamp", 0.0).toFloat()
        } else 0f

        val isParametric = rootObj.optBoolean("parametric", false)
        val bandsArray = rootObj.optJSONArray("bands")
            ?: return EqImportResult.Error(
                title = "Missing Bands Array",
                message = "Poweramp EQ JSON must include a 'bands' array.",
                sourceFormat = EqSourceFormat.POWERAMP_EQ,
            )

        if (isParametric || bandsHaveParametricTypes(bandsArray)) {
            val filters = mutableListOf<ParametricFilter>()
            for (i in 0 until bandsArray.length()) {
                val band = bandsArray.optJSONObject(i) ?: continue
                val freq = band.optDouble("frequency", Double.NaN).toFloat()
                if (!freq.isFinite() || freq < FrequencyMapper.MIN_VALID_FREQ_HZ || freq > FrequencyMapper.MAX_VALID_FREQ_HZ) {
                    warnings.add("Band ${i + 1} frequency out of range (10–24000 Hz) and skipped.")
                    continue
                }
                val gainRaw = band.optDouble("gain", 0.0).toFloat()
                val qRaw = band.optDouble("q", 1.41).toFloat()
                val type = resolvePowerampFilterType(band.opt("type"))
                filters.add(
                    ParametricFilter(
                        id = "pwr_${i + 1}",
                        frequencyHz = freq,
                        gainDb = gainRaw.coerceIn(FrequencyMapper.MIN_PARAMETRIC_GAIN_DB, FrequencyMapper.MAX_PARAMETRIC_GAIN_DB),
                        qFactor = qRaw.coerceIn(FrequencyMapper.MIN_Q_FACTOR, FrequencyMapper.MAX_Q_FACTOR),
                        type = type,
                        enabled = band.optBoolean("enabled", true),
                    )
                )
            }
            return EqParsingUtils.buildParametricPreview(
                name = name,
                sourceFormat = EqSourceFormat.POWERAMP_EQ,
                sourceApp = EqSourceFormat.POWERAMP_EQ.defaultSourceApp,
                preampDb = preampDb,
                filters = filters,
                rawText = text,
                warnings = warnings,
            )
        } else {
            val points = mutableListOf<EqBandPoint>()
            for (i in 0 until bandsArray.length()) {
                val band = bandsArray.optJSONObject(i) ?: continue
                val freq = band.optDouble("frequency", Double.NaN).toFloat()
                val gain = band.optDouble("gain", Double.NaN).toFloat()
                if (!freq.isFinite() || !gain.isFinite()) continue
                if (freq < FrequencyMapper.MIN_VALID_FREQ_HZ || freq > FrequencyMapper.MAX_VALID_FREQ_HZ) {
                    warnings.add("Band ${i + 1} frequency out of range and skipped.")
                    continue
                }
                points.add(EqBandPoint(freq, gain.coerceIn(FrequencyMapper.MIN_GRAPHIC_GAIN_DB, FrequencyMapper.MAX_GRAPHIC_GAIN_DB)))
            }
            return EqParsingUtils.buildGraphicPreview(
                name = name,
                sourceFormat = EqSourceFormat.POWERAMP_EQ,
                sourceApp = EqSourceFormat.POWERAMP_EQ.defaultSourceApp,
                preampDb = preampDb,
                points = points,
                rawText = text,
                warnings = warnings,
            )
        }
    }

    private fun bandsHaveParametricTypes(bands: JSONArray): Boolean {
        for (i in 0 until bands.length()) {
            val obj = bands.optJSONObject(i) ?: continue
            if (obj.has("q") && obj.has("type")) return true
        }
        return false
    }

    private fun resolvePowerampFilterType(rawType: Any?): EqFilterType {
        return when (rawType) {
            is Number -> when (rawType.toInt()) {
                0 -> EqFilterType.LOW_PASS
                1 -> EqFilterType.HIGH_PASS
                2 -> EqFilterType.BAND_PASS
                3 -> EqFilterType.PEAKING
                4 -> EqFilterType.LOW_SHELF
                5 -> EqFilterType.HIGH_SHELF
                else -> EqFilterType.PEAKING
            }
            is String -> EqFilterType.fromToken(rawType) ?: EqFilterType.PEAKING
            else -> EqFilterType.PEAKING
        }
    }
}
