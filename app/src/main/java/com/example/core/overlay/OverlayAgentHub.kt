package com.example.core.overlay

import android.content.Context
import com.example.core.agent.OverlayZoneMarker
import com.example.core.safety.SecretRedactor
import com.example.data.local.AgentCorrectionRuleEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AgentStatus(val labelBn: String, val labelEn: String) {
    IDLE("প্রস্তুত (IDLE)", "IDLE"),
    LISTENING("শুনছে (LISTENING)", "LISTENING"),
    PROCESSING("বিশ্লেষণ (PROCESSING)", "PROCESSING"),
    SPEAKING("সাড়া দিচ্ছে (SPEAKING)", "SPEAKING"),
    PAUSED("বিরতিতে (PAUSED)", "PAUSED"),
    CRITICAL("সুরক্ষা বন্ধ (CRITICAL)", "CRITICAL")
}

data class SubAgentNode(
    val id: String,
    val name: String,
    val status: AgentStatus,
    val activeTask: String
)

data class ThoughtLog(
    val timestamp: Long = System.currentTimeMillis(),
    val thought: String
) {
    fun formattedTime(): String {
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }
}

data class ScreenFinding(
    val targetPackage: String = "",
    val headline: String,
    val details: String,
    val spokenAnnouncement: String,
    val confidenceLabel: String = "নিশ্চিত",
    val captureMethod: String = "UI_TREE",
    val appliedRulesCount: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)

data class LiveStepProgress(
    val title: String,
    val stepIndex: Int,
    val totalSteps: Int,
    val detail: String,
    val isWaitingApproval: Boolean = false
)

/**
 * Central interruptible state coordinator for Help Me Bro's Floating Command Orb,
 * Expanded Visual Dashboard, Privacy Shield, Multimodal Screen Findings,
 * Voice Barge-In, Sub-Agent Graph, Thought Logs, and Emergency Kill-Switch.
 */
object OverlayAgentHub {

    @Volatile
    var subAgentScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private set

    @Volatile
    var activeInspectionJob: Job? = null
        private set

    @Volatile
    var activeMacroJob: Job? = null
        private set

    private val _agentStatus = MutableStateFlow(AgentStatus.IDLE)
    val agentStatus: StateFlow<AgentStatus> = _agentStatus.asStateFlow()

    private val _isOverlayVisible = MutableStateFlow(false)
    val isOverlayVisible: StateFlow<Boolean> = _isOverlayVisible.asStateFlow()

    private val _isOverlayExpanded = MutableStateFlow(false)
    val isOverlayExpanded: StateFlow<Boolean> = _isOverlayExpanded.asStateFlow()

    private val _isSensitiveAppBlocked = MutableStateFlow(false)
    val isSensitiveAppBlocked: StateFlow<Boolean> = _isSensitiveAppBlocked.asStateFlow()

    private val _blockedPackageName = MutableStateFlow("")
    val blockedPackageName: StateFlow<String> = _blockedPackageName.asStateFlow()

    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    private val _isPausedByUser = MutableStateFlow(false)
    val isPausedByUser: StateFlow<Boolean> = _isPausedByUser.asStateFlow()

    private val _pauseReason = MutableStateFlow("")
    val pauseReason: StateFlow<String> = _pauseReason.asStateFlow()

    private val _isListeningForCorrection = MutableStateFlow(false)
    val isListeningForCorrection: StateFlow<Boolean> = _isListeningForCorrection.asStateFlow()

    private val _latestFinding = MutableStateFlow<ScreenFinding?>(null)
    val latestFinding: StateFlow<ScreenFinding?> = _latestFinding.asStateFlow()

    private val _savedCorrections = MutableStateFlow<List<AgentCorrectionRuleEntity>>(emptyList())
    val savedCorrections: StateFlow<List<AgentCorrectionRuleEntity>> = _savedCorrections.asStateFlow()

    private val _detectedZones = MutableStateFlow<List<OverlayZoneMarker>>(emptyList())
    val detectedZones: StateFlow<List<OverlayZoneMarker>> = _detectedZones.asStateFlow()

