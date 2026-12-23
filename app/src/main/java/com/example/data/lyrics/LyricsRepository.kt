package com.example.data.lyrics

import android.content.Context
import android.net.Uri
import com.example.data.local.LyricsDao
import com.example.data.local.LyricsLineEntity
import com.example.data.local.LyricsSearchCacheEntity
import com.example.data.local.ScannedFolderDao
import com.example.data.local.TrackLyricsEntity
import com.example.data.local.TrackLyricsOffsetEntity
import com.example.data.local.TrackLyricsWithLines
import com.example.data.lyrics.providers.LrclibLyricsProvider
import com.example.data.lyrics.providers.LyricsProvider
import com.example.domain.model.LyricsDocument
import com.example.domain.model.LyricsLine
import com.example.domain.model.LyricsMetadata
import com.example.domain.model.LyricsSearchQuery
import com.example.domain.model.LyricsSearchResult
import com.example.domain.model.LyricsSourceType
import com.example.domain.model.LyricsSyncEngine
import com.example.domain.model.LyricsSyncType
import com.example.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Coordinates all lyric sources (Room cache, Manual overrides, Local `.lrc`,
 * Embedded audio tags, Local `.txt`, and documented online providers like LRCLIB).
 *
 * Guarantees:
 * - Never blocks the main thread
 * - Deduplicates lyrics records per `(trackId, sourceType)`
 * - Caches online lyrics and negative search results in Room to avoid repeated calls
 * - Persists per-track sync offsets independently of lyric source
 */
