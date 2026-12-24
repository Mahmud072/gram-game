package com.example.domain

import com.example.data.db.WorkerEntity
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure domain engines for Phase 4 (Factory processing chains & cold storage),
 * Phase 5 (Cargo Van, Mini Tractor, Engine Trawler + Worker Automation),
 * and overflow-safe O(1) offline simulation.
 */

object FactoryIds {
    const val RICE_MILL = "rice_mill"
    const val OIL_PRESS = "oil_press"
    const val GUR_MILL = "gur_mill"
    const val BAKERY = "bakery"
    const val DAIRY_HOUSE = "dairy_house"
}

data class FactoryRecipeSpec(
    val recipeId: String,
    val factoryId: String,
    val titleKey: String,
    val inputItemId: String,
    val inputQty: Int,
    val outputItemId: String,
    val outputQty: Int,
    val rawValueTaka: Long,
    val processedValueTaka: Long,
    val durationMinutes: Double,
    val unlockLevel: Int,
    val fuelFeeTaka: Long,
    val requiredSectorId: String = DistrictSectorIds.UNION_GANJ,
    val supplyBuyCostTaka: Long = 0L,
    val waypointId: String = DistrictSectorIds.UNION_GANJ,
) {
    val profitMultiplier: Float
        get() = if (rawValueTaka <= 0L) 1f else processedValueTaka.toFloat() / rawValueTaka.toFloat()
}

object FactoryCatalog {
    const val MAX_STORAGE_CAPACITY = 250

    val recipes: List<FactoryRecipeSpec> = listOf(
        FactoryRecipeSpec(
            recipeId = "mill_rice",
            factoryId = FactoryIds.RICE_MILL,
            titleKey = "recipe_mill_rice",
            inputItemId = ItemIds.CROP_RICE,
            inputQty = 2,
            outputItemId = "prod_muri_pitha",
            outputQty = 2,
            rawValueTaka = 170L,
            processedValueTaka = 420L,
            durationMinutes = 35.0,
            unlockLevel = 11,
            fuelFeeTaka = 20L,
            requiredSectorId = DistrictSectorIds.UNION_GANJ,
            supplyBuyCostTaka = 0L,
            waypointId = DistrictSectorIds.UNION_GANJ,
        ),
        FactoryRecipeSpec(
            recipeId = "press_mustard_oil",
            factoryId = FactoryIds.OIL_PRESS,
            titleKey = "recipe_mustard_oil",
            inputItemId = ExpansionCropIds.MUSTARD,
            inputQty = 2,
            outputItemId = "prod_mustard_oil",
            outputQty = 1,
            rawValueTaka = 210L,
            processedValueTaka = 560L,
            durationMinutes = 40.0,
            unlockLevel = 12,
            fuelFeeTaka = 25L,
            requiredSectorId = DistrictSectorIds.UNION_GANJ,
            supplyBuyCostTaka = 40L,
            waypointId = DistrictSectorIds.UNION_GANJ,
        ),
        FactoryRecipeSpec(
            recipeId = "boil_sugarcane_gur",
            factoryId = FactoryIds.GUR_MILL,
            titleKey = "recipe_sugarcane_gur",
            inputItemId = ExpansionCropIds.SUGARCANE,
            inputQty = 2,
            outputItemId = "prod_khejur_gur",
            outputQty = 2,
            rawValueTaka = 370L,
            processedValueTaka = 920L,
            durationMinutes = 50.0,
            unlockLevel = 15,
            fuelFeeTaka = 35L,
            requiredSectorId = DistrictSectorIds.UNION_GANJ,
            supplyBuyCostTaka = 65L,
            waypointId = DistrictSectorIds.UNION_GANJ,
        ),
        FactoryRecipeSpec(
            recipeId = "craft_dairy_ghee",
            factoryId = FactoryIds.DAIRY_HOUSE,
            titleKey = "recipe_dairy_ghee",
            inputItemId = ItemIds.MILK_FRESH,
            inputQty = 2,
            outputItemId = "prod_pure_ghee",
            outputQty = 1,
            rawValueTaka = 140L,
            processedValueTaka = 510L,
            durationMinutes = 55.0,
            unlockLevel = 18,
            fuelFeeTaka = 30L,
            requiredSectorId = DistrictSectorIds.UNION_GANJ,
            supplyBuyCostTaka = 0L,
            waypointId = DistrictSectorIds.UNION_GANJ,
        ),
        FactoryRecipeSpec(
            recipeId = "bake_village_cake",
            factoryId = FactoryIds.BAKERY,
            titleKey = "recipe_bakery_cake",
            inputItemId = ItemIds.CROP_RICE,
            inputQty = 2,
            outputItemId = "prod_bakery_cake",
            outputQty = 2,
            rawValueTaka = 170L,
            processedValueTaka = 640L,
            durationMinutes = 45.0,
            unlockLevel = 22,
            fuelFeeTaka = 40L,
            requiredSectorId = DistrictSectorIds.RIVER_PORT_CHAR,
            supplyBuyCostTaka = 0L,
            waypointId = DistrictSectorIds.RIVER_PORT_CHAR,
        ),
    )

