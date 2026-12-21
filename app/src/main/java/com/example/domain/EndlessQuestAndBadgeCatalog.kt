package com.example.domain

import com.example.data.db.AchievementEntity
import com.example.data.db.EndlessQuestEntity
import com.example.data.db.QuestCadenceValues
import com.example.data.db.QuestStatusValues
import com.example.data.db.StreakStateEntity
import kotlin.math.abs

object QuestMetricTypes {
    const val HARVEST = "HARVEST"
    const val COLLECT_EGG = "COLLECT_EGG"
    const val COLLECT_MILK = "COLLECT_MILK"
    const val CATCH_FISH = "CATCH_FISH"
    const val FEED_ANIMALS = "FEED_ANIMALS"
    const val SELL_GOODS = "SELL_GOODS"
    const val EARN_TAKA = "EARN_TAKA"
    const val UPGRADE_BUILDING = "UPGRADE_BUILDING"
    const val COOK_MEAL = "COOK_MEAL"
}

object AchievementIds {
    const val FARM_HARVEST = "ach_farm_harvest"
    const val LIVESTOCK_PRODUCE = "ach_livestock_produce"
    const val FISHER_KING = "ach_fisher_king"
    const val MASTER_TRADER = "ach_master_trader"
    const val VILLAGE_BUILDER = "ach_village_builder"
    const val DAILY_DEVOTION = "ach_daily_devotion"
}

data class QuestTemplate(
    val key: String,
    val metricType: String,
    val baseTarget: Int,
    val baseRewardTaka: Long,
)

/**
 * Deterministic procedural generator producing rotating Daily (3), Weekly (3), and Seasonal (2)
 * contracts anchored to [currentDay]. Rewards scale smoothly with [progressionStage] so the
 * loop stays lucrative forever.
 */
object EndlessQuestGenerator {
    private val dailyPool: List<QuestTemplate> = listOf(
        QuestTemplate("quest_daily_harvest", QuestMetricTypes.HARVEST, 3, 240L),
        QuestTemplate("quest_daily_eggs", QuestMetricTypes.COLLECT_EGG, 3, 260L),
        QuestTemplate("quest_daily_milk", QuestMetricTypes.COLLECT_MILK, 2, 300L),
        QuestTemplate("quest_daily_fish", QuestMetricTypes.CATCH_FISH, 2, 280L),
        QuestTemplate("quest_daily_feed", QuestMetricTypes.FEED_ANIMALS, 3, 220L),
        QuestTemplate("quest_daily_sell", QuestMetricTypes.SELL_GOODS, 4, 290L),
        QuestTemplate("quest_daily_cook", QuestMetricTypes.COOK_MEAL, 2, 270L),
    )

    private val weeklyPool: List<QuestTemplate> = listOf(
        QuestTemplate("quest_weekly_harvest", QuestMetricTypes.HARVEST, 14, 1_100L),
        QuestTemplate("quest_weekly_livestock", QuestMetricTypes.COLLECT_EGG, 12, 1_200L),
        QuestTemplate("quest_weekly_dairy", QuestMetricTypes.COLLECT_MILK, 8, 1_400L),
        QuestTemplate("quest_weekly_fish", QuestMetricTypes.CATCH_FISH, 8, 1_250L),
        QuestTemplate("quest_weekly_trade", QuestMetricTypes.SELL_GOODS, 18, 1_350L),
        QuestTemplate("quest_weekly_upgrade", QuestMetricTypes.UPGRADE_BUILDING, 2, 1_600L),
    )

    private val seasonalPool: List<QuestTemplate> = listOf(
        QuestTemplate("quest_season_harvest", QuestMetricTypes.HARVEST, 40, 4_200L),
        QuestTemplate("quest_season_trade", QuestMetricTypes.SELL_GOODS, 50, 4_800L),
        QuestTemplate("quest_season_builder", QuestMetricTypes.UPGRADE_BUILDING, 4, 5_500L),
        QuestTemplate("quest_season_dairy", QuestMetricTypes.COLLECT_MILK, 25, 4_600L),
    )

    fun dayBucket(currentDay: Int): Int = currentDay.coerceAtLeast(1)
    fun weekBucket(currentDay: Int): Int = ((currentDay.coerceAtLeast(1) - 1) / 7) + 1
    fun seasonBucket(currentDay: Int): Int = ((currentDay.coerceAtLeast(1) - 1) / 28) + 1

