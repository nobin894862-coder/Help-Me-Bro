package com.example

import com.example.core.agent.CertaintyLevel
import com.example.core.agent.ScreenSnapshot
import com.example.core.ai.HelpMeBroWakeWordDetector
import com.example.core.safety.DemoGateResult
import com.example.core.safety.DemoSafetyGate
import com.example.core.safety.SecretRedactor
import com.example.core.stats.PerformanceCalculator
import com.example.data.local.AgentLogEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpMeBroLogicTest {

    @Test
    fun demoSafetyGate_blocksRealMode() {
        val snap = ScreenSnapshot(
            packageName = "com.android.chrome",
            urlHint = "https://qxbroker.com/en/trade",
            visibleTexts = listOf("LIVE ACCOUNT", "DEPOSIT")
        )
        val result = DemoSafetyGate.evaluate(snap)
        assertTrue(result is DemoGateResult.RealModeBlocked)
    }

    @Test
    fun demoSafetyGate_verifiesDemoAccount() {
        val snap = ScreenSnapshot(
            packageName = "com.android.chrome",
            urlHint = "https://qxbroker.com/en/demo-trade",
            visibleTexts = listOf("DEMO ACCOUNT", "DEMO BALANCE")
        )
        val result = DemoSafetyGate.evaluate(snap)
        assertTrue(result is DemoGateResult.DemoVerified)
        assertEquals(CertaintyLevel.CERTAIN, (result as DemoGateResult.DemoVerified).certainty)
    }

    @Test
    fun demoSafetyGate_haltsWhenUncertain() {
        val snap = ScreenSnapshot(
            packageName = "com.android.chrome",
            urlHint = "",
            visibleTexts = listOf("Loading chart...")
        )
        val result = DemoSafetyGate.evaluate(snap)
        assertTrue(result is DemoGateResult.Uncertain)
    }

    @Test
    fun secretRedactor_masksSensitiveTokens() {
        val raw = "token=abc12345 password=mysecret test@example.com"
        val safe = SecretRedactor.redact(raw)
        assertFalse(safe.contains("abc12345"))
        assertFalse(safe.contains("mysecret"))
        assertFalse(safe.contains("test@example.com"))
    }

    @Test
    fun wakeWordDetector_matchesAndGreets() {
        assertTrue(HelpMeBroWakeWordDetector.matches("Help Me Bro"))
        assertTrue(HelpMeBroWakeWordDetector.matches("হেল্প মি ব্রো"))
        assertEquals("বস, বলুন, কী আমাকে খুঁজছিলেন?", HelpMeBroWakeWordDetector.buildGreeting("বস"))
    }

    @Test
    fun performanceCalculator_computesBreakEvenAnd300Warning() {
        val logs = (1..10).map { i ->
            AgentLogEntity(
                module = "test",
                action = "trade",
                pair = "EUR/USD (OTC)",
                signalDirection = "UP",
                result = if (i <= 6) "WIN" else "LOSS",
                certainty = "CERTAIN",
                reason = "demo"
            )
        }
        val summary = PerformanceCalculator.compute(logs, payoutPercent = 85.0)
        assertEquals(10, summary.totalTrades)
        assertEquals(6, summary.wins)
        assertEquals(4, summary.losses)
        assertFalse(summary.isSampleReliable)
        assertEquals(290, summary.tradesRemainingForReliability)
        // Break-even at 85% payout = 1 / 1.85 ≈ 54.05%
        assertEquals(54.05, summary.breakEvenPercent, 0.1)
        assertTrue(summary.ciLowPercent < summary.accuracyPercent)
        assertTrue(summary.ciHighPercent > summary.accuracyPercent)
    }

    @Test
    fun analysisModule_parsesUpSignalWithCertainty() {
        val analysis = com.example.core.agent.AnalysisModule()
        val snap = ScreenSnapshot(
            packageName = "com.apexpulse.scanner",
            visibleTexts = listOf("EUR/USD (OTC)", "CALL", "1.08420")
        )
        val parsed = analysis.parseSnapshot(snap, listOf("EUR/USD (OTC)", "GBP/USD (OTC)"), "GBP/USD (OTC)")
        assertEquals(com.example.core.agent.SignalDirection.UP, parsed.direction)
        assertEquals("EUR/USD (OTC)", parsed.pair)
        assertEquals("1.08420", parsed.entryPrice)
        assertEquals(CertaintyLevel.CERTAIN, parsed.certainty)
    }

    @Test
    fun analysisModule_haltsOnConflictingSignals() {
        val analysis = com.example.core.agent.AnalysisModule()
        val snap = ScreenSnapshot(
            packageName = "com.apexpulse.scanner",
            visibleTexts = listOf("EUR/USD (OTC)", "UP", "DOWN", "1.08420")
        )
        val parsed = analysis.parseSnapshot(snap, listOf("EUR/USD (OTC)"), "EUR/USD (OTC)")
        assertEquals(com.example.core.agent.SignalDirection.CONFLICT, parsed.direction)
        assertTrue(parsed.questionBn != null)
    }

    @Test
    fun analysisModule_skipsNoSignalImmediately() {
        val analysis = com.example.core.agent.AnalysisModule()
        val snap = ScreenSnapshot(
            packageName = "com.apexpulse.scanner",
            visibleTexts = listOf("GBP/USD (OTC)", "NO SIGNAL", "SCANNING")
        )
        val parsed = analysis.parseSnapshot(snap, listOf("EUR/USD (OTC)", "GBP/USD (OTC)"), "GBP/USD (OTC)")
        assertEquals(com.example.core.agent.SignalDirection.NONE, parsed.direction)
        assertEquals(CertaintyLevel.CERTAIN, parsed.certainty)
    }

    @Test
    fun tradeLogModule_blocksUnverifiedAndEnforcesCooldown() {
        val tradeMod = com.example.core.agent.TradeLogModule()
        val signal = com.example.core.agent.ParsedSignal(
            direction = com.example.core.agent.SignalDirection.UP,
            pair = "EUR/USD (OTC)",
            entryPrice = "1.08420",
            certainty = CertaintyLevel.CERTAIN,
            reasonBn = "test"
        )

        val blocked = tradeMod.evaluateAndOpenDemoEntry(
            signal = signal,
            isDemoVerified = false,
            hasOpenTrade = false,
            dailyTradesTaken = 0,
            dailyMaxTrades = 40,
            consecutiveLosses = 0,
            maxConsecutiveLosses = 4,
            nowMs = 100_000L
        )
        assertTrue(blocked is com.example.core.agent.DemoEntryDecision.Rejected)
        assertTrue((blocked as com.example.core.agent.DemoEntryDecision.Rejected).isSafetyHalt)

        val opened = tradeMod.evaluateAndOpenDemoEntry(
            signal = signal,
            isDemoVerified = true,
            hasOpenTrade = false,
            dailyTradesTaken = 0,
            dailyMaxTrades = 40,
            consecutiveLosses = 0,
            maxConsecutiveLosses = 4,
            nowMs = 100_000L
        )
        assertTrue(opened is com.example.core.agent.DemoEntryDecision.Opened)
        val trade = (opened as com.example.core.agent.DemoEntryDecision.Opened).trade

        val dup = tradeMod.evaluateAndOpenDemoEntry(
            signal = signal,
            isDemoVerified = true,
            hasOpenTrade = false,
            dailyTradesTaken = 1,
            dailyMaxTrades = 40,
            consecutiveLosses = 0,
            maxConsecutiveLosses = 4,
            nowMs = 105_000L
        )
        assertTrue(dup is com.example.core.agent.DemoEntryDecision.Rejected)

        val winOutcome = tradeMod.resolveByPrice(trade, "1.08490")
        assertEquals(com.example.core.agent.DemoTradeOutcome.WIN, winOutcome)
    }
}
