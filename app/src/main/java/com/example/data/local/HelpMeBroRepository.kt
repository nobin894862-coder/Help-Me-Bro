package com.example.data.local

import com.example.core.safety.SecretRedactor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class HelpMeBroRepository(private val dao: HelpMeBroDao) {

    val allLogs: Flow<List<AgentLogEntity>> = dao.observeAllLogs()

    val chatMessages: Flow<List<ChatMessageEntity>> = dao.observeChatMessages()

    val settings: Flow<AgentSettingsEntity> = dao.observeSettings().map {
        it ?: AgentSettingsEntity()
    }

    suspend fun getSettings(): AgentSettingsEntity {
        return dao.getSettingsOnce() ?: AgentSettingsEntity().also { dao.saveSettings(it) }
    }

    suspend fun updateSettings(settings: AgentSettingsEntity) {
        val sanitized = settings.copy(
            id = 1,
            apexPulsePackageName = settings.apexPulsePackageName.trim(),
            quotexDemoUrl = settings.quotexDemoUrl.trim()
        )
        dao.saveSettings(sanitized)
    }

    suspend fun recordLog(
        module: String,
        action: String,
        result: String,
        certainty: String,
        reason: String,
        pair: String = "",
        signalDirection: String = "",
        entryPrice: String = "",
        isSimulated: Boolean = false
    ) {
        dao.insertLog(
            AgentLogEntity(
                timestamp = System.currentTimeMillis(),
                module = SecretRedactor.redact(module),
                action = SecretRedactor.redact(action),
                pair = SecretRedactor.redact(pair),
                signalDirection = signalDirection,
                entryPrice = SecretRedactor.redact(entryPrice),
                result = result,
                certainty = certainty,
                reason = SecretRedactor.redact(reason),
                isSimulated = isSimulated
            )
        )
    }

    suspend fun clearLogs() {
        dao.clearAllLogs()
    }

    suspend fun addChatMessage(
        role: String,
        text: String,
        imageUri: String? = null,
        isWakeWordReply: Boolean = false
    ) {
        dao.insertChatMessage(
            ChatMessageEntity(
                role = role,
                text = SecretRedactor.redact(text),
                imageUri = imageUri,
                isWakeWordReply = isWakeWordReply,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearChat() {
        dao.clearChatMessages()
    }

    val correctionRules: Flow<List<AgentCorrectionRuleEntity>> = dao.observeCorrectionRules()

    suspend fun getActiveCorrectionRulesForPackage(targetPackage: String): List<AgentCorrectionRuleEntity> {
        return dao.getActiveCorrectionRulesForPackage(targetPackage.trim())
    }

    suspend fun addCorrectionRule(
        correctionText: String,
        targetPackage: String = ""
    ): Long {
        val cleaned = SecretRedactor.redact(correctionText.trim())
        if (cleaned.isBlank()) return -1L
        return dao.insertCorrectionRule(
            AgentCorrectionRuleEntity(
                targetPackage = targetPackage.trim(),
                correctionText = cleaned,
                isEnabled = true,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun toggleCorrectionRule(id: Long, enabled: Boolean) {
        dao.setCorrectionRuleEnabled(id, enabled)
    }

    suspend fun deleteCorrectionRule(id: Long) {
        dao.deleteCorrectionRule(id)
    }
}
