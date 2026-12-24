package com.example.domain

/**
 * Pure offline engine for Amar Gram v2.1:
 * - 7-day rolling Daily Login Calendar + 30-day Milestone Chests
 * - Streak Shield protection (auto-consumes 1 shield when 1–2 in-game days are missed, max 3 shields)
 * - Anti-clock-rollback guard anchored to monotonic in-game day counter
 * - 10-tier strictly sequential Bangladesh Seasonal Pass synced to the active season
 *
 * All persistence uses `expansion_meta` key-value pairs (`v21_*`) — zero Room schema bump.
 */
object DailyBonusAndSeasonPassEngine {

    const val META_DAILY_LAST_CLAIM_DAY = "v21_daily_last_claim_day"
    const val META_DAILY_STREAK = "v21_daily_streak"
    const val META_DAILY_TOTAL_CLAIMS = "v21_daily_total_claims"
    const val META_STREAK_SHIELDS = "v21_streak_shields"

    const val META_PASS_SEASON_KEY = "v21_pass_season_key"
    const val META_PASS_POINTS = "v21_pass_points"
    const val META_PASS_CLAIMED_TIERS = "v21_pass_claimed_tiers"

    const val DEFAULT_STARTING_SHIELDS = 1
    const val MAX_STREAK_SHIELDS = 3
    const val MAX_SHIELD_GAP_DAYS = 3 // gap of 2..3 means 1–2 missed days
    const val CALENDAR_CYCLE_DAYS = 30
    const val POINTS_PER_PASS_TIER = 100
    const val TOTAL_PASS_TIERS = 10
    const val MAX_PASS_POINTS = POINTS_PER_PASS_TIER * TOTAL_PASS_TIERS

    const val PASS_PTS_HARVEST = 10
    const val PASS_PTS_FACTORY = 25
    const val PASS_PTS_MELA = 30
    const val PASS_PTS_BOAT = 30
    const val PASS_PTS_ORDER = 35
    const val PASS_PTS_DAILY_CLAIM = 40

    val weeklyRewards: List<DailyRewardSpec> = listOf(
        DailyRewardSpec(dayInWeek = 1, rewardTaka = 250L, rewardXp = 40L, itemId = "prod_muri_pitha", itemQty = 1),
        DailyRewardSpec(dayInWeek = 2, rewardTaka = 350L, rewardXp = 55L, itemId = "prod_mustard_oil", itemQty = 1),
        DailyRewardSpec(dayInWeek = 3, rewardTaka = 450L, rewardXp = 70L, itemId = "fish_rohu", itemQty = 1),
        DailyRewardSpec(dayInWeek = 4, rewardTaka = 600L, rewardXp = 90L, itemId = "prod_sugarcane_gur", itemQty = 1),
        DailyRewardSpec(dayInWeek = 5, rewardTaka = 750L, rewardXp = 110L, itemId = "fish_katla", itemQty = 1),
        DailyRewardSpec(dayInWeek = 6, rewardTaka = 950L, rewardXp = 135L, itemId = "prod_village_cake", itemQty = 1),
        DailyRewardSpec(dayInWeek = 7, rewardTaka = 1_400L, rewardXp = 200L, itemId = "prod_dairy_ghee", itemQty = 2),
    )

    val milestoneChests: List<MilestoneChestSpec> = listOf(
        MilestoneChestSpec(dayMilestone = 7, rewardTaka = 800L, rewardXp = 120L, bonusShields = 1, itemId = "prod_muri_pitha", itemQty = 2),
        MilestoneChestSpec(dayMilestone = 14, rewardTaka = 1_500L, rewardXp = 220L, bonusShields = 1, itemId = "prod_sugarcane_gur", itemQty = 2),
        MilestoneChestSpec(dayMilestone = 21, rewardTaka = 2_400L, rewardXp = 340L, bonusShields = 1, itemId = "fish_gold_prawn", itemQty = 1),
        MilestoneChestSpec(dayMilestone = 30, rewardTaka = 4_500L, rewardXp = 600L, bonusShields = 2, itemId = "fish_padma_hilsa", itemQty = 2),
    )

