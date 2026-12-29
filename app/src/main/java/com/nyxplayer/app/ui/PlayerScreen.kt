package com.nyxplayer.app.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ContentUris
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.provider.MediaStore
import android.util.Rational
import android.util.TypedValue
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn as AndroidxOptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.heightIn
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.CaptionStyleCompat
import com.nyxplayer.app.data.SubtitleAppearancePrefs
import com.nyxplayer.app.data.SubtitleBgStyle
import com.nyxplayer.app.data.SubtitlePriority
import com.nyxplayer.app.player.ActiveExternalSubtitle
import com.nyxplayer.app.player.FpsDriftMode
import com.nyxplayer.app.player.OnlineSubtitleTrack
import com.nyxplayer.app.player.SubtitleCue
import com.nyxplayer.app.player.SubtitleRepository
import com.nyxplayer.app.player.SubtitleSyncEngine
import com.nyxplayer.app.player.SyncResult
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.positionChange
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import com.nyxplayer.app.util.DeviceProfile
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
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.text.CueGroup
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.extractor.DefaultExtractorsFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegVideoRenderer
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.ui.text.style.TextAlign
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
import com.nyxplayer.app.ui.theme.AppleTvColors
import com.nyxplayer.app.ui.theme.frostedGlass
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private val AppleGlassPillBg = AppleTvColors.FrostedGlass
private val AppleGlassPillBorder = AppleTvColors.FrostedBorder

