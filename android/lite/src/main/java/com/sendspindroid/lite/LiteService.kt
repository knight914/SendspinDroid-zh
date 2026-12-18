package com.sendspindroid.lite

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.sendspindroid.AppSendSpinHost
import com.sendspindroid.UserSettings
import com.sendspindroid.playback.SendSpinEngine
import com.sendspindroid.sendspin.SendSpin
import com.sendspindroid.sendspin.SendspinTimeFilter
import com.sendspindroid.sendspin.SyncAudioPlayer
import com.sendspindroid.sendspin.TrackMetadata
import com.sendspindroid.sendspin.playback.PlaybackState as SyncPlaybackState
import com.sendspindroid.model.PlaybackStateType
import com.sendspindroid.sendspin.audio.SyncAudioPlayerCallback

/**
 * Headless Sendspin client: connects to the Music Assistant Sendspin server,
 * plays the audio it delivers, and does nothing else.
 */
class LiteService : Service() {

    private lateinit var config: LiteConfig
    private var client: SendSpin? = null
    private lateinit var engine: SendSpinEngine

    private val engineListener = object : SendSpinEngine.Listener {
        override fun onStreamStarted() {
            startForeground(NOTIFICATION_ID, buildNotification("播放中"))
        }

        override fun onPlayerChanged(player: SyncAudioPlayer?) {}

        override fun onPlayerStateChanged(state: SyncPlaybackState) {}
    }

    override fun onCreate() {
        super.onCreate()
        config = LiteConfig(this)
        UserSettings.initialize(applicationContext)
        engine = SendSpinEngine(
            listener = engineListener,
            lowMemoryMode = { true },
            playerMuted = { false },
        )
        createChannel()
        startForeground(NOTIFICATION_ID, buildNotification("待连接"))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!config.isConfigured) {
            Log.w(TAG, "not configured")
            stopSelf()
            return START_NOT_STICKY
        }
        connect()
        return START_STICKY
    }

    private fun connect() {
        client?.disconnect()
        val address = normalizeAddress(config.serverUrl)
        Log.i(TAG, "connecting to $address as '${config.playerName}'")
        val c = SendSpin(config.playerName, callback, AppSendSpinHost)
        engine.client = c
        client = c
        c.connect(address)
        updateNotification("已连接 $address")
    }

    /** "http://192.168.110.15:8095" -> "192.168.110.15:8927"; "host:port" passes through. */
    private fun normalizeAddress(raw: String): String {
        var s = raw.trim().removeSuffix("/")
        if (s.startsWith("http://")) s = s.removePrefix("http://")
        if (s.startsWith("https://")) s = s.removePrefix("https://")
        if (s.startsWith("ws://")) s = s.removePrefix("ws://")
        if (s.startsWith("wss://")) s = s.removePrefix("wss://")
        val host = s.substringBefore("/").substringBefore(":")
        val port = s.substringAfter("/").substringBefore("/").let {
            if (it.contains(":")) it.substringAfter(":") else ""
        }
        return if (port.isNotBlank() && port != "8095") "$host:$port" else "$host:$SENDSPIN_PORT"
    }

    private val callback = object : SendSpin.Callback {
        override fun onStateChanged(state: String) {
            runCatching { engine.applyServerPlayback(PlaybackStateType.valueOf(state.uppercase())) }
            updateNotification("状态 $state")
        }

        override fun onGroupUpdate(groupId: String, groupName: String, playbackState: String) {
            runCatching { engine.applyServerPlayback(PlaybackStateType.valueOf(playbackState.uppercase())) }
        }

        override fun onMetadataUpdate(metadata: TrackMetadata, positionMs: Long) {
            val title = listOfNotNull(metadata.title, metadata.artist).joinToString(" - ")
            if (title.isNotBlank()) updateNotification(title)
        }

        override fun onArtwork(imageData: ByteArray) {}
        override fun onArtworkCleared() {}
        override fun onStreamStart(codec: String, sampleRate: Int, channels: Int, bitDepth: Int, codecHeader: ByteArray?) =
            engine.onStreamStart(codec, sampleRate, channels, bitDepth, codecHeader)

        override fun onStreamClear() = engine.onStreamClear()
        override fun onStreamEnd() = engine.onStreamEnd()
        override fun onAudioChunk(serverTimeMicros: Long, audioData: ByteArray) =
            engine.onAudioChunk(serverTimeMicros, audioData)

        override fun onVolumeChanged(volume: Int) {}
        override fun onMutedChanged(muted: Boolean) {}
        override fun onSyncOffsetApplied(offsetMs: Double, source: String) {}
        override fun onNetworkChanged() = engine.onNetworkChanged()
    }

    override fun onDestroy() {
        runCatching { client?.disconnect() }
        client = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Sendspin", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(text))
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
        private const val SENDSPIN_PORT = 8927
    }
}
