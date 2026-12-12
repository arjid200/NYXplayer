package com.nyxplayer.app.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ContentUris
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Rational
import android.view.ViewGroup
import androidx.annotation.OptIn as AndroidxOptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionOff
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.nyxplayer.app.NyxApplication
import com.nyxplayer.app.download.DownloadStatus
import com.nyxplayer.app.download.DownloadTaskState
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.ParsedMediaKind
import com.nyxplayer.app.player.TdlibStreamingDataSource
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.tdlib.TdlibManager
import com.nyxplayer.app.ui.theme.NyxTextStyles
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private val YouTubeRed = Color(0xFFFF0000)
private val YouTubeSheetBg = Color(0xFF181818)
private val YouTubeSheetDivider = Color(0xFF2B2B2B)
private val YouTubeCircleBg = Color.Black.copy(alpha = 0.45f)
private val YouTubeTextPrimary = Color(0xFFFFFFFF)
private val YouTubeTextMuted = Color(0xFFAAAAAA)

private enum class AspectMode(val label: String, val resizeMode: Int) {
    FIT("Original", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    ZOOM("Zoomed to fill", AspectRatioFrameLayout.RESIZE_MODE_ZOOM)
}

private enum class YtSettingsPage {
    MAIN, SPEED, AUDIO, SUBTITLES
}

private data class TrackChoice(
    val group: Tracks.Group,
    val trackIndex: Int,
    val label: String,
    val shortLabel: String,
    val isSelected: Boolean
)

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@AndroidxOptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    item: ForwardedMediaItem,
    downloadTaskState: DownloadTaskState?,
    tdlibManager: TdlibManager,
    directPlayUri: Uri? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onPreviousEpisode: (() -> Unit)? = null,
    onNextEpisode: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val coroutineScope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    val parsedTitleInfo = remember(item.fileName) {
        when (val parsed = MediaGroupingEngine.parseFilename(item.fileName)) {
            is ParsedMediaKind.SeriesEpisode -> {
                parsed.seriesTitle to "S${parsed.seasonNumber} E${parsed.episodeNumber}"
            }
            is ParsedMediaKind.Movie -> parsed.cleanTitle to null
        }
    }