private enum class PlayerDragMode {
    NONE,
    HORIZONTAL_SCRUB,
    DISMISS_PULL,
    LEFT_BRIGHTNESS,
    RIGHT_VOLUME,
    SWIPE_UP_FULLSCREEN
}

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
    val coroutineScope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    val subtitleRepository = remember(context) { SubtitleRepository(context) }
    var activeExternalSubtitle by remember { mutableStateOf<ActiveExternalSubtitle?>(null) }
    var activeSubtitleSelection by remember { mutableStateOf<ActiveSubtitleSelection>(ActiveSubtitleSelection.Off) }
    var userManuallyChangedSubtitle by remember(item.itemKey) { mutableStateOf(false) }
    var pendingPreferredEmbeddedLang by remember(item.itemKey) { mutableStateOf<String?>(null) }
    var onlineFallbackRequested by remember(item.itemKey) { mutableStateOf(false) }
    var pendingEmbeddedLabel by remember { mutableStateOf<String?>(null) }
    var activeOnlineSubtitleId by remember { mutableStateOf<String?>(null) }
    var downloadingOnlineTrackId by remember { mutableStateOf<String?>(null) }
    var nativeSubtitleHasCues by remember { mutableStateOf(false) }
    var activeEmbeddedCueText by remember { mutableStateOf<String?>(null) }
    var activeEmbeddedBitmapCues by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var hasBitmapSubtitleCue by remember { mutableStateOf(false) }
    LaunchedEffect(activeSubtitleSelection) {
        if (activeSubtitleSelection !is ActiveSubtitleSelection.Embedded) {
            activeEmbeddedCueText = null
            activeEmbeddedBitmapCues = emptyList()
            hasBitmapSubtitleCue = false
        }
    }
    var subtitleOffsetMs by remember { mutableLongStateOf(0L) }
    var fpsDriftMode by remember { mutableStateOf(FpsDriftMode.NONE) }
    var autoSyncedTrackId by remember { mutableStateOf<String?>(null) }
    var hasRestoredSavedTiming by remember { mutableStateOf(false) }
    var isRunningAutoSync by remember { mutableStateOf(false) }
    val subtitleSyncEngine = remember { SubtitleSyncEngine() }
    val playbackPositionStore = remember(context) {
        (context.applicationContext as? NyxApplication)?.playbackPositionStore
    }
    var onlineSubtitles by remember { mutableStateOf<List<OnlineSubtitleTrack>>(emptyList()) }
    var isSearchingSubtitles by remember { mutableStateOf(false) }
    var subtitleStatusMsg by remember { mutableStateOf<String?>(null) }

    fun applyAndPersistTiming(newOffsetMs: Long, newDriftMode: FpsDriftMode) {
        val clamped = newOffsetMs.coerceIn(-30_000L, 30_000L)
        subtitleOffsetMs = clamped
        fpsDriftMode = newDriftMode
        playbackPositionStore?.saveSubtitleTiming(item, clamped, newDriftMode)
    }

    val credentialsRepository = remember(context) {
        (context.applicationContext as? NyxApplication)?.credentialsRepository
    }
    val subtitleAppearance by (credentialsRepository?.subtitleAppearanceFlow
        ?: kotlinx.coroutines.flow.flowOf(SubtitleAppearancePrefs()))
        .collectAsStateWithLifecycle(initialValue = SubtitleAppearancePrefs())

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
    var sleepTimerMinutes by remember { mutableIntStateOf(0) }
    var nightModeEnabled by remember { mutableStateOf(false) }
    var repeatOneEnabled by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var showUpNextOverlay by remember { mutableStateOf(false) }
    var upNextCountdownSec by remember { mutableIntStateOf(10) }
    var showStreamInfoOverlay by remember { mutableStateOf(false) }
    var activeTracksTab by remember { mutableStateOf<TracksSheetTab?>(null) }
    val showTracksSheet = activeTracksTab != null

    var doubleTapSide by remember { mutableStateOf<Int?>(null) } // -1 left, +1 right
    var doubleTapSeconds by remember { mutableIntStateOf(0) }
    var doubleTapTick by remember { mutableIntStateOf(0) }
    var seekTapOffset by remember { mutableStateOf(Offset.Zero) }
    var aspectToastText by remember { mutableStateOf<String?>(null) }

    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var playWhenReadyState by remember { mutableStateOf(true) }
    var playbackStateInt by remember { mutableIntStateOf(Player.STATE_IDLE) }
    val isActivelyPlaying = isPlaying ||
        (playWhenReadyState && (playbackStateInt == Player.STATE_READY || playbackStateInt == Player.STATE_BUFFERING))
    var playbackErrorMsg by remember { mutableStateOf<String?>(null) }
    var softwareHevcWarningMsg by remember { mutableStateOf<String?>(null) }
    var hevcWarningDismissed by remember { mutableStateOf(false) }
    var showDialogueSyncPicker by remember { mutableStateOf(false) }
    var dialogueCapturePosMs by remember { mutableLongStateOf(0L) }
    var dialogueWasPlaying by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var playerBufferedFraction by remember { mutableFloatStateOf(0f) }
    var tdlibBufferedBytes by remember { mutableLongStateOf(downloadTaskState?.downloadedBytes ?: 0L) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var videoStageWidthPx by remember { mutableIntStateOf(1) }
    var videoStageHeightPx by remember { mutableIntStateOf(1) }

    val density = LocalDensity.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val maxMusicVolume = remember(audioManager) {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }
    var brightnessLevel by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it > 0f } ?: 0.5f
        )
    }
    var volumeFraction by remember {
        mutableFloatStateOf(
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxMusicVolume.toFloat()
        )
    }
    var showBrightnessHud by remember { mutableStateOf(false) }
    var brightnessHudTick by remember { mutableIntStateOf(0) }
    var showVolumeHud by remember { mutableStateOf(false) }
    var volumeHudTick by remember { mutableIntStateOf(0) }

    var gestureScrubTargetMs by remember { mutableStateOf<Long?>(null) }
    var gestureScrubDeltaMs by remember { mutableLongStateOf(0L) }
    var isHold2xActive by remember { mutableStateOf(false) }
    var isDraggingGesture by remember { mutableStateOf(false) }
    var isDismissDragging by remember { mutableStateOf(false) }
    var dismissDragOffsetY by remember { mutableFloatStateOf(0f) }
    val animatedDismissOffsetY by animateFloatAsState(
        targetValue = dismissDragOffsetY,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "playerDismissOffsetY"
    )
    val effectiveDismissY = if (isDismissDragging) dismissDragOffsetY else animatedDismissOffsetY

    // Immersive system bars & wake lock cleanup on exit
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
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    // Keep screen awake during active playback across portrait & fullscreen landscape transitions
    LaunchedEffect(activity, isActivelyPlaying, isLandscape) {
        val window = activity?.window ?: return@LaunchedEffect
        if (isActivelyPlaying) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val hostView = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        hostView.keepScreenOn = isActivelyPlaying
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

    var resolvedStreamUri by remember(item.itemKey, localCompletedUri) {
        mutableStateOf(localCompletedUri)
    }
    var isPreparingStream by remember(item.itemKey, localCompletedUri) {
        mutableStateOf(localCompletedUri == null)
    }
    var hasRetriedColdRef by remember(item.itemKey, localCompletedUri) {
        mutableStateOf(false)
    }
    val baseMediaUri = resolvedStreamUri ?: localCompletedUri ?: Uri.parse(
        "tdlib://stream/${item.fileId}?size=${item.fileSize}"
    )

    var preferSoftwareRenderer by remember(item.itemKey) { mutableStateOf(false) }
    var isSoftwareVideoDecoder by remember(item.itemKey) { mutableStateOf(false) }
    var softwareFallbackPositionMs by remember(item.itemKey) { mutableLongStateOf(0L) }
    val playerOpenStartMs = remember(item.itemKey) { android.os.SystemClock.elapsedRealtime() }
    var loggedFirstFrame by remember(item.itemKey) { mutableStateOf(false) }
    var activeStreamFileId by remember(item.itemKey) { mutableIntStateOf(item.fileId) }

    val tdlibDataSourceFactory = remember(item.itemKey, localCompletedUri, preferSoftwareRenderer) {
        var lastBufferedUpdateMs = 0L
        TdlibStreamingDataSource.Factory(
            tdlibManager = tdlibManager,
            item = item,
            onSpeedUpdate = { /* background streaming speed */ },
            onBufferedBytesUpdate = { bytes ->
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastBufferedUpdateMs >= 500L) {
                    lastBufferedUpdateMs = now
                    tdlibBufferedBytes = bytes
                }
            },
            onResolvedFileId = { freshFid ->
                if (freshFid > 0) {
                    activeStreamFileId = freshFid
                }
            }
        )
    }

    val cuesSeekingEnabledRef = remember(item.itemKey) {
        java.util.concurrent.atomic.AtomicBoolean(localCompletedUri != null)
    }

    val exoPlayer = remember(item.itemKey, localCompletedUri, preferSoftwareRenderer) {
        val defaultDataSourceFactory = DefaultDataSource.Factory(context)
        val routingDataSourceFactory = DataSource.Factory {
            val tdlibSource by lazy(LazyThreadSafetyMode.NONE) { tdlibDataSourceFactory.createDataSource() }
            val defaultSource by lazy(LazyThreadSafetyMode.NONE) { defaultDataSourceFactory.createDataSource() }
            object : DataSource {
                private var activeSource: DataSource? = null
                private val pendingListeners = mutableListOf<TransferListener>()

                override fun addTransferListener(transferListener: TransferListener) {
                    pendingListeners.add(transferListener)
                    activeSource?.addTransferListener(transferListener)
                }

                override fun open(dataSpec: DataSpec): Long {
                    val chosen = if (dataSpec.uri.scheme.equals("tdlib", ignoreCase = true)) {
                        tdlibSource
                    } else {
                        defaultSource
                    }
                    pendingListeners.forEach { chosen.addTransferListener(it) }
                    activeSource = chosen
                    return chosen.open(dataSpec)
                }

                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    return activeSource?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
                }

                override fun getUri(): Uri? = activeSource?.uri

                override fun getResponseHeaders(): Map<String, List<String>> {
                    return activeSource?.responseHeaders ?: emptyMap()
                }

                override fun close() {
                    activeSource?.close()
                    activeSource = null
                }
            }
        }
        val lowRamOrTv = DeviceProfile.isLowRamOrTv(context)
        val extractorsFactory = object : androidx.media3.extractor.ExtractorsFactory {
            override fun createExtractors(): Array<androidx.media3.extractor.Extractor> {
                val flags = if (cuesSeekingEnabledRef.get()) {
                    0
                } else {
                    androidx.media3.extractor.mkv.MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES
                }
                return DefaultExtractorsFactory()
                    .setConstantBitrateSeekingEnabled(true)
                    .setMatroskaExtractorFlags(flags)
                    .createExtractors()
            }

            override fun createExtractors(
                uri: android.net.Uri,
                responseHeaders: MutableMap<String, MutableList<String>>
            ): Array<androidx.media3.extractor.Extractor> {
                val flags = if (cuesSeekingEnabledRef.get()) {
                    0
                } else {
                    androidx.media3.extractor.mkv.MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES
                }
                return DefaultExtractorsFactory()
                    .setConstantBitrateSeekingEnabled(true)
                    .setMatroskaExtractorFlags(flags)
                    .createExtractors(uri, responseHeaders)
            }
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(routingDataSourceFactory, extractorsFactory)

        val ffmpegThreads = if (lowRamOrTv) {
            Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        } else {
            Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        }
        val renderersFactory = object : NextRenderersFactory(context) {
            override fun buildTextRenderers(
                context: Context,
                output: androidx.media3.exoplayer.text.TextOutput,
                outputLooper: android.os.Looper,
                extensionRendererMode: Int,
                out: java.util.ArrayList<Renderer>
            ) {
                super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
                for (r in out) {
                    if (r is androidx.media3.exoplayer.text.TextRenderer) {
                        r.experimentalSetLegacyDecodingEnabled(true)
                    }
                }
            }

            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                // On low-RAM / API 22 Fire TV, keep TeeAudioProcessor detached during initial playback
                // so DSP work never stalls DefaultAudioSink's audio clock.
                val processors: Array<androidx.media3.common.audio.AudioProcessor> =
                    if (!lowRamOrTv && subtitleAppearance.autoSyncSubtitles) {
                        arrayOf(TeeAudioProcessor(subtitleSyncEngine.audioBufferSink))
                    } else {
                        emptyArray()
                    }
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(processors)
                    .build()
            }

            override fun buildVideoRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: MediaCodecSelector,
                enableDecoderFallback: Boolean,
                eventHandler: Handler,
                eventListener: VideoRendererEventListener,
                allowedVideoJoiningTimeMs: Long,
                out: java.util.ArrayList<Renderer>
            ) {
                super.buildVideoRenderers(
                    context,
                    EXTENSION_RENDERER_MODE_OFF,
                    mediaCodecSelector,
                    enableDecoderFallback,
                    eventHandler,
                    eventListener,
                    allowedVideoJoiningTimeMs,
                    out
                )
                if (extensionRendererMode == EXTENSION_RENDERER_MODE_OFF) return
                var insertIdx = out.size
                if (extensionRendererMode == EXTENSION_RENDERER_MODE_PREFER && insertIdx > 0) {
                    insertIdx -= 1
                }
                runCatching {
                    val renderer = FfmpegVideoRenderer(
                        allowedVideoJoiningTimeMs,
                        eventHandler,
                        eventListener,
                        MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY,
                        ffmpegThreads,
                        4,
                        4
                    )
                    out.add(insertIdx, renderer)
                }
            }
        }
            .setExtensionRendererMode(
                if (preferSoftwareRenderer && !lowRamOrTv) {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                } else {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                }
            )
            .setEnableDecoderFallback(true)

        val loadControl = if (lowRamOrTv) {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 6_000,
                    /* maxBufferMs = */ 15_000,
                    /* bufferForPlaybackMs = */ 1_000,
                    /* bufferForPlaybackAfterRebufferMs = */ 2_000
                )
                .setTargetBufferBytes(6 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        } else {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 12_000,
                    /* maxBufferMs = */ 45_000,
                    /* bufferForPlaybackMs = */ 500,
                    /* bufferForPlaybackAfterRebufferMs = */ 1_200
                )
                .setTargetBufferBytes(4 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        }

        val trackSelector = androidx.media3.exoplayer.trackselection.DefaultTrackSelector(context).apply {
            setParameters(buildUponParameters().setTunnelingEnabled(false))
        }

        ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(trackSelector)
            .setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setWakeMode(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    C.WAKE_MODE_NETWORK
                } else {
                    C.WAKE_MODE_NONE
                }
            )
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .apply {
                setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF)
            }
    }

    DisposableEffect(activeStreamFileId) {
        TdlibStreamingDataSource.markPlayerActive(activeStreamFileId)
        onDispose {
            TdlibStreamingDataSource.unmarkPlayerActive(activeStreamFileId)
        }
    }

    fun enableSilentEmbeddedTextCaptureIfAvailable(tracks: Tracks) {
        if (!subtitleAppearance.autoSyncSubtitles) {
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            return
        }
        val textChoices = extractTrackChoices(tracks, C.TRACK_TYPE_TEXT).filter { choice ->
            val mime = choice.group.getTrackFormat(choice.trackIndex).sampleMimeType?.lowercase(Locale.US)
            mime != "application/pgs" && mime != "application/dvbsubs" && mime != "application/vobsub"
        }
        val refChoice = textChoices.firstOrNull()
        if (refChoice != null && subtitleSyncEngine.recordedEmbeddedCueCount < 6) {
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(refChoice.group.mediaTrackGroup, refChoice.trackIndex))
                .build()
        } else {
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        }
    }

    suspend fun runSubtitleAutoSyncNow(manual: Boolean) {
        val onlineSelection = activeSubtitleSelection as? ActiveSubtitleSelection.Online ?: return
        if (onlineSelection.cues.isEmpty() || isRunningAutoSync) return
        isRunningAutoSync = true
        try {
            val minSpeechMs = if (manual) {
                SubtitleSyncEngine.MANUAL_MIN_SPEECH_COLLECTION_MS
            } else {
                SubtitleSyncEngine.MIN_SPEECH_COLLECTION_MS
            }
            val result: SyncResult? = subtitleSyncEngine.solveAutoSync(
                externalCues = onlineSelection.cues,
                fpsDriftMode = fpsDriftMode,
                minSpeechMs = minSpeechMs
            )
            val confidenceOk = result != null &&
                (result.confidence >= SubtitleSyncEngine.CONFIDENCE_THRESHOLD ||
                    (manual && result.matchedFrames >= 8))
            if (confidenceOk && result != null) {
                applyAndPersistTiming(result.bestOffsetMs, fpsDriftMode)
                autoSyncedTrackId = onlineSelection.trackId
                hasRestoredSavedTiming = true
                val formatted = SubtitleSyncEngine.formatOffsetSeconds(result.bestOffsetMs)
                aspectToastText = "Subtitles auto-synced ($formatted)"
                subtitleStatusMsg = "Auto-synced $formatted (${(result.confidence * 100f).toInt()}% match)"
                // Disable silent embedded text track once alignment has been computed.
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            } else if (manual) {
                val collectedSec = (subtitleSyncEngine.collectedSpeechDurationMs / 1000L).coerceAtLeast(0L)
                subtitleStatusMsg = if (subtitleSyncEngine.collectedSpeechDurationMs < SubtitleSyncEngine.MANUAL_MIN_SPEECH_COLLECTION_MS) {
                    "Play at least 8–20s of dialogue first (${collectedSec}s audio sampled)"
                } else {
                    "No strong dialogue match yet — use -0.1s/+0.1s or play a spoken scene"
                }
            }
        } finally {
            isRunningAutoSync = false
        }
    }

    fun findMatchingEmbeddedTrack(tracks: Tracks, prefLang: String): TrackChoice? {
        val textChoices = extractTrackChoices(tracks, C.TRACK_TYPE_TEXT)
        return textChoices.firstOrNull { choice ->
            isEnglishSubtitleFormat(choice.group.getTrackFormat(choice.trackIndex))
        } ?: textChoices.firstOrNull()
    }

    fun activateEmbeddedChoice(tracks: Tracks, match: TrackChoice) {
        val groupIdx = tracks.groups.indexOf(match.group)
        activeExternalSubtitle = null
        activeOnlineSubtitleId = null
        pendingEmbeddedLabel = null
        autoSyncedTrackId = null
        hasBitmapSubtitleCue = false
        activeSubtitleSelection = ActiveSubtitleSelection.Embedded(groupIdx, match.trackIndex, match.label)
        pendingPreferredEmbeddedLang = null
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(match.group.mediaTrackGroup, match.trackIndex))
            .build()
    }

    suspend fun runOnlineAutoSubtitle(prefLang: String): Boolean {
        val result = withContext(Dispatchers.IO) {
            subtitleRepository.resolvePreferredSubtitle(item, prefLang)
        }
        if (userManuallyChangedSubtitle) return false
        val loaded = result.getOrNull()
        if (loaded != null && loaded.cues.isNotEmpty()) {
            activeExternalSubtitle = loaded
            activeSubtitleSelection = ActiveSubtitleSelection.Online(loaded.id, loaded.cues)
            pendingEmbeddedLabel = null
            pendingPreferredEmbeddedLang = null
            activeOnlineSubtitleId = loaded.id
            nativeSubtitleHasCues = false
            if (!hasRestoredSavedTiming) {
                subtitleOffsetMs = 0L
                fpsDriftMode = FpsDriftMode.NONE
                autoSyncedTrackId = null
            }
            enableSilentEmbeddedTextCaptureIfAvailable(currentTracks)
            aspectToastText = "English subtitles loaded"
            return true
        }
        return false
    }

    LaunchedEffect(item.itemKey) {
        activeExternalSubtitle = null
        activeSubtitleSelection = ActiveSubtitleSelection.Off
        pendingEmbeddedLabel = null
        activeOnlineSubtitleId = null
        downloadingOnlineTrackId = null
        nativeSubtitleHasCues = false
        hasBitmapSubtitleCue = false
        autoSyncedTrackId = null
        subtitleStatusMsg = null
        subtitleSyncEngine.clear()
        val savedTiming = playbackPositionStore?.getSubtitleTiming(item)
        if (savedTiming != null && (savedTiming.offsetMs != 0L || savedTiming.fpsDriftMode != FpsDriftMode.NONE)) {
            subtitleOffsetMs = savedTiming.offsetMs
            fpsDriftMode = savedTiming.fpsDriftMode
            hasRestoredSavedTiming = true
        } else {
            subtitleOffsetMs = 0L
            fpsDriftMode = FpsDriftMode.NONE
            hasRestoredSavedTiming = false
        }
    }

    LaunchedEffect(
        exoPlayer,
        item.uniqueFileId.ifBlank { item.itemKey },
        localCompletedUri,
        subtitleAppearance.autoSelectEmbeddedSubtitles,
        subtitleAppearance.autoDownloadOnlineSubtitles,
        subtitleAppearance.subtitleSourcePriority,
        subtitleAppearance.preferredSubtitleLanguage
    ) {
        if (userManuallyChangedSubtitle) return@LaunchedEffect
        val useEmbedded = subtitleAppearance.autoSelectEmbeddedSubtitles
        val useOnline = subtitleAppearance.autoDownloadOnlineSubtitles
        val priority = subtitleAppearance.subtitleSourcePriority
        val prefLang = subtitleAppearance.preferredSubtitleLanguage

        if (!useEmbedded && !useOnline) {
            // Case C: Both OFF
            pendingPreferredEmbeddedLang = null
            return@LaunchedEffect
        }

        if (useOnline && (!useEmbedded || priority == SubtitlePriority.ONLINE_FIRST)) {
            // Case B: Online First (or Online-only)
            val ok = runOnlineAutoSubtitle(prefLang)
            if (!ok && useEmbedded && !userManuallyChangedSubtitle) {
                pendingPreferredEmbeddedLang = prefLang
                if (currentTracks.groups.isNotEmpty()) {
                    findMatchingEmbeddedTrack(currentTracks, prefLang)?.let { match ->
                        activateEmbeddedChoice(currentTracks, match)
                    }
                }
            }
        } else if (useEmbedded) {
            // Case A: Embedded First (or Embedded-only)
            pendingPreferredEmbeddedLang = prefLang
            if (currentTracks.groups.isNotEmpty()) {
                val match = findMatchingEmbeddedTrack(currentTracks, prefLang)
                if (match != null) {
                    activateEmbeddedChoice(currentTracks, match)
                } else if (useOnline && !onlineFallbackRequested) {
                    onlineFallbackRequested = true
                    pendingPreferredEmbeddedLang = null
                    runOnlineAutoSubtitle(prefLang)
                }
            }
        }
    }

    LaunchedEffect(exoPlayer, item.itemKey, localCompletedUri) {
        currentPositionMs = 0L
        durationMs = 0L
        hasRetriedColdRef = false
        playbackErrorMsg = null
        softwareHevcWarningMsg = null
        hevcWarningDismissed = false
        if (activeSubtitleSelection is ActiveSubtitleSelection.Off && pendingPreferredEmbeddedLang == null) {
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        }
        if (localCompletedUri != null) {
            isPreparingStream = false
            resolvedStreamUri = localCompletedUri
            val sidecarSub = if (localCompletedUri.scheme == "file" && !localCompletedUri.path.isNullOrBlank()) {
                val videoFile = java.io.File(localCompletedUri.path!!)
                val baseName = videoFile.nameWithoutExtension
                val parent = videoFile.parentFile
                listOf(
                    "srt" to androidx.media3.common.MimeTypes.APPLICATION_SUBRIP,
                    "vtt" to androidx.media3.common.MimeTypes.TEXT_VTT,
                    "ass" to androidx.media3.common.MimeTypes.TEXT_SSA,
                    "ssa" to androidx.media3.common.MimeTypes.TEXT_SSA
                )
                    .firstNotNullOfOrNull { (ext, mime) ->
                        val subFile = parent?.let { java.io.File(it, "$baseName.$ext") }
                        if (subFile != null && subFile.exists() && subFile.isFile) {
                            MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(subFile))
                                .setMimeType(mime)
                                .setLanguage("en")
                                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                                .build()
                        } else null
                    }
            } else null
            val mediaItemBuilder = MediaItem.Builder().setUri(localCompletedUri)
            if (sidecarSub != null) {
                mediaItemBuilder.setSubtitleConfigurations(listOf(sidecarSub))
            }
            exoPlayer.setMediaItem(mediaItemBuilder.build())
            exoPlayer.playWhenReady = true
            exoPlayer.prepare()
        } else {
            val fid = if (item.fileId > 0) {
                item.fileId
            } else {
                isPreparingStream = true
                withTimeoutOrNull(15_000L) {
                    tdlibManager.resolveActiveFileId(item)
                }?.takeIf { it > 0 } ?: item.fileId
            }
            if (fid <= 0) {
                isPreparingStream = false
                isBuffering = false
                playbackErrorMsg = "Unable to resolve Telegram stream. Please retry."
                return@LaunchedEffect
            }
            activeStreamFileId = fid
            val streamUri = Uri.parse("tdlib://stream/$fid?size=${item.fileSize}")
            resolvedStreamUri = streamUri
            isPreparingStream = false
            exoPlayer.setMediaItem(MediaItem.Builder().setUri(streamUri).build())
            exoPlayer.playWhenReady = true
            exoPlayer.prepare()
        }
    }

    fun hotSwapExternalSubtitle(
        subtitle: ActiveExternalSubtitle?,
        offsetMs: Long,
        embeddedSelectionOverride: TrackSelectionOverride? = null
    ) {
        activeOnlineSubtitleId = subtitle?.id
        nativeSubtitleHasCues = false
        coroutineScope.launch {
            val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val wasPlaying = exoPlayer.playWhenReady
            val builder = MediaItem.Builder().setUri(baseMediaUri)
            if (subtitle != null) {
                val syncedUri = subtitleRepository.buildSyncedSubtitleUri(subtitle, offsetMs)
                val config = MediaItem.SubtitleConfiguration.Builder(syncedUri)
                    .setId(subtitle.id)
                    .setMimeType(subtitle.mimeType)
                    .setLanguage(subtitle.langCode)
                    .setLabel(subtitle.displayName)
                    .setRoleFlags(C.ROLE_FLAG_SUBTITLE)
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
                builder.setSubtitleConfigurations(listOf(config))
            }
            exoPlayer.setMediaItem(builder.build(), resumePos)
            val paramsBuilder = exoPlayer.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            when {
                subtitle != null -> paramsBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                embeddedSelectionOverride != null -> paramsBuilder
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(embeddedSelectionOverride)
                else -> paramsBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            }
            exoPlayer.trackSelectionParameters = paramsBuilder.build()
            exoPlayer.playWhenReady = wasPlaying
            exoPlayer.prepare()
        }
    }

    val openSubtitleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { docUri ->
        if (docUri != null) {
            coroutineScope.launch {
                subtitleStatusMsg = "Importing subtitle..."
                subtitleRepository.importLocalSubtitle(item, docUri)
                    .onSuccess { imported ->
                        userManuallyChangedSubtitle = true
                        pendingPreferredEmbeddedLang = null
                        activeExternalSubtitle = imported
                        activeSubtitleSelection = if (imported.cues.isNotEmpty()) {
                            ActiveSubtitleSelection.Online(imported.id, imported.cues)
                        } else {
                            ActiveSubtitleSelection.Embedded(-1, -1, imported.displayName)
                        }
                        activeOnlineSubtitleId = imported.id
                        pendingEmbeddedLabel = null
                        autoSyncedTrackId = null
                        hasRestoredSavedTiming = false
                        applyAndPersistTiming(0L, FpsDriftMode.NONE)
                        subtitleStatusMsg = "Loaded ${imported.displayName}"
                        if (imported.cues.isNotEmpty()) {
                            enableSilentEmbeddedTextCaptureIfAvailable(currentTracks)
                            activeTracksTab = null
                        } else {
                            hotSwapExternalSubtitle(imported, 0L)
                        }
                    }
                    .onFailure { err ->
                        subtitleStatusMsg = err.message ?: "Failed to import subtitle"
                    }
            }
        }
    }

    val streamCacheManager = remember(context) {
        (context.applicationContext as? NyxApplication)?.streamCacheManager
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            tdlibDataSourceFactory.release()
            subtitleSyncEngine.clear()
            exoPlayer.release()
        }
    }

    DisposableEffect(exoPlayer, item.itemKey) {
        var hasRestoredPosition = false
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                playWhenReadyState = playWhenReady
            }

            override fun onRenderedFirstFrame() {
                android.util.Log.e("NyxStream", "onRenderedFirstFrame fileId=$activeStreamFileId")
                if (!loggedFirstFrame) {
                    loggedFirstFrame = true
                    val elapsed = android.os.SystemClock.elapsedRealtime() - playerOpenStartMs
                    android.util.Log.i(
                        "NyxStreamPerf",
                        "t7_firstVideoFrameRendered fileId=$activeStreamFileId totalStartupMs=$elapsed"
                    )
                }
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                android.util.Log.e(
                    "NyxStream",
                    "onVideoSizeChanged ${videoSize.width}x${videoSize.height} ratio=${videoSize.pixelWidthHeightRatio}"
                )
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                    reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
                ) {
                    val posMs = newPosition.positionMs.coerceAtLeast(0L)
                    subtitleSyncEngine.onSeek(posMs)
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                android.util.Log.e("NyxStream", "onPlaybackStateChanged state=$state pos=${exoPlayer.currentPosition} dur=${exoPlayer.duration}")
                if (state == Player.STATE_READY) {
                    val elapsed = android.os.SystemClock.elapsedRealtime() - playerOpenStartMs
                    android.util.Log.i(
                        "NyxStreamPerf",
                        "t6_extractorPrepared fileId=$activeStreamFileId seekable=${exoPlayer.isCurrentMediaItemSeekable} dur=${exoPlayer.duration} elapsedMs=$elapsed"
                    )
                }
                playbackStateInt = state
                isBuffering = state == Player.STATE_BUFFERING
                if (exoPlayer.duration > 0L) {
                    durationMs = exoPlayer.duration
                }
                if (state == Player.STATE_READY && !hasRestoredPosition) {
                    hasRestoredPosition = true
                    if (softwareFallbackPositionMs > 0L) {
                        val resumeMs = softwareFallbackPositionMs
                        softwareFallbackPositionMs = 0L
                        subtitleSyncEngine.onSeek(resumeMs)
                        exoPlayer.seekTo(resumeMs)
                        currentPositionMs = resumeMs
                    } else {
                        val saved = playbackPositionStore?.getProgress(item)
                        if (saved != null && !saved.completed && saved.positionMs >= 5_000L &&
                            (exoPlayer.duration <= 0L || saved.positionMs < exoPlayer.duration - 10_000L)
                        ) {
                            if (!exoPlayer.isCurrentMediaItemSeekable && !cuesSeekingEnabledRef.get()) {
                                cuesSeekingEnabledRef.set(true)
                                val uri = resolvedStreamUri ?: baseMediaUri
                                exoPlayer.setMediaItem(MediaItem.Builder().setUri(uri).build(), saved.positionMs)
                                exoPlayer.playWhenReady = true
                                exoPlayer.prepare()
                            } else {
                                subtitleSyncEngine.onSeek(saved.positionMs)
                                exoPlayer.seekTo(saved.positionMs)
                            }
                            currentPositionMs = saved.positionMs
                        }
                    }
                } else if (state == Player.STATE_ENDED) {
                    playbackPositionStore?.markCompleted(item, exoPlayer.duration)
                    if (onNextEpisode != null) {
                        upNextCountdownSec = 10
                        showUpNextOverlay = true
                    }
                }
            }

            override fun onCues(cueGroup: CueGroup) {
                nativeSubtitleHasCues = cueGroup.cues.isNotEmpty()
                subtitleSyncEngine.onEmbeddedCueSnapshot(
                    positionMs = exoPlayer.currentPosition,
                    hasCues = cueGroup.cues.isNotEmpty()
                )
                if (activeSubtitleSelection is ActiveSubtitleSelection.Embedded) {
                    val bitmaps = cueGroup.cues.mapNotNull { cue ->
                        cue.bitmap?.takeIf { !it.isRecycled }
                    }
                    hasBitmapSubtitleCue = bitmaps.isNotEmpty()
                    activeEmbeddedBitmapCues = bitmaps
                    val cleaned = cueGroup.cues
                        .mapNotNull { it.text?.toString() }
                        .flatMap { it.split('\n') }
                        .map { SubtitleRepository.cleanCueLine(it) }
                        .filter { it.isNotBlank() }
                        .joinToString("\n")
                        .trim()
                    activeEmbeddedCueText = cleaned.takeIf { it.isNotBlank() }
                } else {
                    hasBitmapSubtitleCue = false
                    activeEmbeddedBitmapCues = emptyList()
                    activeEmbeddedCueText = null
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
                val lowRamOrTv = DeviceProfile.isLowRamOrTv(context)
                for (g in tracks.groups) {
                    if (g.type == C.TRACK_TYPE_VIDEO) {
                        for (i in 0 until g.length) {
                            val fmt = g.getTrackFormat(i)
                            android.util.Log.e(
                                "NyxStream",
                                "videoTrack[$i] supported=${g.isTrackSupported(i)} selected=${g.isTrackSelected(i)} mime=${fmt.sampleMimeType} codecs=${fmt.codecs} ${fmt.width}x${fmt.height} fps=${fmt.frameRate} color=${fmt.colorInfo}"
                            )
                            val isHevc10Bit = (fmt.sampleMimeType == androidx.media3.common.MimeTypes.VIDEO_H265 ||
                                fmt.codecs?.contains("hev", ignoreCase = true) == true ||
                                fmt.codecs?.contains("hvc", ignoreCase = true) == true) &&
                                (fmt.colorInfo?.lumaBitdepth == 10 ||
                                    fmt.codecs?.contains(".2.", ignoreCase = true) == true)
                            val is4k = fmt.width >= 3840 || fmt.height >= 2160
                            if (lowRamOrTv && (isHevc10Bit || is4k)) {
                                android.util.Log.w(
                                    "NyxStream",
                                    "AFTT warning: demanding video stream detected (10bitHEVC=$isHevc10Bit 4K=$is4k ${fmt.width}x${fmt.height} ${fmt.codecs})"
                                )
                                if (isHevc10Bit && !g.isTrackSupported(i)) {
                                    exoPlayer.stop()
                                    isPreparingStream = false
                                    isBuffering = false
                                    playbackErrorMsg = "10-bit HEVC (Main 10) is not supported by this TV hardware"
                                    return
                                }
                            }
                        }
                    }
                }
                when (val sel = activeSubtitleSelection) {
                    is ActiveSubtitleSelection.Off -> {
                        val fallbackLang = pendingPreferredEmbeddedLang
                        if (fallbackLang != null && !userManuallyChangedSubtitle) {
                            val match = findMatchingEmbeddedTrack(tracks, fallbackLang)
                            if (match != null) {
                                activateEmbeddedChoice(tracks, match)
                                return
                            } else if (subtitleAppearance.autoDownloadOnlineSubtitles && !onlineFallbackRequested) {
                                onlineFallbackRequested = true
                                pendingPreferredEmbeddedLang = null
                                coroutineScope.launch {
                                    runOnlineAutoSubtitle(fallbackLang)
                                }
                            }
                        }
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            .build()
                    }
                    is ActiveSubtitleSelection.Online -> {
                        if (subtitleAppearance.autoSyncSubtitles &&
                            autoSyncedTrackId != sel.trackId &&
                            !hasRestoredSavedTiming &&
                            subtitleSyncEngine.recordedEmbeddedCueCount < 6
                        ) {
                            // Allow silent embedded capture only if non-bitmap text track exists & not yet synced.
                        } else {
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                        }
                    }
                    is ActiveSubtitleSelection.Embedded -> {
                        val pendingLabel = pendingEmbeddedLabel
                        if (pendingLabel != null) {
                            val textChoices = extractTrackChoices(tracks, C.TRACK_TYPE_TEXT)
                            val match = textChoices.firstOrNull { it.label == pendingLabel }
                            if (match != null) {
                                pendingEmbeddedLabel = null
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(
                                        TrackSelectionOverride(match.group.mediaTrackGroup, match.trackIndex)
                                    )
                                    .build()
                            }
                        }
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                android.util.Log.e("NyxStream", "onPlayerError code=${error.errorCodeName} msg=${error.message}", error)
                val isRendererOrDecoderCapError =
                    error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
                        error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                        (error as? ExoPlaybackException)?.type == ExoPlaybackException.TYPE_RENDERER ||
                        generateSequence<Throwable>(error) { it.cause }
                            .any { it is MediaCodecRenderer.DecoderInitializationException }

                val videoFmt = currentTracks.groups
                    .firstOrNull { it.type == C.TRACK_TYPE_VIDEO }
                    ?.let { if (it.length > 0) it.getTrackFormat(0) else null }
                val is10BitHevcOnLowRam = DeviceProfile.isLowRamOrTv(context) && videoFmt != null &&
                    (videoFmt.colorInfo?.lumaBitdepth == 10 ||
                        videoFmt.codecs?.contains("hev1.2", ignoreCase = true) == true ||
                        videoFmt.codecs?.contains("hvc1.2", ignoreCase = true) == true)
                if (isRendererOrDecoderCapError && is10BitHevcOnLowRam) {
                    isPreparingStream = false
                    isBuffering = false
                    playbackErrorMsg = "10-bit HEVC (Main 10) is not supported by this TV hardware"
                    return
                }
                if (isRendererOrDecoderCapError && !preferSoftwareRenderer && !DeviceProfile.isLowRamOrTv(context)) {
                    playbackErrorMsg = null
        softwareHevcWarningMsg = null
        hevcWarningDismissed = false
                    softwareFallbackPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                    preferSoftwareRenderer = true
                    return
                }
                if (!hasRetriedColdRef && localCompletedUri == null) {
                    hasRetriedColdRef = true
                    playbackErrorMsg = null
        softwareHevcWarningMsg = null
        hevcWarningDismissed = false
                    val resumeAtMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                    coroutineScope.launch {
                        isPreparingStream = true
                        tdlibManager.wakeNetworkTransport()
                        val freshFid = tdlibManager.resolveActiveFileId(item, forceRefresh = true)
                            .takeIf { it > 0 } ?: item.fileId
                        activeStreamFileId = freshFid
                        val retryUri = Uri.parse("tdlib://stream/$freshFid?size=${item.fileSize}")
                        resolvedStreamUri = retryUri
                        isPreparingStream = false
                        exoPlayer.setMediaItem(
                            MediaItem.Builder().setUri(retryUri).build(),
                            resumeAtMs
                        )
                        exoPlayer.playWhenReady = true
                        exoPlayer.prepare()
                    }
                } else {
                    isPreparingStream = false
                    isBuffering = false
                    val videoFmt = currentTracks.groups
                        .firstOrNull { it.type == C.TRACK_TYPE_VIDEO }
                        ?.let { if (it.length > 0) it.getTrackFormat(0) else null }
                    val codecHint = videoFmt?.let {
                        val is4k = it.width >= 3840 || it.height >= 2160
                        val is10Bit = it.colorInfo?.lumaBitdepth == 10 ||
                            it.codecs?.contains(".2.", ignoreCase = true) == true
                        if (DeviceProfile.isLowRamOrTv(context) && (is4k || is10Bit)) {
                            "Unsupported video profile on this TV (${it.sampleMimeType} ${it.width}x${it.height}${if (is10Bit) " 10-bit" else ""}). "
                        } else ""
                    }.orEmpty()
                    playbackErrorMsg = codecHint + (error.localizedMessage ?: "Playback failed (${error.errorCodeName})")
                }
            }
        }
        val analyticsListener = object : AnalyticsListener {
            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                isSoftwareVideoDecoder = decoderName.contains("ffmpeg", ignoreCase = true) ||
                    decoderName.contains("OMX.google", ignoreCase = true)
                android.util.Log.e("NyxStream", "videoDecoder=$decoderName initMs=$initializationDurationMs sw=$isSoftwareVideoDecoder")
                if (DeviceProfile.isLowRamOrTv(context) && isSoftwareVideoDecoder && !hevcWarningDismissed) {
                    val videoFmt = currentTracks.groups
                        .firstOrNull { it.type == C.TRACK_TYPE_VIDEO }
                        ?.let { if (it.length > 0) it.getTrackFormat(0) else null }
                    val isHevc = videoFmt?.sampleMimeType == androidx.media3.common.MimeTypes.VIDEO_H265 ||
                        videoFmt?.codecs?.contains("hev", ignoreCase = true) == true ||
                        videoFmt?.codecs?.contains("hvc", ignoreCase = true) == true
                    if (isHevc) {
                        softwareHevcWarningMsg = "10-bit HEVC exceeds this TV's hardware decoder; try an H.264 version"
                    }
                }
            }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                android.util.Log.e("NyxStream", "audioDecoder=$decoderName initMs=$initializationDurationMs")
            }

            override fun onVideoInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
            ) {
                android.util.Log.e(
                    "NyxStream",
                    "videoFormat mime=${format.sampleMimeType} codecs=${format.codecs} ${format.width}x${format.height} fps=${format.frameRate}"
                )
            }

            override fun onDroppedVideoFrames(
                eventTime: AnalyticsListener.EventTime,
                droppedFrames: Int,
                elapsedMs: Long
            ) {
                android.util.Log.e("NyxStream", "droppedVideoFrames=$droppedFrames in ${elapsedMs}ms")
            }
        }
        exoPlayer.addAnalyticsListener(analyticsListener)
        exoPlayer.addListener(listener)
        onDispose {
            val posMs = exoPlayer.currentPosition
            val durMs = exoPlayer.duration
            if (hasRestoredPosition && posMs >= 5_000L) {
                playbackPositionStore?.saveProgress(item, posMs, durMs)
            }
            exoPlayer.removeAnalyticsListener(analyticsListener)
            exoPlayer.removeListener(listener)
            TdlibStreamingDataSource.clearActiveWindow(activeStreamFileId)
            streamCacheManager?.let { cacheMgr ->
                val fidForPurge = activeStreamFileId
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    cacheMgr.onStreamClosed(
                        item = item,
                        activeFileId = fidForPurge,
                        positionMs = posMs,
                        durationMs = durMs
                    )
                }
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, exoPlayer, item.itemKey) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                val posMs = exoPlayer.currentPosition
                if (posMs >= 5_000L) {
                    playbackPositionStore?.saveProgress(item, posMs, exoPlayer.duration)
                }
                val inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                    activity?.isInPictureInPictureMode == true
                if (!inPip) {
                    exoPlayer.pause()
                    activity?.window?.let { win ->
                        win.attributes = win.attributes.apply {
                            screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Reset screen brightness when leaving PlayerScreen so custom brightness never leaks
    DisposableEffect(activity) {
        val initialBrightness = activity?.window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        onDispose {
            activity?.window?.let { win ->
                win.attributes = win.attributes.apply {
                    screenBrightness = if (initialBrightness >= 0f) {
                        initialBrightness
                    } else {
                        WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    }
                }
            }
        }
    }

    LaunchedEffect(playbackSpeed, isHold2xActive) {
        exoPlayer.setPlaybackSpeed(if (isHold2xActive) 2.0f else playbackSpeed)
    }

    LaunchedEffect(repeatOneEnabled) {
        exoPlayer.repeatMode = if (repeatOneEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    LaunchedEffect(isMuted) {
        exoPlayer.volume = if (isMuted) 0f else 1f
    }

    LaunchedEffect(sleepTimerMinutes) {
        if (sleepTimerMinutes > 0) {
            kotlinx.coroutines.delay(sleepTimerMinutes * 60_000L)
            exoPlayer.pause()
            sleepTimerMinutes = 0
            aspectToastText = "Sleep timer paused playback"
        }
    }

    DisposableEffect(nightModeEnabled) {
        val enhancer = if (nightModeEnabled) {
            runCatching {
                android.media.audiofx.LoudnessEnhancer(exoPlayer.audioSessionId).apply {
                    setTargetGain(900)
                    enabled = true
                }
            }.getOrNull()
        } else {
            null
        }
        onDispose {
            runCatching {
                enhancer?.enabled = false
                enhancer?.release()
            }
        }
    }

    LaunchedEffect(showUpNextOverlay) {
        if (showUpNextOverlay && onNextEpisode != null) {
            for (sec in 10 downTo 1) {
                upNextCountdownSec = sec
                kotlinx.coroutines.delay(1_000L)
                if (!showUpNextOverlay) return@LaunchedEffect
            }
            showUpNextOverlay = false
            onNextEpisode.invoke()
        }
    }

    LaunchedEffect(exoPlayer, isScrubbing, item.itemKey, isControlsVisible, activeSubtitleSelection) {
        var lastSaveMs = 0L
        val needsPositionState = isControlsVisible || activeSubtitleSelection is ActiveSubtitleSelection.Online
        if (needsPositionState && !isScrubbing) {
            currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        }
        while (true) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (needsPositionState && !isScrubbing) {
                currentPositionMs = pos
            }
            if (isActivelyPlaying) {
                subtitleSyncEngine.updatePlaybackPosition(pos)
            }
            if (isControlsVisible && exoPlayer.duration > 0L) {
                durationMs = exoPlayer.duration
                playerBufferedFraction = (exoPlayer.bufferedPosition.toFloat() / durationMs.toFloat())
                    .coerceIn(0f, 1f)
            }
            val now = System.currentTimeMillis()
            if (now - lastSaveMs >= 5_000L && pos >= 5_000L) {
                lastSaveMs = now
                val dur = exoPlayer.duration
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    playbackPositionStore?.saveProgress(item, pos, dur)
                }
            }
            delay(
                when {
                    activeSubtitleSelection is ActiveSubtitleSelection.Online -> 100L
                    isControlsVisible -> 250L
                    else -> 1_000L
                }
            )
        }
    }

    LaunchedEffect(
        activeSubtitleSelection,
        subtitleAppearance.autoSyncSubtitles,
        autoSyncedTrackId,
        hasRestoredSavedTiming,
        fpsDriftMode
    ) {
        val onlineSelection = activeSubtitleSelection as? ActiveSubtitleSelection.Online ?: return@LaunchedEffect
        if (!subtitleAppearance.autoSyncSubtitles ||
            hasRestoredSavedTiming ||
            autoSyncedTrackId == onlineSelection.trackId ||
            onlineSelection.cues.isEmpty()
        ) {
            return@LaunchedEffect
        }
        while (activeSubtitleSelection is ActiveSubtitleSelection.Online &&
            autoSyncedTrackId != onlineSelection.trackId &&
            subtitleAppearance.autoSyncSubtitles
        ) {
            val ready = subtitleSyncEngine.recordedEmbeddedCueCount >= 6 ||
                subtitleSyncEngine.collectedSpeechDurationMs >= SubtitleSyncEngine.MIN_SPEECH_COLLECTION_MS
            if (ready) {
                runSubtitleAutoSyncNow(manual = false)
                if (autoSyncedTrackId == onlineSelection.trackId) break
            }
            delay(2_000L)
        }
    }

    // Auto-hide controls after 3.5 seconds of inactivity while playing
    LaunchedEffect(isControlsVisible, isPlaying, isLocked, showTracksSheet, isScrubbing) {
        if (isControlsVisible && isPlaying && !isLocked && !showTracksSheet && !isScrubbing) {
            delay(3_500L)
            isControlsVisible = false
        }
    }

    // Auto-clear double-tap seek indicator (750 ms after last double-tap)
    LaunchedEffect(doubleTapTick) {
        if (doubleTapTick > 0) {
            delay(750L)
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

    LaunchedEffect(brightnessHudTick) {
        if (brightnessHudTick > 0) {
            delay(1_100L)
            showBrightnessHud = false
        }
    }

    LaunchedEffect(volumeHudTick) {
        if (volumeHudTick > 0) {
            delay(1_100L)
            showVolumeHud = false
        }
    }

    val audioChoices = remember(currentTracks) {
        extractTrackChoices(currentTracks, C.TRACK_TYPE_AUDIO)
    }
    val subtitleChoices = remember(currentTracks) {
        extractTrackChoices(currentTracks, C.TRACK_TYPE_TEXT)
    }

    val showNextEpisodePill by remember(onNextEpisode) {
        androidx.compose.runtime.derivedStateOf {
            onNextEpisode != null &&
                durationMs > 0L &&
                ((durationMs - currentPositionMs) <= 60_000L ||
                    (currentPositionMs.toFloat() / durationMs.toFloat()) >= 0.92f)
        }
    }

    val isTv = remember(context) { DeviceProfile.isTelevision(context) }
    val playerFocusRequester = remember { FocusRequester() }
    val hudPlayFocus = remember { FocusRequester() }
    LaunchedEffect(isTv, isControlsVisible, showTracksSheet, isLocked) {
        if (!isTv) return@LaunchedEffect
        when {
            !isControlsVisible && !showTracksSheet -> runCatching { playerFocusRequester.requestFocus() }
            isControlsVisible && !isLocked && !showTracksSheet -> runCatching { hudPlayFocus.requestFocus() }
        }
    }

    var pendingSeekTargetMs by remember { mutableStateOf<Long?>(null) }
    var seekDebounceJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    fun triggerSeekDelta(deltaMs: Long, side: Int) {
        if (exoPlayer.playbackState == Player.STATE_READY && !exoPlayer.isCurrentMediaItemSeekable) {
            if (!cuesSeekingEnabledRef.get()) {
                val basePos = pendingSeekTargetMs ?: exoPlayer.currentPosition.coerceAtLeast(0L)
                val target = (basePos + deltaMs).coerceIn(
                    0L,
                    if (durationMs > 0L) durationMs else Long.MAX_VALUE
                )
                cuesSeekingEnabledRef.set(true)
                pendingSeekTargetMs = null
                currentPositionMs = target
                val uri = resolvedStreamUri ?: baseMediaUri
                android.util.Log.i("NyxStream", "enabling Cues for seek targetMs=$target")
                exoPlayer.setMediaItem(MediaItem.Builder().setUri(uri).build(), target)
                exoPlayer.playWhenReady = true
                exoPlayer.prepare()
                return
            }
            android.widget.Toast.makeText(
                context,
                "Seeking unavailable for this file",
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return
        }
        val basePos = pendingSeekTargetMs ?: exoPlayer.currentPosition.coerceAtLeast(0L)
        val target = (basePos + deltaMs).coerceIn(
            0L,
            if (durationMs > 0L) durationMs else Long.MAX_VALUE
        )
        pendingSeekTargetMs = target
        currentPositionMs = target
        seekDebounceJob?.cancel()
        seekDebounceJob = coroutineScope.launch {
            kotlinx.coroutines.delay(220L)
            val commitTarget = pendingSeekTargetMs ?: return@launch
            pendingSeekTargetMs = null
            android.util.Log.i(
                "NyxStream",
                "seekTo beforeMs=${exoPlayer.currentPosition.coerceAtLeast(0L)} targetMs=$commitTarget seekable=${exoPlayer.isCurrentMediaItemSeekable} dur=${exoPlayer.duration}"
            )
            exoPlayer.seekTo(commitTarget)
        }
        seekTapOffset = Offset(
            x = if (side < 0) videoStageWidthPx * 0.25f else videoStageWidthPx * 0.75f,
            y = videoStageHeightPx * 0.5f
        )
        doubleTapSeconds = if (doubleTapSide == side) doubleTapSeconds + 10 else 10
        doubleTapSide = side
        doubleTapTick++
    }

    BackHandler(enabled = showDialogueSyncPicker || showTracksSheet || playbackErrorMsg != null || softwareHevcWarningMsg != null || (isTv && isControlsVisible)) {
        when {
            showDialogueSyncPicker -> {
                showDialogueSyncPicker = false
                if (dialogueWasPlaying) exoPlayer.play()
            }
            showTracksSheet -> activeTracksTab = null
            playbackErrorMsg != null -> onBack()
            softwareHevcWarningMsg != null -> {
                softwareHevcWarningMsg = null
                hevcWarningDismissed = true
            }
            isTv && isControlsVisible -> isControlsVisible = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .focusRequester(playerFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (playbackErrorMsg != null || showTracksSheet || showDialogueSyncPicker || softwareHevcWarningMsg != null) {
                    return@onPreviewKeyEvent false
                }
                when (keyEvent.key.nativeKeyCode) {
                    android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (exoPlayer.isPlaying) {
                            exoPlayer.pause()
                        } else {
                            exoPlayer.play()
                        }
                        true
                    }
                    android.view.KeyEvent.KEYCODE_MEDIA_PLAY -> {
                        exoPlayer.play()
                        true
                    }
                    android.view.KeyEvent.KEYCODE_MEDIA_PAUSE,
                    android.view.KeyEvent.KEYCODE_MEDIA_STOP -> {
                        exoPlayer.pause()
                        true
                    }
                    android.view.KeyEvent.KEYCODE_MEDIA_NEXT -> {
                        onNextEpisode?.invoke()
                        onNextEpisode != null
                    }
                    android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                        onPreviousEpisode?.invoke()
                        onPreviousEpisode != null
                    }
                    android.view.KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        triggerSeekDelta(-10_000L, -1)
                        true
                    }
                    android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        triggerSeekDelta(10_000L, 1)
                        true
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                    android.view.KeyEvent.KEYCODE_ENTER -> {
                        if (!isControlsVisible && !showTracksSheet) {
                            if (exoPlayer.isPlaying) {
                                exoPlayer.pause()
                            } else {
                                exoPlayer.play()
                            }
                            true
                        } else {
                            false
                        }
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (!isControlsVisible && !showTracksSheet) {
                            triggerSeekDelta(-10_000L, -1)
                            true
                        } else {
                            false
                        }
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (!isControlsVisible && !showTracksSheet) {
                            triggerSeekDelta(10_000L, 1)
                            true
                        } else {
                            false
                        }
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_DOWN,
                    android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                        if (!isControlsVisible && !showTracksSheet) {
                            isControlsVisible = true
                            true
                        } else {
                            false
                        }
                    }
                    android.view.KeyEvent.KEYCODE_BACK -> {
                        when {
                            showTracksSheet -> {
                                activeTracksTab = null
                                true
                            }
                            isTv && isControlsVisible -> {
                                isControlsVisible = false
                                true
                            }
                            else -> false
                        }
                    }
                    else -> false
                }
            }
            .then(
                if (effectiveDismissY > 0.5f) {
                    Modifier.graphicsLayer {
                        val progress = (effectiveDismissY / 500f).coerceIn(0f, 0.25f)
                        translationY = effectiveDismissY
                        val scale = 1f - progress * 0.5f
                        scaleX = scale
                        scaleY = scale
                    }
                } else {
                    Modifier
                }
            )
            .onSizeChanged {
                videoStageWidthPx = it.width.coerceAtLeast(1)
                videoStageHeightPx = it.height.coerceAtLeast(1)
            }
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
            // Conflict-free swipe gestures: Brightness (left 35%), Volume (right 35%),
            // Horizontal timeline scrub, and Top-edge swipe-down dismiss
            .pointerInput(isLocked, exoPlayer, durationMs, videoStageWidthPx, videoStageHeightPx) {
                if (isLocked) return@pointerInput
                val touchSlop = viewConfiguration.touchSlop
                val dismissThresholdPx = minOf(with(density) { 96.dp.toPx() }, videoStageHeightPx * 0.22f)
                val fullscreenUpThresholdPx = with(density) { 80.dp.toPx() }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var mode = PlayerDragMode.NONE
                    var accumDx = 0f
                    var accumDy = 0f
                    var scrubStartPosMs = 0L
                    var fullscreenTriggered = false

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } >= 2) {
                                // Multi-touch pinch takes priority
                                break
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break

                            val delta = change.positionChange()
                            if (mode == PlayerDragMode.NONE) {
                                accumDx += delta.x
                                accumDy += delta.y
                                val absX = kotlin.math.abs(accumDx)
                                val absY = kotlin.math.abs(accumDy)
                                if (absX > touchSlop || absY > touchSlop) {
                                    isDraggingGesture = true
                                    isHold2xActive = false
                                    mode = when {
                                        absX > absY -> {
                                            scrubStartPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                                            PlayerDragMode.HORIZONTAL_SCRUB
                                        }
                                        accumDy > 0f && (down.position.y < videoStageHeightPx * 0.25f ||
                                            (down.position.x in (videoStageWidthPx * 0.35f)..(videoStageWidthPx * 0.65f))) -> {
                                            isDismissDragging = true
                                            dismissDragOffsetY = accumDy.coerceAtLeast(0f)
                                            PlayerDragMode.DISMISS_PULL
                                        }
                                        down.position.x < videoStageWidthPx * 0.35f -> {
                                            showBrightnessHud = true
                                            PlayerDragMode.LEFT_BRIGHTNESS
                                        }
                                        down.position.x > videoStageWidthPx * 0.65f -> {
                                            showVolumeHud = true
                                            PlayerDragMode.RIGHT_VOLUME
                                        }
                                        accumDy < 0f -> {
                                            PlayerDragMode.SWIPE_UP_FULLSCREEN
                                        }
                                        else -> PlayerDragMode.NONE
                                    }
                                    if (mode == PlayerDragMode.NONE) break
                                }
                            } else {
                                change.consume()
                                when (mode) {
                                    PlayerDragMode.HORIZONTAL_SCRUB -> {
                                        accumDx += delta.x
                                        val maxDur = if (durationMs > 0L) durationMs else Long.MAX_VALUE
                                        val deltaMs = ((accumDx / videoStageWidthPx.toFloat()) * 90_000L).toLong()
                                        val target = (scrubStartPosMs + deltaMs).coerceIn(0L, maxDur)
                                        gestureScrubTargetMs = target
                                        gestureScrubDeltaMs = target - scrubStartPosMs
                                    }
                                    PlayerDragMode.DISMISS_PULL -> {
                                        dismissDragOffsetY = (dismissDragOffsetY + delta.y).coerceAtLeast(0f)
                                    }
                                    PlayerDragMode.LEFT_BRIGHTNESS -> {
                                        val step = -delta.y / (videoStageHeightPx * 0.65f)
                                        brightnessLevel = (brightnessLevel + step).coerceIn(0.02f, 1.0f)
                                        activity?.window?.let { win ->
                                            win.attributes = win.attributes.apply {
                                                screenBrightness = brightnessLevel
                                            }
                                        }
                                        showBrightnessHud = true
                                        brightnessHudTick++
                                    }
                                    PlayerDragMode.RIGHT_VOLUME -> {
                                        val step = -delta.y / (videoStageHeightPx * 0.65f)
                                        volumeFraction = (volumeFraction + step).coerceIn(0f, 1f)
                                        val targetVol = (volumeFraction * maxMusicVolume).roundToInt()
                                            .coerceIn(0, maxMusicVolume)
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                                        showVolumeHud = true
                                        volumeHudTick++
                                    }
                                    PlayerDragMode.SWIPE_UP_FULLSCREEN -> {
                                        accumDy += delta.y
                                        if (!fullscreenTriggered && accumDy <= -fullscreenUpThresholdPx) {
                                            fullscreenTriggered = true
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            activity?.let { act ->
                                                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                                val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
                                                controller.systemBarsBehavior =
                                                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                                                controller.hide(WindowInsetsCompat.Type.systemBars())
                                            }
                                        }
                                    }
                                    PlayerDragMode.NONE -> Unit
                                }
                            }
                        }
                    } finally {
                        when (mode) {
                            PlayerDragMode.HORIZONTAL_SCRUB -> {
                                gestureScrubTargetMs?.let { target ->
                                    exoPlayer.seekTo(target)
                                    currentPositionMs = target
                                }
                                gestureScrubTargetMs = null
                            }
                            PlayerDragMode.DISMISS_PULL -> {
                                isDismissDragging = false
                                if (dismissDragOffsetY >= dismissThresholdPx) {
                                    dismissDragOffsetY = 0f
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onBack()
                                } else {
                                    dismissDragOffsetY = 0f
                                }
                            }
                            PlayerDragMode.LEFT_BRIGHTNESS -> brightnessHudTick++
                            PlayerDragMode.RIGHT_VOLUME -> volumeHudTick++
                            PlayerDragMode.SWIPE_UP_FULLSCREEN -> Unit
                            PlayerDragMode.NONE -> Unit
                        }
                        isDraggingGesture = false
                    }
                }
            }
            // Single tap toggle controls + Double-tap +/-10s seek + Press-and-hold 2x speed
            .pointerInput(isLocked, exoPlayer, durationMs) {
                detectTapGestures(
                    onPress = {
                        if (!isLocked) {
                            try {
                                val releasedEarly = withTimeoutOrNull(280L) {
                                    tryAwaitRelease()
                                }
                                if (releasedEarly == null && !isDraggingGesture) {
                                    isHold2xActive = true
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    tryAwaitRelease()
                                }
                            } finally {
                                isHold2xActive = false
                            }
                        }
                    },
                    onTap = {
                        isControlsVisible = !isControlsVisible
                    },
                    onDoubleTap = { offset ->
                        if (isLocked) return@detectTapGestures
                        val isLeft = offset.x < videoStageWidthPx * 0.42f
                        val isRight = offset.x > videoStageWidthPx * 0.58f
                        if (!isLeft && !isRight) return@detectTapGestures
                        val deltaMs = if (isLeft) -10_000L else 10_000L
                        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(
                            0L,
                            if (durationMs > 0L) durationMs else Long.MAX_VALUE
                        )
                        exoPlayer.seekTo(target)
                        currentPositionMs = target
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val side = if (isLeft) -1 else 1
                        seekTapOffset = offset
                        doubleTapSeconds = if (doubleTapSide == side) doubleTapSeconds + 10 else 10
                        doubleTapSide = side
                        doubleTapTick++
                    }
                )
            }
    ) {
        // Video Surface (zero-copy SurfaceView on TV for HW; GL YUV shader for FFmpeg SW; TextureView on mobile)
        PlayerVideoSurface(
            exoPlayer = exoPlayer,
            isTv = isTv,
            useGlSoftwareSurface = isTv && isSoftwareVideoDecoder,
            resizeMode = aspectMode.resizeMode,
            keepScreenOn = isActivelyPlaying,
            showNativeSubtitleView = false,
            modifier = Modifier.fillMaxSize()
        )

        // Unified Compose Glass Subtitle Pill (isolated from root recomposition)
        PlayerSubtitleOverlay(
            activeSubtitleSelection = activeSubtitleSelection,
            hasBitmapSubtitleCue = hasBitmapSubtitleCue,
            activeEmbeddedCueText = activeEmbeddedCueText,
            activeEmbeddedBitmapCues = activeEmbeddedBitmapCues,
            currentPositionMsProvider = { currentPositionMs },
            subtitleOffsetMs = subtitleOffsetMs,
            fpsDriftMode = fpsDriftMode,
            subtitleAppearance = subtitleAppearance,
            isControlsVisible = isControlsVisible,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        val activeOnlineCues = (activeSubtitleSelection as? ActiveSubtitleSelection.Online)?.cues.orEmpty()
        if (showDialogueSyncPicker && activeOnlineCues.isNotEmpty()) {
            TvDialogueSyncPickerOverlay(
                cues = activeOnlineCues,
                capturedMoviePosMs = dialogueCapturePosMs,
                currentOffsetMs = subtitleOffsetMs,
                fpsDriftMode = fpsDriftMode,
                onSelectCue = { cue ->
                    hasRestoredSavedTiming = true
                    autoSyncedTrackId = (activeSubtitleSelection as? ActiveSubtitleSelection.Online)?.trackId
                    val scaledCueStartMs = (cue.startMs * fpsDriftMode.multiplier).toLong()
                    val newOffsetMs = dialogueCapturePosMs - scaledCueStartMs
                    applyAndPersistTiming(newOffsetMs, fpsDriftMode)
                    val formatted = SubtitleSyncEngine.formatOffsetSeconds(newOffsetMs)
                    aspectToastText = "Synced to dialogue ($formatted)"
                    subtitleStatusMsg = "Synced to dialogue ($formatted)"
                    showDialogueSyncPicker = false
                    if (dialogueWasPlaying) exoPlayer.play()
                    runCatching { playerFocusRequester.requestFocus() }
                },
                onClose = {
                    showDialogueSyncPicker = false
                    if (dialogueWasPlaying) exoPlayer.play()
                    runCatching { playerFocusRequester.requestFocus() }
                }
            )
        }

        if (softwareHevcWarningMsg != null && playbackErrorMsg == null) {
            val dismissFocusRequester = remember { FocusRequester() }
            var dismissFocused by remember { mutableStateOf(false) }
            LaunchedEffect(softwareHevcWarningMsg) {
                kotlinx.coroutines.delay(50)
                runCatching { dismissFocusRequester.requestFocus() }
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp, start = 24.dp, end = 24.dp)
                    .background(Color(0xFF1E1E22).copy(alpha = 0.92f), RoundedCornerShape(14.dp))
                    .border(1.dp, Color(0xFFFFB74D).copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = softwareHevcWarningMsg.orEmpty(),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Surface(
                    onClick = {
                        softwareHevcWarningMsg = null
                        hevcWarningDismissed = true
                        runCatching { playerFocusRequester.requestFocus() }
                    },
                    shape = RoundedCornerShape(50),
                    color = if (dismissFocused) Color.White else Color.White.copy(alpha = 0.18f),
                    border = if (dismissFocused) androidx.compose.foundation.BorderStroke(2.dp, Color.White) else null,
                    modifier = Modifier
                        .focusRequester(dismissFocusRequester)
                        .onFocusChanged { dismissFocused = it.isFocused }
                        .focusable()
                ) {
                    Text(
                        text = "Dismiss",
                        color = if (dismissFocused) Color.Black else Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }

        if (playbackErrorMsg != null) {
            val retryFocusRequester = remember { FocusRequester() }
            var retryFocused by remember { mutableStateOf(false) }
            var backFocused by remember { mutableStateOf(false) }
            LaunchedEffect(playbackErrorMsg) {
                kotlinx.coroutines.delay(50)
                runCatching { retryFocusRequester.requestFocus() }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 32.dp)
                        .widthIn(max = 520.dp)
                        .background(Color(0xFF1E1E22).copy(alpha = 0.94f), RoundedCornerShape(18.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
                        .padding(horizontal = 28.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = playbackErrorMsg ?: "Playback error",
                        color = AppleTvColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = {
                                val resumeAt = exoPlayer.currentPosition.coerceAtLeast(0L)
                                playbackErrorMsg = null
        softwareHevcWarningMsg = null
        hevcWarningDismissed = false
                                coroutineScope.launch {
                                    isPreparingStream = true
                                    tdlibManager.wakeNetworkTransport()
                                    val freshFid = if (localCompletedUri == null) {
                                        tdlibManager.resolveActiveFileId(item, forceRefresh = true)
                                            .takeIf { it > 0 } ?: activeStreamFileId
                                    } else {
                                        activeStreamFileId
                                    }
                                    activeStreamFileId = freshFid
                                    val targetUri = localCompletedUri ?: Uri.parse("tdlib://stream/$freshFid?size=${item.fileSize}")
                                    resolvedStreamUri = targetUri
                                    isPreparingStream = false
                                    exoPlayer.setMediaItem(
                                        MediaItem.Builder().setUri(targetUri).build(),
                                        resumeAt
                                    )
                                    exoPlayer.playWhenReady = true
                                    exoPlayer.prepare()
                                }
                            },
                            shape = RoundedCornerShape(50),
                            color = if (retryFocused) Color.White else Color.White.copy(alpha = 0.85f),
                            border = if (retryFocused) androidx.compose.foundation.BorderStroke(2.dp, Color.White) else null,
                            modifier = Modifier
                                .focusRequester(retryFocusRequester)
                                .onFocusChanged { retryFocused = it.isFocused }
                                .focusable()
                                .graphicsLayer {
                                    val s = if (retryFocused) 1.08f else 1f
                                    scaleX = s
                                    scaleY = s
                                }
                        ) {
                            Text(
                                text = "Retry",
                                color = Color.Black,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp)
                            )
                        }
                        Surface(
                            onClick = onBack,
                            shape = RoundedCornerShape(50),
                            color = if (backFocused) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.12f),
                            border = androidx.compose.foundation.BorderStroke(
                                if (backFocused) 2.dp else 1.dp,
                                if (backFocused) Color.White else Color.White.copy(alpha = 0.28f)
                            ),
                            modifier = Modifier
                                .onFocusChanged { backFocused = it.isFocused }
                                .focusable()
                                .graphicsLayer {
                                    val s = if (backFocused) 1.08f else 1f
                                    scaleX = s
                                    scaleY = s
                                }
                        ) {
                            Text(
                                text = "Back",
                                color = AppleTvColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }

        if (isPreparingStream) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(AppleTvColors.Background.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        color = AppleTvColors.TextPrimary,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = "Preparing stream...",
                        color = AppleTvColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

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

        // Double-tap seek radial vignette + rotational kick & scale pulse anchored at exact touch coordinates
        val dtSide = doubleTapSide
        val tapRotation = remember { Animatable(0f) }
        val tapScale = remember { Animatable(1f) }
        val radialRadiusDp = remember { Animatable(40f) }
        var badgeSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
        LaunchedEffect(doubleTapTick) {
            if (doubleTapTick > 0 && dtSide != null) {
                launch {
                    tapRotation.snapTo(if (dtSide == -1) -28f else 28f)
                    tapRotation.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f)
                    )
                }
                launch {
                    tapScale.snapTo(1.22f)
                    tapScale.animateTo(
                        targetValue = 1.0f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f)
                    )
                }
                launch {
                    radialRadiusDp.snapTo(40f)
                    radialRadiusDp.animateTo(
                        targetValue = 170f,
                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = dtSide != null && doubleTapSeconds > 0,
            enter = fadeIn(tween(durationMillis = 140, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(durationMillis = 260, easing = FastOutSlowInEasing)),
            modifier = Modifier.fillMaxSize()
        ) {
            val badgeRadiusPx = with(density) { 44.dp.toPx() }
            val padX = with(density) { 16.dp.toPx() }
            val padY = with(density) { 24.dp.toPx() }
            val maxClampX = (videoStageWidthPx - badgeRadiusPx - padX).coerceAtLeast(badgeRadiusPx + padX)
            val maxClampY = (videoStageHeightPx - badgeRadiusPx - padY).coerceAtLeast(badgeRadiusPx + padY)
            val clampedX = seekTapOffset.x.coerceIn(badgeRadiusPx + padX, maxClampX)
            val clampedY = seekTapOffset.y.coerceIn(badgeRadiusPx + padY, maxClampY)
            val radialRadiusPx = with(density) { radialRadiusDp.value.dp.toPx() }.coerceAtLeast(1f)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.56f),
                                Color.Black.copy(alpha = 0.24f),
                                Color.Transparent
                            ),
                            center = seekTapOffset,
                            radius = radialRadiusPx
                        )
                    )
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .onSizeChanged { badgeSize = it }
                        .offset {
                            val halfW = if (badgeSize.width > 0) badgeSize.width / 2f else badgeRadiusPx
                            val halfH = if (badgeSize.height > 0) badgeSize.height / 2f else badgeRadiusPx
                            IntOffset(
                                (clampedX - halfW).roundToInt(),
                                (clampedY - halfH).roundToInt()
                            )
                        }
                ) {
                    Icon(
                        imageVector = if (dtSide == -1) Icons.Rounded.Replay10 else Icons.Rounded.Forward10,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .size(44.dp)
                            .graphicsLayer {
                                rotationZ = tapRotation.value
                                scaleX = tapScale.value
                                scaleY = tapScale.value
                            }
                    )
                    if (doubleTapSeconds > 10) {
                        Text(
                            text = if (dtSide == -1) "-${doubleTapSeconds}s" else "+${doubleTapSeconds}s",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Left Vertical Brightness Liquid Glass Capsule HUD
        AnimatedVisibility(
            visible = showBrightnessHud,
            enter = fadeIn(spring(dampingRatio = 0.82f, stiffness = 420f)),
            exit = fadeOut(spring(dampingRatio = 0.82f, stiffness = 420f)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .safeDrawingPadding()
                .padding(start = 24.dp)
        ) {
            AppleVerticalLevelCapsule(
                icon = Icons.Rounded.BrightnessHigh,
                fraction = brightnessLevel
            )
        }

        // Right Vertical Volume Liquid Glass Capsule HUD
        AnimatedVisibility(
            visible = showVolumeHud,
            enter = fadeIn(spring(dampingRatio = 0.82f, stiffness = 420f)),
            exit = fadeOut(spring(dampingRatio = 0.82f, stiffness = 420f)),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .safeDrawingPadding()
                .padding(end = 24.dp)
        ) {
            val volumeIcon = when {
                volumeFraction <= 0.01f -> Icons.AutoMirrored.Rounded.VolumeOff
                volumeFraction < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
                else -> Icons.AutoMirrored.Rounded.VolumeUp
            }
            AppleVerticalLevelCapsule(
                icon = volumeIcon,
                fraction = volumeFraction
            )
        }

        // Centered Horizontal Timeline Scrub Preview Liquid Glass Pill
        AnimatedVisibility(
            visible = gestureScrubTargetMs != null,
            enter = fadeIn(spring(dampingRatio = 0.82f, stiffness = 420f)),
            exit = fadeOut(spring(dampingRatio = 0.82f, stiffness = 420f)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            val targetMs = gestureScrubTargetMs ?: 0L
            val deltaSec = gestureScrubDeltaMs / 1000L
            val deltaPrefix = if (deltaSec >= 0) "+" else "-"
            val absDeltaSec = kotlin.math.abs(deltaSec)
            val deltaText = String.format(
                Locale.US,
                "%s%d:%02d",
                deltaPrefix,
                absDeltaSec / 60L,
                absDeltaSec % 60L
            )
            Column(
                modifier = Modifier
                    .frostedGlass(RoundedCornerShape(18.dp))
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (durationMs > 0L) {
                        "${formatDurationMs(targetMs)} / ${formatDurationMs(durationMs)}"
                    } else {
                        formatDurationMs(targetMs)
                    },
                    color = AppleTvColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                Text(
                    text = deltaText,
                    color = AppleTvColors.MetadataLight,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }

        // Press-and-hold 2x Speed Liquid Glass Pill
        AnimatedVisibility(
            visible = isHold2xActive,
            enter = fadeIn(spring(dampingRatio = 0.82f, stiffness = 420f)),
            exit = fadeOut(spring(dampingRatio = 0.82f, stiffness = 420f)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(top = 18.dp)
        ) {
            Row(
                modifier = Modifier
                    .frostedGlass(CircleShape)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = "2x Speed",
                    color = AppleTvColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = Icons.Rounded.FastForward,
                    contentDescription = null,
                    tint = AppleTvColors.TextPrimary,
                    modifier = Modifier.size(16.dp)
                )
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

        // Main Apple TV Player Controls Overlay (skip 1080p alpha FBO fade on TV for 60fps)
        val showHud = isControlsVisible && !isLocked
        val hudContent: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(horizontal = if (isTv) 36.dp else 18.dp, vertical = if (isTv) 20.dp else 14.dp)
            ) {
                // TOP BAR: Left-aligned Back Arrow + Dead-Center Title
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                ) {
                    var backFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(if (backFocused) Color(0x55FFFFFF) else Color.Transparent)
                            .border(
                                width = if (backFocused) 2.dp else 0.dp,
                                color = if (backFocused) Color.White else Color.Transparent,
                                shape = CircleShape
                            )
                            .onFocusChanged { backFocused = it.isFocused }
                            .focusable()
                            .onKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyUp &&
                                    (ev.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                                        ev.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_ENTER)
                                ) {
                                    onBack()
                                    true
                                } else false
                            }
                            .clickable(onClick = onBack),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Text(
                        text = parsedTitleInfo.second,
                        color = AppleTvColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 52.dp)
                    )
                }

                // CENTER TRANSPORT CONTROLS: Crisp white Skip -10s, Play/Pause, Skip +10s
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(52.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    var replayFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(if (replayFocused) Color(0x44FFFFFF) else Color.Transparent)
                            .border(
                                width = if (replayFocused) 2.dp else 0.dp,
                                color = if (replayFocused) Color.White else Color.Transparent,
                                shape = CircleShape
                            )
                            .onFocusChanged { replayFocused = it.isFocused }
                            .focusable()
                            .onKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyUp &&
                                    (ev.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                                        ev.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_ENTER)
                                ) {
                                    val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                    exoPlayer.seekTo(target)
                                    currentPositionMs = target
                                    true
                                } else false
                            }
                            .clickable {
                                val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                exoPlayer.seekTo(target)
                                currentPositionMs = target
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Replay10,
                            contentDescription = "Skip Back 10 Seconds",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    var playFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .focusRequester(hudPlayFocus)
                            .clip(CircleShape)
                            .background(if (playFocused) Color(0x44FFFFFF) else Color.Transparent)
                            .border(
                                width = if (playFocused) 2.dp else 0.dp,
                                color = if (playFocused) Color.White else Color.Transparent,
                                shape = CircleShape
                            )
                            .onFocusChanged { playFocused = it.isFocused }
                            .focusable()
                            .onKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyUp &&
                                    (ev.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                                        ev.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_ENTER)
                                ) {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    true
                                } else false
                            }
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
                                color = Color.White,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(40.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(56.dp)
                            )
                        }
                    }

                    var fwdFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(if (fwdFocused) Color(0x44FFFFFF) else Color.Transparent)
                            .border(
                                width = if (fwdFocused) 2.dp else 0.dp,
                                color = if (fwdFocused) Color.White else Color.Transparent,
                                shape = CircleShape
                            )
                            .onFocusChanged { fwdFocused = it.isFocused }
                            .focusable()
                            .onKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyUp &&
                                    (ev.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                                        ev.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_ENTER)
                                ) {
                                    val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(
                                        if (durationMs > 0L) durationMs else Long.MAX_VALUE
                                    )
                                    exoPlayer.seekTo(target)
                                    currentPositionMs = target
                                    true
                                } else false
                            }
                            .clickable {
                                val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(
                                    if (durationMs > 0L) durationMs else Long.MAX_VALUE
                                )
                                exoPlayer.seekTo(target)
                                currentPositionMs = target
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Forward10,
                            contentDescription = "Skip Forward 10 Seconds",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                // BOTTOM TIMELINE & ACTION BAR (Subtitles, Audio, Fullscreen on phone)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                ) {
                    if (showNextEpisodePill) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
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

                    val displayPosMs = if (isScrubbing && durationMs > 0L) {
                        (scrubFraction * durationMs).toLong()
                    } else {
                        currentPositionMs
                    }

                    Text(
                        text = "${formatDurationMs(displayPosMs)} / ${formatDurationMs(durationMs)}",
                        color = AppleTvColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        modifier = Modifier.padding(bottom = 6.dp)
                    )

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

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        var subFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (subFocused) Color(0x44FFFFFF) else Color.Transparent)
                                .border(
                                    width = if (subFocused) 2.dp else 0.dp,
                                    color = if (subFocused) Color.White else Color.Transparent,
                                    shape = CircleShape
                                )
                                .onFocusChanged { subFocused = it.isFocused }
                                .clickable { activeTracksTab = TracksSheetTab.SUBTITLES }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Subtitles,
                                contentDescription = "Subtitles",
                                tint = AppleTvColors.TextPrimary,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        var audioFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (audioFocused) Color(0x44FFFFFF) else Color.Transparent)
                                .border(
                                    width = if (audioFocused) 2.dp else 0.dp,
                                    color = if (audioFocused) Color.White else Color.Transparent,
                                    shape = CircleShape
                                )
                                .onFocusChanged { audioFocused = it.isFocused }
                                .clickable { activeTracksTab = TracksSheetTab.AUDIO }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "Audio",
                                tint = AppleTvColors.TextPrimary,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        var sleepFocused by remember { mutableStateOf(false) }
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (sleepFocused) Color(0x44FFFFFF) else Color.Transparent)
                                .border(
                                    width = if (sleepFocused) 2.dp else 0.dp,
                                    color = if (sleepFocused) Color.White else Color.Transparent,
                                    shape = CircleShape
                                )
                                .onFocusChanged { sleepFocused = it.isFocused }
                                .clickable {
                                    sleepTimerMinutes = when (sleepTimerMinutes) {
                                        0 -> 15
                                        15 -> 30
                                        30 -> 60
                                        else -> 0
                                    }
                                    aspectToastText = if (sleepTimerMinutes == 0) {
                                        "Sleep timer off"
                                    } else {
                                        "Sleep timer: ${sleepTimerMinutes}m"
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bedtime,
                                contentDescription = "Sleep Timer",
                                tint = if (sleepTimerMinutes > 0) Color(0xFF7CE8FF) else AppleTvColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            if (sleepTimerMinutes > 0) {
                                Text(
                                    text = "${sleepTimerMinutes}m",
                                    color = Color(0xFF7CE8FF),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        var infoFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (infoFocused) Color(0x44FFFFFF) else Color.Transparent)
                                .border(
                                    width = if (infoFocused) 2.dp else 0.dp,
                                    color = if (infoFocused) Color.White else Color.Transparent,
                                    shape = CircleShape
                                )
                                .onFocusChanged { infoFocused = it.isFocused }
                                .clickable { showStreamInfoOverlay = !showStreamInfoOverlay }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = "Stream Info",
                                tint = if (showStreamInfoOverlay) Color(0xFF7CE8FF) else AppleTvColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        var introFocused by remember { mutableStateOf(false) }
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (introFocused) Color(0x44FFFFFF) else Color.Transparent)
                                .border(
                                    width = if (introFocused) 2.dp else 0.dp,
                                    color = if (introFocused) Color.White else Color.Transparent,
                                    shape = CircleShape
                                )
                                .onFocusChanged { introFocused = it.isFocused }
                                .clickable {
                                    val target = (exoPlayer.currentPosition + 85_000L).let {
                                        if (durationMs > 0L) it.coerceAtMost(durationMs) else it
                                    }
                                    subtitleSyncEngine.onSeek(target)
                                    exoPlayer.seekTo(target)
                                    currentPositionMs = target
                                    aspectToastText = "Skipped +85s"
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "+85s",
                                color = AppleTvColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        var nightFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (nightFocused) Color(0x44FFFFFF) else Color.Transparent)
                                .border(
                                    width = if (nightFocused) 2.dp else 0.dp,
                                    color = if (nightFocused) Color.White else Color.Transparent,
                                    shape = CircleShape
                                )
                                .onFocusChanged { nightFocused = it.isFocused }
                                .clickable {
                                    nightModeEnabled = !nightModeEnabled
                                    aspectToastText = if (nightModeEnabled) "Night Mode ON (+9 dB)" else "Night Mode OFF"
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Hearing,
                                contentDescription = "Night Mode",
                                tint = if (nightModeEnabled) Color(0xFF7CE8FF) else AppleTvColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        var repeatFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (repeatFocused) Color(0x44FFFFFF) else Color.Transparent)
                                .border(
                                    width = if (repeatFocused) 2.dp else 0.dp,
                                    color = if (repeatFocused) Color.White else Color.Transparent,
                                    shape = CircleShape
                                )
                                .onFocusChanged { repeatFocused = it.isFocused }
                                .clickable {
                                    repeatOneEnabled = !repeatOneEnabled
                                    aspectToastText = if (repeatOneEnabled) "Repeat One ON" else "Repeat OFF"
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (repeatOneEnabled) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                contentDescription = "Repeat",
                                tint = if (repeatOneEnabled) Color(0xFF7CE8FF) else AppleTvColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        var muteFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (muteFocused) Color(0x44FFFFFF) else Color.Transparent)
                                .border(
                                    width = if (muteFocused) 2.dp else 0.dp,
                                    color = if (muteFocused) Color.White else Color.Transparent,
                                    shape = CircleShape
                                )
                                .onFocusChanged { muteFocused = it.isFocused }
                                .clickable {
                                    isMuted = !isMuted
                                    aspectToastText = if (isMuted) "Muted" else "Unmuted"
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                contentDescription = if (isMuted) "Unmute" else "Mute",
                                tint = if (isMuted) Color(0xFFFF8A80) else AppleTvColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        val supportsPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                            context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)
                        if (supportsPip) {
                            var pipFocused by remember { mutableStateOf(false) }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (pipFocused) Color(0x44FFFFFF) else Color.Transparent)
                                    .border(
                                        width = if (pipFocused) 2.dp else 0.dp,
                                        color = if (pipFocused) Color.White else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .onFocusChanged { pipFocused = it.isFocused }
                                    .clickable {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                            runCatching {
                                                activity?.enterPictureInPictureMode(
                                                    PictureInPictureParams.Builder().build()
                                                )
                                            }
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PictureInPictureAlt,
                                    contentDescription = "Picture in Picture",
                                    tint = AppleTvColors.TextPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        if (!isTv) {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        activity?.requestedOrientation = if (isLandscape) {
                                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                                        } else {
                                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isLandscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                    contentDescription = "Fullscreen",
                                    tint = AppleTvColors.TextPrimary,
                                    modifier = Modifier.size(21.dp)
                                )
                                if (isLandscape) {
                                    Text(
                                        text = "Fullscreen",
                                        color = AppleTvColors.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (isTv) {
            if (showHud && !showTracksSheet) {
                hudContent()
            }
        } else {
            AnimatedVisibility(
                visible = showHud,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(220))
            ) {
                hudContent()
            }
        }

        if (showStreamInfoOverlay) {
            val vFmt = currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }
                ?.let { if (it.length > 0) it.getTrackFormat(0) else null }
            val aFmt = currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO }
                ?.let { if (it.length > 0) it.getTrackFormat(0) else null }
            val infoLines = buildList {
                if (vFmt != null) {
                    val fps = if (vFmt.frameRate > 0f) " @ ${vFmt.frameRate.toInt()}fps" else ""
                    add("Video: ${vFmt.width}x${vFmt.height}$fps (${vFmt.sampleMimeType ?: "unknown"})")
                }
                if (aFmt != null) {
                    add("Audio: ${aFmt.channelCount}ch ${aFmt.sampleRate}Hz (${aFmt.sampleMimeType ?: "unknown"})")
                }
                add("Decoder: ${if (isSoftwareVideoDecoder) "Software (FFmpeg)" else "Hardware (MediaCodec)"}")
                add("Speed: ${playbackSpeed}x  •  Aspect: ${aspectMode.shortLabel}")
            }
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 24.dp, end = 28.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xCC14151A))
                    .border(0.75.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                infoLines.forEach { line ->
                    Text(
                        text = line,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        if (showUpNextOverlay && onNextEpisode != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = 36.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xE614151A))
                    .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Up Next in ${upNextCountdownSec}s",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    com.nyxplayer.app.ui.tv.TvFrostedPillButton(
                        label = "Play Now",
                        icon = Icons.Rounded.PlayArrow,
                        isPrimary = true,
                        onClick = {
                            showUpNextOverlay = false
                            onNextEpisode.invoke()
                        }
                    )
                    com.nyxplayer.app.ui.tv.TvFrostedPillButton(
                        label = "Cancel",
                        onClick = { showUpNextOverlay = false }
                    )
                }
            }
        }

        // Apple TV #1C1C1E Audio / Subtitles Popover Sheet (D-pad overlay on TV, ModalBottomSheet on Phone)
        val currentTab = activeTracksTab
        if (currentTab != null && isTv) {
            val tracksFirstFocus = remember(currentTab) { FocusRequester() }
            LaunchedEffect(currentTab) {
                runCatching { tracksFirstFocus.requestFocus() }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x88000000))
                    .padding(start = 36.dp, end = 36.dp, top = 16.dp, bottom = 92.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xF21C1C1E))
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                        .padding(20.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (currentTab == TracksSheetTab.AUDIO) "Audio" else "Subtitles",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        var closeFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (closeFocused) Color.White else Color(0x28FFFFFF))
                                .border(if (closeFocused) 2.dp else 0.dp, Color.White, CircleShape)
                                .onFocusChanged { closeFocused = it.isFocused }
                                .clickable { activeTracksTab = null }
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Close",
                                color = if (closeFocused) Color.Black else Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (currentTab == TracksSheetTab.SUBTITLES) {
                        Text(
                            text = "SUBTITLES (ENGLISH)",
                            color = AppleTvColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )

                        TvTrackOptionRow(
                            label = "Off",
                            selected = activeSubtitleSelection is ActiveSubtitleSelection.Off,
                            modifier = Modifier.focusRequester(tracksFirstFocus),
                            onClick = {
                                userManuallyChangedSubtitle = true
                                pendingPreferredEmbeddedLang = null
                                activeSubtitleSelection = ActiveSubtitleSelection.Off
                                activeExternalSubtitle = null
                                activeOnlineSubtitleId = null
                                hasBitmapSubtitleCue = false
                                activeEmbeddedCueText = null
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                    .build()
                                aspectToastText = "Subtitles off"
                                activeTracksTab = null
                            }
                        )

                        subtitleChoices.forEach { choice ->
                            val groupIdx = currentTracks.groups.indexOf(choice.group)
                            val embSel = activeSubtitleSelection as? ActiveSubtitleSelection.Embedded
                            val isSelected = (embSel != null && embSel.groupIndex == groupIdx && embSel.trackIndex == choice.trackIndex) ||
                                (activeSubtitleSelection is ActiveSubtitleSelection.Embedded && choice.isSelected)
                            TvTrackOptionRow(
                                label = choice.label,
                                subtitle = "Embedded in video",
                                selected = isSelected,
                                onClick = {
                                    userManuallyChangedSubtitle = true
                                    activateEmbeddedChoice(currentTracks, choice)
                                    aspectToastText = "Subtitles: ${choice.label}"
                                    activeTracksTab = null
                                }
                            )
                        }

                        val loadedExternal = activeExternalSubtitle
                        if (loadedExternal != null) {
                            val isExtSelected = (activeSubtitleSelection as? ActiveSubtitleSelection.Online)?.trackId == loadedExternal.id
                            TvTrackOptionRow(
                                label = loadedExternal.displayName,
                                subtitle = "${loadedExternal.cues.size} cues loaded",
                                selected = isExtSelected,
                                onClick = {
                                    userManuallyChangedSubtitle = true
                                    pendingPreferredEmbeddedLang = null
                                    activeSubtitleSelection = ActiveSubtitleSelection.Online(loadedExternal.id, loadedExternal.cues)
                                    enableSilentEmbeddedTextCaptureIfAvailable(currentTracks)
                                    aspectToastText = "Subtitles: ${loadedExternal.displayName}"
                                    activeTracksTab = null
                                }
                            )
                        }

                        TvTrackOptionRow(
                            label = when {
                                isSearchingSubtitles -> "Searching English subtitles..."
                                onlineSubtitles.isEmpty() -> "Search Online Subtitles (English)"
                                else -> "Refresh Online Search"
                            },
                            selected = false,
                            onClick = {
                                if (!isSearchingSubtitles) {
                                    coroutineScope.launch {
                                        isSearchingSubtitles = true
                                        subtitleStatusMsg = null
                                        subtitleRepository.searchSubtitles(item)
                                            .onSuccess { list ->
                                                onlineSubtitles = list
                                                if (list.isEmpty()) subtitleStatusMsg = "No English subtitles found online"
                                            }
                                            .onFailure { err ->
                                                subtitleStatusMsg = err.message ?: "Subtitle search failed"
                                            }
                                        isSearchingSubtitles = false
                                    }
                                }
                            }
                        )

                        onlineSubtitles.take(8).forEach { track ->
                            val isSelected = activeOnlineSubtitleId == track.id &&
                                activeSubtitleSelection is ActiveSubtitleSelection.Online
                            val isLoadingThis = downloadingOnlineTrackId == track.id
                            val detailParts = listOfNotNull(
                                track.format,
                                "HI".takeIf { track.isHearingImpaired },
                                track.releaseName.takeIf { it.isNotBlank() }
                            ).joinToString(" • ")
                            TvTrackOptionRow(
                                label = if (isLoadingThis) "Loading English subtitle..." else "English • ${track.format}",
                                subtitle = detailParts.takeIf { it.isNotBlank() },
                                selected = isSelected,
                                onClick = {
                                    if (downloadingOnlineTrackId == null) {
                                        coroutineScope.launch {
                                            downloadingOnlineTrackId = track.id
                                            subtitleStatusMsg = "Loading English subtitle..."
                                            subtitleRepository.downloadSubtitle(item, track)
                                                .onSuccess { loaded ->
                                                    userManuallyChangedSubtitle = true
                                                    pendingPreferredEmbeddedLang = null
                                                    activeExternalSubtitle = loaded
                                                    activeSubtitleSelection = ActiveSubtitleSelection.Online(loaded.id, loaded.cues)
                                                    activeOnlineSubtitleId = track.id
                                                    autoSyncedTrackId = null
                                                    hasRestoredSavedTiming = false
                                                    applyAndPersistTiming(0L, FpsDriftMode.NONE)
                                                    subtitleStatusMsg = null
                                                    enableSilentEmbeddedTextCaptureIfAvailable(currentTracks)
                                                    aspectToastText = "English subtitles loaded"
                                                    activeTracksTab = null
                                                }
                                                .onFailure { err ->
                                                    subtitleStatusMsg = err.message ?: "Failed to load subtitle"
                                                }
                                            downloadingOnlineTrackId = null
                                        }
                                    }
                                }
                            )
                        }

                        TvSubtitleTimingSection(
                            subtitleOffsetMs = subtitleOffsetMs,
                            fpsDriftMode = fpsDriftMode,
                            autoSyncSubtitles = subtitleAppearance.autoSyncSubtitles,
                            isRunningAutoSync = isRunningAutoSync,
                            hasExternalSubtitle = activeSubtitleSelection is ActiveSubtitleSelection.Online,
                            onStepOffset = { deltaMs ->
                                hasRestoredSavedTiming = true
                                applyAndPersistTiming(subtitleOffsetMs + deltaMs, fpsDriftMode)
                            },
                            onAutoSyncNow = {
                                if (activeSubtitleSelection is ActiveSubtitleSelection.Online) {
                                    coroutineScope.launch {
                                        runSubtitleAutoSyncNow(manual = true)
                                    }
                                } else {
                                    subtitleStatusMsg = "Load an external or online subtitle to auto-sync"
                                }
                            },
                            onToggleAutoSync = {
                                coroutineScope.launch {
                                    credentialsRepository?.setAutoSyncSubtitles(!subtitleAppearance.autoSyncSubtitles)
                                }
                            },
                            onCycleFpsDrift = { step ->
                                hasRestoredSavedTiming = true
                                applyAndPersistTiming(subtitleOffsetMs, fpsDriftMode.next(step))
                            },
                            onResetTiming = {
                                hasRestoredSavedTiming = true
                                autoSyncedTrackId = (activeSubtitleSelection as? ActiveSubtitleSelection.Online)?.trackId
                                applyAndPersistTiming(0L, FpsDriftMode.NONE)
                                subtitleStatusMsg = "Subtitle timing reset"
                            },
                            onOpenDialoguePicker = {
                                val onlineCues = (activeSubtitleSelection as? ActiveSubtitleSelection.Online)?.cues
                                if (!onlineCues.isNullOrEmpty()) {
                                    dialogueCapturePosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                                    dialogueWasPlaying = exoPlayer.isPlaying
                                    exoPlayer.pause()
                                    activeTracksTab = null
                                    showDialogueSyncPicker = true
                                } else {
                                    subtitleStatusMsg = "Load an external or online subtitle first"
                                }
                            }
                        )

                        if (!subtitleStatusMsg.isNullOrBlank()) {
                            Text(
                                text = subtitleStatusMsg.orEmpty(),
                                color = AppleTvColors.MetadataLight,
                                fontSize = 12.sp
                            )
                        }
                    } else {
                        Text(
                            text = "AUDIO TRACKS",
                            color = AppleTvColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (audioChoices.isEmpty()) {
                            TvTrackOptionRow(
                                label = "Default Audio",
                                subtitle = "Only one audio stream in this video",
                                selected = true,
                                modifier = Modifier.focusRequester(tracksFirstFocus),
                                onClick = { activeTracksTab = null }
                            )
                        } else {
                            audioChoices.forEachIndexed { idx, choice ->
                                TvTrackOptionRow(
                                    label = choice.label,
                                    selected = choice.isSelected,
                                    modifier = if (idx == 0) Modifier.focusRequester(tracksFirstFocus) else Modifier,
                                    onClick = {
                                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                            .buildUpon()
                                            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                            .setOverrideForType(TrackSelectionOverride(choice.group.mediaTrackGroup, choice.trackIndex))
                                            .build()
                                        aspectToastText = "Audio: ${choice.label}"
                                        activeTracksTab = null
                                    }
                                )
                            }
                        }
                    }
                }
            }
        } else if (currentTab != null) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { activeTracksTab = null },
                sheetState = sheetState,
                containerColor = AppleTvColors.CardSurface,
                contentColor = AppleTvColors.TextPrimary,
                scrimColor = Color.Black.copy(alpha = 0.25f),
                dragHandle = null
            ) {
                AppleTvTracksSheetContent(
                    sheetTab = currentTab,
                    audioChoices = audioChoices,
                    subtitleChoices = subtitleChoices,
                    activeExternalSubtitle = activeExternalSubtitle,
                    activeSubtitleSelection = activeSubtitleSelection,
                    activeOnlineSubtitleId = activeOnlineSubtitleId,
                    downloadingOnlineTrackId = downloadingOnlineTrackId,
                    subtitleOffsetMs = subtitleOffsetMs,
                    subtitleAppearance = subtitleAppearance,
                    onlineSubtitles = onlineSubtitles,
                    isSearchingSubtitles = isSearchingSubtitles,
                    subtitleStatusMsg = subtitleStatusMsg,
                    onSelectAudio = { choice ->
                        val params = exoPlayer.trackSelectionParameters.buildUpon()
                            .setOverrideForType(
                                TrackSelectionOverride(choice.group.mediaTrackGroup, choice.trackIndex)
                            )
                            .build()
                        exoPlayer.trackSelectionParameters = params
                        activeTracksTab = null
                    },
                    onSelectSubtitle = { choice ->
                        userManuallyChangedSubtitle = true
                        pendingPreferredEmbeddedLang = null
                        if (choice == null) {
                            activeSubtitleSelection = ActiveSubtitleSelection.Off
                            pendingEmbeddedLabel = null
                            activeExternalSubtitle = null
                            activeOnlineSubtitleId = null
                            nativeSubtitleHasCues = false
                            autoSyncedTrackId = null
                            applyAndPersistTiming(0L, FpsDriftMode.NONE)
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                        } else {
                            val groupIdx = currentTracks.groups.indexOf(choice.group)
                            activeSubtitleSelection = ActiveSubtitleSelection.Embedded(
                                groupIndex = groupIdx,
                                trackIndex = choice.trackIndex,
                                label = choice.label
                            )
                            activeExternalSubtitle = null
                            activeOnlineSubtitleId = null
                            nativeSubtitleHasCues = false
                            subtitleOffsetMs = 0L
                            pendingEmbeddedLabel = null
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(
                                    TrackSelectionOverride(choice.group.mediaTrackGroup, choice.trackIndex)
                                )
                                .build()
                        }
                        activeTracksTab = null
                    },
                    onImportLocalSubtitle = {
                        openSubtitleLauncher.launch(
                            arrayOf("application/x-subrip", "text/vtt", "text/plain", "*/*")
                        )
                    },
                    onSearchOnlineSubtitles = {
                        coroutineScope.launch {
                            isSearchingSubtitles = true
                            subtitleStatusMsg = null
                            subtitleRepository.searchSubtitles(item)
                                .onSuccess { list ->
                                    onlineSubtitles = list
                                    if (list.isEmpty()) {
                                        subtitleStatusMsg = "No English subtitles found online"
                                    }
                                }
                                .onFailure { err ->
                                    subtitleStatusMsg = err.message ?: "Subtitle search failed"
                                }
                            isSearchingSubtitles = false
                        }
                    },
                    onSelectOnlineSubtitle = { track ->
                        if (downloadingOnlineTrackId == null) {
                            coroutineScope.launch {
                                downloadingOnlineTrackId = track.id
                                subtitleStatusMsg = "Downloading English subtitle..."
                                subtitleRepository.downloadSubtitle(item, track)
                                    .onSuccess { loaded ->
                                        userManuallyChangedSubtitle = true
                                        pendingPreferredEmbeddedLang = null
                                        activeExternalSubtitle = loaded
                                        activeSubtitleSelection = ActiveSubtitleSelection.Online(loaded.id, loaded.cues)
                                        pendingEmbeddedLabel = null
                                        activeOnlineSubtitleId = track.id
                                        nativeSubtitleHasCues = false
                                        autoSyncedTrackId = null
                                        hasRestoredSavedTiming = false
                                        applyAndPersistTiming(0L, FpsDriftMode.NONE)
                                        subtitleStatusMsg = "Loaded ${loaded.displayName}"
                                        enableSilentEmbeddedTextCaptureIfAvailable(currentTracks)
                                        aspectToastText = "English subtitles loaded"
                                        activeTracksTab = null
                                    }
                                    .onFailure { err ->
                                        subtitleStatusMsg = err.message ?: "Download failed"
                                    }
                                downloadingOnlineTrackId = null
                            }
                        }
                    },
                    onAdjustSubtitleOffsetMs = { newOffset ->
                        hasRestoredSavedTiming = true
                        applyAndPersistTiming(newOffset, fpsDriftMode)
                    },
                    onSubtitleFontSizeChange = { newSize ->
                        coroutineScope.launch {
                            credentialsRepository?.setSubtitleFontSizeSp(newSize)
                        }
                    },
                    onSubtitleBgStyleChange = { newStyle ->
                        coroutineScope.launch {
                            credentialsRepository?.setSubtitleBgStyle(newStyle)
                        }
                    },
                    onSubtitleColorChange = { newColor ->
                        coroutineScope.launch {
                            credentialsRepository?.setSubtitleTextColor(newColor)
                        }
                    },
                    onSubtitleBottomPaddingChange = { newDp ->
                        coroutineScope.launch {
                            credentialsRepository?.setSubtitleBottomPaddingDp(newDp)
                        }
                    },
                    onResetSubtitleAppearance = {
                        coroutineScope.launch {
                            credentialsRepository?.resetSubtitleAppearanceDefaults()
                        }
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
    var isFocused by remember { mutableStateOf(false) }
    val trackHeight by animateDpAsState(
        targetValue = if (isScrubbing || isFocused) 10.dp else 6.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "appleScrubberHeight"
    )
    var barWidthPx by remember { mutableIntStateOf(1) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
            .onFocusChanged { state ->
                val wasFocused = isFocused
                isFocused = state.isFocused
                if (wasFocused && !state.isFocused && isScrubbing) {
                    onScrubEnd(playedFraction)
                }
            }
            .onKeyEvent { keyEvent ->
                if (durationMs <= 0L) return@onKeyEvent false
                if (keyEvent.type != KeyEventType.KeyDown) return@onKeyEvent false
                val code = keyEvent.key.nativeKeyCode
                when (code) {
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT,
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        val dir = if (code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) 1f else -1f
                        val repeat = keyEvent.nativeKeyEvent.repeatCount
                        val mult = when {
                            repeat >= 12 -> 5f
                            repeat >= 5 -> 2.5f
                            else -> 1f
                        }
                        val baseStep = (10_000f / durationMs.toFloat()).coerceIn(0.004f, 0.04f)
                        val step = (baseStep * mult).coerceAtMost(0.06f)
                        val nextFrac = (playedFraction + dir * step).coerceIn(0f, 1f)
                        if (!isScrubbing) {
                            onScrubStart(nextFrac)
                        } else {
                            onScrubMove(nextFrac)
                        }
                        true
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                    android.view.KeyEvent.KEYCODE_ENTER -> {
                        if (isScrubbing) {
                            onScrubEnd(playedFraction)
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
            .focusable()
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
        if ((isScrubbing || isFocused) && durationMs > 0L) {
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
            if (isFocused || isScrubbing) {
                drawCircle(
                    color = Color.White,
                    radius = size.height * 0.95f,
                    center = Offset(playW.coerceIn(0f, size.width), size.height / 2f)
                )
            }
        }
    }
}

@Composable
private fun AppleTvTracksSheetContent(
    sheetTab: TracksSheetTab,
    audioChoices: List<TrackChoice>,
    subtitleChoices: List<TrackChoice>,
    activeExternalSubtitle: ActiveExternalSubtitle?,
    activeSubtitleSelection: ActiveSubtitleSelection,
    activeOnlineSubtitleId: String?,
    downloadingOnlineTrackId: String?,
    subtitleOffsetMs: Long,
    subtitleAppearance: SubtitleAppearancePrefs,
    onlineSubtitles: List<OnlineSubtitleTrack>,
    isSearchingSubtitles: Boolean,
    subtitleStatusMsg: String?,
    onSelectAudio: (TrackChoice) -> Unit,
    onSelectSubtitle: (TrackChoice?) -> Unit,
    onImportLocalSubtitle: () -> Unit,
    onSearchOnlineSubtitles: () -> Unit,
    onSelectOnlineSubtitle: (OnlineSubtitleTrack) -> Unit,
    onAdjustSubtitleOffsetMs: (Long) -> Unit,
    onSubtitleFontSizeChange: (Float) -> Unit,
    onSubtitleBgStyleChange: (SubtitleBgStyle) -> Unit,
    onSubtitleColorChange: (Long) -> Unit,
    onSubtitleBottomPaddingChange: (Float) -> Unit,
    onResetSubtitleAppearance: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Text(
            text = if (sheetTab == TracksSheetTab.AUDIO) "Audio" else "Subtitles",
            style = MaterialTheme.typography.titleLarge,
            color = AppleTvColors.TextPrimary,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(16.dp))

        if (sheetTab == TracksSheetTab.AUDIO) {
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
            return@Column
        }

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
                val selectedSubtitleKey = when (activeSubtitleSelection) {
                    is ActiveSubtitleSelection.Off -> "off"
                    is ActiveSubtitleSelection.Embedded -> "emb_${activeSubtitleSelection.groupIndex}_${activeSubtitleSelection.trackIndex}"
                    is ActiveSubtitleSelection.Online -> "online_${activeSubtitleSelection.trackId}"
                }
                val noneSelected = selectedSubtitleKey == "off"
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
                    val embSelected = when (activeSubtitleSelection) {
                        is ActiveSubtitleSelection.Embedded ->
                            (activeSubtitleSelection.trackIndex == choice.trackIndex &&
                                activeSubtitleSelection.label == choice.label) || choice.isSelected
                        else -> false
                    }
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
                            fontWeight = if (embSelected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f)
                        )
                        if (embSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = AppleTvColors.TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                if (activeExternalSubtitle != null) {
                    val isOnlineSelected = selectedSubtitleKey == "online_${activeExternalSubtitle.id}"
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = activeExternalSubtitle.displayName,
                            color = AppleTvColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = if (isOnlineSelected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f)
                        )
                        if (isOnlineSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = AppleTvColors.Emerald,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        if (activeExternalSubtitle != null && activeExternalSubtitle.isSrtOrVtt) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = "SUBTITLE DELAY / SYNC",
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = { onAdjustSubtitleOffsetMs(subtitleOffsetMs - 200L) },
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "-0.2s",
                            color = AppleTvColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    val offsetSec = subtitleOffsetMs / 1000.0
                    Text(
                        text = String.format(Locale.US, "%+.1fs", offsetSec),
                        color = AppleTvColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (subtitleOffsetMs != 0L) {
                            Surface(
                                onClick = { onAdjustSubtitleOffsetMs(0L) },
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.10f)
                            ) {
                                Text(
                                    text = "Reset",
                                    color = AppleTvColors.TextSecondary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                        Surface(
                            onClick = { onAdjustSubtitleOffsetMs(subtitleOffsetMs + 200L) },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "+0.2s",
                                color = AppleTvColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        var showSubtitleStyle by remember { mutableStateOf(false) }
        val chevronRotation by animateFloatAsState(
            targetValue = if (showSubtitleStyle) 180f else 0f,
            animationSpec = tween(durationMillis = 220),
            label = "subtitleStyleChevron"
        )
        val bgLabel = when (subtitleAppearance.bgStyle) {
            SubtitleBgStyle.TRANSPARENT -> "Transparent"
            SubtitleBgStyle.FROSTED_GLASS -> "Frosted Glass"
            SubtitleBgStyle.LIQUID_GLASS -> "Liquid Glass"
            SubtitleBgStyle.SOLID_DARK -> "Solid Dark"
        }
        Surface(
            color = AppleTvColors.SecondarySurface,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showSubtitleStyle = !showSubtitleStyle }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Subtitle Style • ${subtitleAppearance.fontSizeSp.toInt()}sp • $bgLabel",
                        color = AppleTvColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (showSubtitleStyle) "Collapse" else "Expand",
                        tint = AppleTvColors.TextSecondary,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = chevronRotation }
                    )
                }

                AnimatedVisibility(
                    visible = showSubtitleStyle,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        // Size Stepper + Slider (12sp..40sp)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Size",
                                    color = AppleTvColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        onClick = { onSubtitleFontSizeChange((subtitleAppearance.fontSizeSp - 2f).coerceIn(12f, 40f)) },
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = "-",
                                            color = AppleTvColors.TextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                        )
                                    }
                                    Text(
                                        text = "${subtitleAppearance.fontSizeSp.toInt()}sp",
                                        color = AppleTvColors.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                    Surface(
                                        onClick = { onSubtitleFontSizeChange((subtitleAppearance.fontSizeSp + 2f).coerceIn(12f, 40f)) },
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = "+",
                                            color = AppleTvColors.TextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                            Slider(
                                value = subtitleAppearance.fontSizeSp,
                                onValueChange = onSubtitleFontSizeChange,
                                valueRange = 12f..40f,
                                colors = SliderDefaults.colors(
                                    thumbColor = AppleTvColors.TextPrimary,
                                    activeTrackColor = AppleTvColors.CyanAccent,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                                )
                            )
                        }

                        // Background (Transparent / Frosted Glass / Liquid Glass / Solid Dark)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Background",
                                color = AppleTvColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    "Transparent" to SubtitleBgStyle.TRANSPARENT,
                                    "Frosted" to SubtitleBgStyle.FROSTED_GLASS,
                                    "Liquid" to SubtitleBgStyle.LIQUID_GLASS,
                                    "Dark" to SubtitleBgStyle.SOLID_DARK
                                ).forEach { (label, styleVal) ->
                                    val selected = subtitleAppearance.bgStyle == styleVal
                                    Surface(
                                        onClick = { onSubtitleBgStyleChange(styleVal) },
                                        shape = CircleShape,
                                        color = if (selected) AppleTvColors.TextPrimary else Color.White.copy(alpha = 0.10f),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = label,
                                            color = if (selected) AppleTvColors.Background else AppleTvColors.TextPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Color Swatches (White, Yellow, Cyan, Green)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Color",
                                color = AppleTvColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                listOf(
                                    0xFFFFFFFFL,
                                    0xFFFFD60AL,
                                    0xFF64D2FFL,
                                    0xFF30D158L
                                ).forEach { colorArgb ->
                                    val selected = subtitleAppearance.textColor == colorArgb
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(Color(colorArgb))
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) AppleTvColors.CyanAccent else Color.White.copy(alpha = 0.25f),
                                                shape = CircleShape
                                            )
                                            .clickable { onSubtitleColorChange(colorArgb) }
                                    )
                                }
                            }
                        }

                        // Vertical Position (12dp..140dp)
                        val posDp = subtitleAppearance.bottomPaddingDp.toInt()
                        val posLabel = when {
                            posDp <= 22 -> "Low (${posDp}dp)"
                            posDp in 32..40 -> "Default (${posDp}dp)"
                            posDp >= 80 -> "High (${posDp}dp)"
                            else -> "${posDp}dp"
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Vertical Position",
                                    color = AppleTvColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        onClick = {
                                            onSubtitleBottomPaddingChange(
                                                (subtitleAppearance.bottomPaddingDp - 4f).coerceIn(12f, 140f)
                                            )
                                        },
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = "-",
                                            color = AppleTvColors.TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                    Text(
                                        text = posLabel,
                                        color = AppleTvColors.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                    Surface(
                                        onClick = {
                                            onSubtitleBottomPaddingChange(
                                                (subtitleAppearance.bottomPaddingDp + 4f).coerceIn(12f, 140f)
                                            )
                                        },
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = "+",
                                            color = AppleTvColors.TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                            Slider(
                                value = subtitleAppearance.bottomPaddingDp,
                                onValueChange = onSubtitleBottomPaddingChange,
                                valueRange = 12f..140f,
                                colors = SliderDefaults.colors(
                                    thumbColor = AppleTvColors.TextPrimary,
                                    activeTrackColor = AppleTvColors.CyanAccent,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Surface(
                                onClick = onResetSubtitleAppearance,
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.10f)
                            ) {
                                Text(
                                    text = "Reset to Default",
                                    color = AppleTvColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Import Local Subtitle + Search Online Subtitles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                onClick = onImportLocalSubtitle,
                shape = RoundedCornerShape(12.dp),
                color = AppleTvColors.SecondarySurface,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = "Import .srt / .vtt",
                    color = AppleTvColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }
            Surface(
                onClick = onSearchOnlineSubtitles,
                shape = RoundedCornerShape(12.dp),
                color = AppleTvColors.TextPrimary,
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isSearchingSubtitles) {
                        CircularProgressIndicator(
                            color = AppleTvColors.Background,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = if (isSearchingSubtitles) "Searching..." else "Search Online",
                        color = AppleTvColors.Background,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (subtitleStatusMsg != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitleStatusMsg,
                fontSize = 12.sp,
                color = AppleTvColors.TextSecondary
            )
        }

        if (onlineSubtitles.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "ONLINE SUBTITLES",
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
                    onlineSubtitles.take(20).forEachIndexed { idx, track ->
                        val isTrackSelected = activeOnlineSubtitleId == track.id &&
                            activeSubtitleSelection is ActiveSubtitleSelection.Online
                        val isTrackLoading = downloadingOnlineTrackId == track.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectOnlineSubtitle(track) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${track.langLabel} (${track.langCode.uppercase(Locale.US)})",
                                        color = AppleTvColors.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = if (isTrackSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Surface(
                                        color = Color.White.copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            text = track.format,
                                            color = AppleTvColors.TextSecondary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                    if (track.isHearingImpaired) {
                                        Surface(
                                            color = AppleTvColors.CyanAccent.copy(alpha = 0.18f),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                text = "HI",
                                                color = AppleTvColors.CyanAccent,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                                if (track.releaseName.isNotBlank()) {
                                    Text(
                                        text = track.releaseName,
                                        color = AppleTvColors.TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            when {
                                isTrackLoading -> CircularProgressIndicator(
                                    color = AppleTvColors.CyanAccent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                isTrackSelected -> Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = AppleTvColors.Emerald,
                                    modifier = Modifier.size(18.dp)
                                )
                                else -> Text(
                                    text = "Select",
                                    color = AppleTvColors.CyanAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (idx < minOf(19, onlineSubtitles.lastIndex)) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun AppleVerticalLevelCapsule(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    fraction: Float
) {
    val animatedFraction by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "appleVerticalLevel"
    )
    Column(
        modifier = Modifier
            .width(44.dp)
            .height(160.dp)
            .frostedGlass(CircleShape)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AppleTvColors.TextPrimary,
            modifier = Modifier.size(18.dp)
        )
        Canvas(
            modifier = Modifier
                .width(6.dp)
                .weight(1f)
        ) {
            val radius = CornerRadius(size.width / 2f, size.width / 2f)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.24f),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = radius
            )
            val fillH = (size.height * animatedFraction).coerceIn(0f, size.height)
            if (fillH > 0f) {
                drawRoundRect(
                    color = AppleTvColors.TextPrimary,
                    topLeft = Offset(0f, size.height - fillH),
                    size = Size(size.width, fillH),
                    cornerRadius = radius
                )
            }
        }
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

private enum class TracksSheetTab { SUBTITLES, AUDIO }

private sealed interface ActiveSubtitleSelection {
    data object Off : ActiveSubtitleSelection
    data class Embedded(val groupIndex: Int, val trackIndex: Int, val label: String) : ActiveSubtitleSelection
    data class Online(val trackId: String, val cues: List<SubtitleCue>) : ActiveSubtitleSelection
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

private fun isEnglishSubtitleFormat(format: Format): Boolean {
    val code = format.language?.trim()?.lowercase(Locale.US).orEmpty()
    val baseCode = code.substringBefore('-').substringBefore('_')
    val label = format.label?.trim()?.lowercase(Locale.US).orEmpty()
    return baseCode == "en" || baseCode == "eng" || label.contains("english")
}

private fun extractTrackChoices(tracks: Tracks, trackType: Int): List<TrackChoice> {
    val result = mutableListOf<TrackChoice>()
    var counter = 1
    for (group in tracks.groups) {
        if (group.type != trackType) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            if (trackType == C.TRACK_TYPE_TEXT) {
                if (format.id?.startsWith("online_sub_") == true || format.label?.contains("(Online)") == true) {
                    continue
                }
                if (!isEnglishSubtitleFormat(format)) {
                    continue
                }
            }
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

@AndroidxOptIn(UnstableApi::class)
@Composable
private fun PlayerVideoSurface(
    exoPlayer: ExoPlayer,
    isTv: Boolean,
    useGlSoftwareSurface: Boolean,
    resizeMode: Int,
    keepScreenOn: Boolean,
    showNativeSubtitleView: Boolean,
    modifier: Modifier = Modifier
) {
    key(useGlSoftwareSurface) {
        AndroidView(
            factory = { ctx ->
                val view = when {
                    isTv -> PlayerView(ctx)
                    useGlSoftwareSurface -> android.view.LayoutInflater.from(ctx)
                        .inflate(com.nyxplayer.app.R.layout.nyx_player_view_gl, null, false) as PlayerView
                    else -> android.view.LayoutInflater.from(ctx)
                        .inflate(com.nyxplayer.app.R.layout.nyx_player_view_texture, null, false) as PlayerView
                }
                view.apply {
                    useController = false
                    player = exoPlayer
                    this.resizeMode = resizeMode
                    this.keepScreenOn = keepScreenOn
                    subtitleView?.visibility = if (showNativeSubtitleView) {
                        android.view.View.VISIBLE
                    } else {
                        android.view.View.GONE
                    }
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
                if (view.resizeMode != resizeMode) {
                    view.resizeMode = resizeMode
                }
                if (view.keepScreenOn != keepScreenOn) {
                    view.keepScreenOn = keepScreenOn
                }
                val targetSubVisibility = if (showNativeSubtitleView) {
                    android.view.View.VISIBLE
                } else {
                    android.view.View.GONE
                }
                if (view.subtitleView?.visibility != targetSubVisibility) {
                    view.subtitleView?.visibility = targetSubVisibility
                }
            },
            onRelease = { view ->
                view.player = null
            },
            modifier = modifier
        )
    }
}

@Composable
private fun PlayerSubtitleOverlay(
    activeSubtitleSelection: ActiveSubtitleSelection,
    hasBitmapSubtitleCue: Boolean,
    activeEmbeddedCueText: String?,
    activeEmbeddedBitmapCues: List<Bitmap>,
    currentPositionMsProvider: () -> Long,
    subtitleOffsetMs: Long,
    fpsDriftMode: FpsDriftMode,
    subtitleAppearance: SubtitleAppearancePrefs,
    isControlsVisible: Boolean,
    modifier: Modifier = Modifier
) {
    val onlineSelection = activeSubtitleSelection as? ActiveSubtitleSelection.Online
    val displaySubtitleText: String? = when (activeSubtitleSelection) {
        is ActiveSubtitleSelection.Embedded -> activeEmbeddedCueText
        is ActiveSubtitleSelection.Online -> {
            SubtitleSyncEngine.findActiveCueText(
                cues = onlineSelection?.cues.orEmpty(),
                positionMs = currentPositionMsProvider(),
                offsetMs = subtitleOffsetMs,
                fpsDriftMode = fpsDriftMode
            )
        }
        is ActiveSubtitleSelection.Off -> null
    }
    val validBitmaps = if (activeSubtitleSelection is ActiveSubtitleSelection.Embedded &&
        displaySubtitleText.isNullOrBlank() &&
        hasBitmapSubtitleCue
    ) {
        activeEmbeddedBitmapCues.filter { !it.isRecycled }
    } else {
        emptyList()
    }
    if (displaySubtitleText.isNullOrBlank() && validBitmaps.isEmpty()) return

    val bgStyle = subtitleAppearance.bgStyle
    val hasBg = bgStyle != SubtitleBgStyle.TRANSPARENT
    val pillModifier = when (bgStyle) {
        SubtitleBgStyle.TRANSPARENT -> Modifier
        SubtitleBgStyle.FROSTED_GLASS -> Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF3E3E46).copy(alpha = 0.44f),
                        Color(0xFF28282E).copy(alpha = 0.52f)
                    )
                )
            )
            .background(Color.White.copy(alpha = 0.08f))
            .border(0.85.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(14.dp))
        SubtitleBgStyle.LIQUID_GLASS -> Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.26f),
                        Color(0xFF2E2E36).copy(alpha = 0.30f),
                        Color.White.copy(alpha = 0.16f)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.65f),
                        Color.White.copy(alpha = 0.15f),
                        Color.White.copy(alpha = 0.42f)
                    )
                ),
                shape = RoundedCornerShape(16.dp)
            )
        SubtitleBgStyle.SOLID_DARK -> Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.85f))
    }
    Box(
        modifier = modifier
            .padding(
                start = 24.dp,
                end = 24.dp,
                bottom = (subtitleAppearance.bottomPaddingDp + if (isControlsVisible) 72f else 0f).dp
            )
            .then(pillModifier)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        if (!displaySubtitleText.isNullOrBlank()) {
            Text(
                text = displaySubtitleText,
                color = Color(subtitleAppearance.textColor),
                fontSize = subtitleAppearance.fontSizeSp.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 6,
                softWrap = true,
                lineHeight = (subtitleAppearance.fontSizeSp * 1.28f).sp,
                style = if (!hasBg) {
                    TextStyle(
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.92f),
                            offset = Offset(1.5f, 1.5f),
                            blurRadius = 5f
                        )
                    )
                } else {
                    TextStyle.Default
                }
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                validBitmaps.forEach { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.heightIn(max = 120.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TvTrackOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) Color(0x40FFFFFF) else Color(0xFF28282C))
            .border(
                width = if (focused) 2.dp else 0.75.dp,
                color = if (focused) Color.White else Color(0x22FFFFFF),
                shape = RoundedCornerShape(10.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = AppleTvColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected",
                tint = AppleTvColors.Emerald,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun TvSubtitleTimingSection(
    subtitleOffsetMs: Long,
    fpsDriftMode: FpsDriftMode,
    autoSyncSubtitles: Boolean,
    isRunningAutoSync: Boolean,
    hasExternalSubtitle: Boolean,
    onStepOffset: (Long) -> Unit,
    onAutoSyncNow: () -> Unit,
    onToggleAutoSync: () -> Unit,
    onCycleFpsDrift: (Int) -> Unit,
    onResetTiming: () -> Unit,
    onOpenDialoguePicker: () -> Unit
) {
    Spacer(Modifier.height(6.dp))
    Text(
        text = "TIMING & SYNC",
        color = AppleTvColors.TextSecondary,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold
    )

    // D-Pad focusable offset stepper row: DPAD_LEFT (-0.1s) / DPAD_RIGHT (+0.1s) immediately
    var offsetRowFocused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (offsetRowFocused) Color(0x40FFFFFF) else Color(0xFF28282C))
            .border(
                width = if (offsetRowFocused) 2.dp else 0.75.dp,
                color = if (offsetRowFocused) Color.White else Color(0x22FFFFFF),
                shape = RoundedCornerShape(10.dp)
            )
            .onFocusChanged { offsetRowFocused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.key.nativeKeyCode) {
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                        onStepOffset(-100L)
                        true
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        onStepOffset(100L)
                        true
                    }
                    else -> false
                }
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Manual Offset",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = if (offsetRowFocused) FontWeight.SemiBold else FontWeight.Normal
            )
            Text(
                text = if (hasExternalSubtitle) "◀ -0.1s  /  +0.1s ▶ (live preview)" else "Load external/online sub to preview",
                color = AppleTvColors.TextSecondary,
                fontSize = 11.sp
            )
        }
        Text(
            text = SubtitleSyncEngine.formatOffsetSeconds(subtitleOffsetMs),
            color = if (subtitleOffsetMs == 0L) Color.White else AppleTvColors.Emerald,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }

    // Individual frosted fine/coarse step buttons (-0.5s, -0.1s, +0.1s, +0.5s)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(
            -500L to "-0.5s",
            -100L to "-0.1s",
            100L to "+0.1s",
            500L to "+0.5s"
        ).forEach { (delta, label) ->
            TvFrostedActionPill(
                label = label,
                onClick = { onStepOffset(delta) },
                modifier = Modifier.weight(1f)
            )
        }
    }

    // Auto-Sync Now + Auto-Sync Toggle row
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TvFrostedActionPill(
            label = if (isRunningAutoSync) "Syncing..." else "Auto-Sync Now",
            accent = hasExternalSubtitle,
            onClick = onAutoSyncNow,
            modifier = Modifier.weight(1f)
        )
        TvFrostedActionPill(
            label = "Auto-Sync: ${if (autoSyncSubtitles) "ON" else "OFF"}",
            onClick = onToggleAutoSync,
            modifier = Modifier.weight(1f)
        )
    }

    TvFrostedActionPill(
        label = "Sync to Dialogue (Pick Line)",
        accent = hasExternalSubtitle,
        onClick = onOpenDialoguePicker,
        modifier = Modifier.fillMaxWidth()
    )

    // FPS Drift Cycle + Reset Timing row
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        var fpsFocused by remember { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .weight(1.35f)
                .clip(RoundedCornerShape(10.dp))
                .background(if (fpsFocused) Color(0x40FFFFFF) else Color(0xFF28282C))
                .border(
                    width = if (fpsFocused) 2.dp else 0.75.dp,
                    color = if (fpsFocused) Color.White else Color(0x22FFFFFF),
                    shape = RoundedCornerShape(10.dp)
                )
                .onFocusChanged { fpsFocused = it.isFocused }
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (keyEvent.key.nativeKeyCode) {
                        android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                            onCycleFpsDrift(-1)
                            true
                        }
                        android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            onCycleFpsDrift(1)
                            true
                        }
                        else -> false
                    }
                }
                .clickable { onCycleFpsDrift(1) }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "FPS: ${fpsDriftMode.label}",
                color = if (fpsDriftMode != FpsDriftMode.NONE) AppleTvColors.Emerald else Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        TvFrostedActionPill(
            label = "Reset Timing",
            onClick = onResetTiming,
            modifier = Modifier.weight(0.95f)
        )
    }
}

@Composable
private fun TvFrostedActionPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    focused -> Color(0x48FFFFFF)
                    accent -> Color(0x2A30D158)
                    else -> Color(0xFF28282C)
                }
            )
            .border(
                width = if (focused) 2.dp else 0.75.dp,
                color = when {
                    focused -> Color.White
                    accent -> Color(0x6630D158)
                    else -> Color(0x22FFFFFF)
                },
                shape = RoundedCornerShape(10.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TvDialogueSyncPickerOverlay(
    cues: List<SubtitleCue>,
    capturedMoviePosMs: Long,
    currentOffsetMs: Long,
    fpsDriftMode: FpsDriftMode,
    onSelectCue: (SubtitleCue) -> Unit,
    onClose: () -> Unit
) {
    val estimatedSubTimeMs = ((capturedMoviePosMs - currentOffsetMs).toDouble() / fpsDriftMode.multiplier)
        .toLong()
        .coerceAtLeast(0L)

    val nearestIdx = remember(cues, estimatedSubTimeMs) {
        var bestIdx = 0
        var bestDist = Long.MAX_VALUE
        for (i in cues.indices) {
            val d = kotlin.math.abs(cues[i].startMs - estimatedSubTimeMs)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        bestIdx
    }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState(
        initialFirstVisibleItemIndex = (nearestIdx - 2).coerceAtLeast(0)
    )
    val nearestFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(50)
        runCatching { nearestFocusRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .fillMaxHeight(0.78f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF1A1B20))
                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(18.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Sync to Dialogue",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Select the spoken line at ${formatDurationMs(capturedMoviePosMs)} to align subtitles",
                        color = AppleTvColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                TvFrostedActionPill(
                    label = "Close",
                    onClick = onClose
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(
                    items = cues,
                    key = { idx, cue -> "${idx}_${cue.startMs}" }
                ) { idx, cue ->
                    var focused by remember { mutableStateOf(false) }
                    val isNearest = idx == nearestIdx
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (isNearest) Modifier.focusRequester(nearestFocusRequester) else Modifier)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    focused -> Color(0x44FFFFFF)
                                    isNearest -> Color(0x2830D158)
                                    else -> Color(0xFF25262B)
                                }
                            )
                            .border(
                                width = if (focused) 2.dp else 0.75.dp,
                                color = if (focused) Color.White else Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .onFocusChanged { focused = it.isFocused }
                            .clickable { onSelectCue(cue) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formatDurationMs(cue.startMs),
                            color = if (isNearest) AppleTvColors.Emerald else AppleTvColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = cue.text.replace('\n', ' ').trim(),
                            color = Color.White,
                            fontSize = 14.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
