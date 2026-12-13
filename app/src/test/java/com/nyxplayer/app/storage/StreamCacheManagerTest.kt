package com.nyxplayer.app.storage

import com.nyxplayer.app.download.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StreamCacheManagerTest {
    @Test
    fun `shouldAutoPurgeStream triggers only for watched non-downloaded streams when enabled`() {
        assertTrue(StreamCacheManager.shouldAutoPurgeStream(0.90f, isDownloaded = false, autoClearEnabled = true))
        assertTrue(StreamCacheManager.shouldAutoPurgeStream(0.98f, isDownloaded = false, autoClearEnabled = true))
        assertFalse(StreamCacheManager.shouldAutoPurgeStream(0.89f, isDownloaded = false, autoClearEnabled = true))
        assertFalse(StreamCacheManager.shouldAutoPurgeStream(0.95f, isDownloaded = true, autoClearEnabled = true))
        assertFalse(StreamCacheManager.shouldAutoPurgeStream(0.95f, isDownloaded = false, autoClearEnabled = false))
    }

    @Test
    fun `selectEvictionTargets evicts watched, stale, and LRU files while protecting active downloads`() {
        val now = 1_000_000_000L
        val activeFile = CachedStreamFile(File("/cache/active.mkv"), lengthBytes = 1_500_000_000L, lastModifiedMs = now - 200_000_000L)
        val watchedFile = CachedStreamFile(File("/cache/watched.mkv"), lengthBytes = 500_000_000L, lastModifiedMs = now - 1_000L)
        val staleFile = CachedStreamFile(File("/cache/stale.mkv"), lengthBytes = 600_000_000L, lastModifiedMs = now - StreamCacheManager.STALE_STREAM_AGE_MS - 1_000L)
        val oldLruFile = CachedStreamFile(File("/cache/old_lru.mkv"), lengthBytes = 800_000_000L, lastModifiedMs = now - 50_000L)
        val recentFile = CachedStreamFile(File("/cache/recent.mkv"), lengthBytes = 700_000_000L, lastModifiedMs = now - 5_000L)

        val targets = StreamCacheManager.selectEvictionTargets(
            files = listOf(activeFile, watchedFile, staleFile, oldLruFile, recentFile),
            protectedPaths = setOf(activeFile.file.absolutePath),
            watchedPaths = setOf(watchedFile.file.absolutePath),
            maxCacheBytes = 2_500_000_000L,
            staleAgeMs = StreamCacheManager.STALE_STREAM_AGE_MS,
            nowMs = now
        )

        val targetPaths = targets.map { it.file.absolutePath }.toSet()
        assertFalse("Active download must never be evicted", activeFile.file.absolutePath in targetPaths)
        assertTrue("Watched stream must be evicted", watchedFile.file.absolutePath in targetPaths)
        assertTrue("Stale (>72h) stream must be evicted", staleFile.file.absolutePath in targetPaths)
        assertTrue("Oldest LRU file must be evicted to stay under 2.5GB", oldLruFile.file.absolutePath in targetPaths)
        assertFalse("Recent stream within budget should remain", recentFile.file.absolutePath in targetPaths)
    }

    @Test
    fun `isProtectedDownloadStatus covers all active and queued states`() {
        assertTrue(StreamCacheManager.isProtectedDownloadStatus(DownloadStatus.Downloading))
        assertTrue(StreamCacheManager.isProtectedDownloadStatus(DownloadStatus.Reconnecting))
        assertTrue(StreamCacheManager.isProtectedDownloadStatus(DownloadStatus.SavingToFolder))
        assertTrue(StreamCacheManager.isProtectedDownloadStatus(DownloadStatus.Paused))
        assertTrue(StreamCacheManager.isProtectedDownloadStatus(DownloadStatus.FloodWait(123L)))
        assertTrue(StreamCacheManager.isProtectedDownloadStatus(DownloadStatus.Queued(1)))
        assertFalse(StreamCacheManager.isProtectedDownloadStatus(DownloadStatus.Idle))
        assertFalse(StreamCacheManager.isProtectedDownloadStatus(DownloadStatus.Completed("content://done")))
    }
}
