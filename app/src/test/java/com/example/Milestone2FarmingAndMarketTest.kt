package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.AppLanguage
import com.example.data.db.CropPlotEntity
import com.example.data.db.CropType
import com.example.data.db.DatabaseMigrations
import com.example.data.db.ItemCategory
import com.example.data.db.WeatherType
import com.example.data.repository.GameRepository
import com.example.domain.CropGrowthEngine
import com.example.domain.EconomyResult
import com.example.domain.FarmActionResult
import com.example.domain.FarmingBalance
import com.example.domain.GameCatalog
import com.example.domain.ItemIds
import com.example.domain.PlotQuickAction
import com.example.domain.SaveStatePayload
import com.example.domain.VillageConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone2FarmingAndMarketTest {
    private lateinit var context: Context
    private lateinit var db: AmarGramDatabase
    private lateinit var repo: GameRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AmarGramDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun growthEnginePausesWhenDryAndNeverRetroactivelyCreditsIncomingRain() {
        val dryPlanted = CropPlotEntity(
            plotId = 1,
            cropType = CropType.POTATO, // 1440 min base
            plantedAtGameMinute = 500.0,
            growthStage = 0,
            soilPrepared = true,
            isWatered = false,
            isFertilized = false,
            isReadyToHarvest = false,
            growthProgressMinutes = 0.0,
            wateredUntilGameMinute = 0.0,
            lastEvaluatedGameMinute = 500.0,
            worldX = 0f,
            worldZ = 0f,
        )

        // Dry for 20 hours -> pauses at 0 progress, does not rot
        val stillDry = CropGrowthEngine.evaluatePlot(dryPlanted, nowGameMinute = 1700.0, isRaining = false)
        assertEquals(0.0, stillDry.plot.growthProgressMinutes, 1e-3)
        assertFalse(stillDry.plot.isWatered)
        assertEquals(CropType.POTATO, stillDry.plot.cropType)

        // Rain begins at minute 2000 after being dry since 500 -> does NOT retroactively add 1500 min
        val rainStarts = CropGrowthEngine.evaluatePlot(dryPlanted, nowGameMinute = 2000.0, isRaining = true)
        assertTrue(rainStarts.shouldPersist)
        assertTrue(rainStarts.becameWateredByRain)
        assertTrue(rainStarts.plot.isWatered)
        assertEquals(0.0, rainStarts.plot.growthProgressMinutes, 1e-3)
        assertEquals(2000.0 + FarmingBalance.WATER_DURATION_MINUTES, rainStarts.plot.wateredUntilGameMinute, 1e-3)

        // Subsequent 500 min while moist advances cleanly to stage 1 (500/1440 = 0.347 >= 0.30)
        val stage1 = CropGrowthEngine.evaluatePlot(rainStarts.plot, nowGameMinute = 2500.0, isRaining = false)
        assertEquals(500.0, stage1.plot.growthProgressMinutes, 1e-3)
        assertEquals(1, stage1.plot.growthStage)
        assertFalse(stage1.plot.isReadyToHarvest)

        // Advance to minute 3000 -> 1000/1440 = 0.694 >= 0.66 -> stage 2
        val stage2 = CropGrowthEngine.evaluatePlot(stage1.plot, nowGameMinute = 3000.0, isRaining = false)
        assertEquals(2, stage2.plot.growthStage)

        // Advance to minute 3500 -> capped at 1440, ready to harvest (stage 3)
        val ready = CropGrowthEngine.evaluatePlot(stage2.plot, nowGameMinute = 3500.0, isRaining = false)
        assertEquals(1440.0, ready.plot.growthProgressMinutes, 1e-3)
        assertEquals(3, ready.plot.growthStage)
        assertTrue(ready.plot.isReadyToHarvest)
        assertTrue(ready.becameReady)
    }

    @Test
    fun growthEngineAppliesFertilizerSpeedAndQuickActions() {
        val fallow = CropPlotEntity(plotId = 1, worldX = 0f, worldZ = 0f)
        assertEquals(PlotQuickAction.TILL, CropGrowthEngine.nextQuickAction(fallow))

        val tilled = fallow.copy(soilPrepared = true)
        assertEquals(PlotQuickAction.PLANT, CropGrowthEngine.nextQuickAction(tilled))

        val plantedDry = tilled.copy(cropType = CropType.RICE, plantedAtGameMinute = 100.0, lastEvaluatedGameMinute = 100.0)
        assertEquals(PlotQuickAction.WATER, CropGrowthEngine.nextQuickAction(plantedDry))

        val fertilizedWet = plantedDry.copy(
            isWatered = true,
            isFertilized = true,
            wateredUntilGameMinute = 100.0 + FarmingBalance.WATER_DURATION_MINUTES,
        )
        assertEquals(PlotQuickAction.INSPECT, CropGrowthEngine.nextQuickAction(fertilizedWet))

        // 1000 watered minutes * 1.35 = 1350 progress on Rice (2160 base)
        val after = CropGrowthEngine.evaluatePlot(fertilizedWet, nowGameMinute = 1100.0, isRaining = false).plot
        assertEquals(1350.0, after.growthProgressMinutes, 1e-3)
        assertEquals(1, after.growthStage) // 1350/2160 = 0.625 < 0.66
        assertEquals(600.0, CropGrowthEngine.remainingEffectiveMinutes(after), 1e-2) // (2160-1350)/1.35

        // Ready plot quick action is HARVEST even if soil dried
        val readyDry = after.copy(isWatered = false, isReadyToHarvest = true, growthStage = 3)
        assertEquals(PlotQuickAction.HARVEST, CropGrowthEngine.nextQuickAction(readyDry))
    }

    @Test
    fun fullFarmingLifecycleWithFertilizerAndUproot() = runTest {
        repo.startNewGame()
        val t0 = VillageConstants.STARTING_TIME_MINUTES.toDouble()

        // Verify starter hoe & compost are seeded
        assertEquals(1, db.inventoryDao().getItem(ItemIds.TOOL_HOE)?.quantity)
        assertEquals(2, db.inventoryDao().getItem(ItemIds.FERTILIZER_COMPOST)?.quantity)

        // Till -> Plant Potato -> Water -> Fertilize -> Harvest after maturity
        val till = repo.farming.tillPlot(1, t0, isRaining = false) as FarmActionResult.Success
        assertEquals(92, till.remainingEnergy)
        assertTrue(till.plot.soilPrepared)
        assertFalse(till.plot.isWatered)

        val plant = repo.farming.plantCrop(1, CropType.POTATO, t0 + 1, isRaining = false) as FarmActionResult.Success
        assertEquals(89, plant.remainingEnergy)
        assertEquals(2, db.inventoryDao().getItem(ItemIds.SEED_POTATO)?.quantity)

        val water = repo.farming.waterPlot(1, t0 + 2) as FarmActionResult.Success
        assertEquals(84, water.remainingEnergy)
        assertTrue(water.plot.isWatered)

        // Re-watering already wet plot is rejected without charging energy
        assertEquals(FarmActionResult.InvalidState, repo.farming.waterPlot(1, t0 + 3))
        assertEquals(84, db.playerDao().getPlayer()!!.energyCondition)

        val fert = repo.farming.fertilizePlot(1, t0 + 4, isRaining = false) as FarmActionResult.Success
        assertEquals(82, fert.remainingEnergy)
        assertTrue(fert.plot.isFertilized)
        assertEquals(1, db.inventoryDao().getItem(ItemIds.FERTILIZER_COMPOST)?.quantity)

        // Too early to harvest
        assertEquals(FarmActionResult.InvalidState, repo.farming.harvestPlot(1, t0 + 500, isRaining = false))

        // Potato 1440 / 1.35 = 1066.7 min -> ready at t0 + 1100
        val harvest = repo.farming.harvestPlot(1, t0 + 1100, isRaining = false) as FarmActionResult.Success
        assertEquals(78, harvest.remainingEnergy)
        assertEquals(CropType.POTATO, harvest.harvestedCrop)
        assertEquals(4, harvest.harvestedQuantity) // base 3 + 1 fertilizer bonus
        assertEquals(4, db.inventoryDao().getItem(ItemIds.CROP_POTATO)?.quantity)
        assertFalse(harvest.plot.soilPrepared)
        assertNull(harvest.plot.cropType)

        // Uproot keeps plot tilled and clears crop/fertilizer
        assertTrue(repo.farming.tillPlot(2, t0 + 1101, isRaining = false) is FarmActionResult.Success)
        assertTrue(repo.farming.plantCrop(2, CropType.RICE, t0 + 1102, isRaining = false) is FarmActionResult.Success)
        assertTrue(repo.farming.fertilizePlot(2, t0 + 1103, isRaining = false) is FarmActionResult.Success)
        val uproot = repo.farming.uprootPlot(2, t0 + 1110) as FarmActionResult.Success
        assertTrue(uproot.plot.soilPrepared)
        assertNull(uproot.plot.cropType)
        assertFalse(uproot.plot.isFertilized)
        assertEquals(63, uproot.remainingEnergy) // 78 - 8 - 3 - 2 - 2
    }

    @Test
    fun upgradedToolsReduceEnergyAndLowEnergyBlocksActions() = runTest {
        repo.startNewGame()
        val t0 = VillageConstants.STARTING_TIME_MINUTES.toDouble()

        val steelHoe = GameCatalog.findItem(ItemIds.TOOL_STEEL_HOE)!!
        val largeCan = GameCatalog.findItem(ItemIds.TOOL_LARGE_WATERING_CAN)!!
        assertTrue(
            repo.buyItem(steelHoe.itemId, steelHoe.nameKey, steelHoe.category, 1, steelHoe.buyPrice!!, 0L)
                is EconomyResult.Success
        )
        assertTrue(
            repo.buyItem(largeCan.itemId, largeCan.nameKey, largeCan.category, 1, largeCan.buyPrice!!, 0L)
                is EconomyResult.Success
        )

        // Duplicate unique tool rejected
        assertEquals(
            EconomyResult.AlreadyOwned,
            repo.buyItem(steelHoe.itemId, steelHoe.nameKey, steelHoe.category, 1, steelHoe.buyPrice!!, 0L),
        )
        assertEquals(1, db.inventoryDao().getItem(ItemIds.TOOL_STEEL_HOE)?.quantity)

        // Selling non-sellable tool rejected
        assertEquals(EconomyResult.NotSellable, repo.sellItem(ItemIds.TOOL_STEEL_HOE, 1))

        // Upgraded till = 5 energy, upgraded water = 3 energy
        val tilled = repo.farming.tillPlot(1, t0, isRaining = false) as FarmActionResult.Success
        assertEquals(95, tilled.remainingEnergy)
        val watered = repo.farming.waterPlot(1, t0 + 1) as FarmActionResult.Success
        assertEquals(92, watered.remainingEnergy)

        // Drop energy to 2 -> till rejected without modifying plot 2
        db.playerDao().updateEnergy(2)
        val blocked = repo.farming.tillPlot(2, t0 + 2, isRaining = false)
        assertTrue(blocked is FarmActionResult.InsufficientEnergy)
        assertEquals(5, (blocked as FarmActionResult.InsufficientEnergy).required)
        assertFalse(db.cropPlotDao().getPlot(2)!!.soilPrepared)
    }

    @Test
    fun restAndTeaStallRestoreEnergyAndRecordOrderedLedger() = runTest {
        repo.startNewGame(nowEpochMs = 1_000L)
        val t0 = VillageConstants.STARTING_TIME_MINUTES.toDouble()

        // Plant & water potato on plot 1, drain energy to 40
        assertTrue(repo.farming.tillPlot(1, t0, isRaining = false) is FarmActionResult.Success)
        assertTrue(repo.farming.plantCrop(1, CropType.POTATO, t0 + 1, isRaining = false) is FarmActionResult.Success)
        assertTrue(repo.farming.waterPlot(1, t0 + 2) is FarmActionResult.Success)
        db.playerDao().updateEnergy(100)

        // Tea rejected when energy is full
        assertEquals(EconomyResult.EnergyFull, repo.buyTeaAtStall(nowEpochMs = 2_000L))

        // Drain energy and buy tea (+35, costs 10)
        db.playerDao().updateEnergy(40)
        val tea = repo.buyTeaAtStall(nowEpochMs = 3_000L) as EconomyResult.Success
        assertEquals(75, db.playerDao().getPlayer()!!.energyCondition)
        assertEquals(1490L, tea.newBalance)

        // Tea caps cleanly at 100
        assertTrue(repo.buyTeaAtStall(nowEpochMs = 4_000L) is EconomyResult.Success)
        assertEquals(100, db.playerDao().getPlayer()!!.energyCondition)

        // Tea rejected when player has < 10 Taka
        db.playerDao().updateEnergy(50)
        db.playerDao().updateMoney(5L)
        assertTrue(repo.buyTeaAtStall(nowEpochMs = 5_000L) is EconomyResult.InsufficientFunds)

        // Ledger returns newest first
        val ledger = repo.recentTransactionsFlow.first()
        assertEquals(2, ledger.size)
        assertEquals(4_000L, ledger[0].createdEpochMs)
        assertEquals(3_000L, ledger[1].createdEpochMs)
        assertEquals(ItemIds.SERVICE_TEA_CUP, ledger[0].itemId)

        // Rest overnight past potato maturity (t0 + 1460) -> restores energy to 100 and marks plot 1 ready
        val restRes = repo.restAndAdvanceWorld(
            SaveStatePayload(
                posX = VillageConstants.SPAWN_X,
                posY = VillageConstants.SPAWN_Y,
                posZ = VillageConstants.SPAWN_Z,
                yawDegrees = 180f,
                currentDay = 2,
                timeOfDayMinutes = 390f,
                weather = WeatherType.SUNNY,
                weatherDurationLeftMinutes = 240f,
                totalElapsedGameMinutes = t0 + 1460.0,
            ),
            nowEpochMs = 6_000L,
        )
        assertNotNull(restRes)
        assertEquals(1, restRes!!.newlyReadyCount)
        assertEquals(FarmingBalance.ENERGY_MAX, db.playerDao().getPlayer()!!.energyCondition)
        assertTrue(db.cropPlotDao().getPlot(1)!!.isReadyToHarvest)
    }

    @Test
    fun migrationFromV1ToV2PreservesRowsAndBackfillsHoe() = runTest {
        val dbName = "amar_gram_migration_1_2_test.db"
        context.deleteDatabase(dbName)
        try {
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbName)
                    .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL("CREATE TABLE IF NOT EXISTS `player` (`playerId` INTEGER NOT NULL, `playerName` TEXT NOT NULL, `posX` REAL NOT NULL, `posY` REAL NOT NULL, `posZ` REAL NOT NULL, `yawDegrees` REAL NOT NULL, `moneyTaka` INTEGER NOT NULL, `energyCondition` INTEGER NOT NULL, `selectedToolId` TEXT NOT NULL, `lastSavedEpochMs` INTEGER NOT NULL, PRIMARY KEY(`playerId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `world` (`worldId` INTEGER NOT NULL, `currentDay` INTEGER NOT NULL, `timeOfDayMinutes` REAL NOT NULL, `weather` TEXT NOT NULL, `weatherDurationLeftMinutes` REAL NOT NULL, `progressionStage` INTEGER NOT NULL, `totalElapsedGameMinutes` REAL NOT NULL, `hasActiveSave` INTEGER NOT NULL, PRIMARY KEY(`worldId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `inventory` (`itemId` TEXT NOT NULL, `itemNameKey` TEXT NOT NULL, `quantity` INTEGER NOT NULL, `category` TEXT NOT NULL, `unitSellPrice` INTEGER NOT NULL, PRIMARY KEY(`itemId`))")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_inventory_category` ON `inventory` (`category`)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `crop_plots` (`plotId` INTEGER NOT NULL, `cropType` TEXT, `plantedAtGameMinute` REAL NOT NULL, `growthStage` INTEGER NOT NULL, `soilPrepared` INTEGER NOT NULL, `isWatered` INTEGER NOT NULL, `isFertilized` INTEGER NOT NULL, `isReadyToHarvest` INTEGER NOT NULL, `worldX` REAL NOT NULL, `worldZ` REAL NOT NULL, PRIMARY KEY(`plotId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `animals` (`animalId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `animalType` TEXT NOT NULL, `zoneId` TEXT NOT NULL, `healthCondition` INTEGER NOT NULL, `feedStatus` INTEGER NOT NULL, `lastFedGameMinute` REAL NOT NULL, `lastProducedGameMinute` REAL NOT NULL, `productionReady` INTEGER NOT NULL, `quantity` INTEGER NOT NULL)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_animals_zoneId` ON `animals` (`zoneId`)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `buildings` (`buildingId` TEXT NOT NULL, `buildingType` TEXT NOT NULL, `upgradeLevel` INTEGER NOT NULL, `constructionStatus` TEXT NOT NULL, `worldX` REAL NOT NULL, `worldZ` REAL NOT NULL, `rotationYDegrees` REAL NOT NULL, PRIMARY KEY(`buildingId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`transactionId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `transactionType` TEXT NOT NULL, `itemId` TEXT NOT NULL, `quantity` INTEGER NOT NULL, `totalAmount` INTEGER NOT NULL, `gameDay` INTEGER NOT NULL, `gameTimeMinutes` REAL NOT NULL, `createdEpochMs` INTEGER NOT NULL)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_createdEpochMs` ON `transactions` (`createdEpochMs`)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `missions` (`missionId` TEXT NOT NULL, `titleKey` TEXT NOT NULL, `descriptionKey` TEXT NOT NULL, `targetCount` INTEGER NOT NULL, `currentCount` INTEGER NOT NULL, `rewardTaka` INTEGER NOT NULL, `status` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`missionId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `game_settings` (`settingsId` INTEGER NOT NULL, `languageCode` TEXT NOT NULL, `graphicsQuality` TEXT NOT NULL, `cameraMode` TEXT NOT NULL, `thirdPersonDistance` REAL NOT NULL, `musicVolume` REAL NOT NULL, `sfxVolume` REAL NOT NULL, `controlSensitivity` REAL NOT NULL, PRIMARY KEY(`settingsId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'a6aec38afcde78c7bccfd43cfedeedf6')")
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build()
            )
            helper.writableDatabase.use { raw ->
                raw.execSQL("INSERT INTO player VALUES(1, 'Rahim', 2.5, 0.1, -4.0, 90.0, 2345, 72, 'tool_hand', 9999)")
                raw.execSQL("INSERT INTO world VALUES(1, 4, 600.0, 'SUNNY', 180.0, 1, 5000.0, 1)")
                raw.execSQL("INSERT INTO inventory VALUES('seed_rice', 'item_seed_rice', 9, 'SEED', 12)")
                raw.execSQL("INSERT INTO crop_plots VALUES(3, 'RICE', 4500.0, 0, 1, 0, 0, 0, -10.0, 4.0)")
                raw.execSQL("INSERT INTO game_settings VALUES(1, 'en', 'HIGH', 'FIRST_PERSON', 4.0, 0.5, 0.8, 1.2)")
            }
            helper.close()

            val migratedDb = Room.databaseBuilder(context, AmarGramDatabase::class.java, dbName)
                .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
                .allowMainThreadQueries()
                .build()
            try {
                // Verify migrated raw columns before loadActiveSave mutates anything
                val rawPlot = migratedDb.cropPlotDao().getPlot(3)
                assertNotNull(rawPlot)
                assertEquals(CropType.RICE, rawPlot!!.cropType)
                assertEquals(0.0, rawPlot.growthProgressMinutes, 1e-6)
                assertEquals(0.0, rawPlot.wateredUntilGameMinute, 1e-6)
                assertEquals(0.0, rawPlot.lastEvaluatedGameMinute, 1e-6)
                assertNull(migratedDb.inventoryDao().getItem(ItemIds.TOOL_HOE))

                // loadActiveSave preserves v1 state and backfills starter tool_hoe
                val migratedRepo = GameRepository(migratedDb, ioDispatcher = Dispatchers.Unconfined)
                val loaded = migratedRepo.loadActiveSave()
                assertNotNull(loaded)
                assertEquals("Rahim", loaded!!.player.playerName)
                assertEquals(2345L, loaded.player.moneyTaka)
                assertEquals(72, loaded.player.energyCondition)
                assertEquals(4, loaded.world.currentDay)
                assertEquals(AppLanguage.ENGLISH.code, loaded.settings.languageCode)
                assertEquals(9, migratedDb.inventoryDao().getItem(ItemIds.SEED_RICE)?.quantity)
                assertEquals(1, migratedDb.inventoryDao().getItem(ItemIds.TOOL_HOE)?.quantity)
            } finally {
                migratedDb.close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }
}
