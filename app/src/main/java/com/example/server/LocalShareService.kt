package com.example.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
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

    private var currentUrl: String = "http://127.0.0.1:8080"
    private var currentModeLabel: String = "Local Network"
    private var currentDeviceCount: Int = 0
    private var currentActiveTransfers: Int = 0
    private var currentTransferLabel: String? = null
    private var currentTransferProgress: Int = -1
    private var copiedHint: Boolean = false
    private var cpuWakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as LocalShareApplication
        when (intent?.action) {
            ACTION_STOP -> {
                releaseTransferLocks()
                app.container.controller.stopServerInternal()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_COPY_URL -> {
                val url = intent.getStringExtra(EXTRA_URL) ?: currentUrl
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("LocalShare URL", url))
                copiedHint = true
                notifyStatus()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                readExtras(intent)
                syncTransferLocks(currentActiveTransfers > 0)
                copiedHint = false
                notifyStatus()
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                readExtras(intent)
                syncTransferLocks(currentActiveTransfers > 0)
                copiedHint = false
                val notification = buildNotification()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseTransferLocks()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun syncTransferLocks(shouldHold: Boolean) {
        if (!shouldHold) {
            releaseTransferLocks()
            return
        }
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (cpuWakeLock == null) {
                cpuWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LocalShare::TransferCpuLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (cpuWakeLock?.isHeld == false) {
                cpuWakeLock?.acquire(MAX_LOCK_TIMEOUT_MS)
            }
        }
        runCatching {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            if (wifiLock == null) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "LocalShare::TransferWifiLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseTransferLocks() {
        runCatching {
            if (cpuWakeLock?.isHeld == true) cpuWakeLock?.release()
        }
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
    }

    private fun readExtras(intent: Intent?) {
        if (intent == null) return
        currentUrl = intent.getStringExtra(EXTRA_URL) ?: currentUrl
        currentModeLabel = intent.getStringExtra(EXTRA_MODE) ?: currentModeLabel
        currentDeviceCount = intent.getIntExtra(EXTRA_DEVICE_COUNT, currentDeviceCount)
        currentActiveTransfers = intent.getIntExtra(EXTRA_ACTIVE_TRANSFERS, currentActiveTransfers)
        currentTransferLabel = intent.getStringExtra(EXTRA_TRANSFER_LABEL)
        currentTransferProgress = intent.getIntExtra(EXTRA_TRANSFER_PROGRESS, -1)
    }

    private fun notifyStatus() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val copyIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LocalShareService::class.java).apply {
                action = ACTION_COPY_URL
                putExtra(EXTRA_URL, currentUrl)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, LocalShareService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val devicesText = when (currentDeviceCount) {
            0 -> "Waiting for devices"
            1 -> "1 device connected"
            else -> "$currentDeviceCount devices connected"
        }

        val title = when {
            copiedHint -> "Address copied"
            currentActiveTransfers > 1 -> "LocalShare · $currentActiveTransfers active transfers"
            currentActiveTransfers == 1 && !currentTransferLabel.isNullOrBlank() ->
                "LocalShare · Transferring"
            else -> "LocalShare · Sharing active"
        }

        val contentText = when {
            copiedHint -> "$currentUrl copied to clipboard"
            currentActiveTransfers == 1 && !currentTransferLabel.isNullOrBlank() ->
                "$currentTransferLabel"
            else -> "$currentUrl · $devicesText"
        }

        val expandedText = buildString {
            append(currentUrl)
            append("\n")
            append(currentModeLabel)
            append(" · ")
            append(devicesText)
            if (currentActiveTransfers > 0) {
                append("\n")
                if (!currentTransferLabel.isNullOrBlank()) {
                    append(currentTransferLabel)
                } else {
                    append("$currentActiveTransfers transfers in progress")
                }
            }
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_localshare)
            .setColor(0xFF0468FC.toInt())
            .setContentTitle(title)
            .setContentText(contentText)
            .setSubText(currentModeLabel)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle(title)
                    .bigText(expandedText),
            )
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setSilent(true)
            .addAction(0, if (copiedHint) "Copied" else "Copy link", copyIntent)
            .addAction(0, getString(R.string.action_stop_sharing), stopIntent)

        if (currentActiveTransfers > 0 && currentTransferProgress in 0..100) {
            builder.setProgress(100, currentTransferProgress, false)
        } else if (currentActiveTransfers > 0) {
            builder.setProgress(100, 0, true)
        }

        return builder.build()
    }

    companion object {
        const val CHANNEL_ID = "localshare_server_channel"
        const val NOTIFICATION_ID = 4102
        const val MAX_LOCK_TIMEOUT_MS = 2L * 60L * 60L * 1000L // 2h safety cap
        const val ACTION_START = "com.example.action.START_LOCALSHARE"
        const val ACTION_UPDATE = "com.example.action.UPDATE_LOCALSHARE"
        const val ACTION_COPY_URL = "com.example.action.COPY_LOCALSHARE_URL"
        const val ACTION_STOP = "com.example.action.STOP_LOCALSHARE"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_DEVICE_COUNT = "extra_device_count"
        const val EXTRA_ACTIVE_TRANSFERS = "extra_active_transfers"
        const val EXTRA_TRANSFER_LABEL = "extra_transfer_label"
        const val EXTRA_TRANSFER_PROGRESS = "extra_transfer_progress"

        fun start(
            context: Context,
            url: String,
            modeLabel: String,
            deviceCount: Int = 0,
        ) {
            val intent = Intent(context, LocalShareService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_MODE, modeLabel)
                putExtra(EXTRA_DEVICE_COUNT, deviceCount)
                putExtra(EXTRA_ACTIVE_TRANSFERS, 0)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun update(
            context: Context,
            url: String,
            modeLabel: String,
            deviceCount: Int,
            activeTransfers: Int,
            transferLabel: String?,
            transferProgress: Int,
        ) {
            val intent = Intent(context, LocalShareService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_MODE, modeLabel)
                putExtra(EXTRA_DEVICE_COUNT, deviceCount)
                putExtra(EXTRA_ACTIVE_TRANSFERS, activeTransfers)
                putExtra(EXTRA_TRANSFER_LABEL, transferLabel)
                putExtra(EXTRA_TRANSFER_PROGRESS, transferProgress)
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, LocalShareService::class.java))
            }
        }
    }
}
