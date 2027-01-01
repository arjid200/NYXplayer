package com.nyxplayer.app.ui.tv

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyxplayer.app.NyxApplication
import com.nyxplayer.app.data.UserCredentials
import com.nyxplayer.app.download.DownloadStatus
import com.nyxplayer.app.download.DownloadTaskState
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.LinearProgressIndicator
import kotlinx.coroutines.delay
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.MediaLibraryEntry
import com.nyxplayer.app.media.MovieEntry
import com.nyxplayer.app.media.SeriesFolder
import com.nyxplayer.app.player.PlaybackPositionStore
import com.nyxplayer.app.storage.LocalLibraryManager
import com.nyxplayer.app.storage.LocalMediaFile
import com.nyxplayer.app.tdlib.ConnectionState
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.ui.formatFileSize
import com.nyxplayer.app.ui.theme.AppleTvColors
import com.nyxplayer.app.ui.theme.LocalLiquidGlassEnabled
import com.nyxplayer.app.ui.theme.liquidGlass
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.flow.MutableStateFlow

@Composable
fun TvMainScreen(
    mediaItems: List<ForwardedMediaItem>,
    localFiles: List<LocalMediaFile>,
    downloads: Map<String, DownloadTaskState>,
    connectionState: ConnectionState,
    credentials: UserCredentials?,
    onStartOrResumeDownload: (ForwardedMediaItem) -> Unit,
    onPauseDownload: (String) -> Unit,
    onRemoveCatalogItems: (List<ForwardedMediaItem>, Boolean) -> Unit,
    onDeleteLocalFile: (Uri, String, ForwardedMediaItem?) -> Unit,
    onPlayMedia: (ForwardedMediaItem) -> Unit,
    onPlayLocalFile: (LocalMediaFile) -> Unit,
    onOpenSettings: () -> Unit,
    onEditKeys: () -> Unit,
    onRefreshAllMetadata: () -> Unit,
    onResetDatabase: () -> Unit,
    onReconnectTelegram: () -> Unit = {},
    onRescanLocalLibrary: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var currentTab by rememberSaveable { mutableStateOf(TvTab.HOME) }
    var focusedTab by rememberSaveable { mutableStateOf(TvTab.HOME) }
    var selectedDetailKey by rememberSaveable { mutableStateOf<String?>(null) }

    val searchTabFocus = remember { FocusRequester() }
    val homeTabFocus = remember { FocusRequester() }
    val moviesTabFocus = remember { FocusRequester() }
    val tvShowsTabFocus = remember { FocusRequester() }
    val libraryTabFocus = remember { FocusRequester() }
    val settingsTabFocus = remember { FocusRequester() }

    val heroPlayFocus = remember { FocusRequester() }
    val searchFieldFocus = remember { FocusRequester() }
    val moviesFirstFocus = remember { FocusRequester() }
    val tvShowsFirstFocus = remember { FocusRequester() }
    val libraryFirstFocus = remember { FocusRequester() }
    val settingsFirstFocus = remember { FocusRequester() }

    val tabFocusRequesters = remember {
        mapOf(
            TvTab.SEARCH to searchTabFocus,
            TvTab.HOME to homeTabFocus,
            TvTab.MOVIES to moviesTabFocus,
            TvTab.TV_SHOWS to tvShowsTabFocus,
            TvTab.LIBRARY to libraryTabFocus,
            TvTab.SETTINGS to settingsTabFocus
        )
    }

    val groupedLibrary = remember(mediaItems) {
        MediaGroupingEngine.groupMedia(mediaItems)
    }

    val credentialsRepository = remember(context) {
        (context.applicationContext as? NyxApplication)?.credentialsRepository
    }
    val favoriteKeys by (credentialsRepository?.favoriteKeysFlow
        ?: remember { MutableStateFlow(emptySet()) })
        .collectAsStateWithLifecycle(initialValue = emptySet())
    val watchedKeys by (credentialsRepository?.watchedKeysFlow
        ?: remember { MutableStateFlow(emptySet()) })
        .collectAsStateWithLifecycle(initialValue = emptySet())

    val playbackPositionStore = remember(context) {
        (context.applicationContext as? NyxApplication)?.playbackPositionStore
    }
    val playbackProgressMap by (playbackPositionStore?.progressMap
        ?: remember { MutableStateFlow(emptyMap()) })
        .collectAsStateWithLifecycle()

    val continueWatchingItems = remember(mediaItems, playbackProgressMap) {
        mediaItems.mapNotNull { item ->
            val key = PlaybackPositionStore.keyFor(item)
            val progress = playbackProgressMap[key]
            if (PlaybackPositionStore.isEligibleForContinueWatching(progress) && progress != null) {
                item to progress
            } else {
                null
            }
        }.sortedByDescending { it.second.updatedAtMs }
    }

    val selectedEntry = remember(selectedDetailKey, groupedLibrary) {
        val key = selectedDetailKey ?: return@remember null
        groupedLibrary.allEntries.firstOrNull { entry ->
            when (entry) {
                is MovieEntry -> "m_${entry.item.itemKey}" == key
                is SeriesFolder -> "s_${entry.seriesTitle}" == key
            }
        }
    }

    fun entryKey(entry: MediaLibraryEntry): String = when (entry) {
        is MovieEntry -> "m_${entry.item.itemKey}"
        is SeriesFolder -> "s_${entry.seriesTitle}"
    }

    val homeScrollState = androidx.compose.foundation.rememberScrollState()
    val tvScope = rememberCoroutineScope()
    var wasInDetail by remember { mutableStateOf(false) }
    var lastSelectedDetailKey by rememberSaveable { mutableStateOf<String?>(null) }
    var lastSelectedShelfId by rememberSaveable { mutableStateOf<String?>(null) }
    val focusMemoryRequester = remember { FocusRequester() }
    var contextMenuEntry by remember { mutableStateOf<MediaLibraryEntry?>(null) }

    LaunchedEffect(selectedEntry) {
        if (selectedEntry != null) {
            wasInDetail = true
            lastSelectedDetailKey = entryKey(selectedEntry)
        } else if (wasInDetail) {
            wasInDetail = false
            kotlinx.coroutines.delay(50)
            val restored = if (lastSelectedDetailKey != null) {
                runCatching { focusMemoryRequester.requestFocus() }.isSuccess
            } else false
            if (!restored) {
                val target = if (currentTab == TvTab.HOME) {
                    heroPlayFocus
                } else {
                    tabFocusRequesters[currentTab] ?: homeTabFocus
                }
                runCatching { target.requestFocus() }
            }
        }
    }

    LaunchedEffect(focusedTab) {
        if (focusedTab != currentTab) {
            kotlinx.coroutines.delay(85)
            if (focusedTab == TvTab.SETTINGS && credentials == null) {
                onOpenSettings()
            } else {
                currentTab = focusedTab
                if (focusedTab == TvTab.HOME) {
                    homeScrollState.scrollTo(0)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (selectedEntry == null) {
            runCatching { homeTabFocus.requestFocus() }
        }
    }

    AnimatedContent(
        targetState = selectedEntry,
        transitionSpec = {
            (fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.97f, animationSpec = tween(180, easing = FastOutSlowInEasing)))
                .togetherWith(fadeOut(tween(130, easing = FastOutSlowInEasing)))
        },
        label = "tvDetailTransition"
    ) { detailEntry ->
    if (detailEntry != null) {
        val dKey = entryKey(detailEntry)
        TvDetailScreen(
            entry = detailEntry,
            downloads = downloads,
            onBack = { selectedDetailKey = null },
            onStartOrResumeDownload = onStartOrResumeDownload,
            onPauseDownload = onPauseDownload,
            onRemoveCatalogItems = onRemoveCatalogItems,
            onPlayMedia = onPlayMedia,
            isFavorite = dKey in favoriteKeys,
            isWatched = dKey in watchedKeys,
            onToggleFavorite = {
                tvScope.launch { credentialsRepository?.toggleFavorite(dKey) }
            },
            onToggleWatched = {
                tvScope.launch { credentialsRepository?.toggleWatched(dKey) }
            }
        )
    } else {
        BackHandler(enabled = currentTab != TvTab.HOME) {
            currentTab = TvTab.HOME
            runCatching { homeTabFocus.requestFocus() }
        }

        val useLiquidGlass = LocalLiquidGlassEnabled.current
        Box(
            modifier = modifier
                .fillMaxSize()
                .then(
                    if (useLiquidGlass) {
                        Modifier.background(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFF0E1828), Color(0xFF060910), Color.Black)
                            )
                        )
                    } else {
                        Modifier.background(Color.Black)
                    }
                )
        ) {
            Crossfade(
                targetState = currentTab,
                animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
                label = "tvTabCrossfade"
            ) { tab ->
            when (tab) {
                TvTab.HOME -> {
                    TvWatchNowScreen(
                        groupedLibrary = groupedLibrary,
                        continueWatchingItems = continueWatchingItems,
                        connectionState = connectionState,
                        onOpenDetails = { entry -> selectedDetailKey = entryKey(entry) },
                        onPlayMedia = onPlayMedia,
                        primaryFocusRequester = heroPlayFocus,
                        upTabFocusRequester = homeTabFocus,
                        favoriteKeys = favoriteKeys,
                        watchedKeys = watchedKeys,
                        onReconnectTelegram = onReconnectTelegram,
                        onEntryContextMenu = { entry -> contextMenuEntry = entry },
                        focusMemoryKey = lastSelectedDetailKey,
                        focusMemoryShelfId = lastSelectedShelfId,
                        focusMemoryRequester = focusMemoryRequester,
                        onRememberShelf = { shelfId -> lastSelectedShelfId = shelfId },
                        scrollState = homeScrollState
                    )
                }
                TvTab.MOVIES -> {
                    TvPosterGridTab(
                        title = "Movies",
                        entries = groupedLibrary.movies,
                        favoriteKeys = favoriteKeys,
                        watchedKeys = watchedKeys,
                        firstItemFocusRequester = moviesFirstFocus,
                        focusMemoryKey = lastSelectedDetailKey,
                        focusMemoryRequester = focusMemoryRequester,
                        onEntryClick = { entry -> selectedDetailKey = entryKey(entry) },
                        onEntryContextMenu = { entry -> contextMenuEntry = entry }
                    )
                }
                TvTab.TV_SHOWS -> {
                    TvPosterGridTab(
                        title = "TV Shows",
                        entries = groupedLibrary.seriesFolders,
                        favoriteKeys = favoriteKeys,
                        watchedKeys = watchedKeys,
                        firstItemFocusRequester = tvShowsFirstFocus,
                        focusMemoryKey = lastSelectedDetailKey,
                        focusMemoryRequester = focusMemoryRequester,
                        onEntryClick = { entry -> selectedDetailKey = entryKey(entry) },
                        onEntryContextMenu = { entry -> contextMenuEntry = entry }
                    )
                }
                TvTab.LIBRARY -> {
                    TvLibraryTab(
                        localFiles = localFiles,
                        mediaItems = mediaItems,
                        downloads = downloads,
                        playbackProgressMap = playbackProgressMap,
                        watchedKeys = watchedKeys,
                        firstItemFocusRequester = libraryFirstFocus,
                        onPlayLocalFile = onPlayLocalFile,
                        onDeleteLocalFile = onDeleteLocalFile,
                        onStartOrResumeDownload = onStartOrResumeDownload,
                        onPauseDownload = onPauseDownload,
                        onRescanLocalLibrary = onRescanLocalLibrary
                    )
                }
                TvTab.SEARCH -> {
                    TvSearchTab(
                        entries = groupedLibrary.allEntries,
                        searchFieldFocus = searchFieldFocus,
                        onEntryClick = { entry -> selectedDetailKey = entryKey(entry) },
                        onNavigateUpToTabBar = {
                            runCatching { searchTabFocus.requestFocus() }
                        }
                    )
                }
                TvTab.SETTINGS -> {
                    val creds = credentials
                    if (creds != null) {
                        TvSettingsScreen(
                            credentials = creds,
                            connectionState = connectionState,
                            onBack = {
                                currentTab = TvTab.HOME
                                runCatching { homeTabFocus.requestFocus() }
                            },
                            onEditKeys = onEditKeys,
                            onRefreshAllMetadata = onRefreshAllMetadata,
                            onResetDatabase = onResetDatabase,
                            embeddedInTabs = true,
                            externalFirstFocusRequester = settingsFirstFocus
                        )
                    }
                }
            }
            }

            // Top Floating Frosted Pill Bar
            TvTopTabBar(
                currentTab = currentTab,
                onSelectTab = { tab ->
                    focusedTab = tab
                    if (tab == TvTab.SETTINGS && credentials == null) {
                        onOpenSettings()
                    } else {
                        currentTab = tab
                        if (tab == TvTab.HOME) {
                            tvScope.launch { homeScrollState.scrollTo(0) }
                        }
                    }
                },
                onTabFocused = { tab ->
                    focusedTab = tab
                },
                onMoveDownToContent = { tab ->
                    if (tab == TvTab.HOME) {
                        tvScope.launch { homeScrollState.scrollTo(0) }
                    }
                    val target = when (tab) {
                        TvTab.HOME -> if (groupedLibrary.allEntries.isNotEmpty()) heroPlayFocus else null
                        TvTab.MOVIES -> if (groupedLibrary.movies.isNotEmpty()) moviesFirstFocus else null
                        TvTab.TV_SHOWS -> if (groupedLibrary.seriesFolders.isNotEmpty()) tvShowsFirstFocus else null
                        TvTab.LIBRARY -> if (localFiles.isNotEmpty()) libraryFirstFocus else null
                        TvTab.SETTINGS -> if (credentials != null) settingsFirstFocus else null
                        TvTab.SEARCH -> searchFieldFocus
                    }
                    if (target != null) {
                        runCatching { target.requestFocus() }.isSuccess
                    } else {
                        false
                    }
                },
                tabFocusRequesters = tabFocusRequesters,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = TvMetrics.SafeVertical, start = TvMetrics.SafeHorizontal, end = TvMetrics.SafeHorizontal)
            )

            val menuTarget = contextMenuEntry
            if (menuTarget != null) {
                val mKey = entryKey(menuTarget)
                val menuTitle = when (menuTarget) {
                    is MovieEntry -> menuTarget.cleanTitle
                    is SeriesFolder -> menuTarget.seriesTitle
                }
                val playTarget = when (menuTarget) {
                    is MovieEntry -> menuTarget.item
                    is SeriesFolder -> menuTarget.seasons.firstOrNull()?.episodes?.firstOrNull()?.item
                }
                val allMenuItems = when (menuTarget) {
                    is MovieEntry -> listOf(menuTarget.item)
                    is SeriesFolder -> menuTarget.seasons.flatMap { s -> s.episodes.map { it.item } }
                }
                val menuFocus = remember { FocusRequester() }
                LaunchedEffect(menuTarget) {
                    runCatching { menuFocus.requestFocus() }
                }
                BackHandler { contextMenuEntry = null }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xB3000000))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { contextMenuEntry = null },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth(0.46f)
                            .then(
                                if (LocalLiquidGlassEnabled.current) {
                                    Modifier.liquidGlass(shape = RoundedCornerShape(18.dp))
                                } else {
                                    Modifier
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color(0xFF18191F))
                                        .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(18.dp))
                                }
                            )
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = menuTitle,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (playTarget != null) {
                            TvFrostedPillButton(
                                label = "Play",
                                icon = Icons.Rounded.PlayArrow,
                                isPrimary = true,
                                focusRequester = menuFocus,
                                onClick = {
                                    contextMenuEntry = null
                                    onPlayMedia(playTarget)
                                }
                            )
                        }
                        TvFrostedPillButton(
                            label = if (mKey in favoriteKeys) "Remove from Watchlist" else "Add to Watchlist",
                            icon = Icons.Rounded.Bookmark,
                            onClick = {
                                tvScope.launch { credentialsRepository?.toggleFavorite(mKey) }
                                contextMenuEntry = null
                            }
                        )
                        TvFrostedPillButton(
                            label = if (mKey in watchedKeys) "Mark as Unwatched" else "Mark as Watched",
                            icon = Icons.Rounded.CheckCircle,
                            onClick = {
                                tvScope.launch { credentialsRepository?.toggleWatched(mKey) }
                                contextMenuEntry = null
                            }
                        )
                        if (playTarget != null && playbackProgressMap.containsKey(PlaybackPositionStore.keyFor(playTarget))) {
                            TvFrostedPillButton(
                                label = "Remove from Continue Watching",
                                onClick = {
                                    playbackPositionStore?.clearProgress(playTarget)
                                    contextMenuEntry = null
                                }
                            )
                        }
                        TvFrostedPillButton(
                            label = "Remove from Catalog",
                            icon = Icons.Rounded.DeleteOutline,
                            onClick = {
                                onRemoveCatalogItems(allMenuItems, false)
                                contextMenuEntry = null
                            }
                        )
                    }
                }
            }
        }
    }
    }
}

