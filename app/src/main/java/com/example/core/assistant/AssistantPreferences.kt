package com.example.core.assistant

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar

data class AssistantConfig(
    val isAssistantKilled: Boolean = false,
    val readOnlyMode: Boolean = true, // Step 2 safe default: classify & log only, zero auto-replies
    val enabledApps: Map<String, Boolean> = MonitoredApp.entries.associate { it.key to true },
    val autoReplyGreenApps: Set<String> = emptySet(), // Step 3 opt-in per app, trusted contacts only
    val sleepModeEnabled: Boolean = true,
    val sleepStartHour: Int = 23,
    val sleepEndHour: Int = 7,
    val useBanglishStyle: Boolean = false,
    val shortReplyStyle: Boolean = true,
    val honestDirectTone: Boolean = true,
    val cloudAiNoticeAcknowledged: Boolean = false
) {
    fun isAppEnabled(appKey: String): Boolean = enabledApps[appKey] ?: true

    fun canAutoReplyGreen(appKey: String, currentHourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): Boolean {
        if (isAssistantKilled || readOnlyMode) return false
        if (!isAppEnabled(appKey)) return false
        if (sleepModeEnabled && isInsideSleepHours(currentHourOfDay)) return false
        return appKey in autoReplyGreenApps
    }

    fun isInsideSleepHours(hourOfDay: Int): Boolean {
        if (!sleepModeEnabled) return false
        val h = hourOfDay.coerceIn(0, 23)
        return if (sleepStartHour == sleepEndHour) {
            false
        } else if (sleepStartHour > sleepEndHour) {
            // Wraps past midnight (e.g., 23 -> 7)
            h >= sleepStartHour || h < sleepEndHour
        } else {
            h in sleepStartHour until sleepEndHour
        }
    }
}

object AssistantPreferences {
    private const val PREFS_NAME = "help_me_bro_assistant_prefs"
    private const val KEY_KILLED = "is_assistant_killed"
    private const val KEY_READ_ONLY = "read_only_mode"
    private const val KEY_AUTO_GREEN_APPS = "auto_reply_green_apps"
    private const val KEY_SLEEP_ENABLED = "sleep_mode_enabled"
    private const val KEY_SLEEP_START = "sleep_start_hour"
    private const val KEY_SLEEP_END = "sleep_end_hour"
    private const val KEY_BANGLISH = "use_banglish_style"
    private const val KEY_SHORT_STYLE = "short_reply_style"
    private const val KEY_HONEST_TONE = "honest_direct_tone"
    private const val KEY_CLOUD_NOTICE_ACK = "cloud_ai_notice_ack"
    private const val PREFIX_APP_ENABLED = "app_enabled_"

    private val _configFlow = MutableStateFlow(AssistantConfig())
    @Volatile
    private var loaded = false

    fun observe(context: Context): StateFlow<AssistantConfig> {
        ensureLoaded(context)
        return _configFlow.asStateFlow()
    }

    fun current(context: Context): AssistantConfig {
        ensureLoaded(context)
        return _configFlow.value
    }

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val enabledApps = MonitoredApp.entries.associate { app ->
                app.key to prefs.getBoolean("$PREFIX_APP_ENABLED${app.key}", true)
            }
            val greenSet = prefs.getStringSet(KEY_AUTO_GREEN_APPS, emptySet())?.toSet() ?: emptySet()
            _configFlow.value = AssistantConfig(
                isAssistantKilled = prefs.getBoolean(KEY_KILLED, false),
                readOnlyMode = prefs.getBoolean(KEY_READ_ONLY, true),
                enabledApps = enabledApps,
                autoReplyGreenApps = greenSet,
                sleepModeEnabled = prefs.getBoolean(KEY_SLEEP_ENABLED, true),
                sleepStartHour = prefs.getInt(KEY_SLEEP_START, 23).coerceIn(0, 23),
                sleepEndHour = prefs.getInt(KEY_SLEEP_END, 7).coerceIn(0, 23),
                useBanglishStyle = prefs.getBoolean(KEY_BANGLISH, false),
                shortReplyStyle = prefs.getBoolean(KEY_SHORT_STYLE, true),
                honestDirectTone = prefs.getBoolean(KEY_HONEST_TONE, true),
                cloudAiNoticeAcknowledged = prefs.getBoolean(KEY_CLOUD_NOTICE_ACK, false)
            )
            loaded = true
        }
    }

    fun update(context: Context, transform: (AssistantConfig) -> AssistantConfig) {
        ensureLoaded(context)
        val next = transform(_configFlow.value)
        _configFlow.value = next
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            putBoolean(KEY_KILLED, next.isAssistantKilled)
            putBoolean(KEY_READ_ONLY, next.readOnlyMode)
            putStringSet(KEY_AUTO_GREEN_APPS, next.autoReplyGreenApps)
            putBoolean(KEY_SLEEP_ENABLED, next.sleepModeEnabled)
            putInt(KEY_SLEEP_START, next.sleepStartHour.coerceIn(0, 23))
            putInt(KEY_SLEEP_END, next.sleepEndHour.coerceIn(0, 23))
            putBoolean(KEY_BANGLISH, next.useBanglishStyle)
            putBoolean(KEY_SHORT_STYLE, next.shortReplyStyle)
            putBoolean(KEY_HONEST_TONE, next.honestDirectTone)
            putBoolean(KEY_CLOUD_NOTICE_ACK, next.cloudAiNoticeAcknowledged)
            MonitoredApp.entries.forEach { app ->
                putBoolean("$PREFIX_APP_ENABLED${app.key}", next.enabledApps[app.key] ?: true)
            }
            apply()
        }
    }
}
