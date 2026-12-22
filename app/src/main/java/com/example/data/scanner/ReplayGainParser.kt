package com.example.data.scanner

import com.example.domain.model.ReplayGainInfo
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.Locale

/**
 * Non-destructive ReplayGain metadata parser supporting:
 * - FLAC Vorbis comment metadata blocks (type 4)
 * - OGG Vorbis / Opus identification + comment header packets
 * - ID3v2.3 / ID3v2.4 TXXX frames (MP3, WAV with ID3 tag)
 * - MP4 / M4A freeform `----` iTunes metadata atoms
 *
 * Original audio files are opened read-only and never modified.
 * Malformed or missing tags are returned as nulls.
 */
object ReplayGainParser {

    private const val MAX_HEADER_BYTES = 1024 * 1024 * 4 // 4 MB cap for safety on huge cover art

    fun parseStream(inputStream: InputStream, extension: String? = null): ReplayGainInfo {
        val bis = if (inputStream is BufferedInputStream) inputStream else BufferedInputStream(inputStream)
        return try {
            val ext = extension?.lowercase(Locale.ROOT)
            bis.mark(64)
            val magic = ByteArray(16)
            val read = bis.read(magic)
            bis.reset()
            if (read < 4) return ReplayGainInfo()

            val tagMap = mutableMapOf<String, String>()
            when {
                // FLAC signature
                magic[0] == 'f'.code.toByte() && magic[1] == 'L'.code.toByte() &&
                    magic[2] == 'a'.code.toByte() && magic[3] == 'C'.code.toByte() -> {
                    parseFlac(bis, tagMap)
                }
                // ID3v2 signature (MP3 or tagged FLAC/WAV)
                magic[0] == 'I'.code.toByte() && magic[1] == 'D'.code.toByte() &&
                    magic[2] == '3'.code.toByte() -> {
                    parseId3v2(bis, tagMap)
                }
                // OGG signature
                magic[0] == 'O'.code.toByte() && magic[1] == 'g'.code.toByte() &&
                    magic[2] == 'g'.code.toByte() && magic[3] == 'S'.code.toByte() -> {
                    parseOgg(bis, tagMap)
                }
                // RIFF / WAV container (look for embedded id3 chunk)
                magic[0] == 'R'.code.toByte() && magic[1] == 'I'.code.toByte() &&
                    magic[2] == 'F'.code.toByte() && magic[3] == 'F'.code.toByte() -> {
                    parseWavId3(bis, tagMap)
                }
                // MP4 / M4A / ALAC ftyp box
                read >= 8 && magic[4] == 'f'.code.toByte() && magic[5] == 't'.code.toByte() &&
                    magic[6] == 'y'.code.toByte() && magic[7] == 'p'.code.toByte() -> {
                    parseMp4(bis, tagMap)
                }
                ext == "flac" -> parseFlac(bis, tagMap)
                ext == "mp3" -> parseId3v2(bis, tagMap)
                ext == "ogg" -> parseOgg(bis, tagMap)
                ext == "m4a" || ext == "alac" -> parseMp4(bis, tagMap)
            }
            buildReplayGainInfo(tagMap)
        } catch (_: Throwable) {
            ReplayGainInfo()
        }
    }

    internal fun parseGainDb(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim()
            .replace(Regex("(?i)\\s*db\\s*$"), "")
            .replace(',', '.')
            .trim()
        val value = cleaned.toFloatOrNull() ?: return null
        if (!value.isFinite() || value < -60f || value > 60f) return null
        return value
    }

    internal fun parsePeak(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val value = raw.trim().replace(',', '.').toFloatOrNull() ?: return null
        if (!value.isFinite() || value <= 0f || value > 16f) return null
        return value
    }

    private fun buildReplayGainInfo(tags: Map<String, String>): ReplayGainInfo {
        return ReplayGainInfo(
            trackGainDb = parseGainDb(tags["replaygain_track_gain"]),
            albumGainDb = parseGainDb(tags["replaygain_album_gain"]),
            trackPeak = parsePeak(tags["replaygain_track_peak"]),
            albumPeak = parsePeak(tags["replaygain_album_peak"]),
        )
    }

    private fun recordTagIfRelevant(out: MutableMap<String, String>, key: String, value: String) {
        val norm = key.trim().lowercase(Locale.ROOT)
        if (norm == "replaygain_track_gain" ||
            norm == "replaygain_album_gain" ||
            norm == "replaygain_track_peak" ||
            norm == "replaygain_album_peak"
        ) {
            val cleaned = value.trim()
            if (cleaned.isNotEmpty()) {
                out[norm] = cleaned
            }
        }
    }

