package com.example.core.safety

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "ApiKeySecureVault"

/**
 * Stores the user-configurable Gemini API key securely using Android Keystore +
 * EncryptedSharedPreferences (fallback for JVM/Robolectric unit tests only when Keystore is unavailable).
 * Never hardcodes API keys or exposes raw secrets in logs/UI previews.
 */
object ApiKeySecureVault {

    private const val ENCRYPTED_PREFS_FILE = "help_me_bro_secure_api_vault"
    private const val FALLBACK_TEST_PREFS_FILE = "help_me_bro_test_api_vault"
    private const val KEY_GEMINI_API_KEY = "user_gemini_api_key"

    private val _hasConfiguredKey = MutableStateFlow(false)
    val hasConfiguredKey: StateFlow<Boolean> = _hasConfiguredKey.asStateFlow()

    private val _maskedKeyPreview = MutableStateFlow("")
    val maskedKeyPreview: StateFlow<String> = _maskedKeyPreview.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val existing = getGeminiApiKey(context)
            _hasConfiguredKey.value = !existing.isNullOrBlank()
            _maskedKeyPreview.value = maskKey(existing.orEmpty())
            initialized = true
        }
    }

    fun getGeminiApiKey(context: Context): String? {
        val prefs = openPreferences(context.applicationContext)
        val value = prefs.getString(KEY_GEMINI_API_KEY, null)?.trim()
        return value?.takeIf { it.isNotEmpty() }
    }

    fun saveGeminiApiKey(context: Context, rawKey: String) {
        val cleaned = rawKey.trim()
        val prefs = openPreferences(context.applicationContext)
        if (cleaned.isEmpty()) {
            prefs.edit().remove(KEY_GEMINI_API_KEY).apply()
            _hasConfiguredKey.value = false
            _maskedKeyPreview.value = ""
        } else {
            prefs.edit().putString(KEY_GEMINI_API_KEY, cleaned).apply()
            _hasConfiguredKey.value = true
            _maskedKeyPreview.value = maskKey(cleaned)
        }
        initialized = true
    }

    fun clearGeminiApiKey(context: Context) {
        val prefs = openPreferences(context.applicationContext)
        prefs.edit().remove(KEY_GEMINI_API_KEY).apply()
        _hasConfiguredKey.value = false
        _maskedKeyPreview.value = ""
        initialized = true
    }

    fun refreshState(context: Context) {
        val existing = getGeminiApiKey(context)
        _hasConfiguredKey.value = !existing.isNullOrBlank()
        _maskedKeyPreview.value = maskKey(existing.orEmpty())
    }

    internal fun maskKey(key: String): String {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.length <= 8) return "••••••••"
        return "${trimmed.take(4)}••••••••${trimmed.takeLast(4)}"
    }

    private fun openPreferences(appContext: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                ENCRYPTED_PREFS_FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            Log.w(TAG, "EncryptedSharedPreferences unavailable in this environment; using fallback prefs", e)
            appContext.getSharedPreferences(FALLBACK_TEST_PREFS_FILE, Context.MODE_PRIVATE)
        }
    }
}
