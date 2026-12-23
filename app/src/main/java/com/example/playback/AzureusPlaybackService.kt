package com.example.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.data.local.AzureusDatabase
import com.example.data.stats.ListeningStatsRepository
import com.example.discord.DiscordPresenceManager
import com.example.discord.DiscordSocialSdkClient
import com.example.domain.model.AdvancedAudioSettings
import com.example.domain.model.ArtworkSpec
import com.example.domain.model.AudioCodec
import com.example.domain.model.AudioFormatSpec
import com.example.domain.model.DiscordConfig
import com.example.domain.model.EqualizerState
import com.example.domain.model.ListeningSessionRecord
import com.example.domain.model.Track
import com.example.domain.model.ReplayGainInfo
import com.example.domain.model.SleepTimerMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground Media3 [MediaSessionService] hosting Azureus's ExoPlayer engine.
 * Step 04 adds:
 * - Modular [AudioProcessingPipeline] slots (EQ/Preamp/Effects remain bypassed)
 * - Background [SleepTimerManager] (duration, custom, end-of-track)
 * - Optional equal-power crossfade via a lazily allocated secondary [ExoPlayer]
 * - Non-destructive peak-limited ReplayGain volume scaling
 * - Playback speed (0.75x..2.0x)
 * - Gapless playback preservation when crossfade is disabled
 * - Live [AudioOutputMonitor] route detection
 */
@OptIn(UnstableApi::class)
class AzureusPlaybackService : MediaSessionService(), PlaybackEngineBridge.ServiceCommandHandler {

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private var fadePlayer: ExoPlayer? = null
    private lateinit var preferences: PlaybackPreferences
    private lateinit var outputMonitor: AudioOutputMonitor
    private lateinit var sleepTimerManager: SleepTimerManager
    private lateinit var crossfadeController: CrossfadeController
    private lateinit var discordPresenceManager: DiscordPresenceManager
    private lateinit var listeningStatsRepository: ListeningStatsRepository
    private lateinit var listeningSessionTracker: ListeningSessionTracker
    private var statsCheckpointJob: Job? = null

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val equalizerProcessor = AzureusEqualizerProcessor()
    private val fadeEqualizerProcessor = AzureusEqualizerProcessor()
    private val equalizerStage = EqualizerProcessingStage(equalizerProcessor)
    private val processingPipeline = AudioProcessingPipeline(
        stages = listOf(
            PlaceholderAudioStage(AudioStageSlot.PREAMP, isEnabled = false),
            equalizerStage,
            PlaceholderAudioStage(AudioStageSlot.PARAMETRIC_EQ, isEnabled = false),
            PlaceholderAudioStage(AudioStageSlot.AUDIO_EFFECTS, isEnabled = false),
        )
    )

    private var currentSettings = AdvancedAudioSettings()
    private var crossfadeMonitorJob: Job? = null
    private var gaplessBoundaryJob: Job? = null
    private var isInternalCrossfadeSwap = false

    override fun onCreate() {
        super.onCreate()
        preferences = PlaybackPreferences(applicationContext)
        outputMonitor = AudioOutputMonitor(applicationContext, processingPipeline)
        outputMonitor.start()

        crossfadeController = CrossfadeController(mainScope)
        sleepTimerManager = SleepTimerManager(
            scope = mainScope,
            onTimerExpired = {
                pauseAllPlayers()
            },
        )

        player = buildExoPlayer(handleAudioFocus = true, eqProcessor = equalizerProcessor)
        player.addListener(primaryPlayerListener)

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityIntent)
            .build()

        discordPresenceManager = DiscordPresenceManager(
            transport = DiscordSocialSdkClient(applicationContext),
            scope = ioScope,
        )

        listeningStatsRepository = ListeningStatsRepository(
            dao = AzureusDatabase.getInstance(applicationContext).listeningStatsDao(),
            preferences = preferences,
        )
        listeningSessionTracker = ListeningSessionTracker(
            persistSession = { record -> persistListeningSession(record) },
        )

