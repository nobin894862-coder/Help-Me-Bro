package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.core.assistant.AssistantDao
import com.example.core.assistant.DailyTaskEntity
import com.example.core.assistant.GuardedMessageEntity
import com.example.core.assistant.TrustedContactEntity

@Database(
    entities = [
        AgentLogEntity::class,
        ChatMessageEntity::class,
        AgentSettingsEntity::class,
        GuardedMessageEntity::class,
        TrustedContactEntity::class,
        DailyTaskEntity::class,
        AgentCorrectionRuleEntity::class,
        CallScreeningEntity::class,
        ExpenseEntity::class,
        VoiceMemoEntity::class,
        SocialCommentEntity::class,
        NumberIntelEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class HelpMeBroDatabase : RoomDatabase() {
    abstract fun dao(): HelpMeBroDao
    abstract fun assistantDao(): AssistantDao
    abstract fun toolsDao(): ToolsDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS guarded_messages (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        appKey TEXT NOT NULL,
                        appLabel TEXT NOT NULL,
                        sender TEXT NOT NULL,
                        isTrusted INTEGER NOT NULL,
                        sanitizedPreview TEXT NOT NULL,
                        tier TEXT NOT NULL,
                        isInjectionAttempt INTEGER NOT NULL,
                        isUncertain INTEGER NOT NULL,
                        reasonBn TEXT NOT NULL,
                        suggestedActionBn TEXT NOT NULL,
                        draftReplyBn TEXT,
                        status TEXT NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS trusted_contacts (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        appKey TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS daily_tasks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        dueTimeLabel TEXT NOT NULL,
                        isCompleted INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS agent_correction_rules (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        targetPackage TEXT NOT NULL,
                        correctionText TEXT NOT NULL,
                        isEnabled INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS call_screening_records (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        callerNumber TEXT NOT NULL,
                        callerName TEXT NOT NULL,
                        transcript TEXT NOT NULL,
                        intentLevel TEXT NOT NULL,
                        summary TEXT NOT NULL,
                        isResolved INTEGER NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS expense_items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        amount REAL NOT NULL,
                        category TEXT NOT NULL,
                        note TEXT NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS voice_memo_items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        transcript TEXT NOT NULL,
                        aiSummary TEXT NOT NULL,
                        actionItems TEXT NOT NULL,
                        isAiGenerated INTEGER NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS social_comment_items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        platform TEXT NOT NULL,
                        commenterName TEXT NOT NULL,
                        commentText TEXT NOT NULL,
                        draftedReplyPrimary TEXT NOT NULL,
                        draftedReplySecondary TEXT NOT NULL,
                        isApproved INTEGER NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS number_intel_records (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        phoneNumber TEXT NOT NULL,
                        operatorName TEXT NOT NULL,
                        region TEXT NOT NULL,
                        riskLevel TEXT NOT NULL,
                        summary TEXT NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var INSTANCE: HelpMeBroDatabase? = null

        fun getInstance(context: Context): HelpMeBroDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HelpMeBroDatabase::class.java,
                    "help_me_bro_db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
