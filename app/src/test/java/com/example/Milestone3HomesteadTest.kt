package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.AnimalEntity
import com.example.data.db.AnimalType
import com.example.data.db.AppLanguage
import com.example.data.db.BuildingEntity
import com.example.data.db.ConstructionStatus
import com.example.data.db.CropType
import com.example.data.db.DatabaseMigrations
import com.example.data.db.InventoryEntity
import com.example.data.db.ItemCategory
import com.example.data.db.MissionStatus
import com.example.data.db.TransactionType
import com.example.data.db.WeatherType
import com.example.data.repository.GameRepository
import com.example.domain.AnimalZones
import com.example.domain.BuildingActionResult
import com.example.domain.BuildingIds
import com.example.domain.EconomyResult
import com.example.domain.FarmActionResult
import com.example.domain.FarmingBalance
import com.example.domain.GameCatalog
import com.example.domain.HomesteadCatalog
import com.example.domain.InteractableType
import com.example.domain.ItemIds
import com.example.domain.LivestockActionResult
import com.example.domain.LivestockBalance
import com.example.domain.LivestockGrowthEngine
import com.example.domain.MissionClaimResult
import com.example.domain.MissionIds
import com.example.domain.SaveStatePayload
import com.example.domain.VillageConstants
import com.example.engine.character.CharacterController
import com.example.engine.world.AabbCollider
import com.example.engine.world.VillageCollision
import com.example.engine.world.VillageLayout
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
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone3HomesteadTest {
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

    private suspend fun grantItem(itemId: String, quantity: Int) {
        val def = GameCatalog.findItem(itemId) ?: error("Unknown catalog item: $itemId")
        val existing = db.inventoryDao().getItem(itemId)
        db.inventoryDao().upsert(
            InventoryEntity(
                itemId = def.itemId,
                itemNameKey = def.nameKey,
                quantity = (existing?.quantity ?: 0) + quantity,
                category = def.category,
                unitSellPrice = def.sellPrice,
            )
        )
    }

    private suspend fun buildChickenShelterL1() {
        db.playerDao().updateMoney(50_000L)
        grantItem(ItemIds.MAT_BAMBOO, 4)
        grantItem(ItemIds.MAT_TIN, 1)
        val res = repo.homestead.upgradeOrBuildBuilding(BuildingIds.CHICKEN_SHELTER)
        assertTrue("Expected chicken shelter L1 to build, got $res", res is BuildingActionResult.Success)
    }

    private suspend fun buildCowShedL1() {
        db.playerDao().updateMoney(50_000L)
        grantItem(ItemIds.MAT_BAMBOO, 6)
        grantItem(ItemIds.MAT_BRICK, 2)
        grantItem(ItemIds.MAT_TIN, 2)
        val res = repo.homestead.upgradeOrBuildBuilding(BuildingIds.COW_SHED)
        assertTrue("Expected cow shed L1 to build, got $res", res is BuildingActionResult.Success)
    }

    @Test
    fun livestockGrowthEnginePausesWhenHungryAndNeverKills() {
        // Hungry chicken (cycle = 1440 min) stays healthy at 0 progress indefinitely
        val hungryHen = AnimalEntity(
            animalId = 1L,
            animalType = AnimalType.CHICKEN,
            zoneId = AnimalZones.CHICKEN_SHELTER,
            healthCondition = 100,
            feedStatus = 0,
            lastFedGameMinute = 0.0,
            lastProducedGameMinute = 0.0,
            productionReady = false,
            quantity = 1,
            fedUntilGameMinute = 0.0,
            progressMinutes = 0.0,
            lastEvaluatedGameMinute = 500.0,
        )
        val stillHungry = LivestockGrowthEngine.evaluateAnimal(hungryHen, nowGameMinute = 5_000.0)
        assertEquals(0.0, stillHungry.animal.progressMinutes, 1e-4)
        assertEquals(100, stillHungry.animal.healthCondition)
        assertEquals(0, stillHungry.animal.feedStatus)
        assertFalse(stillHungry.animal.productionReady)
        assertTrue(LivestockGrowthEngine.canFeed(stillHungry.animal, 5_000.0))

        // Fed chicken: verify 12h (720 min) refill threshold & readiness clamping
        val fedHen = hungryHen.copy(
            feedStatus = 100,
            lastFedGameMinute = 1_000.0,
            fedUntilGameMinute = 1_000.0 + LivestockBalance.FEED_DURATION_MINUTES, // 2500
            lastEvaluatedGameMinute = 1_000.0,
        )
        val midFed = LivestockGrowthEngine.evaluateAnimal(fedHen, nowGameMinute = 1_600.0)
        assertEquals(600.0, midFed.animal.progressMinutes, 1e-4)
        assertFalse(LivestockGrowthEngine.canFeed(midFed.animal, 1_600.0)) // 900 min > 720

        val lowFed = LivestockGrowthEngine.evaluateAnimal(midFed.animal, nowGameMinute = 1_800.0)
        assertEquals(800.0, lowFed.animal.progressMinutes, 1e-4)
        assertTrue(LivestockGrowthEngine.canFeed(lowFed.animal, 1_800.0)) // 700 min <= 720

        val readyHen = LivestockGrowthEngine.evaluateAnimal(lowFed.animal, nowGameMinute = 3_500.0)
        assertTrue(readyHen.becameReady)
        assertTrue(readyHen.animal.productionReady)
        assertEquals(1440.0, readyHen.animal.progressMinutes, 1e-4)
        assertEquals(100, readyHen.animal.healthCondition)
        assertFalse(LivestockGrowthEngine.canFeed(readyHen.animal, 3_500.0)) // ready blocks re-feed

        // Partial-feed overnight clamping: pond fish (cycle = 2160 min) fed for 1500 min, then left until +3000
        val fedFish = AnimalEntity(
            animalId = 2L,
            animalType = AnimalType.POND_FISH_BATCH,
            zoneId = AnimalZones.POND_GHAT,
            healthCondition = 100,
            feedStatus = 100,
            lastFedGameMinute = 1_000.0,
            fedUntilGameMinute = 2_500.0,
            progressMinutes = 0.0,
            lastEvaluatedGameMinute = 1_000.0,
            quantity = LivestockBalance.POND_BATCH_FISH_COUNT,
        )
        val afterGap = LivestockGrowthEngine.evaluateAnimal(fedFish, nowGameMinute = 4_000.0)
        assertEquals(1500.0, afterGap.animal.progressMinutes, 1e-4)
        assertFalse(afterGap.animal.productionReady)
        assertEquals(0, afterGap.animal.feedStatus)
        assertEquals(100, afterGap.animal.healthCondition)
    }

    @Test
    fun pondFarmingLifecycleStockFeedAndOneTapCatch() = runTest {
        repo.startNewGame(nowEpochMs = 1_000L)
        val t0 = VillageConstants.STARTING_TIME_MINUTES.toDouble()

        // Insufficient funds & energy reject stocking cleanly
        db.playerDao().updateMoney(50L)
        assertTrue(repo.homestead.stockPondFingerlings(t0) is LivestockActionResult.InsufficientFunds)
        db.playerDao().updateMoney(VillageConstants.STARTING_MONEY_TAKA)
        db.playerDao().updateEnergy(2)
        assertTrue(repo.homestead.stockPondFingerlings(t0) is LivestockActionResult.InsufficientEnergy)
        db.playerDao().updateEnergy(100)

        // Stock 6 fingerlings for 120 Taka and 3 energy
        val stocked = repo.homestead.stockPondFingerlings(t0, nowEpochMs = 2_000L) as LivestockActionResult.Success
        assertEquals(1380L, stocked.newBalance)
        assertEquals(97, stocked.remainingEnergy)
        assertEquals(LivestockBalance.POND_BATCH_FISH_COUNT, stocked.produceQuantity)
        assertTrue(stocked.completedMissionIds.contains(MissionIds.STOCK_POND))

        // Duplicate batch rejected
        assertEquals(LivestockActionResult.AlreadyStocked, repo.homestead.stockPondFingerlings(t0 + 1))

        // Feed requires FEED_FISH
        assertEquals(
            LivestockActionResult.MissingFeed(ItemIds.FEED_FISH),
            repo.homestead.feedPondFish(t0 + 2),
        )
        grantItem(ItemIds.FEED_FISH, 2)

        val fed1 = repo.homestead.feedPondFish(t0 + 2) as LivestockActionResult.Success
        assertEquals(94, fed1.remainingEnergy)
        assertEquals(1, db.inventoryDao().getItem(ItemIds.FEED_FISH)?.quantity)

        // Already well-fed rejected immediately
        assertEquals(LivestockActionResult.AlreadyWellFed, repo.homestead.feedPondFish(t0 + 100))

        // Premature catch rejected even after first 1500 min (cycle is 2160 min)
        assertEquals(LivestockActionResult.NothingReady, repo.homestead.catchPondFish(t0 + 1_600))

        // Second feeding finishes the remaining 660 min -> one-tap catch yields 6 fish & clears batch
        assertTrue(repo.homestead.feedPondFish(t0 + 1_600) is LivestockActionResult.Success)
        assertNull(db.inventoryDao().getItem(ItemIds.FEED_FISH))

        val caught = repo.homestead.catchPondFish(t0 + 2_300) as LivestockActionResult.Success
        assertEquals(LivestockBalance.POND_BATCH_FISH_COUNT, caught.produceQuantity)
        assertEquals(86, caught.remainingEnergy) // 94 - 3 (feed) - 5 (catch)
        assertTrue(caught.completedMissionIds.contains(MissionIds.CATCH_FISH))
        assertEquals(6, db.inventoryDao().getItem(ItemIds.FISH_POND)?.quantity)
        assertTrue(db.animalDao().getAnimalsByZone(AnimalZones.POND_GHAT).isEmpty())
    }

    @Test
    fun instantBuildingConstructionAndUpgradesWithValidation() = runTest {
        repo.startNewGame(nowEpochMs = 1_000L)

        // Missing materials leaves money & building untouched
        val missingMat = repo.homestead.upgradeOrBuildBuilding(BuildingIds.CHICKEN_SHELTER)
        assertTrue(missingMat is BuildingActionResult.MissingMaterials)
        assertEquals(VillageConstants.STARTING_MONEY_TAKA, db.playerDao().getPlayer()!!.moneyTaka)
        assertEquals(ConstructionStatus.SITE, db.buildingDao().getBuilding(BuildingIds.CHICKEN_SHELTER)!!.constructionStatus)

        // Insufficient funds leaves materials untouched
        grantItem(ItemIds.MAT_BAMBOO, 4)
        grantItem(ItemIds.MAT_TIN, 1)
        db.playerDao().updateMoney(100L)
        assertTrue(repo.homestead.upgradeOrBuildBuilding(BuildingIds.CHICKEN_SHELTER) is BuildingActionResult.InsufficientFunds)
        assertEquals(4, db.inventoryDao().getItem(ItemIds.MAT_BAMBOO)?.quantity)

        // Build Chicken Shelter L0 -> L1 -> L2
        db.playerDao().updateMoney(10_000L)
        val coopL1 = repo.homestead.upgradeOrBuildBuilding(BuildingIds.CHICKEN_SHELTER, 2_000L) as BuildingActionResult.Success
        assertTrue(coopL1.isNewConstruction)
        assertEquals(1, coopL1.building.upgradeLevel)
        assertEquals(ConstructionStatus.BUILT, coopL1.building.constructionStatus)
        assertEquals(9_750L, coopL1.newBalance)
        assertTrue(coopL1.completedMissionIds.contains(MissionIds.BUILD_COOP))
        assertNull(db.inventoryDao().getItem(ItemIds.MAT_BAMBOO))
        assertNull(db.inventoryDao().getItem(ItemIds.MAT_TIN))

        grantItem(ItemIds.MAT_BAMBOO, 6)
        grantItem(ItemIds.MAT_BRICK, 4)
        grantItem(ItemIds.MAT_TIN, 2)
        val coopL2 = repo.homestead.upgradeOrBuildBuilding(BuildingIds.CHICKEN_SHELTER, 3_000L) as BuildingActionResult.Success
        assertFalse(coopL2.isNewConstruction)
        assertEquals(2, coopL2.building.upgradeLevel)
        assertEquals(9_150L, coopL2.newBalance)
        assertTrue(repo.homestead.upgradeOrBuildBuilding(BuildingIds.CHICKEN_SHELTER) is BuildingActionResult.MissingMaterials)

        // Build Cow Shed L0 -> L1
        grantItem(ItemIds.MAT_BAMBOO, 6)
        grantItem(ItemIds.MAT_BRICK, 2)
        grantItem(ItemIds.MAT_TIN, 2)
        val shedL1 = repo.homestead.upgradeOrBuildBuilding(BuildingIds.COW_SHED, 4_000L) as BuildingActionResult.Success
        assertTrue(shedL1.isNewConstruction)
        assertEquals(1, shedL1.building.upgradeLevel)
        assertTrue(shedL1.completedMissionIds.contains(MissionIds.BUILD_COW_SHED))

        // Upgrade Main House L1 -> L2 -> L3 updates world.progressionStage
        grantItem(ItemIds.MAT_BAMBOO, 8)
        grantItem(ItemIds.MAT_BRICK, 10)
        grantItem(ItemIds.MAT_TIN, 4)
        val houseL2 = repo.homestead.upgradeOrBuildBuilding(BuildingIds.MAIN_HOUSE, 5_000L) as BuildingActionResult.Success
        assertEquals(2, houseL2.building.upgradeLevel)
        assertEquals(2, db.worldDao().getWorld()!!.progressionStage)
        assertTrue(houseL2.completedMissionIds.contains(MissionIds.UPGRADE_HOUSE))

        grantItem(ItemIds.MAT_BRICK, 18)
        grantItem(ItemIds.MAT_TIN, 4)
        val houseL3 = repo.homestead.upgradeOrBuildBuilding(BuildingIds.MAIN_HOUSE, 6_000L) as BuildingActionResult.Success
        assertEquals(3, houseL3.building.upgradeLevel)
        assertEquals(3, db.worldDao().getWorld()!!.progressionStage)

        grantItem(ItemIds.MAT_BAMBOO, 8)
        grantItem(ItemIds.MAT_BRICK, 24)
        grantItem(ItemIds.MAT_TIN, 4)
        val houseL4 = repo.homestead.upgradeOrBuildBuilding(BuildingIds.MAIN_HOUSE, 7_000L) as BuildingActionResult.Success
        assertEquals(4, houseL4.building.upgradeLevel)
        assertEquals(4, db.worldDao().getWorld()!!.progressionStage)
        val nextHouse = repo.homestead.upgradeOrBuildBuilding(BuildingIds.MAIN_HOUSE)
        assertTrue(
            "Expected L4->L5 upgrade to require funds or materials, got $nextHouse",
            nextHouse is BuildingActionResult.InsufficientFunds || nextHouse is BuildingActionResult.MissingMaterials,
        )

        // Ledger records 6 UPGRADE rows newest first
        val upgrades = repo.recentTransactionsFlow.first().filter { it.transactionType == TransactionType.UPGRADE }
        assertEquals(6, upgrades.size)
        assertEquals(ItemIds.UPGRADE_MAIN_HOUSE, upgrades.first().itemId)
        assertEquals(4, upgrades.first().quantity)
    }

    @Test
    fun livestockCareCapacityCapsPartialFeedAndOvernightRest() = runTest {
        repo.startNewGame(nowEpochMs = 1_000L)
        val t0 = VillageConstants.STARTING_TIME_MINUTES.toDouble()

        // Cannot buy before shelter is built
        assertEquals(LivestockActionResult.ShelterNotBuilt, repo.homestead.buyAnimal(AnimalType.CHICKEN, t0))
        assertEquals(LivestockActionResult.ShelterNotBuilt, repo.homestead.buyAnimal(AnimalType.COW, t0))

        buildChickenShelterL1()
        buildCowShedL1()

        // L1 Chicken Shelter holds 4 (mix of chickens & ducks)
        assertTrue(repo.homestead.buyAnimal(AnimalType.CHICKEN, t0) is LivestockActionResult.Success)
        val second = repo.homestead.buyAnimal(AnimalType.DUCK, t0) as LivestockActionResult.Success
        assertTrue(second.completedMissionIds.contains(MissionIds.FIRST_FLOCK))
        assertTrue(repo.homestead.buyAnimal(AnimalType.CHICKEN, t0) is LivestockActionResult.Success)
        assertTrue(repo.homestead.buyAnimal(AnimalType.DUCK, t0) is LivestockActionResult.Success)
        assertEquals(LivestockActionResult.ShelterFull(4), repo.homestead.buyAnimal(AnimalType.CHICKEN, t0))

        // Upgrading Chicken Shelter to L2 expands cap to 8
        grantItem(ItemIds.MAT_BAMBOO, 6)
        grantItem(ItemIds.MAT_BRICK, 4)
        grantItem(ItemIds.MAT_TIN, 2)
        assertTrue(repo.homestead.upgradeOrBuildBuilding(BuildingIds.CHICKEN_SHELTER) is BuildingActionResult.Success)
        assertTrue(repo.homestead.buyAnimal(AnimalType.CHICKEN, t0) is LivestockActionResult.Success)
        assertEquals(5, db.animalDao().getAnimalsByZone(AnimalZones.CHICKEN_SHELTER).size)

        // Partial feedAllInZone when only 2 FEED_POULTRY bags exist for 5 hungry birds
        grantItem(ItemIds.FEED_POULTRY, 2)
        val partialFeed = repo.homestead.feedAllInZone(AnimalZones.CHICKEN_SHELTER, t0) as LivestockActionResult.Success
        assertEquals(2, partialFeed.affectedCount)
        assertEquals(96, partialFeed.remainingEnergy) // 2 * 2 energy
        assertNull(db.inventoryDao().getItem(ItemIds.FEED_POULTRY))

        // Buy 1 cow and feed it before resting overnight
        assertTrue(repo.homestead.buyAnimal(AnimalType.COW, t0) is LivestockActionResult.Success)
        grantItem(ItemIds.FEED_COW, 1)
        assertTrue(repo.homestead.feedAllInZone(AnimalZones.COW_SHED, t0) is LivestockActionResult.Success)
        db.playerDao().updateEnergy(40)

        // Rest overnight past 1440 min -> 2 fed birds + 1 fed cow become ready; 3 unfed stay paused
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
                totalElapsedGameMinutes = t0 + 1_460.0,
            ),
            nowEpochMs = 5_000L,
        )
        assertNotNull(restRes)
        assertEquals(3, restRes!!.livestockNewlyReadyCount)
        assertEquals(FarmingBalance.ENERGY_MAX, db.playerDao().getPlayer()!!.energyCondition)

        // Collect eggs from the 2 ready birds -> 4 eggs total, progress reset, energy -4
        val collectedBirds = repo.homestead.collectAllInZone(AnimalZones.CHICKEN_SHELTER, t0 + 1_460.0) as LivestockActionResult.Success
        assertEquals(2, collectedBirds.affectedCount)
        assertEquals(4, collectedBirds.produceQuantity)
        assertEquals(96, collectedBirds.remainingEnergy)
        val totalEggs = (db.inventoryDao().getItem(ItemIds.EGG_CHICKEN)?.quantity ?: 0) +
            (db.inventoryDao().getItem(ItemIds.EGG_DUCK)?.quantity ?: 0)
        assertEquals(4, totalEggs)
        assertTrue(db.animalDao().getAnimalsByZone(AnimalZones.CHICKEN_SHELTER).all { !it.productionReady && it.progressMinutes == 0.0 })

        // Collect milk from the ready cow -> 2 milk
        val collectedMilk = repo.homestead.collectAllInZone(AnimalZones.COW_SHED, t0 + 1_460.0) as LivestockActionResult.Success
        assertEquals(1, collectedMilk.affectedCount)
        assertEquals(2, collectedMilk.produceQuantity)
        assertEquals(2, db.inventoryDao().getItem(ItemIds.MILK_FRESH)?.quantity)
    }

    @Test
    fun missionsAutoTrackAndClaimRewardsAcrossAllTenGoals() = runTest {
        repo.startNewGame(nowEpochMs = 1_000L)
        val t0 = VillageConstants.STARTING_TIME_MINUTES.toDouble()

        // 15 curated missions seeded on New Game (10 from M3 + 5 from M5)
        assertEquals(15, db.missionDao().getMissions().size)
        assertEquals(MissionClaimResult.NotCompleted, repo.homestead.claimMission(MissionIds.STOCK_POND))

        // 1. FIRST_HARVEST (2 harvests)
        for (plotId in 1..2) {
            assertTrue(repo.farming.tillPlot(plotId, t0, false) is FarmActionResult.Success)
            assertTrue(repo.farming.plantCrop(plotId, CropType.POTATO, t0 + 1, false) is FarmActionResult.Success)
            assertTrue(repo.farming.waterPlot(plotId, t0 + 2) is FarmActionResult.Success)
        }
        assertTrue(repo.farming.harvestPlot(1, t0 + 1_500, false) is FarmActionResult.Success)
        val h2 = repo.farming.harvestPlot(2, t0 + 1_501, false) as FarmActionResult.Success
        assertTrue(h2.completedMissionIds.contains(MissionIds.FIRST_HARVEST))

        // 2. BAZAR_TRADER (2 sales)
        val s1 = repo.sellItem(ItemIds.CROP_POTATO, 1, nowEpochMs = 2_000L) as EconomyResult.Success
        assertTrue(s1.completedMissionIds.isEmpty())
        val s2 = repo.sellItem(ItemIds.CROP_POTATO, 1, nowEpochMs = 2_500L) as EconomyResult.Success
        assertTrue(s2.completedMissionIds.contains(MissionIds.BAZAR_TRADER))

        // 3 & 4. STOCK_POND & CATCH_FISH
        assertTrue(repo.homestead.stockPondFingerlings(t0 + 1_502) is LivestockActionResult.Success)
        grantItem(ItemIds.FEED_FISH, 2)
        assertTrue(repo.homestead.feedPondFish(t0 + 1_503) is LivestockActionResult.Success)
        assertTrue(repo.homestead.feedPondFish(t0 + 3_003) is LivestockActionResult.Success)
        assertTrue(repo.homestead.catchPondFish(t0 + 3_700) is LivestockActionResult.Success)

        // 5, 6, 7. BUILD_COOP, FIRST_FLOCK (2), MORNING_EGGS (3 collections)
        buildChickenShelterL1()
        db.playerDao().updateEnergy(100)
        repeat(3) {
            assertTrue(repo.homestead.buyAnimal(AnimalType.CHICKEN, t0 + 3_701) is LivestockActionResult.Success)
        }
        grantItem(ItemIds.FEED_POULTRY, 3)
        assertTrue(repo.homestead.feedAllInZone(AnimalZones.CHICKEN_SHELTER, t0 + 3_702) is LivestockActionResult.Success)
        val eggCollect = repo.homestead.collectAllInZone(AnimalZones.CHICKEN_SHELTER, t0 + 5_200) as LivestockActionResult.Success
        assertTrue(eggCollect.completedMissionIds.contains(MissionIds.MORNING_EGGS))

        // 8 & 9. BUILD_COW_SHED, VILLAGE_DAIRY (2 collections)
        buildCowShedL1()
        repeat(2) {
            assertTrue(repo.homestead.buyAnimal(AnimalType.COW, t0 + 5_201) is LivestockActionResult.Success)
        }
        grantItem(ItemIds.FEED_COW, 2)
        assertTrue(repo.homestead.feedAllInZone(AnimalZones.COW_SHED, t0 + 5_202) is LivestockActionResult.Success)
        val milkCollect = repo.homestead.collectAllInZone(AnimalZones.COW_SHED, t0 + 6_700) as LivestockActionResult.Success
        assertTrue(milkCollect.completedMissionIds.contains(MissionIds.VILLAGE_DAIRY))

        // 10. UPGRADE_HOUSE
        grantItem(ItemIds.MAT_BAMBOO, 8)
        grantItem(ItemIds.MAT_BRICK, 10)
        grantItem(ItemIds.MAT_TIN, 4)
        assertTrue(repo.homestead.upgradeOrBuildBuilding(BuildingIds.MAIN_HOUSE) is BuildingActionResult.Success)

        // All 10 Milestone 3 missions are COMPLETED
        val m3Missions = db.missionDao().getMissions().filter { it.sortOrder <= 10 }
        assertEquals(10, m3Missions.size)
        assertTrue("Expected all 10 M3 missions COMPLETED, got ${m3Missions.map { it.missionId to it.status }}", m3Missions.all { it.status == MissionStatus.COMPLETED })

        // Claim UPGRADE_HOUSE (+750 Taka) and verify REWARD ledger + duplicate rejection
        val beforeBalance = db.playerDao().getPlayer()!!.moneyTaka
        val claimed = repo.homestead.claimMission(MissionIds.UPGRADE_HOUSE, nowEpochMs = 9_000L) as MissionClaimResult.Success
        assertEquals(750L, claimed.rewardTaka)
        assertEquals(beforeBalance + 750L, claimed.newBalance)
        assertEquals(MissionClaimResult.AlreadyClaimed, repo.homestead.claimMission(MissionIds.UPGRADE_HOUSE))
        val rewardTx = repo.recentTransactionsFlow.first().first { it.transactionType == TransactionType.REWARD }
        assertEquals(MissionIds.UPGRADE_HOUSE, rewardTx.itemId)
        assertEquals(750L, rewardTx.totalAmount)
    }

    @Test
    fun migrationFromV2ToV3PreservesRowsAndBackfillsLegacyExploreMission() = runTest {
        val dbName = "amar_gram_migration_2_3_test.db"
        context.deleteDatabase(dbName)
        try {
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbName)
                    .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL("CREATE TABLE IF NOT EXISTS `player` (`playerId` INTEGER NOT NULL, `playerName` TEXT NOT NULL, `posX` REAL NOT NULL, `posY` REAL NOT NULL, `posZ` REAL NOT NULL, `yawDegrees` REAL NOT NULL, `moneyTaka` INTEGER NOT NULL, `energyCondition` INTEGER NOT NULL, `selectedToolId` TEXT NOT NULL, `lastSavedEpochMs` INTEGER NOT NULL, PRIMARY KEY(`playerId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `world` (`worldId` INTEGER NOT NULL, `currentDay` INTEGER NOT NULL, `timeOfDayMinutes` REAL NOT NULL, `weather` TEXT NOT NULL, `weatherDurationLeftMinutes` REAL NOT NULL, `progressionStage` INTEGER NOT NULL, `totalElapsedGameMinutes` REAL NOT NULL, `hasActiveSave` INTEGER NOT NULL, PRIMARY KEY(`worldId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `inventory` (`itemId` TEXT NOT NULL, `itemNameKey` TEXT NOT NULL, `quantity` INTEGER NOT NULL, `category` TEXT NOT NULL, `unitSellPrice` INTEGER NOT NULL, PRIMARY KEY(`itemId`))")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_inventory_category` ON `inventory` (`category`)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `crop_plots` (`plotId` INTEGER NOT NULL, `cropType` TEXT, `plantedAtGameMinute` REAL NOT NULL, `growthStage` INTEGER NOT NULL, `soilPrepared` INTEGER NOT NULL, `isWatered` INTEGER NOT NULL, `isFertilized` INTEGER NOT NULL, `isReadyToHarvest` INTEGER NOT NULL, `worldX` REAL NOT NULL, `worldZ` REAL NOT NULL, `growthProgressMinutes` REAL NOT NULL DEFAULT 0.0, `wateredUntilGameMinute` REAL NOT NULL DEFAULT 0.0, `lastEvaluatedGameMinute` REAL NOT NULL DEFAULT 0.0, PRIMARY KEY(`plotId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `animals` (`animalId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `animalType` TEXT NOT NULL, `zoneId` TEXT NOT NULL, `healthCondition` INTEGER NOT NULL, `feedStatus` INTEGER NOT NULL, `lastFedGameMinute` REAL NOT NULL, `lastProducedGameMinute` REAL NOT NULL, `productionReady` INTEGER NOT NULL, `quantity` INTEGER NOT NULL)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_animals_zoneId` ON `animals` (`zoneId`)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `buildings` (`buildingId` TEXT NOT NULL, `buildingType` TEXT NOT NULL, `upgradeLevel` INTEGER NOT NULL, `constructionStatus` TEXT NOT NULL, `worldX` REAL NOT NULL, `worldZ` REAL NOT NULL, `rotationYDegrees` REAL NOT NULL, PRIMARY KEY(`buildingId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`transactionId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `transactionType` TEXT NOT NULL, `itemId` TEXT NOT NULL, `quantity` INTEGER NOT NULL, `totalAmount` INTEGER NOT NULL, `gameDay` INTEGER NOT NULL, `gameTimeMinutes` REAL NOT NULL, `createdEpochMs` INTEGER NOT NULL)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_createdEpochMs` ON `transactions` (`createdEpochMs`)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `missions` (`missionId` TEXT NOT NULL, `titleKey` TEXT NOT NULL, `descriptionKey` TEXT NOT NULL, `targetCount` INTEGER NOT NULL, `currentCount` INTEGER NOT NULL, `rewardTaka` INTEGER NOT NULL, `status` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`missionId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `game_settings` (`settingsId` INTEGER NOT NULL, `languageCode` TEXT NOT NULL, `graphicsQuality` TEXT NOT NULL, `cameraMode` TEXT NOT NULL, `thirdPersonDistance` REAL NOT NULL, `musicVolume` REAL NOT NULL, `sfxVolume` REAL NOT NULL, `controlSensitivity` REAL NOT NULL, PRIMARY KEY(`settingsId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '69784e766b67eee7b0d988cb655a8e79')")
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build()
            )
            helper.writableDatabase.use { raw ->
                raw.execSQL("INSERT INTO player VALUES(1, 'Karim', -2.0, 0.1, 14.0, 180.0, 3210, 88, 'tool_hoe', 12345)")
                raw.execSQL("INSERT INTO world VALUES(1, 5, 540.0, 'CLOUDY', 120.0, 1, 6300.0, 1)")
                raw.execSQL("INSERT INTO inventory VALUES('mat_bamboo', 'item_mat_bamboo', 12, 'MATERIAL', 15)")
                raw.execSQL("INSERT INTO crop_plots VALUES(2, 'POTATO', 6000.0, 1, 1, 1, 0, 0, -16.3, 7.2, 300.0, 7500.0, 6300.0)")
                raw.execSQL("INSERT INTO animals VALUES(7, 'CHICKEN', 'chicken_shelter', 100, 0, 0.0, 0.0, 0, 1)")
                raw.execSQL("INSERT INTO buildings VALUES('chicken_shelter', 'chicken_shelter_l1', 1, 'BUILT', 10.5, 22.0, 0.0)")
                raw.execSQL("INSERT INTO missions VALUES('explore_village', 'mission_explore_title', 'mission_explore_desc', 1, 0, 100, 'ACTIVE', 1)")
                raw.execSQL("INSERT INTO game_settings VALUES(1, 'en', 'MEDIUM', 'THIRD_PERSON', 4.6, 0.7, 0.7, 1.0)")
            }
            helper.close()

            val migratedDb = Room.databaseBuilder(context, AmarGramDatabase::class.java, dbName)
                .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
                .allowMainThreadQueries()
                .build()
            try {
                // Verify 3 new animals columns default to 0.0 before loadActiveSave runs
                val rawAnimal = migratedDb.animalDao().getAnimal(7L)
                assertNotNull(rawAnimal)
                assertEquals(AnimalType.CHICKEN, rawAnimal!!.animalType)
                assertEquals(0.0, rawAnimal.fedUntilGameMinute, 1e-6)
                assertEquals(0.0, rawAnimal.progressMinutes, 1e-6)
                assertEquals(0.0, rawAnimal.lastEvaluatedGameMinute, 1e-6)
                assertNotNull(migratedDb.missionDao().getMission(MissionIds.LEGACY_EXPLORE))

                // loadActiveSave preserves rows, removes unclaimed explore_village, backfills 10 missions & reconciles
                val migratedRepo = GameRepository(migratedDb, ioDispatcher = Dispatchers.Unconfined)
                val loaded = migratedRepo.loadActiveSave()
                assertNotNull(loaded)
                assertEquals("Karim", loaded!!.player.playerName)
                assertEquals(3210L, loaded.player.moneyTaka)
                assertEquals(5, loaded.world.currentDay)
                assertEquals(AppLanguage.ENGLISH.code, loaded.settings.languageCode)
                assertEquals(12, migratedDb.inventoryDao().getItem(ItemIds.MAT_BAMBOO)?.quantity)
                assertEquals(300.0, migratedDb.cropPlotDao().getPlot(2)!!.growthProgressMinutes, 1e-3)

                assertNull(migratedDb.missionDao().getMission(MissionIds.LEGACY_EXPLORE))
                assertEquals(15, migratedDb.missionDao().getMissions().size)
                assertEquals(MissionStatus.COMPLETED, migratedDb.missionDao().getMission(MissionIds.BUILD_COOP)?.status)
                assertEquals(1, migratedDb.missionDao().getMission(MissionIds.FIRST_FLOCK)?.currentCount)
            } finally {
                migratedDb.close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun dynamicShelterCollidersBlockAndEjectPlayerWhileKeepingInteractReachable() {
        assertEquals(VillageLayout.staticColliders.size, VillageLayout.activeCollidersFor(emptyList()).size)

        val builtShelters = listOf(
            BuildingEntity(
                buildingId = BuildingIds.CHICKEN_SHELTER,
                buildingType = "chicken_shelter_l1",
                upgradeLevel = 1,
                constructionStatus = ConstructionStatus.BUILT,
                worldX = VillageLayout.CHICKEN_SITE_X,
                worldZ = VillageLayout.CHICKEN_SITE_Z,
                rotationYDegrees = VillageLayout.CHICKEN_SITE_YAW,
            ),
            BuildingEntity(
                buildingId = BuildingIds.COW_SHED,
                buildingType = "cow_shed_l1",
                upgradeLevel = 1,
                constructionStatus = ConstructionStatus.BUILT,
                worldX = VillageLayout.COW_SITE_X,
                worldZ = VillageLayout.COW_SITE_Z,
                rotationYDegrees = VillageLayout.COW_SITE_YAW,
            ),
        )
        val colliders = VillageLayout.activeCollidersFor(builtShelters)
        assertEquals(VillageLayout.staticColliders.size + 2, colliders.size)

        fun assertOutside(x: Float, z: Float, box: AabbCollider) {
            val cx = x.coerceIn(box.minX, box.maxX)
            val cz = z.coerceIn(box.minZ, box.maxZ)
            assertTrue(
                "Expected ($x, $z) clear of $box by ${VillageConstants.PLAYER_RADIUS}m",
                hypot(x - cx, z - cz) >= VillageConstants.PLAYER_RADIUS - 1e-3f,
            )
        }

        // Eject from inside Chicken Shelter
        val controller = CharacterController()
        controller.teleport(VillageLayout.CHICKEN_SITE_X, 0f, VillageLayout.CHICKEN_SITE_Z, 0f)
        assertTrue(controller.resolveAgainstColliders(colliders))
        assertOutside(controller.posX, controller.posZ, VillageLayout.chickenShelterCollider)
        assertEquals(InteractableType.CHICKEN_SITE, controller.findNearestInteractable()?.type)

        // Eject from inside Cow Shed
        controller.teleport(VillageLayout.COW_SITE_X, 0f, VillageLayout.COW_SITE_Z, 0f)
        assertTrue(controller.resolveAgainstColliders(colliders))
        assertOutside(controller.posX, controller.posZ, VillageLayout.cowShedCollider)
        assertEquals(InteractableType.COW_SITE, controller.findNearestInteractable()?.type)

        // Walking into built Chicken Shelter is blocked
        val outsideZ = VillageLayout.chickenShelterCollider.minZ - VillageConstants.PLAYER_RADIUS - 0.5f
        val blocked = VillageCollision.resolvePlayerPosition(
            prevX = VillageLayout.CHICKEN_SITE_X,
            prevZ = outsideZ,
            desiredX = VillageLayout.CHICKEN_SITE_X,
            desiredZ = VillageLayout.CHICKEN_SITE_Z,
            colliders = colliders,
        )
        assertOutside(blocked.x, blocked.z, VillageLayout.chickenShelterCollider)

        // All 4 cardinal edges outside both shelters remain inside interact range
        val pad = VillageConstants.PLAYER_RADIUS + 0.08f
        val coop = VillageLayout.chickenShelterCollider
        val coopSpots = listOf(
            coop.minX - pad to VillageLayout.CHICKEN_SITE_Z,
            coop.maxX + pad to VillageLayout.CHICKEN_SITE_Z,
            VillageLayout.CHICKEN_SITE_X to coop.minZ - pad,
            VillageLayout.CHICKEN_SITE_X to coop.maxZ + pad,
        )
        for ((x, z) in coopSpots) {
            controller.teleport(x, 0f, z, 0f)
            assertEquals("Coop unreachable from ($x, $z)", InteractableType.CHICKEN_SITE, controller.findNearestInteractable()?.type)
        }

        val shed = VillageLayout.cowShedCollider
        val shedSpots = listOf(
            shed.minX - pad to VillageLayout.COW_SITE_Z,
            shed.maxX + pad to VillageLayout.COW_SITE_Z,
            VillageLayout.COW_SITE_X to shed.minZ - pad,
            VillageLayout.COW_SITE_X to shed.maxZ + pad,
        )
        for ((x, z) in shedSpots) {
            controller.teleport(x, 0f, z, 0f)
            assertEquals("Cow shed unreachable from ($x, $z)", InteractableType.COW_SITE, controller.findNearestInteractable()?.type)
        }
    }
}
