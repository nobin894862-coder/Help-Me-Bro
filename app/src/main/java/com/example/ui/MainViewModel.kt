package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.agent.AgentOrchestrator
import com.example.core.agent.DemoTradeOutcome
import com.example.core.agent.OrchestratorState
import com.example.core.agent.ScreenSnapshot
import com.example.core.ai.AiNotConfiguredException
import com.example.core.ai.DirectGeminiApiException
import com.example.core.ai.FirebaseSafetyGuard
import com.example.core.ai.GeminiOperatorClient
import com.example.core.ai.HelpMeBroWakeWordDetector
import com.example.core.ai.WakeWordStateHolder
import com.example.core.safety.ApiKeySecureVault
import com.example.core.safety.SecretRedactor
import com.example.core.service.DailyReportReceiver
import com.example.core.voice.AndroidVoiceManager
import com.example.core.voice.VoiceUiState
import com.example.core.service.AccessibilityBridge
import com.example.core.stats.ExportManager
import com.example.core.stats.PerformanceCalculator
import com.example.core.stats.PerformanceSummary
import com.example.ui.theme.appStringsFor
import com.example.data.local.AgentLogEntity
import com.example.data.local.AgentSettingsEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.HelpMeBroDatabase
import com.example.data.local.HelpMeBroRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ChatSendState {
    data object Idle : ChatSendState
    data object Loading : ChatSendState
    data class Streaming(val partialText: String) : ChatSendState
    data class Error(val messageBn: String) : ChatSendState
}

sealed interface ReportAiState {
    data object Idle : ReportAiState
    data object Loading : ReportAiState
    data class Ready(val text: String) : ReportAiState
    data class Error(val messageBn: String) : ReportAiState
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val database = HelpMeBroDatabase.getInstance(application)
    private val repository = HelpMeBroRepository(database.dao())
    private val orchestrator = AgentOrchestrator(application.applicationContext, repository)
    private val geminiClient = GeminiOperatorClient(application.applicationContext)
    private val voiceManager = AndroidVoiceManager(application.applicationContext)

    val orchestratorState: StateFlow<OrchestratorState> = orchestrator.state
    val isAccessibilityConnected: StateFlow<Boolean> = AccessibilityBridge.isConnected
    val voiceUiState: StateFlow<VoiceUiState> = voiceManager.uiState
    val hasConfiguredApiKey: StateFlow<Boolean> = ApiKeySecureVault.hasConfiguredKey
    val maskedApiKeyPreview: StateFlow<String> = ApiKeySecureVault.maskedKeyPreview

