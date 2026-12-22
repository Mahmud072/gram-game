package com.example.domain

import kotlin.math.pow

/**
 * Pure, overflow-safe Player XP Level (L1..L50+), Rank Title, and Unlock Roadmap engine.
 * Connects seamlessly with the existing Building L1-L12 + Infinite Prestige system.
 */
object XpRewards {
    const val HARVEST_CROP = 25L
    const val HARVEST_ORCHARD = 40L
    const val CATCH_FISH = 30L
    const val HARVEST_HATCHERY = 65L
    const val FACTORY_BATCH = 55L
    const val SELL_ORDER = 20L
    const val HIRE_WORKER = 80L
    const val UNLOCK_SECTOR = 220L
    const val PLACE_FURNITURE = 35L
    const val FESTIVAL_BONUS_XP = 90L
}

enum class PlayerRankTier(val minLevel: Int) {
    NOVICE_FARMER(1),      // Lv 1-10
    IDEAL_HOMESTEADER(11), // Lv 11-21
    AGRO_MAHAJAN(22),      // Lv 22-34
    DISTRICT_LEADER(35),   // Lv 35-49
    MYTHIC_VISIONARY(50),  // Lv 50+
}

data class RoadmapMilestone(
    val level: Int,
    val titleKey: String,
    val rewardTaka: Long,
    val unlockSectorId: String? = null,
)

data class PlayerXpSnapshot(
    val totalXp: Long,
    val level: Int,
    val xpIntoLevel: Long,
    val xpForNextLevel: Long,
    val rank: PlayerRankTier,
) {
    val progressFraction: Float
        get() = if (xpForNextLevel <= 0L) 1f
        else (xpIntoLevel.toFloat() / xpForNextLevel.toFloat()).coerceIn(0f, 1f)
}

object PlayerXpEngine {
    const val MAX_ROADMAP_LEVEL = 50
    const val MAX_SAFE_XP = 9_000_000_000_000_000L

    val milestones: List<RoadmapMilestone> = listOf(
        RoadmapMilestone(level = 2, titleKey = "roadmap_m_lv2", rewardTaka = 400L),
        RoadmapMilestone(level = 5, titleKey = "roadmap_m_lv5", rewardTaka = 1_200L),
        RoadmapMilestone(level = 8, titleKey = "roadmap_m_lv8", rewardTaka = 2_500L),
        RoadmapMilestone(level = 11, titleKey = "roadmap_m_lv11", rewardTaka = 5_000L, unlockSectorId = "union_ganj"),
        RoadmapMilestone(level = 16, titleKey = "roadmap_m_lv16", rewardTaka = 9_000L),
        RoadmapMilestone(level = 22, titleKey = "roadmap_m_lv22", rewardTaka = 18_000L, unlockSectorId = "river_port_char"),
        RoadmapMilestone(level = 28, titleKey = "roadmap_m_lv28", rewardTaka = 30_000L),
        RoadmapMilestone(level = 35, titleKey = "roadmap_m_lv35", rewardTaka = 60_000L, unlockSectorId = "district_town"),
        RoadmapMilestone(level = 42, titleKey = "roadmap_m_lv42", rewardTaka = 100_000L),
        RoadmapMilestone(level = 50, titleKey = "roadmap_m_lv50", rewardTaka = 250_000L),
    )

    /**
     * Smooth polynomial XP curve: Lv 1->2 needs 120 XP, gently scaling upward so early levels feel rewarding.
     */
    fun xpRequiredForLevelStep(level: Int): Long {
        val safe = level.coerceIn(1, 200)
        val raw = 120.0 * safe.toDouble().pow(1.32)
        if (!raw.isFinite() || raw >= MAX_SAFE_XP.toDouble()) return MAX_SAFE_XP
        return ((raw + 5.0).toLong() / 10L) * 10L
    }

    fun cumulativeXpForLevel(targetLevel: Int): Long {
        val safe = targetLevel.coerceAtLeast(1)
        var sum = 0L
        for (lv in 1 until safe) {
            sum = InfiniteProgressionEngine.saturatingAdd(sum, xpRequiredForLevelStep(lv))
            if (sum >= MAX_SAFE_XP) return MAX_SAFE_XP
        }
        return sum
    }

    fun rankForLevel(level: Int): PlayerRankTier = when {
        level >= 50 -> PlayerRankTier.MYTHIC_VISIONARY
        level >= 35 -> PlayerRankTier.DISTRICT_LEADER
        level >= 22 -> PlayerRankTier.AGRO_MAHAJAN
        level >= 11 -> PlayerRankTier.IDEAL_HOMESTEADER
        else -> PlayerRankTier.NOVICE_FARMER
    }

    fun evaluate(totalXp: Long): PlayerXpSnapshot {
        val clamped = totalXp.coerceIn(0L, MAX_SAFE_XP)
        var lv = 1
        var remaining = clamped
        while (lv < 200) {
            val need = xpRequiredForLevelStep(lv)
            if (remaining < need) {
                return PlayerXpSnapshot(
                    totalXp = clamped,
                    level = lv,
                    xpIntoLevel = remaining,
                    xpForNextLevel = need,
                    rank = rankForLevel(lv),
                )
            }
            remaining -= need
            lv += 1
        }
        val capNeed = xpRequiredForLevelStep(200)
        return PlayerXpSnapshot(
            totalXp = clamped,
            level = 200,
            xpIntoLevel = remaining.coerceAtMost(capNeed),
            xpForNextLevel = capNeed,
            rank = rankForLevel(200),
        )
    }

    fun parseClaimedLevels(csv: String): Set<Int> {
        if (csv.isBlank()) return emptySet()
        return csv.split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .toSet()
    }

    fun formatClaimedLevels(levels: Set<Int>): String =
        levels.sorted().joinToString(",")

    fun claimableMilestones(level: Int, claimedLevels: Set<Int>): List<RoadmapMilestone> =
        milestones.filter { it.level <= level && it.level !in claimedLevels }
}