    fun generateForCadence(
        cadence: String,
        currentDay: Int,
        progressionStage: Int,
    ): List<EndlessQuestEntity> {
        val safeStage = progressionStage.coerceIn(1, 50)
        val scale = 1.0 + (safeStage - 1) * 0.22
        return when (cadence) {
            QuestCadenceValues.DAILY -> {
                val bucket = dayBucket(currentDay)
                pickDistinct(dailyPool, count = 3, seed = bucket * 31).mapIndexed { idx, tpl ->
                    EndlessQuestEntity(
                        questId = "d_${bucket}_${idx}_${tpl.key}",
                        cadence = QuestCadenceValues.DAILY,
                        metricType = tpl.metricType,
                        titleKey = tpl.key,
                        targetCount = (tpl.baseTarget * (1.0 + (safeStage - 1) * 0.12)).toInt().coerceAtLeast(1),
                        currentCount = 0,
                        rewardTaka = InfiniteProgressionEngine.saturatingMultiply(tpl.baseRewardTaka, scale),
                        status = QuestStatusValues.ACTIVE,
                        cycleDay = bucket,
                        sortOrder = idx + 1,
                    )
                }
            }
            QuestCadenceValues.WEEKLY -> {
                val bucket = weekBucket(currentDay)
                pickDistinct(weeklyPool, count = 3, seed = bucket * 53 + 7).mapIndexed { idx, tpl ->
                    EndlessQuestEntity(
                        questId = "w_${bucket}_${idx}_${tpl.key}",
                        cadence = QuestCadenceValues.WEEKLY,
                        metricType = tpl.metricType,
                        titleKey = tpl.key,
                        targetCount = (tpl.baseTarget * (1.0 + (safeStage - 1) * 0.14)).toInt().coerceAtLeast(1),
                        currentCount = 0,
                        rewardTaka = InfiniteProgressionEngine.saturatingMultiply(tpl.baseRewardTaka, scale),
                        status = QuestStatusValues.ACTIVE,
                        cycleDay = bucket,
                        sortOrder = idx + 1,
                    )
                }
            }
            QuestCadenceValues.SEASONAL -> {
                val bucket = seasonBucket(currentDay)
                pickDistinct(seasonalPool, count = 2, seed = bucket * 97 + 13).mapIndexed { idx, tpl ->
                    EndlessQuestEntity(
                        questId = "s_${bucket}_${idx}_${tpl.key}",
                        cadence = QuestCadenceValues.SEASONAL,
                        metricType = tpl.metricType,
                        titleKey = tpl.key,
                        targetCount = (tpl.baseTarget * (1.0 + (safeStage - 1) * 0.15)).toInt().coerceAtLeast(1),
                        currentCount = 0,
                        rewardTaka = InfiniteProgressionEngine.saturatingMultiply(tpl.baseRewardTaka, scale),
                        status = QuestStatusValues.ACTIVE,
                        cycleDay = bucket,
                        sortOrder = idx + 1,
                    )
                }
            }
            else -> emptyList()
        }
    }

    private fun pickDistinct(pool: List<QuestTemplate>, count: Int, seed: Int): List<QuestTemplate> {
        if (pool.size <= count) return pool
        val picked = mutableListOf<QuestTemplate>()
        var cursor = abs(seed) % pool.size
        val step = if (pool.size % 2 == 0) 3 else 2
        while (picked.size < count) {
            val candidate = pool[cursor]
            if (picked.none { it.key == candidate.key }) {
                picked.add(candidate)
            }
            cursor = (cursor + step) % pool.size
            if (picked.none { it.key == pool[cursor].key } && picked.size < count) continue
            if (picked.size < count && picked.any { it.key == pool[cursor].key }) {
                cursor = (cursor + 1) % pool.size
            }
        }
        return picked
    }
}

data class AchievementDefinition(
    val achievementId: String,
    val metricType: String,
    val tierTargets: List<Long>,
    val tierRewardsTaka: List<Long>,
)

/**
 * 5-tier lifetime badges: 1=Bronze, 2=Silver, 3=Gold, 4=Diamond, 5=Mythic.
 */
object AchievementCatalog {
    const val MAX_TIER = 5

