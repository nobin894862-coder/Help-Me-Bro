package com.example.core.agent

import com.example.core.safety.SecretRedactor

data class PendingDemoTrade(
    val id: String,
    val pair: String,
    val direction: SignalDirection,
    val entryPrice: String,
    val openedAtMs: Long,
    val expiryDurationMs: Long,
    val certainty: CertaintyLevel,
    val reasonBn: String,
    val isSimulated: Boolean
) {
    val expiresAtMs: Long get() = openedAtMs + expiryDurationMs
}

sealed interface DemoEntryDecision {
    data class Opened(val trade: PendingDemoTrade) : DemoEntryDecision
    data class Rejected(val reasonBn: String, val isSafetyHalt: Boolean) : DemoEntryDecision
}

enum class DemoTradeOutcome(val resultCode: String, val labelBn: String) {
    WIN("WIN", "জয় (WIN)"),
    LOSS("LOSS", "হার (LOSS)"),
    SKIPPED("SKIPPED", "বাতিল/ড্র")
}

/**
 * Phase 2 ACTIVE Sub-Agent: Demo-Only Trade & Log Module.
 *
 * STRICT SECURITY INVARIANT:
 * There is intentionally NO code path anywhere in this class to place trades on a REAL/LIVE account.
 * Every demo entry requires positive Demo Mode verification, daily trade limit clearance,
 * consecutive loss limit clearance, and duplicate-signal cooldown check.
 */
class TradeLogModule : SubAgent {

    override val info = SubAgentInfo(
        id = "trade_log_module",
        nameBn = "ট্রেড ও লগ মডিউল (ডেমো অনলি)",
        descriptionBn = "ApexPulse UP/DOWN সিগন্যালে শুধু ডেমো অ্যাকাউন্টে একই প্রাইসে এন্ট্রি খোলা, ফলাফল, সময় ও কারণ লগে সংরক্ষণ।",
        status = ModuleStatus.ACTIVE,
        isPrimaryPhase1 = false
    )

    override suspend fun onStart() = Unit
    override suspend fun onStop() = Unit

    private val lastEntryByPair = mutableMapOf<String, Long>()

    fun evaluateAndOpenDemoEntry(
        signal: ParsedSignal,
        isDemoVerified: Boolean,
        hasOpenTrade: Boolean,
        dailyTradesTaken: Int,
        dailyMaxTrades: Int,
        consecutiveLosses: Int,
        maxConsecutiveLosses: Int,
        expiryDurationMs: Long = DEFAULT_EXPIRY_MS,
        cooldownMs: Long = DEFAULT_COOLDOWN_MS,
        nowMs: Long = System.currentTimeMillis()
    ): DemoEntryDecision {
        // 1. Absolute Demo-only hard check
        if (!isDemoVerified) {
            return DemoEntryDecision.Rejected(
                reasonBn = "ডেমো মোড নিশ্চিত নয় — নিরাপত্তার কারণে কোনো এন্ট্রি খোলা হয়নি।",
                isSafetyHalt = true
            )
        }

        // 2. Daily max trades limit
        if (dailyTradesTaken >= dailyMaxTrades) {
            return DemoEntryDecision.Rejected(
                reasonBn = "ডেইলি সর্বোচ্চ ট্রেড সীমা ($dailyTradesTaken/$dailyMaxTrades) পূর্ণ হয়েছে।",
                isSafetyHalt = true
            )
        }

        // 3. Consecutive loss limit
        if (consecutiveLosses >= maxConsecutiveLosses) {
            return DemoEntryDecision.Rejected(
                reasonBn = "টানা লসের সীমা ($consecutiveLosses/$maxConsecutiveLosses) পূর্ণ হয়েছে।",
                isSafetyHalt = true
            )
        }

        // 4. Only UP or DOWN signals may open a Demo entry
        if (signal.direction != SignalDirection.UP && signal.direction != SignalDirection.DOWN) {
            return DemoEntryDecision.Rejected(
                reasonBn = "স্পষ্ট UP/DOWN সিগন্যাল না থাকায় এন্ট্রি নেওয়া হয়নি।",
                isSafetyHalt = false
            )
        }

        // 5. Avoid overlapping entries while one Demo trade is still open
        if (hasOpenTrade) {
            return DemoEntryDecision.Rejected(
                reasonBn = "আগেই একটি ডেমো এন্ট্রি চলছে — শেষ না হওয়া পর্যন্ত নতুন এন্ট্রি নেওয়া হবে না।",
                isSafetyHalt = false
            )
        }

        // 6. Cooldown check per pair prevents duplicate entries on identical signal screen
        val lastAt = lastEntryByPair[signal.pair] ?: 0L
        if (nowMs - lastAt < cooldownMs) {
            val waitSec = ((cooldownMs - (nowMs - lastAt)) / 1000L).coerceAtLeast(1L)
            return DemoEntryDecision.Rejected(
                reasonBn = "${signal.pair} পেয়ারে ডুপ্লিকেট সিগন্যাল এড়াতে আরও ${waitSec} সেকেন্ড কুলডাউন চলছে।",
                isSafetyHalt = false
            )
        }

        lastEntryByPair[signal.pair] = nowMs
        val cleanPrice = SecretRedactor.redact(signal.entryPrice.ifBlank { "অস্পষ্ট" })
        val trade = PendingDemoTrade(
            id = "DEMO-${nowMs % 1_000_000}",
            pair = signal.pair,
            direction = signal.direction,
            entryPrice = cleanPrice,
            openedAtMs = nowMs,
            expiryDurationMs = expiryDurationMs,
            certainty = signal.certainty,
            reasonBn = "ডেমো মোড যাচাইকৃত। ${signal.reasonBn}",
            isSimulated = signal.isSimulated
        )
        return DemoEntryDecision.Opened(trade)
    }

    /**
     * Evaluates an open Demo trade outcome by comparing exit price against entry price if both are numeric.
     */
    fun resolveByPrice(trade: PendingDemoTrade, exitPriceStr: String): DemoTradeOutcome? {
        val entry = trade.entryPrice.toDoubleOrNull() ?: return null
        val exit = exitPriceStr.toDoubleOrNull() ?: return null
        return when {
            exit == entry -> DemoTradeOutcome.SKIPPED
            trade.direction == SignalDirection.UP && exit > entry -> DemoTradeOutcome.WIN
            trade.direction == SignalDirection.DOWN && exit < entry -> DemoTradeOutcome.WIN
            else -> DemoTradeOutcome.LOSS
        }
    }

    fun resetCooldowns() {
        lastEntryByPair.clear()
    }

    companion object {
        const val DEFAULT_EXPIRY_MS = 60_000L
        const val DEFAULT_COOLDOWN_MS = 30_000L
    }
}
