package com.nyxplayer.app.security

import java.io.File
import java.io.FileInputStream
import java.util.Locale

sealed interface HeaderCheckResult {
    data object Valid : HeaderCheckResult
    data class Blocked(val reason: String) : HeaderCheckResult
}

object MediaSecurityValidator {

    const val HEADER_INSPECT_BYTES = 64 * 1024

    val ALLOWED_VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "webm", "avi", "mov", "m4v", "ts", "flv"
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
            .replace('/', '_')
            .replace('\\', '_')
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

        return if (ext.isNotBlank()) {
            ext in ALLOWED_VIDEO_EXTENSIONS
        } else {
            normalizedMime.startsWith("video/")
        }
    }

    fun verifyFileHeader(file: File): HeaderCheckResult {
        if (!file.exists() || !file.isFile) {
            return HeaderCheckResult.Blocked("File missing for security inspection")
        }
        val length = file.length().coerceAtMost(HEADER_INSPECT_BYTES.toLong()).toInt()
        if (length < 4) {
            return HeaderCheckResult.Blocked("File header too small")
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
            return HeaderCheckResult.Blocked("File header too small")
        }

        // 1. Explicitly block executable, archive, APK, DEX, ELF, and script signatures
        if (headerBytes[0] == 0x4D.toByte() && headerBytes[1] == 0x5A.toByte()) {
            return HeaderCheckResult.Blocked("Executable MZ/EXE signature detected")
        }
        if (headerBytes[0] == 0x50.toByte() && headerBytes[1] == 0x4B.toByte()) {
            return HeaderCheckResult.Blocked("Archive/APK PK signature detected")
        }
        if (headerBytes[0] == 0x64.toByte() &&
            headerBytes[1] == 0x65.toByte() &&
            headerBytes[2] == 0x78.toByte() &&
            headerBytes[3] == 0x0A.toByte()
        ) {
            return HeaderCheckResult.Blocked("Android DEX signature detected")
        }
        if (headerBytes[0] == 0x7F.toByte() &&
            headerBytes[1] == 0x45.toByte() &&
            headerBytes[2] == 0x4C.toByte() &&
            headerBytes[3] == 0x46.toByte()
        ) {
            return HeaderCheckResult.Blocked("ELF binary signature detected")
        }
        if (headerBytes[0] == 0x23.toByte() && headerBytes[1] == 0x21.toByte()) {
            return HeaderCheckResult.Blocked("Shell script signature detected")
        }

        // 2. Verify valid video container signatures
        // MKV / WebM (EBML)
        if (headerBytes[0] == 0x1A.toByte() &&
            headerBytes[1] == 0x45.toByte() &&
            headerBytes[2] == 0xDF.toByte() &&
            headerBytes[3] == 0xA3.toByte()
        ) {
            return HeaderCheckResult.Valid
        }

        // MP4 / MOV / M4V ('ftyp' at offset 4)
        if (headerBytes.size >= 8 &&
            headerBytes[4] == 'f'.code.toByte() &&
            headerBytes[5] == 't'.code.toByte() &&
            headerBytes[6] == 'y'.code.toByte() &&
            headerBytes[7] == 'p'.code.toByte()
        ) {
            return HeaderCheckResult.Valid
        }

        // AVI ('RIFF' at 0..3 and 'AVI ' at 8..11)
        if (headerBytes.size >= 12 &&
            headerBytes[0] == 'R'.code.toByte() &&
            headerBytes[1] == 'I'.code.toByte() &&
            headerBytes[2] == 'F'.code.toByte() &&
            headerBytes[3] == 'F'.code.toByte() &&
            headerBytes[8] == 'A'.code.toByte() &&
            headerBytes[9] == 'V'.code.toByte() &&
            headerBytes[10] == 'I'.code.toByte() &&
            headerBytes[11] == ' '.code.toByte()
        ) {
            return HeaderCheckResult.Valid
        }

        // FLV ('FLV' at 0..2)
        if (headerBytes[0] == 'F'.code.toByte() &&
            headerBytes[1] == 'L'.code.toByte() &&
            headerBytes[2] == 'V'.code.toByte()
        ) {
            return HeaderCheckResult.Valid
        }

        // MPEG-TS (0x47 sync byte at 0, and at 188 if enough bytes are present)
        if (headerBytes[0] == 0x47.toByte()) {
            val tsValid = if (headerBytes.size >= 189) {
                headerBytes[188] == 0x47.toByte()
            } else {
                true
            }
            if (tsValid) return HeaderCheckResult.Valid
        }

        return HeaderCheckResult.Blocked("Unrecognized or unsupported media container header")
    }
}
