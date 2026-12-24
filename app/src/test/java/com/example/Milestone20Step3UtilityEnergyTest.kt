package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.CropPlotEntity
import com.example.data.db.CropType
import com.example.data.db.DistrictSectorEntity
import com.example.data.db.PlayerEntity
import com.example.data.db.PlayerXpEntity
import com.example.data.repository.ExpansionOpResult
import com.example.data.repository.ExpansionV2Repository
import com.example.domain.DistrictSectorIds
import com.example.domain.PlayerXpEngine
import com.example.domain.UtilityEnergyEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone20Step3UtilityEnergyTest {

    @Test
    fun solarDiscountAndNightGlowScaleSafely() {
        assertEquals(100L, UtilityEnergyEngine.discountedFuelFee(100L, 0))
        assertEquals(75L, UtilityEnergyEngine.discountedFuelFee(100L, 1))
        assertEquals(45L, UtilityEnergyEngine.discountedFuelFee(100L, 2))
        assertEquals(15L, UtilityEnergyEngine.discountedFuelFee(100L, 3))
        assertEquals(0f, UtilityEnergyEngine.nightSolarGlowFactor(0), 1e-4f)
        assertEquals(1f, UtilityEnergyEngine.nightSolarGlowFactor(3), 1e-4f)
    }

    @Test
    fun sprinklerUpgradeAndIdempotentAutoWaterWorkAtomically() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, AmarGramDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.playerDao().upsert(PlayerEntity(moneyTaka = 50_000L))
            db.playerXpDao().upsert(PlayerXpEntity(totalXp = PlayerXpEngine.cumulativeXpForLevel(20), level = 20))
            db.districtSectorDao().insertAllIgnore(
                listOf(
                    DistrictSectorEntity(DistrictSectorIds.CORE_VILLAGE, isUnlocked = true, requiredPlayerLevel = 1),
                    DistrictSectorEntity(DistrictSectorIds.UNION_GANJ, isUnlocked = true, requiredPlayerLevel = 11),
                )
            )
            db.cropPlotDao().upsertAll(
                (1..6).map { id ->
                    CropPlotEntity(
                        plotId = id,
                        cropType = CropType.RICE,
                        isWatered = false,
                        worldX = id.toFloat(),
                        worldZ = 0f,
                    )
                }
            )
            val repo = ExpansionV2Repository(db)

            // Cannot run before buying tier 1
            assertEquals(0, repo.runDailySprinklerAutoWater(currentDay = 2, nowGameMinute = 60.0))

            // Upgrade sprinkler tier 1 (Lv 18, UNION_GANJ, 8500 Taka -> max 4 plots/day)
            val up = repo.upgradeSprinkler()
            assertTrue(up is ExpansionOpResult.Success)

            // First run waters exactly 4 plots
            assertEquals(4, repo.runDailySprinklerAutoWater(currentDay = 2, nowGameMinute = 60.0))
            // Second run on SAME day is idempotent (0 plots!)
            assertEquals(0, repo.runDailySprinklerAutoWater(currentDay = 2, nowGameMinute = 120.0))
            // Next day waters the remaining 2 dry plots
            assertEquals(2, repo.runDailySprinklerAutoWater(currentDay = 3, nowGameMinute = 60.0))

            // Upgrade solar tier 1 (Lv 14, UNION_GANJ, 6500 Taka)
            val sol = repo.upgradeSolarPanel()
            assertTrue(sol is ExpansionOpResult.Success)
        } finally {
            db.close()
        }
    }
}
