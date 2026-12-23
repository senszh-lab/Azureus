package com.example.domain.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToLong

enum class StatsTimeRange(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    YEARLY("Yearly"),
}

enum class HistoryDateFilter(val label: String) {
    ALL("All"),
    TODAY("Today"),
    LAST_7_DAYS("7 Days"),
    LAST_30_DAYS("30 Days"),
}

enum class StatsTab(val label: String) {
    OVERVIEW("Overview"),
    HISTORY("History"),
    RECAP("Recap"),
}

/**
 * Configurable minimum listening thresholds determining when a listening
 * session counts as a "play". Default matches common music-player conventions:
 * 30 seconds or 50% of the track duration, whichever comes first.
 */
data class ListeningStatsConfig(
    val minPlayThresholdSeconds: Int = DEFAULT_MIN_THRESHOLD_SECONDS,
    val minPlayThresholdPercent: Int = DEFAULT_MIN_THRESHOLD_PERCENT,
) {
    val clampedSeconds: Int
        get() = minPlayThresholdSeconds.coerceIn(5, 300)

    val clampedPercent: Int
        get() = minPlayThresholdPercent.coerceIn(10, 100)

    fun requiredListenMsForPlay(trackDurationMs: Long): Long {
        val secMs = clampedSeconds * 1_000L
        return if (trackDurationMs > 0L) {
            val pctMs = (trackDurationMs * clampedPercent) / 100L
            min(secMs, pctMs).coerceAtLeast(1_000L)
        } else {
            secMs
        }
    }

    fun qualifiesAsPlay(listenedDurationMs: Long, trackDurationMs: Long): Boolean {
        if (listenedDurationMs <= 0L) return false
        return listenedDurationMs >= requiredListenMsForPlay(trackDurationMs)
    }

    companion object {
        const val DEFAULT_MIN_THRESHOLD_SECONDS = 30
        const val DEFAULT_MIN_THRESHOLD_PERCENT = 50
        const val COMPLETION_PERCENT = 90
    }
}

data class ListeningSessionRecord(
    val sessionId: String,
    val trackId: String,
    val trackTitle: String,
    val artistId: String,
    val artistName: String,
    val albumId: String,
    val albumTitle: String,
    val genre: String?,
    val artworkUri: String?,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val listenedDurationMs: Long,
    val trackDurationMs: Long,
    val lastPositionMs: Long,
    val countedAsPlay: Boolean,
    val completed: Boolean,
    val interrupted: Boolean,
    val dateKey: String,
    val yearMonthKey: String,
    val year: Int,
    val hourOfDay: Int,
)

data class RankedTrackStat(
    val trackId: String,
    val title: String,
    val artistName: String,
    val albumTitle: String,
    val artworkUri: String?,
    val playCount: Int,
    val completedCount: Int,
    val totalListenedMs: Long,
)

data class RankedArtistStat(
    val artistId: String,
    val artistName: String,
    val artworkUri: String?,
    val playCount: Int,
    val uniqueTrackCount: Int,
    val totalListenedMs: Long,
)

data class RankedAlbumStat(
    val albumId: String,
    val albumTitle: String,
    val artistName: String,
    val artworkUri: String?,
    val playCount: Int,
    val uniqueTrackCount: Int,
    val totalListenedMs: Long,
)

data class GenreStat(
    val genre: String,
    val playCount: Int,
    val totalListenedMs: Long,
    val fraction: Float,
)

data class TimeBucketStat(
    val key: String,
    val label: String,
    val listenedMs: Long,
    val playCount: Int,
)

data class HourlyStat(
    val hour: Int, // 0..23
    val listenedMs: Long,
    val playCount: Int,
)

data class StreakSummary(
    val currentStreakDays: Int = 0,
    val longestStreakDays: Int = 0,
    val activeDaysCount: Int = 0,
)

data class ListeningOverview(
    val range: StatsTimeRange,
    val totalListenedMs: Long,
    val totalPlays: Int,
    val completedPlays: Int,
    val uniqueTracks: Int,
    val uniqueArtists: Int,
    val uniqueAlbums: Int,
    val topTracks: List<RankedTrackStat>,
    val topArtists: List<RankedArtistStat>,
    val topAlbums: List<RankedAlbumStat>,
    val activityBuckets: List<TimeBucketStat>,
    val hourlyActivity: List<HourlyStat>,
    val genreDistribution: List<GenreStat>,
    val streaks: StreakSummary,
    val sessionCount: Int,
)

