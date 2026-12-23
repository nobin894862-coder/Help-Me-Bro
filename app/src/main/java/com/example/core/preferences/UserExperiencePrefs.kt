package com.example.core.preferences

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

enum class AppThemeMode(val labelBn: String, val labelEn: String) {
    LIGHT("হালকা (ডিফল্ট)", "Light (Default)"),
    DARK("ডার্ক AMOLED", "Dark AMOLED")
}

enum class AgentVoicePersona(
    val labelBn: String,
    val labelEn: String,
    val promptHintBn: String,
    val promptHintEn: String
) {
    FRIENDLY(
        labelBn = "বন্ধুত্বপূর্ণ",
        labelEn = "Friendly",
        promptHintBn = "উষ্ণ, সহজ ও বন্ধুত্বপূর্ণ ভঙ্গিতে 'বস' সম্বোধন করে সংক্ষিপ্ত উত্তর দাও।",
        promptHintEn = "Respond warmly and helpfully in a friendly tone."
    ),
    CONCISE(
        labelBn = "সংক্ষিপ্ত ও দ্রুত",
        labelEn = "Concise",
        promptHintBn = "কোনো বাড়তি কথা ছাড়া ১টি ছোট বাক্যে সরাসরি মূল তথ্য বলো।",
        promptHintEn = "Respond in one crisp, direct sentence with zero filler."
    ),
    FORMAL(
        labelBn = "প্রফেশনাল",
        labelEn = "Formal",
        promptHintBn = "মার্জিত, নিরপেক্ষ ও প্রফেশনাল ভাষায় স্পষ্ট বিশ্লেষণ দাও।",
        promptHintEn = "Respond in a polished, objective, professional tone."
    )
}

data class ScheduledBriefingConfig(
    val morningEnabled: Boolean = true,
    val morningHour: Int = 8,
    val morningMinute: Int = 0,
    val morningVoiceAlert: Boolean = true,
    val eveningEnabled: Boolean = false,
    val eveningHour: Int = 21,
    val eveningMinute: Int = 0
)

/**
 * Encrypted local store for Appearance (Light/Dark AMOLED), Voice Persona,
 * Haptic Feedback, and Scheduled Briefing configuration.
 */
object UserExperiencePrefs {
    private const val ENCRYPTED_PREFS = "help_me_bro_ux_prefs_vault"
    private const val FALLBACK_PREFS = "help_me_bro_ux_prefs_fallback"

    private const val KEY_THEME = "theme_mode"
    private const val KEY_PERSONA = "voice_persona"
    private const val KEY_HAPTICS = "haptics_enabled"
    private const val KEY_MORNING_ENABLED = "morning_enabled"
    private const val KEY_MORNING_HOUR = "morning_hour"
    private const val KEY_MORNING_MINUTE = "morning_minute"
    private const val KEY_MORNING_VOICE = "morning_voice"
    private const val KEY_EVENING_ENABLED = "evening_enabled"
    private const val KEY_EVENING_HOUR = "evening_hour"
    private const val KEY_EVENING_MINUTE = "evening_minute"

    private val _themeMode = MutableStateFlow(AppThemeMode.LIGHT)
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private val _voicePersona = MutableStateFlow(AgentVoicePersona.FRIENDLY)
    val voicePersona: StateFlow<AgentVoicePersona> = _voicePersona.asStateFlow()

    private val _hapticsEnabled = MutableStateFlow(true)
    val hapticsEnabled: StateFlow<Boolean> = _hapticsEnabled.asStateFlow()