    // --- FLAC Vorbis Comment (metadata block type 4) ---
    private fun parseFlac(stream: InputStream, out: MutableMap<String, String>) {
        val sig = readExactOrNull(stream, 4) ?: return
        if (String(sig, Charsets.US_ASCII) != "fLaC") return

        var isLast = false
        var bytesScanned = 4
        while (!isLast && bytesScanned < MAX_HEADER_BYTES) {
            val header = readExactOrNull(stream, 4) ?: return
            bytesScanned += 4
            isLast = (header[0].toInt() and 0x80) != 0
            val blockType = header[0].toInt() and 0x7F
            val length = ((header[1].toInt() and 0xFF) shl 16) or
                ((header[2].toInt() and 0xFF) shl 8) or
                (header[3].toInt() and 0xFF)
            if (length < 0 || length > MAX_HEADER_BYTES) return

            if (blockType == 4) {
                val data = readExactOrNull(stream, length) ?: return
                parseVorbisCommentBlock(data, 0, data.size, out)
                return
            } else {
                if (!skipFully(stream, length.toLong())) return
                bytesScanned += length
            }
        }
    }

    private fun parseVorbisCommentBlock(
        data: ByteArray,
        startOffset: Int,
        endOffset: Int,
        out: MutableMap<String, String>,
    ) {
        var pos = startOffset
        if (pos + 4 > endOffset) return
        val vendorLen = readIntLE(data, pos)
        pos += 4
        if (vendorLen < 0 || pos + vendorLen + 4 > endOffset) return
        pos += vendorLen
        val userCommentCount = readIntLE(data, pos)
        pos += 4
        if (userCommentCount < 0 || userCommentCount > 4096) return

        for (i in 0 until userCommentCount) {
            if (pos + 4 > endOffset) return
            val len = readIntLE(data, pos)
            pos += 4
            if (len < 0 || pos + len > endOffset) return
            val comment = String(data, pos, len, Charsets.UTF_8)
            pos += len
            val eq = comment.indexOf('=')
            if (eq > 0) {
                recordTagIfRelevant(out, comment.substring(0, eq), comment.substring(eq + 1))
            }
        }
    }

    // --- OGG Vorbis / Opus ---
    private fun parseOgg(stream: InputStream, out: MutableMap<String, String>) {
        val maxRead = 256 * 1024
        val buf = readUpTo(stream, maxRead)
        if (buf.isEmpty()) return

        // Concatenate payload of the first few Ogg pages (typically identification + comment headers)
        val payload = ByteArrayOutputStream()
        var pos = 0
        var pages = 0
        while (pos + 27 <= buf.size && pages < 6) {
            if (buf[pos] != 'O'.code.toByte() || buf[pos + 1] != 'g'.code.toByte() ||
                buf[pos + 2] != 'g'.code.toByte() || buf[pos + 3] != 'S'.code.toByte()
            ) break
            val segCount = buf[pos + 26].toInt() and 0xFF
            if (pos + 27 + segCount > buf.size) break
            var bodyLen = 0
            for (s in 0 until segCount) {
                bodyLen += buf[pos + 27 + s].toInt() and 0xFF
            }
            val bodyStart = pos + 27 + segCount
            val bodyEnd = (bodyStart + bodyLen).coerceAtMost(buf.size)
            payload.write(buf, bodyStart, bodyEnd - bodyStart)
            pos = bodyEnd
            pages++
        }

        val streamBytes = payload.toByteArray()
        // Search for Vorbis comment packet marker: 0x03 + "vorbis"
        val vorbisMarker = byteArrayOf(0x03, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte())
        val vorbisIdx = indexOfBytes(streamBytes, vorbisMarker)
        if (vorbisIdx >= 0) {
            parseVorbisCommentBlock(streamBytes, vorbisIdx + vorbisMarker.size, streamBytes.size, out)
            return
        }
        // Search for OpusTags marker: "OpusTags"
        val opusMarker = "OpusTags".toByteArray(Charsets.US_ASCII)
        val opusIdx = indexOfBytes(streamBytes, opusMarker)
        if (opusIdx >= 0) {
            parseVorbisCommentBlock(streamBytes, opusIdx + opusMarker.size, streamBytes.size, out)
        }
    }

    // --- ID3v2.3 / ID3v2.4 TXXX frames ---
    private fun parseId3v2(stream: InputStream, out: MutableMap<String, String>) {
        val header = readExactOrNull(stream, 10) ?: return
        if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) return
        val majorVersion = header[3].toInt() and 0xFF
        val flags = header[5].toInt() and 0xFF
        val tagSize = readSyncSafeInt(header, 6)
        if (tagSize <= 0 || tagSize > MAX_HEADER_BYTES) return

        val tagData = readExactOrNull(stream, tagSize) ?: return
        var pos = 0

        // Skip optional extended header
        if ((flags and 0x40) != 0 && pos + 4 <= tagData.size) {
            val extSize = if (majorVersion >= 4) readSyncSafeInt(tagData, pos) else readIntBE(tagData, pos)
            pos += if (majorVersion >= 4) extSize.coerceAtLeast(6) else (4 + extSize).coerceAtLeast(4)
        }

