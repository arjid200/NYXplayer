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
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.min

@UnstableApi
class TdlibStreamingDataSource(
    private val tdlibManager: TdlibManager,
    private val item: ForwardedMediaItem,
    private val onSpeedUpdate: (Long) -> Unit = {},
    private val onBufferedBytesUpdate: (Long) -> Unit = {},
    private val onResolvedFileId: (Int) -> Unit = {},
    initialFileId: Int = item.fileId,
    private val parentFactory: Factory? = null
) : BaseDataSource(/* isNetwork = */ true) {

    class Factory(
        private val tdlibManager: TdlibManager,
        private val item: ForwardedMediaItem,
        private val onSpeedUpdate: (Long) -> Unit = {},
        private val onBufferedBytesUpdate: (Long) -> Unit = {},
        private val onResolvedFileId: (Int) -> Unit = {}
    ) : DataSource.Factory {
        @Volatile
        private var cachedResolvedFileId: Int = item.fileId

        @Volatile
        internal var tailCacheStartOffset: Long = -1L

        @Volatile
        internal var tailCacheBytes: ByteArray? = null

        @Volatile
        internal var tailCacheAttempted: Boolean = false

        @Volatile
        internal var tailCacheTimedOut: Boolean = false

        private val heldFileIds = ConcurrentHashMap.newKeySet<Int>()

        init {
            if (item.fileId > 0 && heldFileIds.add(item.fileId)) {
                incrementStreamCount(item.fileId)
            }
        }

        internal suspend fun ensureTailCache(fileId: Int, fileSize: Long) {
            if (tailCacheAttempted || fileId <= 0 || fileSize <= 1_048_576L) return
            tailCacheAttempted = true
            val tailLen = min(TAIL_CACHE_BYTES, fileSize).toInt()
            val tailOffset = (fileSize - tailLen.toLong()).coerceAtLeast(0L)
            val tStart = android.os.SystemClock.elapsedRealtime()
            android.util.Log.i("NyxStreamPerf", "t2_tailCacheStart fileId=$fileId tailOffset=$tailOffset bytes=$tailLen")

            val loaded = withTimeoutOrNull(TAIL_CACHE_TIMEOUT_MS) {
                tdlibManager.wakeNetworkTransport()
                val dlFile = tdlibManager.sendRequest(
                    TdApi.DownloadFile(fileId, STREAM_PRIORITY, tailOffset, tailLen.toLong(), false)
                ).getOrNull()
                var currentLocal = dlFile?.local
                while (true) {
                    if (currentLocal != null && currentLocal.path.isNotBlank()) {
                        val f = File(currentLocal.path)
                        if (f.exists() && availableBytesAt(currentLocal, tailOffset, fileSize) >= tailLen.toLong()) {
                            val buf = ByteArray(tailLen)
                            val readCount = RandomAccessFile(f, "r").use { raf ->
                                raf.seek(tailOffset)
                                var total = 0
                                while (total < tailLen) {
                                    val r = raf.read(buf, total, tailLen - total)
                                    if (r <= 0) break
                                    total += r
                                }
                                total
                            }
                            if (readCount == tailLen) {
                                return@withTimeoutOrNull buf
                            }
                        }
                    }
                    kotlinx.coroutines.delay(50L)
                    currentLocal = tdlibManager.sendRequest(TdApi.GetFile(fileId)).getOrNull()?.local
                }
                @Suppress("UNREACHABLE_CODE")
                null
            }
            val elapsed = android.os.SystemClock.elapsedRealtime() - tStart
            if (loaded != null) {
                tailCacheStartOffset = tailOffset
                tailCacheBytes = loaded
                android.util.Log.i(
                    "NyxStreamPerf",
                    "t3_tailCacheDone fileId=$fileId bytes=${loaded.size} elapsedMs=$elapsed"
                )
            } else {
                tailCacheTimedOut = true
                android.util.Log.w(
                    "NyxStreamPerf",
                    "t3_tailCacheTimeout fileId=$fileId tailOffset=$tailOffset elapsedMs=$elapsed"
                )
            }
        }

        override fun createDataSource(): DataSource {
            val initial = cachedResolvedFileId
            if (initial > 0 && heldFileIds.add(initial)) {
                incrementStreamCount(initial)
            }
            return TdlibStreamingDataSource(
                tdlibManager = tdlibManager,
                item = item,
                onSpeedUpdate = onSpeedUpdate,
                onBufferedBytesUpdate = onBufferedBytesUpdate,
                onResolvedFileId = { freshFid ->
                    if (freshFid > 0) {
                        cachedResolvedFileId = freshFid
                        if (heldFileIds.add(freshFid)) {
                            incrementStreamCount(freshFid)
                        }
                    }
                    onResolvedFileId(freshFid)
                },
                initialFileId = cachedResolvedFileId,
                parentFactory = this
            )
        }

        fun release() {
            tailCacheBytes = null
            tailCacheStartOffset = -1L
            val snapshot = heldFileIds.toList()
            heldFileIds.clear()
            for (fid in snapshot) {
                decrementStreamCount(fid)
            }
        }
    }

    private val lock = ReentrantLock()
    private val dataAvailableCondition = lock.newCondition()
    private val rafLock = Any()
    private val closedFlag = java.util.concurrent.atomic.AtomicBoolean(false)

    private var closed: Boolean
        get() = closedFlag.get()
        set(value) {
            closedFlag.set(value)
        }

    @Volatile
    private var opened = false

    @Volatile
    private var currentFileId = initialFileId

    @Volatile
    private var latestLocalFile: TdApi.LocalFile? = null

    @Volatile
    private var lastFileUpdateMs: Long = 0L

    private var openedUri: Uri? = null
    private var currentOffset: Long = 0L
    private var bytesRemaining: Long = 0L
    private var effectiveFileSize: Long = item.fileSize
    private var randomAccessFile: RandomAccessFile? = null
    private var openedFilePath: String? = null
    private val readBuffer = ByteArray(65_536)
    private var readAheadStartOffset: Long = -1L
    private var readAheadLength: Int = 0
    private var updatesJob: Job? = null
    private var headerVerified = false
    private var openStartElapsedMs = 0L
    private var openStartPos = 0L
    private var sessionBytesRead = 0L
    private var sessionReadCalls = 0
    private var sessionWaitMs = 0L
    private var pendingTransferredBytes = 0
    private var loggedFirstRead = false
    private var loggedFirstUpdate = false
    private var loggedFirstDiskByte = false
    private var isBoundedInitialProbe = false
    private var initialProbeUpgraded = false
    private var servingFromTailCache = false

    override fun open(dataSpec: DataSpec): Long {
        android.util.Log.e("NyxStream", "open uri=${dataSpec.uri} pos=${dataSpec.position} len=${dataSpec.length}")
        if (!MediaSecurityValidator.isAllowedVideoMetadata(item.fileName, item.mimeType)) {
            throw IOException("Blocked Unsafe File: Unsupported or dangerous file type")
        }
        if (dataSpec.position < 0L) {
            throw IOException("Invalid negative DataSpec position: ${dataSpec.position}")
        }
        closed = false
        headerVerified = false
        loggedFirstRead = false
        loggedFirstUpdate = false
        loggedFirstDiskByte = false
        servingFromTailCache = false
        readAheadStartOffset = -1L
        readAheadLength = 0
        openStartElapsedMs = android.os.SystemClock.elapsedRealtime()
        openStartPos = dataSpec.position
        sessionBytesRead = 0L
        sessionReadCalls = 0
        sessionWaitMs = 0L
        pendingTransferredBytes = 0
        openedUri = dataSpec.uri
        if (currentFileId <= 0) {
            val uriFileId = dataSpec.uri.lastPathSegment?.toIntOrNull()
            if (uriFileId != null && uriFileId > 0) {
                currentFileId = uriFileId
            }
        }
        isBoundedInitialProbe = dataSpec.position == 0L && dataSpec.length == C.LENGTH_UNSET.toLong()
        initialProbeUpgraded = false
        val uriSize = dataSpec.uri.getQueryParameter("size")?.toLongOrNull()
        effectiveFileSize = if (uriSize != null && uriSize > 0L) uriSize else item.fileSize
        currentOffset = dataSpec.position
        bytesRemaining = computeBytesRemaining(
            position = dataSpec.position,
            requestedLength = dataSpec.length,
            fileSize = effectiveFileSize
        )

        // Fast-path: if requested position lies within the cached 512 KB tail, serve from memory
        // without issuing DownloadFile or cancelling the active pos=0 stream.
        val tailBytes = parentFactory?.tailCacheBytes
        val tailStart = parentFactory?.tailCacheStartOffset ?: -1L
        if (tailBytes != null && tailStart >= 0L &&
            dataSpec.position >= tailStart &&
            dataSpec.position < tailStart + tailBytes.size
        ) {
            servingFromTailCache = true
            opened = true
            transferInitializing(dataSpec)
            transferStarted(dataSpec)
            android.util.Log.i(
                "NyxStream",
                "open tailCacheHit fid=$currentFileId pos=${dataSpec.position} returnLen=$bytesRemaining"
            )
            return bytesRemaining
        }

        if (dataSpec.position == 0L) {
            android.util.Log.i("NyxStreamPerf", "t4_streamOpen0 fileId=$currentFileId size=$effectiveFileSize")
        } else {
            android.util.Log.i("NyxStreamPerf", "t2_downloadFileSent fileId=$currentFileId pos=${dataSpec.position}")
        }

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
                lastFileUpdateMs = System.currentTimeMillis()
                if (!loggedFirstUpdate) {
                    loggedFirstUpdate = true
                    val dt = android.os.SystemClock.elapsedRealtime() - openStartElapsedMs
                    android.util.Log.i("NyxStreamPerf", "t3_firstUpdateFile fileId=$currentFileId elapsedMs=$dt")
                }
                if (!loggedFirstDiskByte && local.path.isNotBlank() &&
                    (local.downloadedPrefixSize > 0L || local.downloadedSize > 0L)
                ) {
                    loggedFirstDiskByte = true
                    val dt = android.os.SystemClock.elapsedRealtime() - openStartElapsedMs
                    android.util.Log.i("NyxStreamPerf", "t4_firstByteWrittenToDisk fileId=$currentFileId elapsedMs=$dt")
                }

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
                val resolvedFid = withTimeoutOrNull(10_000L) {
                    tdlibManager.resolveActiveFileId(item)
                } ?: 0
                if (resolvedFid > 0) {
                    currentFileId = resolvedFid
                }
            }
            val preCheckFile = if (currentFileId > 0) {
                withTimeoutOrNull(6_000L) {
                    tdlibManager.sendRequest(TdApi.GetFile(currentFileId)).getOrNull()
                }
            } else null
            val expectedUid = item.uniqueFileId.trim()
            val actualUid = preCheckFile?.remote?.uniqueId?.trim().orEmpty()
            if ((expectedUid.isNotBlank() && actualUid != expectedUid) || preCheckFile == null) {
                val refreshedFid = withTimeoutOrNull(10_000L) {
                    tdlibManager.resolveActiveFileId(item, forceRefresh = true)
                } ?: 0
                if (refreshedFid > 0) {
                    currentFileId = refreshedFid
                }
            }
            if (currentFileId > 0) {
                incrementStreamCount(currentFileId)
                // Cancel any stale prior stream downloads so TDLib gives 100% bandwidth to this movie.
                val staleFids = activeDownloadOffsets.keys.filter { it != currentFileId && !isStreamActive(it) }
                for (staleFid in staleFids) {
                    activeDownloadOffsets.remove(staleFid)
                    scope.launch {
                        runCatching { tdlibManager.sendRequest(TdApi.CancelDownloadFile(staleFid, false)) }
                    }
                }
            }
            val existingFile = if (preCheckFile != null && currentFileId == preCheckFile.id) {
                preCheckFile
            } else if (currentFileId > 0) {
                withTimeoutOrNull(6_000L) {
                    tdlibManager.sendRequest(TdApi.GetFile(currentFileId)).getOrNull()
                }
            } else null
            val openMinReadyBytes = if (dataSpec.position == 0L) 4_096L else 16_384L
            val alreadyContiguous = existingFile?.local?.let { local ->
                local.path.isNotBlank() &&
                    availableBytesAt(local, dataSpec.position, effectiveFileSize) >=
                    min(openMinReadyBytes, bytesRemaining.coerceAtLeast(1L))
            } == true

            // Do not block initial pos=0 startup on tailCache; stream offset=0 immediately.

            val initialRequestLimit = 0L
            var fileResult = if (alreadyContiguous && existingFile != null) {
                val existingLocal = existingFile.local
                if (existingLocal != null && !existingLocal.isDownloadingCompleted) {
                    scope.launch {
                        runCatching {
                            tdlibManager.sendRequest(
                                TdApi.DownloadFile(currentFileId, STREAM_PRIORITY, dataSpec.position, 0L, false)
                            )
                        }
                    }
                }
                existingFile
            } else {
                tdlibManager.wakeNetworkTransport()
                triggerDownloadWithRefresh(dataSpec.position, initialRequestLimit)
            }
            if (fileResult.local?.path.isNullOrBlank()) {
                val freshFid = withTimeoutOrNull(10_000L) {
                    tdlibManager.resolveActiveFileId(item, forceRefresh = true)
                } ?: 0
                if (freshFid > 0 && freshFid != currentFileId) {
                    decrementStreamCount(currentFileId)
                    activeDownloadOffsets.remove(currentFileId)
                    currentFileId = freshFid
                    incrementStreamCount(currentFileId)
                    fileResult = triggerDownloadWithRefresh(dataSpec.position, initialRequestLimit)
                }
            }
            fileResult
        }
        if (currentFileId > 0) {
            onResolvedFileId(currentFileId)
        }
        val resolvedSize = initialFile.size.takeIf { it > 0L } ?: initialFile.expectedSize
        if (resolvedSize > 0L &&
            (effectiveFileSize <= 0L ||
                (dataSpec.length == C.LENGTH_UNSET.toLong() && effectiveFileSize != resolvedSize))
        ) {
            effectiveFileSize = resolvedSize
            bytesRemaining = computeBytesRemaining(
                position = dataSpec.position,
                requestedLength = dataSpec.length,
                fileSize = effectiveFileSize
            )
        }
        latestLocalFile = initialFile.local
        lastFileUpdateMs = System.currentTimeMillis()
        initialFile.local?.let { local ->
            onBufferedBytesUpdate(computeDownloadedEnd(local, effectiveFileSize))
        }

        // Wait briefly until local file exists and minimal header bytes are ready
        val probeTargetBytes = if (isBoundedInitialProbe) 4_096L else 16_384L
        val minRequiredBytes = if (bytesRemaining > 0L) {
            min(probeTargetBytes, bytesRemaining)
        } else {
            probeTargetBytes
        }
        val openDeadlineMs = System.currentTimeMillis() + OPEN_READY_TIMEOUT_MS
        while (!closed) {
            val local = latestLocalFile
            if (local != null && local.path.isNotBlank()) {
                val physicalFile = File(local.path)
                if (physicalFile.exists()) {
                    val available = availableBytesAt(local, dataSpec.position, effectiveFileSize)
                    if (available >= minRequiredBytes || local.isDownloadingCompleted) {
                        val openDt = android.os.SystemClock.elapsedRealtime() - openStartElapsedMs
                        android.util.Log.e(
                            "NyxStream",
                            "open ready fid=$currentFileId pos=${dataSpec.position} returnLen=$bytesRemaining fileSize=$effectiveFileSize avail=$available dlOff=${local.downloadOffset} prefix=${local.downloadedPrefixSize} ms=$openDt"
                        )
                        break
                    }
                }
            }
            val nowMs = System.currentTimeMillis()
            if (nowMs >= openDeadlineMs) {
                val readyBytes = local?.let { availableBytesAt(it, dataSpec.position, effectiveFileSize) } ?: 0L
                android.util.Log.e("NyxStream", "open timeout fileId=$currentFileId localPath=${local?.path} readyBytes=$readyBytes")
                if (local?.path.isNullOrBlank() || (readyBytes <= 0L && local?.isDownloadingCompleted != true)) {
                    close()
                    throw IOException("Timed out waiting for TDLib stream to initialize")
                }
                break
            }
            if (nowMs - lastFileUpdateMs >= GET_FILE_POLL_INTERVAL_MS && currentFileId > 0) {
                lastFileUpdateMs = nowMs
                pollFileState(currentFileId)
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
        activeDownloadOffsets[currentFileId] = offset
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
                decrementStreamCount(currentFileId)
                activeDownloadOffsets.remove(currentFileId)
                currentFileId = refreshedId
                incrementStreamCount(currentFileId)
                activeDownloadOffsets[currentFileId] = offset
                val retry = tdlibManager.sendRequest(
                    TdApi.DownloadFile(currentFileId, STREAM_PRIORITY, offset, limit, false)
                )
                return retry.getOrElse { throw IOException(it.message, it) }
            }
        }

        throw IOException(error?.message ?: "TDLib DownloadFile failed", error)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (servingFromTailCache) {
            if (length < 0 || offset < 0 || offset + length > buffer.size) {
                throw IOException("Invalid read bounds offset=$offset length=$length bufSize=${buffer.size}")
            }
            if (length == 0) return 0
            if (bytesRemaining <= 0L) return C.RESULT_END_OF_INPUT
            val tailBytes = parentFactory?.tailCacheBytes ?: return C.RESULT_END_OF_INPUT
            val tailStart = parentFactory.tailCacheStartOffset
            val localPos = (currentOffset - tailStart).toInt()
            if (localPos < 0 || localPos >= tailBytes.size) {
                bytesRemaining = 0L
                return C.RESULT_END_OF_INPUT
            }
            val toCopy = min(min(length.toLong(), bytesRemaining), (tailBytes.size - localPos).toLong()).toInt()
            if (toCopy <= 0) {
                bytesRemaining = 0L
                return C.RESULT_END_OF_INPUT
            }
            System.arraycopy(tailBytes, localPos, buffer, offset, toCopy)
            currentOffset += toCopy.toLong()
            bytesRemaining -= toCopy.toLong()
            sessionBytesRead += toCopy.toLong()
            sessionReadCalls++
            pendingTransferredBytes += toCopy
            if (pendingTransferredBytes >= 16_384) {
                bytesTransferred(pendingTransferredBytes)
                pendingTransferredBytes = 0
            }
            return toCopy
        }
        if (length == 1 &&
            (headerVerified || currentOffset > 0L) &&
            readAheadLength > 0 &&
            currentOffset >= readAheadStartOffset &&
            currentOffset < readAheadStartOffset + readAheadLength &&
            bytesRemaining > 0L
        ) {
            buffer[offset] = readBuffer[(currentOffset - readAheadStartOffset).toInt()]
            currentOffset += 1L
            bytesRemaining -= 1L
            sessionBytesRead += 1L
            sessionReadCalls++
            pendingTransferredBytes++
            if (pendingTransferredBytes >= 16_384) {
                bytesTransferred(pendingTransferredBytes)
                pendingTransferredBytes = 0
            }
            return 1
        }
        if (length < 0 || offset < 0 || offset + length > buffer.size) {
            throw IOException("Invalid read bounds offset=$offset length=$length bufSize=${buffer.size}")
        }
        if (length == 0) return 0
        if (bytesRemaining <= 0L) return C.RESULT_END_OF_INPUT
        if (effectiveFileSize > 0L && currentOffset >= effectiveFileSize) {
            bytesRemaining = 0L
            return C.RESULT_END_OF_INPUT
        }

        // Fast path: serve sequential small reads (e.g. MKV EBML Cues) directly from 64 KB read-ahead buffer.
        val cachedEnd = readAheadStartOffset + readAheadLength
        if ((headerVerified || currentOffset > 0L) &&
            readAheadLength > 0 &&
            currentOffset >= readAheadStartOffset &&
            currentOffset < cachedEnd
        ) {
            val cacheOffset = (currentOffset - readAheadStartOffset).toInt()
            val cacheAvailable = (readAheadLength - cacheOffset).toLong()
            val toCopy = min(min(length.toLong(), bytesRemaining), cacheAvailable).toInt()
            if (toCopy > 0) {
                System.arraycopy(readBuffer, cacheOffset, buffer, offset, toCopy)
                sessionBytesRead += toCopy.toLong()
                sessionReadCalls++
                currentOffset += toCopy.toLong()
                bytesRemaining -= toCopy.toLong()
                pendingTransferredBytes += toCopy
                if (pendingTransferredBytes >= 16_384) {
                    bytesTransferred(pendingTransferredBytes)
                    pendingTransferredBytes = 0
                }
                return toCopy
            }
        }

        var lastRequestedOffset = -1L
        var waitStartMs = System.currentTimeMillis()
        var lastProgressMs = waitStartMs
        var lastObservedPrefixBytes = -1L
        var lastRangeTriggerMs = 0L
        var loggedStall = false

        while (!closed) {
            val local = latestLocalFile
            if (local != null) {
                val observedProgress = local.downloadedPrefixSize + local.downloadedSize
                if (observedProgress > lastObservedPrefixBytes) {
                    lastObservedPrefixBytes = observedProgress
                    lastProgressMs = System.currentTimeMillis()
                }
            }
            if (local != null && local.path.isNotBlank() && File(local.path).exists()) {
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
                    var endOfStreamReached = false
                    var bytesRead = 0
                    synchronized(rafLock) {
                        if (closed) throw InterruptedIOException("TdlibStreamingDataSource closed")
                        val raf = ensureRandomAccessFile(local.path)
                        val fileLength = raf.length().coerceAtLeast(0L)
                        val safeOffset = currentOffset.coerceIn(0L, fileLength)
                        if ((local.isDownloadingCompleted || (effectiveFileSize > 0L && fileLength >= effectiveFileSize)) &&
                            safeOffset >= fileLength
                        ) {
                            endOfStreamReached = true
                        } else {
                            val physicalAvailable = min(available, (fileLength - safeOffset).coerceAtLeast(0L))
                            val toRead = min(min(length.toLong(), bytesRemaining), physicalAvailable).toInt()
                            if (toRead > 0) {
                                raf.seek(safeOffset)
                                bytesRead = if (toRead < readBuffer.size && physicalAvailable > toRead) {
                                    val fillTarget = min(readBuffer.size.toLong(), physicalAvailable).toInt()
                                    val filled = raf.read(readBuffer, 0, fillTarget)
                                    if (filled > 0) {
                                        readAheadStartOffset = safeOffset
                                        readAheadLength = filled
                                        val copyCount = min(toRead, filled)
                                        System.arraycopy(readBuffer, 0, buffer, offset, copyCount)
                                        copyCount
                                    } else {
                                        readAheadStartOffset = -1L
                                        readAheadLength = 0
                                        filled
                                    }
                                } else {
                                    readAheadStartOffset = -1L
                                    readAheadLength = 0
                                    raf.read(buffer, offset, toRead)
                                }
                                if (bytesRead == -1 && (local.isDownloadingCompleted || (effectiveFileSize > 0L && safeOffset >= effectiveFileSize))) {
                                    endOfStreamReached = true
                                } else if (bytesRead > 0) {
                                    currentOffset = safeOffset + bytesRead.toLong()
                                }
                            }
                        }
                    }
                    if (endOfStreamReached) {
                        bytesRemaining = 0L
                        return C.RESULT_END_OF_INPUT
                    }
                    if (bytesRead > 0) {
                        sessionBytesRead += bytesRead.toLong()
                        sessionReadCalls++
                        if (!loggedFirstRead) {
                            loggedFirstRead = true
                            val dt = android.os.SystemClock.elapsedRealtime() - openStartElapsedMs
                            android.util.Log.i(
                                "NyxStreamPerf",
                                "t5_firstBytesReadByExo fileId=$currentFileId bytes=$bytesRead elapsedMs=$dt"
                            )
                        }
                        bytesRemaining -= bytesRead.toLong()
                        if (isBoundedInitialProbe &&
                            !initialProbeUpgraded &&
                            currentOffset >= INITIAL_PROBE_UPGRADE_BYTES &&
                            !local.isDownloadingCompleted
                        ) {
                            initialProbeUpgraded = true
                            val upgradeOffset = currentOffset
                            CoroutineScope(Dispatchers.IO).launch {
                                runCatching {
                                    tdlibManager.sendRequest(
                                        TdApi.DownloadFile(currentFileId, STREAM_PRIORITY, upgradeOffset, 0L, false)
                                    )
                                }
                            }
                        }
                        if (pendingTransferredBytes > 0) {
                            bytesTransferred(pendingTransferredBytes + bytesRead)
                            pendingTransferredBytes = 0
                        } else {
                            bytesTransferred(bytesRead)
                        }
                        return bytesRead
                    }
                }
            }

            val nowMs = System.currentTimeMillis()
            if (lastRequestedOffset != currentOffset) {
                lastRequestedOffset = currentOffset
                waitStartMs = nowMs
                lastProgressMs = nowMs
                loggedStall = false
                val localSnap = latestLocalFile
                if (shouldTriggerRangeDownload(localSnap, currentOffset, effectiveFileSize)) {
                    lastRangeTriggerMs = nowMs
                    issueRangeDownload(currentOffset)
                }
            } else if ((nowMs - lastProgressMs >= READ_STALL_TIMEOUT_MS) ||
                (nowMs - waitStartMs >= READ_TOTAL_TIMEOUT_MS)
            ) {
                val snap = latestLocalFile
                val downloadedEnd = snap?.let { computeDownloadedEnd(it, effectiveFileSize) } ?: 0L
                val prefix = snap?.downloadedPrefixSize ?: 0L
                throw IOException(
                    "Timed out waiting for TDLib bytes at offset=$currentOffset " +
                        "(downloaded=$downloadedEnd, prefix=$prefix, required=${currentOffset + 1L}, " +
                        "stallMs=${nowMs - lastProgressMs}, totalMs=${nowMs - waitStartMs}, fid=$currentFileId)"
                )
            } else {
                if (nowMs - lastRangeTriggerMs >= RANGE_RETRY_COOLDOWN_MS &&
                    shouldTriggerRangeDownload(latestLocalFile, currentOffset, effectiveFileSize)
                ) {
                    lastRangeTriggerMs = nowMs
                    android.util.Log.e(
                        "NyxStream",
                        "re-anchor fid=$currentFileId offset=$currentOffset dlOff=${latestLocalFile?.downloadOffset} prefix=${latestLocalFile?.downloadedPrefixSize}"
                    )
                    issueRangeDownload(currentOffset)
                } else if (!loggedStall && nowMs - waitStartMs >= 2_000L) {
                    loggedStall = true
                    val snap = latestLocalFile
                    android.util.Log.e(
                        "NyxStream",
                        "read stall fid=$currentFileId offset=$currentOffset dlOff=${snap?.downloadOffset} prefix=${snap?.downloadedPrefixSize} active=${snap?.isDownloadingActive}"
                    )
                }
                if (nowMs - lastFileUpdateMs >= GET_FILE_POLL_INTERVAL_MS && currentFileId > 0) {
                    lastFileUpdateMs = nowMs
                    pollFileState(currentFileId)
                }
            }

            lock.withLock {
                if (closed) {
                    throw InterruptedIOException("TdlibStreamingDataSource closed")
                }
                val w0 = android.os.SystemClock.elapsedRealtime()
                dataAvailableCondition.await(WAIT_SAFETY_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                sessionWaitMs += android.os.SystemClock.elapsedRealtime() - w0
            }
        }

        throw InterruptedIOException("TdlibStreamingDataSource closed")
    }

    private fun issueRangeDownload(offset: Long) {
        activeDownloadOffsets[currentFileId] = offset
        runCatching {
            runBlocking(Dispatchers.IO) {
                tdlibManager.sendRequest(
                    TdApi.DownloadFile(
                        currentFileId,
                        STREAM_PRIORITY,
                        offset,
                        0L,
                        false
                    )
                )
            }
        }
    }

    private fun pollFileState(fileId: Int) {
        val polled = runCatching {
            runBlocking(Dispatchers.IO) {
                tdlibManager.sendRequest(TdApi.GetFile(fileId)).getOrNull()
            }
        }.getOrNull()
        val local = polled?.local ?: return
        latestLocalFile = local
        onBufferedBytesUpdate(computeDownloadedEnd(local, effectiveFileSize))
        lock.withLock {
            dataAvailableCondition.signalAll()
        }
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

        synchronized(rafLock) {
            runCatching { randomAccessFile?.close() }
            randomAccessFile = null
            openedFilePath = null
            openedUri = null
            readAheadStartOffset = -1L
            readAheadLength = 0
        }

        if (currentFileId > 0) {
            decrementStreamCount(currentFileId)
        }
        if (opened) {
            opened = false
            if (pendingTransferredBytes > 0) {
                bytesTransferred(pendingTransferredBytes)
                pendingTransferredBytes = 0
            }
            val dt = android.os.SystemClock.elapsedRealtime() - openStartElapsedMs
            val avgBytes = if (sessionReadCalls > 0) sessionBytesRead / sessionReadCalls else 0L
            android.util.Log.e(
                "NyxStream",
                "close fid=$currentFileId openPos=$openStartPos endPos=$currentOffset readBytes=$sessionBytesRead calls=$sessionReadCalls avgBytesPerRead=$avgBytes waitMs=$sessionWaitMs ms=$dt"
            )
            transferEnded()
        }
    }

    companion object {
        private val activeStreamCounts = ConcurrentHashMap<Int, AtomicInteger>()
        private val activeDownloadOffsets = ConcurrentHashMap<Int, Long>()

        fun isStreamActive(fileId: Int): Boolean =
            fileId > 0 && (activeStreamCounts[fileId]?.get() ?: 0) > 0

        fun markPlayerActive(fileId: Int) {
            incrementStreamCount(fileId)
        }

        private fun incrementStreamCount(fileId: Int) {
            if (fileId <= 0) return
            val existing = activeStreamCounts[fileId]
            if (existing != null) {
                existing.incrementAndGet()
                return
            }
            val fresh = AtomicInteger(1)
            val raced = activeStreamCounts.putIfAbsent(fileId, fresh)
            raced?.incrementAndGet()
        }

        fun unmarkPlayerActive(fileId: Int) {
            decrementStreamCount(fileId)
        }

        private fun decrementStreamCount(fileId: Int) {
            if (fileId <= 0) return
            activeStreamCounts[fileId]?.let { count ->
                if (count.decrementAndGet() <= 0) {
                    activeStreamCounts.remove(fileId)
                }
            }
        }

        fun clearActiveWindow(fileId: Int) {
            if (fileId > 0) {
                activeDownloadOffsets.remove(fileId)
            }
        }

        private const val STREAM_PRIORITY = 32
        private const val TAIL_CACHE_BYTES = 524_288L
        private const val TAIL_CACHE_TIMEOUT_MS = 2_500L
        private const val STREAM_REUSE_WINDOW_BYTES = 2_097_152L
        private const val INITIAL_PROBE_LIMIT_BYTES = 131_072L
        private const val INITIAL_PROBE_UPGRADE_BYTES = 65_536L
        private const val OPEN_POLL_MS = 25L
        private const val OPEN_READY_TIMEOUT_MS = 18_000L
        private const val READ_STALL_TIMEOUT_MS = 12_000L
        private const val READ_TOTAL_TIMEOUT_MS = 25_000L
        private const val WAIT_SAFETY_TIMEOUT_MS = 25L
        private const val GET_FILE_POLL_INTERVAL_MS = 350L
        private const val RANGE_RETRY_COOLDOWN_MS = 1_500L

        internal fun shouldTriggerRangeDownload(
            local: TdApi.LocalFile?,
            offset: Long,
            fileSize: Long
        ): Boolean {
            if (local == null) return true
            if (local.isDownloadingCompleted) return false
            if (availableBytesAt(local, offset, fileSize) > 0L) return false
            if (!local.isDownloadingActive) return true
            val tdStart = local.downloadOffset
            val tdPrefixEnd = tdStart + local.downloadedPrefixSize
            return offset < tdStart || offset >= tdPrefixEnd + STREAM_REUSE_WINDOW_BYTES
        }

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
            if (offset < 0L) return 0L
            if (local.isDownloadingCompleted) {
                return (fileSize - offset).coerceAtLeast(0L)
            }
            val start = local.downloadOffset
            // Only downloadedPrefixSize guarantees contiguous bytes from downloadOffset;
            // non-contiguous downloadedSize leaves sparse 0x00 holes that crash EBML/MKV VarintReader.
            val prefixEnd = start + local.downloadedPrefixSize
            val diskFile = if (local.path.isNotBlank()) File(local.path) else null
            val hasDiskFile = diskFile != null && diskFile.exists()
            val diskLen = if (hasDiskFile) diskFile!!.length() else Long.MAX_VALUE
            if (offset in start until prefixEnd) {
                val physicalEnd = min(prefixEnd, diskLen)
                if (physicalEnd > offset) {
                    return (physicalEnd - offset).coerceAtLeast(0L)
                }
            }
            return 0L
        }
    }
}
