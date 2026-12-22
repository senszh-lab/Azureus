package com.example.data.scanner

import com.example.domain.model.AudioCodec
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class ParsedAudioHeader(
    val codec: AudioCodec? = null,
    val bitDepth: Int? = null,
    val sampleRateHz: Int? = null,
    val bitrateKbps: Int? = null,
    val channelCount: Int? = null,
    val containerLabel: String? = null,
)

/**
 * Lightweight, safe binary header inspector for local audio files.
 * Extracts true sample rate, bit depth, and codec details (including distinguishing ALAC vs AAC
 * inside M4A containers) without inventing values for corrupted or missing headers.
 */
object AudioHeaderParser {

    private const val MAX_HEADER_BYTES = 256 * 1024 // 256 KB is enough for STREAMINFO, fmt, and most moov headers

    fun parseStream(input: InputStream, extensionHint: String?): ParsedAudioHeader {
        val bytes = readPrefix(input, MAX_HEADER_BYTES)
        if (bytes.size < 12) return ParsedAudioHeader()
        return parseBytes(bytes, extensionHint)
    }

    fun parseBytes(bytes: ByteArray, extensionHint: String? = null): ParsedAudioHeader {
        if (bytes.size < 12) return ParsedAudioHeader()

        // FLAC magic: "fLaC"
        if (bytes[0] == 'f'.code.toByte() &&
            bytes[1] == 'L'.code.toByte() &&
            bytes[2] == 'a'.code.toByte() &&
            bytes[3] == 'C'.code.toByte()
        ) {
            return parseFlacHeader(bytes)
        }

        // WAV magic: "RIFF....WAVE"
        if (bytes.matchesAscii(0, "RIFF") && bytes.matchesAscii(8, "WAVE")) {
            return parseWavHeader(bytes)
        }

        // OGG magic: "OggS"
        if (bytes.matchesAscii(0, "OggS")) {
            return parseOggHeader(bytes)
        }

        // MP4 / M4A magic: "....ftyp"
        if (bytes.matchesAscii(4, "ftyp")) {
            return parseMp4Header(bytes, extensionHint)
        }

        // ADTS AAC syncword (0xFFF0 / 0xFFF8)
        if ((bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xF6) == 0xF0) {
            return ParsedAudioHeader(codec = AudioCodec.AAC, containerLabel = "AAC")
        }

        // MP3 ID3 or frame sync
        if (bytes.matchesAscii(0, "ID3") ||
            ((bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xE0) == 0xE0)
        ) {
            return ParsedAudioHeader(codec = AudioCodec.MP3, containerLabel = "MP3")
        }

        return ParsedAudioHeader()
    }

    private fun parseFlacHeader(bytes: ByteArray): ParsedAudioHeader {
        // STREAMINFO metadata block immediately follows "fLaC" (offset 4: 4-byte header + 34-byte body)
        if (bytes.size < 42) {
            return ParsedAudioHeader(codec = AudioCodec.FLAC, containerLabel = "FLAC")
        }
        val blockType = bytes[4].toInt() and 0x7F
        val blockLength = ((bytes[5].toInt() and 0xFF) shl 16) or
            ((bytes[6].toInt() and 0xFF) shl 8) or
            (bytes[7].toInt() and 0xFF)

        if (blockType != 0 || blockLength < 18) {
            return ParsedAudioHeader(codec = AudioCodec.FLAC, containerLabel = "FLAC")
        }

        // Offset 8 + 10 = 18:
        // sampleRate (20 bits), channels-1 (3 bits), bitDepth-1 (5 bits)
        val b0 = bytes[18].toInt() and 0xFF
        val b1 = bytes[19].toInt() and 0xFF
        val b2 = bytes[20].toInt() and 0xFF
        val b3 = bytes[21].toInt() and 0xFF

        val sampleRateHz = (b0 shl 12) or (b1 shl 4) or (b2 ushr 4)
        val channels = ((b2 ushr 1) and 0x07) + 1
        val bitDepth = (((b2 and 0x01) shl 4) or (b3 ushr 4)) + 1

        return ParsedAudioHeader(
            codec = AudioCodec.FLAC,
            sampleRateHz = sampleRateHz.takeIf { it in 8_000..768_000 },
            bitDepth = bitDepth.takeIf { it in 8..32 },
            channelCount = channels.takeIf { it in 1..8 },
            containerLabel = "FLAC",
        )
    }

    private fun parseWavHeader(bytes: ByteArray): ParsedAudioHeader {
        var offset = 12
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        while (offset + 8 <= bytes.size) {
            val chunkSize = buf.getInt(offset + 4).toLong() and 0xFFFFFFFFL
            if (bytes.matchesAscii(offset, "fmt ") && offset + 24 <= bytes.size) {
                val channels = buf.getShort(offset + 10).toInt() and 0xFFFF
                val sampleRate = buf.getInt(offset + 12)
                val byteRate = buf.getInt(offset + 16)
                val bitsPerSample = buf.getShort(offset + 22).toInt() and 0xFFFF
                val bitrateKbps = if (byteRate > 0) ((byteRate.toLong() * 8L) / 1000L).toInt() else null
                return ParsedAudioHeader(
                    codec = AudioCodec.WAV,
                    sampleRateHz = sampleRate.takeIf { it in 8_000..768_000 },
                    bitDepth = bitsPerSample.takeIf { it in 8..64 },
                    bitrateKbps = bitrateKbps?.takeIf { it > 0 },
                    channelCount = channels.takeIf { it in 1..16 },
                    containerLabel = "WAV",
                )
            }
            val step = 8 + chunkSize + (chunkSize and 1L)
            if (step <= 0 || offset + step >= bytes.size) break
            offset += step.toInt()
        }
        return ParsedAudioHeader(codec = AudioCodec.WAV, containerLabel = "WAV")
    }

