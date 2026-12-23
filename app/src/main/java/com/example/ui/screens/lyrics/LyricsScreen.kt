package com.example.ui.screens.lyrics

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.LyricsDocument
import com.example.domain.model.LyricsLine
import com.example.domain.model.LyricsLoadState
import com.example.domain.model.LyricsSyncEngine
import com.example.domain.playback.PlaybackState
import com.example.ui.components.AlbumArtwork
import com.example.ui.components.rememberArtworkAmbientColor
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.BadgeSurface
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SapphireBlueContainer
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceHover
import com.example.ui.theme.TabularTimestampStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.util.formatDuration
import com.example.ui.viewmodel.LyricsScreenUiState
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun LyricsScreen(
    playback: PlaybackState,
    lyricsState: LyricsScreenUiState,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekMs: (Long) -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleTranslations: () -> Unit,
    onSetAutoScroll: (Boolean) -> Unit,
    onToggleFullscreen: () -> Unit,
    onExitFullscreen: () -> Unit,
    onToggleArtworkBackground: () -> Unit,
    onOpenOffset: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenEditor: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler {
        if (lyricsState.isFullscreen) {
            onExitFullscreen()
        } else {
            onBack()
        }
    }

    val track = playback.currentTrack ?: return
    val doc = lyricsState.activeDocument
    val ambientColor by animateColorAsState(
        targetValue = rememberArtworkAmbientColor(artwork = track.artwork, fallback = SapphireBlue),
        animationSpec = tween(500),
        label = "lyrics_ambient",
    )

    // Compute active line index cleanly without forcing unnecessary full-list recompositions
    val activeLineIndex by remember(doc, lyricsState.offsetMs, playback.positionMs) {
        derivedStateOf {
            if (doc != null && doc.isSynced) {
                LyricsSyncEngine.findActiveLineIndex(
                    lines = doc.lines,
                    positionMs = playback.positionMs,
                    offsetMs = lyricsState.offsetMs,
                )
            } else {
                -1
            }
        }
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var userScrolledAway by remember(doc?.id) { mutableStateOf(false) }

    // Pause auto-scroll naturally when user drags the lyric list manually
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && doc?.isSynced == true && lyricsState.autoScrollEnabled) {
            userScrolledAway = true
        }
    }

    // Re-enable auto-scroll automatically when track changes
    LaunchedEffect(track.id) {
        userScrolledAway = false
        listState.scrollToItem(0)
    }

    // Smoothly auto-scroll to keep the active lyric line comfortably centered
    LaunchedEffect(activeLineIndex, lyricsState.autoScrollEnabled, userScrolledAway, doc?.id) {
        if (doc?.isSynced == true &&
            lyricsState.autoScrollEnabled &&
            !userScrolledAway &&
            activeLineIndex in doc.lines.indices
        ) {
            val layoutInfo = listState.layoutInfo
            val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
            val scrollOffset = if (viewportHeight > 0) -(viewportHeight / 3) else -200
            listState.animateScrollToItem(
                index = activeLineIndex,
                scrollOffset = scrollOffset,
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AmoledBlack)
            .testTag("lyrics_screen"),
    ) {
        // Optional subtle artwork ambient background behind pure black readability scrim
        if (lyricsState.showArtworkBackground) {
            AlbumArtwork(
                artwork = track.artwork,
                contentDescription = null,
                cornerRadius = 0.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.16f),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to AmoledBlack.copy(alpha = 0.86f),
                                0.28f to ambientColor.copy(alpha = 0.18f),
                                0.55f to AmoledBlack.copy(alpha = 0.78f),
                                1.0f to AmoledBlack.copy(alpha = 0.96f),
                            )
                        )
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar (collapses in fullscreen zen mode)
            AnimatedVisibility(
                visible = !lyricsState.isFullscreen,
                enter = fadeIn(tween(200)) + slideInVertically { -it / 2 },
                exit = fadeOut(tween(180)) + slideOutVertically { -it / 2 },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("lyrics_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = track.artistName,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (doc != null) {
                                Text(
                                    text = "• ${doc.sourceBadgeLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SapphireBlue,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onToggleArtworkBackground,
                        modifier = Modifier.testTag("lyrics_toggle_artwork_bg"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Image,
                            contentDescription = stringResource(R.string.lyrics_cd_toggle_background),
                            tint = if (lyricsState.showArtworkBackground) SapphireBlue else TextTertiary,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    IconButton(
                        onClick = onOpenSearch,
                        modifier = Modifier.testTag("lyrics_search_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = stringResource(R.string.lyrics_search_title),
                            tint = TextSecondary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    IconButton(
                        onClick = onOpenEditor,
                        modifier = Modifier.testTag("lyrics_editor_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = stringResource(R.string.lyrics_edit_title),
                            tint = TextSecondary,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
            }

            // Main lyrics content area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleFullscreen,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                when (val state = lyricsState.loadState) {
                    LyricsLoadState.Idle, LyricsLoadState.Loading -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                color = SapphireBlue,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(32.dp),
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.lyrics_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                    }

                    is LyricsLoadState.Error -> {
                        LyricsEmptyState(
                            title = stringResource(R.string.lyrics_error_title),
                            subtitle = state.message,
                            primaryLabel = stringResource(R.string.lyrics_retry),
                            onPrimary = onRetry,
                            secondaryLabel = stringResource(R.string.lyrics_edit_add),
                            onSecondary = onOpenEditor,
                        )
                    }

                    is LyricsLoadState.Empty -> {
                        LyricsEmptyState(
                            title = stringResource(R.string.lyrics_empty_title),
                            subtitle = stringResource(R.string.lyrics_empty_subtitle),
                            primaryLabel = stringResource(R.string.lyrics_search_online),
                            onPrimary = onOpenSearch,
                            secondaryLabel = stringResource(R.string.lyrics_edit_add),
                            onSecondary = onOpenEditor,
                        )
                    }

                    is LyricsLoadState.Loaded -> {
                        val loadedDoc = state.document
                        if (loadedDoc.isInstrumental) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .padding(horizontal = 32.dp)
                                    .testTag("lyrics_instrumental_state"),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .background(SapphireBlueContainer)
                                        .border(1.dp, SapphireBlue.copy(alpha = 0.45f), CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.MusicNote,
                                        contentDescription = null,
                                        tint = SapphireBlue,
                                        modifier = Modifier.size(30.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = stringResource(R.string.lyrics_instrumental_title),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = TextPrimary,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.lyrics_instrumental_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center,
                                )
                                if (!loadedDoc.providerAttribution.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = loadedDoc.providerAttribution,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextTertiary,
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(
                                    start = 24.dp,
                                    end = 24.dp,
                                    top = if (lyricsState.isFullscreen) 96.dp else 44.dp,
                                    bottom = 140.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(if (loadedDoc.isSynced) 18.dp else 10.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("lyrics_list"),
                            ) {
                                itemsIndexed(
                                    items = loadedDoc.lines,
                                    key = { index, line -> "${loadedDoc.id}_${index}_${line.timestampMs ?: -1}" },
                                ) { index, line ->
                                    if (line.text.isBlank()) {
                                        Spacer(modifier = Modifier.height(12.dp))
                                    } else {
                                        val isActive = loadedDoc.isSynced && index == activeLineIndex
                                        val distance = if (loadedDoc.isSynced && activeLineIndex >= 0) {
                                            abs(index - activeLineIndex)
                                        } else {
                                            0
                                        }
                                        LyricLineRow(
                                            line = line,
                                            isSynced = loadedDoc.isSynced,
                                            isActive = isActive,
                                            distanceFromActive = distance,
                                            showTranslation = lyricsState.showTranslations,
                                            onClick = {
                                                val ts = line.timestampMs
                                                if (ts != null) {
                                                    val adjusted = (ts - lyricsState.offsetMs).coerceAtLeast(0L)
                                                    onSeekMs(adjusted)
                                                    userScrolledAway = false
                                                } else {
                                                    onToggleFullscreen()
                                                }
                                            },
                                            modifier = Modifier.testTag("lyrics_line_$index"),
                                        )
                                    }
                                }

                                // Provider / Source attribution footer
                                if (!loadedDoc.providerAttribution.isNullOrBlank()) {
                                    item(key = "attribution_footer") {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 24.dp),
                                        ) {
                                            Text(
                                                text = loadedDoc.providerAttribution,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextTertiary,
                                            )
                                            if (!loadedDoc.language.isNullOrBlank()) {
                                                Text(
                                                    text = "Language: ${loadedDoc.language}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TextTertiary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Floating "Sync to Playing" button when user manually scrolls away
                androidx.compose.animation.AnimatedVisibility(
                    visible = doc?.isSynced == true && userScrolledAway && activeLineIndex >= 0,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(180)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp),
                ) {
                    Surface(
                        color = SapphireBlueContainer,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .border(0.75.dp, SapphireBlue.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
                            .clickable {
                                userScrolledAway = false
                                onSetAutoScroll(true)
                                coroutineScope.launch {
                                    if (doc != null && activeLineIndex in doc.lines.indices) {
                                        val viewport = listState.layoutInfo.viewportEndOffset - listState.layoutInfo.viewportStartOffset
                                        listState.animateScrollToItem(
                                            activeLineIndex,
                                            scrollOffset = if (viewport > 0) -(viewport / 3) else -200,
                                        )
                                    }
                                }
                            }
                            .testTag("lyrics_sync_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Sync,
                                contentDescription = null,
                                tint = SapphireBlue,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.lyrics_resync),
                                style = MaterialTheme.typography.labelLarge,
                                color = SapphireBlue,
                            )
                        }
                    }
                }

                // Exit fullscreen button subtly pinned in corner during fullscreen mode
                androidx.compose.animation.AnimatedVisibility(
                    visible = lyricsState.isFullscreen,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(180)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                ) {
                    IconButton(
                        onClick = onExitFullscreen,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(SurfaceCard.copy(alpha = 0.72f))
                            .testTag("lyrics_exit_fullscreen"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FullscreenExit,
                            contentDescription = stringResource(R.string.lyrics_cd_exit_fullscreen),
                            tint = TextPrimary,
                        )
                    }
                }
            }

            // Bottom utility & playback bar (collapses in fullscreen zen mode)
            AnimatedVisibility(
                visible = !lyricsState.isFullscreen,
                enter = fadeIn(tween(200)) + slideInVertically { it / 2 },
                exit = fadeOut(tween(180)) + slideOutVertically { it / 2 },
            ) {
                LyricsBottomControls(
                    playback = playback,
                    lyricsState = lyricsState,
                    doc = doc,
                    onOpenOffset = onOpenOffset,
                    onToggleTranslations = onToggleTranslations,
                    onToggleFullscreen = onToggleFullscreen,
                    onToggleAutoScroll = {
                        val next = !lyricsState.autoScrollEnabled
                        onSetAutoScroll(next)
                        if (next) userScrolledAway = false
                    },
                    onSeekFraction = onSeekFraction,
                    onTogglePlayPause = onTogglePlayPause,
                    onSkipPrevious = onSkipPrevious,
                    onSkipNext = onSkipNext,
                )
            }
        }
    }
}

@Composable
private fun LyricLineRow(
    line: LyricsLine,
    isSynced: Boolean,
    isActive: Boolean,
    distanceFromActive: Int,
    showTranslation: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val targetColor = when {
        !isSynced -> TextPrimary.copy(alpha = 0.88f)
        isActive -> TextPrimary
        distanceFromActive == 1 -> TextSecondary.copy(alpha = 0.68f)
        else -> TextTertiary.copy(alpha = 0.56f)
    }
    val textColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(220),
        label = "lyric_line_color",
    )
    val scale by animateFloatAsState(
        targetValue = if (isActive) 1.0f else 0.96f,
        animationSpec = tween(220),
        label = "lyric_line_scale",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp)
            .graphicsLayer {
                scaleX = if (isSynced) scale else 1f
                scaleY = if (isSynced) scale else 1f
            },
        verticalAlignment = Alignment.Top,
    ) {
        if (isSynced) {
            Box(
                modifier = Modifier
                    .padding(top = 6.dp, end = 10.dp)
                    .width(3.dp)
                    .height(if (isActive) 24.dp else 0.dp)
                    .clip(CircleShape)
                    .background(if (isActive) SapphireBlue else Color.Transparent),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = line.text,
                fontFamily = PlusJakartaSansFontFamily,
                fontWeight = if (isActive) FontWeight.Bold else if (!isSynced) FontWeight.Medium else FontWeight.SemiBold,
                fontSize = if (isActive) 24.sp else if (isSynced) 20.sp else 18.sp,
                lineHeight = if (isActive) 32.sp else 27.sp,
                color = textColor,
            )
            if (showTranslation && !line.translation.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = line.translation,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isActive) SapphireBlue.copy(alpha = 0.92f) else TextTertiary.copy(alpha = 0.72f),
                )
            }
        }
    }
}

@Composable
private fun LyricsBottomControls(
    playback: PlaybackState,
    lyricsState: LyricsScreenUiState,
    doc: LyricsDocument?,
    onOpenOffset: () -> Unit,
    onToggleTranslations: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleAutoScroll: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val shownFraction = if (dragging) dragFraction else playback.progressFraction
    val effectiveDur = playback.effectiveDurationMs
    val shownPos = (effectiveDur * shownFraction).toLong()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color.Transparent, AmoledBlack.copy(alpha = 0.92f), AmoledBlack)
                )
            )
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        // Utility chip row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (doc?.isSynced == true) {
                LyricsChipButton(
                    icon = Icons.Outlined.Tune,
                    label = if (lyricsState.offsetMs != 0L) {
                        LyricsSyncEngine.formatOffsetMs(lyricsState.offsetMs)
                    } else {
                        stringResource(R.string.lyrics_offset_short)
                    },
                    active = lyricsState.offsetMs != 0L,
                    onClick = onOpenOffset,
                    testTag = "lyrics_offset_button",
                )
                LyricsChipButton(
                    icon = Icons.Outlined.Sync,
                    label = stringResource(R.string.lyrics_auto_scroll),
                    active = lyricsState.autoScrollEnabled,
                    onClick = onToggleAutoScroll,
                    testTag = "lyrics_autoscroll_toggle",
                )
            }
            if (doc?.hasTranslations == true) {
                LyricsChipButton(
                    icon = Icons.Outlined.Translate,
                    label = stringResource(R.string.lyrics_translate),
                    active = lyricsState.showTranslations,
                    onClick = onToggleTranslations,
                    testTag = "lyrics_translation_toggle",
                )
            }
            LyricsChipButton(
                icon = Icons.Outlined.Fullscreen,
                label = stringResource(R.string.lyrics_fullscreen),
                active = false,
                onClick = onToggleFullscreen,
                testTag = "lyrics_fullscreen_button",
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Compact scrub bar
        Slider(
            value = shownFraction,
            onValueChange = {
                dragging = true
                dragFraction = it
            },
            onValueChangeFinished = {
                onSeekFraction(dragFraction)
                dragging = false
            },
            colors = SliderDefaults.colors(
                thumbColor = TextPrimary,
                activeTrackColor = SapphireBlue,
                inactiveTrackColor = SurfaceHover,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("lyrics_seek_slider"),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(formatDuration(shownPos), style = TabularTimestampStyle, color = TextSecondary)
            Text(formatDuration(effectiveDur), style = TabularTimestampStyle, color = TextSecondary)
        }

        // Transport row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onSkipPrevious,
                modifier = Modifier.testTag("lyrics_previous"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = stringResource(R.string.now_playing_previous),
                    tint = TextPrimary,
                    modifier = Modifier.size(32.dp),
                )
            }
            Surface(
                shape = CircleShape,
                color = TextPrimary,
                modifier = Modifier
                    .size(54.dp)
                    .clickable(onClick = onTogglePlayPause)
                    .testTag("lyrics_play_pause"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(
                            if (playback.isPlaying) R.string.now_playing_pause else R.string.now_playing_play
                        ),
                        tint = AmoledBlack,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            IconButton(
                onClick = onSkipNext,
                modifier = Modifier.testTag("lyrics_next"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = stringResource(R.string.now_playing_next),
                    tint = TextPrimary,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
    }
}

@Composable
private fun LyricsChipButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(18.dp))
            .background(if (active) SapphireBlueContainer else BadgeSurface)
            .border(
                0.75.dp,
                if (active) SapphireBlue.copy(alpha = 0.6f) else SurfaceBorderStrong,
                RoundedCornerShape(18.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) SapphireBlue else TextSecondary,
            modifier = Modifier.size(15.dp),
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) SapphireBlue else TextSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun LyricsEmptyState(
    title: String,
    subtitle: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String,
    onSecondary: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp)
            .testTag("lyrics_empty_state"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(SurfaceCard)
                .border(0.75.dp, SurfaceBorderStrong, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.Lyrics,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(28.dp),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = onPrimary,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SapphireBlue, contentColor = TextPrimary),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("lyrics_empty_primary"),
        ) {
            Text(primaryLabel, style = MaterialTheme.typography.labelLarge)
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onSecondary,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("lyrics_empty_secondary"),
        ) {
            Text(secondaryLabel, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
        }
    }
}
