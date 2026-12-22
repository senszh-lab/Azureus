package com.example.data.eq.parsers

import com.example.data.eq.EqParsingUtils
import com.example.domain.eq.FrequencyMapper
import com.example.domain.model.EqBandPoint
import com.example.domain.model.EqImportResult
import com.example.domain.model.EqSourceFormat

/**
 * Dedicated parser for Equalizer APO `GraphicEQ: f1 g1; f2 g2; ...` TXT files.
 * Supports optional `Preamp: X dB` line and arbitrary band counts (5, 10, 15, 31, 64, 127+).
 */
object EqualizerApoGraphicEqParser {

    private val PREAMP_REGEX = Regex("(?im)^\\s*Preamp\\s*:\\s*([+-]?[\\d.,]+)\\s*(?:dB)?")
    private val GRAPHIC_EQ_LINE_REGEX = Regex("(?im)^\\s*GraphicEQ\\s*:\\s*(.+)$")

    fun matches(text: String): Boolean {
        val hasGraphicLine = GRAPHIC_EQ_LINE_REGEX.containsMatchIn(text)
        val hasPeaceMarkers = text.contains("Filter ", ignoreCase = true) &&
            (text.contains(" ON ", ignoreCase = true) || text.contains("OFF ", ignoreCase = true))
        return hasGraphicLine && !hasPeaceMarkers
    }

    fun parse(text: String, fileName: String? = null): EqImportResult {
        val warnings = mutableListOf<String>()
        val preampDb = PREAMP_REGEX.find(text)?.groupValues?.getOrNull(1)?.let { raw ->
            EqParsingUtils.parseGainDb(raw)
        } ?: 0f

        val match = GRAPHIC_EQ_LINE_REGEX.find(text)
            ?: return EqImportResult.Error(
                title = "Invalid GraphicEQ Format",
                message = "Missing 'GraphicEQ:' line in Equalizer APO file.",
                sourceFormat = EqSourceFormat.EQUALIZER_APO_GRAPHIC_EQ,
            )

        val body = match.groupValues[1].trim()
        val pairs = body.split(';')
        val points = mutableListOf<EqBandPoint>()
        var skipped = 0

        for (rawPair in pairs) {
            val cleaned = rawPair.trim()
            if (cleaned.isEmpty()) continue
            val tokens = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (tokens.size < 2) {
                skipped++
                continue
            }
            val freq = EqParsingUtils.parseFrequencyHz(tokens[0])
            val gain = EqParsingUtils.parseGainDb(tokens[1])
            if (freq == null || gain == null) {
                skipped++
                continue
            }
            if (freq < FrequencyMapper.MIN_VALID_FREQ_HZ || freq > FrequencyMapper.MAX_VALID_FREQ_HZ) {
                warnings.add("Frequency ${freq} Hz is out of range (10–24000 Hz) and was skipped.")
                continue
            }
            if (gain < FrequencyMapper.MIN_GRAPHIC_GAIN_DB || gain > FrequencyMapper.MAX_GRAPHIC_GAIN_DB) {
                warnings.add("Gain ${EqParsingUtils.formatDb(gain)} at ${freq.toInt()} Hz clamped to ±15 dB.")
            }
            points.add(EqBandPoint(freq, gain.coerceIn(FrequencyMapper.MIN_GRAPHIC_GAIN_DB, FrequencyMapper.MAX_GRAPHIC_GAIN_DB)))
        }

        if (skipped > 0) {
            warnings.add("$skipped malformed band entries were skipped.")
        }

        val name = EqParsingUtils.cleanPresetNameFromFile(fileName, "Equalizer APO GraphicEQ")
        return EqParsingUtils.buildGraphicPreview(
            name = name,
            sourceFormat = EqSourceFormat.EQUALIZER_APO_GRAPHIC_EQ,
            sourceApp = EqSourceFormat.EQUALIZER_APO_GRAPHIC_EQ.defaultSourceApp,
            preampDb = preampDb,
            points = points,
            rawText = text,
            warnings = warnings,
        )
    }
}
