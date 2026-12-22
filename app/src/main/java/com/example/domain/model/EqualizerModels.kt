package com.example.domain.model

import java.util.Locale

enum class EqMode(val label: String) {
    GRAPHIC("Graphic"),
    PARAMETRIC("Parametric"),
}

enum class EqFilterType(
    val label: String,
    val shortCode: String,
    val usesQ: Boolean = true,
    val usesGain: Boolean = true,
) {
    PEAKING("Peaking", "PK", usesQ = true, usesGain = true),
    LOW_SHELF("Low Shelf", "LS", usesQ = true, usesGain = true),
    HIGH_SHELF("High Shelf", "HS", usesQ = true, usesGain = true),
    LOW_PASS("Low Pass", "LP", usesQ = true, usesGain = false),
    HIGH_PASS("High Pass", "HP", usesQ = true, usesGain = false),
    NOTCH("Notch", "NO", usesQ = true, usesGain = false),
    BAND_PASS("Band Pass", "BP", usesQ = true, usesGain = false),
    ;

    companion object {
        fun fromToken(raw: String?): EqFilterType? {
            if (raw.isNullOrBlank()) return null
            val norm = raw.trim().uppercase(Locale.ROOT)
                .replace("-", "")
                .replace("_", "")
                .replace(" ", "")
            return when {
                norm == "PK" || norm == "PEAK" || norm == "PEAKING" || norm == "PEQ" || norm == "BELL" || norm == "PKQ" -> PEAKING
                norm == "LS" || norm == "LSC" || norm == "LSQ" || norm == "LOWSHELF" || norm == "LOWSHELVING" || norm == "LSH" -> LOW_SHELF
                norm == "HS" || norm == "HSC" || norm == "HSQ" || norm == "HIGHSHELF" || norm == "HIGHSHELVING" || norm == "HSH" -> HIGH_SHELF
                norm == "LP" || norm == "LPQ" || norm == "LOWPASS" || norm == "LPF" -> LOW_PASS
                norm == "HP" || norm == "HPQ" || norm == "HIGHPASS" || norm == "HPF" -> HIGH_PASS
                norm == "NO" || norm == "NOTCH" || norm == "BR" -> NOTCH
                norm == "BP" || norm == "BANDPASS" || norm == "BPF" -> BAND_PASS
                else -> null
            }
        }
    }
}

enum class EqPresetCategory(val label: String) {
    BUILT_IN("Built-in"),
    CUSTOM("Custom"),
    IMPORTED("Imported"),
}

enum class EqSourceFormat(
    val displayName: String,
    val defaultSourceApp: String,
    val fileExtension: String,
) {
    EQUALIZER_APO_GRAPHIC_EQ("Equalizer APO GraphicEQ", "Equalizer APO", "txt"),
    PEACE_APO("Peace Equalizer APO", "Peace EQ", "txt"),
    POWERAMP_EQ("Poweramp EQ JSON", "Poweramp EQ", "json"),
    WAVELET_EQ("Wavelet GraphicEQ", "Wavelet", "txt"),
    AZUREUS_JSON("Azureus JSON", "Azureus", "json"),
    GENERIC_CSV("Generic EQ CSV", "CSV File", "csv"),
    GENERIC_GRAPHIC_TXT("Generic GraphicEQ TXT", "Text File", "txt"),
    ;

    companion object {
        fun fromStoredName(name: String?): EqSourceFormat? =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }
}

enum class EqExportFormat(
    val displayName: String,
    val mimeType: String,
    val extension: String,
    val description: String,
) {
    AZUREUS_JSON(
        displayName = "Azureus JSON",
        mimeType = "application/json",
        extension = "json",
        description = "Full lossless export preserving graphic bands, parametric filters, preamp, and metadata.",
    ),
    GENERIC_CSV(
        displayName = "Generic EQ CSV",
        mimeType = "text/csv",
        extension = "csv",
        description = "Spreadsheet-friendly table of frequency, gain, Q factor, and filter type.",
    ),
    EQUALIZER_APO_GRAPHIC_EQ(
        displayName = "Equalizer APO GraphicEQ TXT",
        mimeType = "text/plain",
        extension = "txt",
        description = "Universal GraphicEQ format compatible with Equalizer APO, Peace, and Wavelet.",
    ),
}

enum class EqCompatibilityStatus(val label: String) {
    FULL("Fully Compatible"),
    MAPPED_TO_GRAPHIC("Mapped to 10-Band"),
    PARTIAL_WITH_WARNINGS("Compatible with Warnings"),
}

data class EqBandPoint(
    val frequencyHz: Float,
    val gainDb: Float,
)

data class ParametricFilter(
    val id: String,
    val frequencyHz: Float,
    val gainDb: Float,
    val qFactor: Float = 1.41f,
    val type: EqFilterType = EqFilterType.PEAKING,
    val enabled: Boolean = true,
)

/**
 * Separately preserved original configuration from an imported file so
 * arbitrary band counts (5/15/31/64+) and parametric filters are never silently discarded.
 */
data class EqOriginalConfig(
    val sourceFormat: EqSourceFormat,
    val sourceApp: String,
    val originalBandCount: Int,
    val originalMode: EqMode,
    val rawText: String,
    val originalPoints: List<EqBandPoint> = emptyList(),
    val originalFilters: List<ParametricFilter> = emptyList(),
)

