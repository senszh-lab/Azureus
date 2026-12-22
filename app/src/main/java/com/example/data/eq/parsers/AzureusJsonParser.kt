package com.example.data.eq.parsers

import com.example.data.eq.EqParsingUtils
import com.example.domain.eq.FrequencyMapper
import com.example.domain.model.EqBandPoint
import com.example.domain.model.EqFilterType
import com.example.domain.model.EqImportResult
import com.example.domain.model.EqMode
import com.example.domain.model.EqSourceFormat
import com.example.domain.model.ParametricFilter
import org.json.JSONObject

/**
 * Dedicated parser for Azureus canonical JSON EQ presets.
 * Preserves exact 10-band graphic EQ, parametric filters, preamp, source metadata,
 * and original imported configuration losslessly.
 */
object AzureusJsonParser {

    fun matches(trimmedText: String): Boolean {
        if (!trimmedText.startsWith("{")) return false
        val lower = trimmedText.lowercase()
        return lower.contains("\"azureus_eq\"") ||
            lower.contains("\"azureus\"") ||
            (lower.contains("\"graphicbands10\"") || lower.contains("\"parametricfilters\""))
    }

    fun parse(text: String, fileName: String? = null): EqImportResult {
        val warnings = mutableListOf<String>()
        val root = try {
            JSONObject(text.trim())
        } catch (e: Exception) {
            return EqImportResult.Error(
                title = "Malformed Azureus JSON",
                message = "Could not read JSON preset: ${e.message ?: "syntax error"}.",
                sourceFormat = EqSourceFormat.AZUREUS_JSON,
            )
        }

        val name = root.optString("name", "").trim()
            .ifBlank { EqParsingUtils.cleanPresetNameFromFile(fileName, "Azureus Preset") }
        val modeRaw = root.optString("mode", "GRAPHIC").uppercase()
        val mode = if (modeRaw == "PARAMETRIC") EqMode.PARAMETRIC else EqMode.GRAPHIC
        val preampDb = root.optDouble("preampDb", root.optDouble("preamp", 0.0)).toFloat()
        val sourceApp = root.optString("sourceApp", EqSourceFormat.AZUREUS_JSON.defaultSourceApp)
            .ifBlank { EqSourceFormat.AZUREUS_JSON.defaultSourceApp }

        if (mode == EqMode.PARAMETRIC) {
            val filtersArr = root.optJSONArray("parametricFilters")
                ?: return EqImportResult.Error(
                    title = "Missing Parametric Filters",
                    message = "Parametric Azureus JSON must include a 'parametricFilters' array.",
                    sourceFormat = EqSourceFormat.AZUREUS_JSON,
                )

            val filters = mutableListOf<ParametricFilter>()
            for (i in 0 until filtersArr.length()) {
                val obj = filtersArr.optJSONObject(i) ?: continue
                val freq = obj.optDouble("frequencyHz", Double.NaN).toFloat()
                if (!freq.isFinite() || freq < FrequencyMapper.MIN_VALID_FREQ_HZ || freq > FrequencyMapper.MAX_VALID_FREQ_HZ) {
                    warnings.add("Filter ${i + 1} frequency out of range (10–24000 Hz) and skipped.")
                    continue
                }
                val gain = obj.optDouble("gainDb", 0.0).toFloat()
                    .coerceIn(FrequencyMapper.MIN_PARAMETRIC_GAIN_DB, FrequencyMapper.MAX_PARAMETRIC_GAIN_DB)
                val q = obj.optDouble("qFactor", 1.41).toFloat()
                    .coerceIn(FrequencyMapper.MIN_Q_FACTOR, FrequencyMapper.MAX_Q_FACTOR)
                val typeToken = obj.optString("type", "PEAKING")
                val type = EqFilterType.fromToken(typeToken) ?: run {
                    warnings.add("Filter ${i + 1} type '$typeToken' unrecognized; defaulted to Peaking.")
                    EqFilterType.PEAKING
                }
                filters.add(
                    ParametricFilter(
                        id = obj.optString("id", "az_${i + 1}").ifBlank { "az_${i + 1}" },
                        frequencyHz = freq,
                        gainDb = gain,
                        qFactor = q,
                        type = type,
                        enabled = obj.optBoolean("enabled", true),
                    )
                )
            }
            return EqParsingUtils.buildParametricPreview(
                name = name,
                sourceFormat = EqSourceFormat.AZUREUS_JSON,
                sourceApp = sourceApp,
                preampDb = preampDb,
                filters = filters,
                rawText = text,
                warnings = warnings,
            )
        } else {
            val bandsArr = root.optJSONArray("graphicBands10") ?: root.optJSONArray("graphicBands")
            val points = mutableListOf<EqBandPoint>()
            if (bandsArr != null) {
                for (i in 0 until bandsArr.length()) {
                    val item = bandsArr.opt(i)
                    when (item) {
                        is Number -> {
                            val freq = FrequencyMapper.AZUREUS_10_BAND_HZ.getOrNull(i) ?: continue
                            val gain = item.toFloat().coerceIn(
                                FrequencyMapper.MIN_GRAPHIC_GAIN_DB,
                                FrequencyMapper.MAX_GRAPHIC_GAIN_DB,
                            )
                            points.add(EqBandPoint(freq, gain))
                        }
                        is JSONObject -> {
                            val freq = item.optDouble("frequencyHz", Double.NaN).toFloat()
                            val gain = item.optDouble("gainDb", Double.NaN).toFloat()
                            if (freq.isFinite() && gain.isFinite() &&
                                freq in FrequencyMapper.MIN_VALID_FREQ_HZ..FrequencyMapper.MAX_VALID_FREQ_HZ
                            ) {
                                points.add(
                                    EqBandPoint(
                                        freq,
                                        gain.coerceIn(
                                            FrequencyMapper.MIN_GRAPHIC_GAIN_DB,
                                            FrequencyMapper.MAX_GRAPHIC_GAIN_DB,
                                        )
                                    )
                                )
                            }
                        }
                    }
                }
            }
            return EqParsingUtils.buildGraphicPreview(
                name = name,
                sourceFormat = EqSourceFormat.AZUREUS_JSON,
                sourceApp = sourceApp,
                preampDb = preampDb,
                points = points,
                rawText = text,
                warnings = warnings,
            )
        }
    }
}
