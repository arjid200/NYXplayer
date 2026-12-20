package com.nyxplayer.app.util

import android.app.ActivityManager
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build

object DeviceProfile {

    private const val LOW_RAM_THRESHOLD_BYTES = 1_200_000_000L

    fun isTelevision(context: Context): Boolean {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true
        }
        val pm = context.packageManager
        return pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            @Suppress("DEPRECATION")
            pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION)
    }

    fun isLowRamDevice(context: Context): Boolean {
        if (isTelevision(context)) {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return true
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            return am.isLowRamDevice || memInfo.totalMem <= LOW_RAM_THRESHOLD_BYTES
        }
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return false
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        return am.isLowRamDevice || memInfo.totalMem <= LOW_RAM_THRESHOLD_BYTES
    }

    fun isLowRamOrTv(context: Context): Boolean {
        return isTelevision(context) || isLowRamDevice(context)
    }

    fun supportsHardwareBitmaps(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
    }
}
