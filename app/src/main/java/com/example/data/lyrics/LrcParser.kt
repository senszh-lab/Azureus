package com.example.data.lyrics

import com.example.domain.model.LyricsDocument
import com.example.domain.model.LyricsLine
import com.example.domain.model.LyricsMetadata
import com.example.domain.model.LyricsSourceType
import com.example.domain.model.LyricsSyncEngine
import com.example.domain.model.LyricsSyncType

/**
 * Result of parsing an LRC or plain text lyric payload.
 */
data class ParsedLyrics(
    val syncType: LyricsSyncType,
    val lines: List<LyricsLine>,
    val plainText: String,
    val metadata: LyricsMetadata,
    val isInstrumental: Boolean = false,
)

/**
 * Standards-tolerant LRC parser supporting:
 * - `[mm:ss.xx]`, `[mm:ss.xxx]`, `[mm:ss]`, and `[mm:ss:xx]` timestamps
 * - Multiple timestamps per line (e.g. `[00:12.00][01:04.50]Chorus`)
 * - Metadata tags: `[ar:]`, `[ti:]`, `[al:]`, `[au:]`, `[by:]`, `[length:]`, `[offset:]`, `[la:]`, `[lang:]`
 * - Enhanced inline word timestamps (`<00:12.34>`) cleaned for display
 * - Optional translations via same-timestamp duplicate line or ` || ` / `[tr:]` separator
 * - Safe handling of malformed lines without throwing
 */
object LrcParser {

    private val TIMESTAMP_PATTERN = Regex("""\[(\d{1,3}):([0-5]?\d)(?:[.:](\d{1,3}))?]""")
    private val METADATA_PATTERN = Regex("""^\[([a-zA-Z]{2,12}):\s*(.*?)\s*]$""")
    private val ENHANCED_WORD_TAG_PATTERN = Regex("""<\d{1,3}:[0-5]?\d(?:[.:]\d{1,3})?>""")
    private val INSTRUMENTAL_PATTERN = Regex("""^[\[\(\s]*(instrumental|inst\.?|no lyrics|music only)[\]\)\s]*$""", RegexOption.IGNORE_CASE)

    fun parse(rawInput: String): ParsedLyrics {
        val normalized = rawInput
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")

        if (normalized.isBlank()) {
            return ParsedLyrics(
                syncType = LyricsSyncType.PLAIN,
                lines = emptyList(),
                plainText = "",
                metadata = LyricsMetadata(),
                isInstrumental = false,
            )
        }

        val tags = linkedMapOf<String, String>()
        val timedEntries = mutableListOf<TimedEntry>()
        val untimedLines = mutableListOf<String>()

        var entrySeq = 0
        for (rawLine in normalized.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            // Check metadata tag lines first (e.g. [ar:Artist])
            val metaMatch = METADATA_PATTERN.matchEntire(line)
            if (metaMatch != null) {
                val key = metaMatch.groupValues[1].lowercase()
                val value = metaMatch.groupValues[2].trim()
                if (key.toIntOrNull() == null && value.isNotEmpty()) {
                    tags[key] = value
                    continue
                }
            }

            // Collect leading timestamps on the line
            var cursor = 0
            val timestamps = mutableListOf<Long>()
            while (cursor < line.length) {
                val match = TIMESTAMP_PATTERN.matchAt(line, cursor) ?: break
                val ms = parseTimestampMs(
                    minutesRaw = match.groupValues[1],
                    secondsRaw = match.groupValues[2],
                    fractionRaw = match.groupValues[3],
                )
                if (ms != null) {
                    timestamps.add(ms)
                }
                cursor = match.range.last + 1
            }

            if (timestamps.isNotEmpty()) {
                val rawBody = line.substring(cursor)
                    .replace(ENHANCED_WORD_TAG_PATTERN, "")
                    .trim()

                // Optional explicit translation separator `text || translation`
                val (textPart, inlineTranslation) = splitInlineTranslation(rawBody)
                val isRepeated = timestamps.size > 1
                for (ts in timestamps) {
                    timedEntries.add(
                        TimedEntry(
                            timestampMs = ts,
                            text = textPart,
                            translation = inlineTranslation,
                            isRepeated = isRepeated,
                            sequence = entrySeq++,
                        )
                    )
                }
            } else {
                // Skip pure broken bracket metadata fragments like `[offset:abc]`
                val maybeBrokenMeta = line.startsWith("[") && line.endsWith("]") && line.contains(':')
                if (maybeBrokenMeta) {
                    val key = line.substring(1, line.indexOf(':')).trim().lowercase()
                    if (key in KNOWN_METADATA_KEYS) continue
                }
                untimedLines.add(line)
            }
        }

        val metadata = buildMetadata(tags)

        if (timedEntries.isNotEmpty()) {
            val sorted = timedEntries.sortedWith(compareBy<TimedEntry> { it.timestampMs }.thenBy { it.sequence })
            val merged = mergeTranslationsAndClean(sorted)
            val finalLines = merged.mapIndexed { idx, entry ->
                LyricsLine(
                    orderIndex = idx,
                    timestampMs = entry.timestampMs,
                    text = entry.text,
                    translation = entry.translation,
                    isRepeatedTimestamp = entry.isRepeated,
                )
            }
            val plain = finalLines.mapNotNull { it.text.takeIf(String::isNotBlank) }.joinToString("\n")
            val isInst = isInstrumentalContent(finalLines.map { it.text })
            return ParsedLyrics(
                syncType = if (isInst) LyricsSyncType.INSTRUMENTAL else LyricsSyncType.SYNCED,
                lines = if (isInst) emptyList() else finalLines,
                plainText = if (isInst) "" else plain,
                metadata = metadata,
                isInstrumental = isInst,
            )
        }

        // No valid timestamps found -> fall back to plain text lyrics
        return PlainLyricsParser.parse(normalized, metadata)
    }

