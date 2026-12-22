package com.example.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.Album
import com.example.domain.model.Artist
import com.example.domain.model.ArtworkSpec
import com.example.domain.model.FolderItem
import com.example.domain.model.Genre
import com.example.domain.model.Playlist
import com.example.domain.model.Track
import com.example.domain.model.TrackSortOption
import com.example.ui.components.AlbumArtwork
import com.example.ui.components.SongRow
import com.example.ui.state.AzureusUiState
import com.example.ui.state.LibraryCategory
import com.example.ui.state.LibraryDrillDown
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceHairline
import com.example.ui.theme.TextTertiary
import com.example.ui.util.formatAlbumDuration
import java.util.Locale

@Composable
fun LibraryDetailHost(
    drillDown: LibraryDrillDown,
    uiState: AzureusUiState,
    tracksForAlbum: (String) -> List<Track>,
    tracksForArtist: (String) -> List<Track>,
    tracksForGenre: (String) -> List<Track>,
    tracksForPlaylist: (String) -> List<Track>,
    tracksForFolder: (String) -> List<Track>,
    onBack: () -> Unit,
    onAlbumClick: (Album) -> Unit,
    onArtistClick: (Artist) -> Unit,
    onGenreClick: (Genre) -> Unit,
    onPlaylistClick: (Playlist) -> Unit,
    onFolderClick: (FolderItem) -> Unit,
    onTrackClick: (Track, List<Track>, String) -> Unit,
    onPlayQueue: (List<Track>, String, Boolean) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSortOptionChange: (TrackSortOption) -> Unit,
    onCreatePlaylist: (String, String) -> Unit,
    onRenamePlaylist: (String, String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onAddTracksToPlaylist: (String, List<String>) -> Unit,
    onRemoveTrackFromPlaylist: (String, String) -> Unit,
    onMoveTrackInPlaylist: (String, Int, Int) -> Unit,
    bottomContentPadding: Dp,
    onPlayNext: (Track) -> Unit = {},
    onAddToQueue: (Track) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    when (drillDown) {
        is LibraryDrillDown.Category -> when (drillDown.category) {
            LibraryCategory.SONGS -> SongsListScreen(
                tracks = uiState.tracks,
                sortOption = uiState.sortOption,
                onSortOptionChange = onSortOptionChange,
                currentTrackId = uiState.playback.currentTrack?.id,
                isPlaying = uiState.playback.isPlaying,
                onBack = onBack,
                onTrackClick = onTrackClick,
                onPlayAll = { list, shuffle -> onPlayQueue(list, "All Songs", shuffle) },
                onToggleFavorite = onToggleFavorite,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                bottomContentPadding = bottomContentPadding,
                modifier = modifier,
            )

            LibraryCategory.ALBUMS -> AlbumsGridScreen(
                albums = uiState.albums,
                onBack = onBack,
                onAlbumClick = onAlbumClick,
                bottomContentPadding = bottomContentPadding,
                modifier = modifier,
            )

            LibraryCategory.ARTISTS -> ArtistsListScreen(
                artists = uiState.artists,
                onBack = onBack,
                onArtistClick = onArtistClick,
                bottomContentPadding = bottomContentPadding,
                modifier = modifier,
            )

            LibraryCategory.GENRES -> GenresListScreen(
                genres = uiState.genres,
                onBack = onBack,
                onGenreClick = onGenreClick,
                bottomContentPadding = bottomContentPadding,
                modifier = modifier,
            )

            LibraryCategory.FOLDERS -> FoldersListScreen(
                folders = uiState.folders,
                onBack = onBack,
                onFolderClick = onFolderClick,
                bottomContentPadding = bottomContentPadding,
                modifier = modifier,
            )

            LibraryCategory.PLAYLISTS -> PlaylistsListScreen(
                playlists = uiState.playlists,
                onBack = onBack,
                onPlaylistClick = onPlaylistClick,
                onCreatePlaylist = onCreatePlaylist,
                bottomContentPadding = bottomContentPadding,
                modifier = modifier,
            )
        }

        is LibraryDrillDown.AlbumDetail -> {
            val album = drillDown.album
            val albumTracks = tracksForAlbum(album.id)
            val subtitle = buildList {
                add(album.artistName)
                album.year?.let { add(it.toString()) }
                add(formatAlbumDuration(album.totalDurationMs))
            }.joinToString(" • ")
            CollectionDetailScreen(
                title = album.title,
                subtitle = subtitle,
                badge = album.formatLabel,
                artwork = album.artwork,
                tracks = albumTracks,
                currentTrackId = uiState.playback.currentTrack?.id,
                isPlaying = uiState.playback.isPlaying,
                showRowArtwork = false,
                onBack = onBack,
                onTrackClick = { track -> onTrackClick(track, albumTracks, album.title) },
                onPlayAll = { shuffle -> onPlayQueue(albumTracks, album.title, shuffle) },
                onToggleFavorite = onToggleFavorite,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                bottomContentPadding = bottomContentPadding,
                modifier = modifier,
            )
        }

        is LibraryDrillDown.ArtistDetail -> {
            val artist = drillDown.artist
            val artistTracks = tracksForArtist(artist.id)
            CollectionDetailScreen(
                title = artist.name,
                subtitle = stringResource(R.string.library_tracks_count, artistTracks.size),
                badge = artist.genre,
                artwork = artist.artwork,
                circularArtwork = true,
                tracks = artistTracks,
                currentTrackId = uiState.playback.currentTrack?.id,
                isPlaying = uiState.playback.isPlaying,
                onBack = onBack,
                onTrackClick = { track -> onTrackClick(track, artistTracks, artist.name) },
                onPlayAll = { shuffle -> onPlayQueue(artistTracks, artist.name, shuffle) },
                onToggleFavorite = onToggleFavorite,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                bottomContentPadding = bottomContentPadding,
                modifier = modifier,
            )
        }

        is LibraryDrillDown.GenreDetail -> {
            val genre = drillDown.genre
            val genreTracks = tracksForGenre(genre.id)
            CollectionDetailScreen(
                title = genre.name,
                subtitle = stringResource(R.string.library_tracks_count, genreTracks.size),
                badge = null,
                artwork = genre.artwork,
                tracks = genreTracks,
                currentTrackId = uiState.playback.currentTrack?.id,
                isPlaying = uiState.playback.isPlaying,
                onBack = onBack,
                onTrackClick = { track -> onTrackClick(track, genreTracks, genre.name) },
                onPlayAll = { shuffle -> onPlayQueue(genreTracks, genre.name, shuffle) },
                onToggleFavorite = onToggleFavorite,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                bottomContentPadding = bottomContentPadding,
                modifier = modifier,
            )
        }

        is LibraryDrillDown.PlaylistDetail -> {
            val playlist = uiState.playlists.find { it.id == drillDown.playlist.id } ?: drillDown.playlist
            val playlistTracks = tracksForPlaylist(playlist.id)
            PlaylistDetailScreen(
                playlist = playlist,
                tracks = playlistTracks,
                allLibraryTracks = uiState.tracks,
                currentTrackId = uiState.playback.currentTrack?.id,
                isPlaying = uiState.playback.isPlaying,
                onBack = onBack,
                onTrackClick = { track -> onTrackClick(track, playlistTracks, playlist.title) },
                onPlayAll = { shuffle -> onPlayQueue(playlistTracks, playlist.title, shuffle) },
                onRenamePlaylist = { name, desc -> onRenamePlaylist(playlist.id, name, desc) },
                onDeletePlaylist = { onDeletePlaylist(playlist.id) },
                onAddTracks = { ids -> onAddTracksToPlaylist(playlist.id, ids) },
                onRemoveTrack = { trackId -> onRemoveTrackFromPlaylist(playlist.id, trackId) },
                onMoveTrack = { from, to -> onMoveTrackInPlaylist(playlist.id, from, to) },
                bottomContentPadding = bottomContentPadding,
                modifier = modifier,
            )
        }

        is LibraryDrillDown.FolderDetail -> {
            val folder = drillDown.folder
            val folderTracks = tracksForFolder(folder.path)
            CollectionDetailScreen(
                title = folder.name,
                subtitle = folder.path,
                badge = folder.formatSummary,
                artwork = folder.previewArtwork,
                tracks = folderTracks,
                currentTrackId = uiState.playback.currentTrack?.id,
                isPlaying = uiState.playback.isPlaying,
                onBack = onBack,
                onTrackClick = { track -> onTrackClick(track, folderTracks, folder.name) },
                onPlayAll = { shuffle -> onPlayQueue(folderTracks, folder.name, shuffle) },
                onToggleFavorite = onToggleFavorite,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                bottomContentPadding = bottomContentPadding,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun SubScreenTopBar(
    title: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("subscreen_back")) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
fun PlayShuffleActionRow(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(
            onClick = onPlay,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            contentPadding = PaddingValues(vertical = 12.dp),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("action_play_all"),
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.library_play_all), style = MaterialTheme.typography.labelLarge)
        }

        Button(
            onClick = onShuffle,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = SurfaceCard,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
            contentPadding = PaddingValues(vertical = 12.dp),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .border(0.75.dp, SurfaceBorderStrong.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                .testTag("action_shuffle_all"),
        ) {
            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.library_shuffle_all), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun SongsListScreen(
    tracks: List<Track>,
    sortOption: TrackSortOption,
    onSortOptionChange: (TrackSortOption) -> Unit,
    currentTrackId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onTrackClick: (Track, List<Track>, String) -> Unit,
    onPlayAll: (List<Track>, Boolean) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    var showSortMenu by remember { mutableStateOf(false) }
    val sortedTracks = remember(tracks, sortOption) { sortTracks(tracks, sortOption) }
    val label = stringResource(R.string.library_songs)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomContentPadding),
    ) {
        item {
            SubScreenTopBar(
                title = label,
                onBack = onBack,
                trailing = {
                    Box {
                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("songs_sort_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = stringResource(R.string.library_sort_by),
                                tint = SapphireBlue,
                            )
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                            containerColor = SurfaceCard,
                        ) {
                            TrackSortOption.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = option.label,
                                            color = if (option == sortOption) SapphireBlue else MaterialTheme.colorScheme.onSurface,
                                        )
                                    },
                                    trailingIcon = if (option == sortOption) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null, tint = SapphireBlue, modifier = Modifier.size(18.dp)) }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        onSortOptionChange(option)
                                        showSortMenu = false
                                    },
                                )
                            }
                        }
                    }
                },
            )
            Text(
                text = "Sorted by ${sortOption.label}",
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            if (sortedTracks.isNotEmpty()) {
                PlayShuffleActionRow(
                    onPlay = { onPlayAll(sortedTracks, false) },
                    onShuffle = { onPlayAll(sortedTracks, true) },
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
        itemsIndexed(sortedTracks, key = { _, track -> track.id }) { index, track ->
            SongRow(
                track = track,
                isCurrentTrack = track.id == currentTrackId,
                isPlaying = isPlaying,
                onClick = { onTrackClick(track, sortedTracks, label) },
                onToggleFavorite = { onToggleFavorite(track.id) },
                onPlayNext = { onPlayNext(track) },
                onAddToQueue = { onAddToQueue(track) },
                showDivider = index < sortedTracks.lastIndex,
            )
        }
    }
}

fun sortTracks(tracks: List<Track>, option: TrackSortOption): List<Track> = when (option) {
    TrackSortOption.TITLE_ASC -> tracks.sortedBy { it.title.lowercase(Locale.ROOT) }
    TrackSortOption.TITLE_DESC -> tracks.sortedByDescending { it.title.lowercase(Locale.ROOT) }
    TrackSortOption.RECENTLY_ADDED -> tracks.sortedByDescending { it.dateAddedSeconds }
    TrackSortOption.OLDEST_ADDED -> tracks.sortedBy { it.dateAddedSeconds }
    TrackSortOption.DURATION -> tracks.sortedByDescending { it.durationMs }
    TrackSortOption.ARTIST -> tracks.sortedWith(compareBy({ it.artistName.lowercase(Locale.ROOT) }, { it.title.lowercase(Locale.ROOT) }))
    TrackSortOption.ALBUM -> tracks.sortedWith(compareBy({ it.albumTitle.lowercase(Locale.ROOT) }, { it.trackNumber ?: Int.MAX_VALUE }))
}

@Composable
private fun AlbumsGridScreen(
    albums: List<Album>,
    onBack: () -> Unit,
    onAlbumClick: (Album) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val rows = albums.chunked(2)
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomContentPadding),
    ) {
        item {
            SubScreenTopBar(title = stringResource(R.string.library_albums), onBack = onBack)
            Spacer(modifier = Modifier.height(12.dp))
        }
        items(rows.size, key = { "albums_row_$it" }) { idx ->
            val pair = rows[idx]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                pair.forEach { album ->
                    GridAlbumTile(album = album, onClick = { onAlbumClick(album) }, modifier = Modifier.weight(1f))
                }
                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ArtistsListScreen(
    artists: List<Artist>,
    onBack: () -> Unit,
    onArtistClick: (Artist) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomContentPadding),
    ) {
        item {
            SubScreenTopBar(title = stringResource(R.string.library_artists), onBack = onBack)
            Spacer(modifier = Modifier.height(8.dp))
        }
        itemsIndexed(artists, key = { _, artist -> artist.id }) { idx, artist ->
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onArtistClick(artist) }
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .testTag("artist_row_${artist.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AlbumArtwork(
                        artwork = artist.artwork,
                        contentDescription = stringResource(R.string.cd_artist_avatar, artist.name),
                        cornerRadius = 28.dp,
                        modifier = Modifier.size(56.dp),
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(artist.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            stringResource(R.string.library_albums_count, artist.albumCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(20.dp))
                }
                if (idx < artists.lastIndex) {
                    HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline, modifier = Modifier.padding(start = 90.dp, end = 20.dp))
                }
            }
        }
    }
}

