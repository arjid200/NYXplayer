package com.nyxplayer.app.security

import java.io.File
import java.io.FileInputStream
import java.util.Locale
import kotlin.math.min

sealed interface HeaderCheckResult {
    data object Valid : HeaderCheckResult
    data object PendingPrefixBytes : HeaderCheckResult
    data class Blocked(val reason: String) : HeaderCheckResult
}

object MediaSecurityValidator {

    const val HEADER_INSPECT_BYTES = 64 * 1024
    private const val CONTAINER_SCAN_LIMIT = 16 * 1024

    val ALLOWED_VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "webm", "avi", "mov", "m4v", "ts", "flv",
        "m2ts", "mts", "mpg", "mpeg", "vob", "3gp", "3g2", "wmv", "asf", "ogv", "divx", "f4v"
    )

    val BLOCKED_DANGEROUS_EXTENSIONS = setOf(
        "apk", "xapk", "apks", "aab",
        "exe", "msi", "bat", "cmd", "sh",
        "dex", "jar", "so", "scr", "vbs",
        "js", "html", "svg", "zip", "rar", "7z", "iso"
    )

    private val BLOCKED_MIME_TYPES = setOf(
        "application/vnd.android.package-archive",
        "application/x-msdownload",
        "application/x-dosexec",
        "application/x-executable",
        "application/zip",
        "application/x-zip-compressed",
        "application/x-rar-compressed",
        "application/x-7z-compressed",
        "application/x-sh",
        "application/x-shellscript",
        "application/javascript",
        "text/javascript",
        "text/html",
        "image/svg+xml"
    )

    private val ISO_BMFF_BOXES = listOf(
        "ftyp", "moov", "mdat", "wide", "free", "skip", "meta", "udta", "moof", "styp", "sidx", "uuid", "pnot"
    )

    private val ILLEGAL_FAT_CHARS = Regex("""[:*?"<>|/\\]+""")

    fun sanitizeFileName(rawName: String): String {
        val noControl = buildString(rawName.length) {
            for (ch in rawName) {
                if (ch.code >= 0x20 && ch.code != 0x7F) {
                    append(ch)
                }
            }
        }
        val leaf = noControl
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace("..", "_")
            .replace(ILLEGAL_FAT_CHARS, "_")
            .trim(' ', '.', '_')

        return if (leaf.isBlank() || leaf.none { it.isLetterOrDigit() }) {
            "video.mp4"
        } else {
            leaf
        }
    }

    fun isAllowedVideoMetadata(fileName: String, mimeType: String): Boolean {
        val sanitized = sanitizeFileName(fileName)
        val ext = sanitized.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext in BLOCKED_DANGEROUS_EXTENSIONS) {
            return false
        }

        val normalizedMime = mimeType.trim().lowercase(Locale.US)
        if (normalizedMime in BLOCKED_MIME_TYPES) {
            return false
        }

        return when {
            normalizedMime.startsWith("video/") -> true
            ext.isNotBlank() -> ext in ALLOWED_VIDEO_EXTENSIONS
            else -> false
        }
    }

    fun verifyFileHeader(file: File): HeaderCheckResult {
        if (!file.exists() || !file.isFile) {
            return HeaderCheckResult.PendingPrefixBytes
        }
        val length = file.length().coerceAtMost(HEADER_INSPECT_BYTES.toLong()).toInt()
        if (length < 4) {
            return HeaderCheckResult.PendingPrefixBytes
        }
        val buffer = ByteArray(length)
        return runCatching {
            FileInputStream(file).use { fis ->
                var totalRead = 0
                while (totalRead < length) {
                    val read = fis.read(buffer, totalRead, length - totalRead)
                    if (read <= 0) break
                    totalRead += read
                }
                verifyMagicBytes(if (totalRead == length) buffer else buffer.copyOf(totalRead))
            }
        }.getOrElse { err ->
            HeaderCheckResult.Blocked(err.message ?: "Unable to inspect file header")
        }
    }

    fun verifyMagicBytes(headerBytes: ByteArray): HeaderCheckResult {
        if (headerBytes.size < 4) {
            return HeaderCheckResult.PendingPrefixBytes
        }

        // If the prefix of a sparse/preallocated file is all 0x00, wait until real bytes are flushed.
        val zeroCheckCount = min(headerBytes.size, 16)
        var allZero = true
        for (i in 0 until zeroCheckCount) {
            if (headerBytes[i] != 0.toByte()) {
                allZero = false
                break
            }
        }
        if (allZero) {
            // Check if the first 4 KB still contains a valid container header after leading zero padding
            val scanLimit = min(headerBytes.size, CONTAINER_SCAN_LIMIT)
            if (containsDangerousSignature(headerBytes, scanLimit) != null) {
                return HeaderCheckResult.Blocked(containsDangerousSignature(headerBytes, scanLimit)!!)
            }
            if (containsValidContainerSignature(headerBytes, scanLimit)) {
                return HeaderCheckResult.Valid
            }
            return HeaderCheckResult.PendingPrefixBytes
        }

        val scanLimit = min(headerBytes.size, CONTAINER_SCAN_LIMIT)

        // 1. Blocklist-first: reject executable, archive, APK, DEX, ELF, script, and HTML/SVG payloads
        containsDangerousSignature(headerBytes, scanLimit)?.let { reason ->
            return HeaderCheckResult.Blocked(reason)
        }

        // 2. Relaxed container scan over the first 4 KB
        if (containsValidContainerSignature(headerBytes, scanLimit)) {
            return HeaderCheckResult.Valid
        }

        return HeaderCheckResult.Blocked("Unrecognized or unsupported media container header")
    }

    private fun containsDangerousSignature(bytes: ByteArray, limit: Int): String? {
        if (limit >= 2 && bytes[0] == 0x4D.toByte() && bytes[1] == 0x5A.toByte()) {
            return "Executable MZ/EXE signature detected"
        }
        if (limit >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            ((bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()) ||
                (bytes[2] == 0x05.toByte() && bytes[3] == 0x06.toByte()))
        ) {
            return "Archive/APK PK signature detected"
        }
        // Also catch generic PK header at byte 0
        if (limit >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
            return "Archive/APK PK signature detected"
        }
        if (limit >= 4 &&
            bytes[0] == 0x64.toByte() &&
            bytes[1] == 0x65.toByte() &&
            bytes[2] == 0x78.toByte() &&
            bytes[3] == 0x0A.toByte()
        ) {
            return "Android DEX signature detected"
        }
        if (limit >= 4 &&
            bytes[0] == 0x7F.toByte() &&
            bytes[1] == 0x45.toByte() &&
            bytes[2] == 0x4C.toByte() &&
            bytes[3] == 0x46.toByte()
        ) {
            return "ELF binary signature detected"
        }
        if (limit >= 2 && bytes[0] == 0x23.toByte() && bytes[1] == 0x21.toByte()) {
            return "Shell script signature detected"
        }

        val headText = String(bytes, 0, min(limit, 256), Charsets.US_ASCII)
            .trimStart('\uFEFF', ' ', '\t', '\r', '\n', '\u0000')
            .lowercase(Locale.US)
        if (headText.startsWith("<html") ||
            headText.startsWith("<!doctype html") ||
            headText.startsWith("<svg")
        ) {
            return "HTML/SVG markup payload detected"
        }
        return null
    }

    private fun containsValidContainerSignature(bytes: ByteArray, limit: Int): Boolean {
        // MKV / WebM (EBML 0x1A 0x45 0xDF 0xA3) anywhere in first 4 KB
        for (i in 0..(limit - 4)) {
            if (bytes[i] == 0x1A.toByte() &&
                bytes[i + 1] == 0x45.toByte() &&
                bytes[i + 2] == 0xDF.toByte() &&
                bytes[i + 3] == 0xA3.toByte()
            ) {
                return true
            }
        }

        // ISO BMFF (MP4 / MOV / M4V): ftyp / moov / mdat / wide / free anywhere in first 4 KB
        for (i in 0..(limit - 4)) {
            for (box in ISO_BMFF_BOXES) {
                if (bytes[i] == box[0].code.toByte() &&
                    bytes[i + 1] == box[1].code.toByte() &&
                    bytes[i + 2] == box[2].code.toByte() &&
                    bytes[i + 3] == box[3].code.toByte()
                ) {
                    return true
                }
            }
        }

        // AVI ('RIFF' ... 'AVI ')
        for (i in 0..(limit - 12)) {
            if (bytes[i] == 'R'.code.toByte() &&
                bytes[i + 1] == 'I'.code.toByte() &&
                bytes[i + 2] == 'F'.code.toByte() &&
                bytes[i + 3] == 'F'.code.toByte() &&
                bytes[i + 8] == 'A'.code.toByte() &&
                bytes[i + 9] == 'V'.code.toByte() &&
                bytes[i + 10] == 'I'.code.toByte() &&
                bytes[i + 11] == ' '.code.toByte()
            ) {
                return true
            }
        }

        // FLV ('FLV')
        if (limit >= 3 &&
            bytes[0] == 'F'.code.toByte() &&
            bytes[1] == 'L'.code.toByte() &&
            bytes[2] == 'V'.code.toByte()
        ) {
            return true
        }

        // Ogg / Ogv ('OggS')
        if (limit >= 4 &&
            bytes[0] == 'O'.code.toByte() &&
            bytes[1] == 'g'.code.toByte() &&
            bytes[2] == 'g'.code.toByte() &&
            bytes[3] == 'S'.code.toByte()
        ) {
            return true
        }

        // ASF / WMV (30 26 B2 75 8E 66 CF 11)
        if (limit >= 8 &&
            bytes[0] == 0x30.toByte() &&
            bytes[1] == 0x26.toByte() &&
            bytes[2] == 0xB2.toByte() &&
            bytes[3] == 0x75.toByte()
        ) {
            return true
        }

        // ID3-prefixed streams ('ID3')
        if (limit >= 3 &&
            bytes[0] == 'I'.code.toByte() &&
            bytes[1] == 'D'.code.toByte() &&
            bytes[2] == '3'.code.toByte()
        ) {
            return true
        }

        // MPEG-PS / VOB / MPG pack or video header (00 00 01 BA / B3 / B9 / BB)
        for (i in 0..(limit - 4)) {
            if (bytes[i] == 0x00.toByte() &&
                bytes[i + 1] == 0x00.toByte() &&
                bytes[i + 2] == 0x01.toByte() &&
                (bytes[i + 3] == 0xBA.toByte() || bytes[i + 3] == 0xB3.toByte())
            ) {
                return true
            }
        }

        // MPEG-TS (0x47 sync byte at 188-byte or 192-byte M2TS BDAV intervals)
        for (i in 0 until min(limit, 192)) {
            if (bytes[i] == 0x47.toByte()) {
                if ((i + 188 < limit && bytes[i + 188] == 0x47.toByte()) ||
                    (i + 192 < limit && bytes[i + 192] == 0x47.toByte()) ||
                    (i == 0 && limit <= 188)
                ) {
                    return true
                }
            }
        }

        return false
    }
}
