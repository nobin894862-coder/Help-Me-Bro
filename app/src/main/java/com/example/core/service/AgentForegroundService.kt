package com.example.core.service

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
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps the demo operator monitor resilient 24/7 with:
 * - Foreground notification + instant Kill-Switch action
 * - Scoped WakeLock
 * - Hourly "বেঁচে আছি" heartbeat notification
 */
class AgentForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var heartbeatJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_KILL_SWITCH -> {
                onKillSwitchPressed?.invoke()
                stopForegroundCleanly()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                stopForegroundCleanly()
                return START_NOT_STICKY
            }
            else -> {
                val statusText = intent?.getStringExtra(EXTRA_STATUS_TEXT)
                    ?: "ডেমো মনিটর সচল আছে — কোনো রিয়েল ট্রেড পথ নেই"
                val notification = buildForegroundNotification(statusText)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(
                        NOTIF_ID_AGENT,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    )
                } else {
                    startForeground(NOTIF_ID_AGENT, notification)
                }
                acquireWakeLockSafely()
                com.example.core.safety.SystemIntegrityMonitor.startMonitoring(this)
                startHeartbeatLoop(intent?.getBooleanExtra(EXTRA_HEARTBEAT_ENABLED, true) ?: true)
            }
        }
        return START_STICKY
    }

    private fun startHeartbeatLoop(enabled: Boolean) {
        heartbeatJob?.cancel()
        if (!enabled) return
        heartbeatJob = serviceScope.launch {
            while (isActive) {
                delay(ONE_HOUR_MS)
                sendHeartbeatNotification(
                    this@AgentForegroundService,
                    "বেঁচে আছি! Help Me Bro ডেমো মনিটর নিরাপদে চলছে।"
                )
            }
        }
    }

    private fun acquireWakeLockSafely() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HelpMeBro::OperatorWakeLock").apply {
            setReferenceCounted(false)
            // Bounded 12-hour lock prevents runaway battery drain if process crashes
            acquire(TWELVE_HOURS_MS)
        }
    }

    private fun stopForegroundCleanly() {
        heartbeatJob?.cancel()
        heartbeatJob = null
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildForegroundNotification(contentText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val killIntent = Intent(this, AgentForegroundService::class.java).apply {
            action = ACTION_KILL_SWITCH
        }
        val killPendingIntent = PendingIntent.getService(
            this,
            1,
            killIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_AGENT_ID)
            .setSmallIcon(R.drawable.ic_help_me_bro_icon)
            .setContentTitle("Help Me Bro — ডেমো এজেন্ট")
            .setContentText(contentText)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPendingIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.action_kill_switch),
                killPendingIntent
            )
            .build()
    }

    override fun onDestroy() {
        heartbeatJob?.cancel()
        serviceScope.cancel()
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_AGENT_ID = "hmb_agent_channel"
        const val CHANNEL_HEARTBEAT_ID = "hmb_heartbeat_channel"
        private const val NOTIF_ID_AGENT = 1001
        private const val NOTIF_ID_HEARTBEAT = 1002
        private const val ONE_HOUR_MS = 60 * 60 * 1000L
        private const val TWELVE_HOURS_MS = 12 * 60 * 60 * 1000L

        const val ACTION_START = "com.example.ACTION_START_AGENT"
        const val ACTION_STOP = "com.example.ACTION_STOP_AGENT"
        const val ACTION_KILL_SWITCH = "com.example.ACTION_KILL_SWITCH"
        const val EXTRA_STATUS_TEXT = "extra_status_text"
        const val EXTRA_HEARTBEAT_ENABLED = "extra_heartbeat_enabled"

        @Volatile
        var onKillSwitchPressed: (() -> Unit)? = null

        fun ensureNotificationChannels(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val agentChannel = NotificationChannel(
                    CHANNEL_AGENT_ID,
                    context.getString(R.string.channel_agent_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.channel_agent_desc)
                }
                val heartbeatChannel = NotificationChannel(
                    CHANNEL_HEARTBEAT_ID,
                    context.getString(R.string.channel_heartbeat_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.channel_heartbeat_desc)
                }
                nm.createNotificationChannel(agentChannel)
                nm.createNotificationChannel(heartbeatChannel)
            }
        }

        fun sendHeartbeatNotification(context: Context, message: String, title: String = "Help Me Bro — বেঁচে আছি") {
            ensureNotificationChannels(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notif = NotificationCompat.Builder(context, CHANNEL_HEARTBEAT_ID)
                .setSmallIcon(R.drawable.ic_help_me_bro_icon)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            nm.notify(NOTIF_ID_HEARTBEAT, notif)
        }

        fun start(context: Context, statusText: String, heartbeatEnabled: Boolean) {
            val intent = Intent(context, AgentForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_STATUS_TEXT, statusText)
                putExtra(EXTRA_HEARTBEAT_ENABLED, heartbeatEnabled)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, AgentForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
