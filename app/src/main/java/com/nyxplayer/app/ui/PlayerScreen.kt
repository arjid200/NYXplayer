package com.nyxplayer.app.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ContentUris
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Rational
import android.view.ViewGroup
import androidx.annotation.OptIn as AndroidxOptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.nyxplayer.app.download.EtaFormatter
import com.nyxplayer.app.player.TdlibStreamingDataSource
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.tdlib.TdlibManager
import com.nyxplayer.app.ui.theme.NyxTextStyles
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

private val ScrimBlack = Color(0xFF0A0B0F)
private val GlassPillBg = Color(0xFF14161F)
private val GlassBorder = Color(0xFF2A2F42)
private val TrackSlate = Color(0xFF242838)
private val ElectricCyan = Color(0xFF00E5FF)
private val SoftViolet = Color(0xFF7C5CFF)
private val EmeraldHealthy = Color(0xFF10B981)
private val TextWhite = Color(0xFFF5F7FA)
private val TextMuted = Color(0xFFB4BAC8)

private enum class AspectMode(val label: String, val resizeMode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL("Fill", AspectRatioFrameLayout.RESIZE_MODE_FILL),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM)
}

private enum class PlayerSheetType {
    AUDIO, SUBTITLES, SPEED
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val app = context.applicationContext as? NyxApplication
    val lifecycleOwner = LocalLifecycleOwner.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var isFullscreenMode by remember { mutableStateOf(isLandscape) }
    LaunchedEffect(isLandscape) {
        isFullscreenMode = isLandscape
    }

