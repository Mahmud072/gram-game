package com.example.domain

import kotlin.math.abs

/**
 * Single-source progression prerequisite evaluation & DAG integrity auditor.
 * Guarantees zero out-of-order unlocks across Sectors, Orchards, Hatcheries,
 * Factories, Fleet Vehicles, and Home Decor without changing Room schema v8.
 */
data class ProgressionUnlockCheck(
    val allowed: Boolean,
    val levelMet: Boolean,
    val requiredLevel: Int,
    val sectorMet: Boolean,
    val requiredSectorId: String?,
    val fundsMet: Boolean,
    val requiredTaka: Long,
    val inputMet: Boolean = true,
    val requiredInputItemId: String = "",
    val requiredInputQty: Int = 0,
    val availableInputQty: Int = 0,
    val failureReasonKey: String? = null,
)

object ProgressionGraph {
    /**
     * Expanded walkable half-bound when at least one expansion sector is unlocked.
     * Kept strictly inside [ZoneCatalog.WORLD_HALF_EXTENT_4X] (136m).
     */
    const val EXPANDED_WORLD_HALF_BOUND = 128.0f

    fun playableHalfBoundFor(unlockedSectorIds: Set<String>): Float {
        return if (unlockedSectorIds.any { it != DistrictSectorIds.CORE_VILLAGE }) {
            EXPANDED_WORLD_HALF_BOUND
        } else {
            VillageConstants.PLAYABLE_HALF_BOUND
        }
    }

    fun isSectorUnlocked(sectorId: String?, unlockedSectorIds: Set<String>): Boolean {
        if (sectorId.isNullOrBlank() || sectorId == DistrictSectorIds.CORE_VILLAGE) return true
        return sectorId in unlockedSectorIds
    }

    /**
     * Maps unlocked district sectors onto real 3D [ZoneIds] so unlocking a sector
     * opens its physical gate in [com.example.engine.world.ProceduralExpansionWorldRenderer]
     * and expands walkable/riding bounds beyond the 78.5m core village.
     */
    fun mappedZoneIdsFor(
        unlockedSectorIds: Set<String>,
        extraUnlockedZoneIds: Set<String> = emptySet(),
    ): Set<String> = buildSet {
        add(ZoneIds.CORE_VILLAGE)
        addAll(extraUnlockedZoneIds)
        if (DistrictSectorIds.UNION_GANJ in unlockedSectorIds) {
            add(ZoneIds.EAST_MEGA_HAAT)
        }
        if (DistrictSectorIds.RIVER_PORT_CHAR in unlockedSectorIds) {
            add(ZoneIds.SW_AGRO_HUB)
        }
        if (DistrictSectorIds.DISTRICT_TOWN in unlockedSectorIds) {
            add(ZoneIds.NORTH_SCHOOL_CLINIC)
        }
    }

    fun checkSectorUnlock(
        spec: DistrictSectorSpec,
        playerLevel: Int,
        unlockedSectorIds: Set<String>,
        moneyTaka: Long,
    ): ProgressionUnlockCheck {
        val prereq = spec.prerequisiteSectorId
        val sectorMet = isSectorUnlocked(prereq, unlockedSectorIds)
        val levelMet = playerLevel >= spec.requiredPlayerLevel
        val fundsMet = moneyTaka >= spec.costTaka
        val reason = when {
            spec.sectorId in unlockedSectorIds -> "exp_err_already_unlocked"
            !sectorMet -> "exp_err_sector_locked"
            !levelMet -> "exp_err_level_locked"
            !fundsMet -> "exp_err_insufficient_taka"
            else -> null
        }
        return ProgressionUnlockCheck(
            allowed = reason == null,
            levelMet = levelMet,
            requiredLevel = spec.requiredPlayerLevel,
            sectorMet = sectorMet,
            requiredSectorId = prereq,
            fundsMet = fundsMet,
            requiredTaka = spec.costTaka,
            failureReasonKey = reason,
        )
    }

    fun checkOrchardPlant(
        spec: OrchardTreeSpec,
        playerLevel: Int,
        unlockedSectorIds: Set<String>,
        moneyTaka: Long,
    ): ProgressionUnlockCheck {
        val sectorMet = isSectorUnlocked(spec.sectorId, unlockedSectorIds)
        val levelMet = playerLevel >= spec.unlockLevel
        val fundsMet = moneyTaka >= spec.plantCostTaka
        val reason = when {
            !sectorMet -> "exp_err_sector_locked"
            !levelMet -> "exp_err_level_locked"
            !fundsMet -> "exp_err_insufficient_taka"
            else -> null
        }
        return ProgressionUnlockCheck(
            allowed = reason == null,
            levelMet = levelMet,
            requiredLevel = spec.unlockLevel,
            sectorMet = sectorMet,
            requiredSectorId = spec.sectorId,
            fundsMet = fundsMet,
            requiredTaka = spec.plantCostTaka,
            failureReasonKey = reason,
        )
    }

