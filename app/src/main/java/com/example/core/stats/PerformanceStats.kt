package com.example.core.stats

import com.example.data.local.AgentLogEntity
import kotlin.math.sqrt

data class PairPerformance(
    val pair: String,
    val signals: Int,
    val trades: Int,
    val wins: Int,
    val losses: Int,
    val winRatePercent: Double
)

data class PerformanceSummary(
    val totalSignals: Int,
    val totalTrades: Int,
    val wins: Int,
    val losses: Int,
    val skippedSignals: Int,
    val haltedEvents: Int,
    val accuracyPercent: Double,
    val breakEvenPercent: Double,
    val ciLowPercent: Double,
    val ciHighPercent: Double,
    val isSampleReliable: Boolean,
    val tradesRemainingForReliability: Int,
    val pairBreakdown: List<PairPerformance>
)

object PerformanceCalculator {
    const val RELIABILITY_THRESHOLD = 300
    private const val Z_95 = 1.959963984540054

    fun compute(logs: List<AgentLogEntity>, payoutPercent: Double): PerformanceSummary {
        val safePayoutRatio = (payoutPercent.coerceIn(1.0, 200.0)) / 100.0
        val breakEvenPercent = (1.0 / (1.0 + safePayoutRatio)) * 100.0

        val signals = logs.filter { it.signalDirection == "UP" || it.signalDirection == "DOWN" }
        val trades = logs.filter { it.result == "WIN" || it.result == "LOSS" }
        val wins = trades.count { it.result == "WIN" }
        val losses = trades.count { it.result == "LOSS" }
        val skipped = logs.count { it.result == "SKIPPED" }
        val halted = logs.count { it.result == "HALTED" }

        val accuracyPercent = if (trades.isNotEmpty()) {
            (wins.toDouble() / trades.size) * 100.0
        } else 0.0

        val (ciLow, ciHigh) = wilsonConfidenceInterval95(wins, trades.size)

        val pairs = (signals.map { it.pair } + trades.map { it.pair })
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()

        val breakdown = pairs.map { pairName ->
            val pSignals = signals.count { it.pair == pairName }
            val pTrades = trades.filter { it.pair == pairName }
            val pWins = pTrades.count { it.result == "WIN" }
            val pLosses = pTrades.count { it.result == "LOSS" }
            val pRate = if (pTrades.isNotEmpty()) (pWins.toDouble() / pTrades.size) * 100.0 else 0.0
            PairPerformance(
                pair = pairName,
                signals = pSignals,
                trades = pTrades.size,
                wins = pWins,
                losses = pLosses,
                winRatePercent = pRate
            )
        }

        val remaining = (RELIABILITY_THRESHOLD - trades.size).coerceAtLeast(0)

        return PerformanceSummary(
            totalSignals = signals.size,
            totalTrades = trades.size,
            wins = wins,
            losses = losses,
            skippedSignals = skipped,
            haltedEvents = halted,
            accuracyPercent = accuracyPercent,
            breakEvenPercent = breakEvenPercent,
            ciLowPercent = ciLow * 100.0,
            ciHighPercent = ciHigh * 100.0,
            isSampleReliable = trades.size >= RELIABILITY_THRESHOLD,
            tradesRemainingForReliability = remaining,
            pairBreakdown = breakdown
        )
    }

    /**
     * 95% Wilson Score confidence interval for binomial win probability.
     */
    private fun wilsonConfidenceInterval95(wins: Int, total: Int): Pair<Double, Double> {
        if (total <= 0) return 0.0 to 0.0
        val n = total.toDouble()
        val p = wins.toDouble() / n
        val z2 = Z_95 * Z_95
        val denom = 1.0 + z2 / n
        val center = (p + z2 / (2.0 * n)) / denom
        val margin = (Z_95 * sqrt((p * (1.0 - p) + z2 / (4.0 * n)) / n)) / denom
        return (center - margin).coerceIn(0.0, 1.0) to (center + margin).coerceIn(0.0, 1.0)
    }
}
