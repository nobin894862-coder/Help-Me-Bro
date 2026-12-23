package com.example.core.agent

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.core.overlay.AgentStatus
import com.example.core.overlay.OverlayAgentHub
import com.example.core.safety.SecretRedactor
import com.example.core.safety.SensitiveAppGuard
import com.example.core.service.AccessibilityBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "IntelligentRetry"

data class DiagnosticPauseAlert(
    val actionName: String,
    val titleBn: String,
    val messageBn: String,
    val recoveryGuideBn: String,
    val targetPackage: String = "",
    val attemptsUsed: Int = 3,
    val lastError: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

data class RetryExecutionState(
    val isRunning: Boolean = false,
    val currentAttempt: Int = 0,
    val maxAttempts: Int = 3,
    val actionName: String = "",
    val lastVerificationMessage: String? = null,
    val lastDiagnosticAlert: DiagnosticPauseAlert? = null,
    val recentDiagnostics: List<DiagnosticPauseAlert> = emptyList()
)

data class ActionPlanPreview(
    val planId: String,
    val titleBn: String,
    val titleEn: String,
    val stepsBn: List<String>,
    val stepsEn: List<String>,
    val targetAppLabel: String = "",
    val onApproved: () -> Unit,
    val onCancelled: () -> Unit = {}
)

/**
 * Explicit Action Plan Preview Gate for multi-step autonomous tasks.
 * Displays the exact sequence of planned steps ("আমি এই ধাপগুলো করব...")
 * and blocks execution until the user approves or cancels.
 */
object ActionPlanPreviewGate {
    private val _pendingPlan = MutableStateFlow<ActionPlanPreview?>(null)
    val pendingPlan: StateFlow<ActionPlanPreview?> = _pendingPlan.asStateFlow()

    fun requestPlanApproval(
        planId: String,
        titleBn: String,
        titleEn: String,
        stepsBn: List<String>,
        stepsEn: List<String>,
        targetAppLabel: String = "",
        onCancelled: () -> Unit = {},
        onApproved: () -> Unit
    ) {
        _pendingPlan.value = ActionPlanPreview(
            planId = SecretRedactor.redact(planId),
            titleBn = SecretRedactor.redact(titleBn),
            titleEn = SecretRedactor.redact(titleEn),
            stepsBn = stepsBn.map { SecretRedactor.redact(it) },
            stepsEn = stepsEn.map { SecretRedactor.redact(it) },
            targetAppLabel = SecretRedactor.redact(targetAppLabel),
            onApproved = onApproved,
            onCancelled = onCancelled
        )
    }

    fun approvePendingPlan() {
        val current = _pendingPlan.value ?: return
        _pendingPlan.value = null
        current.onApproved()
    }

    fun cancelPendingPlan() {
        val current = _pendingPlan.value ?: return
        _pendingPlan.value = null
        current.onCancelled()
    }
}

sealed interface RetryOutcome<out T> {
    data class Success<T>(val value: T, val attemptsUsed: Int) : RetryOutcome<T>
    data class PausedWithAlert(val alert: DiagnosticPauseAlert) : RetryOutcome<Nothing>
    data class Blocked(val reasonBn: String) : RetryOutcome<Nothing>
    data object CancelledByOverride : RetryOutcome<Nothing>
}

/**
 * Self-correcting 3-attempt Retry & Fallback Executor:
 * - Wraps dynamic UI actions & multimodal operations in up to 3 automatic retries.
 * - Executes fallback recovery hooks (e.g. dynamic scroll / re-traverse) between failures.
 * - After 3 consecutive failures, logs redacted state in EncryptedSharedPreferences,
 *   emits a Bengali diagnostic alert with recovery steps, and pauses execution.
 */
object IntelligentRetryExecutor {

    const val DEFAULT_MAX_ATTEMPTS = 3
    private const val ENCRYPTED_DIAG_PREFS = "help_me_bro_retry_diagnostics_vault"
    private const val FALLBACK_DIAG_PREFS = "help_me_bro_retry_diagnostics_fallback"
    private const val KEY_DIAG_LIST = "recent_diagnostics_json"

    private val _state = MutableStateFlow(RetryExecutionState())
    val state: StateFlow<RetryExecutionState> = _state.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val raw = openPrefs(context.applicationContext).getString(KEY_DIAG_LIST, null)
            val restored = if (!raw.isNullOrBlank()) deserializeAlerts(raw) else emptyList()
            _state.value = _state.value.copy(recentDiagnostics = restored)
            initialized = true
        }
    }

    suspend fun <T> executeWithRetry(
        context: Context,
        actionName: String,
        targetPackage: String = "",
        maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
        retryDelayMs: Long = 380L,
        nonRetryablePredicate: (Throwable) -> Boolean = { false },
        onFallbackBeforeRetry: (suspend (attempt: Int, error: Throwable) -> Unit)? = null,
        block: suspend (attempt: Int) -> T
    ): RetryOutcome<T> {
        init(context)
        val safePkg = targetPackage.trim()
        val safeAction = SecretRedactor.redact(actionName)

        if (SensitiveAppGuard.isSensitivePackage(safePkg)) {
            val reason = "ব্যাংক/পেমেন্ট প্রাইভেসি শিল্ড: সংবেদনশীল অ্যাপে ($safePkg) স্বয়ংক্রিয় কাজ চালানো সম্পূর্ণ নিষিদ্ধ।"
            OverlayAgentHub.addThought(reason)
            return RetryOutcome.Blocked(reason)
        }

        if (OverlayAgentHub.agentStatus.value == AgentStatus.CRITICAL || OverlayAgentHub.isPausedByUser.value) {
            return RetryOutcome.CancelledByOverride
        }

        var lastError: Throwable? = null
        val boundedMax = maxAttempts.coerceIn(1, 5)

        for (attempt in 1..boundedMax) {
            if (OverlayAgentHub.agentStatus.value == AgentStatus.CRITICAL || OverlayAgentHub.isPausedByUser.value) {
                _state.value = _state.value.copy(isRunning = false, currentAttempt = 0, actionName = "")
                return RetryOutcome.CancelledByOverride
            }

            _state.value = _state.value.copy(
                isRunning = true,
                currentAttempt = attempt,
                maxAttempts = boundedMax,
                actionName = safeAction
            )

            try {
                val result = block(attempt)
                _state.value = _state.value.copy(
                    isRunning = false,
                    currentAttempt = 0,
                    actionName = "",
                    lastDiagnosticAlert = null
                )
                return RetryOutcome.Success(result, attempt)
            } catch (e: CancellationException) {
                _state.value = _state.value.copy(isRunning = false, currentAttempt = 0, actionName = "")
                throw e
            } catch (e: Throwable) {
                lastError = e
                val safeErr = SecretRedactor.redact(e.localizedMessage ?: e.javaClass.simpleName)
                if (nonRetryablePredicate(e)) {
                    _state.value = _state.value.copy(isRunning = false, currentAttempt = 0, actionName = "")
                    val alert = buildDiagnosticAlert(safeAction, safePkg, attempt, safeErr)
                    persistAndPause(context, alert)
                    return RetryOutcome.PausedWithAlert(alert)
                }

                OverlayAgentHub.addThought(
                    "$safeAction: চেষ্টা $attempt/$boundedMax ব্যর্থ ($safeErr) — বিকল্প কৌশল চেষ্টা চলছে..."
                )
                if (attempt < boundedMax) {
                    try {
                        onFallbackBeforeRetry?.invoke(attempt, e)
                    } catch (fbErr: CancellationException) {
                        throw fbErr
                    } catch (_: Throwable) {
                    }
                    if (retryDelayMs > 0L) {
                        delay(retryDelayMs)
                    }
                }
            }
        }

        val finalErr = SecretRedactor.redact(lastError?.localizedMessage ?: "Unknown UI/Network failure")
        val alert = buildDiagnosticAlert(safeAction, safePkg, boundedMax, finalErr)
        persistAndPause(context, alert)
        return RetryOutcome.PausedWithAlert(alert)
    }

    /**
     * Dynamically locates a semantic element without static view IDs, taps it,
     * and verifies post-action screen state changes with up to 3-attempt recovery.
     * Automatically scrolls forward if an element is obscured or off-screen between retries.
     */
    suspend fun executeDynamicTapWithRetry(
        context: Context,
        targetQuery: String,
        preferredRole: SemanticRole? = null,
        retryDelayMs: Long = 350L,
        postActionVerifyDelayMs: Long = 250L,
        verifyStateChange: Boolean = true
    ): RetryOutcome<SemanticUiElement> {
        val currentPkg = AccessibilityBridge.captureSemanticScreen()?.packageName.orEmpty()
        return executeWithRetry(
            context = context,
            actionName = "UI ট্যাপ: $targetQuery",
            targetPackage = currentPkg,
            maxAttempts = DEFAULT_MAX_ATTEMPTS,
            retryDelayMs = retryDelayMs,
            onFallbackBeforeRetry = { _, _ ->
                AccessibilityBridge.performDynamicScroll(forward = true)
            }
        ) { attempt ->
            val beforeModel = AccessibilityBridge.captureSemanticScreen()
                ?: throw IllegalStateException("অ্যাক্সেসিবিলিটি স্ক্রিন পাওয়া যায়নি")
            if (SensitiveAppGuard.isSensitivePackage(beforeModel.packageName)) {
                throw SecurityException("সংবেদনশীল অ্যাপে ট্যাপ ব্লক করা হয়েছে")
            }
            val match = UniversalUiTraversalEngine.findBestMatchingElement(beforeModel, targetQuery, preferredRole)
                ?: throw NoSuchElementException("'$targetQuery' বাটন বা অপশনটি স্ক্রিনে খুঁজে পাওয়া যায়নি")
            val tapped = AccessibilityBridge.performDynamicClick(match)
            if (!tapped) {
                throw IllegalStateException("'$targetQuery' ক্লিক করতে ব্যর্থ (অন্য লেয়ার দিয়ে ঢাকা থাকতে পারে)")
            }

            if (verifyStateChange) {
                if (postActionVerifyDelayMs > 0L) delay(postActionVerifyDelayMs)
                val afterModel = AccessibilityBridge.captureSemanticScreen()
                val verified = hasPostActionStateChanged(beforeModel, afterModel, match)
                if (!verified) {
                    val msg = "'$targetQuery' ট্যাপের পর স্ক্রিনে পরিবর্তন নিশ্চিত হয়নি (চেষ্টা $attempt/$DEFAULT_MAX_ATTEMPTS)"
                    _state.value = _state.value.copy(lastVerificationMessage = msg)
                    throw IllegalStateException(msg)
                }
                _state.value = _state.value.copy(
                    lastVerificationMessage = "যাচাইকৃত: '$targetQuery' ট্যাপের পর স্ক্রিন সফলভাবে পরিবর্তিত হয়েছে।"
                )
            }
            match
        }
    }

    /**
     * Verifies whether a dispatched UI action actually altered the window signature,
     * foreground package, or target element presence.
     */
    internal fun hasPostActionStateChanged(
        before: SemanticScreenModel,
        after: SemanticScreenModel?,
        tappedElement: SemanticUiElement
    ): Boolean {
        if (after == null) return true // Window transitioned or closed
        if (before.packageName != after.packageName) return true
        if (before.windowSignature != after.windowSignature) return true
        if (before.elements.size != after.elements.size) return true
        val stillIdentical = after.elements.any {
            it.label == tappedElement.label &&
                it.role == tappedElement.role &&
                it.bounds == tappedElement.bounds
        }
        return !stillIdentical
    }

    fun clearActiveDiagnosticAlert() {
        _state.value = _state.value.copy(lastDiagnosticAlert = null)
    }

    fun clearHistory(context: Context) {
        _state.value = _state.value.copy(lastDiagnosticAlert = null, recentDiagnostics = emptyList())
        openPrefs(context.applicationContext).edit().remove(KEY_DIAG_LIST).apply()
    }

    private fun persistAndPause(context: Context, alert: DiagnosticPauseAlert) {
        val updated = (listOf(alert) + _state.value.recentDiagnostics).take(15)
        _state.value = _state.value.copy(
            isRunning = false,
            currentAttempt = 0,
            actionName = "",
            lastDiagnosticAlert = alert,
            recentDiagnostics = updated
        )
        try {
            openPrefs(context.applicationContext)
                .edit()
                .putString(KEY_DIAG_LIST, serializeAlerts(updated))
                .apply()
        } catch (e: Exception) {
            Log.w(TAG, "Failed persisting retry diagnostics", e)
        }
        OverlayAgentHub.interruptCurrentWork(
            reason = "${alert.titleBn}: ${alert.lastError}",
            keepVoiceInputActive = false
        )
    }

    private fun buildDiagnosticAlert(
        actionName: String,
        targetPackage: String,
        attempts: Int,
        lastError: String
    ): DiagnosticPauseAlert {
        val recovery = when {
            lastError.contains("অ্যাক্সেসিবিলিটি", ignoreCase = true) ->
                "সমাধান: সেটিংস থেকে Help Me Bro অ্যাক্সেসিবিলিটি সার্ভিস চালু আছে কি না দেখে 'পুনরায় চালু' চাপুন।"
            lastError.contains("নেটওয়ার্ক", ignoreCase = true) ||
                lastError.contains("timeout", ignoreCase = true) ||
                lastError.contains("API", ignoreCase = true) ->
                "সমাধান: ইন্টারনেট সংযোগ ও সেটিংসের Gemini API Key যাচাই করে আবার চেষ্টা করুন।"
            else ->
                "সমাধান: কাঙ্ক্ষিত বাটন বা স্ক্রিনটি দৃশ্যমান রাখুন অথবা নিচে দ্রুত সংশোধন লিখে এজেন্টকে দিকনির্দেশনা দিন।"
        }
        return DiagnosticPauseAlert(
            actionName = actionName,
            titleBn = "$attempts বার চেষ্টার পর কাজ সাময়িক থামানো হয়েছে",
            messageBn = "'$actionName' সম্পন্ন করা যায়নি ($lastError)। আপনার হস্তক্ষেপের জন্য অপেক্ষমাণ।",
            recoveryGuideBn = recovery,
            targetPackage = targetPackage,
            attemptsUsed = attempts,
            lastError = lastError
        )
    }

    private fun serializeAlerts(list: List<DiagnosticPauseAlert>): String {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(
                JSONObject()
                    .put("actionName", a.actionName)
                    .put("titleBn", a.titleBn)
                    .put("messageBn", a.messageBn)
                    .put("recoveryGuideBn", a.recoveryGuideBn)
                    .put("targetPackage", a.targetPackage)
                    .put("attemptsUsed", a.attemptsUsed)
                    .put("lastError", a.lastError)
                    .put("timestampMs", a.timestampMs)
            )
        }
        return arr.toString()
    }

    private fun deserializeAlerts(raw: String): List<DiagnosticPauseAlert> {
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        DiagnosticPauseAlert(
                            actionName = SecretRedactor.redact(o.optString("actionName")),
                            titleBn = SecretRedactor.redact(o.optString("titleBn")),
                            messageBn = SecretRedactor.redact(o.optString("messageBn")),
                            recoveryGuideBn = SecretRedactor.redact(o.optString("recoveryGuideBn")),
                            targetPackage = o.optString("targetPackage"),
                            attemptsUsed = o.optInt("attemptsUsed", DEFAULT_MAX_ATTEMPTS),
                            lastError = SecretRedactor.redact(o.optString("lastError")),
                            timestampMs = o.optLong("timestampMs", System.currentTimeMillis())
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun openPrefs(appContext: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                ENCRYPTED_DIAG_PREFS,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            appContext.getSharedPreferences(FALLBACK_DIAG_PREFS, Context.MODE_PRIVATE)
        }
    }
}
