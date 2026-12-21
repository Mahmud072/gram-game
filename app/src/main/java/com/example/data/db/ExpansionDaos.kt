package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ZoneUnlockDao {
    @Query("SELECT * FROM zone_unlocks ORDER BY costTaka ASC, zoneId ASC")
    fun observeAll(): Flow<List<ZoneUnlockEntity>>

    @Query("SELECT * FROM zone_unlocks ORDER BY costTaka ASC, zoneId ASC")
    suspend fun getAll(): List<ZoneUnlockEntity>

    @Query("SELECT * FROM zone_unlocks WHERE zoneId = :zoneId LIMIT 1")
    suspend fun getZone(zoneId: String): ZoneUnlockEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(zone: ZoneUnlockEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(zones: List<ZoneUnlockEntity>)

    @Query("DELETE FROM zone_unlocks")
    suspend fun clearAll()
}

@Dao
interface BuildingProgressionDao {
    @Query("SELECT * FROM building_progression ORDER BY buildingId ASC")
    fun observeAll(): Flow<List<BuildingProgressionEntity>>

    @Query("SELECT * FROM building_progression ORDER BY buildingId ASC")
    suspend fun getAll(): List<BuildingProgressionEntity>

    @Query("SELECT * FROM building_progression WHERE buildingId = :buildingId LIMIT 1")
    suspend fun getByBuildingId(buildingId: String): BuildingProgressionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progression: BuildingProgressionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(items: List<BuildingProgressionEntity>)

    @Query("DELETE FROM building_progression")
    suspend fun clearAll()
}

@Dao
interface EndlessQuestDao {
    @Query("SELECT * FROM endless_quests ORDER BY cadence ASC, sortOrder ASC")
    fun observeAll(): Flow<List<EndlessQuestEntity>>

    @Query("SELECT * FROM endless_quests ORDER BY cadence ASC, sortOrder ASC")
    suspend fun getAll(): List<EndlessQuestEntity>

    @Query("SELECT * FROM endless_quests WHERE questId = :questId LIMIT 1")
    suspend fun getById(questId: String): EndlessQuestEntity?

    @Query("SELECT * FROM endless_quests WHERE cadence = :cadence ORDER BY sortOrder ASC")
    suspend fun getByCadence(cadence: String): List<EndlessQuestEntity>

    @Query("DELETE FROM endless_quests WHERE cadence = :cadence AND cycleDay != :cycleDay")
    suspend fun deleteStaleForCadence(cadence: String, cycleDay: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(quest: EndlessQuestEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(quests: List<EndlessQuestEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(quests: List<EndlessQuestEntity>)

    @Query("DELETE FROM endless_quests")
    suspend fun clearAll()
}

@Dao
interface AchievementDao {
    @Query("SELECT * FROM achievements ORDER BY achievementId ASC")
    fun observeAll(): Flow<List<AchievementEntity>>

    @Query("SELECT * FROM achievements ORDER BY achievementId ASC")
    suspend fun getAll(): List<AchievementEntity>

    @Query("SELECT * FROM achievements WHERE achievementId = :achievementId LIMIT 1")
    suspend fun getById(achievementId: String): AchievementEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(achievement: AchievementEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(items: List<AchievementEntity>)

    @Query("DELETE FROM achievements")
    suspend fun clearAll()
}

@Dao
interface StreakStateDao {
    @Query("SELECT * FROM streak_state WHERE streakId = 1 LIMIT 1")
    fun observeStreak(): Flow<StreakStateEntity?>

    @Query("SELECT * FROM streak_state WHERE streakId = 1 LIMIT 1")
    suspend fun getStreak(): StreakStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: StreakStateEntity)

    @Query("DELETE FROM streak_state")
    suspend fun clearAll()
}
