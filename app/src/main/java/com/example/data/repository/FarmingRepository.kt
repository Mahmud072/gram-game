package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.db.AmarGramDatabase
import com.example.data.db.CropPlotEntity
import com.example.data.db.CropType
import com.example.data.db.InventoryEntity
import com.example.domain.CropGrowthEngine
import com.example.domain.FarmActionResult
import com.example.domain.FarmingBalance
import com.example.domain.GameCatalog
import com.example.domain.GrowthSyncResult
import com.example.domain.ItemIds
import com.example.domain.MissionIds
import com.example.domain.SeasonCalendar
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
            val yieldQty = def.baseYield + if (evaluated.isFertilized) def.fertilizedBonusYield else 0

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
                )
                val newEnergy = (player.energyCondition - cost).coerceAtLeast(0)
                playerDao.updateEnergy(newEnergy)
                cropPlotDao.upsert(cleared)
                FarmActionResult.Success(cleared, newEnergy)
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
