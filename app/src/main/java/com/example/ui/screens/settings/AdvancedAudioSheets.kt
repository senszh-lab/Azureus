package com.example.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AdvancedAudioSettings
import com.example.domain.model.OutputAudioInfo
import com.example.domain.model.ReplayGainMode
import com.example.domain.model.SleepTimerMode
import com.example.domain.model.SleepTimerState
import com.example.domain.model.Track
import com.example.ui.theme.BadgeSurface
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SapphireBlueContainer
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHairline
import com.example.ui.theme.TabularTimestampStyle
import com.example.ui.theme.TextTertiary
import kotlin.math.roundToInt

fun formatSleepTimerRemaining(remainingMs: Long): String {
    val totalSeconds = ((remainingMs + 999L) / 1_000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
    }
}

@Composable
internal fun SheetHeaderFrame(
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
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
fun CrossfadeSheetContent(
    enabled: Boolean,
    durationSec: Int,
    onToggleEnabled: (Boolean) -> Unit,
    onDurationChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    SheetHeaderFrame(
        title = stringResource(R.string.settings_crossfade),
        subtitle = stringResource(R.string.settings_crossfade_subtitle),
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceElevated)
                    .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_crossfade),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (enabled) {
                            stringResource(R.string.settings_crossfade_active, durationSec)
                        } else {
                            stringResource(R.string.settings_crossfade_off)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(checkedTrackColor = SapphireBlue),
                    modifier = Modifier.testTag("crossfade_toggle_switch"),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceElevated)
                    .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Duration",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                onDurationChange((durationSec - 1).coerceAtLeast(AdvancedAudioSettings.MIN_CROSSFADE_SEC))
                            },
                            enabled = enabled && durationSec > AdvancedAudioSettings.MIN_CROSSFADE_SEC,
                            modifier = Modifier.testTag("crossfade_decrease"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Remove,
                                contentDescription = stringResource(R.string.cd_decrease_crossfade),
                                tint = if (enabled) MaterialTheme.colorScheme.onSurface else TextTertiary,
                            )
                        }
                        Text(
                            text = "${durationSec}s",
                            style = TabularTimestampStyle.copy(
                                fontSize = MaterialTheme.typography.titleMedium.fontSize,
                            ),
                            color = if (enabled) MaterialTheme.colorScheme.primary else TextTertiary,
                            modifier = Modifier.testTag("crossfade_duration_label"),
                        )
                        IconButton(
                            onClick = {
                                onDurationChange((durationSec + 1).coerceAtMost(AdvancedAudioSettings.MAX_CROSSFADE_SEC))
                            },
                            enabled = enabled && durationSec < AdvancedAudioSettings.MAX_CROSSFADE_SEC,
                            modifier = Modifier.testTag("crossfade_increase"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.cd_increase_crossfade),
                                tint = if (enabled) MaterialTheme.colorScheme.onSurface else TextTertiary,
                            )
                        }
                    }
                }
                Slider(
                    value = durationSec.toFloat(),
                    onValueChange = { raw ->
                        onDurationChange(raw.roundToInt().coerceIn(
                            AdvancedAudioSettings.MIN_CROSSFADE_SEC,
                            AdvancedAudioSettings.MAX_CROSSFADE_SEC,
                        ))
                    },
                    enabled = enabled,
                    valueRange = AdvancedAudioSettings.MIN_CROSSFADE_SEC.toFloat()..AdvancedAudioSettings.MAX_CROSSFADE_SEC.toFloat(),
                    steps = AdvancedAudioSettings.MAX_CROSSFADE_SEC - AdvancedAudioSettings.MIN_CROSSFADE_SEC - 1,
                    colors = SliderDefaults.colors(
                        thumbColor = SapphireBlue,
                        activeTrackColor = SapphireBlue,
                        inactiveTrackColor = SurfaceBorderStrong,
                    ),
                    modifier = Modifier.testTag("crossfade_slider"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("${AdvancedAudioSettings.MIN_CROSSFADE_SEC}s", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
                    Text("${AdvancedAudioSettings.MAX_CROSSFADE_SEC}s", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
                }
            }
        }
    }
}

