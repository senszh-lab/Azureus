package com.example.ui.screens.settings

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AdvancedAudioSettings
import com.example.domain.model.AudioQualityTier
import com.example.domain.model.EqMode
import com.example.domain.model.EqPreset
import com.example.domain.model.ReplayGainMode
import com.example.domain.model.SleepTimerMode
import com.example.ui.state.AzureusUiState
import com.example.ui.state.SettingsDetailSheet
import com.example.ui.theme.BadgeSurface
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SapphireBlueContainer
import com.example.ui.theme.StatusDiscord
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHairline
import com.example.ui.theme.SurfaceStyle
import com.example.ui.theme.TextTertiary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: AzureusUiState,
    onOpenSheet: (SettingsDetailSheet) -> Unit,
    onDismissSheet: () -> Unit,
    onSelectAudioQuality: (AudioQualityTier) -> Unit,
    onSelectSurfaceStyle: (SurfaceStyle) -> Unit,
    onToggleShowFormatBadges: () -> Unit,
    onOpenScanner: () -> Unit,
    onSetGaplessEnabled: (Boolean) -> Unit = {},
    onSetCrossfadeEnabled: (Boolean) -> Unit = {},
    onSetCrossfadeDurationSec: (Int) -> Unit = {},
    onSetReplayGainMode: (ReplayGainMode) -> Unit = {},
    onSetPlaybackSpeed: (Float) -> Unit = {},
    onStartSleepTimerMinutes: (Int) -> Unit = {},
    onStartSleepTimerEndOfTrack: () -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    onSetEqEnabled: (Boolean) -> Unit = {},
    onSetEqMode: (EqMode) -> Unit = {},
    onSetEqPreamp: (Float) -> Unit = {},
    onSetEqGraphicBand: (Int, Float) -> Unit = { _, _ -> },
    onToggleEqParametricFilter: (String, Boolean) -> Unit = { _, _ -> },
    onSetEqParametricFilterGain: (String, Float) -> Unit = { _, _ -> },
    onResetEqFlat: () -> Unit = {},
    onApplyEqPreset: (EqPreset) -> Unit = {},
    onSaveCurrentEqAsCustom: (String) -> Unit = {},
    onRenameEqPreset: (String, String) -> Unit = { _, _ -> },
    onDuplicateEqPreset: (EqPreset) -> Unit = {},
    onDeleteEqPreset: (String) -> Unit = {},
    onRequestEqImportFile: () -> Unit = {},
    onRequestEqExportPreset: (EqPreset) -> Unit = {},
    onRequestEqExportCurrent: () -> Unit = {},
    onSetDiscordEnabled: (Boolean) -> Unit = {},
    onDiscordApplicationIdChange: (String) -> Unit = {},
    onSetDiscordIncludeAlbum: (Boolean) -> Unit = {},
    onSetDiscordShowElapsed: (Boolean) -> Unit = {},
    onTestDiscordConnection: () -> Unit = {},
    onClearDiscordPresence: () -> Unit = {},
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomContentPadding),
    ) {
        item(key = "settings_header") {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Audio & Playback
        item(key = "section_audio") {
            SettingsGroupHeader(title = stringResource(R.string.settings_section_audio))
            SettingsGroupContainer {
                SettingsRow(
                    icon = Icons.Outlined.GraphicEq,
                    title = stringResource(R.string.settings_audio_quality),
                    subtitle = uiState.selectedAudioQuality.specLabel,
                    onClick = { onOpenSheet(SettingsDetailSheet.AUDIO_QUALITY) },
                    testTag = "settings_audio_quality",
                )
                val eqState = uiState.equalizerState
                val equalizerSubtitle = if (eqState.isEnabled) {
                    val presetName = eqState.activePresetName?.takeIf { it.isNotBlank() } ?: "Custom"
                    "$presetName • ${eqState.mode.label}"
                } else {
                    "Off • 10-band & parametric"
                }
                SettingsRow(
                    icon = Icons.Outlined.Equalizer,
                    title = stringResource(R.string.settings_equalizer),
                    subtitle = equalizerSubtitle,
                    onClick = { onOpenSheet(SettingsDetailSheet.EQUALIZER) },
                    showDivider = false,
                    testTag = "settings_equalizer",
                )
            }
            Spacer(modifier = Modifier.height(22.dp))
        }

        // Advanced Audio (Step 04)
        item(key = "section_advanced_audio") {
            val adv = uiState.playback.advancedAudioSettings
            val sleepTimer = uiState.playback.sleepTimer
            val crossfadeSubtitle = if (adv.crossfadeEnabled) {
                stringResource(R.string.settings_crossfade_active, adv.crossfadeDurationSec)
            } else {
                stringResource(R.string.settings_crossfade_off)
            }
            val sleepSubtitle = when (sleepTimer.mode) {
                SleepTimerMode.OFF -> stringResource(R.string.settings_sleep_timer_off)
                SleepTimerMode.END_OF_TRACK -> stringResource(R.string.settings_sleep_timer_end_of_track)
                SleepTimerMode.DURATION -> formatSleepTimerRemaining(sleepTimer.remainingMs)
            }
            val outputInfo = uiState.playback.outputAudioInfo
            val outputSubtitle = buildList {
                add(outputInfo.deviceTypeLabel)
                outputInfo.formattedVerifiedOutputRate?.let(::add)
            }.joinToString(" • ")

            SettingsGroupHeader(title = stringResource(R.string.settings_section_advanced_audio))
            SettingsGroupContainer {
                SettingsSwitchRow(
                    icon = Icons.Rounded.GraphicEq,
                    title = stringResource(R.string.settings_gapless),
                    subtitle = stringResource(
                        if (adv.gaplessEnabled) R.string.settings_gapless_on_subtitle
                        else R.string.settings_gapless_off_subtitle
                    ),
                    checked = adv.gaplessEnabled,
                    onCheckedChange = onSetGaplessEnabled,
                    testTag = "settings_gapless_switch",
                )
                SettingsRow(
                    icon = Icons.Outlined.Waves,
                    title = stringResource(R.string.settings_crossfade),
                    subtitle = crossfadeSubtitle,
                    onClick = { onOpenSheet(SettingsDetailSheet.CROSSFADE) },
                    testTag = "settings_crossfade",
                )
                SettingsRow(
                    icon = Icons.Outlined.Tune,
                    title = stringResource(R.string.settings_replay_gain),
                    subtitle = adv.replayGainMode.label,
                    onClick = { onOpenSheet(SettingsDetailSheet.REPLAY_GAIN) },
                    testTag = "settings_replay_gain",
                )
                SettingsRow(
                    icon = Icons.Outlined.Speed,
                    title = stringResource(R.string.settings_playback_speed),
                    subtitle = AdvancedAudioSettings.formatSpeed(adv.playbackSpeed),
                    onClick = { onOpenSheet(SettingsDetailSheet.PLAYBACK_SPEED) },
                    testTag = "settings_playback_speed",
                )
                SettingsRow(
                    icon = Icons.Outlined.Timer,
                    title = stringResource(R.string.settings_sleep_timer),
                    subtitle = sleepSubtitle,
                    onClick = { onOpenSheet(SettingsDetailSheet.SLEEP_TIMER) },
                    testTag = "settings_sleep_timer",
                )
                SettingsRow(
                    icon = Icons.Outlined.Headphones,
                    title = stringResource(R.string.settings_audio_output_info),
                    subtitle = outputSubtitle,
                    onClick = { onOpenSheet(SettingsDetailSheet.AUDIO_OUTPUT_INFO) },
                    showDivider = false,
                    testTag = "settings_audio_output_info",
                )
            }
            Spacer(modifier = Modifier.height(22.dp))
        }

        // Connected Services
        item(key = "section_integrations") {
            SettingsGroupHeader(title = stringResource(R.string.settings_section_integrations))
            SettingsGroupContainer {
                val discordRuntime = uiState.discordRuntimeState
                val discordSubtitle = "Rich Presence • ${discordRuntime.status.label}"
                SettingsRow(
                    icon = Icons.Outlined.SportsEsports,
                    iconTint = StatusDiscord,
                    title = stringResource(R.string.settings_discord),
                    subtitle = discordSubtitle,
                    onClick = { onOpenSheet(SettingsDetailSheet.DISCORD) },
                    showDivider = false,
                    testTag = "settings_discord",
                )
            }
            Spacer(modifier = Modifier.height(22.dp))
        }

        // Personalization & Library
        item(key = "section_personalization") {
            SettingsGroupHeader(title = stringResource(R.string.settings_section_personalization))
            SettingsGroupContainer {
                SettingsRow(
                    icon = Icons.Outlined.Palette,
                    title = stringResource(R.string.settings_appearance),
                    subtitle = "${uiState.surfaceStyle.label} • Sapphire Blue",
                    onClick = { onOpenSheet(SettingsDetailSheet.APPEARANCE) },
                    testTag = "settings_appearance",
                )
                SettingsRow(
                    icon = Icons.Outlined.FolderCopy,
                    title = stringResource(R.string.settings_library_management),
                    subtitle = stringResource(R.string.settings_library_management_subtitle),
                    onClick = { onOpenSheet(SettingsDetailSheet.LIBRARY_MANAGEMENT) },
                    testTag = "settings_library_management",
                )
                SettingsRow(
                    icon = Icons.Outlined.BarChart,
                    iconTint = SapphireBlue,
                    title = stringResource(R.string.settings_listening_stats),
                    subtitle = stringResource(R.string.settings_listening_stats_subtitle),
                    onClick = { onOpenSheet(SettingsDetailSheet.LISTENING_STATS) },
                    showDivider = false,
                    testTag = "settings_listening_stats",
                )
            }
            Spacer(modifier = Modifier.height(22.dp))
        }

        // About
        item(key = "section_about") {
            SettingsGroupHeader(title = stringResource(R.string.settings_section_about))
            SettingsGroupContainer {
                SettingsRow(
                    icon = Icons.Outlined.Info,
                    title = stringResource(R.string.settings_about),
                    subtitle = stringResource(R.string.settings_about_subtitle),
                    onClick = { onOpenSheet(SettingsDetailSheet.ABOUT) },
                    showDivider = false,
                    testTag = "settings_about",
                )
            }
            Spacer(modifier = Modifier.height(28.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.app_name).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.app_version_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
            }
        }
    }

    val activeSheet = uiState.activeSettingsSheet
    if (activeSheet != null && activeSheet != SettingsDetailSheet.ABOUT && activeSheet != SettingsDetailSheet.LISTENING_STATS) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismissSheet,
            sheetState = sheetState,
            containerColor = SurfaceCard,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            when (activeSheet) {
                SettingsDetailSheet.AUDIO_QUALITY -> AudioQualitySheetContent(
                    selectedTier = uiState.selectedAudioQuality,
                    onSelectTier = onSelectAudioQuality,
                    onDismiss = onDismissSheet,
                )

                SettingsDetailSheet.EQUALIZER -> EqualizerSheetContent(
                    eqState = uiState.equalizerState,
                    presets = uiState.eqPresets,
                    onToggleEnabled = onSetEqEnabled,
                    onSelectMode = onSetEqMode,
                    onPreampChange = onSetEqPreamp,
                    onGraphicBandChange = onSetEqGraphicBand,
                    onToggleParametricFilter = onToggleEqParametricFilter,
                    onParametricFilterGainChange = onSetEqParametricFilterGain,
                    onResetFlat = onResetEqFlat,
                    onApplyPreset = onApplyEqPreset,
                    onSaveCurrentAsCustom = onSaveCurrentEqAsCustom,
                    onRenamePreset = onRenameEqPreset,
                    onDuplicatePreset = onDuplicateEqPreset,
                    onDeletePreset = onDeleteEqPreset,
                    onRequestImportFile = onRequestEqImportFile,
                    onRequestExportPreset = onRequestEqExportPreset,
                    onRequestExportCurrent = onRequestEqExportCurrent,
                    onDismiss = onDismissSheet,
                )
                SettingsDetailSheet.CROSSFADE -> CrossfadeSheetContent(
                    enabled = uiState.playback.advancedAudioSettings.crossfadeEnabled,
                    durationSec = uiState.playback.advancedAudioSettings.crossfadeDurationSec,
                    onToggleEnabled = onSetCrossfadeEnabled,
                    onDurationChange = onSetCrossfadeDurationSec,
                    onDismiss = onDismissSheet,
                )

                SettingsDetailSheet.REPLAY_GAIN -> ReplayGainSheetContent(
                    selectedMode = uiState.playback.advancedAudioSettings.replayGainMode,
                    currentTrack = uiState.playback.currentTrack,
                    onSelectMode = onSetReplayGainMode,
                    onDismiss = onDismissSheet,
                )

                SettingsDetailSheet.PLAYBACK_SPEED -> PlaybackSpeedSheetContent(
                    currentSpeed = uiState.playback.advancedAudioSettings.playbackSpeed,
                    onSelectSpeed = onSetPlaybackSpeed,
                    onDismiss = onDismissSheet,
                )

                SettingsDetailSheet.SLEEP_TIMER -> SleepTimerSheetContent(
                    sleepTimer = uiState.playback.sleepTimer,
                    onStartMinutes = onStartSleepTimerMinutes,
                    onStartEndOfTrack = onStartSleepTimerEndOfTrack,
                    onCancel = onCancelSleepTimer,
                    onDismiss = onDismissSheet,
                )

                SettingsDetailSheet.AUDIO_OUTPUT_INFO -> AudioOutputInfoSheetContent(
                    outputInfo = uiState.playback.outputAudioInfo,
                    currentTrack = uiState.playback.currentTrack,
                    onDismiss = onDismissSheet,
                )

                SettingsDetailSheet.DISCORD -> DiscordRichPresenceSheetContent(
                    config = uiState.discordConfig,
                    runtimeState = uiState.discordRuntimeState,
                    onToggleEnabled = onSetDiscordEnabled,
                    onApplicationIdChange = onDiscordApplicationIdChange,
                    onToggleIncludeAlbum = onSetDiscordIncludeAlbum,
                    onToggleShowElapsed = onSetDiscordShowElapsed,
                    onTestConnection = onTestDiscordConnection,
                    onClearPresence = onClearDiscordPresence,
                    onDismiss = onDismissSheet,
                )
                SettingsDetailSheet.APPEARANCE -> AppearanceSheetContent(
                    selectedStyle = uiState.surfaceStyle,
                    showFormatBadges = uiState.showFormatBadges,
                    onSelectStyle = onSelectSurfaceStyle,
                    onToggleFormatBadges = onToggleShowFormatBadges,
                    onDismiss = onDismissSheet,
                )

                SettingsDetailSheet.LIBRARY_MANAGEMENT -> LibraryManagementSheetContent(
                    uiState = uiState,
                    onOpenScanner = {
                        onDismissSheet()
                        onOpenScanner()
                    },
                    onDismiss = onDismissSheet,
                )

                SettingsDetailSheet.LISTENING_STATS -> Unit
                SettingsDetailSheet.ABOUT -> Unit
            }
        }
    }
}

