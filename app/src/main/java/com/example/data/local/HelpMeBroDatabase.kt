package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        AgentLogEntity::class,
        ChatMessageEntity::class,
        AgentSettingsEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class HelpMeBroDatabase : RoomDatabase() {
    abstract fun dao(): HelpMeBroDao

    companion object {
        @Volatile
        private var INSTANCE: HelpMeBroDatabase? = null

        fun getInstance(context: Context): HelpMeBroDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HelpMeBroDatabase::class.java,
                    "help_me_bro_db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
