package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AzureusDatabase
import com.example.data.lyrics.LrcParser
import com.example.data.lyrics.LyricsRepository
import com.example.domain.model.LyricsDocument
import com.example.domain.model.LyricsLoadState
import com.example.domain.model.LyricsSearchQuery
import com.example.domain.model.LyricsSearchResult
import com.example.domain.model.LyricsSyncEngine
import com.example.domain.model.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LyricsScreenUiState(
    val trackId: String? = null,
    val loadState: LyricsLoadState = LyricsLoadState.Idle,
    val offsetMs: Long = 0L,
    val showTranslations: Boolean = true,
    val autoScrollEnabled: Boolean = true,
    val isFullscreen: Boolean = false,
    val showArtworkBackground: Boolean = true,
    val isSearchSheetOpen: Boolean = false,
    val isOffsetSheetOpen: Boolean = false,
    val isEditorOpen: Boolean = false,
    val isSearching: Boolean = false,
    val searchResults: List<LyricsSearchResult> = emptyList(),
    val searchError: String? = null,
    val searchQuery: LyricsSearchQuery = LyricsSearchQuery(),
    val statusMessage: String? = null,
    val availableProviderNames: List<String> = emptyList(),
) {
    val activeDocument: LyricsDocument?
        get() = (loadState as? LyricsLoadState.Loaded)?.document
}

/**
 * Coordinates the Lyrics Engine with Azureus's existing Media3 [PlaybackState]
 * without introducing a second playback timer.
 *
 * Track changes cancel previous in-flight resolution jobs so stale results
 * can never overwrite the currently playing song.
 */
