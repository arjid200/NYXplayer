package com.nyxplayer.app.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import com.nyxplayer.app.ui.theme.liquidBackdropBlur
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import com.nyxplayer.app.media.MovieEntry
import com.nyxplayer.app.media.ParsedMediaKind
import com.nyxplayer.app.media.SeriesFolder
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import com.nyxplayer.app.ui.theme.liquidGlass
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyxplayer.app.NyxApplication
import com.nyxplayer.app.download.DownloadStatus
import com.nyxplayer.app.download.DownloadTaskState
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.MediaLibraryEntry
import com.nyxplayer.app.player.PlaybackPositionStore
import com.nyxplayer.app.player.PlaybackProgress
import com.nyxplayer.app.storage.LocalLibraryManager
import com.nyxplayer.app.storage.LocalMediaFile
import com.nyxplayer.app.tdlib.ConnectionState
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.ui.theme.AppleTvColors

enum class AppleTvTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    WATCH_NOW("Home", Icons.Rounded.Home, Icons.Outlined.Home),
    MOVIES("Movies", Icons.Rounded.Movie, Icons.Outlined.Movie),
    TV_SHOWS("TV Shows", Icons.Rounded.Tv, Icons.Outlined.Tv),
    LIBRARY("Library", Icons.Rounded.VideoLibrary, Icons.Outlined.VideoLibrary),
    SEARCH("Search", Icons.Rounded.Search, Icons.Outlined.Search)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainNavigation(
    mediaItems: List<ForwardedMediaItem>,
    localFiles: List<LocalMediaFile>,
    folderLabel: String,
    downloads: Map<String, DownloadTaskState>,
    connectionState: ConnectionState,
    allowedUserId: Long,
    batteryBannerDismissed: Boolean,
    onDismissBatteryBanner: () -> Unit,
    onRescanLocalLibrary: () -> Unit,
    onStartOrResumeDownload: (ForwardedMediaItem) -> Unit,
    onPauseDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit = {},
    onEnqueueBatch: (List<ForwardedMediaItem>) -> Unit,
    onPauseQueue: () -> Unit,
    onCancelQueue: () -> Unit,
    onRefreshSeriesMetadata: (List<ForwardedMediaItem>) -> Unit = {},
    onRemoveCatalogItems: (List<ForwardedMediaItem>, Boolean) -> Unit = { _, _ -> },
    onRenameLocalFile: (Uri, String) -> Unit,
    onDeleteLocalFile: (Uri, String, ForwardedMediaItem?) -> Unit,
    onPlayMedia: (ForwardedMediaItem) -> Unit,
    onPlayLocalFile: (LocalMediaFile) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBotSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var currentTab by rememberSaveable { mutableStateOf(AppleTvTab.WATCH_NOW) }
    var selectedDetailsEntryKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedInitialSeasonNumber by rememberSaveable { mutableStateOf<Int?>(null) }
    var isSelectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedEntryKeys by rememberSaveable { mutableStateOf(setOf<String>()) }
    var showMultiDeleteSheet by remember { mutableStateOf(false) }
    var isIgnoringBattery by rememberSaveable {
        mutableStateOf(isIgnoringBatteryOptimizations(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isIgnoringBattery = isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val localByKey = remember(mediaItems, localFiles, downloads) {
        val unmatchedLocals = localFiles.filter { local ->
            val uriStr = local.mediaStoreUri.toString()
            val matchedInDownloads = downloads.values.any {
                (it.status as? DownloadStatus.Completed)?.savedLocation == uriStr
            }
            val matchedByNameSize = mediaItems.any { item ->
                LocalLibraryManager.matchesLocalFile(
                    localName = local.displayName,
                    localSize = local.sizeBytes,
                    itemName = item.fileName,
                    itemSize = item.fileSize
                )
            }
            !matchedInDownloads && !matchedByNameSize
        }
        val syntheticMap = LinkedHashMap<String, Pair<ForwardedMediaItem, LocalMediaFile>>(unmatchedLocals.size)
        unmatchedLocals.forEachIndexed { idx, local ->
            val syntheticItem = ForwardedMediaItem(
                chatId = 0L,
                messageId = -1L - idx,
                fileId = 0,
                fileName = local.displayName,
                fileSize = local.sizeBytes,
                mimeType = local.mimeType,
                senderUserId = 0L,
                receivedAtEpochSec = local.dateModifiedSec.toInt(),
                extractedFramePath = local.extractedFramePath
            )
            syntheticMap[syntheticItem.itemKey] = syntheticItem to local
        }
        syntheticMap
    }

    val allCatalogItems = remember(mediaItems, localFiles, localByKey) {
        val enrichedMedia = mediaItems.map { item ->
            if (item.extractedFramePath != null) {
                item
            } else {
                val matchedLocal = LocalLibraryManager.findMatchingLocalFile(
                    itemName = item.fileName,
                    itemSize = item.fileSize,
                    localFiles = localFiles
                )
                if (matchedLocal?.extractedFramePath != null) {
                    item.copy(extractedFramePath = matchedLocal.extractedFramePath)
                } else {
                    item
                }
            }
        }
        enrichedMedia + localByKey.values.map { it.first }
    }

    val catalogDownloads = remember(downloads, localByKey, mediaItems, localFiles) {
        val merged = downloads.toMutableMap()
        for (item in mediaItems) {
            val existingStatus = merged[item.itemKey]?.status
            if (existingStatus !is DownloadStatus.Completed) {
                val matchedLocal = LocalLibraryManager.findMatchingLocalFile(
                    itemName = item.fileName,
                    itemSize = item.fileSize,
                    localFiles = localFiles
                )
                if (matchedLocal != null) {
                    merged[item.itemKey] = DownloadTaskState(
                        itemKey = item.itemKey,
                        item = item,
                        status = DownloadStatus.Completed(matchedLocal.mediaStoreUri.toString()),
                        downloadedBytes = matchedLocal.sizeBytes,
                        totalBytes = matchedLocal.sizeBytes,
                        speedBytesPerSec = 0L
                    )
                }
            }
        }
        localByKey.forEach { (key, pair) ->
            val (item, local) = pair
            merged[key] = DownloadTaskState(
                itemKey = key,
                item = item,
                status = DownloadStatus.Completed(local.mediaStoreUri.toString()),
                downloadedBytes = local.sizeBytes,
                totalBytes = local.sizeBytes,
                speedBytesPerSec = 0L
            )
        }
        merged
    }

    val groupedLibrary = remember(allCatalogItems) {
        MediaGroupingEngine.groupMedia(allCatalogItems)
    }

    val activeDownloadTasks = remember(allCatalogItems, catalogDownloads) {
        allCatalogItems.mapNotNull { item ->
            val task = catalogDownloads[item.itemKey] ?: return@mapNotNull null
            if (task.status is DownloadStatus.Downloading ||
                task.status is DownloadStatus.Reconnecting ||
                task.status is DownloadStatus.SavingToFolder ||
                task.status is DownloadStatus.Paused ||
                task.status is DownloadStatus.FloodWait
            ) {
                item to task
            } else {
                null
            }
        }
    }

    val playbackPositionStore = remember(context) {
        (context.applicationContext as? NyxApplication)?.playbackPositionStore
    }
    val playbackProgressMap by (playbackPositionStore?.progressMap
        ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyMap()) })
        .collectAsStateWithLifecycle()

    val continueWatchingItems = remember(allCatalogItems, playbackProgressMap) {
        allCatalogItems.mapNotNull { item ->
            val key = PlaybackPositionStore.keyFor(item)
            val progress = playbackProgressMap[key]
            if (PlaybackPositionStore.isEligibleForContinueWatching(progress) && progress != null) {
                item to progress
            } else {
                null
            }
        }
            .groupBy { (item, _) ->
                when (val parsed = MediaGroupingEngine.parseFilename(item.fileName)) {
                    is ParsedMediaKind.SeriesEpisode -> "series_${parsed.seriesTitle.lowercase(java.util.Locale.US)}"
                    is ParsedMediaKind.Movie -> "movie_${PlaybackPositionStore.keyFor(item)}"
                }
            }
            .values
            .mapNotNull { group -> group.maxByOrNull { it.second.updatedAtMs } }
            .sortedByDescending { it.second.updatedAtMs }
            .take(12)
    }

    val selectedDetailsEntry: MediaLibraryEntry? = remember(selectedDetailsEntryKey, groupedLibrary) {
        val key = selectedDetailsEntryKey ?: return@remember null
        groupedLibrary.allEntries.firstOrNull { entryKey(it) == key }
    }

    val playItemSmart: (ForwardedMediaItem) -> Unit = { item ->
        val local = localByKey[item.itemKey]?.second ?: LocalLibraryManager.findMatchingLocalFile(
            itemName = item.fileName,
            itemSize = item.fileSize,
            localFiles = localFiles
        )
        if (local != null) onPlayLocalFile(local) else onPlayMedia(item)
    }

    val openDetail: (MediaLibraryEntry, Int?) -> Unit = { entry, seasonNum ->
        selectedInitialSeasonNumber = seasonNum
        selectedDetailsEntryKey = entryKey(entry)
    }

    val stateHolder = rememberSaveableStateHolder()
    val haptics = LocalHapticFeedback.current
    var isNavCondensed by remember { mutableStateOf(false) }

    val scrollMorphConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -8f && !isNavCondensed) {
                    isNavCondensed = true
                } else if (available.y > 8f && isNavCondensed) {
                    isNavCondensed = false
                }
                return Offset.Zero
            }
        }
    }

    val toggleSelection: (String) -> Unit = { key ->
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val next = if (key in selectedEntryKeys) selectedEntryKeys - key else selectedEntryKeys + key
        selectedEntryKeys = next
        if (next.isEmpty()) isSelectionMode = false
    }
    val enterSelection: (String) -> Unit = { key ->
        isSelectionMode = true
        selectedEntryKeys = selectedEntryKeys + key
    }

    if (isSelectionMode && selectedDetailsEntry == null) {
        BackHandler {
            isSelectionMode = false
            selectedEntryKeys = emptySet()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AppleTvColors.Background)
            .nestedScroll(scrollMorphConnection)
    ) {
        val navBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val bottomPad = PaddingValues(bottom = 96.dp + navBottomInset)

        AnimatedContent(
            targetState = currentTab,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val fadeSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 420f)
                fadeIn(fadeSpring) togetherWith fadeOut(fadeSpring)
            },
            label = "appleTvTabSwitch"
        ) { tab ->
            stateHolder.SaveableStateProvider(key = tab.name) {
                when (tab) {
                    AppleTvTab.WATCH_NOW -> WatchNowScreen(
                        groupedLibrary = groupedLibrary,
                        catalogDownloads = catalogDownloads,
                        activeDownloadTasks = activeDownloadTasks,
                        continueWatchingItems = continueWatchingItems,
                        connectionState = connectionState,
                        allowedUserId = allowedUserId,
                        showBatteryBanner = !isIgnoringBattery && !batteryBannerDismissed,
                        onDismissBatteryBanner = onDismissBatteryBanner,
                        onOpenSettings = onOpenSettings,
                        onOpenBotSetup = onOpenBotSetup,
                        onOpenDetail = openDetail,
                        onPlayItem = playItemSmart,
                        onStartOrResumeDownload = onStartOrResumeDownload,
                        onPauseDownload = onPauseDownload,
                        onEnqueueBatch = onEnqueueBatch,
                        bottomBarPadding = bottomPad,
                        isSelectionMode = isSelectionMode,
                        selectedEntryKeys = selectedEntryKeys,
                        onToggleSelection = toggleSelection,
                        onEnterSelection = enterSelection
                    )

                    AppleTvTab.MOVIES -> MoviesTabScreen(
                        movies = groupedLibrary.movies,
                        downloads = catalogDownloads,
                        onOpenDetail = { movie -> openDetail(movie, null) },
                        onPlayMovie = playItemSmart,
                        bottomBarPadding = bottomPad,
                        isSelectionMode = isSelectionMode,
                        selectedEntryKeys = selectedEntryKeys,
                        onToggleSelection = toggleSelection,
                        onEnterSelection = enterSelection
                    )

                    AppleTvTab.TV_SHOWS -> TvShowsTabScreen(
                        seriesFolders = groupedLibrary.seriesFolders,
                        onOpenDetail = { folder -> openDetail(folder, null) },
                        onPlaySeries = { folder ->
                            firstPlayableItem(folder)?.let(playItemSmart)
                        },
                        bottomBarPadding = bottomPad,
                        isSelectionMode = isSelectionMode,
                        selectedEntryKeys = selectedEntryKeys,
                        onToggleSelection = toggleSelection,
                        onEnterSelection = enterSelection
                    )

                    AppleTvTab.LIBRARY -> LibraryTabScreen(
                        localFiles = localFiles,
                        folderLabel = folderLabel,
                        allCatalogItems = allCatalogItems,
                        groupedLibrary = groupedLibrary,
                        downloads = catalogDownloads,
                        activeDownloadTasks = activeDownloadTasks,
                        onRescanFolder = onRescanLocalLibrary,
                        onPlayLocalFile = onPlayLocalFile,
                        onDeleteLocalFile = { local ->
                            onDeleteLocalFile(local.mediaStoreUri, local.displayName, null)
                        },
                        onPauseDownload = onPauseDownload,
                        onCancelDownload = onCancelDownload,
                        onStartOrResumeDownload = onStartOrResumeDownload,
                        onOpenDetail = openDetail,
                        bottomBarPadding = bottomPad,
                        isSelectionMode = isSelectionMode,
                        selectedEntryKeys = selectedEntryKeys,
                        onToggleSelection = toggleSelection,
                        onEnterSelection = enterSelection
                    )

                    AppleTvTab.SEARCH -> SearchTabScreen(
                        groupedLibrary = groupedLibrary,
                        downloads = catalogDownloads,
                        onOpenDetail = openDetail,
                        bottomBarPadding = bottomPad
                    )
                }
            }
        }

        // True Floating Island Bottom Navigation Bar OR Hold-to-Select Action Bar
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            if (isSelectionMode) {
                AppleTvSelectionActionBar(
                    selectedCount = selectedEntryKeys.size,
                    onCancel = {
                        isSelectionMode = false
                        selectedEntryKeys = emptySet()
                    },
                    onDeleteClick = { showMultiDeleteSheet = true }
                )
            } else {
                AppleTvFloatingBottomBar(
                    currentTab = currentTab,
                    activeDownloadsCount = activeDownloadTasks.size,
                    isCondensed = isNavCondensed,
                    onExpand = { isNavCondensed = false },
                    onSelectTab = { tab ->
                        if (tab != currentTab) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentTab = tab
                        }
                        isNavCondensed = false
                    }
                )
            }
        }

        if (showMultiDeleteSheet) {
            val selectedItems = remember(selectedEntryKeys, groupedLibrary) {
                groupedLibrary.allEntries
                    .filter { entryKey(it) in selectedEntryKeys }
                    .flatMap { entry ->
                        when (entry) {
                            is MovieEntry -> listOf(entry.item)
                            is SeriesFolder -> entry.seasons.flatMap { it.episodes }.map { it.item }
                        }
                    }
            }
            val anyHasLocalFile = remember(selectedItems, catalogDownloads, localFiles) {
                selectedItems.any { item ->
                    catalogDownloads[item.itemKey]?.status is DownloadStatus.Completed ||
                        LocalLibraryManager.findMatchingLocalFile(item.fileName, item.fileSize, localFiles) != null
                }
            }
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showMultiDeleteSheet = false },
                sheetState = sheetState,
                containerColor = AppleTvColors.CardSurface,
                contentColor = AppleTvColors.TextPrimary,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                dragHandle = null
            ) {
                AppleTvDeleteConfirmationSheetContent(
                    title = "Remove ${selectedEntryKeys.size} Selected Item${if (selectedEntryKeys.size == 1) "" else "s"}?",
                    hasLocalFiles = anyHasLocalFile,
                    onRemoveFromCatalog = {
                        showMultiDeleteSheet = false
                        onRemoveCatalogItems(selectedItems, false)
                        isSelectionMode = false
                        selectedEntryKeys = emptySet()
                    },
                    onDeleteFilesAndRemove = {
                        showMultiDeleteSheet = false
                        onRemoveCatalogItems(selectedItems, true)
                        isSelectionMode = false
                        selectedEntryKeys = emptySet()
                    },
                    onCancel = { showMultiDeleteSheet = false }
                )
            }
        }

        // Apple TV Full-Screen Detail View Overlay
        AnimatedVisibility(
            visible = selectedDetailsEntry != null,
            enter = slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 3 } +
                fadeIn(tween(200)),
            exit = slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 3 } +
                fadeOut(tween(180))
        ) {
            selectedDetailsEntry?.let { entry ->
                BackHandler {
                    selectedDetailsEntryKey = null
                    selectedInitialSeasonNumber = null
                }
                DetailScreen(
                    entry = entry,
                    folderLabel = folderLabel,
                    allowedUserId = allowedUserId,
                    downloads = catalogDownloads,
                    initialSeasonNumber = selectedInitialSeasonNumber,
                    onBack = {
                        selectedDetailsEntryKey = null
                        selectedInitialSeasonNumber = null
                    },
                    onStartOrResumeDownload = onStartOrResumeDownload,
                    onPauseDownload = onPauseDownload,
                    onEnqueueBatch = onEnqueueBatch,
                    onPauseQueue = onPauseQueue,
                    onCancelQueue = onCancelQueue,
                    onRefreshSeriesMetadata = onRefreshSeriesMetadata,
                    onRemoveCatalogItems = onRemoveCatalogItems,
                    onRenameLocalFile = onRenameLocalFile,
                    onDeleteLocalFile = onDeleteLocalFile,
                    onRescanFolder = onRescanLocalLibrary,
                    onPlayMedia = { item ->
                        selectedDetailsEntryKey = null
                        selectedInitialSeasonNumber = null
                        playItemSmart(item)
                    }
                )
            }
        }
    }
}