    fun find(recipeId: String): FactoryRecipeSpec? = recipes.firstOrNull { it.recipeId == recipeId }

    fun isJobReady(startedGameMinute: Double, durationMinutes: Double, currentGameMinute: Double): Boolean =
        currentGameMinute >= startedGameMinute + durationMinutes.coerceAtLeast(1.0)
}

object FleetVehicleIds {
    const val CARGO_VAN = "cargo_van"
    const val MINI_TRACTOR = "mini_tractor"
    const val ENGINE_TRAWLER = "engine_trawler"
}

data class FleetVehicleSpec(
    val vehicleId: String,
    val titleKey: String,
    val unlockLevel: Int,
    val purchaseCostTaka: Long,
    val baseCargoCapacity: Int,
    val baseSpeedMps: Float,
    val safeRecallX: Float,
    val safeRecallZ: Float,
    val isWatercraft: Boolean = false,
    val requiredSectorId: String = DistrictSectorIds.UNION_GANJ,
)

object FleetVehicleCatalog {
    val specs: List<FleetVehicleSpec> = listOf(
        FleetVehicleSpec(FleetVehicleIds.CARGO_VAN, "vehicle_cargo_van", 11, 18_000L, 40, 11.5f, 88f, -25f, false, DistrictSectorIds.UNION_GANJ),
        FleetVehicleSpec(FleetVehicleIds.MINI_TRACTOR, "vehicle_mini_tractor", 22, 42_000L, 28, 8.2f, -86f, 82f, false, DistrictSectorIds.RIVER_PORT_CHAR),
        FleetVehicleSpec(FleetVehicleIds.ENGINE_TRAWLER, "vehicle_engine_trawler", 22, 36_000L, 60, 10.0f, -76f, 102f, true, DistrictSectorIds.RIVER_PORT_CHAR),
    )

    fun find(id: String): FleetVehicleSpec? = specs.firstOrNull { it.vehicleId == id }

    fun capacityForLevel(spec: FleetVehicleSpec, upgradeLevel: Int): Int =
        spec.baseCargoCapacity + (upgradeLevel.coerceAtLeast(1) - 1) * 12

    fun upgradeCostTaka(spec: FleetVehicleSpec, currentLevel: Int): Long =
        InfiniteProgressionEngine.saturatingMultiply(
            spec.purchaseCostTaka / 2L,
            1.42.powSafe(currentLevel.coerceAtLeast(1) - 1),
        )

    private fun Double.powSafe(exp: Int): Double =
        Math.pow(this, exp.coerceIn(0, 20).toDouble())