    // Immersive system bars in fullscreen / landscape
    DisposableEffect(activity, isFullscreenMode) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isFullscreenMode) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    var streamSpeedBytesPerSec by remember { mutableLongStateOf(0L) }
    var streamBufferedBytes by remember { mutableLongStateOf(0L) }

    val localCompletedUri = remember(directPlayUri, item.fileName, downloadTaskState?.status) {
        if (directPlayUri != null) {
            directPlayUri
        } else {
            val st = downloadTaskState?.status
            if (st is DownloadStatus.Completed) {
                if (st.savedLocation.startsWith("content://") || st.savedLocation.startsWith("file://")) {
                    Uri.parse(st.savedLocation)
                } else {
                    findCompletedMediaUri(context, item.fileName)
                }
            } else {
                null
            }
        }
    }

    val exoPlayer = remember(item.itemKey, localCompletedUri) {
        val builder = ExoPlayer.Builder(context)
        if (localCompletedUri == null) {
            val dataSourceFactory = TdlibStreamingDataSource.Factory(
                tdlibManager = tdlibManager,
                item = item,
                onSpeedUpdate = { speed -> streamSpeedBytesPerSec = speed },
                onBufferedBytesUpdate = { bytes -> streamBufferedBytes = bytes }
            )
            builder.setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
        }
        builder.build().apply {
            val uri = localCompletedUri
                ?: Uri.parse("tdlib://file/${item.chatId}/${item.messageId}")
            val mediaItem = MediaItem.Builder()
                .setUri(uri)
                .setMimeType(item.mimeType)
                .build()
            setMediaItem(mediaItem)
            prepare()
            playWhenReady = true
        }
    }

    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedPositionMs by remember { mutableLongStateOf(0L) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }

    var hudVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var aspectMode by remember { mutableStateOf(AspectMode.FIT) }
    var activeSheet by remember { mutableStateOf<PlayerSheetType?>(null) }

    var seekFeedbackText by remember { mutableStateOf<String?>(null) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    var brightnessLevel by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness
                ?.takeIf { it in 0f..1f } ?: 0.72f
        )
    }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volumeFraction by remember {
        mutableFloatStateOf(
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume.toFloat()
        )
    }

    val audioChoices = remember(currentTracks) {
        extractTrackChoices(currentTracks, C.TRACK_TYPE_AUDIO)
    }
    val subtitleChoices = remember(currentTracks) {
        extractTrackChoices(currentTracks, C.TRACK_TYPE_TEXT)
    }
    val activeAudioLabel = remember(audioChoices) {
        audioChoices.firstOrNull { it.isSelected }?.shortLabel ?: "Audio"
    }
    val activeSubtitleLabel = remember(subtitleChoices) {
        subtitleChoices.firstOrNull { it.isSelected }?.shortLabel ?: "Sub: Off"
    }

    DisposableEffect(exoPlayer) {
        app?.registerActivePlayer(exoPlayer)
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (exoPlayer.duration != C.TIME_UNSET) {
                    durationMs = exoPlayer.duration
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            app?.unregisterActivePlayer(exoPlayer)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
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

    LaunchedEffect(exoPlayer) {
        while (true) {
            if (!isScrubbing) {
                currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            }
            if (exoPlayer.duration != C.TIME_UNSET) {
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
            }
            bufferedPositionMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            delay(250L)
        }
    }

    LaunchedEffect(hudVisible, isPlaying, isLocked, activeSheet, isFullscreenMode) {
        if (isFullscreenMode && hudVisible && isPlaying && activeSheet == null) {
            delay(3_500L)
            hudVisible = false
        }
    }

    LaunchedEffect(seekFeedbackText) {
        if (seekFeedbackText != null) {
            delay(700L)
            seekFeedbackText = null
        }
    }

    val toggleFullscreen = {
        val next = !isFullscreenMode
        isFullscreenMode = next
        activity?.requestedOrientation = if (next) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    val displayedSpeed = if (localCompletedUri != null) {
        0L
    } else {
        maxOf(streamSpeedBytesPerSec, downloadTaskState?.speedBytesPerSec ?: 0L)
    }
    val cachedBytes = if (localCompletedUri != null) {
        item.fileSize
    } else {
        maxOf(streamBufferedBytes, downloadTaskState?.downloadedBytes ?: 0L)
    }
    val bufferedRatioFromTdlib = if (item.fileSize > 0L) {
        (cachedBytes.toFloat() / item.fileSize.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val playFraction = if (isScrubbing) {
        scrubFraction
    } else {
        (currentPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    }
    val playerBufferFraction = (bufferedPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val combinedBufferFraction = maxOf(playerBufferFraction, bufferedRatioFromTdlib)

    val speedMb = displayedSpeed / (1024.0 * 1024.0)
    val bufferedAheadSec = ((bufferedPositionMs - currentPositionMs) / 1000L).coerceAtLeast(0L)
    val bufferedLabel = if (bufferedAheadSec >= 60L) {
        "${bufferedAheadSec / 60L}m buffered"
    } else {
        "${bufferedAheadSec}s buffered"
    }
    val techTags = remember(item.fileName, item.fileSize) {
        (EtaFormatter.extractTechnicalTags(item.fileName) + formatFileSize(item.fileSize))
            .joinToString(" • ")
    }

    var stageWidthPx by remember { mutableIntStateOf(1) }

    val stageModifier = Modifier
        .onSizeChanged { stageWidthPx = it.width.coerceAtLeast(1) }
        .pointerInput(isLocked) {
            detectTapGestures(
                onTap = {
                    hudVisible = !hudVisible
                },
                onDoubleTap = { offset ->
                    if (isLocked) return@detectTapGestures
                    val isLeft = offset.x < stageWidthPx / 2f
                    val deltaMs = if (isLeft) -10_000L else 10_000L
                    val target = (exoPlayer.currentPosition + deltaMs)
                        .coerceIn(0L, durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE)
                    exoPlayer.seekTo(target)
                    seekFeedbackText = if (isLeft) "-10s" else "+10s"
                }
            )
        }
        .pointerInput(isLocked) {
            if (isLocked) return@pointerInput
            var startX = 0f
            detectDragGestures(
                onDragStart = { startOffset -> startX = startOffset.x },
                onDrag = { change, dragAmount ->
                    change.consume()
                    val isLeftEdge = startX < stageWidthPx * 0.45f
                    val isRightEdge = startX > stageWidthPx * 0.55f
                    val delta = -dragAmount.y / 600f
                    if (isLeftEdge) {
                        brightnessLevel = (brightnessLevel + delta).coerceIn(0.05f, 1f)
                        activity?.window?.let { win ->
                            val lp = win.attributes
                            lp.screenBrightness = brightnessLevel
                            win.attributes = lp
                        }
                    } else if (isRightEdge) {
                        volumeFraction = (volumeFraction + delta).coerceIn(0f, 1f)
                        val targetVol = (volumeFraction * maxVolume).toInt().coerceIn(0, maxVolume)
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                    }
                }
            )
        }

    if (isFullscreenMode) {
        // Dedicated Edge-to-Edge Fullscreen Cinema Player
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(ScrimBlack)
                .then(stageModifier)
        ) {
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

            if (isBuffering) {
                CircularProgressIndicator(
                    color = ElectricCyan,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(48.dp)
                )
            }

            seekFeedbackText?.let { feedback ->
                CinemaGlassPill(modifier = Modifier.align(Alignment.Center)) {
                    Text(
                        text = feedback,
                        style = NyxTextStyles.TabularMono.copy(
                            color = ElectricCyan,
                            fontWeight = FontWeight.Bold
                        ),
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = hudVisible && isLocked,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(20.dp)
            ) {
                CinemaGlassPill(modifier = Modifier.clickable { isLocked = false }) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Unlock",
                            tint = ElectricCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Locked • Tap to Unlock",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextWhite
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = hudVisible && !isLocked,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp)
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(ScrimBlack.copy(alpha = 0.8f), Color.Transparent)
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, ScrimBlack.copy(alpha = 0.85f))
                                )
                            )
                    )

                    // Top Floating Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            CinemaGlassCircleButton(onClick = onBack) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = TextWhite
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.fileName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = TextWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = techTags,
                                    style = NyxTextStyles.TabularMono.copy(
                                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                        color = TextMuted
                                    ),
                                    maxLines = 1
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TelemetryPill(
                                isLocal = localCompletedUri != null,
                                speedMb = speedMb,
                                bufferedLabel = bufferedLabel
                            )
                            CinemaGlassCircleButton(onClick = { isLocked = true }) {
                                Icon(
                                    imageVector = Icons.Default.LockOpen,
                                    contentDescription = "Lock screen",
                                    tint = TextWhite,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // Center Gesture & Transport Overlay
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.Center)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        EdgeVerticalSliderPill(
                            isBrightness = true,
                            fraction = brightnessLevel,
                            showPercent = true
                        )

                        TransportCluster(
                            isPlaying = isPlaying,
                            onRewind = {
                                exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                            },
                            onTogglePlay = {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            },
                            onForward = {
                                val maxDur = durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                                exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur))
                            }
                        )

                        EdgeVerticalSliderPill(
                            isBrightness = false,
                            fraction = volumeFraction,
                            showPercent = true
                        )
                    }

                    // Bottom Scrubber & Fixed Action Chips
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ScrubberAndTimestamps(
                            currentPositionMs = currentPositionMs,
                            durationMs = durationMs,
                            playFraction = playFraction,
                            bufferFraction = combinedBufferFraction,
                            isScrubbing = isScrubbing,
                            scrubFraction = scrubFraction,
                            onScrubStart = { f -> isScrubbing = true; scrubFraction = f },
                            onScrubChange = { f -> scrubFraction = f },
                            onScrubEnd = { f ->
                                isScrubbing = false
                                if (durationMs > 0L) exoPlayer.seekTo((f * durationMs).toLong())
                            }
                        )
                        PlayerChipsRow(
                            audioLabel = activeAudioLabel,
                            subtitleLabel = activeSubtitleLabel,
                            playbackSpeed = playbackSpeed,
                            aspectMode = aspectMode,
                            isFullscreen = true,
                            onAudioClick = { activeSheet = PlayerSheetType.AUDIO },
                            onSubtitleClick = { activeSheet = PlayerSheetType.SUBTITLES },
                            onSpeedClick = { activeSheet = PlayerSheetType.SPEED },
                            onAspectClick = {
                                val modes = AspectMode.entries
                                aspectMode = modes[(modes.indexOf(aspectMode) + 1) % modes.size]
                            },
                            onToggleFullscreen = toggleFullscreen,
                            onPipClick = { enterPipMode(activity) }
                        )
                    }
                }
            }
        }
    } else {
        // Portrait Mode with Dedicated Fullscreen Button & Fixed Non-Jumping Layout
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(ScrimBlack)
                .statusBarsPadding()
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Floating Bar + Telemetry Pill
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        CinemaGlassCircleButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = TextWhite
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.fileName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = techTags,
                                style = NyxTextStyles.TabularMono.copy(
                                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                    color = TextMuted
                                ),
                                maxLines = 1
                            )
                        }
                    }

                    CinemaGlassCircleButton(onClick = { isLocked = !isLocked }) {
                        Icon(
                            imageVector = if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = if (isLocked) "Unlock" else "Lock",
                            tint = if (isLocked) ElectricCyan else TextWhite,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TelemetryPill(
                        isLocal = localCompletedUri != null,
                        speedMb = speedMb,
                        bufferedLabel = bufferedLabel
                    )

                    CinemaGlassPill(
                        modifier = Modifier.clickable(onClick = toggleFullscreen)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = "Fullscreen",
                                tint = ElectricCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Fullscreen",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextWhite
                            )
                        }
                    }
                }
            }

            // Center 16:9 Cinema Video Stage + Edge Brightness/Volume & Transport Cluster
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(ScrimBlack)
                    .then(stageModifier)
            ) {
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

                if (isBuffering) {
                    CircularProgressIndicator(
                        color = ElectricCyan,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(44.dp)
                    )
                }

                seekFeedbackText?.let { feedback ->
                    CinemaGlassPill(modifier = Modifier.align(Alignment.Center)) {
                        Text(
                            text = feedback,
                            style = NyxTextStyles.TabularMono.copy(
                                color = ElectricCyan,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }

                if (hudVisible && !isLocked) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        EdgeVerticalSliderPill(
                            isBrightness = true,
                            fraction = brightnessLevel,
                            showPercent = false
                        )

                        TransportCluster(
                            isPlaying = isPlaying,
                            onRewind = {
                                exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                            },
                            onTogglePlay = {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            },
                            onForward = {
                                val maxDur = durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                                exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur))
                            }
                        )

                        EdgeVerticalSliderPill(
                            isBrightness = false,
                            fraction = volumeFraction,
                            showPercent = false
                        )
                    }
                }
            }

            // Bottom Dual-Layer Scrubber, Fixed-Layout Chips & Stream Health Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ScrubberAndTimestamps(
                    currentPositionMs = currentPositionMs,
                    durationMs = durationMs,
                    playFraction = playFraction,
                    bufferFraction = combinedBufferFraction,
                    isScrubbing = isScrubbing,
                    scrubFraction = scrubFraction,
                    onScrubStart = { f -> isScrubbing = true; scrubFraction = f },
                    onScrubChange = { f -> scrubFraction = f },
                    onScrubEnd = { f ->
                        isScrubbing = false
                        if (durationMs > 0L) exoPlayer.seekTo((f * durationMs).toLong())
                    }
                )

                PlayerChipsRow(
                    audioLabel = activeAudioLabel,
                    subtitleLabel = activeSubtitleLabel,
                    playbackSpeed = playbackSpeed,
                    aspectMode = aspectMode,
                    isFullscreen = false,
                    onAudioClick = { activeSheet = PlayerSheetType.AUDIO },
                    onSubtitleClick = { activeSheet = PlayerSheetType.SUBTITLES },
                    onSpeedClick = { activeSheet = PlayerSheetType.SPEED },
                    onAspectClick = {
                        val modes = AspectMode.entries
                        aspectMode = modes[(modes.indexOf(aspectMode) + 1) % modes.size]
                    },
                    onToggleFullscreen = toggleFullscreen,
                    onPipClick = { enterPipMode(activity) }
                )

                // Progressive Buffer & Stream Health Card
                val cachedPct = (bufferedRatioFromTdlib * 100f).toInt().coerceIn(0, 100)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = GlassPillBg.copy(alpha = 0.8f),
                    border = BorderStroke(1.dp, GlassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(SoftViolet)
                                )
                                Text(
                                    text = if (localCompletedUri != null) {
                                        "Local File Playback"
                                    } else {
                                        "TDLib Progressive Stream"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextWhite
                                )
                            }
                            Text(
                                text = "$cachedPct% cached • ${formatFileSize(cachedBytes)} / ${formatFileSize(item.fileSize)}",
                                style = NyxTextStyles.TabularMono.copy(
                                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                    color = TextMuted
                                )
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = EmeraldHealthy.copy(alpha = 0.15f),
                            border = BorderStroke(1.dp, EmeraldHealthy.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = "Healthy",
                                style = NyxTextStyles.TabularMono.copy(
                                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                    color = EmeraldHealthy
                                ),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (activeSheet != null) {
        ModalBottomSheet(
            onDismissRequest = { activeSheet = null },
            containerColor = GlassPillBg,
            contentColor = TextWhite
        ) {
            when (activeSheet) {
                PlayerSheetType.AUDIO -> {
                    TrackSelectionSheetContent(
                        title = "Audio Track",
                        tracks = audioChoices,
                        includeDisableOption = false,
                        onSelectTrack = { choice ->
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setOverrideForType(
                                    TrackSelectionOverride(
                                        choice.group.mediaTrackGroup,
                                        listOf(choice.trackIndex)
                                    )
                                )
                                .build()
                            activeSheet = null
                        },
                        onDisableTrackType = { activeSheet = null }
                    )
                }

                PlayerSheetType.SUBTITLES -> {
                    TrackSelectionSheetContent(
                        title = "Subtitle Track",
                        tracks = subtitleChoices,
                        includeDisableOption = true,
                        onSelectTrack = { choice ->
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(
                                    TrackSelectionOverride(
                                        choice.group.mediaTrackGroup,
                                        listOf(choice.trackIndex)
                                    )
                                )
                                .build()
                            activeSheet = null
                        },
                        onDisableTrackType = {
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                            activeSheet = null
                        }
                    )
                }

                PlayerSheetType.SPEED -> {
                    val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Playback Speed",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        speeds.forEach { speed ->
                            val selected = playbackSpeed == speed
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        playbackSpeed = speed
                                        exoPlayer.setPlaybackSpeed(speed)
                                        activeSheet = null
                                    }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${speed}x",
                                    style = NyxTextStyles.TabularMono.copy(
                                        color = if (selected) ElectricCyan else TextWhite
                                    )
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = ElectricCyan
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }

                null -> Unit
            }
        }
    }
}

