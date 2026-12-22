package com.example.data.eq

import com.example.domain.eq.FrequencyMapper
import com.example.domain.model.EqBandPoint
import com.example.domain.model.EqCompatibilityStatus
import com.example.domain.model.EqImportPreview
import com.example.domain.model.EqImportResult
import com.example.domain.model.EqMode
import com.example.domain.model.EqPreset
import com.example.domain.model.EqPresetCategory
import com.example.domain.model.EqSourceFormat
import com.example.domain.model.ParametricFilter
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.UUID

/**
 * Shared safe decoding, number/frequency parsing, validation, and preview builders
 * used by every dedicated EQ format parser.
 */
object EqParsingUtils {

    private const val MAX_FILE_BYTES = 2 * 1024 * 1024 // 2 MB cap protects against malformed huge files

    /**
     * Safely decodes raw bytes checking UTF-8 BOM, UTF-16 LE/BE BOM, strict UTF-8,
     * and falling back to ISO-8859-1 so encoding differences never crash import.
     */
    fun decodeBytesSafely(bytes: ByteArray): Pair<String, String?> {
        if (bytes.isEmpty()) return "" to "File is empty."
        if (bytes.size > MAX_FILE_BYTES) {
            return "" to "File is too large to be an equalizer preset (limit 2 MB)."
        }
        return when {
            // UTF-8 BOM
            bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() &&
                bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte() -> {
                String(bytes, 3, bytes.size - 3, Charsets.UTF_8) to null
            }
            // UTF-16 LE BOM
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> {
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE) to null
            }
            // UTF-16 BE BOM
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> {
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE) to null
            }
            else -> {
                try {
                    val decoder = Charsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                    decoder.decode(ByteBuffer.wrap(bytes)).toString() to null
                } catch (_: CharacterCodingException) {
                    String(bytes, Charsets.ISO_8859_1) to
                        "Non-UTF-8 encoding detected; decoded using ISO-8859-1 fallback."
                }
            }
        }
    }

    fun cleanPresetNameFromFile(fileName: String?, fallback: String): String {
        if (fileName.isNullOrBlank()) return fallback
        val withoutExt = fileName.substringAfterLast('/').substringAfterLast('\\')
            .substringBeforeLast('.')
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        return withoutExt.takeIf { it.isNotEmpty() }?.take(64) ?: fallback
    }

    /**
     * Parses frequencies like "31.25", "1000", "1,000", "1kHz", "2.5 kHz", "64Hz".
     * Returns null when missing or invalid.
     */
    fun parseFrequencyHz(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        var s = raw.trim().lowercase(Locale.ROOT)
        val isKilo = s.endsWith("khz") || s.endsWith("k")
        s = s.removeSuffix("khz").removeSuffix("hz").removeSuffix("k").trim()
        val num = parseLocaleFloat(s) ?: return null
        if (!num.isFinite()) return null
        val hz = if (isKilo) num * 1000f else num
        return if (hz > 0f && hz.isFinite()) hz else null
    }

    /**
     * Parses gain values like "-6.5", "+3.2 dB", "-1,5dB", "0".
     */
    fun parseGainDb(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim()
            .replace(Regex("(?i)\\s*db\\s*$"), "")
            .trim()
        val num = parseLocaleFloat(cleaned) ?: return null
        return if (num.isFinite()) num else null
    }

    fun parseQFactor(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val num = parseLocaleFloat(raw.trim()) ?: return null
        return if (num.isFinite() && num > 0f) num else null
    }

    fun parseLocaleFloat(raw: String): Float? {
        val trimmed = raw.trim().removePrefix("+")
        if (trimmed.isEmpty()) return null
        // Handle European decimal comma when no dot is present (e.g. "-3,5")
        val normalized = if (trimmed.contains(',') && !trimmed.contains('.')) {
            trimmed.replace(',', '.')
        } else {
            trimmed.replace(",", "")
        }
        return normalized.toFloatOrNull()
    }

    fun resolveUniquePresetName(desiredName: String, existingNames: Set<String>): String {
        val base = desiredName.trim().ifBlank { "Imported Preset" }
        val lowerExisting = existingNames.map { it.lowercase(Locale.ROOT) }.toSet()
        if (base.lowercase(Locale.ROOT) !in lowerExisting) return base
        var suffix = 2
        while ("$base ($suffix)".lowercase(Locale.ROOT) in lowerExisting) {
            suffix++
        }
        return "$base ($suffix)"
    }

    fun buildGraphicPreview(
        name: String,
        sourceFormat: EqSourceFormat,
        sourceApp: String,
        preampDb: Float,
        points: List<EqBandPoint>,
        rawText: String,
        warnings: List<String>,
        nowMs: Long = System.currentTimeMillis(),
    ): EqImportResult {
        if (points.isEmpty()) {
            return EqImportResult.Error(
                title = "No Frequency Bands Found",
                message = "The file did not contain any valid frequency/gain pairs.",
                sourceFormat = sourceFormat,
            )
        }

        val mutableWarnings = warnings.toMutableList()
        val clampedPreamp = preampDb.coerceIn(FrequencyMapper.MIN_PREAMP_DB, FrequencyMapper.MAX_PREAMP_DB)
        if (kotlin.math.abs(preampDb - clampedPreamp) > 0.01f) {
            mutableWarnings.add("Preamp (${formatDb(preampDb)}) clamped to ${formatDb(clampedPreamp)}.")
        }

        val sortedPoints = points.sortedBy { it.frequencyHz }
        val mapped10 = FrequencyMapper.mapToAzureus10Band(sortedPoints)

        val matches10BandExact = sortedPoints.size == 10 && sortedPoints.zip(FrequencyMapper.AZUREUS_10_BAND_HZ.toList())
            .all { (pt, center) -> kotlin.math.abs(pt.frequencyHz - center) / center < 0.08f }

        if (!matches10BandExact && sortedPoints.size != 10) {
            mutableWarnings.add(
                "Original ${sortedPoints.size}-band curve mapped to Azureus 10-band EQ via logarithmic interpolation. Original curve preserved."
            )
        }

        val status = when {
            warnings.any { it.contains("out of range", ignoreCase = true) || it.contains("skipped", ignoreCase = true) || it.contains("clamped", ignoreCase = true) } ->
                EqCompatibilityStatus.PARTIAL_WITH_WARNINGS
            matches10BandExact -> EqCompatibilityStatus.FULL
            else -> EqCompatibilityStatus.MAPPED_TO_GRAPHIC
        }

        val preset = EqPreset(
            id = "imp_" + UUID.randomUUID().toString().replace("-", "").take(12),
            name = name.trim().ifBlank { "${sourceApp} Preset" },
            category = EqPresetCategory.IMPORTED,
            mode = EqMode.GRAPHIC,
            preampDb = clampedPreamp,
            graphicBands10 = mapped10,
            parametricFilters = emptyList(),
            sourceFormat = sourceFormat,
            sourceApp = sourceApp,
            originalBandCount = sortedPoints.size,
            originalConfigRaw = rawText,
            warnings = mutableWarnings.distinct(),
            createdAt = nowMs,
            updatedAt = nowMs,
        )

        val responseCurve = FrequencyMapper.buildGraphicResponseCurve(sortedPoints, clampedPreamp)
        return EqImportResult.Success(
            EqImportPreview(
                preset = preset,
                sourceFormat = sourceFormat,
                sourceApp = sourceApp,
                detectedBandCount = sortedPoints.size,
                detectedMode = EqMode.GRAPHIC,
                preampDb = clampedPreamp,
                detectedFilterTypes = emptyList(),
                compatibilityStatus = status,
                warnings = mutableWarnings.distinct(),
                responseCurve = responseCurve,
                originalPoints = sortedPoints,
            )
        )
    }

    fun buildParametricPreview(
        name: String,
        sourceFormat: EqSourceFormat,
        sourceApp: String,
        preampDb: Float,
        filters: List<ParametricFilter>,
        rawText: String,
        warnings: List<String>,
        nowMs: Long = System.currentTimeMillis(),
    ): EqImportResult {
        if (filters.isEmpty()) {
            return EqImportResult.Error(
                title = "No Valid Filters Found",
                message = "The file did not contain any supported parametric EQ filters.",
                sourceFormat = sourceFormat,
            )
        }

        val mutableWarnings = warnings.toMutableList()
        val clampedPreamp = preampDb.coerceIn(FrequencyMapper.MIN_PREAMP_DB, FrequencyMapper.MAX_PREAMP_DB)
        if (kotlin.math.abs(preampDb - clampedPreamp) > 0.01f) {
            mutableWarnings.add("Preamp (${formatDb(preampDb)}) clamped to ${formatDb(clampedPreamp)}.")
        }

        val status = if (mutableWarnings.isEmpty()) {
            EqCompatibilityStatus.FULL
        } else {
            EqCompatibilityStatus.PARTIAL_WITH_WARNINGS
        }

        // Preserve parametric filters directly — DO NOT convert to graphic EQ automatically!
        val preset = EqPreset(
            id = "imp_" + UUID.randomUUID().toString().replace("-", "").take(12),
            name = name.trim().ifBlank { "$sourceApp Preset" },
            category = EqPresetCategory.IMPORTED,
            mode = EqMode.PARAMETRIC,
            preampDb = clampedPreamp,
            graphicBands10 = List(10) { 0f },
            parametricFilters = filters,
            sourceFormat = sourceFormat,
            sourceApp = sourceApp,
            originalBandCount = filters.size,
            originalConfigRaw = rawText,
            warnings = mutableWarnings.distinct(),
            createdAt = nowMs,
            updatedAt = nowMs,
        )

        val responseCurve = FrequencyMapper.buildParametricResponseCurve(filters, clampedPreamp)
        val filterTypes = filters.map { it.type }.distinct()

        return EqImportResult.Success(
            EqImportPreview(
                preset = preset,
                sourceFormat = sourceFormat,
                sourceApp = sourceApp,
                detectedBandCount = filters.size,
                detectedMode = EqMode.PARAMETRIC,
                preampDb = clampedPreamp,
                detectedFilterTypes = filterTypes,
                compatibilityStatus = status,
                warnings = mutableWarnings.distinct(),
                responseCurve = responseCurve,
                originalFilters = filters,
            )
        )
    }

    fun formatDb(db: Float): String = String.format(Locale.US, "%+.1f dB", db)
}
