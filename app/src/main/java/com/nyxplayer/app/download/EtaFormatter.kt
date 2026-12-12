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

    fun extractTechnicalTags(fileName: String): List<String> {
        val tags = mutableListOf<String>()
        val upper = fileName.uppercase(Locale.US)

        when {
            upper.contains("2160P") || upper.contains("4K") -> tags.add("4K")
            upper.contains("1080P") -> tags.add("1080p")
            upper.contains("720P") -> tags.add("720p")
            upper.contains("480P") -> tags.add("480p")
        }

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