private enum class TvSortOrder(val label: String) {
    RECENT("Recent"),
    TITLE("A–Z"),
    YEAR("Year")
}

private enum class TvLibraryFilter(val label: String) {
    ALL("All"),
    WATCHLIST("Watchlist"),
    UNWATCHED("Unwatched")
}

@Composable
private fun TvPosterGridTab(
    title: String,
    entries: List<MediaLibraryEntry>,
    favoriteKeys: Set<String>,
    watchedKeys: Set<String>,
    firstItemFocusRequester: FocusRequester,
    focusMemoryKey: String? = null,
    focusMemoryRequester: FocusRequester? = null,
    onEntryClick: (MediaLibraryEntry) -> Unit,
    onEntryContextMenu: (MediaLibraryEntry) -> Unit = {}
) {
    var sortOrder by rememberSaveable { mutableStateOf(TvSortOrder.RECENT) }
    var filterMode by rememberSaveable { mutableStateOf(TvLibraryFilter.ALL) }

    val displayed = remember(entries, sortOrder, filterMode, favoriteKeys, watchedKeys) {
        val yearRegex = Regex("""\b(19\d{2}|20\d{2})\b""")
        val filtered = entries.filter { entry ->
            val k = when (entry) {
                is MovieEntry -> "m_${entry.item.itemKey}"
                is SeriesFolder -> "s_${entry.seriesTitle}"
            }
            when (filterMode) {
                TvLibraryFilter.ALL -> true
                TvLibraryFilter.WATCHLIST -> k in favoriteKeys
                TvLibraryFilter.UNWATCHED -> k !in watchedKeys
            }
        }
        when (sortOrder) {
            TvSortOrder.RECENT -> filtered.sortedByDescending { it.sortTimestamp }
            TvSortOrder.TITLE -> filtered.sortedBy {
                when (it) {
                    is MovieEntry -> it.cleanTitle.lowercase()
                    is SeriesFolder -> it.seriesTitle.lowercase()
                }
            }
            TvSortOrder.YEAR -> filtered.sortedByDescending { entry ->
                val raw = when (entry) {
                    is MovieEntry -> entry.item.fileName
                    is SeriesFolder -> entry.seriesTitle
                }
                yearRegex.find(raw)?.value?.toIntOrNull() ?: 0
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = TvMetrics.TopBarHeight + TvMetrics.SafeVertical + 14.dp)
    ) {
        if (entries.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvMetrics.SafeHorizontal, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvFrostedPillButton(
                    label = "Sort: ${sortOrder.label}",
                    onClick = {
                        val vals = TvSortOrder.entries
                        sortOrder = vals[(sortOrder.ordinal + 1) % vals.size]
                    }
                )
                TvLibraryFilter.entries.forEach { mode ->
                    TvFrostedPillButton(
                        label = mode.label,
                        isPrimary = filterMode == mode,
                        onClick = { filterMode = mode }
                    )
                }
            }
        }

        if (displayed.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (entries.isEmpty()) "No $title found" else "No $title match filter",
                    color = AppleTvColors.TextSecondary,
                    fontSize = 16.sp
                )
            }
            return
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(6),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = 10.dp,
                bottom = TvMetrics.SafeVertical + 16.dp,
                start = TvMetrics.SafeHorizontal,
                end = TvMetrics.SafeHorizontal
            ),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            items(
                count = displayed.size,
                key = { index ->
                    when (val entry = displayed[index]) {
                        is MovieEntry -> "gm_${entry.item.itemKey}"
                        is SeriesFolder -> "gs_${entry.seriesTitle}"
                    }
                }
            ) { index ->
                val entry = displayed[index]
                val k = when (entry) {
                    is MovieEntry -> "m_${entry.item.itemKey}"
                    is SeriesFolder -> "s_${entry.seriesTitle}"
                }
                val label = when (entry) {
                    is MovieEntry -> entry.cleanTitle
                    is SeriesFolder -> entry.seriesTitle
                }
                val poster = when (entry) {
                    is MovieEntry -> entry.item.posterPath
                    is SeriesFolder -> entry.posterPath
                }
                val watchedPrefix = if (k in watchedKeys) "✓ " else ""
                val badge = when (entry) {
                    is SeriesFolder -> "$watchedPrefix${entry.seasons.size}S"
                    is MovieEntry -> if (k in watchedKeys) "✓" else null
                }
                val cardRequester = when {
                    focusMemoryKey != null && k == focusMemoryKey && focusMemoryRequester != null -> focusMemoryRequester
                    index == 0 -> firstItemFocusRequester
                    else -> null
                }
                TvPosterCard(
                    title = label,
                    posterPath = poster,
                    badgeText = badge,
                    focusRequester = cardRequester,
                    onClick = { onEntryClick(entry) },
                    onLongClickOrMenu = { onEntryContextMenu(entry) }
                )
            }
        }
    }
}

