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
    const val EXPORT_ORDER = 110L
    const val MELA_MINIGAME = 50L
    const val BOAT_TRIP_CATCH = 75L
    const val SOLAR_UPGRADE = 95L
}

enum class PlayerRankTier(val minLevel: Int) {
    NOVICE_FARMER(1),           // Lv 1-10
    IDEAL_HOMESTEADER(11),      // Lv 11-21
    AGRO_MAHAJAN(22),           // Lv 22-34
    DISTRICT_LEADER(35),        // Lv 35-49
    MYTHIC_VISIONARY(50),       // Lv 50-64
    EXPORT_EMPEROR(65),         // Lv 65-79
    GOLDEN_VILLAGE_MASTER(80),  // Lv 80-99
    LEGENDARY_VISIONARY(100),   // Lv 100+ Infinite Prestige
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
    val prestigeStars: Int = 0,
    val prestigeProgressFraction: Float = 0f,
    val prestigeBonusPercent: Int = 0,
) {
    val progressFraction: Float
        get() = if (xpForNextLevel <= 0L) 1f
        else (xpIntoLevel.toFloat() / xpForNextLevel.toFloat()).coerceIn(0f, 1f)
}

object PlayerXpEngine {
    const val MAX_ROADMAP_LEVEL = 100
    const val MAX_SAFE_XP = 9_000_000_000_000_000L
    const val PRESTIGE_XP_PER_STAR = 20_000L
    const val MAX_PRESTIGE_BONUS_PCT = 200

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
        RoadmapMilestone(level = 55, titleKey = "roadmap_m_lv55", rewardTaka = 300_000L),
        RoadmapMilestone(level = 60, titleKey = "roadmap_m_lv60", rewardTaka = 380_000L),
        RoadmapMilestone(level = 65, titleKey = "roadmap_m_lv65", rewardTaka = 480_000L),
        RoadmapMilestone(level = 70, titleKey = "roadmap_m_lv70", rewardTaka = 600_000L),
        RoadmapMilestone(level = 75, titleKey = "roadmap_m_lv75", rewardTaka = 750_000L),
        RoadmapMilestone(level = 80, titleKey = "roadmap_m_lv80", rewardTaka = 950_000L),
        RoadmapMilestone(level = 85, titleKey = "roadmap_m_lv85", rewardTaka = 1_200_000L),
        RoadmapMilestone(level = 90, titleKey = "roadmap_m_lv90", rewardTaka = 1_500_000L),
        RoadmapMilestone(level = 95, titleKey = "roadmap_m_lv95", rewardTaka = 1_900_000L),
        RoadmapMilestone(level = 100, titleKey = "roadmap_m_lv100", rewardTaka = 2_500_000L),
    )

    /**
     * Smooth polynomial XP curve: Lv 1->2 needs 120 XP, gently scaling upward so early levels feel rewarding.
     * Lv 1..50 stays untouched so existing player saves keep their exact level.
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
        level >= 100 -> PlayerRankTier.LEGENDARY_VISIONARY
        level >= 80 -> PlayerRankTier.GOLDEN_VILLAGE_MASTER
        level >= 65 -> PlayerRankTier.EXPORT_EMPEROR
        level >= 50 -> PlayerRankTier.MYTHIC_VISIONARY
        level >= 35 -> PlayerRankTier.DISTRICT_LEADER
        level >= 22 -> PlayerRankTier.AGRO_MAHAJAN
        level >= 11 -> PlayerRankTier.IDEAL_HOMESTEADER
        else -> PlayerRankTier.NOVICE_FARMER
    }

    fun evaluate(totalXp: Long): PlayerXpSnapshot {
        val clamped = totalXp.coerceIn(0L, MAX_SAFE_XP)
        val lv100Floor = cumulativeXpForLevel(MAX_ROADMAP_LEVEL)
        val excessBeyond100 = if (clamped > lv100Floor) clamped - lv100Floor else 0L
        val starsRaw = excessBeyond100 / PRESTIGE_XP_PER_STAR
        val stars = starsRaw.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val starProgress = if (clamped >= lv100Floor) {
            ((excessBeyond100 % PRESTIGE_XP_PER_STAR).toFloat() / PRESTIGE_XP_PER_STAR.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val bonusPct = (stars.toLong() * 2L).coerceAtMost(MAX_PRESTIGE_BONUS_PCT.toLong()).toInt()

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
                    prestigeStars = stars,
                    prestigeProgressFraction = starProgress,
                    prestigeBonusPercent = bonusPct,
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
            prestigeStars = stars,
            prestigeProgressFraction = starProgress,
            prestigeBonusPercent = bonusPct,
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
