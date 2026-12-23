package com.example.ui.screens.nowplaying

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AdvancedAudioSettings
import com.example.domain.model.AudioFormatSpec
import com.example.domain.model.OutputAudioInfo
import com.example.domain.model.RepeatMode
import com.example.domain.model.SleepTimerMode
import com.example.domain.model.Track
import com.example.domain.playback.PlaybackState
import com.example.ui.components.AlbumArtwork
import com.example.ui.components.rememberArtworkAmbientColor
import com.example.ui.screens.settings.PlaybackSpeedSheetContent
import com.example.ui.screens.settings.SleepTimerSheetContent
import com.example.ui.screens.settings.formatSleepTimerRemaining
import com.example.ui.theme.BadgeSurface
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHairline
import com.example.ui.theme.SurfaceHover
import com.example.ui.theme.TabularTimestampStyle
import com.example.ui.theme.TextTertiary
import com.example.ui.util.formatDuration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    playback: PlaybackState,
    onCollapse: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSelectQueueTrack: (Track) -> Unit,
    onRemoveQueueItem: (Int) -> Unit = {},
    onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> },
    onClearQueue: () -> Unit = {},
    onDismissError: () -> Unit = {},
    onSetPlaybackSpeed: (Float) -> Unit = {},
    onStartSleepTimerMinutes: (Int) -> Unit = {},
    onStartSleepTimerEndOfTrack: () -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    onOpenLyrics: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onCollapse)

    val track = playback.currentTrack ?: return
    var showQueueSheet by remember { mutableStateOf(false) }
    var showAudioInfoSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }

    // Restrained dominant color extracted from the active artwork for the subtle AMOLED halo
    val targetAmbientColor = rememberArtworkAmbientColor(
        artwork = track.artwork,
        fallback = MaterialTheme.colorScheme.primary,
    )
    val ambientColor by animateColorAsState(
        targetValue = targetAmbientColor,
        animationSpec = tween(durationMillis = 520),
        label = "artwork_ambient_color",
    )
    val ambientAlpha by animateFloatAsState(
        targetValue = if (playback.isPlaying) 0.24f else 0.13f,
        animationSpec = tween(durationMillis = 420),
        label = "artwork_ambient_alpha",
    )

    // Smooth Apple Music-inspired artwork breathing scale
    val artworkScale by animateFloatAsState(
        targetValue = if (playback.isPlaying) 1f else 0.90f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "artwork_scale",
    )

    var isDraggingSlider by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    // Smooth linear interpolation tuned for real Media3 250ms updates; instant tracking while dragging
    val animatedPlaybackFraction by animateFloatAsState(
        targetValue = playback.progressFraction,
        animationSpec = if (isDraggingSlider || playback.progressFraction < 0.01f) {
            tween(durationMillis = 0)
        } else {
            tween(durationMillis = 240, easing = LinearEasing)
        },
        label = "playback_progress_smooth",
    )
    val effectiveDurationMs = playback.effectiveDurationMs
    val displayFraction = if (isDraggingSlider) dragFraction else animatedPlaybackFraction
    val displayPositionMs = (effectiveDurationMs * displayFraction).toLong()

    val shuffleStateDesc = stringResource(
        if (playback.shuffleEnabled) R.string.now_playing_shuffle_on else R.string.now_playing_shuffle_off
    )
    val repeatStateDesc = stringResource(
        when (playback.repeatMode) {
            RepeatMode.OFF -> R.string.now_playing_repeat_off
            RepeatMode.ALL -> R.string.now_playing_repeat_all
            RepeatMode.ONE -> R.string.now_playing_repeat_one
        }
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("now_playing_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 540.dp)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Subtle pull handle indicator
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(SurfaceBorderStrong)
                    .clickable(onClick = onCollapse),
            )
            Spacer(modifier = Modifier.height(8.dp))

            // Top bar: collapse, source label, queue
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onCollapse,
                    modifier = Modifier.testTag("now_playing_collapse"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.now_playing_collapse),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(30.dp),
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.now_playing_playing_from),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary,
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = playback.sourceLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onOpenLyrics,
                        modifier = Modifier.testTag("now_playing_lyrics_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lyrics,
                            contentDescription = stringResource(R.string.now_playing_lyrics),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    IconButton(
                        onClick = { showQueueSheet = true },
                        modifier = Modifier.testTag("now_playing_queue_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = stringResource(R.string.now_playing_queue),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }

            // Centered responsive album artwork with subtle dominant-color ambient glow
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .drawBehind {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val haloRadius = (minOf(size.width, size.height) * 0.62f).coerceAtLeast(1f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to ambientColor.copy(alpha = ambientAlpha),
                                    0.52f to ambientColor.copy(alpha = ambientAlpha * 0.36f),
                                    1.0f to Color.Transparent,
                                ),
                                center = center,
                                radius = haloRadius,
                            ),
                            radius = haloRadius,
                            center = center,
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                val maxArtSize = minOf(maxWidth, maxHeight) * 0.90f
                AnimatedContent(
                    targetState = track.artwork,
                    transitionSpec = {
                        (fadeIn(tween(240)) + scaleIn(initialScale = 0.95f)) togetherWith
                            (fadeOut(tween(180)) + scaleOut(targetScale = 0.95f))
                    },
                    label = "now_playing_artwork",
                ) { art ->
                    AlbumArtwork(
                        artwork = art,
                        contentDescription = stringResource(R.string.cd_album_art, track.albumTitle),
                        cornerRadius = 18.dp,
                        modifier = Modifier
                            .size(maxArtSize.coerceAtLeast(180.dp))
                            .scale(artworkScale),
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Track title, artist & favorite button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = track.title,
                        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(160)) },
                        label = "now_playing_title",
                    ) { title ->
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "${track.artistName} — ${track.albumTitle}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                PressFeedbackIconButton(
                    onClick = { onToggleFavorite(track.id) },
                    modifier = Modifier.testTag("now_playing_favorite"),
                ) {
                    val favTint by animateColorAsState(
                        targetValue = if (track.isFavorite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = tween(180),
                        label = "favorite_tint",
                    )
                    Icon(
                        imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = stringResource(R.string.now_playing_favorite),
                        tint = favTint,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Refined draggable progress bar with smooth animations & tabular timestamps
            Column(modifier = Modifier.fillMaxWidth()) {
                AzureusSeekBar(
                    fraction = displayFraction,
                    isDragging = isDraggingSlider,
                    activeColor = MaterialTheme.colorScheme.primary,
                    inactiveColor = SurfaceHover,
                    thumbColor = MaterialTheme.colorScheme.onBackground,
                    onDragStart = { fraction ->
                        isDraggingSlider = true
                        dragFraction = fraction
                    },
                    onDragChange = { fraction ->
                        dragFraction = fraction
                    },
                    onDragEnd = { fraction ->
                        onSeekFraction(fraction)
                        isDraggingSlider = false
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("now_playing_seek_slider"),
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val timeColor by animateColorAsState(
                        targetValue = if (isDraggingSlider) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = tween(140),
                        label = "elapsed_time_color",
                    )
                    Text(
                        text = formatDuration(displayPositionMs),
                        style = TabularTimestampStyle,
                        color = timeColor,
                        modifier = Modifier.testTag("now_playing_elapsed_time"),
                    )
                    Text(
                        text = formatDuration(effectiveDurationMs),
                        style = TabularTimestampStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("now_playing_total_time"),
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Primary transport controls with consistent spacing & subtle press-scale feedback
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PressFeedbackIconButton(
                    onClick = onSkipPrevious,
                    modifier = Modifier.testTag("now_playing_previous"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = stringResource(R.string.now_playing_previous),
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(40.dp),
                    )
                }

                PlayPauseCircleButton(
                    isPlaying = playback.isPlaying,
                    onClick = onTogglePlayPause,
                    modifier = Modifier.testTag("now_playing_play_pause"),
                )

                PressFeedbackIconButton(
                    onClick = onSkipNext,
                    modifier = Modifier.testTag("now_playing_next"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = stringResource(R.string.now_playing_next),
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Secondary row: Shuffle, dynamic truthful Audio Info pill, Repeat
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PressFeedbackIconButton(
                    onClick = onToggleShuffle,
                    modifier = Modifier
                        .semantics { stateDescription = shuffleStateDesc }
                        .testTag("now_playing_shuffle"),
                ) {
                    val shuffleColor by animateColorAsState(
                        targetValue = if (playback.shuffleEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            TextTertiary
                        },
                        animationSpec = tween(180),
                        label = "shuffle_color",
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = stringResource(R.string.now_playing_shuffle),
                            tint = shuffleColor,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(
                                    if (playback.shuffleEnabled) MaterialTheme.colorScheme.primary
                                    else Color.Transparent
                                ),
                        )
                    }
                }

                AudioFormatBadge(
                    audioFormat = track.audioFormat,
                    onClick = { showAudioInfoSheet = true },
                    modifier = Modifier.testTag("now_playing_audio_badge"),
                )

                PressFeedbackIconButton(
                    onClick = onCycleRepeat,
                    modifier = Modifier
                        .semantics { stateDescription = repeatStateDesc }
                        .testTag("now_playing_repeat"),
                ) {
                    val repeatActive = playback.repeatMode != RepeatMode.OFF
                    val repeatColor by animateColorAsState(
                        targetValue = if (repeatActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            TextTertiary
                        },
                        animationSpec = tween(180),
                        label = "repeat_color",
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = if (playback.repeatMode == RepeatMode.ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            },
                            contentDescription = stringResource(R.string.now_playing_repeat),
                            tint = repeatColor,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(
                                    if (repeatActive) MaterialTheme.colorScheme.primary
                                    else Color.Transparent
                                ),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val activeError = playback.error
            if (activeError != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f))
                        .border(
                            0.5.dp,
                            MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                            RoundedCornerShape(10.dp),
                        )
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                        .testTag("now_playing_error_banner"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = activeError.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onDismissError,
                        modifier = Modifier.testTag("now_playing_dismiss_error"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.dismiss_error),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            } else {
                val statusText = when {
                    playback.isBuffering -> stringResource(R.string.now_playing_buffering)
                    else -> playback.outputAudioInfo.deviceTypeLabel
                }
                val activeSpeed = playback.advancedAudioSettings.playbackSpeed
                val speedLabel = AdvancedAudioSettings.formatSpeed(activeSpeed)
                val speedActive = kotlin.math.abs(activeSpeed - 1.0f) > 0.01f
                val timer = playback.sleepTimer
                val timerLabel = when (timer.mode) {
                    SleepTimerMode.OFF -> null
                    SleepTimerMode.END_OF_TRACK -> "Track"
                    SleepTimerMode.DURATION -> formatSleepTimerRemaining(timer.remainingMs)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showSpeedSheet = true }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .semantics {
                                contentDescription = "Playback speed $speedLabel"
                            }
                            .testTag("now_playing_speed_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Speed,
                                contentDescription = null,
                                tint = if (speedActive) MaterialTheme.colorScheme.primary else TextTertiary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = speedLabel,
                                style = TabularTimestampStyle.copy(
                                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                ),
                                color = if (speedActive) MaterialTheme.colorScheme.primary else TextTertiary,
                            )
                        }
                    }

                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                            .testTag("now_playing_output_status"),
                    )

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showSleepTimerSheet = true }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .semantics {
                                contentDescription = if (timerLabel != null) "Sleep timer $timerLabel" else "Sleep timer"
                            }
                            .testTag("now_playing_sleep_timer_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Timer,
                                contentDescription = null,
                                tint = if (timer.isActive) MaterialTheme.colorScheme.primary else TextTertiary,
                                modifier = Modifier.size(16.dp),
                            )
                            if (timerLabel != null) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = timerLabel,
                                    style = TabularTimestampStyle.copy(
                                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }

    if (showSpeedSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSpeedSheet = false },
            sheetState = sheetState,
            containerColor = SurfaceCard,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            PlaybackSpeedSheetContent(
                currentSpeed = playback.advancedAudioSettings.playbackSpeed,
                onSelectSpeed = onSetPlaybackSpeed,
                onDismiss = { showSpeedSheet = false },
            )
        }
    }

    if (showSleepTimerSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSleepTimerSheet = false },
            sheetState = sheetState,
            containerColor = SurfaceCard,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            SleepTimerSheetContent(
                sleepTimer = playback.sleepTimer,
                onStartMinutes = onStartSleepTimerMinutes,
                onStartEndOfTrack = onStartSleepTimerEndOfTrack,
                onCancel = onCancelSleepTimer,
                onDismiss = { showSleepTimerSheet = false },
            )
        }
    }

    if (showAudioInfoSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAudioInfoSheet = false },
            sheetState = sheetState,
            containerColor = SurfaceCard,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            AudioInfoSheetContent(
                track = track,
                outputInfo = playback.outputAudioInfo,
                onDismiss = { showAudioInfoSheet = false },
            )
        }
    }

    if (showQueueSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            sheetState = sheetState,
            containerColor = SurfaceCard,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.now_playing_queue),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (playback.queue.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                onClearQueue()
                                showQueueSheet = false
                            },
                            modifier = Modifier.testTag("queue_clear_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.queue_clear),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                if (playback.queue.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.queue_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextTertiary,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(380.dp),
                    ) {
                        itemsIndexed(
                            items = playback.queue,
                            key = { index, t -> "q_${index}_${t.id}" },
                        ) { index, queueTrack ->
                            QueueTrackRow(
                                track = queueTrack,
                                isCurrentTrack = queueTrack.id == track.id,
                                canMoveUp = index > 0,
                                canMoveDown = index < playback.queue.lastIndex,
                                showDivider = index < playback.queue.lastIndex,
                                onSelect = {
                                    onSelectQueueTrack(queueTrack)
                                    showQueueSheet = false
                                },
                                onMoveUp = { onMoveQueueItem(index, index - 1) },
                                onMoveDown = { onMoveQueueItem(index, index + 1) },
                                onRemove = { onRemoveQueueItem(index) },
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun QueueTrackRow(
    track: Track,
    isCurrentTrack: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    showDivider: Boolean,
    onSelect: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onSelect)
                .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                .testTag("queue_row_${track.id}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AlbumArtwork(
                artwork = track.artwork,
                contentDescription = stringResource(R.string.cd_album_art, track.albumTitle),
                cornerRadius = 6.dp,
                modifier = Modifier.size(44.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isCurrentTrack) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artistName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onMoveUp,
                enabled = canMoveUp,
                modifier = Modifier.testTag("queue_move_up_${track.id}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = stringResource(R.string.queue_move_up),
                    tint = if (canMoveUp) MaterialTheme.colorScheme.onSurfaceVariant else SurfaceBorderStrong,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = onMoveDown,
                enabled = canMoveDown,
                modifier = Modifier.testTag("queue_move_down_${track.id}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = stringResource(R.string.queue_move_down),
                    tint = if (canMoveDown) MaterialTheme.colorScheme.onSurfaceVariant else SurfaceBorderStrong,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.testTag("queue_remove_${track.id}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.queue_remove),
                    tint = TextTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = SurfaceHairline,
                modifier = Modifier.padding(start = 72.dp, end = 20.dp),
            )
        }
    }
}

/**
 * Displays actual stream quality truthfully for FLAC, WAV, ALAC, MP3, and AAC.
 * Never shows Lossless or Hi-Res labels for lossy codecs or missing source metadata.
 */
@Composable
private fun AudioFormatBadge(
    audioFormat: AudioFormatSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val badgeBorderColor by animateColorAsState(
        targetValue = if (audioFormat.isHiRes) {
            SapphireBlue.copy(alpha = 0.55f)
        } else {
            SurfaceBorderStrong
        },
        animationSpec = tween(220),
        label = "audio_badge_border",
    )
    val badgeTextColor by animateColorAsState(
        targetValue = if (audioFormat.isLossless) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(220),
        label = "audio_badge_text",
    )

    val cdText = buildString {
        append(audioFormat.compactBadgeLabel)
        if (audioFormat.specSummary.isNotBlank()) {
            append(", ")
            append(audioFormat.specSummary)
        }
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(BadgeSurface)
            .border(0.75.dp, badgeBorderColor, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = cdText }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = audioFormat,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            label = "audio_badge_content",
        ) { spec ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = spec.compactBadgeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (spec.specSummary.isNotBlank()) {
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = spec.specSummary,
                        style = TabularTimestampStyle.copy(
                            fontSize = MaterialTheme.typography.labelSmall.fontSize,
                            lineHeight = MaterialTheme.typography.labelSmall.lineHeight,
                        ),
                        color = TextTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun AzureusSeekBar(
    fraction: Float,
    isDragging: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    thumbColor: Color,
    onDragStart: (Float) -> Unit,
    onDragChange: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 5.dp else 3.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "seek_track_height",
    )
    val thumbRadius by animateDpAsState(
        targetValue = if (isDragging) 7.dp else 4.5.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "seek_thumb_radius",
    )
    val density = LocalDensity.current

    Box(
        modifier = modifier
            .height(36.dp)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f)
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val target = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onDragStart(target)
                    onDragEnd(target)
                }
            }
            .pointerInput(Unit) {
                var currentFrac = clamped
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        currentFrac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onDragStart(currentFrac)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        currentFrac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onDragChange(currentFrac)
                    },
                    onDragEnd = {
                        onDragEnd(currentFrac)
                    },
                    onDragCancel = {
                        onDragEnd(currentFrac)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val trackH = with(density) { trackHeight.toPx() }
            val thumbR = with(density) { thumbRadius.toPx() }
            val centerY = size.height / 2f
            val corner = CornerRadius(trackH / 2f, trackH / 2f)

            val trackStart = 0f
            val trackWidth = size.width
            val thumbCenterX = (trackWidth * clamped).coerceIn(thumbR, (trackWidth - thumbR).coerceAtLeast(thumbR))

            // Inactive background track
            drawRoundRect(
                color = inactiveColor,
                topLeft = Offset(trackStart, centerY - trackH / 2f),
                size = Size(trackWidth, trackH),
                cornerRadius = corner,
            )

            // Active Sapphire progress track
            if (clamped > 0f) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(trackStart, centerY - trackH / 2f),
                    size = Size((trackWidth * clamped).coerceAtLeast(trackH), trackH),
                    cornerRadius = corner,
                )
            }

            // Minimalist thumb dot
            drawCircle(
                color = thumbColor,
                radius = thumbR,
                center = Offset(thumbCenterX, centerY),
            )
        }
    }
}

@Composable
private fun PlayPauseCircleButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "play_pause_press_scale",
    )

    Box(
        modifier = modifier
            .size(72.dp)
            .scale(scale)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onBackground)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = MaterialTheme.colorScheme.background),
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = isPlaying,
            transitionSpec = {
                (fadeIn(tween(140)) + scaleIn(initialScale = 0.85f)) togetherWith
                    (fadeOut(tween(120)) + scaleOut(targetScale = 0.85f))
            },
            label = "now_playing_play_icon",
        ) { playing ->
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(
                    if (playing) R.string.now_playing_pause else R.string.now_playing_play
                ),
                tint = MaterialTheme.colorScheme.background,
                modifier = Modifier.size(38.dp),
            )
        }
    }
}

