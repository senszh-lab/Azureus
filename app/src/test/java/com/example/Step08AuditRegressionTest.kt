package com.example

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.discord.DiscordEnvironmentCheck
import com.example.discord.DiscordPresenceManager
import com.example.discord.DiscordRpcTransport
import com.example.domain.model.AudioCodec
import com.example.domain.model.AudioFormatSpec
import com.example.domain.model.DiscordActivityPayload
import com.example.domain.model.DiscordConfig
import com.example.domain.model.DiscordConnectionStatus
import com.example.domain.model.DiscordErrorCode
import com.example.domain.model.EqMode
import com.example.domain.model.EqualizerState
import com.example.domain.model.Track
import com.example.playback.AzureusEqualizerProcessor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class, UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step08AuditRegressionTest {

    private fun pcmBuffer(samples: ShortArray): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
        samples.forEach { buf.putShort(it) }
        buf.flip()
        return buf
    }

    private fun readSamples(buf: ByteBuffer): ShortArray {
        buf.order(ByteOrder.nativeOrder())
        val out = ShortArray(buf.remaining() / 2)
        for (i in out.indices) {
            out[i] = buf.short
        }
        return out
    }

    @Test
    fun equalizerProcessorAppliesMidStreamStateUpdatesWithoutLostUpdates() {
        val processor = AzureusEqualizerProcessor()
        val format = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)
        processor.configure(format)
        processor.flush()

        val unityState = EqualizerState(
            isEnabled = true,
            mode = EqMode.GRAPHIC,
            preampDb = 0f,
            graphicBands10 = List(10) { 0f },
        )
        processor.updateState(unityState)

        val input = ShortArray(8) { 10_000 }
        processor.queueInput(pcmBuffer(input))
        val unityOut = readSamples(processor.output)
        assertEquals(8, unityOut.size)
        assertEquals(10_000, unityOut[0].toInt())

        // Mid-stream update to -6 dB preamp must take effect on the very next queueInput call.
        val attenuatedState = unityState.copy(preampDb = -6f)
        processor.updateState(attenuatedState)
        processor.queueInput(pcmBuffer(input))
        val attenuatedOut = readSamples(processor.output)
        assertEquals(8, attenuatedOut.size)
        assertTrue(
            "Expected ~5012 amplitude after -6 dB preamp, got ${attenuatedOut[0]}",
            abs(attenuatedOut[0] - 5_012) < 50,
        )
    }

    @Test
    fun twoEqualizerProcessorsMaintainIsolatedBuffersAndState() {
        val primary = AzureusEqualizerProcessor()
        val fade = AzureusEqualizerProcessor()
        val format = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)
        primary.configure(format)
        primary.flush()
        fade.configure(format)
        fade.flush()

        primary.updateState(
            EqualizerState(
                isEnabled = true,
                mode = EqMode.GRAPHIC,
                preampDb = -12f,
                graphicBands10 = List(10) { 0f },
            )
        )
        fade.updateState(
            EqualizerState(
                isEnabled = false,
                mode = EqMode.GRAPHIC,
                preampDb = 0f,
                graphicBands10 = List(10) { 0f },
            )
        )

        val input = ShortArray(8) { 12_000 }
        primary.queueInput(pcmBuffer(input))
        val primaryOut = readSamples(primary.output)

        fade.queueInput(pcmBuffer(input))
        val fadeOut = readSamples(fade.output)

        assertTrue("Primary EQ should attenuate to ~3014, got ${primaryOut[0]}", abs(primaryOut[0] - 3_014) < 50)
        assertEquals("Secondary bypass EQ must pass samples untouched", 12_000, fadeOut[0].toInt())
    }

    @Test
    fun discordPresenceManagerResendsActivityAfterConnectionLostRecovery() {
        val dispatcher = StandardTestDispatcher()
        val scope = TestScope(dispatcher)

        val transport = object : DiscordRpcTransport {
            var nextCallbackCode: DiscordErrorCode = DiscordErrorCode.OK
            var updateCalls = 0
            override fun inspectEnvironment(): DiscordEnvironmentCheck = DiscordEnvironmentCheck(
                discordInstalled = true,
                discordVersionName = "250.0",
                nativeSdkLoaded = true,
            )
            override fun initialize(applicationId: Long): DiscordErrorCode = DiscordErrorCode.OK
            override fun updateRichPresence(activity: DiscordActivityPayload): DiscordErrorCode {
                updateCalls += 1
                return DiscordErrorCode.OK
            }
            override fun clearRichPresence(): DiscordErrorCode = DiscordErrorCode.OK
            override fun runCallbacks(): DiscordErrorCode = nextCallbackCode
            override fun shutdown() {}
        }

        val manager = DiscordPresenceManager(
            transport = transport,
            scope = scope,
            clockMs = { 1_700_000_000_000L },
            callbackIntervalMs = 200L,
        )
        val track = Track(
            id = "trk_audit",
            contentUri = "content://media/external/audio/99",
            title = "Sapphire Drift",
            artistId = "art_1",
            artistName = "Aurelia",
            albumId = "alb_1",
            albumTitle = "Deep Black",
            albumArtist = "Aurelia",
            durationMs = 200_000L,
            trackNumber = 1,
            genre = "Electronic",
            audioFormat = AudioFormatSpec(
                codec = AudioCodec.FLAC,
                bitDepth = 24,
                sampleRateHz = 96_000,
                bitrateKbps = 2400,
                channelCount = 2,
            ),
            sourceFolder = "/Music",
            folderDisplayName = "Music",
        )

        manager.applyConfig(DiscordConfig(enabled = true, applicationId = "1584536939158315060"))
        manager.onPlaybackChanged(
            track = track,
            isPlaying = true,
            positionMs = 10_000L,
            durationMs = 200_000L,
            queueIndex = 0,
            queueSize = 1,
        )
        assertEquals(1, transport.updateCalls)
        assertEquals(DiscordConnectionStatus.CONNECTED, manager.runtimeState.value.status)

        // Simulate transient connection drop during callback pump.
        transport.nextCallbackCode = DiscordErrorCode.CONNECTION_LOST
        scope.advanceTimeBy(200L)
        scope.runCurrent()
        assertEquals(DiscordConnectionStatus.CONNECTION_LOST, manager.runtimeState.value.status)

        // Next successful playback tick after recovery must re-send presence even for the same payload.
        transport.nextCallbackCode = DiscordErrorCode.OK
        manager.onPlaybackChanged(
            track = track,
            isPlaying = true,
            positionMs = 10_000L,
            durationMs = 200_000L,
            queueIndex = 0,
            queueSize = 1,
        )
        assertEquals("Presence should be re-sent after connection loss recovery", 2, transport.updateCalls)
        assertEquals(DiscordConnectionStatus.CONNECTED, manager.runtimeState.value.status)
        manager.release()
    }

    @Test
    fun audioFormatSpecNeverMislabelsLossyOrUnknownAsLosslessOrHiRes() {
        val nonLosslessCodecs = listOf(
            AudioCodec.MP3,
            AudioCodec.AAC,
            AudioCodec.OGG,
            AudioCodec.M4A,
            AudioCodec.UNKNOWN,
        )
        for (codec in nonLosslessCodecs) {
            val spec = AudioFormatSpec(
                codec = codec,
                bitDepth = 24,
                sampleRateHz = 96_000,
                bitrateKbps = 320,
                channelCount = 2,
            )
            assertFalse("${codec.name} must never be labeled lossless", spec.isLossless)
            assertFalse("${codec.name} must never be labeled Hi-Res", spec.isHiRes)
        }

        val cdFlac = AudioFormatSpec(codec = AudioCodec.FLAC, bitDepth = 16, sampleRateHz = 44_100)
        assertTrue(cdFlac.isLossless)
        assertFalse(cdFlac.isHiRes)

        val hiResFlac = AudioFormatSpec(codec = AudioCodec.FLAC, bitDepth = 24, sampleRateHz = 96_000)
        assertTrue(hiResFlac.isLossless)
        assertTrue(hiResFlac.isHiRes)
    }
}
