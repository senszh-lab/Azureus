package com.example.data.lyrics

import com.example.domain.model.LyricsLine
import com.example.domain.model.LyricsMetadata
import com.example.domain.model.LyricsSyncType
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.Locale

data class EmbeddedLyricsResult(
    val parsed: ParsedLyrics,
    val fieldName: String,
    val rawContent: String,
)

/**
 * Non-destructive embedded lyrics extractor mirroring [com.example.data.scanner.ReplayGainParser].
 * Supports:
 * - ID3v2.3 / ID3v2.4 `USLT` (unsynchronized lyrics), `SYLT` (synchronized lyrics),
 *   and `TXXX` (`LYRICS`, `UNSYNCEDLYRICS`, `SYNCEDLYRICS`)
 * - FLAC Vorbis comment metadata blocks (`LYRICS`, `UNSYNCEDLYRICS`, `SYNCEDLYRICS`, `USLT`)
 * - OGG Vorbis / Opus comment headers
 * - MP4 / M4A / ALAC standard `©lyr` atom and freeform `----` atoms
 * - WAV RIFF containers containing an embedded `id3 ` chunk
 *
 * Original audio files are opened read-only and malformed frames are skipped safely.
 */
object EmbeddedLyricsExtractor {

    private const val MAX_HEADER_BYTES = 4 * 1024 * 1024 // 4 MB cap for safety
    private val LYRIC_TAG_KEYS = setOf("lyrics", "unsyncedlyrics", "syncedlyrics", "uslt", "lyric", "unsynced lyrics")

    fun extractFromStream(inputStream: InputStream, extension: String? = null): EmbeddedLyricsResult? {
        val bis = if (inputStream is BufferedInputStream) inputStream else BufferedInputStream(inputStream)
        return try {
            val ext = extension?.lowercase(Locale.ROOT)
            bis.mark(64)
            val magic = ByteArray(16)
            val read = bis.read(magic)
            bis.reset()
            if (read < 4) return null

            val found = mutableListOf<RawLyricCandidate>()
            when {
                magic[0] == 'f'.code.toByte() && magic[1] == 'L'.code.toByte() &&
                    magic[2] == 'a'.code.toByte() && magic[3] == 'C'.code.toByte() -> parseFlac(bis, found)
                magic[0] == 'I'.code.toByte() && magic[1] == 'D'.code.toByte() &&
                    magic[2] == '3'.code.toByte() -> parseId3v2(bis, found)
                magic[0] == 'O'.code.toByte() && magic[1] == 'g'.code.toByte() &&
                    magic[2] == 'g'.code.toByte() && magic[3] == 'S'.code.toByte() -> parseOgg(bis, found)
                magic[0] == 'R'.code.toByte() && magic[1] == 'I'.code.toByte() &&
                    magic[2] == 'F'.code.toByte() && magic[3] == 'F'.code.toByte() -> parseWavId3(bis, found)
                read >= 8 && magic[4] == 'f'.code.toByte() && magic[5] == 't'.code.toByte() &&
                    magic[6] == 'y'.code.toByte() && magic[7] == 'p'.code.toByte() -> parseMp4(bis, found)
                ext == "flac" -> parseFlac(bis, found)
                ext == "mp3" -> parseId3v2(bis, found)
                ext == "ogg" -> parseOgg(bis, found)
                ext == "m4a" || ext == "alac" -> parseMp4(bis, found)
            }

            selectBestCandidate(found)
        } catch (_: Throwable) {
            null
        }
    }

    private fun selectBestCandidate(candidates: List<RawLyricCandidate>): EmbeddedLyricsResult? {
        if (candidates.isEmpty()) return null
        // Prefer explicitly synchronized lyrics (SYLT or LRC text) over plain text
        for (c in candidates) {
            if (c.preParsed != null && c.preParsed.lines.isNotEmpty()) {
                return EmbeddedLyricsResult(c.preParsed, c.fieldName, c.rawText)
            }
        }
        val parsedList = candidates.mapNotNull { c ->
            val parsed = LrcParser.parse(c.rawText).let { p ->
                if (!c.language.isNullOrBlank() && p.metadata.language.isNullOrBlank()) {
                    p.copy(metadata = p.metadata.copy(language = c.language))
                } else p
            }
            if (parsed.lines.isEmpty() && !parsed.isInstrumental) null
            else EmbeddedLyricsResult(parsed, c.fieldName, c.rawText)
        }
        return parsedList.firstOrNull { it.parsed.syncType == LyricsSyncType.SYNCED }
            ?: parsedList.firstOrNull()
    }

