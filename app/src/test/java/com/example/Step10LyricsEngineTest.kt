package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AzureusDatabase
import com.example.data.lyrics.EmbeddedLyricsExtractor
import com.example.data.lyrics.LrcParser
import com.example.data.lyrics.LyricsRepository
import com.example.data.lyrics.LyricsTextDecoder
import com.example.data.lyrics.PlainLyricsParser
import com.example.data.lyrics.providers.LrclibLyricsProvider
import com.example.data.lyrics.providers.LyricsProvider
import com.example.domain.model.AudioCodec
import com.example.domain.model.AudioFormatSpec
import com.example.domain.model.LyricsLine
import com.example.domain.model.LyricsLoadState
import com.example.domain.model.LyricsSearchQuery
import com.example.domain.model.LyricsSearchResult
import com.example.domain.model.LyricsSourceType
import com.example.domain.model.LyricsSyncEngine
import com.example.domain.model.LyricsSyncType
import com.example.domain.model.Track
import com.example.ui.viewmodel.LyricsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step10LyricsEngineTest {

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
        id: String = "track-1",
        title: String = "Midnight Echo",
        artist: String = "Azureus Ensemble",
        album: String = "Sapphire Sessions",
        durationMs: Long = 210_000L,
    ) = Track(
        id = id,
        contentUri = "content://media/external/audio/media/999",
        title = title,
        artistId = "art-1",
        artistName = artist,
        albumId = "album-1",
        albumTitle = album,
        albumArtist = artist,
        durationMs = durationMs,
        trackNumber = 1,
        genre = "Electronic",
        audioFormat = AudioFormatSpec(
            codec = AudioCodec.FLAC,
            sampleRateHz = 48_000,
            bitDepth = 24,
            bitrateKbps = 1600,
            channelCount = 2,
        ),
        sourceFolder = "/Music",
        folderDisplayName = "Music",
    )

    @Test
    fun lrcParserExtractsMetadataMultipleTimestampsEnhancedTagsAndTranslations() {
        val raw = """
            [ti:Midnight Echo]
            [ar:Azureus Ensemble]
            [al:Sapphire Sessions]
            [offset:250]
            [la:ja]
            [00:10.50]<00:10.50>Yoru <00:11.00>ga akeru || The night breaks open
            [00:15.00][01:02.25]Beyond the sound
            [00:20.000]Hikari no naka
            [00:20.000]Inside the light
            [00:25:50]Final pulse
        """.trimIndent()

        val parsed = LrcParser.parse(raw)
        assertEquals(LyricsSyncType.SYNCED, parsed.syncType)
        assertFalse(parsed.isInstrumental)
        assertEquals("Midnight Echo", parsed.metadata.title)
        assertEquals("Azureus Ensemble", parsed.metadata.artist)
        assertEquals("Sapphire Sessions", parsed.metadata.album)
        assertEquals(250L, parsed.metadata.embeddedOffsetMs)
        assertEquals("ja", parsed.metadata.language)

        // Expanded & sorted by timestamp: 10500, 15000, 20000, 25500, 62250
        assertEquals(5, parsed.lines.size)
        assertEquals(10_500L, parsed.lines[0].timestampMs)
        assertEquals("Yoru ga akeru", parsed.lines[0].text)
        assertEquals("The night breaks open", parsed.lines[0].translation)

        assertEquals(15_000L, parsed.lines[1].timestampMs)
        assertEquals("Beyond the sound", parsed.lines[1].text)
        assertTrue(parsed.lines[1].isRepeatedTimestamp)

        assertEquals(20_000L, parsed.lines[2].timestampMs)
        assertEquals("Hikari no naka", parsed.lines[2].text)
        assertEquals("Inside the light", parsed.lines[2].translation)

        assertEquals(25_500L, parsed.lines[3].timestampMs)
        assertEquals("Final pulse", parsed.lines[3].text)

        assertEquals(62_250L, parsed.lines[4].timestampMs)
        assertEquals("Beyond the sound", parsed.lines[4].text)
        assertTrue(parsed.lines[4].isRepeatedTimestamp)
    }

    @Test
    fun lrcParserHandlesInstrumentalAndPlainFallbackAndMalformedInput() {
        val inst = LrcParser.parse("[00:00.00][Instrumental]")
        assertTrue(inst.isInstrumental)

        val plain = PlainLyricsParser.parse("First line\n\nSecond line")
        assertEquals(LyricsSyncType.PLAIN, plain.syncType)
        assertEquals(3, plain.lines.size) // includes blank stanza separator
        assertEquals(2, plain.lines.count { it.text.isNotEmpty() })
        assertNull(plain.lines[0].timestampMs)

        val empty = LrcParser.parse("   \n\r\n  ")
        assertTrue(empty.lines.isEmpty())
        assertFalse(empty.isInstrumental)

        val malformed = LrcParser.parse("[99:99.99]Bad seconds\n[not:a:time]Keep text\n[00:05.10]Valid")
        assertEquals(LyricsSyncType.SYNCED, malformed.syncType)
        assertTrue(malformed.lines.any { it.timestampMs == 5_100L && it.text == "Valid" })

        val garbage = byteArrayOf(0x00, 0xFF.toByte(), 0xFE.toByte(), 0x01, 0x02, 0x80.toByte())
        val decoded = LyricsTextDecoder.decode(garbage)
        val parsedGarbage = LrcParser.parse(decoded)
        assertNotNull(parsedGarbage)
    }

    @Test
    fun textDecoderSupportsUtf8BomUtf16LeBeAndWindows1252() {
        val sample = "Café — 夜明け"
        val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + sample.toByteArray(Charsets.UTF_8)
        assertEquals(sample, LyricsTextDecoder.decode(utf8Bom))

        val utf16Le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + sample.toByteArray(Charsets.UTF_16LE)
        assertEquals(sample, LyricsTextDecoder.decode(utf16Le))

        val utf16Be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + sample.toByteArray(Charsets.UTF_16BE)
        assertEquals(sample, LyricsTextDecoder.decode(utf16Be))

        val win1252Bytes = "Café naïve".toByteArray(Charset.forName("windows-1252"))
        assertEquals("Café naïve", LyricsTextDecoder.decode(win1252Bytes))
    }

    @Test
    fun syncEngineCalculatesActiveLineWithOffsetSeekingPauseAndRepeatedLines() {
        val lines = listOf(
            LyricsLine(orderIndex = 0, timestampMs = 5_000L, text = "Line 1"),
            LyricsLine(orderIndex = 1, timestampMs = 10_000L, text = "Chorus", isRepeatedTimestamp = true),
            LyricsLine(orderIndex = 2, timestampMs = 15_000L, text = "Verse 2"),
            LyricsLine(orderIndex = 3, timestampMs = 25_000L, text = "Chorus", isRepeatedTimestamp = true),
        )

        // Before first timestamp
        assertEquals(-1, LyricsSyncEngine.findActiveLineIndex(lines, 2_000L, 0L))
        // Exact boundary
        assertEquals(0, LyricsSyncEngine.findActiveLineIndex(lines, 5_000L, 0L))
        // Forward seek
        assertEquals(2, LyricsSyncEngine.findActiveLineIndex(lines, 18_500L, 0L))
        // Repeated chorus second occurrence
        assertEquals(3, LyricsSyncEngine.findActiveLineIndex(lines, 26_000L, 0L))
        // Backward seek
        assertEquals(1, LyricsSyncEngine.findActiveLineIndex(lines, 12_000L, 0L))
        // Pause/resume at exact same position stays identical
        assertEquals(1, LyricsSyncEngine.findActiveLineIndex(lines, 12_000L, 0L))
        // Positive offset shifts lyrics earlier (effectivePos = pos + offset)
        assertEquals(2, LyricsSyncEngine.findActiveLineIndex(lines, 13_500L, 2_000L))
        // Negative offset shifts lyrics later
        assertEquals(0, LyricsSyncEngine.findActiveLineIndex(lines, 11_000L, -2_000L))
    }

    @Test
    fun lrclibProviderParsesSyncedPlainInstrumentalAndRejectsMalformedRecords() {
        val provider = LrclibLyricsProvider()

        val syncedJson = JSONObject().apply {
            put("id", 42)
            put("trackName", "Midnight Echo")
            put("artistName", "Azureus")
            put("albumName", "Sessions")
            put("duration", 210.4)
            put("instrumental", false)
            put("syncedLyrics", "[00:01.00]Hello")
            put("plainLyrics", "Hello")
        }
        val synced = provider.parseTrackRecord(syncedJson)
        assertNotNull(synced)
        assertTrue(synced!!.hasSyncedLyrics)
        assertTrue(synced.hasPlainLyrics)
        assertEquals("42", synced.providerTrackId)
        assertEquals("LRCLIB", synced.providerName)

        val instJson = JSONObject().apply {
            put("id", 43)
            put("trackName", "Prelude")
            put("artistName", "Azureus")
            put("instrumental", true)
            put("syncedLyrics", JSONObject.NULL)
            put("plainLyrics", JSONObject.NULL)
        }
        val inst = provider.parseTrackRecord(instJson)
        assertNotNull(inst)
        assertTrue(inst!!.isInstrumental)

        val emptyJson = JSONObject().apply {
            put("id", 44)
            put("trackName", "Empty")
            put("artistName", "Azureus")
        }
        assertNull(provider.parseTrackRecord(emptyJson))

        val missingIdJson = JSONObject().apply {
            put("trackName", "NoId")
            put("plainLyrics", "Hi")
        }
        assertNull(provider.parseTrackRecord(missingIdJson))
    }

    @Test
    fun embeddedLyricsExtractorReadsId3UsltSyltFlacAndSkipsTruncatedData() {
        // 1. Synthetic ID3v2.3 with USLT
        val usltPayload = ByteArrayOutputStream().apply {
            write(0x00) // ISO-8859-1 encoding
            write("eng".toByteArray(Charsets.US_ASCII))
            write(0x00) // empty description terminator
            write("[00:02.00]Hello from USLT\n[00:06.00]Second line".toByteArray(Charsets.ISO_8859_1))
        }.toByteArray()
        val id3Uslt = buildId3v23("USLT", usltPayload)
        val usltResult = EmbeddedLyricsExtractor.extractFromStream(ByteArrayInputStream(id3Uslt), "mp3")
        assertNotNull(usltResult)
        assertEquals(LyricsSyncType.SYNCED, usltResult!!.parsed.syncType)
        assertEquals("Hello from USLT", usltResult.parsed.lines.first().text)

        // 2. Synthetic ID3v2.3 with SYLT (timestamp format 0x02 = milliseconds)
        val syltPayload = ByteArrayOutputStream().apply {
            write(0x00) // ISO-8859-1
            write("eng".toByteArray(Charsets.US_ASCII))
            write(0x02) // ms
            write(0x01) // lyrics content type
            write(0x00) // description terminator
            write("First SYLT".toByteArray(Charsets.ISO_8859_1))
            write(0x00)
            write(byteArrayOf(0x00, 0x00, 0x05, 0xDC.toByte())) // 1500 ms
            write("Second SYLT".toByteArray(Charsets.ISO_8859_1))
            write(0x00)
            write(byteArrayOf(0x00, 0x00, 0x13, 0x88.toByte())) // 5000 ms
        }.toByteArray()
        val id3Sylt = buildId3v23("SYLT", syltPayload)
        val syltResult = EmbeddedLyricsExtractor.extractFromStream(ByteArrayInputStream(id3Sylt), "mp3")
        assertNotNull(syltResult)
        assertEquals(LyricsSyncType.SYNCED, syltResult!!.parsed.syncType)
        assertEquals(2, syltResult.parsed.lines.size)
        assertEquals(1500L, syltResult.parsed.lines[0].timestampMs)
        assertEquals(5000L, syltResult.parsed.lines[1].timestampMs)

        // 3. Synthetic FLAC Vorbis Comment with LYRICS
        val flacBytes = buildFlacWithVorbisLyrics("[00:03.00]FLAC lyric line")
        val flacResult = EmbeddedLyricsExtractor.extractFromStream(ByteArrayInputStream(flacBytes), "flac")
        assertNotNull(flacResult)
        assertEquals(LyricsSyncType.SYNCED, flacResult!!.parsed.syncType)
        assertEquals("FLAC lyric line", flacResult.parsed.lines.first().text)

        // 4. Truncated / malformed headers never throw
        assertNull(EmbeddedLyricsExtractor.extractFromStream(ByteArrayInputStream(byteArrayOf(0x49, 0x44, 0x33)), "mp3"))
        assertNull(EmbeddedLyricsExtractor.extractFromStream(ByteArrayInputStream(byteArrayOf(0x66, 0x4C, 0x61, 0x43, 0x04)), "flac"))
    }

    @Test
    fun roomPersistenceDeduplicatesOverridesFallsBackCachesOnlineAndPersistsOffsets() = runBlocking {
        val fakeProvider = FakeLyricsProvider(
            bestMatch = LyricsSearchResult(
                providerId = "fake",
                providerName = "FakeLib",
                providerTrackId = "100",
                attribution = "FakeLib",
                title = "Midnight Echo",
                artist = "Azureus Ensemble",
                album = "Sapphire Sessions",
                durationSec = 210.0,
                language = "en",
                isInstrumental = false,
                syncedLyricsRaw = "[00:01.00]Online cached line",
                plainLyricsRaw = "Online cached line",
            )
        )
        val repo = LyricsRepository(
            context = null,
            lyricsDao = db.lyricsDao(),
            scannedFolderDao = null,
            providers = listOf(fakeProvider),
            localLocator = null,
        )
        val track = testTrack()

        // Online fetch caches into Room
        val online = repo.resolveForTrack(track, allowOnlineLookup = true)
        assertNotNull(online)
        assertEquals(LyricsSourceType.ONLINE, online!!.sourceType)
        assertEquals(1, fakeProvider.getCalls)

        // Offline resolve hits Room cache without calling provider again
        val cached = repo.resolveForTrack(track, allowOnlineLookup = false)
        assertNotNull(cached)
        assertEquals("Online cached line", cached!!.lines.first().text)
        assertEquals(1, fakeProvider.getCalls)

        // Saving manual lyrics twice deduplicates by (trackId, sourceType)
        repo.saveManualLyrics(track.id, "[00:02.00]Manual v1", "en", false, track.title, track.artistName, track.albumTitle)
        repo.saveManualLyrics(track.id, "[00:02.00]Manual v2", "en", false, track.title, track.artistName, track.albumTitle)
        val allAfterManual = db.lyricsDao().getAllForTrack(track.id)
        assertEquals(1, allAfterManual.count { it.lyrics.sourceType == LyricsSourceType.MANUAL.name })

        // Manual override takes priority over cached online lyrics
        val primary = repo.resolveForTrack(track, allowOnlineLookup = false)
        assertEquals(LyricsSourceType.MANUAL, primary!!.sourceType)
        assertEquals("Manual v2", primary.lines.first().text)

        // Offset persistence & reset
        repo.setOffsetForTrack(track.id, 1250L)
        assertEquals(1250L, repo.getOffsetForTrack(track.id))
        repo.setOffsetForTrack(track.id, 0L)
        assertEquals(0L, repo.getOffsetForTrack(track.id))

        // Deleting manual lyrics falls back to cached online lyrics
        repo.deleteManualLyrics(track.id)
        val fallback = repo.resolveForTrack(track, allowOnlineLookup = false)
        assertNotNull(fallback)
        assertEquals(LyricsSourceType.ONLINE, fallback!!.sourceType)
        assertEquals("Online cached line", fallback.lines.first().text)
    }

    @Test
    fun migration5To6CreatesAllLyricsTablesAndIndexes() {
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null) // in-memory
            .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    // Minimal v5 placeholder table to verify migration adds v6 tables cleanly
                    db.execSQL("CREATE TABLE IF NOT EXISTS tracks (id TEXT NOT NULL PRIMARY KEY)")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        val helper = factory.create(config)
        val sqliteDb = helper.writableDatabase
        try {
            AzureusDatabase.MIGRATION_5_6.migrate(sqliteDb)
            val tableNames = mutableSetOf<String>()
            sqliteDb.query("SELECT name FROM sqlite_master WHERE type='table'").use { cursor ->
                while (cursor.moveToNext()) {
                    tableNames.add(cursor.getString(0))
                }
            }
            assertTrue(tableNames.contains("track_lyrics"))
            assertTrue(tableNames.contains("lyrics_lines"))
            assertTrue(tableNames.contains("track_lyrics_offsets"))
            assertTrue(tableNames.contains("lyrics_search_cache"))

            val indexNames = mutableSetOf<String>()
            sqliteDb.query("SELECT name FROM sqlite_master WHERE type='index'").use { cursor ->
                while (cursor.moveToNext()) {
                    indexNames.add(cursor.getString(0))
                }
            }
            assertTrue(indexNames.contains("index_track_lyrics_trackId_sourceType"))
            assertTrue(indexNames.contains("index_lyrics_lines_lyricsId_orderIndex"))
        } finally {
            helper.close()
        }
    }

    @Test
    fun viewModelCancelsStaleTrackResolutionAndPreservesExplicitZeroOffset() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val provider = object : LyricsProvider {
                override val id = "delayed"
                override val displayName = "DelayedProvider"
                override val attribution = "DelayedProvider"
                override val isConfigured = true
                override suspend fun getBestMatch(track: Track): Result<LyricsSearchResult?> {
                    if (track.id == "track-slow") {
                        delay(500)
                        return Result.success(
                            LyricsSearchResult(
                                id, displayName, "slow", attribution, track.title, track.artistName,
                                track.albumTitle, 180.0, "en", false, "[offset:500]\n[00:01.00]STALE", null
                            )
                        )
                    }
                    return Result.success(
                        LyricsSearchResult(
                            id, displayName, "fast", attribution, track.title, track.artistName,
                            track.albumTitle, 180.0, "en", false, "[offset:500]\n[00:01.00]CURRENT", null
                        )
                    )
                }

                override suspend fun search(query: LyricsSearchQuery) = Result.success(emptyList<LyricsSearchResult>())
            }
            val repo = LyricsRepository(
                context = null,
                lyricsDao = db.lyricsDao(),
                scannedFolderDao = null,
                providers = listOf(provider),
                localLocator = null,
            )
            val vm = LyricsViewModel(repo)

            vm.onTrackChanged(testTrack(id = "track-slow", title = "Slow"))
            vm.onTrackChanged(testTrack(id = "track-fast", title = "Fast"))

            // Wait deterministically for Dispatchers.IO Room writes to finish
            val deadlineMs = System.currentTimeMillis() + 3_000L
            while (vm.uiState.value.loadState !is LyricsLoadState.Loaded && System.currentTimeMillis() < deadlineMs) {
                testScheduler.runCurrent()
                Thread.sleep(20L)
            }
            val loaded = vm.uiState.value.loadState
            assertTrue(loaded is LyricsLoadState.Loaded)
            assertEquals("CURRENT", (loaded as LyricsLoadState.Loaded).document.lines.first().text)

            // Reset offset explicitly to 0ms and ensure it does not revert to embedded [offset:500]
            vm.resetOffset()
            val resetDeadlineMs = System.currentTimeMillis() + 1_000L
            while (System.currentTimeMillis() < resetDeadlineMs) {
                testScheduler.runCurrent()
                Thread.sleep(20L)
            }
            assertEquals(0L, vm.uiState.value.offsetMs)
            assertEquals(0L, (vm.uiState.value.loadState as LyricsLoadState.Loaded).document.offsetMs)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakeLyricsProvider(
        private val bestMatch: LyricsSearchResult?,
    ) : LyricsProvider {
        var getCalls = 0
        override val id = "fake"
        override val displayName = "FakeLib"
        override val attribution = "FakeLib"
        override val isConfigured = true

        override suspend fun getBestMatch(track: Track): Result<LyricsSearchResult?> {
            getCalls++
            return Result.success(bestMatch)
        }

        override suspend fun search(query: LyricsSearchQuery): Result<List<LyricsSearchResult>> =
            Result.success(listOfNotNull(bestMatch))
    }

    private fun buildId3v23(frameId: String, payload: ByteArray): ByteArray {
        val frame = ByteArrayOutputStream().apply {
            write(frameId.toByteArray(Charsets.US_ASCII))
            write(intToBigEndian(payload.size))
            write(byteArrayOf(0x00, 0x00)) // flags
            write(payload)
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write("ID3".toByteArray(Charsets.US_ASCII))
            write(byteArrayOf(0x03, 0x00, 0x00)) // v2.3.0, flags 0
            write(intToSyncSafe(frame.size))
            write(frame)
        }.toByteArray()
    }

    private fun buildFlacWithVorbisLyrics(lyricsText: String): ByteArray {
        val comment = "LYRICS=$lyricsText".toByteArray(Charsets.UTF_8)
        val vendor = "AzureusTest".toByteArray(Charsets.UTF_8)
        val vorbis = ByteArrayOutputStream().apply {
            write(intToLittleEndian(vendor.size))
            write(vendor)
            write(intToLittleEndian(1)) // 1 comment
            write(intToLittleEndian(comment.size))
            write(comment)
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write("fLaC".toByteArray(Charsets.US_ASCII))
            // Last metadata block (0x80) | VORBIS_COMMENT (0x04) = 0x84
            write(0x84)
            write(byteArrayOf(
                ((vorbis.size ushr 16) and 0xFF).toByte(),
                ((vorbis.size ushr 8) and 0xFF).toByte(),
                (vorbis.size and 0xFF).toByte(),
            ))
            write(vorbis)
        }.toByteArray()
    }

    private fun intToBigEndian(v: Int): ByteArray = byteArrayOf(
        ((v ushr 24) and 0xFF).toByte(),
        ((v ushr 16) and 0xFF).toByte(),
        ((v ushr 8) and 0xFF).toByte(),
        (v and 0xFF).toByte(),
    )

    private fun intToLittleEndian(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v ushr 8) and 0xFF).toByte(),
        ((v ushr 16) and 0xFF).toByte(),
        ((v ushr 24) and 0xFF).toByte(),
    )

    private fun intToSyncSafe(v: Int): ByteArray = byteArrayOf(
        ((v ushr 21) and 0x7F).toByte(),
        ((v ushr 14) and 0x7F).toByte(),
        ((v ushr 7) and 0x7F).toByte(),
        (v and 0x7F).toByte(),
    )
}
