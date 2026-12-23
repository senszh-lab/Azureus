package com.example.ui.screens.lyrics

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.LyricsSearchQuery
import com.example.domain.model.LyricsSearchResult
import com.example.domain.model.LyricsSyncEngine
import com.example.domain.playback.PlaybackState
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.BadgeSurface
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SapphireBlueContainer
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHairline
import com.example.ui.theme.SurfaceHover
import com.example.ui.theme.TabularTimestampStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.util.formatDuration
import kotlin.math.roundToLong

@Composable
fun LyricsOffsetSheetContent(
    offsetMs: Long,
    onNudge: (Long) -> Unit,
    onSetOffset: (Long) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
    ) {
        Text(
            text = stringResource(R.string.lyrics_offset_title),
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.lyrics_offset_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        Spacer(modifier = Modifier.height(18.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceElevated)
                .border(0.75.dp, SurfaceBorderStrong, RoundedCornerShape(14.dp))
                .padding(vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = LyricsSyncEngine.formatOffsetMs(offsetMs),
                    style = TabularTimestampStyle.copy(
                        fontSize = MaterialTheme.typography.headlineMedium.fontSize,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = if (offsetMs == 0L) TextPrimary else SapphireBlue,
                    modifier = Modifier.testTag("lyrics_offset_value"),
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when {
                        offsetMs > 0L -> stringResource(R.string.lyrics_offset_earlier)
                        offsetMs < 0L -> stringResource(R.string.lyrics_offset_later)
                        else -> stringResource(R.string.lyrics_offset_default)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Slider(
            value = offsetMs.coerceIn(-5_000L, 5_000L).toFloat(),
            onValueChange = { raw ->
                val snapped = (raw / 50f).roundToLong() * 50L
                onSetOffset(snapped)
            },
            valueRange = -5_000f..5_000f,
            colors = SliderDefaults.colors(
                thumbColor = TextPrimary,
                activeTrackColor = SapphireBlue,
                inactiveTrackColor = SurfaceHover,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("lyrics_offset_slider"),
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(-500L, -100L, -50L, 50L, 100L, 500L).forEach { delta ->
                val label = if (delta > 0) "+$delta" else "$delta"
                OutlinedButton(
                    onClick = { onNudge(delta) },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("lyrics_offset_nudge_$delta"),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onReset,
                enabled = offsetMs != 0L,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("lyrics_offset_reset"),
            ) {
                Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.lyrics_offset_reset))
            }
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SapphireBlue, contentColor = TextPrimary),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("lyrics_offset_done"),
            ) {
                Text(stringResource(R.string.settings_dismiss))
            }
        }
    }
}

@Composable
fun LyricsSearchSheetContent(
    query: LyricsSearchQuery,
    trackDurationMs: Long,
    isSearching: Boolean,
    results: List<LyricsSearchResult>,
    error: String?,
    providerNames: List<String>,
    onQueryChange: (String, String, String) -> Unit,
    onSearch: () -> Unit,
    onSelectResult: (LyricsSearchResult) -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 680.dp)
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
    ) {
        Text(
            text = stringResource(R.string.lyrics_search_title),
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = if (providerNames.isNotEmpty()) {
                "Provider: ${providerNames.joinToString(", ")} (offline-cached after selection)"
            } else {
                stringResource(R.string.lyrics_no_provider)
            },
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
        )
        Spacer(modifier = Modifier.height(12.dp))

        val fieldColors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = SapphireBlue,
            unfocusedBorderColor = SurfaceBorderStrong,
        )

        OutlinedTextField(
            value = query.title,
            onValueChange = { onQueryChange(it, query.artist, query.album) },
            label = { Text(stringResource(R.string.lyrics_search_track_hint)) },
            singleLine = true,
            colors = fieldColors,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("lyrics_search_title_input"),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = query.artist,
                onValueChange = { onQueryChange(query.title, it, query.album) },
                label = { Text(stringResource(R.string.lyrics_search_artist_hint)) },
                singleLine = true,
                colors = fieldColors,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("lyrics_search_artist_input"),
            )
            OutlinedTextField(
                value = query.album,
                onValueChange = { onQueryChange(query.title, query.artist, it) },
                label = { Text(stringResource(R.string.lyrics_search_album_hint)) },
                singleLine = true,
                colors = fieldColors,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("lyrics_search_album_input"),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))

        Button(
            onClick = onSearch,
            enabled = !isSearching && query.hasCriteria,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SapphireBlue, contentColor = TextPrimary),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("lyrics_search_submit"),
        ) {
            if (isSearching) {
                CircularProgressIndicator(color = TextPrimary, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.lyrics_searching))
            } else {
                Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.lyrics_search_online))
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (!error.isNullOrBlank() && results.isEmpty() && !isSearching) {
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = StatusAmber,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(results, key = { idx, item -> "${item.providerId}_${item.providerTrackId}_$idx" }) { _, item ->
                val durationMatch = LyricsSyncEngine.matchesDuration(trackDurationMs, item.durationSec)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceElevated)
                        .border(0.5.dp, SurfaceBorderStrong, RoundedCornerShape(12.dp))
                        .clickable { onSelectResult(item) }
                        .padding(12.dp)
                        .testTag("lyrics_result_${item.providerTrackId}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val badgeLabel = when {
                            item.isInstrumental -> "INSTRUMENTAL"
                            item.hasSyncedLyrics -> "SYNCED"
                            else -> "PLAIN"
                        }
                        val badgeColor = when {
                            item.hasSyncedLyrics -> SapphireBlue
                            item.isInstrumental -> StatusAmber
                            else -> TextSecondary
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(BadgeSurface)
                                .border(0.5.dp, badgeColor.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(badgeLabel, style = MaterialTheme.typography.labelSmall, color = badgeColor)
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = listOfNotNull(item.artist, item.album).joinToString(" — "),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(item.attribution, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
                        item.durationSec?.let { durSec ->
                            Text(
                                text = formatDuration((durSec * 1000.0).toLong()),
                                style = TabularTimestampStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                                color = if (durationMatch) StatusEmerald else TextTertiary,
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        TextButton(
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.End)
                .height(48.dp),
        ) {
            Text(stringResource(R.string.playlist_cancel), color = TextSecondary)
        }
    }
}

@Composable
fun LyricsEditorScreen(
    playback: PlaybackState,
    initialText: String,
    initialLanguage: String?,
    initialInstrumental: Boolean,
    hasExistingManualLyrics: Boolean,
    onBack: () -> Unit,
    onImportFile: () -> Unit,
    onSave: (rawText: String, language: String?, isInstrumental: Boolean) -> Unit,
    onDeleteManual: () -> Unit,
    onTogglePlayPause: () -> Unit,
) {
    BackHandler(onBack = onBack)

    var editorText by remember(initialText) { mutableStateOf(initialText) }
    var language by remember(initialLanguage) { mutableStateOf(initialLanguage.orEmpty()) }
    var isInstrumental by remember(initialInstrumental) { mutableStateOf(initialInstrumental) }
    var syncCreatorMode by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // Interactive tap-to-sync line state
    val syncLines = remember { mutableStateListOf<Pair<Long?, String>>() }
    var activeSyncIndex by remember { mutableIntStateOf(0) }

    val enterSyncMode = {
        syncLines.clear()
        val rawLines = editorText.replace("\r\n", "\n").split('\n')
        for (raw in rawLines) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            val stripped = trimmed.replace(Regex("""^\[\d{1,3}:[0-5]?\d(?:[.:]\d{1,3})?]\s*"""), "")
            if (stripped.isNotBlank()) {
                syncLines.add(null to stripped)
            }
        }
        activeSyncIndex = 0
        syncCreatorMode = true
    }

    val applyStampedLinesToText = {
        val sb = StringBuilder()
        for ((ts, text) in syncLines) {
            if (ts != null) {
                sb.append(LyricsSyncEngine.formatLrcTimestamp(ts)).append(' ')
            }
            sb.appendLine(text)
        }
        editorText = sb.toString().trimEnd()
        syncCreatorMode = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("lyrics_editor_screen"),
    ) {
        // Editor Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("lyrics_editor_back"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = TextPrimary,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.lyrics_edit_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
                playback.currentTrack?.let {
                    Text(
                        text = it.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = onImportFile,
                modifier = Modifier.testTag("lyrics_editor_import"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.FileOpen,
                    contentDescription = stringResource(R.string.lyrics_import_file),
                    tint = SapphireBlue,
                )
            }
            if (hasExistingManualLyrics) {
                IconButton(
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier.testTag("lyrics_editor_delete"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.lyrics_delete_manual),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline)

        // Mode selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = !syncCreatorMode,
                onClick = { syncCreatorMode = false },
                label = { Text(stringResource(R.string.lyrics_editor_tab_text)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SapphireBlueContainer,
                    selectedLabelColor = SapphireBlue,
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("lyrics_editor_mode_text"),
            )
            FilterChip(
                selected = syncCreatorMode,
                onClick = { if (!syncCreatorMode) enterSyncMode() },
                label = { Text(stringResource(R.string.lyrics_editor_tab_sync)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SapphireBlueContainer,
                    selectedLabelColor = SapphireBlue,
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("lyrics_editor_mode_sync"),
            )
        }

        if (!syncCreatorMode) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceCard)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = SapphireBlue, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.lyrics_mark_instrumental),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                        )
                    }
                    Switch(
                        checked = isInstrumental,
                        onCheckedChange = { isInstrumental = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = SapphireBlue),
                        modifier = Modifier.testTag("lyrics_editor_instrumental_switch"),
                    )
                }

                OutlinedTextField(
                    value = language,
                    onValueChange = { language = it.take(32) },
                    label = { Text(stringResource(R.string.lyrics_language_hint)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SapphireBlue,
                        unfocusedBorderColor = SurfaceBorderStrong,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (!isInstrumental) {
                    OutlinedTextField(
                        value = editorText,
                        onValueChange = { editorText = it },
                        label = { Text(stringResource(R.string.lyrics_editor_content_hint)) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SapphireBlue,
                            unfocusedBorderColor = SurfaceBorderStrong,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("lyrics_editor_textfield"),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        } else {
            // Interactive Tap-to-Sync timestamp creator
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceCard)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onTogglePlayPause) {
                            Icon(
                                imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = SapphireBlue,
                            )
                        }
                        Text(
                            text = formatDuration(playback.positionMs),
                            style = TabularTimestampStyle.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize),
                            color = TextPrimary,
                        )
                    }
                    TextButton(
                        onClick = { applyStampedLinesToText() },
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text(stringResource(R.string.lyrics_apply_timestamps), color = SapphireBlue)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (syncLines.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.lyrics_sync_empty_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        itemsIndexed(syncLines) { idx, (ts, lineText) ->
                            val isSelected = idx == activeSyncIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) SapphireBlueContainer else SurfaceCard)
                                    .border(
                                        0.75.dp,
                                        if (isSelected) SapphireBlue else Color.Transparent,
                                        RoundedCornerShape(10.dp),
                                    )
                                    .clickable { activeSyncIndex = idx }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (ts != null) LyricsSyncEngine.formatLrcTimestamp(ts) else "[--:--.--]",
                                    style = TabularTimestampStyle,
                                    color = if (ts != null) SapphireBlue else TextTertiary,
                                    modifier = Modifier.width(88.dp),
                                )
                                Text(
                                    text = lineText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isSelected) TextPrimary else TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            if (activeSyncIndex in syncLines.indices) {
                                val (_, txt) = syncLines[activeSyncIndex]
                                syncLines[activeSyncIndex] = playback.positionMs to txt
                                if (activeSyncIndex < syncLines.lastIndex) {
                                    activeSyncIndex++
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SapphireBlue, contentColor = TextPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("lyrics_stamp_time_button"),
                    ) {
                        Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.lyrics_stamp_timestamp), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }

        // Save bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onBack,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Text(stringResource(R.string.playlist_cancel), color = TextPrimary)
            }
            Button(
                onClick = {
                    if (syncCreatorMode) {
                        applyStampedLinesToText()
                    }
                    onSave(editorText, language.ifBlank { null }, isInstrumental)
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SapphireBlue, contentColor = TextPrimary),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("lyrics_editor_save"),
            ) {
                Text(stringResource(R.string.playlist_save))
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = SurfaceCard,
            title = { Text(stringResource(R.string.lyrics_delete_confirm_title)) },
            text = { Text(stringResource(R.string.lyrics_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteManual()
                    },
                    modifier = Modifier.testTag("lyrics_delete_confirm_button"),
                ) {
                    Text(stringResource(R.string.playlist_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.playlist_cancel), color = TextSecondary)
                }
            },
        )
    }
}
