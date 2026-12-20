package com.nyxplayer.app.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.nyxplayer.app.MainActivity
import com.nyxplayer.app.NyxApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import java.util.Locale

class DownloadForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var lastNotificationUpdateMs: Long = 0L

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private val notificationManager: NotificationManager by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val initialNotification = buildNotification(
            title = "NyxPlayer",
            text = "Preparing download...",
            progressPercent = 0,
            indeterminate = true
        )
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            initialNotification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        acquireLocks()
        observeDownloads()
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val app = application as NyxApplication
        app.chunkDownloadManager.pauseAllDownloads()
        releaseLocks()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onTimeout(startId, fgsType)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val app = application as NyxApplication
        app.chunkDownloadManager.pauseAllDownloads()
        app.stopActivePlayer()
        releaseLocks()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        app.tdlibManager.shutdownForTaskRemoval()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        observerJob?.cancel()
        serviceScope.cancel()
        releaseLocks()
        super.onDestroy()
    }

    private fun observeDownloads() {
        if (observerJob?.isActive == true) return
        val app = application as NyxApplication
        observerJob = app.chunkDownloadManager.downloads
            .onEach { map ->
                val activeTasks = map.values.filter {
                    it.status is DownloadStatus.Downloading ||
                        it.status is DownloadStatus.Reconnecting ||
                        it.status is DownloadStatus.FloodWait ||
                        it.status is DownloadStatus.SavingToFolder
                }
                val queuedTasks = map.values.filter { it.status is DownloadStatus.Queued }
                if (activeTasks.isEmpty() && queuedTasks.isEmpty()) {
                    releaseLocks()
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else if (activeTasks.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    if (now - lastNotificationUpdateMs < NOTIFICATION_THROTTLE_MS) {
                        return@onEach
                    }
                    lastNotificationUpdateMs = now

                    val primary = activeTasks.first()
                    val percent = (primary.progress * 100f).toInt().coerceIn(0, 100)
                    val speedMb = primary.speedBytesPerSec / (1024.0 * 1024.0)
                    val totalInQueue = activeTasks.size + queuedTasks.size
                    val title = if (totalInQueue > 1) {
                        "Ep 1/$totalInQueue • ${primary.item.fileName}"
                    } else {
                        primary.item.fileName
                    }
                    val statusLine = when (val st = primary.status) {
                        is DownloadStatus.SavingToFolder -> "Saving to folder..."
                        is DownloadStatus.Reconnecting -> "$percent% • Reconnecting stream..."
                        is DownloadStatus.FloodWait -> {
                            val waitSec = ((st.resumeAtEpochMs - System.currentTimeMillis()) / 1000L)
                                .coerceAtLeast(1L)
                            "$percent% • Telegram rate limit (${waitSec}s)"
                        }
                        else -> {
                            String.format(Locale.US, "%d%% • %.2f MB/s", percent, speedMb)
                        }
                    }
                    notificationManager.notify(
                        NOTIFICATION_ID,
                        buildNotification(
                            title = title,
                            text = statusLine,
                            progressPercent = percent,
                            indeterminate = false
                        )
                    )
                }
            }
            .launchIn(serviceScope)
    }

    private fun acquireLocks() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "NyxPlayer:DownloadWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire(6 * 60 * 60 * 1000L)
            }
        }
        if (wifiLock == null) {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wm.createWifiLock(lockMode, "NyxPlayer:DownloadWifiLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        wakeLock?.let {
            if (it.isHeld) it.release()
        }
        wakeLock = null
        wifiLock?.let {
            if (it.isHeld) it.release()
        }
        wifiLock = null
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Media Downloads",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows progress and speed for active Telegram media downloads"
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(
        title: String,
        text: String,
        progressPercent: Int,
        indeterminate: Boolean
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pendingIntent)
            .setProgress(100, progressPercent, indeterminate)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "nyx_downloads"
        private const val NOTIFICATION_ID = 1001
        private const val NOTIFICATION_THROTTLE_MS = 1_500L

        fun start(context: Context) {
            val intent = Intent(context, DownloadForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