    var isControlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var aspectMode by remember { mutableStateOf(AspectMode.FIT) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var isHold2xActive by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var settingsPage by remember { mutableStateOf(YtSettingsPage.MAIN) }
    var gearSpinCount by remember { mutableIntStateOf(0) }

    var doubleTapSide by remember { mutableStateOf<Int?>(null) } // -1 left, +1 right
    var doubleTapSeconds by remember { mutableIntStateOf(0) }
    var doubleTapTick by remember { mutableIntStateOf(0) }
    var zoomToastText by remember { mutableStateOf<String?>(null) }

    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var playerBufferedFraction by remember { mutableFloatStateOf(0f) }
    var tdlibBufferedBytes by remember { mutableLongStateOf(downloadTaskState?.downloadedBytes ?: 0L) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var videoStageWidthPx by remember { mutableIntStateOf(1) }

    // Immersive system bars
    DisposableEffect(activity) {
        if (activity != null) {
            val window = activity.window
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (activity != null) {
                val window = activity.window
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    val localCompletedUri = remember(directPlayUri, downloadTaskState?.status, item.fileName) {
        directPlayUri ?: run {
            val completedLoc = (downloadTaskState?.status as? DownloadStatus.Completed)?.savedLocation
                ?: item.localSavedUri
            if (!completedLoc.isNullOrBlank() &&
                (completedLoc.startsWith("content://") || completedLoc.startsWith("file://"))
            ) {
                Uri.parse(completedLoc)
            } else {
                findCompletedMediaUri(context, item.fileName)
            }
        }
    }

    val exoPlayer = remember(item.itemKey, localCompletedUri) {
        val dataSourceFactory = TdlibStreamingDataSource.Factory(
            tdlibManager = tdlibManager,
            item = item,
            onSpeedUpdate = { /* background streaming speed */ },
            onBufferedBytesUpdate = { bytes -> tdlibBufferedBytes = bytes }
        )
        val mediaSourceFactory = DefaultMediaSourceFactory(context)
            .setDataSourceFactory(dataSourceFactory)

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .apply {
                val mediaUri = localCompletedUri ?: Uri.parse(
                    "nyx://tdlib/${item.chatId}/${item.messageId}/${item.fileId}/${Uri.encode(item.fileName)}"
                )
                setMediaItem(MediaItem.Builder().setUri(mediaUri).build())
                playWhenReady = true
                prepare()
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (exoPlayer.duration > 0L) {
                    durationMs = exoPlayer.duration
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                val inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                    activity?.isInPictureInPictureMode == true
                if (!inPip) {
                    exoPlayer.pause()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Apply playback speed (2.0x while holding, otherwise user-selected speed)
    LaunchedEffect(playbackSpeed, isHold2xActive) {
        exoPlayer.setPlaybackSpeed(if (isHold2xActive) 2.0f else playbackSpeed)
    }

    // Poll playback position & buffered progress smoothly
    LaunchedEffect(exoPlayer, isScrubbing) {
        while (true) {
            if (!isScrubbing) {
                currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            }
            if (exoPlayer.duration > 0L) {
                durationMs = exoPlayer.duration
                playerBufferedFraction = (exoPlayer.bufferedPosition.toFloat() / durationMs.toFloat())
                    .coerceIn(0f, 1f)
            }
            delay(200L)
        }
    }

    // Auto-hide controls after 3.5 seconds of inactivity while playing
    LaunchedEffect(isControlsVisible, isPlaying, isLocked, settingsOpen, isScrubbing) {
        if (isControlsVisible && isPlaying && !isLocked && !settingsOpen && !isScrubbing) {
            delay(3_500L)
            isControlsVisible = false
        }
    }

    // Auto-clear double-tap seek ripple
    LaunchedEffect(doubleTapTick) {
        if (doubleTapTick > 0) {
            delay(850L)
            doubleTapSide = null
            doubleTapSeconds = 0
        }
    }

    // Auto-clear pinch-to-zoom toast pill
    LaunchedEffect(zoomToastText) {
        if (zoomToastText != null) {
            delay(1_200L)
            zoomToastText = null
        }
    }

    val toggleFullscreen = {
        activity?.requestedOrientation = if (isLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    val audioChoices = remember(currentTracks) {
        extractTrackChoices(currentTracks, C.TRACK_TYPE_AUDIO)
    }
    val subtitleChoices = remember(currentTracks) {
        extractTrackChoices(currentTracks, C.TRACK_TYPE_TEXT)
    }
    val activeAudioChoice = audioChoices.firstOrNull { it.isSelected }
    val activeSubtitleChoice = subtitleChoices.firstOrNull { it.isSelected }
    val captionsActive = activeSubtitleChoice != null

    val bufferedRatioFromTdlib = if (localCompletedUri != null) {
        1f
    } else if (item.fileSize > 0L) {
        (tdlibBufferedBytes.toFloat() / item.fileSize.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val combinedBufferFraction = maxOf(playerBufferedFraction, bufferedRatioFromTdlib)
    val playFraction = if (isScrubbing) {
        scrubFraction
    } else if (durationMs > 0L) {
        (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val gearRotation by animateFloatAsState(
        targetValue = gearSpinCount * 45f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "ytGearSpin"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { videoStageWidthPx = it.width.coerceAtLeast(1) }
            // Pinch-to-zoom two-finger gesture
            .pointerInput(isLocked) {
                if (isLocked) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var cumulativeZoom = 1f
                    var toggledThisPinch = false
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } >= 2) {
                            val zoomChange = event.calculateZoom()
                            cumulativeZoom *= zoomChange
                            if (!toggledThisPinch && (cumulativeZoom > 1.15f || cumulativeZoom < 0.87f)) {
                                toggledThisPinch = true
                                aspectMode = if (cumulativeZoom > 1.15f) AspectMode.ZOOM else AspectMode.FIT
                                zoomToastText = aspectMode.label
                            }
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            // Single tap, double-tap left/right, and press-and-hold 2x speed
            .pointerInput(isLocked, durationMs, videoStageWidthPx) {
                detectTapGestures(
                    onTap = {
                        if (!isLocked) {
                            isControlsVisible = !isControlsVisible
                        } else {
                            isControlsVisible = !isControlsVisible
                        }
                    },
                    onDoubleTap = { offset ->
                        if (isLocked) return@detectTapGestures
                        val isRightHalf = offset.x >= videoStageWidthPx / 2f
                        val newSide = if (isRightHalf) 1 else -1
                        val deltaMs = if (isRightHalf) 10_000L else -10_000L
                        val maxDur = durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                        exoPlayer.seekTo((exoPlayer.currentPosition + deltaMs).coerceIn(0L, maxDur))

                        doubleTapSeconds = if (doubleTapSide == newSide) {
                            doubleTapSeconds + 10
                        } else {
                            10
                        }
                        doubleTapSide = newSide
                        doubleTapTick++
                    },
                    onPress = {
                        if (isLocked) return@detectTapGestures
                        val holdJob = coroutineScope.launch {
                            delay(350L)
                            isHold2xActive = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        try {
                            tryAwaitRelease()
                        } finally {
                            holdJob.cancel()
                            isHold2xActive = false
                        }
                    }
                )
            }
    ) {
        // ExoPlayer Video Surface
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = exoPlayer
                    resizeMode = aspectMode.resizeMode
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                view.player = exoPlayer
                view.resizeMode = aspectMode.resizeMode
            },
            modifier = Modifier.fillMaxSize()
        )

        // YouTube Double-Tap Curved Side Ripple Overlay
        AnimatedVisibility(
            visible = doubleTapSide != null,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize()
        ) {
            val isRight = doubleTapSide == 1
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(0.46f)
                        .align(if (isRight) Alignment.CenterEnd else Alignment.CenterStart)
                        .clip(
                            if (isRight) {
                                RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50)
                            } else {
                                RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50)
                            }
                        )
                        .background(Color.White.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isRight) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
                            contentDescription = null,
                            tint = YouTubeTextPrimary,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = if (isRight) "$doubleTapSeconds seconds »" else "« $doubleTapSeconds seconds",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = YouTubeTextPrimary
                        )
                    }
                }
            }
        }

        // Top-Center 2x Speed Pill (Press & Hold)
        AnimatedVisibility(
            visible = isHold2xActive,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(top = 18.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.72f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "2x Speed",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = YouTubeTextPrimary
                    )
                    Icon(
                        imageVector = Icons.Rounded.FastForward,
                        contentDescription = null,
                        tint = YouTubeTextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Pinch-to-Zoom Toast Pill
        AnimatedVisibility(
            visible = zoomToastText != null,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.75f)
            ) {
                Text(
                    text = zoomToastText.orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = YouTubeTextPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // Buffering Spinner when controls are hidden
        if (isBuffering && !isControlsVisible && !isLocked) {
            CircularProgressIndicator(
                color = YouTubeTextPrimary,
                strokeWidth = 3.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp)
            )
        }

        // Screen Lock Mode: Small "Tap to unlock" Pill
        AnimatedVisibility(
            visible = isLocked && isControlsVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = 28.dp)
        ) {
            Surface(
                onClick = { isLocked = false },
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                modifier = Modifier.bounceClick(targetScale = 0.95f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = YouTubeTextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Tap to unlock",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = YouTubeTextPrimary
                    )
                }
            }
        }

        // Main YouTube Overlay Controls (180 ms fadeIn / fadeOut)
        AnimatedVisibility(
            visible = isControlsVisible && !isLocked,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Subtle Top Scrim Gradient
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)
                            )
                        )
                )

                // Subtle Bottom Scrim Gradient
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                            )
                        )
                )

                // Inset-safe HUD Container
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                ) {
                    // Top Control Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.bounceClick(targetScale = 0.92f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Collapse",
                                    tint = YouTubeTextPrimary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = parsedTitleInfo.first,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = YouTubeTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                parsedTitleInfo.second?.let { epBadge ->
                                    Text(
                                        text = epBadge,
                                        fontSize = 12.sp,
                                        color = YouTubeTextMuted,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            // Subtitles / CC Button with YouTube Red active underline
                            IconButton(
                                onClick = {
                                    if (subtitleChoices.isEmpty()) {
                                        settingsPage = YtSettingsPage.SUBTITLES
                                        settingsOpen = true
                                    } else if (captionsActive) {
                                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                            .buildUpon()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                            .build()
                                    } else {
                                        val firstSub = subtitleChoices.first()
                                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                            .buildUpon()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                            .setOverrideForType(
                                                TrackSelectionOverride(firstSub.group.mediaTrackGroup, firstSub.trackIndex)
                                            )
                                            .build()
                                    }
                                },
                                modifier = Modifier.bounceClick(targetScale = 0.92f)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = if (captionsActive) {
                                            Icons.Rounded.ClosedCaption
                                        } else {
                                            Icons.Rounded.ClosedCaptionOff
                                        },
                                        contentDescription = "Captions",
                                        tint = YouTubeTextPrimary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    if (captionsActive) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Box(
                                            modifier = Modifier
                                                .width(18.dp)
                                                .height(2.dp)
                                                .background(YouTubeRed, RoundedCornerShape(1.dp))
                                        )
                                    }
                                }
                            }

                            // Settings Gear Button (rotates subtly on tap)
                            IconButton(
                                onClick = {
                                    gearSpinCount++
                                    settingsPage = YtSettingsPage.MAIN
                                    settingsOpen = true
                                },
                                modifier = Modifier.bounceClick(targetScale = 0.92f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Player settings",
                                    tint = YouTubeTextPrimary,
                                    modifier = Modifier
                                        .size(23.dp)
                                        .graphicsLayer { rotationZ = gearRotation }
                                )
                            }
                        }
                    }

                    // Center Transport Cluster (44.dp - 64.dp - 44.dp with 40.dp spacing)
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(40.dp)
                    ) {
                        Surface(
                            onClick = {
                                if (onPreviousEpisode != null && exoPlayer.currentPosition < 5_000L) {
                                    onPreviousEpisode()
                                } else {
                                    exoPlayer.seekTo(0L)
                                }
                            },
                            shape = CircleShape,
                            color = YouTubeCircleBg,
                            modifier = Modifier
                                .size(44.dp)
                                .bounceClick(targetScale = 0.92f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipPrevious,
                                    contentDescription = "Previous",
                                    tint = YouTubeTextPrimary,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            },
                            shape = CircleShape,
                            color = YouTubeCircleBg,
                            modifier = Modifier
                                .size(64.dp)
                                .bounceClick(targetScale = 0.92f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isBuffering) {
                                    CircularProgressIndicator(
                                        color = YouTubeTextPrimary,
                                        strokeWidth = 3.dp,
                                        modifier = Modifier.size(32.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isPlaying) {
                                            Icons.Rounded.Pause
                                        } else {
                                            Icons.Rounded.PlayArrow
                                        },
                                        contentDescription = if (isPlaying) "Pause" else "Play",
                                        tint = YouTubeTextPrimary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                            }
                        }

                        Surface(
                            onClick = {
                                if (onNextEpisode != null) {
                                    onNextEpisode()
                                } else {
                                    val maxDur = durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                                    exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur))
                                }
                            },
                            shape = CircleShape,
                            color = YouTubeCircleBg,
                            modifier = Modifier
                                .size(44.dp)
                                .bounceClick(targetScale = 0.92f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipNext,
                                    contentDescription = "Next",
                                    tint = YouTubeTextPrimary,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    }

                    // Bottom Progress & Fullscreen Row
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val displayPosMs = if (isScrubbing && durationMs > 0L) {
                                (scrubFraction * durationMs).toLong()
                            } else {
                                currentPositionMs
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = formatDurationMs(displayPosMs),
                                    style = NyxTextStyles.TabularMono.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = YouTubeTextPrimary
                                    )
                                )
                                Text(
                                    text = " / ${formatDurationMs(durationMs)}",
                                    style = NyxTextStyles.TabularMono.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = YouTubeTextMuted
                                    )
                                )
                            }

                            Surface(
                                onClick = toggleFullscreen,
                                shape = CircleShape,
                                color = YouTubeCircleBg,
                                modifier = Modifier
                                    .size(36.dp)
                                    .bounceClick(targetScale = 0.92f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isLandscape) {
                                            Icons.Rounded.FullscreenExit
                                        } else {
                                            Icons.Rounded.Fullscreen
                                        },
                                        contentDescription = if (isLandscape) "Exit Fullscreen" else "Fullscreen",
                                        tint = YouTubeTextPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        YouTubeRedSeekBar(
                            playFraction = playFraction,
                            bufferFraction = combinedBufferFraction,
                            durationMs = durationMs,
                            isScrubbing = isScrubbing,
                            scrubFraction = scrubFraction,
                            onScrubStart = { f ->
                                isScrubbing = true
                                scrubFraction = f
                            },
                            onScrubChange = { f -> scrubFraction = f },
                            onScrubEnd = { f ->
                                isScrubbing = false
                                if (durationMs > 0L) {
                                    exoPlayer.seekTo((f * durationMs).toLong())
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // YouTube-Style Bottom Settings Sheet (#181818, 16.dp top corners)
    if (settingsOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { settingsOpen = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
            containerColor = YouTubeSheetBg,
            contentColor = YouTubeTextPrimary,
            dragHandle = null
        ) {
            when (settingsPage) {
                YtSettingsPage.MAIN -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp)
                    ) {
                        YtMenuRow(
                            icon = Icons.Rounded.Speed,
                            title = "Playback speed",
                            value = if (playbackSpeed == 1.0f) "Normal" else "${playbackSpeed}x",
                            onClick = { settingsPage = YtSettingsPage.SPEED }
                        )
                        YtMenuRow(
                            icon = Icons.Rounded.GraphicEq,
                            title = "Audio track",
                            value = activeAudioChoice?.shortLabel ?: "Default",
                            onClick = { settingsPage = YtSettingsPage.AUDIO }
                        )
                        YtMenuRow(
                            icon = Icons.Rounded.ClosedCaption,
                            title = "Captions",
                            value = activeSubtitleChoice?.shortLabel ?: "Off",
                            onClick = { settingsPage = YtSettingsPage.SUBTITLES }
                        )
                        YtMenuRow(
                            icon = Icons.Rounded.Lock,
                            title = "Lock screen",
                            value = "",
                            onClick = {
                                settingsOpen = false
                                isLocked = true
                                isControlsVisible = true
                            }
                        )
                        HorizontalDivider(color = YouTubeSheetDivider, modifier = Modifier.padding(vertical = 4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    aspectMode = if (aspectMode == AspectMode.FIT) AspectMode.ZOOM else AspectMode.FIT
                                }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AspectRatio,
                                    contentDescription = null,
                                    tint = YouTubeTextPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = "Zoom to fill screen",
                                    fontSize = 15.sp,
                                    color = YouTubeTextPrimary
                                )
                            }
                            Switch(
                                checked = aspectMode == AspectMode.ZOOM,
                                onCheckedChange = { checked ->
                                    aspectMode = if (checked) AspectMode.ZOOM else AspectMode.FIT
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = YouTubeTextPrimary,
                                    checkedTrackColor = YouTubeRed
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }

                YtSettingsPage.SPEED -> {
                    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp)
                    ) {
                        Text(
                            text = "Playback speed",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = YouTubeTextPrimary,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                        )
                        speeds.forEach { sp ->
                            val selected = playbackSpeed == sp
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        playbackSpeed = sp
                                        settingsOpen = false
                                    }
                                    .padding(horizontal = 20.dp, vertical = 13.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (sp == 1.0f) "Normal (1.0x)" else "${sp}x",
                                    fontSize = 15.sp,
                                    color = if (selected) YouTubeTextPrimary else YouTubeTextMuted,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                                if (selected) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = YouTubeTextPrimary)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }

                YtSettingsPage.AUDIO -> {
                    TrackSelectionSheetContent(
                        title = "Audio track",
                        tracks = audioChoices,
                        includeDisableOption = false,
                        onSelectTrack = { choice ->
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setOverrideForType(
                                    TrackSelectionOverride(choice.group.mediaTrackGroup, choice.trackIndex)
                                )
                                .build()
                            settingsOpen = false
                        },
                        onDisableTrackType = { settingsOpen = false }
                    )
                }

                YtSettingsPage.SUBTITLES -> {
                    TrackSelectionSheetContent(
                        title = "Captions",
                        tracks = subtitleChoices,
                        includeDisableOption = true,
                        onSelectTrack = { choice ->
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(
                                    TrackSelectionOverride(choice.group.mediaTrackGroup, choice.trackIndex)
                                )
                                .build()
                            settingsOpen = false
                        },
                        onDisableTrackType = {
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                            settingsOpen = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun YtMenuRow(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = YouTubeTextPrimary,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = title,
                fontSize = 15.sp,
                color = YouTubeTextPrimary
            )
        }
        if (value.isNotBlank()) {
            Text(
                text = value,
                fontSize = 14.sp,
                color = YouTubeTextMuted
            )
        }
    }
}

@Composable
private fun YouTubeRedSeekBar(
    playFraction: Float,
    bufferFraction: Float,
    durationMs: Long,
    isScrubbing: Boolean,
    scrubFraction: Float,
    onScrubStart: (Float) -> Unit,
    onScrubChange: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit
) {
    val thumbDiameter by animateDpAsState(
        targetValue = if (isScrubbing) 18.dp else 12.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "ytThumbSize"
    )
    val trackHeightDp = if (isScrubbing) 5.dp else 3.dp
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val barWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val activeFraction = (if (isScrubbing) scrubFraction else playFraction).coerceIn(0f, 1f)

        // Floating time preview pill above the thumb while dragging
        if (isScrubbing && durationMs > 0L) {
            val previewMs = (scrubFraction * durationMs).toLong()
            val xPx = (activeFraction * barWidthPx).roundToInt()
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color.Black.copy(alpha = 0.85f),
                modifier = Modifier
                    .offset {
                        val clampedX = (xPx - 42).coerceIn(0, (barWidthPx - 84).toInt().coerceAtLeast(0))
                        IntOffset(x = clampedX, y = -72)
                    }
            ) {
                Text(
                    text = formatDurationMs(previewMs),
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = YouTubeTextPrimary
                    ),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(barWidthPx) {
                    detectTapGestures { offset ->
                        val f = (offset.x / barWidthPx).coerceIn(0f, 1f)
                        onScrubStart(f)
                        onScrubEnd(f)
                    }
                }
                .pointerInput(barWidthPx) {
                    var dragFraction = playFraction
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            dragFraction = (startOffset.x / barWidthPx).coerceIn(0f, 1f)
                            onScrubStart(dragFraction)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragFraction = (change.position.x / barWidthPx).coerceIn(0f, 1f)
                            onScrubChange(dragFraction)
                        },
                        onDragEnd = { onScrubEnd(dragFraction) },
                        onDragCancel = { onScrubEnd(dragFraction) }
                    )
                }
        ) {
            val trackHeight = trackHeightDp.toPx()
            val centerY = size.height / 2f
            val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

            // Base track
            drawRoundRect(
                color = Color.White.copy(alpha = 0.25f),
                topLeft = Offset(0f, centerY - trackHeight / 2f),
                size = Size(size.width, trackHeight),
                cornerRadius = corner
            )

            // Buffered progress
            val bufW = size.width * bufferFraction.coerceIn(0f, 1f)
            if (bufW > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.50f),
                    topLeft = Offset(0f, centerY - trackHeight / 2f),
                    size = Size(bufW, trackHeight),
                    cornerRadius = corner
                )
            }

            // Played YouTube Red progress
            val playW = size.width * activeFraction
            if (playW > 0f) {
                drawRoundRect(
                    color = YouTubeRed,
                    topLeft = Offset(0f, centerY - trackHeight / 2f),
                    size = Size(playW, trackHeight),
                    cornerRadius = corner
                )
            }

            // YouTube Red circular thumb
            drawCircle(
                color = YouTubeRed,
                radius = (thumbDiameter / 2f).toPx(),
                center = Offset(playW, centerY)
            )
        }
    }
}

