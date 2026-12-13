package com.nyxplayer.app.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.nyxplayer.app.download.ChunkDownloadManager
import com.nyxplayer.app.security.HeaderCheckResult
import com.nyxplayer.app.security.MediaSecurityValidator
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.tdlib.TdException
import com.nyxplayer.app.tdlib.TdlibManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.min

@UnstableApi
class TdlibStreamingDataSource(
    private val tdlibManager: TdlibManager,
    private val item: ForwardedMediaItem,
    private val onSpeedUpdate: (Long) -> Unit = {},
    private val onBufferedBytesUpdate: (Long) -> Unit = {}
) : BaseDataSource(/* isNetwork = */ true) {

    class Factory(
        private val tdlibManager: TdlibManager,
        private val item: ForwardedMediaItem,
        private val onSpeedUpdate: (Long) -> Unit = {},
        private val onBufferedBytesUpdate: (Long) -> Unit = {}
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource {
            return TdlibStreamingDataSource(
                tdlibManager = tdlibManager,
                item = item,
                onSpeedUpdate = onSpeedUpdate,
                onBufferedBytesUpdate = onBufferedBytesUpdate
            )
        }
    }

    private val lock = ReentrantLock()
    private val dataAvailableCondition = lock.newCondition()

    @Volatile
    private var closed = false

    @Volatile
    private var opened = false

    @Volatile
    private var currentFileId = item.fileId

    @Volatile
    private var latestLocalFile: TdApi.LocalFile? = null

    private var openedUri: Uri? = null
    private var currentOffset: Long = 0L
    private var bytesRemaining: Long = 0L
    private var effectiveFileSize: Long = item.fileSize
    private var randomAccessFile: RandomAccessFile? = null
    private var openedFilePath: String? = null
    private var updatesJob: Job? = null
    private var headerVerified = false

    override fun open(dataSpec: DataSpec): Long {
        if (!MediaSecurityValidator.isAllowedVideoMetadata(item.fileName, item.mimeType)) {
            throw IOException("Blocked Unsafe File: Unsupported or dangerous file type")
        }
        closed = false
        headerVerified = false
        openedUri = dataSpec.uri
        val uriFileId = dataSpec.uri.lastPathSegment?.toIntOrNull()
        if (uriFileId != null && uriFileId > 0) {
            currentFileId = uriFileId
        }
        val uriSize = dataSpec.uri.getQueryParameter("size")?.toLongOrNull()
        effectiveFileSize = if (uriSize != null && uriSize > 0L) uriSize else item.fileSize
        currentOffset = dataSpec.position
        bytesRemaining = computeBytesRemaining(
            position = dataSpec.position,
            requestedLength = dataSpec.length,
            fileSize = effectiveFileSize
        )

        transferInitializing(dataSpec)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        var emaSpeed = 0.0
        var lastSampleBytes = 0L
        var lastSampleTimeMs = System.currentTimeMillis()

        updatesJob = scope.launch {
            tdlibManager.fileUpdates.collect { file ->
                if (file.id != currentFileId || closed) return@collect
                val local = file.local ?: return@collect
                latestLocalFile = local

                val downloadedEnd = computeDownloadedEnd(local, effectiveFileSize)
                onBufferedBytesUpdate(downloadedEnd)

                val now = System.currentTimeMillis()
                val elapsed = now - lastSampleTimeMs
                if (elapsed >= 300L) {
                    val delta = (downloadedEnd - lastSampleBytes).coerceAtLeast(0L)
                    emaSpeed = ChunkDownloadManager.computeEmaSpeed(
                        previousEmaBytesPerSec = emaSpeed,
                        deltaBytes = delta,
                        elapsedMs = elapsed
                    )
                    lastSampleBytes = downloadedEnd
                    lastSampleTimeMs = now
                    onSpeedUpdate(emaSpeed.toLong())
                }

                lock.withLock {
                    dataAvailableCondition.signalAll()
                }
            }
        }

        val initialFile = runBlocking(Dispatchers.IO) {
            if (currentFileId <= 0) {
                val resolvedFid = tdlibManager.resolveActiveFileId(item)
                if (resolvedFid > 0) {
                    currentFileId = resolvedFid
                }
            }
            if (currentFileId > 0) {
                activeStreamIds.add(currentFileId)
            }
            triggerDownloadWithRefresh(dataSpec.position, STREAM_WINDOW_BYTES)
        }
        latestLocalFile = initialFile.local
        initialFile.local?.let { local ->
            onBufferedBytesUpdate(computeDownloadedEnd(local, effectiveFileSize))
        }

        // Wait up to 12 seconds until local file exists and header/seek bytes are written
        val minRequiredBytes = if (bytesRemaining > 0L) {
            min(MediaSecurityValidator.HEADER_INSPECT_BYTES.toLong(), bytesRemaining)
        } else {
            MediaSecurityValidator.HEADER_INSPECT_BYTES.toLong()
        }
        val openDeadlineMs = System.currentTimeMillis() + OPEN_READY_TIMEOUT_MS
        while (!closed) {
            val local = latestLocalFile
            if (local != null && local.path.isNotBlank()) {
                val physicalFile = File(local.path)
                if (physicalFile.exists()) {
                    val available = availableBytesAt(local, dataSpec.position, effectiveFileSize)
                    if (available >= minRequiredBytes || local.isDownloadingCompleted) {
                        break
                    }
                }
            }
            if (System.currentTimeMillis() >= openDeadlineMs) {
                if (latestLocalFile?.path.isNullOrBlank()) {
                    close()
                    throw IOException("Timed out waiting for TDLib stream to initialize")
                }
                break
            }
            lock.withLock {
                if (closed) throw InterruptedIOException("TdlibStreamingDataSource closed")
                dataAvailableCondition.await(OPEN_POLL_MS, TimeUnit.MILLISECONDS)
            }
        }

        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    private suspend fun triggerDownloadWithRefresh(offset: Long, limit: Long): TdApi.File {
        val firstAttempt = tdlibManager.sendRequest(
            TdApi.DownloadFile(currentFileId, STREAM_PRIORITY, offset, limit, false)
        )
        if (firstAttempt.isSuccess) {
            return firstAttempt.getOrThrow()
        }

        val error = firstAttempt.exceptionOrNull()
        if (error is TdException &&
            error.code == 400 &&
            (error.message.contains("FILE_REFERENCE_EXPIRED", ignoreCase = true) ||
                error.message.contains("File not found", ignoreCase = true))
        ) {
            val refreshedId = tdlibManager.resolveActiveFileId(item, forceRefresh = true)
            if (refreshedId > 0) {
                activeStreamIds.remove(currentFileId)
                currentFileId = refreshedId
                activeStreamIds.add(currentFileId)
                val retry = tdlibManager.sendRequest(
                    TdApi.DownloadFile(currentFileId, STREAM_PRIORITY, offset, limit, false)
                )
                return retry.getOrElse { throw IOException(it.message, it) }
            }
        }

        throw IOException(error?.message ?: "TDLib DownloadFile failed", error)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        var lastRequestedOffset = -1L
        var waitStartMs = System.currentTimeMillis()

        while (!closed) {
            val local = latestLocalFile
            if (local != null && local.path.isNotBlank()) {
                val available = availableBytesAt(local, currentOffset, effectiveFileSize)
                if (available > 0L) {
                    val hasPrefixReady = local.isDownloadingCompleted ||
                        (local.downloadOffset == 0L &&
                            local.downloadedPrefixSize >= MediaSecurityValidator.HEADER_INSPECT_BYTES)
                    if (!headerVerified && currentOffset == 0L && hasPrefixReady) {
                        when (val check = MediaSecurityValidator.verifyFileHeader(File(local.path))) {
                            is HeaderCheckResult.Valid -> headerVerified = true
                            is HeaderCheckResult.PendingPrefixBytes -> Unit
                            is HeaderCheckResult.Blocked -> {
                                CoroutineScope(Dispatchers.IO).launch {
                                    tdlibManager.sendRequest(TdApi.DeleteFile(currentFileId))
                                }
                                close()
                                throw IOException("Blocked Unsafe File: ${check.reason}")
                            }
                        }
                    }
                    val raf = ensureRandomAccessFile(local.path)
                    val toRead = min(min(length.toLong(), bytesRemaining), available).toInt()
                    if (toRead > 0) {
                        raf.seek(currentOffset)
                        val bytesRead = raf.read(buffer, offset, toRead)
                        if (bytesRead > 0) {
                            currentOffset += bytesRead
                            bytesRemaining -= bytesRead
                            bytesTransferred(bytesRead)
                            return bytesRead
                        }
                    }
                }
            }

            if (lastRequestedOffset != currentOffset) {
                lastRequestedOffset = currentOffset
                waitStartMs = System.currentTimeMillis()
                runCatching {
                    runBlocking(Dispatchers.IO) {
                        tdlibManager.sendRequest(
                            TdApi.DownloadFile(
                                currentFileId,
                                STREAM_PRIORITY,
                                currentOffset,
                                STREAM_WINDOW_BYTES,
                                false
                            )
                        )
                    }
                }
            } else if (System.currentTimeMillis() - waitStartMs >= READ_TIMEOUT_MS) {
                throw IOException("Timed out waiting for TDLib bytes at offset $currentOffset")
            }

            lock.withLock {
                if (closed) {
                    throw InterruptedIOException("TdlibStreamingDataSource closed")
                }
                dataAvailableCondition.await(WAIT_SLICE_MS, TimeUnit.MILLISECONDS)
            }
        }

        throw InterruptedIOException("TdlibStreamingDataSource closed")
    }

    private fun ensureRandomAccessFile(path: String): RandomAccessFile {
        val current = randomAccessFile
        if (current != null && openedFilePath == path) {
            return current
        }
        current?.close()
        val file = File(path)
        if (!file.exists()) {
            throw IOException("TDLib local file does not exist yet: $path")
        }
        return RandomAccessFile(file, "r").also {
            randomAccessFile = it
            openedFilePath = path
        }
    }

    override fun getUri(): Uri? = openedUri

    override fun close() {
        closed = true
        lock.withLock {
            dataAvailableCondition.signalAll()
        }
        updatesJob?.cancel()
        updatesJob = null

        runCatching { randomAccessFile?.close() }
        randomAccessFile = null
        openedFilePath = null
        openedUri = null

        if (currentFileId > 0) {
            activeStreamIds.remove(currentFileId)
        }
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    companion object {
        private val activeStreamIds = ConcurrentHashMap.newKeySet<Int>()

        fun isStreamActive(fileId: Int): Boolean = fileId > 0 && fileId in activeStreamIds

        private const val STREAM_PRIORITY = 32
        private const val STREAM_WINDOW_BYTES = 1_048_576L
        private const val OPEN_POLL_MS = 50L
        private const val OPEN_READY_TIMEOUT_MS = 12_000L
        private const val READ_TIMEOUT_MS = 12_000L
        private const val WAIT_SLICE_MS = 200L

        internal fun computeBytesRemaining(
            position: Long,
            requestedLength: Long,
            fileSize: Long
        ): Long {
            return if (requestedLength != C.LENGTH_UNSET.toLong()) {
                requestedLength.coerceAtLeast(0L)
            } else {
                (fileSize - position).coerceAtLeast(0L)
            }
        }

        internal fun computeDownloadedEnd(local: TdApi.LocalFile, fileSize: Long): Long {
            if (local.isDownloadingCompleted) return fileSize
            val prefixEnd = local.downloadOffset + local.downloadedPrefixSize
            return maxOf(prefixEnd, local.downloadedSize).coerceIn(0L, fileSize)
        }

        internal fun availableBytesAt(
            local: TdApi.LocalFile,
            offset: Long,
            fileSize: Long
        ): Long {
            if (local.isDownloadingCompleted) {
                return (fileSize - offset).coerceAtLeast(0L)
            }
            val start = local.downloadOffset
            val prefixEnd = start + local.downloadedPrefixSize
            if (offset in start until prefixEnd) {
                return (prefixEnd - offset).coerceAtLeast(0L)
            }
            val diskFile = if (local.path.isNotBlank()) File(local.path) else null
            if (diskFile != null && diskFile.exists() && local.downloadedSize > offset) {
                val diskLen = diskFile.length()
                if (diskLen > offset && offset == 0L) {
                    return (min(diskLen, local.downloadedSize) - offset).coerceAtLeast(0L)
                }
            }
            return 0L
        }
    }
}