@Composable
private fun TvLibraryTab(
    localFiles: List<LocalMediaFile>,
    mediaItems: List<ForwardedMediaItem>,
    downloads: Map<String, DownloadTaskState>,
    playbackProgressMap: Map<String, com.nyxplayer.app.player.PlaybackProgress>,
    watchedKeys: Set<String>,
    firstItemFocusRequester: FocusRequester,
    onPlayLocalFile: (LocalMediaFile) -> Unit,
    onDeleteLocalFile: (Uri, String, ForwardedMediaItem?) -> Unit,
    onStartOrResumeDownload: (ForwardedMediaItem) -> Unit,
    onPauseDownload: (String) -> Unit,
    onRescanLocalLibrary: () -> Unit
) {
    val context = LocalContext.current
    val activeDownloads = remember(downloads, mediaItems) {
        downloads.values.filter {
            it.status is DownloadStatus.Downloading ||
                it.status is DownloadStatus.Queued ||
                it.status is DownloadStatus.Paused
        }.mapNotNull { task ->
            val item = mediaItems.firstOrNull { it.itemKey == task.itemKey }
            if (item != null) task to item else null
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = TvMetrics.TopBarHeight + TvMetrics.SafeVertical + 14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvMetrics.SafeHorizontal, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvFrostedPillButton(
                label = "Rescan Local Files",
                icon = Icons.Rounded.Refresh,
                focusRequester = if (localFiles.isEmpty() && activeDownloads.isEmpty()) firstItemFocusRequester else null,
                onClick = {
                    onRescanLocalLibrary()
                    Toast.makeText(context, "Scanning device storage...", Toast.LENGTH_SHORT).show()
                }
            )
        }
        if (localFiles.isEmpty() && activeDownloads.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No downloaded or local videos on device",
                    color = AppleTvColors.TextSecondary,
                    fontSize = 15.sp
                )
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = 8.dp,
                bottom = TvMetrics.SafeVertical + 16.dp,
                start = TvMetrics.SafeHorizontal,
                end = TvMetrics.SafeHorizontal
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (activeDownloads.isNotEmpty()) {
                items(activeDownloads.size, key = { "dl_${activeDownloads[it].first.itemKey}" }) { idx ->
                    val (task, item) = activeDownloads[idx]
                    val isDownloading = task.status is DownloadStatus.Downloading
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1A1D26))
                            .border(0.75.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = item.fileName,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${(task.progress * 100).toInt()}% • ${formatFileSize(task.downloadedBytes)} / ${formatFileSize(task.totalBytes)}",
                                color = AppleTvColors.TextSecondary,
                                fontSize = 12.sp
                            )
                            LinearProgressIndicator(
                                progress = { task.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(3.dp),
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.18f)
                            )
                        }
                        TvFrostedPillButton(
                            label = if (isDownloading) "Pause" else "Resume",
                            icon = if (isDownloading) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            focusRequester = if (idx == 0) firstItemFocusRequester else null,
                            onClick = {
                                if (isDownloading) onPauseDownload(task.itemKey) else onStartOrResumeDownload(item)
                            }
                        )
                    }
                }
            }
        items(localFiles.size, key = { localFiles[it].mediaStoreUri.toString() }) { index ->
            val local = localFiles[index]
            val linked = remember(local, mediaItems) {
                mediaItems.firstOrNull { item ->
                    LocalLibraryManager.matchesLocalFile(
                        localName = local.displayName,
                        localSize = local.sizeBytes,
                        itemName = item.fileName,
                        itemSize = item.fileSize
                    )
                }
            }
            var playFocused by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (playFocused) Color.White.copy(alpha = 0.18f) else Color(0xFF18181C))
                    .border(
                        width = if (playFocused) 2.dp else 0.75.dp,
                        color = if (playFocused) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val localProg = linked?.let { playbackProgressMap[PlaybackPositionStore.keyFor(it)] }
                val isLocalWatched = linked?.let { "m_${it.itemKey}" in watchedKeys || localProg?.completed == true } == true
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = if (isLocalWatched) "✓ ${local.displayName}" else local.displayName,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = formatFileSize(local.sizeBytes),
                        color = AppleTvColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    if (localProg != null && localProg.positionMs >= 5_000L && !localProg.completed) {
                        LinearProgressIndicator(
                            progress = { localProg.watchedFraction },
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.18f)
                        )
                    }
                }
                TvFrostedPillButton(
                    label = "Play",
                    icon = Icons.Rounded.PlayArrow,
                    isPrimary = true,
                    focusRequester = if (index == 0) firstItemFocusRequester else null,
                    onClick = { onPlayLocalFile(local) },
                    modifier = Modifier.onFocusChanged { playFocused = it.isFocused }
                )
                TvFrostedPillButton(
                    label = "Delete",
                    icon = Icons.Rounded.DeleteOutline,
                    onClick = { onDeleteLocalFile(local.mediaStoreUri, local.displayName, linked) }
                )
            }
        }
    }
    }
}

