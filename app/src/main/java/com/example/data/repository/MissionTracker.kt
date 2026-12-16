package com.example.data.repository

import com.example.data.db.AmarGramDatabase
import com.example.data.db.AnimalType
import com.example.data.db.ConstructionStatus
import com.example.data.db.MissionDao
import com.example.data.db.MissionStatus
import com.example.domain.BuildingIds
import com.example.domain.HomesteadCatalog
import com.example.domain.MissionIds
import com.example.domain.NpcFriendshipCatalog

/**
 * Atomic, transaction-scoped helpers for seeding, backfilling, and auto-tracking the 10 curated
 * village missions without requiring any extra database tables or in-memory counters.
 */
internal object MissionTracker {
    suspend fun seedFreshMissionsLocked(missionDao: MissionDao) {
        missionDao.upsertAll(HomesteadCatalog.missions.map { it.toEntity() })
    }

    /**
     * Upgrades existing Milestone 1/2 saves cleanly: removes an unclaimed legacy explore_village
     * stub, inserts the 10 curated missions without overwriting progress, and reconciles
     * ownership/building goals against current Room rows.
     */
    suspend fun backfillAndReconcileLocked(database: AmarGramDatabase) {
        val missionDao = database.missionDao()
        val legacy = missionDao.getMission(MissionIds.LEGACY_EXPLORE)
        if (legacy != null && legacy.status != MissionStatus.CLAIMED) {
            missionDao.deleteById(MissionIds.LEGACY_EXPLORE)
        }
        missionDao.insertIgnoreAll(HomesteadCatalog.missions.map { it.toEntity() })

        val buildings = database.buildingDao().getBuildings().associateBy { it.buildingId }
        val coop = buildings[BuildingIds.CHICKEN_SHELTER]
        if (coop != null && coop.constructionStatus == ConstructionStatus.BUILT && coop.upgradeLevel >= 1) {
            setMissionAtLeastLocked(missionDao, MissionIds.BUILD_COOP, 1)
        }
        val shed = buildings[BuildingIds.COW_SHED]
        if (shed != null && shed.constructionStatus == ConstructionStatus.BUILT && shed.upgradeLevel >= 1) {
            setMissionAtLeastLocked(missionDao, MissionIds.BUILD_COW_SHED, 1)
        }
        val house = buildings[BuildingIds.MAIN_HOUSE]
        if (house != null && house.upgradeLevel >= 2) {
            setMissionAtLeastLocked(missionDao, MissionIds.UPGRADE_HOUSE, 1)
        }

        val poultryCount = database.animalDao().getAnimals().count {
            it.animalType == AnimalType.CHICKEN || it.animalType == AnimalType.DUCK
        }
        if (poultryCount > 0) {
            setMissionAtLeastLocked(missionDao, MissionIds.FIRST_FLOCK, poultryCount)
        }

        val maxHearts = database.npcRelationshipDao().getAll()
            .maxOfOrNull { NpcFriendshipCatalog.heartsFor(it.friendshipPoints) } ?: 0
        if (maxHearts > 0) {
            setMissionAtLeastLocked(missionDao, MissionIds.WARM_NEIGHBOR, maxHearts)
        }
    }

    /**
     * Increments an ACTIVE mission monotonically. Returns its missionId if it transitioned
     * from ACTIVE to COMPLETED on this update, otherwise null.
     */
    suspend fun incrementMissionLocked(
        missionDao: MissionDao,
        missionId: String,
        delta: Int = 1,
    ): String? {
        if (delta <= 0) return null
        val existing = missionDao.getMission(missionId) ?: return null
        if (existing.status != MissionStatus.ACTIVE) return null
        val nextCount = (existing.currentCount + delta).coerceAtMost(existing.targetCount)
        val completed = nextCount >= existing.targetCount
        val nextStatus = if (completed) MissionStatus.COMPLETED else MissionStatus.ACTIVE
        if (nextCount != existing.currentCount || nextStatus != existing.status) {
            missionDao.upsert(existing.copy(currentCount = nextCount, status = nextStatus))
        }
        return if (completed) missionId else null
    }

    /**
     * Raises an ACTIVE mission's progress to at least [value] monotonically.
     */
    suspend fun setMissionAtLeastLocked(
        missionDao: MissionDao,
        missionId: String,
        value: Int,
    ): String? {
        if (value <= 0) return null
        val existing = missionDao.getMission(missionId) ?: return null
        if (existing.status != MissionStatus.ACTIVE) return null
        val nextCount = maxOf(existing.currentCount, value).coerceAtMost(existing.targetCount)
        val completed = nextCount >= existing.targetCount
        val nextStatus = if (completed) MissionStatus.COMPLETED else MissionStatus.ACTIVE
        if (nextCount != existing.currentCount || nextStatus != existing.status) {
            missionDao.upsert(existing.copy(currentCount = nextCount, status = nextStatus))
        }
        return if (completed) missionId else null
    }
}