@Composable
private fun AppleTvFloatingBottomBar(
    currentTab: AppleTvTab,
    activeDownloadsCount: Int,
    isCondensed: Boolean,
    onExpand: () -> Unit,
    onSelectTab: (AppleTvTab) -> Unit
) {
    val mainTabs = remember {
        listOf(
            AppleTvTab.WATCH_NOW,
            AppleTvTab.MOVIES,
            AppleTvTab.TV_SHOWS,
            AppleTvTab.LIBRARY
        )
    }
    val haptics = LocalHapticFeedback.current

    val morphFraction by animateFloatAsState(
        targetValue = if (isCondensed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "navMorphFraction"
    )

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isCompactWidth = maxWidth < 360.dp
        val targetNavHeight = when {
            isCondensed -> 48.dp
            isCompactWidth -> 52.dp
            else -> 58.dp
        }
        val navHeight by animateDpAsState(
            targetValue = targetNavHeight,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
            label = "navBarHeight"
        )
        val labelFontSize = if (isCompactWidth) 9.sp else 10.sp

        val activeMainIndex = mainTabs.indexOf(currentTab)
        var barWidthPx by remember { mutableStateOf(1f) }
        var isHoldingLens by remember { mutableStateOf(false) }
        var dragLensCenterPx by remember { mutableStateOf<Float?>(null) }
        var hoveredTabIndex by remember { mutableStateOf<Int?>(null) }

        val slotWidthPx = (barWidthPx / mainTabs.size.toFloat()).coerceAtLeast(1f)
        val targetLensX = when {
            dragLensCenterPx != null -> {
                (dragLensCenterPx!! - slotWidthPx / 2f).coerceIn(0f, (barWidthPx - slotWidthPx).coerceAtLeast(0f))
            }
            activeMainIndex >= 0 -> activeMainIndex * slotWidthPx
            else -> 0f
        }
        val animatedLensX by animateFloatAsState(
            targetValue = targetLensX,
            animationSpec = spring(stiffness = 700f, dampingRatio = 0.78f),
            label = "holdSlideLensX"
        )
        val lensScale by animateFloatAsState(
            targetValue = if (isHoldingLens) 1.06f else 1f,
            animationSpec = spring(stiffness = 700f, dampingRatio = 0.78f),
            label = "holdSlideLensScale"
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Main Floating Island Pill (4 equal weight tabs + Hold-and-Slide glass lens)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(navHeight)
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .liquidGlass(CircleShape)
                )

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 6.dp)
                        .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                        .pointerInput(mainTabs, isCondensed) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                if (isCondensed) onExpand()
                                isHoldingLens = true
                                val slotW = (barWidthPx / mainTabs.size.toFloat()).coerceAtLeast(1f)
                                var lastIndex = (down.position.x / slotW).toInt().coerceIn(0, mainTabs.lastIndex)
                                dragLensCenterPx = down.position.x
                                hoveredTabIndex = lastIndex
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            change.consume()
                                            break
                                        }
                                        change.consume()
                                        dragLensCenterPx = change.position.x
                                        val idx = (change.position.x / slotW).toInt().coerceIn(0, mainTabs.lastIndex)
                                        if (idx != lastIndex) {
                                            lastIndex = idx
                                            hoveredTabIndex = idx
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                    onSelectTab(mainTabs[lastIndex])
                                } finally {
                                    isHoldingLens = false
                                    dragLensCenterPx = null
                                    hoveredTabIndex = null
                                }
                            }
                        },
                    contentAlignment = Alignment.CenterStart
                ) {
                    val slotWidthDp = this.maxWidth / mainTabs.size

                    if (activeMainIndex >= 0 || isHoldingLens) {
                        Box(
                            modifier = Modifier
                                .width(slotWidthDp)
                                .height(navHeight - 10.dp)
                                .graphicsLayer {
                                    translationX = animatedLensX
                                    scaleX = lensScale
                                    scaleY = lensScale
                                }
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = if (isHoldingLens) 0.22f else 0.18f))
                                .border(
                                    width = 0.8.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.45f),
                                            Color.White.copy(alpha = 0.12f)
                                        )
                                    ),
                                    shape = CircleShape
                                )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        mainTabs.forEachIndexed { idx, tab ->
                            val selected = if (hoveredTabIndex != null) hoveredTabIndex == idx else currentTab == tab
                            val tint = if (selected) AppleTvColors.TextPrimary else AppleTvColors.TextSecondary

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(navHeight - 10.dp)
                                    .clip(CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Box {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label,
                                            tint = tint,
                                            modifier = Modifier
                                                .size(21.dp)
                                                .graphicsLayer {
                                                    val scale = 1f - (morphFraction * 0.06f)
                                                    scaleX = scale
                                                    scaleY = scale
                                                }
                                        )
                                        if (tab == AppleTvTab.LIBRARY && activeDownloadsCount > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .offset(x = 5.dp, y = (-2).dp)
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(AppleTvColors.Emerald)
                                            )
                                        }
                                    }
                                    if (morphFraction < 0.85f) {
                                        Text(
                                            text = tab.label,
                                            fontSize = labelFontSize,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            color = tint,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.graphicsLayer {
                                                alpha = (1f - morphFraction * 1.4f).coerceIn(0f, 1f)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Right Detached Circular Search Button (always exact square CircleShape)
            val searchSelected = currentTab == AppleTvTab.SEARCH
            val searchInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .requiredSize(navHeight)
                    .size(navHeight),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .liquidGlass(
                            shape = CircleShape,
                            backgroundColor = if (searchSelected) {
                                Color.White.copy(alpha = 0.24f)
                            } else {
                                null
                            }
                        )
                        .clickable(
                            interactionSource = searchInteraction,
                            indication = null,
                            onClick = {
                                if (isCondensed) onExpand()
                                onSelectTab(AppleTvTab.SEARCH)
                            }
                        )
                )
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search",
                    tint = AppleTvColors.TextPrimary,
                    modifier = Modifier.size(23.dp)
                )
            }
        }
    }
}

