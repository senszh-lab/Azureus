package com.example.ui.screens.home

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.Album
import com.example.domain.model.Track
import com.example.ui.components.AlbumArtwork
import com.example.ui.components.LibraryEmptyState
import com.example.ui.components.SectionHeader
import com.example.ui.components.SongRow
import com.example.ui.state.AzureusUiState
import com.example.ui.theme.BadgeSurface
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextTertiary
import java.util.Calendar

@Composable
fun HomeScreen(
    uiState: AzureusUiState,
    onTrackClick: (Track, List<Track>, String) -> Unit,
    onAlbumClick: (Album) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSeeAllSongs: () -> Unit,
    onSeeAllAlbums: () -> Unit,
    onScanMusic: () -> Unit,
    onAddFolder: () -> Unit,
    onImportFiles: () -> Unit,
    onOpenScanner: () -> Unit,
    bottomContentPadding: Dp,
    onPlayNext: (Track) -> Unit = {},
    onAddToQueue: (Track) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val greetingRes = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> R.string.home_greeting_morning
            in 12..16 -> R.string.home_greeting_afternoon
            in 17..21 -> R.string.home_greeting_evening
            else -> R.string.home_greeting_night
        }
    }

    val quickPickAlbums = remember(uiState.albums) { uiState.albums.take(4) }
    val currentTrackId = uiState.playback.currentTrack?.id
    val isPlaying = uiState.playback.isPlaying
    val recentlyPlayedLabel = stringResource(R.string.home_recently_played)
    val mostPlayedLabel = stringResource(R.string.home_most_played)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("home_screen"),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomContentPadding),
    ) {
        item(key = "home_header") {
            HomeGreetingHeader(
                greeting = stringResource(greetingRes),
                onLogoClick = onOpenScanner,
            )
        }

        if (uiState.tracks.isEmpty()) {
            item(key = "home_empty") {
                Spacer(modifier = Modifier.height(16.dp))
                LibraryEmptyState(
                    permissionDenied = uiState.permissionDenied,
                    onScanMusic = onScanMusic,
                    onAddFolder = onAddFolder,
                    onImportFiles = onImportFiles,
                )
            }
        } else {
            // Quick Picks compact grid
            if (quickPickAlbums.size >= 2) {
                item(key = "quick_picks") {
                    Spacer(modifier = Modifier.height(20.dp))
                    QuickPickGrid(
                        albums = quickPickAlbums,
                        onAlbumClick = onAlbumClick,
                    )
                }
            }

            // Recently Played (real tracks ordered by lastPlayedAt)
            if (uiState.recentlyPlayed.isNotEmpty()) {
                item(key = "recently_played") {
                    Spacer(modifier = Modifier.height(28.dp))
                    SectionHeader(
                        title = stringResource(R.string.home_recently_played),
                        actionLabel = stringResource(R.string.home_see_all),
                        onActionClick = onSeeAllSongs,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(uiState.recentlyPlayed, key = { "rp_${it.id}" }) { track ->
                            ArtworkCard(
                                title = track.title,
                                subtitle = track.artistName,
                                artwork = track.artwork,
                                cardWidth = 152.dp,
                                isHighlighted = track.id == currentTrackId,
                                contentDescription = stringResource(R.string.cd_album_art, track.albumTitle),
                                onClick = { onTrackClick(track, uiState.recentlyPlayed, recentlyPlayedLabel) },
                                modifier = Modifier.testTag("recent_track_card_${track.id}"),
                            )
                        }
                    }
                }
            }

            // Recently Added albums (real Room dateAddedSeconds)
            if (uiState.recentlyAddedAlbums.isNotEmpty()) {
                item(key = "recently_added") {
                    Spacer(modifier = Modifier.height(30.dp))
                    SectionHeader(
                        title = stringResource(R.string.home_recently_added),
                        actionLabel = stringResource(R.string.home_see_all),
                        onActionClick = onSeeAllAlbums,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(uiState.recentlyAddedAlbums, key = { "ra_${it.id}" }) { album ->
                            val subtitle = if (album.year != null) {
                                "${album.artistName} • ${album.year}"
                            } else {
                                album.artistName
                            }
                            ArtworkCard(
                                title = album.title,
                                subtitle = subtitle,
                                artwork = album.artwork,
                                cardWidth = 166.dp,
                                badge = if (uiState.showFormatBadges && album.isHiRes) "HI-RES" else null,
                                contentDescription = stringResource(R.string.cd_album_art, album.title),
                                onClick = { onAlbumClick(album) },
                                modifier = Modifier.testTag("recent_album_card_${album.id}"),
                            )
                        }
                    }
                }
            }

            // Most Played (real Room playCount > 0)
            if (uiState.mostPlayed.isNotEmpty()) {
                item(key = "most_played_header") {
                    Spacer(modifier = Modifier.height(30.dp))
                    SectionHeader(title = stringResource(R.string.home_most_played))
                    Spacer(modifier = Modifier.height(6.dp))
                }

                itemsIndexed(uiState.mostPlayed, key = { _, track -> "mp_${track.id}" }) { index, track ->
                    SongRow(
                        track = track,
                        rankNumber = index + 1,
                        isCurrentTrack = track.id == currentTrackId,
                        isPlaying = isPlaying,
                        onClick = { onTrackClick(track, uiState.mostPlayed, mostPlayedLabel) },
                        onToggleFavorite = { onToggleFavorite(track.id) },
                        onPlayNext = { onPlayNext(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        showDivider = index < uiState.mostPlayed.lastIndex,
                    )
                }
            } else {
                // If user scanned tracks but hasn't selected any yet, show All Songs preview
                val preview = uiState.tracks.take(6)
                item(key = "all_songs_preview_header") {
                    Spacer(modifier = Modifier.height(30.dp))
                    SectionHeader(
                        title = stringResource(R.string.library_songs),
                        actionLabel = stringResource(R.string.home_see_all),
                        onActionClick = onSeeAllSongs,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
                itemsIndexed(preview, key = { _, track -> "hp_${track.id}" }) { index, track ->
                    SongRow(
                        track = track,
                        isCurrentTrack = track.id == currentTrackId,
                        isPlaying = isPlaying,
                        onClick = { onTrackClick(track, uiState.tracks, "All Songs") },
                        onToggleFavorite = { onToggleFavorite(track.id) },
                        onPlayNext = { onPlayNext(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        showDivider = index < preview.lastIndex,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeGreetingHeader(
    greeting: String,
    onLogoClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = greeting,
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.app_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onLogoClick)
                .testTag("home_scanner_button"),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceCard)
                    .border(0.75.dp, SurfaceBorderStrong.copy(alpha = 0.65f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.azureus_icon_fg),
                    contentDescription = stringResource(R.string.cd_open_scanner),
                    modifier = Modifier.size(30.dp),
                )
            }
        }
    }
}

@Composable
private fun QuickPickGrid(
    albums: List<Album>,
    onAlbumClick: (Album) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        albums.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                pair.forEach { album ->
                    QuickPickTile(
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

@Composable
private fun QuickPickTile(
    album: Album,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .height(58.dp)
            .clip(shape)
            .background(SurfaceCard)
            .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.5f), shape)
            .clickable(onClick = onClick)
            .testTag("quick_pick_${album.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlbumArtwork(
            artwork = album.artwork,
            contentDescription = stringResource(R.string.cd_album_art, album.title),
            cornerRadius = 0.dp,
            showHairlineBorder = false,
            modifier = Modifier.size(58.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = album.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
        )
    }
}

@Composable
fun ArtworkCard(
    title: String,
    subtitle: String,
    artwork: com.example.domain.model.ArtworkSpec,
    cardWidth: Dp,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    badge: String? = null,
) {
    Column(
        modifier = modifier
            .width(cardWidth)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        AlbumArtwork(
            artwork = artwork,
            contentDescription = contentDescription,
            cornerRadius = 12.dp,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(9.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (isHighlighted) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (badge != null) {
                Box(
                    modifier = Modifier
                        .background(BadgeSurface, RoundedCornerShape(4.dp))
                        .border(0.5.dp, SurfaceBorderStrong, RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
