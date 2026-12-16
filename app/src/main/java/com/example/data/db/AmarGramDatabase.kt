package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object DatabaseMigrations {
    /**
     * Explicit, non-destructive schema migration from v1 (Milestone 1) to v2 (Milestone 2).
     * Adds exact watered-growth tracking columns to crop_plots without altering existing saves.
     */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `crop_plots` ADD COLUMN `growthProgressMinutes` REAL NOT NULL DEFAULT 0.0")
            db.execSQL("ALTER TABLE `crop_plots` ADD COLUMN `wateredUntilGameMinute` REAL NOT NULL DEFAULT 0.0")
            db.execSQL("ALTER TABLE `crop_plots` ADD COLUMN `lastEvaluatedGameMinute` REAL NOT NULL DEFAULT 0.0")
        }
    }

    /**
     * Explicit, non-destructive schema migration from v2 (Milestone 2) to v3 (Milestone 3).
     * Adds exact fed-time tracking columns to animals without altering existing saves.
     */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `animals` ADD COLUMN `fedUntilGameMinute` REAL NOT NULL DEFAULT 0.0")
            db.execSQL("ALTER TABLE `animals` ADD COLUMN `progressMinutes` REAL NOT NULL DEFAULT 0.0")
            db.execSQL("ALTER TABLE `animals` ADD COLUMN `lastEvaluatedGameMinute` REAL NOT NULL DEFAULT 0.0")
        }
    }

    /**
     * Explicit, non-destructive schema migration registry.
     * Destructive migration fallback is intentionally forbidden so player saves are never lost.
     */
    val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
}

@Database(
    entities = [
        PlayerEntity::class,
        WorldEntity::class,
        InventoryEntity::class,
        CropPlotEntity::class,
        AnimalEntity::class,
        BuildingEntity::class,
        TransactionEntity::class,
        MissionEntity::class,
        GameSettingsEntity::class,
    ],
    version = AmarGramDatabase.SCHEMA_VERSION,
    exportSchema = true,
)
@TypeConverters(GameTypeConverters::class)
abstract class AmarGramDatabase : RoomDatabase() {
    abstract fun playerDao(): PlayerDao
    abstract fun worldDao(): WorldDao
    abstract fun inventoryDao(): InventoryDao
    abstract fun cropPlotDao(): CropPlotDao
    abstract fun animalDao(): AnimalDao
    abstract fun buildingDao(): BuildingDao
    abstract fun transactionDao(): TransactionDao
    abstract fun missionDao(): MissionDao
    abstract fun gameSettingsDao(): GameSettingsDao

    companion object {
        const val DATABASE_NAME = "amar_gram_offline.db"
        const val SCHEMA_VERSION = 3

        @Volatile
        private var instance: AmarGramDatabase? = null

        fun getInstance(context: Context): AmarGramDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AmarGramDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                    .also { instance = it }
            }
    }
}
