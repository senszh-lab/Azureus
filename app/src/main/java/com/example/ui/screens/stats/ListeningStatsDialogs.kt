package com.example.ui.screens.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ListeningStatsConfig
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TabularTimestampStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.viewmodel.StatsExportFormat
import kotlin.math.roundToInt

@Composable
fun PlayThresholdDialog(
    config: ListeningStatsConfig,
    onSave: (minSeconds: Int, minPercent: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var seconds by remember(config) { mutableFloatStateOf(config.clampedSeconds.toFloat()) }
    var percent by remember(config) { mutableFloatStateOf(config.clampedPercent.toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = {
            Text(
                text = stringResource(R.string.stats_threshold_title),
                color = TextPrimary,
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.stats_threshold_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.stats_threshold_seconds),
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                    )
                    Text(
                        text = "${seconds.roundToInt()}s",
                        style = TabularTimestampStyle,
                        color = SapphireBlue,
                    )
                }
                Slider(
                    value = seconds,
                    onValueChange = { seconds = it },
                    valueRange = 5f..180f,
                    colors = SliderDefaults.colors(
                        thumbColor = SapphireBlue,
                        activeTrackColor = SapphireBlue,
                        inactiveTrackColor = SurfaceElevated,
                    ),
                )

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.stats_threshold_percent),
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                    )
                    Text(
                        text = "${percent.roundToInt()}%",
                        style = TabularTimestampStyle,
                        color = SapphireBlue,
                    )
                }
                Slider(
                    value = percent,
                    onValueChange = { percent = it },
                    valueRange = 10f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = SapphireBlue,
                        activeTrackColor = SapphireBlue,
                        inactiveTrackColor = SurfaceElevated,
                    ),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(seconds.roundToInt(), percent.roundToInt()) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = SapphireBlue,
                    contentColor = AmoledBlack,
                ),
                modifier = Modifier.testTag("stats_threshold_save"),
            ) {
                Text(stringResource(R.string.playlist_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.playlist_cancel), color = TextSecondary)
            }
        },
    )
}

@Composable
fun StatsExportSheetContent(
    onSelectFormat: (StatsExportFormat) -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
    ) {
        Text(
            text = stringResource(R.string.stats_export_title),
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.stats_export_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        Spacer(modifier = Modifier.height(16.dp))

        ExportOptionCard(
            icon = Icons.Outlined.DataObject,
            title = stringResource(R.string.stats_export_json),
            subtitle = stringResource(R.string.stats_export_json_desc),
            onClick = { onSelectFormat(StatsExportFormat.JSON) },
            testTag = "stats_export_json_btn",
        )
        Spacer(modifier = Modifier.height(10.dp))
        ExportOptionCard(
            icon = Icons.Outlined.TableChart,
            title = stringResource(R.string.stats_export_csv),
            subtitle = stringResource(R.string.stats_export_csv_desc),
            onClick = { onSelectFormat(StatsExportFormat.CSV) },
            testTag = "stats_export_csv_btn",
        )

        Spacer(modifier = Modifier.height(16.dp))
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
private fun ExportOptionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceElevated)
            .border(0.5.dp, SurfaceBorderStrong, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = SapphireBlue,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
            )
        }
    }
}

@Composable
fun ResetStatsConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = {
            Text(
                text = stringResource(R.string.stats_reset_confirm_title),
                color = TextPrimary,
            )
        },
        text = {
            Text(
                text = stringResource(R.string.stats_reset_confirm_body),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = TextPrimary,
                ),
                modifier = Modifier.testTag("stats_reset_confirm_btn"),
            ) {
                Text(stringResource(R.string.stats_reset_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.playlist_cancel), color = TextSecondary)
            }
        },
    )
}