        // Observe outputs, sleep timer, listening threshold config & Discord Rich Presence runtime state
        mainScope.launch {
            outputMonitor.outputInfo.collect { info ->
                PlaybackEngineBridge.publishOutputInfo(info)
            }
        }
        mainScope.launch {
            sleepTimerManager.state.collect { timerState ->
                PlaybackEngineBridge.publishSleepTimer(timerState)
            }
        }
        mainScope.launch {
            discordPresenceManager.runtimeState.collect { discordState ->
                PlaybackEngineBridge.publishDiscordRuntimeState(discordState)
            }
        }
        mainScope.launch {
            listeningStatsRepository.configFlow.collect { config ->
                listeningSessionTracker.updateConfig(config)
            }
        }

        // Load persisted Step 04 audio preferences, Step 05/06 EQ state, & Discord config cleanly
        ioScope.launch {
            val saved = try {
                preferences.readAudioSettings()
            } catch (_: Throwable) {
                AdvancedAudioSettings()
            }
            val savedEq = try {
                preferences.readEqualizerState()
            } catch (_: Throwable) {
                EqualizerState()
            }
            val savedDiscord = try {
                preferences.readDiscordConfig()
            } catch (_: Throwable) {
                DiscordConfig()
            }
            mainScope.launch {
                applySettings(saved)
                PlaybackEngineBridge.publishSettings(saved)
                applyEqualizerState(savedEq)
                PlaybackEngineBridge.publishEqualizerState(savedEq)
                PlaybackEngineBridge.publishDiscordConfig(savedDiscord)
                applyDiscordConfig(savedDiscord)
            }
        }

        // If the UI requested a sleep timer before service startup, arm it now
        val pendingTimer = PlaybackEngineBridge.sleepTimer.value
        if (pendingTimer.mode == SleepTimerMode.DURATION && pendingTimer.remainingMs > 0L) {
            sleepTimerManager.startDuration(pendingTimer.remainingMs)
        } else if (pendingTimer.mode == SleepTimerMode.END_OF_TRACK) {
            sleepTimerManager.startEndOfTrack()
        }