        while (pos + 10 <= tagData.size) {
            if (tagData[pos] == 0.toByte()) break
            val frameId = String(tagData, pos, 4, Charsets.ISO_8859_1)
            val frameSize = if (majorVersion >= 4) {
                readSyncSafeInt(tagData, pos + 4)
            } else {
                readIntBE(tagData, pos + 4)
            }
            pos += 10
            if (frameSize <= 0 || pos + frameSize > tagData.size) break

            if (frameId == "TXXX") {
                parseId3Txxx(tagData, pos, frameSize, out)
            }
            pos += frameSize
        }
    }

    private fun parseId3Txxx(data: ByteArray, offset: Int, size: Int, out: MutableMap<String, String>) {
        if (size < 2) return
        val encoding = data[offset].toInt() and 0xFF
        val contentStart = offset + 1
        val contentEnd = offset + size
        val (charset, nullLen) = when (encoding) {
            0 -> Charsets.ISO_8859_1 to 1
            1 -> Charsets.UTF_16 to 2
            2 -> Charsets.UTF_16BE to 2
            3 -> Charsets.UTF_8 to 1
            else -> Charsets.ISO_8859_1 to 1
        }
        val sepIndex = findNullTerminator(data, contentStart, contentEnd, nullLen)
        if (sepIndex < 0) return
        val desc = decodeText(data, contentStart, sepIndex, charset)
        val valStart = sepIndex + nullLen
        val value = if (valStart < contentEnd) {
            decodeText(data, valStart, contentEnd, charset).trimEnd('\u0000')
        } else {
            ""
        }
        recordTagIfRelevant(out, desc, value)
    }

    // --- WAV RIFF container scanning for optional `id3 ` / `ID3 ` chunk ---
    private fun parseWavId3(stream: InputStream, out: MutableMap<String, String>) {
        val riffHeader = readExactOrNull(stream, 12) ?: return
        if (String(riffHeader, 8, 4, Charsets.US_ASCII) != "WAVE") return
        var scanned = 12L
        while (scanned < 8L * 1024L * 1024L) {
            val chunkHeader = readExactOrNull(stream, 8) ?: return
            val chunkId = String(chunkHeader, 0, 4, Charsets.US_ASCII)
            val chunkSize = readIntLE(chunkHeader, 4).toLong() and 0xFFFFFFFFL
            scanned += 8L
            if (chunkSize > 256L * 1024L * 1024L) return

            if (chunkId.equals("id3 ", ignoreCase = true) && chunkSize >= 10L && chunkSize <= MAX_HEADER_BYTES) {
                val id3Bytes = readExactOrNull(stream, chunkSize.toInt()) ?: return
                parseId3v2(id3Bytes.inputStream(), out)
                return
            }
            val skipLen = chunkSize + (chunkSize and 1L)
            if (!skipFully(stream, skipLen)) return
            scanned += skipLen
        }
    }

    // --- MP4 / M4A freeform `----` atoms inside moov/udta/meta/ilst ---
    private fun parseMp4(stream: InputStream, out: MutableMap<String, String>) {
        val raw = readUpTo(stream, MAX_HEADER_BYTES)
        if (raw.size < 16) return
        val marker = byteArrayOf('-'.code.toByte(), '-'.code.toByte(), '-'.code.toByte(), '-'.code.toByte())
        var idx = indexOfBytes(raw, marker, 0)
        while (idx >= 4 && idx < raw.size) {
            val boxSize = readIntBE(raw, idx - 4)
            val boxStart = idx - 4
            if (boxSize in 16..65536 && boxStart + boxSize <= raw.size) {
                parseMp4FreeformBox(raw, boxStart + 8, boxStart + boxSize, out)
                idx = indexOfBytes(raw, marker, boxStart + boxSize)
            } else {
                idx = indexOfBytes(raw, marker, idx + 4)
            }
        }
    }

    private fun parseMp4FreeformBox(data: ByteArray, start: Int, end: Int, out: MutableMap<String, String>) {
        var pos = start
        var name: String? = null
        var value: String? = null
        while (pos + 8 <= end) {
            val subSize = readIntBE(data, pos)
            val subType = String(data, pos + 4, 4, Charsets.US_ASCII)
            if (subSize < 8 || pos + subSize > end) break
            when (subType) {
                "name" -> {
                    if (subSize > 12) {
                        name = String(data, pos + 12, subSize - 12, Charsets.UTF_8).trimEnd('\u0000')
                    }
                }
                "data" -> {
                    if (subSize > 16) {
                        value = String(data, pos + 16, subSize - 16, Charsets.UTF_8).trimEnd('\u0000')
                    }
                }
            }
            pos += subSize
        }
        if (name != null && value != null) {
            recordTagIfRelevant(out, name, value)
        }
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
            val toRead = minOf(chunk.size, maxBytes - total)
            val read = stream.read(chunk, 0, toRead)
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
}