    private fun parseOggHeader(bytes: ByteArray): ParsedAudioHeader {
        // Look for Vorbis identification header: 0x01 + "vorbis"
        val vorbisIdx = findSequence(bytes, byteArrayOf(0x01, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte()))
        if (vorbisIdx != -1 && vorbisIdx + 24 <= bytes.size) {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val channels = bytes[vorbisIdx + 11].toInt() and 0xFF
            val sampleRate = buf.getInt(vorbisIdx + 12)
            val nominalBitrate = buf.getInt(vorbisIdx + 20)
            return ParsedAudioHeader(
                codec = AudioCodec.OGG,
                sampleRateHz = sampleRate.takeIf { it in 8_000..192_000 },
                bitrateKbps = nominalBitrate.takeIf { it > 0 }?.div(1000),
                channelCount = channels.takeIf { it in 1..16 },
                containerLabel = "OGG",
            )
        }

        // Look for OpusHead identification header
        val opusIdx = findAscii(bytes, "OpusHead")
        if (opusIdx != -1 && opusIdx + 16 <= bytes.size) {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val channels = bytes[opusIdx + 9].toInt() and 0xFF
            val sampleRate = buf.getInt(opusIdx + 12)
            return ParsedAudioHeader(
                codec = AudioCodec.OGG,
                sampleRateHz = sampleRate.takeIf { it in 8_000..192_000 } ?: 48_000,
                channelCount = channels.takeIf { it in 1..16 },
                containerLabel = "OGG",
            )
        }

        return ParsedAudioHeader(codec = AudioCodec.OGG, containerLabel = "OGG")
    }

    private fun parseMp4Header(bytes: ByteArray, extensionHint: String?): ParsedAudioHeader {
        val container = if (extensionHint.equals("m4a", ignoreCase = true)) "M4A" else "MP4"

        // Detect ALAC atom inside moov/trak/mdia/minf/stbl/stsd
        val alacIdx = findAscii(bytes, "alac")
        if (alacIdx != -1) {
            // Standard ALAC magic cookie (after 'alac' box header + version/flags) contains bitDepth at +5, sampleRate at +20
            var bitDepth: Int? = null
            var sampleRateHz: Int? = null
            var channelCount: Int? = null
            // Look for nested 'alac' magic cookie box
            val secondAlac = findAscii(bytes, "alac", startFrom = alacIdx + 4)
            val cookieStart = if (secondAlac != -1) secondAlac + 8 else alacIdx + 8
            if (cookieStart + 24 <= bytes.size) {
                val candidateDepth = bytes[cookieStart + 5].toInt() and 0xFF
                if (candidateDepth == 16 || candidateDepth == 20 || candidateDepth == 24 || candidateDepth == 32) {
                    bitDepth = candidateDepth
                }
                val candidateChannels = bytes[cookieStart + 9].toInt() and 0xFF
                if (candidateChannels in 1..16) {
                    channelCount = candidateChannels
                }
                val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
                val candidateRate = buf.getInt(cookieStart + 20)
                if (candidateRate in 8_000..384_000) {
                    sampleRateHz = candidateRate
                }
            }
            return ParsedAudioHeader(
                codec = AudioCodec.ALAC,
                bitDepth = bitDepth,
                sampleRateHz = sampleRateHz,
                channelCount = channelCount,
                containerLabel = container,
            )
        }

        // Detect AAC ('mp4a')
        val mp4aIdx = findAscii(bytes, "mp4a")
        if (mp4aIdx != -1) {
            return ParsedAudioHeader(
                codec = AudioCodec.AAC,
                containerLabel = container,
            )
        }

        return ParsedAudioHeader(
            codec = if (extensionHint.equals("m4a", ignoreCase = true)) AudioCodec.M4A else null,
            containerLabel = container,
        )
    }

    private fun readPrefix(input: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArray(maxBytes)
        var total = 0
        while (total < maxBytes) {
            val read = input.read(buffer, total, maxBytes - total)
            if (read <= 0) break
            total += read
        }
        return if (total == maxBytes) buffer else buffer.copyOf(total)
    }

    private fun ByteArray.matchesAscii(offset: Int, value: String): Boolean {
        if (offset < 0 || offset + value.length > size) return false
        for (i in value.indices) {
            if (this[offset + i] != value[i].code.toByte()) return false
        }
        return true
    }

    private fun findAscii(bytes: ByteArray, needle: String, startFrom: Int = 0): Int {
        return findSequence(bytes, needle.toByteArray(Charsets.US_ASCII), startFrom)
    }

    private fun findSequence(bytes: ByteArray, needle: ByteArray, startFrom: Int = 0): Int {
        if (needle.isEmpty() || bytes.size < needle.size) return -1
        val limit = bytes.size - needle.size
        for (i in startFrom..limit) {
            var matched = true
            for (j in needle.indices) {
                if (bytes[i + j] != needle[j]) {
                    matched = false
                    break
                }
            }
            if (matched) return i
        }
        return -1
    }
}
