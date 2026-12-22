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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.model.ExtensionCatalogItem
import com.example.domain.model.ExtensionCategory
import com.example.domain.model.ExtensionCompatibilityStatus
import com.example.domain.model.ExtensionInstallState
import com.example.domain.model.ExtensionRepositoryInfo
import com.example.domain.model.MornyeOfficialConfig
import com.example.domain.model.RegistryExtensionEntry
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SapphireBlueContainer
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHairline
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.viewmodel.ExtensionsUiState
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ExtensionsStoreTab(
    state: ExtensionsUiState,
    bottomPadding: Dp,
    onSelectCategory: (ExtensionCategory) -> Unit,
    onRefresh: () -> Unit,
    onInstallOrUpdate: (RegistryExtensionEntry) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onOpenDetails: (ExtensionCatalogItem) -> Unit,
) {
    val filtered = remember(state.catalogItems, state.selectedCategory) {
        state.catalogItems.filter { item ->
            val e = item.entry
            when (state.selectedCategory) {
                ExtensionCategory.ALL -> true
                ExtensionCategory.MUSIC_PROVIDERS -> e.supportsDownloads || e.supportsMetadata
                ExtensionCategory.METADATA -> e.supportsMetadata
                ExtensionCategory.SEARCH -> e.supportsSearch
                ExtensionCategory.DOWNLOADS -> e.supportsDownloads
                ExtensionCategory.INSTALLED -> item.installed != null
                ExtensionCategory.UPDATES -> item.installState == ExtensionInstallState.UPDATE_AVAILABLE
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("extensions_store_tab"),
        contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding),
    ) {
        item(key = "ext_categories") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExtensionCategory.entries.forEach { cat ->
                    val selected = state.selectedCategory == cat
                    val badgeCount = if (cat == ExtensionCategory.UPDATES) state.updatesCount else 0
                    val label = if (badgeCount > 0) "${cat.label} ($badgeCount)" else cat.label
                    Surface(
                        onClick = { onSelectCategory(cat) },
                        shape = RoundedCornerShape(50),
                        color = if (selected) SapphireBlueContainer else SurfaceCard,
                        modifier = Modifier
                            .border(
                                0.5.dp,
                                if (selected) SapphireBlue.copy(alpha = 0.7f) else SurfaceHairline,
                                RoundedCornerShape(50),
                            )
                            .testTag("ext_cat_${cat.filterKey}"),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) SapphireBlue else TextSecondary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item(key = "ext_empty") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Extension,
                        contentDescription = null,
                        tint = TextTertiary,
                        modifier = Modifier.size(36.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (state.catalogItems.isEmpty()) {
                            "No extensions cached yet"
                        } else {
                            "No extensions in ${state.selectedCategory.label}"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Sync the official Mornye JavaScript registry to browse available .sflx extensions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onRefresh,
                        enabled = !state.isRefreshingRepos,
                        colors = ButtonDefaults.buttonColors(containerColor = SapphireBlue),
                        modifier = Modifier.height(48.dp).testTag("ext_sync_button"),
                    ) {
                        if (state.isRefreshingRepos) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Text("Sync Mornye Repository")
                        }
                    }
                }
            }
        } else {
            items(filtered, key = { "${it.entry.repositoryId}:${it.entry.id}" }) { item ->
                ExtensionCatalogRow(
                    item = item,
                    onClick = { onOpenDetails(item) },
                    onInstallOrUpdate = { onInstallOrUpdate(item.entry) },
                    onToggleEnabled = { enabled -> onToggleEnabled(item.entry.id, enabled) },
                )
            }
        }
    }
}

