package com.nyxplayer.app.download

import com.nyxplayer.app.tdlib.ForwardedMediaItem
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
}