@Composable
private fun TrackSelectionSheetContent(
    title: String,
    tracks: List<TrackChoice>,
    includeDisableOption: Boolean,
    onSelectTrack: (TrackChoice) -> Unit,
    onDisableTrackType: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = YouTubeTextPrimary
        )
        if (includeDisableOption) {
            val noneSelected = tracks.none { it.isSelected }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onDisableTrackType)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Off", color = if (noneSelected) YouTubeTextPrimary else YouTubeTextMuted)
                if (noneSelected) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = YouTubeTextPrimary)
                }
            }
        }
        if (tracks.isEmpty()) {
            Text(
                text = "No tracks detected yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = YouTubeTextMuted,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        } else {
            tracks.forEach { choice ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectTrack(choice) }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = choice.label,
                        color = if (choice.isSelected) YouTubeTextPrimary else YouTubeTextMuted,
                        fontWeight = if (choice.isSelected) FontWeight.SemiBold else FontWeight.Normal
                    )
                    if (choice.isSelected) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = YouTubeTextPrimary)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

private fun enterPipMode(activity: Activity?) {
    if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .build()
        activity.enterPictureInPictureMode(params)
    }
}

private val ISO_LANG_NAMES = mapOf(
    "eng" to "English", "en" to "English",
    "hin" to "Hindi", "hi" to "Hindi",
    "jpn" to "Japanese", "ja" to "Japanese",
    "kor" to "Korean", "ko" to "Korean",
    "spa" to "Spanish", "es" to "Spanish",
    "fre" to "French", "fra" to "French", "fr" to "French",
    "ger" to "German", "deu" to "German", "de" to "German",
    "ita" to "Italian", "it" to "Italian",
    "por" to "Portuguese", "pt" to "Portuguese",
    "rus" to "Russian", "ru" to "Russian",
    "ara" to "Arabic", "ar" to "Arabic",
    "tam" to "Tamil", "ta" to "Tamil",
    "tel" to "Telugu", "te" to "Telugu",
    "mal" to "Malayalam", "ml" to "Malayalam"
)

