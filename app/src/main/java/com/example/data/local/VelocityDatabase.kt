package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ConvertedPackEntity::class, ServerConfigEntity::class],
    version = 1,
    exportSchema = false
)
abstract class VelocityDatabase : RoomDatabase() {
    abstract fun packDao(): PackDao
    abstract fun serverDao(): ServerDao

    companion object {
        @Volatile
        private var INSTANCE: VelocityDatabase? = null

        fun getInstance(context: Context): VelocityDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VelocityDatabase::class.java,
                    "velocity_client_db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
