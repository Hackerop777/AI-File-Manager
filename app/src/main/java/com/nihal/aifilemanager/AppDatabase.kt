package com.nihal.aifilemanager

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [FileEntity::class, DbChatMessage::class], version = 4, exportSchema = false) // version = 4
abstract class AppDatabase : RoomDatabase() {
    abstract fun fileDao(): FileDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "ai_file_manager_db"
                ).fallbackToDestructiveMigration() // NEW: Wipe old DB on version change
                 .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
