package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ArtworkEntity::class, BrushEntity::class],
    version = 1,
    exportSchema = false
)
abstract class TrazoDatabase : RoomDatabase() {
    abstract fun artworkDao(): ArtworkDao
    abstract fun brushDao(): BrushDao

    companion object {
        @Volatile
        private var INSTANCE: TrazoDatabase? = null

        fun getInstance(context: Context): TrazoDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TrazoDatabase::class.java,
                    "trazo_studio.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
