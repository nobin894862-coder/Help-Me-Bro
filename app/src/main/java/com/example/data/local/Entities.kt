package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "agent_logs")
data class AgentLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val module: String,
    val action: String,
    val pair: String = "",
    val signalDirection: String = "", // UP, DOWN, or empty
    val entryPrice: String = "",
    val result: String, // WIN, LOSS, SKIPPED, HALTED, INFO, RECOVERY, VERIFIED
    val certainty: String, // CERTAIN ("নিশ্চিত") or ASSUMPTION ("অনুমান")
    val reason: String,
    val isSimulated: Boolean = false
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String, // "user" or "model"
    val text: String,
    val imageUri: String? = null,
    val isWakeWordReply: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_settings")
data class AgentSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val apexPulsePackageName: String = "com.apexpulse.scanner",
    val quotexDemoUrl: String = "https://qxbroker.com/en/demo-trade",
    val pairsCsv: String = "EUR/USD (OTC),GBP/USD (OTC),USD/JPY (OTC),AUD/CAD (OTC),EUR/GBP (OTC)",
    val payoutPercent: Double = 85.0,
    val dailyMaxTrades: Int = 40,
    val maxConsecutiveLosses: Int = 4,
    val workHoursBeforeBreak: Int = 12,
    val breakDurationMinutes: Int = 45,
    val wakeWordSalutation: String = "ভাইয়া", // স্যার, বস, ভাইয়া
    val simulatorEnabled: Boolean = true,
    val heartbeatEnabled: Boolean = true
)

@Entity(tableName = "agent_correction_rules")
data class AgentCorrectionRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val targetPackage: String = "", // empty means applies across all apps
    val correctionText: String,
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)
