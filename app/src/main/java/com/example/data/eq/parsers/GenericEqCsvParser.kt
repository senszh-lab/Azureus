package com.example.data.eq.parsers

import com.example.data.eq.EqParsingUtils
import com.example.domain.eq.FrequencyMapper
import com.example.domain.model.EqBandPoint
import com.example.domain.model.EqFilterType
import com.example.domain.model.EqImportResult
import com.example.domain.model.EqSourceFormat
import com.example.domain.model.ParametricFilter

/**
 * Dedicated parser for Generic EQ CSV files.
 * Auto-detects delimiter (`,`, `;`, or `\t`), optional headers, `#` metadata comments
 * (`# Name:`, `# Preamp:`), and distinguishes graphic vs parametric columns (Q / Type).
 */
object GenericEqCsvParser {

    private val PREAMP_COMMENT_REGEX = Regex("(?im)^\\s*#\\s*preamp\\s*[:=]\\s*([+-]?[\\d.,]+)\\s*(?:dB)?")
    private val NAME_COMMENT_REGEX = Regex("(?im)^\\s*#\\s*(?:name|preset)\\s*[:=]\\s*(.+)$")

    fun matches(text: String, fileName: String? = null): Boolean {
        if (fileName?.endsWith(".csv", ignoreCase = true) == true) return true
        val dataLines = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .take(5)
            .toList()
        if (dataLines.size < 2) return false
        val first = dataLines.first()
        val hasFreqGainHeader = first.contains("freq", ignoreCase = true) && first.contains("gain", ignoreCase = true)
        val consistentDelims = dataLines.all { it.contains(',') || it.contains(';') || it.contains('\t') }
        return hasFreqGainHeader || (consistentDelims && !text.contains("GraphicEQ:", ignoreCase = true))
    }