    val definitions: List<AchievementDefinition> = listOf(
        AchievementDefinition(
            achievementId = AchievementIds.FARM_HARVEST,
            metricType = QuestMetricTypes.HARVEST,
            tierTargets = listOf(10L, 40L, 120L, 350L, 1_000L),
            tierRewardsTaka = listOf(300L, 900L, 2_500L, 7_500L, 22_000L),
        ),
        AchievementDefinition(
            achievementId = AchievementIds.LIVESTOCK_PRODUCE,
            metricType = QuestMetricTypes.COLLECT_EGG,
            tierTargets = listOf(12L, 50L, 150L, 450L, 1_200L),
            tierRewardsTaka = listOf(350L, 1_000L, 2_800L, 8_000L, 24_000L),
        ),
        AchievementDefinition(
            achievementId = AchievementIds.FISHER_KING,
            metricType = QuestMetricTypes.CATCH_FISH,
            tierTargets = listOf(5L, 20L, 60L, 180L, 500L),
            tierRewardsTaka = listOf(300L, 850L, 2_400L, 7_000L, 20_000L),
        ),
        AchievementDefinition(
            achievementId = AchievementIds.MASTER_TRADER,
            metricType = QuestMetricTypes.SELL_GOODS,
            tierTargets = listOf(15L, 60L, 200L, 600L, 1_800L),
            tierRewardsTaka = listOf(400L, 1_200L, 3_200L, 9_500L, 28_000L),
        ),
        AchievementDefinition(
            achievementId = AchievementIds.VILLAGE_BUILDER,
            metricType = QuestMetricTypes.UPGRADE_BUILDING,
            tierTargets = listOf(3L, 8L, 16L, 28L, 45L),
            tierRewardsTaka = listOf(600L, 1_800L, 5_000L, 14_000L, 40_000L),
        ),
        AchievementDefinition(
            achievementId = AchievementIds.DAILY_DEVOTION,
            metricType = "STREAK_DAY",
            tierTargets = listOf(3L, 7L, 14L, 30L, 60L),
            tierRewardsTaka = listOf(350L, 1_000L, 3_000L, 9_000L, 25_000L),
        ),
    )

    fun find(achievementId: String): AchievementDefinition? =
        definitions.firstOrNull { it.achievementId == achievementId }

    fun definitionsForMetric(metricType: String): List<AchievementDefinition> =
        definitions.filter {
            it.metricType == metricType ||
                (it.achievementId == AchievementIds.LIVESTOCK_PRODUCE && metricType == QuestMetricTypes.COLLECT_MILK)
        }

    fun nextTargetFor(def: AchievementDefinition, claimedTier: Int): Long? =
        def.tierTargets.getOrNull(claimedTier.coerceAtLeast(0))

    fun nextRewardFor(def: AchievementDefinition, claimedTier: Int): Long? =
        def.tierRewardsTaka.getOrNull(claimedTier.coerceAtLeast(0))

    fun canClaimNextTier(entity: AchievementEntity, def: AchievementDefinition): Boolean {
        if (entity.claimedTier >= MAX_TIER) return false
        val target = nextTargetFor(def, entity.claimedTier) ?: return false
        return entity.currentValue >= target
    }
}

/**
 * 7-day rolling offline streak rewards anchored to in-game days so clock rollback
 * never crashes or strips progress.
 */
object StreakRewardCalculator {
    val cycleRewardsTaka: List<Long> = listOf(
        100L,
        150L,
        220L,
        300L,
        400L,
        550L,
        1_000L,
    )

    fun canClaimToday(state: StreakStateEntity, currentGameDay: Int): Boolean {
        val safeDay = currentGameDay.coerceAtLeast(1)
        return state.lastClaimGameDay < safeDay
    }

    fun nextStreakDayIndex(state: StreakStateEntity, currentGameDay: Int): Int {
        val safeDay = currentGameDay.coerceAtLeast(1)
        val lastDay = state.lastClaimGameDay
        return when {
            lastDay <= 0 -> 1
            safeDay == lastDay + 1 -> state.currentStreakDays + 1
            safeDay > lastDay + 1 -> 1
            else -> state.currentStreakDays.coerceAtLeast(1)
        }
    }

    fun rewardForStreakDay(streakDay: Int, progressionStage: Int): Long {
        val idx = ((streakDay.coerceAtLeast(1) - 1) % cycleRewardsTaka.size)
        val base = cycleRewardsTaka[idx]
        val bonusFactor = 1.0 + (progressionStage.coerceIn(1, 50) - 1) * 0.15
        return InfiniteProgressionEngine.saturatingMultiply(base, bonusFactor)
    }
}
