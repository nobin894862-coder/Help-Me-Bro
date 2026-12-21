package com.example.core.assistant

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AssistantDao {
    @Query("SELECT * FROM guarded_messages ORDER BY timestamp DESC")
    fun observeGuardedMessages(): Flow<List<GuardedMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGuardedMessage(msg: GuardedMessageEntity): Long

    @Query("UPDATE guarded_messages SET status = :status WHERE id = :id")
    suspend fun updateMessageStatus(id: Long, status: String)

    @Query("DELETE FROM guarded_messages")
    suspend fun clearGuardedMessages()

    @Query("SELECT * FROM trusted_contacts ORDER BY name ASC")
    fun observeTrustedContacts(): Flow<List<TrustedContactEntity>>

    @Query("SELECT * FROM trusted_contacts")
    suspend fun getTrustedContactsOnce(): List<TrustedContactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrustedContact(contact: TrustedContactEntity): Long

    @Query("DELETE FROM trusted_contacts WHERE id = :id")
    suspend fun deleteTrustedContact(id: Long)

    @Query("SELECT * FROM daily_tasks ORDER BY isCompleted ASC, createdAt DESC")
    fun observeDailyTasks(): Flow<List<DailyTaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: DailyTaskEntity): Long

    @Query("UPDATE daily_tasks SET isCompleted = :completed WHERE id = :id")
    suspend fun setTaskCompleted(id: Long, completed: Boolean)

    @Query("DELETE FROM daily_tasks WHERE id = :id")
    suspend fun deleteTask(id: Long)
}
