package com.example.ui.state

import com.example.domain.model.Album
import com.example.domain.model.Artist
import com.example.domain.model.AudioQualityTier
import com.example.domain.model.DiscordConfig
import com.example.domain.model.DiscordRuntimeState
import com.example.domain.model.EqExportFormat
import com.example.domain.model.EqImportPreview
import com.example.domain.model.EqImportResult
import com.example.domain.model.EqPreset
import com.example.domain.model.EqualizerState
import com.example.domain.model.FolderItem
import com.example.domain.model.Genre
import com.example.domain.model.Playlist
import com.example.domain.model.ScanProgress
import com.example.domain.model.ScannedFolder
import com.example.domain.model.Track
import com.example.domain.model.TrackSortOption
import com.example.domain.playback.PlaybackState
import com.example.ui.theme.SurfaceStyle

sealed interface LibraryDrillDown {
    data class Category(val category: LibraryCategory) : LibraryDrillDown
    data class AlbumDetail(val album: Album) : LibraryDrillDown
    data class ArtistDetail(val artist: Artist) : LibraryDrillDown
    data class GenreDetail(val genre: Genre) : LibraryDrillDown
    data class PlaylistDetail(val playlist: Playlist) : LibraryDrillDown
    data class FolderDetail(val folder: FolderItem) : LibraryDrillDown
}

data class AzureusUiState(
    val selectedTab: MainDestination = MainDestination.HOME,
    val isNowPlayingExpanded: Boolean = false,
    val isScannerSheetOpen: Boolean = false,
    val activeSettingsSheet: SettingsDetailSheet? = null,
    val libraryBackStack: List<LibraryDrillDown> = emptyList(),
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val sortOption: TrackSortOption = TrackSortOption.RECENTLY_ADDED,
    val permissionDenied: Boolean = false,
    val tracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val genres: List<Genre> = emptyList(),
    val folders: List<FolderItem> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val scannedFolders: List<ScannedFolder> = emptyList(),
    val scanProgress: ScanProgress = ScanProgress(),
    val recentlyPlayed: List<Track> = emptyList(),
    val recentlyAddedAlbums: List<Album> = emptyList(),
    val mostPlayed: List<Track> = emptyList(),
    val playback: PlaybackState = PlaybackState(),
    val selectedAudioQuality: AudioQualityTier = AudioQualityTier.HI_RES_LOSSLESS,
    val surfaceStyle: SurfaceStyle = SurfaceStyle.PURE_AMOLED,
    val showFormatBadges: Boolean = true,
    // Step 05/06 Equalizer & Universal Import/Export
    val equalizerState: EqualizerState = EqualizerState(),
    val eqPresets: List<EqPreset> = emptyList(),
    val pendingEqImportPreview: EqImportPreview? = null,
    val eqImportError: EqImportResult.Error? = null,
    val eqExportTarget: EqPreset? = null,
    val pendingEqExportPayload: Pair<String, EqExportFormat>? = null,
    val eqStatusMessage: String? = null,
    // Discord Rich Presence (Social SDK 1.10+ Android RPC)
    val discordConfig: DiscordConfig = DiscordConfig(),
    val discordRuntimeState: DiscordRuntimeState = DiscordRuntimeState(),
)