    private val _showZoneMarkers = MutableStateFlow(true)
    val showZoneMarkers: StateFlow<Boolean> = _showZoneMarkers.asStateFlow()

    private val _autoBargeInEnabled = MutableStateFlow(true)
    val autoBargeInEnabled: StateFlow<Boolean> = _autoBargeInEnabled.asStateFlow()

    private val _liveStepProgress = MutableStateFlow<LiveStepProgress?>(null)
    val liveStepProgress: StateFlow<LiveStepProgress?> = _liveStepProgress.asStateFlow()

    private val _voiceAmplitude = MutableStateFlow(0f)
    val voiceAmplitude: StateFlow<Float> = _voiceAmplitude.asStateFlow()

    private val _subAgents = MutableStateFlow(defaultSubAgents(AgentStatus.IDLE))
    val subAgents: StateFlow<List<SubAgentNode>> = _subAgents.asStateFlow()

    private val _thoughtLogs = MutableStateFlow(
        listOf(
            ThoughtLog(thought = "Help Me Bro জিরো-ট্রাস্ট সিস্টেম প্রস্তুত। ম্যানুয়াল চালু বা স্ক্রিন বিশ্লেষণের জন্য অপেক্ষমাণ।")
        )
    )
    val thoughtLogs: StateFlow<List<ThoughtLog>> = _thoughtLogs.asStateFlow()

    @Volatile
    var onStopAudioAndServices: ((Context) -> Unit)? = null

    @Volatile
    var onRemoveOverlayAndNotifyOverride: (() -> Unit)? = null

    @Volatile
    var onInterruptSpeechAndVoice: (() -> Unit)? = null

    @Volatile
    var onRequestScreenScan: ((String?) -> Unit)? = null

    @Volatile
    var onSubmitCorrectionAndRescan: ((String, String) -> Unit)? = null

    @Volatile
    var onStartVoiceInterruption: (() -> Unit)? = null

    @Volatile
    var onSetOverlayFocusable: ((Boolean) -> Unit)? = null

    @Volatile
    var onSetOverlayExpanded: ((Boolean) -> Unit)? = null

    @Volatile
    var onUpdateZoneOverlayWindow: ((List<OverlayZoneMarker>, Boolean) -> Unit)? = null

    @Volatile
    var onOpenDualCameraScreen: (() -> Unit)? = null

    fun publishDetectedZones(zones: List<OverlayZoneMarker>) {
        val redacted = zones.map { it.copy(label = SecretRedactor.redact(it.label).take(22)) }
        _detectedZones.value = redacted
        onUpdateZoneOverlayWindow?.invoke(redacted, _showZoneMarkers.value && !_isSensitiveAppBlocked.value)
    }

    fun setShowZoneMarkers(show: Boolean) {
        _showZoneMarkers.value = show
        onUpdateZoneOverlayWindow?.invoke(_detectedZones.value, show && !_isSensitiveAppBlocked.value)
    }

    fun setAutoBargeInEnabled(enabled: Boolean) {
        _autoBargeInEnabled.value = enabled
        addThought(if (enabled) "Auto Live Barge-In চালু আছে" else "Auto Live Barge-In বন্ধ (শুধু বাটন)")
    }

    fun updateLiveStep(
        title: String,
        stepIndex: Int,
        totalSteps: Int,
        detail: String,
        isWaitingApproval: Boolean = false
    ) {
        val safeTitle = SecretRedactor.redact(title)
        val safeDetail = SecretRedactor.redact(detail)
        _liveStepProgress.value = LiveStepProgress(
            title = safeTitle,
            stepIndex = stepIndex.coerceAtLeast(1),
            totalSteps = totalSteps.coerceAtLeast(1),
            detail = safeDetail,
            isWaitingApproval = isWaitingApproval
        )
        addThought("ধাপ $stepIndex/$totalSteps: $safeDetail")
    }

    fun clearLiveStep() {
        _liveStepProgress.value = null
    }

