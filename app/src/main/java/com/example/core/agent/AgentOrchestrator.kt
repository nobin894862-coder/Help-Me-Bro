package com.example.core.agent

import android.content.Context
import com.example.core.safety.DemoGateResult
import com.example.core.service.AgentForegroundService
import com.example.data.local.AgentSettingsEntity
import com.example.data.local.HelpMeBroRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PendingQuestion(
    val questionBn: String,
    val contextBn: String
)

data class OrchestratorState(
    val runState: AgentRunState = AgentRunState.IDLE,
    val isDemoVerified: Boolean = false,
    val autoScanActive: Boolean = false,
    val scanIntervalSec: Int = 5,
    val currentPairIndex: Int = 0,
    val currentPair: String = "EUR/USD (OTC)",
    val pairStatuses: List<PairScanStatus> = emptyList(),
    val lastParsedSignal: ParsedSignal? = null,
    val openDemoTrade: PendingDemoTrade? = null,
    val totalSkippedSignals: Int = 0,
    val recoveryAttempts: Int = 0,
    val maxRecoveryAttempts: Int = 3,
    val dailyTradesTaken: Int = 0,
    val consecutiveLosses: Int = 0,
    val lastReasonBn: String = "শুরু করার জন্য প্রস্তুত। কন্ট্রোল, অ্যানালাইসিস ও ডেমো ট্রেড/লগ মডিউল সক্রিয়।",
    val lastCertainty: CertaintyLevel = CertaintyLevel.CERTAIN,
    val pendingQuestion: PendingQuestion? = null,
    val lastCounterDateKey: String = "",
    val workSessionStartMs: Long? = null,
    val breakEndsAtMs: Long? = null,
    val registeredSubAgents: List<SubAgentInfo> = emptyList()
)

