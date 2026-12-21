package com.example.domain

import com.example.data.db.AnimalType
import com.example.data.db.BuildingEntity
import com.example.data.db.ConstructionStatus
import com.example.data.db.MissionEntity
import com.example.data.db.MissionStatus

object BuildingIds {
    const val MAIN_HOUSE = "main_house"
    const val COURTYARD = "courtyard"
    const val OUTDOOR_KITCHEN = "outdoor_kitchen"
    const val CHICKEN_SHELTER = "chicken_shelter"
    const val COW_SHED = "cow_shed"
    const val BIKE_SHED = "bike_shed"
}

object AnimalZones {
    const val POND_GHAT = "pond_ghat"
    const val CHICKEN_SHELTER = "chicken_shelter"
    const val COW_SHED = "cow_shed"
}

object MissionIds {
    const val LEGACY_EXPLORE = "explore_village"

    const val FIRST_HARVEST = "m_first_harvest"
    const val BAZAR_TRADER = "m_bazar_trader"
    const val STOCK_POND = "m_stock_pond"
    const val CATCH_FISH = "m_catch_fish"
    const val BUILD_COOP = "m_build_coop"
    const val FIRST_FLOCK = "m_first_flock"
    const val MORNING_EGGS = "m_morning_eggs"
    const val BUILD_COW_SHED = "m_build_cow_shed"
    const val VILLAGE_DAIRY = "m_village_dairy"
    const val UPGRADE_HOUSE = "m_upgrade_house"

    const val COOK_FIRST_MEAL = "m_cook_first_meal"
    const val SHARE_A_GIFT = "m_share_a_gift"
    const val WARM_NEIGHBOR = "m_warm_neighbor"
    const val ROD_ANGLER = "m_rod_angler"
    const val HAAT_DAY_TRADER = "m_haat_day_trader"
}

/**
 * Calm, cozy Milestone 3 livestock & pond pacing aligned with Milestone 2 crops (1 real s = 1 game min).
 * Animals and fish never die when hungry — growth and production simply pause until fed again.
 */
object LivestockBalance {
    const val FEED_DURATION_MINUTES = 1500.0 // 25 in-game hours (full day + 1h grace)
    const val FEED_REFILL_THRESHOLD_MINUTES = 720.0 // Can top up feed once <= 12h remain
    const val POND_BATCH_FISH_COUNT = 6

    const val ENERGY_STOCK_POND = 3
    const val ENERGY_FEED_FISH = 3
    const val ENERGY_CATCH_FISH = 5
    const val ENERGY_FEED_POULTRY = 2
    const val ENERGY_COLLECT_EGG = 2
    const val ENERGY_FEED_COW = 3
    const val ENERGY_COLLECT_MILK = 4

    const val MAX_CHICKEN_SHELTER_CAPACITY = 8 // GPU visual pool cap (do not raise)
    const val MAX_COW_SHED_CAPACITY = 4 // GPU visual pool cap (do not raise)

    const val MAX_LOGICAL_CHICKEN_CAPACITY = 48 // Full L12 poultry flock capacity
    const val MAX_LOGICAL_COW_CAPACITY = 24 // Full L12 dairy herd capacity
}

data class AnimalDefinition(
    val animalType: AnimalType,
    val zoneId: String,
    val serviceItemId: String,
    val buyPriceTaka: Long,
    val feedItemId: String,
    val feedEnergyCost: Int,
    val collectEnergyCost: Int,
    val cycleMinutes: Double,
    val produceItemId: String,
    val produceYield: Int,
    val clearsOnCollect: Boolean,
    val defaultQuantity: Int = 1,
)

data class MaterialCost(
    val itemId: String,
    val quantity: Int,
)

data class BuildingUpgradeTier(
    val buildingId: String,
    val fromLevel: Int,
    val toLevel: Int,
    val newBuildingType: String,
    val costTaka: Long,
    val materials: List<MaterialCost>,
    val newCapacity: Int,
    val ledgerItemId: String,
)

