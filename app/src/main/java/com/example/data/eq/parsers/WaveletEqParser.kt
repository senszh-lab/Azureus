package com.example.data.eq.parsers

import com.example.data.eq.EqParsingUtils
import com.example.domain.eq.FrequencyMapper
import com.example.domain.model.EqBandPoint
import com.example.domain.model.EqImportResult
import com.example.domain.model.EqSourceFormat

/**
 * Dedicated parser for Wavelet AutoEq / GraphicEQ TXT exports.
 * Wavelet profiles typically contain high-density (127-band) `GraphicEQ: 20 -1.2; 21 -1.1; ...`
 * and optional `#` header comments identifying the headphone model.
 */
object WaveletEqParser {

    private val GRAPHIC_EQ_REGEX = Regex("(?im)^\\s*GraphicEQ\\s*:\\s*(.+)$")

    fun matches(text: String, fileName: String? = null): Boolean {
        val lower = text.lowercase()
        val hasGraphicEq = GRAPHIC_EQ_REGEX.containsMatchIn(text)
        if (!hasGraphicEq) return false
        val nameHint = fileName?.lowercase().orEmpty()
        return lower.contains("wavelet") ||
            lower.contains("autoeq") ||
            nameHint.contains("wavelet") ||
            nameHint.contains("autoeq") ||
            // Wavelet GraphicEQ profiles are characteristically dense (usually 64–127 bands)
            countSemicolonBands(text) >= 60
    }

    fun parse(text: String, fileName: String? = null): EqImportResult {
        val warnings = mutableListOf<String>()
        val eqMatch = GRAPHIC_EQ_REGEX.find(text)
            ?: return EqImportResult.Error(
                title = "Invalid Wavelet Profile",
                message = "No 'GraphicEQ:' data found in Wavelet EQ file.",
                sourceFormat = EqSourceFormat.WAVELET_EQ,
            )

        val points = mutableListOf<EqBandPoint>()
        var skipped = 0
        for (rawPair in eqMatch.groupValues[1].split(';')) {
            val cleaned = rawPair.trim()
            if (cleaned.isEmpty()) continue
            val parts = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (parts.size < 2) {
                skipped++
                continue
            }
            val freq = EqParsingUtils.parseFrequencyHz(parts[0])
            val gain = EqParsingUtils.parseGainDb(parts[1])
            if (freq == null || gain == null) {
                skipped++
                continue
            }
            if (freq < FrequencyMapper.MIN_VALID_FREQ_HZ || freq > FrequencyMapper.MAX_VALID_FREQ_HZ) {
                continue
            }
            points.add(
                EqBandPoint(
                    frequencyHz = freq,
                    gainDb = gain.coerceIn(FrequencyMapper.MIN_GRAPHIC_GAIN_DB, FrequencyMapper.MAX_GRAPHIC_GAIN_DB),
                )
            )
        }

        if (skipped > 0) {
            warnings.add("$skipped malformed band points skipped.")
        }

        // Compute suggested negative preamp headroom to prevent clipping on positive boosts
        val maxBoost = points.maxOfOrNull { it.gainDb } ?: 0f
        val preampDb = FrequencyMapper.suggestPreampDb(maxBoost)
        if (maxBoost > 0f) {
            warnings.add("Suggested preamp ${EqParsingUtils.formatDb(preampDb)} applied automatically to prevent clipping.")
        }

        val name = extractWaveletModelName(text)
            ?: EqParsingUtils.cleanPresetNameFromFile(fileName, "Wavelet Preset")

        return EqParsingUtils.buildGraphicPreview(
            name = name,
            sourceFormat = EqSourceFormat.WAVELET_EQ,
            sourceApp = EqSourceFormat.WAVELET_EQ.defaultSourceApp,
            preampDb = preampDb,
            points = points,
            rawText = text,
            warnings = warnings,
        )
    }

    private fun countSemicolonBands(text: String): Int =
        GRAPHIC_EQ_REGEX.find(text)?.groupValues?.getOrNull(1)?.count { it == ';' } ?: 0

    private fun extractWaveletModelName(text: String): String? {
        val commentLine = text.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("#") && it.length > 2 && !it.contains("GraphicEQ", ignoreCase = true) }
        return commentLine?.removePrefix("#")?.trim()?.takeIf { it.isNotEmpty() }?.take(64)
    }
}
