package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.AzureusBottomBar
import com.example.ui.components.AzureusNavigationRail
import com.example.ui.components.MiniPlayer
import com.example.ui.components.ScannerStatusSheet
import com.example.ui.screens.discover.DiscoverHubScreen
import com.example.ui.screens.home.HomeScreen
import com.example.ui.screens.library.LibraryDetailHost
import com.example.ui.screens.library.LibraryScreen
import com.example.ui.screens.nowplaying.NowPlayingScreen
import com.example.domain.model.EqExportFormat
import com.example.domain.model.LyricsSourceType
import com.example.ui.screens.lyrics.LyricsEditorScreen
import com.example.ui.screens.lyrics.LyricsOffsetSheetContent
import com.example.ui.screens.lyrics.LyricsScreen
import com.example.ui.screens.lyrics.LyricsSearchSheetContent
import com.example.ui.screens.settings.AboutAzureusScreen
import com.example.ui.screens.settings.EqExportFormatSheetContent
import com.example.ui.screens.settings.EqImportPreviewSheetContent
import com.example.ui.screens.settings.SettingsScreen
import com.example.ui.screens.stats.ListeningStatsScreen
import com.example.ui.screens.stats.PlayThresholdDialog
import com.example.ui.screens.stats.ResetStatsConfirmDialog
import com.example.ui.screens.stats.StatsExportSheetContent
import com.example.ui.state.LibraryCategory
import com.example.ui.state.MainDestination
import com.example.ui.state.SettingsDetailSheet
import com.example.ui.theme.AzureusTheme
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceHairline
import com.example.ui.viewmodel.AzureusViewModel
import com.example.ui.viewmodel.ExtensionsViewModel
import com.example.ui.viewmodel.ListeningStatsViewModel
import com.example.ui.viewmodel.LyricsViewModel
import com.example.ui.viewmodel.StatsExportFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AzureusApp() {
    val context = LocalContext.current
    val ioScope = rememberCoroutineScope()
    val factory = remember(context) { AzureusViewModel.Factory(context) }
    val viewModel: AzureusViewModel = viewModel(factory = factory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val extensionsFactory = remember(context) { ExtensionsViewModel.Factory(context) }
    val extensionsViewModel: ExtensionsViewModel = viewModel(factory = extensionsFactory)
    val extensionsUiState by extensionsViewModel.uiState.collectAsStateWithLifecycle()

    val lyricsFactory = remember(context) { LyricsViewModel.Factory(context) }
    val lyricsViewModel: LyricsViewModel = viewModel(factory = lyricsFactory)
    val lyricsUiState by lyricsViewModel.uiState.collectAsStateWithLifecycle()

    val statsFactory = remember(context) { ListeningStatsViewModel.Factory(context) }
    val statsViewModel: ListeningStatsViewModel = viewModel(factory = statsFactory)
    val statsUiState by statsViewModel.uiState.collectAsStateWithLifecycle()

    var isLyricsExpanded by remember { mutableStateOf(false) }

    val activePlaybackTrack = uiState.playback.currentTrack
    LaunchedEffect(activePlaybackTrack?.id) {
        lyricsViewModel.onTrackChanged(activePlaybackTrack)
        if (activePlaybackTrack == null) {
            isLyricsExpanded = false
        }
    }

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.startDeviceScan()
        } else {
            viewModel.setPermissionDenied(true)
        }
    }

    var askedNotificationPermission by remember { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Playback continues even if notifications are denied
    }

    val ensureNotificationPermissionIfNeeded = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !askedNotificationPermission) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                askedNotificationPermission = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val currentError = uiState.playback.error
    LaunchedEffect(currentError, uiState.isNowPlayingExpanded) {
        if (currentError != null && !uiState.isNowPlayingExpanded) {
            snackbarHostState.showSnackbar(
                message = currentError.message,
                duration = SnackbarDuration.Short,
            )
            viewModel.dismissPlaybackError()
        }
    }

    val eqStatusMessage = uiState.eqStatusMessage
    LaunchedEffect(eqStatusMessage) {
        if (eqStatusMessage != null) {
            snackbarHostState.showSnackbar(
                message = eqStatusMessage,
                duration = SnackbarDuration.Short,
            )
            viewModel.clearEqStatusMessage()
        }
    }

    val extStatusMessage = extensionsUiState.statusMessage
    LaunchedEffect(extStatusMessage) {
        if (extStatusMessage != null) {
            snackbarHostState.showSnackbar(
                message = extStatusMessage,
                duration = SnackbarDuration.Short,
            )
            extensionsViewModel.clearStatusMessage()
        }
    }

    val lyricsStatusMessage = lyricsUiState.statusMessage
    LaunchedEffect(lyricsStatusMessage) {
        if (lyricsStatusMessage != null) {
            snackbarHostState.showSnackbar(
                message = lyricsStatusMessage,
                duration = SnackbarDuration.Short,
            )
            lyricsViewModel.clearStatusMessage()
        }
    }

    val statsStatusMessage = statsUiState.statusMessage
    LaunchedEffect(statsStatusMessage) {
        if (statsStatusMessage != null) {
            snackbarHostState.showSnackbar(
                message = statsStatusMessage,
                duration = SnackbarDuration.Short,
            )
            statsViewModel.clearStatusMessage()
        }
    }

    val triggerDeviceScan = {
        val granted = ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.startDeviceScan()
        } else {
            permissionLauncher.launch(audioPermission)
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: SecurityException) {
                // Provider may not support persistable permissions; still scan this session
            }
            val displayName = resolveTreeDisplayName(treeUri)
            viewModel.addAndScanFolder(treeUri, displayName)
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                } catch (_: SecurityException) {
                    // Best-effort persistence
                }
            }
            viewModel.importAudioFiles(uris)
        }
    }

    val launchFolderPicker = { folderPickerLauncher.launch(null) }
    val launchFilePicker = { filePickerLauncher.launch(arrayOf("audio/*")) }

    // Step 06 SAF launchers for Equalizer Import & Export (zero broad storage permissions)
    val eqImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            ioScope.launch {
                val result = withContext(Dispatchers.IO) {
                    try {
                        val displayName = resolveDocumentDisplayName(context, uri)
                        val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                            readBoundedBytes(stream, MAX_EQ_IMPORT_BYTES)
                        }
                        if (bytes == null) {
                            EqReadResult.Failure("Unable to read selected EQ file.")
                        } else {
                            EqReadResult.Loaded(bytes, displayName)
                        }
                    } catch (error: Throwable) {
                        EqReadResult.Failure(error.message ?: "Failed to open EQ file.")
                    }
                }
                when (result) {
                    is EqReadResult.Loaded -> viewModel.importEqFromBytes(result.bytes, result.displayName)
                    is EqReadResult.Failure -> viewModel.notifyEqStatus(result.message)
                }
            }
        }
    }

    val writeEqExportToUri: (Uri?) -> Unit = { uri ->
        val payload = viewModel.consumePendingEqExportPayload()
        if (uri != null && payload != null) {
            ioScope.launch {
                val statusMsg = withContext(Dispatchers.IO) {
                    try {
                        val out = context.contentResolver.openOutputStream(uri)
                        if (out == null) {
                            "Unable to open destination file for writing."
                        } else {
                            out.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                            "EQ preset exported successfully."
                        }
                    } catch (error: Throwable) {
                        error.message ?: "Failed to write EQ export file."
                    }
                }
                viewModel.notifyEqStatus(statusMsg)
            }
        }
    }

    val eqExportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
        onResult = writeEqExportToUri,
    )
    val eqExportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
        onResult = writeEqExportToUri,
    )
    val eqExportTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
        onResult = writeEqExportToUri,
    )

    val launchEqImport = {
        eqImportLauncher.launch(arrayOf("text/*", "application/json", "text/csv", "application/octet-stream", "*/*"))
    }
    val launchEqExportForFormat: (EqExportFormat) -> Unit = { format ->
        val suggested = viewModel.prepareEqExport(format)
        if (suggested != null) {
            when (format) {
                EqExportFormat.AZUREUS_JSON -> eqExportJsonLauncher.launch(suggested)
                EqExportFormat.GENERIC_CSV -> eqExportCsvLauncher.launch(suggested)
                EqExportFormat.EQUALIZER_APO_GRAPHIC_EQ -> eqExportTxtLauncher.launch(suggested)
            }
        }
    }

    // SAF launcher for importing local .lrc / .txt lyrics files (zero broad storage permissions)
    val lyricsImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            ioScope.launch {
                val result = withContext(Dispatchers.IO) {
                    try {
                        val displayName = resolveDocumentDisplayName(context, uri)
                        val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                            readBoundedBytes(stream, MAX_EQ_IMPORT_BYTES)
                        }
                        if (bytes == null) {
                            EqReadResult.Failure("Unable to read selected lyrics file.")
                        } else {
                            EqReadResult.Loaded(bytes, displayName)
                        }
                    } catch (error: Throwable) {
                        EqReadResult.Failure(error.message ?: "Failed to open lyrics file.")
                    }
                }
                when (result) {
                    is EqReadResult.Loaded -> lyricsViewModel.importLyricsFromBytes(result.bytes, result.displayName)
                    is EqReadResult.Failure -> lyricsViewModel.notifyStatus(result.message)
                }
            }
        }
    }
    val launchLyricsImport = {
        lyricsImportLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
    }

    // SAF launchers for Listening Statistics JSON & History CSV export
    val writeStatsExportToUri: (Uri?) -> Unit = { uri ->
        val payload = statsViewModel.consumePendingExportPayload()
        if (uri != null && payload != null) {
            ioScope.launch {
                val statusMsg = withContext(Dispatchers.IO) {
                    try {
                        val out = context.contentResolver.openOutputStream(uri)
                        if (out == null) {
                            "Unable to open destination file for writing."
                        } else {
                            out.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                            "Listening data exported successfully."
                        }
                    } catch (error: Throwable) {
                        error.message ?: "Failed to export listening data."
                    }
                }
                statsViewModel.notifyStatus(statusMsg)
            }
        }
    }
    val statsExportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
        onResult = writeStatsExportToUri,
    )
    val statsExportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
        onResult = writeStatsExportToUri,
    )
    val launchStatsExport: (StatsExportFormat) -> Unit = { format ->
        ioScope.launch {
            val fileName = statsViewModel.prepareExport(format)
            when (format) {
                StatsExportFormat.JSON -> statsExportJsonLauncher.launch(fileName)
                StatsExportFormat.CSV -> statsExportCsvLauncher.launch(fileName)
            }
        }
    }

    AzureusTheme(surfaceStyle = uiState.surfaceStyle) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            val useNavigationRail = maxWidth >= 840.dp
            val bottomContentPadding = if (useNavigationRail) 104.dp else 18.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (useNavigationRail) {
                    AzureusNavigationRail(
                        selectedTab = uiState.selectedTab,
                        onSelectTab = viewModel::selectTab,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
                    )
                    VerticalDivider(thickness = 0.5.dp, color = SurfaceHairline)
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.statusBars),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            AnimatedContent(
                                targetState = uiState.selectedTab,
                                transitionSpec = {
                                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                                },
                                label = "main_tab_transition",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 720.dp),
                            ) { destination ->
                                when (destination) {
                                    MainDestination.HOME -> HomeScreen(
                                        uiState = uiState,
                                        onTrackClick = { track, queue, source ->
                                            ensureNotificationPermissionIfNeeded()
                                            viewModel.playTrack(track, queue, source)
                                        },
                                        onAlbumClick = viewModel::openAlbum,
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onSeeAllSongs = { viewModel.openLibraryCategory(LibraryCategory.SONGS) },
                                        onSeeAllAlbums = { viewModel.openLibraryCategory(LibraryCategory.ALBUMS) },
                                        onScanMusic = triggerDeviceScan,
                                        onAddFolder = launchFolderPicker,
                                        onImportFiles = launchFilePicker,
                                        onOpenScanner = viewModel::openScannerSheet,
                                        bottomContentPadding = bottomContentPadding,
                                        onPlayNext = viewModel::playNext,
                                        onAddToQueue = viewModel::addToQueue,
                                    )

                                    MainDestination.DISCOVER -> DiscoverHubScreen(
                                        state = extensionsUiState,
                                        bottomContentPadding = bottomContentPadding,
                                        onSelectSection = extensionsViewModel::selectSection,
                                        onSelectCategory = extensionsViewModel::selectCategory,
                                        onSearchQueryChange = extensionsViewModel::updateSearchQuery,
                                        onSelectEntityType = extensionsViewModel::selectSearchEntityType,
                                        onSelectProviderFilter = extensionsViewModel::selectProviderFilter,
                                        onSubmitSearch = extensionsViewModel::runDiscoverySearch,
                                        onOpenDiscoveryDetails = extensionsViewModel::openDiscoveryDetails,
                                        onCloseDiscoveryDetails = extensionsViewModel::closeDiscoveryDetails,
                                        onRequestDownload = extensionsViewModel::requestTrackDownload,
                                        onRefreshAllRepos = extensionsViewModel::refreshAllRepositories,
                                        onRefreshRepo = extensionsViewModel::refreshRepository,
                                        onAddRepo = extensionsViewModel::addCustomRepository,
                                        onRemoveRepo = extensionsViewModel::removeCustomRepository,
                                        onInstallOrUpdate = extensionsViewModel::installOrUpdateExtension,
                                        onUninstall = extensionsViewModel::uninstallExtension,
                                        onRollback = extensionsViewModel::rollbackExtension,
                                        onToggleEnabled = extensionsViewModel::setExtensionEnabled,
                                        onToggleIncludeInSearch = extensionsViewModel::setExtensionIncludeInSearch,
                                        onMovePriority = extensionsViewModel::moveExtensionPriority,
                                        onOpenExtensionDetails = extensionsViewModel::openExtensionDetails,
                                        onCloseExtensionDetails = extensionsViewModel::closeExtensionDetails,
                                        onPauseDownload = extensionsViewModel::pauseDownload,
                                        onResumeDownload = extensionsViewModel::resumeDownload,
                                        onRetryDownload = extensionsViewModel::retryDownload,
                                        onCancelDownload = extensionsViewModel::cancelDownload,
                                        onClearFinishedDownloads = extensionsViewModel::clearFinishedDownloads,
                                    )

                                    MainDestination.LIBRARY -> {
                                        val topDrillDown = uiState.libraryBackStack.lastOrNull()
                                        if (topDrillDown != null) {
                                            LibraryDetailHost(
                                                drillDown = topDrillDown,
                                                uiState = uiState,
                                                tracksForAlbum = viewModel::tracksForAlbum,
                                                tracksForArtist = viewModel::tracksForArtist,
                                                tracksForGenre = viewModel::tracksForGenre,
                                                tracksForPlaylist = viewModel::tracksForPlaylist,
                                                tracksForFolder = viewModel::tracksForFolder,
                                                onBack = viewModel::popLibraryBackStack,
                                                onAlbumClick = viewModel::openAlbum,
                                                onArtistClick = viewModel::openArtist,
                                                onGenreClick = viewModel::openGenre,
                                                onPlaylistClick = viewModel::openPlaylist,
                                                onFolderClick = viewModel::openFolder,
                                                onTrackClick = { track, queue, source ->
                                                    ensureNotificationPermissionIfNeeded()
                                                    viewModel.playTrack(track, queue, source)
                                                },
                                                onPlayQueue = { tracks, source, shuffle ->
                                                    ensureNotificationPermissionIfNeeded()
                                                    viewModel.playQueue(tracks, source, shuffle)
                                                },
                                                onToggleFavorite = viewModel::toggleFavorite,
                                                onSortOptionChange = viewModel::setSortOption,
                                                onCreatePlaylist = viewModel::createPlaylist,
                                                onRenamePlaylist = viewModel::renamePlaylist,
                                                onDeletePlaylist = viewModel::deletePlaylist,
                                                onAddTracksToPlaylist = viewModel::addTracksToPlaylist,
                                                onRemoveTrackFromPlaylist = viewModel::removeTrackFromPlaylist,
                                                onMoveTrackInPlaylist = viewModel::moveTrackInPlaylist,
                                                bottomContentPadding = bottomContentPadding,
                                                onPlayNext = viewModel::playNext,
                                                onAddToQueue = viewModel::addToQueue,
                                            )
                                        } else {
                                            LibraryScreen(
                                                uiState = uiState,
                                                onSearchQueryChange = viewModel::updateSearchQuery,
                                                onClearSearch = { viewModel.setSearchActive(false) },
                                                onOpenCategory = viewModel::openLibraryCategory,
                                                onAlbumClick = viewModel::openAlbum,
                                                onArtistClick = viewModel::openArtist,
                                                onGenreClick = viewModel::openGenre,
                                                onTrackClick = { track, queue, source ->
                                                    ensureNotificationPermissionIfNeeded()
                                                    viewModel.playTrack(track, queue, source)
                                                },
                                                onToggleFavorite = viewModel::toggleFavorite,
                                                onOpenScanner = viewModel::openScannerSheet,
                                                onScanMusic = triggerDeviceScan,
                                                onAddFolder = launchFolderPicker,
                                                onImportFiles = launchFilePicker,
                                                bottomContentPadding = bottomContentPadding,
                                                onPlayNext = viewModel::playNext,
                                                onAddToQueue = viewModel::addToQueue,
                                            )
                                        }
                                    }

                                    MainDestination.SETTINGS -> SettingsScreen(
                                        uiState = uiState,
                                        onOpenSheet = viewModel::openSettingsSheet,
                                        onDismissSheet = viewModel::closeSettingsSheet,
                                        onSelectAudioQuality = viewModel::selectAudioQuality,
                                        onSelectSurfaceStyle = viewModel::selectSurfaceStyle,
                                        onToggleShowFormatBadges = viewModel::toggleShowFormatBadges,
                                        onOpenScanner = viewModel::openScannerSheet,
                                        onSetGaplessEnabled = viewModel::setGaplessEnabled,
                                        onSetCrossfadeEnabled = viewModel::setCrossfadeEnabled,
                                        onSetCrossfadeDurationSec = viewModel::setCrossfadeDurationSec,
                                        onSetReplayGainMode = viewModel::setReplayGainMode,
                                        onSetPlaybackSpeed = viewModel::setPlaybackSpeed,
                                        onStartSleepTimerMinutes = viewModel::startSleepTimerMinutes,
                                        onStartSleepTimerEndOfTrack = viewModel::startSleepTimerEndOfTrack,
                                        onCancelSleepTimer = viewModel::cancelSleepTimer,
                                        onSetEqEnabled = viewModel::setEqEnabled,
                                        onSetEqMode = viewModel::setEqMode,
                                        onSetEqPreamp = viewModel::setEqPreamp,
                                        onSetEqGraphicBand = viewModel::setEqGraphicBand,
                                        onToggleEqParametricFilter = viewModel::toggleEqParametricFilter,
                                        onSetEqParametricFilterGain = viewModel::setEqParametricFilterGain,
                                        onResetEqFlat = viewModel::resetEqFlat,
                                        onApplyEqPreset = viewModel::applyEqPreset,
                                        onSaveCurrentEqAsCustom = viewModel::saveCurrentEqAsCustom,
                                        onRenameEqPreset = viewModel::renameEqPreset,
                                        onDuplicateEqPreset = viewModel::duplicateEqPreset,
                                        onDeleteEqPreset = viewModel::deleteEqPreset,
                                        onRequestEqImportFile = launchEqImport,
                                        onRequestEqExportPreset = viewModel::openEqExportPicker,
                                        onRequestEqExportCurrent = viewModel::openEqExportPickerForCurrent,
                                        onSetDiscordEnabled = viewModel::setDiscordEnabled,
                                        onDiscordApplicationIdChange = viewModel::updateDiscordApplicationId,
                                        onSetDiscordIncludeAlbum = viewModel::setDiscordIncludeAlbum,
                                        onSetDiscordShowElapsed = viewModel::setDiscordShowElapsed,
                                        onTestDiscordConnection = viewModel::testDiscordConnection,
                                        onClearDiscordPresence = viewModel::clearDiscordPresence,
                                        bottomContentPadding = bottomContentPadding,
                                    )
                                }
                            }
                        }

                        if (!useNavigationRail) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.background),
                            ) {
                                MiniPlayer(
                                    playback = uiState.playback,
                                    onOpenNowPlaying = viewModel::openNowPlaying,
                                    onTogglePlayPause = {
                                        ensureNotificationPermissionIfNeeded()
                                        viewModel.togglePlayPause()
                                    },
                                    onSkipNext = viewModel::skipNext,
                                )
                                AzureusBottomBar(
                                    selectedTab = uiState.selectedTab,
                                    onSelectTab = viewModel::selectTab,
                                )
                            }
                        }
                    }

                    if (useNavigationRail) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .widthIn(max = 620.dp)
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .padding(bottom = 8.dp),
                        ) {
                            MiniPlayer(
                                playback = uiState.playback,
                                onOpenNowPlaying = viewModel::openNowPlaying,
                                onTogglePlayPause = {
                                    ensureNotificationPermissionIfNeeded()
                                    viewModel.togglePlayPause()
                                },
                                onSkipNext = viewModel::skipNext,
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = uiState.isNowPlayingExpanded,
                enter = slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    initialOffsetY = { fullHeight -> fullHeight },
                ) + fadeIn(tween(180)),
                exit = slideOutVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                    targetOffsetY = { fullHeight -> fullHeight },
                ) + fadeOut(tween(140)),
                modifier = Modifier.fillMaxSize(),
            ) {
                NowPlayingScreen(
                    playback = uiState.playback,
                    onCollapse = viewModel::closeNowPlaying,
                    onTogglePlayPause = {
                        ensureNotificationPermissionIfNeeded()
                        viewModel.togglePlayPause()
                    },
                    onSkipPrevious = viewModel::skipPrevious,
                    onSkipNext = viewModel::skipNext,
                    onSeekFraction = viewModel::seekToFraction,
                    onToggleShuffle = viewModel::toggleShuffle,
                    onCycleRepeat = viewModel::cycleRepeatMode,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onSelectQueueTrack = { track ->
                        ensureNotificationPermissionIfNeeded()
                        viewModel.playTrack(track, uiState.playback.queue, uiState.playback.sourceLabel)
                    },
                    onRemoveQueueItem = viewModel::removeFromQueue,
                    onMoveQueueItem = viewModel::moveQueueItem,
                    onClearQueue = viewModel::clearQueue,
                    onDismissError = viewModel::dismissPlaybackError,
                    onSetPlaybackSpeed = viewModel::setPlaybackSpeed,
                    onStartSleepTimerMinutes = viewModel::startSleepTimerMinutes,
                    onStartSleepTimerEndOfTrack = viewModel::startSleepTimerEndOfTrack,
                    onCancelSleepTimer = viewModel::cancelSleepTimer,
                    onOpenLyrics = { isLyricsExpanded = true },
                )
            }

            AnimatedVisibility(
                visible = isLyricsExpanded && uiState.playback.currentTrack != null,
                enter = slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    initialOffsetY = { fullHeight -> fullHeight / 8 },
                ) + fadeIn(tween(180)),
                exit = slideOutVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                    targetOffsetY = { fullHeight -> fullHeight / 8 },
                ) + fadeOut(tween(140)),
                modifier = Modifier.fillMaxSize(),
            ) {
                LyricsScreen(
                    playback = uiState.playback,
                    lyricsState = lyricsUiState,
                    onBack = { isLyricsExpanded = false },
                    onTogglePlayPause = {
                        ensureNotificationPermissionIfNeeded()
                        viewModel.togglePlayPause()
                    },
                    onSkipPrevious = viewModel::skipPrevious,
                    onSkipNext = viewModel::skipNext,
                    onSeekMs = { positionMs ->
                        val duration = uiState.playback.effectiveDurationMs
                        if (duration > 0L) {
                            viewModel.seekToFraction((positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f))
                        }
                    },
                    onSeekFraction = viewModel::seekToFraction,
                    onToggleTranslations = lyricsViewModel::toggleTranslations,
                    onSetAutoScroll = lyricsViewModel::setAutoScrollEnabled,
                    onToggleFullscreen = lyricsViewModel::toggleFullscreen,
                    onExitFullscreen = lyricsViewModel::exitFullscreen,
                    onToggleArtworkBackground = lyricsViewModel::toggleArtworkBackground,
                    onOpenOffset = lyricsViewModel::openOffsetSheet,
                    onOpenSearch = lyricsViewModel::openSearchSheet,
                    onOpenEditor = lyricsViewModel::openEditor,
                    onRetry = lyricsViewModel::refreshLyrics,
                )
            }

            AnimatedVisibility(
                visible = lyricsUiState.isEditorOpen && uiState.playback.currentTrack != null,
                enter = slideInVertically(
                    animationSpec = tween(220),
                    initialOffsetY = { fullHeight -> fullHeight / 8 },
                ) + fadeIn(tween(180)),
                exit = slideOutVertically(
                    animationSpec = tween(180),
                    targetOffsetY = { fullHeight -> fullHeight / 8 },
                ) + fadeOut(tween(140)),
                modifier = Modifier.fillMaxSize(),
            ) {
                val activeDoc = lyricsUiState.activeDocument
                LyricsEditorScreen(
                    playback = uiState.playback,
                    initialText = remember(lyricsUiState.isEditorOpen, activeDoc?.id) {
                        lyricsViewModel.initialEditorText()
                    },
                    initialLanguage = activeDoc?.metadata?.language,
                    initialInstrumental = activeDoc?.isInstrumental == true,
                    hasExistingManualLyrics = activeDoc?.sourceType == LyricsSourceType.MANUAL,
                    onBack = lyricsViewModel::closeEditor,
                    onImportFile = launchLyricsImport,
                    onSave = lyricsViewModel::saveManualLyrics,
                    onDeleteManual = lyricsViewModel::deleteManualLyrics,
                    onTogglePlayPause = {
                        ensureNotificationPermissionIfNeeded()
                        viewModel.togglePlayPause()
                    },
                )
            }

            AnimatedVisibility(
                visible = uiState.activeSettingsSheet == SettingsDetailSheet.LISTENING_STATS,
                enter = slideInVertically(
                    animationSpec = tween(220),
                    initialOffsetY = { fullHeight -> fullHeight / 10 },
                ) + fadeIn(tween(200)),
                exit = slideOutVertically(
                    animationSpec = tween(180),
                    targetOffsetY = { fullHeight -> fullHeight / 12 },
                ) + fadeOut(tween(150)),
                modifier = Modifier.fillMaxSize(),
            ) {
                ListeningStatsScreen(
                    state = statsUiState,
                    onBack = viewModel::closeSettingsSheet,
                    onSelectTab = statsViewModel::selectTab,
                    onSelectRange = statsViewModel::selectRange,
                    onSelectRecapYear = statsViewModel::selectRecapYear,
                    onHistorySearchChange = statsViewModel::updateHistorySearch,
                    onSelectHistoryDateFilter = statsViewModel::selectHistoryDateFilter,
                    onOpenThresholds = statsViewModel::openThresholdDialog,
                    onOpenExport = statsViewModel::openExportSheet,
                    onOpenReset = statsViewModel::openResetConfirm,
                )
            }

            AnimatedVisibility(
                visible = uiState.activeSettingsSheet == SettingsDetailSheet.ABOUT,
                enter = slideInVertically(
                    animationSpec = tween(220),
                    initialOffsetY = { fullHeight -> fullHeight / 10 },
                ) + fadeIn(tween(200)),
                exit = slideOutVertically(
                    animationSpec = tween(180),
                    targetOffsetY = { fullHeight -> fullHeight / 12 },
                ) + fadeOut(tween(150)),
                modifier = Modifier.fillMaxSize(),
            ) {
                AboutAzureusScreen(
                    onBack = viewModel::closeSettingsSheet,
                    onNotify = { message ->
                        ioScope.launch {
                            snackbarHostState.showSnackbar(
                                message = message,
                                duration = SnackbarDuration.Short,
                            )
                        }
                    },
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = 88.dp),
            ) { data ->
                Snackbar(snackbarData = data)
            }

            if (uiState.isScannerSheetOpen) {
                ScannerStatusSheet(
                    progress = uiState.scanProgress,
                    savedFolders = uiState.scannedFolders,
                    permissionDenied = uiState.permissionDenied,
                    totalLibraryTracks = uiState.tracks.size,
                    onScanDevice = triggerDeviceScan,
                    onAddFolder = launchFolderPicker,
                    onImportFiles = launchFilePicker,
                    onRemoveFolder = viewModel::removeScannedFolder,
                    onDismiss = viewModel::closeScannerSheet,
                )
            }

            // Step 06 Import Preview Sheet
            uiState.pendingEqImportPreview?.let { preview ->
                val previewSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = viewModel::dismissEqImportPreview,
                    sheetState = previewSheetState,
                    containerColor = SurfaceCard,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    EqImportPreviewSheetContent(
                        preview = preview,
                        onApply = viewModel::confirmEqImportApply,
                        onSaveAsCustom = viewModel::confirmEqImportSaveAsCustom,
                        onCancel = viewModel::dismissEqImportPreview,
                    )
                }
            }

            // Step 06 Export Format Picker Sheet
            uiState.eqExportTarget?.let { targetPreset ->
                val exportSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = viewModel::dismissEqExportPicker,
                    sheetState = exportSheetState,
                    containerColor = SurfaceCard,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    EqExportFormatSheetContent(
                        presetName = targetPreset.name,
                        onSelectFormat = launchEqExportForFormat,
                        onDismiss = viewModel::dismissEqExportPicker,
                    )
                }
            }

            // Step 06 Import Error Dialog
            uiState.eqImportError?.let { error ->
                AlertDialog(
                    onDismissRequest = viewModel::dismissEqImportError,
                    containerColor = SurfaceCard,
                    title = { Text(error.title) },
                    text = { Text(error.message) },
                    confirmButton = {
                        TextButton(onClick = viewModel::dismissEqImportError) {
                            Text("OK", color = SapphireBlue)
                        }
                    },
                )
            }
            // Lyrics Offset Sheet
            if (lyricsUiState.isOffsetSheetOpen) {
                val offsetSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = lyricsViewModel::closeOffsetSheet,
                    sheetState = offsetSheetState,
                    containerColor = SurfaceCard,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    LyricsOffsetSheetContent(
                        offsetMs = lyricsUiState.offsetMs,
                        onNudge = lyricsViewModel::nudgeOffsetMs,
                        onSetOffset = lyricsViewModel::setOffsetMs,
                        onReset = lyricsViewModel::resetOffset,
                        onDismiss = lyricsViewModel::closeOffsetSheet,
                    )
                }
            }

            // Lyrics Online Search Sheet
            if (lyricsUiState.isSearchSheetOpen) {
                val searchSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = lyricsViewModel::closeSearchSheet,
                    sheetState = searchSheetState,
                    containerColor = SurfaceCard,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    LyricsSearchSheetContent(
                        query = lyricsUiState.searchQuery,
                        trackDurationMs = uiState.playback.effectiveDurationMs,
                        isSearching = lyricsUiState.isSearching,
                        results = lyricsUiState.searchResults,
                        error = lyricsUiState.searchError,
                        providerNames = lyricsUiState.availableProviderNames,
                        onQueryChange = lyricsViewModel::updateSearchQuery,
                        onSearch = { lyricsViewModel.runSearch(forceNetwork = false) },
                        onSelectResult = lyricsViewModel::applySearchResult,
                        onDismiss = lyricsViewModel::closeSearchSheet,
                    )
                }
            }

            // Listening Statistics Dialogs & Export Sheet
            if (statsUiState.isThresholdDialogOpen) {
                PlayThresholdDialog(
                    config = statsUiState.config,
                    onSave = statsViewModel::saveThresholds,
                    onDismiss = statsViewModel::dismissThresholdDialog,
                )
            }
            if (statsUiState.isExportSheetOpen) {
                val statsExportSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = statsViewModel::dismissExportSheet,
                    sheetState = statsExportSheetState,
                    containerColor = SurfaceCard,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    StatsExportSheetContent(
                        onSelectFormat = launchStatsExport,
                        onDismiss = statsViewModel::dismissExportSheet,
                    )
                }
            }
            if (statsUiState.isResetConfirmOpen) {
                ResetStatsConfirmDialog(
                    onConfirm = statsViewModel::resetAllStatistics,
                    onDismiss = statsViewModel::dismissResetConfirm,
                )
            }
        }
    }
}

private fun resolveDocumentDisplayName(context: android.content.Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            } else {
                null
            }
        } ?: uri.lastPathSegment?.substringAfterLast('/')
    } catch (_: Throwable) {
        uri.lastPathSegment?.substringAfterLast('/')
    }
}

private fun resolveTreeDisplayName(treeUri: Uri): String {
    return try {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        docId.substringAfter(':').substringAfterLast('/').ifBlank { docId }
    } catch (_: Throwable) {
        treeUri.lastPathSegment?.substringAfterLast('/') ?: "Music Folder"
    }
}

private const val MAX_EQ_IMPORT_BYTES = 2 * 1024 * 1024 // Match EqParsingUtils 2 MB cap

private sealed interface EqReadResult {
    data class Loaded(val bytes: ByteArray, val displayName: String?) : EqReadResult
    data class Failure(val message: String) : EqReadResult
}

private fun readBoundedBytes(stream: java.io.InputStream, maxBytes: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    var total = 0
    while (true) {
        val read = stream.read(buffer)
        if (read <= 0) break
        total += read
        if (total > maxBytes) {
            throw IllegalArgumentException("File exceeds 2 MB equalizer preset limit.")
        }
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}
