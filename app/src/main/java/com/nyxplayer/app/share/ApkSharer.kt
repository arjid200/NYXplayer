package com.nyxplayer.app.share

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.nyxplayer.app.BuildConfig
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object ApkSharer {

    private const val SHARED_APKS_DIR = "shared_apks"
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    fun shareInstalledApk(context: Context) {
        val sourceApk = File(context.applicationInfo.sourceDir)
        val sharedDir = File(context.cacheDir, SHARED_APKS_DIR)
        val destApk = File(sharedDir, buildShareApkFileName(BuildConfig.VERSION_NAME))

        copyApkToShareCache(sourceApk = sourceApk, destApk = destApk)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            destApk
        )

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = APK_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "NyxPlayer v${BuildConfig.VERSION_NAME} Universal APK")
            putExtra(Intent.EXTRA_TEXT, buildFriendQuickStartGuide())
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(shareIntent, "Share NyxPlayer Universal APK").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    internal fun buildShareApkFileName(versionName: String): String {
        return "NyxPlayer-v$versionName.apk"
    }

    internal fun copyApkToShareCache(sourceApk: File, destApk: File) {
        require(sourceApk.exists()) { "Installed APK not found at ${sourceApk.absolutePath}" }
        destApk.parentFile?.mkdirs()
        if (destApk.exists()) {
            destApk.delete()
        }
        FileInputStream(sourceApk).use { input ->
            FileOutputStream(destApk).use { output ->
                input.copyTo(output, bufferSize = 256 * 1024)
            }
        }
    }

    fun buildFriendQuickStartGuide(): String {
        return """
            NyxPlayer — Quick-Start Setup Guide
            
            1. Get your own api_id and api_hash at https://my.telegram.org (API development tools).
            2. Create your own private bot in @BotFather (/newbot) and tap Start in your new bot's chat.
            3. Paste all 3 keys into NyxPlayer's Setup screen (zero shared keys, isolated speeds, no phone number login in the app), and lock your bot with your numeric User ID from @userinfobot (or tap Detect in NyxPlayer).
            
            Forward any video to your bot to stream or download at full speed!
        """.trimIndent()
    }
}
