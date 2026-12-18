package com.sendspindroid.lite

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log

/**
 * Foreground service hosting the Sendspin playback stack.
 *
 * Stage 1: keeps the process alive with a low-priority notification.
 * Stage 2 (next build): wire :player SendSpinEngine + :shared transport here.
 */
class LiteService : Service() {

    private lateinit var config: LiteConfig

    override fun onCreate() {
        super.onCreate()
        config = LiteConfig(this)
        createChannel()
        startForeground(NOTIFICATION_ID, buildNotification("待连接"))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!config.isConfigured) {
            Log.w(TAG, "not configured yet; stopping")
            stopSelf()
            return START_NOT_STICKY
        }
        Log.i(TAG, "config: url=${config.serverUrl} player=${config.playerName}")
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Sendspin",
                NotificationManager.IMPORTANCE_LOW,
            ).apply { setShowBadge(false) }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Sendspin Lite")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "SendspinLite"
        private const val CHANNEL_ID = "sendspin_lite"
        private const val NOTIFICATION_ID = 1001
    }
}
