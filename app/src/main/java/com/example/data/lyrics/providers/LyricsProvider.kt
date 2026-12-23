package com.example.data.lyrics.providers

import com.example.domain.model.LyricsSearchQuery
import com.example.domain.model.LyricsSearchResult
import com.example.domain.model.Track

/**
 * Modular provider contract for online lyrics services using documented, permitted APIs.
 * Implementations must:
 * - Run network calls off the main thread
 * - Respect rate limits and attribution requirements
 * - Never scrape unauthorized websites or bypass authentication
 */
interface LyricsProvider {
    val id: String
    val displayName: String
    val attribution: String
    val isConfigured: Boolean

    suspend fun getBestMatch(track: Track): Result<LyricsSearchResult?>
    suspend fun search(query: LyricsSearchQuery): Result<List<LyricsSearchResult>>
}