data class EqPreset(
    val id: String,
    val name: String,
    val category: EqPresetCategory,
    val mode: EqMode,
    val preampDb: Float = 0f,
    val graphicBands10: List<Float> = List(10) { 0f },
    val parametricFilters: List<ParametricFilter> = emptyList(),
    val sourceFormat: EqSourceFormat? = null,
    val sourceApp: String? = null,
    val originalBandCount: Int = if (mode == EqMode.PARAMETRIC) parametricFilters.size else graphicBands10.size,
    val originalConfigRaw: String? = null,
    val warnings: List<String> = emptyList(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val normalizedBands10: List<Float>
        get() = if (graphicBands10.size == 10) graphicBands10
        else List(10) { idx -> graphicBands10.getOrElse(idx) { 0f } }
}

data class EqImportPreview(
    val preset: EqPreset,
    val sourceFormat: EqSourceFormat,
    val sourceApp: String,
    val detectedBandCount: Int,
    val detectedMode: EqMode,
    val preampDb: Float,
    val detectedFilterTypes: List<EqFilterType>,
    val compatibilityStatus: EqCompatibilityStatus,
    val warnings: List<String>,
    val responseCurve: List<EqBandPoint>,
    val originalPoints: List<EqBandPoint> = emptyList(),
    val originalFilters: List<ParametricFilter> = emptyList(),
) {
    val canConvertParametricToGraphic: Boolean
        get() = detectedMode == EqMode.PARAMETRIC && originalFilters.isNotEmpty()
}

sealed interface EqImportResult {
    data class Success(val preview: EqImportPreview) : EqImportResult
    data class Error(
        val title: String,
        val message: String,
        val sourceFormat: EqSourceFormat? = null,
    ) : EqImportResult
}

data class EqualizerState(
    val isEnabled: Boolean = false,
    val mode: EqMode = EqMode.GRAPHIC,
    val preampDb: Float = 0f,
    val graphicBands10: List<Float> = List(10) { 0f },
    val parametricFilters: List<ParametricFilter> = emptyList(),
    val activePresetId: String? = BuiltInEqPresets.FLAT_ID,
    val activePresetName: String? = "Flat",
) {
    val normalizedBands10: List<Float>
        get() = if (graphicBands10.size == 10) graphicBands10
        else List(10) { idx -> graphicBands10.getOrElse(idx) { 0f } }
}

object BuiltInEqPresets {
    const val FLAT_ID = "builtin_flat"

    val all: List<EqPreset> = listOf(
        EqPreset(
            id = FLAT_ID,
            name = "Flat",
            category = EqPresetCategory.BUILT_IN,
            mode = EqMode.GRAPHIC,
            preampDb = 0f,
            graphicBands10 = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
            sourceApp = "Azureus",
        ),
        EqPreset(
            id = "builtin_bass_boost",
            name = "Deep Bass",
            category = EqPresetCategory.BUILT_IN,
            mode = EqMode.GRAPHIC,
            preampDb = -3.0f,
            graphicBands10 = listOf(5.0f, 4.5f, 3.0f, 1.0f, 0f, 0f, 0f, 0.5f, 1.0f, 0.5f),
            sourceApp = "Azureus",
        ),
        EqPreset(
            id = "builtin_vocal",
            name = "Vocal Presence",
            category = EqPresetCategory.BUILT_IN,
            mode = EqMode.GRAPHIC,
            preampDb = -1.5f,
            graphicBands10 = listOf(-2.0f, -1.5f, -0.5f, 0.5f, 2.5f, 3.5f, 2.5f, 1.0f, 0f, -0.5f),
            sourceApp = "Azureus",
        ),
        EqPreset(
            id = "builtin_acoustic",
            name = "Acoustic",
            category = EqPresetCategory.BUILT_IN,
            mode = EqMode.GRAPHIC,
            preampDb = -1.5f,
            graphicBands10 = listOf(2.5f, 2.0f, 1.0f, 0f, -0.5f, 0.5f, 1.5f, 2.5f, 2.0f, 1.0f),
            sourceApp = "Azureus",
        ),
        EqPreset(
            id = "builtin_electronic",
            name = "Electronic",
            category = EqPresetCategory.BUILT_IN,
            mode = EqMode.GRAPHIC,
            preampDb = -2.5f,
            graphicBands10 = listOf(4.0f, 3.5f, 1.0f, 0f, -1.5f, -0.5f, 1.0f, 2.5f, 3.5f, 3.0f),
            sourceApp = "Azureus",
        ),
        EqPreset(
            id = "builtin_late_night",
            name = "Late Night",
            category = EqPresetCategory.BUILT_IN,
            mode = EqMode.GRAPHIC,
            preampDb = -1.0f,
            graphicBands10 = listOf(2.0f, 1.5f, 0.5f, 0f, -0.5f, 0f, -0.5f, -1.0f, -1.5f, -2.0f),
            sourceApp = "Azureus",
        ),
        EqPreset(
            id = "builtin_studio_ref",
            name = "Studio Reference",
            category = EqPresetCategory.BUILT_IN,
            mode = EqMode.PARAMETRIC,
            preampDb = -1.5f,
            parametricFilters = listOf(
                ParametricFilter("ref_1", 105f, 1.5f, 0.71f, EqFilterType.LOW_SHELF),
                ParametricFilter("ref_2", 320f, -1.0f, 1.4f, EqFilterType.PEAKING),
                ParametricFilter("ref_3", 3200f, 1.2f, 2.0f, EqFilterType.PEAKING),
                ParametricFilter("ref_4", 10000f, 0.8f, 0.71f, EqFilterType.HIGH_SHELF),
            ),
            sourceApp = "Azureus",
        ),
    )
}
