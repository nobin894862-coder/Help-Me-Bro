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
        AgentCorrectionRuleEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class HelpMeBroDatabase : RoomDatabase() {
    abstract fun dao(): HelpMeBroDao
    abstract fun assistantDao(): AssistantDao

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

        @Volatile
        private var INSTANCE: HelpMeBroDatabase? = null

        fun getInstance(context: Context): HelpMeBroDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HelpMeBroDatabase::class.java,
                    "help_me_bro_db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
