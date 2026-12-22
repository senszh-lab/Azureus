package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AzureusDatabase
import com.example.data.local.PlaylistEntity
import com.example.data.local.ScannedFolderEntity
import com.example.data.local.TrackEntity
import com.example.data.scanner.AudioHeaderParser
import com.example.data.scanner.AudioMetadataExtractor
import com.example.data.scanner.SupportedAudioFormats
import com.example.domain.model.AudioCodec
import com.example.domain.model.AudioFormatSpec
import com.example.domain.model.Track
import com.example.domain.model.TrackSortOption
import com.example.ui.screens.library.sortTracks
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step02MusicLibraryTest {

    private lateinit var database: AzureusDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AzureusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `supported audio formats accepts all 7 codecs and rejects non-audio`() {
        listOf("a.flac", "b.wav", "c.alac", "d.mp3", "e.aac", "f.ogg", "g.m4a").forEach { name ->
            assertTrue("Expected supported: $name", SupportedAudioFormats.isSupported(name, null))
        }
        assertFalse(SupportedAudioFormats.isSupported("notes.txt", "text/plain"))
        assertFalse(SupportedAudioFormats.isSupported("cover.jpg", "image/jpeg"))
        assertFalse(SupportedAudioFormats.isSupported("archive.zip", "application/zip"))
    }

    @Test
    fun `audio header parser reads FLAC 24-bit 96kHz accurately`() {
        val flac = ByteArray(42)
        // Magic "fLaC"
        "fLaC".toByteArray(Charsets.US_ASCII).copyInto(flac, 0)
        // Block type 0 (STREAMINFO), length 34
        flac[4] = 0x00
        flac[5] = 0x00
        flac[6] = 0x00
        flac[7] = 34
        // sampleRate = 96000 (0x17700), channels = 2 (stored 1), bitDepth = 24 (stored 23 = 0x17)
        flac[18] = 0x17
        flac[19] = 0x70
        flac[20] = 0x03 // high nibble 0, channels-1 = 1 (bits 3..1), bitDepth MSB = 1
        flac[21] = 0x70 // bitDepth lower 4 bits = 0x7 -> 0x17 = 23 -> +1 = 24-bit

        val parsed = AudioHeaderParser.parseBytes(flac, "flac")
        assertEquals(AudioCodec.FLAC, parsed.codec)
        assertEquals(96_000, parsed.sampleRateHz)
        assertEquals(24, parsed.bitDepth)
    }

    @Test
    fun `audio header parser reads WAV PCM header accurately`() {
        val wav = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray(Charsets.US_ASCII))
        wav.putInt(36)
        wav.put("WAVE".toByteArray(Charsets.US_ASCII))
        wav.put("fmt ".toByteArray(Charsets.US_ASCII))
        wav.putInt(16) // PCM fmt chunk size
        wav.putShort(1) // PCM format
        wav.putShort(2) // channels
        wav.putInt(48_000) // sampleRate
        wav.putInt(288_000) // byteRate = 48000 * 2 * 3 bytes = 2304 kbps
        wav.putShort(6) // blockAlign
        wav.putShort(24) // bitsPerSample

        val parsed = AudioHeaderParser.parseBytes(wav.array(), "wav")
        assertEquals(AudioCodec.WAV, parsed.codec)
        assertEquals(48_000, parsed.sampleRateHz)
        assertEquals(24, parsed.bitDepth)
        assertEquals(2_304, parsed.bitrateKbps)
    }

    @Test
    fun `audio format spec never mislabels lossy formats as lossless or hi-res`() {
        val mp3 = AudioFormatSpec(AudioCodec.MP3, sampleRateHz = 44_100, bitrateKbps = 320)
        assertFalse(mp3.isLossless)
        assertFalse(mp3.isHiRes)
        assertEquals("MP3", mp3.compactBadgeLabel)

        val m4aUnknown = AudioFormatSpec(AudioCodec.M4A, sampleRateHz = 48_000, bitrateKbps = 256)
        assertFalse(m4aUnknown.isLossless)
        assertFalse(m4aUnknown.isHiRes)

        val alacCd = AudioFormatSpec(AudioCodec.ALAC, bitDepth = 16, sampleRateHz = 44_100)
        assertTrue(alacCd.isLossless)
        assertFalse(alacCd.isHiRes)
        assertEquals("ALAC • LOSSLESS", alacCd.compactBadgeLabel)

        val flacHiRes = AudioFormatSpec(AudioCodec.FLAC, bitDepth = 24, sampleRateHz = 96_000)
        assertTrue(flacHiRes.isLossless)
        assertTrue(flacHiRes.isHiRes)
        assertEquals("FLAC • HI-RES", flacHiRes.compactBadgeLabel)
    }

    @Test
    fun `corrupted header bytes return empty parsed header safely`() {
        val parsed = AudioHeaderParser.parseBytes(byteArrayOf(0x01, 0x02, 0x03), "flac")
        assertNull(parsed.codec)
        assertNull(parsed.sampleRateHz)
        assertNull(parsed.bitDepth)
    }

    @Test
    fun `sorting supports all 7 requested options`() {
        val t1 = sampleTrack("1", "Zephyr", "Clara", "Solar", 200_000L, 100L)
        val t2 = sampleTrack("2", "Amber", "Bruno", "Midnight", 350_000L, 300L)
        val t3 = sampleTrack("3", "Drift", "Alice", "Echoes", 180_000L, 200L)
        val list = listOf(t1, t2, t3)

        assertEquals(listOf("2", "3", "1"), sortTracks(list, TrackSortOption.TITLE_ASC).map { it.id })
        assertEquals(listOf("1", "3", "2"), sortTracks(list, TrackSortOption.TITLE_DESC).map { it.id })
        assertEquals(listOf("2", "3", "1"), sortTracks(list, TrackSortOption.RECENTLY_ADDED).map { it.id })
        assertEquals(listOf("1", "3", "2"), sortTracks(list, TrackSortOption.OLDEST_ADDED).map { it.id })
        assertEquals(listOf("2", "1", "3"), sortTracks(list, TrackSortOption.DURATION).map { it.id })
        assertEquals(listOf("3", "2", "1"), sortTracks(list, TrackSortOption.ARTIST).map { it.id })
        assertEquals(listOf("3", "2", "1"), sortTracks(list, TrackSortOption.ALBUM).map { it.id })
    }

    @Test
    fun `room persists tracks, favorites, folders, and ordered playlists`() = runTest {
        val trackDao = database.trackDao()
        val playlistDao = database.playlistDao()
        val folderDao = database.scannedFolderDao()

        val tA = sampleEntity("trk_a", "content://media/1", "Alpha", "FLAC")
        val tB = sampleEntity("trk_b", "content://media/2", "Beta", "WAV")
        trackDao.upsertTracks(listOf(tA, tB))

        // Favorite toggle persists
        trackDao.toggleFavorite("trk_a")
        val favs = trackDao.observeFavorites().first()
        assertEquals(listOf("trk_a"), favs.map { it.id })

        // Duplicate fingerprint detection helper
        val fp1 = AudioMetadataExtractor.buildFingerprint("song.flac", 25_000_000L, 240_000L, "Alpha", "Artist")
        val fp2 = AudioMetadataExtractor.buildFingerprint("song.flac", 25_000_000L, 240_500L, "Alpha", "Artist")
        assertEquals(fp1, fp2)

        // Persisted SAF folder
        folderDao.upsertFolder(ScannedFolderEntity("content://tree/music", "Hi-Res Music", 10L, null))
        assertEquals(1, folderDao.getFoldersSnapshot().size)

        // Playlist CRUD + reorder
        playlistDao.upsertPlaylist(PlaylistEntity("pl_1", "Night Mix", "Late listening", 1L, 1L))
        playlistDao.addTracksToPlaylist("pl_1", listOf("trk_a", "trk_b"), 2L)
        playlistDao.replacePlaylistOrder("pl_1", listOf("trk_b", "trk_a"), 3L)

        val ordered = playlistDao.getCrossRefsForPlaylist("pl_1").sortedBy { it.position }
        assertEquals(listOf("trk_b", "trk_a"), ordered.map { it.trackId })

        playlistDao.renamePlaylist("pl_1", "Midnight Hi-Res", "Updated", 4L)
        assertEquals("Midnight Hi-Res", playlistDao.observePlaylists().first().first().name)

        playlistDao.removeTrackFromPlaylist("pl_1", "trk_b")
        assertEquals(listOf("trk_a"), playlistDao.getCrossRefsForPlaylist("pl_1").map { it.trackId })

        playlistDao.deletePlaylist("pl_1")
        assertTrue(playlistDao.observePlaylists().first().isEmpty())
    }

    private fun sampleTrack(
        id: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        addedSec: Long,
    ) = Track(
        id = id,
        contentUri = "content://media/$id",
        title = title,
        artistId = "art_$artist",
        artistName = artist,
        albumId = "alb_$album",
        albumTitle = album,
        durationMs = durationMs,
        audioFormat = AudioFormatSpec(AudioCodec.FLAC, bitDepth = 24, sampleRateHz = 96_000),
        dateAddedSeconds = addedSec,
        sourceFolder = "/Music",
        folderDisplayName = "Music",
    )

    private fun sampleEntity(id: String, uri: String, title: String, codec: String) = TrackEntity(
        id = id,
        contentUri = uri,
        fingerprint = AudioMetadataExtractor.stableHash(uri),
        sourceType = "MEDIASTORE",
        title = title,
        artistId = "art_1",
        artist = "Artist",
        albumId = "alb_1",
        album = "Album",
        albumArtist = null,
        genre = "Electronic",
        durationMs = 240_000L,
        trackNumber = 1,
        year = 2025,
        folderPath = "/Music",
        folderDisplayName = "Music",
        displayName = "$title.${codec.lowercase()}",
        mimeType = "audio/${codec.lowercase()}",
        fileSizeBytes = 24_000_000L,
        dateAddedSeconds = 1_700_000_000L,
        dateModifiedSeconds = 1_700_000_000L,
        codec = codec,
        bitDepth = 24,
        sampleRateHz = 96_000,
        bitrateKbps = 2_400,
        containerLabel = codec,
        artworkUri = null,
    )
}
