package com.nyxplayer.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class MediaSecurityValidatorTest {

    @Test
    fun isAllowedVideoMetadata_blocksDangerousExtensionsAndAllowsVideos() {
        val blocked = listOf(
            "trojan.apk" to "application/vnd.android.package-archive",
            "bundle.xapk" to "application/octet-stream",
            "installer.exe" to "application/x-msdownload",
            "script.bat" to "text/plain",
            "dropper.sh" to "application/x-sh",
            "classes.dex" to "application/octet-stream",
            "archive.zip" to "application/zip",
            "disk.iso" to "application/octet-stream",
            "phishing.html" to "text/html",
            "fake.apk" to "video/mp4" // blocked extension even with spoofed MIME
        )
        for ((name, mime) in blocked) {
            assertFalse("Expected $name ($mime) to be blocked", MediaSecurityValidator.isAllowedVideoMetadata(name, mime))
        }

        val allowed = listOf(
            "Movie.2024.1080p.mp4" to "video/mp4",
            "Movie.2024.1080p" to "video/mp4",
            "Show.S01E01.mkv" to "video/x-matroska",
            "clip.webm" to "video/webm",
            "classic.avi" to "video/x-msvideo",
            "camera.mov" to "video/quicktime",
            "apple.m4v" to "video/x-m4v",
            "stream.ts" to "video/mp2t",
            "bluray.m2ts" to "application/octet-stream",
            "legacy.flv" to "video/x-flv"
        )
        for ((name, mime) in allowed) {
            assertTrue("Expected $name ($mime) to be allowed", MediaSecurityValidator.isAllowedVideoMetadata(name, mime))
        }
    }

    @Test
    fun sanitizeFileName_stripsPathTraversalAndControlCharacters() {
        assertEquals("evil.mp4", MediaSecurityValidator.sanitizeFileName("../../evil.mp4"))
        assertEquals("baz.mkv", MediaSecurityValidator.sanitizeFileName("foo\\bar/baz.mkv"))
        assertEquals("clean_name.mp4", MediaSecurityValidator.sanitizeFileName("..clean..name.mp4"))
        assertEquals("movie.mp4", MediaSecurityValidator.sanitizeFileName("movie\u0000\u0007.mp4"))
        assertEquals("video.mp4", MediaSecurityValidator.sanitizeFileName("../.."))
        assertEquals(
            "Spider-Man_ No Way Home.mkv",
            MediaSecurityValidator.sanitizeFileName("Spider-Man: No Way Home?*\"<>|.mkv".replace("?*\"<>|", ""))
        )
        val fatSanitized = MediaSecurityValidator.sanitizeFileName("Show: S01*E01? \"Pilot\" <1080p> | x265.mkv")
        assertFalse(fatSanitized.any { it in setOf(':', '*', '?', '"', '<', '>', '|', '/', '\\') })
        assertTrue(fatSanitized.endsWith(".mkv"))
    }

    @Test
    fun verifyMagicBytes_rejectsSpoofedPayloads() {
        // Spoofed malware.mp4 starting with PK (ZIP/APK)
        val pkHeader = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00)
        assertTrue(MediaSecurityValidator.verifyMagicBytes(pkHeader) is HeaderCheckResult.Blocked)

        // Spoofed malware.mp4 starting with MZ (Windows EXE)
        val mzHeader = byteArrayOf(0x4D, 0x5A, 0x90.toByte(), 0x00, 0x03, 0x00, 0x00, 0x00)
        assertTrue(MediaSecurityValidator.verifyMagicBytes(mzHeader) is HeaderCheckResult.Blocked)

        // Android DEX
        val dexHeader = byteArrayOf(0x64, 0x65, 0x78, 0x0A, 0x30, 0x33, 0x35, 0x00)
        assertTrue(MediaSecurityValidator.verifyMagicBytes(dexHeader) is HeaderCheckResult.Blocked)

        // ELF binary
        val elfHeader = byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 0x02, 0x01, 0x01, 0x00)
        assertTrue(MediaSecurityValidator.verifyMagicBytes(elfHeader) is HeaderCheckResult.Blocked)
    }

    @Test
    fun verifyMagicBytes_acceptsValidVideoContainers() {
        // MP4 ftyp
        val mp4Header = byteArrayOf(0x00, 0x00, 0x00, 0x20, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte())
        assertEquals(HeaderCheckResult.Valid, MediaSecurityValidator.verifyMagicBytes(mp4Header))

        // MKV / WebM EBML
        val mkvHeader = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x9F.toByte(), 0x42, 0x86.toByte(), 0x81.toByte())
        assertEquals(HeaderCheckResult.Valid, MediaSecurityValidator.verifyMagicBytes(mkvHeader))

        // AVI RIFF....AVI 
        val aviHeader = "RIFF\u0000\u0000\u0000\u0000AVI ".toByteArray(Charsets.US_ASCII)
        assertEquals(HeaderCheckResult.Valid, MediaSecurityValidator.verifyMagicBytes(aviHeader))

        // FLV
        val flvHeader = byteArrayOf('F'.code.toByte(), 'L'.code.toByte(), 'V'.code.toByte(), 0x01)
        assertEquals(HeaderCheckResult.Valid, MediaSecurityValidator.verifyMagicBytes(flvHeader))

        // MPEG-TS
        val tsHeader = ByteArray(189).apply {
            this[0] = 0x47
            this[188] = 0x47
        }
        assertEquals(HeaderCheckResult.Valid, MediaSecurityValidator.verifyMagicBytes(tsHeader))
    }

    @Test
    fun verifyFileHeader_inspectsDiskFileSafely() {
        val dir = createTempDirectory("nyx_sec_test").toFile()
        try {
            val spoofed = File(dir, "spoofed.mp4").apply {
                writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x00, 0x00, 0x00))
            }
            assertTrue(MediaSecurityValidator.verifyFileHeader(spoofed) is HeaderCheckResult.Blocked)

            val validMkv = File(dir, "valid.mkv").apply {
                writeBytes(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x00, 0x00))
            }
            assertEquals(HeaderCheckResult.Valid, MediaSecurityValidator.verifyFileHeader(validMkv))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun verifyMagicBytes_handlesSparseZeroPrefixAndLeadingZeroPadding() {
        // Sparse all-zero buffer returns PendingPrefixBytes instead of falsely blocking
        val sparseZeros = ByteArray(1024)
        assertEquals(HeaderCheckResult.PendingPrefixBytes, MediaSecurityValidator.verifyMagicBytes(sparseZeros))

        // Valid MKV with 512 bytes of leading zero padding still passes
        val paddedMkv = ByteArray(1024).apply {
            this[512] = 0x1A
            this[513] = 0x45
            this[514] = 0xDF.toByte()
            this[515] = 0xA3.toByte()
        }
        assertEquals(HeaderCheckResult.Valid, MediaSecurityValidator.verifyMagicBytes(paddedMkv))

        // Valid MP4 ftyp with 256 bytes of leading zero padding still passes
        val paddedMp4 = ByteArray(1024).apply {
            this[260] = 'f'.code.toByte()
            this[261] = 't'.code.toByte()
            this[262] = 'y'.code.toByte()
            this[263] = 'p'.code.toByte()
        }
        assertEquals(HeaderCheckResult.Valid, MediaSecurityValidator.verifyMagicBytes(paddedMp4))

        // Spoofed .mkv containing PK or MZ bytes is still strictly blocked
        val spoofedMkvPk = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00)
        assertTrue(MediaSecurityValidator.verifyMagicBytes(spoofedMkvPk) is HeaderCheckResult.Blocked)

        val spoofedMkvMz = byteArrayOf(0x4D, 0x5A, 0x90.toByte(), 0x00, 0x03, 0x00, 0x00, 0x00)
        assertTrue(MediaSecurityValidator.verifyMagicBytes(spoofedMkvMz) is HeaderCheckResult.Blocked)
    }
}
