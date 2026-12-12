package com.nyxplayer.app.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class ApkSharerTest {

    @Test
    fun buildShareApkFileName_includesVersionName() {
        assertEquals("NyxPlayer-v1.0.0.apk", ApkSharer.buildShareApkFileName("1.0.0"))
    }

    @Test
    fun copyApkToShareCache_copiesAndOverwritesStaleApk() {
        val tempDir = createTempDirectory("nyx_apk_share_test").toFile()
        try {
            val source = File(tempDir, "base.apk").apply {
                writeText("NEW_APK_BINARY_PAYLOAD")
            }
            val dest = File(tempDir, "shared_apks/NyxPlayer-v1.0.0.apk").apply {
                parentFile?.mkdirs()
                writeText("STALE_OLD_APK")
            }

            ApkSharer.copyApkToShareCache(sourceApk = source, destApk = dest)

            assertTrue(dest.exists())
            assertEquals("NEW_APK_BINARY_PAYLOAD", dest.readText())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun buildFriendQuickStartGuide_containsAllThreeSetupSteps() {
        val guide = ApkSharer.buildFriendQuickStartGuide()
        assertTrue(guide.contains("my.telegram.org"))
        assertTrue(guide.contains("@BotFather"))
        assertTrue(guide.contains("/newbot"))
        assertTrue(guide.contains("zero shared keys", ignoreCase = true))
        assertTrue(guide.contains("no phone number login", ignoreCase = true))
    }
}
