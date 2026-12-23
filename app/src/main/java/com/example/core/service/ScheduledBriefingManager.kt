package com.example.core.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.core.overlay.CollaborativeInspectionCoordinator
import com.example.core.preferences.UserExperiencePrefs
import com.example.data.local.HelpMeBroDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Schedules daily Morning Briefing (default 8:00 AM with notification + voice alert)
 * and optional Evening Check using Play-compliant inexact alarms (no exact-alarm permission).
 */
object ScheduledBriefingScheduler {
    const val ACTION_MORNING_BRIEFING = "com.example.ACTION_SCHEDULED_MORNING_BRIEFING"
    const val ACTION_EVENING_CHECK = "com.example.ACTION_SCHEDULED_EVENING_CHECK"
    private const val RC_MORNING = 4101
    private const val RC_EVENING = 4102

    fun syncSchedules(context: Context) {
        val appCtx = context.applicationContext
        UserExperiencePrefs.init(appCtx)
        val cfg = UserExperiencePrefs.briefingConfig.value

        if (cfg.morningEnabled) {
            scheduleAt(appCtx, ACTION_MORNING_BRIEFING, RC_MORNING, cfg.morningHour, cfg.morningMinute)
        } else {
            cancel(appCtx, ACTION_MORNING_BRIEFING, RC_MORNING)
        }

        if (cfg.eveningEnabled) {
            scheduleAt(appCtx, ACTION_EVENING_CHECK, RC_EVENING, cfg.eveningHour, cfg.eveningMinute)
        } else {
            cancel(appCtx, ACTION_EVENING_CHECK, RC_EVENING)
        }
    }

    private fun scheduleAt(context: Context, action: String, requestCode: Int, hour: Int, minute: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ScheduledBriefingReceiver::class.java).setAction(action)
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        runCatching {
            am.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                cal.timeInMillis,
                AlarmManager.INTERVAL_DAY,
                pi
            )
        }
    }

    private fun cancel(context: Context, action: String, requestCode: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ScheduledBriefingReceiver::class.java).setAction(action)
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching { am.cancel(pi) }
    }
}

class ScheduledBriefingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val isMorning = intent?.action != ScheduledBriefingScheduler.ACTION_EVENING_CHECK
        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        UserExperiencePrefs.init(appCtx)
        val voiceAlert = isMorning && UserExperiencePrefs.briefingConfig.value.morningVoiceAlert

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = HelpMeBroDatabase.getInstance(appCtx)
                val tasks = runCatching { db.assistantDao().observeDailyTasks().first() }.getOrDefault(emptyList())
                val expenses = runCatching { db.toolsDao().observeExpenses().first() }.getOrDefault(emptyList())
                val memos = runCatching { db.toolsDao().observeVoiceMemos().first() }.getOrDefault(emptyList())
                val pendingTasks = tasks.count { !it.isCompleted }
                val totalExpense = expenses.sumOf { it.amount }.toInt()

                val title = if (isMorning) {
                    "Help Me Bro — সকালের ব্রিফিং প্রস্তুত"
                } else {
                    "Help Me Bro — সন্ধ্যার হিসাব ও সারাংশ"
                }
                val summary = "বাকি কাজ: $pendingTasks টি | মোট খরচ: ৳$totalExpense | ভয়েস নোট: ${memos.size} টি।"
                AgentForegroundService.sendHeartbeatNotification(
                    context = appCtx,
                    title = title,
                    message = summary
                )
                if (voiceAlert) {
                    val spoken = "শুভ সকাল বস। আপনার $pendingTasks টি কাজ বাকি আছে, মোট খরচ $totalExpense টাকা এবং ${memos.size} টি ভয়েস নোট সংরক্ষিত আছে।"
                    CollaborativeInspectionCoordinator.speakBriefingNotificationText(appCtx, spoken)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
