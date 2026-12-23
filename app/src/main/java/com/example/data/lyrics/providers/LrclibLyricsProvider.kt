package com.example.data.lyrics.providers

import com.example.data.extensions.NetworkGuard
import com.example.domain.model.LyricsSearchQuery
import com.example.domain.model.LyricsSearchResult
import com.example.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Official documented client for LRCLIB (https://lrclib.net/docs).
 *
 * Key compliance guarantees:
 * - Uses only documented endpoints: `GET /api/get` and `GET /api/search`
 * - Sends required identifying `User-Agent` header
 * - Respects HTTP 429 `Retry-After` backoff (never bypasses rate limits)
 * - Caps response body size via [NetworkGuard.readBoundedBytes]
 * - Runs strictly on [Dispatchers.IO]
 * - Requires no API key or user credentials
 */
class LrclibLyricsProvider(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val httpClient: OkHttpClient = defaultHttpClient(),
) : LyricsProvider {

    override val id: String = PROVIDER_ID
    override val displayName: String = "LRCLIB"
    override val attribution: String = "LRCLIB (lrclib.net)"
    override val isConfigured: Boolean = true

    private val rateLimitUntilEpochMs = AtomicLong(0L)

    override suspend fun getBestMatch(track: Track): Result<LyricsSearchResult?> = withContext(Dispatchers.IO) {
        if (isRateLimited()) {
            return@withContext Result.failure(IOException("LRCLIB rate limit active. Try again shortly."))
        }
        val title = track.title.trim()
        val artist = track.artistName.trim()
        if (title.isEmpty() || artist.isEmpty() || artist.equals("Unknown Artist", ignoreCase = true)) {
            return@withContext Result.success(null)
        }

        val urlBuilder = "$baseUrl/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
        val album = track.albumTitle.trim()
        if (album.isNotEmpty() && !album.equals("Unknown Album", ignoreCase = true)) {
            urlBuilder.addQueryParameter("album_name", album)
        }
        if (track.durationMs > 0L) {
            val sec = kotlin.math.round(track.durationMs / 1000.0).toInt()
            if (sec > 0) urlBuilder.addQueryParameter("duration", sec.toString())
        }

        val url = urlBuilder.build().toString()
        val validated = NetworkGuard.validateHttpsUrl(url, allowHttp = false)
        if (validated.isFailure) return@withContext Result.failure(validated.exceptionOrNull()!!)

        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                when (response.code) {
                    200 -> {
                        val body = response.body ?: return@withContext Result.success(null)
                        val bytes = NetworkGuard.readBoundedBytes(body.byteStream(), MAX_RESPONSE_BYTES)
                        val obj = JSONObject(String(bytes, Charsets.UTF_8))
                        Result.success(parseTrackRecord(obj))
                    }
                    404 -> Result.success(null)
                    429 -> {
                        applyRetryAfter(response.header("Retry-After"))
                        Result.failure(IOException("LRCLIB rate limit reached. Please retry in a moment."))
                    }
                    else -> Result.failure(IOException("LRCLIB returned HTTP ${response.code}."))
                }
            }
        } catch (e: Throwable) {
            Result.failure(IOException(e.message ?: "Unable to reach LRCLIB.", e))
        }
    }

    override suspend fun search(query: LyricsSearchQuery): Result<List<LyricsSearchResult>> = withContext(Dispatchers.IO) {
        if (!query.hasCriteria) return@withContext Result.success(emptyList())
        if (isRateLimited()) {
            return@withContext Result.failure(IOException("LRCLIB rate limit active. Try again shortly."))
        }

        val urlBuilder = "$baseUrl/api/search".toHttpUrl().newBuilder()
        val title = query.title.trim()
        val artist = query.artist.trim()
        val album = query.album.trim()

        if (title.isNotEmpty()) {
            urlBuilder.addQueryParameter("track_name", title)
            if (artist.isNotEmpty()) urlBuilder.addQueryParameter("artist_name", artist)
            if (album.isNotEmpty()) urlBuilder.addQueryParameter("album_name", album)
        } else {
            val freeText = listOf(artist, album).filter { it.isNotEmpty() }.joinToString(" ")
            urlBuilder.addQueryParameter("q", freeText)
        }

        val url = urlBuilder.build().toString()
        val validated = NetworkGuard.validateHttpsUrl(url, allowHttp = false)
        if (validated.isFailure) return@withContext Result.failure(validated.exceptionOrNull()!!)

        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                when (response.code) {
                    200 -> {
                        val body = response.body ?: return@withContext Result.success(emptyList())
                        val bytes = NetworkGuard.readBoundedBytes(body.byteStream(), MAX_RESPONSE_BYTES)
                        val arr = JSONArray(String(bytes, Charsets.UTF_8))
                        val results = mutableListOf<LyricsSearchResult>()
                        for (i in 0 until minOf(arr.length(), MAX_SEARCH_RESULTS)) {
                            val obj = arr.optJSONObject(i) ?: continue
                            parseTrackRecord(obj)?.let { results.add(it) }
                        }
                        // Prioritize synchronized lyrics first, then instrumental / plain
                        val ordered = results.sortedWith(
                            compareByDescending<LyricsSearchResult> { it.hasSyncedLyrics }
                                .thenByDescending { it.hasPlainLyrics }
                                .thenByDescending { it.isInstrumental }
                        )
                        Result.success(ordered)
                    }
                    404 -> Result.success(emptyList())
                    429 -> {
                        applyRetryAfter(response.header("Retry-After"))
                        Result.failure(IOException("LRCLIB rate limit reached. Please retry in a moment."))
                    }
                    else -> Result.failure(IOException("LRCLIB returned HTTP ${response.code}."))
                }
            }
        } catch (e: Throwable) {
            Result.failure(IOException(e.message ?: "Unable to search LRCLIB.", e))
        }
    }

    internal fun parseTrackRecord(obj: JSONObject): LyricsSearchResult? {
        val rawId = obj.optLong("id", -1L)
        if (rawId <= 0L) return null
        val trackName = obj.optString("trackName").ifBlank { obj.optString("name") }.trim()
        val artistName = obj.optString("artistName").trim()
        if (trackName.isEmpty() && artistName.isEmpty()) return null
        val albumName = obj.optString("albumName").trim().ifBlank { null }
        val duration = if (obj.has("duration") && !obj.isNull("duration")) obj.optDouble("duration", -1.0).takeIf { it > 0.0 } else null
        val instrumental = obj.optBoolean("instrumental", false)
        val synced = if (obj.has("syncedLyrics") && !obj.isNull("syncedLyrics")) obj.optString("syncedLyrics").trim().ifBlank { null } else null
        val plain = if (obj.has("plainLyrics") && !obj.isNull("plainLyrics")) obj.optString("plainLyrics").trim().ifBlank { null } else null

        if (!instrumental && synced == null && plain == null) return null

        return LyricsSearchResult(
            providerId = id,
            providerName = displayName,
            providerTrackId = rawId.toString(),
            attribution = attribution,
            title = trackName.ifBlank { "Untitled" },
            artist = artistName.ifBlank { "Unknown Artist" },
            album = albumName,
            durationSec = duration,
            language = null,
            isInstrumental = instrumental,
            syncedLyricsRaw = synced,
            plainLyricsRaw = plain,
        )
    }

    private fun isRateLimited(): Boolean = System.currentTimeMillis() < rateLimitUntilEpochMs.get()

    private fun applyRetryAfter(retryAfterHeader: String?) {
        val seconds = retryAfterHeader?.trim()?.toLongOrNull()?.coerceIn(5L, 300L) ?: 30L
        rateLimitUntilEpochMs.set(System.currentTimeMillis() + seconds * 1_000L)
    }

    companion object {
        const val PROVIDER_ID = "lrclib"
        const val DEFAULT_BASE_URL = "https://lrclib.net"
        private const val USER_AGENT = "Azureus/1.0 (com.aistudio.azureus.mzvqkx)"
        private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024 // 2 MB cap
        private const val MAX_SEARCH_RESULTS = 25

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
