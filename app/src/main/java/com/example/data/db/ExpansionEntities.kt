package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Tracks pay-to-unlock outer world expansion zones for the 4x zoned map.
 * Core starter village starts unlocked; outer zones unlock progressively with Taka.
 */
@Entity(tableName = "zone_unlocks")
data class ZoneUnlockEntity(
    @PrimaryKey val zoneId: String,
    val isUnlocked: Boolean = false,
    val unlockedDay: Int = 0,
    val costTaka: Long = 0L,
)

/**
 * Extends any building (main house, chicken shelter, cow shed, bike shed, pond) beyond its
 * structured L10-L12 tiers into infinite Expansion and Prestige Star (★) progression.
 */
@Entity(tableName = "building_progression")
data class BuildingProgressionEntity(
    @PrimaryKey val buildingId: String,
    val expansionLevel: Int = 0,
    val prestigeStars: Int = 0,
    val yieldMultiplier: Float = 1.0f,
)

/**
 * Procedural rotating quests (DAILY / WEEKLY / SEASONAL) anchored to the in-game day calendar
 * so players never run out of rewarding goals after completing the 15 starter story missions.
 */
@Entity(
    tableName = "endless_quests",
    indices = [Index(value = ["cadence", "cycleDay"])],
)
data class EndlessQuestEntity(
    @PrimaryKey val questId: String,
    val cadence: String,
    val metricType: String,
    val titleKey: String,
    val targetCount: Int,
    val currentCount: Int = 0,
    val rewardTaka: Long,
    val status: String = QuestStatusValues.ACTIVE,
    val cycleDay: Int = 1,
    val sortOrder: Int = 0,
)

/**
 * Multi-tier lifetime achievement badges (Bronze -> Silver -> Gold -> Diamond -> Mythic).
 */
@Entity(tableName = "achievements")
data class AchievementEntity(
    @PrimaryKey val achievementId: String,
    val currentValue: Long = 0L,
    val claimedTier: Int = 0,
)

/**
 * Singleton record for offline play-day login/session streak rewards.
 */
@Entity(tableName = "streak_state")
data class StreakStateEntity(
    @PrimaryKey val streakId: Int = SINGLETON_ID,
    val currentStreakDays: Int = 0,
    val longestStreakDays: Int = 0,
    val lastClaimGameDay: Int = 0,
    val lastClaimEpochMs: Long = 0L,
    val totalDaysClaimed: Int = 0,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

object QuestStatusValues {
    const val ACTIVE = "ACTIVE"
    const val COMPLETED = "COMPLETED"
    const val CLAIMED = "CLAIMED"
}

object QuestCadenceValues {
    const val DAILY = "DAILY"
    const val WEEKLY = "WEEKLY"
    const val SEASONAL = "SEASONAL"
}