data class YearlyRecap(
    val year: Int,
    val totalListenedMs: Long,
    val totalPlays: Int,
    val completedPlays: Int,
    val uniqueTracks: Int,
    val uniqueArtists: Int,
    val uniqueAlbums: Int,
    val mostPlayedTrack: RankedTrackStat?,
    val topArtist: RankedArtistStat?,
    val topAlbum: RankedAlbumStat?,
    val mostActiveMonthLabel: String?,
    val mostActiveMonthListenedMs: Long,
    val monthlyActivity: List<TimeBucketStat>,
    val longestStreakDays: Int,
    val topGenre: String?,
) {
    val totalHours: Double get() = totalListenedMs / 3_600_000.0
}

/**
 * Pure calculation engine deriving all Listening Statistics strictly from
 * real recorded [ListeningSessionRecord] entries. Never fabricates data.
 */
object ListeningStatsCalculator {

    private val MONTH_LABELS = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    )

    private val MONTH_FULL_LABELS = arrayOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December",
    )

    private val DAY_LABELS = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

    fun formatDateKey(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return fmt.format(Date(epochMs))
    }

    fun formatYearMonthKey(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
        return fmt.format(Date(epochMs))
    }

    fun extractYear(epochMs: Long): Int {
        val cal = Calendar.getInstance()
        cal.timeInMillis = epochMs
        return cal.get(Calendar.YEAR)
    }

    fun extractHour(epochMs: Long): Int {
        val cal = Calendar.getInstance()
        cal.timeInMillis = epochMs
        return cal.get(Calendar.HOUR_OF_DAY)
    }

    fun filterForRange(
        sessions: List<ListeningSessionRecord>,
        range: StatsTimeRange,
        nowMs: Long = System.currentTimeMillis(),
    ): List<ListeningSessionRecord> {
        if (sessions.isEmpty()) return emptyList()
        val startCal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startMs = when (range) {
            StatsTimeRange.DAILY -> startCal.timeInMillis
            StatsTimeRange.WEEKLY -> {
                startCal.add(Calendar.DAY_OF_YEAR, -6)
                startCal.timeInMillis
            }
            StatsTimeRange.MONTHLY -> {
                startCal.add(Calendar.DAY_OF_YEAR, -29)
                startCal.timeInMillis
            }
            StatsTimeRange.YEARLY -> {
                startCal.set(Calendar.MONTH, Calendar.JANUARY)
                startCal.set(Calendar.DAY_OF_MONTH, 1)
                startCal.timeInMillis
            }
        }
        return sessions.filter { it.startedAtMs >= startMs && it.startedAtMs <= nowMs + 60_000L }
    }

    fun computeOverview(
        allSessions: List<ListeningSessionRecord>,
        range: StatsTimeRange,
        nowMs: Long = System.currentTimeMillis(),
        topLimit: Int = 10,
    ): ListeningOverview {
        val filtered = filterForRange(allSessions, range, nowMs)
        val counted = filtered.filter { it.countedAsPlay }

        val totalListenedMs = filtered.sumOf { it.listenedDurationMs.coerceAtLeast(0L) }
        val totalPlays = counted.size
        val completedPlays = filtered.count { it.completed }
        val uniqueTracks = counted.map { it.trackId }.toSet().size
        val uniqueArtists = counted.mapNotNull { it.artistKeyOrNull() }.toSet().size
        val uniqueAlbums = counted.mapNotNull { it.albumKeyOrNull() }.toSet().size

        val streaks = computeStreaks(allSessions, nowMs)

        return ListeningOverview(
            range = range,
            totalListenedMs = totalListenedMs,
            totalPlays = totalPlays,
            completedPlays = completedPlays,
            uniqueTracks = uniqueTracks,
            uniqueArtists = uniqueArtists,
            uniqueAlbums = uniqueAlbums,
            topTracks = computeTopTracks(filtered, topLimit),
            topArtists = computeTopArtists(filtered, topLimit),
            topAlbums = computeTopAlbums(filtered, topLimit),
            activityBuckets = computeActivityBuckets(filtered, range, nowMs),
            hourlyActivity = computeHourlyActivity(filtered),
            genreDistribution = computeGenreDistribution(filtered),
            streaks = streaks,
            sessionCount = filtered.size,
        )
    }

    fun computeTopTracks(
        sessions: List<ListeningSessionRecord>,
        limit: Int = 10,
    ): List<RankedTrackStat> {
        return sessions
            .groupBy { it.trackId }
            .map { (trackId, list) ->
                val latest = list.maxByOrNull { it.endedAtMs } ?: list.first()
                val artwork = list.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri
                RankedTrackStat(
                    trackId = trackId,
                    title = latest.trackTitle.ifBlank { "Unknown Track" },
                    artistName = latest.artistName.ifBlank { "Unknown Artist" },
                    albumTitle = latest.albumTitle.ifBlank { "Unknown Album" },
                    artworkUri = artwork,
                    playCount = list.count { it.countedAsPlay },
                    completedCount = list.count { it.completed },
                    totalListenedMs = list.sumOf { it.listenedDurationMs.coerceAtLeast(0L) },
                )
            }
            .filter { it.totalListenedMs > 0L || it.playCount > 0 }
            .sortedWith(compareByDescending<RankedTrackStat> { it.playCount }.thenByDescending { it.totalListenedMs })
            .take(limit)
    }

    fun computeTopArtists(
        sessions: List<ListeningSessionRecord>,
        limit: Int = 10,
    ): List<RankedArtistStat> {
        return sessions
            .filter { it.artistKeyOrNull() != null }
            .groupBy { it.artistKeyOrNull()!! }
            .map { (_, list) ->
                val latest = list.maxByOrNull { it.endedAtMs } ?: list.first()
                val artwork = list.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri
                RankedArtistStat(
                    artistId = latest.artistId,
                    artistName = latest.artistName.ifBlank { "Unknown Artist" },
                    artworkUri = artwork,
                    playCount = list.count { it.countedAsPlay },
                    uniqueTrackCount = list.map { it.trackId }.toSet().size,
                    totalListenedMs = list.sumOf { it.listenedDurationMs.coerceAtLeast(0L) },
                )
            }
            .filter { it.totalListenedMs > 0L || it.playCount > 0 }
            .sortedWith(compareByDescending<RankedArtistStat> { it.totalListenedMs }.thenByDescending { it.playCount })
            .take(limit)
    }

    fun computeTopAlbums(
        sessions: List<ListeningSessionRecord>,
        limit: Int = 10,
    ): List<RankedAlbumStat> {
        return sessions
            .filter { it.albumKeyOrNull() != null }
            .groupBy { it.albumKeyOrNull()!! }
            .map { (_, list) ->
                val latest = list.maxByOrNull { it.endedAtMs } ?: list.first()
                val artwork = list.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri
                RankedAlbumStat(
                    albumId = latest.albumId,
                    albumTitle = latest.albumTitle.ifBlank { "Unknown Album" },
                    artistName = latest.artistName.ifBlank { "Unknown Artist" },
                    artworkUri = artwork,
                    playCount = list.count { it.countedAsPlay },
                    uniqueTrackCount = list.map { it.trackId }.toSet().size,
                    totalListenedMs = list.sumOf { it.listenedDurationMs.coerceAtLeast(0L) },
                )
            }
            .filter { it.totalListenedMs > 0L || it.playCount > 0 }
            .sortedWith(compareByDescending<RankedAlbumStat> { it.totalListenedMs }.thenByDescending { it.playCount })
            .take(limit)
    }

    fun computeHourlyActivity(sessions: List<ListeningSessionRecord>): List<HourlyStat> {
        val msByHour = LongArray(24)
        val playsByHour = IntArray(24)
        for (s in sessions) {
            val h = s.hourOfDay.coerceIn(0, 23)
            msByHour[h] += s.listenedDurationMs.coerceAtLeast(0L)
            if (s.countedAsPlay) playsByHour[h]++
        }
        return (0..23).map { hour ->
            HourlyStat(hour = hour, listenedMs = msByHour[hour], playCount = playsByHour[hour])
        }
    }

    fun computeGenreDistribution(sessions: List<ListeningSessionRecord>): List<GenreStat> {
        val valid = sessions.mapNotNull { session ->
            val clean = session.genre?.trim().orEmpty()
            if (clean.isEmpty() || clean.equals("Unknown Genre", ignoreCase = true) || clean.equals("Unknown", ignoreCase = true)) {
                null
            } else {
                clean to session
            }
        }
        if (valid.isEmpty()) return emptyList()
        val totalMs = valid.sumOf { it.second.listenedDurationMs.coerceAtLeast(0L) }.coerceAtLeast(1L)
        return valid
            .groupBy { it.first.lowercase(Locale.ROOT) }
            .map { (_, entries) ->
                val displayName = entries.first().first
                val ms = entries.sumOf { it.second.listenedDurationMs.coerceAtLeast(0L) }
                GenreStat(
                    genre = displayName,
                    playCount = entries.count { it.second.countedAsPlay },
                    totalListenedMs = ms,
                    fraction = (ms.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f),
                )
            }
            .sortedByDescending { it.totalListenedMs }
            .take(8)
    }

    fun computeActivityBuckets(
        sessions: List<ListeningSessionRecord>,
        range: StatsTimeRange,
        nowMs: Long = System.currentTimeMillis(),
    ): List<TimeBucketStat> {
        return when (range) {
            StatsTimeRange.DAILY -> {
                // 6 four-hour blocks across today
                val msBlocks = LongArray(6)
                val playBlocks = IntArray(6)
                for (s in sessions) {
                    val idx = (s.hourOfDay.coerceIn(0, 23)) / 4
                    msBlocks[idx] += s.listenedDurationMs.coerceAtLeast(0L)
                    if (s.countedAsPlay) playBlocks[idx]++
                }
                val labels = arrayOf("12a", "4a", "8a", "12p", "4p", "8p")
                (0 until 6).map { i ->
                    TimeBucketStat(key = "block_$i", label = labels[i], listenedMs = msBlocks[i], playCount = playBlocks[i])
                }
            }

            StatsTimeRange.WEEKLY -> {
                val byDate = sessions.groupBy { it.dateKey }
                val cal = Calendar.getInstance().apply {
                    timeInMillis = nowMs
                    add(Calendar.DAY_OF_YEAR, -6)
                }
                (0 until 7).map {
                    val key = formatDateKey(cal.timeInMillis)
                    val dayLabel = DAY_LABELS[(cal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)]
                    val list = byDate[key].orEmpty()
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                    TimeBucketStat(
                        key = key,
                        label = dayLabel,
                        listenedMs = list.sumOf { s -> s.listenedDurationMs.coerceAtLeast(0L) },
                        playCount = list.count { s -> s.countedAsPlay },
                    )
                }
            }

            StatsTimeRange.MONTHLY -> {
                val byDate = sessions.groupBy { it.dateKey }
                val cal = Calendar.getInstance().apply {
                    timeInMillis = nowMs
                    add(Calendar.DAY_OF_YEAR, -29)
                }
                (0 until 30).map { idx ->
                    val key = formatDateKey(cal.timeInMillis)
                    val dayNum = cal.get(Calendar.DAY_OF_MONTH)
                    val label = if (idx == 0 || idx == 29 || dayNum == 1 || idx % 5 == 0) dayNum.toString() else ""
                    val list = byDate[key].orEmpty()
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                    TimeBucketStat(
                        key = key,
                        label = label,
                        listenedMs = list.sumOf { s -> s.listenedDurationMs.coerceAtLeast(0L) },
                        playCount = list.count { s -> s.countedAsPlay },
                    )
                }
            }

            StatsTimeRange.YEARLY -> {
                val year = extractYear(nowMs)
                computeMonthlyBucketsForYear(sessions, year)
            }
        }
    }

    fun computeMonthlyBucketsForYear(
        sessions: List<ListeningSessionRecord>,
        year: Int,
    ): List<TimeBucketStat> {
        val byMonth = sessions.filter { it.year == year }.groupBy { it.yearMonthKey }
        return (1..12).map { month ->
            val key = String.format(Locale.US, "%04d-%02d", year, month)
            val list = byMonth[key].orEmpty()
            TimeBucketStat(
                key = key,
                label = MONTH_LABELS[month - 1],
                listenedMs = list.sumOf { it.listenedDurationMs.coerceAtLeast(0L) },
                playCount = list.count { it.countedAsPlay },
            )
        }
    }

    fun computeStreaks(
        sessions: List<ListeningSessionRecord>,
        nowMs: Long = System.currentTimeMillis(),
    ): StreakSummary {
        // Count days with actual listening (>= 1 play or >= 60s real playback)
        val activeDayKeys = sessions
            .groupBy { it.dateKey }
            .filter { (_, list) ->
                list.any { it.countedAsPlay } || list.sumOf { it.listenedDurationMs } >= 60_000L
            }
            .keys
            .sorted()

        if (activeDayKeys.isEmpty()) {
            return StreakSummary(0, 0, 0)
        }

        val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayOrdinals = activeDayKeys.mapNotNull { key ->
            try {
                val date = dayFormat.parse(key) ?: return@mapNotNull null
                val cal = Calendar.getInstance().apply {
                    time = date
                    set(Calendar.HOUR_OF_DAY, 12)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                // Use noon epoch / 86400s to remain immune to DST 23h/25h transitions
                (cal.timeInMillis.toDouble() / 86_400_000.0).roundToLong()
            } catch (_: Throwable) {
                null
            }
        }.distinct().sorted()

        if (dayOrdinals.isEmpty()) return StreakSummary(0, 0, 0)

        var longest = 1
        var run = 1
        for (i in 1 until dayOrdinals.size) {
            if (dayOrdinals[i] == dayOrdinals[i - 1] + 1L) {
                run++
                if (run > longest) longest = run
            } else {
                run = 1
            }
        }

        // Current streak counts back from today (or yesterday if user hasn't listened yet today)
        val todayCal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayOrd = (todayCal.timeInMillis.toDouble() / 86_400_000.0).roundToLong()
        val ordinalSet = dayOrdinals.toSet()

        val anchor = when {
            todayOrd in ordinalSet -> todayOrd
            (todayOrd - 1L) in ordinalSet -> todayOrd - 1L
            else -> null
        }

        var current = 0
        if (anchor != null) {
            var cursor = anchor
            while (cursor in ordinalSet) {
                current++
                cursor -= 1L
            }
        }

        return StreakSummary(
            currentStreakDays = current,
            longestStreakDays = longest,
            activeDaysCount = dayOrdinals.size,
        )
    }

    fun computeYearlyRecap(
        allSessions: List<ListeningSessionRecord>,
        year: Int,
    ): YearlyRecap {
        val yearSessions = allSessions.filter { it.year == year }
        val counted = yearSessions.filter { it.countedAsPlay }
        val monthly = computeMonthlyBucketsForYear(yearSessions, year)
        val peakMonth = monthly.maxByOrNull { it.listenedMs }?.takeIf { it.listenedMs > 0L }
        val peakMonthFullName = peakMonth?.key?.substringAfter('-')?.toIntOrNull()?.let { m ->
            MONTH_FULL_LABELS.getOrNull(m - 1)
        }

        val genres = computeGenreDistribution(yearSessions)
        val streaks = computeStreaksForYear(yearSessions)

        return YearlyRecap(
            year = year,
            totalListenedMs = yearSessions.sumOf { it.listenedDurationMs.coerceAtLeast(0L) },
            totalPlays = counted.size,
            completedPlays = yearSessions.count { it.completed },
            uniqueTracks = counted.map { it.trackId }.toSet().size,
            uniqueArtists = counted.mapNotNull { it.artistKeyOrNull() }.toSet().size,
            uniqueAlbums = counted.mapNotNull { it.albumKeyOrNull() }.toSet().size,
            mostPlayedTrack = computeTopTracks(yearSessions, limit = 1).firstOrNull(),
            topArtist = computeTopArtists(yearSessions, limit = 1).firstOrNull(),
            topAlbum = computeTopAlbums(yearSessions, limit = 1).firstOrNull(),
            mostActiveMonthLabel = peakMonthFullName,
            mostActiveMonthListenedMs = peakMonth?.listenedMs ?: 0L,
            monthlyActivity = monthly,
            longestStreakDays = streaks.longestStreakDays,
            topGenre = genres.firstOrNull()?.genre,
        )
    }

    private fun computeStreaksForYear(yearSessions: List<ListeningSessionRecord>): StreakSummary {
        return computeStreaks(yearSessions, nowMs = yearSessions.maxOfOrNull { it.endedAtMs } ?: 0L)
    }

    fun formatListeningDuration(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1_000L)
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours >= 10L -> "${hours}h ${minutes}m"
            hours >= 1L -> "${hours}h ${minutes}m"
            minutes >= 1L -> "${minutes}m ${seconds}s"
            else -> "${seconds}s"
        }
    }

    fun formatShortDuration(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1_000L)
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        return when {
            hours >= 1L -> "${hours}h ${minutes}m"
            minutes >= 1L -> "${minutes}m"
            else -> "${totalSeconds}s"
        }
    }

    private fun ListeningSessionRecord.artistKeyOrNull(): String? {
        val name = artistName.trim()
        if (name.isEmpty() || name.equals("Unknown Artist", ignoreCase = true)) return null
        return artistId.ifBlank { name.lowercase(Locale.ROOT) }
    }

    private fun ListeningSessionRecord.albumKeyOrNull(): String? {
        val title = albumTitle.trim()
        if (title.isEmpty() || title.equals("Unknown Album", ignoreCase = true)) return null
        return albumId.ifBlank { title.lowercase(Locale.ROOT) }
    }
}
