package com.example.core.ai

import android.content.Context

enum class AgentLanguage(
    val code: String,
    val displayLabel: String
) {
    BENGALI(code = "bn", displayLabel = "বাংলা"),
    ENGLISH(code = "en", displayLabel = "English");

    companion object {
        fun fromCode(code: String?): AgentLanguage {
            return entries.firstOrNull { it.code == code } ?: BENGALI
        }
    }
}

/**
 * Single-source identity and Step-1 wake configuration for Help Me Bro.
 * Change agent names, trigger phrase, or salutation in this single place.
 */
object AgentIdentityConfig {
    const val DISPLAY_NAME_BN = "হেল্প মি ব্রো"
    const val DISPLAY_NAME_EN = "Help Me Bro"

    // Step-1 wake trigger is strictly English "Help Me Bro"
    const val WAKE_TRIGGER_PHRASE = "Help Me Bro"

    const val SALUTATION_BN = "বস"
    const val SALUTATION_EN = "boss"

    const val NOTIFICATION_LISTENING_TEXT = "এজেন্ট শুনছে"
    const val NOTIFICATION_STOP_ACTION_TEXT = "বন্ধ করুন"
    const val OFFLINE_PACK_MISSING_TEXT = "অফলাইন প্যাক নেই"

    private const val PREFS_NAME = "hmb_step1_identity_prefs"
    private const val KEY_SELECTED_LANGUAGE = "selected_language_code"

    fun wakeResponse(language: AgentLanguage): String = when (language) {
        AgentLanguage.BENGALI -> "হ্যাঁ $SALUTATION_BN, বলুন, কীভাবে সাহায্য করতে পারি?"
        AgentLanguage.ENGLISH -> "Yes $SALUTATION_EN, how can I help?"
    }

    fun listeningHint(language: AgentLanguage): String = when (language) {
        AgentLanguage.BENGALI -> "স্ক্রিন লক থাকলেও শুধু \"$WAKE_TRIGGER_PHRASE\" শুনতে প্রস্তুত (১০০% লোকাল)।"
        AgentLanguage.ENGLISH -> "Listening locally only for \"$WAKE_TRIGGER_PHRASE\" even when screen is locked."
    }

    fun loadSavedLanguage(context: Context): AgentLanguage {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return AgentLanguage.fromCode(prefs.getString(KEY_SELECTED_LANGUAGE, AgentLanguage.BENGALI.code))
    }

    fun saveLanguage(context: Context, language: AgentLanguage) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_SELECTED_LANGUAGE, language.code).apply()
    }
}

/**
 * Strict English-only matcher for Step 1 passive wake-word listening.
 * Never triggers on non-English phrases and ignores anything spoken after the wake phrase.
 */
object StrictLocalWakeWordMatcher {
    private val triggerPatterns = listOf(
        Regex("(?i)\\bhelp\\s*me\\s*bro\\b"),
        Regex("(?i)\\bhelpmebro\\b"),
        Regex("(?i)\\bhelp\\s*me\\s*brother\\b")
    )

    fun matches(transcript: String): Boolean {
        val cleaned = transcript.trim()
        if (cleaned.isEmpty()) return false
        return triggerPatterns.any { it.containsMatchIn(cleaned) }
    }
}
