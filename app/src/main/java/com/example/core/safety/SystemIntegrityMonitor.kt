package com.example.core.safety

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.MainActivity
import com.example.R
import com.example.core.ai.FirebaseSafetyGuard
import com.example.core.overlay.OverlayAgentHub
import com.example.core.service.AccessibilityBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val TAG = "SystemIntegrityMonitor"

enum class IntegrityStatus {
    HEALTHY,
    DEGRADED
}

data class IntegrityIssue(
    val code: String,
    val titleBn: String,
    val titleEn: String,
    val detailBn: String,
    val detailEn: String,
    val isCritical: Boolean = true
)

data class SystemIntegrityReport(
    val status: IntegrityStatus = IntegrityStatus.HEALTHY,
    val accessibilityReady: Boolean = true,
    val aiEngineReady: Boolean = true,
    val encryptedVaultReady: Boolean = true,
    val overlayReady: Boolean = true,
    val issues: List<IntegrityIssue> = emptyList(),
    val lastCheckedAtMs: Long = System.currentTimeMillis()
)

/**
 * Silent Continuous Process Stability & System Integrity Monitor:
 * - Periodically verifies Accessibility connection, AI provider readiness,
 *   EncryptedSharedPreferences integrity, and overlay capability.
 * - Silent when healthy; immediately surfaces an in-app integrity banner + notification
 *   when a critical component degrades without needing a manual user ping.
 */
object SystemIntegrityMonitor {

    private const val CHANNEL_INTEGRITY_ID = "hmb_system_integrity_channel"
    private const val NOTIF_ID_INTEGRITY = 1099
    private const val ENCRYPTED_PREFS_NAME = "help_me_bro_integrity_vault"
    private const val FALLBACK_PREFS_NAME = "help_me_bro_integrity_fallback"
    private const val KEY_LAST_STATUS = "last_integrity_status"
    private const val KEY_LAST_NOTIFIED_SIGNATURE = "last_notified_issue_signature"
    private const val KEY_ACCESSIBILITY_WAS_ACTIVE = "accessibility_was_active"

    private val monitorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var monitorJob: Job? = null

    private val _report = MutableStateFlow(SystemIntegrityReport())
    val report: StateFlow<SystemIntegrityReport> = _report.asStateFlow()

    @Volatile
    private var bannerDismissedForSignature: String = ""

    fun startMonitoring(context: Context, intervalMs: Long = 15_000L) {
        val appCtx = context.applicationContext
        ensureNotificationChannel(appCtx)
        if (monitorJob?.isActive == true) return
        monitorJob = monitorScope.launch {
            while (isActive) {
                evaluateHealthNow(appCtx, emitNotificationOnDegradation = true)
                delay(intervalMs.coerceAtLeast(3_000L))
            }
        }
    }

    fun stopMonitoring() {
        monitorJob?.cancel()
        monitorJob = null
    }

    fun dismissCurrentBanner() {
        val sig = currentSignature(_report.value.issues)
        bannerDismissedForSignature = sig
    }

    fun shouldShowBanner(report: SystemIntegrityReport = _report.value): Boolean {
        if (report.status != IntegrityStatus.DEGRADED || report.issues.isEmpty()) return false
        return currentSignature(report.issues) != bannerDismissedForSignature
    }