@Composable
private fun SettingsGroupHeader(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = TextTertiary,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
    )
}

@Composable
private fun SettingsGroupContainer(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
    ) {
        content()
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    showDivider: Boolean = true,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(SurfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
                modifier = Modifier.padding(start = 66.dp, end = 16.dp),
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    showDivider: Boolean = true,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onCheckedChange(!checked) }
                .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(SurfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(checkedTrackColor = SapphireBlue),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = SurfaceHairline,
                modifier = Modifier.padding(start = 66.dp, end = 16.dp),
            )
        }
    }
}

@Composable
private fun SheetFrame(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 28.dp),
    ) {
        Text(text = title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(20.dp))
        content()
        Spacer(modifier = Modifier.height(20.dp))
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
}

@Composable
private fun AudioQualitySheetContent(
    selectedTier: AudioQualityTier,
    onSelectTier: (AudioQualityTier) -> Unit,
    onDismiss: () -> Unit,
) {
    SheetFrame(
        title = stringResource(R.string.settings_audio_quality),
        subtitle = "Azureus plays local files directly without lossy conversion. Actual output depends on device hardware and route.",
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AudioQualityTier.entries.forEach { tier ->
                val isSelected = tier == selectedTier
                val shape = RoundedCornerShape(14.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(if (isSelected) SapphireBlueContainer.copy(alpha = 0.65f) else SurfaceElevated)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) SapphireBlue else SurfaceBorderStrong.copy(alpha = 0.5f),
                            shape = shape,
                        )
                        .clickable { onSelectTier(tier) }
                        .padding(14.dp)
                        .testTag("quality_tier_${tier.name}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tier.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(tier.specLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(tier.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (isSelected) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceSheetContent(
    selectedStyle: SurfaceStyle,
    showFormatBadges: Boolean,
    onSelectStyle: (SurfaceStyle) -> Unit,
    onToggleFormatBadges: () -> Unit,
    onDismiss: () -> Unit,
) {
    SheetFrame(
        title = stringResource(R.string.settings_appearance),
        subtitle = "Fine-tune your OLED background tone and metadata density.",
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SurfaceStyle.entries.forEach { style ->
                val isSelected = style == selectedStyle
                val shape = RoundedCornerShape(14.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(if (isSelected) SapphireBlueContainer.copy(alpha = 0.65f) else SurfaceElevated)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) SapphireBlue else SurfaceBorderStrong.copy(alpha = 0.5f),
                            shape = shape,
                        )
                        .clickable { onSelectStyle(style) }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(style.background)
                            .border(1.dp, SurfaceBorderStrong, RoundedCornerShape(8.dp)),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(style.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    if (isSelected) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceElevated)
                    .clickable(onClick = onToggleFormatBadges)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Hi-Res format badges", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text("Display subtle HI-RES pills on album cards", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = showFormatBadges,
                    onCheckedChange = { onToggleFormatBadges() },
                    colors = SwitchDefaults.colors(checkedTrackColor = SapphireBlue),
                )
            }
        }
    }
}

@Composable
private fun LibraryManagementSheetContent(
    uiState: AzureusUiState,
    onOpenScanner: () -> Unit,
    onDismiss: () -> Unit,
) {
    SheetFrame(
        title = stringResource(R.string.settings_library_management),
        subtitle = "Room database index of your local music library.",
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceElevated)
                .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatLine("Indexed Tracks", uiState.tracks.size.toString())
            StatLine("Albums", uiState.albums.size.toString())
            StatLine("Artists", uiState.artists.size.toString())
            StatLine("Genres", uiState.genres.size.toString())
            StatLine("Library Folders", uiState.folders.size.toString())
            StatLine("Saved SAF Folders", uiState.scannedFolders.size.toString())
            StatLine("Playlists", uiState.playlists.size.toString())
        }
        Spacer(modifier = Modifier.height(14.dp))
        Button(
            onClick = onOpenScanner,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = SurfaceElevated,
                contentColor = SapphireBlue,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .border(0.75.dp, SapphireBlue.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .testTag("settings_open_scanner"),
        ) {
            Text(stringResource(R.string.scanner_title), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun StatLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
