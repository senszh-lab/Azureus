package com.example.ui.screens.stats

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ArtworkSpec
import com.example.domain.model.HistoryDateFilter
import com.example.domain.model.ListeningOverview
import com.example.domain.model.ListeningSessionRecord
import com.example.domain.model.ListeningStatsCalculator
import com.example.domain.model.RankedAlbumStat
import com.example.domain.model.RankedArtistStat
import com.example.domain.model.RankedTrackStat
import com.example.domain.model.StatsTab
import com.example.domain.model.StatsTimeRange
import com.example.ui.components.AlbumArtwork
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SapphireBlueContainer
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHairline
import com.example.ui.theme.TabularTimestampStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.viewmodel.ListeningStatsUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ListeningStatsScreen(
    state: ListeningStatsUiState,
    onBack: () -> Unit,
    onSelectTab: (StatsTab) -> Unit,
    onSelectRange: (StatsTimeRange) -> Unit,
    onSelectRecapYear: (Int) -> Unit,
    onHistorySearchChange: (String) -> Unit,
    onSelectHistoryDateFilter: (HistoryDateFilter) -> Unit,
    onOpenThresholds: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AmoledBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("listening_stats_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("stats_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = TextPrimary,
                    )
                }
                Text(
                    text = stringResource(R.string.stats_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                )
                IconButton(
                    onClick = onOpenThresholds,
                    modifier = Modifier.testTag("stats_threshold_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = stringResource(R.string.stats_cd_threshold),
                        tint = TextSecondary,
                    )
                }
                IconButton(
                    onClick = onOpenExport,
                    modifier = Modifier.testTag("stats_export_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FileDownload,
                        contentDescription = stringResource(R.string.stats_cd_export),
                        tint = TextSecondary,
                    )
                }
                IconButton(
                    onClick = onOpenReset,
                    modifier = Modifier.testTag("stats_reset_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.stats_cd_reset),
                        tint = TextSecondary,
                    )
                }
            }

            // Segmented Tabs
            TabRow(
                selectedTabIndex = state.activeTab.ordinal,
                containerColor = AmoledBlack,
                contentColor = SapphireBlue,
                indicator = { positions ->
                    if (state.activeTab.ordinal in positions.indices) {
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(positions[state.activeTab.ordinal]),
                            height = 2.dp,
                            color = SapphireBlue,
                        )
                    }
                },
                divider = { HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline) },
            ) {
                StatsTab.entries.forEach { tab ->
                    val selected = tab == state.activeTab
                    Tab(
                        selected = selected,
                        onClick = { onSelectTab(tab) },
                        text = {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) SapphireBlue else TextSecondary,
                            )
                        },
                        modifier = Modifier.testTag("stats_tab_${tab.name.lowercase()}"),
                    )
                }
            }

            AnimatedContent(
                targetState = state.activeTab,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "stats_tab_content",
                modifier = Modifier.weight(1f),
            ) { tab ->
                when (tab) {
                    StatsTab.OVERVIEW -> StatsOverviewTab(
                        overview = state.overview,
                        selectedRange = state.selectedRange,
                        recentSessions = state.allSessions.take(5),
                        minPlaySeconds = state.config.clampedSeconds,
                        minPlayPercent = state.config.clampedPercent,
                        onSelectRange = onSelectRange,
                        onViewAllHistory = { onSelectTab(StatsTab.HISTORY) },
                    )

                    StatsTab.HISTORY -> StatsHistoryTab(
                        sessions = state.filteredHistory,
                        searchQuery = state.historySearchQuery,
                        dateFilter = state.historyDateFilter,
                        hasAnySessions = state.allSessions.isNotEmpty(),
                        onSearchChange = onHistorySearchChange,
                        onSelectDateFilter = onSelectHistoryDateFilter,
                        onClearHistory = onOpenReset,
                    )

                    StatsTab.RECAP -> YearlyRecapTab(
                        availableYears = state.availableYears,
                        selectedYear = state.selectedRecapYear,
                        recap = state.yearlyRecap,
                        onSelectYear = onSelectRecapYear,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsOverviewTab(
    overview: ListeningOverview,
    selectedRange: StatsTimeRange,
    recentSessions: List<ListeningSessionRecord>,
    minPlaySeconds: Int,
    minPlayPercent: Int,
    onSelectRange: (StatsTimeRange) -> Unit,
    onViewAllHistory: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("stats_overview_tab"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Range Filter Chips
        item(key = "range_chips") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatsTimeRange.entries.forEach { range ->
                    val selected = range == selectedRange
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectRange(range) },
                        label = { Text(range.label, style = MaterialTheme.typography.labelLarge) },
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
                        modifier = Modifier.testTag("stats_range_${range.name.lowercase()}"),
                    )
                }
            }
        }

        if (overview.sessionCount == 0 && recentSessions.isEmpty()) {
            item(key = "overview_empty") {
                StatsEmptyState(
                    icon = Icons.Outlined.BarChart,
                    title = stringResource(R.string.stats_empty_title),
                    subtitle = stringResource(R.string.stats_empty_subtitle, minPlaySeconds, minPlayPercent),
                )
            }
        } else {
            // Primary Hero Overview Grid
            item(key = "overview_cards") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        StatMetricCard(
                            icon = Icons.Outlined.Schedule,
                            label = stringResource(R.string.stats_label_total_time),
                            value = ListeningStatsCalculator.formatListeningDuration(overview.totalListenedMs),
                            accent = true,
                            modifier = Modifier.weight(1f),
                        )
                        StatMetricCard(
                            icon = Icons.Outlined.MusicNote,
                            label = stringResource(R.string.stats_label_tracks_played),
                            value = overview.totalPlays.toString(),
                            subtitle = "${overview.completedPlays} completed",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        StatMetricCard(
                            icon = Icons.Outlined.LocalFireDepartment,
                            label = stringResource(R.string.stats_label_streak),
                            value = "${overview.streaks.currentStreakDays}d",
                            subtitle = "Best: ${overview.streaks.longestStreakDays}d",
                            modifier = Modifier.weight(1f),
                        )
                        StatMetricCard(
                            icon = Icons.Outlined.Person,
                            label = stringResource(R.string.stats_label_unique_artists),
                            value = overview.uniqueArtists.toString(),
                            subtitle = "${overview.uniqueAlbums} albums • ${overview.uniqueTracks} tracks",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Activity Chart
            item(key = "activity_chart") {
                StatsCardSection(title = "${selectedRange.label} Activity") {
                    ActivityBarChart(buckets = overview.activityBuckets)
                }
            }

            // Hourly Distribution
            if (overview.totalListenedMs > 0L) {
                item(key = "hourly_chart") {
                    StatsCardSection(title = stringResource(R.string.stats_section_hourly)) {
                        HourlyActivityChart(hourly = overview.hourlyActivity)
                    }
                }
            }

            // Genre Distribution (only when real metadata exists)
            if (overview.genreDistribution.isNotEmpty()) {
                item(key = "genre_chart") {
                    StatsCardSection(title = stringResource(R.string.stats_section_genres)) {
                        GenreDistributionList(genres = overview.genreDistribution)
                    }
                }
            }

            // Top Tracks
            if (overview.topTracks.isNotEmpty()) {
                item(key = "top_tracks") {
                    StatsCardSection(title = stringResource(R.string.stats_section_top_tracks)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            overview.topTracks.take(5).forEachIndexed { idx, track ->
                                RankedTrackRow(rank = idx + 1, item = track)
                            }
                        }
                    }
                }
            }

            // Top Artists
            if (overview.topArtists.isNotEmpty()) {
                item(key = "top_artists") {
                    StatsCardSection(title = stringResource(R.string.stats_section_top_artists)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            overview.topArtists.take(5).forEachIndexed { idx, artist ->
                                RankedArtistRow(rank = idx + 1, item = artist)
                            }
                        }
                    }
                }
            }

            // Top Albums
            if (overview.topAlbums.isNotEmpty()) {
                item(key = "top_albums") {
                    StatsCardSection(title = stringResource(R.string.stats_section_top_albums)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            overview.topAlbums.take(5).forEachIndexed { idx, album ->
                                RankedAlbumRow(rank = idx + 1, item = album)
                            }
                        }
                    }
                }
            }

            // Recent History Preview
            if (recentSessions.isNotEmpty()) {
                item(key = "recent_history_preview") {
                    StatsCardSection(
                        title = stringResource(R.string.stats_section_recent_history),
                        trailingAction = {
                            TextButton(
                                onClick = onViewAllHistory,
                                modifier = Modifier.height(48.dp),
                            ) {
                                Text(stringResource(R.string.home_see_all), color = SapphireBlue)
                            }
                        },
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            recentSessions.forEach { session ->
                                HistorySessionRow(session = session)
                            }
                        }
                    }
                }
            }
        }

        item(key = "overview_footer_space") {
            Text(
                text = "Play threshold: ${minPlaySeconds}s or ${minPlayPercent}% of track duration",
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            )
            Spacer(modifier = Modifier.height(18.dp))
        }
    }
}

