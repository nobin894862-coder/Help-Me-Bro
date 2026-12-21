package com.example.core.safety

import com.example.core.agent.CertaintyLevel
import com.example.core.agent.ScreenSnapshot

sealed interface DemoGateResult {
    data class DemoVerified(
        val certainty: CertaintyLevel,
        val matchedIndicator: String,
        val reasonBn: String
    ) : DemoGateResult

    data class RealModeBlocked(
        val certainty: CertaintyLevel,
        val matchedIndicator: String,
        val reasonBn: String
    ) : DemoGateResult

    data class Uncertain(
        val certainty: CertaintyLevel,
        val reasonBn: String,
        val questionBn: String
    ) : DemoGateResult
}

/**
 * Zero-tolerance Demo-only safety gate.
 * There is intentionally NO code path anywhere in this app to execute trades on a real account.
 */
object DemoSafetyGate {

    private val realModeKeywords = listOf(
        "live account",
        "real account",
        "live balance",
        "real balance",
        "deposit",
        "withdraw",
        "রিয়েল অ্যাকাউন্ট",
        "রিয়েল অ্যাকাউন্ট",
        "লাইভ অ্যাকাউন্ট"
    )

    private val demoModeKeywords = listOf(
        "demo account",
        "demo balance",
        "demo-trade",
        "qxbroker.com/en/demo",
        "ডেমো অ্যাকাউন্ট",
        "ডেমো মোড"
    )

    private val exactRealBadgeWords = setOf("live", "real")
    private val exactDemoBadgeWords = setOf("demo", "practice")

    fun evaluate(snapshot: ScreenSnapshot): DemoGateResult {
        val redactedTexts = snapshot.visibleTexts.map { SecretRedactor.redact(it).trim() }
        val lowerJoined = redactedTexts.joinToString(" | ").lowercase()
        val urlLower = snapshot.urlHint.lowercase()

        // 1. Check strict REAL/LIVE signals FIRST (fail-safe priority)
        for (keyword in realModeKeywords) {
            if (lowerJoined.contains(keyword) || urlLower.contains("live-trade") || urlLower.contains("/trade")) {
                if (!urlLower.contains("demo-trade") || lowerJoined.contains(keyword)) {
                    return DemoGateResult.RealModeBlocked(
                        certainty = CertaintyLevel.CERTAIN,
                        matchedIndicator = keyword,
                        reasonBn = "স্ক্রিনে রিয়েল/লাইভ অ্যাকাউন্টের চিহ্ন ('$keyword') পাওয়া গেছে। নিরাপত্তার জন্য সাথে সাথে থামিয়ে দেওয়া হয়েছে।"
                    )
                }
            }
        }

        val realBadge = redactedTexts.firstOrNull { it.lowercase() in exactRealBadgeWords }
        if (realBadge != null) {
            return DemoGateResult.RealModeBlocked(
                certainty = CertaintyLevel.CERTAIN,
                matchedIndicator = realBadge,
                reasonBn = "স্ক্রিনে '$realBadge' মোড ব্যাজ শনাক্ত হয়েছে। ডেমো ছাড়া অন্য কোনো মোডে কাজ করা সম্পূর্ণ নিষিদ্ধ।"
            )
        }

        // 2. Check positive DEMO confirmation
        if (urlLower.contains("demo-trade")) {
            return DemoGateResult.DemoVerified(
                certainty = CertaintyLevel.CERTAIN,
                matchedIndicator = "demo-trade URL",
                reasonBn = "URL-এ নিশ্চিতভাবে ডেমো ট্রেড মোড পাওয়া গেছে।"
            )
        }

        for (keyword in demoModeKeywords) {
            if (lowerJoined.contains(keyword)) {
                return DemoGateResult.DemoVerified(
                    certainty = CertaintyLevel.CERTAIN,
                    matchedIndicator = keyword,
                    reasonBn = "স্ক্রিনের লেখায় '$keyword' পাওয়ায় ডেমো মোড নিশ্চিত হয়েছে।"
                )
            }
        }

        val demoBadge = redactedTexts.firstOrNull { it.lowercase() in exactDemoBadgeWords }
        if (demoBadge != null) {
            return DemoGateResult.DemoVerified(
                certainty = CertaintyLevel.ASSUMPTION,
                matchedIndicator = demoBadge,
                reasonBn = "স্ক্রিনে '$demoBadge' শব্দটি দেখা গেছে — তবে পূর্ণ 'DEMO ACCOUNT' লেখা দেখা যায়নি (অনুমানভিত্তিক সতর্ক যাচাই)।"
            )
        }

        // 3. Ambiguous / unknown screen => NEVER GUESS, halt and ask one short question
        return DemoGateResult.Uncertain(
            certainty = CertaintyLevel.ASSUMPTION,
            reasonBn = "স্ক্রিনে ডেমো বা রিয়েল কোনো মোডই নিশ্চিতভাবে পড়া যায়নি।",
            questionBn = "এখন স্ক্রিনে কি Quotex ডেমো অ্যাকাউন্ট খোলা আছে? নিশ্চিত না হওয়া পর্যন্ত আমি থেমে আছি।"
        )
    }
}
