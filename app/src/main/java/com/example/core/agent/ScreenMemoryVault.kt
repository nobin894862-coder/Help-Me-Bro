package com.example.core.agent

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.core.safety.SecretRedactor
import com.example.core.safety.SensitiveAppGuard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class ScreenMemorySource(val labelBn: String, val labelEn: String) {
    SCREEN("স্ক্রিন", "SCREEN"),
    TRANSLATION("বাংলা অনুবাদ", "TRANSLATED"),
    DOCUMENT("ডকুমেন্ট", "DOCUMENT"),
    CAMERA("ক্যামেরা+স্ক্রিন", "CAMERA+SCREEN")
}

data class ScreenMemoryEntry(
    val id: String,
    val headline: String,
    val summary: String,
    val source: ScreenMemorySource,
    val packageName: String,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Encrypted 7-day rolling Screen Memory Vault ("আগে কী দেখেছিলাম?").
 * - Strictly excludes banking/payment/password apps via SensitiveAppGuard.
 * - Redacts phone numbers, OTPs, PINs, card numbers, and secrets via SecretRedactor.
 * - Automatically prunes any entry older than 7 days.
 */
object ScreenMemoryVault {
    const val RETENTION_MS = 7L * 24L * 60L * 60L * 1000L
    private const val MAX_ENTRIES = 40
    private const val ENCRYPTED_PREFS = "help_me_bro_screen_memory_vault"
    private const val FALLBACK_PREFS = "help_me_bro_screen_memory_fallback"
    private const val KEY_MEMORIES = "screen_memories_json"

    private val _entries = MutableStateFlow<List<ScreenMemoryEntry>>(emptyList())
    val entries: StateFlow<List<ScreenMemoryEntry>> = _entries.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val raw = openPrefs(context.applicationContext).getString(KEY_MEMORIES, null)
            val parsed = if (!raw.isNullOrBlank()) deserialize(raw) else emptyList()
            val pruned = pruneOld(parsed, System.currentTimeMillis())
            _entries.value = pruned
            if (pruned.size != parsed.size) {
                persist(context, pruned)
            }
            initialized = true
        }
    }

    fun record(
        context: Context?,
        headline: String,
        summary: String,
        source: ScreenMemorySource,
        packageName: String = "",
        timestampMs: Long = System.currentTimeMillis()
    ): ScreenMemoryEntry? {
        if (packageName.isNotBlank() && SensitiveAppGuard.isSensitivePackage(packageName)) {
            return null
        }
        val safeHeadline = SecretRedactor.redact(headline.trim()).take(80)
        val safeSummary = SecretRedactor.redact(summary.trim()).take(240)
        if (safeHeadline.isBlank() && safeSummary.isBlank()) return null

        val entry = ScreenMemoryEntry(
            id = "mem_${timestampMs}_${_entries.value.size}",
            headline = safeHeadline.ifBlank { source.labelBn },
            summary = safeSummary,
            source = source,
            packageName = packageName.trim(),
            timestampMs = timestampMs
        )
        val updated = pruneOld(listOf(entry) + _entries.value, System.currentTimeMillis()).take(MAX_ENTRIES)
        _entries.value = updated
        if (context != null) persist(context, updated)
        return entry
    }

    fun pruneExpired(context: Context? = null, nowMs: Long = System.currentTimeMillis()): Int {
        val before = _entries.value
        val after = pruneOld(before, nowMs)
        _entries.value = after
        if (context != null && after.size != before.size) {
            persist(context, after)
        }
        return before.size - after.size
    }

    fun search(query: String): List<ScreenMemoryEntry> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) return _entries.value
        return _entries.value.filter { e ->
            e.headline.lowercase(Locale.ROOT).contains(q) ||
                e.summary.lowercase(Locale.ROOT).contains(q) ||
                e.packageName.lowercase(Locale.ROOT).contains(q) ||
                e.source.labelBn.lowercase(Locale.ROOT).contains(q) ||
                e.source.labelEn.lowercase(Locale.ROOT).contains(q)
        }
    }

    fun deleteEntry(context: Context, id: String) {
        val updated = _entries.value.filterNot { it.id == id }
        _entries.value = updated
        persist(context, updated)
    }

    fun clearAll(context: Context) {
        _entries.value = emptyList()
        runCatching {
            openPrefs(context.applicationContext).edit().remove(KEY_MEMORIES).apply()
        }
    }

    fun exportJson(): JSONArray = serializeArray(_entries.value)

    fun importJson(context: Context, array: JSONArray): Int {
        init(context)
        val incoming = pruneOld(deserialize(array.toString()), System.currentTimeMillis())
        if (incoming.isEmpty()) return 0
        val existingIds = _entries.value.map { it.id }.toMutableSet()
        val toAdd = incoming.filter { entry ->
            !SensitiveAppGuard.isSensitivePackage(entry.packageName) && existingIds.add(entry.id)
        }
        val merged = (_entries.value + toAdd)
            .sortedByDescending { it.timestampMs }
            .take(MAX_ENTRIES)
        _entries.value = merged
        persist(context, merged)
        return toAdd.size
    }

    private fun pruneOld(list: List<ScreenMemoryEntry>, nowMs: Long): List<ScreenMemoryEntry> {
        val cutoff = nowMs - RETENTION_MS
        return list.filter { it.timestampMs >= cutoff && !SensitiveAppGuard.isSensitivePackage(it.packageName) }
    }

    private fun persist(context: Context, list: List<ScreenMemoryEntry>) {
        runCatching {
            openPrefs(context.applicationContext)
                .edit()
                .putString(KEY_MEMORIES, serializeArray(list).toString())
                .apply()
        }
    }

    private fun serializeArray(list: List<ScreenMemoryEntry>): JSONArray {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("headline", e.headline)
                    .put("summary", e.summary)
                    .put("source", e.source.name)
                    .put("pkg", e.packageName)
                    .put("ts", e.timestampMs)
            )
        }
        return arr
    }

    private fun deserialize(raw: String): List<ScreenMemoryEntry> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val pkg = o.optString("pkg")
                if (pkg.isNotBlank() && SensitiveAppGuard.isSensitivePackage(pkg)) continue
                val src = runCatching {
                    ScreenMemorySource.valueOf(o.optString("source", ScreenMemorySource.SCREEN.name))
                }.getOrDefault(ScreenMemorySource.SCREEN)
                val headline = SecretRedactor.redact(o.optString("headline").trim())
                val summary = SecretRedactor.redact(o.optString("summary").trim())
                if (headline.isBlank() && summary.isBlank()) continue
                add(
                    ScreenMemoryEntry(
                        id = o.optString("id", "mem_$i"),
                        headline = headline,
                        summary = summary,
                        source = src,
                        packageName = pkg,
                        timestampMs = o.optLong("ts", System.currentTimeMillis())
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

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