    fun setVoiceAmplitude(value: Float) {
        _voiceAmplitude.value = value.coerceIn(0f, 1f)
    }

    fun ensureActiveScope(): CoroutineScope {
        return subAgentScope
    }

    fun registerActiveJob(job: Job) {
        val prev = activeInspectionJob
        if (prev != null && prev !== job && prev.isActive) {
            prev.cancel(CancellationException("Replaced by newer inspection job"))
        }
        activeInspectionJob = job
        _isPausedByUser.value = false
        _pauseReason.value = ""
    }

    fun clearActiveJob(job: Job) {
        if (activeInspectionJob === job) {
            activeInspectionJob = null
        }
    }

    fun registerActiveMacroJob(job: Job) {
        val prevMacro = activeMacroJob
        if (prevMacro != null && prevMacro !== job && prevMacro.isActive) {
            prevMacro.cancel(CancellationException("Replaced by newer chain shortcut"))
        }
        val prevStep = activeInspectionJob
        if (prevStep != null && prevStep !== job && prevStep.isActive) {
            prevStep.cancel(CancellationException("Replaced by newer chain shortcut"))
        }
        activeMacroJob = job
        activeInspectionJob = null
        _isPausedByUser.value = false
        _pauseReason.value = ""
    }

    fun clearActiveMacroJob(job: Job) {
        if (activeMacroJob === job) {
            activeMacroJob = null
        }
    }

    fun setOverlayExpanded(expanded: Boolean) {
        _isOverlayExpanded.value = expanded
        onSetOverlayExpanded?.invoke(expanded)
        if (!expanded) {
            onSetOverlayFocusable?.invoke(false)
        }
    }

    fun setSensitiveAppBlocked(blocked: Boolean, pkgName: String = "") {
        val wasBlocked = _isSensitiveAppBlocked.value
        _isSensitiveAppBlocked.value = blocked
        _blockedPackageName.value = if (blocked) pkgName else ""
        if (blocked && !wasBlocked) {
            _detectedZones.value = emptyList()
            com.example.core.agent.FollowUpContextMemory.clear()
            onUpdateZoneOverlayWindow?.invoke(emptyList(), false)
            updateSubAgent(
                id = "screen_inspector",
                status = AgentStatus.PAUSED,
                activeTask = "ব্যাংক/পেমেন্ট প্রাইভেসি শিল্ড সক্রিয়"
            )
            addThought("Privacy Shield: সংবেদনশীল অ্যাপ ($pkgName) শনাক্ত হওয়ায় স্ক্রিন পড়া বন্ধ রাখা হয়েছে।")
        }
    }

    fun setAgentStatus(status: AgentStatus, thought: String? = null) {
        _agentStatus.value = status
        if (status != AgentStatus.PAUSED) {
            _isPausedByUser.value = false
        }
        if (!thought.isNullOrBlank()) {
            addThought(thought)
        }
        updateSubAgent(
            id = "wake_guard",
            status = status,
            activeTask = when (status) {
                AgentStatus.IDLE -> "অপেক্ষমাণ (Manual Start)"
                AgentStatus.LISTENING -> "লোকাল 'Help Me Bro' / ভয়েস শুনছে"
                AgentStatus.PROCESSING -> "স্ক্রিন ও তথ্য বিশ্লেষণ করছে"
                AgentStatus.SPEAKING -> "ভয়েসে আপডেট জানাচ্ছে"
                AgentStatus.PAUSED -> "বিরতিতে / প্রাইভেসি শিল্ড"
                AgentStatus.CRITICAL -> "Safety Override-এ বন্ধ"
            }
        )
    }

