package com.nyxplayer.app.player

import androidx.media3.common.C
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TdlibStreamingDataSourceTest {

    @Test
    fun computeBytesRemaining_handlesUnsetAndExplicitLength() {
        assertEquals(
            1_500L,
            TdlibStreamingDataSource.computeBytesRemaining(
                position = 500L,
                requestedLength = C.LENGTH_UNSET.toLong(),
                fileSize = 2_000L
            )
        )
        assertEquals(
            256L,
            TdlibStreamingDataSource.computeBytesRemaining(
                position = 500L,
                requestedLength = 256L,
                fileSize = 2_000L
            )
        )
    }

    @Test
    fun availableBytesAt_calculatesPrefixAndCompletedRanges() {
        val partial = TdApi.LocalFile().apply {
            path = "/tmp/video.mp4"
            isDownloadingCompleted = false
            downloadOffset = 1_000L
            downloadedPrefixSize = 5_000L
            downloadedSize = 5_000L
        }
        assertEquals(4_000L, TdlibStreamingDataSource.availableBytesAt(partial, 2_000L, 100_000L))
        assertEquals(0L, TdlibStreamingDataSource.availableBytesAt(partial, 7_000L, 100_000L))

        val completed = TdApi.LocalFile().apply {
            path = "/tmp/video.mp4"
            isDownloadingCompleted = true
        }
        assertEquals(90_000L, TdlibStreamingDataSource.availableBytesAt(completed, 10_000L, 100_000L))
    }

    @Test
    fun shouldTriggerRangeDownload_handlesForwardSeekAndActiveContiguous() {
        val activeAtZero = TdApi.LocalFile().apply {
            path = ""
            isDownloadingActive = true
            isDownloadingCompleted = false
            downloadOffset = 0L
            downloadedPrefixSize = 100_000L
        }

        // Far forward seek (e.g. MP4 moov atom at EOF) must trigger a range download even while active at 0
        assertTrue(
            TdlibStreamingDataSource.shouldTriggerRangeDownload(
                local = activeAtZero,
                offset = 5_000_000L,
                fileSize = 10_000_000L
            )
        )

        // Nearby forward offset within reuse window while active does not need re-trigger
        assertFalse(
            TdlibStreamingDataSource.shouldTriggerRangeDownload(
                local = activeAtZero,
                offset = 200_000L,
                fileSize = 10_000_000L
            )
        )

        // Inactive download (e.g. after 1 MB pre-warm limit) must trigger range download
        val stoppedPreWarm = TdApi.LocalFile().apply {
            path = ""
            isDownloadingActive = false
            isDownloadingCompleted = false
            downloadOffset = 0L
            downloadedPrefixSize = 1_048_576L
        }
        assertTrue(
            TdlibStreamingDataSource.shouldTriggerRangeDownload(
                local = stoppedPreWarm,
                offset = 1_048_576L,
                fileSize = 10_000_000L
            )
        )

        // Completed file never needs range download
        val completed = TdApi.LocalFile().apply {
            isDownloadingCompleted = true
        }
        assertFalse(
            TdlibStreamingDataSource.shouldTriggerRangeDownload(
                local = completed,
                offset = 5_000_000L,
                fileSize = 10_000_000L
            )
        )
    }
}