data class MissionDefinition(
    val missionId: String,
    val titleKey: String,
    val descriptionKey: String,
    val targetCount: Int,
    val rewardTaka: Long,
    val sortOrder: Int,
) {
    fun toEntity(): MissionEntity = MissionEntity(
        missionId = missionId,
        titleKey = titleKey,
        descriptionKey = descriptionKey,
        targetCount = targetCount,
        currentCount = 0,
        rewardTaka = rewardTaka,
        status = MissionStatus.ACTIVE,
        sortOrder = sortOrder,
    )
}

/**
 * Single source of truth for Milestone 3 pond fish, livestock, instant building tiers, and 10 missions.
 */
object HomesteadCatalog {
    val animals: Map<AnimalType, AnimalDefinition> = mapOf(
        AnimalType.POND_FISH_BATCH to AnimalDefinition(
            animalType = AnimalType.POND_FISH_BATCH,
            zoneId = AnimalZones.POND_GHAT,
            serviceItemId = ItemIds.SERVICE_FISH_FINGERLINGS,
            buyPriceTaka = 120L,
            feedItemId = ItemIds.FEED_FISH,
            feedEnergyCost = LivestockBalance.ENERGY_FEED_FISH,
            collectEnergyCost = LivestockBalance.ENERGY_CATCH_FISH,
            cycleMinutes = 2160.0, // 1.5 in-game days
            produceItemId = ItemIds.FISH_POND,
            produceYield = LivestockBalance.POND_BATCH_FISH_COUNT,
            clearsOnCollect = true,
            defaultQuantity = LivestockBalance.POND_BATCH_FISH_COUNT,
        ),
        AnimalType.CHICKEN to AnimalDefinition(
            animalType = AnimalType.CHICKEN,
            zoneId = AnimalZones.CHICKEN_SHELTER,
            serviceItemId = ItemIds.SERVICE_CHICKEN,
            buyPriceTaka = 180L,
            feedItemId = ItemIds.FEED_POULTRY,
            feedEnergyCost = LivestockBalance.ENERGY_FEED_POULTRY,
            collectEnergyCost = LivestockBalance.ENERGY_COLLECT_EGG,
            cycleMinutes = 1440.0, // 1.0 in-game day
            produceItemId = ItemIds.EGG_CHICKEN,
            produceYield = 2,
            clearsOnCollect = false,
        ),
        AnimalType.DUCK to AnimalDefinition(
            animalType = AnimalType.DUCK,
            zoneId = AnimalZones.CHICKEN_SHELTER,
            serviceItemId = ItemIds.SERVICE_DUCK,
            buyPriceTaka = 240L,
            feedItemId = ItemIds.FEED_POULTRY,
            feedEnergyCost = LivestockBalance.ENERGY_FEED_POULTRY,
            collectEnergyCost = LivestockBalance.ENERGY_COLLECT_EGG,
            cycleMinutes = 1440.0, // 1.0 in-game day
            produceItemId = ItemIds.EGG_DUCK,
            produceYield = 2,
            clearsOnCollect = false,
        ),
        AnimalType.COW to AnimalDefinition(
            animalType = AnimalType.COW,
            zoneId = AnimalZones.COW_SHED,
            serviceItemId = ItemIds.SERVICE_COW,
            buyPriceTaka = 950L,
            feedItemId = ItemIds.FEED_COW,
            feedEnergyCost = LivestockBalance.ENERGY_FEED_COW,
            collectEnergyCost = LivestockBalance.ENERGY_COLLECT_MILK,
            cycleMinutes = 1440.0, // 1.0 in-game day
            produceItemId = ItemIds.MILK_FRESH,
            produceYield = 2,
            clearsOnCollect = false,
        ),
    )

