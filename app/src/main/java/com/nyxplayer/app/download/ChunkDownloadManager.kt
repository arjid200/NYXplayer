package com.nyxplayer.app.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.compose.runtime.Immutable
import com.nyxplayer.app.security.HeaderCheckResult
import com.nyxplayer.app.security.MediaSecurityValidator
import com.nyxplayer.app.storage.LocalLibraryManager
import com.nyxplayer.app.storage.LocalMediaFile
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.tdlib.TdException
import com.nyxplayer.app.tdlib.TdlibManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.drinkless.tdlib.TdApi
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.StringReader
import java.io.StringWriter
import java.util.Properties
import java.util.TreeMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.exp
import kotlin.math.min

@Immutable
sealed interface DownloadStatus {
    data object Idle : DownloadStatus
    data class Queued(val position: Int) : DownloadStatus
    data object Downloading : DownloadStatus
    data object Reconnecting : DownloadStatus
    data object SavingToFolder : DownloadStatus
    data object Paused : DownloadStatus
    data class FloodWait(val resumeAtEpochMs: Long) : DownloadStatus
    data class Completed(val savedLocation: String) : DownloadStatus
    data class Error(val message: String) : DownloadStatus
}

@Immutable
data class DownloadTaskState(
    val itemKey: String,
    val item: ForwardedMediaItem,
    val status: DownloadStatus = DownloadStatus.Idle,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = item.fileSize,
    val speedBytesPerSec: Long = 0L
) {
    val progress: Float
        get() = if (totalBytes > 0L) {
            (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

data class DownloadMeta(
    val fileSize: Long,
    val fileName: String,
    val mimeType: String,
    val downloadedBytes: Long
)

class ChunkDownloadManager private constructor(
    private val appContext: Context?,
    private val tdlibManager: TdlibManager?,
    private val localLibraryManager: LocalLibraryManager?,
    private val workDirOverride: File?
) {
    constructor(
        context: Context,
        tdlibManager: TdlibManager,
        localLibraryManager: LocalLibraryManager? = null
    ) : this(
        appContext = context.applicationContext,
        tdlibManager = tdlibManager,
        localLibraryManager = localLibraryManager,
        workDirOverride = null
    )

    internal constructor(workDir: File) : this(
        appContext = null,
        tdlibManager = null,
        localLibraryManager = null,
        workDirOverride = workDir
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val workDir: File
        get() = (workDirOverride ?: File(requireNotNull(appContext).cacheDir, "nyx_downloads"))
            .apply { mkdirs() }

    private val _downloads = MutableStateFlow<Map<String, DownloadTaskState>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadTaskState>> = _downloads.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val batchQueue = ArrayDeque<ForwardedMediaItem>()
    private val batchQueueMutex = Mutex()
    private var batchWorkerJob: Job? = null
    private val globalFloodWaitUntilMs = AtomicLong(0L)

    fun startOrResume(item: ForwardedMediaItem, targetFileNameOverride: String? = null) {
        val key = item.itemKey
        if (activeJobs[key]?.isActive == true) return

        val existing = _downloads.value[key]
        if (targetFileNameOverride == null && existing?.status is DownloadStatus.Completed) return

        if (targetFileNameOverride == null && activeJobs.entries.any { it.key != key && it.value.isActive }) {
            enqueueOrderedBatch(listOf(item))
            return
        }

        if (existing?.status is DownloadStatus.Error) {
            updateTask(key, item) {
                it.copy(
                    status = DownloadStatus.Downloading,
                    speedBytesPerSec = 0L
                )
            }
        }

        val context = requireNotNull(appContext)
        val availableBytes = StatFs(context.filesDir.absolutePath).availableBytes
        if (!hasEnoughStorage(availableBytes, item.fileSize)) {
            val required = requiredStorageBytes(item.fileSize)
            updateTask(key, item) {
                it.copy(
                    status = DownloadStatus.Error(
                        "Insufficient storage: need ${formatBytes(required)}, available ${formatBytes(availableBytes)}"
                    ),
                    speedBytesPerSec = 0L
                )
            }
            return
        }

        val job = scope.launch {
            runDownload(item, targetFileNameOverride)
        }
        activeJobs[key] = job
        job.invokeOnCompletion {
            activeJobs.remove(key)
        }
    }

    fun pause(itemKey: String) {
        activeJobs.remove(itemKey)?.cancel()
        val state = _downloads.value[itemKey] ?: return
        if (state.status is DownloadStatus.Downloading || state.status is DownloadStatus.FloodWait) {
            writeMeta(
                metaFileFor(itemKey),
                DownloadMeta(
                    fileSize = state.totalBytes,
                    fileName = state.item.fileName,
                    mimeType = state.item.mimeType,
                    downloadedBytes = state.downloadedBytes
                )
            )
            tdlibManager?.let { manager ->
                scope.launch {
                    manager.sendRequest(TdApi.CancelDownloadFile(state.item.fileId, false))
                }
            }
            _downloads.update { current ->
                val existing = current[itemKey] ?: return@update current
                current + (itemKey to existing.copy(status = DownloadStatus.Paused, speedBytesPerSec = 0L))
            }
        }
    }

    fun enqueueOrderedBatch(items: List<ForwardedMediaItem>) {
        if (items.isEmpty()) return
        scope.launch {
            val added = batchQueueMutex.withLock {
                val completedKeys = _downloads.value
                    .filterValues { it.status is DownloadStatus.Completed }
                    .keys + items.filter { localLibraryManager?.findMatch(it) != null }
                    .map { it.itemKey }
                val activeOrQueuedKeys = _downloads.value
                    .filterValues {
                        it.status is DownloadStatus.Downloading ||
                            it.status is DownloadStatus.FloodWait ||
                            it.status is DownloadStatus.Queued
                    }
                    .keys + batchQueue.map { it.itemKey }

                val toAdd = filterBatchCandidates(
                    items = items,
                    completedKeys = completedKeys,
                    activeOrQueuedKeys = activeOrQueuedKeys
                )
                if (toAdd.isEmpty()) return@withLock false

                batchQueue.addAll(toAdd)
                updateQueuedPositionsLocked()
                true
            }
            if (added) {
                ensureBatchWorkerRunning()
            }
        }
    }

    private fun ensureBatchWorkerRunning() {
        if (batchWorkerJob?.isActive == true) return
        batchWorkerJob = scope.launch {
            while (true) {
                val nextItem = batchQueueMutex.withLock {
                    if (batchQueue.isEmpty()) {
                        null
                    } else {
                        val popped = batchQueue.removeFirst()
                        updateQueuedPositionsLocked()
                        popped
                    }
                } ?: break

                val context = appContext ?: break
                val availableBytes = StatFs(context.filesDir.absolutePath).availableBytes
                if (!hasEnoughStorage(availableBytes, nextItem.fileSize)) {
                    val required = requiredStorageBytes(nextItem.fileSize)
                    updateTask(nextItem.itemKey, nextItem) {
                        it.copy(
                            status = DownloadStatus.Error(
                                "Insufficient storage: need ${formatBytes(required)}, available ${formatBytes(availableBytes)}"
                            ),
                            speedBytesPerSec = 0L
                        )
                    }
                    continue
                }

                val itemJob = launch {
                    runDownload(nextItem, targetFileNameOverride = null)
                }
                activeJobs[nextItem.itemKey] = itemJob
                try {
                    itemJob.join()
                } finally {
                    activeJobs.remove(nextItem.itemKey)
                }
            }
        }
    }

    private fun updateQueuedPositionsLocked() {
        if (batchQueue.isEmpty()) return
        _downloads.update { current ->
            val updated = current.toMutableMap()
            batchQueue.forEachIndexed { idx, item ->
                val existing = updated[item.itemKey]
                val preservedBytes = existing?.downloadedBytes ?: 0L
                updated[item.itemKey] = DownloadTaskState(
                    itemKey = item.itemKey,
                    item = item,
                    status = DownloadStatus.Queued(position = idx + 1),
                    downloadedBytes = preservedBytes,
                    totalBytes = item.fileSize,
                    speedBytesPerSec = 0L
                )
            }
            updated
        }
    }

    fun cancelQueue() {
        scope.launch {
            batchQueueMutex.withLock {
                batchQueue.clear()
            }
            _downloads.update { current ->
                current.filterValues { it.status !is DownloadStatus.Queued }
            }
        }
    }

    fun pauseAllDownloads() {
        batchWorkerJob?.cancel()
        batchWorkerJob = null
        scope.launch {
            batchQueueMutex.withLock {
                batchQueue.clear()
            }
        }
        val keys = (activeJobs.keys().toList() + _downloads.value.keys).distinct()
        keys.forEach { key ->
            val st = _downloads.value[key]?.status
            if (st is DownloadStatus.Queued) {
                _downloads.update { current -> current - key }
            } else {
                pause(key)
            }
        }
    }

    fun pauseAll() {
        pauseAllDownloads()
    }

    fun deleteCachedTask(item: ForwardedMediaItem) {
        val key = item.itemKey
        activeJobs.remove(key)?.cancel()
        metaFileFor(key).delete()
        tdlibManager?.let { manager ->
            scope.launch {
                manager.sendRequest(TdApi.DeleteFile(item.fileId))
            }
        }
        _downloads.update { current -> current - key }
    }

    internal fun seedActiveDownloadForTest(item: ForwardedMediaItem, downloadedBytes: Long) {
        _downloads.update { current ->
            current + (
                item.itemKey to DownloadTaskState(
                    itemKey = item.itemKey,
                    item = item,
                    status = DownloadStatus.Downloading,
                    downloadedBytes = downloadedBytes,
                    totalBytes = item.fileSize,
                    speedBytesPerSec = 5_000_000L
                )
            )
        }
    }

    fun restoreCheckpoints(items: List<ForwardedMediaItem>) {
        if (items.isEmpty()) return
        val itemMap = items.associateBy { it.itemKey }
        _downloads.update { current ->
            val updated = current.toMutableMap()
            for ((key, item) in itemMap) {
                if (updated.containsKey(key)) continue
                val metaFile = metaFileFor(key)
                if (metaFile.exists()) {
                    val meta = readMeta(metaFile) ?: continue
                    updated[key] = DownloadTaskState(
                        itemKey = key,
                        item = item,
                        status = DownloadStatus.Paused,
                        downloadedBytes = meta.downloadedBytes.coerceIn(0L, item.fileSize),
                        totalBytes = item.fileSize
                    )
                }
            }
            updated
        }
    }

    fun syncWithLocalLibrary(items: List<ForwardedMediaItem>, localFiles: List<LocalMediaFile>) {
        val localUriStrings = localFiles.map { it.mediaStoreUri.toString() }.toSet()
        _downloads.update { current ->
            val updated = current.toMutableMap()
            // Reset Completed entries whose backing local file was deleted
            val iterator = updated.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                val st = entry.value.status
                if (st is DownloadStatus.Completed &&
                    (st.savedLocation.startsWith("content://") || st.savedLocation.startsWith("file://")) &&
                    !localUriStrings.contains(st.savedLocation)
                ) {
                    iterator.remove()
                }
            }
            // Match items against persisted Downloads/NyxPlayer files
            for (item in items) {
                val key = item.itemKey
                val currentStatus = updated[key]?.status
                if (currentStatus is DownloadStatus.Downloading ||
                    currentStatus is DownloadStatus.FloodWait
                ) {
                    continue
                }
                val match = LocalLibraryManager.findMatchingLocalFile(
                    itemName = item.fileName,
                    itemSize = item.fileSize,
                    localFiles = localFiles
                )
                if (match != null) {
                    updated[key] = DownloadTaskState(
                        itemKey = key,
                        item = item,
                        status = DownloadStatus.Completed(match.mediaStoreUri.toString()),
                        downloadedBytes = item.fileSize,
                        totalBytes = item.fileSize,
                        speedBytesPerSec = 0L
                    )
                }
            }
            updated
        }
    }

    private suspend fun runDownload(
        initialItem: ForwardedMediaItem,
        targetFileNameOverride: String?
    ) {
        val manager = requireNotNull(tdlibManager)
        manager.sendRequest(
            TdApi.SetOption("use_storage_optimizer", TdApi.OptionValueBoolean(false))
        )
        val key = initialItem.itemKey
        if (!MediaSecurityValidator.isAllowedVideoMetadata(initialItem.fileName, initialItem.mimeType)) {
            updateTask(key, initialItem) {
                it.copy(
                    status = DownloadStatus.Error("Blocked Unsafe File: Unsupported or dangerous file type"),
                    speedBytesPerSec = 0L
                )
            }
            return
        }

        val metaFile = metaFileFor(key)
        val existingMeta = if (metaFile.exists()) readMeta(metaFile) else null

        val currentFileId = AtomicInteger(initialItem.fileId)
        val currentOffset = AtomicLong(
            existingMeta?.downloadedBytes?.coerceIn(0L, initialItem.fileSize) ?: 0L
        )
        val lastProgressAtMs = AtomicLong(System.currentTimeMillis())

        updateTask(key, initialItem) {
            it.copy(
                status = DownloadStatus.Downloading,
                downloadedBytes = currentOffset.get(),
                totalBytes = initialItem.fileSize,
                speedBytesPerSec = 0L
            )
        }

        try {
            val resolvedFid = manager.resolveActiveFileId(initialItem)
            if (resolvedFid > 0) {
                currentFileId.set(resolvedFid)
            }
            var completedFile: TdApi.File? = null
            var earlyHeaderVerified = false

            while (completedFile == null) {
                awaitGlobalFloodWaitIfNeeded(key, initialItem)

                val fid = currentFileId.get()
                val startOffset = currentOffset.get()
                val triggerResult = manager.sendRequest(
                    TdApi.DownloadFile(fid, DOWNLOAD_PRIORITY, startOffset, 0L, false)
                )

                if (triggerResult.isFailure) {
                    val throwable = triggerResult.exceptionOrNull()!!
                    if (throwable is TdException) {
                        when {
                            throwable.code == 429 -> {
                                val waitSec = parseFloodWaitSeconds(throwable.message) ?: 5L
                                triggerGlobalFloodWait(waitSec)
                                continue
                            }
                            throwable.code == 400 &&
                                (throwable.message.contains("FILE_REFERENCE_EXPIRED", ignoreCase = true) ||
                                    throwable.message.contains("File not found", ignoreCase = true)) -> {
                                val refreshed = manager.refreshFileReference(
                                    initialItem.chatId,
                                    initialItem.messageId
                                ) ?: manager.resolveActiveFileId(initialItem)
                                if (refreshed > 0) {
                                    currentFileId.set(refreshed)
                                    continue
                                }
                            }
                        }
                    }
                    throw throwable
                }
                val initialFile = triggerResult.getOrThrow()

                if (isFileVerifiedCompleted(initialFile, initialItem.fileSize)) {
                    completedFile = initialFile
                    break
                } else if (initialFile.local?.isDownloadingCompleted == true) {
                    // Stale TDLib cache entry (missing or smaller than expected size): purge and re-download from 0
                    manager.sendRequest(TdApi.DeleteFile(fid))
                    metaFile.delete()
                    currentOffset.set(0L)
                    continue
                }

                val baselineBytes = maxOf(
                    currentOffset.get(),
                    computeReportedDownloadedBytes(initialFile, initialItem.fileSize)
                )
                currentOffset.set(baselineBytes)
                var emaSpeed = 0.0
                var lastSampleBytes = baselineBytes
                var lastSampleTimeMs = System.currentTimeMillis()
                var lastMetaSavedBytes = baselineBytes

                val rangeLock = Any()
                val downloadedRanges = TreeMap<Long, Long>()
                var totalBytesReceived = if (baselineBytes > 0L) {
                    synchronized(rangeLock) {
                        mergeByteRange(downloadedRanges, 0L, baselineBytes.coerceAtMost(initialItem.fileSize))
                    }
                } else {
                    0L
                }
                val inFlightWindows = ConcurrentHashMap<Long, ChunkWindow>()
                val nextWindowOffset = AtomicLong(alignToWindow(baselineBytes))
                val finalFinalizeTriggered = AtomicBoolean(false)

                coroutineScope {
                    fun dispatchParallelWindows() {
                        val expectedTotal = initialItem.fileSize
                        if (expectedTotal <= 0L) return

                        // Prune windows whose [offset, offset + limit) is now covered in downloadedRanges
                        val coveredPrefixEnd = synchronized(rangeLock) {
                            downloadedRanges[0L] ?: 0L
                        }
                        val iter = inFlightWindows.entries.iterator()
                        while (iter.hasNext()) {
                            val win = iter.next().value
                            val isCovered = synchronized(rangeLock) {
                                isRangeCovered(downloadedRanges, win.offset, win.offset + win.limit)
                            }
                            if (isCovered || win.offset + win.limit <= coveredPrefixEnd) {
                                iter.remove()
                            }
                        }

                        // Always schedule Window 0 (offset = 0L, limit = 512 KB) first if not covered yet
                        val window0Covered = synchronized(rangeLock) {
                            val firstEnd = min(WINDOW_SIZE, expectedTotal)
                            isRangeCovered(downloadedRanges, 0L, firstEnd)
                        }
                        if (!window0Covered && !inFlightWindows.containsKey(0L)) {
                            val limit0 = min(WINDOW_SIZE, expectedTotal)
                            val win0 = ChunkWindow(0L, limit0)
                            inFlightWindows[0L] = win0
                            if (nextWindowOffset.get() < limit0) {
                                nextWindowOffset.set(limit0)
                            }
                            launch {
                                awaitGlobalFloodWaitIfNeeded(key, initialItem)
                                val res = manager.sendRequest(
                                    TdApi.DownloadFile(
                                        currentFileId.get(),
                                        DOWNLOAD_PRIORITY,
                                        0L,
                                        limit0,
                                        false
                                    )
                                )
                                if (res.isFailure) {
                                    val err = res.exceptionOrNull()
                                    if (err is TdException && err.code == 429) {
                                        val waitSec = parseFloodWaitSeconds(err.message) ?: 5L
                                        triggerGlobalFloodWait(waitSec)
                                        inFlightWindows.remove(0L)
                                    }
                                }
                            }
                        }

                        while (inFlightWindows.size < MAX_PARALLEL_WINDOWS) {
                            val offset = nextWindowOffset.get()
                            if (offset >= expectedTotal) {
                                if (inFlightWindows.isEmpty() && finalFinalizeTriggered.compareAndSet(false, true)) {
                                    launch {
                                        awaitGlobalFloodWaitIfNeeded(key, initialItem)
                                        manager.sendRequest(
                                            TdApi.DownloadFile(
                                                currentFileId.get(),
                                                DOWNLOAD_PRIORITY,
                                                0L,
                                                0L,
                                                false
                                            )
                                        )
                                    }
                                }
                                break
                            }
                            val nextStep = offset + WINDOW_SIZE
                            if (!nextWindowOffset.compareAndSet(offset, nextStep)) {
                                continue
                            }
                            val alreadyCovered = synchronized(rangeLock) {
                                isRangeCovered(downloadedRanges, offset, min(nextStep, expectedTotal))
                            }
                            if (alreadyCovered) continue

                            val limit = min(WINDOW_SIZE, expectedTotal - offset)
                            val window = ChunkWindow(offset, limit)
                            inFlightWindows[offset] = window
                            launch {
                                awaitGlobalFloodWaitIfNeeded(key, initialItem)
                                val res = manager.sendRequest(
                                    TdApi.DownloadFile(
                                        currentFileId.get(),
                                        DOWNLOAD_PRIORITY,
                                        window.offset,
                                        window.limit,
                                        false
                                    )
                                )
                                if (res.isFailure) {
                                    val err = res.exceptionOrNull()
                                    if (err is TdException && err.code == 429) {
                                        val waitSec = parseFloodWaitSeconds(err.message) ?: 5L
                                        triggerGlobalFloodWait(waitSec)
                                        inFlightWindows.remove(window.offset)
                                        nextWindowOffset.updateAndGet { cur -> min(cur, window.offset) }
                                    } else if (err is TdException &&
                                        err.code == 400 &&
                                        (err.message.contains("FILE_REFERENCE_EXPIRED", ignoreCase = true) ||
                                            err.message.contains("File not found", ignoreCase = true))
                                    ) {
                                        val refreshed = manager.refreshFileReference(
                                            initialItem.chatId,
                                            initialItem.messageId
                                        ) ?: manager.resolveActiveFileId(initialItem)
                                        if (refreshed > 0) {
                                            currentFileId.set(refreshed)
                                        }
                                        inFlightWindows.remove(window.offset)
                                        nextWindowOffset.updateAndGet { cur -> min(cur, window.offset) }
                                    }
                                }
                            }
                        }
                    }

                    dispatchParallelWindows()

                    val watchdogJob = launch {
                        while (true) {
                            delay(WATCHDOG_POLL_MS)
                            val now = System.currentTimeMillis()
                            if (now < globalFloodWaitUntilMs.get()) continue
                            if (now - lastProgressAtMs.get() >= STALL_TIMEOUT_MS) {
                                updateTask(key, initialItem) {
                                    it.copy(
                                        status = DownloadStatus.Reconnecting,
                                        speedBytesPerSec = 0L
                                    )
                                }
                                val oldFid = currentFileId.get()
                                manager.sendRequest(TdApi.CancelDownloadFile(oldFid, false))
                                val refreshed = manager.refreshFileReference(
                                    initialItem.chatId,
                                    initialItem.messageId
                                )
                                if (refreshed != null) {
                                    currentFileId.set(refreshed)
                                }
                                inFlightWindows.clear()
                                val resumePrefix = synchronized(rangeLock) { downloadedRanges[0L] ?: currentOffset.get() }
                                nextWindowOffset.set(alignToWindow(resumePrefix))
                                finalFinalizeTriggered.set(false)
                                dispatchParallelWindows()
                                lastProgressAtMs.set(System.currentTimeMillis())
                            }
                        }
                    }

                    try {
                        completedFile = manager.fileUpdates
                            .filter { it.id == currentFileId.get() }
                            .filter { file ->
                                val local = file.local
                                val mergedTotal = if (local != null && initialItem.fileSize > 0L) {
                                    synchronized(rangeLock) {
                                        if (local.downloadedPrefixSize > 0L) {
                                            mergeByteRange(
                                                downloadedRanges,
                                                0L,
                                                local.downloadedPrefixSize.coerceAtMost(initialItem.fileSize)
                                            )
                                        }
                                        if (local.downloadedPrefixSize > 0L && local.downloadOffset >= 0L) {
                                            val end = (local.downloadOffset + local.downloadedPrefixSize)
                                                .coerceAtMost(initialItem.fileSize)
                                            mergeByteRange(downloadedRanges, local.downloadOffset, end)
                                        }
                                        if (local.downloadedSize > 0L) {
                                            mergeByteRange(
                                                downloadedRanges,
                                                0L,
                                                local.downloadedSize.coerceAtMost(initialItem.fileSize)
                                            )
                                        }
                                        totalCoveredBytes(downloadedRanges)
                                    }
                                } else {
                                    computeReportedDownloadedBytes(file, initialItem.fileSize)
                                }
                                totalBytesReceived = maxOf(
                                    totalBytesReceived,
                                    mergedTotal,
                                    computeReportedDownloadedBytes(file, initialItem.fileSize)
                                )
                                val downloaded = totalBytesReceived
                                val prev = currentOffset.get()
                                if (downloaded > prev) {
                                    currentOffset.set(downloaded)
                                    lastProgressAtMs.set(System.currentTimeMillis())
                                    dispatchParallelWindows()
                                }

                                val localInfo = file.local
                                val hasPrefixReady = localInfo != null &&
                                    localInfo.path.isNotBlank() &&
                                    (localInfo.isDownloadingCompleted ||
                                        (localInfo.downloadOffset == 0L &&
                                            localInfo.downloadedPrefixSize >= MediaSecurityValidator.HEADER_INSPECT_BYTES))
                                if (!earlyHeaderVerified && hasPrefixReady && localInfo != null) {
                                    val candidate = File(localInfo.path)
                                    when (val check = MediaSecurityValidator.verifyFileHeader(candidate)) {
                                        is HeaderCheckResult.Valid -> earlyHeaderVerified = true
                                        is HeaderCheckResult.PendingPrefixBytes -> Unit
                                        is HeaderCheckResult.Blocked -> {
                                            manager.sendRequest(TdApi.CancelDownloadFile(fid, false))
                                            manager.sendRequest(TdApi.DeleteFile(fid))
                                            metaFile.delete()
                                            throw IllegalStateException("Blocked Unsafe File: ${check.reason}")
                                        }
                                    }
                                }

                                val now = System.currentTimeMillis()
                                val dtMs = now - lastSampleTimeMs
                                if (dtMs >= SPEED_SAMPLE_INTERVAL_MS) {
                                    val deltaBytes = (downloaded - lastSampleBytes).coerceAtLeast(0L)
                                    emaSpeed = computeRampedDisplaySpeed(
                                        previousDisplayBytesPerSec = emaSpeed,
                                        deltaBytes = deltaBytes,
                                        elapsedMs = dtMs
                                    )
                                    lastSampleBytes = downloaded
                                    lastSampleTimeMs = now

                                    if (downloaded - lastMetaSavedBytes >= META_CHECKPOINT_INTERVAL_BYTES) {
                                        writeMeta(
                                            metaFile,
                                            DownloadMeta(
                                                fileSize = initialItem.fileSize,
                                                fileName = initialItem.fileName,
                                                mimeType = initialItem.mimeType,
                                                downloadedBytes = downloaded
                                            )
                                        )
                                        lastMetaSavedBytes = downloaded
                                    }

                                    updateTask(key, initialItem) {
                                        it.copy(
                                            status = DownloadStatus.Downloading,
                                            downloadedBytes = downloaded,
                                            speedBytesPerSec = emaSpeed.toLong()
                                        )
                                    }
                                }

                                isFileVerifiedCompleted(file, initialItem.fileSize)
                            }
                            .first()
                    } finally {
                        watchdogJob.cancel()
                    }
                }
            }

            val finalFile = completedFile ?: error("Download did not complete")
            val sourcePath = finalFile.local?.path.orEmpty()
            val sourceFile = File(sourcePath)
            if (sourcePath.isBlank() || !sourceFile.exists()) {
                error("TDLib local file missing at completion")
            }

            when (val headerCheck = MediaSecurityValidator.verifyFileHeader(sourceFile)) {
                is HeaderCheckResult.Valid, is HeaderCheckResult.PendingPrefixBytes -> Unit
                is HeaderCheckResult.Blocked -> {
                    manager.sendRequest(TdApi.DeleteFile(finalFile.id))
                    metaFile.delete()
                    error("Blocked Unsafe File: ${headerCheck.reason}")
                }
            }

            val outputName = MediaSecurityValidator.sanitizeFileName(
                targetFileNameOverride ?: initialItem.fileName
            )
            val resolvedMime = resolveVideoMimeType(outputName, initialItem.mimeType)

            updateTask(key, initialItem) {
                it.copy(
                    status = DownloadStatus.SavingToFolder,
                    downloadedBytes = sourceFile.length(),
                    speedBytesPerSec = 0L
                )
            }

            val publishedResult = publishToDownloads(sourceFile, outputName, resolvedMime)
            metaFile.delete()
            // Only delete TDLib's internal copy after verifying the public/selected folder copy succeeded
            manager.sendRequest(TdApi.DeleteFile(finalFile.id))
            manager.markLocalSavedUri(key, publishedResult.uri.toString())
            localLibraryManager?.onFilePublished(
                uri = publishedResult.uri,
                displayName = outputName,
                sizeBytes = publishedResult.verifiedBytes,
                mimeType = resolvedMime
            )

            updateTask(key, initialItem) {
                it.copy(
                    status = DownloadStatus.Completed(publishedResult.uri.toString()),
                    downloadedBytes = initialItem.fileSize,
                    speedBytesPerSec = 0L
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            updateTask(key, initialItem) {
                it.copy(
                    status = DownloadStatus.Error(e.message ?: "Download failed"),
                    speedBytesPerSec = 0L
                )
            }
        }
    }

    private fun isFileVerifiedCompleted(file: TdApi.File, expectedSize: Long): Boolean {
        val local = file.local ?: return false
        val path = local.path
        if (!local.isDownloadingCompleted || path.isNullOrBlank()) return false
        val cachedFile = File(path)
        return isFileVerifiedCompleted(
            isDownloadingCompleted = local.isDownloadingCompleted,
            localPath = path,
            fileExists = cachedFile.exists() && cachedFile.isFile,
            fileLength = if (cachedFile.exists()) cachedFile.length() else 0L,
            expectedSize = expectedSize,
            tdFileSize = file.size
        )
    }

    private fun computeReportedDownloadedBytes(file: TdApi.File, totalSize: Long): Long {
        val local = file.local ?: return 0L
        if (local.isDownloadingCompleted) return totalSize
        val prefixEnd = local.downloadOffset + local.downloadedPrefixSize
        return maxOf(prefixEnd, local.downloadedSize).coerceIn(0L, totalSize)
    }

    private fun triggerGlobalFloodWait(waitSeconds: Long) {
        val resumeAt = System.currentTimeMillis() + (waitSeconds + 1L) * 1000L
        globalFloodWaitUntilMs.updateAndGet { prev -> maxOf(prev, resumeAt) }
    }

    private suspend fun awaitGlobalFloodWaitIfNeeded(itemKey: String, item: ForwardedMediaItem) {
        while (true) {
            val resumeAt = globalFloodWaitUntilMs.get()
            val remaining = resumeAt - System.currentTimeMillis()
            if (remaining <= 0L) break

            updateTask(itemKey, item) {
                it.copy(
                    status = DownloadStatus.FloodWait(resumeAt),
                    speedBytesPerSec = 0L
                )
            }
            delay(min(remaining, 1_000L))
        }
        updateTask(itemKey, item) {
            if (it.status is DownloadStatus.FloodWait) {
                it.copy(status = DownloadStatus.Downloading)
            } else {
                it
            }
        }
    }

    private data class PublishedExport(
        val uri: Uri,
        val verifiedBytes: Long
    )

    private fun resolveVideoMimeType(fileName: String, fallbackMime: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(java.util.Locale.US)
        return when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "ts" -> "video/mp2t"
            "flv" -> "video/x-flv"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: fallbackMime.takeIf { it.startsWith("video/", ignoreCase = true) }
                ?: "video/mp4"
        }
    }

    private fun copyStreamBuffered(sourceFile: File, out: java.io.OutputStream): Long {
        var totalCopied = 0L
        val buffer = ByteArray(256 * 1024)
        FileInputStream(sourceFile).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                out.write(buffer, 0, read)
                totalCopied += read
            }
        }
        out.flush()
        return totalCopied
    }

    private fun verifyPublishedUriSize(
        resolver: android.content.ContentResolver,
        uri: Uri,
        expectedBytes: Long
    ): Long {
        val fdSize = runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }.getOrDefault(-1L)
        if (fdSize > 0L) {
            if (expectedBytes > 0L && fdSize != expectedBytes) {
                throw IllegalStateException("Export size mismatch: wrote $fdSize of $expectedBytes bytes")
            }
            return fdSize
        }

        val queriedSize = runCatching {
            resolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                        if (idx >= 0) cursor.getLong(idx) else -1L
                    } else {
                        -1L
                    }
                } ?: -1L
        }.getOrDefault(-1L)
        if (queriedSize <= 0L) {
            throw IllegalStateException("Exported file is empty or unreadable at $uri")
        }
        if (expectedBytes > 0L && queriedSize != expectedBytes) {
            throw IllegalStateException("Export size mismatch: wrote $queriedSize of $expectedBytes bytes")
        }
        return queriedSize
    }

    private fun deleteZeroByteLeftoverInSaf(
        resolver: android.content.ContentResolver,
        treeUri: Uri,
        parentDocId: String,
        targetName: String
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE
        )
        runCatching {
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                while (cursor.moveToNext()) {
                    val docId = if (idCol >= 0) cursor.getString(idCol) else null
                    val name = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else -1L
                    if (docId != null && name == targetName && size == 0L) {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        DocumentsContract.deleteDocument(resolver, docUri)
                    }
                }
            }
        }
    }

    private fun publishToDownloads(
        sourceFile: File,
        outputFileName: String,
        resolvedMime: String
    ): PublishedExport {
        val expectedBytes = sourceFile.length()
        if (!sourceFile.exists() || expectedBytes <= 0L) {
            throw IllegalStateException("Source file is empty or missing before export")
        }
        val context = requireNotNull(appContext)
        val resolver = context.contentResolver
        val customTree = localLibraryManager?.customFolderUri()
        if (customTree != null) {
            val hasWriteGrant = resolver.persistedUriPermissions.any {
                it.uri == customTree && it.isWritePermission
            }
            if (!hasWriteGrant) {
                throw IllegalStateException("Selected folder permission lost — re-select folder in Settings")
            }
            val treeDocId = DocumentsContract.getTreeDocumentId(customTree)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(customTree, treeDocId)
            deleteZeroByteLeftoverInSaf(resolver, customTree, treeDocId, outputFileName)
            val createdUri = DocumentsContract.createDocument(
                resolver,
                parentDocUri,
                resolvedMime,
                outputFileName
            ) ?: throw IllegalStateException("Failed to write file to storage: $outputFileName")

            try {
                val copiedBytes = resolver.openOutputStream(createdUri)?.use { out ->
                    copyStreamBuffered(sourceFile, out)
                } ?: throw IllegalStateException("Failed to open output stream for $createdUri")
                if (copiedBytes != expectedBytes) {
                    throw IllegalStateException("Incomplete copy to selected folder: $copiedBytes / $expectedBytes bytes")
                }
                val verifiedBytes = verifyPublishedUriSize(resolver, createdUri, expectedBytes)
                return PublishedExport(createdUri, verifiedBytes)
            } catch (e: Exception) {
                runCatching { DocumentsContract.deleteDocument(resolver, createdUri) }
                throw e
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, outputFileName)
                put(MediaStore.MediaColumns.MIME_TYPE, resolvedMime)
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOWNLOADS}/NyxPlayer"
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Failed to create MediaStore entry for $outputFileName")

            try {
                val copiedBytes = resolver.openOutputStream(uri)?.use { out ->
                    copyStreamBuffered(sourceFile, out)
                } ?: throw IllegalStateException("Failed to open output stream for $uri")
                if (copiedBytes != expectedBytes) {
                    throw IllegalStateException("Incomplete copy to Downloads/NyxPlayer: $copiedBytes / $expectedBytes bytes")
                }

                val publishValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                val updated = resolver.update(uri, publishValues, null, null)
                if (updated <= 0) {
                    throw IllegalStateException("Failed to finalize MediaStore entry (IS_PENDING=0) for $outputFileName")
                }
                val verifiedBytes = verifyPublishedUriSize(resolver, uri, expectedBytes)
                return PublishedExport(uri, verifiedBytes)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "NyxPlayer"
            ).apply { mkdirs() }
            val dest = File(dir, outputFileName)
            val copiedBytes = FileOutputStream(dest).use { out ->
                copyStreamBuffered(sourceFile, out)
            }
            if (!dest.exists() || dest.length() <= 0L || copiedBytes != expectedBytes) {
                runCatching { dest.delete() }
                throw IllegalStateException("Failed to verify exported file in ${dest.absolutePath}")
            }
            return PublishedExport(Uri.fromFile(dest), dest.length())
        }
    }

    private fun updateTask(
        key: String,
        item: ForwardedMediaItem,
        transform: (DownloadTaskState) -> DownloadTaskState
    ) {
        _downloads.update { current ->
            val existing = current[key] ?: DownloadTaskState(itemKey = key, item = item)
            current + (key to transform(existing))
        }
    }

    private fun metaFileFor(key: String): File = File(workDir, "$key.meta")

    data class ChunkWindow(
        val offset: Long,
        val limit: Long
    )

    companion object {
        internal fun isFileVerifiedCompleted(
            isDownloadingCompleted: Boolean,
            localPath: String?,
            fileExists: Boolean,
            fileLength: Long,
            expectedSize: Long,
            tdFileSize: Long
        ): Boolean {
            if (!isDownloadingCompleted || localPath.isNullOrBlank() || !fileExists) {
                return false
            }
            val targetSize = if (expectedSize > 0L) expectedSize else tdFileSize
            return targetSize > 0L && fileLength >= targetSize
        }

        internal fun exportStreamAndVerify(
            sourceFile: File,
            openOutput: () -> java.io.OutputStream,
            queryWrittenSize: () -> Long
        ): Long {
            val expectedBytes = sourceFile.length()
            if (!sourceFile.exists() || expectedBytes <= 0L) {
                throw IllegalStateException("Source file is empty or missing before export")
            }
            val copiedBytes = openOutput().use { out ->
                val buffer = ByteArray(256 * 1024)
                var total = 0L
                FileInputStream(sourceFile).use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        total += read
                    }
                }
                out.flush()
                total
            }
            if (copiedBytes != expectedBytes) {
                throw IllegalStateException("Incomplete copy: $copiedBytes / $expectedBytes bytes")
            }
            val verifiedBytes = queryWrittenSize()
            if (verifiedBytes <= 0L || verifiedBytes != expectedBytes) {
                throw IllegalStateException("Export verification failed: $verifiedBytes / $expectedBytes bytes")
            }
            return verifiedBytes
        }

        private const val DOWNLOAD_PRIORITY = 32
        internal const val WINDOW_SIZE = 524_288L // 512 KB (Telegram native MTProto part size)
        internal const val MAX_PARALLEL_WINDOWS = 4
        internal const val PARALLEL_CHUNKS = MAX_PARALLEL_WINDOWS
        internal const val CHUNK_SIZE_BYTES = WINDOW_SIZE
        internal const val CHUNK_ALIGN_BYTES = 131_072L // 128 KB
        private const val WATCHDOG_POLL_MS = 5_000L
        private const val STALL_TIMEOUT_MS = 20_000L
        private const val SPEED_SAMPLE_INTERVAL_MS = 350L
        private const val EMA_WINDOW_SECONDS = 3.0
        private const val EMA_ALPHA = 0.3
        private const val META_CHECKPOINT_INTERVAL_BYTES = 2L * 1024L * 1024L

        internal fun alignToWindow(offset: Long): Long {
            if (offset <= 0L) return 0L
            return (offset / WINDOW_SIZE) * WINDOW_SIZE
        }

        internal fun mergeByteRange(ranges: TreeMap<Long, Long>, start: Long, end: Long): Long {
            if (end <= start) return totalCoveredBytes(ranges)
            var mergedStart = start
            var mergedEnd = end

            val floorEntry = ranges.floorEntry(mergedStart)
            if (floorEntry != null && floorEntry.value >= mergedStart) {
                mergedStart = min(mergedStart, floorEntry.key)
                mergedEnd = maxOf(mergedEnd, floorEntry.value)
                ranges.remove(floorEntry.key)
            }

            while (true) {
                val ceilEntry = ranges.ceilingEntry(mergedStart) ?: break
                if (ceilEntry.key > mergedEnd) break
                mergedEnd = maxOf(mergedEnd, ceilEntry.value)
                ranges.remove(ceilEntry.key)
            }

            ranges[mergedStart] = mergedEnd
            return totalCoveredBytes(ranges)
        }

        internal fun totalCoveredBytes(ranges: TreeMap<Long, Long>): Long {
            var total = 0L
            for ((s, e) in ranges) {
                if (e > s) total += (e - s)
            }
            return total
        }

        internal fun isRangeCovered(ranges: TreeMap<Long, Long>, start: Long, end: Long): Boolean {
            if (end <= start) return true
            val floor = ranges.floorEntry(start) ?: return false
            return floor.value >= end
        }

        internal fun alignTo128Kb(offset: Long): Long {
            if (offset <= 0L) return 0L
            return (offset / CHUNK_ALIGN_BYTES) * CHUNK_ALIGN_BYTES
        }

        internal fun buildSlidingWindows(
            completedEndOffset: Long,
            totalSize: Long,
            maxInFlight: Int = PARALLEL_CHUNKS
        ): List<ChunkWindow> {
            if (totalSize <= 0L || completedEndOffset >= totalSize) return emptyList()
            val windows = ArrayList<ChunkWindow>(maxInFlight)
            var cursor = alignTo128Kb(completedEndOffset)
            while (windows.size < maxInFlight && cursor < totalSize) {
                val limit = min(CHUNK_SIZE_BYTES, totalSize - cursor)
                windows.add(ChunkWindow(offset = cursor, limit = limit))
                cursor += CHUNK_SIZE_BYTES
            }
            return windows
        }

        private val FLOOD_WAIT_REGEX = Regex("(?:FLOOD_WAIT_|retry after )(\\d+)", RegexOption.IGNORE_CASE)

        internal fun parseFloodWaitSeconds(message: String): Long? {
            return FLOOD_WAIT_REGEX.find(message)?.groupValues?.getOrNull(1)?.toLongOrNull()
        }

        internal fun requiredStorageBytes(fileSize: Long): Long {
            return (fileSize.toDouble() * 1.2).toLong()
        }

        internal fun hasEnoughStorage(availableBytes: Long, fileSize: Long): Boolean {
            return availableBytes >= requiredStorageBytes(fileSize)
        }

        internal fun computeEmaSpeed(
            previousEmaBytesPerSec: Double,
            deltaBytes: Long,
            elapsedMs: Long
        ): Double {
            if (elapsedMs <= 0L) return previousEmaBytesPerSec
            val dtSeconds = elapsedMs / 1000.0
            val instantRate = deltaBytes.toDouble() / dtSeconds
            if (previousEmaBytesPerSec <= 0.0) return instantRate
            val alpha = 1.0 - exp(-dtSeconds / EMA_WINDOW_SECONDS)
            return alpha * instantRate + (1.0 - alpha) * previousEmaBytesPerSec
        }

        internal fun computeRampedDisplaySpeed(
            previousDisplayBytesPerSec: Double,
            deltaBytes: Long,
            elapsedMs: Long
        ): Double {
            if (elapsedMs <= 0L) return previousDisplayBytesPerSec
            val dtSeconds = elapsedMs / 1000.0
            val instantRate = deltaBytes.toDouble() / dtSeconds
            return EMA_ALPHA * instantRate + (1.0 - EMA_ALPHA) * previousDisplayBytesPerSec.coerceAtLeast(0.0)
        }

        internal fun writeMeta(file: File, meta: DownloadMeta) {
            val props = Properties().apply {
                setProperty("fileSize", meta.fileSize.toString())
                setProperty("fileName", meta.fileName)
                setProperty("mimeType", meta.mimeType)
                setProperty("downloadedBytes", meta.downloadedBytes.toString())
            }
            val content = StringWriter().use { writer ->
                props.store(writer, null)
                writer.toString()
            }
            file.writeText(content)
        }

        internal fun readMeta(file: File): DownloadMeta? {
            return try {
                val props = Properties().apply {
                    load(StringReader(file.readText()))
                }
                val fileSize = props.getProperty("fileSize")?.toLongOrNull() ?: return null
                val fileName = props.getProperty("fileName") ?: return null
                val mimeType = props.getProperty("mimeType") ?: "application/octet-stream"
                val downloadedBytes = props.getProperty("downloadedBytes")?.toLongOrNull() ?: 0L
                DownloadMeta(fileSize, fileName, mimeType, downloadedBytes)
            } catch (_: Exception) {
                null
            }
        }

        internal fun filterBatchCandidates(
            items: List<ForwardedMediaItem>,
            completedKeys: Set<String>,
            activeOrQueuedKeys: Set<String>
        ): List<ForwardedMediaItem> {
            val seen = HashSet<String>(activeOrQueuedKeys)
            val result = ArrayList<ForwardedMediaItem>(items.size)
            for (item in items) {
                val key = item.itemKey
                if (completedKeys.contains(key)) continue
                if (!seen.add(key)) continue
                result.add(item)
            }
            return result
        }

        internal fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val kb = 1024.0
            val mb = kb * 1024.0
            val gb = mb * 1024.0
            return when {
                bytes >= gb -> String.format(java.util.Locale.US, "%.2f GB", bytes / gb)
                bytes >= mb -> String.format(java.util.Locale.US, "%.1f MB", bytes / mb)
                bytes >= kb -> String.format(java.util.Locale.US, "%.0f KB", bytes / kb)
                else -> "$bytes B"
            }
        }
    }
}
