package com.example.service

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
import com.example.LocalShareApplication
import com.example.MainActivity
import com.example.R

class LocalShareService : Service() {

    companion object {
        const val ACTION_START = "com.example.action.START_SERVER"
        const val ACTION_STOP = "com.example.action.STOP_SERVER"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_GENERATION = "extra_generation"
        const val EXTRA_HOTSPOT_MODE = "extra_hotspot_mode"
        private const val CHANNEL_ID = "localshare_server_channel"
        private const val NOTIFICATION_ID = 1042
        private const val WAKE_LOCK_TIMEOUT_MS = 4L * 60L * 60L * 1000L
    }

    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var isForegroundActive = false
    private var currentGeneration: Long = 0L
    private var isHotspotForeground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val hotspotFlag = intent?.getBooleanExtra(EXTRA_HOTSPOT_MODE, false) ?: false
        when (intent?.action) {
            ACTION_STOP -> {
                if (!isForegroundActive) {
                    runCatching { promoteToForeground(buildNotification("Stopping LocalShare...")) }
                }
                releaseLocks()
                val app = application as? LocalShareApplication
                if (hotspotFlag || isHotspotForeground) {
                    app?.hotspotSessionManager?.stopHostSharing()
                } else {
                    app?.serverManager?.stopServer()
                }
                isHotspotForeground = false
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                isForegroundActive = false
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                isHotspotForeground = hotspotFlag
                val generation = intent?.getLongExtra(EXTRA_GENERATION, 0L) ?: 0L
                if (generation > 0L) {
                    currentGeneration = generation
                }
                val url = intent?.getStringExtra(EXTRA_URL) ?: "LocalShare Server Running"
                val notification = buildNotification(url)
                try {
                    promoteToForeground(notification)
                    acquireWifiLock()
                    acquireWakeLock()
                } catch (_: SecurityException) {
                    releaseLocks()
                    isForegroundActive = false
                    stopSelf()
                } catch (_: Exception) {
                    releaseLocks()
                    isForegroundActive = false
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isForegroundActive = false
        val wasHotspot = isHotspotForeground
        isHotspotForeground = false
        releaseLocks()
        val app = application as? LocalShareApplication
        if (wasHotspot) {
            app?.hotspotSessionManager?.stopHostSharing()
        } else {
            app?.serverManager?.onServiceDestroyed(currentGeneration)
        }
        super.onDestroy()
    }

    private fun promoteToForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        isForegroundActive = true
    }

    private fun acquireWifiLock() {
        if (wifiLock?.isHeld == true) return
        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        wifiLock = wifiManager.createWifiLock(mode, "LocalShare:ServerWifiLock").apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val powerManager = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LocalShare:ServerWakeLock").apply {
            setReferenceCounted(false)
            runCatching { acquire(WAKE_LOCK_TIMEOUT_MS) }
        }
    }

    private fun releaseLocks() {
        runCatching {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
        }
        wifiLock = null
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(urlText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, LocalShareService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_localshare)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(urlText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(0, getString(R.string.notification_stop_action), stopPending)
            .build()
    }
}
