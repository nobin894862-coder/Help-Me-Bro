package com.example.core.assistant

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "guarded_messages")
data class GuardedMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val appKey: String,
    val appLabel: String,
    val sender: String,
    val isTrusted: Boolean,
    val sanitizedPreview: String,
    val tier: String, // GREEN, YELLOW, RED
    val isInjectionAttempt: Boolean = false,
    val isUncertain: Boolean = false,
    val reasonBn: String,
    val suggestedActionBn: String,
    val draftReplyBn: String? = null,
    val status: String = "PENDING", // PENDING, AUTO_REPLIED, APPROVED, DISMISSED
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "trusted_contacts")
data class TrustedContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val appKey: String = "all"
)

@Entity(tableName = "daily_tasks")
data class DailyTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val dueTimeLabel: String = "",
    val isCompleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)
