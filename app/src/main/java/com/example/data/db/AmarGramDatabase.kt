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
     * Explicit, non-destructive schema migration from v3 (Milestone 3-4) to v4 (Milestone 5).
     * Adds npc_relationships table, hapticsEnabled preference column, and 5 new missions via
     * INSERT OR IGNORE without altering existing player saves or progress.
     */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `npc_relationships` (
                    `npcId` TEXT NOT NULL,
                    `friendshipPoints` INTEGER NOT NULL,
                    `lastTalkDay` INTEGER NOT NULL,
                    `lastGiftDay` INTEGER NOT NULL,
                    `totalGiftsGiven` INTEGER NOT NULL,
                    PRIMARY KEY(`npcId`)
                )
                """.trimIndent()
            )
            db.execSQL("ALTER TABLE `game_settings` ADD COLUMN `hapticsEnabled` INTEGER NOT NULL DEFAULT 1")
            db.execSQL(
                "INSERT OR IGNORE INTO `missions` (`missionId`, `titleKey`, `descriptionKey`, `targetCount`, `currentCount`, `rewardTaka`, `status`, `sortOrder`) " +
                    "VALUES ('m_cook_first_meal', 'mission_cook_first_meal_title', 'mission_cook_first_meal_desc', 2, 0, 220, 'ACTIVE', 11)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `missions` (`missionId`, `titleKey`, `descriptionKey`, `targetCount`, `currentCount`, `rewardTaka`, `status`, `sortOrder`) " +
                    "VALUES ('m_share_a_gift', 'mission_share_a_gift_title', 'mission_share_a_gift_desc', 2, 0, 240, 'ACTIVE', 12)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `missions` (`missionId`, `titleKey`, `descriptionKey`, `targetCount`, `currentCount`, `rewardTaka`, `status`, `sortOrder`) " +
                    "VALUES ('m_warm_neighbor', 'mission_warm_neighbor_title', 'mission_warm_neighbor_desc', 2, 0, 380, 'ACTIVE', 13)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `missions` (`missionId`, `titleKey`, `descriptionKey`, `targetCount`, `currentCount`, `rewardTaka`, `status`, `sortOrder`) " +
                    "VALUES ('m_rod_angler', 'mission_rod_angler_title', 'mission_rod_angler_desc', 3, 0, 260, 'ACTIVE', 14)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `missions` (`missionId`, `titleKey`, `descriptionKey`, `targetCount`, `currentCount`, `rewardTaka`, `status`, `sortOrder`) " +
                    "VALUES ('m_haat_day_trader', 'mission_haat_day_trader_title', 'mission_haat_day_trader_desc', 1, 0, 320, 'ACTIVE', 15)"
            )
        }
    }

    /**
     * Explicit, non-destructive schema migration registry.
     * Destructive migration fallback is intentionally forbidden so player saves are never lost.
     */
    val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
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
        NpcRelationshipEntity::class,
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
    abstract fun npcRelationshipDao(): NpcRelationshipDao

    companion object {
        const val DATABASE_NAME = "amar_gram_offline.db"
        const val SCHEMA_VERSION = 4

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
