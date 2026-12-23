package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "call_screening_records")
data class CallScreeningEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val callerNumber: String,
    val callerName: String,
    val transcript: String,
    val intentLevel: String, // "GREEN", "YELLOW", "RED"
    val summary: String,
    val isResolved: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "expense_items")
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val amount: Double,
    val category: String,
    val note: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "voice_memo_items")
data class VoiceMemoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val transcript: String,
    val aiSummary: String,
    val actionItems: String = "",
    val isAiGenerated: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "social_comment_items")
data class SocialCommentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val platform: String, // "FACEBOOK" or "INSTAGRAM"
    val commenterName: String,
    val commentText: String,
    val draftedReplyPrimary: String,
    val draftedReplySecondary: String = "",
    val isApproved: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "number_intel_records")
data class NumberIntelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val phoneNumber: String,
    val operatorName: String,
    val region: String,
    val riskLevel: String, // "SAFE", "SUSPICIOUS", "SCAM"
    val summary: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Dao
interface ToolsDao {
    // Call Screening
    @Query("SELECT * FROM call_screening_records ORDER BY timestamp DESC")
    fun observeCallRecords(): Flow<List<CallScreeningEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCallRecord(record: CallScreeningEntity): Long

    @Query("UPDATE call_screening_records SET isResolved = 1 WHERE id = :id")
    suspend fun resolveCallRecord(id: Long)

    @Query("DELETE FROM call_screening_records WHERE id = :id")
    suspend fun deleteCallRecord(id: Long)

    // Expenses
    @Query("SELECT * FROM expense_items ORDER BY timestamp DESC")
    fun observeExpenses(): Flow<List<ExpenseEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpense(item: ExpenseEntity): Long

    @Query("DELETE FROM expense_items WHERE id = :id")
    suspend fun deleteExpense(id: Long)

    // Voice Memos
    @Query("SELECT * FROM voice_memo_items ORDER BY timestamp DESC")
    fun observeVoiceMemos(): Flow<List<VoiceMemoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVoiceMemo(memo: VoiceMemoEntity): Long

    @Query("DELETE FROM voice_memo_items WHERE id = :id")
    suspend fun deleteVoiceMemo(id: Long)

    // Social Engagement
    @Query("SELECT * FROM social_comment_items ORDER BY timestamp DESC")
    fun observeSocialComments(): Flow<List<SocialCommentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSocialComment(item: SocialCommentEntity): Long

    @Query("UPDATE social_comment_items SET isApproved = 1 WHERE id = :id")
    suspend fun approveSocialComment(id: Long)

    @Query("DELETE FROM social_comment_items WHERE id = :id")
    suspend fun deleteSocialComment(id: Long)

    // Number Intelligence
    @Query("SELECT * FROM number_intel_records ORDER BY timestamp DESC")
    fun observeNumberIntel(): Flow<List<NumberIntelEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNumberIntel(record: NumberIntelEntity): Long

    @Query("DELETE FROM number_intel_records WHERE id = :id")
    suspend fun deleteNumberIntel(id: Long)
}
