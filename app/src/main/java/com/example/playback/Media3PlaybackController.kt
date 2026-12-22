package com.example.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.domain.model.AdvancedAudioSettings
import com.example.domain.model.ArtworkSpec
import com.example.domain.model.RepeatMode
import com.example.domain.model.ReplayGainMode
import com.example.domain.model.Track
import com.example.domain.playback.PlaybackController
import com.example.domain.playback.PlaybackState
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Real Media3-backed [PlaybackController] that connects to [AzureusPlaybackService]
 * via [MediaController], synchronizes queue/metadata/progress, observes Android audio output
 * routes, and persists playback state without auto-resuming audio on restart.
 */
class Media3PlaybackController(
    context: Context,
    private val preferences: PlaybackPreferences = PlaybackPreferences(context.applicationContext),
    private val outputMonitor: AudioOutputMonitor = AudioOutputMonitor(context.applicationContext),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : PlaybackController {

    private val appContext = context.applicationContext
    private val _state = MutableStateFlow(PlaybackState(outputAudioInfo = outputMonitor.outputInfo.value))
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private val pendingAfterConnect = mutableListOf<(MediaController) -> Unit>()
    private var positionJob: Job? = null
    private var libraryById: Map<String, Track> = emptyMap()
    private var hasRestoredPersistedState = false
    private var lastPersistedPositionTickMs = 0L
    private var serviceOutputInfoActive = false

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncFromPlayer()
            if (isPlaying) {
                startPositionPolling()
            } else {
                stopPositionPolling()
                persistState()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncFromPlayer()
            if (playbackState == Player.STATE_ENDED) {
                stopPositionPolling()
                persistState()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncFromPlayer()
            persistState()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _state.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
            persistState()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _state.update { it.copy(repeatMode = repeatMode.toDomainRepeatMode()) }
            persistState()
        }

        override fun onPlayerError(error: PlaybackException) {
            val activeTitle = _state.value.currentTrack?.title
                ?: mediaController?.currentMediaItem?.mediaMetadata?.title?.toString()
            val mapped = PlaybackErrorMapper.map(error, activeTitle)
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    error = mapped,
                )
            }
            stopPositionPolling()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            syncFromPlayer()
        }
    }

    init {
        outputMonitor.start()
        scope.launch {
            outputMonitor.outputInfo.collect { info ->
                if (!serviceOutputInfoActive) {
                    _state.update { it.copy(outputAudioInfo = info) }
                }
            }
        }
        scope.launch {
            PlaybackEngineBridge.outputInfo.collect { info ->
                if (info.availableRoutes.isNotEmpty() || info.verifiedOutputSampleRateHz != null || info.processingStatus == "Active") {
                    serviceOutputInfoActive = true
                    _state.update { it.copy(outputAudioInfo = info) }
                }
            }
        }
        scope.launch {
            PlaybackEngineBridge.sleepTimer.collect { timerState ->
                _state.update { it.copy(sleepTimer = timerState) }
            }
        }
        scope.launch {
            PlaybackEngineBridge.advancedSettings.collect { settings ->
                _state.update { it.copy(advancedAudioSettings = settings) }
            }
        }
        scope.launch(Dispatchers.IO) {
            val savedSettings = try {
                preferences.readAudioSettings()
            } catch (_: Throwable) {
                AdvancedAudioSettings()
            }
            PlaybackEngineBridge.publishSettings(savedSettings)
            _state.update { it.copy(advancedAudioSettings = savedSettings) }
        }
    }

    private fun ensureConnected(onConnected: ((MediaController) -> Unit)? = null) {
        val existing = mediaController
        if (existing != null) {
            onConnected?.invoke(existing)
            return
        }
        if (onConnected != null) {
            pendingAfterConnect.add(onConnected)
        }
        if (controllerFuture != null) return

        val token = SessionToken(appContext, ComponentName(appContext, AzureusPlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                try {
                    val controller = future.get()
                    mediaController = controller
                    controller.addListener(playerListener)
                    val pending = pendingAfterConnect.toList()
                    pendingAfterConnect.clear()
                    if (pending.isNotEmpty()) {
                        pending.forEach { action -> action.invoke(controller) }
                    } else if (controller.mediaItemCount > 0) {
                        syncFromPlayer()
                        if (controller.isPlaying) {
                            startPositionPolling()
                        }
                    } else if (libraryById.isNotEmpty() && !hasRestoredPersistedState) {
                        restorePersistedQueueIfNeeded()
                    }
                } catch (_: Throwable) {
                    pendingAfterConnect.clear()
                    controllerFuture = null
                    // Service connection failed or unavailable in test environment
                }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }

    override fun selectTrack(
        track: Track,
        queue: List<Track>,
        sourceLabel: String,
        startPlaying: Boolean,
    ) {
        val resolvedQueue = queue.ifEmpty { listOf(track) }
        val startIndex = resolvedQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        _state.update {
            it.copy(
                currentTrack = track,
                queue = resolvedQueue,
                sourceLabel = sourceLabel,
                isPlaying = startPlaying,
                positionMs = 0L,
                durationMs = track.durationMs,
                error = null,
            )
        }

        ensureConnected { controller ->
            val items = resolvedQueue.map { it.toMediaItem() }
            controller.setMediaItems(items, startIndex, 0L)
            controller.prepare()
            controller.playWhenReady = startPlaying
            if (startPlaying) {
                controller.play()
                startPositionPolling()
            }
        }
        persistState()
    }

    override fun togglePlayPause() {
        val controller = mediaController
        if (controller == null) {
            val current = _state.value
            val track = current.currentTrack ?: return
            val queue = current.queue.ifEmpty { listOf(track) }
            val startIndex = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
            val startPos = current.positionMs.coerceAtLeast(0L)
            _state.update { it.copy(isPlaying = true, error = null) }
            ensureConnected { connected ->
                if (connected.mediaItemCount == 0) {
                    connected.setMediaItems(queue.map { it.toMediaItem() }, startIndex, startPos)
                    connected.shuffleModeEnabled = current.shuffleEnabled
                    connected.repeatMode = current.repeatMode.toPlayerRepeatMode()
                    connected.prepare()
                }
                connected.play()
                startPositionPolling()
            }
            return
        }
        if (controller.mediaItemCount == 0) {
            val current = _state.value
            val track = current.currentTrack ?: return
            selectTrack(track, current.queue.ifEmpty { listOf(track) }, current.sourceLabel, startPlaying = true)
            return
        }
        if (controller.isPlaying) {
            controller.pause()
        } else {
            _state.update { it.copy(error = null) }
            if (controller.playbackState == Player.STATE_IDLE) {
                controller.prepare()
            }
            if (controller.playbackState == Player.STATE_ENDED) {
                controller.seekToDefaultPosition(0)
            }
            controller.play()
        }
    }

    override fun skipNext() {
        val controller = mediaController
        if (controller != null && controller.mediaItemCount > 0) {
            _state.update { it.copy(error = null) }
            if (controller.hasNextMediaItem()) {
                controller.seekToNextMediaItem()
            } else if (_state.value.repeatMode == RepeatMode.ALL || controller.mediaItemCount > 0) {
                controller.seekToDefaultPosition(0)
            }
            if (controller.playbackState == Player.STATE_IDLE) {
                controller.prepare()
            }
            syncFromPlayer()
        }
    }

    override fun skipPrevious() {
        val controller = mediaController
        if (controller != null && controller.mediaItemCount > 0) {
            _state.update { it.copy(error = null) }
            if (controller.currentPosition > 4_000L) {
                controller.seekTo(0L)
            } else if (controller.hasPreviousMediaItem()) {
                controller.seekToPreviousMediaItem()
            } else {
                controller.seekToDefaultPosition(controller.mediaItemCount - 1)
            }
            if (controller.playbackState == Player.STATE_IDLE) {
                controller.prepare()
            }
            syncFromPlayer()
        }
    }

    override fun seekToFraction(fraction: Float) {
        val duration = _state.value.effectiveDurationMs
        if (duration <= 0L) return
        val targetMs = (duration * fraction.coerceIn(0f, 1f)).toLong()
        seekToMs(targetMs)
    }

    override fun seekToMs(positionMs: Long) {
        val duration = _state.value.effectiveDurationMs
        val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        mediaController?.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
        val trackId = _state.value.currentTrack?.id
        scope.launch(Dispatchers.IO) {
            try {
                preferences.updatePosition(clamped, trackId)
            } catch (_: Throwable) {
                // Ignore persistence errors
            }
        }
    }

    override fun toggleShuffle() {
        val next = !_state.value.shuffleEnabled
        _state.update { it.copy(shuffleEnabled = next) }
        mediaController?.shuffleModeEnabled = next
        persistState()
    }

    override fun cycleRepeatMode() {
        val next = when (_state.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _state.update { it.copy(repeatMode = next) }
        mediaController?.repeatMode = next.toPlayerRepeatMode()
        persistState()
    }

    override fun playNext(track: Track) {
        val current = _state.value
        val controller = mediaController
        if (current.queue.isEmpty() || current.currentTrack == null) {
            selectTrack(track, listOf(track), track.albumTitle, startPlaying = false)
            return
        }
        val curIdx = (controller?.currentMediaItemIndex?.takeIf { it >= 0 }
            ?: current.queue.indexOfFirst { it.id == current.currentTrack.id }).coerceAtLeast(0)
        val insertIndex = (curIdx + 1).coerceAtMost(current.queue.size)
        val updatedQueue = current.queue.toMutableList().apply { add(insertIndex, track) }
        _state.update { it.copy(queue = updatedQueue) }
        controller?.addMediaItem(insertIndex.coerceAtMost(controller.mediaItemCount), track.toMediaItem())
        persistState()
    }

    override fun addToQueue(track: Track) {
        val current = _state.value
        val controller = mediaController
        if (current.queue.isEmpty() || current.currentTrack == null) {
            selectTrack(track, listOf(track), track.albumTitle, startPlaying = false)
            return
        }
        _state.update { it.copy(queue = it.queue + track) }
        controller?.addMediaItem(track.toMediaItem())
        persistState()
    }

    override fun removeFromQueue(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        val controller = mediaController
        val activeIndex = controller?.currentMediaItemIndex?.takeIf { it >= 0 }
            ?: current.queue.indexOfFirst { it.id == current.currentTrack?.id }
        val updated = current.queue.toMutableList().apply { removeAt(index) }
        if (updated.isEmpty()) {
            clearQueue()
            return
        }
        if (controller != null && index < controller.mediaItemCount) {
            controller.removeMediaItem(index)
        }
        if (index == activeIndex) {
            val nextIdx = index.coerceAtMost(updated.lastIndex)
            val nextTrack = updated[nextIdx]
            _state.update {
                it.copy(
                    currentTrack = nextTrack,
                    queue = updated,
                    positionMs = 0L,
                    durationMs = nextTrack.durationMs,
                )
            }
        } else {
            _state.update { it.copy(queue = updated) }
        }
        persistState()
    }

    override fun clearQueue() {
        mediaController?.apply {
            stop()
            clearMediaItems()
        }
        stopPositionPolling()
        _state.update {
            it.copy(
                currentTrack = null,
                queue = emptyList(),
                isPlaying = false,
                isBuffering = false,
                positionMs = 0L,
                durationMs = 0L,
                error = null,
            )
        }
        persistState()
    }

    override fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val current = _state.value
        if (fromIndex !in current.queue.indices || toIndex !in current.queue.indices || fromIndex == toIndex) {
            return
        }
        val updated = current.queue.toMutableList().apply {
            val moved = removeAt(fromIndex)
            add(toIndex, moved)
        }
        _state.update { it.copy(queue = updated) }
        mediaController?.moveMediaItem(fromIndex, toIndex)
        persistState()
    }

    override fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    override fun updateTrackSnapshot(updatedTrack: Track) {
        libraryById = libraryById + (updatedTrack.id to updatedTrack)
        PlaybackEngineBridge.updateTrackCatalog(libraryById)
        _state.update { current ->
            val updatedQueue = current.queue.map { if (it.id == updatedTrack.id) updatedTrack else it }
            val updatedCurrent = if (current.currentTrack?.id == updatedTrack.id) updatedTrack else current.currentTrack
            current.copy(currentTrack = updatedCurrent, queue = updatedQueue)
        }
    }

    override fun syncWithLibrary(tracks: List<Track>) {
        libraryById = tracks.associateBy { it.id }
        PlaybackEngineBridge.updateTrackCatalog(libraryById)
        val current = _state.value
        if (current.queue.isNotEmpty() || current.currentTrack != null) {
            val refreshedQueue = current.queue.mapNotNull { libraryById[it.id] }
            val refreshedCurrent = current.currentTrack?.let { libraryById[it.id] }
            _state.update {
                it.copy(
                    currentTrack = refreshedCurrent ?: it.currentTrack,
                    queue = refreshedQueue.ifEmpty { it.queue },
                )
            }
            return
        }
        if (tracks.isNotEmpty() && !hasRestoredPersistedState) {
            restorePersistedQueueIfNeeded()
        }
    }

    override fun setGaplessEnabled(enabled: Boolean) {
        updateAudioSettings { it.copy(gaplessEnabled = enabled) }
    }

    override fun setCrossfadeEnabled(enabled: Boolean) {
        updateAudioSettings { it.copy(crossfadeEnabled = enabled) }
    }

    override fun setCrossfadeDurationSec(seconds: Int) {
        val clamped = AdvancedAudioSettings.clampCrossfadeSec(seconds)
        updateAudioSettings { it.copy(crossfadeDurationSec = clamped) }
    }

    override fun setReplayGainMode(mode: ReplayGainMode) {
        updateAudioSettings { it.copy(replayGainMode = mode) }
    }

    override fun setPlaybackSpeed(speed: Float) {
        val clamped = AdvancedAudioSettings.clampSpeed(speed)
        updateAudioSettings { it.copy(playbackSpeed = clamped) }
    }

    override fun startSleepTimer(durationMs: Long) {
        PlaybackEngineBridge.requestStartSleepTimer(durationMs)
    }

    override fun startSleepTimerEndOfTrack() {
        PlaybackEngineBridge.requestStartSleepTimerEndOfTrack()
    }

    override fun cancelSleepTimer() {
        PlaybackEngineBridge.requestCancelSleepTimer()
    }

    private fun updateAudioSettings(transform: (AdvancedAudioSettings) -> AdvancedAudioSettings) {
        val updated = transform(_state.value.advancedAudioSettings)
        _state.update { it.copy(advancedAudioSettings = updated) }
        PlaybackEngineBridge.requestApplySettings(updated)
        scope.launch(Dispatchers.IO) {
            try {
                preferences.saveAudioSettings(updated)
            } catch (_: Throwable) {
                // Ignore persistence errors
            }
        }
    }

    override fun release() {
        stopPositionPolling()
        outputMonitor.stop()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
        scope.cancel()
    }

    private fun restorePersistedQueueIfNeeded() {
        if (hasRestoredPersistedState || libraryById.isEmpty()) return
        hasRestoredPersistedState = true
        scope.launch {
            val saved = try {
                preferences.readSnapshot()
            } catch (_: Throwable) {
                PersistedPlaybackState()
            }
            val restoredQueue = saved.queueTrackIds.mapNotNull { libraryById[it] }
            val fallbackQueue = if (restoredQueue.isNotEmpty()) restoredQueue else libraryById.values.toList()
            val restoredTrack = saved.lastTrackId?.let { libraryById[it] }
                ?: fallbackQueue.firstOrNull()
                ?: return@launch
            val startIndex = fallbackQueue.indexOfFirst { it.id == restoredTrack.id }.coerceAtLeast(0)
            val safePos = saved.lastPositionMs.coerceIn(0L, restoredTrack.durationMs.coerceAtLeast(0L))

            // Restore UI & ExoPlayer queue WITHOUT auto-resuming audio playback
            _state.update {
                it.copy(
                    currentTrack = restoredTrack,
                    queue = fallbackQueue,
                    sourceLabel = saved.sourceLabel,
                    isPlaying = false,
                    positionMs = safePos,
                    durationMs = restoredTrack.durationMs,
                    shuffleEnabled = saved.shuffleEnabled,
                    repeatMode = saved.repeatMode,
                )
            }

            mediaController?.let { controller ->
                if (controller.mediaItemCount == 0) {
                    controller.shuffleModeEnabled = saved.shuffleEnabled
                    controller.repeatMode = saved.repeatMode.toPlayerRepeatMode()
                    controller.setMediaItems(fallbackQueue.map { it.toMediaItem() }, startIndex, safePos)
                    controller.playWhenReady = false
                    controller.prepare()
                }
            }
        }
    }

    private fun syncFromPlayer() {
        val controller = mediaController ?: return
        val mediaItemsCount = controller.mediaItemCount
        val currentQueue = if (mediaItemsCount > 0) {
            (0 until mediaItemsCount).mapNotNull { idx ->
                val item = controller.getMediaItemAt(idx)
                libraryById[item.mediaId] ?: _state.value.queue.find { it.id == item.mediaId }
            }
        } else {
            _state.value.queue
        }
        val activeId = controller.currentMediaItem?.mediaId
        val activeTrack = activeId?.let { id ->
            libraryById[id] ?: currentQueue.find { it.id == id }
        } ?: _state.value.currentTrack

        val playerDuration = controller.duration.takeIf { it > 0L && it != C.TIME_UNSET }
            ?: activeTrack?.durationMs
            ?: 0L

        _state.update {
            it.copy(
                currentTrack = activeTrack,
                queue = currentQueue,
                isPlaying = controller.isPlaying,
                isBuffering = controller.playbackState == Player.STATE_BUFFERING,
                positionMs = controller.currentPosition.coerceAtLeast(0L),
                durationMs = playerDuration,
                shuffleEnabled = controller.shuffleModeEnabled,
                repeatMode = controller.repeatMode.toDomainRepeatMode(),
            )
        }
    }

    private fun startPositionPolling() {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (isActive) {
                val controller = mediaController ?: break
                val pos = controller.currentPosition.coerceAtLeast(0L)
                val dur = controller.duration.takeIf { it > 0L && it != C.TIME_UNSET }
                    ?: _state.value.currentTrack?.durationMs
                    ?: 0L
                _state.update { it.copy(positionMs = pos, durationMs = dur, isPlaying = controller.isPlaying) }

                val now = System.currentTimeMillis()
                if (now - lastPersistedPositionTickMs >= 5_000L) {
                    lastPersistedPositionTickMs = now
                    val trackId = _state.value.currentTrack?.id
                    scope.launch(Dispatchers.IO) {
                        try {
                            preferences.updatePosition(pos, trackId)
                        } catch (_: Throwable) {
                            // Ignore
                        }
                    }
                }
                if (!controller.isPlaying) break
                delay(250L)
            }
        }
    }

    private fun stopPositionPolling() {
        positionJob?.cancel()
        positionJob = null
    }

    private fun persistState() {
        val snap = _state.value
        val persisted = PersistedPlaybackState(
            lastTrackId = snap.currentTrack?.id,
            lastPositionMs = snap.positionMs.coerceAtLeast(0L),
            queueTrackIds = snap.queue.map { it.id },
            sourceLabel = snap.sourceLabel,
            shuffleEnabled = snap.shuffleEnabled,
            repeatMode = snap.repeatMode,
        )
        scope.launch(Dispatchers.IO) {
            try {
                preferences.save(persisted)
            } catch (_: Throwable) {
                // Ignore persistence errors
            }
        }
    }

    private fun Track.toMediaItem(): MediaItem {
        val artworkUri = when (val art = artwork) {
            is ArtworkSpec.LocalUri -> Uri.parse(art.uri)
            else -> null
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artistName)
            .setAlbumTitle(albumTitle)
            .setArtworkUri(artworkUri)
            .build()
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(Uri.parse(contentUri))
            .setMediaMetadata(metadata)
            .build()
    }

    private fun RepeatMode.toPlayerRepeatMode(): Int = when (this) {
        RepeatMode.OFF -> Player.REPEAT_MODE_OFF
        RepeatMode.ALL -> Player.REPEAT_MODE_ALL
        RepeatMode.ONE -> Player.REPEAT_MODE_ONE
    }

    private fun Int.toDomainRepeatMode(): RepeatMode = when (this) {
        Player.REPEAT_MODE_ALL -> RepeatMode.ALL
        Player.REPEAT_MODE_ONE -> RepeatMode.ONE
        else -> RepeatMode.OFF
    }
}
