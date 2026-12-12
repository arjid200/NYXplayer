package com.nyxplayer.app.tdlib

import com.nyxplayer.app.data.CatalogCacheRepository
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CatalogDeduplicationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun mergeMediaItems_deduplicatesReForwardedMovieByUniqueFileIdAndUpdatesReferences() {
        val oldItem = ForwardedMediaItem(
            chatId = 100L,
            messageId = 10L,
            fileId = 111,
            fileName = "Dune.Part.Two.2024.1080p.WEB-DL.mkv",
            fileSize = 2_200_000_000L,
            mimeType = "video/x-matroska",
            senderUserId = 42L,
            receivedAtEpochSec = 1_700_000_000,
            localSavedUri = "content://media/external/downloads/99",
            remoteFileId = "remote_old",
            uniqueFileId = "unique_dune_1080p"
        )
        val reForwarded = ForwardedMediaItem(
            chatId = 100L,
            messageId = 55L,
            fileId = 999,
            fileName = "Dune.Part.Two.2024.1080p.WEB-DL.mkv",
            fileSize = 2_200_000_000L,
            mimeType = "video/x-matroska",
            senderUserId = 42L,
            receivedAtEpochSec = 1_700_001_000,
            remoteFileId = "remote_new",
            uniqueFileId = "unique_dune_1080p"
        )

        val merged = TdlibManager.mergeMediaItems(listOf(oldItem), listOf(reForwarded))
        assertEquals(1, merged.size)
        val item = merged.first()
        assertEquals(55L, item.messageId)
        assertEquals(999, item.fileId)
        assertEquals("remote_new", item.remoteFileId)
        assertEquals("content://media/external/downloads/99", item.localSavedUri)
    }

    @Test
    fun mergeMediaItems_deduplicatesReForwardedSeriesEpisodeByTitleSeasonEpisodeSize() {
        val epOld = ForwardedMediaItem(
            chatId = 100L,
            messageId = 20L,
            fileId = 201,
            fileName = "Breaking.Bad.S01E01.1080p.BluRay.mkv",
            fileSize = 850_000_000L,
            mimeType = "video/x-matroska",
            senderUserId = 42L,
            receivedAtEpochSec = 1_700_000_100,
            posterPath = "/cache/posters/bb.jpg",
            uniqueFileId = ""
        )
        val epNew = ForwardedMediaItem(
            chatId = 100L,
            messageId = 88L,
            fileId = 888,
            fileName = "Breaking_Bad_S01E01_1080p_BluRay.mkv",
            fileSize = 850_000_000L,
            mimeType = "video/x-matroska",
            senderUserId = 42L,
            receivedAtEpochSec = 1_700_002_000,
            remoteFileId = "remote_bb_s1e1",
            uniqueFileId = "unique_bb_s1e1"
        )

        val merged = TdlibManager.mergeMediaItems(listOf(epOld), listOf(epNew))
        assertEquals(1, merged.size)
        val item = merged.first()
        assertEquals(88L, item.messageId)
        assertEquals(888, item.fileId)
        assertEquals("/cache/posters/bb.jpg", item.posterPath)
        assertEquals("unique_bb_s1e1", item.uniqueFileId)
    }

    @Test
    fun catalogCacheRepository_collapsesPersistedDuplicatesOnLoad() {
        val cacheFile = File(tempFolder.root, "catalog.properties")
        val repo = CatalogCacheRepository(cacheFile)
        val first = ForwardedMediaItem(
            chatId = 10L,
            messageId = 1L,
            fileId = 10,
            fileName = "Interstellar.2014.1080p.mkv",
            fileSize = 3_000_000_000L,
            mimeType = "video/x-matroska",
            senderUserId = 1L,
            receivedAtEpochSec = 100,
            uniqueFileId = "uid_interstellar"
        )
        val duplicate = first.copy(
            messageId = 2L,
            fileId = 20,
            receivedAtEpochSec = 200
        )

        repo.saveItems(listOf(first, duplicate))
        val loaded = repo.loadItems()
        assertEquals(1, loaded.size)
        assertEquals(2L, loaded.first().messageId)
        assertEquals(20, loaded.first().fileId)
    }

    @Test
    fun catalogCacheRepository_removeItemsPersistsDismissedBlocklistUntilUnblocked() {
        val cacheFile = File(tempFolder.root, "catalog_remove.properties")
        val repo = CatalogCacheRepository(cacheFile)
        val movie = ForwardedMediaItem(
            chatId = 10L,
            messageId = 1L,
            fileId = 10,
            fileName = "Avatar.2009.1080p.mkv",
            fileSize = 2_500_000_000L,
            mimeType = "video/x-matroska",
            senderUserId = 1L,
            receivedAtEpochSec = 100,
            uniqueFileId = "uid_avatar"
        )
        repo.saveItems(listOf(movie))

        val remaining = repo.removeItems(listOf(movie), addToDismissed = true)
        assertEquals(0, remaining.size)
        assertEquals(0, repo.loadItems().size)
        val dismissed = repo.loadDismissedIds()
        assertEquals(true, "uid:uid_avatar" in dismissed)

        repo.unblockItem(movie)
        assertEquals(false, "uid:uid_avatar" in repo.loadDismissedIds())
    }
}