    private val _briefingConfig = MutableStateFlow(ScheduledBriefingConfig())
    val briefingConfig: StateFlow<ScheduledBriefingConfig> = _briefingConfig.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = openPrefs(context.applicationContext)
            _themeMode.value = runCatching {
                AppThemeMode.valueOf(prefs.getString(KEY_THEME, AppThemeMode.LIGHT.name) ?: AppThemeMode.LIGHT.name)
            }.getOrDefault(AppThemeMode.LIGHT)
            _voicePersona.value = runCatching {
                AgentVoicePersona.valueOf(
                    prefs.getString(KEY_PERSONA, AgentVoicePersona.FRIENDLY.name) ?: AgentVoicePersona.FRIENDLY.name
                )
            }.getOrDefault(AgentVoicePersona.FRIENDLY)
            _hapticsEnabled.value = prefs.getBoolean(KEY_HAPTICS, true)
            _briefingConfig.value = ScheduledBriefingConfig(
                morningEnabled = prefs.getBoolean(KEY_MORNING_ENABLED, true),
                morningHour = prefs.getInt(KEY_MORNING_HOUR, 8).coerceIn(0, 23),
                morningMinute = prefs.getInt(KEY_MORNING_MINUTE, 0).coerceIn(0, 59),
                morningVoiceAlert = prefs.getBoolean(KEY_MORNING_VOICE, true),
                eveningEnabled = prefs.getBoolean(KEY_EVENING_ENABLED, false),
                eveningHour = prefs.getInt(KEY_EVENING_HOUR, 21).coerceIn(0, 23),
                eveningMinute = prefs.getInt(KEY_EVENING_MINUTE, 0).coerceIn(0, 59)
            )
            initialized = true
        }
    }

    fun setThemeMode(context: Context, mode: AppThemeMode) {
        _themeMode.value = mode
        openPrefs(context.applicationContext).edit().putString(KEY_THEME, mode.name).apply()
    }

    fun setVoicePersona(context: Context, persona: AgentVoicePersona) {
        _voicePersona.value = persona
        openPrefs(context.applicationContext).edit().putString(KEY_PERSONA, persona.name).apply()
    }

    fun setHapticsEnabled(context: Context, enabled: Boolean) {
        _hapticsEnabled.value = enabled
        openPrefs(context.applicationContext).edit().putBoolean(KEY_HAPTICS, enabled).apply()
    }

    fun updateBriefingConfig(context: Context, config: ScheduledBriefingConfig) {
        val safe = config.copy(
            morningHour = config.morningHour.coerceIn(0, 23),
            morningMinute = config.morningMinute.coerceIn(0, 59),
            eveningHour = config.eveningHour.coerceIn(0, 23),
            eveningMinute = config.eveningMinute.coerceIn(0, 59)
        )
        _briefingConfig.value = safe
        openPrefs(context.applicationContext).edit()
            .putBoolean(KEY_MORNING_ENABLED, safe.morningEnabled)
            .putInt(KEY_MORNING_HOUR, safe.morningHour)
            .putInt(KEY_MORNING_MINUTE, safe.morningMinute)
            .putBoolean(KEY_MORNING_VOICE, safe.morningVoiceAlert)
            .putBoolean(KEY_EVENING_ENABLED, safe.eveningEnabled)
            .putInt(KEY_EVENING_HOUR, safe.eveningHour)
            .putInt(KEY_EVENING_MINUTE, safe.eveningMinute)
            .apply()
    }

    fun personaInstruction(isEn: Boolean): String {
        val p = _voicePersona.value
        return if (isEn) p.promptHintEn else p.promptHintBn
    }

    fun exportToJson(): JSONObject = JSONObject().apply {
        put("theme", _themeMode.value.name)
        put("persona", _voicePersona.value.name)
        put("haptics", _hapticsEnabled.value)
        val b = _briefingConfig.value
        put("morningEnabled", b.morningEnabled)
        put("morningHour", b.morningHour)
        put("morningMinute", b.morningMinute)
        put("morningVoiceAlert", b.morningVoiceAlert)
        put("eveningEnabled", b.eveningEnabled)
        put("eveningHour", b.eveningHour)
        put("eveningMinute", b.eveningMinute)
    }

    fun importFromJson(context: Context, json: JSONObject) {
        runCatching {
            AppThemeMode.valueOf(json.optString("theme", AppThemeMode.LIGHT.name))
        }.getOrNull()?.let { setThemeMode(context, it) }
        runCatching {
            AgentVoicePersona.valueOf(json.optString("persona", AgentVoicePersona.FRIENDLY.name))
        }.getOrNull()?.let { setVoicePersona(context, it) }
        if (json.has("haptics")) {
            setHapticsEnabled(context, json.optBoolean("haptics", true))
        }
        updateBriefingConfig(
            context,
            ScheduledBriefingConfig(
                morningEnabled = json.optBoolean("morningEnabled", true),
                morningHour = json.optInt("morningHour", 8),
                morningMinute = json.optInt("morningMinute", 0),
                morningVoiceAlert = json.optBoolean("morningVoiceAlert", true),
                eveningEnabled = json.optBoolean("eveningEnabled", false),
                eveningHour = json.optInt("eveningHour", 21),
                eveningMinute = json.optInt("eveningMinute", 0)
            )
        )
    }

    private fun openPrefs(appCtx: Context): SharedPreferences = try {
        val masterKey = MasterKey.Builder(appCtx)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appCtx,
            ENCRYPTED_PREFS,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Exception) {
        appCtx.getSharedPreferences(FALLBACK_PREFS, Context.MODE_PRIVATE)
    }
}

/**
 * Tactile haptic feedback controller respecting the user's haptics toggle.
 * Uses subtle short ticks for taps/approvals and a firmer pulse for warnings/STOP.
 */
object AgentHaptics {
    fun tap(context: Context) = vibrate(context, durationMs = 18L, amplitude = 90)
    fun confirm(context: Context) = vibrate(context, durationMs = 30L, amplitude = 160)
    fun alertStop(context: Context) = vibrate(context, durationMs = 65L, amplitude = 230)

    private fun vibrate(context: Context, durationMs: Long, amplitude: Int) {
        if (!UserExperiencePrefs.hapticsEnabled.value) return
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator == null || !vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255)))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
        }
    }
}
