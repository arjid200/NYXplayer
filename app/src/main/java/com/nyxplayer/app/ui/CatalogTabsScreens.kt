package com.nyxplayer.app.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxplayer.app.download.ChunkDownloadManager
import com.nyxplayer.app.download.DownloadStatus
import com.nyxplayer.app.download.DownloadTaskState
import com.nyxplayer.app.download.EtaFormatter
import com.nyxplayer.app.media.GroupedMediaLibrary
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.MediaLibraryEntry
import com.nyxplayer.app.media.MovieEntry
import com.nyxplayer.app.media.SeriesFolder
import com.nyxplayer.app.storage.LocalMediaFile
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.nyxplayer.app.ui.theme.AppleTvColors
import com.nyxplayer.app.ui.theme.NyxTextStyles

@Composable
fun MoviesTabScreen(
    movies: List<MovieEntry>,
    downloads: Map<String, DownloadTaskState>,
    onOpenDetail: (MovieEntry) -> Unit,
    onPlayMovie: (ForwardedMediaItem) -> Unit,
    bottomBarPadding: PaddingValues,
    modifier: Modifier = Modifier,
    isSelectionMode: Boolean = false,
    selectedEntryKeys: Set<String> = emptySet(),
    onToggleSelection: (String) -> Unit = {},
    onEnterSelection: (String) -> Unit = {}
) {
    val haptics = LocalHapticFeedback.current
    var selectedResFilter by rememberSaveable { mutableStateOf("All") }
    val resFilters = listOf("All", "4K", "1080p", "720p")

    val filteredMovies = remember(movies, selectedResFilter) {
        when (selectedResFilter) {
            "4K" -> movies.filter {
                val n = it.item.fileName
                n.contains("2160p", true) || n.contains("4K", true) || n.contains("UHD", true)
            }
            "1080p" -> movies.filter { it.item.fileName.contains("1080p", true) }
            "720p" -> movies.filter { it.item.fileName.contains("720p", true) }
            else -> movies
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppleTvColors.Background)
            .statusBarsPadding()
    ) {
        Text(
            text = "Movies",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = AppleTvColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(resFilters, key = { it }) { label ->
                val selected = selectedResFilter == label
                Surface(
                    onClick = { selectedResFilter = label },
                    shape = RoundedCornerShape(50),
                    color = if (selected) AppleTvColors.TextPrimary else AppleTvColors.CardSurface,
                    modifier = Modifier.bounceClick(targetScale = 0.95f)
                ) {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) AppleTvColors.Background else AppleTvColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        if (filteredMovies.isEmpty()) {
            AppleTvEmptyState(
                title = "No Movies Found",
                subtitle = "Forward standalone movie files to your bot to populate this tab."
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = bottomBarPadding.calculateBottomPadding() + 24.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                val featured = filteredMovies.first()
                item(span = { GridItemSpan(2) }, key = "movies_featured") {
                    FeaturedTabBanner(
                        title = featured.cleanTitle,
                        subtitle = (EtaFormatter.extractTechnicalTags(featured.item.fileName).take(2) +
                            formatFileSize(featured.item.fileSize)).joinToString(" • "),
                        artworkPath = MediaGroupingEngine.resolveArtworkPath(featured.item),
                        onClick = { onOpenDetail(featured) },
                        onPlay = { onPlayMovie(featured.item) }
                    )
                }

                items(
                    items = filteredMovies,
                    key = { "movie_grid_${it.item.itemKey}" },
                    contentType = { "movie_grid_card" }
                ) { movie ->
                    val tags = remember(movie.item.fileName) {
                        EtaFormatter.extractTechnicalTags(movie.item.fileName)
                    }
                    val key = entryKey(movie)
                    AppleTvLandscapeCard(
                        title = movie.cleanTitle,
                        subtitle = formatFileSize(movie.item.fileSize),
                        badgeText = tags.firstOrNull(),
                        artworkPath = MediaGroupingEngine.resolveArtworkPath(movie.item),
                        isSaved = ChunkDownloadManager.lookupTaskState(downloads, movie.item)?.status is DownloadStatus.Completed,
                        isSelectionMode = isSelectionMode,
                        isSelected = key in selectedEntryKeys,
                        onClick = {
                            if (isSelectionMode) onToggleSelection(key)
                            else onOpenDetail(movie)
                        },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onEnterSelection(key)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(placementSpec = spring(stiffness = Spring.StiffnessMediumLow))
                    )
                }
            }
        }
    }
}

@Composable
fun TvShowsTabScreen(
    seriesFolders: List<SeriesFolder>,
    onOpenDetail: (SeriesFolder) -> Unit,
    onPlaySeries: (SeriesFolder) -> Unit,
    bottomBarPadding: PaddingValues,
    modifier: Modifier = Modifier,
    isSelectionMode: Boolean = false,
    selectedEntryKeys: Set<String> = emptySet(),
    onToggleSelection: (String) -> Unit = {},
    onEnterSelection: (String) -> Unit = {}
) {
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppleTvColors.Background)
            .statusBarsPadding()
    ) {
        Text(
            text = "TV Shows",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = AppleTvColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )

        if (seriesFolders.isEmpty()) {
            AppleTvEmptyState(
                title = "No TV Shows Yet",
                subtitle = "Forward episodic files (e.g. S01E01) to group them into seasons automatically."
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = bottomBarPadding.calculateBottomPadding() + 24.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                val featured = seriesFolders.first()
                item(span = { GridItemSpan(2) }, key = "tv_featured") {
                    FeaturedTabBanner(
                        title = featured.seriesTitle,
                        subtitle = "${featured.seasons.size} Seasons • ${featured.totalEpisodes} Episodes • ${formatFileSize(featured.totalSizeBytes)}",
                        artworkPath = featured.posterPath,
                        onClick = { onOpenDetail(featured) },
                        onPlay = { onPlaySeries(featured) }
                    )
                }

                items(
                    items = seriesFolders,
                    key = { "tv_grid_${it.seriesTitle}" },
                    contentType = { "tv_grid_card" }
                ) { folder ->
                    val key = entryKey(folder)
                    AppleTvLandscapeCard(
                        title = folder.seriesTitle,
                        subtitle = "${folder.seasons.size}S • ${folder.totalEpisodes} Eps",
                        badgeText = "SERIES",
                        artworkPath = folder.posterPath,
                        isSelectionMode = isSelectionMode,
                        isSelected = key in selectedEntryKeys,
                        onClick = {
                            if (isSelectionMode) onToggleSelection(key)
                            else onOpenDetail(folder)
                        },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onEnterSelection(key)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(placementSpec = spring(stiffness = Spring.StiffnessMediumLow))
                    )
                }
            }
        }
    }
}

