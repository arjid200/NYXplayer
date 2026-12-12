package com.nyxplayer.app.ui

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nyxplayer.app.download.DownloadStatus
import com.nyxplayer.app.download.DownloadTaskState
import com.nyxplayer.app.download.EtaFormatter
import com.nyxplayer.app.media.EpisodeItem
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.MediaLibraryEntry
import com.nyxplayer.app.media.MovieEntry
import com.nyxplayer.app.media.SeasonGroup
import com.nyxplayer.app.media.SeriesFolder
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.ui.theme.NyxTextStyles
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

internal val CinemaObsidian = Color(0xFF0A0B0F)
internal val CinemaCardBg = Color(0xFF14161F)
internal val CinemaHairline = Color(0xFF242838)
internal val CinemaViolet = Color(0xFF7C5CFF)
internal val CinemaCyan = Color(0xFF00E5FF)
internal val CinemaEmerald = Color(0xFF10B981)
internal val CinemaTextPrimary = Color(0xFFF3F4F8)
internal val CinemaTextMuted = Color(0xFFA9AABB)
internal val CinemaErrorRed = Color(0xFFEF4444)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaDetailsSheet(
    entry: MediaLibraryEntry,
    folderLabel: String,
    downloads: Map<String, DownloadTaskState>,
    onDismiss: () -> Unit,
    onStartOrResumeDownload: (ForwardedMediaItem) -> Unit,
    onPauseDownload: (String) -> Unit,
    onEnqueueBatch: (List<ForwardedMediaItem>) -> Unit,
    onPauseQueue: () -> Unit,
    onCancelQueue: () -> Unit,
    onDeleteCached: (ForwardedMediaItem) -> Unit,
    onRenameLocalFile: (Uri, String) -> Unit,
    onDeleteLocalFile: (Uri, String, ForwardedMediaItem?) -> Unit,
    onPlayMedia: (ForwardedMediaItem) -> Unit,
    initialSeasonNumber: Int? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CinemaObsidian,
        contentColor = CinemaTextPrimary,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(CinemaObsidian)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
        ) {
            when (entry) {
                is MovieEntry -> {
                    MovieDetailsContent(
                        movie = entry,
                        folderLabel = folderLabel,
                        taskState = downloads[entry.item.itemKey],
                        onClose = onDismiss,
                        onStartOrResume = { onStartOrResumeDownload(entry.item) },
                        onPause = { onPauseDownload(entry.item.itemKey) },
                        onDeleteCached = { onDeleteCached(entry.item) },
                        onRenameLocalFile = { uri, name -> onRenameLocalFile(uri, name) },
                        onDeleteLocalFile = { uri, name -> onDeleteLocalFile(uri, name, entry.item) },
                        onPlay = {
                            onDismiss()
                            onPlayMedia(entry.item)
                        }
                    )
                }

                is SeriesFolder -> {
                    SeriesDetailsContent(
                        folder = entry,
                        initialSeasonNumber = initialSeasonNumber,
                        downloads = downloads,
                        onClose = onDismiss,
                        onStartOrResume = onStartOrResumeDownload,
                        onPause = onPauseDownload,
                        onEnqueueBatch = onEnqueueBatch,
                        onPauseQueue = onPauseQueue,
                        onCancelQueue = onCancelQueue,
                        onPlay = { epItem ->
                            onDismiss()
                            onPlayMedia(epItem)
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun DetailsBackdropHeader(
    title: String,
    artworkPath: String?,
    subtitleTags: List<String>,
    onClose: () -> Unit
) {
    val gradientColors = remember(title) { posterPaletteForTitle(title) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
    ) {
        ArtworkBackdrop(
            artworkPath = artworkPath,
            fallbackColors = gradientColors,
            contentDescription = title,
            modifier = Modifier.fillMaxSize()
        )
        // Subtle cinema ambient glow / scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            CinemaObsidian.copy(alpha = 0.25f),
                            CinemaObsidian.copy(alpha = 0.65f),
                            CinemaObsidian
                        )
                    )
                )
        )

        // Close Button (cleared below status/notification bar)
        Surface(
            shape = CircleShape,
            color = CinemaCardBg.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, CinemaHairline),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 12.dp, end = 16.dp)
                .size(38.dp)
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = CinemaTextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = CinemaTextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                subtitleTags.forEach { tag ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = CinemaCardBg.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, CinemaHairline)
                    ) {
                        Text(
                            text = tag,
                            style = NyxTextStyles.TabularMono.copy(
                                fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                color = CinemaCyan
                            ),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MovieDetailsContent(
    movie: MovieEntry,
    folderLabel: String,
    taskState: DownloadTaskState?,
    onClose: () -> Unit,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onDeleteCached: () -> Unit,
    onRenameLocalFile: (Uri, String) -> Unit,
    onDeleteLocalFile: (Uri, String) -> Unit,
    onPlay: () -> Unit
) {
    val item = movie.item
    val status = taskState?.status ?: DownloadStatus.Idle
    val tags = remember(item.fileName, item.fileSize) {
        EtaFormatter.extractTechnicalTags(item.fileName) + formatFileSize(item.fileSize)
    }

    DetailsBackdropHeader(
        title = movie.cleanTitle,
        artworkPath = MediaGroupingEngine.resolveArtworkPath(item),
        subtitleTags = tags,
        onClose = onClose
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Live Download Telemetry & ETA Card
        if (status is DownloadStatus.Downloading ||
            status is DownloadStatus.Paused ||
            status is DownloadStatus.FloodWait
        ) {
            LiveDownloadTelemetryCard(
                item = item,
                taskState = taskState
            )
        }

        // Primary Action Bar: Stream Now + Download/Pause/Resume + Delete Cached
        Button(
            onClick = onPlay,
            colors = ButtonDefaults.buttonColors(
                containerColor = CinemaViolet,
                contentColor = Color.White
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .bounceClick()
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Stream Now", fontWeight = FontWeight.SemiBold)
        }

        when (status) {
            is DownloadStatus.Reconnecting -> {
                OutlinedButton(
                    onClick = onPause,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CinemaCyan.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Pause,
                        contentDescription = null,
                        tint = CinemaCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Reconnecting stream...", color = CinemaCyan)
                }
            }

            is DownloadStatus.SavingToFolder -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CinemaCyan.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, CinemaCyan.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Saving to Folder...",
                            style = MaterialTheme.typography.labelLarge,
                            color = CinemaCyan
                        )
                    }
                }
            }

            is DownloadStatus.Downloading, is DownloadStatus.FloodWait -> {
                OutlinedButton(
                    onClick = onPause,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CinemaHairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Pause,
                        contentDescription = null,
                        tint = CinemaTextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pause Download", color = CinemaTextPrimary)
                }
            }

            is DownloadStatus.Paused -> {
                OutlinedButton(
                    onClick = onStartOrResume,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CinemaHairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        tint = CinemaCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Resume Download", color = CinemaTextPrimary)
                }
            }

            is DownloadStatus.Completed -> {
                val savedUri = remember(status.savedLocation) {
                    if (status.savedLocation.startsWith("content://") ||
                        status.savedLocation.startsWith("file://")
                    ) {
                        Uri.parse(status.savedLocation)
                    } else {
                        null
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CinemaEmerald.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, CinemaEmerald.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = CinemaEmerald,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Downloaded",
                                style = MaterialTheme.typography.labelLarge,
                                color = CinemaEmerald
                            )
                        }
                    }

                    if (savedUri != null) {
                        OutlinedButton(
                            onClick = { onRenameLocalFile(savedUri, item.fileName) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, CinemaHairline),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Rename File",
                                tint = CinemaCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            if (savedUri != null) {
                                onDeleteLocalFile(savedUri, item.fileName)
                            } else {
                                onDeleteCached()
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CinemaErrorRed.copy(alpha = 0.45f)),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete File",
                            tint = CinemaErrorRed,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            is DownloadStatus.Idle, is DownloadStatus.Error, is DownloadStatus.Queued -> {
                OutlinedButton(
                    onClick = onStartOrResume,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CinemaHairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        tint = CinemaTextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (status is DownloadStatus.Error) "Retry Download" else "Download to Device",
                        color = CinemaTextPrimary
                    )
                }
            }
        }

        if (status is DownloadStatus.Error) {
            Text(
                text = status.message,
                style = MaterialTheme.typography.bodySmall,
                color = CinemaErrorRed
            )
        }

        // Full Raw Metadata & Source Details Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CinemaCardBg,
            border = BorderStroke(1.dp, CinemaHairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "SOURCE & FILE METADATA",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = CinemaViolet
                )
                MetadataLine("Original Filename", item.fileName)
                HorizontalDivider(color = CinemaHairline)
                MetadataLine("Telegram Sender ID", item.senderUserId.toString())
                HorizontalDivider(color = CinemaHairline)
                MetadataLine("Forwarded", EtaFormatter.formatEpochDateTime(item.receivedAtEpochSec))
                HorizontalDivider(color = CinemaHairline)
                MetadataLine("Storage Destination", folderLabel)
                HorizontalDivider(color = CinemaHairline)
                val statusLabel = when (status) {
                    is DownloadStatus.Idle -> "Ready"
                    is DownloadStatus.Queued -> "Queued #${status.position}"
                    is DownloadStatus.Downloading -> "Downloading"
                    is DownloadStatus.Reconnecting -> "Reconnecting stream..."
                    is DownloadStatus.SavingToFolder -> "Saving to Folder..."
                    is DownloadStatus.Paused -> "Paused"
                    is DownloadStatus.FloodWait -> "Rate Limited"
                    is DownloadStatus.Completed -> "Saved to Downloads"
                    is DownloadStatus.Error -> "Error"
                }
                MetadataLine(
                    label = "Status",
                    value = statusLabel,
                    valueColor = when (status) {
                        is DownloadStatus.Completed -> CinemaEmerald
                        is DownloadStatus.Downloading -> CinemaCyan
                        is DownloadStatus.Error -> CinemaErrorRed
                        else -> CinemaTextPrimary
                    }
                )
            }
        }
    }
}

