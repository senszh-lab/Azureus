package com.example.data.lyrics

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Safely decodes lyric files (.lrc / .txt) across UTF-8 (with or without BOM),
 * UTF-16 LE/BE, and legacy single-byte encodings (Windows-1252 / ISO-8859-1).
 */
object LyricsTextDecoder {

    private val windows1252: Charset = try {
        Charset.forName("windows-1252")
    } catch (_: Throwable) {
        Charsets.ISO_8859_1
    }

    fun decode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""

        // UTF-8 BOM
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8).stripBom()
        }

        // UTF-16 LE BOM
        if (bytes.size >= 2 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xFE.toByte()
        ) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE).stripBom()
        }

        // UTF-16 BE BOM
        if (bytes.size >= 2 &&
            bytes[0] == 0xFE.toByte() &&
            bytes[1] == 0xFF.toByte()
        ) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE).stripBom()
        }

        // Strict UTF-8 validation first
        val utf8Decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            utf8Decoder.decode(ByteBuffer.wrap(bytes)).toString().stripBom()
        } catch (_: CharacterCodingException) {
            // Legacy Windows-1252 / ISO-8859-1 fallback for older .lrc files
            String(bytes, windows1252).stripBom()
        }
    }

    private fun String.stripBom(): String = removePrefix("\uFEFF")
}
