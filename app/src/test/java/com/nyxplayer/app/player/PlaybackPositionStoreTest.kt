package com.nyxplayer.app.player

import com.nyxplayer.app.tdlib.ForwardedMediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PlaybackPositionStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleItem(name: String = "Dune.Part.Two.2024.1080p.mkv"): ForwardedMediaItem {
        return ForwardedMediaItem(
            chatId = 1L,
            messageId = 10L,
            fileId = 100,
            fileName = name,
            fileSize = 2_000_000_000L,
            mimeType = "video/x-matroska",
            senderUserId = 42L,
            receivedAtEpochSec = 1_700_000_000
        )
    }

    @Test
    fun midPlayback_isEligibleForContinueWatching_andRestoresExactPosition() {
        val file = File(tempFolder.root, "positions.properties")
        val store = PlaybackPositionStore(file)
        val item = sampleItem()

        store.saveProgress(item, positionMs = 1_500_000L, durationMs = 7_200_000L)
        store.saveAllToDisk(store.progressMap.value)

        val reloaded = PlaybackPositionStore(file)
        val restored = reloaded.getProgress(item)
        assertNotNull(restored)
        assertEquals(1_500_000L, restored!!.positionMs)
        assertFalse(restored.completed)
        assertTrue(PlaybackPositionStore.isEligibleForContinueWatching(restored))
    }

    @Test
    fun postCreditsOrNearEnd_marksCompletedAndRemovesFromContinueWatching() {
        val file = File(tempFolder.root, "positions2.properties")
        val store = PlaybackPositionStore(file)
        val item = sampleItem("Inception.2010.1080p.mkv")

        // 45 seconds remaining (post-credits window <= 60s)
        store.saveProgress(item, positionMs = 7_155_000L, durationMs = 7_200_000L)
        val progress = store.getProgress(item)
        assertNotNull(progress)
        assertTrue(progress!!.completed)
        assertFalse(PlaybackPositionStore.isEligibleForContinueWatching(progress))
    }

    @Test
    fun briefAccidentalTap_under5Seconds_isNotAddedToContinueWatching() {
        val file = File(tempFolder.root, "positions3.properties")
        val store = PlaybackPositionStore(file)
        val item = sampleItem("Matrix.1999.1080p.mkv")

        store.saveProgress(item, positionMs = 2_500L, durationMs = 7_200_000L)
        assertFalse(PlaybackPositionStore.isEligibleForContinueWatching(store.getProgress(item)))
    }

    @Test
    fun saveZeroPosition_doesNotOverwriteExistingContinueWatching() {
        val file = File(tempFolder.root, "positions4.properties")
        val store = PlaybackPositionStore(file)
        val item = sampleItem("Interstellar.2014.1080p.mkv")

        store.saveProgress(item, positionMs = 1_200_000L, durationMs = 7_200_000L)
        store.saveProgress(item, positionMs = 0L, durationMs = 7_200_000L)

        val progress = store.getProgress(item)
        assertNotNull(progress)
        assertEquals(1_200_000L, progress!!.positionMs)
        assertTrue(PlaybackPositionStore.isEligibleForContinueWatching(progress))
    }
}
