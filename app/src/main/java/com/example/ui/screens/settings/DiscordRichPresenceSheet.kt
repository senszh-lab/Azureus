package com.example.ui.screens.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ClearAll
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.DiscordActivityPayload
import com.example.domain.model.DiscordConfig
import com.example.domain.model.DiscordConnectionStatus
import com.example.domain.model.DiscordRuntimeState
import com.example.ui.theme.BadgeSurface
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SapphireBlueContainer
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusDiscord
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHairline
import com.example.ui.theme.TabularTimestampStyle
import com.example.ui.theme.TextTertiary

@Composable
fun DiscordRichPresenceSheetContent(
    config: DiscordConfig,
    runtimeState: DiscordRuntimeState,
    onToggleEnabled: (Boolean) -> Unit,
    onApplicationIdChange: (String) -> Unit,
    onToggleIncludeAlbum: (Boolean) -> Unit,
    onToggleShowElapsed: (Boolean) -> Unit,
    onTestConnection: () -> Unit,
    onClearPresence: () -> Unit,
    onDismiss: () -> Unit,
) {
    var appIdDraft by remember(config.applicationId) {
        mutableStateOf(
            if (config.isPlaceholderAppId) "" else config.trimmedApplicationId
        )
    }

    val statusColor = discordStatusColor(runtimeState.status)
    val isAppIdInvalid = appIdDraft.isNotBlank() && !DiscordConfig.isValidApplicationId(appIdDraft)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 680.dp)
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
    ) {
        // Header with enable switch
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(StatusDiscord.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SportsEsports,
                        contentDescription = null,
                        tint = StatusDiscord,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = stringResource(R.string.discord_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = runtimeState.status.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = statusColor,
                        )
                    }
                }
            }
            Switch(
                checked = config.enabled,
                onCheckedChange = onToggleEnabled,
                colors = SwitchDefaults.colors(checkedTrackColor = SapphireBlue),
                modifier = Modifier.testTag("discord_enable_switch"),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Live Connection Status & Diagnostics card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceElevated)
                    .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = runtimeState.statusDetail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline)
                DiagnosticLine(
                    label = stringResource(R.string.discord_diag_client),
                    value = if (runtimeState.discordInstalled) {
                        runtimeState.discordVersionName?.let { "Installed (v$it)" } ?: "Installed"
                    } else {
                        "Not Installed"
                    },
                    valueColor = if (runtimeState.discordInstalled) StatusEmerald else StatusAmber,
                )
                DiagnosticLine(
                    label = stringResource(R.string.discord_diag_sdk),
                    value = if (runtimeState.nativeSdkLoaded) {
                        "Loaded (${runtimeState.targetSdkVersion})"
                    } else {
                        "Binaries Missing (${runtimeState.targetSdkVersion})"
                    },
                    valueColor = if (runtimeState.nativeSdkLoaded) StatusEmerald else StatusAmber,
                )
                DiagnosticLine(
                    label = stringResource(R.string.discord_diag_transport),
                    value = stringResource(R.string.discord_transport_value),
                    valueColor = SapphireBlue,
                )
            }

            // Application ID configuration
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceElevated)
                    .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.discord_app_id_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                OutlinedTextField(
                    value = appIdDraft,
                    onValueChange = { raw ->
                        val digitsOnly = raw.filter { it.isDigit() }.take(20)
                        appIdDraft = digitsOnly
                        onApplicationIdChange(digitsOnly)
                    },
                    placeholder = {
                        Text(
                            text = DiscordConfig.DEFAULT_APPLICATION_ID,
                            style = TabularTimestampStyle.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize),
                            color = TextTertiary,
                        )
                    },
                    supportingText = {
                        Text(
                            text = if (isAppIdInvalid) {
                                stringResource(R.string.discord_app_id_invalid)
                            } else {
                                stringResource(R.string.discord_app_id_hint)
                            },
                            color = if (isAppIdInvalid) MaterialTheme.colorScheme.error else TextTertiary,
                        )
                    },
                    isError = isAppIdInvalid,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SapphireBlue,
                        unfocusedBorderColor = SurfaceBorderStrong,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("discord_app_id_input"),
                )

                // Display toggles
                DiscordOptionRow(
                    title = stringResource(R.string.discord_option_album),
                    checked = config.includeAlbumName,
                    onCheckedChange = onToggleIncludeAlbum,
                    testTag = "discord_include_album_switch",
                )
                HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline)
                DiscordOptionRow(
                    title = stringResource(R.string.discord_option_elapsed),
                    checked = config.showElapsedTime,
                    onCheckedChange = onToggleShowElapsed,
                    testTag = "discord_show_elapsed_switch",
                )
            }

            // Test Connection & Clear Status actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onTestConnection,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SapphireBlueContainer,
                        contentColor = SapphireBlue,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .border(0.75.dp, SapphireBlue.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .testTag("discord_test_connection"),
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.discord_test_connection),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = onClearPresence,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("discord_clear_status"),
                ) {
                    Icon(
                        Icons.Outlined.ClearAll,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.discord_clear_status),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Activity Preview Card
            DiscordActivityPreviewCard(
                activity = runtimeState.activeActivity,
                showElapsed = config.showElapsedTime,
            )

            // Honest manual SDK setup notice when binaries aren't present
            if (!runtimeState.nativeSdkLoaded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(StatusAmber.copy(alpha = 0.10f))
                        .border(0.5.dp, StatusAmber.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = StatusAmber,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.discord_manual_sdk_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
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
}

@Composable
private fun DiscordActivityPreviewCard(
    activity: DiscordActivityPayload?,
    showElapsed: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0A0D14))
            .border(0.75.dp, SapphireBlue.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(14.dp)
            .testTag("discord_activity_preview"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.discord_preview_header),
                style = MaterialTheme.typography.labelSmall,
                color = SapphireBlue,
            )
            Box(
                modifier = Modifier
                    .background(BadgeSurface, RoundedCornerShape(6.dp))
                    .border(0.5.dp, SurfaceBorderStrong, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (activity?.isPlaying == true) "PLAYING" else if (activity != null) "PAUSED" else "IDLE",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (activity?.isPlaying == true) StatusEmerald else TextTertiary,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(62.dp)) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF0A1D3D), Color(0xFF050A14))
                            )
                        )
                        .border(0.75.dp, SapphireBlue.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.azureus_icon_fg),
                        contentDescription = stringResource(R.string.cd_discord_asset_logo),
                        modifier = Modifier.size(44.dp),
                    )
                }
                // Small playing/paused badge mirroring Discord Rich Presence small_image
                if (activity != null) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .align(Alignment.BottomEnd)
                            .clip(CircleShape)
                            .background(if (activity.isPlaying) SapphireBlue else SurfaceElevated)
                            .border(1.5.dp, Color(0xFF0A0D14), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (activity.isPlaying) Icons.Outlined.GraphicEq else Icons.Outlined.Pause,
                            contentDescription = activity.smallImageText,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activity?.applicationName ?: DiscordConfig.APPLICATION_NAME,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = activity?.details ?: stringResource(R.string.discord_preview_idle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = activity?.state ?: stringResource(R.string.discord_preview_asset_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (activity != null && showElapsed) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = formatPreviewElapsed(activity.positionMs, activity.durationMs, activity.isPlaying),
                        style = TabularTimestampStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                        color = if (activity.isPlaying) SapphireBlue else TextTertiary,
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscordOptionRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = SapphireBlue),
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun DiagnosticLine(
    label: String,
    value: String,
    valueColor: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun discordStatusColor(status: DiscordConnectionStatus): Color = when (status) {
    DiscordConnectionStatus.CONNECTED -> StatusEmerald
    DiscordConnectionStatus.INITIALIZING,
    DiscordConnectionStatus.WAITING_FOR_DISCORD -> SapphireBlue
    DiscordConnectionStatus.DISABLED -> TextTertiary
    DiscordConnectionStatus.UNCONFIGURED_APP_ID,
    DiscordConnectionStatus.NATIVE_SDK_MISSING,
    DiscordConnectionStatus.DISCORD_NOT_SIGNED_IN,
    DiscordConnectionStatus.RPC_UNAVAILABLE -> StatusAmber
    DiscordConnectionStatus.INVALID_APP_ID,
    DiscordConnectionStatus.DISCORD_NOT_INSTALLED,
    DiscordConnectionStatus.CONNECTION_LOST,
    DiscordConnectionStatus.ERROR -> Color(0xFFFF5C5C)
}

private fun formatPreviewElapsed(positionMs: Long, durationMs: Long, isPlaying: Boolean): String {
    val pos = formatMmSs(positionMs)
    val dur = if (durationMs > 0L) " / ${formatMmSs(durationMs)}" else ""
    return if (isPlaying) "$pos$dur elapsed" else "Paused at $pos$dur"
}

private fun formatMmSs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L)) / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(java.util.Locale.US, mins, secs)
}
