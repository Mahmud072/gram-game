package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.db.AmarGramDatabase
import com.example.data.db.AnimalEntity
import com.example.data.db.AnimalType
import com.example.data.db.ConstructionStatus
import com.example.data.db.InventoryEntity
import com.example.data.db.MissionStatus
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionType
import com.example.domain.AnimalZones
import com.example.domain.BuildingActionResult
import com.example.domain.BuildingIds
import com.example.domain.GameCatalog
import com.example.domain.HomesteadCatalog
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.LivestockActionResult
import com.example.domain.LivestockBalance
import com.example.domain.LivestockGrowthEngine
import com.example.domain.LivestockSyncResult
import com.example.domain.MissionClaimResult
import com.example.domain.MissionIds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Atomic Room transactions for Milestone 3 pond fish farming, poultry & cattle husbandry,
 * instant building construction/upgrades, and mission reward claiming.
 */
class HomesteadRepository(
    private val database: AmarGramDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val playerDao = database.playerDao()
    private val worldDao = database.worldDao()
    private val inventoryDao = database.inventoryDao()
    private val animalDao = database.animalDao()
    private val buildingDao = database.buildingDao()
    private val buildingProgressionDao = database.buildingProgressionDao()
    private val transactionDao = database.transactionDao()
    private val missionDao = database.missionDao()

    suspend fun syncLivestock(nowGameMinute: Double): LivestockSyncResult =
        withContext(ioDispatcher) {
            database.withTransaction {
                val world = worldDao.getWorld() ?: return@withTransaction LivestockSyncResult(0, 0)
                if (!world.hasActiveSave) return@withTransaction LivestockSyncResult(0, 0)
                val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)
                evaluateAndPersistAllLocked(safeNow)
            }
        }

    internal suspend fun evaluateAndPersistAllLocked(nowGameMinute: Double): LivestockSyncResult {
        val animals = animalDao.getAnimals()
        if (animals.isEmpty()) return LivestockSyncResult(0, 0)
        val toPersist = mutableListOf<AnimalEntity>()
        var newlyReady = 0
        for (animal in animals) {
            val eval = LivestockGrowthEngine.evaluateAnimal(animal, nowGameMinute)
            if (eval.shouldPersist) toPersist.add(eval.animal)
            if (eval.becameReady) newlyReady += 1
        }
        if (toPersist.isNotEmpty()) {
            animalDao.upsertAll(toPersist)
        }
        return LivestockSyncResult(toPersist.size, newlyReady)
    }

    suspend fun stockPondFingerlings(
        nowGameMinute: Double,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): LivestockActionResult = withContext(ioDispatcher) {
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction LivestockActionResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction LivestockActionResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction LivestockActionResult.NoActiveSave

            val existing = animalDao.getAnimalsByZone(AnimalZones.POND_GHAT)
                .any { it.animalType == AnimalType.POND_FISH_BATCH }
            if (existing) return@withTransaction LivestockActionResult.AlreadyStocked

            val def = HomesteadCatalog.animalFor(AnimalType.POND_FISH_BATCH)
            if (player.moneyTaka < def.buyPriceTaka) {
                return@withTransaction LivestockActionResult.InsufficientFunds(player.moneyTaka, def.buyPriceTaka)
            }
            val energyCost = LivestockBalance.ENERGY_STOCK_POND
            if (player.energyCondition < energyCost) {
                return@withTransaction LivestockActionResult.InsufficientEnergy(player.energyCondition, energyCost)
            }

            val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)
            val newBalance = player.moneyTaka - def.buyPriceTaka
            val newEnergy = (player.energyCondition - energyCost).coerceAtLeast(0)
            playerDao.updateMoney(newBalance)
            playerDao.updateEnergy(newEnergy)
            animalDao.upsert(
                AnimalEntity(
                    animalType = AnimalType.POND_FISH_BATCH,
                    zoneId = AnimalZones.POND_GHAT,
                    healthCondition = 100,
                    feedStatus = 0,
                    lastFedGameMinute = 0.0,
                    lastProducedGameMinute = 0.0,
                    productionReady = false,
                    quantity = def.defaultQuantity,
                    fedUntilGameMinute = 0.0,
                    progressMinutes = 0.0,
                    lastEvaluatedGameMinute = safeNow,
                )
            )
            transactionDao.insert(
                TransactionEntity(
                    transactionType = TransactionType.BUY,
                    itemId = def.serviceItemId,
                    quantity = def.defaultQuantity,
                    totalAmount = def.buyPriceTaka,
                    gameDay = world.currentDay,
                    gameTimeMinutes = world.timeOfDayMinutes,
                    createdEpochMs = nowEpochMs,
                )
            )
            val completed = listOfNotNull(
                MissionTracker.incrementMissionLocked(missionDao, MissionIds.STOCK_POND, 1)
            )
            LivestockActionResult.Success(
                affectedCount = 1,
                produceQuantity = def.defaultQuantity,
                remainingEnergy = newEnergy,
                newBalance = newBalance,
                completedMissionIds = completed,
            )
        }
    }

    suspend fun feedPondFish(nowGameMinute: Double): LivestockActionResult =
        withContext(ioDispatcher) {
            database.withTransaction {
                val batch = animalDao.getAnimalsByZone(AnimalZones.POND_GHAT)
                    .firstOrNull { it.animalType == AnimalType.POND_FISH_BATCH }
                    ?: return@withTransaction LivestockActionResult.InvalidState
                feedSingleLocked(batch.animalId, nowGameMinute)
            }
        }

    suspend fun catchPondFish(nowGameMinute: Double): LivestockActionResult =
        withContext(ioDispatcher) {
            database.withTransaction {
                val batch = animalDao.getAnimalsByZone(AnimalZones.POND_GHAT)
                    .firstOrNull { it.animalType == AnimalType.POND_FISH_BATCH }
                    ?: return@withTransaction LivestockActionResult.NothingReady
                collectSingleLocked(batch.animalId, nowGameMinute)
            }
        }

    suspend fun buyAnimal(
        animalType: AnimalType,
        nowGameMinute: Double,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): LivestockActionResult = withContext(ioDispatcher) {
        if (animalType == AnimalType.POND_FISH_BATCH) {
            return@withContext stockPondFingerlings(nowGameMinute, nowEpochMs)
        }
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction LivestockActionResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction LivestockActionResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction LivestockActionResult.NoActiveSave

            val def = HomesteadCatalog.animalFor(animalType)
            val building = buildingDao.getBuilding(def.zoneId)
            if (building == null || building.constructionStatus != ConstructionStatus.BUILT) {
                return@withTransaction LivestockActionResult.ShelterNotBuilt
            }
            val capacity = HomesteadCatalog.capacityFor(building)
            val currentAnimals = animalDao.getAnimalsByZone(def.zoneId)
            if (currentAnimals.size >= capacity) {
                return@withTransaction LivestockActionResult.ShelterFull(capacity)
            }
            if (player.moneyTaka < def.buyPriceTaka) {
                return@withTransaction LivestockActionResult.InsufficientFunds(player.moneyTaka, def.buyPriceTaka)
            }

            val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)
            val newBalance = player.moneyTaka - def.buyPriceTaka
            playerDao.updateMoney(newBalance)
            animalDao.upsert(
                AnimalEntity(
                    animalType = animalType,
                    zoneId = def.zoneId,
                    healthCondition = 100,
                    feedStatus = 0,
                    lastFedGameMinute = 0.0,
                    lastProducedGameMinute = 0.0,
                    productionReady = false,
                    quantity = 1,
                    fedUntilGameMinute = 0.0,
                    progressMinutes = 0.0,
                    lastEvaluatedGameMinute = safeNow,
                )
            )
            transactionDao.insert(
                TransactionEntity(
                    transactionType = TransactionType.BUY,
                    itemId = def.serviceItemId,
                    quantity = 1,
                    totalAmount = def.buyPriceTaka,
                    gameDay = world.currentDay,
                    gameTimeMinutes = world.timeOfDayMinutes,
                    createdEpochMs = nowEpochMs,
                )
            )
            val completed = mutableListOf<String>()
            if (animalType == AnimalType.CHICKEN || animalType == AnimalType.DUCK) {
                MissionTracker.setMissionAtLeastLocked(missionDao, MissionIds.FIRST_FLOCK, currentAnimals.size + 1)
                    ?.let(completed::add)
            }
            LivestockActionResult.Success(
                affectedCount = 1,
                remainingEnergy = player.energyCondition,
                newBalance = newBalance,
                completedMissionIds = completed,
            )
        }
    }

    suspend fun feedAnimal(animalId: Long, nowGameMinute: Double): LivestockActionResult =
        withContext(ioDispatcher) {
            database.withTransaction { feedSingleLocked(animalId, nowGameMinute) }
        }

    suspend fun feedAllInZone(zoneId: String, nowGameMinute: Double): LivestockActionResult =
        withContext(ioDispatcher) {
            database.withTransaction {
                val player = playerDao.getPlayer() ?: return@withTransaction LivestockActionResult.NoActiveSave
                val world = worldDao.getWorld() ?: return@withTransaction LivestockActionResult.NoActiveSave
                if (!world.hasActiveSave) return@withTransaction LivestockActionResult.NoActiveSave
                val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)

                val rawList = animalDao.getAnimalsByZone(zoneId)
                if (rawList.isEmpty()) return@withTransaction LivestockActionResult.InvalidState

                val evaluated = rawList.map { LivestockGrowthEngine.evaluateAnimal(it, safeNow) }
                val changedEvals = evaluated.filter { it.shouldPersist }.map { it.animal }
                if (changedEvals.isNotEmpty()) animalDao.upsertAll(changedEvals)

                val eligible = evaluated
                    .map { it.animal }
                    .filter { LivestockGrowthEngine.canFeed(it, safeNow) }
                    .sortedBy { it.fedUntilGameMinute }
                if (eligible.isEmpty()) return@withTransaction LivestockActionResult.AlreadyWellFed

                val feedItemId = HomesteadCatalog.animalFor(eligible.first().animalType).feedItemId
                val feedRow = inventoryDao.getItem(feedItemId)
                var feedAvailable = feedRow?.quantity ?: 0
                if (feedAvailable <= 0) return@withTransaction LivestockActionResult.MissingFeed(feedItemId)

                val minEnergyCost = eligible.minOf { HomesteadCatalog.animalFor(it.animalType).feedEnergyCost }
                var energyLeft = player.energyCondition
                if (energyLeft < minEnergyCost) {
                    return@withTransaction LivestockActionResult.InsufficientEnergy(energyLeft, minEnergyCost)
                }

                val updatedAnimals = mutableListOf<AnimalEntity>()
                var fedCount = 0
                for (animal in eligible) {
                    if (feedAvailable <= 0) break
                    val cost = HomesteadCatalog.animalFor(animal.animalType).feedEnergyCost
                    if (energyLeft < cost) break
                    feedAvailable -= 1
                    energyLeft -= cost
                    fedCount += 1
                    updatedAnimals.add(
                        animal.copy(
                            healthCondition = 100,
                            feedStatus = 100,
                            lastFedGameMinute = safeNow,
                            fedUntilGameMinute = safeNow + LivestockBalance.FEED_DURATION_MINUTES,
                            lastEvaluatedGameMinute = safeNow,
                        )
                    )
                }
                if (fedCount == 0) return@withTransaction LivestockActionResult.AlreadyWellFed

                consumeQuantityLocked(feedItemId, fedCount)
                playerDao.updateEnergy(energyLeft.coerceAtLeast(0))
                animalDao.upsertAll(updatedAnimals)
                LivestockActionResult.Success(
                    affectedCount = fedCount,
                    remainingEnergy = energyLeft.coerceAtLeast(0),
                    newBalance = player.moneyTaka,
                )
            }
        }

    suspend fun collectAnimal(animalId: Long, nowGameMinute: Double): LivestockActionResult =
        withContext(ioDispatcher) {
            database.withTransaction { collectSingleLocked(animalId, nowGameMinute) }
        }

    suspend fun collectAllInZone(zoneId: String, nowGameMinute: Double): LivestockActionResult =
        withContext(ioDispatcher) {
            database.withTransaction {
                val player = playerDao.getPlayer() ?: return@withTransaction LivestockActionResult.NoActiveSave
                val world = worldDao.getWorld() ?: return@withTransaction LivestockActionResult.NoActiveSave
                if (!world.hasActiveSave) return@withTransaction LivestockActionResult.NoActiveSave
                val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)

                val rawList = animalDao.getAnimalsByZone(zoneId)
                if (rawList.isEmpty()) return@withTransaction LivestockActionResult.NothingReady

                val evaluated = rawList.map { LivestockGrowthEngine.evaluateAnimal(it, safeNow) }
                val changedEvals = evaluated.filter { it.shouldPersist }.map { it.animal }
                if (changedEvals.isNotEmpty()) animalDao.upsertAll(changedEvals)

                val ready = evaluated.map { it.animal }.filter { it.productionReady }
                if (ready.isEmpty()) return@withTransaction LivestockActionResult.NothingReady

                val minEnergy = ready.minOf { HomesteadCatalog.animalFor(it.animalType).collectEnergyCost }
                var energyLeft = player.energyCondition
                if (energyLeft < minEnergy) {
                    return@withTransaction LivestockActionResult.InsufficientEnergy(energyLeft, minEnergy)
                }

                val toUpdate = mutableListOf<AnimalEntity>()
                val toDelete = mutableListOf<Long>()
                val produceTotals = LinkedHashMap<String, Int>()
                val completed = mutableListOf<String>()
                var collectedCount = 0
                var totalProduce = 0

                val prog = buildingProgressionDao.getByBuildingId(zoneId)
                val bldg = buildingDao.getBuilding(zoneId)
                val multiplier = InfiniteProgressionEngine.yieldMultiplierFor(
                    upgradeLevel = bldg?.upgradeLevel ?: 1,
                    expansionLevel = prog?.expansionLevel ?: 0,
                    prestigeStars = prog?.prestigeStars ?: 0,
                )

                for (animal in ready) {
                    val def = HomesteadCatalog.animalFor(animal.animalType)
                    if (energyLeft < def.collectEnergyCost) break
                    energyLeft -= def.collectEnergyCost
                    collectedCount += 1
                    val baseYield = if (def.clearsOnCollect) animal.quantity.coerceAtLeast(1) else def.produceYield
                    val yieldQty = InfiniteProgressionEngine.applyYieldMultiplier(baseYield, multiplier)
                    totalProduce += yieldQty
                    produceTotals.merge(def.produceItemId, yieldQty, Int::plus)
                    if (def.clearsOnCollect) {
                        toDelete.add(animal.animalId)
                    } else {
                        toUpdate.add(
                            animal.copy(
                                productionReady = false,
                                progressMinutes = 0.0,
                                lastEvaluatedGameMinute = safeNow,
                            )
                        )
                    }
                    missionForCollect(animal.animalType)?.let { mid ->
                        MissionTracker.incrementMissionLocked(missionDao, mid, 1)?.let(completed::add)
                    }
                }
                if (collectedCount == 0) return@withTransaction LivestockActionResult.NothingReady

                for ((itemId, qty) in produceTotals) {
                    addCatalogItemLocked(itemId, qty)
                }
                if (toUpdate.isNotEmpty()) animalDao.upsertAll(toUpdate)
                for (id in toDelete) animalDao.deleteById(id)
                playerDao.updateEnergy(energyLeft.coerceAtLeast(0))
                LivestockActionResult.Success(
                    affectedCount = collectedCount,
                    produceQuantity = totalProduce,
                    remainingEnergy = energyLeft.coerceAtLeast(0),
                    newBalance = player.moneyTaka,
                    completedMissionIds = completed,
                )
            }
        }

    /**
     * Instantly constructs or upgrades the Chicken Shelter, Cow Shed, or Main House once Taka and
     * all required bazaar materials are validated atomically inside a single Room transaction.
     */
    suspend fun upgradeOrBuildBuilding(
        buildingId: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): BuildingActionResult = withContext(ioDispatcher) {
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction BuildingActionResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction BuildingActionResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction BuildingActionResult.NoActiveSave

            val building = buildingDao.getBuilding(buildingId) ?: return@withTransaction BuildingActionResult.InvalidState
            val tier = HomesteadCatalog.nextUpgrade(building)
                ?: return@withTransaction BuildingActionResult.AlreadyMaxLevel

            if (player.moneyTaka < tier.costTaka) {
                return@withTransaction BuildingActionResult.InsufficientFunds(player.moneyTaka, tier.costTaka)
            }
            for (req in tier.materials) {
                val owned = inventoryDao.getItem(req.itemId)?.quantity ?: 0
                if (owned < req.quantity) {
                    return@withTransaction BuildingActionResult.MissingMaterials(req.itemId, owned, req.quantity)
                }
            }

            val newBalance = player.moneyTaka - tier.costTaka
            playerDao.updateMoney(newBalance)
            for (req in tier.materials) {
                consumeQuantityLocked(req.itemId, req.quantity)
            }
            val isNew = building.constructionStatus != ConstructionStatus.BUILT || building.upgradeLevel == 0
            val updated = building.copy(
                buildingType = tier.newBuildingType,
                upgradeLevel = tier.toLevel,
                constructionStatus = ConstructionStatus.BUILT,
            )
            buildingDao.upsert(updated)
            if (buildingId == BuildingIds.MAIN_HOUSE && tier.toLevel > world.progressionStage) {
                worldDao.upsert(world.copy(progressionStage = tier.toLevel))
            }
            transactionDao.insert(
                TransactionEntity(
                    transactionType = TransactionType.UPGRADE,
                    itemId = tier.ledgerItemId,
                    quantity = tier.toLevel,
                    totalAmount = tier.costTaka,
                    gameDay = world.currentDay,
                    gameTimeMinutes = world.timeOfDayMinutes,
                    createdEpochMs = nowEpochMs,
                )
            )
            val completed = mutableListOf<String>()
            when (buildingId) {
                BuildingIds.CHICKEN_SHELTER ->
                    MissionTracker.setMissionAtLeastLocked(missionDao, MissionIds.BUILD_COOP, 1)?.let(completed::add)
                BuildingIds.COW_SHED ->
                    MissionTracker.setMissionAtLeastLocked(missionDao, MissionIds.BUILD_COW_SHED, 1)?.let(completed::add)
                BuildingIds.MAIN_HOUSE -> if (tier.toLevel >= 2) {
                    MissionTracker.setMissionAtLeastLocked(missionDao, MissionIds.UPGRADE_HOUSE, 1)?.let(completed::add)
                }
            }
            BuildingActionResult.Success(
                building = updated,
                isNewConstruction = isNew,
                newBalance = newBalance,
                completedMissionIds = completed,
            )
        }
    }

    suspend fun claimMission(
        missionId: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): MissionClaimResult = withContext(ioDispatcher) {
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction MissionClaimResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction MissionClaimResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction MissionClaimResult.NoActiveSave

            val mission = missionDao.getMission(missionId) ?: return@withTransaction MissionClaimResult.NotFound
            when (mission.status) {
                MissionStatus.CLAIMED -> return@withTransaction MissionClaimResult.AlreadyClaimed
                MissionStatus.ACTIVE -> return@withTransaction MissionClaimResult.NotCompleted
                MissionStatus.COMPLETED -> Unit
            }
            val newBalance = player.moneyTaka + mission.rewardTaka.coerceAtLeast(0L)
            playerDao.updateMoney(newBalance)
            missionDao.upsert(mission.copy(status = MissionStatus.CLAIMED))
            transactionDao.insert(
                TransactionEntity(
                    transactionType = TransactionType.REWARD,
                    itemId = mission.missionId,
                    quantity = 1,
                    totalAmount = mission.rewardTaka,
                    gameDay = world.currentDay,
                    gameTimeMinutes = world.timeOfDayMinutes,
                    createdEpochMs = nowEpochMs,
                )
            )
            MissionClaimResult.Success(mission.missionId, mission.rewardTaka, newBalance)
        }
    }

    private suspend fun feedSingleLocked(animalId: Long, nowGameMinute: Double): LivestockActionResult {
        val player = playerDao.getPlayer() ?: return LivestockActionResult.NoActiveSave
        val world = worldDao.getWorld() ?: return LivestockActionResult.NoActiveSave
        if (!world.hasActiveSave) return LivestockActionResult.NoActiveSave

        val raw = animalDao.getAnimal(animalId) ?: return LivestockActionResult.InvalidState
        val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)
        val eval = LivestockGrowthEngine.evaluateAnimal(raw, safeNow)
        if (eval.shouldPersist) animalDao.upsert(eval.animal)
        val animal = eval.animal

        if (!LivestockGrowthEngine.canFeed(animal, safeNow)) {
            return LivestockActionResult.AlreadyWellFed
        }
        val def = HomesteadCatalog.animalFor(animal.animalType)
        val feedRow = inventoryDao.getItem(def.feedItemId)
        if (feedRow == null || feedRow.quantity < 1) {
            return LivestockActionResult.MissingFeed(def.feedItemId)
        }
        if (player.energyCondition < def.feedEnergyCost) {
            return LivestockActionResult.InsufficientEnergy(player.energyCondition, def.feedEnergyCost)
        }

        consumeQuantityLocked(def.feedItemId, 1)
        val newEnergy = (player.energyCondition - def.feedEnergyCost).coerceAtLeast(0)
        playerDao.updateEnergy(newEnergy)
        animalDao.upsert(
            animal.copy(
                healthCondition = 100,
                feedStatus = 100,
                lastFedGameMinute = safeNow,
                fedUntilGameMinute = safeNow + LivestockBalance.FEED_DURATION_MINUTES,
                lastEvaluatedGameMinute = safeNow,
            )
        )
        return LivestockActionResult.Success(
            affectedCount = 1,
            remainingEnergy = newEnergy,
            newBalance = player.moneyTaka,
        )
    }

    private suspend fun collectSingleLocked(animalId: Long, nowGameMinute: Double): LivestockActionResult {
        val player = playerDao.getPlayer() ?: return LivestockActionResult.NoActiveSave
        val world = worldDao.getWorld() ?: return LivestockActionResult.NoActiveSave
        if (!world.hasActiveSave) return LivestockActionResult.NoActiveSave

        val raw = animalDao.getAnimal(animalId) ?: return LivestockActionResult.NothingReady
        val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)
        val eval = LivestockGrowthEngine.evaluateAnimal(raw, safeNow)
        if (eval.shouldPersist) animalDao.upsert(eval.animal)
        val animal = eval.animal
        if (!animal.productionReady) return LivestockActionResult.NothingReady

        val def = HomesteadCatalog.animalFor(animal.animalType)
        if (player.energyCondition < def.collectEnergyCost) {
            return LivestockActionResult.InsufficientEnergy(player.energyCondition, def.collectEnergyCost)
        }
        val baseYield = if (def.clearsOnCollect) animal.quantity.coerceAtLeast(1) else def.produceYield
        val prog = buildingProgressionDao.getByBuildingId(animal.zoneId)
        val bldg = buildingDao.getBuilding(animal.zoneId)
        val multiplier = InfiniteProgressionEngine.yieldMultiplierFor(
            upgradeLevel = bldg?.upgradeLevel ?: 1,
            expansionLevel = prog?.expansionLevel ?: 0,
            prestigeStars = prog?.prestigeStars ?: 0,
        )
        val yieldQty = InfiniteProgressionEngine.applyYieldMultiplier(baseYield, multiplier)
        addCatalogItemLocked(def.produceItemId, yieldQty)
        if (def.clearsOnCollect) {
            animalDao.deleteById(animal.animalId)
        } else {
            animalDao.upsert(
                animal.copy(
                    productionReady = false,
                    progressMinutes = 0.0,
                    lastEvaluatedGameMinute = safeNow,
                )
            )
        }
        val newEnergy = (player.energyCondition - def.collectEnergyCost).coerceAtLeast(0)
        playerDao.updateEnergy(newEnergy)
        val completed = listOfNotNull(
            missionForCollect(animal.animalType)?.let { mid ->
                MissionTracker.incrementMissionLocked(missionDao, mid, 1)
            }
        )
        return LivestockActionResult.Success(
            affectedCount = 1,
            produceQuantity = yieldQty,
            remainingEnergy = newEnergy,
            newBalance = player.moneyTaka,
            completedMissionIds = completed,
        )
    }

    private fun missionForCollect(type: AnimalType): String? = when (type) {
        AnimalType.POND_FISH_BATCH -> MissionIds.CATCH_FISH
        AnimalType.CHICKEN, AnimalType.DUCK -> MissionIds.MORNING_EGGS
        AnimalType.COW -> MissionIds.VILLAGE_DAIRY
    }

    private suspend fun addCatalogItemLocked(itemId: String, quantity: Int) {
        if (quantity <= 0) return
        val def = GameCatalog.findItem(itemId) ?: return
        val existing = inventoryDao.getItem(itemId)
        val nextQty = (existing?.quantity ?: 0) + quantity
        inventoryDao.upsert(
            InventoryEntity(
                itemId = def.itemId,
                itemNameKey = def.nameKey,
                quantity = nextQty,
                category = def.category,
                unitSellPrice = def.sellPrice,
            )
        )
    }

    private suspend fun consumeQuantityLocked(itemId: String, amount: Int) {
        val existing = inventoryDao.getItem(itemId) ?: return
        val remaining = existing.quantity - amount
        if (remaining <= 0) {
            inventoryDao.deleteItem(itemId)
        } else {
            inventoryDao.upsert(existing.copy(quantity = remaining))
        }
    }
}
