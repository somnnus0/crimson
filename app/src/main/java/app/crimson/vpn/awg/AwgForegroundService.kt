package app.crimson.vpn

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

class AwgForegroundService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                AwgManager.stop(applicationContext)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val text = intent?.getStringExtra(EXTRA_TEXT) ?: "Подключение AmneziaWG…"
                promoteForeground(buildNotification(this, text))
                return START_STICKY
            }
        }
    }

    private fun promoteForeground(notification: Notification) {
        NotificationHelper.ensureTunnelChannel(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "CRIMSON_AWG_START"
        const val ACTION_STOP = "CRIMSON_AWG_STOP"
        const val EXTRA_TEXT = "text"
        private const val NOTIFICATION_ID = 4202

        fun buildNotification(context: Context, text: String): Notification {
            val openIntent = PendingIntent.getActivity(
                context, 10,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val stopIntent = PendingIntent.getService(
                context, 11,
                Intent(context, AwgForegroundService::class.java).apply { action = ACTION_STOP },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return NotificationCompat.Builder(context, NotificationHelper.TUNNEL_CHANNEL_ID)
                .setContentTitle("HELIOS")
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_stat_connected)
                .setColor(0xFFB8BFC9.toInt())
                .setOngoing(true)
                .setLocalOnly(true)
                .setContentIntent(openIntent)
                .addAction(R.drawable.ic_stop, "Отключить", stopIntent)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        }

        fun start(context: Context, text: String) {
            val app = context.applicationContext
            val intent = Intent(app, AwgForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TEXT, text)
            }
            if (Build.VERSION.SDK_INT >= 26) {
                app.startForegroundService(intent)
            } else {
                app.startService(intent)
            }
        }

        // Low-overhead in-place notification update without startForegroundService() IPC churn
        fun updateTextOnly(context: Context, text: String) {
            runCatching {
                val app = context.applicationContext
                val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                nm.notify(NOTIFICATION_ID, buildNotification(app, text))
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, AwgForegroundService::class.java)
                )
            }
        }
    }
}
