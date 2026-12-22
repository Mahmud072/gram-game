package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object QuestCadenceValues {
    const val DAILY = "DAILY"
    const val WEEKLY = "WEEKLY"
    const val SEASONAL = "SEASONAL"
}

object QuestStatusValues {
    const val ACTIVE = "ACTIVE"
    const val COMPLETED = "COMPLETED"
    const val CLAIMED = "CLAIMED"
}

@Entity(tableName = "zone_unlocks")
data class ZoneUnlockEntity(
    @PrimaryKey val zoneId: String,
    val isUnlocked: Boolean = false,
    val unlockedDay: Int = 0,
    val costTaka: Long = 0L,
)

@Entity(tableName = "building_progression")
data class BuildingProgressionEntity(
    @PrimaryKey val buildingId: String,
    val expansionLevel: Int = 0,
    val prestigeStars: Int = 0,
    val yieldMultiplier: Float = 1.0f,
)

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
    val cycleDay: Int,
    val sortOrder: Int = 0,
)

@Entity(tableName = "achievements")
data class AchievementEntity(
    @PrimaryKey val achievementId: String,
    val currentValue: Long = 0L,
    val claimedTier: Int = 0,
)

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
