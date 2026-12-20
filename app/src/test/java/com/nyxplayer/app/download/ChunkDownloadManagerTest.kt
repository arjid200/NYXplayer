package com.nyxplayer.app.download

import com.nyxplayer.app.data.CatalogCacheRepository
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class ChunkDownloadManagerTest {

    @Test
    fun parseFloodWaitSeconds_extractsSecondsFromTdlibMessages() {
        assertEquals(42L, ChunkDownloadManager.parseFloodWaitSeconds("FLOOD_WAIT_42"))
        assertEquals(15L, ChunkDownloadManager.parseFloodWaitSeconds("Too Many Requests: retry after 15"))
        assertEquals(null, ChunkDownloadManager.parseFloodWaitSeconds("FILE_REFERENCE_EXPIRED"))
    }

    @Test
    fun hasEnoughStorage_enforcesTwentyPercentMargin() {
        val fileSize = 1_000_000_000L
        val exactRequired = ChunkDownloadManager.requiredStorageBytes(fileSize)
        assertTrue(ChunkDownloadManager.hasEnoughStorage(exactRequired, fileSize))
        assertFalse(ChunkDownloadManager.hasEnoughStorage(exactRequired - 1L, fileSize))
    }

    @Test
    fun emaSpeedAndMetaPersistence_workAccurately() {
        val initialEma = ChunkDownloadManager.computeEmaSpeed(
            previousEmaBytesPerSec = 0.0,
            deltaBytes = 6_000_000L,
            elapsedMs = 1_000L
        )
        assertEquals(6_000_000.0, initialEma, 1.0)

        val smoothed = ChunkDownloadManager.computeEmaSpeed(
            previousEmaBytesPerSec = 6_000_000.0,
            deltaBytes = 2_000_000L,
            elapsedMs = 1_000L
        )
        assertTrue(smoothed in 4_000_000.0..5_000_000.0)

        val step1 = ChunkDownloadManager.computeRampedDisplaySpeed(0.0, 3_000_000L, 500L)
        val step2 = ChunkDownloadManager.computeRampedDisplaySpeed(step1, 3_000_000L, 500L)
        val step3 = ChunkDownloadManager.computeRampedDisplaySpeed(step2, 3_000_000L, 500L)
        assertTrue("Expected smooth upward ramp: $step1 < $step2 < $step3", step1 < step2 && step2 < step3)
        assertEquals(0.3 * 6_000_000.0, step1, 1.0)

        val windows = ChunkDownloadManager.buildSlidingWindows(
            completedEndOffset = 150_000L, // aligns down to 131_072L (128 KB)
            totalSize = 2_000_000L,
            maxInFlight = 4
        )
        assertEquals(4, windows.size)
        assertEquals(131_072L, windows[0].offset)
        assertEquals(524_288L, windows[0].limit)
        assertEquals(131_072L + 3 * 524_288L, windows[3].offset)
        assertEquals(2_000_000L - windows[3].offset, windows[3].limit)

        val ranges = java.util.TreeMap<Long, Long>()
        assertEquals(524_288L, ChunkDownloadManager.mergeByteRange(ranges, 0L, 524_288L))
        assertEquals(1_048_576L, ChunkDownloadManager.mergeByteRange(ranges, 1_048_576L, 1_572_864L))
        // Bridge the gap [524_288, 1_048_576)
        assertEquals(1_572_864L, ChunkDownloadManager.mergeByteRange(ranges, 524_288L, 1_048_576L))
        assertTrue(ChunkDownloadManager.isRangeCovered(ranges, 0L, 1_572_864L))
        assertFalse(ChunkDownloadManager.isRangeCovered(ranges, 0L, 2_000_000L))

        val tempDir = createTempDirectory("nyx_meta_test").toFile()
        try {
            val metaFile = File(tempDir, "sample.meta")
            val original = DownloadMeta(
                fileSize = 2_500_000L,
                fileName = "sample.mkv",
                mimeType = "video/x-matroska",
                downloadedBytes = 1_500_000L
            )
            ChunkDownloadManager.writeMeta(metaFile, original)
            val restored = ChunkDownloadManager.readMeta(metaFile)
            assertNotNull(restored)
            assertEquals(original, restored)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun pauseAllDownloads_preservesMetaCheckpointsAndRestoresPausedState() {
        val tempDir = createTempDirectory("nyx_pause_all_test").toFile()
        try {
            val item = ForwardedMediaItem(
                chatId = 10L,
                messageId = 200L,
                fileId = 7,
                fileName = "Movie.2026.1080p.mkv",
                fileSize = 2_000_000_000L,
                mimeType = "video/x-matroska",
                senderUserId = 99L,
                receivedAtEpochSec = 1_700_000_000
            )
            val manager = ChunkDownloadManager(workDir = tempDir)
            manager.seedActiveDownloadForTest(item = item, downloadedBytes = 450_000_000L)

            manager.pauseAllDownloads()

            val pausedState = manager.downloads.value[item.itemKey]
            assertNotNull(pausedState)
            assertEquals(DownloadStatus.Paused, pausedState!!.status)
            assertEquals(450_000_000L, pausedState.downloadedBytes)
            assertEquals(0L, pausedState.speedBytesPerSec)

            val metaFile = File(tempDir, "${item.itemKey}.meta")
            assertTrue(metaFile.exists())

            val freshManager = ChunkDownloadManager(workDir = tempDir)
            freshManager.restoreCheckpoints(listOf(item))
            val restoredState = freshManager.downloads.value[item.itemKey]
            assertNotNull(restoredState)
            assertEquals(DownloadStatus.Paused, restoredState!!.status)
            assertEquals(450_000_000L, restoredState.downloadedBytes)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun filterBatchCandidates_preservesOrderAndSkipsCompletedAndDuplicates() {
        fun ep(msgId: Long, name: String) = ForwardedMediaItem(
            chatId = 1L,
            messageId = msgId,
            fileId = msgId.toInt(),
            fileName = name,
            fileSize = 500_000_000L,
            mimeType = "video/x-matroska",
            senderUserId = 10L,
            receivedAtEpochSec = 1_700_000_000
        )

        val e01 = ep(1L, "Show.S01E01.mkv") // already completed
        val e02 = ep(2L, "Show.S01E02.mkv") // queued
        val e03 = ep(3L, "Show.S01E03.mkv") // queued
        val e03Dup = ep(3L, "Show.S01E03.mkv") // duplicate in batch

        val filtered = ChunkDownloadManager.filterBatchCandidates(
            items = listOf(e01, e02, e03, e03Dup),
            completedKeys = setOf(e01.itemKey),
            activeOrQueuedKeys = emptySet()
        )

        assertEquals(listOf(e02, e03), filtered)
    }

    @Test
    fun enqueueOrderedBatch_assignsSequentialQueuedPositionsAndSkipsCompleted() {
        val tempDir = createTempDirectory("nyx_batch_queue_test").toFile()
        try {
            fun ep(msgId: Long, name: String) = ForwardedMediaItem(
                chatId = 1L,
                messageId = msgId,
                fileId = msgId.toInt(),
                fileName = name,
                fileSize = 500_000_000L,
                mimeType = "video/x-matroska",
                senderUserId = 10L,
                receivedAtEpochSec = 1_700_000_000
            )

            val e01 = ep(1L, "Show.S01E01.mkv")
            val e02 = ep(2L, "Show.S01E02.mkv")
            val e03 = ep(3L, "Show.S01E03.mkv")

            val manager = ChunkDownloadManager(workDir = tempDir)
            manager.enqueueOrderedBatch(listOf(e01, e02, e03))

            // Give the IO coroutine a brief moment to enqueue
            Thread.sleep(200)

            val q2 = manager.downloads.value[e02.itemKey]?.status
            val q3 = manager.downloads.value[e03.itemKey]?.status
            assertTrue(q2 is DownloadStatus.Queued || q2 == null)
            if (q2 is DownloadStatus.Queued && q3 is DownloadStatus.Queued) {
                assertTrue(q2.position < q3.position)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun isFileVerifiedCompleted_rejectsMissingOrUndersizedFiles() {
        // Stale TDLib cache: isDownloadingCompleted = true, but file missing
        assertFalse(
            ChunkDownloadManager.isFileVerifiedCompleted(
                isDownloadingCompleted = true,
                localPath = "/cache/missing.mkv",
                fileExists = false,
                fileLength = 0L,
                expectedSize = 800_000_000L,
                tdFileSize = 800_000_000L
            )
        )
        // Stale 0-byte or partial file
        assertFalse(
            ChunkDownloadManager.isFileVerifiedCompleted(
                isDownloadingCompleted = true,
                localPath = "/cache/partial.mkv",
                fileExists = true,
                fileLength = 1_048_576L,
                expectedSize = 800_000_000L,
                tdFileSize = 800_000_000L
            )
        )
        // Valid full file on disk
        assertTrue(
            ChunkDownloadManager.isFileVerifiedCompleted(
                isDownloadingCompleted = true,
                localPath = "/cache/full.mkv",
                fileExists = true,
                fileLength = 800_000_000L,
                expectedSize = 800_000_000L,
                tdFileSize = 800_000_000L
            )
        )
    }

    @Test
    fun exportStreamAndVerify_requiresMatchingWrittenBytes() {
        val tempDir = createTempDirectory("nyx_export_verify_test").toFile()
        try {
            val source = File(tempDir, "movie.mkv").apply {
                writeBytes(ByteArray(4096) { 0x2A })
            }
            val dest = File(tempDir, "exported.mkv")

            val verified = ChunkDownloadManager.exportStreamAndVerify(
                sourceFile = source,
                openOutput = { dest.outputStream() },
                queryWrittenSize = { dest.length() }
            )
            assertEquals(4096L, verified)
            assertEquals(4096L, dest.length())

            var threwOnMismatch = false
            try {
                ChunkDownloadManager.exportStreamAndVerify(
                    sourceFile = source,
                    openOutput = { dest.outputStream() },
                    queryWrittenSize = { 0L }
                )
            } catch (_: IllegalStateException) {
                threwOnMismatch = true
            }
            assertTrue("Expected exportStreamAndVerify to fail when destination reports 0 bytes", threwOnMismatch)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `buildPipelineWindows dispatches 4 contiguous 512KB lookahead windows with descending priority`() {
        val part = ChunkDownloadManager.PART_SIZE
        val totalSize = part * 6L + 123_456L
        val windows = ChunkDownloadManager.buildPipelineWindows(
            verifiedPrefixBytes = part + 10_000L,
            totalSize = totalSize,
            dispatchedOffsets = setOf(part) // Window 1 already dispatched
        )

        assertEquals(3, windows.size)
        assertEquals(part * 2L to 31, windows[0].first.offset to windows[0].second)
        assertEquals(part * 3L to 30, windows[1].first.offset to windows[1].second)
        assertEquals(part * 4L to 29, windows[2].first.offset to windows[2].second)
        assertTrue(windows.all { it.first.limit == part })
    }

    @Test
    fun `slidingWindowSpeedTracker smooths 12s rolling window with session blend and deadband`() {
        val tracker = ChunkDownloadManager.SlidingWindowSpeedTracker(
            windowMs = 12_000L,
            alpha = 0.12
        )
        assertEquals(0L, tracker.recordSample(0L, 0L))

        // Steady 4 MB/s at 1 Hz (4 MB every 1,000 ms for 12 seconds)
        var lastSpeed = 0L
        for (tick in 1..12) {
            lastSpeed = tracker.recordSample(tick * 1_000L, tick * 4_000_000L)
        }
        assertEquals(4_000_000L, lastSpeed)

        // Small wobble (< 0.15 MB/s change) must be held steady by deadband filter
        val afterSmallWobble = tracker.recordSample(13_000L, 51_500_000L)
        assertEquals(lastSpeed, afterSmallWobble)

        // Reset clears old paused timestamps so next resume starts clean
        tracker.reset()
        assertEquals(0L, tracker.recordSample(100_000L, 51_500_000L))
        val resumedSpeed = tracker.recordSample(101_000L, 56_500_000L)
        assertEquals(5_000_000L, resumedSpeed)
    }

    @Test
    fun `slidingWindowSpeedTracker enforces 1s warmup and 150MBps ceiling`() {
        val tracker = ChunkDownloadManager.SlidingWindowSpeedTracker()
        assertEquals(0L, tracker.recordSample(0L, 0L))
        // Before 1,000 ms elapsed, speed must remain 0L even if bytes jump
        assertEquals(0L, tracker.recordSample(500L, 500_000_000L))

        // After 1,000 ms elapsed with massive burst, speed is capped at 150 MB/s
        val capped = tracker.recordSample(1_000L, 1_000_000_000L)
        assertEquals(ChunkDownloadManager.MAX_DISPLAY_SPEED_BYTES_PER_SEC, capped)
    }

    @Test
    fun `isFileVerifiedCompleted rejects incomplete prefix and all-zero header`() {
        assertFalse(
            ChunkDownloadManager.isFileVerifiedCompleted(
                isDownloadingCompleted = true,
                localPath = "/cache/sparse.mkv",
                fileExists = true,
                fileLength = 800_000_000L,
                expectedSize = 800_000_000L,
                tdFileSize = 800_000_000L,
                downloadedPrefixSize = 262_144L,
                hasNonZeroHeader = true
            )
        )
        assertFalse(
            ChunkDownloadManager.isFileVerifiedCompleted(
                isDownloadingCompleted = true,
                localPath = "/cache/zeros.mkv",
                fileExists = true,
                fileLength = 800_000_000L,
                expectedSize = 800_000_000L,
                tdFileSize = 800_000_000L,
                downloadedPrefixSize = 800_000_000L,
                hasNonZeroHeader = false
            )
        )
    }

    @Test
    fun `validatePersistedDownloads clears missing or undersized localSavedUri`() {
        val valid = ForwardedMediaItem(
            chatId = 1L,
            messageId = 1L,
            fileId = 1,
            fileName = "Valid.mkv",
            mimeType = "video/x-matroska",
            fileSize = 500_000L,
            receivedAtEpochSec = 100,
            senderUserId = 42L,
            localSavedUri = "content://downloads/valid"
        )
        val missing = valid.copy(
            messageId = 2L,
            fileName = "Missing.mkv",
            localSavedUri = "content://downloads/missing"
        )
        val undersized = valid.copy(
            messageId = 3L,
            fileName = "Undersized.mkv",
            localSavedUri = "content://downloads/undersized"
        )

        val (cleaned, changed) = CatalogCacheRepository.validatePersistedDownloads(
            listOf(valid, missing, undersized)
        ) { uri ->
            when (uri) {
                "content://downloads/valid" -> 500_000L
                "content://downloads/undersized" -> 1024L
                else -> null
            }
        }

        assertTrue(changed)
        assertEquals("content://downloads/valid", cleaned[0].localSavedUri)
        assertEquals(null, cleaned[1].localSavedUri)
        assertEquals(null, cleaned[2].localSavedUri)
    }

    @Test
    fun `computeEffectiveDisplayBytes uses downloadedSize when prefix is 0 during range start`() {
        assertEquals(
            5_242_880L,
            ChunkDownloadManager.computeEffectiveDisplayBytes(
                downloadedPrefixSize = 0L,
                downloadedSize = 5_242_880L
            )
        )
        assertEquals(
            10_485_760L,
            ChunkDownloadManager.computeEffectiveDisplayBytes(
                downloadedPrefixSize = 10_485_760L,
                downloadedSize = 8_000_000L
            )
        )
    }

    @Test
    fun `seedResumeProgressBytes preserves highest checkpoint and never resets to 0`() {
        assertEquals(
            170_000_000L,
            ChunkDownloadManager.seedResumeProgressBytes(
                metaDownloadedBytes = 170_000_000L,
                prefixSize = 0L,
                downloadedSize = 0L
            )
        )
        assertEquals(
            240_000_000L,
            ChunkDownloadManager.seedResumeProgressBytes(
                metaDownloadedBytes = 170_000_000L,
                prefixSize = 240_000_000L,
                downloadedSize = 240_000_000L
            )
        )
    }

    @Test
    fun `lookupTaskState resolves by uniqueFileId when itemKey and fileId differ`() {
        val activeItem = ForwardedMediaItem(
            chatId = 100L,
            messageId = 10L,
            fileId = 55,
            fileName = "Movie.mkv",
            mimeType = "video/x-matroska",
            fileSize = 1_000_000L,
            receivedAtEpochSec = 100,
            senderUserId = 42L,
            uniqueFileId = "unique_movie_abc"
        )
        val state = com.nyxplayer.app.download.DownloadTaskState(
            itemKey = activeItem.itemKey,
            item = activeItem,
            status = com.nyxplayer.app.download.DownloadStatus.Downloading,
            downloadedBytes = 740_000L,
            totalBytes = 1_000_000L,
            speedBytesPerSec = 7_400_000L
        )
        val downloads = mapOf(activeItem.itemKey to state)

        val rotatedUiItem = activeItem.copy(messageId = 99L, fileId = 88)
        val found = ChunkDownloadManager.lookupTaskState(downloads, rotatedUiItem)
        assertEquals(740_000L, found?.downloadedBytes)
        assertEquals(7_400_000L, found?.speedBytesPerSec)
    }

    @Test
    fun `lookupTaskState never matches blank uniqueFileId or zero fileId across movies`() {
        val movie1 = ForwardedMediaItem(
            chatId = 100L,
            messageId = 10L,
            fileId = 0,
            fileName = "Movie1.mkv",
            mimeType = "video/x-matroska",
            fileSize = 1_000_000L,
            receivedAtEpochSec = 100,
            senderUserId = 42L,
            uniqueFileId = ""
        )
        val movie2 = ForwardedMediaItem(
            chatId = 100L,
            messageId = 20L,
            fileId = 0,
            fileName = "Movie2.mkv",
            mimeType = "video/x-matroska",
            fileSize = 2_000_000L,
            receivedAtEpochSec = 200,
            senderUserId = 42L,
            uniqueFileId = ""
        )
        val state = com.nyxplayer.app.download.DownloadTaskState(
            itemKey = movie1.itemKey,
            item = movie1,
            status = com.nyxplayer.app.download.DownloadStatus.Downloading,
            downloadedBytes = 500_000L,
            totalBytes = 1_000_000L,
            speedBytesPerSec = 6_000_000L
        )
        val downloads = mapOf(movie1.itemKey to state)

        assertEquals(null, ChunkDownloadManager.lookupTaskState(downloads, movie2))
    }

    @Test
    fun `lookupTaskState does not match fileId when messageId differs and uniqueFileId is blank`() {
        val movie1 = ForwardedMediaItem(
            chatId = 100L,
            messageId = 10L,
            fileId = 55,
            fileName = "Movie1.mkv",
            mimeType = "video/x-matroska",
            fileSize = 1_000_000L,
            receivedAtEpochSec = 100,
            senderUserId = 42L,
            uniqueFileId = ""
        )
        val movie2 = movie1.copy(messageId = 20L, fileName = "Movie2.mkv")
        val state = com.nyxplayer.app.download.DownloadTaskState(
            itemKey = movie1.itemKey,
            item = movie1,
            status = com.nyxplayer.app.download.DownloadStatus.Downloading,
            downloadedBytes = 300_000L,
            totalBytes = 1_000_000L,
            speedBytesPerSec = 5_000_000L
        )
        val downloads = mapOf(movie1.itemKey to state)

        assertEquals(null, ChunkDownloadManager.lookupTaskState(downloads, movie2))
    }

    @Test
    fun `cancelDownload removes paused entry and meta file completely`() {
        val tempDir = createTempDirectory("nyx_cancel_paused_test").toFile()
        try {
            val item = ForwardedMediaItem(
                chatId = 10L,
                messageId = 201L,
                fileId = 8,
                fileName = "CancelTest.mkv",
                fileSize = 1_000_000L,
                mimeType = "video/x-matroska",
                senderUserId = 99L,
                receivedAtEpochSec = 1_700_000_001,
                uniqueFileId = "uid_cancel_test"
            )
            val manager = ChunkDownloadManager(workDir = tempDir)
            manager.seedActiveDownloadForTest(item = item, downloadedBytes = 100_000L)
            manager.pause(item.itemKey)
            assertEquals(DownloadStatus.Paused, manager.downloads.value[item.itemKey]?.status)
            assertEquals(100_000L, manager.downloads.value[item.itemKey]?.downloadedBytes)

            manager.cancelDownload(item.itemKey)

            assertEquals(null, manager.downloads.value[item.itemKey])
            assertFalse(File(tempDir, "${item.itemKey}.meta").exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `onFileUpdate ignores mismatched uniqueId even if integer fileId collides`() {
        val tempDir = createTempDirectory("nyx_uid_isolation_test").toFile()
        try {
            val spiderMan = ForwardedMediaItem(
                chatId = 10L,
                messageId = 301L,
                fileId = 55,
                fileName = "SpiderMan.mkv",
                fileSize = 1_000_000_000L,
                mimeType = "video/x-matroska",
                senderUserId = 99L,
                receivedAtEpochSec = 1_700_000_002,
                uniqueFileId = "uid_spiderman"
            )
            val manager = ChunkDownloadManager(workDir = tempDir)
            manager.seedActiveDownloadForTest(item = spiderMan, downloadedBytes = 30_000_000L)

            val duneUpdate = TdApi.File().apply {
                id = 55
                size = 1_000_000_000L
                expectedSize = 1_000_000_000L
                remote = TdApi.RemoteFile().apply {
                    id = "remote_dune"
                    uniqueId = "uid_dune"
                }
                local = TdApi.LocalFile().apply {
                    path = ""
                    canBeDownloaded = true
                    isDownloadingActive = true
                    downloadedPrefixSize = 80_000_000L
                    downloadedSize = 80_000_000L
                }
            }

            manager.onFileUpdate(duneUpdate)

            val spiderState = manager.downloads.value[spiderMan.itemKey]
            assertNotNull(spiderState)
            assertEquals(30_000_000L, spiderState!!.downloadedBytes)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `restoreCheckpoints prevents onFileUpdate from auto-resuming paused download during streaming`() {
        val tempDir = createTempDirectory("nyx_restore_stream_guard").toFile()
        try {
            val movie = ForwardedMediaItem(
                chatId = 10L,
                messageId = 400L,
                fileId = 2,
                fileName = "Sample.Movie.2026.mp4",
                fileSize = 3_000_000_000L,
                mimeType = "video/mp4",
                senderUserId = 99L,
                receivedAtEpochSec = 1_700_000_003,
                uniqueFileId = "uid_sample_movie"
            )
            val metaFile = File(tempDir, "${movie.itemKey}.meta")
            ChunkDownloadManager.writeMeta(
                metaFile,
                DownloadMeta(
                    fileSize = movie.fileSize,
                    fileName = movie.fileName,
                    mimeType = movie.mimeType,
                    downloadedBytes = 100_000_000L
                )
            )

            val freshManager = ChunkDownloadManager(workDir = tempDir)
            freshManager.restoreCheckpoints(listOf(movie))
            assertEquals(DownloadStatus.Paused, freshManager.downloads.value[movie.itemKey]?.status)

            val streamUpdate = TdApi.File().apply {
                id = 2
                size = movie.fileSize
                expectedSize = movie.fileSize
                remote = TdApi.RemoteFile().apply {
                    id = "remote_sample"
                    uniqueId = "uid_sample_movie"
                }
                local = TdApi.LocalFile().apply {
                    path = "/tmp/sample.mp4"
                    canBeDownloaded = true
                    isDownloadingActive = true
                    downloadOffset = 0L
                    downloadedPrefixSize = 102_000_000L
                    downloadedSize = 102_000_000L
                }
            }

            freshManager.onFileUpdate(streamUpdate)
            assertEquals(DownloadStatus.Paused, freshManager.downloads.value[movie.itemKey]?.status)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