@Composable
private fun CinemaGlassPill(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = GlassPillBg.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        content()
    }
}

@Composable
private fun CinemaGlassCircleButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = GlassPillBg.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, GlassBorder),
        modifier = Modifier.size(40.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun TelemetryPill(
    isLocal: Boolean,
    speedMb: Double,
    bufferedLabel: String
) {
    CinemaGlassPill {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (isLocal) EmeraldHealthy else ElectricCyan)
            )
            if (isLocal) {
                Text(
                    text = "LOCAL",
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        color = EmeraldHealthy
                    )
                )
            } else {
                Text(
                    text = String.format(Locale.US, "%.1f MB/s", speedMb),
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        color = ElectricCyan
                    )
                )
                Text(text = "•", color = GlassBorder)
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(EmeraldHealthy)
                )
                Text(
                    text = bufferedLabel,
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        color = EmeraldHealthy
                    )
                )
            }
        }
    }
}

@Composable
private fun EdgeVerticalSliderPill(
    isBrightness: Boolean,
    fraction: Float,
    showPercent: Boolean
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = GlassPillBg.copy(alpha = 0.75f),
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (isBrightness) {
                    Icons.Default.Brightness6
                } else {
                    Icons.AutoMirrored.Filled.VolumeUp
                },
                contentDescription = null,
                tint = if (isBrightness) TextWhite else ElectricCyan,
                modifier = Modifier.size(15.dp)
            )
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(if (showPercent) 96.dp else 64.dp)
                    .clip(RoundedCornerShape(50))
                    .background(TrackSlate),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(fraction.coerceIn(0.05f, 1f))
                        .clip(RoundedCornerShape(50))
                        .background(if (isBrightness) TextWhite else ElectricCyan)
                )
            }
            if (showPercent) {
                Text(
                    text = "${(fraction * 100).toInt()}%",
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        color = TextMuted
                    )
                )
            }
        }
    }
}