@Composable
private fun GenresListScreen(
    genres: List<Genre>,
    onBack: () -> Unit,
    onGenreClick: (Genre) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomContentPadding),
    ) {
        item {
            SubScreenTopBar(title = stringResource(R.string.library_genres), onBack = onBack)
            Spacer(modifier = Modifier.height(8.dp))
        }
        itemsIndexed(genres, key = { _, genre -> genre.id }) { idx, genre ->
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onGenreClick(genre) }
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                        .testTag("genre_row_${genre.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceCard)
                            .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Category, contentDescription = null, tint = SapphireBlue, modifier = Modifier.size(22.dp))
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(genre.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            stringResource(R.string.library_tracks_count, genre.trackCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(20.dp))
                }
                if (idx < genres.lastIndex) {
                    HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline, modifier = Modifier.padding(start = 82.dp, end = 20.dp))
                }
            }
        }
    }
}

@Composable
private fun FoldersListScreen(
    folders: List<FolderItem>,
    onBack: () -> Unit,
    onFolderClick: (FolderItem) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomContentPadding),
    ) {
        item {
            SubScreenTopBar(title = stringResource(R.string.library_folders), onBack = onBack)
            Spacer(modifier = Modifier.height(8.dp))
        }
        itemsIndexed(folders, key = { _, folder -> folder.id }) { idx, folder ->
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onFolderClick(folder) }
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                        .testTag("folder_row_${folder.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceCard)
                            .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = SapphireBlue, modifier = Modifier.size(24.dp))
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(folder.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            folder.path,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.library_tracks_count, folder.trackCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                    )
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(20.dp))
                }
                if (idx < folders.lastIndex) {
                    HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline, modifier = Modifier.padding(start = 82.dp, end = 20.dp))
                }
            }
        }
    }
}