    val settings: StateFlow<AgentSettingsEntity> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AgentSettingsEntity())

    val logs: StateFlow<List<AgentLogEntity>> = repository.allLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val chatMessages: StateFlow<List<ChatMessageEntity>> = repository.chatMessages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val performanceSummary: StateFlow<PerformanceSummary> = combine(logs, settings) { allLogs, s ->
        PerformanceCalculator.compute(allLogs, s.payoutPercent)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        PerformanceCalculator.compute(emptyList(), 85.0)
    )

    private val _chatSendState = MutableStateFlow<ChatSendState>(ChatSendState.Idle)
    val chatSendState: StateFlow<ChatSendState> = _chatSendState.asStateFlow()

    private val _reportAiState = MutableStateFlow<ReportAiState>(ReportAiState.Idle)
    val reportAiState: StateFlow<ReportAiState> = _reportAiState.asStateFlow()

    private val prefs = application.getSharedPreferences("help_me_bro_ui_prefs", Context.MODE_PRIVATE)

    private val _showOnboarding = MutableStateFlow(!prefs.getBoolean(KEY_ONBOARDING_DONE, false))
    val showOnboarding: StateFlow<Boolean> = _showOnboarding.asStateFlow()

    private val _dailyReminderEnabled = MutableStateFlow(prefs.getBoolean(KEY_DAILY_REMINDER, false))
    val dailyReminderEnabled: StateFlow<Boolean> = _dailyReminderEnabled.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    init {
        ApiKeySecureVault.init(application.applicationContext)
        viewModelScope.launch {
            settings.collect { s ->
                orchestrator.syncPairsFromSettings(s.pairsCsv)
            }
        }
        viewModelScope.launch {
            logs.collect { allLogs ->
                orchestrator.hydrateTodayCountersFromLogs(allLogs)
            }
        }
        viewModelScope.launch {
            voiceManager.observeTranscripts().collect { transcript ->
                sendChatMessage(transcript, imageUri = null, speakReplyAloud = true)
            }
        }
    }

    fun isFirebaseAiReady(): Boolean =
        FirebaseSafetyGuard.isFirebaseAvailable(getApplication())

    fun saveGeminiApiKey(rawKey: String) {
        val cleaned = rawKey.trim()
        val isEn = WakeWordStateHolder.uiState.value.selectedLanguage == com.example.core.ai.AgentLanguage.ENGLISH
        if (cleaned.isEmpty()) {
            _toastMessage.value = if (isEn) "Please enter a valid Gemini API key." else "অনুগ্রহ করে একটি বৈধ Gemini API Key লিখুন।"
            return
        }
        ApiKeySecureVault.saveGeminiApiKey(getApplication(), cleaned)
        _toastMessage.value = if (isEn) {
            "Gemini API key saved securely."
        } else {
            "Gemini API Key নিরাপদভাবে সংরক্ষিত হয়েছে।"
        }
    }

    fun clearGeminiApiKey() {
        ApiKeySecureVault.clearGeminiApiKey(getApplication())
        val isEn = WakeWordStateHolder.uiState.value.selectedLanguage == com.example.core.ai.AgentLanguage.ENGLISH
        _toastMessage.value = if (isEn) {
            "Saved Gemini API key removed."
        } else {
            "সংরক্ষিত Gemini API Key মুছে ফেলা হয়েছে।"
        }
    }

    fun openOnboarding() {
        _showOnboarding.value = true
    }

    fun dismissOnboarding() {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
        _showOnboarding.value = false
    }

    fun completeOnboarding(updated: AgentSettingsEntity) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
        _showOnboarding.value = false
        saveSettings(updated)
    }

    fun setDailyReportReminder(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DAILY_REMINDER, enabled).apply()
        _dailyReminderEnabled.value = enabled
        if (enabled) {
            DailyReportReceiver.scheduleDailyReminder(getApplication(), hourOfDay = 21, minute = 0)
            _toastMessage.value = "প্রতিদিন রাত ৯:০০ টায় বাংলা রিপোর্ট রিমাইন্ডার চালু হয়েছে।"
        } else {
            DailyReportReceiver.cancelDailyReminder(getApplication())
            _toastMessage.value = "দৈনিক রিপোর্ট রিমাইন্ডার বন্ধ করা হয়েছে।"
        }
    }

    override fun onCleared() {
        voiceManager.release()
        super.onCleared()
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun showMessage(msg: String) {
        _toastMessage.value = msg
    }

    fun isAccessibilityEnabledInSystem(): Boolean =
        AccessibilityBridge.isServiceEnabledInSettings(getApplication())

    // --- Orchestrator & Control Module ---

    fun startAgent() = viewModelScope.launch {
        orchestrator.startAgent(settings.value)
    }

    fun emergencyKillSwitch() = viewModelScope.launch {
        voiceManager.haltAll()
        orchestrator.emergencyKillSwitch("ড্যাশবোর্ড কিল-সুইচ")
    }

    fun startVoiceListening() {
        voiceManager.startListening()
    }

    fun stopVoiceListening() {
        voiceManager.stopListening()
    }

    fun stopVoiceSpeaking() {
        voiceManager.stopSpeaking()
    }

    fun setVoiceLanguageTag(tag: String) {
        voiceManager.setLanguageTag(tag)
    }

    fun setSpeakRepliesEnabled(enabled: Boolean) {
        voiceManager.setSpeakRepliesEnabled(enabled)
    }

    fun resumeFromBreak() = viewModelScope.launch {
        orchestrator.resumeFromBreak(settings.value)
    }

    fun openQuotexDemo() = viewModelScope.launch {
        orchestrator.openQuotexDemo(settings.value)
    }

    fun openApexPulse() = viewModelScope.launch {
        orchestrator.openApexPulse(settings.value)
    }

    fun verifyLiveScreen() = viewModelScope.launch {
        orchestrator.verifyDemoScreen(null)
    }

    fun cycleNextPair(isSimulated: Boolean = false) = viewModelScope.launch {
        orchestrator.cycleNextPair(settings.value, isSimulated = isSimulated)
    }

    fun startScheduledBreak() = viewModelScope.launch {
        orchestrator.startScheduledBreak(settings.value)
    }

    fun triggerTestHeartbeat() {
        orchestrator.triggerTestHeartbeat()
        _toastMessage.value = "ঘণ্টাভিত্তিক 'বেঁচে আছি' নোটিফিকেশন পাঠানো হয়েছে।"
    }

    fun answerPendingQuestion(answerBn: String) = viewModelScope.launch {
        orchestrator.dismissPendingQuestion(answerBn)
    }

    // --- Phase 2 Analysis Module & Auto-Scan Engine ---

    fun toggleAutoScanLoop() {
        if (orchestratorState.value.autoScanActive) {
            orchestrator.pauseAutoScanLoop()
        } else {
            val useSim = !isAccessibilityConnected.value && settings.value.simulatorEnabled
            orchestrator.startAutoScanLoop(
                scope = viewModelScope,
                settingsProvider = { settings.value },
                useSimulatorFallback = useSim
            )
        }
    }

    fun setScanIntervalSec(sec: Int) {
        orchestrator.setScanIntervalSec(sec)
    }

    fun scanLiveApexPulseScreen() = viewModelScope.launch {
        orchestrator.scanSnapshotAndProcess(settings.value, snapshotOverride = null, autoAdvanceIfNoSignal = true)
    }

    // --- Phase 2 Trade & Log Module (Demo-Only) ---

    fun settleOpenDemoTrade(outcome: DemoTradeOutcome, exitPrice: String = "") = viewModelScope.launch {
        orchestrator.settleOpenDemoTrade(settings.value, outcome, exitPrice)
    }

    // --- Built-in Safe Test Simulator actions ---

    fun simulateDemoVerified() = viewModelScope.launch {
        val currentSettings = settings.value
        val snap = ScreenSnapshot(
            packageName = currentSettings.apexPulsePackageName,
            urlHint = currentSettings.quotexDemoUrl,
            visibleTexts = listOf("DEMO ACCOUNT", "DEMO BALANCE $10,000", orchestratorState.value.currentPair),
            isSimulated = true
        )
        orchestrator.verifyDemoScreen(snap)
    }

    fun simulateRealModeDetected() = viewModelScope.launch {
        val snap = ScreenSnapshot(
            packageName = "com.android.chrome",
            urlHint = "https://qxbroker.com/en/trade",
            visibleTexts = listOf("LIVE ACCOUNT", "REAL BALANCE", "DEPOSIT"),
            isSimulated = true
        )
        orchestrator.verifyDemoScreen(snap)
    }

    fun simulateAmbiguousScreen() = viewModelScope.launch {
        val snap = ScreenSnapshot(
            packageName = "com.android.chrome",
            urlHint = "",
            visibleTexts = listOf("Loading chart...", "Please wait"),
            isSimulated = true
        )
        orchestrator.verifyDemoScreen(snap)
    }

    fun simulateRecoveryAttempt() = viewModelScope.launch {
        orchestrator.attemptRecovery(isSimulated = true)
    }

    fun simulateNoSignalSkip() = viewModelScope.launch {
        val currPair = orchestratorState.value.currentPair
        val snap = ScreenSnapshot(
            packageName = settings.value.apexPulsePackageName,
            urlHint = settings.value.quotexDemoUrl,
            visibleTexts = listOf(currPair, "NO SIGNAL", "SCANNING", "1.08405"),
            isSimulated = true
        )
        orchestrator.scanSnapshotAndProcess(settings.value, snap, autoAdvanceIfNoSignal = true)
    }

    fun simulateConflictingSignal() = viewModelScope.launch {
        val currPair = orchestratorState.value.currentPair
        val snap = ScreenSnapshot(
            packageName = settings.value.apexPulsePackageName,
            urlHint = settings.value.quotexDemoUrl,
            visibleTexts = listOf(currPair, "UP", "DOWN", "1.08420"),
            isSimulated = true
        )
        orchestrator.scanSnapshotAndProcess(settings.value, snap, autoAdvanceIfNoSignal = false)
    }

    fun simulateSignalEntry(direction: String) = viewModelScope.launch {
        val currPair = orchestratorState.value.currentPair
        val samplePrice = if (direction == "UP") "1.08420" else "1.08375"
        val snap = ScreenSnapshot(
            packageName = settings.value.apexPulsePackageName,
            urlHint = settings.value.quotexDemoUrl,
            visibleTexts = listOf("DEMO ACCOUNT", currPair, direction, samplePrice),
            isSimulated = true
        )
        orchestrator.scanSnapshotAndProcess(settings.value, snap, autoAdvanceIfNoSignal = false)
    }

    // --- Settings & Logs ---

    fun saveSettings(updated: AgentSettingsEntity) = viewModelScope.launch {
        repository.updateSettings(updated)
        orchestrator.syncPairsFromSettings(updated.pairsCsv)
        _toastMessage.value = "সেটিংস সংরক্ষিত হয়েছে।"
    }

    fun clearLogs() = viewModelScope.launch {
        repository.clearLogs()
        _reportAiState.value = ReportAiState.Idle
        _toastMessage.value = "সব লগ মুছে ফেলা হয়েছে।"
    }

    fun buildCsvExport(): String = ExportManager.toCsv(logs.value)

    fun buildJsonExport(): String = ExportManager.toJson(logs.value, performanceSummary.value)

    // --- Chat, Screenshot Vision & Wake-Word ---

    fun clearChat() = viewModelScope.launch {
        repository.clearChat()
        _chatSendState.value = ChatSendState.Idle
    }

    fun sendChatMessage(rawText: String, imageUri: Uri?, speakReplyAloud: Boolean = false) {
        val text = rawText.trim()
        if (text.isEmpty() && imageUri == null) return

        viewModelScope.launch {
            val safeUserText = SecretRedactor.redact(text.ifBlank { "[স্ক্রিনশট পাঠানো হয়েছে]" })
            val currentSalutation = settings.value.wakeWordSalutation
            val historyBeforeSend = chatMessages.value

            repository.addChatMessage(
                role = "user",
                text = safeUserText,
                imageUri = imageUri?.toString()
            )

            if (imageUri == null &&
                HelpMeBroWakeWordDetector.matches(text) &&
                HelpMeBroWakeWordDetector.isPureWakeCall(text)
            ) {
                val greeting = HelpMeBroWakeWordDetector.buildGreeting(currentSalutation)
                repository.addChatMessage(
                    role = "model",
                    text = greeting,
                    isWakeWordReply = true
                )
                voiceManager.speak(greeting, force = speakReplyAloud)
                _chatSendState.value = ChatSendState.Idle
                return@launch
            }

            _chatSendState.value = ChatSendState.Loading
            try {
                val bitmap = imageUri?.let {
                    geminiClient.loadSafeBitmapFromUri(getApplication(), it)
                }
                val orch = orchestratorState.value
                val contextBn = "অবস্থা=${orch.runState.labelBn}, অটো-স্ক্যান=${if (orch.autoScanActive) "চালু" else "বন্ধ"}, ডেমো যাচাই=${if (orch.isDemoVerified) "নিশ্চিত" else "অযাচাইকৃত"}, পেয়ার=${orch.currentPair}, ওপেন ডেমো ট্রেড=${orch.openDemoTrade?.let { "${it.direction.name} @ ${it.entryPrice}" } ?: "নেই"}, রিকভারি=${orch.recoveryAttempts}/3, ডেইলি ট্রেড=${orch.dailyTradesTaken}/${settings.value.dailyMaxTrades}"

                val reply = geminiClient.streamChatReply(
                    historyMessages = historyBeforeSend,
                    userText = text,
                    attachedBitmap = bitmap,
                    salutation = currentSalutation,
                    statusContextBn = contextBn,
                    onPartialUpdate = { partial ->
                        _chatSendState.value = ChatSendState.Streaming(SecretRedactor.redact(partial))
                    }
                )
                repository.addChatMessage(
                    role = "model",
                    text = reply,
                    isWakeWordReply = HelpMeBroWakeWordDetector.matches(text)
                )
                if (speakReplyAloud) {
                    voiceManager.speak(reply)
                }
                _chatSendState.value = ChatSendState.Idle
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat timed out", e)
                _chatSendState.value = ChatSendState.Error("উত্তর আসতে বেশি সময় লাগছে — আবার চেষ্টা করুন।")
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiNotConfiguredException) {
                Log.w(TAG, "AI backend not configured for chat", e)
                _chatSendState.value = ChatSendState.Error(localizedMissingKeyMessage())
            } catch (e: DirectGeminiApiException) {
                Log.e(TAG, "Direct Gemini chat failed HTTP ${e.httpCode}", e)
                _chatSendState.value = ChatSendState.Error(mapDirectApiError(e))
            } catch (e: Exception) {
                Log.e(TAG, "Chat AI request failed", e)
                _chatSendState.value = ChatSendState.Error(mapFriendlyAiError(e, isReport = false))
            }
        }
    }

    fun generateAiDailyReport() {
        viewModelScope.launch {
            _reportAiState.value = ReportAiState.Loading
            try {
                val summaryText = geminiClient.generateDailyReportSummary(
                    summary = performanceSummary.value,
                    payoutPercent = settings.value.payoutPercent
                )
                if (summaryText.isNotBlank()) {
                    _reportAiState.value = ReportAiState.Ready(SecretRedactor.redact(summaryText))
                } else {
                    _reportAiState.value = ReportAiState.Error("AI থেকে সারাংশ পাওয়া যায়নি।")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Report AI timed out", e)
                _reportAiState.value = ReportAiState.Error("রিপোর্ট তৈরি করতে সময় শেষ হয়েছে।")
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiNotConfiguredException) {
                Log.w(TAG, "AI backend not configured for report", e)
                _reportAiState.value = ReportAiState.Error(localizedMissingKeyMessage())
            } catch (e: DirectGeminiApiException) {
                Log.e(TAG, "Direct Gemini report failed HTTP ${e.httpCode}", e)
                _reportAiState.value = ReportAiState.Error(mapDirectApiError(e))
            } catch (e: Exception) {
                Log.e(TAG, "Report AI failed", e)
                _reportAiState.value = ReportAiState.Error(mapFriendlyAiError(e, isReport = true))
            }
        }
    }

    private fun localizedMissingKeyMessage(): String =
        appStringsFor(WakeWordStateHolder.uiState.value.selectedLanguage).aiKeyMissingHelpMessage

    private fun mapDirectApiError(e: DirectGeminiApiException): String {
        val strings = appStringsFor(WakeWordStateHolder.uiState.value.selectedLanguage)
        return if (e.httpCode == 401 || e.httpCode == 403 || e.httpCode == 400) {
            strings.aiKeyInvalidError
        } else {
            SecretRedactor.redact("AI সংযোগ ত্রুটি: ${e.message}")
        }
    }

    private fun mapFriendlyAiError(e: Exception, isReport: Boolean): String {
        val msg = e.message.orEmpty()
        if (msg.contains("FirebaseApp", ignoreCase = true) && msg.contains("not initialized", ignoreCase = true)) {
            return localizedMissingKeyMessage()
        }
        val clean = SecretRedactor.redact(e.localizedMessage.orEmpty())
        return if (isReport) {
            if (clean.isNotBlank()) "রিপোর্ট ত্রুটি: $clean" else "রিপোর্ট তৈরি ব্যর্থ হয়েছে।"
        } else {
            if (clean.isNotBlank()) "AI সংযোগ ত্রুটি: $clean" else "AI সার্ভিসে সংযোগ করা যায়নি।"
        }
    }

    companion object {
        private const val TAG = "MainViewModel"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_DAILY_REMINDER = "daily_report_reminder"
    }
}
