package com.nyxplayer.app.player

import androidx.media3.common.C
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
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
}