        PlaybackEngineBridge.registerServiceHandler(this)
    }

    private fun buildExoPlayer(
        handleAudioFocus: Boolean,
        eqProcessor: AzureusEqualizerProcessor,
    ): ExoPlayer {
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(eqProcessor))
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        return ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this, extractorsFactory))
            .setAudioAttributes(audioAttributes, handleAudioFocus)
            .setHandleAudioBecomingNoisy(handleAudioFocus)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
    }

    private val primaryPlayerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                applyReplayGainToPrimary()
                startCrossfadeMonitorIfNeeded()
                startStatsCheckpointLoop()
            } else {
                cancelActiveCrossfadeAndRestoreVolume()
                stopCrossfadeMonitor()
                stopStatsCheckpointLoop()
                persistCurrentPosition()
            }
            if (::listeningSessionTracker.isInitialized) {
                val track = resolveCurrentTrackForStats(player.currentMediaItem)
                val posMs = player.currentPosition.coerceAtLeast(0L)
                val durMs = resolveCurrentDurationMs(track)
                listeningSessionTracker.onIsPlayingChanged(isPlaying, track, posMs, durMs)
            }
            syncDiscordFromPlayer(force = false)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            gaplessBoundaryJob?.cancel()
            val nextTrack = resolveCurrentTrackForStats(mediaItem)
            val nextPosMs = player.currentPosition.coerceAtLeast(0L)
            val nextDurMs = resolveCurrentDurationMs(nextTrack)
            if (isInternalCrossfadeSwap) {
                isInternalCrossfadeSwap = false
                if (::listeningSessionTracker.isInitialized) {
                    listeningSessionTracker.onTrackTransition(
                        nextTrack = nextTrack,
                        isAutoCompleted = true,
                        nextPositionMs = nextPosMs,
                        nextDurationMs = nextDurMs,
                        isPlaying = player.isPlaying,
                    )
                }
                applyReplayGainToPrimary()
                persistCurrentPosition()
                syncDiscordFromPlayer(force = true)
                return
            }

            cancelActiveCrossfadeAndRestoreVolume()

            if (::listeningSessionTracker.isInitialized) {
                listeningSessionTracker.onTrackTransition(
                    nextTrack = nextTrack,
                    isAutoCompleted = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
                    nextPositionMs = nextPosMs,
                    nextDurationMs = nextDurMs,
                    isPlaying = player.isPlaying,
                )
            }

            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                if (sleepTimerManager.onTrackTransitionedOrEnded()) {
                    persistCurrentPosition()
                    syncDiscordFromPlayer(force = true)
                    return
                }
                // When gapless is explicitly disabled and crossfade is off, insert a subtle clean pause
                if (!currentSettings.gaplessEnabled && !currentSettings.crossfadeEnabled && player.playWhenReady) {
                    gaplessBoundaryJob?.cancel()
                    gaplessBoundaryJob = mainScope.launch {
                        player.pause()
                        delay(450L)
                        if (!player.playWhenReady &&
                            (sleepTimerManager.state.value.mode == SleepTimerMode.OFF ||
                                sleepTimerManager.state.value.remainingMs > 0L)
                        ) {
                            player.play()
                        }
                    }
                }
            }

            applyReplayGainToPrimary()
            persistCurrentPosition()
            syncDiscordFromPlayer(force = true)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                cancelActiveCrossfadeAndRestoreVolume()
                stopCrossfadeMonitor()
                stopStatsCheckpointLoop()
                if (::listeningSessionTracker.isInitialized) {
                    listeningSessionTracker.onPlaybackEnded(player.currentPosition.coerceAtLeast(0L))
                }
                sleepTimerManager.onTrackTransitionedOrEnded()
                persistCurrentPosition()
                if (::discordPresenceManager.isInitialized) {
                    ioScope.launch { discordPresenceManager.onPlaybackStopped() }
                }
            } else if (playbackState == Player.STATE_IDLE && player.mediaItemCount == 0) {
                stopStatsCheckpointLoop()
                if (::listeningSessionTracker.isInitialized) {
                    listeningSessionTracker.onPlaybackInterrupted(player.currentPosition.coerceAtLeast(0L))
                }
                if (::discordPresenceManager.isInitialized) {
                    ioScope.launch { discordPresenceManager.onPlaybackStopped() }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            stopStatsCheckpointLoop()
            if (::listeningSessionTracker.isInitialized) {
                listeningSessionTracker.onPlaybackInterrupted(player.currentPosition.coerceAtLeast(0L))
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                gaplessBoundaryJob?.cancel()
                cancelActiveCrossfadeAndRestoreVolume()
                if (::listeningSessionTracker.isInitialized) {
                    listeningSessionTracker.onSeek(newPosition.positionMs, player.isPlaying)
                }
                syncDiscordSeekFromPlayer(newPosition.positionMs)
            }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                cancelActiveCrossfadeAndRestoreVolume()
                syncDiscordQueueFromPlayer()
            }
        }
    }

    override fun applySettings(settings: AdvancedAudioSettings) {
        currentSettings = settings
        if (!::player.isInitialized) return

        val clampedSpeed = AdvancedAudioSettings.clampSpeed(settings.playbackSpeed)
        val params = PlaybackParameters(clampedSpeed, 1.0f)
        player.playbackParameters = params
        fadePlayer?.playbackParameters = params

        if (!settings.crossfadeEnabled) {
            cancelActiveCrossfadeAndRestoreVolume()
            stopCrossfadeMonitor()
        } else if (player.isPlaying) {
            startCrossfadeMonitorIfNeeded()
        }
        applyReplayGainToPrimary()
    }

    override fun applyEqualizerState(state: EqualizerState) {
        equalizerStage.isEnabled = state.isEnabled
        equalizerProcessor.updateState(state)
        fadeEqualizerProcessor.updateState(state)
        if (::outputMonitor.isInitialized) {
            outputMonitor.refresh()
        }
    }

    override fun applyDiscordConfig(config: DiscordConfig) {
        if (!::discordPresenceManager.isInitialized || !::player.isInitialized) return
        val mediaId = player.currentMediaItem?.mediaId
        val track = PlaybackEngineBridge.findTrack(mediaId)
        val isPlaying = player.isPlaying
        val posMs = player.currentPosition.coerceAtLeast(0L)
        val durMs = player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: (track?.durationMs ?: 0L)
        val queueIndex = player.currentMediaItemIndex.coerceAtLeast(0)
        val queueSize = player.mediaItemCount.coerceAtLeast(0)
        ioScope.launch {
            discordPresenceManager.applyConfig(config)
            discordPresenceManager.onPlaybackChanged(
                track = track,
                isPlaying = isPlaying,
                positionMs = posMs,
                durationMs = durMs,
                queueIndex = queueIndex,
                queueSize = queueSize,
                force = false,
            )
        }
    }

    override fun testDiscordConnection() {
        if (!::discordPresenceManager.isInitialized) return
        ioScope.launch {
            discordPresenceManager.testConnection()
        }
    }

    override fun clearDiscordPresence() {
        if (!::discordPresenceManager.isInitialized) return
        ioScope.launch {
            discordPresenceManager.clearPresence(clearPreview = false)
        }
    }

    override fun startSleepTimer(durationMs: Long) {
        sleepTimerManager.startDuration(durationMs)
    }

    override fun startSleepTimerEndOfTrack() {
        sleepTimerManager.startEndOfTrack()
    }

    override fun cancelSleepTimer() {
        sleepTimerManager.cancel()
    }

    override fun refreshOutputInfo() {
        if (::outputMonitor.isInitialized) {
            outputMonitor.refresh()
        }
    }

    private fun pauseAllPlayers() {
        gaplessBoundaryJob?.cancel()
        cancelActiveCrossfadeAndRestoreVolume()
        if (::player.isInitialized) {
            player.pause()
        }
        fadePlayer?.pause()
    }

    private fun getPrimaryReplayGain(): ReplayGainInfo {
        val trackId = player.currentMediaItem?.mediaId
        return PlaybackEngineBridge.findTrack(trackId)?.replayGain ?: ReplayGainInfo()
    }

    private fun applyReplayGainToPrimary(fadeMultiplier: Float = 1.0f) {
        if (!::player.isInitialized) return
        val volume = AudioProcessingPipeline.computeOutputGain(
            replayGain = getPrimaryReplayGain(),
            mode = currentSettings.replayGainMode,
            fadeMultiplier = fadeMultiplier,
        )
        player.volume = volume
    }

    private fun startCrossfadeMonitorIfNeeded() {
        if (!currentSettings.crossfadeEnabled) return
        if (crossfadeMonitorJob?.isActive == true) return
        crossfadeMonitorJob = mainScope.launch {
            while (isActive) {
                if (!currentSettings.crossfadeEnabled) break
                if (player.isPlaying && !crossfadeController.isCrossfading) {
                    val dur = player.duration
                    val pos = player.currentPosition
                    val remaining = dur - pos
                    val hasNext = player.hasNextMediaItem()
                    val isRepeatOne = player.repeatMode == Player.REPEAT_MODE_ONE
                    val isEndOfTrackTimer = sleepTimerManager.state.value.mode == SleepTimerMode.END_OF_TRACK

                    if (!isEndOfTrackTimer && CrossfadeController.shouldTriggerCrossfade(
                            crossfadeEnabled = currentSettings.crossfadeEnabled,
                            crossfadeDurationSec = currentSettings.crossfadeDurationSec,
                            remainingMs = remaining,
                            totalDurationMs = dur,
                            hasNextItem = hasNext,
                            isRepeatOne = isRepeatOne,
                        )
                    ) {
                        beginCrossfadeToNext()
                    }
                }
                delay(200L)
            }
        }
    }

    private fun stopCrossfadeMonitor() {
        crossfadeMonitorJob?.cancel()
        crossfadeMonitorJob = null
    }

    private fun beginCrossfadeToNext() {
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET || nextIndex >= player.mediaItemCount) return
        val nextItem = player.getMediaItemAt(nextIndex)
        val nextReplayGain = PlaybackEngineBridge.findTrack(nextItem.mediaId)?.replayGain ?: ReplayGainInfo()

        val secondary = fadePlayer ?: buildExoPlayer(
            handleAudioFocus = false,
            eqProcessor = fadeEqualizerProcessor,
        ).also { fadePlayer = it }
        fadeEqualizerProcessor.updateState(PlaybackEngineBridge.equalizerState.value)
        secondary.playbackParameters = PlaybackParameters(
            AdvancedAudioSettings.clampSpeed(currentSettings.playbackSpeed),
            1.0f,
        )
        secondary.setMediaItem(nextItem)
        secondary.volume = 0f
        secondary.prepare()
        secondary.play()

        val durationSec = currentSettings.crossfadeDurationSec
        val outgoingRg = getPrimaryReplayGain()
        val expectedMediaId = nextItem.mediaId

        crossfadeController.startFade(
            durationSec = durationSec,
            onUpdate = { gains ->
                player.volume = AudioProcessingPipeline.computeOutputGain(
                    replayGain = outgoingRg,
                    mode = currentSettings.replayGainMode,
                    fadeMultiplier = gains.outgoing,
                )
                secondary.volume = AudioProcessingPipeline.computeOutputGain(
                    replayGain = nextReplayGain,
                    mode = currentSettings.replayGainMode,
                    fadeMultiplier = gains.incoming,
                )
            },
            onComplete = {
                val targetIndex = (0 until player.mediaItemCount).firstOrNull { idx ->
                    player.getMediaItemAt(idx).mediaId == expectedMediaId
                }
                if (targetIndex != null) {
                    val targetPos = secondary.currentPosition.coerceAtLeast(0L)
                    isInternalCrossfadeSwap = true
                    player.seekTo(targetIndex, targetPos)
                }
                applyReplayGainToPrimary(1.0f)
                secondary.stop()
                secondary.clearMediaItems()
                secondary.volume = 1.0f
            },
        )
    }

    private fun cancelActiveCrossfadeAndRestoreVolume() {
        if (crossfadeController.isCrossfading) {
            crossfadeController.cancel()
        }
        fadePlayer?.let { secondary ->
            if (secondary.isPlaying || secondary.mediaItemCount > 0) {
                secondary.stop()
                secondary.clearMediaItems()
            }
            secondary.volume = 1.0f
        }
        if (::player.isInitialized) {
            applyReplayGainToPrimary(1.0f)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        persistCurrentPosition()
        val currentPlayer = mediaSession?.player
        if (::listeningSessionTracker.isInitialized && currentPlayer != null) {
            val posMs = currentPlayer.currentPosition.coerceAtLeast(0L)
            if (!currentPlayer.playWhenReady || currentPlayer.mediaItemCount == 0) {
                listeningSessionTracker.flushAndClose(posMs, interrupted = true)
                stopSelf()
            } else {
                listeningSessionTracker.onPeriodicCheckpoint(posMs)
            }
        } else if (currentPlayer == null || !currentPlayer.playWhenReady || currentPlayer.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        PlaybackEngineBridge.unregisterServiceHandler(this)
        stopCrossfadeMonitor()
        stopStatsCheckpointLoop()
        gaplessBoundaryJob?.cancel()
        sleepTimerManager.cancel()
        crossfadeController.cancel()
        if (::listeningSessionTracker.isInitialized && ::player.isInitialized) {
            listeningSessionTracker.flushAndClose(player.currentPosition.coerceAtLeast(0L), interrupted = true)
        }
        if (::discordPresenceManager.isInitialized) {
            discordPresenceManager.release()
        }
        outputMonitor.stop()
        persistFinalPosition()
        fadePlayer?.release()
        fadePlayer = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        mainScope.cancel()
        ioScope.cancel()
        super.onDestroy()
    }

    private fun syncDiscordFromPlayer(force: Boolean) {
        if (!::discordPresenceManager.isInitialized || !::player.isInitialized) return
        val mediaId = player.currentMediaItem?.mediaId
        val track = PlaybackEngineBridge.findTrack(mediaId)
        val isPlaying = player.isPlaying
        val posMs = player.currentPosition.coerceAtLeast(0L)
        val durMs = player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: (track?.durationMs ?: 0L)
        val queueIndex = player.currentMediaItemIndex.coerceAtLeast(0)
        val queueSize = player.mediaItemCount.coerceAtLeast(0)
        ioScope.launch {
            discordPresenceManager.onPlaybackChanged(
                track = track,
                isPlaying = isPlaying,
                positionMs = posMs,
                durationMs = durMs,
                queueIndex = queueIndex,
                queueSize = queueSize,
                force = force,
            )
        }
    }

    private fun syncDiscordSeekFromPlayer(newPositionMs: Long) {
        if (!::discordPresenceManager.isInitialized || !::player.isInitialized) return
        val mediaId = player.currentMediaItem?.mediaId
        val track = PlaybackEngineBridge.findTrack(mediaId)
        val isPlaying = player.isPlaying
        val durMs = player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: (track?.durationMs ?: 0L)
        val queueIndex = player.currentMediaItemIndex.coerceAtLeast(0)
        val queueSize = player.mediaItemCount.coerceAtLeast(0)
        ioScope.launch {
            discordPresenceManager.onSeek(
                track = track,
                isPlaying = isPlaying,
                newPositionMs = newPositionMs.coerceAtLeast(0L),
                durationMs = durMs,
                queueIndex = queueIndex,
                queueSize = queueSize,
            )
        }
    }

    private fun syncDiscordQueueFromPlayer() {
        if (!::discordPresenceManager.isInitialized || !::player.isInitialized) return
        val mediaId = player.currentMediaItem?.mediaId
        val track = PlaybackEngineBridge.findTrack(mediaId)
        val isPlaying = player.isPlaying
        val posMs = player.currentPosition.coerceAtLeast(0L)
        val durMs = player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: (track?.durationMs ?: 0L)
        val queueIndex = player.currentMediaItemIndex.coerceAtLeast(0)
        val queueSize = player.mediaItemCount.coerceAtLeast(0)
        ioScope.launch {
            discordPresenceManager.onQueueChanged(
                track = track,
                isPlaying = isPlaying,
                positionMs = posMs,
                durationMs = durMs,
                queueIndex = queueIndex,
                queueSize = queueSize,
            )
        }
    }

    private fun persistCurrentPosition() {
        if (!::player.isInitialized) return
        val trackId = player.currentMediaItem?.mediaId
        val posMs = player.currentPosition.coerceAtLeast(0L)
        ioScope.launch {
            try {
                preferences.updatePosition(posMs, trackId)
            } catch (_: Throwable) {
                // Best effort persistence
            }
        }
    }

    private fun startStatsCheckpointLoop() {
        if (statsCheckpointJob?.isActive == true) return
        statsCheckpointJob = mainScope.launch {
            while (isActive) {
                delay(STATS_CHECKPOINT_INTERVAL_MS)
                if (::player.isInitialized && player.isPlaying && ::listeningSessionTracker.isInitialized) {
                    listeningSessionTracker.onPeriodicCheckpoint(player.currentPosition.coerceAtLeast(0L))
                } else {
                    break
                }
            }
        }
    }

    private fun stopStatsCheckpointLoop() {
        statsCheckpointJob?.cancel()
        statsCheckpointJob = null
    }

    private fun resolveCurrentTrackForStats(mediaItem: MediaItem?): Track? {
        if (mediaItem == null) return null
        val bridged = PlaybackEngineBridge.findTrack(mediaItem.mediaId)
        if (bridged != null) return bridged
        val meta = mediaItem.mediaMetadata
        val title = meta.title?.toString()?.takeIf { it.isNotBlank() } ?: return null
        val artist = meta.artist?.toString()?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
        val album = meta.albumTitle?.toString()?.takeIf { it.isNotBlank() } ?: "Unknown Album"
        return Track(
            id = mediaItem.mediaId,
            contentUri = mediaItem.localConfiguration?.uri?.toString().orEmpty(),
            title = title,
            artistId = artist.lowercase(),
            artistName = artist,
            albumId = album.lowercase(),
            albumTitle = album,
            albumArtist = meta.albumArtist?.toString() ?: artist,
            durationMs = resolveCurrentDurationMs(null),
            trackNumber = meta.trackNumber,
            genre = meta.genre?.toString(),
            audioFormat = AudioFormatSpec(codec = AudioCodec.UNKNOWN),
            sourceFolder = "",
            folderDisplayName = "",
            artwork = meta.artworkUri?.toString()?.takeIf { it.isNotBlank() }?.let { ArtworkSpec.LocalUri(it) } ?: ArtworkSpec.Placeholder,
        )
    }

    private fun resolveCurrentDurationMs(track: Track?): Long {
        if (!::player.isInitialized) return track?.durationMs ?: 0L
        return player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: (track?.durationMs ?: 0L)
    }

    private fun persistListeningSession(record: ListeningSessionRecord) {
        if (!::listeningStatsRepository.isInitialized) return
        // Independent IO scope ensures final flush during onDestroy/service recreation completes cleanly
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                listeningStatsRepository.upsertSession(record)
            } catch (_: Throwable) {
                // Best effort persistence
            }
        }
    }

    private fun persistFinalPosition() {
        if (!::player.isInitialized) return
        val trackId = player.currentMediaItem?.mediaId
        val posMs = player.currentPosition.coerceAtLeast(0L)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                preferences.updatePosition(posMs, trackId)
            } catch (_: Throwable) {
                // Best effort persistence
            }
        }
    }

    companion object {
        private const val STATS_CHECKPOINT_INTERVAL_MS = 30_000L
    }
}
