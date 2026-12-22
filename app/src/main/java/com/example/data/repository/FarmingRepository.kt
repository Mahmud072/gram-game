package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.db.AmarGramDatabase
import com.example.data.db.CropPlotEntity
import com.example.data.db.CropType
import com.example.data.db.InventoryEntity
import com.example.domain.BulkPlotActionResult
import com.example.domain.BulkStopReason
import com.example.domain.CropGrowthEngine
import com.example.domain.FarmActionResult
import com.example.domain.FarmingBalance
import com.example.domain.GameCatalog
import com.example.domain.GrowthSyncResult
import com.example.domain.ItemIds
import com.example.domain.MissionIds
import com.example.domain.SeasonCalendar
import com.example.domain.SubCellAction
import com.example.domain.SubCellFarmingEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Atomic Room transactions for the 8 interactive farmland plots and growth evaluation.
 * Keeps all energy, seed, fertilizer, and harvest inventory mutations strictly consistent.
 */
class FarmingRepository(
    private val database: AmarGramDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val playerDao = database.playerDao()
    private val worldDao = database.worldDao()
    private val inventoryDao = database.inventoryDao()
    private val cropPlotDao = database.cropPlotDao()

    suspend fun syncCropGrowth(nowGameMinute: Double, isRaining: Boolean): GrowthSyncResult =
        withContext(ioDispatcher) {
            database.withTransaction {
                val world = worldDao.getWorld() ?: return@withTransaction GrowthSyncResult(0, 0, 0)
                if (!world.hasActiveSave) return@withTransaction GrowthSyncResult(0, 0, 0)
                val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)
                evaluateAndPersistAllLocked(safeNow, isRaining, world.currentDay)
            }
        }

    internal suspend fun evaluateAndPersistAllLocked(
        nowGameMinute: Double,
        isRaining: Boolean,
        currentDay: Int = 1,
    ): GrowthSyncResult {
        val plots = cropPlotDao.getPlots()
        val toPersist = mutableListOf<CropPlotEntity>()
        var newlyRainWatered = 0
        var newlyReady = 0
        for (plot in plots) {
            val eval = CropGrowthEngine.evaluatePlot(
                plot = plot,
                nowGameMinute = nowGameMinute,
                isRaining = isRaining,
                seasonSpeedMultiplier = seasonMultiplier(currentDay, plot.cropType),
            )
            if (eval.shouldPersist) toPersist.add(eval.plot)
            if (eval.becameWateredByRain) newlyRainWatered += 1
            if (eval.becameReady) newlyReady += 1
        }
        if (toPersist.isNotEmpty()) {
            cropPlotDao.upsertAll(toPersist)
        }
        return GrowthSyncResult(toPersist.size, newlyRainWatered, newlyReady)
    }

    private fun seasonMultiplier(currentDay: Int, cropType: CropType?): Double {
        if (cropType == null) return 1.0
        return SeasonCalendar.cropGrowthMultiplier(SeasonCalendar.seasonForDay(currentDay), cropType)
    }

    suspend fun tillPlot(plotId: Int, nowGameMinute: Double, isRaining: Boolean): FarmActionResult =
        withContext(ioDispatcher) {
            database.withTransaction {
                val player = playerDao.getPlayer() ?: return@withTransaction FarmActionResult.NoActiveSave
                val world = worldDao.getWorld() ?: return@withTransaction FarmActionResult.NoActiveSave
                if (!world.hasActiveSave) return@withTransaction FarmActionResult.NoActiveSave
                val rawPlot = cropPlotDao.getPlot(plotId) ?: return@withTransaction FarmActionResult.InvalidState
                if (rawPlot.soilPrepared || rawPlot.cropType != null) {
                    return@withTransaction FarmActionResult.InvalidState
                }

                val hasSteelHoe = (inventoryDao.getItem(ItemIds.TOOL_STEEL_HOE)?.quantity ?: 0) > 0
                val cost = FarmingBalance.tillEnergyCost(hasSteelHoe)
                if (player.energyCondition < cost) {
                    return@withTransaction FarmActionResult.InsufficientEnergy(player.energyCondition, cost)
                }

                val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)
                val waterUntil = if (isRaining) safeNow + FarmingBalance.WATER_DURATION_MINUTES else 0.0
                val updated = rawPlot.copy(
                    soilPrepared = true,
                    isWatered = isRaining,
                    isFertilized = false,
                    cropType = null,
                    growthStage = 0,
                    isReadyToHarvest = false,
                    growthProgressMinutes = 0.0,
                    wateredUntilGameMinute = waterUntil,
                    lastEvaluatedGameMinute = safeNow,
                    tilledMask = SubCellFarmingEngine.FULL_MASK,
                    ridgedMask = 0,
                    plantedMask = 0,
                    wateredMask = if (isRaining) SubCellFarmingEngine.FULL_MASK else 0,
                    fertilizedMask = 0,
                )
                val newEnergy = (player.energyCondition - cost).coerceAtLeast(0)
                playerDao.updateEnergy(newEnergy)
                cropPlotDao.upsert(updated)
                FarmActionResult.Success(updated, newEnergy)
            }
        }

    suspend fun plantCrop(
        plotId: Int,
        cropType: CropType,
        nowGameMinute: Double,
        isRaining: Boolean,
    ): FarmActionResult = withContext(ioDispatcher) {
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction FarmActionResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction FarmActionResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction FarmActionResult.NoActiveSave
            val rawPlot = cropPlotDao.getPlot(plotId) ?: return@withTransaction FarmActionResult.InvalidState
            val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)
            val plot = CropGrowthEngine.evaluatePlot(rawPlot, safeNow, isRaining).plot
            if (!plot.soilPrepared || plot.cropType != null) {
                return@withTransaction FarmActionResult.InvalidState
            }

            val def = GameCatalog.cropFor(cropType)
            val seedRow = inventoryDao.getItem(def.seedItemId)
            if (seedRow == null || seedRow.quantity < 1) {
                return@withTransaction FarmActionResult.MissingItem(def.seedItemId)
            }
            val cost = FarmingBalance.ENERGY_PLANT
            if (player.energyCondition < cost) {
                return@withTransaction FarmActionResult.InsufficientEnergy(player.energyCondition, cost)
            }

            consumeOneLocked(seedRow)
            val waterUntil = if (isRaining) {
                maxOf(plot.wateredUntilGameMinute, safeNow + FarmingBalance.WATER_DURATION_MINUTES)
            } else {
                plot.wateredUntilGameMinute
            }
            val updated = plot.copy(
                cropType = cropType,
                plantedAtGameMinute = safeNow,
                growthStage = 0,
                growthProgressMinutes = 0.0,
                isReadyToHarvest = false,
                wateredUntilGameMinute = waterUntil,
                isWatered = safeNow < waterUntil,
                lastEvaluatedGameMinute = safeNow,
                tilledMask = SubCellFarmingEngine.FULL_MASK,
                plantedMask = SubCellFarmingEngine.FULL_MASK,
                wateredMask = if (safeNow < waterUntil) SubCellFarmingEngine.FULL_MASK else 0,
            )
            val newEnergy = (player.energyCondition - cost).coerceAtLeast(0)
            playerDao.updateEnergy(newEnergy)
            cropPlotDao.upsert(updated)
            FarmActionResult.Success(updated, newEnergy)
        }
    }

    suspend fun waterPlot(plotId: Int, nowGameMinute: Double): FarmActionResult =
        withContext(ioDispatcher) {
            database.withTransaction {
                val player = playerDao.getPlayer() ?: return@withTransaction FarmActionResult.NoActiveSave
                val world = worldDao.getWorld() ?: return@withTransaction FarmActionResult.NoActiveSave
                if (!world.hasActiveSave) return@withTransaction FarmActionResult.NoActiveSave
                val rawPlot = cropPlotDao.getPlot(plotId) ?: return@withTransaction FarmActionResult.InvalidState
                if (!rawPlot.soilPrepared && rawPlot.cropType == null) {
                    return@withTransaction FarmActionResult.InvalidState
                }

                val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)
                val evaluated = CropGrowthEngine.evaluatePlot(
                    plot = rawPlot,
                    nowGameMinute = safeNow,
                    isRaining = false,
                    seasonSpeedMultiplier = seasonMultiplier(world.currentDay, rawPlot.cropType),
                ).plot
                if (evaluated.isWatered) {
                    return@withTransaction FarmActionResult.InvalidState
                }

                val hasLargeCan = (inventoryDao.getItem(ItemIds.TOOL_LARGE_WATERING_CAN)?.quantity ?: 0) > 0
                val cost = FarmingBalance.waterEnergyCost(hasLargeCan)
                if (player.energyCondition < cost) {
                    return@withTransaction FarmActionResult.InsufficientEnergy(player.energyCondition, cost)
                }

                val updated = evaluated.copy(
                    isWatered = true,
                    wateredUntilGameMinute = safeNow + FarmingBalance.WATER_DURATION_MINUTES,
                    lastEvaluatedGameMinute = safeNow,
                    wateredMask = SubCellFarmingEngine.FULL_MASK,
                )
                val newEnergy = (player.energyCondition - cost).coerceAtLeast(0)
                playerDao.updateEnergy(newEnergy)
                cropPlotDao.upsert(updated)
                FarmActionResult.Success(updated, newEnergy)
            }
        }

    suspend fun fertilizePlot(
        plotId: Int,
        nowGameMinute: Double,
        isRaining: Boolean,
    ): FarmActionResult = withContext(ioDispatcher) {
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction FarmActionResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction FarmActionResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction FarmActionResult.NoActiveSave
            val rawPlot = cropPlotDao.getPlot(plotId) ?: return@withTransaction FarmActionResult.InvalidState
            if ((!rawPlot.soilPrepared && rawPlot.cropType == null) || rawPlot.isFertilized) {
                return@withTransaction FarmActionResult.InvalidState
            }

            val fertRow = inventoryDao.getItem(ItemIds.FERTILIZER_COMPOST)
            if (fertRow == null || fertRow.quantity < 1) {
                return@withTransaction FarmActionResult.MissingItem(ItemIds.FERTILIZER_COMPOST)
            }
            val cost = FarmingBalance.ENERGY_FERTILIZE
            if (player.energyCondition < cost) {
                return@withTransaction FarmActionResult.InsufficientEnergy(player.energyCondition, cost)
            }

            val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)
            val evaluated = CropGrowthEngine.evaluatePlot(
                plot = rawPlot,
                nowGameMinute = safeNow,
                isRaining = isRaining,
                seasonSpeedMultiplier = seasonMultiplier(world.currentDay, rawPlot.cropType),
            ).plot
            if (evaluated.isReadyToHarvest) {
                return@withTransaction FarmActionResult.InvalidState
            }

            consumeOneLocked(fertRow)
            val updated = evaluated.copy(
                isFertilized = true,
                lastEvaluatedGameMinute = safeNow,
                fertilizedMask = SubCellFarmingEngine.FULL_MASK,
            )
            val newEnergy = (player.energyCondition - cost).coerceAtLeast(0)
            playerDao.updateEnergy(newEnergy)
            cropPlotDao.upsert(updated)
            FarmActionResult.Success(updated, newEnergy)
        }
    }

    suspend fun harvestPlot(
        plotId: Int,
        nowGameMinute: Double,
        isRaining: Boolean,
    ): FarmActionResult = withContext(ioDispatcher) {
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction FarmActionResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction FarmActionResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction FarmActionResult.NoActiveSave
            val rawPlot = cropPlotDao.getPlot(plotId) ?: return@withTransaction FarmActionResult.InvalidState
            val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)
            val evaluated = CropGrowthEngine.evaluatePlot(
                plot = rawPlot,
                nowGameMinute = safeNow,
                isRaining = isRaining,
                seasonSpeedMultiplier = seasonMultiplier(world.currentDay, rawPlot.cropType),
            ).plot
            val crop = evaluated.cropType
            if (crop == null || !evaluated.isReadyToHarvest) {
                return@withTransaction FarmActionResult.InvalidState
            }

            val cost = FarmingBalance.ENERGY_HARVEST
            if (player.energyCondition < cost) {
                return@withTransaction FarmActionResult.InsufficientEnergy(player.energyCondition, cost)
            }

            val def = GameCatalog.cropFor(crop)
            val cropItemDef = GameCatalog.findItem(def.cropItemId)
                ?: return@withTransaction FarmActionResult.InvalidState
            val ridgeBonus = crop == CropType.POTATO &&
                (evaluated.ridgedMask and SubCellFarmingEngine.FULL_MASK) == SubCellFarmingEngine.FULL_MASK
            val baseYieldQty = def.baseYield +
                (if (evaluated.isFertilized) def.fertilizedBonusYield else 0) +
                (if (ridgeBonus) FarmingBalance.POTATO_RIDGE_BONUS_YIELD else 0)
            val hasSwAgro = database.zoneUnlockDao()
                .getZone(com.example.domain.ZoneIds.SW_AGRO_HUB)?.isUnlocked == true
            val yieldQty = if (hasSwAgro) {
                com.example.domain.InfiniteProgressionEngine.applyYieldMultiplier(
                    baseYieldQty,
                    com.example.engine.world.SwAgroHubLayout.AGRO_HARVEST_MULTIPLIER,
                )
            } else {
                baseYieldQty
            }

            val existing = inventoryDao.getItem(cropItemDef.itemId)
            val newQty = (existing?.quantity ?: 0) + yieldQty
            inventoryDao.upsert(
                InventoryEntity(
                    itemId = cropItemDef.itemId,
                    itemNameKey = cropItemDef.nameKey,
                    quantity = newQty,
                    category = cropItemDef.category,
                    unitSellPrice = cropItemDef.sellPrice,
                )
            )

            val cleared = evaluated.copy(
                cropType = null,
                plantedAtGameMinute = 0.0,
                growthStage = 0,
                soilPrepared = false,
                isWatered = false,
                isFertilized = false,
                isReadyToHarvest = false,
                growthProgressMinutes = 0.0,
                wateredUntilGameMinute = 0.0,
                lastEvaluatedGameMinute = safeNow,
                tilledMask = 0,
                ridgedMask = 0,
                plantedMask = 0,
                wateredMask = 0,
                fertilizedMask = 0,
            )
            val newEnergy = (player.energyCondition - cost).coerceAtLeast(0)
            playerDao.updateEnergy(newEnergy)
            cropPlotDao.upsert(cleared)
            val completed = listOfNotNull(
                MissionTracker.incrementMissionLocked(database.missionDao(), MissionIds.FIRST_HARVEST, 1)
            )
            FarmActionResult.Success(
                plot = cleared,
                remainingEnergy = newEnergy,
                harvestedCrop = crop,
                harvestedQuantity = yieldQty,
                completedMissionIds = completed,
                isPlotCompleted = true,
                ridgeBonusApplied = ridgeBonus,
            )
        }
    }

    suspend fun uprootPlot(plotId: Int, nowGameMinute: Double): FarmActionResult =
        withContext(ioDispatcher) {
            database.withTransaction {
                val player = playerDao.getPlayer() ?: return@withTransaction FarmActionResult.NoActiveSave
                val world = worldDao.getWorld() ?: return@withTransaction FarmActionResult.NoActiveSave
                if (!world.hasActiveSave) return@withTransaction FarmActionResult.NoActiveSave
                val rawPlot = cropPlotDao.getPlot(plotId) ?: return@withTransaction FarmActionResult.InvalidState
                if (rawPlot.cropType == null) {
                    return@withTransaction FarmActionResult.InvalidState
                }
                val cost = FarmingBalance.ENERGY_UPROOT
                if (player.energyCondition < cost) {
                    return@withTransaction FarmActionResult.InsufficientEnergy(player.energyCondition, cost)
                }

                val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)
                val cleared = rawPlot.copy(
                    cropType = null,
                    plantedAtGameMinute = 0.0,
                    growthStage = 0,
                    soilPrepared = true,
                    isWatered = rawPlot.isWatered && safeNow < rawPlot.wateredUntilGameMinute,
                    isFertilized = false,
                    isReadyToHarvest = false,
                    growthProgressMinutes = 0.0,
                    lastEvaluatedGameMinute = safeNow,
                    tilledMask = SubCellFarmingEngine.FULL_MASK,
                    plantedMask = 0,
                    wateredMask = if (rawPlot.isWatered && safeNow < rawPlot.wateredUntilGameMinute) SubCellFarmingEngine.FULL_MASK else 0,
                    fertilizedMask = 0,
                )
                val newEnergy = (player.energyCondition - cost).coerceAtLeast(0)
                playerDao.updateEnergy(newEnergy)
                cropPlotDao.upsert(cleared)
                FarmActionResult.Success(cleared, newEnergy)
            }
        }

    /**
     * Performs a direct, hands-on 3x2 sub-cell farming action without opening any modal dialog.
     * Energy splits strictly across all 6 sub-cells (summing to the exact whole-plot cost),
     * 1 seed packet covers all 6 cells of a plot, 1 compost bag covers all 6 cells, potato ridges
     * may be formed before or after planting (granting +1 bonus potato when all 6 cells are ridged),
     * and mature crops harvest row-by-row with proportional integer yield.
     */
    suspend fun performSubCellAction(
        plotId: Int,
        cellIndex: Int,
        action: SubCellAction,
        cropType: CropType? = null,
        nowGameMinute: Double,
        isRaining: Boolean,
    ): FarmActionResult = withContext(ioDispatcher) {
        if (cellIndex !in 0 until SubCellFarmingEngine.CELL_COUNT) {
            return@withContext FarmActionResult.InvalidState
        }
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction FarmActionResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction FarmActionResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction FarmActionResult.NoActiveSave
            val rawPlot = cropPlotDao.getPlot(plotId) ?: return@withTransaction FarmActionResult.InvalidState
            val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)
            val plot = CropGrowthEngine.evaluatePlot(
                plot = rawPlot,
                nowGameMinute = safeNow,
                isRaining = isRaining,
                seasonSpeedMultiplier = seasonMultiplier(world.currentDay, rawPlot.cropType),
            ).plot

            val bit = SubCellFarmingEngine.bitOf(cellIndex)
            val tilled = SubCellFarmingEngine.effectiveTilledMask(plot)
            val ridged = SubCellFarmingEngine.effectiveRidgedMask(plot)
            val planted = SubCellFarmingEngine.effectivePlantedMask(plot)
            val watered = SubCellFarmingEngine.effectiveWateredMask(plot)
            val fertilized = SubCellFarmingEngine.effectiveFertilizedMask(plot)

            when (action) {
                SubCellAction.TILL -> {
                    if (plot.isReadyToHarvest || (tilled and bit) != 0 || (planted and bit) != 0) {
                        return@withTransaction FarmActionResult.InvalidState
                    }
                    val hasSteelHoe = (inventoryDao.getItem(ItemIds.TOOL_STEEL_HOE)?.quantity ?: 0) > 0
                    val done = SubCellFarmingEngine.countBits(tilled)
                    val cost = FarmingBalance.subCellEnergyDelta(FarmingBalance.tillEnergyCost(hasSteelHoe), done)
                    if (player.energyCondition < cost) {
                        return@withTransaction FarmActionResult.InsufficientEnergy(player.energyCondition, cost)
                    }
                    val newTilled = tilled or bit
                    val newWatered = if (isRaining) watered or bit else watered
                    val waterUntil = if (isRaining) {
                        maxOf(plot.wateredUntilGameMinute, safeNow + FarmingBalance.WATER_DURATION_MINUTES)
                    } else plot.wateredUntilGameMinute
                    val updated = plot.copy(
                        tilledMask = newTilled,
                        soilPrepared = newTilled == SubCellFarmingEngine.FULL_MASK,
                        wateredMask = newWatered,
                        isWatered = newWatered != 0 && safeNow < waterUntil,
                        wateredUntilGameMinute = waterUntil,
                        lastEvaluatedGameMinute = safeNow,
                    )
                    val newEnergy = (player.energyCondition - cost).coerceAtLeast(0)
                    playerDao.updateEnergy(newEnergy)
                    cropPlotDao.upsert(updated)
                    FarmActionResult.Success(
                        plot = updated,
                        remainingEnergy = newEnergy,
                        isPlotCompleted = newTilled == SubCellFarmingEngine.FULL_MASK,
                        completedCellCount = SubCellFarmingEngine.countBits(newTilled),
                    )
                }

                SubCellAction.RIDGE -> {
                    if (!SubCellFarmingEngine.canRidgeCell(plot, cellIndex)) {
                        return@withTransaction FarmActionResult.InvalidState
                    }
                    val hasSteelHoe = (inventoryDao.getItem(ItemIds.TOOL_STEEL_HOE)?.quantity ?: 0) > 0
                    val done = SubCellFarmingEngine.countBits(ridged)
                    val cost = FarmingBalance.subCellEnergyDelta(FarmingBalance.ridgeEnergyCost(hasSteelHoe), done)
                    if (player.energyCondition < cost) {
                        return@withTransaction FarmActionResult.InsufficientEnergy(player.energyCondition, cost)
                    }
                    val newRidged = ridged or bit
                    val updated = plot.copy(
                        tilledMask = tilled,
                        ridgedMask = newRidged,
                        lastEvaluatedGameMinute = safeNow,
                    )
                    val newEnergy = (player.energyCondition - cost).coerceAtLeast(0)
                    playerDao.updateEnergy(newEnergy)
                    cropPlotDao.upsert(updated)
                    FarmActionResult.Success(
                        plot = updated,
                        remainingEnergy = newEnergy,
                        isPlotCompleted = newRidged == SubCellFarmingEngine.FULL_MASK,
                        completedCellCount = SubCellFarmingEngine.countBits(newRidged),
                    )
                }

                SubCellAction.PLANT -> {
                    val crop = cropType ?: return@withTransaction FarmActionResult.InvalidState
                    if (plot.isReadyToHarvest || (tilled and bit) == 0 || (planted and bit) != 0) {
                        return@withTransaction FarmActionResult.InvalidState
                    }
                    if (plot.cropType != null && (plot.cropType != crop || plot.growthStage > 0)) {
                        return@withTransaction FarmActionResult.InvalidState
                    }
                    val isFirstCell = plot.cropType == null
                    val def = GameCatalog.cropFor(crop)
                    val seedRow = if (isFirstCell) inventoryDao.getItem(def.seedItemId) else null
                    if (isFirstCell && (seedRow == null || seedRow.quantity < 1)) {
                        return@withTransaction FarmActionResult.MissingItem(def.seedItemId)
                    }
                    val done = SubCellFarmingEngine.countBits(planted)
                    val cost = FarmingBalance.subCellEnergyDelta(FarmingBalance.ENERGY_PLANT, done)
                    if (player.energyCondition < cost) {
                        return@withTransaction FarmActionResult.InsufficientEnergy(player.energyCondition, cost)
                    }
                    if (isFirstCell && seedRow != null) {
                        consumeOneLocked(seedRow)
                    }
                    val newPlanted = planted or bit
                    val newWatered = if (isRaining) watered or bit else watered
                    val waterUntil = if (isRaining) {
                        maxOf(plot.wateredUntilGameMinute, safeNow + FarmingBalance.WATER_DURATION_MINUTES)
                    } else plot.wateredUntilGameMinute
                    val updated = plot.copy(
                        cropType = crop,
                        plantedAtGameMinute = if (isFirstCell) safeNow else plot.plantedAtGameMinute,
                        growthStage = 0,
                        growthProgressMinutes = if (isFirstCell) 0.0 else plot.growthProgressMinutes,
                        isReadyToHarvest = false,
                        tilledMask = tilled,
                        soilPrepared = tilled == SubCellFarmingEngine.FULL_MASK,
                        plantedMask = newPlanted,
                        wateredMask = newWatered,
                        isWatered = newWatered != 0 && safeNow < waterUntil,
                        wateredUntilGameMinute = waterUntil,
                        lastEvaluatedGameMinute = safeNow,
                    )
                    val newEnergy = (player.energyCondition - cost).coerceAtLeast(0)
                    playerDao.updateEnergy(newEnergy)
                    cropPlotDao.upsert(updated)
                    FarmActionResult.Success(
                        plot = updated,
                        remainingEnergy = newEnergy,
                        isPlotCompleted = newPlanted == SubCellFarmingEngine.FULL_MASK,
                        completedCellCount = SubCellFarmingEngine.countBits(newPlanted),
                    )
                }

                SubCellAction.WATER -> {
                    if (plot.isReadyToHarvest || ((tilled and bit) == 0 && (planted and bit) == 0) || (watered and bit) != 0) {
                        return@withTransaction FarmActionResult.InvalidState
                    }
                    val hasLargeCan = (inventoryDao.getItem(ItemIds.TOOL_LARGE_WATERING_CAN)?.quantity ?: 0) > 0
                    val done = SubCellFarmingEngine.countBits(watered)
                    val cost = FarmingBalance.subCellEnergyDelta(FarmingBalance.waterEnergyCost(hasLargeCan), done)
                    if (player.energyCondition < cost) {
                        return@withTransaction FarmActionResult.InsufficientEnergy(player.energyCondition, cost)
                    }
                    val newWatered = watered or bit
                    val waterUntil = maxOf(plot.wateredUntilGameMinute, safeNow + FarmingBalance.WATER_DURATION_MINUTES)
                    val updated = plot.copy(
                        tilledMask = tilled,
                        plantedMask = planted,
                        wateredMask = newWatered,
                        isWatered = true,
                        wateredUntilGameMinute = waterUntil,
                        lastEvaluatedGameMinute = safeNow,
                    )
                    val newEnergy = (player.energyCondition - cost).coerceAtLeast(0)
                    playerDao.updateEnergy(newEnergy)
                    cropPlotDao.upsert(updated)
                    FarmActionResult.Success(
                        plot = updated,
                        remainingEnergy = newEnergy,
                        isPlotCompleted = newWatered == (tilled or planted) && newWatered != 0,
                        completedCellCount = SubCellFarmingEngine.countBits(newWatered),
                    )
                }

                SubCellAction.FERTILIZE -> {
                    if (plot.isReadyToHarvest || ((tilled and bit) == 0 && (planted and bit) == 0) || (fertilized and bit) != 0) {
                        return@withTransaction FarmActionResult.InvalidState
                    }
                    val isFirstCell = fertilized == 0
                    val fertRow = if (isFirstCell) inventoryDao.getItem(ItemIds.FERTILIZER_COMPOST) else null
                    if (isFirstCell && (fertRow == null || fertRow.quantity < 1)) {
                        return@withTransaction FarmActionResult.MissingItem(ItemIds.FERTILIZER_COMPOST)
                    }
                    val done = SubCellFarmingEngine.countBits(fertilized)
                    val cost = FarmingBalance.subCellEnergyDelta(FarmingBalance.ENERGY_FERTILIZE, done)
                    if (player.energyCondition < cost) {
                        return@withTransaction FarmActionResult.InsufficientEnergy(player.energyCondition, cost)
                    }
                    if (isFirstCell && fertRow != null) {
                        consumeOneLocked(fertRow)
                    }
                    val newFert = fertilized or bit
                    val updated = plot.copy(
                        tilledMask = tilled,
                        plantedMask = planted,
                        fertilizedMask = newFert,
                        isFertilized = true,
                        lastEvaluatedGameMinute = safeNow,
                    )
                    val newEnergy = (player.energyCondition - cost).coerceAtLeast(0)
                    playerDao.updateEnergy(newEnergy)
                    cropPlotDao.upsert(updated)
                    FarmActionResult.Success(
                        plot = updated,
                        remainingEnergy = newEnergy,
                        isPlotCompleted = newFert == (tilled or planted) && newFert != 0,
                        completedCellCount = SubCellFarmingEngine.countBits(newFert),
                    )
                }

                SubCellAction.HARVEST -> {
                    val crop = plot.cropType
                    if (crop == null || !plot.isReadyToHarvest || (planted and bit) == 0) {
                        return@withTransaction FarmActionResult.InvalidState
                    }
                    val remainingBefore = SubCellFarmingEngine.countBits(planted)
                    val harvestedSoFar = (SubCellFarmingEngine.CELL_COUNT - remainingBefore).coerceIn(0, 5)
                    val cost = FarmingBalance.subCellEnergyDelta(FarmingBalance.ENERGY_HARVEST, harvestedSoFar)
                    if (player.energyCondition < cost) {
                        return@withTransaction FarmActionResult.InsufficientEnergy(player.energyCondition, cost)
                    }
                    val def = GameCatalog.cropFor(crop)
                    val cropItemDef = GameCatalog.findItem(def.cropItemId)
                        ?: return@withTransaction FarmActionResult.InvalidState
                    val ridgeBonus = crop == CropType.POTATO && ridged == SubCellFarmingEngine.FULL_MASK
                    val totalYield = def.baseYield +
                        (if (plot.isFertilized) def.fertilizedBonusYield else 0) +
                        (if (ridgeBonus) FarmingBalance.POTATO_RIDGE_BONUS_YIELD else 0)
                    val deltaQty = SubCellFarmingEngine.harvestYieldDelta(totalYield, remainingBefore)
                    if (deltaQty > 0) {
                        val existing = inventoryDao.getItem(cropItemDef.itemId)
                        inventoryDao.upsert(
                            InventoryEntity(
                                itemId = cropItemDef.itemId,
                                itemNameKey = cropItemDef.nameKey,
                                quantity = (existing?.quantity ?: 0) + deltaQty,
                                category = cropItemDef.category,
                                unitSellPrice = cropItemDef.sellPrice,
                            )
                        )
                    }
                    val newPlanted = planted and bit.inv()
                    val finished = newPlanted == 0
                    val updated = if (finished) {
                        plot.copy(
                            cropType = null,
                            plantedAtGameMinute = 0.0,
                            growthStage = 0,
                            soilPrepared = false,
                            isWatered = false,
                            isFertilized = false,
                            isReadyToHarvest = false,
                            growthProgressMinutes = 0.0,
                            wateredUntilGameMinute = 0.0,
                            lastEvaluatedGameMinute = safeNow,
                            tilledMask = 0,
                            ridgedMask = 0,
                            plantedMask = 0,
                            wateredMask = 0,
                            fertilizedMask = 0,
                        )
                    } else {
                        plot.copy(
                            plantedMask = newPlanted,
                            tilledMask = tilled,
                            lastEvaluatedGameMinute = safeNow,
                        )
                    }
                    val newEnergy = (player.energyCondition - cost).coerceAtLeast(0)
                    playerDao.updateEnergy(newEnergy)
                    cropPlotDao.upsert(updated)
                    val completed = if (finished) {
                        listOfNotNull(
                            MissionTracker.incrementMissionLocked(database.missionDao(), MissionIds.FIRST_HARVEST, 1)
                        )
                    } else emptyList()
                    FarmActionResult.Success(
                        plot = updated,
                        remainingEnergy = newEnergy,
                        harvestedCrop = crop,
                        harvestedQuantity = deltaQty,
                        completedMissionIds = completed,
                        isPlotCompleted = finished,
                        ridgeBonusApplied = finished && ridgeBonus,
                        completedCellCount = SubCellFarmingEngine.CELL_COUNT - SubCellFarmingEngine.countBits(newPlanted),
                    )
                }
            }
        }
    }

    /**
     * Atomically applies a farming action across all remaining eligible sub-cells (0..5) of a plot.
     * Enforces identical energy, single-seed/single-compost, proportional yield, ridge-bonus,
     * and mission semantics as manual cell-by-cell play, committing partial progress gracefully
     * when energy or supplies run short mid-sweep.
     */
    suspend fun performWholePlotAction(
        plotId: Int,
        action: SubCellAction,
        cropType: CropType? = null,
        nowGameMinute: Double,
        isRaining: Boolean,
    ): BulkPlotActionResult = withContext(ioDispatcher) {
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction BulkPlotActionResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction BulkPlotActionResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction BulkPlotActionResult.NoActiveSave
            val rawPlot = cropPlotDao.getPlot(plotId) ?: return@withTransaction BulkPlotActionResult.InvalidState
            val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)
            var plot = CropGrowthEngine.evaluatePlot(
                plot = rawPlot,
                nowGameMinute = safeNow,
                isRaining = isRaining,
                seasonSpeedMultiplier = seasonMultiplier(world.currentDay, rawPlot.cropType),
            ).plot

            var energy = player.energyCondition
            var tilled = SubCellFarmingEngine.effectiveTilledMask(plot)
            var ridged = SubCellFarmingEngine.effectiveRidgedMask(plot)
            var planted = SubCellFarmingEngine.effectivePlantedMask(plot)
            var watered = SubCellFarmingEngine.effectiveWateredMask(plot)
            var fertilized = SubCellFarmingEngine.effectiveFertilizedMask(plot)

            var appliedNow = 0
            var stopReason = BulkStopReason.NONE
            var firstRequiredEnergy = 0
            var missingItemId: String? = null
            var consumedSeed = false
            var consumedFert = false
            var harvestedTotal = 0
            val harvestedCropType = plot.cropType
            val ridgeBonusEligible = harvestedCropType == CropType.POTATO &&
                ridged == SubCellFarmingEngine.FULL_MASK
            val totalHarvestYield = if (action == SubCellAction.HARVEST && harvestedCropType != null) {
                val def = GameCatalog.cropFor(harvestedCropType)
                def.baseYield +
                    (if (plot.isFertilized) def.fertilizedBonusYield else 0) +
                    (if (ridgeBonusEligible) FarmingBalance.POTATO_RIDGE_BONUS_YIELD else 0)
            } else 0

            val hasSteelHoe = if (action == SubCellAction.TILL || action == SubCellAction.RIDGE) {
                (inventoryDao.getItem(ItemIds.TOOL_STEEL_HOE)?.quantity ?: 0) > 0
            } else false
            val hasLargeCan = if (action == SubCellAction.WATER) {
                (inventoryDao.getItem(ItemIds.TOOL_LARGE_WATERING_CAN)?.quantity ?: 0) > 0
            } else false

            for (cellIndex in 0 until SubCellFarmingEngine.CELL_COUNT) {
                val bit = SubCellFarmingEngine.bitOf(cellIndex)
                when (action) {
                    SubCellAction.TILL -> {
                        if (plot.isReadyToHarvest || (tilled and bit) != 0 || (planted and bit) != 0) continue
                        val done = SubCellFarmingEngine.countBits(tilled)
                        val cost = FarmingBalance.subCellEnergyDelta(FarmingBalance.tillEnergyCost(hasSteelHoe), done)
                        if (energy < cost) {
                            stopReason = BulkStopReason.LOW_ENERGY
                            if (firstRequiredEnergy == 0) firstRequiredEnergy = cost
                            break
                        }
                        energy = (energy - cost).coerceAtLeast(0)
                        tilled = tilled or bit
                        val newWatered = if (isRaining) watered or bit else watered
                        val waterUntil = if (isRaining) {
                            maxOf(plot.wateredUntilGameMinute, safeNow + FarmingBalance.WATER_DURATION_MINUTES)
                        } else plot.wateredUntilGameMinute
                        watered = newWatered
                        plot = plot.copy(
                            tilledMask = tilled,
                            soilPrepared = tilled == SubCellFarmingEngine.FULL_MASK,
                            wateredMask = watered,
                            isWatered = watered != 0 && safeNow < waterUntil,
                            wateredUntilGameMinute = waterUntil,
                            lastEvaluatedGameMinute = safeNow,
                        )
                        appliedNow += 1
                    }

                    SubCellAction.RIDGE -> {
                        if (!SubCellFarmingEngine.canRidgeCell(plot, cellIndex)) continue
                        val done = SubCellFarmingEngine.countBits(ridged)
                        val cost = FarmingBalance.subCellEnergyDelta(FarmingBalance.ridgeEnergyCost(hasSteelHoe), done)
                        if (energy < cost) {
                            stopReason = BulkStopReason.LOW_ENERGY
                            if (firstRequiredEnergy == 0) firstRequiredEnergy = cost
                            break
                        }
                        energy = (energy - cost).coerceAtLeast(0)
                        ridged = ridged or bit
                        plot = plot.copy(
                            tilledMask = tilled,
                            ridgedMask = ridged,
                            lastEvaluatedGameMinute = safeNow,
                        )
                        appliedNow += 1
                    }

                    SubCellAction.PLANT -> {
                        val crop = cropType ?: return@withTransaction BulkPlotActionResult.InvalidState
                        if (plot.isReadyToHarvest || (tilled and bit) == 0 || (planted and bit) != 0) continue
                        if (plot.cropType != null && (plot.cropType != crop || plot.growthStage > 0)) continue
                        val isFirstCell = plot.cropType == null && !consumedSeed
                        val def = GameCatalog.cropFor(crop)
                        val seedRow = if (isFirstCell) inventoryDao.getItem(def.seedItemId) else null
                        if (isFirstCell && (seedRow == null || seedRow.quantity < 1)) {
                            stopReason = BulkStopReason.MISSING_SEED
                            missingItemId = def.seedItemId
                            break
                        }
                        val done = SubCellFarmingEngine.countBits(planted)
                        val cost = FarmingBalance.subCellEnergyDelta(FarmingBalance.ENERGY_PLANT, done)
                        if (energy < cost) {
                            stopReason = BulkStopReason.LOW_ENERGY
                            if (firstRequiredEnergy == 0) firstRequiredEnergy = cost
                            break
                        }
                        if (isFirstCell && seedRow != null) {
                            consumeOneLocked(seedRow)
                            consumedSeed = true
                        }
                        energy = (energy - cost).coerceAtLeast(0)
                        planted = planted or bit
                        val waterUntil = if (isRaining) {
                            maxOf(plot.wateredUntilGameMinute, safeNow + FarmingBalance.WATER_DURATION_MINUTES)
                        } else plot.wateredUntilGameMinute
                        watered = if (isRaining) watered or bit else watered
                        val startingPlot = plot.cropType == null
                        plot = plot.copy(
                            cropType = crop,
                            plantedAtGameMinute = if (startingPlot) safeNow else plot.plantedAtGameMinute,
                            growthStage = 0,
                            growthProgressMinutes = if (startingPlot) 0.0 else plot.growthProgressMinutes,
                            isReadyToHarvest = false,
                            tilledMask = tilled,
                            soilPrepared = tilled == SubCellFarmingEngine.FULL_MASK,
                            plantedMask = planted,
                            wateredMask = watered,
                            isWatered = watered != 0 && safeNow < waterUntil,
                            wateredUntilGameMinute = waterUntil,
                            lastEvaluatedGameMinute = safeNow,
                        )
                        appliedNow += 1
                    }

                    SubCellAction.WATER -> {
                        if (plot.isReadyToHarvest || ((tilled and bit) == 0 && (planted and bit) == 0) || (watered and bit) != 0) {
                            continue
                        }
                        val done = SubCellFarmingEngine.countBits(watered)
                        val cost = FarmingBalance.subCellEnergyDelta(FarmingBalance.waterEnergyCost(hasLargeCan), done)
                        if (energy < cost) {
                            stopReason = BulkStopReason.LOW_ENERGY
                            if (firstRequiredEnergy == 0) firstRequiredEnergy = cost
                            break
                        }
                        energy = (energy - cost).coerceAtLeast(0)
                        watered = watered or bit
                        val waterUntil = maxOf(plot.wateredUntilGameMinute, safeNow + FarmingBalance.WATER_DURATION_MINUTES)
                        plot = plot.copy(
                            tilledMask = tilled,
                            plantedMask = planted,
                            wateredMask = watered,
                            isWatered = true,
                            wateredUntilGameMinute = waterUntil,
                            lastEvaluatedGameMinute = safeNow,
                        )
                        appliedNow += 1
                    }

                    SubCellAction.FERTILIZE -> {
                        if (plot.isReadyToHarvest || ((tilled and bit) == 0 && (planted and bit) == 0) || (fertilized and bit) != 0) {
                            continue
                        }
                        val isFirstCell = fertilized == 0 && !consumedFert
                        val fertRow = if (isFirstCell) inventoryDao.getItem(ItemIds.FERTILIZER_COMPOST) else null
                        if (isFirstCell && (fertRow == null || fertRow.quantity < 1)) {
                            stopReason = BulkStopReason.MISSING_FERTILIZER
                            missingItemId = ItemIds.FERTILIZER_COMPOST
                            break
                        }
                        val done = SubCellFarmingEngine.countBits(fertilized)
                        val cost = FarmingBalance.subCellEnergyDelta(FarmingBalance.ENERGY_FERTILIZE, done)
                        if (energy < cost) {
                            stopReason = BulkStopReason.LOW_ENERGY
                            if (firstRequiredEnergy == 0) firstRequiredEnergy = cost
                            break
                        }
                        if (isFirstCell && fertRow != null) {
                            consumeOneLocked(fertRow)
                            consumedFert = true
                        }
                        energy = (energy - cost).coerceAtLeast(0)
                        fertilized = fertilized or bit
                        plot = plot.copy(
                            tilledMask = tilled,
                            plantedMask = planted,
                            fertilizedMask = fertilized,
                            isFertilized = true,
                            lastEvaluatedGameMinute = safeNow,
                        )
                        appliedNow += 1
                    }

                    SubCellAction.HARVEST -> {
                        if (harvestedCropType == null || !plot.isReadyToHarvest || (planted and bit) == 0) continue
                        val remainingBefore = SubCellFarmingEngine.countBits(planted)
                        val harvestedSoFar = (SubCellFarmingEngine.CELL_COUNT - remainingBefore).coerceIn(0, 5)
                        val cost = FarmingBalance.subCellEnergyDelta(FarmingBalance.ENERGY_HARVEST, harvestedSoFar)
                        if (energy < cost) {
                            stopReason = BulkStopReason.LOW_ENERGY
                            if (firstRequiredEnergy == 0) firstRequiredEnergy = cost
                            break
                        }
                        energy = (energy - cost).coerceAtLeast(0)
                        harvestedTotal += SubCellFarmingEngine.harvestYieldDelta(totalHarvestYield, remainingBefore)
                        planted = planted and bit.inv()
                        appliedNow += 1
                    }
                }
            }

            if (appliedNow == 0) {
                return@withTransaction when (stopReason) {
                    BulkStopReason.LOW_ENERGY ->
                        BulkPlotActionResult.InsufficientEnergy(player.energyCondition, firstRequiredEnergy.coerceAtLeast(1))
                    BulkStopReason.MISSING_SEED,
                    BulkStopReason.MISSING_FERTILIZER ->
                        BulkPlotActionResult.MissingItem(missingItemId ?: ItemIds.FERTILIZER_COMPOST)
                    BulkStopReason.NONE ->
                        BulkPlotActionResult.InvalidState
                }
            }

            var completedMissions: List<String> = emptyList()
            val isPlotCompleted: Boolean
            val completedCellCount: Int
            var ridgeApplied = false

            if (action == SubCellAction.HARVEST && harvestedCropType != null) {
                val def = GameCatalog.cropFor(harvestedCropType)
                val cropItemDef = GameCatalog.findItem(def.cropItemId)
                    ?: return@withTransaction BulkPlotActionResult.InvalidState
                if (harvestedTotal > 0) {
                    val existing = inventoryDao.getItem(cropItemDef.itemId)
                    inventoryDao.upsert(
                        InventoryEntity(
                            itemId = cropItemDef.itemId,
                            itemNameKey = cropItemDef.nameKey,
                            quantity = (existing?.quantity ?: 0) + harvestedTotal,
                            category = cropItemDef.category,
                            unitSellPrice = cropItemDef.sellPrice,
                        )
                    )
                }
                val finished = planted == 0
                plot = if (finished) {
                    plot.copy(
                        cropType = null,
                        plantedAtGameMinute = 0.0,
                        growthStage = 0,
                        soilPrepared = false,
                        isWatered = false,
                        isFertilized = false,
                        isReadyToHarvest = false,
                        growthProgressMinutes = 0.0,
                        wateredUntilGameMinute = 0.0,
                        lastEvaluatedGameMinute = safeNow,
                        tilledMask = 0,
                        ridgedMask = 0,
                        plantedMask = 0,
                        wateredMask = 0,
                        fertilizedMask = 0,
                    )
                } else {
                    plot.copy(
                        plantedMask = planted,
                        tilledMask = tilled,
                        lastEvaluatedGameMinute = safeNow,
                    )
                }
                isPlotCompleted = finished
                ridgeApplied = finished && ridgeBonusEligible
                completedCellCount = SubCellFarmingEngine.CELL_COUNT - SubCellFarmingEngine.countBits(planted)
                if (finished) {
                    completedMissions = listOfNotNull(
                        MissionTracker.incrementMissionLocked(database.missionDao(), MissionIds.FIRST_HARVEST, 1)
                    )
                }
            } else {
                isPlotCompleted = when (action) {
                    SubCellAction.TILL -> tilled == SubCellFarmingEngine.FULL_MASK
                    SubCellAction.RIDGE -> ridged == SubCellFarmingEngine.FULL_MASK
                    SubCellAction.PLANT -> planted == SubCellFarmingEngine.FULL_MASK
                    SubCellAction.WATER -> watered == (tilled or planted) && watered != 0
                    SubCellAction.FERTILIZE -> fertilized == (tilled or planted) && fertilized != 0
                    SubCellAction.HARVEST -> false
                }
                completedCellCount = when (action) {
                    SubCellAction.TILL -> SubCellFarmingEngine.countBits(tilled)
                    SubCellAction.RIDGE -> SubCellFarmingEngine.countBits(ridged)
                    SubCellAction.PLANT -> SubCellFarmingEngine.countBits(planted)
                    SubCellAction.WATER -> SubCellFarmingEngine.countBits(watered)
                    SubCellAction.FERTILIZE -> SubCellFarmingEngine.countBits(fertilized)
                    SubCellAction.HARVEST -> 0
                }
            }

            playerDao.updateEnergy(energy)
            cropPlotDao.upsert(plot)
            BulkPlotActionResult.Success(
                plot = plot,
                remainingEnergy = energy,
                cellsAppliedNow = appliedNow,
                completedCellCount = completedCellCount,
                isPlotCompleted = isPlotCompleted,
                stoppedReason = stopReason,
                harvestedCrop = if (action == SubCellAction.HARVEST) harvestedCropType else null,
                harvestedQuantity = harvestedTotal,
                completedMissionIds = completedMissions,
                ridgeBonusApplied = ridgeApplied,
            )
        }
    }

    private suspend fun consumeOneLocked(row: InventoryEntity) {
        val remaining = row.quantity - 1
        if (remaining <= 0) {
            inventoryDao.deleteItem(row.itemId)
        } else {
            inventoryDao.upsert(row.copy(quantity = remaining))
        }
    }
}
