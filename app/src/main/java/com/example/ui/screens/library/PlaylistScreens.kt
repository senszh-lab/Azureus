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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.example.domain.model.Playlist
import com.example.domain.model.Track
import com.example.ui.components.AddSongsToPlaylistSheet
import com.example.ui.components.AlbumArtwork
import com.example.ui.components.DeletePlaylistDialog
import com.example.ui.components.PlaylistEditorDialog
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceHairline
import com.example.ui.theme.TextTertiary
import com.example.ui.util.formatDuration

@Composable
fun PlaylistsListScreen(
    playlists: List<Playlist>,
    onBack: () -> Unit,
    onPlaylistClick: (Playlist) -> Unit,
    onCreatePlaylist: (name: String, description: String) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    var showCreateDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomContentPadding),
    ) {
        item {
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
                Text(
                    text = stringResource(R.string.library_playlists),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("create_playlist_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = stringResource(R.string.playlist_create),
                        tint = SapphireBlue,
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (playlists.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp, vertical = 64.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.playlist_empty_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.playlist_empty_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Button(
                        onClick = { showCreateDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SapphireBlue),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.playlist_create))
                    }
                }
            }
        } else {
            itemsIndexed(playlists, key = { _, playlist -> playlist.id }) { idx, playlist ->
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPlaylistClick(playlist) }
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                            .testTag("playlist_row_${playlist.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AlbumArtwork(
                            artwork = playlist.artwork,
                            contentDescription = stringResource(R.string.cd_album_art, playlist.title),
                            cornerRadius = 10.dp,
                            modifier = Modifier.size(60.dp),
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${playlist.subtitle} • ${stringResource(R.string.library_tracks_count, playlist.trackIds.size)}",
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
                    if (idx < playlists.lastIndex) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = SurfaceHairline,
                            modifier = Modifier.padding(start = 94.dp, end = 20.dp),
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        PlaylistEditorDialog(
            dialogTitle = stringResource(R.string.playlist_create_title),
            onConfirm = { name, desc ->
                onCreatePlaylist(name, desc)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false },
        )
    }
}

@Composable
fun PlaylistDetailScreen(
    playlist: Playlist,
    tracks: List<Track>,
    allLibraryTracks: List<Track>,
    currentTrackId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onTrackClick: (Track) -> Unit,
    onPlayAll: (Boolean) -> Unit,
    onRenamePlaylist: (name: String, description: String) -> Unit,
    onDeletePlaylist: () -> Unit,
    onAddTracks: (List<String>) -> Unit,
    onRemoveTrack: (String) -> Unit,
    onMoveTrack: (fromIndex: Int, toIndex: Int) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showAddSongsSheet by remember { mutableStateOf(false) }

    val availableToAdd = remember(allLibraryTracks, tracks) {
        val inPlaylist = tracks.map { it.id }.toSet()
        allLibraryTracks.filter { it.id !in inPlaylist }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomContentPadding),
    ) {
        item {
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
                Spacer(modifier = Modifier.weight(1f))
                if (!playlist.isSystemFavorites) {
                    IconButton(
                        onClick = { showAddSongsSheet = true },
                        modifier = Modifier.testTag("playlist_add_songs_button"),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.playlist_add_songs), tint = SapphireBlue)
                    }
                    IconButton(
                        onClick = { showRenameDialog = true },
                        modifier = Modifier.testTag("playlist_rename_button"),
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.playlist_rename), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(
                        onClick = { showDeleteDialog = true },
                        modifier = Modifier.testTag("playlist_delete_button"),
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.playlist_delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AlbumArtwork(
                    artwork = playlist.artwork,
                    contentDescription = stringResource(R.string.cd_album_art, playlist.title),
                    cornerRadius = 16.dp,
                    modifier = Modifier.size(196.dp),
                )
                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = playlist.title,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${playlist.subtitle} • ${stringResource(R.string.library_tracks_count, tracks.size)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            if (tracks.isNotEmpty()) {
                PlayShuffleActionRow(onPlay = { onPlayAll(false) }, onShuffle = { onPlayAll(true) })
                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline, modifier = Modifier.padding(horizontal = 20.dp))
            }
        }

        if (tracks.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp, vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.playlist_empty_tracks),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextTertiary,
                        textAlign = TextAlign.Center,
                    )
                    if (!playlist.isSystemFavorites) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = { showAddSongsSheet = true },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SapphireBlue),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.playlist_add_songs))
                        }
                    }
                }
            }
        } else {
            itemsIndexed(tracks, key = { _, track -> "${playlist.id}_${track.id}" }) { index, track ->
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onTrackClick(track) }
                            .padding(start = 20.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AlbumArtwork(
                            artwork = track.artwork,
                            contentDescription = null,
                            cornerRadius = 8.dp,
                            modifier = Modifier.size(44.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (track.id == currentTrackId) SapphireBlue else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${track.artistName} • ${formatDuration(track.durationMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!playlist.isSystemFavorites) {
                            if (index > 0) {
                                IconButton(
                                    onClick = { onMoveTrack(index, index - 1) },
                                    modifier = Modifier.testTag("playlist_move_up_$index"),
                                ) {
                                    Icon(Icons.Outlined.ArrowUpward, contentDescription = stringResource(R.string.playlist_move_up), tint = TextTertiary, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (index < tracks.lastIndex) {
                                IconButton(
                                    onClick = { onMoveTrack(index, index + 1) },
                                    modifier = Modifier.testTag("playlist_move_down_$index"),
                                ) {
                                    Icon(Icons.Outlined.ArrowDownward, contentDescription = stringResource(R.string.playlist_move_down), tint = TextTertiary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        IconButton(
                            onClick = { onRemoveTrack(track.id) },
                            modifier = Modifier.testTag("playlist_remove_track_${track.id}"),
                        ) {
                            Icon(Icons.Outlined.RemoveCircleOutline, contentDescription = stringResource(R.string.playlist_remove_song), tint = TextTertiary, modifier = Modifier.size(18.dp))
                        }
                    }
                    if (index < tracks.lastIndex) {
                        HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline, modifier = Modifier.padding(start = 76.dp, end = 20.dp))
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        PlaylistEditorDialog(
            dialogTitle = stringResource(R.string.playlist_rename_title),
            initialName = playlist.title,
            initialDescription = playlist.subtitle,
            onConfirm = { name, desc ->
                onRenamePlaylist(name, desc)
                showRenameDialog = false
            },
            onDismiss = { showRenameDialog = false },
        )
    }

    if (showDeleteDialog) {
        DeletePlaylistDialog(
            playlistName = playlist.title,
            onConfirm = {
                showDeleteDialog = false
                onDeletePlaylist()
            },
            onDismiss = { showDeleteDialog = false },
        )
    }

    if (showAddSongsSheet) {
        AddSongsToPlaylistSheet(
            availableTracks = availableToAdd,
            onAddSelected = { ids ->
                onAddTracks(ids)
                showAddSongsSheet = false
            },
            onDismiss = { showAddSongsSheet = false },
        )
    }
}