    val upgradeTiers: List<BuildingUpgradeTier> = listOf(
        // Chicken Shelter: L0 -> L1 (4 poultry) -> L2 (8 poultry)
        BuildingUpgradeTier(
            buildingId = BuildingIds.CHICKEN_SHELTER,
            fromLevel = 0,
            toLevel = 1,
            newBuildingType = "chicken_shelter_l1",
            costTaka = 250L,
            materials = listOf(
                MaterialCost(ItemIds.MAT_BAMBOO, 4),
                MaterialCost(ItemIds.MAT_TIN, 1),
            ),
            newCapacity = 4,
            ledgerItemId = ItemIds.UPGRADE_CHICKEN_SHELTER,
        ),
        BuildingUpgradeTier(
            buildingId = BuildingIds.CHICKEN_SHELTER,
            fromLevel = 1,
            toLevel = 2,
            newBuildingType = "chicken_shelter_l2",
            costTaka = 600L,
            materials = listOf(
                MaterialCost(ItemIds.MAT_BAMBOO, 6),
                MaterialCost(ItemIds.MAT_BRICK, 4),
                MaterialCost(ItemIds.MAT_TIN, 2),
            ),
            newCapacity = LivestockBalance.MAX_CHICKEN_SHELTER_CAPACITY,
            ledgerItemId = ItemIds.UPGRADE_CHICKEN_SHELTER,
        ),
        // Cow Shed: L0 -> L1 (2 cows) -> L2 (4 cows)
        BuildingUpgradeTier(
            buildingId = BuildingIds.COW_SHED,
            fromLevel = 0,
            toLevel = 1,
            newBuildingType = "cow_shed_l1",
            costTaka = 450L,
            materials = listOf(
                MaterialCost(ItemIds.MAT_BAMBOO, 6),
                MaterialCost(ItemIds.MAT_BRICK, 2),
                MaterialCost(ItemIds.MAT_TIN, 2),
            ),
            newCapacity = 2,
            ledgerItemId = ItemIds.UPGRADE_COW_SHED,
        ),
        BuildingUpgradeTier(
            buildingId = BuildingIds.COW_SHED,
            fromLevel = 1,
            toLevel = 2,
            newBuildingType = "cow_shed_l2",
            costTaka = 1000L,
            materials = listOf(
                MaterialCost(ItemIds.MAT_BAMBOO, 6),
                MaterialCost(ItemIds.MAT_BRICK, 8),
                MaterialCost(ItemIds.MAT_TIN, 4),
            ),
            newCapacity = LivestockBalance.MAX_COW_SHED_CAPACITY,
            ledgerItemId = ItemIds.UPGRADE_COW_SHED,
        ),
        // Main House: L1 (tin_house) -> L2 (tin_house_l2) -> L3 (brick_house)
        BuildingUpgradeTier(
            buildingId = BuildingIds.MAIN_HOUSE,
            fromLevel = 1,
            toLevel = 2,
            newBuildingType = "tin_house_l2",
            costTaka = 1200L,
            materials = listOf(
                MaterialCost(ItemIds.MAT_BAMBOO, 8),
                MaterialCost(ItemIds.MAT_BRICK, 10),
                MaterialCost(ItemIds.MAT_TIN, 4),
            ),
            newCapacity = 0,
            ledgerItemId = ItemIds.UPGRADE_MAIN_HOUSE,
        ),
        BuildingUpgradeTier(
            buildingId = BuildingIds.MAIN_HOUSE,
            fromLevel = 2,
            toLevel = 3,
            newBuildingType = "brick_house",
            costTaka = 2500L,
            materials = listOf(
                MaterialCost(ItemIds.MAT_BRICK, 18),
                MaterialCost(ItemIds.MAT_TIN, 4),
            ),
            newCapacity = 0,
            ledgerItemId = ItemIds.UPGRADE_MAIN_HOUSE,
        ),
        BuildingUpgradeTier(
            buildingId = BuildingIds.MAIN_HOUSE,
            fromLevel = 3,
            toLevel = 4,
            newBuildingType = "duplex_house_l4",
            costTaka = 4200L,
            materials = listOf(
                MaterialCost(ItemIds.MAT_BAMBOO, 8),
                MaterialCost(ItemIds.MAT_BRICK, 24),
                MaterialCost(ItemIds.MAT_TIN, 4),
            ),
            newCapacity = 0,
            ledgerItemId = ItemIds.UPGRADE_MAIN_HOUSE,
        ),
        // Bike Parking Shed: L0 (open courtyard spot) -> L1 (tin-and-steel shelter)
        BuildingUpgradeTier(
            buildingId = BuildingIds.BIKE_SHED,
            fromLevel = 0,
            toLevel = 1,
            newBuildingType = "bike_shed",
            costTaka = 480L,
            materials = listOf(
                MaterialCost(ItemIds.MAT_BAMBOO, 4),
                MaterialCost(ItemIds.MAT_BRICK, 4),
                MaterialCost(ItemIds.MAT_TIN, 3),
            ),
            newCapacity = 0,
            ledgerItemId = ItemIds.UPGRADE_BIKE_SHED,
        ),
    ) + extendedUpgradeTiers()

