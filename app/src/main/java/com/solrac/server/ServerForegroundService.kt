package com.solrac.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

class ServerForegroundService : Service() {

    private var tunnelManager: NgrokTunnelManager? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                tunnelManager?.stop()
                tunnelManager = null
                activeTunnelStatus = "Detenido"
                activeTunnelUrl = null
                activeAddress = null
                activePassword = null
                activeServer?.stop()
                activeServer = null
                publishTunnelState()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val address = intent.getStringExtra(EXTRA_ADDRESS) ?: "Servidor local · puerto 8080"
                activeAddress = address
                startAsForeground(address)
                startNgrokTunnel()
            }

            ACTION_RESTART_TUNNEL -> {
                tunnelManager?.stop()
                tunnelManager = null
                startNgrokTunnel()
            }

            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    private fun startAsForeground(address: String) {
        val notification = buildNotification(address)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startNgrokTunnel() {
        val token = NgrokTokenStore.get(this)
        if (token.isNullOrBlank()) {
            activeTunnelStatus = "Falta configurar el Authtoken de ngrok en Ajustes."
            activeTunnelUrl = null
            publishTunnelState()
            getSystemService(NotificationManager::class.java)
                .notify(NOTIFICATION_ID, buildNotification(activeTunnelStatus))
            return
        }

        if (tunnelManager == null) {
            tunnelManager = NgrokTunnelManager(this) { status, url ->
                activeTunnelStatus = status
                activeTunnelUrl = url
                publishTunnelState()
                val notificationText = url ?: status
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, buildNotification(notificationText))
            }
        }
        tunnelManager?.start(token)
    }

    private fun publishTunnelState() {
        sendBroadcast(
            Intent(ACTION_TUNNEL_UPDATE)
                .setPackage(packageName)
                .putExtra(EXTRA_TUNNEL_STATUS, activeTunnelStatus)
                .putExtra(EXTRA_TUNNEL_URL, activeTunnelUrl)
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Estado del servidor",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Muestra cuando SolracServer está funcionando"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(detail: String): Notification {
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
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText("Servidor local en puerto 8080\n$detail"))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPendingIntent)
            .addAction(android.R.drawable.ic_media_pause, "Detener servidor", stopPendingIntent)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        tunnelManager?.stop()
        tunnelManager = null
        activeServer?.stop()
        activeServer = null
        activeTunnelStatus = "Detenido"
        activeTunnelUrl = null
        activeAddress = null
        activePassword = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.solrac.server.action.START_SERVER"
        const val ACTION_STOP = "com.solrac.server.action.STOP_SERVER"
        const val ACTION_RESTART_TUNNEL = "com.solrac.server.action.RESTART_TUNNEL"
        const val ACTION_TUNNEL_UPDATE = "com.solrac.server.action.TUNNEL_UPDATE"
        const val EXTRA_ADDRESS = "server_address"
        const val EXTRA_TUNNEL_STATUS = "tunnel_status"
        const val EXTRA_TUNNEL_URL = "tunnel_url"
        private const val CHANNEL_ID = "solracserver_status_v3"
        private const val NOTIFICATION_ID = 8080

        @Volatile var activeServer: LocalHttpServer? = null
        @Volatile var activeTunnelStatus: String = "Detenido"
        @Volatile var activeTunnelUrl: String? = null
        @Volatile var activeAddress: String? = null
        @Volatile var activePassword: String? = null
    }
}