    val seasonPassTiers: List<SeasonPassTierSpec> = listOf(
        SeasonPassTierSpec(1, 100, 300L, 60L, "prod_muri_pitha", 1, 0),
        SeasonPassTierSpec(2, 200, 450L, 80L, "prod_mustard_oil", 1, 0),
        SeasonPassTierSpec(3, 300, 600L, 100L, "fish_rohu", 1, 1),
        SeasonPassTierSpec(4, 400, 800L, 130L, "prod_sugarcane_gur", 1, 0),
        SeasonPassTierSpec(5, 500, 1_050L, 160L, "fish_katla", 1, 0),
        SeasonPassTierSpec(6, 600, 1_300L, 200L, "prod_village_cake", 1, 1),
        SeasonPassTierSpec(7, 700, 1_650L, 240L, "prod_dairy_ghee", 1, 0),
        SeasonPassTierSpec(8, 800, 2_100L, 300L, "fish_gold_prawn", 1, 0),
        SeasonPassTierSpec(9, 900, 2_700L, 380L, "prod_dairy_ghee", 2, 1),
        SeasonPassTierSpec(10, 1_000, 4_000L, 550L, "fish_padma_hilsa", 2, 1),
    )

    fun evaluateDailyState(
        currentDay: Int,
        metaMap: Map<String, String>,
    ): DailyCalendarSnapshot {
        val safeDay = currentDay.coerceAtLeast(1)
        val lastClaimDay = metaMap[META_DAILY_LAST_CLAIM_DAY]?.toIntOrNull() ?: 0
        val currentStreak = (metaMap[META_DAILY_STREAK]?.toIntOrNull() ?: 0).coerceAtLeast(0)
        val totalClaims = (metaMap[META_DAILY_TOTAL_CLAIMS]?.toIntOrNull() ?: 0).coerceAtLeast(0)
        val shields = (metaMap[META_STREAK_SHIELDS]?.toIntOrNull() ?: DEFAULT_STARTING_SHIELDS)
            .coerceIn(0, MAX_STREAK_SHIELDS)

        val clockRollbackBlocked = lastClaimDay > 0 && safeDay < lastClaimDay
        val alreadyClaimedToday = lastClaimDay > 0 && safeDay == lastClaimDay
        val canClaimToday = !clockRollbackBlocked && !alreadyClaimedToday

        val gap = if (lastClaimDay > 0) safeDay - lastClaimDay else 0
        val shieldWouldProtect = canClaimToday && lastClaimDay > 0 && gap in 2..MAX_SHIELD_GAP_DAYS && shields >= 1
        val shieldsToConsume = if (shieldWouldProtect) 1 else 0
        val nextStreak = when {
            !canClaimToday -> currentStreak
            lastClaimDay == 0 -> 1
            gap == 1 -> currentStreak + 1
            shieldWouldProtect -> currentStreak + 1
            else -> 1
        }
        val nextCycleDay = if (nextStreak <= 0) 1 else ((nextStreak - 1) % CALENDAR_CYCLE_DAYS) + 1
        val nextDayInWeek = if (nextStreak <= 0) 1 else ((nextStreak - 1) % 7) + 1
        val todayReward = weeklyRewards[(nextDayInWeek - 1).coerceIn(0, weeklyRewards.lastIndex)]
        val milestoneChest = if (canClaimToday) {
            milestoneChests.firstOrNull { it.dayMilestone == nextCycleDay }
        } else {
            null
        }
        val displayCycleDay = if (currentStreak <= 0) 0 else ((currentStreak - 1) % CALENDAR_CYCLE_DAYS) + 1

        return DailyCalendarSnapshot(
            currentDay = safeDay,
            lastClaimDay = lastClaimDay,
            currentStreak = currentStreak,
            nextStreakIfClaimed = nextStreak,
            totalClaims = totalClaims,
            cycleDay = displayCycleDay,
            nextCycleDay = nextCycleDay,
            dayInWeek = nextDayInWeek,
            shieldsOwned = shields,
            shieldsToConsume = shieldsToConsume,
            shieldWouldProtect = shieldWouldProtect,
            canClaimToday = canClaimToday,
            alreadyClaimedToday = alreadyClaimedToday,
            clockRollbackBlocked = clockRollbackBlocked,
            todayReward = todayReward,
            milestoneChest = milestoneChest,
        )
    }

