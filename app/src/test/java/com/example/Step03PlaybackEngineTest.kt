package com.example

import android.content.Context
import androidx.media3.common.PlaybackException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AzureusDatabase
import com.example.data.local.TrackEntity
import com.example.data.scanner.AudioHeaderParser
import com.example.data.scanner.AudioMetadataExtractor
import com.example.domain.model.AudioCodec
import com.example.domain.model.AudioFormatSpec
import com.example.domain.model.OutputAudioInfo
import com.example.domain.model.PlaybackError
import com.example.domain.model.RepeatMode
import com.example.domain.model.Track
import com.example.domain.playback.PreviewPlaybackController
import com.example.playback.AudioProcessingPipeline
import com.example.playback.PersistedPlaybackState
import com.example.playback.PlaybackErrorMapper
import com.example.playback.PlaybackPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step03PlaybackEngineTest {

    @Test
    fun `queue operations support playNext, addToQueue, reorder, remove, clear, shuffle, and repeat`() {
        val t1 = sampleTrack("t1", "First")
        val t2 = sampleTrack("t2", "Second")
        val t3 = sampleTrack("t3", "Third")
        val t4 = sampleTrack("t4", "Fourth")

        val controller = PreviewPlaybackController()
        controller.selectTrack(t1, listOf(t1, t2), "Test Album", startPlaying = true)
        assertEquals(listOf("t1", "t2"), controller.state.value.queue.map { it.id })
        assertTrue(controller.state.value.isPlaying)

        // Play Next inserts right after active track
        controller.playNext(t3)
        assertEquals(listOf("t1", "t3", "t2"), controller.state.value.queue.map { it.id })

        // Add to Queue appends at end
        controller.addToQueue(t4)
        assertEquals(listOf("t1", "t3", "t2", "t4"), controller.state.value.queue.map { it.id })

        // Reorder moves item accurately
        controller.moveQueueItem(3, 1)
        assertEquals(listOf("t1", "t4", "t3", "t2"), controller.state.value.queue.map { it.id })

        // Remove non-current item keeps active track
        controller.removeFromQueue(2)
        assertEquals(listOf("t1", "t4", "t2"), controller.state.value.queue.map { it.id })
        assertEquals("t1", controller.state.value.currentTrack?.id)

        // Shuffle & repeat cycling
        controller.toggleShuffle()
        assertTrue(controller.state.value.shuffleEnabled)
        assertEquals(RepeatMode.OFF, controller.state.value.repeatMode)
        controller.cycleRepeatMode()
        assertEquals(RepeatMode.ALL, controller.state.value.repeatMode)
        controller.cycleRepeatMode()
        assertEquals(RepeatMode.ONE, controller.state.value.repeatMode)
        controller.cycleRepeatMode()
        assertEquals(RepeatMode.OFF, controller.state.value.repeatMode)

        // Clear empties queue and stops playback
        controller.clearQueue()
        assertTrue(controller.state.value.queue.isEmpty())
        assertNull(controller.state.value.currentTrack)
        assertFalse(controller.state.value.isPlaying)
    }

    @Test
    fun `audio header parser extracts channel counts for FLAC, WAV, and OGG Vorbis`() {
        // FLAC 24-bit 96 kHz Stereo
        val flac = ByteArray(42)
        "fLaC".toByteArray(Charsets.US_ASCII).copyInto(flac, 0)
        flac[4] = 0x00
        flac[7] = 34
        flac[18] = 0x17
        flac[19] = 0x70
        flac[20] = 0x03 // channels-1 = 1 -> Stereo (2)
        flac[21] = 0x70
        val flacHeader = AudioHeaderParser.parseBytes(flac, "flac")
        assertEquals(2, flacHeader.channelCount)
        assertEquals(24, flacHeader.bitDepth)
        assertEquals(96_000, flacHeader.sampleRateHz)

        // WAV 16-bit 44.1 kHz Mono
        val wav = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray(Charsets.US_ASCII))
        wav.putInt(36)
        wav.put("WAVE".toByteArray(Charsets.US_ASCII))
        wav.put("fmt ".toByteArray(Charsets.US_ASCII))
        wav.putInt(16)
        wav.putShort(1)
        wav.putShort(1) // Mono
        wav.putInt(44_100)
        wav.putInt(88_200)
        wav.putShort(2)
        wav.putShort(16)
        val wavHeader = AudioHeaderParser.parseBytes(wav.array(), "wav")
        assertEquals(1, wavHeader.channelCount)
        assertEquals(44_100, wavHeader.sampleRateHz)
        assertEquals(16, wavHeader.bitDepth)

        // OGG Vorbis Stereo 48 kHz
        val ogg = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
        ogg.put("OggS".toByteArray(Charsets.US_ASCII))
        ogg.position(28)
        val vorbisOffset = ogg.position()
        ogg.put(0x01)
        ogg.put("vorbis".toByteArray(Charsets.US_ASCII))
        ogg.putInt(0) // version
        ogg.put(2.toByte()) // channels = 2
        ogg.putInt(48_000) // sample rate
        ogg.putInt(0) // bitrate max
        ogg.putInt(192_000) // nominal bitrate
        assertEquals(28, vorbisOffset)
        val oggHeader = AudioHeaderParser.parseBytes(ogg.array(), "ogg")
        assertEquals(AudioCodec.OGG, oggHeader.codec)
        assertEquals(2, oggHeader.channelCount)
        assertEquals(48_000, oggHeader.sampleRateHz)
        assertEquals(192, oggHeader.bitrateKbps)
    }

    @Test
    fun `source metadata formats truthfully and remains distinct from output info`() {
        val flac = AudioFormatSpec(
            codec = AudioCodec.FLAC,
            bitDepth = 24,
            sampleRateHz = 96_000,
            channelCount = 2,
        )
        assertEquals("FLAC | 24-bit | 96 kHz | Stereo", flac.detailedSourceLine)

        val mp3Incomplete = AudioFormatSpec(
            codec = AudioCodec.MP3,
            bitrateKbps = 320,
        )
        assertEquals("MP3 | 320 kbps", mp3Incomplete.detailedSourceLine)
        assertFalse(mp3Incomplete.isLossless)
        assertFalse(mp3Incomplete.isHiRes)

        val outputInfo = OutputAudioInfo()
        assertEquals("Bypassed (Off)", outputInfo.processingStatus)
        assertFalse(outputInfo.routeNote.contains("bit-perfect", ignoreCase = true))

        val pipeline = AudioProcessingPipeline()
        assertFalse(pipeline.isAnyStageActive)
        assertEquals(0, pipeline.activeProcessors().size)
        assertEquals("Bypassed (Off)", pipeline.statusLabel)
    }

    @Test
    fun `playback error mapper produces clear messages for missing, unsupported, corrupted, and output errors`() {
        val missing = PlaybackErrorMapper.map(
            PlaybackException(
                "missing",
                FileNotFoundException("gone.flac"),
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            ),
            trackTitle = "Nocturne",
        )
        assertTrue(missing is PlaybackError.MissingOrDenied)
        assertTrue(missing.message.contains("Nocturne"))

        val unsupported = PlaybackErrorMapper.map(
            PlaybackException(
                "no decoder",
                null,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            ),
            trackTitle = "Track.alac",
        )
        assertTrue(unsupported is PlaybackError.UnsupportedCodec)

        val corrupted = PlaybackErrorMapper.map(
            PlaybackException(
                "bad frame",
                null,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            ),
            trackTitle = "Broken.flac",
        )
        assertTrue(corrupted is PlaybackError.CorruptedOrUnreadable)

        val outputErr = PlaybackErrorMapper.map(
            PlaybackException(
                "sink fail",
                null,
                PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            ),
            trackTitle = "Drift",
        )
        assertTrue(outputErr is PlaybackError.AudioOutputError)
    }

    @Test
    fun `playback preferences persist track, position, queue, shuffle, and repeat mode`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PlaybackPreferences(context)

        val expected = PersistedPlaybackState(
            lastTrackId = "trk_2",
            lastPositionMs = 42_500L,
            queueTrackIds = listOf("trk_1", "trk_2", "trk_3"),
            sourceLabel = "Midnight FLAC",
            shuffleEnabled = true,
            repeatMode = RepeatMode.ALL,
        )
        prefs.save(expected)

        val restored = prefs.readSnapshot()
        assertEquals(expected.lastTrackId, restored.lastTrackId)
        assertEquals(expected.lastPositionMs, restored.lastPositionMs)
        assertEquals(expected.queueTrackIds, restored.queueTrackIds)
        assertEquals(expected.sourceLabel, restored.sourceLabel)
        assertEquals(expected.shuffleEnabled, restored.shuffleEnabled)
        assertEquals(expected.repeatMode, restored.repeatMode)
    }

    @Test
    fun `room v2 persists channelCount accurately`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AzureusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val entity = TrackEntity(
                id = "trk_ch",
                contentUri = "content://media/ch",
                fingerprint = AudioMetadataExtractor.stableHash("content://media/ch"),
                sourceType = "MEDIASTORE",
                title = "Stereo Master",
                artistId = "art_1",
                artist = "Artist",
                albumId = "alb_1",
                album = "Album",
                albumArtist = null,
                genre = "Jazz",
                durationMs = 210_000L,
                trackNumber = 1,
                year = 2025,
                folderPath = "/Music",
                folderDisplayName = "Music",
                displayName = "stereo.flac",
                mimeType = "audio/flac",
                fileSizeBytes = 32_000_000L,
                dateAddedSeconds = 1_700_000_000L,
                dateModifiedSeconds = 1_700_000_000L,
                codec = "FLAC",
                bitDepth = 24,
                sampleRateHz = 96_000,
                bitrateKbps = 2_800,
                channelCount = 2,
                containerLabel = "FLAC",
                artworkUri = null,
            )
            db.trackDao().upsertTracks(listOf(entity))
            val saved = db.trackDao().observeAllTracks().first().single()
            assertEquals(2, saved.channelCount)
        } finally {
            db.close()
        }
    }

    private fun sampleTrack(id: String, title: String) = Track(
        id = id,
        contentUri = "content://media/$id",
        title = title,
        artistId = "art_1",
        artistName = "Azureus Artist",
        albumId = "alb_1",
        albumTitle = "Test Album",
        durationMs = 180_000L,
        audioFormat = AudioFormatSpec(
            codec = AudioCodec.FLAC,
            bitDepth = 24,
            sampleRateHz = 96_000,
            channelCount = 2,
        ),
        sourceFolder = "/Music",
        folderDisplayName = "Music",
    )
}
