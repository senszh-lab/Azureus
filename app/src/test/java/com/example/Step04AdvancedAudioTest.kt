package com.example

import android.content.Context
import android.media.AudioDeviceInfo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AzureusDatabase
import com.example.data.local.TrackEntity
import com.example.data.scanner.ReplayGainParser
import com.example.domain.model.AdvancedAudioSettings
import com.example.domain.model.AudioCodec
import com.example.domain.model.AudioFormatSpec
import com.example.domain.model.AudioRouteType
import com.example.domain.model.OutputAudioInfo
import com.example.domain.model.ReplayGainInfo
import com.example.domain.model.ReplayGainMode
import com.example.domain.model.SleepTimerMode
import com.example.domain.model.Track
import com.example.domain.playback.PreviewPlaybackController
import com.example.playback.AudioOutputMonitor
import com.example.playback.AudioProcessingPipeline
import com.example.playback.AudioStageSlot
import com.example.playback.CrossfadeController
import com.example.playback.PlaybackPreferences
import com.example.playback.SleepTimerManager
import com.example.ui.screens.settings.formatSleepTimerRemaining
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step04AdvancedAudioTest {

    @Test
    fun `replay gain parser extracts FLAC vorbis comments accurately`() {
        val comments = listOf(
            "TITLE=Azureus Test",
            "REPLAYGAIN_TRACK_GAIN=-6.42 dB",
            "REPLAYGAIN_TRACK_PEAK=0.9125",
            "REPLAYGAIN_ALBUM_GAIN=-4.10 dB",
            "REPLAYGAIN_ALBUM_PEAK=0.9850",
        )
        val vorbisBlock = buildVorbisCommentBytes(comments)
        val flac = ByteArrayOutputStream().apply {
            write("fLaC".toByteArray(Charsets.US_ASCII))
            // Block header: isLast=true (0x80) | blockType=4 (Vorbis Comment) = 0x84
            write(0x84)
            write((vorbisBlock.size shr 16) and 0xFF)
            write((vorbisBlock.size shr 8) and 0xFF)
            write(vorbisBlock.size and 0xFF)
            write(vorbisBlock)
        }.toByteArray()

        val parsed = ReplayGainParser.parseStream(flac.inputStream(), "flac")
        assertTrue(parsed.hasAnyTag)
        assertEquals(-6.42f, parsed.trackGainDb!!, 0.001f)
        assertEquals(0.9125f, parsed.trackPeak!!, 0.001f)
        assertEquals(-4.10f, parsed.albumGainDb!!, 0.001f)
        assertEquals(0.9850f, parsed.albumPeak!!, 0.001f)
    }

    @Test
    fun `replay gain parser extracts ID3v2 TXXX frames and ignores malformed tags`() {
        val frames = ByteArrayOutputStream().apply {
            write(buildId3TxxxFrame("REPLAYGAIN_TRACK_GAIN", "-3.25 dB"))
            write(buildId3TxxxFrame("REPLAYGAIN_ALBUM_GAIN", "+1.5 dB"))
            write(buildId3TxxxFrame("REPLAYGAIN_TRACK_PEAK", "not_a_number"))
        }.toByteArray()
        val id3 = ByteArrayOutputStream().apply {
            write("ID3".toByteArray(Charsets.US_ASCII))
            write(3) // ID3v2.3
            write(0)
            write(0)
            write(encodeSyncSafe(frames.size))
            write(frames)
        }.toByteArray()

        val parsed = ReplayGainParser.parseStream(id3.inputStream(), "mp3")
        assertEquals(-3.25f, parsed.trackGainDb!!, 0.001f)
        assertEquals(1.5f, parsed.albumGainDb!!, 0.001f)
        assertNull(parsed.trackPeak)
    }

    @Test
    fun `replay gain parser extracts MP4 freeform tags`() {
        val freeform1 = buildMp4FreeformAtom("REPLAYGAIN_TRACK_GAIN", "-5.00 dB")
        val freeform2 = buildMp4FreeformAtom("REPLAYGAIN_TRACK_PEAK", "0.87")
        val mp4 = ByteArrayOutputStream().apply {
            // Minimal ftyp header
            write(ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putInt(16).array())
            write("ftypM4A ".toByteArray(Charsets.US_ASCII))
            write(freeform1)
            write(freeform2)
        }.toByteArray()

        val parsed = ReplayGainParser.parseStream(mp4.inputStream(), "m4a")
        assertEquals(-5.0f, parsed.trackGainDb!!, 0.001f)
        assertEquals(0.87f, parsed.trackPeak!!, 0.001f)
    }

    @Test
    fun `replay gain linear gain math prevents clipping and honors modes`() {
        val info = ReplayGainInfo(
            trackGainDb = -6.02f, // ~0.5x linear
            albumGainDb = +6.0f,  // ~1.995x linear -> must be peak limited!
            trackPeak = 0.90f,
            albumPeak = 0.95f,    // max safe linear = 1 / 0.95 = ~1.0526x
        )

        assertEquals(1.0f, info.safeLinearGainFor(ReplayGainMode.OFF), 0.0001f)
        assertEquals(0.5f, info.safeLinearGainFor(ReplayGainMode.TRACK), 0.01f)
        val albumGain = info.safeLinearGainFor(ReplayGainMode.ALBUM)
        assertTrue("Album gain must be peak-limited to prevent clipping", albumGain <= (1.0f / 0.95f) + 0.001f)

        // Pipeline output gain clamps safely inside 0..1 for Android AudioTrack volume
        val combined = AudioProcessingPipeline.computeOutputGain(info, ReplayGainMode.ALBUM, fadeMultiplier = 0.8f)
        assertTrue(combined in 0f..1f)

        // Missing tags fall back to unity (1.0f)
        assertEquals(1.0f, ReplayGainInfo().safeLinearGainFor(ReplayGainMode.TRACK), 0.0001f)
    }

    @Test
    fun `crossfade equal power curve is smooth and respects disabled and repeat-one guards`() {
        val start = CrossfadeController.computeEqualPowerGains(0f)
        val mid = CrossfadeController.computeEqualPowerGains(0.5f)
        val end = CrossfadeController.computeEqualPowerGains(1f)

        assertEquals(1f, start.outgoing, 0.001f)
        assertEquals(0f, start.incoming, 0.001f)
        assertEquals(0.707f, mid.outgoing, 0.01f)
        assertEquals(0.707f, mid.incoming, 0.01f)
        assertEquals(0f, end.outgoing, 0.001f)
        assertEquals(1f, end.incoming, 0.001f)
        // Constant power invariant: out^2 + in^2 ≈ 1.0
        val powerMid = mid.outgoing * mid.outgoing + mid.incoming * mid.incoming
        assertEquals(1f, powerMid, 0.001f)

        // Disabled crossfade must never trigger
        assertFalse(
            CrossfadeController.shouldTriggerCrossfade(
                crossfadeEnabled = false,
                crossfadeDurationSec = 4,
                remainingMs = 2_000L,
                totalDurationMs = 180_000L,
                hasNextItem = true,
                isRepeatOne = false,
            )
        )
        // Repeat one must never crossfade
        assertFalse(
            CrossfadeController.shouldTriggerCrossfade(
                crossfadeEnabled = true,
                crossfadeDurationSec = 4,
                remainingMs = 2_000L,
                totalDurationMs = 180_000L,
                hasNextItem = true,
                isRepeatOne = true,
            )
        )
        // Track too short must not crossfade
        assertFalse(
            CrossfadeController.shouldTriggerCrossfade(
                crossfadeEnabled = true,
                crossfadeDurationSec = 10,
                remainingMs = 5_000L,
                totalDurationMs = 12_000L,
                hasNextItem = true,
                isRepeatOne = false,
            )
        )
        // Valid trigger inside window
        assertTrue(
            CrossfadeController.shouldTriggerCrossfade(
                crossfadeEnabled = true,
                crossfadeDurationSec = 5,
                remainingMs = 3_500L,
                totalDurationMs = 180_000L,
                hasNextItem = true,
                isRepeatOne = false,
            )
        )
    }

    @Test
    fun `modular audio processing pipeline reserves future EQ slots bypassed by default`() {
        val pipeline = AudioProcessingPipeline.defaultModular()
        assertFalse(pipeline.isAnyStageActive)
        assertEquals("Bypassed (Off)", pipeline.statusLabel)
        assertTrue(pipeline.activeProcessors().isEmpty())
        assertEquals(
            setOf(
                AudioStageSlot.PREAMP,
                AudioStageSlot.GRAPHIC_EQ,
                AudioStageSlot.PARAMETRIC_EQ,
                AudioStageSlot.AUDIO_EFFECTS,
            ),
            pipeline.registeredSlots.toSet(),
        )
    }

    @Test
    fun `audio route classification distinguishes headphones, USB DAC, and Bluetooth speakers`() {
        assertEquals(AudioRouteType.USB_DAC, AudioOutputMonitor.classifyRouteType(AudioDeviceInfo.TYPE_USB_DEVICE, "FiiO KA13"))
        assertEquals(AudioRouteType.WIRED_HEADPHONES, AudioOutputMonitor.classifyRouteType(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, "Wired"))
        assertEquals(AudioRouteType.BLUETOOTH_HEADPHONES, AudioOutputMonitor.classifyRouteType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Sony WH-1000XM5"))
        assertEquals(AudioRouteType.BLUETOOTH_SPEAKER, AudioOutputMonitor.classifyRouteType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "JBL Charge 5 Speaker"))
        assertEquals(AudioRouteType.BUILTIN_SPEAKER, AudioOutputMonitor.classifyRouteType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, "Speaker"))

        // Source 96 kHz must stay distinct from mixer output 48 kHz
        val source = AudioFormatSpec(AudioCodec.FLAC, bitDepth = 24, sampleRateHz = 96_000, channelCount = 2)
        val output = OutputAudioInfo(
            deviceName = "Pixel Speaker",
            deviceTypeLabel = "Built-in Speaker",
            routeType = AudioRouteType.BUILTIN_SPEAKER,
            verifiedOutputSampleRateHz = 48_000,
        )
        assertEquals("96 kHz", source.formattedSampleRate)
        assertEquals("48 kHz", output.formattedVerifiedOutputRate)
    }

    @Test
    fun `sleep timer supports duration countdown, cancel, and end of track trigger`() = runTest {
        var fakeClock = 0L
        var expiredCount = 0
        val manager = SleepTimerManager(
            scope = this,
            onTimerExpired = { expiredCount++ },
            clockMs = { fakeClock },
            tickIntervalMs = 1_000L,
        )

        // Start 5s duration timer
        manager.startDuration(5_000L)
        runCurrent()
        assertEquals(SleepTimerMode.DURATION, manager.state.value.mode)
        assertEquals(5_000L, manager.state.value.remainingMs)

        // Advance 2s
        fakeClock = 2_000L
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(3_000L, manager.state.value.remainingMs)
        assertEquals(0, expiredCount)

        // Advance to expiration
        fakeClock = 5_000L
        advanceTimeBy(3_000L)
        runCurrent()
        assertEquals(SleepTimerMode.OFF, manager.state.value.mode)
        assertEquals(1, expiredCount)

        // Cancel stops countdown before expiry
        manager.startDuration(10_000L)
        runCurrent()
        manager.cancel()
        fakeClock = 15_000L
        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(1, expiredCount)
        assertFalse(manager.state.value.isActive)

        // Stop after current track
        manager.startEndOfTrack()
        assertEquals(SleepTimerMode.END_OF_TRACK, manager.state.value.mode)
        assertTrue(manager.onTrackTransitionedOrEnded())
        assertEquals(2, expiredCount)
        assertEquals(SleepTimerMode.OFF, manager.state.value.mode)

        // Formatting helper
        assertEquals("15:00", formatSleepTimerRemaining(15 * 60_000L))
        assertEquals("1:05:00", formatSleepTimerRemaining(65 * 60_000L))
    }

    @Test
    fun `advanced audio settings persist via DataStore and validate bounds`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PlaybackPreferences(context)
        val settings = AdvancedAudioSettings(
            gaplessEnabled = false,
            crossfadeEnabled = true,
            crossfadeDurationSec = 99, // Should clamp to 12
            replayGainMode = ReplayGainMode.ALBUM,
            playbackSpeed = 1.5f,
        )
        prefs.saveAudioSettings(settings)
        val restored = prefs.readAudioSettings()
        assertFalse(restored.gaplessEnabled)
        assertTrue(restored.crossfadeEnabled)
        assertEquals(AdvancedAudioSettings.MAX_CROSSFADE_SEC, restored.crossfadeDurationSec)
        assertEquals(ReplayGainMode.ALBUM, restored.replayGainMode)
        assertEquals(1.5f, restored.playbackSpeed, 0.001f)

        // Verify controller API bounds
        val controller = PreviewPlaybackController()
        controller.setCrossfadeDurationSec(0)
        assertEquals(AdvancedAudioSettings.MIN_CROSSFADE_SEC, controller.state.value.advancedAudioSettings.crossfadeDurationSec)
        controller.setPlaybackSpeed(1.26f)
        assertEquals(1.25f, controller.state.value.advancedAudioSettings.playbackSpeed, 0.001f)
        assertEquals("1.0x", AdvancedAudioSettings.formatSpeed(1.0f))
        assertEquals("1.5x", AdvancedAudioSettings.formatSpeed(1.5f))
        assertEquals("0.75x", AdvancedAudioSettings.formatSpeed(0.75f))
    }

    @Test
    fun `room v3 schema stores and retrieves ReplayGain metadata columns`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AzureusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val entity = TrackEntity(
                id = "rg_track_1",
                contentUri = "content://media/external/audio/media/999",
                fingerprint = "fp_999",
                sourceType = "MEDIASTORE",
                title = "RG Track",
                artistId = "art_1",
                artist = "Artist",
                albumId = "alb_1",
                album = "Album",
                albumArtist = "Artist",
                genre = "Electronic",
                durationMs = 210_000L,
                trackNumber = 1,
                year = 2025,
                folderPath = "/Music",
                folderDisplayName = "Music",
                displayName = "rg.flac",
                mimeType = "audio/flac",
                fileSizeBytes = 30_000_000L,
                dateAddedSeconds = 1_700_000_000L,
                dateModifiedSeconds = 1_700_000_000L,
                codec = "FLAC",
                bitDepth = 24,
                sampleRateHz = 96_000,
                bitrateKbps = 2_800,
                channelCount = 2,
                containerLabel = "FLAC",
                replayGainTrackDb = -7.25f,
                replayGainAlbumDb = -5.50f,
                replayGainTrackPeak = 0.94f,
                replayGainAlbumPeak = 0.98f,
                artworkUri = null,
            )
            db.trackDao().upsertTracks(listOf(entity))
            val loaded = db.trackDao().getAllTracksSnapshot().first()
            assertEquals(-7.25f, loaded.replayGainTrackDb!!, 0.001f)
            assertEquals(-5.50f, loaded.replayGainAlbumDb!!, 0.001f)
            assertEquals(0.94f, loaded.replayGainTrackPeak!!, 0.001f)
            assertEquals(0.98f, loaded.replayGainAlbumPeak!!, 0.001f)
        } finally {
            db.close()
        }
    }

    // --- Binary Tag Builders for Parser Unit Tests ---

    private fun buildVorbisCommentBytes(comments: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        val vendor = "AzureusTest".toByteArray(Charsets.UTF_8)
        out.writeIntLE(vendor.size)
        out.write(vendor)
        out.writeIntLE(comments.size)
        comments.forEach { c ->
            val bytes = c.toByteArray(Charsets.UTF_8)
            out.writeIntLE(bytes.size)
            out.write(bytes)
        }
        return out.toByteArray()
    }

    private fun buildId3TxxxFrame(description: String, value: String): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            write(3) // UTF-8 encoding
            write(description.toByteArray(Charsets.UTF_8))
            write(0) // null terminator
            write(value.toByteArray(Charsets.UTF_8))
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write("TXXX".toByteArray(Charsets.ISO_8859_1))
            write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(payload.size).array())
            write(0)
            write(0)
            write(payload)
        }.toByteArray()
    }

    private fun buildMp4FreeformAtom(name: String, value: String): ByteArray {
        val meanBox = ByteArrayOutputStream().apply {
            val meanBytes = "com.apple.iTunes".toByteArray(Charsets.UTF_8)
            write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(12 + meanBytes.size).array())
            write("mean".toByteArray(Charsets.US_ASCII))
            write(ByteArray(4))
            write(meanBytes)
        }.toByteArray()
        val nameBox = ByteArrayOutputStream().apply {
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(12 + nameBytes.size).array())
            write("name".toByteArray(Charsets.US_ASCII))
            write(ByteArray(4))
            write(nameBytes)
        }.toByteArray()
        val dataBox = ByteArrayOutputStream().apply {
            val valBytes = value.toByteArray(Charsets.UTF_8)
            write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(16 + valBytes.size).array())
            write("data".toByteArray(Charsets.US_ASCII))
            write(ByteArray(8))
            write(valBytes)
        }.toByteArray()
        val total = 8 + meanBox.size + nameBox.size + dataBox.size
        return ByteArrayOutputStream().apply {
            write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(total).array())
            write("----".toByteArray(Charsets.US_ASCII))
            write(meanBox)
            write(nameBox)
            write(dataBox)
        }.toByteArray()
    }

    private fun encodeSyncSafe(value: Int): ByteArray = byteArrayOf(
        ((value shr 21) and 0x7F).toByte(),
        ((value shr 14) and 0x7F).toByte(),
        ((value shr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte(),
    )

    private fun ByteArrayOutputStream.writeIntLE(value: Int) {
        write(value and 0xFF)
        write((value shr 8) and 0xFF)
        write((value shr 16) and 0xFF)
        write((value shr 24) and 0xFF)
    }

    @Suppress("unused")
    private fun dummyTrack(id: String) = Track(
        id = id,
        contentUri = "content://test/$id",
        title = "Track $id",
        artistId = "a1",
        artistName = "Artist",
        albumId = "alb1",
        albumTitle = "Album",
        durationMs = 180_000L,
        audioFormat = AudioFormatSpec(AudioCodec.FLAC, 24, 96_000),
        sourceFolder = "/Music",
        folderDisplayName = "Music",
    )
}
