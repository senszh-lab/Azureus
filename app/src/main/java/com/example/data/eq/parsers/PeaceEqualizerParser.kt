package com.example.data.eq.parsers

import com.example.data.eq.EqParsingUtils
import com.example.domain.eq.FrequencyMapper
import com.example.domain.model.EqFilterType
import com.example.domain.model.EqImportResult
import com.example.domain.model.EqSourceFormat
import com.example.domain.model.ParametricFilter

/**
 * Dedicated parser for Peace Equalizer APO configurations (`.txt` / `.peace` text exports).
 * Handles:
 * - `Preamp: -4.2 dB`
 * - `Filter 1: ON PK Fc 105 Hz Gain -3.5 dB Q 1.41`
 * - `Filter: ON LSC Fc 105 Hz Gain 4.0 dB Q 0.71`
 * - `Filter 3: OFF HS Fc 10000 Hz Gain 2.0 dB Q 0.71`
 * - `Filter 4: ON HP Fc 30 Hz Q 0.71` (filters without Gain)
 * - Falls back to `GraphicEQ:` if present inside a Peace config.
 */
object PeaceEqualizerParser {

    private val PREAMP_REGEX = Regex("(?im)^\\s*PreAmp\\s*[:=]\\s*([+-]?[\\d.,]+)\\s*(?:dB)?")
    private val FILTER_LINE_REGEX = Regex(
        "(?i)^\\s*Filter\\s*\\d*\\s*:\\s*(ON|OFF)\\s+([A-Za-z_\\-]+)\\s+Fc\\s+([\\d.,]+(?:\\s*k?Hz)?)(?:\\s+Gain\\s+([+-]?[\\d.,]+)\\s*(?:dB)?)?(?:\\s+Q\\s+([\\d.,]+))?"
    )
    private val PEACE_TITLE_REGEX = Regex("(?im)^\\s*(?:#\\s*)?(?:Preset|Name|Title)\\s*[:=]\\s*(.+)$")

    fun matches(text: String): Boolean {
        val lines = text.lineSequence().take(60)
        return lines.any { line ->
            FILTER_LINE_REGEX.containsMatchIn(line) ||
                line.trimStart().startsWith("# Peace", ignoreCase = true) ||
                line.trimStart().startsWith("Include:", ignoreCase = true) ||
                (line.contains("Filter", ignoreCase = true) && line.contains("Fc ", ignoreCase = true))
        }
    }

    fun parse(text: String, fileName: String? = null): EqImportResult {
        val warnings = mutableListOf<String>()
        val preampDb = PREAMP_REGEX.find(text)?.groupValues?.getOrNull(1)?.let {
            EqParsingUtils.parseGainDb(it)
        } ?: 0f

        val filters = mutableListOf<ParametricFilter>()
        var skipped = 0
        var idx = 1

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) return@forEach

            if (line.startsWith("Filter", ignoreCase = true)) {
                val match = FILTER_LINE_REGEX.find(line)
                if (match == null) {
                    skipped++
                    return@forEach
                }
                val enabled = match.groupValues[1].equals("ON", ignoreCase = true)
                val typeToken = match.groupValues[2]
                val type = EqFilterType.fromToken(typeToken)
                if (type == null) {
                    warnings.add("Unsupported filter type '$typeToken' skipped.")
                    return@forEach
                }
                val freq = EqParsingUtils.parseFrequencyHz(match.groupValues[3])
                if (freq == null || freq < FrequencyMapper.MIN_VALID_FREQ_HZ || freq > FrequencyMapper.MAX_VALID_FREQ_HZ) {
                    warnings.add("Filter $idx frequency out of range (10–24000 Hz) and was skipped.")
                    return@forEach
                }

                val rawGain = match.groupValues[4]
                val gainDb = if (type.usesGain) {
                    val parsed = EqParsingUtils.parseGainDb(rawGain)
                    if (parsed == null) {
                        warnings.add("Filter $idx missing valid gain value; defaulted to 0.0 dB.")
                        0f
                    } else {
                        val clamped = parsed.coerceIn(FrequencyMapper.MIN_PARAMETRIC_GAIN_DB, FrequencyMapper.MAX_PARAMETRIC_GAIN_DB)
                        if (kotlin.math.abs(parsed - clamped) > 0.01f) {
                            warnings.add("Filter $idx gain clamped to ±24 dB.")
                        }
                        clamped
                    }
                } else {
                    0f
                }

                val rawQ = match.groupValues[5]
                val qFactor = if (rawQ.isNotBlank()) {
                    val parsedQ = EqParsingUtils.parseQFactor(rawQ) ?: 1.41f
                    parsedQ.coerceIn(FrequencyMapper.MIN_Q_FACTOR, FrequencyMapper.MAX_Q_FACTOR)
                } else {
                    if (type == EqFilterType.LOW_SHELF || type == EqFilterType.HIGH_SHELF ||
                        type == EqFilterType.LOW_PASS || type == EqFilterType.HIGH_PASS
                    ) 0.71f else 1.41f
                }

                filters.add(
                    ParametricFilter(
                        id = "peace_${idx++}",
                        frequencyHz = freq,
                        gainDb = gainDb,
                        qFactor = qFactor,
                        type = type,
                        enabled = enabled,
                    )
                )
            }
        }

        if (filters.isEmpty()) {
            // Check if this Peace file wraps a GraphicEQ line instead
            if (EqualizerApoGraphicEqParser.matches(text)) {
                return EqualizerApoGraphicEqParser.parse(text, fileName)
            }
            return EqImportResult.Error(
                title = "Invalid Peace Configuration",
                message = "No supported Peace/APO filter definitions were found in this file.",
                sourceFormat = EqSourceFormat.PEACE_APO,
            )
        }

        if (skipped > 0) {
            warnings.add("$skipped unrecognized Filter lines were skipped.")
        }

        val headerTitle = PEACE_TITLE_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim()
        val name = headerTitle?.takeIf { it.isNotEmpty() }
            ?: EqParsingUtils.cleanPresetNameFromFile(fileName, "Peace EQ Preset")

        return EqParsingUtils.buildParametricPreview(
            name = name,
            sourceFormat = EqSourceFormat.PEACE_APO,
            sourceApp = EqSourceFormat.PEACE_APO.defaultSourceApp,
            preampDb = preampDb,
            filters = filters,
            rawText = text,
            warnings = warnings,
        )
    }
}
