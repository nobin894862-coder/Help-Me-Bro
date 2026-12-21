package com.example.core.agent

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.core.safety.DemoGateResult
import com.example.core.safety.DemoSafetyGate
import com.example.core.service.AccessibilityBridge

data class ControlActionResult(
    val success: Boolean,
    val certainty: CertaintyLevel,
    val messageBn: String,
    val pair: String = "",
    val gateResult: DemoGateResult? = null
)

/**
 * Phase 1 Flagship Sub-Agent: Control Module.
 * Handles launching Chrome (Quotex Demo URL only), launching ApexPulse by configurable package name,
 * reading live screen snapshots via AccessibilityService (or safe Test Simulator), and cycling pairs.
 */
class ControlModule(private val context: Context) : SubAgent {

    override val info = SubAgentInfo(
        id = "control_module",
        nameBn = "কন্ট্রোল মডিউল",
        descriptionBn = "AccessibilityService দিয়ে স্ক্রিন পড়া, Chrome ডেমো ও ApexPulse খোলা, পেয়ার বদলানো।",
        status = ModuleStatus.ACTIVE,
        isPrimaryPhase1 = true
    )

    override suspend fun onStart() = Unit
    override suspend fun onStop() = Unit

    fun openQuotexDemoInChrome(rawUrl: String): ControlActionResult {
        val safeUrl = sanitizeDemoOnlyUrl(rawUrl)
        val chromeIntent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
            setPackage("com.android.chrome")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(chromeIntent)
            ControlActionResult(
                success = true,
                certainty = CertaintyLevel.CERTAIN,
                messageBn = "Chrome-এ Quotex ডেমো লিংক ($safeUrl) খোলা হয়েছে।"
            )
        } catch (_: ActivityNotFoundException) {
            try {
                val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
                ControlActionResult(
                    success = true,
                    certainty = CertaintyLevel.ASSUMPTION,
                    messageBn = "Chrome না থাকায় ডিফল্ট ব্রাউজারে ডেমো লিংক খোলা হয়েছে।"
                )
            } catch (_: Exception) {
                ControlActionResult(
                    success = false,
                    certainty = CertaintyLevel.CERTAIN,
                    messageBn = "এই ডিভাইসে ব্রাউজার খোলা যায়নি — লিংকটি ম্যানুয়ালি যাচাই করুন।"
                )
            }
        }
    }

    fun openApexPulseApp(packageName: String): ControlActionResult {
        val trimmed = packageName.trim()
        if (trimmed.isBlank()) {
            return ControlActionResult(
                success = false,
                certainty = CertaintyLevel.CERTAIN,
                messageBn = "সেটিংসে ApexPulse-এর প্যাকেজ নেম দেওয়া হয়নি।"
            )
        }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(trimmed)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (launchIntent != null) {
            context.startActivity(launchIntent)
            ControlActionResult(
                success = true,
                certainty = CertaintyLevel.CERTAIN,
                messageBn = "ApexPulse ($trimmed) সফলভাবে খোলা হয়েছে।"
            )
        } else {
            ControlActionResult(
                success = false,
                certainty = CertaintyLevel.CERTAIN,
                messageBn = "ফোনে '$trimmed' প্যাকেজটি পাওয়া যায়নি। সেটিংসে সঠিক প্যাকেজ নেম বসান অথবা টেস্ট সিমুলেটর ব্যবহার করুন।"
            )
        }
    }

    fun verifyCurrentScreen(snapshotOverride: ScreenSnapshot? = null): ControlActionResult {
        val snapshot = snapshotOverride
            ?: AccessibilityBridge.requestImmediateScreenRead()
            ?: AccessibilityBridge.latestSnapshot.value

        if (snapshot == null) {
            val uncertain = DemoGateResult.Uncertain(
                certainty = CertaintyLevel.ASSUMPTION,
                reasonBn = "অ্যাক্সেসিবিলিটি সার্ভিস থেকে কোনো স্ক্রিন টেক্সট পাওয়া যায়নি।",
                questionBn = "অ্যাক্সেসিবিলিটি সার্ভিস কি চালু আছে, নাকি টেস্ট সিমুলেটর দিয়ে পরীক্ষা করবেন?"
            )
            return ControlActionResult(
                success = false,
                certainty = CertaintyLevel.ASSUMPTION,
                messageBn = uncertain.reasonBn,
                gateResult = uncertain
            )
        }

        val gate = DemoSafetyGate.evaluate(snapshot)
        return when (gate) {
            is DemoGateResult.DemoVerified -> ControlActionResult(
                success = true,
                certainty = gate.certainty,
                messageBn = gate.reasonBn,
                gateResult = gate
            )
            is DemoGateResult.RealModeBlocked -> ControlActionResult(
                success = false,
                certainty = gate.certainty,
                messageBn = gate.reasonBn,
                gateResult = gate
            )
            is DemoGateResult.Uncertain -> ControlActionResult(
                success = false,
                certainty = gate.certainty,
                messageBn = gate.reasonBn,
                gateResult = gate
            )
        }
    }

    /**
     * Hard-enforces demo-only URL navigation — rejects or rewrites any live URL.
     */
    private fun sanitizeDemoOnlyUrl(rawUrl: String): String {
        val cleaned = rawUrl.trim()
        if (cleaned.isBlank()) return DEFAULT_DEMO_URL
        val lower = cleaned.lowercase()
        return if (lower.contains("demo")) {
            cleaned
        } else {
            // Refuse live/real URLs and force the safe demo endpoint
            DEFAULT_DEMO_URL
        }
    }

    companion object {
        const val DEFAULT_DEMO_URL = "https://qxbroker.com/en/demo-trade"
    }
}