    // --- FLAC Vorbis Comment ---
    private fun parseFlac(stream: InputStream, out: MutableList<RawLyricCandidate>) {
        val sig = readExactOrNull(stream, 4) ?: return
        if (String(sig, Charsets.US_ASCII) != "fLaC") return

        var isLast = false
        var scanned = 4
        while (!isLast && scanned < MAX_HEADER_BYTES) {
            val header = readExactOrNull(stream, 4) ?: return
            scanned += 4
            isLast = (header[0].toInt() and 0x80) != 0
            val blockType = header[0].toInt() and 0x7F
            val length = ((header[1].toInt() and 0xFF) shl 16) or
                ((header[2].toInt() and 0xFF) shl 8) or
                (header[3].toInt() and 0xFF)
            if (length < 0 || length > MAX_HEADER_BYTES) return
            if (blockType == 4) {
                val data = readExactOrNull(stream, length) ?: return
                parseVorbisComments(data, 0, data.size, out)
                return
            } else {
                if (!skipFully(stream, length.toLong())) return
                scanned += length
            }
        }
    }

    private fun parseVorbisComments(
        data: ByteArray,
        start: Int,
        end: Int,
        out: MutableList<RawLyricCandidate>,
    ) {
        var pos = start
        if (pos + 4 > end) return
        val vendorLen = readIntLE(data, pos)
        pos += 4
        if (vendorLen < 0 || pos + vendorLen + 4 > end) return
        pos += vendorLen
        val count = readIntLE(data, pos)
        pos += 4
        if (count < 0 || count > 4096) return

        for (i in 0 until count) {
            if (pos + 4 > end) return
            val len = readIntLE(data, pos)
            pos += 4
            if (len < 0 || pos + len > end) return
            val comment = String(data, pos, len, Charsets.UTF_8)
            pos += len
            val eq = comment.indexOf('=')
            if (eq > 0) {
                val key = comment.substring(0, eq).trim().lowercase(Locale.ROOT)
                if (key in LYRIC_TAG_KEYS) {
                    val value = comment.substring(eq + 1).trim()
                    if (value.isNotEmpty()) {
                        out.add(RawLyricCandidate(fieldName = key.uppercase(Locale.ROOT), rawText = value))
                    }
                }
            }
        }
    }

    // --- OGG Vorbis / Opus ---
    private fun parseOgg(stream: InputStream, out: MutableList<RawLyricCandidate>) {
        val buf = readUpTo(stream, 512 * 1024)
        if (buf.isEmpty()) return
        val payload = ByteArrayOutputStream()
        var pos = 0
        var pages = 0
        while (pos + 27 <= buf.size && pages < 12) {
            if (buf[pos] != 'O'.code.toByte() || buf[pos + 1] != 'g'.code.toByte() ||
                buf[pos + 2] != 'g'.code.toByte() || buf[pos + 3] != 'S'.code.toByte()
            ) break
            val segCount = buf[pos + 26].toInt() and 0xFF
            if (pos + 27 + segCount > buf.size) break
            var bodyLen = 0
            for (s in 0 until segCount) bodyLen += buf[pos + 27 + s].toInt() and 0xFF
            val bodyStart = pos + 27 + segCount
            val bodyEnd = (bodyStart + bodyLen).coerceAtMost(buf.size)
            payload.write(buf, bodyStart, bodyEnd - bodyStart)
            pos = bodyEnd
            pages++
        }
        val bytes = payload.toByteArray()
        val vorbisMarker = byteArrayOf(0x03, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte())
        val vorbisIdx = indexOfBytes(bytes, vorbisMarker)
        if (vorbisIdx >= 0) {
            parseVorbisComments(bytes, vorbisIdx + vorbisMarker.size, bytes.size, out)
            return
        }
        val opusMarker = "OpusTags".toByteArray(Charsets.US_ASCII)
        val opusIdx = indexOfBytes(bytes, opusMarker)
        if (opusIdx >= 0) {
            parseVorbisComments(bytes, opusIdx + opusMarker.size, bytes.size, out)
        }
    }

