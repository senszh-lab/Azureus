package com.example.ui.screens.discover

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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.model.DiscoveryEntityType
import com.example.domain.model.DiscoveryResultItem
import com.example.domain.model.DownloadStatus
import com.example.domain.model.ExtensionDownloadItem
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SapphireBlueContainer
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHairline
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.viewmodel.DiscoverSection
import com.example.ui.viewmodel.ExtensionsUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverHubScreen(
    state: ExtensionsUiState,
    bottomContentPadding: Dp,
    onSelectSection: (DiscoverSection) -> Unit,
    onSelectCategory: (com.example.domain.model.ExtensionCategory) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectEntityType: (DiscoveryEntityType) -> Unit,
    onSelectProviderFilter: (String?) -> Unit,
    onSubmitSearch: () -> Unit,
    onOpenDiscoveryDetails: (DiscoveryResultItem) -> Unit,
    onCloseDiscoveryDetails: () -> Unit,
    onRequestDownload: (DiscoveryResultItem) -> Unit,
    onRefreshAllRepos: () -> Unit,
    onRefreshRepo: (String) -> Unit,
    onAddRepo: (String, String) -> Unit,
    onRemoveRepo: (String) -> Unit,
    onInstallOrUpdate: (com.example.domain.model.RegistryExtensionEntry) -> Unit,
    onUninstall: (String, String) -> Unit,
    onRollback: (String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onToggleIncludeInSearch: (String, Boolean) -> Unit,
    onMovePriority: (String, Boolean) -> Unit,
    onOpenExtensionDetails: (com.example.domain.model.ExtensionCatalogItem) -> Unit,
    onCloseExtensionDetails: () -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (String) -> Unit,
    onRetryDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onClearFinishedDownloads: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AmoledBlack)
            .testTag("discover_hub_screen"),
    ) {
        Text(
            text = state.activeSection.label,
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 10.dp),
        )

        // Minimal segmented switcher across Discover / Extensions / Repository / Downloads
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DiscoverSection.entries.forEach { section ->
                val selected = state.activeSection == section
                val badge = when (section) {
                    DiscoverSection.EXTENSIONS -> state.updatesCount
                    DiscoverSection.DOWNLOADS -> state.activeDownloadsCount
                    else -> 0
                }
                val title = if (badge > 0) "${section.label} ($badge)" else section.label
                Surface(
                    onClick = { onSelectSection(section) },
                    shape = RoundedCornerShape(50),
                    color = if (selected) SapphireBlue else SurfaceCard,
                    modifier = Modifier
                        .border(0.5.dp, if (selected) SapphireBlue else SurfaceHairline, RoundedCornerShape(50))
                        .testTag("discover_section_${section.name.lowercase()}"),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else TextSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline)

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (state.activeSection) {
                DiscoverSection.DISCOVER -> DiscoverSearchTab(
                    state = state,
                    bottomPadding = bottomContentPadding,
                    onQueryChange = onSearchQueryChange,
                    onSelectEntityType = onSelectEntityType,
                    onSelectProviderFilter = onSelectProviderFilter,
                    onSubmitSearch = onSubmitSearch,
                    onOpenDetails = onOpenDiscoveryDetails,
                    onOpenExtensions = { onSelectSection(DiscoverSection.EXTENSIONS) },
                )

                DiscoverSection.EXTENSIONS -> ExtensionsStoreTab(
                    state = state,
                    bottomPadding = bottomContentPadding,
                    onSelectCategory = onSelectCategory,
                    onRefresh = onRefreshAllRepos,
                    onInstallOrUpdate = onInstallOrUpdate,
                    onToggleEnabled = onToggleEnabled,
                    onOpenDetails = onOpenExtensionDetails,
                )

                DiscoverSection.REPOSITORY -> RepositoryTab(
                    state = state,
                    bottomPadding = bottomContentPadding,
                    onRefreshAll = onRefreshAllRepos,
                    onRefreshSingle = onRefreshRepo,
                    onAddRepository = onAddRepo,
                    onRemoveRepository = onRemoveRepo,
                )

                DiscoverSection.DOWNLOADS -> DownloadsTab(
                    state = state,
                    bottomPadding = bottomContentPadding,
                    onPause = onPauseDownload,
                    onResume = onResumeDownload,
                    onRetry = onRetryDownload,
                    onCancel = onCancelDownload,
                    onClearFinished = onClearFinishedDownloads,
                )
            }
        }
    }

    state.selectedDetailItem?.let { item ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onCloseExtensionDetails,
            sheetState = sheetState,
            containerColor = SurfaceCard,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            ExtensionDetailSheetContent(
                item = item,
                onInstallOrUpdate = { onInstallOrUpdate(item.entry) },
                onUninstall = { onUninstall(item.entry.id, item.entry.displayName) },
                onRollback = { onRollback(item.entry.id) },
                onToggleEnabled = { onToggleEnabled(item.entry.id, it) },
                onToggleIncludeInSearch = { onToggleIncludeInSearch(item.entry.id, it) },
                onMovePriority = { up -> onMovePriority(item.entry.id, up) },
                onDismiss = onCloseExtensionDetails,
            )
        }
    }

    state.selectedDiscoveryItem?.let { item ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onCloseDiscoveryDetails,
            sheetState = sheetState,
            containerColor = SurfaceCard,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            DiscoveryItemDetailSheet(
                item = item,
                onRequestDownload = { onRequestDownload(item) },
                onDismiss = onCloseDiscoveryDetails,
            )
        }
    }
}

