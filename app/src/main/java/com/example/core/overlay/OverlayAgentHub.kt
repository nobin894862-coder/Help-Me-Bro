package com.example.core.overlay

import android.content.Context
import com.example.core.safety.SecretRedactor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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

/**
 * Central state coordinator for Help Me Bro's Visual Dashboard, Compose Overlay,
 * Sub-Agent Graph, Thought Logs, and Emergency Kill-Switch.
 */
object OverlayAgentHub {

    @Volatile
    var subAgentScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private set

    private val _agentStatus = MutableStateFlow(AgentStatus.IDLE)
    val agentStatus: StateFlow<AgentStatus> = _agentStatus.asStateFlow()

    private val _isOverlayVisible = MutableStateFlow(false)
    val isOverlayVisible: StateFlow<Boolean> = _isOverlayVisible.asStateFlow()

    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    private val _subAgents = MutableStateFlow(defaultSubAgents(AgentStatus.IDLE))
    val subAgents: StateFlow<List<SubAgentNode>> = _subAgents.asStateFlow()

    private val _thoughtLogs = MutableStateFlow(
        listOf(
            ThoughtLog(thought = "Help Me Bro কোর সিস্টেম প্রস্তুত। ম্যানুয়াল চালু করার জন্য অপেক্ষমাণ।")
        )
    )
    val thoughtLogs: StateFlow<List<ThoughtLog>> = _thoughtLogs.asStateFlow()

    @Volatile
    var onStopAudioAndServices: ((Context) -> Unit)? = null

    @Volatile
    var onRemoveOverlayAndNotifyOverride: (() -> Unit)? = null

    fun ensureActiveScope(): CoroutineScope {
        return subAgentScope
    }

    fun setAgentStatus(status: AgentStatus, thought: String? = null) {
        _agentStatus.value = status
        if (!thought.isNullOrBlank()) {
            addThought(thought)
        }
        updateSubAgent(
            id = "wake_guard",
            status = status,
            activeTask = when (status) {
                AgentStatus.IDLE -> "অপেক্ষমাণ (Manual Start)"
                AgentStatus.LISTENING -> "লোকাল 'Help Me Bro' শুনছে"
                AgentStatus.PROCESSING -> "ওয়েক ট্রিগার যাচাই করছে"
                AgentStatus.SPEAKING -> "বস সম্বোধনে সাড়া দিয়েছে"
                AgentStatus.CRITICAL -> "Safety Override-এ বন্ধ"
            }
        )
    }

    fun setOverlayVisible(visible: Boolean) {
        _isOverlayVisible.value = visible
    }

    fun setServiceRunning(running: Boolean) {
        _isServiceRunning.value = running
    }

    fun updateSubAgent(id: String, status: AgentStatus, activeTask: String) {
        _subAgents.value = _subAgents.value.map { node ->
            if (node.id == id) node.copy(status = status, activeTask = activeTask) else node
        }
    }

    fun addThought(rawThought: String) {
        val redacted = SecretRedactor.redact(rawThought).take(180)
        val entry = ThoughtLog(timestamp = System.currentTimeMillis(), thought = redacted)
        _thoughtLogs.value = (listOf(entry) + _thoughtLogs.value).take(25)
    }

    /**
     * Mandatory Kill-Switch sequence:
     * 1. Cancel subAgentScope and recreate clean idle scope for future manual restart.
     * 2. Stop audioRecorder / wake engine / active voice sessions.
     * 3. Remove overlay via windowManager.removeView() safely.
     * 4. Update notification to "SYSTEM STOPPED BY SAFETY OVERRIDE".
     */
    fun stopAllOperations(context: Context) {
        try {
            subAgentScope.cancel("Stopped by Emergency Kill-Switch")
        } catch (_: Exception) {
        }
        subAgentScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        _agentStatus.value = AgentStatus.CRITICAL
        _isOverlayVisible.value = false
        _isServiceRunning.value = false
        _subAgents.value = _subAgents.value.map {
            it.copy(status = AgentStatus.CRITICAL, activeTask = "SAFETY OVERRIDE — বন্ধ")
        }
        addThought("SYSTEM STOPPED BY SAFETY OVERRIDE — সকল সাব-এজেন্ট ও মাইক বন্ধ।")

        onStopAudioAndServices?.invoke(context.applicationContext)
        onRemoveOverlayAndNotifyOverride?.invoke()
    }

    fun resetForNewSession() {
        _agentStatus.value = AgentStatus.IDLE
        _subAgents.value = defaultSubAgents(AgentStatus.IDLE)
    }

    private fun defaultSubAgents(initialStatus: AgentStatus): List<SubAgentNode> = listOf(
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