@Composable
private fun ExtensionCatalogRow(
    item: ExtensionCatalogItem,
    onClick: () -> Unit,
    onInstallOrUpdate: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
) {
    val e = item.entry
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceCard)
            .border(0.5.dp, SurfaceHairline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
            .testTag("ext_card_${e.id}"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(SurfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                if (e.iconUrl != null) {
                    AsyncImage(
                        model = e.iconUrl,
                        contentDescription = "${e.displayName} icon",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Extension,
                        contentDescription = null,
                        tint = SapphireBlue,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = e.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append("v${e.version}")
                        e.author?.let { append(" • $it") }
                        append(" • ${e.category.replaceFirstChar { c -> c.uppercase() }}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.installed != null) {
                Switch(
                    checked = item.installed.isEnabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(checkedTrackColor = SapphireBlue),
                )
            }
        }
        if (e.description.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = e.description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val statusColor = when {
                item.installState == ExtensionInstallState.UNSUPPORTED -> StatusAmber
                item.compatibility.status == ExtensionCompatibilityStatus.COMPATIBLE -> StatusEmerald
                else -> SapphireBlue
            }
            val statusLabel = when (item.installState) {
                ExtensionInstallState.UNSUPPORTED -> "Unsupported Runtime"
                ExtensionInstallState.INSTALLED -> "Installed • ${item.installed?.compatibilityStatus?.label ?: "Ready"}"
                ExtensionInstallState.UPDATE_AVAILABLE -> "Update Available"
                ExtensionInstallState.INSTALLING -> "Installing…"
                ExtensionInstallState.NOT_INSTALLED -> "JS • ${item.compatibility.status.label}"
            }
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = statusColor,
            )

            when (item.installState) {
                ExtensionInstallState.NOT_INSTALLED -> TextButton(
                    onClick = onInstallOrUpdate,
                    modifier = Modifier.testTag("ext_install_${e.id}"),
                ) { Text("Install", color = SapphireBlue) }
                ExtensionInstallState.UPDATE_AVAILABLE -> TextButton(
                    onClick = onInstallOrUpdate,
                    modifier = Modifier.testTag("ext_update_${e.id}"),
                ) { Text("Update", color = SapphireBlue) }
                ExtensionInstallState.INSTALLING -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = SapphireBlue,
                )
                ExtensionInstallState.INSTALLED -> Text(
                    text = "Details",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                )
                ExtensionInstallState.UNSUPPORTED -> Text(
                    text = "Python N/A",
                    style = MaterialTheme.typography.labelMedium,
                    color = StatusAmber,
                )
            }
        }
    }
}

@Composable
internal fun RepositoryTab(
    state: ExtensionsUiState,
    bottomPadding: Dp,
    onRefreshAll: () -> Unit,
    onRefreshSingle: (String) -> Unit,
    onAddRepository: (String, String) -> Unit,
    onRemoveRepository: (String) -> Unit,
) {
    var showAddDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("repository_tab"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp).let {
            PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = bottomPadding)
        },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "repo_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onRefreshAll,
                    enabled = !state.isRefreshingRepos,
                    colors = ButtonDefaults.buttonColors(containerColor = SapphireBlue),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("repo_refresh_all"),
                ) {
                    if (state.isRefreshingRepos) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                    } else {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("Refresh")
                }
                OutlinedButton(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("repo_add_button"),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp), tint = SapphireBlue)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Repo", color = SapphireBlue)
                }
            }
        }

        items(state.repositories, key = { it.id }) { repo ->
            RepositoryCard(
                repo = repo,
                isRefreshing = state.isRefreshingRepos,
                onRefresh = { onRefreshSingle(repo.id) },
                onRemove = { onRemoveRepository(repo.id) },
            )
        }

        item(key = "repo_compat_notice") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceCard)
                    .border(0.5.dp, SurfaceHairline, RoundedCornerShape(14.dp))
                    .padding(14.dp),
            ) {
                Text("Compatibility Policy", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Azureus connects to the official Mornye JavaScript registry (registry.json) and executes supported .sflx packages inside a sandboxed ${MornyeOfficialConfig.JS_RUNTIME_ENGINE} ${MornyeOfficialConfig.JS_RUNTIME_VERSION} interpreter. Python registries (registry-python.json) and unsupported desktop helpers are rejected.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = SurfaceCard,
            title = { Text("Add Compatible Repository") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enter an HTTPS Mornye JavaScript registry.json URL. Python registries are not supported.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Repository Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("repo_add_name"),
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("Registry HTTPS URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("repo_add_url"),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onAddRepository(name, url)
                        showAddDialog = false
                    },
                    enabled = url.isNotBlank(),
                ) { Text("Validate & Add", color = SapphireBlue) }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun RepositoryCard(
    repo: ExtensionRepositoryInfo,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onRemove: () -> Unit,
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
            Icon(
                imageVector = if (repo.isOfficial) Icons.Outlined.VerifiedUser else Icons.Outlined.Extension,
                contentDescription = null,
                tint = SapphireBlue,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(repo.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    text = repo.registryUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onRefresh, enabled = !isRefreshing) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh repository", tint = TextSecondary)
            }
            if (!repo.isOfficial) {
                IconButton(onClick = onRemove) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove repository", tint = TextSecondary)
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "${repo.extensionCount} extensions",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
            )
            repo.schemaVersion?.let {
                Text("Schema v$it", style = MaterialTheme.typography.labelMedium, color = TextTertiary)
            }
            repo.lastSyncedAtMs?.let { ts ->
                val formatted = remember(ts) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ts)) }
                Text("Synced $formatted", style = MaterialTheme.typography.labelMedium, color = TextTertiary)
            }
        }
        repo.lastError?.let { err ->
            Spacer(modifier = Modifier.height(6.dp))
            Text(err, style = MaterialTheme.typography.bodySmall, color = StatusAmber)
        }
    }
}

