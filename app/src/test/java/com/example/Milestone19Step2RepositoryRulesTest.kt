package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.InventoryEntity
import com.example.data.db.ItemCategory
import com.example.data.db.PlayerEntity
import com.example.data.db.PlayerXpEntity
import com.example.data.db.WorldEntity
import com.example.data.repository.ExpansionOpResult
import com.example.data.repository.ExpansionRepository
import com.example.domain.DistrictSectorIds
import com.example.domain.ExpansionCropIds
import com.example.domain.ItemIds
import com.example.domain.PlayerXpEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone19Step2RepositoryRulesTest {

    private suspend fun setupDb(): Pair<AmarGramDatabase, ExpansionRepository> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AmarGramDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db.playerDao().upsert(PlayerEntity(moneyTaka = 500_000L))
        db.worldDao().upsert(WorldEntity(currentDay = 1, totalElapsedGameMinutes = 500.0, hasActiveSave = true))
        val repo = ExpansionRepository(db)
        repo.ensureSeededAndBackedUp(currentDay = 1)
        return db to repo
    }

    @Test
    fun repository_blocksOutOfOrderSectorsOrchardsFactoriesHatcheriesAndFurniture() = runBlocking {
        val (db, repo) = setupDb()
        try {
            // Give player Lv 40 XP so ONLY sector sequence gates are tested.
            db.playerXpDao().upsert(PlayerXpEntity(totalXp = PlayerXpEngine.cumulativeXpForLevel(40), level = 40))

            // River Port blocked before Union Ganj.
            val rpEarly = repo.unlockDistrictSector(DistrictSectorIds.RIVER_PORT_CHAR, 1)
            assertEquals("exp_err_sector_locked", (rpEarly as ExpansionOpResult.Failure).reasonKey)

            // Litchi, Rice Mill, Rohu, Chandelier all blocked before their required sectors.
            assertEquals("exp_err_sector_locked", (repo.plantOrHarvestOrchard("tree_litchi_1", 1, 1f) as ExpansionOpResult.Failure).reasonKey)
            assertEquals("exp_err_sector_locked", (repo.startFactoryBatch("mill_rice", 500.0) as ExpansionOpResult.Failure).reasonKey)
            assertEquals("exp_err_sector_locked", (repo.stockOrHarvestHatchery("hatchery_rohu", 1, 1f, 500.0) as ExpansionOpResult.Failure).reasonKey)
            assertEquals("exp_err_sector_locked", (repo.placeFurniture("furn_chandelier", 0, 0) as ExpansionOpResult.Failure).reasonKey)

            // Unlock Union Ganj first -> District Town still blocked before River Port.
            assertTrue(repo.unlockDistrictSector(DistrictSectorIds.UNION_GANJ, 1) is ExpansionOpResult.Success)
            assertEquals("exp_err_sector_locked", (repo.unlockDistrictSector(DistrictSectorIds.DISTRICT_TOWN, 1) as ExpansionOpResult.Failure).reasonKey)
            assertEquals("exp_err_sector_locked", (repo.plantOrHarvestOrchard("tree_litchi_1", 1, 1f) as ExpansionOpResult.Failure).reasonKey)
            assertEquals("exp_err_sector_locked", (repo.stockOrHarvestHatchery("hatchery_hilsa", 1, 1f, 500.0) as ExpansionOpResult.Failure).reasonKey)

            // Unlock River Port -> now Litchi & Hilsa open, Chandelier still locked until District Town.
            assertTrue(repo.unlockDistrictSector(DistrictSectorIds.RIVER_PORT_CHAR, 2) is ExpansionOpResult.Success)
            assertTrue(repo.plantOrHarvestOrchard("tree_litchi_1", 2, 1f) is ExpansionOpResult.Success)
            assertEquals("exp_err_sector_locked", (repo.placeFurniture("furn_chandelier", 0, 0) as ExpansionOpResult.Failure).reasonKey)
            assertTrue(repo.unlockDistrictSector(DistrictSectorIds.DISTRICT_TOWN, 3) is ExpansionOpResult.Success)
            assertTrue(repo.placeFurniture("furn_chandelier", 0, 0) is ExpansionOpResult.Success)
        } finally {
            db.close()
        }
    }

    @Test
    fun factory_consumesRealIngredientsAndSupportsMustardSupplyPurchase() = runBlocking {
        val (db, repo) = setupDb()
        try {
            db.playerXpDao().upsert(PlayerXpEntity(totalXp = PlayerXpEngine.cumulativeXpForLevel(20), level = 20))
            assertTrue(repo.unlockDistrictSector(DistrictSectorIds.UNION_GANJ, 1) is ExpansionOpResult.Success)

            // Missing rice blocks Rice Mill.
            val missing = repo.startFactoryBatch("mill_rice", 500.0)
            assertEquals("exp_err_missing_ingredients", (missing as ExpansionOpResult.Failure).reasonKey)

            // Add 3 rice to inventory -> start consumes exactly 2, leaving 1.
            db.inventoryDao().upsert(InventoryEntity(ItemIds.CROP_RICE, "item_crop_rice", 3, ItemCategory.CROP, 45L))
            assertTrue(repo.startFactoryBatch("mill_rice", 500.0) is ExpansionOpResult.Success)
            assertEquals(1, db.inventoryDao().getItem(ItemIds.CROP_RICE)!!.quantity)

            // Mustard Oil Press: buy supply -> stored in cold storage -> start consumes it cleanly.
            assertEquals("exp_err_missing_ingredients", (repo.startFactoryBatch("press_mustard_oil", 500.0) as ExpansionOpResult.Failure).reasonKey)
            assertTrue(repo.buyFactorySupply("press_mustard_oil") is ExpansionOpResult.Success)
            assertEquals(2, db.storageItemDao().getItem(ExpansionCropIds.MUSTARD)!!.quantity)
            assertTrue(repo.startFactoryBatch("press_mustard_oil", 500.0) is ExpansionOpResult.Success)
            assertEquals(0, db.storageItemDao().getItem(ExpansionCropIds.MUSTARD)!!.quantity)
        } finally {
            db.close()
        }
    }

    @Test
    fun hatchery_usesRealGrowthTimerAndMonsoonRainSpeedup() = runBlocking {
        val (db, repo) = setupDb()
        try {
            db.playerXpDao().upsert(PlayerXpEntity(totalXp = PlayerXpEngine.cumulativeXpForLevel(20), level = 20))
            assertTrue(repo.unlockDistrictSector(DistrictSectorIds.UNION_GANJ, 1) is ExpansionOpResult.Success)

            // Stock Rohu (90 min clear, 64.8 min rain) at t=500 -> NOT ready immediately!
            assertTrue(repo.stockOrHarvestHatchery("hatchery_rohu", 1, 1f, currentGameMinute = 500.0, isMonsoonOrRain = false) is ExpansionOpResult.Success)
            val stocked = db.hatcheryPondDao().getPond("hatchery_rohu")!!
            assertFalse(stocked.isReady)
            assertEquals(0f, stocked.growthProgress, 1e-4f)

            // Early harvest blocked.
            assertEquals(
                "exp_err_not_ready",
                (repo.stockOrHarvestHatchery("hatchery_rohu", 1, 1f, currentGameMinute = 540.0, isMonsoonOrRain = false) as ExpansionOpResult.Failure).reasonKey,
            )
            // After 65 minutes in rain (effective 64.8 min), harvest succeeds!
            assertTrue(
                repo.stockOrHarvestHatchery("hatchery_rohu", 1, 1f, currentGameMinute = 566.0, isMonsoonOrRain = true) is ExpansionOpResult.Success
            )
        } finally {
            db.close()
        }
    }
}
