package com.example.core.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.ai.AgentIdentityConfig
import com.example.core.ai.LocalWakeWordEngine
import com.example.core.ai.WakeWordStateHolder
import com.example.core.overlay.AgentStatus
import com.example.core.overlay.OverlayAgentHub

/**
 * Step-1 Microphone Foreground Service.
 * - Starts ONLY when manually triggered by the user (never on app close or device reboot).
 * - Displays persistent notification "এজেন্ট শুনছে" with a "বন্ধ করুন" action button.
 * - Holds a PARTIAL_WAKE_LOCK so local wake-word listening continues even when screen is off/locked.
 * - Runs 100% on-device via LocalWakeWordEngine; stops immediately if offline pack is missing.
 */
class WakeWordForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wakeEngine: LocalWakeWordEngine? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel(this)
        WakeWordStateHolder.initLanguage(this)
        OverlayAgentHub.onStopAudioAndServices = {
            stopAllAndFinish()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAllAndFinish()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                if (!hasMicPermission(this)) {
                    WakeWordStateHolder.setError("মাইক্রোফোন অনুমতি না থাকায় শুরু করা যায়নি।")
                    stopSelf()
                    return START_NOT_STICKY
                }

                val notif = buildListeningNotification()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    startForeground(
                        NOTIF_ID_WAKE,
                        notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                } else {
                    startForeground(NOTIF_ID_WAKE, notif)
                }

                acquirePartialWakeLock()
                WakeWordStateHolder.setServiceRunning(true)
                OverlayAgentHub.setServiceRunning(true)

                if (wakeEngine == null) {
                    wakeEngine = LocalWakeWordEngine(applicationContext)
                }
                wakeEngine?.start(
                    onOfflinePackMissing = {
                        // Strict rule: never fall back to server; stop immediately.
                        stopForegroundCleanly(keepOfflineMissingStatus = true)
                    }
                )
                return START_NOT_STICKY
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    private fun acquirePartialWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HelpMeBro::WakeWordLock").apply {
            setReferenceCounted(false)
            acquire(TWELVE_HOURS_MS)
        }
    }

    private fun stopAllAndFinish() {
        stopForegroundCleanly(keepOfflineMissingStatus = false)
    }

    private fun stopForegroundCleanly(keepOfflineMissingStatus: Boolean) {
        wakeEngine?.stop()
        wakeEngine = null
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {}
        wakeLock = null

        if (!keepOfflineMissingStatus) {
            WakeWordStateHolder.setStopped()
            if (OverlayAgentHub.agentStatus.value != AgentStatus.CRITICAL) {
                OverlayAgentHub.setAgentStatus(AgentStatus.IDLE, "ওয়েক-ওয়ার্ড সার্ভিস বন্ধ করা হয়েছে।")
            }
        } else {
            WakeWordStateHolder.setServiceRunning(false)
        }
        OverlayAgentHub.setServiceRunning(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildListeningNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            20,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, WakeWordForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            21,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_WAKE_ID)
            .setSmallIcon(R.drawable.ic_help_me_bro_icon)
            .setContentTitle("${AgentIdentityConfig.DISPLAY_NAME_EN} — ${AgentIdentityConfig.NOTIFICATION_LISTENING_TEXT}")
            .setContentText("শুধু \"${AgentIdentityConfig.WAKE_TRIGGER_PHRASE}\" বললে সাড়া দেবে (লোকাল মোড)")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                AgentIdentityConfig.NOTIFICATION_STOP_ACTION_TEXT,
                stopPending
            )
            .build()
    }

    override fun onDestroy() {
        wakeEngine?.stop()
        wakeEngine = null
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {}
        wakeLock = null
        WakeWordStateHolder.setServiceRunning(false)
        OverlayAgentHub.setServiceRunning(false)
        OverlayAgentHub.onStopAudioAndServices = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_WAKE_ID = "hmb_step1_wake_channel"
        private const val NOTIF_ID_WAKE = 2001
        private const val TWELVE_HOURS_MS = 12 * 60 * 60 * 1000L

        const val ACTION_START = "com.example.ACTION_START_WAKE_WORD"
        const val ACTION_STOP = "com.example.ACTION_STOP_WAKE_WORD"

        fun hasMicPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_WAKE_ID,
                    "হেল্প মি ব্রো — ওয়েক-ওয়ার্ড লিসেনার",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "ফোরগ্রাউন্ডে স্থানীয়ভাবে Help Me Bro শোনার স্ট্যাটাস ও বন্ধ করার বাটন"
                }
                nm.createNotificationChannel(channel)
            }
        }

        fun start(context: Context) {
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