    /** Formats a [LyricsDocument] into clean, standards-compliant LRC text. */
    fun formatToLrc(document: LyricsDocument): String {
        val sb = StringBuilder()
        document.metadata.title?.takeIf { it.isNotBlank() }?.let { sb.appendLine("[ti:$it]") }
        document.metadata.artist?.takeIf { it.isNotBlank() }?.let { sb.appendLine("[ar:$it]") }
        document.metadata.album?.takeIf { it.isNotBlank() }?.let { sb.appendLine("[al:$it]") }
        document.metadata.language?.takeIf { it.isNotBlank() }?.let { sb.appendLine("[la:$it]") }
        if (document.offsetMs != 0L) {
            sb.appendLine("[offset:${document.offsetMs}]")
        }
        if (sb.isNotEmpty()) sb.appendLine()

        val sorted = document.lines.sortedWith(
            compareBy<LyricsLine> { it.timestampMs ?: Long.MAX_VALUE }.thenBy { it.orderIndex }
        )
        for (line in sorted) {
            val ts = line.timestampMs
            if (ts != null) {
                sb.append(LyricsSyncEngine.formatLrcTimestamp(ts))
                sb.append(' ')
            }
            sb.append(line.text)
            if (!line.translation.isNullOrBlank()) {
                sb.append(" || ").append(line.translation)
            }
            sb.appendLine()
        }
        return sb.toString().trimEnd()
    }

    fun isInstrumentalText(text: String): Boolean {
        val trimmed = text.trim()
        return trimmed.isNotEmpty() && INSTRUMENTAL_PATTERN.matches(trimmed)
    }

    private fun isInstrumentalContent(lines: List<String>): Boolean {
        val nonBlank = lines.map { it.trim() }.filter { it.isNotEmpty() }
        return nonBlank.size == 1 && isInstrumentalText(nonBlank.first())
    }

    private fun splitInlineTranslation(body: String): Pair<String, String?> {
        val sep = body.indexOf(" || ")
        return if (sep > 0) {
            body.substring(0, sep).trim() to body.substring(sep + 4).trim().ifBlank { null }
        } else {
            body to null
        }
    }

    /**
     * When two consecutive lines share the exact same timestamp and the second is not
     * already an explicit translation, treat the second as a translation only when it is
     * non-blank and differs from the primary text (common bilingual LRC convention).
     * Pure duplicate identical lyric lines are preserved so chorus repeats still highlight cleanly.
     */
    private fun mergeTranslationsAndClean(sorted: List<TimedEntry>): List<TimedEntry> {
        val out = mutableListOf<TimedEntry>()
        var i = 0
        while (i < sorted.size) {
            val current = sorted[i]
            if (current.text.isBlank()) {
                // Skip trailing empty separator tags except when they clear the last active line
                if (out.isNotEmpty() && out.last().text.isNotBlank()) {
                    out.add(current)
                }
                i++
                continue
            }
            if (i + 1 < sorted.size) {
                val next = sorted[i + 1]
                if (next.timestampMs == current.timestampMs &&
                    current.translation == null &&
                    next.translation == null &&
                    next.text.isNotBlank() &&
                    !next.text.equals(current.text, ignoreCase = true) &&
                    !current.isRepeated &&
                    !next.isRepeated
                ) {
                    out.add(current.copy(translation = next.text))
                    i += 2
                    continue
                }
            }
            out.add(current)
            i++
        }
        return out
    }

    private fun parseTimestampMs(minutesRaw: String, secondsRaw: String, fractionRaw: String): Long? {
        val minutes = minutesRaw.toLongOrNull() ?: return null
        val seconds = secondsRaw.toLongOrNull() ?: return null
        if (minutes < 0L || minutes > 600L || seconds < 0L || seconds >= 60L) return null
        val millis = when (fractionRaw.length) {
            0 -> 0L
            1 -> (fractionRaw.toLongOrNull() ?: return null) * 100L
            2 -> (fractionRaw.toLongOrNull() ?: return null) * 10L
            3 -> fractionRaw.toLongOrNull() ?: return null
            else -> return null
        }
        return minutes * 60_000L + seconds * 1_000L + millis
    }