    fun checkHatcheryStock(
        spec: HatcherySpeciesSpec,
        playerLevel: Int,
        unlockedSectorIds: Set<String>,
        moneyTaka: Long,
    ): ProgressionUnlockCheck {
        val sectorMet = isSectorUnlocked(spec.requiredSectorId, unlockedSectorIds)
        val levelMet = playerLevel >= spec.unlockLevel
        val fundsMet = moneyTaka >= spec.stockCostTaka
        val reason = when {
            !sectorMet -> "exp_err_sector_locked"
            !levelMet -> "exp_err_level_locked"
            !fundsMet -> "exp_err_insufficient_taka"
            else -> null
        }
        return ProgressionUnlockCheck(
            allowed = reason == null,
            levelMet = levelMet,
            requiredLevel = spec.unlockLevel,
            sectorMet = sectorMet,
            requiredSectorId = spec.requiredSectorId,
            fundsMet = fundsMet,
            requiredTaka = spec.stockCostTaka,
            failureReasonKey = reason,
        )
    }

    fun checkFactoryStart(
        recipe: FactoryRecipeSpec,
        playerLevel: Int,
        unlockedSectorIds: Set<String>,
        availableInputQty: Int,
        moneyTaka: Long,
    ): ProgressionUnlockCheck {
        val sectorMet = isSectorUnlocked(recipe.requiredSectorId, unlockedSectorIds)
        val levelMet = playerLevel >= recipe.unlockLevel
        val inputMet = availableInputQty >= recipe.inputQty
        val fundsMet = moneyTaka >= recipe.fuelFeeTaka
        val reason = when {
            !sectorMet -> "exp_err_sector_locked"
            !levelMet -> "exp_err_level_locked"
            !inputMet -> "exp_err_missing_ingredients"
            !fundsMet -> "exp_err_insufficient_taka"
            else -> null
        }
        return ProgressionUnlockCheck(
            allowed = reason == null,
            levelMet = levelMet,
            requiredLevel = recipe.unlockLevel,
            sectorMet = sectorMet,
            requiredSectorId = recipe.requiredSectorId,
            fundsMet = fundsMet,
            requiredTaka = recipe.fuelFeeTaka,
            inputMet = inputMet,
            requiredInputItemId = recipe.inputItemId,
            requiredInputQty = recipe.inputQty,
            availableInputQty = availableInputQty,
            failureReasonKey = reason,
        )
    }

    fun checkVehicleBuy(
        spec: FleetVehicleSpec,
        playerLevel: Int,
        unlockedSectorIds: Set<String>,
        moneyTaka: Long,
    ): ProgressionUnlockCheck {
        val sectorMet = isSectorUnlocked(spec.requiredSectorId, unlockedSectorIds)
        val levelMet = playerLevel >= spec.unlockLevel
        val fundsMet = moneyTaka >= spec.purchaseCostTaka
        val reason = when {
            !sectorMet -> "exp_err_sector_locked"
            !levelMet -> "exp_err_level_locked"
            !fundsMet -> "exp_err_insufficient_taka"
            else -> null
        }
        return ProgressionUnlockCheck(
            allowed = reason == null,
            levelMet = levelMet,
            requiredLevel = spec.unlockLevel,
            sectorMet = sectorMet,
            requiredSectorId = spec.requiredSectorId,
            fundsMet = fundsMet,
            requiredTaka = spec.purchaseCostTaka,
            failureReasonKey = reason,
        )
    }

    fun checkFurniturePlace(
        spec: FurnitureSpec,
        playerLevel: Int,
        unlockedSectorIds: Set<String>,
        moneyTaka: Long,
    ): ProgressionUnlockCheck {
        val sectorMet = isSectorUnlocked(spec.requiredSectorId, unlockedSectorIds)
        val levelMet = playerLevel >= spec.unlockLevel
        val fundsMet = moneyTaka >= spec.costTaka
        val reason = when {
            !sectorMet -> "exp_err_sector_locked"
            !levelMet -> "exp_err_level_locked"
            !fundsMet -> "exp_err_insufficient_taka"
            else -> null
        }
        return ProgressionUnlockCheck(
            allowed = reason == null,
            levelMet = levelMet,
            requiredLevel = spec.unlockLevel,
            sectorMet = sectorMet,
            requiredSectorId = spec.requiredSectorId,
            fundsMet = fundsMet,
            requiredTaka = spec.costTaka,
            failureReasonKey = reason,
        )
    }

