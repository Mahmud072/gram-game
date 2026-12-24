package com.example

import com.example.domain.PlayerRankTier
import com.example.domain.PlayerXpEngine
import com.example.ui.screens.milestoneTitleRes
import com.example.ui.screens.rankTitleRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Milestone20Step1Level100PrestigeTest {

    @Test
    fun level100RoadmapHas20StrictlyAscendingMilestones() {
        assertEquals(100, PlayerXpEngine.MAX_ROADMAP_LEVEL)
        assertEquals(20, PlayerXpEngine.milestones.size)
        val levels = PlayerXpEngine.milestones.map { it.level }
        assertEquals(levels.sorted(), levels)
        assertEquals(levels.distinct(), levels)
        assertEquals(2, levels.first())
        assertEquals(100, levels.last())
        for (m in PlayerXpEngine.milestones) {
            assertTrue("Milestone ${m.level} reward must be positive", m.rewardTaka > 0L)
            assertTrue("Milestone ${m.level} must have valid string res", milestoneTitleRes(m.level) != 0)
        }
    }

    @Test
    fun ranksAdvanceSmoothlyThroughLevel100WithoutBreakingLv50() {
        assertEquals(PlayerRankTier.NOVICE_FARMER, PlayerXpEngine.rankForLevel(10))
        assertEquals(PlayerRankTier.IDEAL_HOMESTEADER, PlayerXpEngine.rankForLevel(11))
        assertEquals(PlayerRankTier.AGRO_MAHAJAN, PlayerXpEngine.rankForLevel(22))
        assertEquals(PlayerRankTier.DISTRICT_LEADER, PlayerXpEngine.rankForLevel(35))
        assertEquals(PlayerRankTier.MYTHIC_VISIONARY, PlayerXpEngine.rankForLevel(50))
        assertEquals(PlayerRankTier.MYTHIC_VISIONARY, PlayerXpEngine.rankForLevel(64))
        assertEquals(PlayerRankTier.EXPORT_EMPEROR, PlayerXpEngine.rankForLevel(65))
        assertEquals(PlayerRankTier.GOLDEN_VILLAGE_MASTER, PlayerXpEngine.rankForLevel(80))
        assertEquals(PlayerRankTier.LEGENDARY_VISIONARY, PlayerXpEngine.rankForLevel(100))
        for (rank in PlayerRankTier.entries) {
            assertTrue("Rank $rank must have a string resource", rankTitleRes(rank) != 0)
        }
    }

    @Test
    fun infinitePrestigeStarsScaleSafelyPastLevel100() {
        val lv100Xp = PlayerXpEngine.cumulativeXpForLevel(100)
        val atLv100 = PlayerXpEngine.evaluate(lv100Xp)
        assertEquals(100, atLv100.level)
        assertEquals(0, atLv100.prestigeStars)
        assertEquals(PlayerRankTier.LEGENDARY_VISIONARY, atLv100.rank)

        val plus3Stars = PlayerXpEngine.evaluate(lv100Xp + PlayerXpEngine.PRESTIGE_XP_PER_STAR * 3 + 5_000L)
        assertEquals(3, plus3Stars.prestigeStars)
        assertEquals(6, plus3Stars.prestigeBonusPercent)
        assertEquals(0.25f, plus3Stars.prestigeProgressFraction, 1e-4f)

        val overflow = PlayerXpEngine.evaluate(Long.MAX_VALUE)
        assertTrue(overflow.prestigeStars > 0)
        assertTrue(overflow.prestigeBonusPercent <= PlayerXpEngine.MAX_PRESTIGE_BONUS_PCT)
    }
}
