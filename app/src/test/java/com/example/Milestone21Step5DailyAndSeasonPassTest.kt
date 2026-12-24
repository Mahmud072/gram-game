package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.ExpansionMetaEntity
import com.example.data.db.PlayerEntity
import com.example.data.db.PlayerXpEntity
import com.example.data.repository.ExpansionOpResult
import com.example.data.repository.ExpansionV2Repository
import com.example.domain.DailyBonusAndSeasonPassEngine
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Milestone21Step5DailyAndSeasonPassTest {

    private lateinit var db: AmarGramDatabase
    private lateinit var repo: ExpansionV2Repository

    @Before
    fun setup() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AmarGramDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db.playerDao().upsert(PlayerEntity(moneyTaka = 1_000L))
        db.playerXpDao().upsert(PlayerXpEntity(totalXp = 0L, level = 1))
        repo = ExpansionV2Repository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun dailyCalendarRewardsAreStrictlyEscalatingAndSequential() {
        val weekly = DailyBonusAndSeasonPassEngine.weeklyRewards
        assertEquals(7, weekly.size)
        for (i in 1 until weekly.size) {
            assertEquals(i + 1, weekly[i].dayInWeek)
            assertTrue(weekly[i].rewardTaka > weekly[i - 1].rewardTaka)
            assertTrue(weekly[i].rewardXp > weekly[i - 1].rewardXp)
        }
        val tiers = DailyBonusAndSeasonPassEngine.seasonPassTiers
        assertEquals(10, tiers.size)
        for (i in 1 until tiers.size) {
            assertEquals(i + 1, tiers[i].tier)
            assertTrue(tiers[i].requiredPoints > tiers[i - 1].requiredPoints)
        }
    }

    @Test
    fun dailyClaimGuardsAgainstDoubleClaimAndClockRollback() = runTest {
        val first = repo.claimDailyCalendarBonus(currentDay = 5, seasonKey = "SPRING")
        assertTrue(first is ExpansionOpResult.Success)
        assertEquals("exp_toast_daily_claimed", (first as ExpansionOpResult.Success).messageKey)
        assertNotNull(db.storageItemDao().getItem("prod_muri_pitha"))

        val duplicate = repo.claimDailyCalendarBonus(currentDay = 5, seasonKey = "SPRING")
        assertTrue(duplicate is ExpansionOpResult.Failure)
        assertEquals("exp_err_daily_claimed", (duplicate as ExpansionOpResult.Failure).reasonKey)

        val rollback = repo.claimDailyCalendarBonus(currentDay = 3, seasonKey = "SPRING")
        assertTrue(rollback is ExpansionOpResult.Failure)
        assertEquals("exp_err_daily_clock", (rollback as ExpansionOpResult.Failure).reasonKey)
    }

    @Test
    fun streakShieldAutoProtectsMissedDayAndDay7ChestGrantsShield() = runTest {
        db.expansionMetaDao().upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_DAILY_LAST_CLAIM_DAY, "1"))
        db.expansionMetaDao().upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_DAILY_STREAK, "3"))
        db.expansionMetaDao().upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_STREAK_SHIELDS, "1"))

        // Missed 1 day (last = 1, now = 3) -> Streak Shield saves streak!
        val saved = repo.claimDailyCalendarBonus(currentDay = 3, seasonKey = "BORSHA")
        assertTrue(saved is ExpansionOpResult.Success)
        assertEquals("exp_toast_daily_shield_saved", (saved as ExpansionOpResult.Success).messageKey)
        assertEquals("4", db.expansionMetaDao().getValue(DailyBonusAndSeasonPassEngine.META_DAILY_STREAK))
        assertEquals("0", db.expansionMetaDao().getValue(DailyBonusAndSeasonPassEngine.META_STREAK_SHIELDS))

        // Reach Day 7 milestone chest
        repo.claimDailyCalendarBonus(currentDay = 4, seasonKey = "BORSHA")
        repo.claimDailyCalendarBonus(currentDay = 5, seasonKey = "BORSHA")
        val day7 = repo.claimDailyCalendarBonus(currentDay = 6, seasonKey = "BORSHA")
        assertTrue(day7 is ExpansionOpResult.Success)
        assertEquals("exp_toast_daily_milestone", (day7 as ExpansionOpResult.Success).messageKey)
        assertEquals("7", db.expansionMetaDao().getValue(DailyBonusAndSeasonPassEngine.META_DAILY_STREAK))
        assertEquals("1", db.expansionMetaDao().getValue(DailyBonusAndSeasonPassEngine.META_STREAK_SHIELDS))
    }

    @Test
    fun missedGapWithoutShieldResetsStreakSafely() = runTest {
        db.expansionMetaDao().upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_DAILY_LAST_CLAIM_DAY, "1"))
        db.expansionMetaDao().upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_DAILY_STREAK, "5"))
        db.expansionMetaDao().upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_STREAK_SHIELDS, "0"))

        val claimed = repo.claimDailyCalendarBonus(currentDay = 3, seasonKey = "HEMANTA")
        assertTrue(claimed is ExpansionOpResult.Success)
        assertEquals("1", db.expansionMetaDao().getValue(DailyBonusAndSeasonPassEngine.META_DAILY_STREAK))
    }

    @Test
    fun seasonalPassEnforcesStrictSerialClaimsAndSeasonReset() = runTest {
        repo.addSeasonalPassPoints("SPRING", 320)
        // Cannot skip Tier 1 to claim Tier 2!
        val skipped = repo.claimSeasonalPassTier(tier = 2, seasonKey = "SPRING")
        assertTrue(skipped is ExpansionOpResult.Failure)
        assertEquals("exp_err_pass_prev_locked", (skipped as ExpansionOpResult.Failure).reasonKey)

        // Claim Tier 1 -> 2 -> 3 strictly in order
        assertTrue(repo.claimSeasonalPassTier(1, "SPRING") is ExpansionOpResult.Success)
        assertTrue(repo.claimSeasonalPassTier(1, "SPRING") is ExpansionOpResult.Failure)
        assertTrue(repo.claimSeasonalPassTier(2, "SPRING") is ExpansionOpResult.Success)
        assertTrue(repo.claimSeasonalPassTier(3, "SPRING") is ExpansionOpResult.Success)

        // Tier 4 lacks points (320 < 400)
        val tooLow = repo.claimSeasonalPassTier(4, "SPRING")
        assertTrue(tooLow is ExpansionOpResult.Failure)
        assertEquals("exp_err_pass_points_low", (tooLow as ExpansionOpResult.Failure).reasonKey)

        // Season change cleanly resets progress
        val metaMap = db.expansionMetaDao().getAllEntries().associate { it.metaKey to it.metaValue }
        val newSeason = DailyBonusAndSeasonPassEngine.evaluateSeasonPass("BORSHA", metaMap)
        assertEquals(0, newSeason.points)
        assertTrue(newSeason.claimedTiers.isEmpty())
        assertFalse(newSeason.highestUnlockedTier > 0)
    }
}
