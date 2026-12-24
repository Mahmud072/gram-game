package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.DistrictSectorEntity
import com.example.data.db.ExpansionMetaEntity
import com.example.data.db.PlayerEntity
import com.example.data.db.PlayerXpEntity
import com.example.data.repository.ExpansionOpResult
import com.example.data.repository.ExpansionV2Repository
import com.example.domain.BoatTripFishingEngine
import com.example.domain.DistrictSectorIds
import com.example.domain.PlayerXpEngine
import com.example.domain.RiverFishRarity
import com.example.domain.UtilityEnergyEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone20Step5BoatFishingTest {

    @Test
    fun rareTierUnlockAndSolarFuelDiscountWorkDeterministically() {
        assertFalse(BoatTripFishingEngine.isRareTierUnlocked(30, "SHIT", false))
        assertTrue(BoatTripFishingEngine.isRareTierUnlocked(30, "BORSHA", false))
        assertTrue(BoatTripFishingEngine.isRareTierUnlocked(30, "SHIT", true))
        assertTrue(BoatTripFishingEngine.isRareTierUnlocked(70, "SHIT", false))

        assertEquals(250L, BoatTripFishingEngine.tripFuelCost(0))
        assertEquals(37L, BoatTripFishingEngine.tripFuelCost(3)) // 85% solar discount

        val foundRareInMonsoon = (0 until 40).any { seed ->
            BoatTripFishingEngine.selectCatch(4, seed, 25, "BORSHA", true).rarity == RiverFishRarity.RARE
        }
        assertTrue(foundRareInMonsoon)
    }

    @Test
    fun boatTripEnforcesSectorLevelDailyCapAndStoresFishAtomically() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, AmarGramDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.playerDao().upsert(PlayerEntity(moneyTaka = 5_000L))
            db.playerXpDao().upsert(PlayerXpEntity(totalXp = PlayerXpEngine.cumulativeXpForLevel(20), level = 20))
            db.districtSectorDao().insertAllIgnore(
                listOf(
                    DistrictSectorEntity(DistrictSectorIds.CORE_VILLAGE, isUnlocked = true, requiredPlayerLevel = 1),
                    DistrictSectorEntity(DistrictSectorIds.UNION_GANJ, isUnlocked = true, requiredPlayerLevel = 11),
                    DistrictSectorEntity(DistrictSectorIds.RIVER_PORT_CHAR, isUnlocked = false, requiredPlayerLevel = 22),
                )
            )
            val repo = ExpansionV2Repository(db)

            // Fails while River Port Char is locked
            val lockedSector = repo.runBoatFishingTrip(1, "BORSHA", false)
            assertEquals("exp_err_sector_locked", (lockedSector as ExpansionOpResult.Failure).reasonKey)

            // Unlock sector, still below Lv 22
            db.districtSectorDao().upsert(DistrictSectorEntity(DistrictSectorIds.RIVER_PORT_CHAR, isUnlocked = true, requiredPlayerLevel = 22))
            val lockedLevel = repo.runBoatFishingTrip(1, "BORSHA", false)
            assertEquals("exp_err_level_locked", (lockedLevel as ExpansionOpResult.Failure).reasonKey)

            // Reach Lv 25 & solar tier 1 (25% off 250 -> 187 Taka)
            db.playerXpDao().upsert(PlayerXpEntity(totalXp = PlayerXpEngine.cumulativeXpForLevel(25), level = 25))
            db.expansionMetaDao().upsert(ExpansionMetaEntity(UtilityEnergyEngine.META_SOLAR_TIER, "1"))

            repeat(BoatTripFishingEngine.MAX_DAILY_TRIPS) {
                val res = repo.runBoatFishingTrip(2, "BORSHA", true)
                assertTrue(res is ExpansionOpResult.Success)
                assertEquals(-187L, (res as ExpansionOpResult.Success).takaDelta)
            }
            // 6th trip capped cleanly
            val capped = repo.runBoatFishingTrip(2, "BORSHA", true)
            assertEquals("exp_err_boat_limit", (capped as ExpansionOpResult.Failure).reasonKey)

            // Verify real fish persisted in storage_items and total count meta updated
            val totalFishInStorage = db.storageItemDao().getAllItems().sumOf { it.quantity }
            assertEquals(BoatTripFishingEngine.MAX_DAILY_TRIPS, totalFishInStorage)
            assertEquals("5", db.expansionMetaDao().getValue(BoatTripFishingEngine.META_TOTAL_CATCHES))
        } finally {
            db.close()
        }
    }
}
