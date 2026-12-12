package com.nyxplayer.app.download

import org.junit.Assert.assertEquals
import org.junit.Test

class EtaFormatterTest {

    @Test
    fun formatEta_formatsSecondsMinutesHoursZeroSpeedAndCompletion() {
        // Seconds (< 60s)
        assertEquals(
            "ETA: 45s",
            EtaFormatter.formatEta(totalBytes = 100_000L, downloadedBytes = 55_000L, speedBytesPerSec = 1_000L)
        )

        // Minutes (< 1h)
        assertEquals(
            "ETA: 4m 18s",
            EtaFormatter.formatEta(
                totalBytes = 1_000_000_000L,
                downloadedBytes = 1_000_000_000L - (258L * 1_000_000L),
                speedBytesPerSec = 1_000_000L
            )
        )

        // Hours (>= 1h)
        assertEquals(
            "ETA: 1h 12m",
            EtaFormatter.formatEta(
                totalBytes = 5_000_000_000L,
                downloadedBytes = 5_000_000_000L - (4_320L * 1_000_000L),
                speedBytesPerSec = 1_000_000L
            )
        )

        // Zero speed fallback
        assertEquals(
            "Calculating ETA...",
            EtaFormatter.formatEta(totalBytes = 1_000_000L, downloadedBytes = 200_000L, speedBytesPerSec = 0L)
        )

        // Completion
        assertEquals(
            "Completed",
            EtaFormatter.formatEta(totalBytes = 1_000_000L, downloadedBytes = 1_000_000L, speedBytesPerSec = 0L)
        )
    }

    @Test
    fun extractTechnicalTags_parsesResolutionCodecAudioAndContainer() {
        val tags = EtaFormatter.extractTechnicalTags("Inception.2010.1080p.BluRay.10bit.HEVC.6CH.mkv")
        assertEquals(listOf("1080p", "HEVC", "10-bit", "6CH", "MKV"), tags)
    }
}