class LyricsRepository(
    private val context: Context?,
    private val lyricsDao: LyricsDao,
    private val scannedFolderDao: ScannedFolderDao? = null,
    private val providers: List<LyricsProvider> = listOf(LrclibLyricsProvider()),
    private val localLocator: LocalLyricsLocator? = context?.let { LocalLyricsLocator(it, scannedFolderDao) },
    private val clockMs: () -> Long = System::currentTimeMillis,
) {

    val availableProviders: List<LyricsProvider>
        get() = providers.filter { it.isConfigured }

    fun observeLyricsForTrack(trackId: String): Flow<LyricsDocument?> =
        lyricsDao.observePrimaryForTrack(trackId).map { it?.toDomain() }

    fun observeOffsetForTrack(trackId: String): Flow<Long> =
        lyricsDao.observeOffsetForTrack(trackId).map { it ?: 0L }

    suspend fun getOffsetForTrack(trackId: String): Long = withContext(Dispatchers.IO) {
        lyricsDao.getOffsetForTrack(trackId) ?: 0L
    }

    suspend fun setOffsetForTrack(trackId: String, offsetMs: Long) = withContext(Dispatchers.IO) {
        val clamped = LyricsSyncEngine.clampOffset(offsetMs)
        if (clamped == 0L) {
            lyricsDao.clearOffset(trackId)
        } else {
            lyricsDao.upsertOffset(
                TrackLyricsOffsetEntity(
                    trackId = trackId,
                    offsetMs = clamped,
                    updatedAtMs = clockMs(),
                )
            )
        }
    }

    /**
     * Resolves the best available lyrics for [track] using strict priority order:
     * 1. Manual / Custom lyrics saved by the user
     * 2. Existing cached Room lyrics (local or online)
     * 3. Sidecar `.lrc` file
     * 4. Embedded audio metadata (`SYLT`, `USLT`, `TXXX`, Vorbis `LYRICS`, MP4 `©lyr`)
     * 5. Sidecar `.txt` file
     * 6. Optional online lookup via configured [LyricsProvider] (cached offline in Room)
     */
    suspend fun resolveForTrack(
        track: Track,
        allowOnlineLookup: Boolean = true,
        forceRefresh: Boolean = false,
    ): LyricsDocument? = withContext(Dispatchers.IO) {
        val persistedOffset = lyricsDao.getOffsetForTrack(track.id)

        // 1. Always honor user manual lyrics first
        val manual = lyricsDao.getByTrackAndSource(track.id, LyricsSourceType.MANUAL.name)?.toDomain()
        if (manual != null) {
            return@withContext manual.copy(offsetMs = persistedOffset ?: manual.offsetMs)
        }

        // 2. Return cached lyrics immediately unless forcing a refresh
        if (!forceRefresh) {
            val cached = lyricsDao.getPrimaryForTrack(track.id)?.toDomain()
            if (cached != null) {
                return@withContext cached.copy(offsetMs = persistedOffset ?: cached.offsetMs)
            }
        }

        // 3. Matching sidecar .lrc file
        localLocator?.findSidecar(track, "lrc")?.let { sidecar ->
            val doc = PlainLyricsParser.toDocument(
                id = stableDocId(track.id, LyricsSourceType.LOCAL_LRC),
                trackId = track.id,
                sourceType = LyricsSourceType.LOCAL_LRC,
                parsed = sidecar.parsed,
                providerName = sidecar.displayName,
                providerAttribution = "Local file: ${sidecar.displayName}",
                offsetMs = persistedOffset ?: sidecar.parsed.metadata.embeddedOffsetMs,
                rawContent = sidecar.rawContent,
                nowMs = clockMs(),
            )
            saveDocument(doc)
            return@withContext doc
        }

        // 4. Embedded audio metadata
        extractEmbeddedForTrack(track)?.let { embedded ->
            val source = if (embedded.parsed.isInstrumental) LyricsSourceType.INSTRUMENTAL else LyricsSourceType.EMBEDDED
            val doc = PlainLyricsParser.toDocument(
                id = stableDocId(track.id, source),
                trackId = track.id,
                sourceType = source,
                parsed = embedded.parsed,
                providerName = embedded.fieldName,
                providerAttribution = "Embedded tag (${embedded.fieldName})",
                offsetMs = persistedOffset ?: embedded.parsed.metadata.embeddedOffsetMs,
                rawContent = embedded.rawContent,
                nowMs = clockMs(),
            )
            saveDocument(doc)
            return@withContext doc
        }

        // 5. Matching sidecar .txt file
        localLocator?.findSidecar(track, "txt")?.let { sidecar ->
            val doc = PlainLyricsParser.toDocument(
                id = stableDocId(track.id, LyricsSourceType.LOCAL_TXT),
                trackId = track.id,
                sourceType = LyricsSourceType.LOCAL_TXT,
                parsed = sidecar.parsed,
                providerName = sidecar.displayName,
                providerAttribution = "Local file: ${sidecar.displayName}",
                offsetMs = persistedOffset ?: 0L,
                rawContent = sidecar.rawContent,
                nowMs = clockMs(),
            )
            saveDocument(doc)
            return@withContext doc
        }

        // 6. Optional documented online provider lookup (cached for offline use + negative TTL)
        if (allowOnlineLookup) {
            val cacheKey = "auto|${track.id}"
            val cachedSearch = lyricsDao.getSearchCache(cacheKey)
            val now = clockMs()
            val cacheFresh = cachedSearch != null && (now - cachedSearch.searchedAtMs) < NEGATIVE_CACHE_TTL_MS
            if (forceRefresh || !cacheFresh) {
                for (provider in availableProviders) {
                    val result = provider.getBestMatch(track).getOrNull()
                    if (result != null) {
                        val doc = applySearchResultInternal(track.id, result, persistedOffset)
                        lyricsDao.upsertSearchCache(
                            LyricsSearchCacheEntity(
                                cacheKey = cacheKey,
                                searchedAtMs = now,
                                foundAny = true,
                                resultsJson = encodeResultsJson(listOf(result)),
                            )
                        )
                        return@withContext doc
                    }
                }
                // Record negative cache so we don't repeatedly query the provider for the same track
                lyricsDao.upsertSearchCache(
                    LyricsSearchCacheEntity(
                        cacheKey = cacheKey,
                        searchedAtMs = now,
                        foundAny = false,
                        resultsJson = null,
                    )
                )
            }
        }

        // Fallback if forceRefresh was triggered and nothing new was found
        if (forceRefresh) {
            val existing = lyricsDao.getPrimaryForTrack(track.id)?.toDomain()
            if (existing != null) {
                return@withContext existing.copy(offsetMs = persistedOffset ?: existing.offsetMs)
            }
        }
        null
    }

    suspend fun searchProviders(
        query: LyricsSearchQuery,
        forceNetwork: Boolean = false,
    ): Result<List<LyricsSearchResult>> = withContext(Dispatchers.IO) {
        if (!query.hasCriteria) return@withContext Result.success(emptyList())
        if (availableProviders.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("No online lyrics provider is configured."))
        }

        val cacheKey = "search|${query.normalizedKey()}"
        val now = clockMs()
        if (!forceNetwork) {
            val cached = lyricsDao.getSearchCache(cacheKey)
            if (cached != null && (now - cached.searchedAtMs) < SEARCH_CACHE_TTL_MS) {
                val decoded = cached.resultsJson?.let(::decodeResultsJson).orEmpty()
                return@withContext Result.success(decoded)
            }
        }

        val aggregated = mutableListOf<LyricsSearchResult>()
        var lastError: Throwable? = null
        var anySuccess = false

        for (provider in availableProviders) {
            val res = provider.search(query)
            if (res.isSuccess) {
                anySuccess = true
                aggregated.addAll(res.getOrDefault(emptyList()))
            } else {
                lastError = res.exceptionOrNull()
            }
        }

        if (!anySuccess && lastError != null) {
            return@withContext Result.failure(lastError)
        }

        val deduped = aggregated.distinctBy { "${it.providerId}:${it.providerTrackId}" }
        lyricsDao.upsertSearchCache(
            LyricsSearchCacheEntity(
                cacheKey = cacheKey,
                searchedAtMs = now,
                foundAny = deduped.isNotEmpty(),
                resultsJson = if (deduped.isNotEmpty()) encodeResultsJson(deduped) else null,
            )
        )
        Result.success(deduped)
    }

    suspend fun applySearchResult(trackId: String, result: LyricsSearchResult): LyricsDocument =
        withContext(Dispatchers.IO) {
            val persistedOffset = lyricsDao.getOffsetForTrack(trackId)
            applySearchResultInternal(trackId, result, persistedOffset)
        }

    private suspend fun applySearchResultInternal(
        trackId: String,
        result: LyricsSearchResult,
        persistedOffset: Long?,
    ): LyricsDocument {
        val now = clockMs()
        val raw = when {
            result.isInstrumental -> ""
            result.hasSyncedLyrics -> result.syncedLyricsRaw.orEmpty()
            else -> result.plainLyricsRaw.orEmpty()
        }
        val parsed = when {
            result.isInstrumental -> ParsedLyrics(
                syncType = LyricsSyncType.INSTRUMENTAL,
                lines = emptyList(),
                plainText = "",
                metadata = LyricsMetadata(
                    title = result.title,
                    artist = result.artist,
                    album = result.album,
                    language = result.language,
                ),
                isInstrumental = true,
            )
            result.hasSyncedLyrics -> LrcParser.parse(raw)
            else -> PlainLyricsParser.parse(raw)
        }
        val sourceType = if (result.isInstrumental) LyricsSourceType.INSTRUMENTAL else LyricsSourceType.ONLINE
        val doc = PlainLyricsParser.toDocument(
            id = stableDocId(trackId, sourceType),
            trackId = trackId,
            sourceType = sourceType,
            parsed = parsed,
            providerName = result.providerName,
            providerTrackId = result.providerTrackId,
            providerAttribution = result.attribution,
            language = result.language ?: parsed.metadata.language,
            isManualOverride = false,
            offsetMs = persistedOffset ?: parsed.metadata.embeddedOffsetMs,
            rawContent = raw.ifBlank { null },
            nowMs = now,
            cachedAtMs = now,
        )
        saveDocument(doc)
        return doc
    }

    suspend fun saveManualLyrics(
        trackId: String,
        rawText: String,
        language: String? = null,
        isInstrumental: Boolean = false,
        title: String? = null,
        artist: String? = null,
        album: String? = null,
    ): LyricsDocument = withContext(Dispatchers.IO) {
        val persistedOffset = lyricsDao.getOffsetForTrack(trackId) ?: 0L
        val parsed = if (isInstrumental) {
            ParsedLyrics(
                syncType = LyricsSyncType.INSTRUMENTAL,
                lines = emptyList(),
                plainText = "",
                metadata = LyricsMetadata(title = title, artist = artist, album = album, language = language),
                isInstrumental = true,
            )
        } else {
            LrcParser.parse(rawText)
        }
        val doc = PlainLyricsParser.toDocument(
            id = stableDocId(trackId, LyricsSourceType.MANUAL),
            trackId = trackId,
            sourceType = LyricsSourceType.MANUAL,
            parsed = parsed,
            providerName = "Azureus Editor",
            providerAttribution = if (isInstrumental) "Marked instrumental" else "Custom manual lyrics",
            language = language?.trim()?.ifBlank { null } ?: parsed.metadata.language,
            isManualOverride = true,
            offsetMs = persistedOffset,
            rawContent = rawText.ifBlank { null },
            nowMs = clockMs(),
        )
        // Explicit manual instrumental flag overrides sourceType while keeping isManualOverride = true
        val finalDoc = if (isInstrumental) {
            doc.copy(sourceType = LyricsSourceType.MANUAL, syncType = LyricsSyncType.INSTRUMENTAL, isInstrumental = true)
        } else doc
        saveDocument(finalDoc)
        finalDoc
    }

    suspend fun importLyricsFromBytes(
        trackId: String,
        bytes: ByteArray,
        displayName: String?,
    ): Result<LyricsDocument> = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("The selected lyrics file is empty."))
        }
        if (bytes.size > LocalLyricsLocator.MAX_LYRICS_BYTES) {
            return@withContext Result.failure(IllegalArgumentException("Lyrics file exceeds the 2 MB limit."))
        }
        val decoded = LyricsTextDecoder.decode(bytes)
        if (decoded.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("No readable lyrics text found in file."))
        }
        val ext = displayName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        val parsed = if (ext == "txt") PlainLyricsParser.parse(decoded) else LrcParser.parse(decoded)
        if (parsed.lines.isEmpty() && !parsed.isInstrumental) {
            return@withContext Result.failure(IllegalArgumentException("Could not parse any valid lyric lines from this file."))
        }
        val persistedOffset = lyricsDao.getOffsetForTrack(trackId)
        val doc = PlainLyricsParser.toDocument(
            id = stableDocId(trackId, LyricsSourceType.MANUAL),
            trackId = trackId,
            sourceType = LyricsSourceType.MANUAL,
            parsed = parsed,
            providerName = displayName?.ifBlank { "Imported File" } ?: "Imported File",
            providerAttribution = "Imported: ${displayName ?: if (ext == "txt") "TXT" else "LRC"}",
            isManualOverride = true,
            offsetMs = persistedOffset ?: parsed.metadata.embeddedOffsetMs,
            rawContent = decoded,
            nowMs = clockMs(),
        )
        saveDocument(doc)
        Result.success(doc)
    }

    suspend fun deleteManualLyrics(trackId: String) = withContext(Dispatchers.IO) {
        lyricsDao.deleteManualForTrack(trackId)
    }

    suspend fun saveDocument(doc: LyricsDocument) = withContext(Dispatchers.IO) {
        val entity = TrackLyricsEntity(
            id = doc.id,
            trackId = doc.trackId,
            sourceType = doc.sourceType.name,
            syncType = doc.syncType.name,
            providerName = doc.providerName,
            providerTrackId = doc.providerTrackId,
            providerAttribution = doc.providerAttribution,
            language = doc.language,
            isInstrumental = doc.isInstrumental,
            isManualOverride = doc.isManualOverride,
            offsetMs = LyricsSyncEngine.clampOffset(doc.offsetMs),
            plainText = doc.plainText,
            rawContent = doc.rawContent,
            titleTag = doc.metadata.title,
            artistTag = doc.metadata.artist,
            albumTag = doc.metadata.album,
            embeddedOffsetMs = doc.metadata.embeddedOffsetMs,
            updatedAtMs = doc.updatedAtMs,
            cachedAtMs = doc.cachedAtMs,
        )
        val lineEntities = doc.lines.mapIndexed { idx, line ->
            LyricsLineEntity(
                lyricsId = doc.id,
                orderIndex = idx,
                timestampMs = line.timestampMs,
                text = line.text,
                translation = line.translation,
                isRepeatedTimestamp = line.isRepeatedTimestamp,
            )
        }
        lyricsDao.replaceLyricsWithLines(entity, lineEntities)
    }

    private fun extractEmbeddedForTrack(track: Track): EmbeddedLyricsResult? {
        val ctx = context ?: return null
        val uri = try {
            Uri.parse(track.contentUri)
        } catch (_: Throwable) {
            return null
        }
        val ext = track.contentUri.substringAfterLast('.', "").substringBefore('?').lowercase().ifBlank { null }
        return try {
            ctx.contentResolver.openInputStream(uri)?.use { stream ->
                EmbeddedLyricsExtractor.extractFromStream(stream, ext)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun TrackLyricsWithLines.toDomain(): LyricsDocument {
        val src = LyricsSourceType.entries.firstOrNull { it.name == lyrics.sourceType } ?: PLAIN_FALLBACK
        val sync = LyricsSyncType.entries.firstOrNull { it.name == lyrics.syncType } ?: LyricsSyncType.PLAIN
        val domainLines = lines.sortedBy { it.orderIndex }.map {
            LyricsLine(
                id = it.id,
                orderIndex = it.orderIndex,
                timestampMs = it.timestampMs,
                text = it.text,
                translation = it.translation,
                isRepeatedTimestamp = it.isRepeatedTimestamp,
            )
        }
        return LyricsDocument(
            id = lyrics.id,
            trackId = lyrics.trackId,
            sourceType = src,
            syncType = sync,
            providerName = lyrics.providerName,
            providerTrackId = lyrics.providerTrackId,
            providerAttribution = lyrics.providerAttribution,
            language = lyrics.language,
            isInstrumental = lyrics.isInstrumental,
            isManualOverride = lyrics.isManualOverride,
            offsetMs = lyrics.offsetMs,
            lines = domainLines,
            plainText = lyrics.plainText,
            rawContent = lyrics.rawContent,
            metadata = LyricsMetadata(
                title = lyrics.titleTag,
                artist = lyrics.artistTag,
                album = lyrics.albumTag,
                language = lyrics.language,
                embeddedOffsetMs = lyrics.embeddedOffsetMs,
            ),
            updatedAtMs = lyrics.updatedAtMs,
            cachedAtMs = lyrics.cachedAtMs,
        )
    }

    private fun encodeResultsJson(results: List<LyricsSearchResult>): String {
        val arr = JSONArray()
        for (r in results) {
            arr.put(
                JSONObject().apply {
                    put("providerId", r.providerId)
                    put("providerName", r.providerName)
                    put("providerTrackId", r.providerTrackId)
                    put("attribution", r.attribution)
                    put("title", r.title)
                    put("artist", r.artist)
                    if (r.album != null) put("album", r.album)
                    if (r.durationSec != null) put("durationSec", r.durationSec)
                    if (r.language != null) put("language", r.language)
                    put("isInstrumental", r.isInstrumental)
                    if (r.syncedLyricsRaw != null) put("syncedLyricsRaw", r.syncedLyricsRaw)
                    if (r.plainLyricsRaw != null) put("plainLyricsRaw", r.plainLyricsRaw)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeResultsJson(json: String): List<LyricsSearchResult> = try {
        val arr = JSONArray(json)
        val out = mutableListOf<LyricsSearchResult>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                LyricsSearchResult(
                    providerId = o.optString("providerId"),
                    providerName = o.optString("providerName"),
                    providerTrackId = o.optString("providerTrackId"),
                    attribution = o.optString("attribution"),
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    album = if (o.has("album") && !o.isNull("album")) o.optString("album") else null,
                    durationSec = if (o.has("durationSec") && !o.isNull("durationSec")) o.optDouble("durationSec") else null,
                    language = if (o.has("language") && !o.isNull("language")) o.optString("language") else null,
                    isInstrumental = o.optBoolean("isInstrumental", false),
                    syncedLyricsRaw = if (o.has("syncedLyricsRaw") && !o.isNull("syncedLyricsRaw")) o.optString("syncedLyricsRaw") else null,
                    plainLyricsRaw = if (o.has("plainLyricsRaw") && !o.isNull("plainLyricsRaw")) o.optString("plainLyricsRaw") else null,
                )
            )
        }
        out
    } catch (_: Throwable) {
        emptyList()
    }

    companion object {
        private val PLAIN_FALLBACK = LyricsSourceType.LOCAL_TXT
        private const val NEGATIVE_CACHE_TTL_MS = 24L * 60L * 60L * 1000L // 24 hours
        private const val SEARCH_CACHE_TTL_MS = 12L * 60L * 60L * 1000L // 12 hours

        fun stableDocId(trackId: String, sourceType: LyricsSourceType): String =
            "lyr_${trackId}_${sourceType.name.lowercase()}"

        fun randomDocId(): String = "lyr_${UUID.randomUUID()}"
    }
}
