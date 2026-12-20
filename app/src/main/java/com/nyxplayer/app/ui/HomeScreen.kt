package com.nyxplayer.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import com.nyxplayer.app.storage.LocalLibraryManager
import com.nyxplayer.app.storage.LocalMediaFile
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nyxplayer.app.download.DownloadStatus
import com.nyxplayer.app.download.DownloadTaskState
import com.nyxplayer.app.download.EtaFormatter
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.MediaLibraryEntry
import com.nyxplayer.app.media.MovieEntry
import com.nyxplayer.app.media.SeriesFolder
import com.nyxplayer.app.tdlib.ConnectionState
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.ui.theme.NyxColors
import com.nyxplayer.app.ui.theme.NyxTextStyles
import java.util.Locale

private enum class CatalogFilter(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    SERIES("Series"),
    DOWNLOADING("Downloading")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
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
    onEnqueueBatch: (List<ForwardedMediaItem>) -> Unit,
    onPauseQueue: () -> Unit,
    onCancelQueue: () -> Unit,
    onDeleteCached: (ForwardedMediaItem) -> Unit,
    onRenameLocalFile: (Uri, String) -> Unit,
    onDeleteLocalFile: (Uri, String, ForwardedMediaItem?) -> Unit,
    onPlayMedia: (ForwardedMediaItem) -> Unit,
    onPlayLocalFile: (LocalMediaFile) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isIgnoringBattery by rememberSaveable {
        mutableStateOf(isIgnoringBatteryOptimizations(context))
    }
    var selectedFilter by rememberSaveable { mutableStateOf(CatalogFilter.ALL) }
    var selectedDetailsEntryKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedInitialSeasonNumber by rememberSaveable { mutableStateOf<Int?>(null) }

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

    val selectedDetailsEntry: MediaLibraryEntry? = remember(selectedDetailsEntryKey, groupedLibrary) {
        val key = selectedDetailsEntryKey ?: return@remember null
        groupedLibrary.allEntries.firstOrNull { entryKey(it) == key }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = CinemaObsidian,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = CinemaObsidian,
                    titleContentColor = CinemaTextPrimary
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "NyxPlayer",
                            fontWeight = FontWeight.Bold,
                            color = CinemaTextPrimary
                        )
                        PulsingConnectionPill(
                            connectionState = connectionState,
                            onClick = onOpenSettings
                        )
                    }
                },
                actions = {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CinemaCardBg,
                        border = BorderStroke(1.dp, CinemaHairline),
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .size(36.dp)
                    ) {
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Settings",
                                tint = CinemaTextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(CinemaObsidian)
                .padding(innerPadding)
        ) {
            if (!isIgnoringBattery && !batteryBannerDismissed) {
                BatteryOptimizationBanner(
                    onRequestIgnore = {
                        val intent = Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    },
                    onDismiss = onDismissBatteryBanner,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            if (allowedUserId <= 0L) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFF59E0B).copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .bounceClick(targetScale = 0.98f)
                        .clickable(onClick = onOpenSettings)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Bot unlocked — tap Settings to lock your Telegram User ID",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFFFBBF24),
                            maxLines = 2
                        )
                    }
                }
            }

            // Horizontal Category Filter Chips: All, Movies, Series, Downloading, Local
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CatalogFilter.entries.forEach { filter ->
                    val selected = selectedFilter == filter
                    val count = when (filter) {
                        CatalogFilter.ALL -> groupedLibrary.allEntries.size
                        CatalogFilter.MOVIES -> groupedLibrary.movies.size
                        CatalogFilter.SERIES -> groupedLibrary.seriesFolders.size
                        CatalogFilter.DOWNLOADING -> activeDownloadTasks.size
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) CinemaViolet else CinemaCardBg,
                        border = BorderStroke(
                            1.dp,
                            if (selected) CinemaViolet else CinemaHairline
                        ),
                        modifier = Modifier
                            .bounceClick(targetScale = 0.94f)
                            .clickable { selectedFilter = filter }
                    ) {
                        Text(
                            text = "${filter.label} ($count)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) Color.White else CinemaTextMuted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            if (allCatalogItems.isEmpty()) {
                EmptyCatalogState(
                    title = "Your Cinema Bot is Ready",
                    subtitle = "Forward any movie or TV series episode to your Telegram bot to populate your catalog.",
                    allowedUserId = allowedUserId,
                    onOpenSettings = onOpenSettings
                )
            } else {
                AnimatedContent(
                    targetState = selectedFilter,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                    },
                    label = "catalogFilterTransition"
                ) { activeFilter ->
                when (activeFilter) {
                    CatalogFilter.ALL -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            val heroEntry = groupedLibrary.allEntries.firstOrNull()
                            if (heroEntry != null) {
                                item(key = "hero_showcase", contentType = "hero") {
                                    FeaturedHeroCard(
                                        entry = heroEntry,
                                        downloads = catalogDownloads,
                                        onStreamNow = {
                                            val playItem = firstPlayableItem(heroEntry)
                                            if (playItem != null) {
                                                val local = localByKey[playItem.itemKey]?.second
                                                if (local != null) onPlayLocalFile(local) else onPlayMedia(playItem)
                                            }
                                        },
                                        onDownloadAll = {
                                            when (heroEntry) {
                                                is SeriesFolder -> {
                                                    val remaining = heroEntry.seasons
                                                        .flatMap { it.episodes }
                                                        .map { it.item }
                                                        .filter { catalogDownloads[it.itemKey]?.status !is DownloadStatus.Completed }
                                                    if (remaining.isNotEmpty()) {
                                                        onEnqueueBatch(remaining)
                                                    }
                                                }
                                                is MovieEntry -> {
                                                    val st = catalogDownloads[heroEntry.item.itemKey]?.status
                                                    if (st is DownloadStatus.Downloading || st is DownloadStatus.FloodWait) {
                                                        onPauseDownload(heroEntry.item.itemKey)
                                                    } else if (st !is DownloadStatus.Completed) {
                                                        onStartOrResumeDownload(heroEntry.item)
                                                    }
                                                }
                                            }
                                        },
                                        onOpenDetails = {
                                            selectedDetailsEntryKey = entryKey(heroEntry)
                                        },
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            }

                            if (activeDownloadTasks.isNotEmpty()) {
                                item(key = "rail_active", contentType = "rail") {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        RailHeader(title = "Continue Watching & Active Downloads")
                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = 16.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            items(
                                                items = activeDownloadTasks,
                                                key = { "active_${it.first.itemKey}" },
                                                contentType = { "active_poster" }
                                            ) { (item, task) ->
                                                val openItemDetails = {
                                                    val (resolvedEntry, seasonNum) =
                                                        MediaGroupingEngine.resolveEntryAndSeason(item, groupedLibrary)
                                                    selectedInitialSeasonNumber = seasonNum
                                                    selectedDetailsEntryKey = entryKey(resolvedEntry)
                                                }
                                                ActivePosterCard(
                                                    item = item,
                                                    taskState = task,
                                                    onClick = {
                                                        if (task.status is DownloadStatus.Completed) {
                                                            val local = localByKey[item.itemKey]?.second
                                                            if (local != null) onPlayLocalFile(local) else onPlayMedia(item)
                                                        } else {
                                                            openItemDetails()
                                                        }
                                                    },
                                                    onLongClick = openItemDetails,
                                                    modifier = Modifier.animateItem(
                                                        placementSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (groupedLibrary.seriesFolders.isNotEmpty()) {
                                item(key = "rail_series", contentType = "rail") {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        RailHeader(title = "TV Series")
                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = 16.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            items(
                                                items = groupedLibrary.seriesFolders,
                                                key = { "rail_series_${it.seriesTitle}" },
                                                contentType = { "series_poster" }
                                            ) { folder ->
                                                SeriesPosterCard(
                                                    folder = folder,
                                                    onClick = {
                                                        selectedDetailsEntryKey = entryKey(folder)
                                                    },
                                                    modifier = Modifier.animateItem(
                                                        placementSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (groupedLibrary.movies.isNotEmpty()) {
                                item(key = "rail_movies", contentType = "rail") {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        RailHeader(title = "Movies")
                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = 16.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            items(
                                                items = groupedLibrary.movies,
                                                key = { "rail_movie_${it.item.itemKey}" },
                                                contentType = { "movie_poster" }
                                            ) { movie ->
                                                MoviePosterCard(
                                                    movie = movie,
                                                    taskState = catalogDownloads[movie.item.itemKey],
                                                    onClick = {
                                                        selectedDetailsEntryKey = entryKey(movie)
                                                    },
                                                    modifier = Modifier.animateItem(
                                                        placementSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    CatalogFilter.MOVIES -> {
                        if (groupedLibrary.movies.isEmpty()) {
                            EmptyCatalogState(
                                title = "No Movies Found",
                                subtitle = "Forward standalone movies to your bot or switch filters.",
                                allowedUserId = 0L,
                                onOpenSettings = onOpenSettings
                            )
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(
                                    items = groupedLibrary.movies,
                                    key = { "grid_movie_${it.item.itemKey}" },
                                    contentType = { "movie_poster" }
                                ) { movie ->
                                    MoviePosterCard(
                                        movie = movie,
                                        taskState = catalogDownloads[movie.item.itemKey],
                                        onClick = {
                                            selectedDetailsEntryKey = entryKey(movie)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .animateItem(
                                                placementSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                            )
                                    )
                                }
                            }
                        }
                    }

                    CatalogFilter.SERIES -> {
                        if (groupedLibrary.seriesFolders.isEmpty()) {
                            EmptyCatalogState(
                                title = "No TV Series Found",
                                subtitle = "Forward episodic files (e.g. S01E01) to group them into series folders.",
                                allowedUserId = 0L,
                                onOpenSettings = onOpenSettings
                            )
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(
                                    items = groupedLibrary.seriesFolders,
                                    key = { "grid_series_${it.seriesTitle}" },
                                    contentType = { "series_poster" }
                                ) { folder ->
                                    SeriesPosterCard(
                                        folder = folder,
                                        onClick = {
                                            selectedDetailsEntryKey = entryKey(folder)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .animateItem(
                                                placementSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                            )
                                    )
                                }
                            }
                        }
                    }

                    CatalogFilter.DOWNLOADING -> {
                        if (activeDownloadTasks.isEmpty()) {
                            EmptyCatalogState(
                                title = "No Active Downloads",
                                subtitle = "Open any movie or episode to start a high-speed background download.",
                                allowedUserId = 0L,
                                onOpenSettings = onOpenSettings
                            )
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(
                                    items = activeDownloadTasks,
                                    key = { "grid_active_${it.first.itemKey}" },
                                    contentType = { "active_poster" }
                                ) { (item, task) ->
                                    val openItemDetails = {
                                        val (resolvedEntry, seasonNum) =
                                            MediaGroupingEngine.resolveEntryAndSeason(item, groupedLibrary)
                                        selectedInitialSeasonNumber = seasonNum
                                        selectedDetailsEntryKey = entryKey(resolvedEntry)
                                    }
                                    ActivePosterCard(
                                        item = item,
                                        taskState = task,
                                        onClick = {
                                            if (task.status is DownloadStatus.Completed) {
                                                val local = localByKey[item.itemKey]?.second
                                                if (local != null) onPlayLocalFile(local) else onPlayMedia(item)
                                            } else {
                                                openItemDetails()
                                            }
                                        },
                                        onLongClick = openItemDetails,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .animateItem(
                                                placementSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                            )
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }

    if (selectedDetailsEntry != null) {
        MediaDetailsSheet(
            entry = selectedDetailsEntry,
            folderLabel = folderLabel,
            downloads = catalogDownloads,
            initialSeasonNumber = selectedInitialSeasonNumber,
            onDismiss = {
                selectedDetailsEntryKey = null
                selectedInitialSeasonNumber = null
            },
            onStartOrResumeDownload = onStartOrResumeDownload,
            onPauseDownload = onPauseDownload,
            onEnqueueBatch = onEnqueueBatch,
            onPauseQueue = onPauseQueue,
            onCancelQueue = onCancelQueue,
            onDeleteCached = onDeleteCached,
            onRenameLocalFile = onRenameLocalFile,
            onDeleteLocalFile = onDeleteLocalFile,
            onPlayMedia = { item ->
                val local = localByKey[item.itemKey]?.second
                if (local != null) onPlayLocalFile(local) else onPlayMedia(item)
            }
        )
    }
}

private data class HeroDownloadAction(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val tint: Color,
    val isSaved: Boolean
)

@Composable
private fun FeaturedHeroCard(
    entry: MediaLibraryEntry,
    downloads: Map<String, DownloadTaskState>,
    onStreamNow: () -> Unit,
    onDownloadAll: () -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val title = when (entry) {
        is MovieEntry -> entry.cleanTitle
        is SeriesFolder -> entry.seriesTitle
    }
    val tags = remember(entry) {
        when (entry) {
            is MovieEntry -> EtaFormatter.extractTechnicalTags(entry.item.fileName) +
                formatFileSize(entry.item.fileSize)
            is SeriesFolder -> listOf(
                "SERIES",
                "${entry.seasons.size} Seasons",
                "${entry.totalEpisodes} Eps"
            )
        }
    }
    val palette = remember(title) { posterPaletteForTitle(title) }
    val artworkPath = remember(entry) {
        when (entry) {
            is MovieEntry -> MediaGroupingEngine.resolveArtworkPath(entry.item)
            is SeriesFolder -> entry.posterPath
        }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f)
            .bounceClick(targetScale = 0.98f)
            .clickable(onClick = onOpenDetails),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, CinemaHairline),
        colors = CardDefaults.cardColors(containerColor = CinemaCardBg)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            ArtworkBackdrop(
                artworkPath = artworkPath,
                fallbackColors = palette,
                contentDescription = title,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                CinemaObsidian.copy(alpha = 0.15f),
                                CinemaObsidian.copy(alpha = 0.55f),
                                CinemaObsidian.copy(alpha = 0.96f)
                            )
                        )
                    )
            )

            // Featured Pill
            Surface(
                shape = RoundedCornerShape(50),
                color = CinemaCardBg.copy(alpha = 0.8f),
                border = BorderStroke(1.dp, CinemaHairline),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(14.dp)
            ) {
                Text(
                    text = "FEATURED",
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        color = CinemaCyan
                    ),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = CinemaTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = tags.joinToString(" • "),
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        color = CinemaTextMuted
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onStreamNow,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CinemaViolet,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .bounceClick(targetScale = 0.96f)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Stream Now", fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }

                    val heroAction = when (entry) {
                        is SeriesFolder -> {
                            val allEps = entry.seasons.flatMap { it.episodes }.map { it.item }
                            val remainingCount = allEps.count {
                                downloads[it.itemKey]?.status !is DownloadStatus.Completed
                            }
                            if (remainingCount == 0 && allEps.isNotEmpty()) {
                                HeroDownloadAction("Downloaded ✓", Icons.Default.CheckCircle, CinemaEmerald, true)
                            } else {
                                HeroDownloadAction("Download All", Icons.Default.Download, CinemaCyan, false)
                            }
                        }
                        is MovieEntry -> {
                            val st = downloads[entry.item.itemKey]?.status
                            when (st) {
                                is DownloadStatus.Completed -> HeroDownloadAction("Downloaded ✓", Icons.Default.CheckCircle, CinemaEmerald, true)
                                is DownloadStatus.Downloading, is DownloadStatus.FloodWait -> HeroDownloadAction("Pause", Icons.Default.Pause, CinemaCyan, false)
                                is DownloadStatus.Paused -> HeroDownloadAction("Resume", Icons.Default.Download, CinemaCyan, false)
                                else -> HeroDownloadAction("Download", Icons.Default.Download, CinemaCyan, false)
                            }
                        }
                    }

                    if (heroAction.isSaved) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CinemaEmerald.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, CinemaEmerald.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = heroAction.icon,
                                    contentDescription = null,
                                    tint = heroAction.tint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = heroAction.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = CinemaEmerald,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        Surface(
                            onClick = onDownloadAll,
                            shape = RoundedCornerShape(10.dp),
                            color = CinemaCardBg.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, CinemaHairline),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .bounceClick(targetScale = 0.96f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = heroAction.icon,
                                    contentDescription = null,
                                    tint = heroAction.tint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = heroAction.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = CinemaTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RailHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = CinemaTextPrimary,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
private fun MoviePosterCard(
    movie: MovieEntry,
    taskState: DownloadTaskState?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = remember(movie.cleanTitle) { posterPaletteForTitle(movie.cleanTitle) }
    val artworkPath = remember(movie.item) { MediaGroupingEngine.resolveArtworkPath(movie.item) }
    val status = taskState?.status ?: DownloadStatus.Idle
    val resTag = remember(movie.item.fileName) {
        EtaFormatter.extractTechnicalTags(movie.item.fileName).firstOrNull()
    }

    Card(
        modifier = modifier
            .width(108.dp)
            .aspectRatio(2f / 3f)
            .bounceClick(targetScale = 0.96f)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, CinemaHairline),
        colors = CardDefaults.cardColors(containerColor = CinemaCardBg)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            ArtworkBackdrop(
                artworkPath = artworkPath,
                fallbackColors = palette,
                contentDescription = movie.cleanTitle,
                verticalGradientFallback = true,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, CinemaObsidian.copy(alpha = 0.92f))
                        )
                    )
            )

            // Top badge
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (resTag != null) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = CinemaObsidian.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, CinemaHairline)
                    ) {
                        Text(
                            text = resTag,
                            style = NyxTextStyles.TabularMono.copy(
                                fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                color = CinemaCyan
                            ),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (status is DownloadStatus.Completed) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Saved",
                        tint = CinemaEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = movie.cleanTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = CinemaTextPrimary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = formatFileSize(movie.item.fileSize),
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        color = CinemaTextMuted
                    )
                )
            }
        }
    }
}

@Composable
private fun SeriesPosterCard(
    folder: SeriesFolder,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = remember(folder.seriesTitle) { posterPaletteForTitle(folder.seriesTitle) }

    Card(
        modifier = modifier
            .width(108.dp)
            .aspectRatio(2f / 3f)
            .bounceClick(targetScale = 0.96f)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, CinemaHairline),
        colors = CardDefaults.cardColors(containerColor = CinemaCardBg)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            ArtworkBackdrop(
                artworkPath = folder.posterPath,
                fallbackColors = palette,
                contentDescription = folder.seriesTitle,
                verticalGradientFallback = true,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, CinemaObsidian.copy(alpha = 0.92f))
                        )
                    )
            )

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = CinemaViolet.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.LiveTv,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "SERIES",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = folder.seriesTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = CinemaTextPrimary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = CinemaCardBg.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, CinemaHairline)
                ) {
                    Text(
                        text = "${folder.seasons.size}S • ${folder.totalEpisodes} Eps",
                        style = NyxTextStyles.TabularMono.copy(
                            fontSize = MaterialTheme.typography.labelSmall.fontSize,
                            color = CinemaCyan
                        ),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ActivePosterCard(
    item: ForwardedMediaItem,
    taskState: DownloadTaskState,
    onClick: () -> Unit,
    onLongClick: () -> Unit = onClick,
    modifier: Modifier = Modifier
) {
    val cleanTitle = remember(item.fileName) { item.fileName.substringBeforeLast('.') }
    val palette = remember(cleanTitle) { posterPaletteForTitle(cleanTitle) }
    val artworkPath = remember(item) { MediaGroupingEngine.resolveArtworkPath(item) }

    Card(
        modifier = modifier
            .width(108.dp)
            .aspectRatio(2f / 3f)
            .bounceClick(targetScale = 0.96f)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, CinemaCyan.copy(alpha = 0.45f)),
        colors = CardDefaults.cardColors(containerColor = CinemaCardBg)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            ArtworkBackdrop(
                artworkPath = artworkPath,
                fallbackColors = palette,
                contentDescription = cleanTitle,
                verticalGradientFallback = true,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, CinemaObsidian.copy(alpha = 0.94f))
                        )
                    )
            )

            ActivePosterSpeedBadge(
                taskState = taskState,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = cleanTitle,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = CinemaTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                ActivePosterProgressFooter(
                    totalBytes = item.fileSize,
                    taskState = taskState
                )
            }
        }
    }
}

@Composable
private fun ActivePosterSpeedBadge(
    taskState: DownloadTaskState,
    modifier: Modifier = Modifier
) {
    val speedMb = taskState.speedBytesPerSec / (1024.0 * 1024.0)
    Surface(
        shape = RoundedCornerShape(50),
        color = CinemaObsidian.copy(alpha = 0.82f),
        border = BorderStroke(1.dp, CinemaCyan.copy(alpha = 0.4f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Bolt,
                contentDescription = null,
                tint = CinemaCyan,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = when (taskState.status) {
                    is DownloadStatus.Paused -> "Paused"
                    is DownloadStatus.Reconnecting -> "Reconnecting..."
                    is DownloadStatus.SavingToFolder -> "Saving..."
                    else -> String.format(Locale.US, "%.1f MB/s", speedMb)
                },
                style = NyxTextStyles.TabularMono.copy(
                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                    color = CinemaCyan
                )
            )
        }
    }
}

@Composable
private fun ActivePosterProgressFooter(
    totalBytes: Long,
    taskState: DownloadTaskState
) {
    val eta = when (val st = taskState.status) {
        is DownloadStatus.Paused -> "Paused"
        is DownloadStatus.Reconnecting -> "Reconnecting stream..."
        is DownloadStatus.SavingToFolder -> "Saving to folder..."
        is DownloadStatus.FloodWait -> {
            val sec = ((st.resumeAtEpochMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(1L)
            "Rate limited (${sec}s)"
        }
        else -> EtaFormatter.formatEta(
            totalBytes,
            taskState.downloadedBytes,
            taskState.speedBytesPerSec
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = eta,
            style = NyxTextStyles.TabularMono.copy(
                fontSize = MaterialTheme.typography.labelSmall.fontSize,
                color = CinemaTextMuted
            ),
            maxLines = 1
        )
        LinearProgressIndicator(
            progress = { taskState.progress },
            color = CinemaCyan,
            trackColor = CinemaHairline,
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(50))
        )
    }
}

@Composable
private fun PulsingConnectionPill(
    connectionState: ConnectionState,
    onClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "connPulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val (bg, border, dot, textColor, label) = when (connectionState) {
        is ConnectionState.Connected -> listOf(
            CinemaEmerald.copy(alpha = 0.14f),
            CinemaEmerald.copy(alpha = 0.45f),
            CinemaEmerald,
            CinemaEmerald,
            "Connected"
        )
        is ConnectionState.Connecting -> listOf(
            CinemaCyan.copy(alpha = 0.14f),
            CinemaCyan.copy(alpha = 0.45f),
            CinemaCyan,
            CinemaCyan,
            "Connecting"
        )
        is ConnectionState.Error -> listOf(
            CinemaErrorRed.copy(alpha = 0.16f),
            CinemaErrorRed.copy(alpha = 0.45f),
            CinemaErrorRed,
            CinemaErrorRed,
            "Auth Error"
        )
        is ConnectionState.NoCredentials -> listOf(
            CinemaCardBg,
            CinemaHairline,
            CinemaTextMuted,
            CinemaTextMuted,
            "Offline"
        )
    }

    Surface(
        color = bg as Color,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, border as Color),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .alpha(if (connectionState is ConnectionState.Connected) pulseAlpha else 1f)
                    .clip(CircleShape)
                    .background(dot as Color)
            )
            Text(
                text = label as String,
                style = MaterialTheme.typography.labelSmall,
                color = textColor as Color
            )
        }
    }
}

@Composable
private fun EmptyCatalogState(
    title: String,
    subtitle: String,
    allowedUserId: Long,
    onOpenSettings: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Movie,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = CinemaViolet
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = CinemaTextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = CinemaTextMuted,
                textAlign = TextAlign.Center
            )
            if (allowedUserId != 0L) {
                AssistChip(
                    onClick = onOpenSettings,
                    label = { Text("Locked to User ID: $allowedUserId") }
                )
            }
        }
    }
}