@Composable
private fun LiveDownloadTelemetryCard(
    item: ForwardedMediaItem,
    taskState: DownloadTaskState?
) {
    val downloaded = taskState?.downloadedBytes ?: 0L
    val speed = taskState?.speedBytesPerSec ?: 0L
    val progress = taskState?.progress ?: 0f
    val pct = progress * 100f
    val etaText = when (val st = taskState?.status) {
        is DownloadStatus.Paused -> "Paused"
        is DownloadStatus.FloodWait -> {
            val sec = ((st.resumeAtEpochMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(1L)
            "Rate limited (${sec}s)"
        }
        else -> EtaFormatter.formatEta(item.fileSize, downloaded, speed)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CinemaCardBg,
        border = BorderStroke(1.dp, CinemaCyan.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = String.format(Locale.US, "%.1f%%", pct),
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = MaterialTheme.typography.titleMedium.fontSize,
                        fontWeight = FontWeight.Bold,
                        color = CinemaCyan
                    )
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = null,
                        tint = CinemaCyan,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = String.format(Locale.US, "%.2f MB/s", speed / (1024.0 * 1024.0)),
                        style = NyxTextStyles.TabularMono.copy(
                            fontSize = MaterialTheme.typography.labelLarge.fontSize,
                            color = CinemaCyan
                        )
                    )
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                color = CinemaCyan,
                trackColor = CinemaHairline,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(50))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${formatFileSize(downloaded)} / ${formatFileSize(item.fileSize)}",
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        color = CinemaTextMuted
                    )
                )
                Text(
                    text = etaText,
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        fontWeight = FontWeight.SemiBold,
                        color = CinemaTextPrimary
                    )
                )
            }
        }
    }
}