    /**
     * Right-handed Y-up tractor/van/trawler screen-right basis matching golden joystick fix.
     * For yaw angle (radians): forward = (sin, cos), screen-right = (-cos, +sin).
     */
    fun movementVectorForJoystick(moveX: Float, moveY: Float, yawDegrees: Float): Pair<Float, Float> {
        val rad = Math.toRadians(yawDegrees.toDouble())
        val fwdX = kotlin.math.sin(rad).toFloat()
        val fwdZ = kotlin.math.cos(rad).toFloat()
        val rightX = -kotlin.math.cos(rad).toFloat()
        val rightZ = kotlin.math.sin(rad).toFloat()
        return Pair(
            rightX * moveX + fwdX * moveY,
            rightZ * moveX + fwdZ * moveY,
        )
    }

    /**
     * Number of soil sub-cells a mini tractor tills/prepares in one pass.
     */
    fun tractorBatchCells(upgradeLevel: Int): Int =
        (3 + (upgradeLevel.coerceAtLeast(1) - 1)).coerceIn(3, 6)
}

/**
 * Worker roster & O(1) capped offline automation report engine.
 */
data class WorkerAutomationReport(
    val elapsedHoursCapped: Int,
    val tasksCompleted: Int,
    val grossEarningsTaka: Long,
    val wagesPaidTaka: Long,
    val netProfitTaka: Long,
    val xpEarned: Long,
)

data class WorkerUnlockSpec(
    val workerId: String,
    val unlockLevel: Int,
    val requiredSectorId: String,
    val prerequisiteWorkerId: String? = null,
    val waypointId: String,
    val serialOrder: Int,
)

object WorkerCatalog {
    val specs: List<WorkerUnlockSpec> = listOf(
        WorkerUnlockSpec("w_farmer_rahim", 1, DistrictSectorIds.CORE_VILLAGE, null, WaypointIds.FARMLAND, 1),
        WorkerUnlockSpec("w_gardener_amina", 1, DistrictSectorIds.CORE_VILLAGE, "w_farmer_rahim", WaypointIds.FARMLAND, 2),
        WorkerUnlockSpec("w_livestock_salam", 6, DistrictSectorIds.CORE_VILLAGE, "w_gardener_amina", WaypointIds.COW_SHED, 3),
        WorkerUnlockSpec("w_miller_karim", 11, DistrictSectorIds.UNION_GANJ, "w_livestock_salam", WaypointIds.RICE_MILL, 4),
        WorkerUnlockSpec("w_delivery_babul", 22, DistrictSectorIds.RIVER_PORT_CHAR, "w_miller_karim", WaypointIds.RIVER_PORT_CHAR, 5),
    )

    private val byIdMap = specs.associateBy { it.workerId }

    fun find(workerId: String): WorkerUnlockSpec? = byIdMap[workerId]

    fun sortedRoster(workers: List<WorkerEntity>): List<WorkerEntity> =
        workers.sortedBy { byIdMap[it.workerId]?.serialOrder ?: Int.MAX_VALUE }
}

object WorkerAutomationEngine {
    const val MAX_OFFLINE_SIM_HOURS = 72 // strictly bounded — zero infinite loops!

    val defaultRoster: List<WorkerEntity> = listOf(
        WorkerEntity("w_farmer_rahim", "FARMER", "worker_rahim", 1, 180L, false, "WATER_CROPS", 0),
        WorkerEntity("w_gardener_amina", "GARDENER", "worker_amina", 1, 220L, false, "HARVEST_ORCHARD", 0),
        WorkerEntity("w_livestock_salam", "LIVESTOCK_HELPER", "worker_salam", 2, 260L, false, "FEED_ANIMALS", 0),
        WorkerEntity("w_miller_karim", "MILL_OPERATOR", "worker_karim", 2, 320L, false, "RUN_MILL", 0),
        WorkerEntity("w_delivery_babul", "DELIVERY_HELPER", "worker_babul", 3, 400L, false, "SELL_SURPLUS", 0),
    )