@Composable
private fun TransportCluster(
    isPlaying: Boolean,
    onRewind: () -> Unit,
    onTogglePlay: () -> Unit,
    onForward: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Surface(
            onClick = onRewind,
            shape = CircleShape,
            color = GlassPillBg.copy(alpha = 0.75f),
            border = BorderStroke(1.dp, GlassBorder),
            modifier = Modifier
                .size(44.dp)
                .bounceClick(targetScale = 0.92f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Replay10,
                    contentDescription = "Rewind 10s",
                    tint = TextWhite,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Surface(
            onClick = onTogglePlay,
            shape = CircleShape,
            color = GlassPillBg.copy(alpha = 0.85f),
            border = BorderStroke(1.5.dp, ElectricCyan.copy(alpha = 0.65f)),
            modifier = Modifier
                .size(64.dp)
                .bounceClick(targetScale = 0.92f)
                .shadow(20.dp, CircleShape, ambientColor = ElectricCyan)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = ElectricCyan,
                    modifier = Modifier.size(32.dp)
                )
            }
        }

        Surface(
            onClick = onForward,
            shape = CircleShape,
            color = GlassPillBg.copy(alpha = 0.75f),
            border = BorderStroke(1.dp, GlassBorder),
            modifier = Modifier
                .size(44.dp)
                .bounceClick(targetScale = 0.92f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Forward10,
                    contentDescription = "Forward 10s",
                    tint = TextWhite,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun ScrubberAndTimestamps(
    currentPositionMs: Long,
    durationMs: Long,
    playFraction: Float,
    bufferFraction: Float,
    isScrubbing: Boolean,
    scrubFraction: Float,
    onScrubStart: (Float) -> Unit,
    onScrubChange: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val shownPosMs = if (isScrubbing) (scrubFraction * safeDuration).toLong() else currentPositionMs
    val remainingMs = (durationMs - shownPosMs).coerceAtLeast(0L)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Fixed 24.dp slot so the scrub bar never jumps vertically when scrubbing starts/stops
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isScrubbing) {
                CinemaGlassPill {
                    Text(
                        text = formatDurationMs(shownPosMs),
                        style = NyxTextStyles.TabularMono.copy(
                            fontSize = MaterialTheme.typography.labelSmall.fontSize,
                            color = ElectricCyan
                        ),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                    )
                }
            }
        }

        DualLayerScrubBar(
            playFraction = playFraction,
            bufferFraction = bufferFraction,
            onScrubStart = onScrubStart,
            onScrubChange = onScrubChange,
            onScrubEnd = onScrubEnd
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatDurationMs(shownPosMs),
                style = NyxTextStyles.TabularMono.copy(
                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                    fontWeight = FontWeight.SemiBold,
                    color = TextWhite
                )
            )
            Text(
                text = "-${formatDurationMs(remainingMs)} / ${formatDurationMs(durationMs)}",
                style = NyxTextStyles.TabularMono.copy(
                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                    color = TextMuted
                )
            )
        }
    }
}