@Composable
private fun BatteryOptimizationBanner(
    onRequestIgnore: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = NyxColors.AmberContainer),
        border = BorderStroke(1.dp, NyxColors.AmberTag.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.BatteryAlert,
                contentDescription = null,
                tint = NyxColors.AmberTag
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Allow Unrestricted Background Downloads",
                    style = MaterialTheme.typography.labelLarge,
                    color = NyxColors.OnAmberContainer
                )
                Text(
                    text = "Prevents battery savers from killing large 2–4 GB downloads.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NyxColors.OnAmberContainer.copy(alpha = 0.85f)
                )
            }
            TextButton(onClick = onRequestIgnore) {
                Text("Allow", color = NyxColors.AmberTag, fontWeight = FontWeight.SemiBold)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    modifier = Modifier.size(16.dp),
                    tint = NyxColors.OnAmberContainer
                )
            }
        }
    }
}

internal fun entryKey(entry: MediaLibraryEntry): String {
    return when (entry) {
        is MovieEntry -> "movie_${entry.item.itemKey}"
        is SeriesFolder -> "series_${entry.seriesTitle}"
    }
}

internal fun firstPlayableItem(entry: MediaLibraryEntry): ForwardedMediaItem? {
    return when (entry) {
        is MovieEntry -> entry.item
        is SeriesFolder -> entry.seasons.firstOrNull()?.episodes?.firstOrNull()?.item
    }
}

internal fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M) return true
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

internal fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}
