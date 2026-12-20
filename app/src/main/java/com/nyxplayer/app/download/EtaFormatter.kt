package com.nyxplayer.app.download

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object EtaFormatter {

    fun formatEta(
        totalBytes: Long,
        downloadedBytes: Long,
        speedBytesPerSec: Long
    ): String {
        if (totalBytes > 0L && downloadedBytes >= totalBytes) {
            return "Completed"
        }
        if (speedBytesPerSec <= 0L || totalBytes <= 0L) {
            return "Calculating ETA..."
        }
        val remainingBytes = (totalBytes - downloadedBytes).coerceAtLeast(0L)
        val totalSeconds = (remainingBytes / speedBytesPerSec).coerceAtLeast(1L)

        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L

        return when {
            hours > 0L -> "ETA: ${hours}h ${minutes}m"
            minutes > 0L -> "ETA: ${minutes}m ${seconds}s"
            else -> "ETA: ${seconds}s"
        }
    }

    private val RES_2160P = Regex("(?i)(?:^|[^a-z0-9])2160p(?:[^a-z0-9]|$)")
    private val RES_1080P = Regex("(?i)(?:^|[^a-z0-9])1080[pi](?:[^a-z0-9]|$)")
    private val RES_720P = Regex("(?i)(?:^|[^a-z0-9])720[pi](?:[^a-z0-9]|$)")
    private val RES_480P = Regex("(?i)(?:^|[^a-z0-9])480[pi](?:[^a-z0-9]|$)")
    private val RES_4K_UHD = Regex("(?i)(?:^|[^a-z0-9])(4k|uhd)(?:[^a-z0-9]|$)")

    fun resolveResolution(fileName: String): String? {
        return when {
            RES_2160P.containsMatchIn(fileName) -> "4K"
            RES_1080P.containsMatchIn(fileName) -> "1080p"
            RES_720P.containsMatchIn(fileName) -> "720p"
            RES_480P.containsMatchIn(fileName) -> "480p"
            RES_4K_UHD.containsMatchIn(fileName) -> "4K"
            else -> null
        }
    }

    fun extractTechnicalTags(fileName: String): List<String> {
        val tags = mutableListOf<String>()
        val upper = fileName.uppercase(Locale.US)

        resolveResolution(fileName)?.let { tags.add(it) }

        when {
            upper.contains("HEVC") || upper.contains("X265") || upper.contains("H265") || upper.contains("H.265") ->
                tags.add("HEVC")
            upper.contains("X264") || upper.contains("H264") || upper.contains("H.264") ->
                tags.add("x264")
            upper.contains("AV1") -> tags.add("AV1")
        }

        if (upper.contains("10BIT") || upper.contains("10-BIT") || upper.contains("HDR10")) {
            tags.add("10-bit")
        }

        when {
            upper.contains("ATMOS") -> tags.add("Atmos")
            upper.contains("6CH") || upper.contains("5.1") || upper.contains("DDP5") -> tags.add("6CH")
        }

        val ext = fileName.substringAfterLast('.', "").uppercase(Locale.US)
        if (ext.isNotBlank() && ext.length in 2..5 && ext != fileName.uppercase(Locale.US)) {
            tags.add(ext)
        }

        return tags.distinct()
    }

    fun formatEpochDateTime(epochSeconds: Int): String {
        if (epochSeconds <= 0) return "Unknown"
        val sdf = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.US)
        return sdf.format(Date(epochSeconds.toLong() * 1000L))
    }
}