@Composable
private fun SeriesDetailsContent(
    folder: SeriesFolder,
    initialSeasonNumber: Int?,
    downloads: Map<String, DownloadTaskState>,
    onClose: () -> Unit,
    onStartOrResume: (ForwardedMediaItem) -> Unit,
    onPause: (String) -> Unit,
    onEnqueueBatch: (List<ForwardedMediaItem>) -> Unit,
    onPauseQueue: () -> Unit,
    onCancelQueue: () -> Unit,
    onPlay: (ForwardedMediaItem) -> Unit
) {
    val initialIndex = remember(folder.seriesTitle, initialSeasonNumber) {
        if (initialSeasonNumber == null) {
            0
        } else {
            folder.seasons.indexOfFirst { it.seasonNumber == initialSeasonNumber }.coerceAtLeast(0)
        }
    }
    var selectedSeasonIndex by remember(folder.seriesTitle, initialSeasonNumber) {
        mutableIntStateOf(initialIndex)
    }
    val seasonListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val seasonSummary = listOf(
        if (folder.seasons.size == 1) "1 Season" else "${folder.seasons.size} Seasons",
        "${folder.totalEpisodes} Episodes",
        formatFileSize(folder.totalSizeBytes)
    )

    DetailsBackdropHeader(
        title = folder.seriesTitle,
        artworkPath = folder.posterPath,
        subtitleTags = seasonSummary,
        onClose = onClose
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val allSeriesEpisodes = remember(folder) {
            folder.seasons.flatMap { it.episodes }.map { it.item }
        }
        val activeOrQueuedInSeries = allSeriesEpisodes.filter { ep ->
            val st = downloads[ep.itemKey]?.status
            st is DownloadStatus.Downloading || st is DownloadStatus.FloodWait || st is DownloadStatus.Queued
        }

        // Live Batch Status Banner when series/season batch is running
        if (activeOrQueuedInSeries.isNotEmpty()) {
            val activeTask = activeOrQueuedInSeries
                .mapNotNull { downloads[it.itemKey] }
                .firstOrNull { it.status is DownloadStatus.Downloading || it.status is DownloadStatus.FloodWait }
            val totalBatchBytes = activeOrQueuedInSeries.sumOf { it.fileSize }
            val downloadedBatchBytes = activeOrQueuedInSeries.sumOf {
                downloads[it.itemKey]?.downloadedBytes ?: 0L
            }
            val overallEta = EtaFormatter.formatEta(
                totalBytes = totalBatchBytes,
                downloadedBytes = downloadedBatchBytes,
                speedBytesPerSec = activeTask?.speedBytesPerSec ?: 0L
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = CinemaCardBg,
                border = BorderStroke(1.dp, CinemaCyan.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Sequential Queue • ${activeOrQueuedInSeries.size} Remaining",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = CinemaCyan
                        )
                        Text(
                            text = overallEta,
                            style = NyxTextStyles.TabularMono.copy(
                                fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                color = CinemaTextPrimary
                            )
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onPauseQueue,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CinemaHairline),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Pause Queue", color = CinemaTextPrimary)
                        }
                        OutlinedButton(
                            onClick = onCancelQueue,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CinemaErrorRed.copy(alpha = 0.45f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cancel Remaining", color = CinemaErrorRed)
                        }
                    }
                }
            }
        }

        // Download All Seasons button for multi-season shows
        if (folder.seasons.size > 1) {
            val remainingAll = allSeriesEpisodes.filter { ep ->
                downloads[ep.itemKey]?.status !is DownloadStatus.Completed
            }
            if (remainingAll.isNotEmpty()) {
                val remainingBytes = remainingAll.sumOf { it.fileSize }
                OutlinedButton(
                    onClick = { onEnqueueBatch(remainingAll) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CinemaViolet.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        tint = CinemaViolet,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Download All Seasons (${remainingAll.size} Eps • ${formatFileSize(remainingBytes)})",
                        color = CinemaTextPrimary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        val selectedSeason = folder.seasons.getOrNull(selectedSeasonIndex.coerceIn(0, (folder.seasons.size - 1).coerceAtLeast(0)))

        // Horizontal Selectable Season List
        if (folder.seasons.isNotEmpty()) {
            LazyRow(
                state = seasonListState,
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 2.dp)
            ) {
                itemsIndexed(
                    items = folder.seasons,
                    key = { _, season -> season.seasonNumber }
                ) { idx, season ->
                    val isSelected = idx == selectedSeasonIndex
                    SeasonPillCard(
                        season = season,
                        isSelected = isSelected,
                        onClick = {
                            selectedSeasonIndex = idx
                            coroutineScope.launch {
                                val targetIdx = (idx - 1).coerceAtLeast(0)
                                seasonListState.animateScrollToItem(targetIdx)
                            }
                        }
                    )
                }
            }
        }

        // One-Tap Download Season button + Animated 120 FPS Episode List
        if (selectedSeason != null) {
            val remainingInSeason = selectedSeason.episodes
                .map { it.item }
                .filter { downloads[it.itemKey]?.status !is DownloadStatus.Completed }

            if (remainingInSeason.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CinemaEmerald.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, CinemaEmerald.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = CinemaEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Season ${selectedSeason.seasonNumber} Downloaded ✓",
                            style = MaterialTheme.typography.labelMedium,
                            color = CinemaEmerald,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else {
                val seasonBytes = remainingInSeason.sumOf { it.fileSize }
                Button(
                    onClick = { onEnqueueBatch(remainingInSeason) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CinemaViolet,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Download Season ${selectedSeason.seasonNumber} (${remainingInSeason.size} Eps • ${formatFileSize(seasonBytes)})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            AnimatedContent(
                targetState = selectedSeason,
                contentKey = { it.seasonNumber },
                transitionSpec = {
                    val forward = targetState.seasonNumber >= initialState.seasonNumber
                    val slideSpec = tween<androidx.compose.ui.unit.IntOffset>(
                        durationMillis = 220,
                        easing = FastOutSlowInEasing
                    )
                    val fadeInSpec = tween<Float>(durationMillis = 200, easing = FastOutSlowInEasing)
                    val fadeOutSpec = tween<Float>(durationMillis = 160, easing = FastOutSlowInEasing)

                    val enter = slideInHorizontally(animationSpec = slideSpec) { width ->
                        if (forward) width / 3 else -width / 3
                    } + fadeIn(animationSpec = fadeInSpec)
                    val exit = slideOutHorizontally(animationSpec = slideSpec) { width ->
                        if (forward) -width / 3 else width / 3
                    } + fadeOut(animationSpec = fadeOutSpec)

                    (enter togetherWith exit).using(
                        SizeTransform(
                            clip = false,
                            sizeAnimationSpec = { _, _ ->
                                tween(durationMillis = 220, easing = FastOutSlowInEasing)
                            }
                        )
                    )
                },
                label = "seasonEpisodeTransition"
            ) { seasonState ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    seasonState.episodes.forEach { ep ->
                        key(ep.item.messageId) {
                            DetailsEpisodeCard(
                                episode = ep,
                                taskState = downloads[ep.item.itemKey],
                                onStartOrResume = { onStartOrResume(ep.item) },
                                onPause = { onPause(ep.item.itemKey) },
                                onPlay = { onPlay(ep.item) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonPillCard(
    season: SeasonGroup,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val springSpecColor = spring<Color>(
        stiffness = Spring.StiffnessMediumLow,
        dampingRatio = Spring.DampingRatioNoBouncy
    )
    val springSpecDp = spring<androidx.compose.ui.unit.Dp>(
        stiffness = Spring.StiffnessMediumLow,
        dampingRatio = Spring.DampingRatioNoBouncy
    )

    val containerColor by animateColorAsState(
        targetValue = if (isSelected) CinemaCardBg else CinemaCardBg.copy(alpha = 0.65f),
        animationSpec = springSpecColor,
        label = "seasonContainerColor"
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) CinemaTextPrimary else CinemaTextMuted,
        animationSpec = springSpecColor,
        label = "seasonTextColor"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isSelected) 1.5.dp else 1.dp,
        animationSpec = springSpecDp,
        label = "seasonBorderWidth"
    )
    val indicatorWidth by animateDpAsState(
        targetValue = if (isSelected) 36.dp else 0.dp,
        animationSpec = springSpecDp,
        label = "seasonIndicatorWidth"
    )

    val borderBrush = remember(isSelected) {
        if (isSelected) {
            Brush.horizontalGradient(listOf(CinemaViolet, CinemaCyan))
        } else {
            Brush.horizontalGradient(listOf(CinemaHairline, CinemaHairline))
        }
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(borderWidth, borderBrush),
        modifier = Modifier.bounceClick(targetScale = 0.95f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Season ${season.seasonNumber}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = textColor,
                    maxLines = 1
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isSelected) CinemaCyan.copy(alpha = 0.16f) else CinemaObsidian.copy(alpha = 0.6f),
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) CinemaCyan.copy(alpha = 0.45f) else CinemaHairline
                    )
                ) {
                    Text(
                        text = "${season.episodes.size} Eps",
                        style = NyxTextStyles.TabularMono.copy(
                            fontSize = MaterialTheme.typography.labelSmall.fontSize,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelected) CinemaCyan else CinemaTextMuted
                        ),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .width(indicatorWidth)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (isSelected) CinemaCyan else Color.Transparent)
            )
        }
    }
}

@Composable
private fun DetailsEpisodeCard(
    episode: EpisodeItem,
    taskState: DownloadTaskState?,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onPlay: () -> Unit
) {
    val item = episode.item
    val status = taskState?.status ?: DownloadStatus.Idle
    val downloaded = taskState?.downloadedBytes ?: 0L
    val speed = taskState?.speedBytesPerSec ?: 0L

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CinemaCardBg,
        border = BorderStroke(1.dp, CinemaHairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = CinemaViolet.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, CinemaViolet.copy(alpha = 0.45f)),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = String.format(Locale.US, "E%02d", episode.episodeNumber),
                            style = NyxTextStyles.TabularMono.copy(
                                fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                fontWeight = FontWeight.Bold,
                                color = CinemaViolet
                            )
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = episode.episodeTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = CinemaTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = formatFileSize(item.fileSize),
                        style = NyxTextStyles.TabularMono.copy(
                            fontSize = MaterialTheme.typography.labelSmall.fontSize,
                            color = CinemaTextMuted
                        )
                    )
                }

                when (status) {
                    is DownloadStatus.Completed -> {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = CinemaEmerald.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, CinemaEmerald.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "Saved ✓",
                                style = MaterialTheme.typography.labelSmall,
                                color = CinemaEmerald,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    is DownloadStatus.Queued -> {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = CinemaViolet.copy(alpha = 0.2f),
                            border = BorderStroke(1.dp, CinemaViolet.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = "Queued #${status.position}",
                                style = NyxTextStyles.TabularMono.copy(
                                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                    color = CinemaCyan
                                ),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    is DownloadStatus.Downloading -> {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = CinemaCyan.copy(alpha = 0.15f),
                            border = BorderStroke(1.dp, CinemaCyan.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "Downloading",
                                style = MaterialTheme.typography.labelSmall,
                                color = CinemaCyan,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    is DownloadStatus.Paused -> {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = CinemaHairline
                        ) {
                            Text(
                                text = "Paused",
                                style = MaterialTheme.typography.labelSmall,
                                color = CinemaTextMuted,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    else -> Unit
                }
            }

            if (status is DownloadStatus.Downloading ||
                status is DownloadStatus.Paused ||
                status is DownloadStatus.FloodWait
            ) {
                EpisodeProgressSection(
                    totalSizeBytes = item.fileSize,
                    status = status,
                    downloadedBytes = downloaded,
                    speedBytesPerSec = speed,
                    progress = taskState?.progress ?: 0f
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPlay,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CinemaViolet,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Stream", style = MaterialTheme.typography.labelMedium)
                }

                when (status) {
                    is DownloadStatus.Downloading, is DownloadStatus.FloodWait, is DownloadStatus.Reconnecting -> {
                        OutlinedButton(
                            onClick = onPause,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CinemaHairline),
                            modifier = Modifier.height(38.dp)
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = "Pause", tint = CinemaTextPrimary, modifier = Modifier.size(16.dp))
                        }
                    }

                    is DownloadStatus.Completed -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CinemaEmerald.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, CinemaEmerald.copy(alpha = 0.45f)),
                            modifier = Modifier.height(38.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Downloaded",
                                    tint = CinemaEmerald,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Downloaded",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = CinemaEmerald
                                )
                            }
                        }
                    }

                    is DownloadStatus.Queued, is DownloadStatus.SavingToFolder -> Unit

                    is DownloadStatus.Idle, is DownloadStatus.Paused, is DownloadStatus.Error -> {
                        OutlinedButton(
                            onClick = onStartOrResume,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CinemaHairline),
                            modifier = Modifier.height(38.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = "Download", tint = CinemaCyan, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeProgressSection(
    totalSizeBytes: Long,
    status: DownloadStatus,
    downloadedBytes: Long,
    speedBytesPerSec: Long,
    progress: Float
) {
    val eta = if (status is DownloadStatus.Paused) {
        "Paused"
    } else {
        EtaFormatter.formatEta(totalSizeBytes, downloadedBytes, speedBytesPerSec)
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        LinearProgressIndicator(
            progress = { progress },
            color = CinemaCyan,
            trackColor = CinemaHairline,
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(50))
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = String.format(Locale.US, "%.1f MB/s", speedBytesPerSec / (1024.0 * 1024.0)),
                style = NyxTextStyles.TabularMono.copy(
                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                    color = CinemaCyan
                )
            )
            Text(
                text = eta,
                style = NyxTextStyles.TabularMono.copy(
                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                    color = CinemaTextMuted
                )
            )
        }
    }
}

@Composable
private fun MetadataLine(
    label: String,
    value: String,
    valueColor: Color = CinemaTextPrimary
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = CinemaTextMuted
        )
        Text(
            text = value,
            style = NyxTextStyles.TabularMono.copy(
                fontSize = MaterialTheme.typography.bodySmall.fontSize,
                color = valueColor
            )
        )
    }
}

internal fun posterPaletteForTitle(title: String): List<Color> {
    val palettes = listOf(
        listOf(Color(0xFF2B1E5C), Color(0xFF14161F), Color(0xFF0A2E3D)),
        listOf(Color(0xFF1A2459), Color(0xFF14161F), Color(0xFF063A34)),
        listOf(Color(0xFF3A1C4A), Color(0xFF14161F), Color(0xFF1B2B5A)),
        listOf(Color(0xFF0E344B), Color(0xFF14161F), Color(0xFF2E1E59))
    )
    val idx = abs(title.hashCode()) % palettes.size
    return palettes[idx]
}
