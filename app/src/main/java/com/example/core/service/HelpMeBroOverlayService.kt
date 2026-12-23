package com.example.core.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.MainActivity
import com.example.R
import com.example.core.ai.AgentLanguage
import com.example.core.ai.WakeWordStateHolder
import com.example.core.overlay.CollaborativeInspectionCoordinator
import com.example.core.overlay.OverlayAgentHub
import com.example.ui.components.OverlayDashboardCard
import com.example.ui.theme.HelpMeBroTheme

private class OverlayLifecycleOwner :
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun performRestore(savedState: Bundle? = null) {
        savedStateController.performRestore(savedState)
    }

    fun handleLifecycleEvent(event: Lifecycle.Event) {
        lifecycleRegistry.handleLifecycleEvent(event)
    }

    fun destroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}

/**
 * Long-running Foreground Service that renders the ComposeView Visual Dashboard
 * over other apps using WindowManager.
 *
 * - Notification while active: "Help Me Bro Listening"
 * - Window Params: MATCH_PARENT, WRAP_CONTENT, TYPE_APPLICATION_OVERLAY, FLAG_NOT_FOCUSABLE (toggled off only when editing quick correction input)
 * - Emergency Stop calls OverlayAgentHub.stopAllOperations() which cancels subAgentScope & activeInspectionJob,
 *   stops audioRecorder/TTS, safely removes the overlay view, and updates the notification to
 *   "SYSTEM STOPPED BY SAFETY OVERRIDE".
 */
class HelpMeBroOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayComposeView: ComposeView? = null
    private var overlayLayoutParams: WindowManager.LayoutParams? = null
    private var overlayLifecycleOwner: OverlayLifecycleOwner? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel(this)
        CollaborativeInspectionCoordinator.init(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        OverlayAgentHub.onSetOverlayFocusable = { focusable ->
            setOverlayFocusable(focusable)
        }
        OverlayAgentHub.onRemoveOverlayAndNotifyOverride = {
            removeOverlaySafely()
            showSafetyOverrideNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_DETACH)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(false)
            }
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_ALL -> {
                OverlayAgentHub.stopAllOperations(applicationContext)
                return START_NOT_STICKY
            }
            ACTION_HIDE_OVERLAY -> {
                removeOverlaySafely()
                OverlayAgentHub.setOverlayVisible(false)
                return START_NOT_STICKY
            }
            ACTION_INSPECT_SCREEN_NOW -> {
                CollaborativeInspectionCoordinator.inspectCurrentScreen()
                return START_NOT_STICKY
            }
            ACTION_SHOW_OVERLAY, ACTION_START_LISTENING -> {
                val notif = buildNotification("Help Me Bro Listening", ongoing = true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(
                        NOTIF_ID_OVERLAY,
                        notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    )
                } else {
                    startForeground(NOTIF_ID_OVERLAY, notif)
                }
                OverlayAgentHub.setServiceRunning(true)

                if (Settings.canDrawOverlays(this)) {
                    attachComposeOverlayIfNeeded()
                    OverlayAgentHub.setOverlayVisible(true)
                    OverlayAgentHub.addThought("ভিজ্যুয়াল ওভারলে ড্যাশবোর্ড চালু হয়েছে।")
                } else {
                    OverlayAgentHub.addThought("ওভারলে অনুমতি না থাকায় ইন-অ্যাপ মোডে চলছে।")
                }
                return START_NOT_STICKY
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    private fun attachComposeOverlayIfNeeded() {
        if (overlayComposeView != null) return

        val owner = OverlayLifecycleOwner().apply {
            performRestore(null)
            handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            handleLifecycleEvent(Lifecycle.Event.ON_START)
            handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        overlayLifecycleOwner = owner

        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                HelpMeBroTheme {
                    val status by OverlayAgentHub.agentStatus.collectAsStateWithLifecycle()
                    val subAgents by OverlayAgentHub.subAgents.collectAsStateWithLifecycle()
                    val thoughts by OverlayAgentHub.thoughtLogs.collectAsStateWithLifecycle()
                    val latestFinding by OverlayAgentHub.latestFinding.collectAsStateWithLifecycle()
                    val isPaused by OverlayAgentHub.isPausedByUser.collectAsStateWithLifecycle()
                    val isListeningForCorrection by OverlayAgentHub.isListeningForCorrection.collectAsStateWithLifecycle()
                    val savedCorrections by OverlayAgentHub.savedCorrections.collectAsStateWithLifecycle()
                    val isEn = WakeWordStateHolder.uiState.collectAsStateWithLifecycle().value.selectedLanguage == AgentLanguage.ENGLISH

                    OverlayDashboardCard(
                        status = status,
                        subAgents = subAgents,
                        thoughtLogs = thoughts,
                        latestFinding = latestFinding,
                        isPaused = isPaused,
                        isListeningForCorrection = isListeningForCorrection,
                        savedRulesCount = savedCorrections.count { it.isEnabled },
                        onInspectNow = {
                            CollaborativeInspectionCoordinator.inspectCurrentScreen()
                        },
                        onPauseWork = {
                            OverlayAgentHub.interruptCurrentWork(
                                if (isEn) "Paused by user" else "ব্যবহারকারীর বিরতি"
                            )
                        },
                        onResumeWork = {
                            OverlayAgentHub.resumeWorkAndScan()
                        },
                        onVoiceInterrupt = {
                            CollaborativeInspectionCoordinator.triggerVoiceInterruption(applicationContext)
                        },
                        onCorrectionFieldFocusChanged = { focused ->
                            setOverlayFocusable(focused)
                        },
                        onSubmitCorrection = { text ->
                            CollaborativeInspectionCoordinator.applyCorrectionAndReEvaluate(
                                rawCorrection = text,
                                targetPackage = latestFinding?.targetPackage.orEmpty()
                            )
                        },
                        onMinimizeOverlay = {
                            setOverlayFocusable(false)
                            removeOverlaySafely()
                            OverlayAgentHub.setOverlayVisible(false)
                        },
                        onEmergencyStop = {
                            OverlayAgentHub.stopAllOperations(applicationContext)
                        }
                    )
                }
            }
        }

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 48
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        try {
            windowManager?.addView(composeView, params)
            overlayComposeView = composeView
            overlayLayoutParams = params
        } catch (_: Exception) {
            owner.destroy()
            overlayLifecycleOwner = null
            overlayLayoutParams = null
        }
    }

    private fun setOverlayFocusable(focusable: Boolean) {
        val view = overlayComposeView ?: return
        val params = overlayLayoutParams ?: return
        val newFlags = if (focusable) {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        if (newFlags != params.flags) {
            params.flags = newFlags
            try {
                windowManager?.updateViewLayout(view, params)
            } catch (_: Exception) {
            }
        }
    }

    private fun removeOverlaySafely() {
        val view = overlayComposeView
        overlayComposeView = null
        overlayLayoutParams = null
        if (view != null) {
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
            }
        }
        overlayLifecycleOwner?.destroy()
        overlayLifecycleOwner = null
    }

    private fun showSafetyOverrideNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(
            NOTIF_ID_OVERLAY,
            buildNotification("SYSTEM STOPPED BY SAFETY OVERRIDE", ongoing = false)
        )
    }

    private fun buildNotification(contentText: String, ongoing: Boolean): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            30,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, HelpMeBroOverlayService::class.java).apply {
            action = ACTION_STOP_ALL
        }
        val stopPending = PendingIntent.getService(
            this,
            31,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_OVERLAY_ID)
            .setSmallIcon(R.drawable.ic_help_me_bro_icon)
            .setContentTitle("Help Me Bro")
            .setContentText(contentText)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openPending)

        if (ongoing) {
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "STOP",
                stopPending
            )
        }
        return builder.build()
    }

    override fun onDestroy() {
        removeOverlaySafely()
        OverlayAgentHub.onSetOverlayFocusable = null
        OverlayAgentHub.onRemoveOverlayAndNotifyOverride = null
        OverlayAgentHub.setOverlayVisible(false)
        OverlayAgentHub.setServiceRunning(false)
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_OVERLAY_ID = "hmb_overlay_dashboard_channel"
        private const val NOTIF_ID_OVERLAY = 2002

        const val ACTION_START_LISTENING = "com.example.ACTION_OVERLAY_START_LISTENING"
        const val ACTION_SHOW_OVERLAY = "com.example.ACTION_SHOW_COMPOSE_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "com.example.ACTION_HIDE_COMPOSE_OVERLAY"
        const val ACTION_INSPECT_SCREEN_NOW = "com.example.ACTION_OVERLAY_INSPECT_NOW"
        const val ACTION_STOP_ALL = "com.example.ACTION_OVERLAY_STOP_ALL"

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_OVERLAY_ID,
                    "Help Me Bro Overlay Dashboard",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Visual Dashboard & Emergency Kill-Switch overlay controls"
                }
                nm.createNotificationChannel(channel)
            }
        }

        fun showDashboard(context: Context) {
            ensureNotificationChannel(context)
            val intent = Intent(context, HelpMeBroOverlayService::class.java).apply {
                action = ACTION_SHOW_OVERLAY
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun hideDashboard(context: Context) {
            val intent = Intent(context, HelpMeBroOverlayService::class.java).apply {
                action = ACTION_HIDE_OVERLAY
            }
            context.startService(intent)
        }

        fun triggerSafetyStop(context: Context) {
            OverlayAgentHub.stopAllOperations(context)
        }
    }
}