    fun evaluateSeasonPass(
        seasonKey: String,
        metaMap: Map<String, String>,
    ): SeasonPassSnapshot {
        val normalizedSeason = seasonKey.trim().uppercase().ifBlank { "SPRING" }
        val storedSeason = metaMap[META_PASS_SEASON_KEY]?.trim()?.uppercase()
        val isMatchingSeason = storedSeason == normalizedSeason
        val points = if (isMatchingSeason) {
            (metaMap[META_PASS_POINTS]?.toIntOrNull() ?: 0).coerceIn(0, MAX_PASS_POINTS)
        } else {
            0
        }
        val claimedTiers = if (isMatchingSeason) {
            parseClaimedTiers(metaMap[META_PASS_CLAIMED_TIERS])
        } else {
            emptySet()
        }
        val highestUnlockedTier = seasonPassTiers.count { points >= it.requiredPoints }
        val nextClaimableTier = seasonPassTiers.firstOrNull { spec ->
            val prevOk = spec.tier == 1 || (spec.tier - 1) in claimedTiers
            spec.tier !in claimedTiers && prevOk && points >= spec.requiredPoints
        }?.tier
        return SeasonPassSnapshot(
            seasonKey = normalizedSeason,
            points = points,
            maxPoints = MAX_PASS_POINTS,
            claimedTiers = claimedTiers,
            highestUnlockedTier = highestUnlockedTier,
            nextClaimableTier = nextClaimableTier,
        )
    }

    fun parseClaimedTiers(raw: String?): Set<Int> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw.split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..TOTAL_PASS_TIERS }
            .toSet()
    }

    fun formatClaimedTiers(tiers: Set<Int>): String =
        tiers.filter { it in 1..TOTAL_PASS_TIERS }.sorted().joinToString(",")
}

data class DailyRewardSpec(
    val dayInWeek: Int,
    val rewardTaka: Long,
    val rewardXp: Long,
    val itemId: String,
    val itemQty: Int,
)

data class MilestoneChestSpec(
    val dayMilestone: Int,
    val rewardTaka: Long,
    val rewardXp: Long,
    val bonusShields: Int,
    val itemId: String,
    val itemQty: Int,
)

data class SeasonPassTierSpec(
    val tier: Int,
    val requiredPoints: Int,
    val rewardTaka: Long,
    val rewardXp: Long,
    val itemId: String?,
    val itemQty: Int,
    val bonusShields: Int,
)

data class DailyCalendarSnapshot(
    val currentDay: Int,
    val lastClaimDay: Int,
    val currentStreak: Int,
    val nextStreakIfClaimed: Int,
    val totalClaims: Int,
    val cycleDay: Int,
    val nextCycleDay: Int,
    val dayInWeek: Int,
    val shieldsOwned: Int,
    val shieldsToConsume: Int,
    val shieldWouldProtect: Boolean,
    val canClaimToday: Boolean,
    val alreadyClaimedToday: Boolean,
    val clockRollbackBlocked: Boolean,
    val todayReward: DailyRewardSpec,
    val milestoneChest: MilestoneChestSpec?,
)

data class SeasonPassSnapshot(
    val seasonKey: String,
    val points: Int,
    val maxPoints: Int,
    val claimedTiers: Set<Int>,
    val highestUnlockedTier: Int,
    val nextClaimableTier: Int?,
)
