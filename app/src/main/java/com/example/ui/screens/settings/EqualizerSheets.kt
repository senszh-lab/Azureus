package com.example.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.eq.EqParsingUtils
import com.example.domain.eq.FrequencyMapper
import com.example.domain.model.EqCompatibilityStatus
import com.example.domain.model.EqExportFormat
import com.example.domain.model.EqImportPreview
import com.example.domain.model.EqMode
import com.example.domain.model.EqPreset
import com.example.domain.model.EqPresetCategory
import com.example.domain.model.EqualizerState
import com.example.domain.model.ParametricFilter
import com.example.ui.theme.BadgeSurface
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SapphireBlueContainer
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHairline
import com.example.ui.theme.TabularTimestampStyle
import com.example.ui.theme.TextTertiary
import kotlin.math.roundToInt

/**
 * Full interactive Equalizer & Preset Library sheet replacing the Step 01 placeholder.
 * Integrates live Graphic (10-band) & Parametric EQ, Preamp, response graph,
 * Built-in / Custom / Imported preset library, and SAF Import / Export triggers.
 */
@Composable
fun EqualizerSheetContent(
    eqState: EqualizerState,
    presets: List<EqPreset>,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectMode: (EqMode) -> Unit,
    onPreampChange: (Float) -> Unit,
    onGraphicBandChange: (Int, Float) -> Unit,
    onToggleParametricFilter: (String, Boolean) -> Unit,
    onParametricFilterGainChange: (String, Float) -> Unit,
    onResetFlat: () -> Unit,
    onApplyPreset: (EqPreset) -> Unit,
    onSaveCurrentAsCustom: (String) -> Unit,
    onRenamePreset: (String, String) -> Unit,
    onDuplicatePreset: (EqPreset) -> Unit,
    onDeletePreset: (String) -> Unit,
    onRequestImportFile: () -> Unit,
    onRequestExportPreset: (EqPreset) -> Unit,
    onRequestExportCurrent: () -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Controls, 1 = Presets
    var showSaveDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<EqPreset?>(null) }
    var deleteTarget by remember { mutableStateOf<EqPreset?>(null) }

    val responseCurve = remember(eqState.mode, eqState.graphicBands10, eqState.parametricFilters, eqState.preampDb) {
        if (eqState.mode == EqMode.PARAMETRIC && eqState.parametricFilters.isNotEmpty()) {
            FrequencyMapper.buildParametricResponseCurve(eqState.parametricFilters, eqState.preampDb)
        } else {
            FrequencyMapper.buildGraphic10ResponseCurve(eqState.normalizedBands10, eqState.preampDb)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 660.dp)
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
    ) {
        // Header row: Title + Enable toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_equalizer),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = eqState.activePresetName?.takeIf { it.isNotBlank() } ?: "Custom",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (eqState.isEnabled) SapphireBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(
                checked = eqState.isEnabled,
                onCheckedChange = onToggleEnabled,
                colors = SwitchDefaults.colors(checkedTrackColor = SapphireBlue),
                modifier = Modifier.testTag("eq_enable_switch"),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Import / Export SAF action bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onRequestImportFile,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("eq_import_button"),
            ) {
                Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp), tint = SapphireBlue)
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.eq_import), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            }
            OutlinedButton(
                onClick = onRequestExportCurrent,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("eq_export_button"),
            ) {
                Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp), tint = SapphireBlue)
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.eq_export), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Segmented tabs: EQ Controls / Preset Library
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(SurfaceElevated)
                .padding(3.dp),
        ) {
            listOf(stringResource(R.string.eq_tab_controls), stringResource(R.string.eq_tab_presets)).forEachIndexed { idx, label ->
                val active = selectedSection == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) SapphireBlueContainer else androidx.compose.ui.graphics.Color.Transparent)
                        .border(
                            width = if (active) 0.75.dp else 0.dp,
                            color = if (active) SapphireBlue.copy(alpha = 0.7f) else androidx.compose.ui.graphics.Color.Transparent,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .clickable { selectedSection = idx }
                        .testTag(if (idx == 0) "eq_tab_controls" else "eq_tab_presets"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) SapphireBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Scrollable content area
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (selectedSection == 0) {
                EqFrequencyGraph(
                    curvePoints = responseCurve,
                    height = 112.dp,
                    accentActive = eqState.isEnabled,
                )

                // Mode selector (Graphic / Parametric)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EqMode.entries.forEach { mode ->
                        val active = eqState.mode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) SapphireBlueContainer.copy(alpha = 0.65f) else SurfaceElevated)
                                .border(
                                    width = 1.dp,
                                    color = if (active) SapphireBlue else SurfaceBorderStrong.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .clickable { onSelectMode(mode) }
                                .testTag("eq_mode_${mode.name}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (mode == EqMode.GRAPHIC) "10-Band Graphic" else "Parametric (${eqState.parametricFilters.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) SapphireBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Preamp slider
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceElevated)
                        .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(R.string.eq_preamp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            text = EqParsingUtils.formatDb(eqState.preampDb),
                            style = TabularTimestampStyle.copy(fontSize = MaterialTheme.typography.labelLarge.fontSize),
                            color = SapphireBlue,
                        )
                    }
                    Slider(
                        value = eqState.preampDb.coerceIn(-12f, 12f),
                        onValueChange = { onPreampChange((it * 2f).roundToInt() / 2f) },
                        valueRange = -12f..12f,
                        colors = SliderDefaults.colors(
                            thumbColor = SapphireBlue,
                            activeTrackColor = SapphireBlue,
                            inactiveTrackColor = SurfaceBorderStrong,
                        ),
                        modifier = Modifier.testTag("eq_preamp_slider"),
                    )
                }

                if (eqState.mode == EqMode.GRAPHIC) {
                    // 10-band graphic controls
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceElevated)
                            .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        FrequencyMapper.AZUREUS_10_BAND_LABELS.forEachIndexed { idx, label ->
                            val value = eqState.normalizedBands10[idx]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${label}Hz",
                                    style = TabularTimestampStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                                    color = TextTertiary,
                                    modifier = Modifier.width(46.dp),
                                )
                                Slider(
                                    value = value.coerceIn(-15f, 15f),
                                    onValueChange = { onGraphicBandChange(idx, (it * 2f).roundToInt() / 2f) },
                                    valueRange = -15f..15f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = SapphireBlue,
                                        activeTrackColor = SapphireBlue,
                                        inactiveTrackColor = SurfaceBorderStrong,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = EqParsingUtils.formatDb(value),
                                    style = TabularTimestampStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                                    color = if (kotlin.math.abs(value) > 0.05f) MaterialTheme.colorScheme.onSurface else TextTertiary,
                                    modifier = Modifier.width(54.dp),
                                )
                            }
                        }
                    }
                } else {
                    // Parametric filter list
                    if (eqState.parametricFilters.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(SurfaceElevated)
                                .padding(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.eq_no_parametric_filters),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            eqState.parametricFilters.forEach { filter ->
                                ParametricFilterCard(
                                    filter = filter,
                                    onToggle = { onToggleParametricFilter(filter.id, it) },
                                    onGainChange = { onParametricFilterGainChange(filter.id, it) },
                                )
                            }
                        }
                    }
                }

                // Bottom quick actions: Flat / Save as Custom
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onResetFlat,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("eq_reset_flat"),
                    ) {
                        Text(stringResource(R.string.eq_reset_flat), style = MaterialTheme.typography.labelLarge)
                    }
                    Button(
                        onClick = { showSaveDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SapphireBlueContainer,
                            contentColor = SapphireBlue,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .border(0.75.dp, SapphireBlue.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            .testTag("eq_save_custom"),
                    ) {
                        Text(stringResource(R.string.eq_save_custom), style = MaterialTheme.typography.labelLarge)
                    }
                }
            } else {
                // Preset Library organized by Built-in, Custom, Imported
                val imported = presets.filter { it.category == EqPresetCategory.IMPORTED }
                val custom = presets.filter { it.category == EqPresetCategory.CUSTOM }
                val builtIn = presets.filter { it.category == EqPresetCategory.BUILT_IN }

                PresetSectionBlock(
                    title = stringResource(R.string.eq_section_imported),
                    presets = imported,
                    activePresetId = eqState.activePresetId,
                    emptyText = stringResource(R.string.eq_no_imported_presets),
                    onSelect = onApplyPreset,
                    onRename = { renameTarget = it },
                    onDuplicate = onDuplicatePreset,
                    onDelete = { deleteTarget = it },
                    onExport = onRequestExportPreset,
                )

                PresetSectionBlock(
                    title = stringResource(R.string.eq_section_custom),
                    presets = custom,
                    activePresetId = eqState.activePresetId,
                    emptyText = stringResource(R.string.eq_no_custom_presets),
                    onSelect = onApplyPreset,
                    onRename = { renameTarget = it },
                    onDuplicate = onDuplicatePreset,
                    onDelete = { deleteTarget = it },
                    onExport = onRequestExportPreset,
                )

                PresetSectionBlock(
                    title = stringResource(R.string.eq_section_builtin),
                    presets = builtIn,
                    activePresetId = eqState.activePresetId,
                    emptyText = "",
                    onSelect = onApplyPreset,
                    onRename = null,
                    onDuplicate = onDuplicatePreset,
                    onDelete = null,
                    onExport = onRequestExportPreset,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Button(
            onClick = onDismiss,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("settings_sheet_done"),
        ) {
            Text(stringResource(R.string.settings_dismiss), style = MaterialTheme.typography.labelLarge)
        }
    }

    if (showSaveDialog) {
        PresetNameDialog(
            title = stringResource(R.string.eq_save_custom),
            initialName = "",
            confirmLabel = stringResource(R.string.playlist_save),
            onConfirm = { name ->
                onSaveCurrentAsCustom(name)
                showSaveDialog = false
            },
            onDismiss = { showSaveDialog = false },
        )
    }

    renameTarget?.let { target ->
        PresetNameDialog(
            title = stringResource(R.string.eq_rename_preset),
            initialName = target.name,
            confirmLabel = stringResource(R.string.playlist_save),
            onConfirm = { newName ->
                onRenamePreset(target.id, newName)
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = SurfaceCard,
            title = { Text(stringResource(R.string.eq_delete_preset_title)) },
            text = { Text(stringResource(R.string.eq_delete_preset_message, target.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeletePreset(target.id)
                        deleteTarget = null
                    }
                ) {
                    Text(stringResource(R.string.playlist_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.playlist_cancel))
                }
            },
        )
    }
}

@Composable
private fun ParametricFilterCard(
    filter: ParametricFilter,
    onToggle: (Boolean) -> Unit,
    onGainChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceElevated)
            .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .background(BadgeSurface, RoundedCornerShape(6.dp))
                        .border(0.5.dp, SapphireBlue.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(filter.type.shortCode, style = MaterialTheme.typography.labelSmall, color = SapphireBlue)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${filter.frequencyHz.toInt()} Hz • Q ${String.format(java.util.Locale.US, "%.2f", filter.qFactor)}",
                    style = TabularTimestampStyle.copy(fontSize = MaterialTheme.typography.labelMedium.fontSize),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Switch(
                checked = filter.enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(checkedTrackColor = SapphireBlue),
            )
        }
        if (filter.type.usesGain) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { onGainChange((filter.gainDb - 0.5f).coerceIn(-24f, 24f)) },
                    enabled = filter.enabled,
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease gain", modifier = Modifier.size(18.dp))
                }
                Text(
                    text = EqParsingUtils.formatDb(filter.gainDb),
                    style = TabularTimestampStyle.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize),
                    color = if (filter.enabled) SapphireBlue else TextTertiary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { onGainChange((filter.gainDb + 0.5f).coerceIn(-24f, 24f)) },
                    enabled = filter.enabled,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Increase gain", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun PresetSectionBlock(
    title: String,
    presets: List<EqPreset>,
    activePresetId: String?,
    emptyText: String,
    onSelect: (EqPreset) -> Unit,
    onRename: ((EqPreset) -> Unit)?,
    onDuplicate: (EqPreset) -> Unit,
    onDelete: ((EqPreset) -> Unit)?,
    onExport: (EqPreset) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp),
        )
        if (presets.isEmpty() && emptyText.isNotBlank()) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        } else {
            presets.forEach { preset ->
                val isSelected = preset.id == activePresetId
                var menuOpen by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) SapphireBlueContainer.copy(alpha = 0.55f) else SurfaceElevated)
                        .border(
                            width = if (isSelected) 1.dp else 0.5.dp,
                            color = if (isSelected) SapphireBlue else SurfaceBorderStrong.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(12.dp),
                        )
                        .clickable { onSelect(preset) }
                        .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
                        .testTag("eq_preset_${preset.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = preset.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isSelected) SapphireBlue else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = buildList {
                            add(preset.mode.label)
                            if (preset.mode == EqMode.PARAMETRIC) add("${preset.parametricFilters.size} filters")
                            else add("${preset.originalBandCount} bands")
                            preset.sourceApp?.takeIf { it.isNotBlank() && preset.category == EqPresetCategory.IMPORTED }?.let(::add)
                        }.joinToString(" • ")
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = SapphireBlue,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Preset options", tint = TextTertiary, modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            containerColor = SurfaceCard,
                        ) {
                            DropdownMenuItem(
                                text = { Text("Export") },
                                leadingIcon = { Icon(Icons.Outlined.FileDownload, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onExport(preset)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Duplicate") },
                                leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onDuplicate(preset)
                                },
                            )
                            if (onRename != null) {
                                DropdownMenuItem(
                                    text = { Text("Rename") },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        onRename(preset)
                                    },
                                )
                            }
                            if (onDelete != null) {
                                DropdownMenuItem(
                                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        menuOpen = false
                                        onDelete(preset)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Step 06 Import Preview Sheet displayed before applying or saving any imported EQ configuration.
 */
@Composable
fun EqImportPreviewSheetContent(
    preview: EqImportPreview,
    onApply: (String, Boolean) -> Unit,
    onSaveAsCustom: (String, Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    var presetName by remember(preview) { mutableStateOf(preview.preset.name) }
    var convertParametricToGraphic by remember(preview) { mutableStateOf(false) }

    val statusColor = when (preview.compatibilityStatus) {
        EqCompatibilityStatus.FULL -> StatusEmerald
        EqCompatibilityStatus.MAPPED_TO_GRAPHIC -> SapphireBlue
        EqCompatibilityStatus.PARTIAL_WITH_WARNINGS -> StatusAmber
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 28.dp)
            .testTag("eq_import_preview_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.eq_import_preview_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )

        // Editable preset name
        OutlinedTextField(
            value = presetName,
            onValueChange = { presetName = it.take(64) },
            label = { Text(stringResource(R.string.eq_preset_name_label)) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = SapphireBlue,
                unfocusedBorderColor = SurfaceBorderStrong,
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("eq_import_name_input"),
        )

        // Compatibility & source summary
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceElevated)
                .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            PreviewInfoRow("Source Format", preview.sourceFormat.displayName, showDivider = true)
            PreviewInfoRow("Source App", preview.sourceApp, showDivider = true)
            PreviewInfoRow(
                if (preview.detectedMode == EqMode.PARAMETRIC) "Filters" else "Bands",
                "${preview.detectedBandCount} (${preview.detectedMode.label})",
                showDivider = true,
            )
            PreviewInfoRow("Preamp", EqParsingUtils.formatDb(preview.preampDb), showDivider = true)
            PreviewInfoRow(
                "Compatibility",
                preview.compatibilityStatus.label,
                valueColor = statusColor,
                showDivider = false,
            )
        }

        // Detected filter types
        if (preview.detectedFilterTypes.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                preview.detectedFilterTypes.forEach { ft ->
                    Box(
                        modifier = Modifier
                            .background(BadgeSurface, RoundedCornerShape(6.dp))
                            .border(0.5.dp, SapphireBlue.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(ft.label, style = MaterialTheme.typography.labelSmall, color = SapphireBlue)
                    }
                }
            }
        }

        // Live frequency response curve preview
        EqFrequencyGraph(
            curvePoints = preview.responseCurve,
            height = 128.dp,
            accentActive = true,
        )

        // Optional explicit conversion ONLY when user requests it for parametric presets
        if (preview.canConvertParametricToGraphic) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceElevated)
                    .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.eq_convert_to_graphic),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.eq_convert_to_graphic_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = convertParametricToGraphic,
                    onCheckedChange = { convertParametricToGraphic = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = SapphireBlue),
                )
            }
        }

        // Conversion warnings
        if (preview.warnings.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(StatusAmber.copy(alpha = 0.10f))
                    .border(0.5.dp, StatusAmber.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StatusAmber, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Conversion Notes", style = MaterialTheme.typography.labelLarge, color = StatusAmber)
                }
                preview.warnings.forEach { warning ->
                    Text("• $warning", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Button(
            onClick = { onApply(presetName, convertParametricToGraphic) },
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SapphireBlue),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("eq_import_apply"),
        ) {
            Text(stringResource(R.string.eq_apply), style = MaterialTheme.typography.labelLarge)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onCancel,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("eq_import_cancel"),
            ) {
                Text(stringResource(R.string.playlist_cancel), style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(
                onClick = { onSaveAsCustom(presetName, convertParametricToGraphic) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("eq_import_save_custom"),
            ) {
                Text(stringResource(R.string.eq_save_custom_short), style = MaterialTheme.typography.labelLarge, color = SapphireBlue)
            }
        }
    }
}

@Composable
fun EqExportFormatSheetContent(
    presetName: String,
    onSelectFormat: (EqExportFormat) -> Unit,
    onDismiss: () -> Unit,
) {
    SheetHeaderFrame(
        title = stringResource(R.string.eq_export_title),
        subtitle = "Export \"$presetName\" to a portable file.",
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            EqExportFormat.entries.forEach { format ->
                val shape = RoundedCornerShape(14.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(SurfaceElevated)
                        .border(0.75.dp, SurfaceBorderStrong.copy(alpha = 0.6f), shape)
                        .clickable { onSelectFormat(format) }
                        .padding(14.dp)
                        .testTag("eq_export_format_${format.name}"),
                ) {
                    Text(format.displayName, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(format.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PreviewInfoRow(
    label: String,
    value: String,
    showDivider: Boolean,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showDivider) HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline)
    }
}

@Composable
private fun PresetNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(64) },
                placeholder = { Text(stringResource(R.string.eq_preset_name_label)) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SapphireBlue,
                    unfocusedBorderColor = SurfaceBorderStrong,
                ),
                shape = RoundedCornerShape(10.dp),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank(),
            ) {
                Text(confirmLabel, color = SapphireBlue)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.playlist_cancel))
            }
        },
    )
}