    fun parse(text: String, fileName: String? = null): EqImportResult {
        val warnings = mutableListOf<String>()
        val preampDb = PREAMP_COMMENT_REGEX.find(text)?.groupValues?.getOrNull(1)?.let {
            EqParsingUtils.parseGainDb(it)
        } ?: 0f
        val nameComment = NAME_COMMENT_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim()

        val rawLines = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()

        if (rawLines.isEmpty()) {
            return EqImportResult.Error(
                title = "Empty CSV File",
                message = "No EQ rows were found in the CSV file.",
                sourceFormat = EqSourceFormat.GENERIC_CSV,
            )
        }

        val delimiter = detectDelimiter(rawLines)
            ?: return EqImportResult.Error(
                title = "Invalid CSV Delimiter",
                message = "Expected comma (,), semicolon (;), or tab separated frequency and gain columns.",
                sourceFormat = EqSourceFormat.GENERIC_CSV,
            )

        var startIndex = 0
        var freqCol = 0
        var gainCol = 1
        var qCol = -1
        var typeCol = -1

        val firstCols = splitCsvLine(rawLines[0], delimiter)
        val firstLooksLikeHeader = firstCols.any {
            it.contains("freq", ignoreCase = true) ||
                it.contains("gain", ignoreCase = true) ||
                it.contains("type", ignoreCase = true)
        }
        if (firstLooksLikeHeader) {
            startIndex = 1
            firstCols.forEachIndexed { idx, col ->
                val norm = col.trim().lowercase()
                when {
                    norm.contains("freq") || norm == "fc" || norm == "hz" -> freqCol = idx
                    norm.contains("gain") || norm == "db" || norm == "raw" -> gainCol = idx
                    norm == "q" || norm.contains("qfactor") || norm.contains("q_factor") || norm.contains("q factor") -> qCol = idx
                    norm.contains("type") || norm.contains("filter") -> typeCol = idx
                }
            }
        } else if (firstCols.size >= 4) {
            // Heuristic: freq, gain, q, type
            qCol = 2
            typeCol = 3
        }

        val isParametric = qCol >= 0 || typeCol >= 0
        val points = mutableListOf<EqBandPoint>()
        val filters = mutableListOf<ParametricFilter>()
        var skippedRows = 0

        for (i in startIndex until rawLines.size) {
            val cols = splitCsvLine(rawLines[i], delimiter)
            if (cols.size <= maxOf(freqCol, gainCol)) {
                skippedRows++
                continue
            }
            val freqRaw = cols.getOrNull(freqCol)
            val gainRaw = cols.getOrNull(gainCol)
            // Handle "Preamp" row inside CSV body gracefully
            if (freqRaw.equals("preamp", ignoreCase = true)) continue

            val freq = EqParsingUtils.parseFrequencyHz(freqRaw)
            val gain = EqParsingUtils.parseGainDb(gainRaw)
            if (freq == null || gain == null) {
                skippedRows++
                continue
            }
            if (freq < FrequencyMapper.MIN_VALID_FREQ_HZ || freq > FrequencyMapper.MAX_VALID_FREQ_HZ) {
                warnings.add("Row ${i + 1}: frequency ${freq} Hz is out of range (10–24000 Hz) and skipped.")
                continue
            }

            if (isParametric) {
                val q = cols.getOrNull(qCol)?.let { EqParsingUtils.parseQFactor(it) } ?: 1.41f
                val typeToken = cols.getOrNull(typeCol)
                val type = EqFilterType.fromToken(typeToken) ?: EqFilterType.PEAKING
                filters.add(
                    ParametricFilter(
                        id = "csv_${filters.size + 1}",
                        frequencyHz = freq,
                        gainDb = gain.coerceIn(FrequencyMapper.MIN_PARAMETRIC_GAIN_DB, FrequencyMapper.MAX_PARAMETRIC_GAIN_DB),
                        qFactor = q.coerceIn(FrequencyMapper.MIN_Q_FACTOR, FrequencyMapper.MAX_Q_FACTOR),
                        type = type,
                        enabled = true,
                    )
                )
            } else {
                if (gain < FrequencyMapper.MIN_GRAPHIC_GAIN_DB || gain > FrequencyMapper.MAX_GRAPHIC_GAIN_DB) {
                    warnings.add("Row ${i + 1}: gain ${EqParsingUtils.formatDb(gain)} clamped to ±15 dB.")
                }
                points.add(
                    EqBandPoint(
                        frequencyHz = freq,
                        gainDb = gain.coerceIn(FrequencyMapper.MIN_GRAPHIC_GAIN_DB, FrequencyMapper.MAX_GRAPHIC_GAIN_DB),
                    )
                )
            }
        }

        if (skippedRows > 0) {
            warnings.add("$skippedRows malformed CSV rows were skipped.")
        }

        val name = nameComment?.takeIf { it.isNotEmpty() }
            ?: EqParsingUtils.cleanPresetNameFromFile(fileName, "CSV EQ Preset")

        return if (isParametric && filters.isNotEmpty()) {
            EqParsingUtils.buildParametricPreview(
                name = name,
                sourceFormat = EqSourceFormat.GENERIC_CSV,
                sourceApp = EqSourceFormat.GENERIC_CSV.defaultSourceApp,
                preampDb = preampDb,
                filters = filters,
                rawText = text,
                warnings = warnings,
            )
        } else {
            EqParsingUtils.buildGraphicPreview(
                name = name,
                sourceFormat = EqSourceFormat.GENERIC_CSV,
                sourceApp = EqSourceFormat.GENERIC_CSV.defaultSourceApp,
                preampDb = preampDb,
                points = points,
                rawText = text,
                warnings = warnings,
            )
        }
    }

    private fun detectDelimiter(lines: List<String>): Char? {
        val candidates = listOf(',', ';', '\t')
        val sample = lines.take(10)
        return candidates
            .map { delim -> delim to sample.count { it.contains(delim) } }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> =
        line.split(delimiter).map { it.trim().trim('"') }
}