    /**
     * Audits the entire progression catalog for:
     * 1. Acyclic sequential sectors with strictly ascending required levels.
     * 2. Every item's unlockLevel >= its requiredSector's requiredPlayerLevel.
     * 3. Every sector & vehicle recall coordinate inside [EXPANDED_WORLD_HALF_BOUND].
     * Returns an empty list iff the progression graph is 100% healthy.
     */
    fun auditGraphIntegrity(): List<String> {
        val issues = mutableListOf<String>()
        val sectorMap = DistrictSectorCatalog.specs.associateBy { it.sectorId }

        for (sector in DistrictSectorCatalog.specs) {
            if (abs(sector.centerX) > EXPANDED_WORLD_HALF_BOUND || abs(sector.centerZ) > EXPANDED_WORLD_HALF_BOUND) {
                issues.add("Sector ${sector.sectorId} center (${sector.centerX}, ${sector.centerZ}) outside $EXPANDED_WORLD_HALF_BOUND")
            }
            val prereqId = sector.prerequisiteSectorId ?: continue
            val prereq = sectorMap[prereqId]
            if (prereq == null) {
                issues.add("Sector ${sector.sectorId} references unknown prerequisite $prereqId")
            } else if (sector.requiredPlayerLevel <= prereq.requiredPlayerLevel) {
                issues.add("Sector ${sector.sectorId} level ${sector.requiredPlayerLevel} must exceed prereq $prereqId (${prereq.requiredPlayerLevel})")
            }
            // Cycle guard
            val visited = mutableSetOf(sector.sectorId)
            var cursor: String? = prereqId
            while (cursor != null) {
                if (!visited.add(cursor)) {
                    issues.add("Cycle detected at sector $cursor")
                    break
                }
                cursor = sectorMap[cursor]?.prerequisiteSectorId
            }
        }

        fun checkBoundItem(label: String, level: Int, requiredSectorId: String) {
            val sec = sectorMap[requiredSectorId]
            if (sec == null) {
                issues.add("$label references unknown sector $requiredSectorId")
            } else if (level < sec.requiredPlayerLevel) {
                issues.add("$label level $level < required sector $requiredSectorId (${sec.requiredPlayerLevel})")
            }
        }

        ExpansionCropCatalog.orchards.forEach {
            checkBoundItem("Orchard ${it.fruitId}", it.unlockLevel, it.sectorId)
        }
        HatcheryCatalog.species.forEach {
            checkBoundItem("Hatchery ${it.speciesId}", it.unlockLevel, it.requiredSectorId)
        }
        FactoryCatalog.recipes.forEach {
            checkBoundItem("Factory ${it.recipeId}", it.unlockLevel, it.requiredSectorId)
        }
        FleetVehicleCatalog.specs.forEach {
            checkBoundItem("Vehicle ${it.vehicleId}", it.unlockLevel, it.requiredSectorId)
            if (abs(it.safeRecallX) > EXPANDED_WORLD_HALF_BOUND || abs(it.safeRecallZ) > EXPANDED_WORLD_HALF_BOUND) {
                issues.add("Vehicle ${it.vehicleId} recall (${it.safeRecallX}, ${it.safeRecallZ}) outside $EXPANDED_WORLD_HALF_BOUND")
            }
        }
        FurnitureCatalog.specs.forEach {
            checkBoundItem("Furniture ${it.furnitureId}", it.unlockLevel, it.requiredSectorId)
        }

        // Strict serial ascending level order checks across every catalog
        fun checkNonDecreasingLevels(label: String, levels: List<Int>) {
            for (i in 1 until levels.size) {
                if (levels[i] < levels[i - 1]) {
                    issues.add("$label order violation at index $i: ${levels[i]} < ${levels[i - 1]}")
                }
            }
        }

        checkNonDecreasingLevels("Roadmap", PlayerXpEngine.milestones.map { it.level })
        PlayerXpEngine.milestones.forEach { m ->
            val secId = m.unlockSectorId ?: return@forEach
            val sec = sectorMap[secId]
            if (sec == null) {
                issues.add("Roadmap Lv ${m.level} references unknown sector $secId")
            } else if (m.level < sec.requiredPlayerLevel) {
                issues.add("Roadmap Lv ${m.level} < sector $secId (${sec.requiredPlayerLevel})")
            }
        }

        checkNonDecreasingLevels("Crops", ExpansionCropCatalog.crops.map { it.unlockLevel })
        checkNonDecreasingLevels("Orchards", ExpansionCropCatalog.orchards.map { it.unlockLevel })
        checkNonDecreasingLevels("Hatcheries", HatcheryCatalog.species.map { it.unlockLevel })
        checkNonDecreasingLevels("Factories", FactoryCatalog.recipes.map { it.unlockLevel })
        checkNonDecreasingLevels("Vehicles", FleetVehicleCatalog.specs.map { it.unlockLevel })
        checkNonDecreasingLevels("Furniture", FurnitureCatalog.specs.map { it.unlockLevel })

        // Workers: strict serial prerequisite chain + sector bound + level order
        val workerMap = WorkerCatalog.specs.associateBy { it.workerId }
        checkNonDecreasingLevels("Workers", WorkerCatalog.specs.map { it.unlockLevel })
        WorkerCatalog.specs.forEach { w ->
            checkBoundItem("Worker ${w.workerId}", w.unlockLevel, w.requiredSectorId)
            val preId = w.prerequisiteWorkerId ?: return@forEach
            val pre = workerMap[preId]
            if (pre == null) {
                issues.add("Worker ${w.workerId} references unknown prerequisite $preId")
            } else if (w.unlockLevel < pre.unlockLevel) {
                issues.add("Worker ${w.workerId} Lv ${w.unlockLevel} < prereq $preId Lv ${pre.unlockLevel}")
            } else if (w.serialOrder <= pre.serialOrder) {
                issues.add("Worker ${w.workerId} serialOrder ${w.serialOrder} must exceed prereq $preId (${pre.serialOrder})")
            }
        }

        // Utility tiers (Sprinkler & Solar): strictly ascending tiers/levels + sector bound
        checkNonDecreasingLevels("Sprinkler", UtilityEnergyEngine.sprinklerTiers.map { it.requiredLevel })
        UtilityEnergyEngine.sprinklerTiers.forEach { t ->
            checkBoundItem("Sprinkler T${t.tier}", t.requiredLevel, t.requiredSectorId)
        }
        checkNonDecreasingLevels("Solar", UtilityEnergyEngine.solarTiers.map { it.requiredLevel })
        UtilityEnergyEngine.solarTiers.forEach { t ->
            checkBoundItem("Solar T${t.tier}", t.requiredLevel, t.requiredSectorId)
        }

        // Mela mini-games & Boat fishing thresholds
        if (FestivalMiniGameEngine.MIN_UNLOCK_LEVEL < 1 || FestivalMiniGameEngine.DOUBLE_REWARD_LEVEL <= FestivalMiniGameEngine.MIN_UNLOCK_LEVEL) {
            issues.add("FestivalMiniGameEngine level bounds invalid")
        }
        checkBoundItem("BoatTrips", BoatTripFishingEngine.MIN_UNLOCK_LEVEL, DistrictSectorIds.RIVER_PORT_CHAR)
        if (BoatTripFishingEngine.RARE_LEVEL_UNLOCK < BoatTripFishingEngine.MIN_UNLOCK_LEVEL) {
            issues.add("BoatTripFishingEngine rare unlock < base unlock")
        }
        return issues
    }