@Composable
private fun PlayerChipsRow(
    audioLabel: String,
    subtitleLabel: String,
    playbackSpeed: Float,
    aspectMode: AspectMode,
    isFullscreen: Boolean,
    onAudioClick: () -> Unit,
    onSubtitleClick: () -> Unit,
    onSpeedClick: () -> Unit,
    onAspectClick: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onPipClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HudChip(
            icon = Icons.Default.GraphicEq,
            iconTint = ElectricCyan,
            label = audioLabel,
            onClick = onAudioClick
        )
        HudChip(
            icon = Icons.Default.Subtitles,
            iconTint = SoftViolet,
            label = subtitleLabel,
            onClick = onSubtitleClick
        )
        HudChip(
            icon = Icons.Default.Speed,
            iconTint = EmeraldHealthy,
            label = "${playbackSpeed}x",
            onClick = onSpeedClick
        )
        HudChip(
            icon = Icons.Default.AspectRatio,
            iconTint = TextMuted,
            label = aspectMode.label,
            onClick = onAspectClick
        )
        if (isFullscreen) {
            HudChip(
                icon = Icons.Default.FullscreenExit,
                iconTint = ElectricCyan,
                label = "Exit Full",
                onClick = onToggleFullscreen
            )
        }
        CinemaGlassPill(
            modifier = Modifier
                .size(32.dp)
                .clickable(onClick = onPipClick)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.PictureInPictureAlt,
                    contentDescription = "Picture-in-Picture",
                    tint = TextWhite,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun HudChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    label: String,
    onClick: () -> Unit
) {
    CinemaGlassPill(
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 92.dp)
            )
        }
    }
}