@Composable
internal fun ExtensionDetailSheetContent(
    item: ExtensionCatalogItem,
    onInstallOrUpdate: () -> Unit,
    onUninstall: () -> Unit,
    onRollback: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleIncludeInSearch: (Boolean) -> Unit,
    onMovePriority: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val e = item.entry
    val inst = item.installed
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(e.displayName, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            "v${e.version}${e.author?.let { " • $it" }.orEmpty()} • ${e.category}",
            style = MaterialTheme.typography.bodySmall,
            color = SapphireBlue,
        )
        if (e.description.isNotBlank()) {
            Text(e.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
        HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline)

        Text("Compatibility Report", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(item.compatibility.summary, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        if (item.compatibility.unsupportedFeatures.isNotEmpty()) {
            item.compatibility.unsupportedFeatures.forEach { note ->
                Text("• $note", style = MaterialTheme.typography.bodySmall, color = StatusAmber)
            }
        }
        if (e.sha256.isNotBlank()) {
            Text("SHA-256: ${e.sha256.take(24)}…", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
        }
        e.minAppVersion?.let {
            Text("Min Mornye Version: $it", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
        }

        if (inst != null) {
            HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline)
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Enabled", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                Switch(checked = inst.isEnabled, onCheckedChange = onToggleEnabled, colors = SwitchDefaults.colors(checkedTrackColor = SapphireBlue))
            }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Include in Discover search", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                Switch(checked = inst.includeInSearch, onCheckedChange = onToggleIncludeInSearch, colors = SwitchDefaults.colors(checkedTrackColor = SapphireBlue))
            }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Search priority (#${inst.priority + 1})", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                Row {
                    IconButton(onClick = { onMovePriority(true) }) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Increase priority", tint = TextSecondary)
                    }
                    IconButton(onClick = { onMovePriority(false) }) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Decrease priority", tint = TextSecondary)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (inst == null && item.compatibility.canInstall) {
                Button(
                    onClick = onInstallOrUpdate,
                    colors = ButtonDefaults.buttonColors(containerColor = SapphireBlue),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) { Text("Install") }
            } else if (item.installState == ExtensionInstallState.UPDATE_AVAILABLE) {
                Button(
                    onClick = onInstallOrUpdate,
                    colors = ButtonDefaults.buttonColors(containerColor = SapphireBlue),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) { Text("Update") }
            }
            if (inst != null) {
                if (inst.previousVersion != null) {
                    OutlinedButton(onClick = onRollback, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Rollback")
                    }
                }
                OutlinedButton(onClick = onUninstall, modifier = Modifier.weight(1f).height(48.dp)) {
                    Text("Uninstall", color = StatusAmber)
                }
            }
        }
        TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
            Text("Done", color = TextSecondary)
        }
    }
}