private enum class TvSearchScope(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    SERIES("TV Shows")
}

@Composable
private fun TvSearchTab(
    entries: List<MediaLibraryEntry>,
    searchFieldFocus: FocusRequester,
    onEntryClick: (MediaLibraryEntry) -> Unit,
    onNavigateUpToTabBar: () -> Unit
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var searchScope by rememberSaveable { mutableStateOf(TvSearchScope.ALL) }
    var searchFocused by remember { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                query = spoken
            }
        }
    }
    val filtered = remember(query, entries, searchScope) {
        val scoped = when (searchScope) {
            TvSearchScope.ALL -> entries
            TvSearchScope.MOVIES -> entries.filterIsInstance<MovieEntry>()
            TvSearchScope.SERIES -> entries.filterIsInstance<SeriesFolder>()
        }
        val q = query.trim()
        if (q.isBlank()) scoped.take(36)
        else scoped.filter { entry ->
            val title = when (entry) {
                is MovieEntry -> entry.cleanTitle
                is SeriesFolder -> entry.seriesTitle
            }
            title.contains(q, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                top = TvMetrics.TopBarHeight + TvMetrics.SafeVertical + 18.dp,
                start = TvMetrics.SafeHorizontal,
                end = TvMetrics.SafeHorizontal
            ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (LocalLiquidGlassEnabled.current) {
                            Modifier.liquidGlass(
                                shape = RoundedCornerShape(14.dp),
                                focused = searchFocused,
                                borderWidth = if (searchFocused) 2.dp else 1.dp
                            )
                        } else {
                            Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF1A1A1F))
                                .border(
                                    width = if (searchFocused) 2.dp else 0.75.dp,
                                    color = if (searchFocused) Color.White else Color.White.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                        }
                    )
                    .onFocusChanged { searchFocused = it.isFocused }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = AppleTvColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search movies & TV shows...",
                            color = AppleTvColors.TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                        cursorBrush = SolidColor(Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFieldFocus)
                            .onFocusChanged { st ->
                                if (st.isFocused) {
                                    keyboardController?.show()
                                }
                            }
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type == KeyEventType.KeyDown &&
                                    keyEvent.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_DPAD_UP
                                ) {
                                    keyboardController?.hide()
                                    onNavigateUpToTabBar()
                                    true
                                } else {
                                    false
                                }
                            }
                    )
                }
            }
            TvFrostedPillButton(
                label = "Voice",
                icon = Icons.Rounded.Mic,
                onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Search NyxPlayer")
                    }
                    runCatching { voiceLauncher.launch(intent) }.onFailure {
                        Toast.makeText(context, "Voice search unavailable on this device", Toast.LENGTH_SHORT).show()
                    }
                }
            )
            TvSearchScope.entries.forEach { scopeItem ->
                TvFrostedPillButton(
                    label = scopeItem.label,
                    isPrimary = searchScope == scopeItem,
                    onClick = { searchScope = scopeItem }
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(6),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = TvMetrics.SafeVertical + 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            items(
                items = filtered,
                key = { entry ->
                    when (entry) {
                        is MovieEntry -> "sm_${entry.item.itemKey}"
                        is SeriesFolder -> "ss_${entry.seriesTitle}"
                    }
                }
            ) { entry ->
                TvPosterCard(
                    title = when (entry) {
                        is MovieEntry -> entry.cleanTitle
                        is SeriesFolder -> entry.seriesTitle
                    },
                    posterPath = when (entry) {
                        is MovieEntry -> entry.item.posterPath
                        is SeriesFolder -> entry.posterPath
                    },
                    onClick = { onEntryClick(entry) }
                )
            }
        }
    }
}
