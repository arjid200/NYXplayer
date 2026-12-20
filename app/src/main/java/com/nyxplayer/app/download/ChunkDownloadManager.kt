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
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.ParsedMediaKind
import com.nyxplayer.app.player.TdlibStreamingDataSource
import com.nyxplayer.app.security.HeaderCheckResult
import com.nyxplayer.app.security.MediaSecurityValidator
import com.nyxplayer.app.storage.LocalLibraryManager
import com.nyxplayer.app.storage.LocalMediaFile
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.tdlib.TdException
import com.nyxplayer.app.tdlib.TdlibManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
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
    val speedBytesPerSec: Long = 0L,
    val statusLabel: String? = null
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

    val downloadStatesByUniqueId: StateFlow<Map<String, DownloadTaskState>> = _downloads
        .map { current ->
            val mapped = LinkedHashMap<String, DownloadTaskState>(current.size * 2)
            for ((key, state) in current) {
                val uid = state.item.uniqueFileId.trim()
                if (uid.isNotBlank()) {
                    mapped[uid] = state
                }
                mapped[key] = state
            }
            mapped
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    private class ActiveDownloadEntry(
        val itemKey: String,
        val item: ForwardedMediaItem,
        val activeFileId: AtomicInteger,
        val uniqueFileId: String,
        val currentDownloaded: AtomicLong,
        val currentTargetSize: AtomicLong,
        val metaFile: File,
        val earlyHeaderVerified: AtomicBoolean = AtomicBoolean(false),
        val headerCheckInFlight: AtomicBoolean = AtomicBoolean(false),
        val isDownloadingActive: AtomicBoolean = AtomicBoolean(false),
        val hasReceivedNewBytes: AtomicBoolean = AtomicBoolean(false),
        val previousUpdateBytes: AtomicLong = AtomicLong(0L),
        val startedAtMs: AtomicLong = AtomicLong(System.currentTimeMillis()),
        val lastByteAdvanceAtMs: AtomicLong = AtomicLong(System.currentTimeMillis()),
        val completionSignal: CompletableDeferred<TdApi.File> = CompletableDeferred()
    )

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeEntries = ConcurrentHashMap<String, ActiveDownloadEntry>()
    private val activeDownloadFileIds = ConcurrentHashMap<String, Int>()
    private val activeDownloadUniqueIds = ConcurrentHashMap<String, String>()
    private val pausedFileIds = ConcurrentHashMap<String, Int>()
    private val userPausedKeys = ConcurrentHashMap.newKeySet<String>()
    private val userCancelledKeys = ConcurrentHashMap.newKeySet<String>()
    private val batchQueue = ArrayDeque<ForwardedMediaItem>()

    fun isFileDownloadActive(fileId: Int, uniqueFileId: String?): Boolean {
        if (fileId > 0 && fileId in activeDownloadFileIds.values) return true
        val uid = uniqueFileId?.trim().orEmpty()
        return uid.isNotBlank() && uid in activeDownloadUniqueIds.values
    }

    fun onFileUpdate(file: TdApi.File) {
        val updateUid = file.remote?.uniqueId?.trim().orEmpty()
        val entry = activeEntries.values.firstOrNull { candidate ->
            if (candidate.uniqueFileId.isNotBlank()) {
                updateUid.isNotBlank() && updateUid == candidate.uniqueFileId
            } else {
                candidate.activeFileId.get() > 0 &&
                    file.id == candidate.activeFileId.get() &&
                    updateUid.isBlank()
            }
        }

        if (entry == null) {
            val local = file.local
            // Check if this UpdateFile matches a tracked (e.g. restored Paused/Idle) entry in _downloads
            val trackedTask = _downloads.value.values.firstOrNull { task ->
                val taskUid = task.item.uniqueFileId.trim()
                task.status !is DownloadStatus.Completed && if (taskUid.isNotBlank()) {
                    updateUid.isNotBlank() && updateUid == taskUid
                } else {
                    file.id > 0 &&
                        file.id == task.item.fileId &&
                        task.item.messageId > 0L &&
                        updateUid.isBlank()
                }
            }
            if (trackedTask != null && trackedTask.itemKey in userCancelledKeys) {
                if (local != null && local.isDownloadingActive && !TdlibStreamingDataSource.isStreamActive(file.id)) {
                    tdlibManager?.let { mgr ->
                        scope.launch { mgr.sendRequest(TdApi.CancelDownloadFile(file.id, false)) }
                    }
                }
                return
            }
            if (trackedTask != null &&
                trackedTask.itemKey !in userPausedKeys &&
                local != null &&
                !TdlibStreamingDataSource.isStreamActive(file.id)
            ) {
                val completedOnDisk = local.isDownloadingCompleted &&
                    local.path.isNotBlank() &&
                    File(local.path).let { it.exists() && it.length() > 0L }
                if (local.isDownloadingActive || completedOnDisk) {
                    startOrResume(trackedTask.item)
                    return
                }
            }

            if (local != null && local.isDownloadingActive) {
                val isStream = TdlibStreamingDataSource.isStreamActive(file.id) ||
                    tdlibManager?.isPreWarmActive(file.id) == true
                if (!isStream) {
                    tdlibManager?.let { mgr ->
                        scope.launch {
                            mgr.sendRequest(TdApi.CancelDownloadFile(file.id, false))
                        }
                    }
                }
            }
            return
        }
        if (entry.itemKey in userCancelledKeys) {
            if (file.local?.isDownloadingActive == true && !TdlibStreamingDataSource.isStreamActive(file.id)) {
                tdlibManager?.let { mgr ->
                    scope.launch { mgr.sendRequest(TdApi.CancelDownloadFile(file.id, false)) }
                }
            }
            return
        }

        if (file.id > 0 && file.id != entry.activeFileId.get()) {
            entry.activeFileId.set(file.id)
            activeDownloadFileIds[entry.itemKey] = file.id
        }

        val targetSize = maxOf(file.size, file.expectedSize, entry.item.fileSize)
        if (targetSize > entry.currentTargetSize.get()) {
            entry.currentTargetSize.set(targetSize)
        }

        val localInfo = file.local ?: return
        entry.isDownloadingActive.set(localInfo.isDownloadingActive)
        val effectiveBytes = computeEffectiveDisplayBytes(
            downloadedPrefixSize = localInfo.downloadedPrefixSize,
            downloadedSize = localInfo.downloadedSize
        )
        val prevUpdate = entry.previousUpdateBytes.get()
        if (localInfo.isDownloadingActive && effectiveBytes > prevUpdate) {
            entry.previousUpdateBytes.set(effectiveBytes)
            entry.hasReceivedNewBytes.set(true)
            entry.lastByteAdvanceAtMs.set(System.currentTimeMillis())
        }
        if (effectiveBytes > entry.currentDownloaded.get()) {
            entry.currentDownloaded.set(effectiveBytes)
            entry.lastByteAdvanceAtMs.set(System.currentTimeMillis())
            entry.hasReceivedNewBytes.set(true)
        }

        // Never drop UpdateFile for an active entry: if UI was stuck on Paused/Connecting/Resuming, unlock immediately
        if (localInfo.isDownloadingActive && entry.itemKey !in userPausedKeys) {
            val curState = _downloads.value[entry.itemKey]
            val curStatus = curState?.status
            val shouldClearResuming = entry.hasReceivedNewBytes.get() && curState?.statusLabel == "Resuming..."
            if (curStatus is DownloadStatus.Paused || curStatus is DownloadStatus.Reconnecting || shouldClearResuming) {
                updateTask(entry.itemKey, entry.item) {
                    it.copy(
                        status = DownloadStatus.Downloading,
                        downloadedBytes = entry.currentDownloaded.get(),
                        totalBytes = if (targetSize > 0L) targetSize else it.totalBytes,
                        statusLabel = if (shouldClearResuming) null else it.statusLabel
                    )
                }
            }
        }

        val hasPrefixReady = localInfo.path.isNotBlank() &&
            (localInfo.isDownloadingCompleted ||
                (localInfo.downloadOffset == 0L &&
                    localInfo.downloadedPrefixSize >= MediaSecurityValidator.HEADER_INSPECT_BYTES))
        if (!entry.earlyHeaderVerified.get() && hasPrefixReady &&
            entry.headerCheckInFlight.compareAndSet(false, true)
        ) {
            val candidate = File(localInfo.path)
            val fileId = file.id
            scope.launch(Dispatchers.IO) {
                try {
                    when (val check = MediaSecurityValidator.verifyFileHeader(candidate)) {
                        is HeaderCheckResult.Valid -> entry.earlyHeaderVerified.set(true)
                        is HeaderCheckResult.PendingPrefixBytes -> Unit
                        is HeaderCheckResult.Blocked -> {
                            tdlibManager?.let { mgr ->
                                mgr.sendRequest(TdApi.CancelDownloadFile(fileId, false))
                                mgr.sendRequest(TdApi.DeleteFile(fileId))
                            }
                            entry.metaFile.delete()
                            entry.completionSignal.completeExceptionally(
                                IllegalStateException("Blocked Unsafe File: ${check.reason}")
                            )
                        }
                    }
                } finally {
                    entry.headerCheckInFlight.set(false)
                }
            }
        }

        val prefixBytes = localInfo.downloadedPrefixSize.coerceAtLeast(0L)
        if (localInfo.isDownloadingCompleted &&
            prefixBytes > 0L &&
            (targetSize <= 0L || prefixBytes >= targetSize) &&
            localInfo.path.isNotBlank() &&
            File(localInfo.path).exists()
        ) {
            entry.completionSignal.complete(file)
        }
    }
    private val batchQueueMutex = Mutex()
    private var batchWorkerJob: Job? = null
    private val globalFloodWaitUntilMs = AtomicLong(0L)

    fun startOrResume(item: ForwardedMediaItem, targetFileNameOverride: String? = null) {
        val key = item.itemKey
        userCancelledKeys.remove(key)
        userPausedKeys.remove(key)
        if (activeJobs[key]?.isActive == true) return

        val existing = _downloads.value[key]
        if (targetFileNameOverride == null && existing?.status is DownloadStatus.Completed) return

        if (targetFileNameOverride == null && activeJobs.entries.any { it.key != key && it.value.isActive }) {
            enqueueOrderedBatch(listOf(item))
            return
        }

        // Force-unlock any Paused / Error / Idle state immediately before launching runDownload
        if (existing != null && existing.status !is DownloadStatus.Downloading) {
            updateTask(key, item) {
                it.copy(
                    status = DownloadStatus.Downloading,
                    speedBytesPerSec = 0L,
                    statusLabel = if (it.downloadedBytes == 0L) tdlibManager?.connectionStateText?.value else null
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

        // Synchronously authorize this transfer before launching Dispatchers.IO
        if (item.fileId > 0) {
            activeDownloadFileIds[key] = item.fileId
        }
        if (item.uniqueFileId.isNotBlank()) {
            activeDownloadUniqueIds[key] = item.uniqueFileId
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
        userPausedKeys.add(itemKey)
        activeJobs.remove(itemKey)?.cancel()
        val entry = activeEntries.remove(itemKey)
        val resolvedFid = activeDownloadFileIds.remove(itemKey)
        activeDownloadUniqueIds.remove(itemKey)
        val state = _downloads.value[itemKey] ?: return
        val preservedBytes = maxOf(state.downloadedBytes, entry?.currentDownloaded?.get() ?: 0L)
        val fidToCancel = resolvedFid ?: entry?.activeFileId?.get() ?: state.item.fileId
        if (fidToCancel > 0) {
            pausedFileIds[itemKey] = fidToCancel
        }
        if (state.status is DownloadStatus.Downloading ||
            state.status is DownloadStatus.FloodWait ||
            state.status is DownloadStatus.Reconnecting
        ) {
            writeMeta(
                metaFileFor(itemKey),
                DownloadMeta(
                    fileSize = maxOf(state.totalBytes, entry?.currentTargetSize?.get() ?: 0L),
                    fileName = state.item.fileName,
                    mimeType = state.item.mimeType,
                    downloadedBytes = preservedBytes
                )
            )
            tdlibManager?.let { manager ->
                if (fidToCancel > 0) {
                    scope.launch {
                        manager.sendRequest(TdApi.CancelDownloadFile(fidToCancel, false))
                    }
                }
            }
            _downloads.update { current ->
                val existing = current[itemKey] ?: return@update current
                current + (itemKey to existing.copy(
                    status = DownloadStatus.Paused,
                    downloadedBytes = preservedBytes,
                    totalBytes = maxOf(existing.totalBytes, entry?.currentTargetSize?.get() ?: 0L),
                    speedBytesPerSec = 0L,
                    statusLabel = null
                ))
            }
        }
    }

    fun cancelDownload(itemKey: String) {
        userCancelledKeys.add(itemKey)
        userPausedKeys.remove(itemKey)
        val pausedFid = pausedFileIds.remove(itemKey)
        activeJobs.remove(itemKey)?.cancel()
        val entry = activeEntries.remove(itemKey)
        val resolvedFid = activeDownloadFileIds.remove(itemKey)
        activeDownloadUniqueIds.remove(itemKey)
        scope.launch {
            batchQueueMutex.withLock {
                batchQueue.removeAll { it.itemKey == itemKey }
                updateQueuedPositionsLocked()
            }
        }
        val state = _downloads.value[itemKey]
        val fidToCancel = resolvedFid ?: entry?.activeFileId?.get() ?: pausedFid ?: state?.item?.fileId ?: 0
        tdlibManager?.let { manager ->
            if (fidToCancel > 0) {
                scope.launch {
                    manager.sendRequest(TdApi.CancelDownloadFile(fidToCancel, false))
                    manager.sendRequest(TdApi.DeleteFile(fidToCancel))
                }
            }
        }
        metaFileFor(itemKey).delete()
        File(workDir, "$itemKey.part").delete()
        _downloads.update { current -> current - itemKey }
    }

    suspend fun cancelAndPurge(item: ForwardedMediaItem) {
        val key = item.itemKey
        userCancelledKeys.add(key)
        userPausedKeys.remove(key)
        pausedFileIds.remove(key)
        activeJobs.remove(key)?.cancel()
        val entry = activeEntries.remove(key)
        val trackedFid = activeDownloadFileIds.remove(key)
        activeDownloadUniqueIds.remove(key)
        batchQueueMutex.withLock {
            batchQueue.removeAll { it.itemKey == key }
            updateQueuedPositionsLocked()
        }
        metaFileFor(key).delete()
        File(workDir, "$key.part").delete()
        _downloads.update { current -> current - key }

        val manager = tdlibManager ?: return
        val candidateFids = linkedSetOf<Int>().apply {
            entry?.activeFileId?.get()?.takeIf { it > 0 }?.let(::add)
            trackedFid?.takeIf { it > 0 }?.let(::add)
            if (item.fileId > 0) add(item.fileId)
        }
        if (candidateFids.isEmpty() && item.remoteFileId.isNotBlank()) {
            manager.resolveActiveFile(item, forceRefresh = false)?.id?.takeIf { it > 0 }?.let {
                candidateFids.add(it)
            }
        }
        for (fid in candidateFids) {
            val info = manager.sendRequest(TdApi.GetFile(fid)).getOrNull()
            manager.sendRequest(TdApi.CancelDownloadFile(fid, false))
            manager.sendRequest(TdApi.DeleteFile(fid))
            val localPath = info?.local?.path
            if (!localPath.isNullOrBlank()) {
                runCatching {
                    val f = File(localPath)
                    if (f.exists()) f.delete()
                }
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
                    userPausedKeys.add(key)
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
        val key = initialItem.itemKey
        if (!MediaSecurityValidator.isAllowedVideoMetadata(initialItem.fileName, initialItem.mimeType)) {
            updateTask(key, initialItem) {
                it.copy(
                    status = DownloadStatus.Error("Blocked Unsafe File: Unsupported or dangerous file type"),
                    speedBytesPerSec = 0L,
                    statusLabel = null
                )
            }
            return
        }

        val metaFile = metaFileFor(key)
        val existingMeta = if (metaFile.exists()) readMeta(metaFile) else null
        val initialDownloaded = maxOf(
            _downloads.value[key]?.downloadedBytes ?: 0L,
            existingMeta?.downloadedBytes ?: 0L
        ).coerceAtLeast(0L)

        updateTask(key, initialItem) {
            it.copy(
                status = DownloadStatus.Downloading,
                downloadedBytes = initialDownloaded,
                totalBytes = initialItem.fileSize,
                speedBytesPerSec = 0L,
                statusLabel = if (initialDownloaded == 0L) manager.connectionStateText.value else null
            )
        }

        if (!manager.isAuthorized && !manager.ensureReadyForDownload(timeoutMs = 10_000L)) {
            updateTask(key, initialItem) {
                it.copy(
                    status = DownloadStatus.Error("Bot not connected"),
                    speedBytesPerSec = 0L,
                    statusLabel = null
                )
            }
            return
        }

        manager.acquireHighPerfDownloadLocks()
        try {
            // Reuse warm fileId from current session only if its remote.uniqueId matches this item
            val warmFid = pausedFileIds.remove(key) ?: initialItem.fileId.takeIf { it > 0 }
            val expectedUid = initialItem.uniqueFileId.trim()
            var warmMismatch = false
            val warmLocalFile = if (warmFid != null && warmFid > 0) {
                manager.sendRequest(TdApi.GetFile(warmFid)).getOrNull()?.takeIf { localFile ->
                    val actualUid = localFile.remote?.uniqueId?.trim().orEmpty()
                    val uidMatches = expectedUid.isBlank() || actualUid == expectedUid
                    if (!uidMatches) {
                        warmMismatch = true
                    }
                    localFile.id > 0 &&
                        uidMatches &&
                        localFile.remote?.id?.isNotBlank() == true &&
                        (localFile.local?.canBeDownloaded == true || localFile.local?.isDownloadingCompleted == true)
                }
            } else {
                null
            }
            val freshFile = warmLocalFile
                ?: manager.resolveActiveFile(initialItem, forceRefresh = warmMismatch)
            val activeFid = freshFile?.id?.takeIf { it > 0 }
                ?: warmFid?.takeIf { !warmMismatch }
                ?: initialItem.fileId.takeIf { !warmMismatch && it > 0 }
                ?: 0
            if (activeFid <= 0) {
                error("File reference unavailable")
            }
            manager.wakeNetworkTransport()

            val itemUniqueId = freshFile?.remote?.uniqueId?.takeIf { it.isNotBlank() }
                ?: manager.mediaItems.value
                    .firstOrNull { it.itemKey == key }
                    ?.uniqueFileId
                    ?.takeIf { it.isNotBlank() }
                ?: initialItem.uniqueFileId

            var expectedSize = maxOf(
                initialItem.fileSize,
                freshFile?.size ?: 0L,
                freshFile?.expectedSize ?: 0L
            )
            val seededBytes = seedResumeProgressBytes(
                metaDownloadedBytes = initialDownloaded,
                prefixSize = freshFile?.local?.downloadedPrefixSize ?: 0L,
                downloadedSize = freshFile?.local?.downloadedSize ?: 0L
            )

            val activeEntry = ActiveDownloadEntry(
                itemKey = key,
                item = initialItem,
                activeFileId = AtomicInteger(activeFid),
                uniqueFileId = itemUniqueId,
                currentDownloaded = AtomicLong(seededBytes),
                currentTargetSize = AtomicLong(expectedSize),
                metaFile = metaFile
            )
            activeEntries[key] = activeEntry
            activeDownloadFileIds[key] = activeFid
            if (itemUniqueId.isNotBlank()) {
                activeDownloadUniqueIds[key] = itemUniqueId
            }

            // Immediately seed UI progress bar without resetting to 0%
            updateTask(key, initialItem) {
                it.copy(
                    status = DownloadStatus.Downloading,
                    downloadedBytes = seededBytes,
                    totalBytes = if (expectedSize > 0L) expectedSize else it.totalBytes,
                    statusLabel = when {
                        seededBytes > 0L -> "Resuming..."
                        else -> manager.connectionStateText.value
                    }
                )
            }

            val startedAtMs = System.currentTimeMillis()
            val startSeededBytes = seededBytes
            val speedLimitAtStart = manager.speedLimitEventCount.get()
            var floodWaitCount = 0
            var floodWaitSecTotal = 0L

            val freshLocal = freshFile?.local
            val alreadyFinishedOnDisk = freshLocal != null &&
                freshLocal.isDownloadingCompleted &&
                freshLocal.path.isNotBlank() &&
                File(freshLocal.path).let { it.exists() && it.length() > 0L }

            val completedFile: TdApi.File = if (alreadyFinishedOnDisk) {
                if (expectedSize <= 0L) {
                    expectedSize = File(freshLocal!!.path).length()
                }
                freshFile!!
            } else {
                awaitGlobalFloodWaitIfNeeded(key, initialItem)

                val resumePrefixOffset = freshFile?.local?.downloadedPrefixSize?.coerceAtLeast(0L) ?: 0L
                var triggerResult = manager.sendRequest(
                    TdApi.DownloadFile(activeFid, DOWNLOAD_PRIORITY, resumePrefixOffset, 0L, false)
                )

                if (triggerResult.isFailure) {
                    val throwable = triggerResult.exceptionOrNull()!!
                    if (throwable is TdException && throwable.code == 400 &&
                        (throwable.message.contains("FILE_REFERENCE_EXPIRED", ignoreCase = true) ||
                            throwable.message.contains("File not found", ignoreCase = true))
                    ) {
                        val refreshed = manager.refreshFileReference(
                            initialItem.chatId,
                            initialItem.messageId
                        ) ?: manager.resolveActiveFileId(initialItem, forceRefresh = true)
                        if (refreshed > 0) {
                            activeEntry.activeFileId.set(refreshed)
                            activeDownloadFileIds[key] = refreshed
                            triggerResult = manager.sendRequest(
                                TdApi.DownloadFile(refreshed, DOWNLOAD_PRIORITY, resumePrefixOffset, 0L, false)
                            )
                        }
                    }
                }

                if (triggerResult.isFailure) {
                    val throwable = triggerResult.exceptionOrNull()!!
                    if (throwable is TdException) {
                        if (throwable.code == 429) {
                            val waitSec = parseFloodWaitSeconds(throwable.message) ?: 5L
                            floodWaitCount++
                            floodWaitSecTotal += waitSec
                            if (com.nyxplayer.app.BuildConfig.DEBUG) {
                                android.util.Log.i("NyxBench", "flood_wait key=$key waitSec=$waitSec")
                            }
                            triggerGlobalFloodWait(waitSec)
                            awaitGlobalFloodWaitIfNeeded(key, initialItem)
                            triggerResult = manager.sendRequest(
                                TdApi.DownloadFile(
                                    activeEntry.activeFileId.get(),
                                    DOWNLOAD_PRIORITY,
                                    resumePrefixOffset,
                                    0L,
                                    false
                                )
                            )
                        } else {
                            throw IllegalStateException("TDLib ${throwable.code}: ${throwable.message}")
                        }
                    }
                }

                val initialFile = triggerResult.getOrThrow()
                expectedSize = maxOf(expectedSize, initialFile.size, initialFile.expectedSize)
                activeEntry.currentTargetSize.set(expectedSize)
                val initialEffective = seedResumeProgressBytes(
                    metaDownloadedBytes = activeEntry.currentDownloaded.get(),
                    prefixSize = initialFile.local?.downloadedPrefixSize ?: 0L,
                    downloadedSize = initialFile.local?.downloadedSize ?: 0L
                )
                activeEntry.currentDownloaded.set(initialEffective)
                val initialPrefix = initialFile.local?.downloadedPrefixSize?.coerceAtLeast(0L) ?: 0L

                if (
                    initialFile.local?.isDownloadingCompleted == true &&
                    initialPrefix > 0L &&
                    (expectedSize <= 0L || initialPrefix >= expectedSize) &&
                    !initialFile.local?.path.isNullOrBlank() &&
                    File(initialFile.local.path).exists()
                ) {
                    initialFile
                } else {
                    val speedTracker = SlidingWindowSpeedTracker(
                        windowMs = SPEED_WINDOW_MS,
                        alpha = SPEED_EMA_ALPHA
                    )
                    var trackerStarted = false
                    var prevTickerBytes = activeEntry.currentDownloaded.get()
                    var consecutiveLowThroughputSec = 0
                    var lastRecoveryAtMs = 0L
                    var lastMetaSavedBytes = prevTickerBytes

                    coroutineScope {
                        val tickerJob = launch {
                            while (isActive) {
                                delay(TICKER_INTERVAL_MS)
                                val now = System.currentTimeMillis()
                                if (now < globalFloodWaitUntilMs.get()) continue
                                val bytes = activeEntry.currentDownloaded.get()
                                val target = activeEntry.currentTargetSize.get()
                                val deltaBytesThisSec = (bytes - prevTickerBytes).coerceAtLeast(0L)
                                prevTickerBytes = bytes

                                if (!activeEntry.hasReceivedNewBytes.get() &&
                                    (now - activeEntry.startedAtMs.get()) >= 3_000L
                                ) {
                                    activeEntry.hasReceivedNewBytes.set(true)
                                }

                                val smoothedSpeed = if (activeEntry.hasReceivedNewBytes.get()) {
                                    if (!trackerStarted) {
                                        trackerStarted = true
                                        speedTracker.reset()
                                    }
                                    speedTracker.recordSample(now, bytes)
                                } else {
                                    0L
                                }

                                val nudgeFid = activeEntry.activeFileId.get()
                                val streamOwnsFile = TdlibStreamingDataSource.isStreamActive(nudgeFid)
                                if (!streamOwnsFile &&
                                    activeEntry.isDownloadingActive.get() &&
                                    deltaBytesThisSec < LOW_THROUGHPUT_BYTES_PER_SEC
                                ) {
                                    consecutiveLowThroughputSec++
                                } else {
                                    consecutiveLowThroughputSec = 0
                                }

                                if (!streamOwnsFile &&
                                    consecutiveLowThroughputSec >= TRUE_STALL_SECONDS &&
                                    (now - lastRecoveryAtMs) >= RECOVERY_COOLDOWN_MS
                                ) {
                                    consecutiveLowThroughputSec = 0
                                    lastRecoveryAtMs = now
                                    manager.wakeNetworkTransport()
                                    scope.launch {
                                        val res = manager.sendRequest(
                                            TdApi.DownloadFile(nudgeFid, DOWNLOAD_PRIORITY, 0L, 0L, false)
                                        )
                                        res.exceptionOrNull()?.let { err ->
                                            if (err is TdException && err.code == 429) {
                                                val waitSec = parseFloodWaitSeconds(err.message) ?: 5L
                                                floodWaitCount++
                                                floodWaitSecTotal += waitSec
                                                if (com.nyxplayer.app.BuildConfig.DEBUG) {
                                                    android.util.Log.i("NyxBench", "flood_wait key=$key waitSec=$waitSec")
                                                }
                                                triggerGlobalFloodWait(waitSec)
                                            }
                                        }
                                    }
                                }

                                if (bytes - lastMetaSavedBytes >= META_CHECKPOINT_INTERVAL_BYTES) {
                                    writeMeta(
                                        metaFile,
                                        DownloadMeta(
                                            fileSize = target,
                                            fileName = initialItem.fileName,
                                            mimeType = initialItem.mimeType,
                                            downloadedBytes = bytes
                                        )
                                    )
                                    lastMetaSavedBytes = bytes
                                }

                                val liveLabel = when {
                                    bytes == 0L -> manager.connectionStateText.value
                                    seededBytes > 0L && !activeEntry.hasReceivedNewBytes.get() -> "Resuming..."
                                    else -> null
                                }

                                updateTask(key, initialItem) {
                                    it.copy(
                                        status = DownloadStatus.Downloading,
                                        downloadedBytes = bytes,
                                        totalBytes = if (target > 0L) target else it.totalBytes,
                                        speedBytesPerSec = smoothedSpeed,
                                        statusLabel = liveLabel
                                    )
                                }
                            }
                        }

                        try {
                            activeEntry.completionSignal.await()
                        } finally {
                            tickerJob.cancel()
                        }
                    }
                }
            }

            val finalFile = completedFile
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
            if (publishedResult.verifiedBytes != expectedSize) {
                error("Exported size mismatch: ${publishedResult.verifiedBytes} / $expectedSize bytes")
            }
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

            val elapsedMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(1L)
            val transferredBytes = (expectedSize - startSeededBytes).coerceAtLeast(0L)
            val totalSec = elapsedMs / 1000.0
            val avgMBps = (transferredBytes / (1024.0 * 1024.0)) / totalSec
            val speedLimits = (manager.speedLimitEventCount.get() - speedLimitAtStart).coerceAtLeast(0)
            if (com.nyxplayer.app.BuildConfig.DEBUG) {
                android.util.Log.i(
                    "NyxBench",
                    String.format(
                        java.util.Locale.US,
                        "complete key=%s sizeMB=%.2f totalTimeSec=%.2f avgMBps=%.2f dcId=%d floodWaits=%d floodWaitSec=%d speedLimitEvents=%d",
                        key,
                        expectedSize / (1024.0 * 1024.0),
                        totalSec,
                        avgMBps,
                        manager.mainDcId.get(),
                        floodWaitCount,
                        floodWaitSecTotal,
                        speedLimits
                    )
                )
            }

            updateTask(key, initialItem) {
                it.copy(
                    status = DownloadStatus.Completed(publishedResult.uri.toString()),
                    downloadedBytes = expectedSize,
                    totalBytes = expectedSize,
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
        } finally {
            activeEntries.remove(key)
            activeDownloadFileIds.remove(key)
            activeDownloadUniqueIds.remove(key)
            manager.releaseHighPerfDownloadLocks()
        }
    }

    private fun isFileVerifiedCompleted(file: TdApi.File, expectedSize: Long): Boolean {
        val local = file.local ?: return false
        val path = local.path
        if (!local.isDownloadingCompleted || path.isNullOrBlank()) return false
        val cachedFile = File(path)
        val exists = cachedFile.exists() && cachedFile.isFile
        val length = if (exists) cachedFile.length() else 0L
        val nonZeroHeader = exists && hasNonZeroHeader(cachedFile)
        val prefixSize = if (local.downloadOffset == 0L) local.downloadedPrefixSize else 0L
        return isFileVerifiedCompleted(
            isDownloadingCompleted = local.isDownloadingCompleted,
            localPath = path,
            fileExists = exists,
            fileLength = length,
            expectedSize = expectedSize,
            tdFileSize = file.size,
            downloadedPrefixSize = prefixSize,
            hasNonZeroHeader = nonZeroHeader
        )
    }

    private fun computeContiguousPrefixBytes(file: TdApi.File, expectedSize: Long): Long {
        val local = file.local ?: return 0L
        if (local.downloadOffset != 0L) return 0L
        val prefix = local.downloadedPrefixSize.coerceAtLeast(0L)
        return if (expectedSize > 0L) prefix.coerceAtMost(expectedSize) else prefix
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
            val seriesSubfolder = when (val parsed = MediaGroupingEngine.parseFilename(outputFileName)) {
                is ParsedMediaKind.SeriesEpisode -> {
                    val safeSeries = MediaSecurityValidator.sanitizeFileName(parsed.seriesTitle)
                        .replace(Regex("[:*?\"<>|/\\\\]"), "_")
                        .trim()
                        .ifBlank { null }
                    if (safeSeries != null) "${Environment.DIRECTORY_DOWNLOADS}/NyxPlayer/$safeSeries"
                    else "${Environment.DIRECTORY_DOWNLOADS}/NyxPlayer"
                }
                is ParsedMediaKind.Movie -> "${Environment.DIRECTORY_DOWNLOADS}/NyxPlayer"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, outputFileName)
                put(MediaStore.MediaColumns.MIME_TYPE, resolvedMime)
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    seriesSubfolder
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

    internal class SlidingWindowSpeedTracker(
        private val windowMs: Long = SPEED_WINDOW_MS,
        private val alpha: Double = SPEED_EMA_ALPHA,
        private val deadbandBytesPerSec: Long = SPEED_DEADBAND_BYTES_PER_SEC
    ) {
        private val samples = ArrayDeque<Pair<Long, Long>>()
        private var smoothedSpeedBytesPerSec: Double = 0.0
        private var lastEmittedSpeedBytesPerSec: Long = 0L
        private var firstSampleTimeMs: Long? = null
        private var firstSampleBytes: Long = 0L

        fun reset() {
            samples.clear()
            smoothedSpeedBytesPerSec = 0.0
            lastEmittedSpeedBytesPerSec = 0L
            firstSampleTimeMs = null
            firstSampleBytes = 0L
        }

        fun recordSample(timestampMs: Long, cumulativeVerifiedBytes: Long): Long {
            if (firstSampleTimeMs == null) {
                firstSampleTimeMs = timestampMs
                firstSampleBytes = cumulativeVerifiedBytes
            }
            samples.addLast(timestampMs to cumulativeVerifiedBytes)
            while (samples.size > 2 && timestampMs - samples.first().first > windowMs) {
                samples.removeFirst()
            }
            val startMs = firstSampleTimeMs ?: timestampMs
            val totalElapsedMs = timestampMs - startMs
            val totalGrowthBytes = (cumulativeVerifiedBytes - firstSampleBytes).coerceAtLeast(0L)
            if (samples.size < 2 || totalElapsedMs < MIN_SPEED_ELAPSED_MS || totalGrowthBytes < MIN_SPEED_GROWTH_BYTES) {
                return 0L
            }
            val oldest = samples.first()
            val newest = samples.last()
            val dtSec = ((newest.first - oldest.first).coerceAtLeast(1L)) / 1000.0
            val windowDeltaBytes = (newest.second - oldest.second).coerceAtLeast(0L)
            val windowSpeed = windowDeltaBytes.toDouble() / dtSec
            val sessionAvgSpeed = totalGrowthBytes.toDouble() / (totalElapsedMs.toDouble() / 1000.0)
            val targetSpeed = ((windowSpeed * 0.75) + (sessionAvgSpeed * 0.25))
                .coerceAtMost(MAX_DISPLAY_SPEED_BYTES_PER_SEC.toDouble())
            smoothedSpeedBytesPerSec = if (smoothedSpeedBytesPerSec <= 0.0) {
                targetSpeed
            } else {
                ((1.0 - alpha) * smoothedSpeedBytesPerSec) + (alpha * targetSpeed)
            }
            val candidate = smoothedSpeedBytesPerSec.toLong().coerceIn(0L, MAX_DISPLAY_SPEED_BYTES_PER_SEC)
            if (lastEmittedSpeedBytesPerSec > 0L &&
                kotlin.math.abs(candidate - lastEmittedSpeedBytesPerSec) < deadbandBytesPerSec
            ) {
                return lastEmittedSpeedBytesPerSec
            }
            lastEmittedSpeedBytesPerSec = candidate
            return candidate
        }
    }

    companion object {
        fun lookupTaskState(
            downloads: Map<String, DownloadTaskState>,
            item: ForwardedMediaItem
        ): DownloadTaskState? {
            val key = item.itemKey.trim()
            if (key.isNotBlank()) {
                downloads[key]?.let { return it }
            }
            val uid = item.uniqueFileId.trim()
            if (uid.isNotBlank()) {
                downloads.values.firstOrNull {
                    val entryUid = it.item.uniqueFileId.trim()
                    entryUid.isNotBlank() && entryUid == uid
                }?.let { return it }
            }
            return null
        }

        internal fun seedResumeProgressBytes(
            metaDownloadedBytes: Long,
            prefixSize: Long,
            downloadedSize: Long
        ): Long {
            return maxOf(metaDownloadedBytes, prefixSize, downloadedSize).coerceAtLeast(0L)
        }

        internal fun computeEffectiveDisplayBytes(
            downloadedPrefixSize: Long,
            downloadedSize: Long
        ): Long {
            return maxOf(downloadedPrefixSize, downloadedSize).coerceAtLeast(0L)
        }

        internal fun hasNonZeroHeader(file: File): Boolean {
            if (!file.exists() || !file.isFile || file.length() < 16L) return false
            return runCatching {
                val buf = ByteArray(16)
                FileInputStream(file).use { input ->
                    val read = input.read(buf)
                    read >= 16 && buf.any { it != 0.toByte() }
                }
            }.getOrDefault(false)
        }

        internal fun isFileVerifiedCompleted(
            isDownloadingCompleted: Boolean,
            localPath: String?,
            fileExists: Boolean,
            fileLength: Long,
            expectedSize: Long,
            tdFileSize: Long,
            downloadedPrefixSize: Long = expectedSize,
            hasNonZeroHeader: Boolean = true
        ): Boolean {
            if (!isDownloadingCompleted || localPath.isNullOrBlank() || !fileExists || !hasNonZeroHeader) {
                return false
            }
            val targetSize = if (expectedSize > 0L) expectedSize else tdFileSize
            return targetSize > 0L &&
                downloadedPrefixSize >= targetSize &&
                fileLength == targetSize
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
        internal const val PART_SIZE = 524_288L // 512 KB (Telegram native MTProto part size)
        internal const val PIPELINE_CONCURRENCY = 4
        internal val PIPELINE_PRIORITIES = intArrayOf(32, 31, 30, 29)
        internal const val WINDOW_SIZE = PART_SIZE
        internal const val MAX_PARALLEL_WINDOWS = PIPELINE_CONCURRENCY
        internal const val PARALLEL_CHUNKS = PIPELINE_CONCURRENCY
        internal const val CHUNK_SIZE_BYTES = PART_SIZE
        internal const val CHUNK_ALIGN_BYTES = 131_072L // 128 KB
        private const val WATCHDOG_POLL_MS = 3_000L
        private const val NETWORK_SWITCH_STALL_TIMEOUT_MS = 8_000L
        private const val STALL_TIMEOUT_MS = 15_000L
        private const val TICKER_INTERVAL_MS = 1_000L
        private const val UI_EMIT_INTERVAL_MS = 1_000L
        private const val SPEED_WINDOW_MS = 12_000L
        private const val SPEED_EMA_ALPHA = 0.15
        private const val SPEED_DEADBAND_BYTES_PER_SEC = 157_286L // 0.15 MB/s deadband
        private const val MIN_SPEED_ELAPSED_MS = 900L
        private const val MIN_SPEED_GROWTH_BYTES = 16_384L // 16 KB
        private const val LOW_THROUGHPUT_BYTES_PER_SEC = 153_600L // 150 KB/s
        private const val TRUE_STALL_SECONDS = 15
        private const val RECOVERY_COOLDOWN_MS = 30_000L
        internal const val MAX_DISPLAY_SPEED_BYTES_PER_SEC = 150L * 1024L * 1024L // 150 MB/s cap
        private const val SPEED_SAMPLE_INTERVAL_MS = TICKER_INTERVAL_MS
        private const val EMA_WINDOW_SECONDS = 3.0
        private const val EMA_ALPHA = 0.3
        private const val META_CHECKPOINT_INTERVAL_BYTES = 2L * 1024L * 1024L

        internal fun buildPipelineWindows(
            verifiedPrefixBytes: Long,
            totalSize: Long,
            dispatchedOffsets: Set<Long>,
            concurrency: Int = PIPELINE_CONCURRENCY
        ): List<Pair<ChunkWindow, Int>> {
            if (totalSize <= 0L || verifiedPrefixBytes >= totalSize) return emptyList()
            val baseOffset = alignToWindow(verifiedPrefixBytes)
            val result = ArrayList<Pair<ChunkWindow, Int>>(concurrency)
            for (slot in 0 until concurrency) {
                val offset = baseOffset + slot * PART_SIZE
                if (offset >= totalSize) break
                if (offset in dispatchedOffsets) continue
                val limit = min(PART_SIZE, totalSize - offset)
                val priority = PIPELINE_PRIORITIES.getOrElse(slot) { 29 }
                result.add(ChunkWindow(offset = offset, limit = limit) to priority)
            }
            return result
        }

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
