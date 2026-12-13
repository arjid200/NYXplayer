package com.nyxplayer.app.storage

import android.content.Context
import com.nyxplayer.app.data.CredentialsRepository
import com.nyxplayer.app.download.ChunkDownloadManager
import com.nyxplayer.app.download.DownloadStatus
import com.nyxplayer.app.player.PlaybackPositionStore
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.tdlib.TdlibManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import java.io.File

internal data class CachedStreamFile(
    val file: File,
    val lengthBytes: Long,
    val lastModifiedMs: Long
)

class StreamCacheManager(
    private val context: Context,
    private val tdlibManager: TdlibManager,
    private val chunkDownloadManager: ChunkDownloadManager,
    private val playbackPositionStore: PlaybackPositionStore,
    private val credentialsRepository: CredentialsRepository
) {
    private val mutex = Mutex()

    private val tdlibFilesDir: File
        get() = File(context.cacheDir, "tdlib_files")

    private val legacyTdlibFilesDir: File
        get() = File(context.filesDir, "tdlib")

    private val coilCacheDir: File
        get() = File(context.cacheDir, "image_cache")

    suspend fun onStreamClosed(
        item: ForwardedMediaItem,
        activeFileId: Int,
        positionMs: Long,
        durationMs: Long
    ) {
        if (durationMs <= 0L) return
        val ratio = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        if (ratio >= WATCHED_COMPLETION_RATIO) {
            playbackPositionStore.markCompleted(item, durationMs)
            val autoClearEnabled = runCatching {
                credentialsRepository.autoClearWatchedStreamsFlow.first()
            }.getOrDefault(true)
            val isDownloaded = !item.localSavedUri.isNullOrBlank() ||
                chunkDownloadManager.downloads.value[item.itemKey]?.status is DownloadStatus.Completed
            if (shouldAutoPurgeStream(ratio, isDownloaded, autoClearEnabled) &&
                !isActiveDownload(item.itemKey)
            ) {
                purgeTdlibFile(activeFileId, item.fileId, item.uniqueFileId)
            }
        } else if (ratio >= CONTINUE_WATCHING_MIN_RATIO) {
            playbackPositionStore.saveProgress(item, positionMs, durationMs)
        }
        enforceStorageBudget()
    }

    suspend fun enforceStorageBudget(
        maxStreamCacheBytes: Long = DEFAULT_MAX_STREAM_CACHE_BYTES
    ) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val allFiles = scanTemporaryStreamFiles()
            if (allFiles.isEmpty()) return@withLock

            val protectedPaths = collectProtectedPaths()
            val watchedPaths = collectWatchedPaths()
            val toDelete = selectEvictionTargets(
                files = allFiles,
                protectedPaths = protectedPaths,
                watchedPaths = watchedPaths,
                maxCacheBytes = maxStreamCacheBytes,
                staleAgeMs = STALE_STREAM_AGE_MS,
                nowMs = System.currentTimeMillis()
            )
            for (target in toDelete) {
                runCatching { target.file.delete() }
            }
        }
    }

    suspend fun computeTemporaryCacheBytes(): Long = withContext(Dispatchers.IO) {
        val protectedPaths = collectProtectedPaths()
        val tdlibTempBytes = scanTemporaryStreamFiles()
            .filterNot { it.file.absolutePath in protectedPaths }
            .sumOf { it.lengthBytes }
        val coilBytes = if (coilCacheDir.exists()) {
            coilCacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        } else {
            0L
        }
        tdlibTempBytes + coilBytes
    }

    suspend fun clearAllTemporaryStreamCache(): Long = withContext(Dispatchers.IO) {
        mutex.withLock {
            val protectedPaths = collectProtectedPaths()
            val tempFiles = scanTemporaryStreamFiles()
            for (entry in tempFiles) {
                if (entry.file.absolutePath !in protectedPaths) {
                    runCatching { entry.file.delete() }
                }
            }
            if (coilCacheDir.exists()) {
                runCatching { coilCacheDir.deleteRecursively() }
            }
        }
        computeTemporaryCacheBytes()
    }

    private suspend fun purgeTdlibFile(
        activeFileId: Int,
        fallbackFileId: Int,
        uniqueFileId: String = ""
    ) {
        withContext(Dispatchers.IO) {
            val activeDownloads = chunkDownloadManager.downloads.value.values.filter {
                isProtectedDownloadStatus(it.status)
            }
            val protectedIds = activeDownloads.map { it.item.fileId }.toSet()
            val protectedUniqueIds = activeDownloads
                .mapNotNull { it.item.uniqueFileId.takeIf(String::isNotBlank) }
                .toSet()
            if (uniqueFileId.isNotBlank() && uniqueFileId in protectedUniqueIds) {
                return@withContext
            }

            val ids = listOf(activeFileId, fallbackFileId)
                .filter { it > 0 && it !in protectedIds }
                .distinct()
            for (fid in ids) {
                val fileInfo = tdlibManager.sendRequest(TdApi.GetFile(fid)).getOrNull()
                val remoteUid = fileInfo?.remote?.uniqueId.orEmpty()
                if (remoteUid.isNotBlank() && remoteUid in protectedUniqueIds) continue
                val path = fileInfo?.local?.path
                tdlibManager.sendRequest(TdApi.CancelDownloadFile(fid, false))
                tdlibManager.sendRequest(TdApi.DeleteFile(fid))
                if (!path.isNullOrBlank()) {
                    runCatching {
                        val f = File(path)
                        if (f.exists()) f.delete()
                    }
                }
            }
        }
    }

    private fun isActiveDownload(itemKey: String): Boolean {
        val status = chunkDownloadManager.downloads.value[itemKey]?.status ?: return false
        return isProtectedDownloadStatus(status)
    }

    private suspend fun collectProtectedPaths(): Set<String> {
        val protected = HashSet<String>()
        val downloads = chunkDownloadManager.downloads.value
        for ((_, task) in downloads) {
            if (isProtectedDownloadStatus(task.status)) {
                val fid = task.item.fileId
                if (fid > 0) {
                    val info = tdlibManager.sendRequest(TdApi.GetFile(fid)).getOrNull()
                    info?.local?.path?.takeIf { it.isNotBlank() }?.let { path ->
                        protected.add(File(path).absolutePath)
                    }
                }
            }
        }
        for (item in tdlibManager.mediaItems.value) {
            if (!item.localSavedUri.isNullOrBlank() && item.fileId > 0) {
                val info = tdlibManager.sendRequest(TdApi.GetFile(item.fileId)).getOrNull()
                info?.local?.path?.takeIf { it.isNotBlank() }?.let { path ->
                    protected.add(File(path).absolutePath)
                }
            }
        }
        return protected
    }

    private suspend fun collectWatchedPaths(): Set<String> {
        val watched = HashSet<String>()
        val progressMap = playbackPositionStore.progressMap.value
        for (item in tdlibManager.mediaItems.value) {
            if (!item.localSavedUri.isNullOrBlank()) continue
            val progress = progressMap[PlaybackPositionStore.keyFor(item)] ?: continue
            val isWatched = progress.completed || (
                progress.durationMs > 0L &&
                    (progress.positionMs.toFloat() / progress.durationMs.toFloat()) >= WATCHED_COMPLETION_RATIO
                )
            if (isWatched && item.fileId > 0) {
                val info = tdlibManager.sendRequest(TdApi.GetFile(item.fileId)).getOrNull()
                info?.local?.path?.takeIf { it.isNotBlank() }?.let { path ->
                    watched.add(File(path).absolutePath)
                }
            }
        }
        return watched
    }

    private fun scanTemporaryStreamFiles(): List<CachedStreamFile> {
        val roots = listOf(tdlibFilesDir, legacyTdlibFilesDir)
        val collected = ArrayList<CachedStreamFile>()
        for (root in roots) {
            if (!root.exists()) continue
            root.walkTopDown()
                .filter { it.isFile && !it.name.endsWith(".meta") }
                .forEach { file ->
                    collected.add(
                        CachedStreamFile(
                            file = file,
                            lengthBytes = file.length(),
                            lastModifiedMs = file.lastModified()
                        )
                    )
                }
        }
        return collected
    }

    companion object {
        const val DEFAULT_MAX_STREAM_CACHE_BYTES = 2_500_000_000L // 2.5 GB soft limit
        const val STALE_STREAM_AGE_MS = 72L * 60L * 60L * 1000L // 72 hours
        const val WATCHED_COMPLETION_RATIO = 0.90f
        const val CONTINUE_WATCHING_MIN_RATIO = 0.02f

        internal fun isProtectedDownloadStatus(status: DownloadStatus): Boolean {
            return status is DownloadStatus.Downloading ||
                status is DownloadStatus.Reconnecting ||
                status is DownloadStatus.SavingToFolder ||
                status is DownloadStatus.Paused ||
                status is DownloadStatus.FloodWait ||
                status is DownloadStatus.Queued
        }

        internal fun shouldAutoPurgeStream(
            watchProgressRatio: Float,
            isDownloaded: Boolean,
            autoClearEnabled: Boolean
        ): Boolean {
            return autoClearEnabled && !isDownloaded && watchProgressRatio >= WATCHED_COMPLETION_RATIO
        }

        internal fun selectEvictionTargets(
            files: List<CachedStreamFile>,
            protectedPaths: Set<String>,
            watchedPaths: Set<String>,
            maxCacheBytes: Long,
            staleAgeMs: Long,
            nowMs: Long
        ): List<CachedStreamFile> {
            val evicted = ArrayList<CachedStreamFile>()
            val evictedPaths = HashSet<String>()
            var remainingBytes = files.sumOf { it.lengthBytes }

            // Pass 1: Evict watched (>= 90%) unprotected stream chunks
            for (entry in files) {
                val abs = entry.file.absolutePath
                if (abs in protectedPaths) continue
                if (abs in watchedPaths) {
                    evicted.add(entry)
                    evictedPaths.add(abs)
                    remainingBytes -= entry.lengthBytes
                }
            }

            // Pass 2: Evict stale (> 72h) unprotected stream chunks
            for (entry in files) {
                val abs = entry.file.absolutePath
                if (abs in protectedPaths || abs in evictedPaths) continue
                if (nowMs - entry.lastModifiedMs >= staleAgeMs) {
                    evicted.add(entry)
                    evictedPaths.add(abs)
                    remainingBytes -= entry.lengthBytes
                }
            }

            // Pass 3: LRU eviction by oldest lastModifiedMs until total <= maxCacheBytes
            if (remainingBytes > maxCacheBytes) {
                val lruCandidates = files
                    .filter { entry ->
                        val abs = entry.file.absolutePath
                        abs !in protectedPaths && abs !in evictedPaths
                    }
                    .sortedBy { it.lastModifiedMs }
                for (entry in lruCandidates) {
                    if (remainingBytes <= maxCacheBytes) break
                    evicted.add(entry)
                    evictedPaths.add(entry.file.absolutePath)
                    remainingBytes -= entry.lengthBytes
                }
            }

            return evicted
        }
    }
}
