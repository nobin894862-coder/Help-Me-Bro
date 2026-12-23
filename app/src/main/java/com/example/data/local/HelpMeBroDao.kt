package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface HelpMeBroDao {
    @Query("SELECT * FROM agent_logs ORDER BY timestamp DESC")
    fun observeAllLogs(): Flow<List<AgentLogEntity>>

    @Query("SELECT * FROM agent_logs WHERE timestamp >= :sinceMillis ORDER BY timestamp DESC")
    fun observeLogsSince(sinceMillis: Long): Flow<List<AgentLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: AgentLogEntity): Long

    @Query("DELETE FROM agent_logs")
    suspend fun clearAllLogs()

    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    fun observeChatMessages(): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatMessage(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages")
    suspend fun clearChatMessages()

    @Query("SELECT * FROM agent_settings WHERE id = 1")
    fun observeSettings(): Flow<AgentSettingsEntity?>

    @Query("SELECT * FROM agent_settings WHERE id = 1")
    suspend fun getSettingsOnce(): AgentSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSettings(settings: AgentSettingsEntity)

    @Query("SELECT * FROM agent_correction_rules ORDER BY createdAt DESC")
    fun observeCorrectionRules(): Flow<List<AgentCorrectionRuleEntity>>

    @Query("SELECT * FROM agent_correction_rules WHERE isEnabled = 1 AND (targetPackage = '' OR targetPackage = :pkg) ORDER BY createdAt DESC")
    suspend fun getActiveCorrectionRulesForPackage(pkg: String): List<AgentCorrectionRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCorrectionRule(rule: AgentCorrectionRuleEntity): Long

    @Query("UPDATE agent_correction_rules SET isEnabled = :enabled WHERE id = :id")
    suspend fun setCorrectionRuleEnabled(id: Long, enabled: Boolean)

    @Query("DELETE FROM agent_correction_rules WHERE id = :id")
    suspend fun deleteCorrectionRule(id: Long)
}
