package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ScanPhase
import com.example.domain.model.ScanProgress
import com.example.domain.model.ScannedFolder
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHover
import com.example.ui.theme.TabularTimestampStyle
import com.example.ui.theme.TextTertiary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerStatusSheet(
    progress: ScanProgress,
    savedFolders: List<ScannedFolder>,
    permissionDenied: Boolean,
    totalLibraryTracks: Int,
    onScanDevice: () -> Unit,
    onAddFolder: () -> Unit,
    onImportFiles: () -> Unit,
    onRemoveFolder: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceCard,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
                .testTag("scanner_status_sheet"),
        ) {
            Text(
                text = stringResource(R.string.scanner_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.scanner_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Real scanning phase & progress card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceElevated)
                    .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .padding(16.dp),
            ) {
                val phaseText = when (progress.phase) {
                    ScanPhase.IDLE -> stringResource(R.string.scanner_phase_idle)
                    ScanPhase.QUERYING -> stringResource(R.string.scanner_phase_querying)
                    ScanPhase.PROCESSING -> stringResource(R.string.scanner_phase_processing)
                    ScanPhase.CLEANING_UP -> stringResource(R.string.scanner_phase_cleanup)
                    ScanPhase.COMPLETED -> stringResource(R.string.scanner_phase_completed)
                    ScanPhase.ERROR -> stringResource(R.string.scanner_phase_error)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = phaseText,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (progress.phase == ScanPhase.ERROR) StatusAmber else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${progress.processedCount}/${progress.totalDiscovered}",
                        style = TabularTimestampStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (progress.isScanning) {
                    Spacer(modifier = Modifier.height(10.dp))
                    if (progress.totalDiscovered > 0) {
                        LinearProgressIndicator(
                            progress = { progress.progressFraction },
                            color = SapphireBlue,
                            trackColor = SurfaceHover,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                        )
                    } else {
                        LinearProgressIndicator(
                            color = SapphireBlue,
                            trackColor = SurfaceHover,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                        )
                    }
                    progress.currentFileName?.let { fileName ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = fileName,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else if (progress.errorMessage != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = progress.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusAmber,
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ScanStatCell(stringResource(R.string.scanner_stat_scanned), progress.totalDiscovered, Modifier.weight(1f))
                    ScanStatCell(stringResource(R.string.scanner_stat_imported), progress.importedCount, Modifier.weight(1f))
                    ScanStatCell(stringResource(R.string.scanner_stat_duplicates), progress.duplicateCount, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ScanStatCell(stringResource(R.string.scanner_stat_updated), progress.updatedCount, Modifier.weight(1f))
                    ScanStatCell(stringResource(R.string.scanner_stat_skipped), progress.skippedUnchangedCount, Modifier.weight(1f))
                    ScanStatCell(stringResource(R.string.scanner_stat_errors), progress.unsupportedOrErrorCount, Modifier.weight(1f))
                }
            }

            if (permissionDenied) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.scanner_permission_denied),
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusAmber,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.scanner_folders_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.library_tracks_count, totalLibraryTracks),
                    style = TabularTimestampStyle,
                    color = TextTertiary,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))

            if (savedFolders.isEmpty()) {
                Text(
                    text = stringResource(R.string.scanner_no_folders),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    savedFolders.forEach { folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(SurfaceElevated)
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOpen,
                                contentDescription = null,
                                tint = SapphireBlue,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = folder.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { onRemoveFolder(folder.treeUri) }) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = stringResource(R.string.scanner_remove_folder),
                                    tint = TextTertiary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = onScanDevice,
                enabled = !progress.isScanning,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("scanner_start_scan"),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(if (totalLibraryTracks > 0) R.string.scan_again else R.string.scan_music),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onAddFolder,
                    enabled = !progress.isScanning,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.75.dp, SurfaceBorderStrong),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("scanner_add_folder"),
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.select_music_folder), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }

                OutlinedButton(
                    onClick = onImportFiles,
                    enabled = !progress.isScanning,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.75.dp, SurfaceBorderStrong),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("scanner_import_files"),
                ) {
                    Icon(Icons.Outlined.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.import_audio_file), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ScanStatCell(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceCard)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = value.toString(),
            style = TabularTimestampStyle.copy(
                fontSize = MaterialTheme.typography.titleMedium.fontSize,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