@Composable
private fun StatsHistoryTab(
    sessions: List<ListeningSessionRecord>,
    searchQuery: String,
    dateFilter: HistoryDateFilter,
    hasAnySessions: Boolean,
    onSearchChange: (String) -> Unit,
    onSelectDateFilter: (HistoryDateFilter) -> Unit,
    onClearHistory: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("stats_history_tab"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "history_search") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text(stringResource(R.string.stats_history_search_hint), color = TextTertiary) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = TextSecondary) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_clear_search), tint = TextSecondary)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SapphireBlue,
                    unfocusedBorderColor = SurfaceBorderStrong,
                    focusedContainerColor = SurfaceCard,
                    unfocusedContainerColor = SurfaceCard,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("stats_history_search_input"),
            )
        }

        item(key = "history_filters") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HistoryDateFilter.entries.forEach { filter ->
                        val selected = filter == dateFilter
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectDateFilter(filter) },
                            label = { Text(filter.label, style = MaterialTheme.typography.labelMedium) },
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
                            modifier = Modifier.testTag("stats_history_filter_${filter.name.lowercase()}"),
                        )
                    }
                }
                if (hasAnySessions) {
                    TextButton(
                        onClick = onClearHistory,
                        modifier = Modifier.height(48.dp).testTag("stats_history_clear_btn"),
                    ) {
                        Text(stringResource(R.string.queue_clear), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        if (sessions.isEmpty()) {
            item(key = "history_empty") {
                StatsEmptyState(
                    icon = Icons.Outlined.History,
                    title = if (hasAnySessions) "No matching sessions" else "No listening history yet",
                    subtitle = if (hasAnySessions) {
                        "Try another search term or date filter."
                    } else {
                        "Play music in Azureus to record chronological listening sessions."
                    },
                )
            }
        } else {
            items(sessions, key = { it.sessionId }) { session ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceCard)
                        .border(0.5.dp, SurfaceBorderStrong, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    HistorySessionRow(session = session)
                }
            }
        }

        item(key = "history_bottom_space") {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StatMetricCard(
    icon: ImageVector,
    label: String,
    value: String,
    subtitle: String? = null,
    accent: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (accent) SapphireBlueContainer else SurfaceCard)
            .border(
                width = if (accent) 0.75.dp else 0.5.dp,
                color = if (accent) SapphireBlue.copy(alpha = 0.45f) else SurfaceBorderStrong,
                shape = RoundedCornerShape(16.dp),
            )
            .padding(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (accent) SapphireBlue else TextSecondary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StatsCardSection(
    title: String,
    trailingAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(0.5.dp, SurfaceBorderStrong, RoundedCornerShape(16.dp))
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            trailingAction?.invoke()
        }
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun RankedTrackRow(rank: Int, item: RankedTrackStat) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$rank",
            style = TabularTimestampStyle,
            color = if (rank == 1) SapphireBlue else TextTertiary,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(22.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        AlbumArtwork(
            artwork = item.artworkUri?.let { ArtworkSpec.LocalUri(it) } ?: ArtworkSpec.Placeholder,
            contentDescription = item.title,
            cornerRadius = 8.dp,
            modifier = Modifier.size(44.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.artistName,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "${item.playCount} plays",
                style = TabularTimestampStyle,
                color = SapphireBlue,
            )
            Text(
                text = ListeningStatsCalculator.formatShortDuration(item.totalListenedMs),
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
            )
        }
    }
}

@Composable
private fun RankedArtistRow(rank: Int, item: RankedArtistStat) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$rank",
            style = TabularTimestampStyle,
            color = if (rank == 1) SapphireBlue else TextTertiary,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(22.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(SurfaceElevated),
            contentAlignment = Alignment.Center,
        ) {
            if (!item.artworkUri.isNullOrBlank()) {
                AlbumArtwork(
                    artwork = ArtworkSpec.LocalUri(item.artworkUri),
                    contentDescription = item.artistName,
                    cornerRadius = 22.dp,
                    modifier = Modifier.size(44.dp),
                )
            } else {
                Icon(Icons.Outlined.Person, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.artistName,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${item.uniqueTrackCount} tracks • ${item.playCount} plays",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = ListeningStatsCalculator.formatShortDuration(item.totalListenedMs),
            style = TabularTimestampStyle,
            color = TextSecondary,
        )
    }
}

@Composable
private fun RankedAlbumRow(rank: Int, item: RankedAlbumStat) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$rank",
            style = TabularTimestampStyle,
            color = if (rank == 1) SapphireBlue else TextTertiary,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(22.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        AlbumArtwork(
            artwork = item.artworkUri?.let { ArtworkSpec.LocalUri(it) } ?: ArtworkSpec.Placeholder,
            contentDescription = item.albumTitle,
            cornerRadius = 8.dp,
            modifier = Modifier.size(44.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.albumTitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${item.artistName} • ${item.playCount} plays",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = ListeningStatsCalculator.formatShortDuration(item.totalListenedMs),
            style = TabularTimestampStyle,
            color = TextSecondary,
        )
    }
}

@Composable
private fun HistorySessionRow(session: ListeningSessionRecord) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlbumArtwork(
            artwork = session.artworkUri?.let { ArtworkSpec.LocalUri(it) } ?: ArtworkSpec.Placeholder,
            contentDescription = session.trackTitle,
            cornerRadius = 8.dp,
            modifier = Modifier.size(44.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = session.trackTitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${session.artistName} • ${formatHistoryTimestamp(session.startedAtMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = ListeningStatsCalculator.formatShortDuration(session.listenedDurationMs),
                style = TabularTimestampStyle,
                color = if (session.countedAsPlay) SapphireBlue else TextSecondary,
            )
            val badge = when {
                session.completed -> "Completed"
                session.countedAsPlay -> "Played"
                session.interrupted -> "Partial"
                else -> "Preview"
            }
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                color = if (session.completed) StatusEmerald else TextTertiary,
            )
        }
    }
}

@Composable
private fun StatsEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(SurfaceCard)
                .border(0.5.dp, SurfaceBorderStrong, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = SapphireBlue,
                modifier = Modifier.size(30.dp),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

private fun formatHistoryTimestamp(epochMs: Long): String {
    val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
    return fmt.format(Date(epochMs))
}