class AgentOrchestrator(
    private val context: Context,
    private val repository: HelpMeBroRepository
) {
    val controlModule = ControlModule(context)
    val analysisModule = AnalysisModule()
    val tradeLogModule = TradeLogModule()
    val futureVoiceProvider: VoiceInputProvider = FutureVoiceInputStub()

    private val subAgents: List<SubAgent> = listOf(controlModule, analysisModule, tradeLogModule)
    private var autoScanJob: Job? = null

    private val _state = MutableStateFlow(
        OrchestratorState(registeredSubAgents = subAgents.map { it.info } + phoneAssistantSubAgents)
    )
    val state: StateFlow<OrchestratorState> = _state.asStateFlow()

    init {
        AgentForegroundService.onKillSwitchPressed = {
            autoScanJob?.cancel()
            autoScanJob = null
            _state.update {
                it.copy(
                    runState = AgentRunState.KILLED,
                    isDemoVerified = false,
                    autoScanActive = false,
                    openDemoTrade = null,
                    pendingQuestion = null,
                    lastCertainty = CertaintyLevel.CERTAIN,
                    lastReasonBn = "নোটিফিকেশন কিল-সুইচ চাপা হয়েছে — এজেন্ট সাথে সাথে বন্ধ।"
                )
            }
        }
    }

    fun syncPairsFromSettings(pairsCsv: String) {
        val pairs = parsePairs(pairsCsv)
        _state.update { curr ->
            val existingByName = curr.pairStatuses.associateBy { it.pair }
            val updatedList = pairs.map { p -> existingByName[p] ?: PairScanStatus(pair = p) }
            val safeIndex = curr.currentPairIndex.coerceIn(0, (pairs.size - 1).coerceAtLeast(0))
            curr.copy(
                pairStatuses = updatedList,
                currentPairIndex = safeIndex,
                currentPair = pairs.getOrElse(safeIndex) { pairs.first() }
            )
        }
    }

    fun setScanIntervalSec(seconds: Int) {
        _state.update { it.copy(scanIntervalSec = seconds.coerceIn(2, 60)) }
    }

    /**
     * Reconstructs today's trade count, consecutive loss streak, and skipped pair count from Room DB logs
     * so restarting the app mid-day never silently resets hard safety limits.
     */
    fun hydrateTodayCountersFromLogs(allLogs: List<com.example.data.local.AgentLogEntity>) {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val today = fmt.format(java.util.Date())
        val todayLogs = allLogs
            .filter { fmt.format(java.util.Date(it.timestamp)) == today }
            .sortedBy { it.timestamp }

        val tradesToday = todayLogs.count { it.result == "WIN" || it.result == "LOSS" }
        val skippedToday = todayLogs.count { it.result == "SKIPPED" }

        var lossStreak = 0
        for (entry in todayLogs.asReversed()) {
            when (entry.result) {
                "LOSS" -> lossStreak++
                "WIN" -> break
                else -> Unit
            }
        }

        _state.update {
            it.copy(
                dailyTradesTaken = tradesToday,
                consecutiveLosses = lossStreak,
                totalSkippedSignals = skippedToday,
                lastCounterDateKey = today
            )
        }
    }

    suspend fun startAgent(settings: AgentSettingsEntity) {
        ensureDailyCounterFresh()
        syncPairsFromSettings(settings.pairsCsv)
        val pairs = parsePairs(settings.pairsCsv)
        val startPair = pairs.getOrElse(_state.value.currentPairIndex) { pairs.first() }
        subAgents.forEach { it.onStart() }
        AgentForegroundService.start(
            context = context,
            statusText = "ডেমো মনিটর চলছে • পেয়ার: $startPair",
            heartbeatEnabled = settings.heartbeatEnabled
        )
        _state.update {
            it.copy(
                runState = AgentRunState.RUNNING,
                currentPair = startPair,
                recoveryAttempts = 0,
                pendingQuestion = null,
                workSessionStartMs = it.workSessionStartMs ?: System.currentTimeMillis(),
                breakEndsAtMs = null,
                lastCertainty = CertaintyLevel.CERTAIN,
                lastReasonBn = "এজেন্ট চালু হয়েছে (ফোরগ্রাউন্ড সার্ভিস, WakeLock ও ৩টি মডিউল সক্রিয়)।"
            )
        }
        repository.recordLog(
            module = "অর্কেস্ট্রেটর",
            action = "এজেন্ট চালু",
            pair = startPair,
            result = "INFO",
            certainty = CertaintyLevel.CERTAIN.code,
            reason = "ব্যবহারকারীর নির্দেশে শুধু ডেমো মোডে মনিটর চালু হলো।"
        )
    }

    suspend fun emergencyKillSwitch(source: String = "ড্যাশবোর্ড কিল-সুইচ") {
        autoScanJob?.cancel()
        autoScanJob = null
        AgentForegroundService.stop(context)
        subAgents.forEach { it.onStop() }
        tradeLogModule.resetCooldowns()
        _state.update {
            it.copy(
                runState = AgentRunState.KILLED,
                isDemoVerified = false,
                autoScanActive = false,
                openDemoTrade = null,
                pendingQuestion = null,
                breakEndsAtMs = null,
                lastCertainty = CertaintyLevel.CERTAIN,
                lastReasonBn = "$source দ্বারা এজেন্ট তাৎক্ষণিক বন্ধ করা হয়েছে।"
            )
        }
        repository.recordLog(
            module = "অর্কেস্ট্রেটর",
            action = "কিল-সুইচ STOP",
            result = "HALTED",
            certainty = CertaintyLevel.CERTAIN.code,
            reason = "$source চেপে সব অ্যাকশন ও অটো-স্ক্যান সাথে সাথে বন্ধ করা হয়েছে।"
        )
        AgentForegroundService.sendHeartbeatNotification(
            context,
            "কিল-সুইচ সক্রিয়: Help Me Bro সাথে সাথে বন্ধ হয়েছে।",
            title = "Help Me Bro — বন্ধ"
        )
    }

    /**
     * Starts a resilient background scan cycle rotating through all configured pairs.
     * Skips no-signal pairs immediately on each tick; halts on safety/limit/conflict/12h break.
     */
    fun startAutoScanLoop(
        scope: CoroutineScope,
        settingsProvider: () -> AgentSettingsEntity,
        useSimulatorFallback: Boolean
    ) {
        autoScanJob?.cancel()
        autoScanJob = scope.launch {
            val s0 = settingsProvider()
            if (_state.value.runState != AgentRunState.RUNNING) {
                startAgent(s0)
            }
            if (!_state.value.isDemoVerified && useSimulatorFallback) {
                verifyDemoScreen(
                    ScreenSnapshot(
                        packageName = s0.apexPulsePackageName,
                        urlHint = s0.quotexDemoUrl,
                        visibleTexts = listOf("DEMO ACCOUNT", "DEMO BALANCE", _state.value.currentPair),
                        isSimulated = true
                    )
                )
            }
            _state.update {
                it.copy(
                    autoScanActive = true,
                    lastReasonBn = "অটো পেয়ার স্ক্যান লুপ চালু হয়েছে (প্রতি ${it.scanIntervalSec} সেকেন্ডে)।"
                )
            }

            while (isActive) {
                val curr = _state.value
                val s = settingsProvider()

                if (curr.runState != AgentRunState.RUNNING) {
                    stopAutoScanLoopInternal("নিরাপত্তা বা ব্যবহারকারীর কারণে অটো-স্ক্যান বন্ধ হলো।")
                    break
                }

                // 12-hour scheduled break enforcement
                val startedAt = curr.workSessionStartMs
                if (startedAt != null) {
                    val workedMs = System.currentTimeMillis() - startedAt
                    val maxWorkMs = s.workHoursBeforeBreak * 60 * 60 * 1000L
                    if (workedMs >= maxWorkMs) {
                        startScheduledBreak(s)
                        stopAutoScanLoopInternal("${s.workHoursBeforeBreak} ঘণ্টা পূর্ণ — বিরতি শুরু হয়েছে।")
                        break
                    }
                }

                // Execute one pair scan step
                val simulatedSnap = if (useSimulatorFallback) {
                    ScreenSnapshot(
                        packageName = s.apexPulsePackageName,
                        urlHint = s.quotexDemoUrl,
                        visibleTexts = listOf(curr.currentPair, "NO SIGNAL", "SCANNING", "1.08420"),
                        isSimulated = true
                    )
                } else null

                scanSnapshotAndProcess(s, simulatedSnap, autoAdvanceIfNoSignal = true)

                delay(_state.value.scanIntervalSec * 1000L)
            }
        }
    }

    fun pauseAutoScanLoop() {
        autoScanJob?.cancel()
        autoScanJob = null
        _state.update {
            it.copy(
                autoScanActive = false,
                lastCertainty = CertaintyLevel.CERTAIN,
                lastReasonBn = "অটো পেয়ার স্ক্যান বিরত রাখা হয়েছে।"
            )
        }
    }

    private fun stopAutoScanLoopInternal(reason: String) {
        autoScanJob = null
        _state.update { it.copy(autoScanActive = false, lastReasonBn = reason) }
    }

    suspend fun openQuotexDemo(settings: AgentSettingsEntity) {
        val result = controlModule.openQuotexDemoInChrome(settings.quotexDemoUrl)
        _state.update { it.copy(lastCertainty = result.certainty, lastReasonBn = result.messageBn) }
        repository.recordLog(
            module = "কন্ট্রোল মডিউল",
            action = "Quotex ডেমো খোলা",
            result = if (result.success) "INFO" else "HALTED",
            certainty = result.certainty.code,
            reason = result.messageBn
        )
    }

    suspend fun openApexPulse(settings: AgentSettingsEntity) {
        val result = controlModule.openApexPulseApp(settings.apexPulsePackageName)
        _state.update { it.copy(lastCertainty = result.certainty, lastReasonBn = result.messageBn) }
        repository.recordLog(
            module = "কন্ট্রোল মডিউল",
            action = "ApexPulse খোলা",
            result = if (result.success) "INFO" else "HALTED",
            certainty = result.certainty.code,
            reason = result.messageBn
        )
    }

    suspend fun verifyDemoScreen(snapshotOverride: ScreenSnapshot? = null) {
        val isSim = snapshotOverride?.isSimulated == true
        val result = controlModule.verifyCurrentScreen(snapshotOverride)
        when (val gate = result.gateResult) {
            is DemoGateResult.DemoVerified -> {
                _state.update {
                    it.copy(
                        isDemoVerified = true,
                        recoveryAttempts = 0,
                        pendingQuestion = null,
                        lastCertainty = gate.certainty,
                        lastReasonBn = gate.reasonBn
                    )
                }
                repository.recordLog(
                    module = "কন্ট্রোল মডিউল",
                    action = "ডেমো মোড যাচাই",
                    pair = _state.value.currentPair,
                    result = "VERIFIED",
                    certainty = gate.certainty.code,
                    reason = gate.reasonBn,
                    isSimulated = isSim
                )
            }
            is DemoGateResult.RealModeBlocked -> {
                autoScanJob?.cancel()
                autoScanJob = null
                AgentForegroundService.stop(context)
                _state.update {
                    it.copy(
                        runState = AgentRunState.HALTED_SAFETY,
                        isDemoVerified = false,
                        autoScanActive = false,
                        openDemoTrade = null,
                        pendingQuestion = PendingQuestion(
                            questionBn = "স্ক্রিনে রিয়েল মোড পাওয়া গেছে! আপনি কি নিজে ডেমো মোডে বদলে দিয়েছেন?",
                            contextBn = gate.reasonBn
                        ),
                        lastCertainty = gate.certainty,
                        lastReasonBn = gate.reasonBn
                    )
                }
                repository.recordLog(
                    module = "নিরাপত্তা গেট",
                    action = "রিয়েল মোড ব্লক!",
                    pair = _state.value.currentPair,
                    result = "HALTED",
                    certainty = gate.certainty.code,
                    reason = gate.reasonBn,
                    isSimulated = isSim
                )
                AgentForegroundService.sendHeartbeatNotification(
                    context,
                    gate.reasonBn,
                    title = "সতর্কতা: রিয়েল মোড ধরা পড়েছে!"
                )
            }
            is DemoGateResult.Uncertain -> {
                autoScanJob?.cancel()
                autoScanJob = null
                _state.update {
                    it.copy(
                        runState = AgentRunState.HALTED_UNCERTAIN,
                        isDemoVerified = false,
                        autoScanActive = false,
                        pendingQuestion = PendingQuestion(
                            questionBn = gate.questionBn,
                            contextBn = gate.reasonBn
                        ),
                        lastCertainty = gate.certainty,
                        lastReasonBn = gate.reasonBn
                    )
                }
                repository.recordLog(
                    module = "অর্কেস্ট্রেটর",
                    action = "অস্পষ্ট স্ক্রিনে বিরতি",
                    pair = _state.value.currentPair,
                    result = "HALTED",
                    certainty = gate.certainty.code,
                    reason = "${gate.reasonBn} প্রশ্ন: ${gate.questionBn}",
                    isSimulated = isSim
                )
            }
            null -> Unit
        }
    }

    /**
     * Core Phase 2 pipeline:
     * Reads ApexPulse snapshot -> runs AnalysisModule -> skips NO_SIGNAL immediately OR opens Demo-only entry via TradeLogModule.
     */
    suspend fun scanSnapshotAndProcess(
        settings: AgentSettingsEntity,
        snapshotOverride: ScreenSnapshot? = null,
        autoAdvanceIfNoSignal: Boolean = true
    ) {
        syncPairsFromSettings(settings.pairsCsv)
        val pairs = parsePairs(settings.pairsCsv)
        val snap = snapshotOverride
            ?: com.example.core.service.AccessibilityBridge.requestImmediateScreenRead()
            ?: com.example.core.service.AccessibilityBridge.latestSnapshot.value

        if (snap == null) {
            attemptRecovery(isSimulated = false)
            return
        }

        // Mark pair scanning visually
        updatePairStatus(_state.value.currentPair) {
            it.copy(state = PairScanState.SCANNING, scansCount = it.scansCount + 1, lastUpdatedMs = System.currentTimeMillis())
        }

        val parsed = analysisModule.parseSnapshot(
            snapshot = snap,
            configuredPairs = pairs,
            fallbackPair = _state.value.currentPair
        )

        _state.update { it.copy(lastParsedSignal = parsed) }

        when (parsed.direction) {
            SignalDirection.CONFLICT -> {
                autoScanJob?.cancel()
                autoScanJob = null
                updatePairStatus(parsed.pair) {
                    it.copy(state = PairScanState.CONFLICT_HALT, lastPrice = parsed.entryPrice, lastUpdatedMs = System.currentTimeMillis())
                }
                _state.update {
                    it.copy(
                        runState = AgentRunState.HALTED_UNCERTAIN,
                        autoScanActive = false,
                        pendingQuestion = PendingQuestion(
                            questionBn = parsed.questionBn ?: "সিগন্যাল অস্পষ্ট — কী করবো?",
                            contextBn = parsed.reasonBn
                        ),
                        lastCertainty = parsed.certainty,
                        lastReasonBn = parsed.reasonBn
                    )
                }
                repository.recordLog(
                    module = "অ্যানালাইসিস মডিউল",
                    action = "অস্পষ্ট সিগন্যাল (বিরতি)",
                    pair = parsed.pair,
                    entryPrice = parsed.entryPrice,
                    result = "HALTED",
                    certainty = parsed.certainty.code,
                    reason = parsed.reasonBn,
                    isSimulated = parsed.isSimulated
                )
            }

            SignalDirection.NONE -> {
                updatePairStatus(parsed.pair) {
                    it.copy(
                        state = PairScanState.NO_SIGNAL_SKIPPED,
                        skippedCount = it.skippedCount + 1,
                        lastPrice = parsed.entryPrice,
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
                _state.update { it.copy(totalSkippedSignals = it.totalSkippedSignals + 1) }
                if (autoAdvanceIfNoSignal) {
                    cycleNextPair(settings, parsed.reasonBn, isSimulated = parsed.isSimulated)
                } else {
                    _state.update { it.copy(lastCertainty = parsed.certainty, lastReasonBn = parsed.reasonBn) }
                    repository.recordLog(
                        module = "অ্যানালাইসিস মডিউল",
                        action = "নো-সিগন্যাল স্কিপ",
                        pair = parsed.pair,
                        entryPrice = parsed.entryPrice,
                        result = "SKIPPED",
                        certainty = parsed.certainty.code,
                        reason = parsed.reasonBn,
                        isSimulated = parsed.isSimulated
                    )
                }
            }

            SignalDirection.UP, SignalDirection.DOWN -> {
                updatePairStatus(parsed.pair) {
                    it.copy(
                        state = if (parsed.direction == SignalDirection.UP) PairScanState.SIGNAL_UP else PairScanState.SIGNAL_DOWN,
                        lastPrice = parsed.entryPrice,
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }

                // Auto-verify simulated Demo mode ONLY for explicitly simulated signals
                if (parsed.isSimulated && !_state.value.isDemoVerified) {
                    verifyDemoScreen(
                        ScreenSnapshot(
                            packageName = settings.apexPulsePackageName,
                            urlHint = settings.quotexDemoUrl,
                            visibleTexts = listOf("DEMO ACCOUNT", "DEMO BALANCE", parsed.pair),
                            isSimulated = true
                        )
                    )
                }

                val decision = tradeLogModule.evaluateAndOpenDemoEntry(
                    signal = parsed,
                    isDemoVerified = _state.value.isDemoVerified,
                    hasOpenTrade = _state.value.openDemoTrade != null,
                    dailyTradesTaken = _state.value.dailyTradesTaken,
                    dailyMaxTrades = settings.dailyMaxTrades,
                    consecutiveLosses = _state.value.consecutiveLosses,
                    maxConsecutiveLosses = settings.maxConsecutiveLosses
                )

                when (decision) {
                    is DemoEntryDecision.Opened -> {
                        val trade = decision.trade
                        _state.update {
                            it.copy(
                                openDemoTrade = trade,
                                lastCertainty = trade.certainty,
                                lastReasonBn = "ডেমো ${trade.direction.name} এন্ট্রি খোলা হয়েছে • ${trade.pair} @ ${trade.entryPrice}"
                            )
                        }
                        repository.recordLog(
                            module = "ট্রেড ও লগ মডিউল",
                            action = "ডেমো এন্ট্রি খোলা (${trade.direction.name})",
                            pair = trade.pair,
                            signalDirection = trade.direction.name,
                            entryPrice = trade.entryPrice,
                            result = "INFO",
                            certainty = trade.certainty.code,
                            reason = trade.reasonBn,
                            isSimulated = trade.isSimulated
                        )
                    }
                    is DemoEntryDecision.Rejected -> {
                        if (decision.isSafetyHalt) {
                            autoScanJob?.cancel()
                            autoScanJob = null
                            AgentForegroundService.stop(context)
                        }
                        _state.update {
                            it.copy(
                                runState = if (decision.isSafetyHalt) AgentRunState.HALTED_SAFETY else it.runState,
                                autoScanActive = if (decision.isSafetyHalt) false else it.autoScanActive,
                                lastCertainty = CertaintyLevel.CERTAIN,
                                lastReasonBn = decision.reasonBn
                            )
                        }
                        repository.recordLog(
                            module = "ট্রেড ও লগ মডিউল",
                            action = if (decision.isSafetyHalt) "এন্ট্রি ব্লক (নিরাপত্তা)" else "এন্ট্রি অপেক্ষা/কুলডাউন",
                            pair = parsed.pair,
                            signalDirection = parsed.direction.name,
                            entryPrice = parsed.entryPrice,
                            result = if (decision.isSafetyHalt) "HALTED" else "SKIPPED",
                            certainty = CertaintyLevel.CERTAIN.code,
                            reason = decision.reasonBn,
                            isSimulated = parsed.isSimulated
                        )
                    }
                }
            }
        }
    }

    suspend fun settleOpenDemoTrade(
        settings: AgentSettingsEntity,
        outcome: DemoTradeOutcome,
        exitPrice: String = ""
    ) {
        val trade = _state.value.openDemoTrade ?: return
        val isCountedTrade = outcome == DemoTradeOutcome.WIN || outcome == DemoTradeOutcome.LOSS
        val newTrades = if (isCountedTrade) _state.value.dailyTradesTaken + 1 else _state.value.dailyTradesTaken
        val newLosses = when (outcome) {
            DemoTradeOutcome.WIN -> 0
            DemoTradeOutcome.LOSS -> _state.value.consecutiveLosses + 1
            DemoTradeOutcome.SKIPPED -> _state.value.consecutiveLosses
        }

        val exitNote = if (exitPrice.isNotBlank()) " → এক্সিট $exitPrice" else ""
        var reason = "ডেমো ${trade.direction.name} (${trade.pair}, এন্ট্রি ${trade.entryPrice}$exitNote): ${outcome.labelBn}।"

        repository.recordLog(
            module = "ট্রেড ও লগ মডিউল",
            action = "ডেমো ফলাফল (${trade.direction.name})",
            pair = trade.pair,
            signalDirection = trade.direction.name,
            entryPrice = trade.entryPrice,
            result = outcome.resultCode,
            certainty = trade.certainty.code,
            reason = reason,
            isSimulated = trade.isSimulated
        )

        var newRunState = _state.value.runState
        var keepScanning = _state.value.autoScanActive

        if (isCountedTrade && newTrades >= settings.dailyMaxTrades) {
            newRunState = AgentRunState.HALTED_SAFETY
            keepScanning = false
            autoScanJob?.cancel()
            autoScanJob = null
            reason = "ডেইলি সর্বোচ্চ ট্রেড সীমা ($newTrades/${settings.dailyMaxTrades}) ছুঁয়েছে — এজেন্ট থামানো হয়েছে।"
            AgentForegroundService.stop(context)
            AgentForegroundService.sendHeartbeatNotification(context, reason, "সীমা পূর্ণ: এজেন্ট থেমেছে")
        } else if (newLosses >= settings.maxConsecutiveLosses) {
            newRunState = AgentRunState.HALTED_SAFETY
            keepScanning = false
            autoScanJob?.cancel()
            autoScanJob = null
            reason = "টানা লসের সীমা ($newLosses/${settings.maxConsecutiveLosses}) ছুঁয়েছে — এজেন্ট থামানো হয়েছে।"
            AgentForegroundService.stop(context)
            AgentForegroundService.sendHeartbeatNotification(context, reason, "লস সীমা: এজেন্ট থেমেছে")
        }

        _state.update {
            it.copy(
                runState = newRunState,
                autoScanActive = keepScanning,
                openDemoTrade = null,
                dailyTradesTaken = newTrades,
                consecutiveLosses = newLosses,
                lastCertainty = CertaintyLevel.CERTAIN,
                lastReasonBn = reason
            )
        }
    }

    suspend fun cycleNextPair(
        settings: AgentSettingsEntity,
        reason: String = "সিগন্যাল নেই, তাই পরের পেয়ারে যাওয়া হলো।",
        isSimulated: Boolean = false
    ) {
        val pairs = parsePairs(settings.pairsCsv)
        val (nextIdx, nextPair) = analysisModule.pickNextPair(pairs, _state.value.currentPairIndex)
        _state.update {
            it.copy(
                currentPairIndex = nextIdx,
                currentPair = nextPair,
                lastCertainty = CertaintyLevel.CERTAIN,
                lastReasonBn = "নতুন পেয়ার: $nextPair — $reason"
            )
        }
        repository.recordLog(
            module = "অ্যানালাইসিস মডিউল",
            action = "পেয়ার বদল",
            pair = nextPair,
            result = "SKIPPED",
            certainty = CertaintyLevel.CERTAIN.code,
            reason = reason,
            isSimulated = isSimulated
        )
    }

    suspend fun attemptRecovery(isSimulated: Boolean = false) {
        val nextAttempt = _state.value.recoveryAttempts + 1
        if (nextAttempt >= _state.value.maxRecoveryAttempts) {
            autoScanJob?.cancel()
            autoScanJob = null
            AgentForegroundService.stop(context)
            val msg = "টানা ৩ বার রিকভারির চেষ্টা ব্যর্থ হয়েছে। নিরাপত্তার জন্য এজেন্ট থেমে আপনাকে জানাচ্ছে।"
            _state.update {
                it.copy(
                    runState = AgentRunState.HALTED_SAFETY,
                    autoScanActive = false,
                    recoveryAttempts = nextAttempt,
                    pendingQuestion = PendingQuestion(
                        questionBn = "স্ক্রিন আটকে গেছে। আমি কি ApexPulse নতুন করে খুলবো নাকি আপনি দেখবেন?",
                        contextBn = msg
                    ),
                    lastCertainty = CertaintyLevel.CERTAIN,
                    lastReasonBn = msg
                )
            }
            repository.recordLog(
                module = "অর্কেস্ট্রেটর",
                action = "রিকভারি ব্যর্থ (৩/৩)",
                pair = _state.value.currentPair,
                result = "HALTED",
                certainty = CertaintyLevel.CERTAIN.code,
                reason = msg,
                isSimulated = isSimulated
            )
            AgentForegroundService.sendHeartbeatNotification(context, msg, "Help Me Bro — রিকভারি ব্যর্থ")
        } else {
            val msg = "স্ক্রিন সাড়া দিচ্ছে না — রিকভারি চেষ্টা ($nextAttempt/৩) চালানো হচ্ছে।"
            _state.update {
                it.copy(
                    recoveryAttempts = nextAttempt,
                    lastCertainty = CertaintyLevel.ASSUMPTION,
                    lastReasonBn = msg
                )
            }
            repository.recordLog(
                module = "অর্কেস্ট্রেটর",
                action = "রিকভারি চেষ্টা ($nextAttempt/৩)",
                pair = _state.value.currentPair,
                result = "RECOVERY",
                certainty = CertaintyLevel.ASSUMPTION.code,
                reason = msg,
                isSimulated = isSimulated
            )
        }
    }

    suspend fun startScheduledBreak(settings: AgentSettingsEntity) {
        autoScanJob?.cancel()
        autoScanJob = null
        val endsAt = System.currentTimeMillis() + (settings.breakDurationMinutes * 60_000L)
        AgentForegroundService.stop(context)
        val msg = "${settings.workHoursBeforeBreak} ঘণ্টা কাজের পর ${settings.breakDurationMinutes} মিনিটের বিরতি নেওয়া হয়েছে।"
        _state.update {
            it.copy(
                runState = AgentRunState.ON_BREAK,
                autoScanActive = false,
                workSessionStartMs = null,
                breakEndsAtMs = endsAt,
                lastCertainty = CertaintyLevel.CERTAIN,
                lastReasonBn = msg
            )
        }
        repository.recordLog(
            module = "অর্কেস্ট্রেটর",
            action = "বিরতি শুরু",
            result = "INFO",
            certainty = CertaintyLevel.CERTAIN.code,
            reason = msg
        )
    }

    suspend fun resumeFromBreak(settings: AgentSettingsEntity) {
        _state.update { it.copy(breakEndsAtMs = null, workSessionStartMs = System.currentTimeMillis()) }
        startAgent(settings)
    }

    private fun ensureDailyCounterFresh() {
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            .format(java.util.Date())
        if (_state.value.lastCounterDateKey.isNotBlank() && _state.value.lastCounterDateKey != today) {
            _state.update {
                it.copy(
                    dailyTradesTaken = 0,
                    consecutiveLosses = 0,
                    totalSkippedSignals = 0,
                    lastCounterDateKey = today
                )
            }
        } else if (_state.value.lastCounterDateKey.isBlank()) {
            _state.update { it.copy(lastCounterDateKey = today) }
        }
    }

    suspend fun dismissPendingQuestion(answerBn: String) {
        _state.update {
            it.copy(
                runState = if (it.runState == AgentRunState.HALTED_UNCERTAIN) AgentRunState.IDLE else it.runState,
                pendingQuestion = null,
                lastCertainty = CertaintyLevel.CERTAIN,
                lastReasonBn = "আপনার উত্তর পাওয়া গেছে: $answerBn"
            )
        }
        repository.recordLog(
            module = "অর্কেস্ট্রেটর",
            action = "ব্যবহারকারীর উত্তর",
            result = "INFO",
            certainty = CertaintyLevel.CERTAIN.code,
            reason = answerBn
        )
    }

    fun triggerTestHeartbeat() {
        AgentForegroundService.sendHeartbeatNotification(
            context,
            "বেঁচে আছি! অবস্থা: ${_state.value.runState.labelBn} • পেয়ার: ${_state.value.currentPair}"
        )
    }

    private fun updatePairStatus(pair: String, transform: (PairScanStatus) -> PairScanStatus) {
        _state.update { curr ->
            val exists = curr.pairStatuses.any { it.pair == pair }
            val list = if (exists) {
                curr.pairStatuses.map { if (it.pair == pair) transform(it) else it }
            } else {
                curr.pairStatuses + transform(PairScanStatus(pair = pair))
            }
            curr.copy(pairStatuses = list)
        }
    }

    fun parsePairs(csv: String): List<String> {
        val list = csv.split(',').map { it.trim() }.filter { it.isNotBlank() }
        return list.ifEmpty { listOf("EUR/USD (OTC)", "GBP/USD (OTC)") }
    }
}