class LyricsViewModel(
    private val repository: LyricsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        LyricsScreenUiState(
            availableProviderNames = repository.availableProviders.map { it.displayName }
        )
    )
    val uiState: StateFlow<LyricsScreenUiState> = _uiState.asStateFlow()

    private var activeTrack: Track? = null
    private var hasObservedOffset: Boolean = false
    private var resolveJob: Job? = null
    private var observeLyricsJob: Job? = null
    private var observeOffsetJob: Job? = null
    private var searchJob: Job? = null

    fun onTrackChanged(track: Track?) {
        val newId = track?.id
        if (newId == activeTrack?.id && newId != null) {
            return
        }
        activeTrack = track
        hasObservedOffset = false
        resolveJob?.cancel()
        observeLyricsJob?.cancel()
        observeOffsetJob?.cancel()

        if (track == null) {
            _uiState.update {
                it.copy(
                    trackId = null,
                    loadState = LyricsLoadState.Idle,
                    offsetMs = 0L,
                    searchResults = emptyList(),
                    searchError = null,
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                trackId = track.id,
                loadState = LyricsLoadState.Loading,
                offsetMs = 0L,
                searchResults = emptyList(),
                searchError = null,
                searchQuery = LyricsSearchQuery(
                    title = track.title,
                    artist = track.artistName.takeUnless { a -> a.equals("Unknown Artist", ignoreCase = true) }.orEmpty(),
                    album = track.albumTitle.takeUnless { a -> a.equals("Unknown Album", ignoreCase = true) }.orEmpty(),
                    durationSec = if (track.durationMs > 0L) track.durationMs / 1000.0 else null,
                ),
            )
        }

        // Reactive Room observers keep edits, imports, and offsets instantly synchronized
        observeOffsetJob = viewModelScope.launch {
            repository.observeOffsetForTrack(track.id).collect { offset ->
                if (_uiState.value.trackId == track.id) {
                    hasObservedOffset = true
                    _uiState.update { current ->
                        val updatedLoad = when (val state = current.loadState) {
                            is LyricsLoadState.Loaded -> LyricsLoadState.Loaded(state.document.copy(offsetMs = offset))
                            else -> state
                        }
                        current.copy(offsetMs = offset, loadState = updatedLoad)
                    }
                }
            }
        }
        observeLyricsJob = viewModelScope.launch {
            repository.observeLyricsForTrack(track.id).collect { doc ->
                if (_uiState.value.trackId != track.id) return@collect
                if (doc != null) {
                    val effectiveOffset = if (hasObservedOffset) _uiState.value.offsetMs else doc.offsetMs
                    _uiState.update {
                        it.copy(
                            loadState = LyricsLoadState.Loaded(doc.copy(offsetMs = effectiveOffset)),
                            offsetMs = effectiveOffset,
                        )
                    }
                }
            }
        }

        resolveCurrentTrack(forceRefresh = false, allowOnline = true)
    }

    fun refreshLyrics() {
        resolveCurrentTrack(forceRefresh = true, allowOnline = true)
    }

    private fun resolveCurrentTrack(forceRefresh: Boolean, allowOnline: Boolean) {
        val track = activeTrack ?: return
        resolveJob?.cancel()
        if (forceRefresh) {
            _uiState.update { it.copy(loadState = LyricsLoadState.Loading) }
        }
        resolveJob = viewModelScope.launch {
            try {
                val doc = repository.resolveForTrack(
                    track = track,
                    allowOnlineLookup = allowOnline,
                    forceRefresh = forceRefresh,
                )
                if (_uiState.value.trackId != track.id) return@launch
                if (doc != null) {
                    val effectiveOffset = if (hasObservedOffset) _uiState.value.offsetMs else doc.offsetMs
                    _uiState.update {
                        it.copy(
                            loadState = LyricsLoadState.Loaded(doc.copy(offsetMs = effectiveOffset)),
                            offsetMs = effectiveOffset,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(loadState = LyricsLoadState.Empty())
                    }
                }
            } catch (err: Throwable) {
                if (_uiState.value.trackId != track.id) return@launch
                _uiState.update {
                    it.copy(
                        loadState = LyricsLoadState.Error(
                            err.message ?: "Unable to load lyrics for this track."
                        )
                    )
                }
            }
        }
    }

    fun setOffsetMs(offsetMs: Long) {
        val trackId = _uiState.value.trackId ?: return
        val clamped = LyricsSyncEngine.clampOffset(offsetMs)
        hasObservedOffset = true
        _uiState.update { current ->
            val updatedLoad = when (val state = current.loadState) {
                is LyricsLoadState.Loaded -> LyricsLoadState.Loaded(state.document.copy(offsetMs = clamped))
                else -> state
            }
            current.copy(offsetMs = clamped, loadState = updatedLoad)
        }
        viewModelScope.launch {
            try {
                repository.setOffsetForTrack(trackId, clamped)
            } catch (_: Throwable) {
                // Keep UI responsive
            }
        }
    }

    fun nudgeOffsetMs(deltaMs: Long) {
        setOffsetMs(_uiState.value.offsetMs + deltaMs)
    }

    fun resetOffset() {
        setOffsetMs(0L)
    }

    fun toggleTranslations() {
        _uiState.update { it.copy(showTranslations = !it.showTranslations) }
    }

    fun setAutoScrollEnabled(enabled: Boolean) {
        _uiState.update { it.copy(autoScrollEnabled = enabled) }
    }

    fun toggleFullscreen() {
        _uiState.update { it.copy(isFullscreen = !it.isFullscreen) }
    }

    fun exitFullscreen() {
        _uiState.update { it.copy(isFullscreen = false) }
    }

    fun toggleArtworkBackground() {
        _uiState.update { it.copy(showArtworkBackground = !it.showArtworkBackground) }
    }

    fun openOffsetSheet() {
        _uiState.update { it.copy(isOffsetSheetOpen = true) }
    }

    fun closeOffsetSheet() {
        _uiState.update { it.copy(isOffsetSheetOpen = false) }
    }

    fun openSearchSheet() {
        val track = activeTrack
        _uiState.update { current ->
            val seed = if (track != null && !current.searchQuery.hasCriteria) {
                LyricsSearchQuery(
                    title = track.title,
                    artist = track.artistName.takeUnless { a -> a.equals("Unknown Artist", ignoreCase = true) }.orEmpty(),
                    album = track.albumTitle.takeUnless { a -> a.equals("Unknown Album", ignoreCase = true) }.orEmpty(),
                    durationSec = if (track.durationMs > 0L) track.durationMs / 1000.0 else null,
                )
            } else {
                current.searchQuery
            }
            current.copy(isSearchSheetOpen = true, searchQuery = seed, searchError = null)
        }
    }

    fun closeSearchSheet() {
        _uiState.update { it.copy(isSearchSheetOpen = false) }
    }

    fun openEditor() {
        _uiState.update { it.copy(isEditorOpen = true) }
    }

    fun closeEditor() {
        _uiState.update { it.copy(isEditorOpen = false) }
    }

    fun updateSearchQuery(title: String, artist: String, album: String) {
        val track = activeTrack
        _uiState.update {
            it.copy(
                searchQuery = LyricsSearchQuery(
                    title = title,
                    artist = artist,
                    album = album,
                    durationSec = if (track != null && track.durationMs > 0L) track.durationMs / 1000.0 else null,
                )
            )
        }
    }

    fun runSearch(forceNetwork: Boolean = false) {
        val query = _uiState.value.searchQuery
        if (!query.hasCriteria) {
            _uiState.update { it.copy(searchError = "Enter a track title, artist, or album to search.") }
            return
        }
        searchJob?.cancel()
        _uiState.update { it.copy(isSearching = true, searchError = null) }
        searchJob = viewModelScope.launch {
            val result = repository.searchProviders(query, forceNetwork = forceNetwork)
            if (result.isSuccess) {
                val list = result.getOrDefault(emptyList())
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        searchResults = list,
                        searchError = if (list.isEmpty()) "No matching lyrics found." else null,
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        searchError = result.exceptionOrNull()?.message ?: "Lyrics search failed.",
                    )
                }
            }
        }
    }

    fun applySearchResult(result: LyricsSearchResult) {
        val trackId = _uiState.value.trackId ?: return
        viewModelScope.launch {
            try {
                val doc = repository.applySearchResult(trackId, result)
                _uiState.update {
                    it.copy(
                        loadState = LyricsLoadState.Loaded(doc),
                        offsetMs = doc.offsetMs,
                        isSearchSheetOpen = false,
                        statusMessage = "Lyrics applied from ${result.providerName} and cached offline.",
                    )
                }
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(statusMessage = err.message ?: "Failed to save lyrics.")
                }
            }
        }
    }

    fun saveManualLyrics(
        rawText: String,
        language: String?,
        isInstrumental: Boolean,
    ) {
        val track = activeTrack ?: return
        viewModelScope.launch {
            try {
                val doc = repository.saveManualLyrics(
                    trackId = track.id,
                    rawText = rawText,
                    language = language,
                    isInstrumental = isInstrumental,
                    title = track.title,
                    artist = track.artistName,
                    album = track.albumTitle,
                )
                _uiState.update {
                    it.copy(
                        loadState = LyricsLoadState.Loaded(doc),
                        isEditorOpen = false,
                        statusMessage = if (isInstrumental) "Track marked as instrumental." else "Custom lyrics saved.",
                    )
                }
            } catch (err: Throwable) {
                _uiState.update { it.copy(statusMessage = err.message ?: "Failed to save custom lyrics.") }
            }
        }
    }

    fun importLyricsFromBytes(bytes: ByteArray, displayName: String?) {
        val trackId = _uiState.value.trackId ?: return
        viewModelScope.launch {
            val res = repository.importLyricsFromBytes(trackId, bytes, displayName)
            if (res.isSuccess) {
                val doc = res.getOrThrow()
                _uiState.update {
                    it.copy(
                        loadState = LyricsLoadState.Loaded(doc),
                        offsetMs = doc.offsetMs,
                        isEditorOpen = false,
                        statusMessage = "Imported ${displayName ?: "lyrics file"} (${doc.syncType.label}).",
                    )
                }
            } else {
                _uiState.update {
                    it.copy(statusMessage = res.exceptionOrNull()?.message ?: "Failed to import lyrics file.")
                }
            }
        }
    }

    fun deleteManualLyrics() {
        val track = activeTrack ?: return
        viewModelScope.launch {
            try {
                repository.deleteManualLyrics(track.id)
                _uiState.update { it.copy(statusMessage = "Custom lyrics deleted.", isEditorOpen = false) }
                // Re-resolve local/embedded/cached fallback after removing manual override
                resolveCurrentTrack(forceRefresh = false, allowOnline = false)
            } catch (err: Throwable) {
                _uiState.update { it.copy(statusMessage = err.message ?: "Unable to delete custom lyrics.") }
            }
        }
    }

    fun initialEditorText(): String {
        val doc = _uiState.value.activeDocument ?: return ""
        return when {
            !doc.rawContent.isNullOrBlank() -> doc.rawContent
            doc.isSynced -> LrcParser.formatToLrc(doc)
            else -> doc.plainText
        }
    }

    fun notifyStatus(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val appContext = context.applicationContext
            val db = AzureusDatabase.getInstance(appContext)
            val repo = LyricsRepository(
                context = appContext,
                lyricsDao = db.lyricsDao(),
                scannedFolderDao = db.scannedFolderDao(),
            )
            return LyricsViewModel(repo) as T
        }
    }
}
