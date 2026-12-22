package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.eq.EqPresetRepository
import com.example.data.eq.UniversalEqExporter
import com.example.data.eq.UniversalEqImporter
import com.example.data.local.AzureusDatabase
import com.example.data.repository.RoomMusicRepository
import com.example.data.scanner.MusicScanner
import com.example.domain.eq.FrequencyMapper
import com.example.domain.model.Album
import com.example.domain.model.Artist
import com.example.domain.model.AudioQualityTier
import com.example.domain.model.BuiltInEqPresets
import com.example.domain.model.DiscordConfig
import com.example.domain.model.EqExportFormat
import com.example.domain.model.EqImportResult
import com.example.domain.model.EqMode
import com.example.domain.model.EqPreset
import com.example.domain.model.EqPresetCategory
import com.example.domain.model.EqualizerState
import com.example.domain.model.FolderItem
import com.example.domain.model.Genre
import com.example.domain.model.Playlist
import com.example.domain.model.ScanProgress
import com.example.domain.model.ScannedFolder
import com.example.domain.model.Track
import com.example.domain.model.TrackSortOption
import com.example.domain.playback.PlaybackController
import com.example.domain.playback.PreviewPlaybackController
import com.example.domain.repository.MusicRepository
import com.example.playback.Media3PlaybackController
import com.example.playback.PlaybackEngineBridge
import com.example.playback.PlaybackPreferences
import com.example.ui.state.AzureusUiState
import com.example.ui.state.LibraryCategory
import com.example.ui.state.LibraryDrillDown
import com.example.ui.state.MainDestination
import com.example.ui.state.SettingsDetailSheet
import com.example.ui.theme.SurfaceStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AzureusViewModel(
    private val repository: MusicRepository,
    private val playbackController: PlaybackController = PreviewPlaybackController(),
    private val eqPresetRepository: EqPresetRepository? = null,
    private val playbackPreferences: PlaybackPreferences? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AzureusUiState())
    val uiState: StateFlow<AzureusUiState> = _uiState.asStateFlow()

    @Volatile
    private var hasUserModifiedEq = false

    @Volatile
    private var hasUserModifiedDiscord = false

    init {
        viewModelScope.launch {
            combine(
                repository.tracks,
                repository.albums,
                repository.artists,
                repository.genres,
                repository.folders,
            ) { tracks, albums, artists, genres, folders ->
                LibrarySnapshot(tracks, albums, artists, genres, folders)
            }.collect { snap ->
                playbackController.syncWithLibrary(snap.tracks)
                _uiState.update { current ->
                    current.copy(
                        tracks = snap.tracks,
                        albums = snap.albums,
                        artists = snap.artists,
                        genres = snap.genres,
                        folders = snap.folders,
                    )
                }
            }
        }

        viewModelScope.launch {
            combine(
                repository.playlists,
                repository.scannedFolders,
                repository.scanProgress,
            ) { playlists, scannedFolders, progress ->
                Triple(playlists, scannedFolders, progress)
            }.collect { (playlists, scannedFolders, progress) ->
                _uiState.update { current ->
                    current.copy(
                        playlists = playlists,
                        scannedFolders = scannedFolders,
                        scanProgress = progress,
                    )
                }
            }
        }

        viewModelScope.launch {
            combine(
                repository.recentlyPlayedTracks(),
                repository.recentlyAddedAlbums(),
                repository.mostPlayedTracks(),
                playbackController.state,
            ) { recent, added, mostPlayed, playback ->
                HomePlaybackSnapshot(recent, added, mostPlayed, playback)
            }.collect { snap ->
                _uiState.update { current ->
                    current.copy(
                        recentlyPlayed = snap.recentlyPlayed,
                        recentlyAddedAlbums = snap.recentlyAddedAlbums,
                        mostPlayed = snap.mostPlayed,
                        playback = snap.playback,
                    )
                }
            }
        }

        // Seed built-in EQ presets and observe preset library + active EQ state
        eqPresetRepository?.let { repo ->
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    repo.ensureBuiltInPresetsSeeded()
                } catch (_: Throwable) {
                    // Best-effort seed
                }
            }
            viewModelScope.launch {
                repo.allPresets.collect { list ->
                    _uiState.update { it.copy(eqPresets = list.ifEmpty { BuiltInEqPresets.all }) }
                }
            }
        } ?: run {
            _uiState.update { it.copy(eqPresets = BuiltInEqPresets.all) }
        }

        viewModelScope.launch {
            PlaybackEngineBridge.discordRuntimeState.collect { discordRuntime ->
                _uiState.update { it.copy(discordRuntimeState = discordRuntime) }
            }
        }

        playbackPreferences?.let { prefs ->
            viewModelScope.launch(Dispatchers.IO) {
                val savedEq = try {
                    prefs.readEqualizerState()
                } catch (_: Throwable) {
                    EqualizerState()
                }
                val savedDiscord = try {
                    prefs.readDiscordConfig()
                } catch (_: Throwable) {
                    DiscordConfig()
                }
                withContext(Dispatchers.Main) {
                    if (!hasUserModifiedEq) {
                        PlaybackEngineBridge.requestApplyEqualizerState(savedEq)
                        _uiState.update { it.copy(equalizerState = savedEq) }
                    }
                    if (!hasUserModifiedDiscord) {
                        PlaybackEngineBridge.requestApplyDiscordConfig(savedDiscord)
                        _uiState.update { it.copy(discordConfig = savedDiscord) }
                    }
                }
            }
        }
    }

    fun selectTab(tab: MainDestination) {
        _uiState.update { current ->
            if (current.selectedTab == tab && tab == MainDestination.LIBRARY) {
                current.copy(libraryBackStack = emptyList(), isSearchActive = false)
            } else {
                current.copy(selectedTab = tab)
            }
        }
    }

    fun openNowPlaying() {
        if (_uiState.value.playback.currentTrack != null) {
            _uiState.update { it.copy(isNowPlayingExpanded = true) }
        }
    }

    fun closeNowPlaying() {
        _uiState.update { it.copy(isNowPlayingExpanded = false) }
    }

    fun openScannerSheet() {
        _uiState.update { it.copy(isScannerSheetOpen = true) }
    }

    fun closeScannerSheet() {
        _uiState.update { it.copy(isScannerSheetOpen = false) }
    }

    fun setPermissionDenied(denied: Boolean) {
        _uiState.update { it.copy(permissionDenied = denied) }
    }

    fun startDeviceScan() {
        _uiState.update { it.copy(permissionDenied = false, isScannerSheetOpen = true) }
        viewModelScope.launch {
            repository.scanDeviceLibrary()
        }
    }

    fun addAndScanFolder(uri: Uri, displayName: String) {
        _uiState.update { it.copy(isScannerSheetOpen = true) }
        viewModelScope.launch {
            repository.addAndScanFolder(uri, displayName)
        }
    }

    fun removeScannedFolder(treeUri: String) {
        viewModelScope.launch {
            repository.removeScannedFolder(treeUri)
        }
    }

    fun importAudioFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _uiState.update { it.copy(isScannerSheetOpen = true) }
        viewModelScope.launch {
            repository.importAudioFiles(uris)
        }
    }

    fun setSortOption(option: TrackSortOption) {
        _uiState.update { it.copy(sortOption = option) }
    }

    fun openLibraryCategory(category: LibraryCategory) {
        _uiState.update {
            it.copy(
                selectedTab = MainDestination.LIBRARY,
                libraryBackStack = it.libraryBackStack + LibraryDrillDown.Category(category),
            )
        }
    }

    fun openAlbum(album: Album) {
        _uiState.update {
            it.copy(
                selectedTab = MainDestination.LIBRARY,
                libraryBackStack = it.libraryBackStack + LibraryDrillDown.AlbumDetail(album),
            )
        }
    }

    fun openArtist(artist: Artist) {
        _uiState.update {
            it.copy(
                selectedTab = MainDestination.LIBRARY,
                libraryBackStack = it.libraryBackStack + LibraryDrillDown.ArtistDetail(artist),
            )
        }
    }

    fun openGenre(genre: Genre) {
        _uiState.update {
            it.copy(
                selectedTab = MainDestination.LIBRARY,
                libraryBackStack = it.libraryBackStack + LibraryDrillDown.GenreDetail(genre),
            )
        }
    }

    fun openPlaylist(playlist: Playlist) {
        _uiState.update {
            it.copy(
                selectedTab = MainDestination.LIBRARY,
                libraryBackStack = it.libraryBackStack + LibraryDrillDown.PlaylistDetail(playlist),
            )
        }
    }

    fun openFolder(folder: FolderItem) {
        _uiState.update {
            it.copy(
                selectedTab = MainDestination.LIBRARY,
                libraryBackStack = it.libraryBackStack + LibraryDrillDown.FolderDetail(folder),
            )
        }
    }

    fun popLibraryBackStack() {
        _uiState.update {
            if (it.libraryBackStack.isNotEmpty()) {
                it.copy(libraryBackStack = it.libraryBackStack.dropLast(1))
            } else {
                it
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query, isSearchActive = query.isNotBlank() || it.isSearchActive) }
    }

    fun setSearchActive(active: Boolean) {
        _uiState.update {
            it.copy(
                isSearchActive = active,
                searchQuery = if (!active) "" else it.searchQuery,
            )
        }
    }

    fun tracksForAlbum(albumId: String): List<Track> = repository.tracksForAlbum(albumId)
    fun tracksForArtist(artistId: String): List<Track> = repository.tracksForArtist(artistId)
    fun tracksForGenre(genreId: String): List<Track> = repository.tracksForGenre(genreId)
    fun tracksForPlaylist(playlistId: String): List<Track> = repository.tracksForPlaylist(playlistId)
    fun tracksForFolder(folderPath: String): List<Track> = repository.tracksForFolder(folderPath)

    // Playlist CRUD & Reordering
    fun createPlaylist(name: String, description: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.createPlaylist(name, description)
        }
    }

    fun renamePlaylist(playlistId: String, name: String, description: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.renamePlaylist(playlistId, name, description)
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
            _uiState.update { state ->
                val top = state.libraryBackStack.lastOrNull()
                if (top is LibraryDrillDown.PlaylistDetail && top.playlist.id == playlistId) {
                    state.copy(libraryBackStack = state.libraryBackStack.dropLast(1))
                } else {
                    state
                }
            }
        }
    }

    fun addTracksToPlaylist(playlistId: String, trackIds: List<String>) {
        viewModelScope.launch {
            repository.addTracksToPlaylist(playlistId, trackIds)
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        viewModelScope.launch {
            repository.removeTrackFromPlaylist(playlistId, trackId)
        }
    }

    fun moveTrackInPlaylist(playlistId: String, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            repository.moveTrackInPlaylist(playlistId, fromIndex, toIndex)
        }
    }

    fun playTrack(track: Track, queue: List<Track>, sourceLabel: String) {
        playbackController.selectTrack(track, queue, sourceLabel, startPlaying = true)
        viewModelScope.launch {
            repository.recordTrackSelection(track.id)
        }
    }

    fun playQueue(tracks: List<Track>, sourceLabel: String, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        val ordered = if (shuffle) tracks.shuffled() else tracks
        val first = ordered.first()
        playbackController.selectTrack(first, ordered, sourceLabel, startPlaying = true)
        viewModelScope.launch {
            repository.recordTrackSelection(first.id)
        }
    }

    fun togglePlayPause() {
        playbackController.togglePlayPause()
    }

    fun skipNext() {
        playbackController.skipNext()
    }

    fun skipPrevious() {
        playbackController.skipPrevious()
    }

    fun seekToFraction(fraction: Float) {
        playbackController.seekToFraction(fraction)
    }

    fun toggleShuffle() {
        playbackController.toggleShuffle()
    }

    fun cycleRepeatMode() {
        playbackController.cycleRepeatMode()
    }

    fun playNext(track: Track) {
        playbackController.playNext(track)
    }

    fun addToQueue(track: Track) {
        playbackController.addToQueue(track)
    }

    fun removeFromQueue(index: Int) {
        playbackController.removeFromQueue(index)
    }

    fun clearQueue() {
        playbackController.clearQueue()
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        playbackController.moveQueueItem(fromIndex, toIndex)
    }

    fun dismissPlaybackError() {
        playbackController.dismissError()
    }

    fun toggleFavorite(trackId: String) {
        viewModelScope.launch {
            repository.toggleFavorite(trackId)
        }
    }

    fun openSettingsSheet(sheet: SettingsDetailSheet) {
        _uiState.update { it.copy(activeSettingsSheet = sheet) }
    }

    fun closeSettingsSheet() {
        _uiState.update { it.copy(activeSettingsSheet = null) }
    }

    fun selectAudioQuality(tier: AudioQualityTier) {
        _uiState.update { it.copy(selectedAudioQuality = tier) }
    }

    fun selectSurfaceStyle(style: SurfaceStyle) {
        _uiState.update { it.copy(surfaceStyle = style) }
    }

    fun toggleShowFormatBadges() {
        _uiState.update { it.copy(showFormatBadges = !it.showFormatBadges) }
    }

    // Step 04 Advanced Audio controls
    fun setGaplessEnabled(enabled: Boolean) {
        playbackController.setGaplessEnabled(enabled)
    }

    fun setCrossfadeEnabled(enabled: Boolean) {
        playbackController.setCrossfadeEnabled(enabled)
    }

    fun setCrossfadeDurationSec(seconds: Int) {
        playbackController.setCrossfadeDurationSec(seconds)
    }

    fun setReplayGainMode(mode: com.example.domain.model.ReplayGainMode) {
        playbackController.setReplayGainMode(mode)
    }

    fun setPlaybackSpeed(speed: Float) {
        playbackController.setPlaybackSpeed(speed)
    }

    fun startSleepTimerMinutes(minutes: Int) {
        val safeMinutes = minutes.coerceIn(1, 720)
        playbackController.startSleepTimer(safeMinutes * 60_000L)
    }

    fun startSleepTimerEndOfTrack() {
        playbackController.startSleepTimerEndOfTrack()
    }

    fun cancelSleepTimer() {
        playbackController.cancelSleepTimer()
    }

    // Step 05/06 Equalizer & Universal Import/Export controls
    private fun updateEqualizerState(transform: (EqualizerState) -> EqualizerState) {
        hasUserModifiedEq = true
        val updated = transform(_uiState.value.equalizerState)
        _uiState.update { it.copy(equalizerState = updated) }
        PlaybackEngineBridge.requestApplyEqualizerState(updated)
        playbackPreferences?.let { prefs ->
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    prefs.saveEqualizerState(updated)
                } catch (_: Throwable) {
                    // Best-effort persistence
                }
            }
        }
    }

    fun setEqEnabled(enabled: Boolean) = updateEqualizerState { it.copy(isEnabled = enabled) }

    fun setEqMode(mode: EqMode) = updateEqualizerState { it.copy(mode = mode) }

    fun setEqPreamp(preampDb: Float) = updateEqualizerState {
        it.copy(
            preampDb = preampDb.coerceIn(FrequencyMapper.MIN_PREAMP_DB, FrequencyMapper.MAX_PREAMP_DB),
            activePresetId = null,
            activePresetName = "Modified",
        )
    }

    fun setEqGraphicBand(index: Int, gainDb: Float) = updateEqualizerState { state ->
        if (index !in 0..9) return@updateEqualizerState state
        val bands = state.normalizedBands10.toMutableList()
        bands[index] = gainDb.coerceIn(FrequencyMapper.MIN_GRAPHIC_GAIN_DB, FrequencyMapper.MAX_GRAPHIC_GAIN_DB)
        state.copy(
            mode = EqMode.GRAPHIC,
            graphicBands10 = bands,
            activePresetId = null,
            activePresetName = "Modified",
        )
    }

    fun toggleEqParametricFilter(filterId: String, enabled: Boolean) = updateEqualizerState { state ->
        val updated = state.parametricFilters.map {
            if (it.id == filterId) it.copy(enabled = enabled) else it
        }
        state.copy(parametricFilters = updated, activePresetId = null, activePresetName = "Modified")
    }

    fun setEqParametricFilterGain(filterId: String, gainDb: Float) = updateEqualizerState { state ->
        val clamped = gainDb.coerceIn(FrequencyMapper.MIN_PARAMETRIC_GAIN_DB, FrequencyMapper.MAX_PARAMETRIC_GAIN_DB)
        val updated = state.parametricFilters.map {
            if (it.id == filterId) it.copy(gainDb = clamped) else it
        }
        state.copy(parametricFilters = updated, activePresetId = null, activePresetName = "Modified")
    }

    fun resetEqFlat() {
        val flat = BuiltInEqPresets.all.first()
        applyEqPreset(flat, keepEnabled = true)
    }

    fun applyEqPreset(preset: EqPreset, keepEnabled: Boolean = true) {
        updateEqualizerState { state ->
            state.copy(
                isEnabled = if (keepEnabled) true else state.isEnabled,
                mode = preset.mode,
                preampDb = preset.preampDb,
                graphicBands10 = preset.normalizedBands10,
                parametricFilters = preset.parametricFilters,
                activePresetId = preset.id,
                activePresetName = preset.name,
            )
        }
    }

    fun saveCurrentEqAsCustom(name: String) {
        val repo = eqPresetRepository ?: return
        val eq = _uiState.value.equalizerState
        val preset = EqPreset(
            id = "",
            name = name,
            category = EqPresetCategory.CUSTOM,
            mode = eq.mode,
            preampDb = eq.preampDb,
            graphicBands10 = eq.normalizedBands10,
            parametricFilters = eq.parametricFilters,
            sourceApp = "Azureus",
        )
        viewModelScope.launch(Dispatchers.IO) {
            val saved = repo.savePreset(preset, avoidDuplicateName = true)
            withContext(Dispatchers.Main) {
                updateEqualizerState {
                    it.copy(activePresetId = saved.id, activePresetName = saved.name)
                }
                _uiState.update { it.copy(eqStatusMessage = "Saved preset \"${saved.name}\"") }
            }
        }
    }

    fun renameEqPreset(id: String, newName: String) {
        val repo = eqPresetRepository ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val resolved = repo.renamePreset(id, newName) ?: return@launch
            withContext(Dispatchers.Main) {
                if (_uiState.value.equalizerState.activePresetId == id) {
                    updateEqualizerState { it.copy(activePresetName = resolved) }
                }
            }
        }
    }

    fun duplicateEqPreset(preset: EqPreset) {
        val repo = eqPresetRepository ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val copy = repo.duplicatePreset(preset)
            withContext(Dispatchers.Main) {
                _uiState.update { it.copy(eqStatusMessage = "Duplicated as \"${copy.name}\"") }
            }
        }
    }

    fun deleteEqPreset(id: String) {
        val repo = eqPresetRepository ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repo.deletePreset(id)
            withContext(Dispatchers.Main) {
                if (_uiState.value.equalizerState.activePresetId == id) {
                    updateEqualizerState { it.copy(activePresetId = null, activePresetName = "Custom") }
                }
            }
        }
    }

    fun importEqFromBytes(bytes: ByteArray, fileName: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = UniversalEqImporter.importBytes(bytes, fileName)
            withContext(Dispatchers.Main) {
                when (result) {
                    is EqImportResult.Success -> _uiState.update {
                        it.copy(pendingEqImportPreview = result.preview, eqImportError = null)
                    }
                    is EqImportResult.Error -> _uiState.update {
                        it.copy(eqImportError = result, pendingEqImportPreview = null)
                    }
                }
            }
        }
    }

    fun confirmEqImportApply(presetName: String, convertParametricToGraphic: Boolean) {
        confirmEqImportInternal(presetName, convertParametricToGraphic, EqPresetCategory.IMPORTED)
    }

    fun confirmEqImportSaveAsCustom(presetName: String, convertParametricToGraphic: Boolean) {
        confirmEqImportInternal(presetName, convertParametricToGraphic, EqPresetCategory.CUSTOM)
    }

    private fun confirmEqImportInternal(
        presetName: String,
        convertParametricToGraphic: Boolean,
        category: EqPresetCategory,
    ) {
        val preview = _uiState.value.pendingEqImportPreview ?: return
        val basePreset = preview.preset
        val finalPreset = if (convertParametricToGraphic && preview.canConvertParametricToGraphic) {
            val convertedBands = FrequencyMapper.convertParametricToGraphic10(preview.originalFilters)
            basePreset.copy(
                name = presetName.trim().ifBlank { basePreset.name },
                category = category,
                mode = EqMode.GRAPHIC,
                graphicBands10 = convertedBands,
                // Keep parametric filters separately preserved for lossless reference
                parametricFilters = preview.originalFilters,
            )
        } else {
            basePreset.copy(
                name = presetName.trim().ifBlank { basePreset.name },
                category = category,
            )
        }

        _uiState.update { it.copy(pendingEqImportPreview = null) }

        val repo = eqPresetRepository
        if (repo != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val saved = repo.savePreset(finalPreset, avoidDuplicateName = true)
                withContext(Dispatchers.Main) {
                    applyEqPreset(saved, keepEnabled = true)
                    _uiState.update { it.copy(eqStatusMessage = "Imported \"${saved.name}\"") }
                }
            }
        } else {
            applyEqPreset(finalPreset, keepEnabled = true)
        }
    }

    fun dismissEqImportPreview() {
        _uiState.update { it.copy(pendingEqImportPreview = null) }
    }

    fun dismissEqImportError() {
        _uiState.update { it.copy(eqImportError = null) }
    }

    fun openEqExportPicker(preset: EqPreset) {
        _uiState.update { it.copy(eqExportTarget = preset) }
    }

    fun openEqExportPickerForCurrent() {
        val eq = _uiState.value.equalizerState
        val activePreset = _uiState.value.eqPresets.find { it.id == eq.activePresetId }
        val exportPreset = activePreset?.copy(
            mode = eq.mode,
            preampDb = eq.preampDb,
            graphicBands10 = eq.normalizedBands10,
            parametricFilters = eq.parametricFilters,
        ) ?: EqPreset(
            id = "current",
            name = eq.activePresetName?.takeIf { it.isNotBlank() && it != "Modified" } ?: "Azureus_EQ",
            category = EqPresetCategory.CUSTOM,
            mode = eq.mode,
            preampDb = eq.preampDb,
            graphicBands10 = eq.normalizedBands10,
            parametricFilters = eq.parametricFilters,
            sourceApp = "Azureus",
        )
        _uiState.update { it.copy(eqExportTarget = exportPreset) }
    }

    fun dismissEqExportPicker() {
        _uiState.update { it.copy(eqExportTarget = null) }
    }

    fun prepareEqExport(format: EqExportFormat): String? {
        val preset = _uiState.value.eqExportTarget ?: return null
        val content = UniversalEqExporter.export(preset, format)
        val suggested = UniversalEqExporter.suggestedFileName(preset, format)
        _uiState.update {
            it.copy(
                eqExportTarget = null,
                pendingEqExportPayload = content to format,
            )
        }
        return suggested
    }

    fun consumePendingEqExportPayload(): String? {
        val content = _uiState.value.pendingEqExportPayload?.first
        _uiState.update { it.copy(pendingEqExportPayload = null) }
        return content
    }

    fun notifyEqStatus(message: String) {
        _uiState.update { it.copy(eqStatusMessage = message) }
    }

    fun clearEqStatusMessage() {
        _uiState.update { it.copy(eqStatusMessage = null) }
    }

    // Discord Rich Presence (Social SDK 1.10+ Android RPC)
    private fun updateDiscordConfig(transform: (DiscordConfig) -> DiscordConfig) {
        hasUserModifiedDiscord = true
        val updated = transform(_uiState.value.discordConfig)
        _uiState.update { it.copy(discordConfig = updated) }
        PlaybackEngineBridge.requestApplyDiscordConfig(updated)
        playbackPreferences?.let { prefs ->
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    prefs.saveDiscordConfig(updated)
                } catch (_: Throwable) {
                    // Best-effort persistence
                }
            }
        }
    }

    fun setDiscordEnabled(enabled: Boolean) {
        updateDiscordConfig { it.copy(enabled = enabled) }
    }

    fun updateDiscordApplicationId(rawId: String) {
        val sanitized = rawId.filter { it.isDigit() }.take(20)
        updateDiscordConfig {
            it.copy(
                applicationId = sanitized.ifEmpty { DiscordConfig.DEFAULT_APPLICATION_ID }
            )
        }
    }

    fun setDiscordIncludeAlbum(include: Boolean) {
        updateDiscordConfig { it.copy(includeAlbumName = include) }
    }

    fun setDiscordShowElapsed(show: Boolean) {
        updateDiscordConfig { it.copy(showElapsedTime = show) }
    }

    fun testDiscordConnection() {
        PlaybackEngineBridge.requestDiscordTestConnection()
    }

    fun clearDiscordPresence() {
        PlaybackEngineBridge.requestDiscordClearPresence()
        _uiState.update { it.copy(eqStatusMessage = "Discord status cleared.") }
    }

    override fun onCleared() {
        playbackController.release()
        super.onCleared()
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val appContext = context.applicationContext
            val db = AzureusDatabase.getInstance(appContext)
            val scanner = MusicScanner(
                context = appContext,
                trackDao = db.trackDao(),
                folderDao = db.scannedFolderDao(),
            )
            val repo = RoomMusicRepository(
                trackDao = db.trackDao(),
                playlistDao = db.playlistDao(),
                folderDao = db.scannedFolderDao(),
                scanner = scanner,
                unknownArtistLabel = appContext.getString(R.string.library_unknown_artist),
                unknownAlbumLabel = appContext.getString(R.string.library_unknown_album),
                favoritesPlaylistTitle = appContext.getString(R.string.playlist_favorites_name),
                favoritesPlaylistSubtitle = appContext.getString(R.string.playlist_favorites_subtitle),
            )
            val prefs = PlaybackPreferences(appContext)
            val eqRepo = EqPresetRepository(db.eqPresetDao())
            val controller = Media3PlaybackController(appContext, preferences = prefs)
            return AzureusViewModel(
                repository = repo,
                playbackController = controller,
                eqPresetRepository = eqRepo,
                playbackPreferences = prefs,
            ) as T
        }
    }

    private data class LibrarySnapshot(
        val tracks: List<Track>,
        val albums: List<Album>,
        val artists: List<Artist>,
        val genres: List<Genre>,
        val folders: List<FolderItem>,
    )

    private data class HomePlaybackSnapshot(
        val recentlyPlayed: List<Track>,
        val recentlyAddedAlbums: List<Album>,
        val mostPlayed: List<Track>,
        val playback: com.example.domain.playback.PlaybackState,
    )
}
