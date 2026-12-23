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
import android.os.Handler
import android.os.IBinder
import android.os.Looper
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
import com.example.ui.components.OverlayZoneMarkersLayer
import com.example.ui.components.SpringExpandableOverlayContainer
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
 * Long-running Foreground Service rendering the Spring-Animated Floating Command Orb
 * over other apps using WindowManager.
 *
 * - Collapsed State: Compact pulsing Command Orb + quick STOP pill (WRAP_CONTENT, non-blocking).
 * - Expanded State: Full Live Findings Card, PAUSE, Mic Interrupt, Quick Correction Box, & Emergency Stop.
 * - Emergency Stop calls OverlayAgentHub.stopAllOperations() which wipes findings, cancels active jobs,
 *   stops audio/TTS, removes the overlay view, and updates notification to "SYSTEM STOPPED BY SAFETY OVERRIDE".
 */
class HelpMeBroOverlayService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlayComposeView: ComposeView? = null
    private var overlayLayoutParams: WindowManager.LayoutParams? = null
    private var zoneMarkersView: ComposeView? = null
    private var zoneLayoutParams: WindowManager.LayoutParams? = null
    private var overlayLifecycleOwner: OverlayLifecycleOwner? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel(this)
        CollaborativeInspectionCoordinator.init(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        OverlayAgentHub.onSetOverlayFocusable = { focusable ->
            mainHandler.post { setOverlayFocusable(focusable) }
        }
        OverlayAgentHub.onSetOverlayExpanded = { expanded ->
            mainHandler.post { updateOverlayWindowBounds(expanded) }
        }
        OverlayAgentHub.onUpdateZoneOverlayWindow = { zones, visible ->
            mainHandler.post {
                if (visible && zones.isNotEmpty() && Settings.canDrawOverlays(this)) {
                    attachZoneMarkersOverlayIfNeeded()
                } else {
                    removeZoneMarkersOverlaySafely()
                }
            }
        }
        OverlayAgentHub.onOpenDualCameraScreen = {
            mainHandler.post {
                val launchIntent = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(MainActivity.EXTRA_OPEN_DUAL_CAMERA, true)
                }
                startActivity(launchIntent)
            }
        }
        OverlayAgentHub.onRemoveOverlayAndNotifyOverride = {
            mainHandler.post {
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
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_ALL -> {
                OverlayAgentHub.stopAllOperations(applicationContext)
                return START_NOT_STICKY
            }
            ACTION_HIDE_OVERLAY -> {
                removeOverlaySafely()
                OverlayAgentHub.setOverlayExpanded(false)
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
                    OverlayAgentHub.setOverlayExpanded(false)
                    attachComposeOverlayIfNeeded()
                    OverlayAgentHub.setOverlayVisible(true)
                    OverlayAgentHub.addThought("ফ্লোটিং কমান্ড অরব চালু হয়েছে — বিস্তারিত দেখতে ট্যাপ করুন।")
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
                    val isExpanded by OverlayAgentHub.isOverlayExpanded.collectAsStateWithLifecycle()
                    val status by OverlayAgentHub.agentStatus.collectAsStateWithLifecycle()
                    val isSensitiveBlocked by OverlayAgentHub.isSensitiveAppBlocked.collectAsStateWithLifecycle()
                    val blockedPkg by OverlayAgentHub.blockedPackageName.collectAsStateWithLifecycle()
                    val subAgents by OverlayAgentHub.subAgents.collectAsStateWithLifecycle()
                    val thoughts by OverlayAgentHub.thoughtLogs.collectAsStateWithLifecycle()
                    val latestFinding by OverlayAgentHub.latestFinding.collectAsStateWithLifecycle()
                    val isPaused by OverlayAgentHub.isPausedByUser.collectAsStateWithLifecycle()
                    val isListeningForCorrection by OverlayAgentHub.isListeningForCorrection.collectAsStateWithLifecycle()
                    val savedCorrections by OverlayAgentHub.savedCorrections.collectAsStateWithLifecycle()
                    val detectedZones by OverlayAgentHub.detectedZones.collectAsStateWithLifecycle()
                    val showZoneMarkers by OverlayAgentHub.showZoneMarkers.collectAsStateWithLifecycle()
                    val autoBargeInEnabled by OverlayAgentHub.autoBargeInEnabled.collectAsStateWithLifecycle()
                    val isEn = WakeWordStateHolder.uiState.collectAsStateWithLifecycle().value.selectedLanguage == AgentLanguage.ENGLISH

                    SpringExpandableOverlayContainer(
                        isExpanded = isExpanded,
                        status = status,
                        isSensitiveAppBlocked = isSensitiveBlocked,
                        blockedPackageName = blockedPkg,
                        subAgents = subAgents,
                        thoughtLogs = thoughts,
                        latestFinding = latestFinding,
                        isPaused = isPaused,
                        isListeningForCorrection = isListeningForCorrection,
                        savedRulesCount = savedCorrections.count { it.isEnabled },
                        zonesCount = detectedZones.size,
                        showZoneMarkers = showZoneMarkers,
                        autoBargeInEnabled = autoBargeInEnabled,
                        onToggleZoneMarkers = { show ->
                            OverlayAgentHub.setShowZoneMarkers(show)
                        },
                        onToggleAutoBargeIn = { enabled ->
                            OverlayAgentHub.setAutoBargeInEnabled(enabled)
                            CollaborativeInspectionCoordinator.syncAutoBargeInFlag(enabled)
                        },
                        onOpenDualCamera = {
                            OverlayAgentHub.setOverlayExpanded(false)
                            OverlayAgentHub.onOpenDualCameraScreen?.invoke()
                        },
                        onExpand = {
                            OverlayAgentHub.setOverlayExpanded(true)
                        },
                        onCollapseToOrb = {
                            setOverlayFocusable(false)
                            OverlayAgentHub.setOverlayExpanded(false)
                        },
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
                            CollaborativeInspectionCoordinator.handleUserCommandOrCorrection(
                                rawText = text,
                                targetPackage = latestFinding?.targetPackage.orEmpty()
                            )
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

        val initialExpanded = OverlayAgentHub.isOverlayExpanded.value
        val params = WindowManager.LayoutParams(
            if (initialExpanded) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = if (initialExpanded) (Gravity.TOP or Gravity.CENTER_HORIZONTAL) else (Gravity.TOP or Gravity.END)
            x = if (initialExpanded) 0 else 16
            y = if (initialExpanded) 48 else 88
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

    private fun updateOverlayWindowBounds(expanded: Boolean) {
        val view = overlayComposeView ?: return
        val params = overlayLayoutParams ?: return
        params.width = if (expanded) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT
        params.gravity = if (expanded) (Gravity.TOP or Gravity.CENTER_HORIZONTAL) else (Gravity.TOP or Gravity.END)
        params.x = if (expanded) 0 else 16
        params.y = if (expanded) 48 else 88
        try {
            windowManager?.updateViewLayout(view, params)
        } catch (_: Exception) {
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

    private fun attachZoneMarkersOverlayIfNeeded() {
        if (zoneMarkersView != null) return
        val owner = overlayLifecycleOwner ?: return

        val zView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                HelpMeBroTheme {
                    val zones by OverlayAgentHub.detectedZones.collectAsStateWithLifecycle()
                    val show by OverlayAgentHub.showZoneMarkers.collectAsStateWithLifecycle()
                    val blocked by OverlayAgentHub.isSensitiveAppBlocked.collectAsStateWithLifecycle()
                    if (show && !blocked && zones.isNotEmpty()) {
                        OverlayZoneMarkersLayer(zones = zones)
                    }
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
            WindowManager.LayoutParams.MATCH_PARENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        try {
            windowManager?.addView(zView, params)
            zoneMarkersView = zView
            zoneLayoutParams = params
        } catch (_: Exception) {
            zoneMarkersView = null
            zoneLayoutParams = null
        }
    }

    private fun removeZoneMarkersOverlaySafely() {
        val zView = zoneMarkersView
        zoneMarkersView = null
        zoneLayoutParams = null
        if (zView != null) {
            try {
                windowManager?.removeView(zView)
            } catch (_: Exception) {
            }
        }
    }

    private fun removeOverlaySafely() {
        removeZoneMarkersOverlaySafely()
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
        OverlayAgentHub.onSetOverlayExpanded = null
        OverlayAgentHub.onUpdateZoneOverlayWindow = null
        OverlayAgentHub.onOpenDualCameraScreen = null
        OverlayAgentHub.onRemoveOverlayAndNotifyOverride = null
        OverlayAgentHub.setOverlayExpanded(false)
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
            runCatching { context.startService(intent) }
        }

        fun triggerSafetyStop(context: Context) {
            OverlayAgentHub.stopAllOperations(context)
        }
    }
}
