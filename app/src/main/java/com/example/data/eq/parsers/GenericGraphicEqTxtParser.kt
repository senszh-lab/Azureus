package com.example.data.eq.parsers

import com.example.data.eq.EqParsingUtils
import com.example.domain.eq.FrequencyMapper
import com.example.domain.model.EqBandPoint
import com.example.domain.model.EqImportResult
import com.example.domain.model.EqSourceFormat

/**
 * Dedicated parser for Generic GraphicEQ plain text files containing frequency/gain pairs
 * separated by whitespace, colon, equals, or comma (e.g. `32Hz -1.5dB`, `1kHz: +3.0`, `16000 2`).
 */
object GenericGraphicEqTxtParser {

    private val PREAMP_REGEX = Regex("(?im)^\\s*(?:#\\s*)?Preamp\\s*[:=]\\s*([+-]?[\\d.,]+)\\s*(?:dB)?")
    private val PAIR_REGEX = Regex("^\\s*([\\d.,]+\\s*(?:k?hz|k)?)\\s*[:=,;\\s]+\\s*([+-]?[\\d.,]+\\s*(?:db)?)\\s*$", RegexOption.IGNORE_CASE)

    fun parse(text: String, fileName: String? = null): EqImportResult {
        val warnings = mutableListOf<String>()
        val preampDb = PREAMP_REGEX.find(text)?.groupValues?.getOrNull(1)?.let {
            EqParsingUtils.parseGainDb(it)
        } ?: 0f

        val points = mutableListOf<EqBandPoint>()
        var skipped = 0

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//") ||
                line.startsWith("Preamp", ignoreCase = true)
            ) return@forEach

            val match = PAIR_REGEX.find(line)
            if (match == null) {
                skipped++
                return@forEach
            }
            val freq = EqParsingUtils.parseFrequencyHz(match.groupValues[1])
            val gain = EqParsingUtils.parseGainDb(match.groupValues[2])
            if (freq == null || gain == null) {
                skipped++
                return@forEach
            }
            if (freq < FrequencyMapper.MIN_VALID_FREQ_HZ || freq > FrequencyMapper.MAX_VALID_FREQ_HZ) {
                warnings.add("Frequency ${freq} Hz out of range (10–24000 Hz) and skipped.")
                return@forEach
            }
            if (gain < FrequencyMapper.MIN_GRAPHIC_GAIN_DB || gain > FrequencyMapper.MAX_GRAPHIC_GAIN_DB) {
                warnings.add("Gain ${EqParsingUtils.formatDb(gain)} at ${freq.toInt()} Hz clamped to ±15 dB.")
            }
            points.add(
                EqBandPoint(
                    frequencyHz = freq,
                    gainDb = gain.coerceIn(FrequencyMapper.MIN_GRAPHIC_GAIN_DB, FrequencyMapper.MAX_GRAPHIC_GAIN_DB),
                )
            )
        }

        if (points.isEmpty()) {
            return EqImportResult.Error(
                title = "Unsupported Format",
                message = "Could not recognize any valid Equalizer APO, Peace, Poweramp, Wavelet, Azureus JSON, CSV, or GraphicEQ TXT bands.",
                sourceFormat = null,
            )
        }

        if (skipped > 0) {
            warnings.add("$skipped unrecognized lines were skipped.")
        }

        val name = EqParsingUtils.cleanPresetNameFromFile(fileName, "Imported GraphicEQ")
        return EqParsingUtils.buildGraphicPreview(
            name = name,
            sourceFormat = EqSourceFormat.GENERIC_GRAPHIC_TXT,
            sourceApp = EqSourceFormat.GENERIC_GRAPHIC_TXT.defaultSourceApp,
            preampDb = preampDb,
            points = points,
            rawText = text,
            warnings = warnings,
        )
    }
}
