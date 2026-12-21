package com.example.core.assistant

import android.content.Context
import com.example.data.local.HelpMeBroDatabase
import kotlinx.coroutines.flow.Flow

class AssistantRepository(context: Context) {
    private val dao: AssistantDao = HelpMeBroDatabase.getInstance(context).assistantDao()

    val guardedMessages: Flow<List<GuardedMessageEntity>> = dao.observeGuardedMessages()
    val trustedContacts: Flow<List<TrustedContactEntity>> = dao.observeTrustedContacts()
    val dailyTasks: Flow<List<DailyTaskEntity>> = dao.observeDailyTasks()

    suspend fun insertGuardedMessage(msg: GuardedMessageEntity): Long = dao.insertGuardedMessage(msg)

    suspend fun updateMessageStatus(id: Long, status: String) = dao.updateMessageStatus(id, status)

    suspend fun clearGuardedMessages() = dao.clearGuardedMessages()

    suspend fun isTrustedContact(sender: String, appKey: String): Boolean {
        val normalized = sender.trim()
        if (normalized.isBlank()) return false
        return dao.getTrustedContactsOnce().any { contact ->
            (contact.appKey == "all" || contact.appKey.equals(appKey, ignoreCase = true)) &&
                contact.name.trim().equals(normalized, ignoreCase = true)
        }
    }

    suspend fun addTrustedContact(name: String, appKey: String = "all"): Long {
        val cleaned = name.trim()
        if (cleaned.isBlank()) return -1L
        val existing = dao.getTrustedContactsOnce().any {
            it.name.trim().equals(cleaned, ignoreCase = true) && it.appKey == appKey
        }
        if (existing) return -1L
        return dao.insertTrustedContact(TrustedContactEntity(name = cleaned, appKey = appKey))
    }

    suspend fun removeTrustedContact(id: Long) = dao.deleteTrustedContact(id)

    suspend fun addDailyTask(title: String, dueTimeLabel: String = ""): Long {
        val cleaned = title.trim()
        if (cleaned.isBlank()) return -1L
        return dao.insertTask(DailyTaskEntity(title = cleaned, dueTimeLabel = dueTimeLabel.trim()))
    }

    suspend fun setTaskCompleted(id: Long, completed: Boolean) = dao.setTaskCompleted(id, completed)

    suspend fun deleteTask(id: Long) = dao.deleteTask(id)
}