@Composable
private fun DiscoverSearchTab(
    state: ExtensionsUiState,
    bottomPadding: Dp,
    onQueryChange: (String) -> Unit,
    onSelectEntityType: (DiscoveryEntityType) -> Unit,
    onSelectProviderFilter: (String?) -> Unit,
    onSubmitSearch: () -> Unit,
    onOpenDetails: (DiscoveryResultItem) -> Unit,
    onOpenExtensions: () -> Unit,
) {
    val activeProviders = state.installedExtensions.filter { it.isEnabled && it.includeInSearch }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("discover_search_tab"),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomPadding),
    ) {
        item(key = "search_bar") {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onQueryChange,
                placeholder = { Text("Search tracks, artists, or albums") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = TextSecondary) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear search", tint = TextSecondary)
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = SurfaceCard,
                    unfocusedContainerColor = SurfaceCard,
                    focusedBorderColor = SapphireBlue,
                    unfocusedBorderColor = SurfaceHairline,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .testTag("discover_search_input"),
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DiscoveryEntityType.entries.forEach { type ->
                    val selected = state.searchEntityType == type
                    Surface(
                        onClick = { onSelectEntityType(type) },
                        shape = RoundedCornerShape(50),
                        color = if (selected) SapphireBlueContainer else SurfaceCard,
                        modifier = Modifier.border(
                            0.5.dp,
                            if (selected) SapphireBlue.copy(alpha = 0.7f) else SurfaceHairline,
                            RoundedCornerShape(50),
                        ),
                    ) {
                        Text(
                            type.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) SapphireBlue else TextSecondary,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            if (activeProviders.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProviderChip("All Providers", state.selectedProviderFilterId == null) {
                        onSelectProviderFilter(null)
                    }
                    activeProviders.forEach { ext ->
                        ProviderChip(ext.displayName, state.selectedProviderFilterId == ext.id) {
                            onSelectProviderFilter(ext.id)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (state.isSearching) {
            item(key = "searching") {
                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = SapphireBlue, modifier = Modifier.size(28.dp))
                }
            }
        } else if (state.searchErrors.isNotEmpty()) {
            items(state.searchErrors) { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusAmber,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
        }

        if (!state.isSearching && state.searchResults.isEmpty()) {
            item(key = "discover_empty") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = if (activeProviders.isEmpty()) Icons.Outlined.Extension else Icons.Outlined.Search,
                        contentDescription = null,
                        tint = TextTertiary,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = when {
                            activeProviders.isEmpty() -> "No active providers installed"
                            state.hasSearched -> "No matching results"
                            else -> "Search across installed Mornye providers"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (activeProviders.isEmpty()) {
                            "Sync the official Mornye repository in Extensions to install compatible JavaScript providers."
                        } else {
                            "Results preserve provider attribution and available quality metadata."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    if (activeProviders.isEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = onOpenExtensions,
                            colors = ButtonDefaults.buttonColors(containerColor = SapphireBlue),
                            modifier = Modifier.height(48.dp).testTag("discover_go_extensions"),
                        ) { Text("Browse Extensions") }
                    }
                }
            }
        } else {
            items(state.searchResults, key = { "${it.providerId}:${it.id}" }) { result ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDetails(result) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(SurfaceElevated),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (result.artworkUrl != null) {
                            AsyncImage(
                                model = result.artworkUrl,
                                contentDescription = result.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = TextTertiary)
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(result.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(result.artist, result.album).joinToString(" • ").ifBlank { result.providerName },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            listOfNotNull(result.providerName, result.audioFormat, result.qualityLabel).joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = SapphireBlue,
                            maxLines = 1,
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline, modifier = Modifier.padding(start = 80.dp))
            }
        }
    }
}

@Composable
private fun ProviderChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) SapphireBlueContainer else SurfaceElevated,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) SapphireBlue else TextSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun DownloadsTab(
    state: ExtensionsUiState,
    bottomPadding: Dp,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onCancel: (String) -> Unit,
    onClearFinished: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("downloads_tab"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.downloads.any { it.status == DownloadStatus.COMPLETED || it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED }) {
            item(key = "dl_clear") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onClearFinished) {
                        Text("Clear History", color = SapphireBlue)
                    }
                }
            }
        }
        if (state.downloads.isEmpty()) {
            item(key = "dl_empty") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(34.dp))
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("No downloads yet", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Authorized downloads from compatible providers appear here with real progress and format verification.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
        } else {
            items(state.downloads, key = { it.id }) { item ->
                DownloadRow(item, onPause, onResume, onRetry, onCancel)
            }
        }
    }
}

