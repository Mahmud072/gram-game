package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Additive Room v8 entities powering the Gram-to-District-Town mega expansion (v1.0.0 - v1.3.1).
 * Existing v7 tables remain untouched so player saves migrate non-destructively with zero data loss.
 */

@Entity(tableName = "player_xp")
data class PlayerXpEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val totalXp: Long = 0L,
    val level: Int = 1,
    val claimedRoadmapLevelsCsv: String = "",
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

@Entity(tableName = "orchard_trees")
data class OrchardTreeEntity(
    @PrimaryKey val treeId: String,
    val fruitType: String,
    val sectorId: String,
    val plantedDay: Int = 0,
    val lastHarvestDay: Int = 0,
    val isPlanted: Boolean = false,
)

@Entity(tableName = "factory_jobs")
data class FactoryJobEntity(
    @PrimaryKey(autoGenerate = true) val jobId: Long = 0L,
    val factoryId: String,
    val recipeId: String,
    val batchCount: Int,
    val startedGameMinute: Double,
    val durationMinutes: Double,
    val outputItemId: String,
    val outputQty: Int,
    val status: String = STATUS_RUNNING,
) {
    companion object {
        const val STATUS_RUNNING = "RUNNING"
        const val STATUS_READY = "READY"
        const val STATUS_COLLECTED = "COLLECTED"
    }
}

@Entity(tableName = "storage_items")
data class StorageItemEntity(
    @PrimaryKey val itemId: String,
    val quantity: Int = 0,
    val preserved: Boolean = false,
)

@Entity(tableName = "workers")
data class WorkerEntity(
    @PrimaryKey val workerId: String,
    val role: String,
    val displayKey: String,
    val skillLevel: Int = 1,
    val dailyWageTaka: Long,
    val isHired: Boolean = false,
    val assignedTask: String = "IDLE",
    val lastReportDay: Int = 0,
)

@Entity(tableName = "fleet_vehicles")
data class FleetVehicleEntity(
    @PrimaryKey val vehicleId: String,
    val isOwned: Boolean = false,
    val upgradeLevel: Int = 1,
    val fuelPercent: Float = 100f,
    val cargoUsed: Int = 0,
    val cargoCapacity: Int = 20,
    val posX: Float = 0f,
    val posZ: Float = 0f,
    val colorId: String = "emerald",
)

@Entity(tableName = "hatchery_ponds")
data class HatcheryPondEntity(
    @PrimaryKey val pondId: String,
    val species: String,
    val stockCount: Int = 0,
    val fedUntilGameMinute: Double = 0.0,
    val growthProgress: Float = 0f,
    val isReady: Boolean = false,
    val lastHarvestDay: Int = 0,
)

@Entity(tableName = "furniture_items")
data class FurnitureItemEntity(
    @PrimaryKey(autoGenerate = true) val instanceId: Long = 0L,
    val furnitureId: String,
    val zone: String,
    val gridX: Int,
    val gridY: Int,
    val rotationDeg: Int = 0,
    val isPlaced: Boolean = true,
)

@Entity(tableName = "bank_account")
data class BankAccountEntity(
    @PrimaryKey val accountId: Int = SINGLETON_ID,
    val savingsBalance: Long = 0L,
    val loanPrincipal: Long = 0L,
    val loanDueGameDay: Int = 0,
    val dailyInterestRateBps: Int = 150,
    val lastInterestDay: Int = 0,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

@Entity(tableName = "district_sectors")
data class DistrictSectorEntity(
    @PrimaryKey val sectorId: String,
    val isUnlocked: Boolean = false,
    val unlockedDay: Int = 0,
    val requiredPlayerLevel: Int = 1,
    val costTaka: Long = 0L,
)

@Entity(tableName = "expansion_meta")
data class ExpansionMetaEntity(
    @PrimaryKey val metaKey: String,
    val metaValue: String = "",
)
