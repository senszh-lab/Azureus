package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.discord.DiscordConfiguration
import com.example.discord.DiscordEnvironmentCheck
import com.example.discord.DiscordPresenceManager
import com.example.discord.DiscordRpcTransport
import com.example.domain.model.AudioCodec
import com.example.domain.model.AudioFormatSpec
import com.example.domain.model.DiscordActivityPayload
import com.example.domain.model.DiscordConfig
import com.example.domain.model.DiscordConnectionStatus
import com.example.domain.model.DiscordErrorCode
import com.example.domain.model.DiscordPresenceMapper
import com.example.domain.model.Track
import com.example.playback.PlaybackPreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step07DiscordRichPresenceTest {

    private val validAppId = "123456789012345678"

    private val trackOne = Track(
        id = "trk_1",
        contentUri = "content://media/external/audio/1",
        title = "Midnight Sapphire",
        artistId = "art_1",
        artistName = "Kora Vale",
        albumId = "alb_1",
        albumTitle = "Blue Horizon",
        albumArtist = "Kora Vale",
        durationMs = 240_000L,
        trackNumber = 1,
        genre = "Ambient",
        audioFormat = AudioFormatSpec(
            codec = AudioCodec.FLAC,
            bitDepth = 24,
            sampleRateHz = 48_000,
            bitrateKbps = 960,
            channelCount = 2,
        ),
        sourceFolder = "/Music/Blue Horizon",
        folderDisplayName = "Blue Horizon",
    )

    private val trackTwo = trackOne.copy(
        id = "trk_2",
        title = "Glass Echoes",
        artistName = "Kora Vale",
        albumTitle = "Blue Horizon",
        durationMs = 195_000L,
        trackNumber = 2,
    )

    // --- 1. Application ID Validation ---

    @Test
    fun applicationIdValidationRejectsPlaceholdersAndMalformedIds() {
        assertFalse(DiscordConfig.isValidApplicationId(""))
        assertFalse(DiscordConfig.isValidApplicationId(DiscordConfig.DEFAULT_APPLICATION_ID_PLACEHOLDER))
        assertFalse(DiscordConfig.isValidApplicationId("12345"))
        assertFalse(DiscordConfig.isValidApplicationId("12345678901234567a"))
        assertFalse(DiscordConfig.isValidApplicationId("123456789012345678901"))
        assertTrue(DiscordConfig.isValidApplicationId(validAppId))
        assertEquals("1584536939158315060", DiscordConfiguration.DISCORD_APPLICATION_ID)
        assertEquals(1584536939158315060L, DiscordConfiguration.DISCORD_APPLICATION_ID_LONG)
        assertEquals(DiscordConfiguration.DISCORD_APPLICATION_ID, DiscordConfig().applicationId)
        assertEquals(DiscordConfiguration.DISCORD_APPLICATION_ID_LONG, DiscordConfig().parsedApplicationIdLong)
        assertFalse(DiscordConfig().isPlaceholderAppId)
        assertTrue(DiscordConfig.isValidApplicationId(DiscordConfiguration.DISCORD_APPLICATION_ID))
    }

    // --- 2. Presence Mapping, Timestamps & Deduplication ---

    @Test
    fun presenceMapperPopulatesMetadataAndTimestampsCorrectly() {
        val nowMs = 1_700_000_000_000L
        val config = DiscordConfig(
            enabled = true,
            applicationId = validAppId,
            includeAlbumName = true,
            showElapsedTime = true,
        )

        val playing = DiscordPresenceMapper.buildActivity(
            track = trackOne,
            isPlaying = true,
            positionMs = 30_000L,
            durationMs = 240_000L,
            queueIndex = 0,
            queueSize = 3,
            config = config,
            nowEpochMs = nowMs,
        )
        assertNotNull(playing)
        assertEquals("Azureus", playing!!.applicationName)
        assertEquals("Midnight Sapphire", playing.details)
        assertEquals("Kora Vale — Blue Horizon", playing.state)
        assertEquals(DiscordConfig.DEFAULT_LARGE_IMAGE_KEY, playing.largeImageKey)
        assertEquals("Blue Horizon", playing.largeImageText)
        assertEquals((nowMs - 30_000L) / 1000L, playing.startTimestampEpochSec)
        assertEquals((nowMs - 30_000L) / 1000L + 240L, playing.endTimestampEpochSec)
        assertTrue(playing.isPlaying)

        // Paused clears timestamps so Discord stops advancing elapsed time
        val paused = DiscordPresenceMapper.buildActivity(
            track = trackOne,
            isPlaying = false,
            positionMs = 30_000L,
            durationMs = 240_000L,
            queueIndex = 0,
            queueSize = 3,
            config = config,
            nowEpochMs = nowMs + 5_000L,
        )!!
        assertNull(paused.startTimestampEpochSec)
        assertNull(paused.endTimestampEpochSec)
        assertFalse(paused.isPlaying)
        assertTrue(DiscordPresenceMapper.shouldSendUpdate(playing, paused))

        // Tiny sub-3s clock jitter does not trigger redundant updates
        val startSec = requireNotNull(playing.startTimestampEpochSec)
        val minorDrift = playing.copy(startTimestampEpochSec = startSec + 1L)
        assertFalse(DiscordPresenceMapper.shouldSendUpdate(playing, minorDrift))

        // Seeking beyond threshold triggers update
        val seeked = playing.copy(startTimestampEpochSec = startSec - 15L)
        assertTrue(DiscordPresenceMapper.shouldSendUpdate(playing, seeked))
    }

    @Test
    fun presenceMapperOmitsAlbumWhenDisabled() {
        val config = DiscordConfig(
            enabled = true,
            applicationId = validAppId,
            includeAlbumName = false,
            showElapsedTime = false,
        )
        val payload = DiscordPresenceMapper.buildActivity(
            track = trackOne,
            isPlaying = true,
            positionMs = 0L,
            durationMs = 240_000L,
            queueIndex = 0,
            queueSize = 1,
            config = config,
        )!!
        assertEquals("Kora Vale", payload.state)
        assertEquals(DiscordConfig.DEFAULT_LARGE_IMAGE_TEXT, payload.largeImageText)
        assertNull(payload.startTimestampEpochSec)
        assertNull(payload.endTimestampEpochSec)
    }

    // --- 3. Lifecycle Manager Error States & Sync ---

    @Test
    fun managerHandlesMissingDiscordAndMissingNativeBinariesHonest() {
        val scope = TestScope(StandardTestDispatcher())

        val noDiscordTransport = FakeDiscordTransport(
            env = DiscordEnvironmentCheck(discordInstalled = false, nativeSdkLoaded = true)
        )
        val m1 = DiscordPresenceManager(noDiscordTransport, scope)
        m1.applyConfig(DiscordConfig(enabled = true, applicationId = validAppId))
        assertEquals(DiscordConnectionStatus.DISCORD_NOT_INSTALLED, m1.runtimeState.value.status)

        val noNativeTransport = FakeDiscordTransport(
            env = DiscordEnvironmentCheck(
                discordInstalled = true,
                discordVersionName = "250.0",
                nativeSdkLoaded = false,
            )
        )
        val m2 = DiscordPresenceManager(noNativeTransport, scope)
        m2.applyConfig(DiscordConfig(enabled = true, applicationId = validAppId))
        assertEquals(DiscordConnectionStatus.NATIVE_SDK_MISSING, m2.runtimeState.value.status)
        assertTrue(m2.runtimeState.value.discordInstalled)
        assertFalse(m2.runtimeState.value.nativeSdkLoaded)
        assertEquals(0, noNativeTransport.updateCalls.size)
    }

    @Test
    fun managerSyncsPlayPauseResumeSeekTrackSwitchQueueAndStop() {
        var nowMs = 1_700_000_000_000L
        val scope = TestScope(StandardTestDispatcher())
        val transport = FakeDiscordTransport(
            env = DiscordEnvironmentCheck(
                discordInstalled = true,
                discordVersionName = "250.0",
                nativeSdkLoaded = true,
            )
        )
        val manager = DiscordPresenceManager(transport, scope, clockMs = { nowMs })

        // Explicit placeholder app ID blocks connection cleanly
        manager.applyConfig(
            DiscordConfig(
                enabled = true,
                applicationId = DiscordConfig.DEFAULT_APPLICATION_ID_PLACEHOLDER,
            )
        )
        assertEquals(DiscordConnectionStatus.UNCONFIGURED_APP_ID, manager.runtimeState.value.status)

        // Default config passes configured Azureus Application ID to SDK initialize()
        manager.applyConfig(DiscordConfig(enabled = true))
        assertEquals(DiscordConnectionStatus.CONNECTED, manager.runtimeState.value.status)
        assertEquals(DiscordConfiguration.DISCORD_APPLICATION_ID_LONG, transport.lastInitializedAppId)

        // Custom valid app ID enables and initializes
        manager.applyConfig(DiscordConfig(enabled = true, applicationId = validAppId))
        assertEquals(DiscordConnectionStatus.CONNECTED, manager.runtimeState.value.status)
        assertEquals(validAppId.toLong(), transport.lastInitializedAppId)

        // Start playing track 1
        manager.onPlaybackChanged(trackOne, true, 0L, 240_000L, 0, 2)
        assertEquals(1, transport.updateCalls.size)
        assertEquals("Midnight Sapphire", transport.updateCalls.last().details)

        // Identical update is deduplicated
        manager.onPlaybackChanged(trackOne, true, 1_000L, 240_000L, 0, 2)
        assertEquals(1, transport.updateCalls.size)

        // Pause clears timestamp
        nowMs += 10_000L
        manager.onPlaybackChanged(trackOne, false, 10_000L, 240_000L, 0, 2)
        assertEquals(2, transport.updateCalls.size)
        assertFalse(transport.updateCalls.last().isPlaying)
        assertNull(transport.updateCalls.last().startTimestampEpochSec)

        // Resume restores elapsed timestamp
        nowMs += 5_000L
        manager.onPlaybackChanged(trackOne, true, 10_000L, 240_000L, 0, 2)
        assertEquals(3, transport.updateCalls.size)
        assertNotNull(transport.updateCalls.last().startTimestampEpochSec)

        // Seek updates timestamp immediately
        manager.onSeek(trackOne, true, 90_000L, 240_000L, 0, 2)
        assertEquals(4, transport.updateCalls.size)
        assertEquals((nowMs - 90_000L) / 1000L, transport.updateCalls.last().startTimestampEpochSec)

        // Queue change triggers update
        manager.onQueueChanged(trackOne, true, 90_000L, 240_000L, 0, 5)
        assertEquals(5, transport.updateCalls.size)

        // Switch tracks in background
        manager.onPlaybackChanged(trackTwo, true, 0L, 195_000L, 1, 5, force = true)
        assertEquals(6, transport.updateCalls.size)
        assertEquals("Glass Echoes", transport.updateCalls.last().details)

        // Stop playback clears Discord presence
        manager.onPlaybackStopped()
        assertTrue(transport.clearCalls >= 1)
        assertNull(manager.runtimeState.value.activeActivity)

        // Disable Rich Presence clears & shuts down
        manager.applyConfig(DiscordConfig(enabled = false, applicationId = validAppId))
        assertEquals(DiscordConnectionStatus.DISABLED, manager.runtimeState.value.status)
        assertTrue(transport.shutdownCalls >= 1)
    }

    @Test
    fun managerHandlesRpcErrorsGracefully() {
        val scope = TestScope(StandardTestDispatcher())
        val transport = FakeDiscordTransport(
            env = DiscordEnvironmentCheck(discordInstalled = true, nativeSdkLoaded = true),
            initResult = DiscordErrorCode.DISCORD_NOT_SIGNED_IN,
        )
        val manager = DiscordPresenceManager(transport, scope)
        manager.applyConfig(DiscordConfig(enabled = true, applicationId = validAppId))
        assertEquals(DiscordConnectionStatus.DISCORD_NOT_SIGNED_IN, manager.runtimeState.value.status)

        transport.initResult = DiscordErrorCode.RPC_UNAVAILABLE
        manager.testConnection()
        assertEquals(DiscordConnectionStatus.RPC_UNAVAILABLE, manager.runtimeState.value.status)

        transport.initResult = DiscordErrorCode.OK
        transport.updateResult = DiscordErrorCode.CONNECTION_LOST
        manager.applyConfig(DiscordConfig(enabled = true, applicationId = validAppId))
        manager.onPlaybackChanged(trackOne, true, 0L, 240_000L, 0, 1)
        assertEquals(DiscordConnectionStatus.CONNECTION_LOST, manager.runtimeState.value.status)
    }

    // --- 4. DataStore Persistence ---

    @Test
    fun playbackPreferencesPersistsDiscordConfig() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PlaybackPreferences(context)
        val cfg = DiscordConfig(
            enabled = true,
            applicationId = validAppId,
            includeAlbumName = false,
            showElapsedTime = true,
        )
        prefs.saveDiscordConfig(cfg)
        val loaded = prefs.readDiscordConfig()
        assertEquals(true, loaded.enabled)
        assertEquals(validAppId, loaded.applicationId)
        assertEquals(false, loaded.includeAlbumName)
        assertEquals(true, loaded.showElapsedTime)
    }

    @Test
    fun playbackPreferencesResolvesLegacyPlaceholderToConfiguredAppId() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PlaybackPreferences(context)
        prefs.saveDiscordConfig(
            DiscordConfig(
                enabled = true,
                applicationId = DiscordConfig.DEFAULT_APPLICATION_ID_PLACEHOLDER,
            )
        )
        val loaded = prefs.readDiscordConfig()
        assertEquals(DiscordConfiguration.DISCORD_APPLICATION_ID, loaded.applicationId)
    }

    private class FakeDiscordTransport(
        var env: DiscordEnvironmentCheck,
        var initResult: DiscordErrorCode = DiscordErrorCode.OK,
        var updateResult: DiscordErrorCode = DiscordErrorCode.OK,
    ) : DiscordRpcTransport {
        val updateCalls = mutableListOf<DiscordActivityPayload>()
        var lastInitializedAppId: Long? = null
        var clearCalls = 0
        var shutdownCalls = 0

        override fun inspectEnvironment(): DiscordEnvironmentCheck = env
        override fun initialize(applicationId: Long): DiscordErrorCode {
            lastInitializedAppId = applicationId
            return initResult
        }
        override fun updateRichPresence(activity: DiscordActivityPayload): DiscordErrorCode {
            if (updateResult == DiscordErrorCode.OK) updateCalls.add(activity)
            return updateResult
        }
        override fun clearRichPresence(): DiscordErrorCode {
            clearCalls++
            return DiscordErrorCode.OK
        }
        override fun runCallbacks(): DiscordErrorCode = DiscordErrorCode.OK
        override fun shutdown() {
            shutdownCalls++
        }
    }
}
