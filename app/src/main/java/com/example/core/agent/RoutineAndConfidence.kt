package com.example.core.agent

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.core.safety.SecretRedactor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class RoutineMacro(
    val id: String,
    val titleBn: String,
    val titleEn: String,
    val triggerPhrase: String,
    val commandSequence: String,
    val isBuiltIn: Boolean = false,
    val steps: List<String> = emptyList()
) {
    /**
     * Returns ordered executable steps (1..5). Supports both legacy single-command
     * macros and multi-step chain workflows seamlessly.
     */
    fun resolvedSteps(): List<String> {
        val cleanSteps = steps.map { it.trim() }.filter { it.isNotBlank() }.take(5)
        return if (cleanSteps.isNotEmpty()) cleanSteps else listOf(commandSequence.trim()).filter { it.isNotBlank() }
    }
}

enum class ActionConfidenceOutcome(val labelBn: String, val labelEn: String) {
    SUCCESS("সফল", "SUCCESS"),
    PARTIAL("আংশিক", "PARTIAL"),
    RETRY_NEEDED("পুনরায় চেষ্টা", "RETRY"),
    BLOCKED("সুরক্ষায় ব্লকড", "BLOCKED")
}

data class ActionConfidenceEntry(
    val id: String,
    val actionName: String,
    val outcome: ActionConfidenceOutcome,
    val confidencePercent: Int,
    val summary: String,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Encrypted local store for built-in and custom voice Routine Macros
 * (e.g. "মর্নিং ব্রিফিং", "ইভনিং চেক", plus user-saved voice shortcuts).
 */
object RoutineMacroManager {
    private const val ENCRYPTED_PREFS = "help_me_bro_routine_macros_vault"
    private const val FALLBACK_PREFS = "help_me_bro_routine_macros_fallback"
    private const val KEY_CUSTOM_MACROS = "custom_macros_json"

    val builtInMacros: List<RoutineMacro> = listOf(
        RoutineMacro(
            id = "builtin_morning_briefing",
            titleBn = "মর্নিং ব্রিফিং",
            titleEn = "Morning Briefing",
            triggerPhrase = "মর্নিং ব্রিফিং",
            commandSequence = "__MORNING_BRIEFING__",
            isBuiltIn = true
        ),
        RoutineMacro(
            id = "builtin_evening_check",
            titleBn = "ইভনিং চেক",
            titleEn = "Evening Check",
            triggerPhrase = "ইভনিং চেক",
            commandSequence = "__EVENING_CHECK__",
            isBuiltIn = true
        ),
        RoutineMacro(
            id = "builtin_clean_scan",
            titleBn = "দ্রুত স্ক্রিন স্ক্যান",
            titleEn = "Quick Screen Scan",
            triggerPhrase = "দ্রুত স্ক্যান",
            commandSequence = "__QUICK_SCAN__",
            isBuiltIn = true
        )
    )

    private val _macros = MutableStateFlow<List<RoutineMacro>>(builtInMacros)
    val macros: StateFlow<List<RoutineMacro>> = _macros.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val raw = openPrefs(context.applicationContext).getString(KEY_CUSTOM_MACROS, null)
            val custom = if (!raw.isNullOrBlank()) deserialize(raw) else emptyList()
            _macros.value = builtInMacros + custom
            initialized = true
        }
    }

    fun addCustomMacro(context: Context, title: String, triggerPhrase: String, commandSequence: String): RoutineMacro? {
        return addCustomChainMacro(context, title, triggerPhrase, listOf(commandSequence))
    }

    fun addCustomChainMacro(
        context: Context,
        title: String,
        triggerPhrase: String,
        rawSteps: List<String>
    ): RoutineMacro? {
        init(context)
        val safeTitle = SecretRedactor.redact(title.trim()).take(32)
        val safeTrigger = SecretRedactor.redact(triggerPhrase.trim()).take(40)
        val safeSteps = rawSteps
            .map { SecretRedactor.redact(it.trim()).take(160) }
            .filter { it.isNotBlank() }
            .take(5)
        if (safeTitle.isBlank() || safeTrigger.isBlank() || safeSteps.isEmpty()) return null

        val summaryCmd = safeSteps.joinToString(" → ")
        val newMacro = RoutineMacro(
            id = "custom_${System.currentTimeMillis()}_${_macros.value.size}",
            titleBn = safeTitle,
            titleEn = safeTitle,
            triggerPhrase = safeTrigger,
            commandSequence = summaryCmd,
            isBuiltIn = false,
            steps = safeSteps
        )
        val customOnly = _macros.value.filterNot { it.isBuiltIn } + newMacro
        persistCustom(context, customOnly)
        _macros.value = builtInMacros + customOnly
        return newMacro
    }

    fun deleteCustomMacro(context: Context, macroId: String) {
        init(context)
        val customOnly = _macros.value.filter { !it.isBuiltIn && it.id != macroId }
        persistCustom(context, customOnly)
        _macros.value = builtInMacros + customOnly
    }

    fun findMatchingMacro(rawInput: String): RoutineMacro? {
        val lower = rawInput.trim().lowercase(Locale.ROOT)
        if (lower.isBlank()) return null
        if (lower.contains("মর্নিং ব্রিফিং") || lower.contains("morning briefing") || lower.contains("সকালের ব্রিফিং")) {
            return builtInMacros[0]
        }
        if (lower.contains("ইভনিং চেক") || lower.contains("evening check") || lower.contains("সন্ধ্যার হিসাব")) {
            return builtInMacros[1]
        }
        if (lower.contains("দ্রুত স্ক্যান") || lower.contains("quick scan")) {
            return builtInMacros[2]
        }
        return _macros.value.firstOrNull { macro ->
            !macro.isBuiltIn && lower.contains(macro.triggerPhrase.lowercase(Locale.ROOT))
        }
    }

    fun exportCustomMacrosJson(): JSONArray {
        return serializeCustomArray(_macros.value.filterNot { it.isBuiltIn })
    }

    fun importCustomMacrosJson(context: Context, array: JSONArray): Int {
        init(context)
        val imported = deserialize(array.toString())
        if (imported.isEmpty()) return 0
        val existingTriggers = _macros.value.filterNot { it.isBuiltIn }
            .map { it.triggerPhrase.lowercase(Locale.ROOT) }
            .toMutableSet()
        val toAdd = imported.filter { m -> existingTriggers.add(m.triggerPhrase.lowercase(Locale.ROOT)) }
        val customOnly = _macros.value.filterNot { it.isBuiltIn } + toAdd
        persistCustom(context, customOnly)
        _macros.value = builtInMacros + customOnly
        return toAdd.size
    }

    private fun serializeCustomArray(list: List<RoutineMacro>): JSONArray {
        val arr = JSONArray()
        list.forEach { m ->
            val stepsArr = JSONArray()
            m.resolvedSteps().forEach { stepsArr.put(it) }
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("title", m.titleBn)
                    .put("trigger", m.triggerPhrase)
                    .put("cmd", m.commandSequence)
                    .put("steps", stepsArr)
            )
        }
        return arr
    }

    private fun persistCustom(context: Context, list: List<RoutineMacro>) {
        val arr = serializeCustomArray(list)
        openPrefs(context.applicationContext).edit().putString(KEY_CUSTOM_MACROS, arr.toString()).apply()
    }

    private fun deserialize(raw: String): List<RoutineMacro> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val title = SecretRedactor.redact(o.optString("title").trim())
                val trigger = SecretRedactor.redact(o.optString("trigger").trim())
                val cmd = SecretRedactor.redact(o.optString("cmd").trim())
                val stepsJson = o.optJSONArray("steps")
                val parsedSteps = buildList {
                    if (stepsJson != null) {
                        for (sIdx in 0 until stepsJson.length()) {
                            val step = SecretRedactor.redact(stepsJson.optString(sIdx).trim()).take(160)
                            if (step.isNotBlank()) add(step)
                        }
                    }
                }.take(5)
                val finalSteps = if (parsedSteps.isNotEmpty()) parsedSteps else listOfNotNull(cmd.takeIf { it.isNotBlank() })
                if (title.isNotBlank() && trigger.isNotBlank() && finalSteps.isNotEmpty()) {
                    add(
                        RoutineMacro(
                            id = o.optString("id", "custom_$i"),
                            titleBn = title,
                            titleEn = title,
                            triggerPhrase = trigger,
                            commandSequence = cmd.ifBlank { finalSteps.joinToString(" → ") },
                            isBuiltIn = false,
                            steps = finalSteps
                        )
                    )
                }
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