@Composable
private fun DualLayerScrubBar(
    playFraction: Float,
    bufferFraction: Float,
    onScrubStart: (Float) -> Unit,
    onScrubChange: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var activeFraction by remember { mutableFloatStateOf(playFraction) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                    onScrubEnd(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                        activeFraction = frac
                        onScrubStart(frac)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val frac = (change.position.x / widthPx).coerceIn(0f, 1f)
                        activeFraction = frac
                        onScrubChange(frac)
                    },
                    onDragEnd = { onScrubEnd(activeFraction) },
                    onDragCancel = { onScrubEnd(activeFraction) }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
        ) {
            val trackHeight = 6.dp.toPx()
            val centerY = size.height / 2f
            val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

            drawRoundRect(
                color = TrackSlate,
                topLeft = Offset(0f, centerY - trackHeight / 2f),
                size = Size(size.width, trackHeight),
                cornerRadius = corner
            )

            val bufW = size.width * bufferFraction.coerceIn(0f, 1f)
            if (bufW > 0f) {
                drawRoundRect(
                    color = SoftViolet.copy(alpha = 0.55f),
                    topLeft = Offset(0f, centerY - trackHeight / 2f),
                    size = Size(bufW, trackHeight),
                    cornerRadius = corner
                )
            }

            val playW = size.width * playFraction.coerceIn(0f, 1f)
            if (playW > 0f) {
                drawRoundRect(
                    color = ElectricCyan,
                    topLeft = Offset(0f, centerY - trackHeight / 2f),
                    size = Size(playW, trackHeight),
                    cornerRadius = corner
                )
            }

            drawCircle(
                color = ElectricCyan.copy(alpha = 0.28f),
                radius = 11.dp.toPx(),
                center = Offset(playW, centerY)
            )
            drawCircle(
                color = ElectricCyan,
                radius = 6.5.dp.toPx(),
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
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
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
                Text("Off", color = if (noneSelected) ElectricCyan else TextWhite)
                if (noneSelected) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = ElectricCyan)
                }
            }
        }
        if (tracks.isEmpty()) {
            Text(
                text = "No tracks detected yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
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
                        color = if (choice.isSelected) ElectricCyan else TextWhite
                    )
                    if (choice.isSelected) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = ElectricCyan)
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
