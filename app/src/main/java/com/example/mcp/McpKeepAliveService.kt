package com.example.mcp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R

/**
 * Low-priority foreground service (`dataSync`) that keeps Pip Pip's Remote MCP WebSocket
 * bridge alive when the user switches to Muse / WhatsApp so pings and tool calls do not
 * get killed or frozen by Android Doze / background limits.
 *
 * Complies with Android 14–16 foreground service requirements:
 *  - Explicit `foregroundServiceType="dataSync"` in AndroidManifest.xml
 *  - Overrides `onTimeout(startId, fgsType)` to stop cleanly without RemoteServiceException
 *  - Provides immediate Pause / Resume and Disconnect actions in the persistent notification
 */
class McpKeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForegroundCompat()
                stopSelf(startId)
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_PAUSE -> {
                actionListener?.invoke(ACTION_TOGGLE_PAUSE)
                return START_STICKY
            }
            ACTION_DISCONNECT -> {
                actionListener?.invoke(ACTION_DISCONNECT)
                stopForegroundCompat()
                stopSelf(startId)
                return START_NOT_STICKY
            }
            else -> {
                val statusText = intent?.getStringExtra(EXTRA_STATUS_TEXT)
                    ?.takeIf { it.isNotBlank() }
                    ?: "Remote MCP bridge active"
                val isPaused = intent?.getBooleanExtra(EXTRA_IS_PAUSED, false) ?: false
                val notification = buildNotification(statusText = statusText, isPaused = isPaused)
                runCatching {
                    val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    } else {
                        0
                    }
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
                }.onFailure {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                return START_STICKY
            }
        }
    }

    // Android 15+ (API 35+) dataSync FGS timeout safeguard to prevent RemoteServiceException crashes.
    override fun onTimeout(startId: Int, fgsType: Int) {
        actionListener?.invoke(ACTION_TIMEOUT)
        stopForegroundCompat()
        stopSelf(startId)
    }

    override fun onDestroy() {
        stopForegroundCompat()
        super.onDestroy()
    }

    private fun stopForegroundCompat() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "MCP Bridge Connection",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps the Pip Pip Remote MCP bridge connected while switching apps."
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(statusText: String, isPaused: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIntent = Intent(this, McpKeepAliveService::class.java).apply {
            action = ACTION_TOGGLE_PAUSE
        }
        val togglePending = PendingIntent.getService(
            this,
            1,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val disconnectIntent = Intent(this, McpKeepAliveService::class.java).apply {
            action = ACTION_DISCONNECT
        }
        val disconnectPending = PendingIntent.getService(
            this,
            2,
            disconnectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mcp_notif)
            .setContentTitle(if (isPaused) "Pip Pip MCP Paused" else "Pip Pip MCP Live")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPending)
            .addAction(0, if (isPaused) "Resume" else "Pause", togglePending)
            .addAction(0, "Disconnect", disconnectPending)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "mcp_bridge_keepalive"
        private const val NOTIFICATION_ID = 4401

        const val ACTION_START_OR_UPDATE = "com.farid.pippip.mcp.START_OR_UPDATE"
        const val ACTION_STOP = "com.farid.pippip.mcp.STOP"
        const val ACTION_TOGGLE_PAUSE = "com.farid.pippip.mcp.TOGGLE_PAUSE"
        const val ACTION_DISCONNECT = "com.farid.pippip.mcp.DISCONNECT"
        const val ACTION_TIMEOUT = "com.farid.pippip.mcp.TIMEOUT"

        private const val EXTRA_STATUS_TEXT = "status_text"
        private const val EXTRA_IS_PAUSED = "is_paused"

        @Volatile
        var actionListener: ((String) -> Unit)? = null

        fun startOrUpdate(context: Context, statusText: String, isPaused: Boolean) {
            val intent = Intent(context, McpKeepAliveService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_STATUS_TEXT, statusText.take(120))
                putExtra(EXTRA_IS_PAUSED, isPaused)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, McpKeepAliveService::class.java))
            }
        }
    }
}