private fun resolveLanguageName(code: String?): String? {
    val clean = code?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() && it != "und" }
        ?: return null
    return ISO_LANG_NAMES[clean] ?: Locale.forLanguageTag(clean).displayLanguage
        .takeIf { it.isNotBlank() && !it.equals(clean, ignoreCase = true) }
        ?: clean.uppercase(Locale.US)
}

private fun formatAudioCodec(mime: String?): String? {
    return when (mime?.lowercase(Locale.US)) {
        "audio/eac3", "audio/eac3-joc" -> "EAC3"
        "audio/ac3" -> "AC3"
        "audio/mp4a-latm" -> "AAC"
        "audio/vnd.dts", "audio/vnd.dts.hd" -> "DTS"
        "audio/opus" -> "Opus"
        "audio/flac" -> "FLAC"
        else -> null
    }
}

private fun formatSubtitleCodec(mime: String?): String? {
    return when (mime?.lowercase(Locale.US)) {
        "application/x-subrip" -> "SRT"
        "text/x-ssa", "text/x-ass" -> "ASS"
        "text/vtt" -> "VTT"
        "application/pgs" -> "PGS"
        "application/dvbsubs" -> "DVB"
        else -> null
    }
}

private fun buildTrackLabels(format: Format, trackType: Int, index: Int): Pair<String, String> {
    val langName = resolveLanguageName(format.language)
    val rawLabel = format.label?.trim()?.takeIf { it.isNotBlank() }

    val baseTitle = when {
        langName != null && rawLabel != null && !rawLabel.equals(langName, ignoreCase = true) ->
            "$langName ($rawLabel)"
        langName != null -> langName
        rawLabel != null -> rawLabel
        else -> if (trackType == C.TRACK_TYPE_AUDIO) "Audio $index" else "Subtitle $index"
    }

    return if (trackType == C.TRACK_TYPE_AUDIO) {
        val ch = when (format.channelCount) {
            1 -> "Mono"
            2 -> "Stereo"
            6 -> "5.1"
            8 -> "7.1"
            else -> null
        }
        val codec = formatAudioCodec(format.sampleMimeType)
        val extra = listOfNotNull(ch, codec).joinToString(" ")
        val full = if (extra.isNotBlank()) "$baseTitle • $extra" else baseTitle
        val short = listOfNotNull(langName ?: baseTitle, ch).joinToString(" ")
        full to short
    } else {
        val subFmt = formatSubtitleCodec(format.sampleMimeType)
        val full = if (subFmt != null) "$baseTitle • $subFmt" else baseTitle
        val short = listOfNotNull(langName ?: baseTitle, subFmt).joinToString(" ")
        full to short
    }
}

private fun extractTrackChoices(tracks: Tracks, trackType: Int): List<TrackChoice> {
    val result = mutableListOf<TrackChoice>()
    var counter = 1
    for (group in tracks.groups) {
        if (group.type != trackType) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            val (fullLabel, shortLabel) = buildTrackLabels(format, trackType, counter)
            result.add(
                TrackChoice(
                    group = group,
                    trackIndex = i,
                    label = fullLabel,
                    shortLabel = shortLabel,
                    isSelected = group.isTrackSelected(i)
                )
            )
            counter++
        }
    }
    return result
}

private fun findCompletedMediaUri(context: Context, fileName: String): Uri? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val projection = arrayOf(MediaStore.Downloads._ID)
        val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ?"
        val args = arrayOf(fileName)
        context.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            args,
            "${MediaStore.Downloads.DATE_ADDED} DESC"
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getLong(0)
                return ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
            }
        }
        return null
    } else {
        @Suppress("DEPRECATION")
        val file = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "NyxPlayer/$fileName"
        )
        return if (file.exists()) Uri.fromFile(file) else null
    }
}

internal fun formatDurationMs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