    private fun extendedUpgradeTiers(): List<BuildingUpgradeTier> = buildList {
        // Chicken Shelter: L3..L12 (+4 logical flock capacity per tier, up to 48; reuses chicken_shelter_l2 visual)
        val coopCosts = listOf(1_100L, 1_800L, 2_700L, 3_900L, 5_400L, 7_200L, 9_500L, 12_500L, 16_000L, 20_500L)
        for (i in coopCosts.indices) {
            val toLevel = 3 + i
            add(
                BuildingUpgradeTier(
                    buildingId = BuildingIds.CHICKEN_SHELTER,
                    fromLevel = toLevel - 1,
                    toLevel = toLevel,
                    newBuildingType = "chicken_shelter_l2",
                    costTaka = coopCosts[i],
                    materials = listOf(
                        MaterialCost(ItemIds.MAT_BAMBOO, 6 + i * 2),
                        MaterialCost(ItemIds.MAT_BRICK, 4 + i * 2),
                        MaterialCost(ItemIds.MAT_TIN, 2 + i),
                    ),
                    newCapacity = (8 + (i + 1) * 4).coerceAtMost(LivestockBalance.MAX_LOGICAL_CHICKEN_CAPACITY),
                    ledgerItemId = ItemIds.UPGRADE_CHICKEN_SHELTER,
                )
            )
        }
        // Cow Shed: L3..L12 (+2 logical dairy capacity per tier, up to 24; reuses cow_shed_l2 visual)
        val cowCosts = listOf(1_600L, 2_500L, 3_800L, 5_400L, 7_500L, 10_000L, 13_200L, 17_000L, 21_500L, 27_000L)
        for (i in cowCosts.indices) {
            val toLevel = 3 + i
            add(
                BuildingUpgradeTier(
                    buildingId = BuildingIds.COW_SHED,
                    fromLevel = toLevel - 1,
                    toLevel = toLevel,
                    newBuildingType = "cow_shed_l2",
                    costTaka = cowCosts[i],
                    materials = listOf(
                        MaterialCost(ItemIds.MAT_BAMBOO, 6 + i * 2),
                        MaterialCost(ItemIds.MAT_BRICK, 8 + i * 3),
                        MaterialCost(ItemIds.MAT_TIN, 4 + i),
                    ),
                    newCapacity = (4 + (i + 1) * 2).coerceAtMost(LivestockBalance.MAX_LOGICAL_COW_CAPACITY),
                    ledgerItemId = ItemIds.UPGRADE_COW_SHED,
                )
            )
        }
        // Main House: L5..L12 (Grand Estate tiers; reuses duplex_house_l4 visual)
        val houseCosts = listOf(6_200L, 8_800L, 12_000L, 16_000L, 21_000L, 27_500L, 35_000L, 44_000L)
        for (i in houseCosts.indices) {
            val toLevel = 5 + i
            add(
                BuildingUpgradeTier(
                    buildingId = BuildingIds.MAIN_HOUSE,
                    fromLevel = toLevel - 1,
                    toLevel = toLevel,
                    newBuildingType = "duplex_house_l4",
                    costTaka = houseCosts[i],
                    materials = listOf(
                        MaterialCost(ItemIds.MAT_BAMBOO, 10 + i * 2),
                        MaterialCost(ItemIds.MAT_BRICK, 24 + i * 4),
                        MaterialCost(ItemIds.MAT_TIN, 5 + i),
                    ),
                    newCapacity = 0,
                    ledgerItemId = ItemIds.UPGRADE_MAIN_HOUSE,
                )
            )
        }
        // Bike Shed: L2..L10 (expanded garage / workshop tiers; reuses bike_shed visual)
        val bikeCosts = listOf(850L, 1_400L, 2_200L, 3_300L, 4_700L, 6_500L, 8_800L, 11_500L, 15_000L)
        for (i in bikeCosts.indices) {
            val toLevel = 2 + i
            add(
                BuildingUpgradeTier(
                    buildingId = BuildingIds.BIKE_SHED,
                    fromLevel = toLevel - 1,
                    toLevel = toLevel,
                    newBuildingType = "bike_shed",
                    costTaka = bikeCosts[i],
                    materials = listOf(
                        MaterialCost(ItemIds.MAT_BAMBOO, 4 + i),
                        MaterialCost(ItemIds.MAT_BRICK, 4 + i * 2),
                        MaterialCost(ItemIds.MAT_TIN, 3 + i),
                    ),
                    newCapacity = 0,
                    ledgerItemId = ItemIds.UPGRADE_BIKE_SHED,
                )
            )
        }
    }

