package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AzureusDatabase
import com.example.data.local.ListeningSessionEntity
import com.example.data.local.TrackEntity
import com.example.data.stats.ListeningStatsExporter
import com.example.data.stats.ListeningStatsRepository
import com.example.domain.model.AudioCodec
import com.example.domain.model.AudioFormatSpec
import com.example.domain.model.ListeningSessionRecord
import com.example.domain.model.ListeningStatsCalculator
import com.example.domain.model.ListeningStatsConfig
import com.example.domain.model.StatsTimeRange
import com.example.domain.model.Track
import com.example.playback.ListeningSessionTracker
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step11ListeningStatsTest {

    private lateinit var context: Context
    private lateinit var db: AzureusDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AzureusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun testTrack(
        id: String = "trk-1",
        title: String = "Blue Horizon",
        artistId: String = "art-1",
        artist: String = "Azureus",
        albumId: String = "alb-1",
        album: String = "Beyond",
        genre: String? = "Electronic",
        durationMs: Long = 180_000L,
    ) = Track(
        id = id,
        contentUri = "content://media/external/audio/$id",
        title = title,
        artistId = artistId,
        artistName = artist,
        albumId = albumId,
        albumTitle = album,
        albumArtist = artist,
        durationMs = durationMs,
        trackNumber = 1,
        genre = genre,
        audioFormat = AudioFormatSpec(
            codec = AudioCodec.FLAC,
            sampleRateHz = 48_000,
            bitDepth = 24,
            bitrateKbps = 1500,
            channelCount = 2,
        ),
        sourceFolder = "/Music",
        folderDisplayName = "Music",
    )

    private fun epochAt(year: Int, month1Based: Int, day: Int, hour: Int = 14, minute: Int = 0): Long {
        return Calendar.getInstance().apply {
            set(year, month1Based - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun recordAt(
        id: String,
        trackId: String = "trk-1",
        title: String = "Blue Horizon",
        artistId: String = "art-1",
        artist: String = "Azureus",
        albumId: String = "alb-1",
        album: String = "Beyond",
        genre: String? = "Electronic",
        startedAtMs: Long,
        listenedMs: Long = 120_000L,
        countedAsPlay: Boolean = true,
        completed: Boolean = true,
    ): ListeningSessionRecord {
        return ListeningSessionRecord(
            sessionId = id,
            trackId = trackId,
            trackTitle = title,
            artistId = artistId,
            artistName = artist,
            albumId = albumId,
            albumTitle = album,
            genre = genre,
            artworkUri = null,
            startedAtMs = startedAtMs,
            endedAtMs = startedAtMs + listenedMs,
            listenedDurationMs = listenedMs,
            trackDurationMs = 180_000L,
            lastPositionMs = listenedMs,
            countedAsPlay = countedAsPlay,
            completed = completed,
            interrupted = false,
            dateKey = ListeningStatsCalculator.formatDateKey(startedAtMs),
            yearMonthKey = ListeningStatsCalculator.formatYearMonthKey(startedAtMs),
            year = ListeningStatsCalculator.extractYear(startedAtMs),
            hourOfDay = ListeningStatsCalculator.extractHour(startedAtMs),
        )
    }

    @Test
    fun trackerCountsOnlyActivePlaybackExcludingPausedAndSeekTime() {
        var monoMs = 1_000L
        var wallMs = epochAt(2026, 12, 22, 10, 0)
        val emitted = mutableListOf<ListeningSessionRecord>()
        val tracker = ListeningSessionTracker(
            persistSession = { emitted.add(it) },
            elapsedRealtimeMs = { monoMs },
            wallClockMs = { wallMs },
            sessionIdFactory = { "sess-1" },
        )
        val track = testTrack(durationMs = 200_000L)

        // Start playing
        tracker.onIsPlayingChanged(true, track, positionMs = 0L, durationMs = 200_000L)
        // Duplicate isPlaying=true callback must be ignored
        monoMs += 5_000L
        wallMs += 5_000L
        tracker.onIsPlayingChanged(true, track, positionMs = 5_000L, durationMs = 200_000L)

        // Listen 10 more seconds (total 15s), then seek forward by 90s instantly
        monoMs += 10_000L
        wallMs += 10_000L
        tracker.onSeek(newPositionMs = 105_000L, isPlaying = true)

        // Listen 10 more seconds (total 25s), then pause for 5 minutes
        monoMs += 10_000L
        wallMs += 10_000L
        tracker.onIsPlayingChanged(false, track, positionMs = 115_000L, durationMs = 200_000L)

        // Paused 5 minutes -> must NOT be counted
        monoMs += 300_000L
        wallMs += 300_000L
        tracker.onIsPlayingChanged(true, track, positionMs = 115_000L, durationMs = 200_000L)

        // Listen 10 more seconds (total active = 35s -> qualifies for default 30s threshold)
        monoMs += 10_000L
        wallMs += 10_000L
        tracker.flushAndClose(currentPositionMs = 125_000L, interrupted = false)

        val latest = emitted.lastOrNull()
        assertNotNull(latest)
        assertEquals("sess-1", latest!!.sessionId)
        assertEquals(35_000L, latest.listenedDurationMs)
        assertTrue(latest.countedAsPlay)
        assertFalse(latest.completed)
    }

    @Test
    fun trackerRespectsConfigurablePlayThresholdAndIgnoresUnstartedSessions() {
        var monoMs = 0L
        val wallMs = epochAt(2026, 12, 22, 12, 0)
        val emitted = mutableListOf<ListeningSessionRecord>()
        val tracker = ListeningSessionTracker(
            persistSession = { emitted.add(it) },
            elapsedRealtimeMs = { monoMs },
            wallClockMs = { wallMs },
            initialConfig = ListeningStatsConfig(minPlayThresholdSeconds = 40, minPlayThresholdPercent = 50),
        )

        // Unstarted track transition while paused -> must emit nothing
        tracker.onTrackTransition(
            nextTrack = testTrack(id = "unstarted"),
            isAutoCompleted = false,
            nextPositionMs = 0L,
            nextDurationMs = 180_000L,
            isPlaying = false,
        )
        tracker.flushAndClose(0L)
        assertTrue(emitted.isEmpty())

        // Short 30s track qualifies at 50% (15s), which is below 40s absolute cap
        val shortTrack = testTrack(id = "short", durationMs = 30_000L)
        tracker.onIsPlayingChanged(true, shortTrack, 0L, 30_000L)
        monoMs += 16_000L
        tracker.flushAndClose(16_000L, interrupted = false)
        assertTrue(emitted.last().countedAsPlay)

        // Long 180s track played for 25s does NOT qualify with 40s / 50% (90s) threshold
        val longTrack = testTrack(id = "long", durationMs = 180_000L)
        tracker.onIsPlayingChanged(true, longTrack, 0L, 180_000L)
        monoMs += 25_000L
        tracker.flushAndClose(25_000L, interrupted = false)
        assertFalse(emitted.last().countedAsPlay)
    }

    @Test
    fun trackerMarksNaturalCompletionAndIgnoresDuplicateTrackTransitions() {
        var monoMs = 0L
        val wallMs = epochAt(2026, 12, 22, 15, 0)
        val emitted = mutableListOf<ListeningSessionRecord>()
        val idCounter = AtomicInteger(1)
        val tracker = ListeningSessionTracker(
            persistSession = { emitted.add(it) },
            elapsedRealtimeMs = { monoMs },
            wallClockMs = { wallMs },
            sessionIdFactory = { "s-${idCounter.getAndIncrement()}" },
        )

        val t1 = testTrack(id = "t1", durationMs = 120_000L)
        val t2 = testTrack(id = "t2", durationMs = 180_000L)

        tracker.onIsPlayingChanged(true, t1, 0L, 120_000L)
        monoMs += 5_000L
        // Duplicate transition event for same track while not auto-completed -> ignored
        tracker.onTrackTransition(t1, isAutoCompleted = false, nextPositionMs = 5_000L, nextDurationMs = 120_000L, isPlaying = true)
        monoMs += 115_000L

        // Auto transition to track 2 marks track 1 completed
        tracker.onTrackTransition(t2, isAutoCompleted = true, nextPositionMs = 0L, nextDurationMs = 180_000L, isPlaying = true)
        val firstFinal = emitted.last { it.trackId == "t1" }
        assertTrue(firstFinal.completed)
        assertTrue(firstFinal.countedAsPlay)
        assertEquals(120_000L, firstFinal.listenedDurationMs)

        // STATE_ENDED marks track 2 completed
        monoMs += 180_000L
        tracker.onPlaybackEnded(180_000L)
        val secondFinal = emitted.last { it.trackId == "t2" }
        assertTrue(secondFinal.completed)
        assertEquals(180_000L, secondFinal.listenedDurationMs)
    }

    @Test
    fun calculatorAggregatesDailyWeeklyMonthlyYearlyHourlyGenreAndStreaks() {
        val now = epochAt(2026, 12, 22, 18, 0)
        val sessions = listOf(
            // Today (Dec 22)
            recordAt("r1", "t1", "Song A", "a1", "Artist One", "al1", "Album One", "Ambient", epochAt(2026, 12, 22, 9, 0), 180_000L),
            recordAt("r2", "t2", "Song B", "a1", "Artist One", "al1", "Album One", "Ambient", epochAt(2026, 12, 22, 17, 0), 120_000L),
            // Yesterday (Dec 21)
            recordAt("r3", "t1", "Song A", "a1", "Artist One", "al1", "Album One", "Ambient", epochAt(2026, 12, 21, 17, 0), 200_000L),
            // Two days ago (Dec 20)
            recordAt("r4", "t3", "Song C", "a2", "Artist Two", "al2", "Album Two", "Jazz", epochAt(2026, 12, 20, 22, 0), 150_000L),
            // Gap on Dec 19; older streak Nov 1-4 (4 days)
            recordAt("r5", "t3", "Song C", "a2", "Artist Two", "al2", "Album Two", "Jazz", epochAt(2026, 11, 1, 10, 0), 120_000L),
            recordAt("r6", "t3", "Song C", "a2", "Artist Two", "al2", "Album Two", "Jazz", epochAt(2026, 11, 2, 10, 0), 120_000L),
            recordAt("r7", "t3", "Song C", "a2", "Artist Two", "al2", "Album Two", "Jazz", epochAt(2026, 11, 3, 10, 0), 120_000L),
            recordAt("r8", "t3", "Song C", "a2", "Artist Two", "al2", "Album Two", "Jazz", epochAt(2026, 11, 4, 10, 0), 120_000L),
            // Previous year 2025
            recordAt("r9", "t9", "Old Track", "a9", "Classic", "al9", "Archive", "Rock", epochAt(2025, 6, 15, 20, 0), 240_000L),
        )

        val daily = ListeningStatsCalculator.computeOverview(sessions, StatsTimeRange.DAILY, now)
        assertEquals(2, daily.totalPlays)
        assertEquals(300_000L, daily.totalListenedMs)
        assertEquals(1, daily.uniqueArtists)

        val weekly = ListeningStatsCalculator.computeOverview(sessions, StatsTimeRange.WEEKLY, now)
        assertEquals(4, weekly.totalPlays)
        assertEquals(650_000L, weekly.totalListenedMs)
        assertEquals(2, weekly.uniqueArtists)
        assertEquals(3, weekly.uniqueTracks)

        val yearly = ListeningStatsCalculator.computeOverview(sessions, StatsTimeRange.YEARLY, now)
        assertEquals(8, yearly.totalPlays)
        assertEquals(1_130_000L, yearly.totalListenedMs)
        assertEquals(2, yearly.genreDistribution.size)
        assertEquals(1, yearly.hourlyActivity.first { it.hour == 9 }.playCount)
        assertEquals(2, yearly.hourlyActivity.first { it.hour == 17 }.playCount)

        // Streaks: current = 3 days (Dec 20-22), longest = 4 days (Nov 1-4)
        assertEquals(3, yearly.streaks.currentStreakDays)
        assertEquals(4, yearly.streaks.longestStreakDays)

        // Yearly recap switching 2026 vs 2025
        val recap2026 = ListeningStatsCalculator.computeYearlyRecap(sessions, 2026)
        assertEquals("December", recap2026.mostActiveMonthLabel)
        assertEquals("Artist Two", recap2026.topArtist?.artistName)
        assertEquals("Song C", recap2026.mostPlayedTrack?.title)

        val recap2025 = ListeningStatsCalculator.computeYearlyRecap(sessions, 2025)
        assertEquals("June", recap2025.mostActiveMonthLabel)
        assertEquals("Old Track", recap2025.mostPlayedTrack?.title)
        assertEquals(1, recap2025.uniqueTracks)
    }

    @Test
    fun roomPersistsAcrossSimulatedServiceRecreationAndResetPreservesLibrary() = runBlocking {
        val repo = ListeningStatsRepository(db.listeningStatsDao())
        // Seed a library track to verify stats reset does NOT touch tracks table
        db.trackDao().upsertTrack(
            TrackEntity(
                id = "lib-track",
                contentUri = "content://media/external/audio/lib-track",
                fingerprint = "fp-1",
                sourceType = "MEDIASTORE",
                title = "Keep Me",
                artistId = "art-1",
                artist = "Azureus",
                albumId = "alb-1",
                album = "Vault",
                albumArtist = "Azureus",
                genre = "Electronic",
                durationMs = 180_000L,
                trackNumber = 1,
                year = 2026,
                folderPath = "/Music",
                folderDisplayName = "Music",
                displayName = "keep_me.flac",
                mimeType = "audio/flac",
                fileSizeBytes = 10_000_000L,
                dateAddedSeconds = 1L,
                dateModifiedSeconds = 1L,
                codec = "FLAC",
                bitDepth = 24,
                sampleRateHz = 48_000,
                bitrateKbps = 1500,
                containerLabel = "FLAC",
                artworkUri = null,
            )
        )

        val dao = db.listeningStatsDao()
        var mono = 0L
        val wall = epochAt(2026, 12, 22, 11, 0)

        // Service instance #1 records 45s then gets destroyed
        val tracker1 = ListeningSessionTracker(
            persistSession = { runBlocking { repo.upsertSession(it) } },
            elapsedRealtimeMs = { mono },
            wallClockMs = { wall },
            sessionIdFactory = { "before-restart" },
        )
        tracker1.onIsPlayingChanged(true, testTrack(id = "lib-track", title = "Keep Me"), 0L, 180_000L)
        mono += 45_000L
        tracker1.flushAndClose(45_000L, interrupted = true)

        // Service instance #2 recreates after restart and records another 60s
        val tracker2 = ListeningSessionTracker(
            persistSession = { runBlocking { repo.upsertSession(it) } },
            elapsedRealtimeMs = { mono },
            wallClockMs = { wall + 120_000L },
            sessionIdFactory = { "after-restart" },
        )
        tracker2.onIsPlayingChanged(true, testTrack(id = "lib-track", title = "Keep Me"), 45_000L, 180_000L)
        mono += 60_000L
        tracker2.flushAndClose(105_000L, interrupted = false)

        // Upserting same sessionId again must deduplicate (still 2 rows)
        dao.upsertSession(ListeningSessionEntity.fromDomain(recordAt("after-restart", "lib-track", "Keep Me", startedAtMs = wall + 120_000L, listenedMs = 60_000L)))
        assertEquals(2, dao.getSessionCount())

        val snapshot = repo.getAllSessionsSnapshot()
        assertEquals(105_000L, snapshot.sumOf { it.listenedDurationMs })
        assertEquals(1, dao.searchHistory("Keep").size.coerceAtMost(1))

        // Reset statistics -> clears sessions, preserves music library
        repo.clearAllStatistics()
        assertEquals(0, dao.getSessionCount())
        assertNotNull(db.trackDao().findById("lib-track"))
    }

    @Test
    fun migration6To7CreatesListeningSessionsTableAndIndexes() {
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(6) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS tracks (id TEXT NOT NULL PRIMARY KEY)")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        val helper = factory.create(config)
        val sqlite = helper.writableDatabase
        try {
            AzureusDatabase.MIGRATION_6_7.migrate(sqlite)
            val tables = mutableSetOf<String>()
            sqlite.query("SELECT name FROM sqlite_master WHERE type='table'").use { c ->
                while (c.moveToNext()) tables.add(c.getString(0))
            }
            assertTrue(tables.contains("listening_sessions"))

            val indexes = mutableSetOf<String>()
            sqlite.query("SELECT name FROM sqlite_master WHERE type='index'").use { c ->
                while (c.moveToNext()) indexes.add(c.getString(0))
            }
            assertTrue(indexes.contains("index_listening_sessions_startedAtMs"))
            assertTrue(indexes.contains("index_listening_sessions_dateKey"))
            assertTrue(indexes.contains("index_listening_sessions_year"))
            assertTrue(indexes.contains("index_listening_sessions_countedAsPlay"))
        } finally {
            helper.close()
        }
    }

    @Test
    fun exporterProducesValidJsonAndEscapedCsv() {
        val sessions = listOf(
            recordAt(
                id = "exp-1",
                title = "=SUM(1,2), \"Quoted\"",
                artist = "Azureus",
                album = "Live",
                startedAtMs = epochAt(2026, 12, 22, 16, 30),
                listenedMs = 95_000L,
            )
        )
        val jsonStr = ListeningStatsExporter.exportStatisticsJson(sessions, ListeningStatsConfig(30, 50))
        val obj = JSONObject(jsonStr)
        assertEquals("Azureus", obj.getString("app"))
        assertEquals(1, obj.getJSONObject("overall").getInt("totalPlays"))
        assertEquals(95_000L, obj.getJSONObject("overall").getLong("totalListenedMs"))
        assertEquals(1, obj.getJSONArray("yearlyRecaps").length())

        val csv = ListeningStatsExporter.exportHistoryCsv(sessions)
        assertTrue(csv.startsWith("session_id,started_at,ended_at"))
        // Neutralized leading '=' and RFC-4180 escaped quotes
        assertTrue(csv.contains("\"'=SUM(1,2), \"\"Quoted\"\"\""))
    }
}