@Composable
private fun DownloadRow(
    item: ExtensionDownloadItem,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onCancel: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceCard)
            .border(0.5.dp, SurfaceHairline, RoundedCornerShape(14.dp))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    buildString {
                        append(item.providerName)
                        item.artist?.let { append(" • $it") }
                        append(" • ${item.status.label}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = when (item.status) {
                        DownloadStatus.COMPLETED -> StatusEmerald
                        DownloadStatus.FAILED -> StatusAmber
                        else -> TextSecondary
                    },
                )
            }
            when (item.status) {
                DownloadStatus.RUNNING, DownloadStatus.QUEUED -> {
                    IconButton(onClick = { onPause(item.id) }) { Icon(Icons.Outlined.Pause, contentDescription = "Pause", tint = TextSecondary) }
                    IconButton(onClick = { onCancel(item.id) }) { Icon(Icons.Outlined.Close, contentDescription = "Cancel", tint = TextSecondary) }
                }
                DownloadStatus.PAUSED -> {
                    IconButton(onClick = { onResume(item.id) }) { Icon(Icons.Outlined.PlayArrow, contentDescription = "Resume", tint = SapphireBlue) }
                    IconButton(onClick = { onCancel(item.id) }) { Icon(Icons.Outlined.Close, contentDescription = "Cancel", tint = TextSecondary) }
                }
                DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                    IconButton(onClick = { onRetry(item.id) }) { Icon(Icons.Outlined.Refresh, contentDescription = "Retry", tint = SapphireBlue) }
                }
                DownloadStatus.COMPLETED -> Unit
            }
        }
        if (item.status == DownloadStatus.RUNNING || item.status == DownloadStatus.PAUSED) {
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { item.progressFraction },
                color = SapphireBlue,
                trackColor = SurfaceElevated,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (item.status == DownloadStatus.COMPLETED && item.verifiedCodec != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Verified: ${item.verifiedCodec}${if (item.verifiedLossless == true) " • Lossless" else ""}",
                style = MaterialTheme.typography.labelSmall,
                color = StatusEmerald,
            )
        }
        item.errorMessage?.let { err ->
            Spacer(modifier = Modifier.height(4.dp))
            Text(err, style = MaterialTheme.typography.bodySmall, color = StatusAmber)
        }
    }
}

@Composable
private fun DiscoveryItemDetailSheet(
    item: DiscoveryResultItem,
    onRequestDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(item.title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
        item.artist?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = SapphireBlue) }
        item.album?.let { Text("Album: $it", style = MaterialTheme.typography.bodySmall, color = TextSecondary) }
        Text("Source: ${item.providerName}", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
        item.audioFormat?.let { Text("Reported format: $it (unverified until downloaded)", style = MaterialTheme.typography.bodySmall, color = TextTertiary) }
        Spacer(modifier = Modifier.height(10.dp))
        if (item.supportsDownload) {
            Button(
                onClick = onRequestDownload,
                colors = ButtonDefaults.buttonColors(containerColor = SapphireBlue),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Download Authorized Audio")
            }
        } else {
            Text(
                "This provider supplies metadata/search only and does not offer authorized direct downloads.",
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
            )
        }
        TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
            Text("Close", color = TextSecondary)
        }
    }
}