@Composable
fun ReplayGainSheetContent(
    selectedMode: ReplayGainMode,
    currentTrack: Track?,
    onSelectMode: (ReplayGainMode) -> Unit,
    onDismiss: () -> Unit,
) {
    SheetHeaderFrame(
        title = stringResource(R.string.settings_replay_gain),
        subtitle = stringResource(R.string.settings_replay_gain_subtitle),
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ReplayGainMode.entries.forEach { mode ->
                val isSelected = mode == selectedMode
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
                        .clickable { onSelectMode(mode) }
                        .padding(14.dp)
                        .testTag("replay_gain_mode_${mode.name}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(mode.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(mode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (isSelected) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = SapphireBlue, modifier = Modifier.size(20.dp))
                    }
                }
            }

            if (currentTrack != null) {
                val summary = if (currentTrack.replayGain.hasAnyTag) {
                    currentTrack.replayGain.formattedSummary()
                } else {
                    "No ReplayGain tags detected in current track"
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
fun PlaybackSpeedSheetContent(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    SheetHeaderFrame(
        title = stringResource(R.string.settings_playback_speed),
        subtitle = stringResource(R.string.settings_playback_speed_subtitle),
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AdvancedAudioSettings.SPEED_PRESETS.chunked(3).forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowPresets.forEach { preset ->
                        val isSelected = kotlin.math.abs(preset - currentSpeed) < 0.01f
                        val shape = RoundedCornerShape(12.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(shape)
                                .background(if (isSelected) SapphireBlueContainer.copy(alpha = 0.72f) else SurfaceElevated)
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) SapphireBlue else SurfaceBorderStrong.copy(alpha = 0.5f),
                                    shape = shape,
                                )
                                .clickable { onSelectSpeed(preset) }
                                .testTag("speed_preset_${AdvancedAudioSettings.formatSpeed(preset)}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = AdvancedAudioSettings.formatSpeed(preset),
                                style = TabularTimestampStyle.copy(
                                    fontSize = MaterialTheme.typography.titleSmall.fontSize,
                                ),
                                color = if (isSelected) SapphireBlue else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SleepTimerSheetContent(
    sleepTimer: SleepTimerState,
    onStartMinutes: (Int) -> Unit,
    onStartEndOfTrack: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    var customInput by remember { mutableStateOf("") }
    val presets = listOf(15, 30, 45, 60)

    SheetHeaderFrame(
        title = stringResource(R.string.settings_sleep_timer),
        subtitle = stringResource(R.string.settings_sleep_timer_subtitle),
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (sleepTimer.isActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SapphireBlueContainer.copy(alpha = 0.55f))
                        .border(1.dp, SapphireBlue.copy(alpha = 0.75f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("sleep_timer_active_banner"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (sleepTimer.mode == SleepTimerMode.END_OF_TRACK) {
                                stringResource(R.string.settings_sleep_timer_end_of_track)
                            } else {
                                "Time remaining"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (sleepTimer.mode == SleepTimerMode.DURATION) {
                            Text(
                                text = formatSleepTimerRemaining(sleepTimer.remainingMs),
                                style = TabularTimestampStyle.copy(
                                    fontSize = MaterialTheme.typography.headlineMedium.fontSize,
                                ),
                                color = SapphireBlue,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("sleep_timer_cancel"),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_sleep_timer_cancel),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { minutes ->
                    val shape = RoundedCornerShape(12.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(shape)
                            .background(SurfaceElevated)
                            .border(0.75.dp, SurfaceBorderStrong.copy(alpha = 0.6f), shape)
                            .clickable { onStartMinutes(minutes) }
                            .testTag("sleep_timer_preset_${minutes}m"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${minutes}m",
                            style = TabularTimestampStyle.copy(
                                fontSize = MaterialTheme.typography.titleSmall.fontSize,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            // Stop after current track
            val endSelected = sleepTimer.mode == SleepTimerMode.END_OF_TRACK
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (endSelected) SapphireBlueContainer.copy(alpha = 0.65f) else SurfaceElevated)
                    .border(
                        width = 1.dp,
                        color = if (endSelected) SapphireBlue else SurfaceBorderStrong.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                    )
                    .clickable(onClick = onStartEndOfTrack)
                    .padding(horizontal = 16.dp)
                    .testTag("sleep_timer_end_of_track"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.settings_sleep_timer_end_of_track),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (endSelected) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = SapphireBlue, modifier = Modifier.size(18.dp))
                }
            }

            // Custom minutes input
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = customInput,
                    onValueChange = { input ->
                        customInput = input.filter { it.isDigit() }.take(3)
                    },
                    placeholder = {
                        Text(
                            stringResource(R.string.settings_sleep_timer_custom_hint),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SapphireBlue,
                        unfocusedBorderColor = SurfaceBorderStrong,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sleep_timer_custom_input"),
                )
                Button(
                    onClick = {
                        val minutes = customInput.toIntOrNull()
                        if (minutes != null && minutes in 1..720) {
                            onStartMinutes(minutes)
                            customInput = ""
                        }
                    },
                    enabled = customInput.toIntOrNull()?.let { it in 1..720 } == true,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated, contentColor = SapphireBlue),
                    modifier = Modifier
                        .height(52.dp)
                        .border(0.75.dp, SapphireBlue.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .testTag("sleep_timer_custom_start"),
                ) {
                    Text(stringResource(R.string.settings_sleep_timer_start), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
fun AudioOutputInfoSheetContent(
    outputInfo: OutputAudioInfo,
    currentTrack: Track?,
    onDismiss: () -> Unit,
) {
    SheetHeaderFrame(
        title = stringResource(R.string.settings_audio_output_info),
        subtitle = stringResource(R.string.settings_audio_output_subtitle),
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceElevated)
                    .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                OutputSpecRow(stringResource(R.string.now_playing_output_device), outputInfo.deviceName, showDivider = true)
                OutputSpecRow(stringResource(R.string.now_playing_output_type), outputInfo.deviceTypeLabel, showDivider = true)
                OutputSpecRow(
                    stringResource(R.string.output_mixer_rate),
                    outputInfo.formattedVerifiedOutputRate ?: stringResource(R.string.output_rate_unavailable),
                    accentValue = outputInfo.formattedVerifiedOutputRate != null,
                    showDivider = outputInfo.channelConfigSummary != null || outputInfo.supportedRateSummary != null,
                )
                outputInfo.channelConfigSummary?.let { ch ->
                    OutputSpecRow(
                        stringResource(R.string.output_channel_config),
                        ch,
                        showDivider = outputInfo.supportedRateSummary != null,
                    )
                }
                outputInfo.supportedRateSummary?.let { rates ->
                    OutputSpecRow(stringResource(R.string.now_playing_output_rates), rates, showDivider = false)
                }
            }

            if (currentTrack != null) {
                val spec = currentTrack.audioFormat
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceElevated)
                        .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.now_playing_output_source_section).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary,
                        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                    )
                    OutputSpecRow(stringResource(R.string.now_playing_audio_codec), spec.codec.displayName, showDivider = true)
                    spec.formattedSampleRate?.let {
                        OutputSpecRow(stringResource(R.string.now_playing_audio_sample_rate), it, showDivider = spec.formattedBitDepth != null)
                    }
                    spec.formattedBitDepth?.let {
                        OutputSpecRow(stringResource(R.string.now_playing_audio_bit_depth), it, showDivider = false)
                    }
                }
            }

            if (outputInfo.availableRoutes.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.output_connected_routes).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    outputInfo.availableRoutes.forEach { route ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(SurfaceElevated)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = route.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = route.typeLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (route.isActive) {
                                Box(
                                    modifier = Modifier
                                        .background(BadgeSurface, RoundedCornerShape(6.dp))
                                        .border(0.5.dp, SapphireBlue.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.output_active_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SapphireBlue,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = outputInfo.routeNote,
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun OutputSpecRow(
    label: String,
    value: String,
    showDivider: Boolean,
    accentValue: Boolean = false,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = value,
                style = TabularTimestampStyle.copy(
                    fontSize = MaterialTheme.typography.titleSmall.fontSize,
                ),
                color = if (accentValue) SapphireBlue else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showDivider) {
            HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline)
        }
    }
}