@Composable
private fun CollectionDetailScreen(
    title: String,
    subtitle: String,
    badge: String?,
    artwork: ArtworkSpec,
    tracks: List<Track>,
    currentTrackId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onTrackClick: (Track) -> Unit,
    onPlayAll: (Boolean) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    circularArtwork: Boolean = false,
    showRowArtwork: Boolean = true,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomContentPadding),
    ) {
        item {
            SubScreenTopBar(title = "", onBack = onBack)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AlbumArtwork(
                    artwork = artwork,
                    contentDescription = stringResource(R.string.cd_album_art, title),
                    cornerRadius = if (circularArtwork) 110.dp else 16.dp,
                    modifier = Modifier.size(216.dp),
                )
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (!badge.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .background(SurfaceCard, RoundedCornerShape(6.dp))
                            .border(0.5.dp, SurfaceBorderStrong, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = badge.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = SapphireBlue,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(22.dp))
            if (tracks.isNotEmpty()) {
                PlayShuffleActionRow(onPlay = { onPlayAll(false) }, onShuffle = { onPlayAll(true) })
                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline, modifier = Modifier.padding(horizontal = 20.dp))
            }
        }

        itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
            SongRow(
                track = track,
                rankNumber = if (!showRowArtwork) track.trackNumber else null,
                isCurrentTrack = track.id == currentTrackId,
                isPlaying = isPlaying,
                onClick = { onTrackClick(track) },
                onToggleFavorite = { onToggleFavorite(track.id) },
                onPlayNext = { onPlayNext(track) },
                onAddToQueue = { onAddToQueue(track) },
                showArtwork = showRowArtwork,
                showDivider = index < tracks.lastIndex,
            )
        }
    }
}
