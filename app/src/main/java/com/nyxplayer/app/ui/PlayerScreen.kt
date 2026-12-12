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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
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
import com.nyxplayer.app.download.DownloadStatus
import com.nyxplayer.app.download.DownloadTaskState
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.ParsedMediaKind
import com.nyxplayer.app.player.TdlibStreamingDataSource
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.tdlib.TdlibManager
import com.nyxplayer.app.ui.theme.AppleTvColors
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private val AppleGlassPillBg = Color(0xFF1C1C1E).copy(alpha = 0.72f)
private val AppleGlassPillBorder = Color.White.copy(alpha = 0.14f)

private enum class AspectMode(val shortLabel: String, val toastLabel: String, val resizeMode: Int) {
    FIT("Fit", "Original Aspect", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL("Fill", "Zoomed to Fill", AspectRatioFrameLayout.RESIZE_MODE_ZOOM)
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
    val haptics = LocalHapticFeedback.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    val parsedTitleInfo = remember(item.fileName) {
        when (val parsed = MediaGroupingEngine.parseFilename(item.fileName)) {
            is ParsedMediaKind.SeriesEpisode -> {
                val epLabel = if (!parsed.episodeTitle.isNullOrBlank()) {
                    "S${parsed.seasonNumber} E${parsed.episodeNumber} • ${parsed.episodeTitle}"
                } else {
                    "Season ${parsed.seasonNumber}, Episode ${parsed.episodeNumber}"
                }
                parsed.seriesTitle to epLabel
            }
            is ParsedMediaKind.Movie -> null to parsed.cleanTitle
        }
    }

    var isControlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var aspectMode by remember { mutableStateOf(AspectMode.FIT) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var showTracksSheet by remember { mutableStateOf(false) }

    var doubleTapSide by remember { mutableStateOf<Int?>(null) } // -1 left, +1 right
    var doubleTapSeconds by remember { mutableIntStateOf(0) }
    var doubleTapTick by remember { mutableIntStateOf(0) }
    var aspectToastText by remember { mutableStateOf<String?>(null) }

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

    LaunchedEffect(playbackSpeed) {
        exoPlayer.setPlaybackSpeed(playbackSpeed)
    }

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
    LaunchedEffect(isControlsVisible, isPlaying, isLocked, showTracksSheet, isScrubbing) {
        if (isControlsVisible && isPlaying && !isLocked && !showTracksSheet && !isScrubbing) {
            delay(3_500L)
            isControlsVisible = false
        }
    }

    // Auto-clear double-tap seek indicator
    LaunchedEffect(doubleTapTick) {
        if (doubleTapTick > 0) {
            delay(850L)
            doubleTapSide = null
            doubleTapSeconds = 0
        }
    }

    // Auto-clear aspect toast pill
    LaunchedEffect(aspectToastText) {
        if (aspectToastText != null) {
            delay(1_200L)
            aspectToastText = null
        }
    }

    val audioChoices = remember(currentTracks) {
        extractTrackChoices(currentTracks, C.TRACK_TYPE_AUDIO)
    }
    val subtitleChoices = remember(currentTracks) {
        extractTrackChoices(currentTracks, C.TRACK_TYPE_TEXT)
    }

    val showNextEpisodePill = onNextEpisode != null &&
        durationMs > 0L &&
        (durationMs - currentPositionMs) <= 25_000L

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AppleTvColors.Background)
            .onSizeChanged { videoStageWidthPx = it.width.coerceAtLeast(1) }
            // Two-finger pinch-to-zoom Fit <-> Fill
            .pointerInput(isLocked) {
                if (isLocked) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var zoomDelta = 1f
                    var switched = false
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } >= 2) {
                            zoomDelta *= event.calculateZoom()
                            if (!switched && zoomDelta > 1.15f && aspectMode != AspectMode.FILL) {
                                aspectMode = AspectMode.FILL
                                aspectToastText = AspectMode.FILL.toastLabel
                                switched = true
                                event.changes.forEach { it.consume() }
                            } else if (!switched && zoomDelta < 0.87f && aspectMode != AspectMode.FIT) {
                                aspectMode = AspectMode.FIT
                                aspectToastText = AspectMode.FIT.toastLabel
                                switched = true
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            // Single tap toggle controls + Double-tap +/-10s seek
            .pointerInput(isLocked, exoPlayer, durationMs) {
                detectTapGestures(
                    onTap = {
                        isControlsVisible = !isControlsVisible
                    },
                    onDoubleTap = { offset ->
                        if (isLocked) return@detectTapGestures
                        val isLeft = offset.x < videoStageWidthPx / 2f
                        val deltaMs = if (isLeft) -10_000L else 10_000L
                        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(
                            0L,
                            if (durationMs > 0L) durationMs else Long.MAX_VALUE
                        )
                        exoPlayer.seekTo(target)
                        currentPositionMs = target
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val side = if (isLeft) -1 else 1
                        doubleTapSeconds = if (doubleTapSide == side) doubleTapSeconds + 10 else 10
                        doubleTapSide = side
                        doubleTapTick++
                    }
                )
            }
    ) {
        // Video Surface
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
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
                if (view.resizeMode != aspectMode.resizeMode) {
                    view.resizeMode = aspectMode.resizeMode
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Subtle Apple TV Top & Bottom Scrim Gradients
        AnimatedVisibility(
            visible = isControlsVisible && !isLocked,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(220))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                            )
                        )
                )
            }
        }

        // Double-tap seek indicator
        AnimatedVisibility(
            visible = doubleTapSide != null && doubleTapSeconds > 0,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(if (doubleTapSide == -1) Alignment.CenterStart else Alignment.CenterEnd)
                .padding(horizontal = 44.dp)
        ) {
            Surface(
                color = AppleGlassPillBg,
                shape = CircleShape,
                border = BorderStroke(0.5.dp, AppleGlassPillBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (doubleTapSide == -1) Icons.Rounded.Replay10 else Icons.Rounded.Forward10,
                        contentDescription = null,
                        tint = AppleTvColors.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "${doubleTapSeconds}s",
                        color = AppleTvColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Aspect mode toast pill
        AnimatedVisibility(
            visible = aspectToastText != null,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(top = 56.dp)
        ) {
            Surface(
                color = AppleGlassPillBg,
                shape = CircleShape,
                border = BorderStroke(0.5.dp, AppleGlassPillBorder)
            ) {
                Text(
                    text = aspectToastText.orEmpty(),
                    color = AppleTvColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }

        // Locked Screen Unlock Pill
        AnimatedVisibility(
            visible = isLocked && isControlsVisible,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .safeDrawingPadding()
                .padding(16.dp)
        ) {
            Surface(
                onClick = { isLocked = false },
                color = AppleGlassPillBg,
                shape = CircleShape,
                border = BorderStroke(0.5.dp, AppleGlassPillBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Unlock",
                        tint = AppleTvColors.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Unlock",
                        color = AppleTvColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Main Apple TV Player Controls Overlay
        AnimatedVisibility(
            visible = isControlsVisible && !isLocked,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(220))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                // TOP BAR: Left Glass Pills + Right Glass Pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Top-Left: Circular Close (X) + Audio/Subtitles & Zoom/Aspect Pill
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = onBack,
                            color = AppleGlassPillBg,
                            shape = CircleShape,
                            border = BorderStroke(0.5.dp, AppleGlassPillBorder),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close Player",
                                    tint = AppleTvColors.TextPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        Surface(
                            color = AppleGlassPillBg,
                            shape = CircleShape,
                            border = BorderStroke(0.5.dp, AppleGlassPillBorder),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            ) {
                                IconButton(
                                    onClick = { showTracksSheet = true },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Subtitles,
                                        contentDescription = "Audio and Subtitles",
                                        tint = AppleTvColors.TextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .width(0.5.dp)
                                        .height(16.dp)
                                        .background(AppleGlassPillBorder)
                                )
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            aspectMode = if (aspectMode == AspectMode.FIT) {
                                                AspectMode.FILL
                                            } else {
                                                AspectMode.FIT
                                            }
                                            aspectToastText = aspectMode.toastLabel
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AspectRatio,
                                        contentDescription = "Video Zoom",
                                        tint = AppleTvColors.TextPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = aspectMode.shortLabel,
                                        color = AppleTvColors.TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    // Top-Right: Speed Pill + Screen Lock + Fullscreen Toggle
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val speeds = listOf(1.0f, 1.25f, 1.5f, 2.0f)
                        Surface(
                            onClick = {
                                val nextIndex = (speeds.indexOf(playbackSpeed) + 1) % speeds.size
                                playbackSpeed = speeds[nextIndex]
                            },
                            color = AppleGlassPillBg,
                            shape = CircleShape,
                            border = BorderStroke(0.5.dp, AppleGlassPillBorder),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                val label = if (playbackSpeed == 1.0f) "1x" else "${playbackSpeed}x".removeSuffix(".0x") + if (playbackSpeed == 2.0f) "x" else ""
                                Text(
                                    text = when (playbackSpeed) {
                                        1.0f -> "1x"
                                        1.25f -> "1.25x"
                                        1.5f -> "1.5x"
                                        2.0f -> "2x"
                                        else -> "${playbackSpeed}x"
                                    },
                                    color = AppleTvColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Surface(
                            onClick = { isLocked = true },
                            color = AppleGlassPillBg,
                            shape = CircleShape,
                            border = BorderStroke(0.5.dp, AppleGlassPillBorder),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.LockOpen,
                                    contentDescription = "Lock Controls",
                                    tint = AppleTvColors.TextPrimary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                activity?.requestedOrientation = if (isLandscape) {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                                } else {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                }
                            },
                            color = AppleGlassPillBg,
                            shape = CircleShape,
                            border = BorderStroke(0.5.dp, AppleGlassPillBorder),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isLandscape) {
                                        Icons.Rounded.FullscreenExit
                                    } else {
                                        Icons.Rounded.Fullscreen
                                    },
                                    contentDescription = "Toggle Orientation",
                                    tint = AppleTvColors.TextPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }

                // CENTER TRANSPORT CONTROLS: Crisp white Skip -10s, Play/Pause, Skip +10s
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                            exoPlayer.seekTo(target)
                            currentPositionMs = target
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Replay10,
                            contentDescription = "Skip Back 10 Seconds",
                            tint = AppleTvColors.TextPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                } else {
                                    exoPlayer.play()
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isBuffering) {
                            CircularProgressIndicator(
                                color = AppleTvColors.TextPrimary,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(38.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = AppleTvColors.TextPrimary,
                                modifier = Modifier.size(48.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(
                                if (durationMs > 0L) durationMs else Long.MAX_VALUE
                            )
                            exoPlayer.seekTo(target)
                            currentPositionMs = target
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Forward10,
                            contentDescription = "Skip Forward 10 Seconds",
                            tint = AppleTvColors.TextPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                // BOTTOM TITLE, NEXT EPISODE PILL & WHITE PILL SCRUBBER
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        ) {
                            if (parsedTitleInfo.first != null) {
                                Text(
                                    text = parsedTitleInfo.first.orEmpty(),
                                    color = AppleTvColors.TextSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = parsedTitleInfo.second,
                                color = AppleTvColors.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    shadow = Shadow(
                                        color = Color.Black.copy(alpha = 0.6f),
                                        blurRadius = 6f
                                    )
                                )
                            )
                        }

                        if (showNextEpisodePill) {
                            Surface(
                                onClick = { onNextEpisode?.invoke() },
                                color = AppleGlassPillBg,
                                shape = CircleShape,
                                border = BorderStroke(0.5.dp, AppleGlassPillBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Next Episode",
                                        color = AppleTvColors.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.SkipNext,
                                        contentDescription = null,
                                        tint = AppleTvColors.TextPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    val displayFraction = if (isScrubbing) {
                        scrubFraction
                    } else if (durationMs > 0L) {
                        (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val tdlibFraction = if (item.fileSize > 0L) {
                        (tdlibBufferedBytes.toFloat() / item.fileSize.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val effectiveBufferedFraction = maxOf(playerBufferedFraction, tdlibFraction)

                    AppleTvPillScrubber(
                        playedFraction = displayFraction,
                        bufferedFraction = effectiveBufferedFraction,
                        durationMs = durationMs,
                        isScrubbing = isScrubbing,
                        onScrubStart = { fraction ->
                            isScrubbing = true
                            scrubFraction = fraction
                        },
                        onScrubMove = { fraction ->
                            scrubFraction = fraction
                        },
                        onScrubEnd = { fraction ->
                            if (durationMs > 0L) {
                                val target = (fraction * durationMs).toLong().coerceIn(0L, durationMs)
                                exoPlayer.seekTo(target)
                                currentPositionMs = target
                            }
                            isScrubbing = false
                        }
                    )

                    Spacer(Modifier.height(6.dp))

                    val displayPosMs = if (isScrubbing && durationMs > 0L) {
                        (scrubFraction * durationMs).toLong()
                    } else {
                        currentPositionMs
                    }
                    val remainingMs = (durationMs - displayPosMs).coerceAtLeast(0L)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDurationMs(displayPosMs),
                            color = AppleTvColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = if (durationMs > 0L) "-${formatDurationMs(remainingMs)}" else "00:00",
                            color = AppleTvColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
        }

        // Apple TV #1C1C1E Audio & Subtitles Popover Sheet
        if (showTracksSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showTracksSheet = false },
                sheetState = sheetState,
                containerColor = AppleTvColors.CardSurface,
                contentColor = AppleTvColors.TextPrimary,
                dragHandle = null
            ) {
                AppleTvTracksSheetContent(
                    audioChoices = audioChoices,
                    subtitleChoices = subtitleChoices,
                    onSelectAudio = { choice ->
                        val params = exoPlayer.trackSelectionParameters.buildUpon()
                            .setOverrideForType(
                                TrackSelectionOverride(choice.group.mediaTrackGroup, choice.trackIndex)
                            )
                            .build()
                        exoPlayer.trackSelectionParameters = params
                        showTracksSheet = false
                    },
                    onSelectSubtitle = { choice ->
                        val builder = exoPlayer.trackSelectionParameters.buildUpon()
                        if (choice == null) {
                            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        } else {
                            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(
                                    TrackSelectionOverride(choice.group.mediaTrackGroup, choice.trackIndex)
                                )
                        }
                        exoPlayer.trackSelectionParameters = builder.build()
                        showTracksSheet = false
                    }
                )
            }
        }
    }
}

@Composable
private fun AppleTvPillScrubber(
    playedFraction: Float,
    bufferedFraction: Float,
    durationMs: Long,
    isScrubbing: Boolean,
    onScrubStart: (Float) -> Unit,
    onScrubMove: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit
) {
    val density = LocalDensity.current
    val trackHeight by animateDpAsState(
        targetValue = if (isScrubbing) 10.dp else 6.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "appleScrubberHeight"
    )
    var barWidthPx by remember { mutableIntStateOf(1) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    val frac = (offset.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                    onScrubStart(frac)
                    onScrubEnd(frac)
                }
            }
            .pointerInput(durationMs) {
                var currentFrac = playedFraction
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        currentFrac = (offset.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                        onScrubStart(currentFrac)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        currentFrac = (change.position.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                        onScrubMove(currentFrac)
                    },
                    onDragEnd = { onScrubEnd(currentFrac) },
                    onDragCancel = { onScrubEnd(currentFrac) }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        if (isScrubbing && durationMs > 0L) {
            val previewMs = (playedFraction * durationMs).toLong()
            val xPx = (playedFraction * barWidthPx).roundToInt()
            val halfBubblePx = with(density) { 28.dp.roundToPx() }
            Surface(
                color = AppleGlassPillBg,
                shape = CircleShape,
                border = BorderStroke(0.5.dp, AppleGlassPillBorder),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        IntOffset(
                            x = (xPx - halfBubblePx).coerceIn(0, (barWidthPx - halfBubblePx * 2).coerceAtLeast(0)),
                            y = -with(density) { 30.dp.roundToPx() }
                        )
                    }
            ) {
                Text(
                    text = formatDurationMs(previewMs),
                    color = AppleTvColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
        ) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            // Base translucent track
            drawRoundRect(
                color = Color.White.copy(alpha = 0.28f),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = radius
            )
            // Buffered progress
            val bufW = (size.width * bufferedFraction.coerceIn(0f, 1f))
            if (bufW > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.44f),
                    topLeft = Offset.Zero,
                    size = Size(bufW, size.height),
                    cornerRadius = radius
                )
            }
            // Crisp white played fill
            val playW = (size.width * playedFraction.coerceIn(0f, 1f))
            if (playW > 0f) {
                drawRoundRect(
                    color = AppleTvColors.TextPrimary,
                    topLeft = Offset.Zero,
                    size = Size(playW, size.height),
                    cornerRadius = radius
                )
            }
        }
    }
}

@Composable
private fun AppleTvTracksSheetContent(
    audioChoices: List<TrackChoice>,
    subtitleChoices: List<TrackChoice>,
    onSelectAudio: (TrackChoice) -> Unit,
    onSelectSubtitle: (TrackChoice?) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Text(
            text = "Audio & Subtitles",
            style = MaterialTheme.typography.titleLarge,
            color = AppleTvColors.TextPrimary,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(16.dp))

        Text(
            text = "AUDIO",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppleTvColors.TextSecondary,
            letterSpacing = 0.6.sp
        )
        Spacer(Modifier.height(8.dp))
        Surface(
            color = AppleTvColors.SecondarySurface,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                if (audioChoices.isEmpty()) {
                    Text(
                        text = "Default Audio",
                        color = AppleTvColors.TextSecondary,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                } else {
                    audioChoices.forEachIndexed { idx, choice ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectAudio(choice) }
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = choice.label,
                                color = AppleTvColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = if (choice.isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            if (choice.isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = AppleTvColors.TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (idx < audioChoices.lastIndex) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        Text(
            text = "SUBTITLES",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppleTvColors.TextSecondary,
            letterSpacing = 0.6.sp
        )
        Spacer(Modifier.height(8.dp))
        Surface(
            color = AppleTvColors.SecondarySurface,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                val noneSelected = subtitleChoices.none { it.isSelected }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectSubtitle(null) }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Off",
                        color = AppleTvColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = if (noneSelected) FontWeight.SemiBold else FontWeight.Normal
                    )
                    if (noneSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = AppleTvColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                subtitleChoices.forEach { choice ->
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectSubtitle(choice) }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = choice.label,
                            color = AppleTvColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = if (choice.isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f)
                        )
                        if (choice.isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = AppleTvColors.TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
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