@Composable
private fun AppleTvSelectionActionBar(
    selectedCount: Int,
    onCancel: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .liquidGlass(CircleShape)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Cancel",
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = AppleTvColors.TextPrimary,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onCancel)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        )
        Text(
            text = "$selectedCount Selected",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppleTvColors.TextPrimary
        )
        Button(
            onClick = onDeleteClick,
            enabled = selectedCount > 0,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = AppleTvColors.ErrorRed,
                contentColor = AppleTvColors.TextPrimary
            ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = "Delete",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
internal fun AppleTvDeleteConfirmationSheetContent(
    title: String,
    hasLocalFiles: Boolean,
    onRemoveFromCatalog: () -> Unit,
    onDeleteFilesAndRemove: () -> Unit,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = AppleTvColors.TextPrimary,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Surface(
            onClick = onRemoveFromCatalog,
            shape = RoundedCornerShape(14.dp),
            color = AppleTvColors.SecondarySurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Remove from NyxPlayer",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppleTvColors.ErrorRed,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
            )
        }
        if (hasLocalFiles) {
            Surface(
                onClick = onDeleteFilesAndRemove,
                shape = RoundedCornerShape(14.dp),
                color = AppleTvColors.ErrorRed.copy(alpha = 0.16f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Delete Downloaded File & Remove",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppleTvColors.ErrorRed,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                )
            }
        }
        Surface(
            onClick = onCancel,
            shape = RoundedCornerShape(14.dp),
            color = AppleTvColors.SecondarySurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Cancel",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = AppleTvColors.TextPrimary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
            )
        }
    }
}
