package com.example.core.safety

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.data.local.AgentCorrectionRuleEntity
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicReference

private const val TAG = "EncryptedRuleCache"

/**
 * Zero-latency encrypted local cache for AgentCorrectionRuleEntity items.
 * Keeps active rules immediately readable from memory (<1ms) during multimodal
 * streaming while persisting an AES256-GCM encrypted backup on disk.
 */
object EncryptedRuleCache {

    private const val ENCRYPTED_CACHE_FILE = "help_me_bro_encrypted_rule_cache"
    private const val FALLBACK_CACHE_FILE = "help_me_bro_test_rule_cache"
    private const val KEY_RULES_JSON = "cached_correction_rules_json"

    private val cachedRules = AtomicReference<List<AgentCorrectionRuleEntity>>(emptyList())

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appCtx = context.applicationContext
            val rawJson = openPreferences(appCtx).getString(KEY_RULES_JSON, null)
            if (!rawJson.isNullOrBlank()) {
                cachedRules.set(deserialize(rawJson))
            }
            initialized = true
        }
    }

    fun syncFromRoom(context: Context, rules: List<AgentCorrectionRuleEntity>) {
        val sanitized = rules.map {
            it.copy(
                targetPackage = it.targetPackage.trim(),
                correctionText = SecretRedactor.redact(it.correctionText.trim())
            )
        }
        cachedRules.set(sanitized)
        try {
            openPreferences(context.applicationContext)
                .edit()
                .putString(KEY_RULES_JSON, serialize(sanitized))
                .apply()
        } catch (e: Exception) {
            Log.w(TAG, "Failed writing encrypted rule cache", e)
        }
        initialized = true
    }

    fun getActiveRulesForPackage(targetPackage: String): List<AgentCorrectionRuleEntity> {
        val pkg = targetPackage.trim()
        return cachedRules.get().filter { rule ->
            rule.isEnabled && (rule.targetPackage.isBlank() || rule.targetPackage.equals(pkg, ignoreCase = true))
        }
    }

    fun clearCache(context: Context) {
        cachedRules.set(emptyList())
        try {
            openPreferences(context.applicationContext).edit().remove(KEY_RULES_JSON).apply()
        } catch (_: Exception) {
        }
    }

    private fun serialize(rules: List<AgentCorrectionRuleEntity>): String {
        val arr = JSONArray()
        rules.forEach { rule ->
            arr.put(
                JSONObject()
                    .put("id", rule.id)
                    .put("targetPackage", rule.targetPackage)
                    .put("correctionText", rule.correctionText)
                    .put("isEnabled", rule.isEnabled)
                    .put("createdAt", rule.createdAt)
            )
        }
        return arr.toString()
    }

    private fun deserialize(rawJson: String): List<AgentCorrectionRuleEntity> {
        return try {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val text = SecretRedactor.redact(obj.optString("correctionText", "").trim())
                    if (text.isBlank()) continue
                    add(
                        AgentCorrectionRuleEntity(
                            id = obj.optLong("id", 0L),
                            targetPackage = obj.optString("targetPackage", ""),
                            correctionText = text,
                            isEnabled = obj.optBoolean("isEnabled", true),
                            createdAt = obj.optLong("createdAt", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun openPreferences(appContext: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                ENCRYPTED_CACHE_FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            Log.w(TAG, "EncryptedSharedPreferences unavailable in this environment; using fallback prefs", e)
            appContext.getSharedPreferences(FALLBACK_CACHE_FILE, Context.MODE_PRIVATE)
        }
    }
}
