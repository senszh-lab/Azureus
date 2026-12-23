package com.example.data.stats

import com.example.domain.model.ListeningSessionRecord
import com.example.domain.model.ListeningStatsCalculator
import com.example.domain.model.ListeningStatsConfig
import com.example.domain.model.StatsTimeRange
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exports genuine Azureus listening statistics as structured JSON
 * and chronological listening history as RFC-4180 CSV.
 */
object ListeningStatsExporter {

    fun exportStatisticsJson(
        sessions: List<ListeningSessionRecord>,
        config: ListeningStatsConfig,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val overviewYear = ListeningStatsCalculator.computeOverview(sessions, StatsTimeRange.YEARLY, nowMs)
        val topTracks = ListeningStatsCalculator.computeTopTracks(sessions, limit = 50)
        val topArtists = ListeningStatsCalculator.computeTopArtists(sessions, limit = 50)
        val topAlbums = ListeningStatsCalculator.computeTopAlbums(sessions, limit = 50)
        val genres = ListeningStatsCalculator.computeGenreDistribution(sessions)
        val hourly = ListeningStatsCalculator.computeHourlyActivity(sessions)
        val streaks = ListeningStatsCalculator.computeStreaks(sessions, nowMs)
        val years = sessions.map { it.year }.distinct().sortedDescending()

        val root = JSONObject().apply {
            put("app", "Azureus")
            put("exportedAtIso", formatIso(nowMs))
            put("thresholds", JSONObject().apply {
                put("minPlayThresholdSeconds", config.clampedSeconds)
                put("minPlayThresholdPercent", config.clampedPercent)
            })
            put("overall", JSONObject().apply {
                put("totalSessions", sessions.size)
                put("totalListenedMs", sessions.sumOf { it.listenedDurationMs.coerceAtLeast(0L) })
                put("totalPlays", sessions.count { it.countedAsPlay })
                put("completedPlays", sessions.count { it.completed })
                put("uniqueTracks", sessions.filter { it.countedAsPlay }.mapNotNull { it.trackId.trim().takeIf { id -> id.isNotEmpty() } }.toSet().size)
                put("uniqueArtists", overviewYear.uniqueArtists)
                put("uniqueAlbums", overviewYear.uniqueAlbums)
                put("currentStreakDays", streaks.currentStreakDays)
                put("longestStreakDays", streaks.longestStreakDays)
                put("activeDays", streaks.activeDaysCount)
            })
            put("topTracks", JSONArray().apply {
                topTracks.forEach { t ->
                    put(JSONObject().apply {
                        put("trackId", t.trackId)
                        put("title", t.title)
                        put("artist", t.artistName)
                        put("album", t.albumTitle)
                        put("plays", t.playCount)
                        put("completed", t.completedCount)
                        put("totalListenedMs", t.totalListenedMs)
                    })
                }
            })
            put("topArtists", JSONArray().apply {
                topArtists.forEach { a ->
                    put(JSONObject().apply {
                        put("artistId", a.artistId)
                        put("artist", a.artistName)
                        put("plays", a.playCount)
                        put("uniqueTracks", a.uniqueTrackCount)
                        put("totalListenedMs", a.totalListenedMs)
                    })
                }
            })
            put("topAlbums", JSONArray().apply {
                topAlbums.forEach { al ->
                    put(JSONObject().apply {
                        put("albumId", al.albumId)
                        put("album", al.albumTitle)
                        put("artist", al.artistName)
                        put("plays", al.playCount)
                        put("uniqueTracks", al.uniqueTrackCount)
                        put("totalListenedMs", al.totalListenedMs)
                    })
                }
            })
            put("genres", JSONArray().apply {
                genres.forEach { g ->
                    put(JSONObject().apply {
                        put("genre", g.genre)
                        put("plays", g.playCount)
                        put("totalListenedMs", g.totalListenedMs)
                        put("share", g.fraction)
                    })
                }
            })
            put("hourlyActivity", JSONArray().apply {
                hourly.forEach { h ->
                    put(JSONObject().apply {
                        put("hour", h.hour)
                        put("plays", h.playCount)
                        put("listenedMs", h.listenedMs)
                    })
                }
            })
            put("yearlyRecaps", JSONArray().apply {
                years.forEach { y ->
                    val recap = ListeningStatsCalculator.computeYearlyRecap(sessions, y)
                    put(JSONObject().apply {
                        put("year", recap.year)
                        put("totalListenedMs", recap.totalListenedMs)
                        put("totalPlays", recap.totalPlays)
                        put("uniqueTracks", recap.uniqueTracks)
                        put("mostActiveMonth", recap.mostActiveMonthLabel ?: JSONObject.NULL)
                        put("mostPlayedTrack", recap.mostPlayedTrack?.title ?: JSONObject.NULL)
                        put("topArtist", recap.topArtist?.artistName ?: JSONObject.NULL)
                        put("topAlbum", recap.topAlbum?.albumTitle ?: JSONObject.NULL)
                    })
                }
            })
        }
        return root.toString(2)
    }

    fun exportHistoryCsv(sessions: List<ListeningSessionRecord>): String {
        val sb = StringBuilder()
        sb.appendLine("session_id,started_at,ended_at,date,hour,track_title,artist,album,genre,listened_ms,track_duration_ms,counted_as_play,completed,interrupted")
        val sorted = sessions.sortedByDescending { it.startedAtMs }
        for (s in sorted) {
            sb.append(csvCell(s.sessionId)).append(',')
            sb.append(csvCell(formatIso(s.startedAtMs))).append(',')
            sb.append(csvCell(formatIso(s.endedAtMs))).append(',')
            sb.append(csvCell(s.dateKey)).append(',')
            sb.append(s.hourOfDay).append(',')
            sb.append(csvCell(s.trackTitle)).append(',')
            sb.append(csvCell(s.artistName)).append(',')
            sb.append(csvCell(s.albumTitle)).append(',')
            sb.append(csvCell(s.genre.orEmpty())).append(',')
            sb.append(s.listenedDurationMs).append(',')
            sb.append(s.trackDurationMs).append(',')
            sb.append(s.countedAsPlay).append(',')
            sb.append(s.completed).append(',')
            sb.append(s.interrupted)
            sb.appendLine()
        }
        return sb.toString()
    }

    private fun csvCell(raw: String): String {
        // Neutralize spreadsheet formula injection while preserving readable text
        val safe = if (raw.isNotEmpty() && raw[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) {
            "'$raw"
        } else {
            raw
        }
        val escaped = safe.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    private fun formatIso(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US)
        return fmt.format(Date(epochMs))
    }
}