    // --- ID3v2.3 / ID3v2.4 (USLT, SYLT, TXXX) ---
    private fun parseId3v2(stream: InputStream, out: MutableList<RawLyricCandidate>) {
        val header = readExactOrNull(stream, 10) ?: return
        if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) return
        val major = header[3].toInt() and 0xFF
        val flags = header[5].toInt() and 0xFF
        val tagSize = readSyncSafeInt(header, 6)
        if (tagSize <= 0 || tagSize > MAX_HEADER_BYTES) return

        val data = readExactOrNull(stream, tagSize) ?: return
        var pos = 0
        if ((flags and 0x40) != 0 && pos + 4 <= data.size) {
            val extSize = if (major >= 4) readSyncSafeInt(data, pos) else readIntBE(data, pos)
            pos += if (major >= 4) extSize.coerceAtLeast(6) else (4 + extSize).coerceAtLeast(4)
        }

        while (pos + 10 <= data.size) {
            if (data[pos] == 0.toByte()) break
            val frameId = String(data, pos, 4, Charsets.ISO_8859_1)
            val frameSize = if (major >= 4) readSyncSafeInt(data, pos + 4) else readIntBE(data, pos + 4)
            pos += 10
            if (frameSize <= 0 || pos + frameSize > data.size) break

            when (frameId) {
                "USLT" -> parseUslt(data, pos, frameSize, out)
                "SYLT" -> parseSylt(data, pos, frameSize, out)
                "TXXX" -> parseTxxx(data, pos, frameSize, out)
            }
            pos += frameSize
        }
    }

    private fun parseUslt(data: ByteArray, offset: Int, size: Int, out: MutableList<RawLyricCandidate>) {
        if (size < 5) return
        val encoding = data[offset].toInt() and 0xFF
        val language = String(data, offset + 1, 3, Charsets.ISO_8859_1).trim('\u0000', ' ').ifBlank { null }
        val (charset, nullLen) = id3Charset(encoding)
        val contentStart = offset + 4
        val contentEnd = offset + size
        val sep = findNullTerminator(data, contentStart, contentEnd, nullLen)
        val lyricsStart = if (sep >= 0) sep + nullLen else contentStart
        if (lyricsStart >= contentEnd) return
        val text = decodeText(data, lyricsStart, contentEnd, charset).trim()
        if (text.isNotEmpty()) {
            out.add(RawLyricCandidate(fieldName = "ID3_USLT", rawText = text, language = language))
        }
    }

    private fun parseSylt(data: ByteArray, offset: Int, size: Int, out: MutableList<RawLyricCandidate>) {
        if (size < 7) return
        val encoding = data[offset].toInt() and 0xFF
        val language = String(data, offset + 1, 3, Charsets.ISO_8859_1).trim('\u0000', ' ').ifBlank { null }
        val timeFormat = data[offset + 4].toInt() and 0xFF
        if (timeFormat != 2) return // Only millisecond timestamps (0x02) are reliable without MPEG frame rate
        val (charset, nullLen) = id3Charset(encoding)
        val contentEnd = offset + size
        val descEnd = findNullTerminator(data, offset + 6, contentEnd, nullLen)
        if (descEnd < 0) return

        var pos = descEnd + nullLen
        val lines = mutableListOf<LyricsLine>()
        val rawBuilder = StringBuilder()
        var order = 0
        while (pos < contentEnd) {
            val textEnd = findNullTerminator(data, pos, contentEnd, nullLen)
            if (textEnd < 0 || textEnd + nullLen + 4 > contentEnd) break
            val lineText = decodeText(data, pos, textEnd, charset).trim()
            val tsPos = textEnd + nullLen
            val tsMs = readIntBE(data, tsPos).toLong() and 0xFFFFFFFFL
            pos = tsPos + 4
            if (lineText.isNotEmpty()) {
                lines.add(LyricsLine(orderIndex = order++, timestampMs = tsMs, text = lineText))
                rawBuilder.append(com.example.domain.model.LyricsSyncEngine.formatLrcTimestamp(tsMs))
                    .append(' ').appendLine(lineText)
            }
        }
        if (lines.isNotEmpty()) {
            val sorted = lines.sortedBy { it.timestampMs ?: 0L }.mapIndexed { idx, l -> l.copy(orderIndex = idx) }
            val parsed = ParsedLyrics(
                syncType = LyricsSyncType.SYNCED,
                lines = sorted,
                plainText = sorted.joinToString("\n") { it.text },
                metadata = LyricsMetadata(language = language),
            )
            out.add(RawLyricCandidate("ID3_SYLT", rawBuilder.toString().trimEnd(), language, preParsed = parsed))
        }
    }

    private fun parseTxxx(data: ByteArray, offset: Int, size: Int, out: MutableList<RawLyricCandidate>) {
        if (size < 2) return
        val encoding = data[offset].toInt() and 0xFF
        val (charset, nullLen) = id3Charset(encoding)
        val contentStart = offset + 1
        val contentEnd = offset + size
        val sep = findNullTerminator(data, contentStart, contentEnd, nullLen)
        if (sep < 0) return
        val desc = decodeText(data, contentStart, sep, charset).trim().lowercase(Locale.ROOT)
        if (desc !in LYRIC_TAG_KEYS) return
        val valStart = sep + nullLen
        if (valStart >= contentEnd) return
        val value = decodeText(data, valStart, contentEnd, charset).trim()
        if (value.isNotEmpty()) {
            out.add(RawLyricCandidate(fieldName = "ID3_TXXX_${desc.uppercase(Locale.ROOT)}", rawText = value))
        }
    }

    // --- WAV RIFF embedded `id3 ` chunk ---
    private fun parseWavId3(stream: InputStream, out: MutableList<RawLyricCandidate>) {
        val riffHeader = readExactOrNull(stream, 12) ?: return
        if (String(riffHeader, 8, 4, Charsets.US_ASCII) != "WAVE") return
        var scanned = 12L
        while (scanned < 8L * 1024L * 1024L) {
            val chunkHeader = readExactOrNull(stream, 8) ?: return
            val chunkId = String(chunkHeader, 0, 4, Charsets.US_ASCII)
            val chunkSize = readIntLE(chunkHeader, 4).toLong() and 0xFFFFFFFFL
            scanned += 8L
            if (chunkSize > 256L * 1024L * 1024L) return
            if (chunkId.equals("id3 ", ignoreCase = true) && chunkSize in 10L..MAX_HEADER_BYTES.toLong()) {
                val id3Bytes = readExactOrNull(stream, chunkSize.toInt()) ?: return
                parseId3v2(id3Bytes.inputStream(), out)
                return
            }
            val skipLen = chunkSize + (chunkSize and 1L)
            if (!skipFully(stream, skipLen)) return
            scanned += skipLen
        }
    }

    // --- MP4 / M4A / ALAC (`©lyr` + `----`) ---
    private fun parseMp4(stream: InputStream, out: MutableList<RawLyricCandidate>) {
        val raw = readUpTo(stream, MAX_HEADER_BYTES)
        if (raw.size < 16) return

        // Standard iTunes lyrics atom: 0xA9 'l' 'y' 'r'
        val lyrMarker = byteArrayOf(0xA9.toByte(), 'l'.code.toByte(), 'y'.code.toByte(), 'r'.code.toByte())
        var idx = indexOfBytes(raw, lyrMarker, 0)
        while (idx >= 4 && idx < raw.size) {
            val boxSize = readIntBE(raw, idx - 4)
            val boxStart = idx - 4
            if (boxSize in 16..MAX_HEADER_BYTES && boxStart + boxSize <= raw.size) {
                parseMp4DataBox(raw, boxStart + 8, boxStart + boxSize)?.let { lyrics ->
                    out.add(RawLyricCandidate("MP4_LYR", lyrics))
                }
                idx = indexOfBytes(raw, lyrMarker, boxStart + boxSize)
            } else {
                idx = indexOfBytes(raw, lyrMarker, idx + 4)
            }
        }

        // Freeform `----` atoms
        val freeform = byteArrayOf('-'.code.toByte(), '-'.code.toByte(), '-'.code.toByte(), '-'.code.toByte())
        var fIdx = indexOfBytes(raw, freeform, 0)
        while (fIdx >= 4 && fIdx < raw.size) {
            val boxSize = readIntBE(raw, fIdx - 4)
            val boxStart = fIdx - 4
            if (boxSize in 16..MAX_HEADER_BYTES && boxStart + boxSize <= raw.size) {
                parseMp4Freeform(raw, boxStart + 8, boxStart + boxSize, out)
                fIdx = indexOfBytes(raw, freeform, boxStart + boxSize)
            } else {
                fIdx = indexOfBytes(raw, freeform, fIdx + 4)
            }
        }
    }

    private fun parseMp4DataBox(data: ByteArray, start: Int, end: Int): String? {
        var pos = start
        while (pos + 8 <= end) {
            val subSize = readIntBE(data, pos)
            val subType = String(data, pos + 4, 4, Charsets.US_ASCII)
            if (subSize < 8 || pos + subSize > end) break
            if (subType == "data" && subSize > 16) {
                return String(data, pos + 16, subSize - 16, Charsets.UTF_8).trim('\u0000', '\uFEFF').ifBlank { null }
            }
            pos += subSize
        }
        return null
    }

    private fun parseMp4Freeform(data: ByteArray, start: Int, end: Int, out: MutableList<RawLyricCandidate>) {
        var pos = start
        var name: String? = null
        var value: String? = null
        while (pos + 8 <= end) {
            val subSize = readIntBE(data, pos)
            val subType = String(data, pos + 4, 4, Charsets.US_ASCII)
            if (subSize < 8 || pos + subSize > end) break
            if (subType == "name" && subSize > 12) {
                name = String(data, pos + 12, subSize - 12, Charsets.UTF_8).trim('\u0000')
            } else if (subType == "data" && subSize > 16) {
                value = String(data, pos + 16, subSize - 16, Charsets.UTF_8).trim('\u0000', '\uFEFF')
            }
            pos += subSize
        }
        val key = name?.trim()?.lowercase(Locale.ROOT)
        if (key != null && key in LYRIC_TAG_KEYS && !value.isNullOrBlank()) {
            out.add(RawLyricCandidate("MP4_FREEFORM_${key.uppercase(Locale.ROOT)}", value.trim()))
        }
    }

    private fun id3Charset(encoding: Int): Pair<Charset, Int> = when (encoding) {
        0 -> Charsets.ISO_8859_1 to 1
        1 -> Charsets.UTF_16 to 2
        2 -> Charsets.UTF_16BE to 2
        3 -> Charsets.UTF_8 to 1
        else -> Charsets.ISO_8859_1 to 1
    }

    private fun decodeText(data: ByteArray, start: Int, end: Int, charset: Charset): String {
        if (start >= end) return ""
        return try {
            String(data, start, end - start, charset).trim('\u0000', '\uFEFF')
        } catch (_: Throwable) {
            ""
        }
    }

    private fun findNullTerminator(data: ByteArray, start: Int, end: Int, width: Int): Int {
        var i = start
        if (width == 2) {
            while (i + 1 < end) {
                if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) return i
                i += 2
            }
        } else {
            while (i < end) {
                if (data[i] == 0.toByte()) return i
                i++
            }
        }
        return -1
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray, fromIndex: Int = 0): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        outer@ for (i in fromIndex..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun readSyncSafeInt(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0x7F) shl 21) or
            ((data[offset + 1].toInt() and 0x7F) shl 14) or
            ((data[offset + 2].toInt() and 0x7F) shl 7) or
            (data[offset + 3].toInt() and 0x7F)

    private fun readIntBE(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)

    private fun readIntLE(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)

    private fun readExactOrNull(stream: InputStream, count: Int): ByteArray? {
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = stream.read(buf, offset, count - offset)
            if (read <= 0) return null
            offset += read
        }
        return buf
    }

    private fun readUpTo(stream: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val read = stream.read(chunk, 0, minOf(chunk.size, maxBytes - total))
            if (read <= 0) break
            out.write(chunk, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private fun skipFully(stream: InputStream, bytes: Long): Boolean {
        var remaining = bytes
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                try {
                    if (stream.read() == -1) return false
                    remaining--
                } catch (_: EOFException) {
                    return false
                }
            }
        }
        return true
    }

    private data class RawLyricCandidate(
        val fieldName: String,
        val rawText: String,
        val language: String? = null,
        val preParsed: ParsedLyrics? = null,
    )
}
