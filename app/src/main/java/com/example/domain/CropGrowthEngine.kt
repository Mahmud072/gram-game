package com.example.domain

import com.example.data.db.CropPlotEntity
import kotlin.math.abs

enum class PlotQuickAction {
    TILL,
    PLANT,
    WATER,
    HARVEST,
    INSPECT,
}

data class PlotEvaluation(
    val plot: CropPlotEntity,
    val shouldPersist: Boolean,
    val becameWateredByRain: Boolean,
    val becameReady: Boolean,
)

/**
 * Pure deterministic evaluator advancing crop plot moisture and watered growth time.
 * Crops grow strictly while soil is moist (or during rain), pause cleanly when dry (never rot),
 * and accelerate by 1.35x when fertilized.
 */
object CropGrowthEngine {
    private const val MIN_PROGRESS_PERSIST_DELTA = 1.0

    fun evaluatePlot(
        plot: CropPlotEntity,
        nowGameMinute: Double,
        isRaining: Boolean,
        seasonSpeedMultiplier: Double = 1.0,
    ): PlotEvaluation {
        val safeNow = if (nowGameMinute.isFinite() && nowGameMinute >= 0.0) nowGameMinute else 0.0
        val hasSoilWork = plot.soilPrepared || plot.cropType != null || (plot.tilledMask and SubCellFarmingEngine.FULL_MASK) != 0
        val evalFrom = when {
            plot.lastEvaluatedGameMinute > 0.0 -> plot.lastEvaluatedGameMinute.coerceAtMost(safeNow)
            plot.cropType != null && plot.plantedAtGameMinute > 0.0 -> plot.plantedAtGameMinute.coerceAtMost(safeNow)
            else -> safeNow
        }
        val dt = (safeNow - evalFrom).coerceAtLeast(0.0)

        val priorWaterUntil = plot.wateredUntilGameMinute
        var newWaterUntil = priorWaterUntil
        var becameWateredByRain = false
        if (isRaining && hasSoilWork) {
            val targetUntil = safeNow + FarmingBalance.WATER_DURATION_MINUTES
            if (!plot.isWatered && safeNow >= priorWaterUntil) {
                becameWateredByRain = true
            }
            if (targetUntil > newWaterUntil) {
                newWaterUntil = targetUntil
            }
        }

        val nowWatered = hasSoilWork && safeNow < newWaterUntil
        var newProgress = plot.growthProgressMinutes
        var newStage = plot.growthStage
        var newReady = plot.isReadyToHarvest

        val crop = plot.cropType
        if (crop != null && !plot.isReadyToHarvest) {
            val def = GameCatalog.cropFor(crop)
            val wateredEnd = minOf(safeNow, priorWaterUntil)
            val wateredSpan = if (dt > 0.0) (wateredEnd - evalFrom).coerceAtLeast(0.0) else 0.0
            val safeSeason = if (seasonSpeedMultiplier.isFinite() && seasonSpeedMultiplier > 0.0) seasonSpeedMultiplier else 1.0
            val speed = (if (plot.isFertilized) FarmingBalance.FERTILIZER_SPEED_MULTIPLIER else 1.0) * safeSeason
            newProgress = (plot.growthProgressMinutes + wateredSpan * speed).coerceIn(0.0, def.growthMinutesBase)
            val ratio = if (def.growthMinutesBase > 0.0) (newProgress / def.growthMinutesBase).coerceIn(0.0, 1.0) else 1.0
            newReady = newProgress >= def.growthMinutesBase - 1e-4
            newStage = when {
                newReady -> 3
                ratio >= 0.66 -> 2
                ratio >= 0.30 -> 1
                else -> 0
            }
        } else if (crop == null) {
            newProgress = 0.0
            newStage = 0
            newReady = false
        }

        val newWateredMask = when {
            !nowWatered -> 0
            becameWateredByRain -> {
                val baseWork = SubCellFarmingEngine.effectiveTilledMask(plot) or SubCellFarmingEngine.effectivePlantedMask(plot)
                if (baseWork != 0) baseWork else SubCellFarmingEngine.FULL_MASK
            }
            else -> SubCellFarmingEngine.effectiveWateredMask(plot)
        }

        val stateChanged =
            nowWatered != plot.isWatered ||
                newWateredMask != plot.wateredMask ||
                newStage != plot.growthStage ||
                newReady != plot.isReadyToHarvest ||
                abs(newWaterUntil - plot.wateredUntilGameMinute) >= 15.0 ||
                abs(newProgress - plot.growthProgressMinutes) >= MIN_PROGRESS_PERSIST_DELTA ||
                (hasSoilWork && plot.lastEvaluatedGameMinute <= 0.0 && safeNow > 0.0)

        val updated = if (stateChanged) {
            plot.copy(
                growthProgressMinutes = newProgress,
                wateredUntilGameMinute = newWaterUntil,
                lastEvaluatedGameMinute = safeNow,
                isWatered = nowWatered,
                wateredMask = newWateredMask,
                growthStage = newStage,
                isReadyToHarvest = newReady,
            )
        } else {
            plot
        }

        return PlotEvaluation(
            plot = updated,
            shouldPersist = stateChanged,
            becameWateredByRain = becameWateredByRain,
            becameReady = !plot.isReadyToHarvest && newReady,
        )
    }

    fun growthFraction(plot: CropPlotEntity): Float {
        val crop = plot.cropType ?: return 0f
        if (plot.isReadyToHarvest) return 1f
        val base = GameCatalog.cropFor(crop).growthMinutesBase
        if (base <= 0.0) return 1f
        return (plot.growthProgressMinutes / base).toFloat().coerceIn(0f, 1f)
    }

    fun remainingEffectiveMinutes(
        plot: CropPlotEntity,
        seasonSpeedMultiplier: Double = 1.0,
    ): Double {
        val crop = plot.cropType ?: return 0.0
        if (plot.isReadyToHarvest) return 0.0
        val base = GameCatalog.cropFor(crop).growthMinutesBase
        val rawLeft = (base - plot.growthProgressMinutes).coerceAtLeast(0.0)
        val safeSeason = if (seasonSpeedMultiplier.isFinite() && seasonSpeedMultiplier > 0.0) seasonSpeedMultiplier else 1.0
        val speed = (if (plot.isFertilized) FarmingBalance.FERTILIZER_SPEED_MULTIPLIER else 1.0) * safeSeason
        return rawLeft / speed
    }

    fun nextQuickAction(plot: CropPlotEntity): PlotQuickAction = when {
        !plot.soilPrepared && plot.cropType == null -> PlotQuickAction.TILL
        plot.soilPrepared && plot.cropType == null -> PlotQuickAction.PLANT
        plot.isReadyToHarvest -> PlotQuickAction.HARVEST
        !plot.isWatered -> PlotQuickAction.WATER
        else -> PlotQuickAction.INSPECT
    }
}
