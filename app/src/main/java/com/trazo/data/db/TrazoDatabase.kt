package com.trazo.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ArtworkEntity::class, BrushEntity::class],
    version = 2,
    exportSchema = false
)
abstract class TrazoDatabase : RoomDatabase() {
    abstract fun artworkDao(): ArtworkDao
    abstract fun brushDao(): BrushDao

    companion object {
        @Volatile
        private var INSTANCE: TrazoDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE brushes ADD COLUMN flow REAL NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE brushes ADD COLUMN pressureCurveName TEXT NOT NULL DEFAULT 'LEGACY'")
                db.execSQL("ALTER TABLE brushes ADD COLUMN sizeCurveName TEXT NOT NULL DEFAULT 'LEGACY'")
                db.execSQL("ALTER TABLE brushes ADD COLUMN opacityCurveName TEXT NOT NULL DEFAULT 'LEGACY'")
                db.execSQL("ALTER TABLE brushes ADD COLUMN flowCurveName TEXT NOT NULL DEFAULT 'LEGACY'")
                db.execSQL("ALTER TABLE brushes ADD COLUMN velocitySize REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE brushes ADD COLUMN velocityOpacity REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE brushes ADD COLUMN velocityFlow REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE brushes ADD COLUMN velocitySpacing REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE brushes ADD COLUMN stabilization REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE brushes ADD COLUMN rotationJitter REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE brushes ADD COLUMN wetMix REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE brushes ADD COLUMN tipImageId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE brushes ADD COLUMN grainImageId TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): TrazoDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TrazoDatabase::class.java,
                    "trazo_studio.db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
        }
    }
}
