package com.example.ui.screens.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ArtworkSpec
import com.example.domain.model.ListeningStatsCalculator
import com.example.domain.model.YearlyRecap
import com.example.ui.components.AlbumArtwork
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SapphireBlueContainer
import com.example.ui.theme.SapphireBlueDim
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TabularTimestampStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import java.util.Locale

@Composable
fun YearlyRecapTab(
    availableYears: List<Int>,
    selectedYear: Int,
    recap: YearlyRecap,
    onSelectYear: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("stats_recap_tab"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (availableYears.isNotEmpty()) {
            item(key = "year_picker") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    availableYears.forEach { year ->
                        val selected = year == selectedYear
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectYear(year) },
                            label = {
                                Text(
                                    text = year.toString(),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceCard,
                                labelColor = TextSecondary,
                                selectedContainerColor = SapphireBlueContainer,
                                selectedLabelColor = SapphireBlue,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = SurfaceBorderStrong,
                                selectedBorderColor = SapphireBlue.copy(alpha = 0.6f),
                            ),
                            modifier = Modifier.testTag("stats_recap_year_$year"),
                        )
                    }
                }
            }
        }

        // Hero Yearly Summary Card
        item(key = "recap_hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                SapphireBlueContainer,
                                SurfaceCard,
                            )
                        )
                    )
                    .border(0.75.dp, SapphireBlue.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                    .padding(22.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = SapphireBlue,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.stats_recap_title, recap.year),
                            style = MaterialTheme.typography.labelLarge,
                            color = SapphireBlue,
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    val hoursText = String.format(Locale.US, "%.1f", recap.totalHours)
                    Text(
                        text = "$hoursText hrs",
                        style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (recap.totalListenedMs > 0L) {
                            "${ListeningStatsCalculator.formatListeningDuration(recap.totalListenedMs)} total listening time"
                        } else {
                            stringResource(R.string.stats_recap_empty_year, recap.year)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RecapMiniStat(
                            label = stringResource(R.string.stats_label_plays),
                            value = recap.totalPlays.toString(),
                            modifier = Modifier.weight(1f),
                        )
                        RecapMiniStat(
                            label = stringResource(R.string.stats_label_unique_tracks),
                            value = recap.uniqueTracks.toString(),
                            modifier = Modifier.weight(1f),
                        )
                        RecapMiniStat(
                            label = stringResource(R.string.stats_label_longest_streak),
                            value = "${recap.longestStreakDays}d",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (recap.totalListenedMs > 0L) {
            // Most Active Month
            if (recap.mostActiveMonthLabel != null) {
                item(key = "recap_peak_month") {
                    RecapSpotlightCard(
                        icon = Icons.Outlined.CalendarMonth,
                        eyebrow = stringResource(R.string.stats_recap_peak_month),
                        title = recap.mostActiveMonthLabel,
                        subtitle = ListeningStatsCalculator.formatListeningDuration(recap.mostActiveMonthListenedMs),
                        artworkUri = null,
                    )
                }
            }

            // Most Played Track
            recap.mostPlayedTrack?.let { topTrack ->
                item(key = "recap_top_track") {
                    RecapSpotlightCard(
                        icon = Icons.Outlined.MusicNote,
                        eyebrow = stringResource(R.string.stats_recap_top_track),
                        title = topTrack.title,
                        subtitle = "${topTrack.artistName} • ${topTrack.playCount} plays • ${ListeningStatsCalculator.formatShortDuration(topTrack.totalListenedMs)}",
                        artworkUri = topTrack.artworkUri,
                    )
                }
            }

            // Most Listened Artist
            recap.topArtist?.let { topArtist ->
                item(key = "recap_top_artist") {
                    RecapSpotlightCard(
                        icon = Icons.Outlined.Person,
                        eyebrow = stringResource(R.string.stats_recap_top_artist),
                        title = topArtist.artistName,
                        subtitle = "${topArtist.playCount} plays • ${topArtist.uniqueTrackCount} tracks • ${ListeningStatsCalculator.formatShortDuration(topArtist.totalListenedMs)}",
                        artworkUri = topArtist.artworkUri,
                    )
                }
            }

            // Most Listened Album
            recap.topAlbum?.let { topAlbum ->
                item(key = "recap_top_album") {
                    RecapSpotlightCard(
                        icon = Icons.Outlined.Album,
                        eyebrow = stringResource(R.string.stats_recap_top_album),
                        title = topAlbum.albumTitle,
                        subtitle = "${topAlbum.artistName} • ${topAlbum.playCount} plays • ${ListeningStatsCalculator.formatShortDuration(topAlbum.totalListenedMs)}",
                        artworkUri = topAlbum.artworkUri,
                    )
                }
            }

            // 12-Month Listening Summary Chart
            item(key = "recap_monthly_chart") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceCard)
                        .border(0.5.dp, SurfaceBorderStrong, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.stats_recap_monthly_summary),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    if (!recap.topGenre.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Top genre: ${recap.topGenre}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    ActivityBarChart(buckets = recap.monthlyActivity)
                }
            }
        }

        item(key = "recap_bottom_space") {
            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun RecapMiniStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceElevated.copy(alpha = 0.65f))
            .border(0.5.dp, SapphireBlueDim.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RecapSpotlightCard(
    icon: ImageVector,
    eyebrow: String,
    title: String,
    subtitle: String,
    artworkUri: String?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(0.5.dp, SurfaceBorderStrong, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!artworkUri.isNullOrBlank()) {
            AlbumArtwork(
                artwork = ArtworkSpec.LocalUri(artworkUri),
                contentDescription = title,
                cornerRadius = 12.dp,
                modifier = Modifier.size(56.dp),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SapphireBlueContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = SapphireBlue,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = eyebrow.uppercase(Locale.US),
                style = MaterialTheme.typography.labelSmall,
                color = SapphireBlue,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = TabularTimestampStyle,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