    private fun buildMetadata(tags: Map<String, String>): LyricsMetadata {
        val offsetMs = tags["offset"]?.replace("+", "")?.toLongOrNull()
            ?.let { LyricsSyncEngine.clampOffset(it) } ?: 0L
        val lengthMs = tags["length"]?.let(::parseLengthMs)
        return LyricsMetadata(
            title = tags["ti"],
            artist = tags["ar"],
            album = tags["al"],
            author = tags["au"],
            by = tags["by"],
            language = tags["la"] ?: tags["lang"],
            lengthMs = lengthMs,
            embeddedOffsetMs = offsetMs,
            rawTags = tags,
        )
    }

    private fun parseLengthMs(raw: String): Long? {
        val parts = raw.trim().split(':')
        return when (parts.size) {
            2 -> {
                val m = parts[0].toLongOrNull() ?: return null
                val s = parts[1].toLongOrNull() ?: return null
                if (m < 0 || s !in 0..59) null else (m * 60L + s) * 1000L
            }
            1 -> parts[0].toLongOrNull()?.takeIf { it > 0L }?.times(1000L)
            else -> null
        }
    }

    private val KNOWN_METADATA_KEYS = setOf("ar", "ti", "al", "au", "by", "offset", "length", "re", "ve", "la", "lang")

    private data class TimedEntry(
        val timestampMs: Long,
        val text: String,
        val translation: String?,
        val isRepeated: Boolean,
        val sequence: Int,
    )
}

/**
 * Normalizes plain unsynchronized lyrics (.txt / embedded USLT / provider plainLyrics).
 */
object PlainLyricsParser {

    fun parse(rawInput: String, metadata: LyricsMetadata = LyricsMetadata()): ParsedLyrics {
        val normalized = rawInput
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .trim()

        if (normalized.isEmpty()) {
            return ParsedLyrics(
                syncType = LyricsSyncType.PLAIN,
                lines = emptyList(),
                plainText = "",
                metadata = metadata,
                isInstrumental = false,
            )
        }

        if (LrcParser.isInstrumentalText(normalized)) {
            return ParsedLyrics(
                syncType = LyricsSyncType.INSTRUMENTAL,
                lines = emptyList(),
                plainText = "",
                metadata = metadata,
                isInstrumental = true,
            )
        }

        val rawLines = normalized.split('\n')
        val outLines = mutableListOf<LyricsLine>()
        var lastWasBlank = false
        for (raw in rawLines) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                if (!lastWasBlank && outLines.isNotEmpty()) {
                    outLines.add(LyricsLine(orderIndex = outLines.size, timestampMs = null, text = ""))
                    lastWasBlank = true
                }
            } else {
                outLines.add(LyricsLine(orderIndex = outLines.size, timestampMs = null, text = trimmed))
                lastWasBlank = false
            }
        }
        if (outLines.lastOrNull()?.text?.isEmpty() == true) {
            outLines.removeAt(outLines.lastIndex)
        }

        return ParsedLyrics(
            syncType = LyricsSyncType.PLAIN,
            lines = outLines,
            plainText = outLines.joinToString("\n") { it.text },
            metadata = metadata,
            isInstrumental = false,
        )
    }

    /** Convenience helper to build a [LyricsDocument] from parsed content. */
    fun toDocument(
        id: String,
        trackId: String,
        sourceType: LyricsSourceType,
        parsed: ParsedLyrics,
        providerName: String? = null,
        providerTrackId: String? = null,
        providerAttribution: String? = null,
        language: String? = parsed.metadata.language,
        isManualOverride: Boolean = false,
        offsetMs: Long = parsed.metadata.embeddedOffsetMs,
        rawContent: String? = null,
        nowMs: Long = System.currentTimeMillis(),
        cachedAtMs: Long? = null,
    ): LyricsDocument {
        return LyricsDocument(
            id = id,
            trackId = trackId,
            sourceType = if (parsed.isInstrumental) LyricsSourceType.INSTRUMENTAL else sourceType,
            syncType = if (parsed.isInstrumental) LyricsSyncType.INSTRUMENTAL else parsed.syncType,
            providerName = providerName,
            providerTrackId = providerTrackId,
            providerAttribution = providerAttribution,
            language = language ?: parsed.metadata.language,
            isInstrumental = parsed.isInstrumental,
            isManualOverride = isManualOverride,
            offsetMs = LyricsSyncEngine.clampOffset(offsetMs),
            lines = parsed.lines,
            plainText = parsed.plainText,
            rawContent = rawContent,
            metadata = parsed.metadata,
            updatedAtMs = nowMs,
            cachedAtMs = cachedAtMs,
        )
    }
}