    val missions: List<MissionDefinition> = listOf(
        MissionDefinition(MissionIds.FIRST_HARVEST, "mission_first_harvest_title", "mission_first_harvest_desc", 2, 150L, 1),
        MissionDefinition(MissionIds.BAZAR_TRADER, "mission_bazar_trader_title", "mission_bazar_trader_desc", 2, 180L, 2),
        MissionDefinition(MissionIds.STOCK_POND, "mission_stock_pond_title", "mission_stock_pond_desc", 1, 120L, 3),
        MissionDefinition(MissionIds.CATCH_FISH, "mission_catch_fish_title", "mission_catch_fish_desc", 1, 250L, 4),
        MissionDefinition(MissionIds.BUILD_COOP, "mission_build_coop_title", "mission_build_coop_desc", 1, 250L, 5),
        MissionDefinition(MissionIds.FIRST_FLOCK, "mission_first_flock_title", "mission_first_flock_desc", 2, 200L, 6),
        MissionDefinition(MissionIds.MORNING_EGGS, "mission_morning_eggs_title", "mission_morning_eggs_desc", 3, 250L, 7),
        MissionDefinition(MissionIds.BUILD_COW_SHED, "mission_build_cow_shed_title", "mission_build_cow_shed_desc", 1, 350L, 8),
        MissionDefinition(MissionIds.VILLAGE_DAIRY, "mission_village_dairy_title", "mission_village_dairy_desc", 2, 400L, 9),
        MissionDefinition(MissionIds.UPGRADE_HOUSE, "mission_upgrade_house_title", "mission_upgrade_house_desc", 1, 750L, 10),
        MissionDefinition(MissionIds.COOK_FIRST_MEAL, "mission_cook_first_meal_title", "mission_cook_first_meal_desc", 2, 220L, 11),
        MissionDefinition(MissionIds.SHARE_A_GIFT, "mission_share_a_gift_title", "mission_share_a_gift_desc", 2, 240L, 12),
        MissionDefinition(MissionIds.WARM_NEIGHBOR, "mission_warm_neighbor_title", "mission_warm_neighbor_desc", 2, 380L, 13),
        MissionDefinition(MissionIds.ROD_ANGLER, "mission_rod_angler_title", "mission_rod_angler_desc", 3, 260L, 14),
        MissionDefinition(MissionIds.HAAT_DAY_TRADER, "mission_haat_day_trader_title", "mission_haat_day_trader_desc", 1, 320L, 15),
    )

