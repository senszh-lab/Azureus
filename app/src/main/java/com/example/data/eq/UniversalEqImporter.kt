package com.example.data.eq

import com.example.data.eq.parsers.AzureusJsonParser
import com.example.data.eq.parsers.EqualizerApoGraphicEqParser
import com.example.data.eq.parsers.GenericEqCsvParser
import com.example.data.eq.parsers.GenericGraphicEqTxtParser
import com.example.data.eq.parsers.PeaceEqualizerParser
import com.example.data.eq.parsers.PowerampEqParser
import com.example.data.eq.parsers.WaveletEqParser
import com.example.domain.model.EqImportResult
import com.example.domain.model.EqSourceFormat

/**
 * Coordinates safe decoding, format detection, and delegation to dedicated parsers.
 * Never throws on malformed, unsupported, or wrongly encoded files.
 */
object UniversalEqImporter {

    fun importBytes(bytes: ByteArray, fileName: String? = null): EqImportResult {
        val (text, encodingWarning) = EqParsingUtils.decodeBytesSafely(bytes)
        if (text.isBlank()) {
            return EqImportResult.Error(
                title = "Unable to Read File",
                message = encodingWarning ?: "The selected file is empty.",
            )
        }
        val result = importText(text, fileName)
        if (encodingWarning != null && result is EqImportResult.Success) {
            return result.copy(
                preview = result.preview.copy(
                    warnings = (listOf(encodingWarning) + result.preview.warnings).distinct(),
                )
            )
        }
        return result
    }

    fun importText(rawText: String, fileName: String? = null, forcedFormat: EqSourceFormat? = null): EqImportResult {
        val text = rawText.removePrefix("\uFEFF")
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return EqImportResult.Error(
                title = "Empty File",
                message = "No equalizer data was found in the file.",
            )
        }

        return try {
            when (forcedFormat) {
                EqSourceFormat.AZUREUS_JSON -> AzureusJsonParser.parse(text, fileName)
                EqSourceFormat.POWERAMP_EQ -> PowerampEqParser.parse(text, fileName)
                EqSourceFormat.PEACE_APO -> PeaceEqualizerParser.parse(text, fileName)
                EqSourceFormat.WAVELET_EQ -> WaveletEqParser.parse(text, fileName)
                EqSourceFormat.EQUALIZER_APO_GRAPHIC_EQ -> EqualizerApoGraphicEqParser.parse(text, fileName)
                EqSourceFormat.GENERIC_CSV -> GenericEqCsvParser.parse(text, fileName)
                EqSourceFormat.GENERIC_GRAPHIC_TXT -> GenericGraphicEqTxtParser.parse(text, fileName)
                null -> detectAndParse(text, trimmed, fileName)
            }
        } catch (e: Throwable) {
            EqImportResult.Error(
                title = "Import Failed",
                message = "Unexpected format error: ${e.message ?: "malformed preset file"}.",
            )
        }
    }

    private fun detectAndParse(text: String, trimmed: String, fileName: String?): EqImportResult = when {
        AzureusJsonParser.matches(trimmed) -> AzureusJsonParser.parse(text, fileName)
        PowerampEqParser.matches(trimmed) -> PowerampEqParser.parse(text, fileName)
        PeaceEqualizerParser.matches(text) -> PeaceEqualizerParser.parse(text, fileName)
        trimmed.startsWith("{") || trimmed.startsWith("[") -> EqImportResult.Error(
            title = "Unsupported JSON Format",
            message = "This JSON file does not match Azureus or Poweramp EQ preset schemas.",
        )
        WaveletEqParser.matches(text, fileName) -> WaveletEqParser.parse(text, fileName)
        EqualizerApoGraphicEqParser.matches(text) -> EqualizerApoGraphicEqParser.parse(text, fileName)
        GenericEqCsvParser.matches(text, fileName) -> GenericEqCsvParser.parse(text, fileName)
        else -> GenericGraphicEqTxtParser.parse(text, fileName)
    }
}
