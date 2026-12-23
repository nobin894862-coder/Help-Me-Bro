package com.example.core.service

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.core.agent.RoutineMacroManager
import com.example.core.overlay.CollaborativeInspectionCoordinator
import com.example.core.overlay.OverlayAgentHub

/**
 * Home Screen Quick-Action Widget providing one-tap access to:
 * Screen Scan, Morning Briefing, Overlay Toggle, and Emergency STOP.
 */
class HelpMeBroWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_help_me_bro).apply {
                setOnClickPendingIntent(R.id.widget_btn_scan, actionPi(context, ACTION_SCAN, 5101))
                setOnClickPendingIntent(R.id.widget_btn_briefing, actionPi(context, ACTION_BRIEFING, 5102))
                setOnClickPendingIntent(R.id.widget_btn_overlay, actionPi(context, ACTION_TOGGLE_OVERLAY, 5103))
                setOnClickPendingIntent(R.id.widget_btn_stop, actionPi(context, ACTION_STOP, 5104))
                val openAppIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                val openAppPi = PendingIntent.getActivity(
                    context,
                    5100,
                    openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                setOnClickPendingIntent(R.id.widget_title, openAppPi)
            }
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    private fun actionPi(context: Context, action: String, rc: Int): PendingIntent {
        val intent = Intent(context, WidgetActionReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context,
            rc,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val ACTION_SCAN = "com.example.widget.ACTION_SCAN"
        const val ACTION_BRIEFING = "com.example.widget.ACTION_BRIEFING"
        const val ACTION_TOGGLE_OVERLAY = "com.example.widget.ACTION_TOGGLE_OVERLAY"
        const val ACTION_STOP = "com.example.widget.ACTION_STOP"
    }
}

class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val appCtx = context.applicationContext
        CollaborativeInspectionCoordinator.init(appCtx)
        when (intent?.action) {
            HelpMeBroWidgetProvider.ACTION_SCAN -> {
                CollaborativeInspectionCoordinator.inspectCurrentScreen()
            }
            HelpMeBroWidgetProvider.ACTION_BRIEFING -> {
                val morning = RoutineMacroManager.builtInMacros.first()
                CollaborativeInspectionCoordinator.runRoutineMacro(appCtx, morning)
            }
            HelpMeBroWidgetProvider.ACTION_TOGGLE_OVERLAY -> {
                if (!Settings.canDrawOverlays(appCtx)) {
                    val launch = Intent(appCtx, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                    appCtx.startActivity(launch)
                } else if (OverlayAgentHub.isOverlayVisible.value) {
                    HelpMeBroOverlayService.hideDashboard(appCtx)
                } else {
                    runCatching { HelpMeBroOverlayService.showDashboard(appCtx) }.onFailure {
                        val launch = Intent(appCtx, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                        runCatching { appCtx.startActivity(launch) }
                    }
                }
            }
            HelpMeBroWidgetProvider.ACTION_STOP -> {
                WakeWordForegroundService.stop(appCtx)
                OverlayAgentHub.stopAllOperations(appCtx)
            }
        }
    }
}