/**
 * Records a short redacted Confidence Report after every autonomous action
 * (SUCCESS / PARTIAL / RETRY_NEEDED / BLOCKED), stored securely on device.
 */
object ActionConfidenceTracker {
    private const val ENCRYPTED_PREFS = "help_me_bro_confidence_report_vault"
    private const val FALLBACK_PREFS = "help_me_bro_confidence_report_fallback"
    private const val KEY_REPORTS = "confidence_reports_json"
    private const val MAX_ENTRIES = 30

    private val _entries = MutableStateFlow<List<ActionConfidenceEntry>>(emptyList())
    val entries: StateFlow<List<ActionConfidenceEntry>> = _entries.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val raw = openPrefs(context.applicationContext).getString(KEY_REPORTS, null)
            _entries.value = if (!raw.isNullOrBlank()) deserialize(raw) else emptyList()
            initialized = true
        }
    }

    fun record(
        context: Context?,
        actionName: String,
        outcome: ActionConfidenceOutcome,
        confidencePercent: Int,
        summary: String
    ): ActionConfidenceEntry {
        val entry = ActionConfidenceEntry(
            id = "conf_${System.currentTimeMillis()}_${_entries.value.size}",
            actionName = SecretRedactor.redact(actionName.trim()).take(42),
            outcome = outcome,
            confidencePercent = confidencePercent.coerceIn(0, 100),
            summary = SecretRedactor.redact(summary.trim()).take(140)
        )
        val updated = (listOf(entry) + _entries.value).take(MAX_ENTRIES)
        _entries.value = updated
        if (context != null) {
            runCatching {
                openPrefs(context.applicationContext)
                    .edit()
                    .putString(KEY_REPORTS, serialize(updated))
                    .apply()
            }
        }
        return entry
    }

    fun clearAll(context: Context) {
        _entries.value = emptyList()
        runCatching {
            openPrefs(context.applicationContext).edit().remove(KEY_REPORTS).apply()
        }
    }

    private fun serialize(list: List<ActionConfidenceEntry>): String {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("actionName", e.actionName)
                    .put("outcome", e.outcome.name)
                    .put("confidence", e.confidencePercent)
                    .put("summary", e.summary)
                    .put("ts", e.timestampMs)
            )
        }
        return arr.toString()
    }

    private fun deserialize(raw: String): List<ActionConfidenceEntry> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val outcome = runCatching {
                    ActionConfidenceOutcome.valueOf(o.optString("outcome", "SUCCESS"))
                }.getOrDefault(ActionConfidenceOutcome.SUCCESS)
                add(
                    ActionConfidenceEntry(
                        id = o.optString("id", "conf_$i"),
                        actionName = SecretRedactor.redact(o.optString("actionName")),
                        outcome = outcome,
                        confidencePercent = o.optInt("confidence", 80).coerceIn(0, 100),
                        summary = SecretRedactor.redact(o.optString("summary")),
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