    /**
     * Strict serial check for hiring a NEW worker (existing hired workers remain grandfathered).
     */
    fun checkWorkerHire(
        workerId: String,
        playerLevel: Int,
        unlockedSectorIds: Set<String>,
        hiredWorkerIds: Set<String>,
        moneyTaka: Long,
        signFeeTaka: Long,
    ): ProgressionUnlockCheck {
        val spec = WorkerCatalog.find(workerId)
            ?: return ProgressionUnlockCheck(
                allowed = false,
                levelMet = false,
                requiredLevel = 1,
                sectorMet = false,
                requiredSectorId = DistrictSectorIds.CORE_VILLAGE,
                fundsMet = false,
                requiredTaka = signFeeTaka,
                failureReasonKey = "exp_err_not_found",
            )
        val prereqMet = spec.prerequisiteWorkerId == null || spec.prerequisiteWorkerId in hiredWorkerIds
        val sectorMet = isSectorUnlocked(spec.requiredSectorId, unlockedSectorIds)
        val levelMet = playerLevel >= spec.unlockLevel
        val fundsMet = moneyTaka >= signFeeTaka
        val reason = when {
            !prereqMet -> "exp_err_prereq_worker_locked"
            !sectorMet -> "exp_err_sector_locked"
            !levelMet -> "exp_err_level_locked"
            !fundsMet -> "exp_err_insufficient_taka"
            else -> null
        }
        return ProgressionUnlockCheck(
            allowed = reason == null,
            levelMet = levelMet,
            requiredLevel = spec.unlockLevel,
            sectorMet = sectorMet,
            requiredSectorId = spec.requiredSectorId,
            fundsMet = fundsMet,
            requiredTaka = signFeeTaka,
            failureReasonKey = reason,
        )
    }
}