    fun interruptCurrentWork(reason: String, keepVoiceInputActive: Boolean = false) {
        val macroJob = activeMacroJob
        activeMacroJob = null
        if (macroJob != null && macroJob.isActive) {
            macroJob.cancel(CancellationException(reason))
        }
        val job = activeInspectionJob
        activeInspectionJob = null
        if (job != null && job.isActive) {
            job.cancel(CancellationException(reason))
        }
        onInterruptSpeechAndVoice?.invoke()

        val safeReason = SecretRedactor.redact(reason)
        val nextStatus = if (keepVoiceInputActive) AgentStatus.LISTENING else AgentStatus.PAUSED
        _isPausedByUser.value = !keepVoiceInputActive
        _pauseReason.value = safeReason
        _isListeningForCorrection.value = keepVoiceInputActive
        _liveStepProgress.value = null
        _voiceAmplitude.value = 0f
        _agentStatus.value = nextStatus

        updateSubAgent(
            id = "screen_inspector",
            status = nextStatus,
            activeTask = if (keepVoiceInputActive) "সংশোধনের কথা শুনছে..." else "Paused: $safeReason"
        )
        addThought("বিশ্লেষণ থামানো হয়েছে ($safeReason)")
    }

    fun resumeWorkAndScan(extraInstruction: String? = null) {
        _isPausedByUser.value = false
        _pauseReason.value = ""
        _isListeningForCorrection.value = false
        onRequestScreenScan?.invoke(extraInstruction)
    }

    fun submitCorrection(correctionText: String, targetPackage: String = "") {
        val cleaned = SecretRedactor.redact(correctionText.trim())
        if (cleaned.isBlank()) return
        onSetOverlayFocusable?.invoke(false)
        onSubmitCorrectionAndRescan?.invoke(cleaned, targetPackage)
    }

    fun startVoiceInterruption() {
        onStartVoiceInterruption?.invoke()
    }

    fun setListeningForCorrection(listening: Boolean) {
        _isListeningForCorrection.value = listening
    }

    fun publishScreenFinding(finding: ScreenFinding) {
        val redacted = finding.copy(
            headline = SecretRedactor.redact(finding.headline),
            details = SecretRedactor.redact(finding.details),
            spokenAnnouncement = SecretRedactor.redact(finding.spokenAnnouncement),
            confidenceLabel = SecretRedactor.redact(finding.confidenceLabel)
        )
        _latestFinding.value = redacted
        updateSubAgent(
            id = "screen_inspector",
            status = AgentStatus.SPEAKING,
            activeTask = redacted.headline.take(46)
        )
        addThought("${redacted.headline} (${redacted.captureMethod})")
    }

    fun updateSavedCorrections(rules: List<AgentCorrectionRuleEntity>) {
        _savedCorrections.value = rules.map {
            it.copy(correctionText = SecretRedactor.redact(it.correctionText))
        }
    }

    fun setOverlayVisible(visible: Boolean) {
        _isOverlayVisible.value = visible
    }

    fun setServiceRunning(running: Boolean) {
        _isServiceRunning.value = running
    }

    fun updateSubAgent(id: String, status: AgentStatus, activeTask: String) {
        val safeTask = SecretRedactor.redact(activeTask)
        _subAgents.value = _subAgents.value.map { node ->
            if (node.id == id) node.copy(status = status, activeTask = safeTask) else node
        }
    }

    fun addThought(rawThought: String) {
        val redacted = SecretRedactor.redact(rawThought).take(180)
        val entry = ThoughtLog(timestamp = System.currentTimeMillis(), thought = redacted)
        _thoughtLogs.value = (listOf(entry) + _thoughtLogs.value).take(25)
    }