    fun evaluateHealthNow(
        context: Context,
        emitNotificationOnDegradation: Boolean = true,
        overrideAccessibilityReady: Boolean? = null,
        overrideAiReady: Boolean? = null,
        overrideVaultReady: Boolean? = null,
        overrideOverlayReady: Boolean? = null
    ): SystemIntegrityReport {
        val appCtx = context.applicationContext
        val prefs = openPrefs(appCtx)

        val accessibilityCurrentlyActive = overrideAccessibilityReady
            ?: (AccessibilityBridge.isConnected.value || AccessibilityBridge.isServiceEnabledInSettings(appCtx))

        if (accessibilityCurrentlyActive) {
            prefs.edit().putBoolean(KEY_ACCESSIBILITY_WAS_ACTIVE, true).apply()
        }
        val accessibilityExpected = prefs.getBoolean(KEY_ACCESSIBILITY_WAS_ACTIVE, false) || overrideAccessibilityReady != null

        val aiReady = overrideAiReady
            ?: (FirebaseSafetyGuard.isFirebaseAvailable(appCtx) || !ApiKeySecureVault.getGeminiApiKey(appCtx).isNullOrBlank())

        val vaultReady = overrideVaultReady ?: verifyEncryptedVaultRoundTrip(prefs)
        val overlayReady = overrideOverlayReady ?: (!OverlayAgentHub.isServiceRunning.value || Settings.canDrawOverlays(appCtx))

        val issues = mutableListOf<IntegrityIssue>()

        if (accessibilityExpected && !accessibilityCurrentlyActive) {
            issues.add(
                IntegrityIssue(
                    code = "ACCESSIBILITY_DISCONNECTED",
                    titleBn = "অ্যাক্সেসিবিলিটি সার্ভিস বিচ্ছিন্ন",
                    titleEn = "Accessibility Service Disconnected",
                    detailBn = "অন্য অ্যাপের স্ক্রিন বিশ্লেষণ বন্ধ আছে — সেটিংস থেকে Help Me Bro অ্যাক্সেসিবিলিটি পুনরায় চালু করুন।",
                    detailEn = "Cross-app screen traversal is paused — re-enable Help Me Bro Accessibility in Android Settings.",
                    isCritical = true
                )
            )
        }

        if (!aiReady) {
            issues.add(
                IntegrityIssue(
                    code = "AI_NOT_CONFIGURED",
                    titleBn = "AI সংযোগ প্রস্তুত নয়",
                    titleEn = "AI Engine Not Configured",
                    detailBn = "সেটিংস ও সেফটি থেকে Gemini API Key যোগ করলে অটোনোমাস বিশ্লেষণ সম্পূর্ণ চালু হবে।",
                    detailEn = "Add a Gemini API Key in Settings to enable autonomous multimodal analysis.",
                    isCritical = false
                )
            )
        }

        if (!vaultReady) {
            issues.add(
                IntegrityIssue(
                    code = "ENCRYPTED_VAULT_DEGRADED",
                    titleBn = "এনক্রিপ্টেড ভল্ট যাচাই ব্যর্থ",
                    titleEn = "Encrypted Vault Verification Failed",
                    detailBn = "নিরাপদ স্টোরেজ সঠিকভাবে সাড়া দিচ্ছে না — অ্যাপটি পুনরায় চালু করুন।",
                    detailEn = "Encrypted storage integrity check failed — restart the app.",
                    isCritical = true
                )
            )
        }

        if (!overlayReady) {
            issues.add(
                IntegrityIssue(
                    code = "OVERLAY_PERMISSION_LOST",
                    titleBn = "ওভারলে অনুমতি বন্ধ হয়েছে",
                    titleEn = "Overlay Permission Revoked",
                    detailBn = "ভাসমান কমান্ড অরব দেখাতে 'Display over other apps' অনুমতি চালু করুন।",
                    detailEn = "Grant 'Display over other apps' to restore the Floating Command Orb.",
                    isCritical = true
                )
            )
        }

        val status = if (issues.isNotEmpty()) IntegrityStatus.DEGRADED else IntegrityStatus.HEALTHY
        val updatedReport = SystemIntegrityReport(
            status = status,
            accessibilityReady = !accessibilityExpected || accessibilityCurrentlyActive,
            aiEngineReady = aiReady,
            encryptedVaultReady = vaultReady,
            overlayReady = overlayReady,
            issues = issues,
            lastCheckedAtMs = System.currentTimeMillis()
        )
        _report.value = updatedReport

        val newSig = currentSignature(issues)
        val prevStatus = prefs.getString(KEY_LAST_STATUS, IntegrityStatus.HEALTHY.name)
        val prevSig = prefs.getString(KEY_LAST_NOTIFIED_SIGNATURE, "").orEmpty()

        prefs.edit().putString(KEY_LAST_STATUS, status.name).apply()

        if (status == IntegrityStatus.HEALTHY) {
            bannerDismissedForSignature = ""
            if (prevStatus == IntegrityStatus.DEGRADED.name) {
                prefs.edit().remove(KEY_LAST_NOTIFIED_SIGNATURE).apply()
            }
        } else if (emitNotificationOnDegradation && newSig != prevSig) {
            prefs.edit().putString(KEY_LAST_NOTIFIED_SIGNATURE, newSig).apply()
            val primary = issues.first()
            OverlayAgentHub.addThought("System Integrity Alert: ${primary.titleBn}")
            postIntegrityNotification(appCtx, primary)
        }

        return updatedReport
    }

    private fun verifyEncryptedVaultRoundTrip(prefs: SharedPreferences): Boolean {
        return try {
            val probe = System.currentTimeMillis().toString()
            prefs.edit().putString("health_probe", probe).commit()
            prefs.getString("health_probe", null) == probe
        } catch (e: Exception) {
            Log.e(TAG, "Vault health probe failed", e)
            false
        }
    }

    private fun currentSignature(issues: List<IntegrityIssue>): String {
        return issues.joinToString("|") { it.code }
    }

    private fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = nm.getNotificationChannel(CHANNEL_INTEGRITY_ID)
            if (existing == null) {
                val ch = NotificationChannel(
                    CHANNEL_INTEGRITY_ID,
                    "System Integrity & Safety Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alerts immediately if Accessibility, Encrypted Vault, or AI service degrades."
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun postIntegrityNotification(context: Context, issue: IntegrityIssue) {
        try {
            ensureNotificationChannel(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val pending = PendingIntent.getActivity(
                context,
                99,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_INTEGRITY_ID)
                .setSmallIcon(R.drawable.ic_help_me_bro_icon)
                .setContentTitle("Help Me Bro — ${issue.titleBn}")
                .setContentText(issue.detailBn)
                .setStyle(NotificationCompat.BigTextStyle().bigText(issue.detailBn))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pending)
                .build()
            nm.notify(NOTIF_ID_INTEGRITY, notif)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to post system integrity notification", e)
        }
    }

    private fun openPrefs(appContext: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                ENCRYPTED_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            appContext.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
        }
    }
}
