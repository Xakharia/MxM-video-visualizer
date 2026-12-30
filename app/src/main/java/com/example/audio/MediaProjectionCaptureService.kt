package com.example.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R

private const val CHANNEL_ID = "clubviz_device_audio"
private const val NOTIFICATION_ID = 4102

/**
 * Foreground service required on Android 10–15+ before acquiring a MediaProjection
 * token for internal device playback capture (AudioPlaybackCaptureConfiguration).
 */
class MediaProjectionCaptureService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val callback = pendingReadyCallback
        pendingReadyCallback = null
        callback?.invoke()

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        pendingReadyCallback = null
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Device Audio Visualizer",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Active while visualizing internal device audio"
                    setSound(null, null)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Club Music Visualizer")
            .setContentText("Monitoring internal device sound")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        @Volatile
        private var pendingReadyCallback: (() -> Unit)? = null

        fun startAndRun(context: Context, onReady: () -> Unit) {
            pendingReadyCallback = onReady
            val intent = Intent(context, MediaProjectionCaptureService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            pendingReadyCallback = null
            runCatching {
                context.stopService(Intent(context, MediaProjectionCaptureService::class.java))
            }
        }
    }
}
