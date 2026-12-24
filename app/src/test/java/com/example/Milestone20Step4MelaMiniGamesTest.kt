package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.PlayerEntity
import com.example.data.db.PlayerXpEntity
import com.example.data.repository.ExpansionOpResult
import com.example.data.repository.ExpansionV2Repository
import com.example.domain.FestivalMiniGameEngine
import com.example.domain.MelaMedalTier
import com.example.domain.MelaMiniGameId
import com.example.domain.PlayerXpEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone20Step4MelaMiniGamesTest {

    @Test
    fun scoreClampingFestivalBoostAndLevel75DoubleApplySafely() {
        val low = FestivalMiniGameEngine.calculateReward(MelaMiniGameId.RING_TOSS, -10, 10, false)
        assertEquals(0, low.clampedScore)
        assertEquals(MelaMedalTier.BRONZE, low.medal)

        val base = FestivalMiniGameEngine.calculateReward(MelaMiniGameId.PITHA_RACE, 90, 20, false)
        val fest = FestivalMiniGameEngine.calculateReward(MelaMiniGameId.PITHA_RACE, 90, 20, true)
        assertEquals(MelaMedalTier.GOLD, base.medal)
        assertTrue(fest.rewardTaka > base.rewardTaka)
        assertTrue(fest.festivalBoostApplied)

        val lv74 = FestivalMiniGameEngine.calculateReward(MelaMiniGameId.CROP_SORT, 150, 74, false)
        val lv75 = FestivalMiniGameEngine.calculateReward(MelaMiniGameId.CROP_SORT, 150, 75, false)
        assertEquals(100, lv75.clampedScore)
        assertTrue(lv75.doubleBonusApplied)
        assertTrue(lv75.rewardTaka > lv74.rewardTaka * 1.9)
    }

    @Test
    fun dailyCapAndLevelLockEnforcedAtomically() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, AmarGramDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.playerDao().upsert(PlayerEntity(moneyTaka = 1_000L))
            db.playerXpDao().upsert(PlayerXpEntity(totalXp = PlayerXpEngine.cumulativeXpForLevel(3), level = 3))
            val repo = ExpansionV2Repository(db)

            // Locked below level 5
            val locked = repo.recordMelaMiniGameResult(MelaMiniGameId.RING_TOSS, 80, currentDay = 3)
            assertTrue(locked is ExpansionOpResult.Failure)
            assertEquals("exp_err_level_locked", (locked as ExpansionOpResult.Failure).reasonKey)

            // Unlock at level 10
            db.playerXpDao().upsert(PlayerXpEntity(totalXp = PlayerXpEngine.cumulativeXpForLevel(10), level = 10))
            repeat(FestivalMiniGameEngine.MAX_DAILY_PLAYS) {
                val res = repo.recordMelaMiniGameResult(MelaMiniGameId.CROP_SORT, 75, currentDay = 3)
                assertTrue(res is ExpansionOpResult.Success)
            }
            // 4th play on same day fails cleanly
            val capped = repo.recordMelaMiniGameResult(MelaMiniGameId.PITHA_RACE, 100, currentDay = 3)
            assertTrue(capped is ExpansionOpResult.Failure)
            assertEquals("exp_err_mela_limit", (capped as ExpansionOpResult.Failure).reasonKey)

            // Next day resets cap cleanly
            val nextDay = repo.recordMelaMiniGameResult(MelaMiniGameId.PITHA_RACE, 85, currentDay = 4)
            assertTrue(nextDay is ExpansionOpResult.Success)
        } finally {
            db.close()
        }
    }
}