    /**
     * Pure O(1) batch calculation — runs in constant time even after weeks offline.
     */
    fun computeReport(
        hiredWorkers: List<WorkerEntity>,
        elapsedGameHours: Int,
        availableBalanceTaka: Long,
    ): WorkerAutomationReport {
        val active = hiredWorkers.filter { it.isHired }
        if (active.isEmpty() || elapsedGameHours <= 0) {
            return WorkerAutomationReport(0, 0, 0L, 0L, 0L, 0L)
        }
        val cappedHours = elapsedGameHours.coerceIn(1, MAX_OFFLINE_SIM_HOURS)
        val dayFactor = cappedHours / 24.0
        var gross = 0L
        var wagesDue = 0L
        var tasks = 0
        for (w in active) {
            val skillMult = 1.0 + (w.skillLevel.coerceAtLeast(1) - 1) * 0.25
            val workerGross = ((w.dailyWageTaka * 2.15) * skillMult * dayFactor).roundToInt().toLong()
            val workerWage = (w.dailyWageTaka * dayFactor).roundToInt().toLong()
            gross = InfiniteProgressionEngine.saturatingAdd(gross, workerGross)
            wagesDue = InfiniteProgressionEngine.saturatingAdd(wagesDue, workerWage)
            tasks += (cappedHours * w.skillLevel.coerceAtLeast(1) / 4).coerceAtLeast(1)
        }
        // Protect player from ever dropping into negative balance due to wages.
        val totalFunds = InfiniteProgressionEngine.saturatingAdd(availableBalanceTaka.coerceAtLeast(0L), gross)
        val wagesPaid = min(wagesDue, totalFunds)
        val net = gross - wagesPaid
        val xp = (tasks * 6L).coerceAtMost(5_000L)
        return WorkerAutomationReport(
            elapsedHoursCapped = cappedHours,
            tasksCompleted = tasks,
            grossEarningsTaka = gross,
            wagesPaidTaka = wagesPaid,
            netProfitTaka = net,
            xpEarned = xp,
        )
    }
}

/**
 * Canonical task IDs assigned directly onto `WorkerEntity.assignedTask` (zero Room schema bump).
 */
object WorkerTasks {
    const val WATER_CROPS = "WATER_CROPS"
    const val HARVEST_CROPS = "HARVEST_CROPS"
    const val HARVEST_ORCHARD = "HARVEST_ORCHARD"
    const val FEED_ANIMALS = "FEED_ANIMALS"
    const val COLLECT_PRODUCTS = "COLLECT_PRODUCTS"
    const val RUN_MILL = "RUN_MILL"
    const val SELL_SURPLUS = "SELL_SURPLUS"
    const val PAUSED = "PAUSED"

    val assignableTasks: List<String> = listOf(
        WATER_CROPS,
        HARVEST_CROPS,
        HARVEST_ORCHARD,
        FEED_ANIMALS,
        COLLECT_PRODUCTS,
        RUN_MILL,
        SELL_SURPLUS,
    )

    fun isValidAssignable(task: String): Boolean = task in assignableTasks

    fun defaultTaskForRole(role: String): String = when (role) {
        "FARMER" -> WATER_CROPS
        "GARDENER" -> HARVEST_ORCHARD
        "MILL_OPERATOR" -> RUN_MILL
        "LIVESTOCK_HELPER" -> FEED_ANIMALS
        "DELIVERY_HELPER" -> SELL_SURPLUS
        else -> WATER_CROPS
    }

    fun isPaused(assignedTask: String): Boolean = assignedTask == PAUSED

    fun modelPathForWorker(workerId: String): String = when (workerId) {
        "w_farmer_rahim" -> "models/characters/npc_farmer.glb"
        "w_gardener_amina" -> "models/characters/npc_villager_woman.glb"
        "w_miller_karim" -> "models/characters/npc_villager_elder.glb"
        "w_livestock_salam" -> "models/characters/npc_shopkeeper.glb"
        else -> "models/characters/npc_tea_keeper.glb"
    }
}