    /**
     * Emergency Stop protocol (User-confirmed):
     * 1. Wipe live ScreenFinding & collapse overlay UI state.
     * 2. Cancel activeInspectionJob and subAgentScope, recreating a clean idle scope.
     * 3. Stop audioRecorder / wake engine / active voice & TTS sessions.
     * 4. Detach floating overlay safely & update notification to "SYSTEM STOPPED BY SAFETY OVERRIDE".
     */
    fun stopAllOperations(context: Context) {
        try {
            activeMacroJob?.cancel(CancellationException("Stopped by Emergency Kill-Switch"))
        } catch (_: Exception) {
        }
        activeMacroJob = null
        try {
            activeInspectionJob?.cancel(CancellationException("Stopped by Emergency Kill-Switch"))
        } catch (_: Exception) {
        }
        activeInspectionJob = null

        try {
            subAgentScope.cancel("Stopped by Emergency Kill-Switch")
        } catch (_: Exception) {
        }
        subAgentScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        onInterruptSpeechAndVoice?.invoke()

        _latestFinding.value = null
        _liveStepProgress.value = null
        _voiceAmplitude.value = 0f
        _detectedZones.value = emptyList()
        com.example.core.agent.FollowUpContextMemory.clear()
        onUpdateZoneOverlayWindow?.invoke(emptyList(), false)
        _isOverlayExpanded.value = false
        _isSensitiveAppBlocked.value = false
        _blockedPackageName.value = ""
        _isPausedByUser.value = false
        _pauseReason.value = ""
        _isListeningForCorrection.value = false
        _agentStatus.value = AgentStatus.CRITICAL
        _isOverlayVisible.value = false
        _isServiceRunning.value = false
        com.example.core.agent.IntelligentRetryExecutor.clearActiveDiagnosticAlert()
        _subAgents.value = _subAgents.value.map {
            it.copy(status = AgentStatus.CRITICAL, activeTask = "SAFETY OVERRIDE — বন্ধ")
        }
        addThought("SYSTEM STOPPED BY SAFETY OVERRIDE — ওভারলে, স্ক্রিন ফলাফল ও সকল কর্মী রিসেট করা হয়েছে।")

        onStopAudioAndServices?.invoke(context.applicationContext)
        onRemoveOverlayAndNotifyOverride?.invoke()
    }

    fun resetForNewSession() {
        activeMacroJob?.cancel()
        activeMacroJob = null
        activeInspectionJob?.cancel()
        activeInspectionJob = null
        _isPausedByUser.value = false
        _pauseReason.value = ""
        _isListeningForCorrection.value = false
        _latestFinding.value = null
        _liveStepProgress.value = null
        _voiceAmplitude.value = 0f
        _detectedZones.value = emptyList()
        com.example.core.agent.FollowUpContextMemory.clear()
        onUpdateZoneOverlayWindow?.invoke(emptyList(), false)
        _isOverlayExpanded.value = false
        _isSensitiveAppBlocked.value = false
        _blockedPackageName.value = ""
        _agentStatus.value = AgentStatus.IDLE
        _subAgents.value = defaultSubAgents(AgentStatus.IDLE)
    }

    private fun defaultSubAgents(initialStatus: AgentStatus): List<SubAgentNode> = listOf(
        SubAgentNode("screen_inspector", "Screen Vision & Voice", initialStatus, "স্ক্রিন বিশ্লেষণ প্রস্তুত"),
        SubAgentNode("wake_guard", "Wake Engine (Local)", initialStatus, "অপেক্ষমাণ"),
        SubAgentNode("trading_op", "Trading Operator (Demo)", AgentStatus.IDLE, "Demo Safety Gate প্রস্তুত"),
        SubAgentNode("message_guard", "Message Guard (7 Apps)", AgentStatus.IDLE, "সবুজ/হলুদ/লাল ফিল্টার সক্রিয়"),
        SubAgentNode("content_writer", "Content Writer (FB/IG)", AgentStatus.IDLE, "পোস্ট খসড়া অপেক্ষমাণ"),
        SubAgentNode("call_guard", "Voice & Call Guard", AgentStatus.IDLE, "স্প্যাম স্ক্রিনিং প্রস্তুত"),
        SubAgentNode("expense_tracker", "Smart Expense Tracker", AgentStatus.IDLE, "SMS বাজেট মনিটর প্রস্তুত"),
        SubAgentNode("voice_memo", "Voice Memo Summarizer", AgentStatus.IDLE, "ভয়েস নোট সারাংশ প্রস্তুত"),
        SubAgentNode("social_op", "Social Reply Operator", AgentStatus.IDLE, "হলুদ গেট অনুমোদন সক্রিয়"),
        SubAgentNode("number_intel", "Number Intelligence", AgentStatus.IDLE, "অপারেটর ও ফ্রড স্ক্যান প্রস্তুত")
    )
}