@Composable
private fun PressFeedbackIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.86f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "icon_press_scale",
    )

    IconButton(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier.scale(scale),
        content = content,
    )
}

@Composable
private fun AudioInfoSheetContent(
    track: Track,
    outputInfo: OutputAudioInfo,
    onDismiss: () -> Unit,
) {
    val spec = track.audioFormat
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 28.dp),
    ) {
        Text(
            text = stringResource(R.string.now_playing_audio_info_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.now_playing_audio_info_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.now_playing_section_source).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceElevated)
                .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            val sourceRows = buildList {
                add(Triple(stringResource(R.string.now_playing_audio_codec), spec.codec.displayName, false))
                add(Triple(stringResource(R.string.now_playing_audio_classification), spec.tierClassification, spec.isHiRes))
                spec.formattedBitDepth?.let { add(Triple(stringResource(R.string.now_playing_audio_bit_depth), it, false)) }
                spec.formattedSampleRate?.let { add(Triple(stringResource(R.string.now_playing_audio_sample_rate), it, false)) }
                spec.formattedChannels?.let { add(Triple(stringResource(R.string.now_playing_audio_channels), it, false)) }
                spec.formattedBitrate?.let { add(Triple(stringResource(R.string.now_playing_audio_bitrate), it, false)) }
                spec.containerLabel?.let { add(Triple(stringResource(R.string.now_playing_audio_container), it, false)) }
                if (track.replayGain.hasAnyTag) {
                    add(Triple(stringResource(R.string.now_playing_replay_gain_label), track.replayGain.formattedSummary(), false))
                }
            }
            sourceRows.forEachIndexed { idx, (label, value, accent) ->
                AudioSpecRow(
                    label = label,
                    value = value,
                    accentValue = accent,
                    showDivider = idx < sourceRows.lastIndex,
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.now_playing_section_output).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceElevated)
                .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            val outputRows = buildList {
                add(Triple(stringResource(R.string.now_playing_output_device), outputInfo.deviceName, false))
                add(Triple(stringResource(R.string.now_playing_output_type), outputInfo.deviceTypeLabel, false))
                outputInfo.formattedVerifiedOutputRate?.let {
                    add(Triple(stringResource(R.string.output_mixer_rate), it, true))
                }
                outputInfo.channelConfigSummary?.let {
                    add(Triple(stringResource(R.string.output_channel_config), it, false))
                }
                outputInfo.supportedRateSummary?.let {
                    add(Triple(stringResource(R.string.now_playing_output_rates), it, false))
                }
                add(Triple(stringResource(R.string.now_playing_output_processing), outputInfo.processingStatus, false))
            }
            outputRows.forEachIndexed { idx, (label, value, accent) ->
                AudioSpecRow(
                    label = label,
                    value = value,
                    accentValue = accent,
                    showDivider = idx < outputRows.lastIndex,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = outputInfo.routeNote,
            style = MaterialTheme.typography.bodySmall,
            color = TextTertiary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        Spacer(modifier = Modifier.height(18.dp))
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
                .testTag("audio_info_sheet_done"),
        ) {
            Text(stringResource(R.string.settings_dismiss), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun AudioSpecRow(
    label: String,
    value: String,
    showDivider: Boolean,
    accentValue: Boolean = false,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = TabularTimestampStyle.copy(
                    fontSize = MaterialTheme.typography.titleSmall.fontSize,
                ),
                color = if (accentValue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
        if (showDivider) {
            HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline)
        }
    }
}
