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
            inputItemId = ExpansionCropIds.CORN,
            inputQty = 2,
            outputItemId = "prod_muri_pitha",
            outputQty = 2,
            rawValueTaka = 170L,
            processedValueTaka = 420L,
            durationMinutes = 35.0,
            unlockLevel = 11,
            fuelFeeTaka = 20L,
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
        ),
        FactoryRecipeSpec(
            recipeId = "bake_village_cake",
            factoryId = FactoryIds.BAKERY,
            titleKey = "recipe_bakery_cake",
            inputItemId = ExpansionCropIds.CORN,
            inputQty = 2,
            outputItemId = "prod_bakery_cake",
            outputQty = 2,
            rawValueTaka = 170L,
            processedValueTaka = 640L,
            durationMinutes = 45.0,
            unlockLevel = 22,
            fuelFeeTaka = 40L,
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
)

object FleetVehicleCatalog {
    val specs: List<FleetVehicleSpec> = listOf(
        FleetVehicleSpec(FleetVehicleIds.CARGO_VAN, "vehicle_cargo_van", 11, 18_000L, 40, 11.5f, 12f, 18f, false),
        FleetVehicleSpec(FleetVehicleIds.MINI_TRACTOR, "vehicle_mini_tractor", 22, 42_000L, 28, 8.2f, -18f, 12f, false),
        FleetVehicleSpec(FleetVehicleIds.ENGINE_TRAWLER, "vehicle_engine_trawler", 22, 36_000L, 60, 10.0f, -165f, 65f, true),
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

object WorkerAutomationEngine {
    const val MAX_OFFLINE_SIM_HOURS = 72 // strictly bounded — zero infinite loops!

    val defaultRoster: List<WorkerEntity> = listOf(
        WorkerEntity("w_farmer_rahim", "FARMER", "worker_rahim", 1, 180L, false, "WATER_CROPS", 0),
        WorkerEntity("w_gardener_amina", "GARDENER", "worker_amina", 1, 220L, false, "HARVEST_ORCHARD", 0),
        WorkerEntity("w_miller_karim", "MILL_OPERATOR", "worker_karim", 2, 320L, false, "RUN_MILL", 0),
        WorkerEntity("w_livestock_salam", "LIVESTOCK_HELPER", "worker_salam", 2, 260L, false, "FEED_ANIMALS", 0),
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
