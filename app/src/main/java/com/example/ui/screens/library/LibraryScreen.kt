package com.example.ui.screens.library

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.Album
import com.example.domain.model.Artist
import com.example.domain.model.Genre
import com.example.domain.model.Track
import com.example.ui.components.AlbumArtwork
import com.example.ui.components.LibraryEmptyState
import com.example.ui.components.SectionHeader
import com.example.ui.components.SongRow
import com.example.ui.state.AzureusUiState
import com.example.ui.state.LibraryCategory
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceHairline
import com.example.ui.theme.TextTertiary

@Composable
fun LibraryScreen(
    uiState: AzureusUiState,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onOpenCategory: (LibraryCategory) -> Unit,
    onAlbumClick: (Album) -> Unit,
    onArtistClick: (Artist) -> Unit,
    onGenreClick: (Genre) -> Unit,
    onTrackClick: (Track, List<Track>, String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenScanner: () -> Unit,
    onScanMusic: () -> Unit,
    onAddFolder: () -> Unit,
    onImportFiles: () -> Unit,
    bottomContentPadding: Dp,
    onPlayNext: (Track) -> Unit = {},
    onAddToQueue: (Track) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val query = uiState.searchQuery.trim()
    val filteredTracks = remember(query, uiState.tracks) {
        if (query.isEmpty()) emptyList()
        else uiState.tracks.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.artistName.contains(query, ignoreCase = true) ||
                it.albumTitle.contains(query, ignoreCase = true) ||
                (it.genre?.contains(query, ignoreCase = true) == true)
        }
    }
    val filteredAlbums = remember(query, uiState.albums) {
        if (query.isEmpty()) emptyList()
        else uiState.albums.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.artistName.contains(query, ignoreCase = true) ||
                (it.genre?.contains(query, ignoreCase = true) == true)
        }
    }
    val filteredArtists = remember(query, uiState.artists) {
        if (query.isEmpty()) emptyList()
        else uiState.artists.filter {
            it.name.contains(query, ignoreCase = true) ||
                (it.genre?.contains(query, ignoreCase = true) == true)
        }
    }
    val filteredGenres = remember(query, uiState.genres) {
        if (query.isEmpty()) emptyList()
        else uiState.genres.filter {
            it.name.contains(query, ignoreCase = true)
        }
    }
    val searchSourceLabel = stringResource(R.string.library_title)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("library_screen"),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomContentPadding),
    ) {
        item(key = "library_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.library_title),
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                IconButton(
                    onClick = onOpenScanner,
                    modifier = Modifier.testTag("library_open_scanner"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.cd_open_scanner),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            LibrarySearchField(
                query = uiState.searchQuery,
                onQueryChange = onSearchQueryChange,
                onClear = onClearSearch,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(modifier = Modifier.height(20.dp))
        }

        if (query.isNotEmpty()) {
            val noResults = filteredTracks.isEmpty() &&
                filteredAlbums.isEmpty() &&
                filteredArtists.isEmpty() &&
                filteredGenres.isEmpty()

            if (noResults) {
                item(key = "empty_search") {
                    LibraryEmptySearchState(query = query)
                }
            } else {
                if (filteredGenres.isNotEmpty()) {
                    item(key = "search_genres_header") {
                        Text(
                            text = stringResource(R.string.library_genres),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                    items(filteredGenres.size, key = { "sg_${filteredGenres[it].id}" }) { index ->
                        val genre = filteredGenres[index]
                        CompactLibraryGenreRow(
                            genre = genre,
                            onClick = { onGenreClick(genre) },
                            showDivider = index < filteredGenres.lastIndex,
                        )
                    }
                    item { Spacer(modifier = Modifier.height(10.dp)) }
                }

                if (filteredAlbums.isNotEmpty()) {
                    item(key = "search_albums_header") {
                        Text(
                            text = stringResource(R.string.library_albums),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                    items(filteredAlbums.size, key = { "sa_${filteredAlbums[it].id}" }) { index ->
                        val album = filteredAlbums[index]
                        CompactLibraryAlbumRow(
                            album = album,
                            onClick = { onAlbumClick(album) },
                            showDivider = index < filteredAlbums.lastIndex,
                        )
                    }
                    item { Spacer(modifier = Modifier.height(10.dp)) }
                }

                if (filteredArtists.isNotEmpty()) {
                    item(key = "search_artists_header") {
                        Text(
                            text = stringResource(R.string.library_artists),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                    items(filteredArtists.size, key = { "sar_${filteredArtists[it].id}" }) { index ->
                        val artist = filteredArtists[index]
                        CompactLibraryArtistRow(
                            artist = artist,
                            onClick = { onArtistClick(artist) },
                            showDivider = index < filteredArtists.lastIndex,
                        )
                    }
                    item { Spacer(modifier = Modifier.height(10.dp)) }
                }

                if (filteredTracks.isNotEmpty()) {
                    item(key = "search_tracks_header") {
                        Text(
                            text = stringResource(R.string.library_songs),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                    items(filteredTracks.size, key = { "st_${filteredTracks[it].id}" }) { index ->
                        val track = filteredTracks[index]
                        SongRow(
                            track = track,
                            isCurrentTrack = track.id == uiState.playback.currentTrack?.id,
                            isPlaying = uiState.playback.isPlaying,
                            onClick = { onTrackClick(track, filteredTracks, searchSourceLabel) },
                            onToggleFavorite = { onToggleFavorite(track.id) },
                            onPlayNext = { onPlayNext(track) },
                            onAddToQueue = { onAddToQueue(track) },
                            showDivider = index < filteredTracks.lastIndex,
                        )
                    }
                }
            }
        } else {
            // Core Library categories (All Songs, Albums, Artists, Genres, Folders, Playlists)
            item(key = "categories_group") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceCard)
                        .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
                ) {
                    LibraryCategoryRow(
                        icon = Icons.Rounded.MusicNote,
                        title = stringResource(R.string.library_songs),
                        countLabel = uiState.tracks.size.toString(),
                        onClick = { onOpenCategory(LibraryCategory.SONGS) },
                        testTag = "category_songs",
                    )
                    LibraryCategoryRow(
                        icon = Icons.Rounded.Album,
                        title = stringResource(R.string.library_albums),
                        countLabel = uiState.albums.size.toString(),
                        onClick = { onOpenCategory(LibraryCategory.ALBUMS) },
                        testTag = "category_albums",
                    )
                    LibraryCategoryRow(
                        icon = Icons.Rounded.Person,
                        title = stringResource(R.string.library_artists),
                        countLabel = uiState.artists.size.toString(),
                        onClick = { onOpenCategory(LibraryCategory.ARTISTS) },
                        testTag = "category_artists",
                    )
                    LibraryCategoryRow(
                        icon = Icons.Rounded.Category,
                        title = stringResource(R.string.library_genres),
                        countLabel = uiState.genres.size.toString(),
                        onClick = { onOpenCategory(LibraryCategory.GENRES) },
                        testTag = "category_genres",
                    )
                    LibraryCategoryRow(
                        icon = Icons.Rounded.FolderOpen,
                        title = stringResource(R.string.library_folders),
                        countLabel = uiState.folders.size.toString(),
                        onClick = { onOpenCategory(LibraryCategory.FOLDERS) },
                        testTag = "category_folders",
                    )
                    LibraryCategoryRow(
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        title = stringResource(R.string.library_playlists),
                        countLabel = uiState.playlists.size.toString(),
                        onClick = { onOpenCategory(LibraryCategory.PLAYLISTS) },
                        showDivider = false,
                        testTag = "category_playlists",
                    )
                }
            }

            if (uiState.tracks.isEmpty()) {
                item(key = "library_empty") {
                    Spacer(modifier = Modifier.height(8.dp))
                    LibraryEmptyState(
                        permissionDenied = uiState.permissionDenied,
                        onScanMusic = onScanMusic,
                        onAddFolder = onAddFolder,
                        onImportFiles = onImportFiles,
                    )
                }
            } else {
                item(key = "library_recently_added_header") {
                    Spacer(modifier = Modifier.height(28.dp))
                    SectionHeader(
                        title = stringResource(R.string.library_recently_added),
                        actionLabel = stringResource(R.string.home_see_all),
                        onActionClick = { onOpenCategory(LibraryCategory.ALBUMS) },
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }

                val rows = uiState.recentlyAddedAlbums.chunked(2)
                items(rows.size, key = { "album_grid_row_$it" }) { rowIndex ->
                    val pair = rows[rowIndex]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        pair.forEach { album ->
                            GridAlbumTile(
                                album = album,
                                onClick = { onAlbumClick(album) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun LibrarySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(SurfaceCard)
            .border(0.75.dp, SurfaceBorderStrong.copy(alpha = 0.65f), shape)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = stringResource(R.string.cd_search),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.library_search_hint),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_search_input"),
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = onClear,
                modifier = Modifier.testTag("library_search_clear"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_clear_search),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun LibraryCategoryRow(
    icon: ImageVector,
    title: String,
    countLabel: String,
    onClick: () -> Unit,
    testTag: String,
    showDivider: Boolean = true,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = countLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = TextTertiary,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = stringResource(R.string.cd_chevron, title),
                tint = TextTertiary,
                modifier = Modifier.size(20.dp),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = SurfaceHairline,
                modifier = Modifier.padding(start = 52.dp, end = 16.dp),
            )
        }
    }
}

@Composable
fun GridAlbumTile(
    album: Album,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("grid_album_${album.id}"),
    ) {
        AlbumArtwork(
            artwork = album.artwork,
            contentDescription = stringResource(R.string.cd_album_art, album.title),
            cornerRadius = 12.dp,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = album.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = album.artistName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CompactLibraryAlbumRow(
    album: Album,
    onClick: () -> Unit,
    showDivider: Boolean,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AlbumArtwork(
                artwork = album.artwork,
                contentDescription = stringResource(R.string.cd_album_art, album.title),
                cornerRadius = 8.dp,
                modifier = Modifier.size(48.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (album.year != null) "${album.artistName} • ${album.year}" else album.artistName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = TextTertiary,
                modifier = Modifier.size(20.dp),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = SurfaceHairline,
                modifier = Modifier.padding(start = 82.dp, end = 20.dp),
            )
        }
    }
}

@Composable
private fun CompactLibraryArtistRow(
    artist: Artist,
    onClick: () -> Unit,
    showDivider: Boolean,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AlbumArtwork(
                artwork = artist.artwork,
                contentDescription = stringResource(R.string.cd_artist_avatar, artist.name),
                cornerRadius = 24.dp,
                modifier = Modifier.size(48.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.library_albums_count, artist.albumCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = TextTertiary,
                modifier = Modifier.size(20.dp),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = SurfaceHairline,
                modifier = Modifier.padding(start = 82.dp, end = 20.dp),
            )
        }
    }
}

@Composable
private fun CompactLibraryGenreRow(
    genre: Genre,
    onClick: () -> Unit,
    showDivider: Boolean,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 10.dp),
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
                Icon(
                    imageVector = Icons.Rounded.Category,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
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
        if (showDivider) {
            HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline, modifier = Modifier.padding(start = 82.dp, end = 20.dp))
        }
    }
}

@Composable
private fun LibraryEmptySearchState(query: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = TextTertiary,
            modifier = Modifier.size(40.dp),
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.library_empty_search_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "No matches for \"$query\". ${stringResource(R.string.library_empty_search_subtitle)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
