package com.example.core.agent

import kotlinx.coroutines.flow.Flow

enum class CertaintyLevel(val labelBn: String, val code: String) {
    CERTAIN("নিশ্চিত", "CERTAIN"),
    ASSUMPTION("অনুমান", "ASSUMPTION")
}

enum class AgentRunState(val labelBn: String) {
    IDLE("প্রস্তুত (Idle)"),
    RUNNING("চলছে — ডেমো মনিটর"),
    ON_BREAK("বিরতিতে (১২ ঘণ্টা সাইকেল)"),
    HALTED_SAFETY("নিরাপত্তার জন্য বন্ধ"),
    HALTED_UNCERTAIN("প্রশ্ন করে থেমে আছে"),
    KILLED("কিল-সুইচে বন্ধ!")
}

enum class ModuleStatus(val labelBn: String) {
    ACTIVE("সক্রিয় (Phase 1)"),
    STANDBY("প্রস্তুত স্লট (Phase 2+)"),
    ERROR("ত্রুটি / থেমে আছে")
}

data class ScreenSnapshot(
    val packageName: String,
    val urlHint: String = "",
    val visibleTexts: List<String>,
    val timestamp: Long = System.currentTimeMillis(),
    val isSimulated: Boolean = false
)

data class SubAgentInfo(
    val id: String,
    val nameBn: String,
    val descriptionBn: String,
    val status: ModuleStatus,
    val isPrimaryPhase1: Boolean
)

/**
 * Pluggable interface for all sub-agents under the Main Orchestrator.
 * Adding a new sub-agent requires only implementing this interface and registering it.
 */
interface SubAgent {
    val info: SubAgentInfo
    suspend fun onStart()
    suspend fun onStop()
}

/**
 * Future Phase 2 hook for live microphone / audio input.
 * No microphone permission or recording is active in v1.
 */
interface VoiceInputProvider {
    val isAvailableInCurrentVersion: Boolean
    val statusDescriptionBn: String
    fun observeTranscripts(): Flow<String>
}

/**
 * Pluggable wake-word trigger contract shared between v1 text detection and future voice audio.
 */
interface WakeWordTrigger {
    fun matches(input: String): Boolean
    fun buildGreeting(salutation: String): String
}