    fun animalFor(type: AnimalType): AnimalDefinition = animals.getValue(type)

    fun nextUpgrade(building: BuildingEntity): BuildingUpgradeTier? =
        upgradeTiers.firstOrNull {
            it.buildingId == building.buildingId && it.fromLevel == building.upgradeLevel
        }

    fun maxLevelFor(buildingId: String): Int =
        upgradeTiers.filter { it.buildingId == buildingId }.maxOfOrNull { it.toLevel } ?: 1

    fun capacityFor(building: BuildingEntity?): Int {
        if (building == null || building.constructionStatus != ConstructionStatus.BUILT) return 0
        val lvl = building.upgradeLevel
        return when (building.buildingId) {
            BuildingIds.CHICKEN_SHELTER -> when {
                lvl <= 0 -> 0
                else -> (lvl * 4).coerceAtMost(LivestockBalance.MAX_LOGICAL_CHICKEN_CAPACITY)
            }
            BuildingIds.COW_SHED -> when {
                lvl <= 0 -> 0
                else -> (lvl * 2).coerceAtMost(LivestockBalance.MAX_LOGICAL_COW_CAPACITY)
            }
            else -> 0
        }
    }

    fun allowedAnimalsForShelter(buildingId: String): List<AnimalType> = when (buildingId) {
        BuildingIds.CHICKEN_SHELTER -> listOf(AnimalType.CHICKEN, AnimalType.DUCK)
        BuildingIds.COW_SHED -> listOf(AnimalType.COW)
        else -> emptyList()
    }

    fun feedItemForShelter(buildingId: String): String? = when (buildingId) {
        BuildingIds.CHICKEN_SHELTER -> ItemIds.FEED_POULTRY
        BuildingIds.COW_SHED -> ItemIds.FEED_COW
        else -> null
    }
}

data class LivestockSyncResult(
    val updatedCount: Int,
    val newlyReadyCount: Int,
)

sealed interface LivestockActionResult {
    data class Success(
        val affectedCount: Int = 1,
        val produceQuantity: Int = 0,
        val remainingEnergy: Int = 0,
        val newBalance: Long = 0L,
        val completedMissionIds: List<String> = emptyList(),
    ) : LivestockActionResult

    data class InsufficientFunds(val available: Long, val required: Long) : LivestockActionResult
    data class InsufficientEnergy(val available: Int, val required: Int) : LivestockActionResult
    data class MissingFeed(val feedItemId: String) : LivestockActionResult
    data object AlreadyWellFed : LivestockActionResult
    data object AlreadyStocked : LivestockActionResult
    data object ShelterNotBuilt : LivestockActionResult
    data class ShelterFull(val capacity: Int) : LivestockActionResult
    data object NothingReady : LivestockActionResult
    data object InvalidState : LivestockActionResult
    data object NoActiveSave : LivestockActionResult
}

sealed interface BuildingActionResult {
    data class Success(
        val building: BuildingEntity,
        val isNewConstruction: Boolean,
        val newBalance: Long,
        val completedMissionIds: List<String> = emptyList(),
    ) : BuildingActionResult

    data class InsufficientFunds(val available: Long, val required: Long) : BuildingActionResult
    data class MissingMaterials(val itemId: String, val available: Int, val required: Int) : BuildingActionResult
    data object AlreadyMaxLevel : BuildingActionResult
    data object InvalidState : BuildingActionResult
    data object NoActiveSave : BuildingActionResult
}

sealed interface MissionClaimResult {
    data class Success(
        val missionId: String,
        val rewardTaka: Long,
        val newBalance: Long,
    ) : MissionClaimResult

    data object NotCompleted : MissionClaimResult
    data object AlreadyClaimed : MissionClaimResult
    data object NotFound : MissionClaimResult
    data object NoActiveSave : MissionClaimResult
}
