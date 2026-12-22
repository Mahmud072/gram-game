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
     * Explicit, non-destructive schema migration from v4 (Milestone 5-6) to v5 (Milestone 7).
     * Adds 6-bit (3x2) sub-cell farming masks to crop_plots with clean backfill of legacy rows,
     * pre-stages phase 2/3 player well/rest counters so later minor releases need no extra DB bump,
     * and inserts the free starter sickle and bamboo fishing rod without altering existing saves.
     */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `crop_plots` ADD COLUMN `tilledMask` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `crop_plots` ADD COLUMN `ridgedMask` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `crop_plots` ADD COLUMN `plantedMask` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `crop_plots` ADD COLUMN `wateredMask` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `crop_plots` ADD COLUMN `fertilizedMask` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE `crop_plots` SET `tilledMask` = 63 WHERE `soilPrepared` = 1 OR `cropType` IS NOT NULL")
            db.execSQL("UPDATE `crop_plots` SET `plantedMask` = 63 WHERE `cropType` IS NOT NULL")
            db.execSQL("UPDATE `crop_plots` SET `wateredMask` = 63 WHERE `isWatered` = 1")
            db.execSQL("UPDATE `crop_plots` SET `fertilizedMask` = 63 WHERE `isFertilized` = 1")
            db.execSQL("UPDATE `crop_plots` SET `ridgedMask` = 63 WHERE `cropType` = 'POTATO'")

            db.execSQL("ALTER TABLE `player` ADD COLUMN `wateringCanFreshCharges` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `player` ADD COLUMN `lastWellRefreshDay` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `player` ADD COLUMN `lastMosqueRestDay` INTEGER NOT NULL DEFAULT 0")

            db.execSQL(
                "INSERT OR IGNORE INTO `inventory` (`itemId`, `itemNameKey`, `quantity`, `category`, `unitSellPrice`) " +
                    "VALUES ('tool_sickle', 'item_tool_sickle', 1, 'TOOL', 0)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `inventory` (`itemId`, `itemNameKey`, `quantity`, `category`, `unitSellPrice`) " +
                    "VALUES ('tool_fishing_rod', 'item_tool_fishing_rod', 1, 'TOOL', 0)"
            )
        }
    }

    /**
     * Explicit, non-destructive schema migration from v5 (Milestone 7) to v6 (Milestone 8).
     * Creates the single-row vehicle_state table with the free courtyard 125cc commuter bike,
     * and adds additive DEFAULT-backed columns to player (waypoint/pet) and game_settings
     * (bikeSteeringMode/showMinimap) so later Step 2-9 releases need no extra DB migration.
     */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `vehicle_state` (
                    `vehicleId` TEXT NOT NULL,
                    `posX` REAL NOT NULL,
                    `posZ` REAL NOT NULL,
                    `yawDegrees` REAL NOT NULL,
                    `fuelPercent` REAL NOT NULL,
                    `colorId` TEXT NOT NULL,
                    `odometerMeters` REAL NOT NULL,
                    `headlightOn` INTEGER NOT NULL,
                    `isUnlocked` INTEGER NOT NULL,
                    PRIMARY KEY(`vehicleId`)
                )
                """.trimIndent()
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `vehicle_state` (`vehicleId`, `posX`, `posZ`, `yawDegrees`, `fuelPercent`, `colorId`, `odometerMeters`, `headlightOn`, `isUnlocked`) " +
                    "VALUES ('bike_commuter_125', 1.2, 20.0, 180.0, 100.0, 'crimson', 0.0, 0, 1)"
            )
            db.execSQL("ALTER TABLE `player` ADD COLUMN `activeWaypointId` TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE `player` ADD COLUMN `petType` TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE `player` ADD COLUMN `petLastFedDay` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `player` ADD COLUMN `petLastPetDay` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `game_settings` ADD COLUMN `bikeSteeringMode` TEXT NOT NULL DEFAULT 'JOYSTICK'")
            db.execSQL("ALTER TABLE `game_settings` ADD COLUMN `showMinimap` INTEGER NOT NULL DEFAULT 1")
        }
    }

    /**
     * Explicit, non-destructive schema migration from v6 (Milestone 8) to v7 (Milestone 9 Expansion).
     * Creates additive tables for pay-to-unlock outer zones, infinite building expansion/prestige,
     * procedural rotating quests, multi-tier achievements, and offline play-day streaks without
     * altering any existing v6 player save tables.
     */
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `zone_unlocks` (
                    `zoneId` TEXT NOT NULL,
                    `isUnlocked` INTEGER NOT NULL,
                    `unlockedDay` INTEGER NOT NULL,
                    `costTaka` INTEGER NOT NULL,
                    PRIMARY KEY(`zoneId`)
                )
                """.trimIndent()
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `zone_unlocks` (`zoneId`, `isUnlocked`, `unlockedDay`, `costTaka`) VALUES " +
                    "('core_village', 1, 1, 0)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `zone_unlocks` (`zoneId`, `isUnlocked`, `unlockedDay`, `costTaka`) VALUES " +
                    "('north_school_clinic', 0, 0, 15000)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `zone_unlocks` (`zoneId`, `isUnlocked`, `unlockedDay`, `costTaka`) VALUES " +
                    "('east_mega_haat', 0, 0, 35000)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `zone_unlocks` (`zoneId`, `isUnlocked`, `unlockedDay`, `costTaka`) VALUES " +
                    "('sw_agro_hub', 0, 0, 65000)"
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `building_progression` (
                    `buildingId` TEXT NOT NULL,
                    `expansionLevel` INTEGER NOT NULL,
                    `prestigeStars` INTEGER NOT NULL,
                    `yieldMultiplier` REAL NOT NULL,
                    PRIMARY KEY(`buildingId`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `endless_quests` (
                    `questId` TEXT NOT NULL,
                    `cadence` TEXT NOT NULL,
                    `metricType` TEXT NOT NULL,
                    `titleKey` TEXT NOT NULL,
                    `targetCount` INTEGER NOT NULL,
                    `currentCount` INTEGER NOT NULL,
                    `rewardTaka` INTEGER NOT NULL,
                    `status` TEXT NOT NULL,
                    `cycleDay` INTEGER NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    PRIMARY KEY(`questId`)
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_endless_quests_cadence_cycleDay` ON `endless_quests` (`cadence`, `cycleDay`)"
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `achievements` (
                    `achievementId` TEXT NOT NULL,
                    `currentValue` INTEGER NOT NULL,
                    `claimedTier` INTEGER NOT NULL,
                    PRIMARY KEY(`achievementId`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `streak_state` (
                    `streakId` INTEGER NOT NULL,
                    `currentStreakDays` INTEGER NOT NULL,
                    `longestStreakDays` INTEGER NOT NULL,
                    `lastClaimGameDay` INTEGER NOT NULL,
                    `lastClaimEpochMs` INTEGER NOT NULL,
                    `totalDaysClaimed` INTEGER NOT NULL,
                    PRIMARY KEY(`streakId`)
                )
                """.trimIndent()
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `streak_state` (`streakId`, `currentStreakDays`, `longestStreakDays`, `lastClaimGameDay`, `lastClaimEpochMs`, `totalDaysClaimed`) " +
                    "VALUES (1, 0, 0, 0, 0, 0)"
            )
        }
    }

    /**
     * Explicit, non-destructive schema migration from v7 (Milestone 9-12) to v8 (Gram-to-District-Town v1.0.0-v1.3.1).
     * Purely additive CREATE TABLE IF NOT EXISTS + INSERT OR IGNORE seeds — existing v7 tables are untouched.
     */
    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `player_xp` (
                    `id` INTEGER NOT NULL,
                    `totalXp` INTEGER NOT NULL,
                    `level` INTEGER NOT NULL,
                    `claimedRoadmapLevelsCsv` TEXT NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL("INSERT OR IGNORE INTO `player_xp` (`id`, `totalXp`, `level`, `claimedRoadmapLevelsCsv`) VALUES (1, 0, 1, '')")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `orchard_trees` (
                    `treeId` TEXT NOT NULL,
                    `fruitType` TEXT NOT NULL,
                    `sectorId` TEXT NOT NULL,
                    `plantedDay` INTEGER NOT NULL,
                    `lastHarvestDay` INTEGER NOT NULL,
                    `isPlanted` INTEGER NOT NULL,
                    PRIMARY KEY(`treeId`)
                )
                """.trimIndent()
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `orchard_trees` (`treeId`, `fruitType`, `sectorId`, `plantedDay`, `lastHarvestDay`, `isPlanted`) VALUES " +
                    "('tree_mango_1', 'MANGO', 'core_village', 0, 0, 0)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `orchard_trees` (`treeId`, `fruitType`, `sectorId`, `plantedDay`, `lastHarvestDay`, `isPlanted`) VALUES " +
                    "('tree_banana_1', 'BANANA', 'core_village', 0, 0, 0)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `orchard_trees` (`treeId`, `fruitType`, `sectorId`, `plantedDay`, `lastHarvestDay`, `isPlanted`) VALUES " +
                    "('tree_litchi_1', 'LITCHI', 'river_port_char', 0, 0, 0)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `orchard_trees` (`treeId`, `fruitType`, `sectorId`, `plantedDay`, `lastHarvestDay`, `isPlanted`) VALUES " +
                    "('tree_jackfruit_1', 'JACKFRUIT', 'river_port_char', 0, 0, 0)"
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `factory_jobs` (
                    `jobId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `factoryId` TEXT NOT NULL,
                    `recipeId` TEXT NOT NULL,
                    `batchCount` INTEGER NOT NULL,
                    `startedGameMinute` REAL NOT NULL,
                    `durationMinutes` REAL NOT NULL,
                    `outputItemId` TEXT NOT NULL,
                    `outputQty` INTEGER NOT NULL,
                    `status` TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `storage_items` (
                    `itemId` TEXT NOT NULL,
                    `quantity` INTEGER NOT NULL,
                    `preserved` INTEGER NOT NULL,
                    PRIMARY KEY(`itemId`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `workers` (
                    `workerId` TEXT NOT NULL,
                    `role` TEXT NOT NULL,
                    `displayKey` TEXT NOT NULL,
                    `skillLevel` INTEGER NOT NULL,
                    `dailyWageTaka` INTEGER NOT NULL,
                    `isHired` INTEGER NOT NULL,
                    `assignedTask` TEXT NOT NULL,
                    `lastReportDay` INTEGER NOT NULL,
                    PRIMARY KEY(`workerId`)
                )
                """.trimIndent()
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `workers` (`workerId`, `role`, `displayKey`, `skillLevel`, `dailyWageTaka`, `isHired`, `assignedTask`, `lastReportDay`) VALUES " +
                    "('w_farmer_rahim', 'FARMER', 'worker_rahim', 1, 180, 0, 'WATER_CROPS', 0)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `workers` (`workerId`, `role`, `displayKey`, `skillLevel`, `dailyWageTaka`, `isHired`, `assignedTask`, `lastReportDay`) VALUES " +
                    "('w_gardener_amina', 'GARDENER', 'worker_amina', 1, 220, 0, 'HARVEST_ORCHARD', 0)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `workers` (`workerId`, `role`, `displayKey`, `skillLevel`, `dailyWageTaka`, `isHired`, `assignedTask`, `lastReportDay`) VALUES " +
                    "('w_miller_karim', 'MILL_OPERATOR', 'worker_karim', 2, 320, 0, 'RUN_MILL', 0)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `workers` (`workerId`, `role`, `displayKey`, `skillLevel`, `dailyWageTaka`, `isHired`, `assignedTask`, `lastReportDay`) VALUES " +
                    "('w_livestock_salam', 'LIVESTOCK_HELPER', 'worker_salam', 2, 260, 0, 'FEED_ANIMALS', 0)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `workers` (`workerId`, `role`, `displayKey`, `skillLevel`, `dailyWageTaka`, `isHired`, `assignedTask`, `lastReportDay`) VALUES " +
                    "('w_delivery_babul', 'DELIVERY_HELPER', 'worker_babul', 3, 400, 0, 'SELL_SURPLUS', 0)"
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `fleet_vehicles` (
                    `vehicleId` TEXT NOT NULL,
                    `isOwned` INTEGER NOT NULL,
                    `upgradeLevel` INTEGER NOT NULL,
                    `fuelPercent` REAL NOT NULL,
                    `cargoUsed` INTEGER NOT NULL,
                    `cargoCapacity` INTEGER NOT NULL,
                    `posX` REAL NOT NULL,
                    `posZ` REAL NOT NULL,
                    `colorId` TEXT NOT NULL,
                    PRIMARY KEY(`vehicleId`)
                )
                """.trimIndent()
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `fleet_vehicles` (`vehicleId`, `isOwned`, `upgradeLevel`, `fuelPercent`, `cargoUsed`, `cargoCapacity`, `posX`, `posZ`, `colorId`) VALUES " +
                    "('cargo_van', 0, 1, 100.0, 0, 40, 12.0, 18.0, 'emerald')"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `fleet_vehicles` (`vehicleId`, `isOwned`, `upgradeLevel`, `fuelPercent`, `cargoUsed`, `cargoCapacity`, `posX`, `posZ`, `colorId`) VALUES " +
                    "('mini_tractor', 0, 1, 100.0, 0, 28, -18.0, 12.0, 'crimson')"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `fleet_vehicles` (`vehicleId`, `isOwned`, `upgradeLevel`, `fuelPercent`, `cargoUsed`, `cargoCapacity`, `posX`, `posZ`, `colorId`) VALUES " +
                    "('engine_trawler', 0, 1, 100.0, 0, 60, -165.0, 65.0, 'cobalt')"
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `hatchery_ponds` (
                    `pondId` TEXT NOT NULL,
                    `species` TEXT NOT NULL,
                    `stockCount` INTEGER NOT NULL,
                    `fedUntilGameMinute` REAL NOT NULL,
                    `growthProgress` REAL NOT NULL,
                    `isReady` INTEGER NOT NULL,
                    `lastHarvestDay` INTEGER NOT NULL,
                    PRIMARY KEY(`pondId`)
                )
                """.trimIndent()
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `hatchery_ponds` (`pondId`, `species`, `stockCount`, `fedUntilGameMinute`, `growthProgress`, `isReady`, `lastHarvestDay`) VALUES " +
                    "('hatchery_rohu', 'ROHU', 0, 0.0, 0.0, 0, 0)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `hatchery_ponds` (`pondId`, `species`, `stockCount`, `fedUntilGameMinute`, `growthProgress`, `isReady`, `lastHarvestDay`) VALUES " +
                    "('hatchery_hilsa', 'HILSA', 0, 0.0, 0.0, 0, 0)"
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `furniture_items` (
                    `instanceId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `furnitureId` TEXT NOT NULL,
                    `zone` TEXT NOT NULL,
                    `gridX` INTEGER NOT NULL,
                    `gridY` INTEGER NOT NULL,
                    `rotationDeg` INTEGER NOT NULL,
                    `isPlaced` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `bank_account` (
                    `accountId` INTEGER NOT NULL,
                    `savingsBalance` INTEGER NOT NULL,
                    `loanPrincipal` INTEGER NOT NULL,
                    `loanDueGameDay` INTEGER NOT NULL,
                    `dailyInterestRateBps` INTEGER NOT NULL,
                    `lastInterestDay` INTEGER NOT NULL,
                    PRIMARY KEY(`accountId`)
                )
                """.trimIndent()
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `bank_account` (`accountId`, `savingsBalance`, `loanPrincipal`, `loanDueGameDay`, `dailyInterestRateBps`, `lastInterestDay`) VALUES " +
                    "(1, 0, 0, 0, 150, 0)"
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `district_sectors` (
                    `sectorId` TEXT NOT NULL,
                    `isUnlocked` INTEGER NOT NULL,
                    `unlockedDay` INTEGER NOT NULL,
                    `requiredPlayerLevel` INTEGER NOT NULL,
                    `costTaka` INTEGER NOT NULL,
                    PRIMARY KEY(`sectorId`)
                )
                """.trimIndent()
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `district_sectors` (`sectorId`, `isUnlocked`, `unlockedDay`, `requiredPlayerLevel`, `costTaka`) VALUES " +
                    "('union_ganj', 0, 0, 11, 25000)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `district_sectors` (`sectorId`, `isUnlocked`, `unlockedDay`, `requiredPlayerLevel`, `costTaka`) VALUES " +
                    "('river_port_char', 0, 0, 22, 65000)"
            )
            db.execSQL(
                "INSERT OR IGNORE INTO `district_sectors` (`sectorId`, `isUnlocked`, `unlockedDay`, `requiredPlayerLevel`, `costTaka`) VALUES " +
                    "('district_town', 0, 0, 35, 160000)"
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `expansion_meta` (
                    `metaKey` TEXT NOT NULL,
                    `metaValue` TEXT NOT NULL,
                    PRIMARY KEY(`metaKey`)
                )
                """.trimIndent()
            )
        }
    }

    /**
     * Explicit, non-destructive schema migration registry.
     * Destructive migration fallback is intentionally forbidden so player saves are never lost.
     */
    val ALL_MIGRATIONS: Array<Migration> = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
        MIGRATION_6_7,
        MIGRATION_7_8,
    )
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
        VehicleStateEntity::class,
        ZoneUnlockEntity::class,
        BuildingProgressionEntity::class,
        EndlessQuestEntity::class,
        AchievementEntity::class,
        StreakStateEntity::class,
        PlayerXpEntity::class,
        OrchardTreeEntity::class,
        FactoryJobEntity::class,
        StorageItemEntity::class,
        WorkerEntity::class,
        FleetVehicleEntity::class,
        HatcheryPondEntity::class,
        FurnitureItemEntity::class,
        BankAccountEntity::class,
        DistrictSectorEntity::class,
        ExpansionMetaEntity::class,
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
    abstract fun vehicleDao(): VehicleDao
    abstract fun zoneUnlockDao(): ZoneUnlockDao
    abstract fun buildingProgressionDao(): BuildingProgressionDao
    abstract fun endlessQuestDao(): EndlessQuestDao
    abstract fun achievementDao(): AchievementDao
    abstract fun streakStateDao(): StreakStateDao
    abstract fun playerXpDao(): PlayerXpDao
    abstract fun orchardTreeDao(): OrchardTreeDao
    abstract fun factoryJobDao(): FactoryJobDao
    abstract fun storageItemDao(): StorageItemDao
    abstract fun workerDao(): WorkerDao
    abstract fun fleetVehicleDao(): FleetVehicleDao
    abstract fun hatcheryPondDao(): HatcheryPondDao
    abstract fun furnitureItemDao(): FurnitureItemDao
    abstract fun bankAccountDao(): BankAccountDao
    abstract fun districtSectorDao(): DistrictSectorDao
    abstract fun expansionMetaDao(): ExpansionMetaDao

    companion object {
        const val DATABASE_NAME = "amar_gram_offline.db"
        const val SCHEMA_VERSION = 8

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
