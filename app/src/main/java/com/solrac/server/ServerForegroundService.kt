package com.solrac.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

class ServerForegroundService : Service() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                activeServer?.stop()
                activeServer = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val address = intent.getStringExtra(EXTRA_ADDRESS) ?: "Servidor local · puerto 8080"
                startForeground(NOTIFICATION_ID, buildNotification(address))
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Estado del servidor",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Muestra cuando SolracServer está funcionando"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(address: String): Notification {
        val stopIntent = Intent(this, ServerForegroundService::class.java).setAction(ACTION_STOP)
        val stopPendingIntent = PendingIntent.getService(
            this, 100, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openIntent = packageManager.getLaunchIntentForPackage(packageName)
        val openPendingIntent = openIntent?.let {
            PendingIntent.getActivity(
                this, 101, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("SolracServer · EN LÍNEA")
            .setContentText(address)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$address\nTu servidor está activo y compartiendo archivos."))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPendingIntent)
            .addAction(android.R.drawable.ic_media_pause, "Detener servidor", stopPendingIntent)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        activeServer?.stop()
        activeServer = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.solrac.server.action.START_SERVER"
        const val ACTION_STOP = "com.solrac.server.action.STOP_SERVER"
        const val EXTRA_ADDRESS = "server_address"
        private const val CHANNEL_ID = "solracserver_status"
        private const val NOTIFICATION_ID = 8080

        @Volatile
        var activeServer: LocalHttpServer? = null
    }
}