private enum class LibrarySegment(val label: String) {
    DOWNLOADED("Downloaded"),
    DOWNLOADING("Downloading"),
    ALL("All Catalog")
}

@Composable
fun LibraryTabScreen(
    localFiles: List<LocalMediaFile>,
    folderLabel: String,
    allCatalogItems: List<ForwardedMediaItem>,
    groupedLibrary: GroupedMediaLibrary,
    downloads: Map<String, DownloadTaskState>,
    activeDownloadTasks: List<Pair<ForwardedMediaItem, DownloadTaskState>>,
    onRescanFolder: () -> Unit,
    onPlayLocalFile: (LocalMediaFile) -> Unit,
    onDeleteLocalFile: (LocalMediaFile) -> Unit,
    onPauseDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit = {},
    onStartOrResumeDownload: (ForwardedMediaItem) -> Unit,
    onOpenDetail: (MediaLibraryEntry, Int?) -> Unit,
    bottomBarPadding: PaddingValues,
    modifier: Modifier = Modifier,
    isSelectionMode: Boolean = false,
    selectedEntryKeys: Set<String> = emptySet(),
    onToggleSelection: (String) -> Unit = {},
    onEnterSelection: (String) -> Unit = {}
) {
    val haptics = LocalHapticFeedback.current
    var segment by rememberSaveable { mutableStateOf(LibrarySegment.DOWNLOADED) }
    val totalLocalBytes = remember(localFiles) { localFiles.sumOf { it.sizeBytes } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppleTvColors.Background)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Library",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = AppleTvColors.TextPrimary
            )
            Surface(
                onClick = onRescanFolder,
                shape = RoundedCornerShape(50),
                color = AppleTvColors.CardSurface,
                border = BorderStroke(0.5.dp, AppleTvColors.FrostedBorder),
                modifier = Modifier.bounceClick(targetScale = 0.94f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Rescan Folder",
                        tint = AppleTvColors.TextPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text("Rescan", fontSize = 12.sp, color = AppleTvColors.TextPrimary)
                }
            }
        }

        // Folder Storage Summary Pill
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = AppleTvColors.CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = AppleTvColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "$folderLabel • ${localFiles.size} files (${formatFileSize(totalLocalBytes)})",
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = 12.sp,
                        color = AppleTvColors.TextSecondary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Apple TV Segmented Control
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = AppleTvColors.CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                LibrarySegment.entries.forEach { seg ->
                    val selected = segment == seg
                    Surface(
                        onClick = { segment = seg },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) AppleTvColors.SecondarySurface else Color.Transparent,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = seg.label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) AppleTvColors.TextPrimary else AppleTvColors.TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        when (segment) {
            LibrarySegment.DOWNLOADED -> {
                if (localFiles.isEmpty()) {
                    AppleTvEmptyState(
                        title = "No Downloaded Files",
                        subtitle = "Downloaded videos in $folderLabel will appear here for offline playback."
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            bottom = bottomBarPadding.calculateBottomPadding() + 24.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(localFiles, key = { it.mediaStoreUri.toString() }) { local ->
                            Surface(
                                onClick = { onPlayLocalFile(local) },
                                shape = RoundedCornerShape(12.dp),
                                color = AppleTvColors.CardSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .bounceClick(targetScale = 0.98f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(96.dp)
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(AppleTvColors.SecondarySurface)
                                    ) {
                                        ArtworkBackdrop(
                                            artworkPath = local.extractedFramePath,
                                            fallbackColors = posterPaletteForTitle(local.displayName),
                                            contentDescription = local.displayName,
                                            cacheKey = local.mediaStoreUri.toString(),
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = AppleTvColors.TextPrimary,
                                            modifier = Modifier
                                                .align(Alignment.Center)
                                                .size(22.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = local.displayName,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AppleTvColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = AppleTvColors.Emerald,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = formatFileSize(local.sizeBytes),
                                                style = NyxTextStyles.TabularMono.copy(
                                                    fontSize = 12.sp,
                                                    color = AppleTvColors.TextSecondary
                                                )
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onDeleteLocalFile(local) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete",
                                            tint = AppleTvColors.TextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            LibrarySegment.DOWNLOADING -> {
                if (activeDownloadTasks.isEmpty()) {
                    AppleTvEmptyState(
                        title = "Queue is Empty",
                        subtitle = "Active and paused downloads will appear here."
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            bottom = bottomBarPadding.calculateBottomPadding() + 24.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(activeDownloadTasks, key = { it.first.itemKey }) { (item, task) ->
                            val isActive = task.status is DownloadStatus.Downloading ||
                                task.status is DownloadStatus.Reconnecting ||
                                task.status is DownloadStatus.FloodWait
                            Surface(
                                onClick = {
                                    val (entry, season) = MediaGroupingEngine.resolveEntryAndSeason(item, groupedLibrary)
                                    onOpenDetail(entry, season)
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = AppleTvColors.CardSurface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = item.fileName,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AppleTvColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (isActive && task.speedBytesPerSec > 0L) {
                                                Surface(
                                                    shape = RoundedCornerShape(50),
                                                    color = AppleTvColors.CyanAccent.copy(alpha = 0.16f)
                                                ) {
                                                    Text(
                                                        text = "${formatFileSize(task.speedBytesPerSec)}/s",
                                                        style = NyxTextStyles.TabularMono.copy(
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = AppleTvColors.CyanAccent
                                                        ),
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = {
                                                    if (isActive) onPauseDownload(item.itemKey)
                                                    else onStartOrResumeDownload(item)
                                                },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                    contentDescription = if (isActive) "Pause" else "Resume",
                                                    tint = AppleTvColors.TextPrimary
                                                )
                                            }
                                            IconButton(
                                                onClick = { onCancelDownload(item.itemKey) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Cancel",
                                                    tint = AppleTvColors.ErrorRed,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                    FluidDownloadProgressBar(
                                        progress = task.progress,
                                        color = AppleTvColors.TextPrimary,
                                        trackColor = AppleTvColors.TextPrimary.copy(alpha = 0.25f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp)
                                    )
                                    val pctText = String.format(java.util.Locale.US, "%.1f%%", task.progress * 100f)
                                    val bytesText = "${formatFileSize(task.downloadedBytes)} / ${formatFileSize(item.fileSize)}"
                                    val statusText = when (task.status) {
                                        is DownloadStatus.Paused -> "Paused"
                                        is DownloadStatus.Reconnecting -> "Reconnecting..."
                                        is DownloadStatus.FloodWait -> {
                                            val waitSec = ((task.status as DownloadStatus.FloodWait).resumeAtEpochMs - System.currentTimeMillis())
                                                .coerceAtLeast(0L) / 1000L
                                            "Waiting ${waitSec}s"
                                        }
                                        is DownloadStatus.Queued -> "Queued #${(task.status as DownloadStatus.Queued).position}"
                                        else -> if (task.downloadedBytes == 0L && !task.statusLabel.isNullOrBlank()) {
                                            task.statusLabel
                                        } else {
                                            EtaFormatter.formatEta(item.fileSize, task.downloadedBytes, task.speedBytesPerSec)
                                        }
                                    }
                                    Text(
                                        text = "$pctText • $bytesText • $statusText",
                                        style = NyxTextStyles.TabularMono.copy(
                                            fontSize = 12.sp,
                                            color = AppleTvColors.TextSecondary
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            LibrarySegment.ALL -> {
                if (allCatalogItems.isEmpty()) {
                    AppleTvEmptyState(
                        title = "Catalog Empty",
                        subtitle = "Forward movies or series to your Telegram bot to see them here."
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            bottom = bottomBarPadding.calculateBottomPadding() + 24.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(groupedLibrary.allEntries, key = { entryKey(it) }) { entry ->
                            val title = when (entry) {
                                is MovieEntry -> entry.cleanTitle
                                is SeriesFolder -> entry.seriesTitle
                            }
                            val subtitle = when (entry) {
                                is MovieEntry -> formatFileSize(entry.item.fileSize)
                                is SeriesFolder -> "${entry.seasons.size} Seasons • ${entry.totalEpisodes} Episodes"
                            }
                            val artwork = when (entry) {
                                is MovieEntry -> MediaGroupingEngine.resolveArtworkPath(entry.item)
                                is SeriesFolder -> entry.posterPath
                            }
                            val key = entryKey(entry)
                            val isSelected = key in selectedEntryKeys
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AppleTvColors.CardSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {
                                            if (isSelectionMode) onToggleSelection(key)
                                            else onOpenDetail(entry, null)
                                        },
                                        onLongClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onEnterSelection(key)
                                        }
                                    )
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(96.dp)
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(AppleTvColors.SecondarySurface)
                                    ) {
                                        ArtworkBackdrop(
                                            artworkPath = artwork,
                                            fallbackColors = posterPaletteForTitle(title),
                                            contentDescription = title,
                                            cacheKey = title,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = title,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AppleTvColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = subtitle,
                                            fontSize = 12.sp,
                                            color = AppleTvColors.TextSecondary
                                        )
                                    }
                                    if (isSelectionMode) {
                                        AppleTvSelectionBadge(isSelected = isSelected)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SearchTabScreen(
    groupedLibrary: GroupedMediaLibrary,
    downloads: Map<String, DownloadTaskState>,
    onOpenDetail: (MediaLibraryEntry, Int?) -> Unit,
    bottomBarPadding: PaddingValues,
    modifier: Modifier = Modifier,
    isSelectionMode: Boolean = false,
    selectedEntryKeys: Set<String> = emptySet(),
    onToggleSelection: (String) -> Unit = {},
    onEnterSelection: (String) -> Unit = {}
) {
    val haptics = LocalHapticFeedback.current
    var query by rememberSaveable { mutableStateOf("") }
    var selectedTag by rememberSaveable { mutableStateOf("All") }
    val quickTags = listOf("All", "4K", "1080p", "HEVC", "Series")

    val filteredEntries = remember(groupedLibrary, query, selectedTag) {
        val q = query.trim().lowercase()
        groupedLibrary.allEntries.filter { entry ->
            val matchesTag = when (selectedTag) {
                "Series" -> entry is SeriesFolder
                "All" -> true
                else -> when (entry) {
                    is MovieEntry -> entry.item.fileName.contains(selectedTag, ignoreCase = true)
                    is SeriesFolder -> entry.seasons.flatMap { it.episodes }
                        .any { it.item.fileName.contains(selectedTag, ignoreCase = true) }
                }
            }
            if (!matchesTag) return@filter false
            if (q.isBlank()) return@filter true

            when (entry) {
                is MovieEntry -> entry.cleanTitle.lowercase().contains(q) ||
                    entry.item.fileName.lowercase().contains(q)
                is SeriesFolder -> entry.seriesTitle.lowercase().contains(q) ||
                    entry.seasons.flatMap { it.episodes }.any {
                        it.episodeTitle.lowercase().contains(q) ||
                            it.item.fileName.lowercase().contains(q)
                    }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppleTvColors.Background)
            .statusBarsPadding()
    ) {
        Text(
            text = "Search",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = AppleTvColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )

        // Apple-style Rounded Search Field (#1C1C1E, 10.dp radius)
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = AppleTvColors.CardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                            text = "Movies, TV Shows, 4K, HEVC...",
                            fontSize = 15.sp,
                            color = AppleTvColors.TextSecondary
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontSize = 15.sp,
                            color = AppleTvColors.TextPrimary
                        ),
                        cursorBrush = SolidColor(AppleTvColors.TextPrimary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = { query = "" },
                        modifier = Modifier.size(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear",
                            tint = AppleTvColors.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(quickTags, key = { it }) { tag ->
                val selected = selectedTag == tag
                Surface(
                    onClick = { selectedTag = tag },
                    shape = RoundedCornerShape(50),
                    color = if (selected) AppleTvColors.TextPrimary else AppleTvColors.CardSurface,
                    modifier = Modifier.bounceClick(targetScale = 0.95f)
                ) {
                    Text(
                        text = tag,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) AppleTvColors.Background else AppleTvColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (filteredEntries.isEmpty()) {
            AppleTvEmptyState(
                title = "No Results",
                subtitle = "Try searching another title, codec (HEVC), or resolution."
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = bottomBarPadding.calculateBottomPadding() + 24.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    items = filteredEntries,
                    key = { "search_${entryKey(it)}" }
                ) { entry ->
                    when (entry) {
                        is MovieEntry -> {
                            AppleTvLandscapeCard(
                                title = entry.cleanTitle,
                                subtitle = formatFileSize(entry.item.fileSize),
                                badgeText = EtaFormatter.extractTechnicalTags(entry.item.fileName).firstOrNull(),
                                artworkPath = MediaGroupingEngine.resolveArtworkPath(entry.item),
                                isSaved = ChunkDownloadManager.lookupTaskState(downloads, entry.item)?.status is DownloadStatus.Completed,
                                onClick = { onOpenDetail(entry, null) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        is SeriesFolder -> {
                            AppleTvLandscapeCard(
                                title = entry.seriesTitle,
                                subtitle = "${entry.seasons.size}S • ${entry.totalEpisodes} Eps",
                                badgeText = "SERIES",
                                artworkPath = entry.posterPath,
                                onClick = { onOpenDetail(entry, null) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturedTabBanner(
    title: String,
    subtitle: String,
    artworkPath: String?,
    onClick: () -> Unit,
    onPlay: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(12.dp))
            .background(AppleTvColors.CardSurface)
            .bounceClick(targetScale = 0.98f)
            .clickable(onClick = onClick)
    ) {
        ArtworkBackdrop(
            artworkPath = artworkPath,
            fallbackColors = posterPaletteForTitle(title),
            contentDescription = title,
            cacheKey = artworkPath ?: title,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                    )
                )
        )
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppleTvColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = AppleTvColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Surface(
                onClick = onPlay,
                shape = RoundedCornerShape(50),
                color = AppleTvColors.TextPrimary
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = AppleTvColors.Background,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Play",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppleTvColors.Background
                    )
                }
            }
        }
    }
}
