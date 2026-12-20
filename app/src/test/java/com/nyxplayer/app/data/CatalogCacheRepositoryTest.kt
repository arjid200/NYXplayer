package com.nyxplayer.app.data

import com.nyxplayer.app.tdlib.ForwardedMediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class CatalogCacheRepositoryTest {

    @Test
    fun saveAndLoadItems_persistsAcrossSimulatedAppRestarts() {
        val tempDir = createTempDirectory("nyx_catalog_cache_test").toFile()
        try {
            val cacheFile = File(tempDir, "nyx_catalog_cache.properties")
            val writerRepo = CatalogCacheRepository(cacheFile)

            val movie = ForwardedMediaItem(
                chatId = 1001L,
                messageId = 5001L,
                fileId = 77,
                fileName = "Dune.Part.Two.2024.1080p.WEB-DL.mkv",
                fileSize = 2_400_000_000L,
                mimeType = "video/x-matroska",
                senderUserId = 42L,
                receivedAtEpochSec = 1_700_000_100,
                posterPath = "https://assets.fanart.tv/poster.jpg",
                backdropUrl = "https://assets.fanart.tv/backdrop.jpg",
                clearLogoUrl = "https://assets.fanart.tv/logo.png",
                tmdbId = 693134,
                tvdbId = 12345,
                mediaAlbumId = 999L,
                caption = "Dune Part Two",
                remoteFileId = "BAACAgUAAxkBAAI_remote_id",
                uniqueFileId = "AgAD_unique_id"
            )
            val episode = ForwardedMediaItem(
                chatId = 1001L,
                messageId = 5002L,
                fileId = 78,
                fileName = "Breaking.Bad.S01E01.1080p.mkv",
                fileSize = 850_000_000L,
                mimeType = "video/x-matroska",
                senderUserId = 42L,
                receivedAtEpochSec = 1_700_000_200
            )

            writerRepo.saveItems(listOf(movie, episode))

            // Simulate app swipe-away & cold start with a fresh repository instance
            val readerRepo = CatalogCacheRepository(cacheFile)
            val restored = readerRepo.loadItems()

            assertEquals(2, restored.size)
            assertEquals(movie, restored[0])
            assertEquals(episode, restored[1])

            readerRepo.clear()
            assertTrue(readerRepo.loadItems().isEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