enum class WorkerSimPhase {
    HIDDEN,
    PAUSED_REST,
    PAUSED_UNPAID,
    IDLE,
    WALKING,
    WORKING,
    DELIVERING,
}

data class WorkerTaskTarget(
    val taskKey: String,
    val targetId: String,
    val x: Float,
    val z: Float,
    val labelArg: String = "",
    val requiresStorageDelivery: Boolean = false,
)

data class WorkerSyncEntry(
    val workerId: String,
    val role: String,
    val isHired: Boolean,
    val assignedTask: String,
    val isUnpaidPaused: Boolean = false,
    val skillLevel: Int = 1,
)

data class WorkerLiveStatus(
    val workerId: String,
    val phase: WorkerSimPhase,
    val taskKey: String,
    val targetId: String = "",
    val targetLabelArg: String = "",
    val posX: Float = 0f,
    val posZ: Float = 0f,
)

data class MorningWorkerReport(
    val newDay: Int = 0,
    val activeWorkers: Int = 0,
    val pausedWorkers: Int = 0,
    val unpaidPausedWorkers: Int = 0,
    val tasksCompleted: Int = 0,
    val itemsStored: Int = 0,
    val wagesPaidTaka: Long = 0L,
    val earningsTaka: Long = 0L,
    val alreadySettled: Boolean = false,
)

data class PlannedWageDecision(
    val workerId: String,
    val wageChargedTaka: Long,
    val shouldPauseUnpaid: Boolean,
    val shouldSkipPaused: Boolean,
)

data class MorningWagePlan(
    val decisions: List<PlannedWageDecision>,
    val totalWagesChargedTaka: Long,
    val activeCount: Int,
    val pausedCount: Int,
    val unpaidPausedCount: Int,
)

/**
 * Pure idempotent settlement planner for permanent hired workers across rest/day transitions:
 * - Only processes workers where `isHired && lastReportDay < newDay` (never double-charges).
 * - Skips `PAUSED` workers with zero wage.
 * - Never allows player balance to drop below 0; unpaid workers enter safe `PAUSED_UNPAID`
 *   state while retaining their permanent contract (`isHired == true`).
 */
object WorkerSettlementPlanner {
    fun planWages(
        workers: List<WorkerEntity>,
        newDay: Int,
        availableFundsAfterEarnings: Long,
    ): MorningWagePlan {
        var remaining = availableFundsAfterEarnings.coerceAtLeast(0L)
        var totalCharged = 0L
        var activeCount = 0
        var pausedCount = 0
        var unpaidCount = 0
        val decisions = mutableListOf<PlannedWageDecision>()

        for (w in workers) {
            if (!w.isHired || w.lastReportDay >= newDay) continue
            if (WorkerTasks.isPaused(w.assignedTask)) {
                pausedCount += 1
                decisions.add(
                    PlannedWageDecision(
                        workerId = w.workerId,
                        wageChargedTaka = 0L,
                        shouldPauseUnpaid = false,
                        shouldSkipPaused = true,
                    )
                )
                continue
            }
            val due = w.dailyWageTaka.coerceAtLeast(0L)
            if (remaining >= due) {
                remaining -= due
                totalCharged = InfiniteProgressionEngine.saturatingAdd(totalCharged, due)
                activeCount += 1
                decisions.add(
                    PlannedWageDecision(
                        workerId = w.workerId,
                        wageChargedTaka = due,
                        shouldPauseUnpaid = false,
                        shouldSkipPaused = false,
                    )
                )
            } else {
                unpaidCount += 1
                decisions.add(
                    PlannedWageDecision(
                        workerId = w.workerId,
                        wageChargedTaka = 0L,
                        shouldPauseUnpaid = true,
                        shouldSkipPaused = false,
                    )
                )
            }
        }
        return MorningWagePlan(
            decisions = decisions,
            totalWagesChargedTaka = totalCharged,
            activeCount = activeCount,
            pausedCount = pausedCount,
            unpaidPausedCount = unpaidCount,
        )
    }
}

