package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.db.AmarGramDatabase
import com.example.data.db.BankAccountEntity
import com.example.data.db.DistrictSectorEntity
import com.example.data.db.ExpansionMetaEntity
import com.example.data.db.FactoryJobEntity
import com.example.data.db.FleetVehicleEntity
import com.example.data.db.FurnitureItemEntity
import com.example.data.db.HatcheryPondEntity
import com.example.data.db.OrchardTreeEntity
import com.example.data.db.PlayerXpEntity
import com.example.data.db.StorageItemEntity
import com.example.data.db.WorkerEntity
import com.example.domain.DistrictSectorCatalog
import com.example.domain.ExpansionCropCatalog
import com.example.domain.FactoryCatalog
import com.example.domain.FleetVehicleCatalog
import com.example.domain.FurnitureCatalog
import com.example.domain.FurnitureGridValidator
import com.example.domain.FurniturePlaceResult
import com.example.domain.HatcheryCatalog
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.MarketPriceBoardEngine
import com.example.domain.PlayerXpEngine
import com.example.domain.RuralBankEngine
import com.example.domain.WorkerAutomationEngine
import com.example.domain.WorkerAutomationReport
import com.example.domain.XpRewards
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/**
 * Snapshot of all Room v8 Gram-to-District-Town expansion state observed reactively by the UI.
 */
data class ExpansionUiSnapshot(
    val playerXp: PlayerXpEntity = PlayerXpEntity(),
    val orchards: List<OrchardTreeEntity> = emptyList(),
    val factoryJobs: List<FactoryJobEntity> = emptyList(),
    val storageItems: List<StorageItemEntity> = emptyList(),
    val workers: List<WorkerEntity> = emptyList(),
    val fleetVehicles: List<FleetVehicleEntity> = emptyList(),
    val hatcheryPonds: List<HatcheryPondEntity> = emptyList(),
    val placedFurniture: List<FurnitureItemEntity> = emptyList(),
    val bankAccount: BankAccountEntity = BankAccountEntity(),
    val districtSectors: List<DistrictSectorEntity> = emptyList(),
    val lastAutomationReport: WorkerAutomationReport? = null,
) {
    val xpSnapshot get() = PlayerXpEngine.evaluate(playerXp.totalXp)
    val claimedLevels get() = PlayerXpEngine.parseClaimedLevels(playerXp.claimedRoadmapLevelsCsv)
    val comfortScore get() = FurnitureGridValidator.totalComfortScore(placedFurniture)
    val restEnergyBonus get() = FurnitureGridValidator.restEnergyBonus(comfortScore)
    val dailyXpBonusPct get() = FurnitureGridValidator.dailyXpBonusPercent(comfortScore)
    val unlockedSectorIds: Set<String>
        get() = districtSectors.filter { it.isUnlocked }.map { it.sectorId }.toSet()
}

sealed interface ExpansionOpResult {
    data class Success(val messageKey: String, val takaDelta: Long = 0L, val xpGain: Long = 0L) : ExpansionOpResult
    data class Failure(val reasonKey: String) : ExpansionOpResult
}

/**
 * Single repository owning all Room v8 Gram-to-District-Town persistence and transactions.
 */
class ExpansionRepository(
    private val database: AmarGramDatabase,
    private val backupHelper: PreMigrationBackupHelper? = null,
) {
    private val xpDao = database.playerXpDao()
    private val orchardDao = database.orchardTreeDao()
    private val factoryDao = database.factoryJobDao()
    private val storageDao = database.storageItemDao()
    private val workerDao = database.workerDao()
    private val fleetDao = database.fleetVehicleDao()
    private val hatcheryDao = database.hatcheryPondDao()
    private val furnitureDao = database.furnitureItemDao()
    private val bankDao = database.bankAccountDao()
    private val sectorDao = database.districtSectorDao()
    private val metaDao = database.expansionMetaDao()
    private val playerDao = database.playerDao()

    fun observeSnapshot(): Flow<ExpansionUiSnapshot> {
        val partA = combine(
            xpDao.observeXp().map { it ?: PlayerXpEntity() },
            orchardDao.observeTrees(),
            factoryDao.observeActiveJobs(),
            storageDao.observeItems(),
            workerDao.observeWorkers(),
        ) { xp, orchards, jobs, storage, workers ->
            Tuple5(xp, orchards, jobs, storage, workers)
        }
        val partB = combine(
            fleetDao.observeVehicles(),
            hatcheryDao.observePonds(),
            furnitureDao.observePlacedFurniture(),
            bankDao.observeAccount().map { it ?: BankAccountEntity() },
            sectorDao.observeSectors(),
        ) { vehicles, ponds, furniture, bank, sectors ->
            Tuple5(vehicles, ponds, furniture, bank, sectors)
        }
        return combine(partA, partB) { a, b ->
            ExpansionUiSnapshot(
                playerXp = a.first,
                orchards = a.second,
                factoryJobs = a.third,
                storageItems = a.fourth,
                workers = a.fifth,
                fleetVehicles = b.first,
                hatcheryPonds = b.second,
                placedFurniture = b.third,
                bankAccount = b.fourth,
                districtSectors = b.fifth,
            )
        }
    }

    /**
     * Ensures baseline v8 seed rows exist and writes a one-time atomic safety backup snapshot.
     */
    suspend fun ensureSeededAndBackedUp(currentDay: Int) {
        database.withTransaction {
            if (xpDao.getXp() == null) {
                xpDao.upsert(PlayerXpEntity())
            }
            orchardDao.insertAllIgnore(
                listOf(
                    OrchardTreeEntity("tree_mango_1", "MANGO", "core_village"),
                    OrchardTreeEntity("tree_banana_1", "BANANA", "core_village"),
                    OrchardTreeEntity("tree_litchi_1", "LITCHI", "river_port_char"),
                    OrchardTreeEntity("tree_jackfruit_1", "JACKFRUIT", "river_port_char"),
                )
            )
            workerDao.insertAllIgnore(WorkerAutomationEngine.defaultRoster)
            fleetDao.insertAllIgnore(
                FleetVehicleCatalog.specs.map {
                    FleetVehicleEntity(
                        vehicleId = it.vehicleId,
                        isOwned = false,
                        upgradeLevel = 1,
                        fuelPercent = 100f,
                        cargoUsed = 0,
                        cargoCapacity = it.baseCargoCapacity,
                        posX = it.safeRecallX,
                        posZ = it.safeRecallZ,
                    )
                }
            )
            hatcheryDao.insertAllIgnore(
                listOf(
                    HatcheryPondEntity("hatchery_rohu", "ROHU"),
                    HatcheryPondEntity("hatchery_hilsa", "HILSA"),
                )
            )
            if (bankDao.getAccount() == null) {
                bankDao.upsert(BankAccountEntity(lastInterestDay = currentDay))
            }
            sectorDao.insertAllIgnore(
                DistrictSectorCatalog.specs
                    .filter { it.sectorId != "core_village" }
                    .map {
                        DistrictSectorEntity(
                            sectorId = it.sectorId,
                            isUnlocked = false,
                            unlockedDay = 0,
                            requiredPlayerLevel = it.requiredPlayerLevel,
                            costTaka = it.costTaka,
                        )
                    }
            )
        }
        val player = playerDao.getPlayer()
        val xp = xpDao.getXp() ?: PlayerXpEntity()
        if (backupHelper != null && !backupHelper.hasBackup(PreMigrationBackupHelper.TAG_PRE_V8)) {
            backupHelper.saveBackupSnapshot(
                tag = PreMigrationBackupHelper.TAG_PRE_V8,
                schemaVersion = AmarGramDatabase.SCHEMA_VERSION,
                moneyTaka = player?.moneyTaka ?: 0L,
                currentDay = currentDay,
                playerXp = xp.totalXp,
                playerLevel = xp.level,
            )
        }
    }

    suspend fun grantXp(baseAmount: Long): PlayerXpEntity = database.withTransaction {
        if (baseAmount <= 0L) return@withTransaction xpDao.getXp() ?: PlayerXpEntity()
        val placed = furnitureDao.getPlacedFurniture()
        val comfortPct = FurnitureGridValidator.dailyXpBonusPercent(
            FurnitureGridValidator.totalComfortScore(placed),
        )
        val boosted = InfiniteProgressionEngine.saturatingMultiply(baseAmount, 1.0 + comfortPct / 100.0)
        val current = xpDao.getXp() ?: PlayerXpEntity()
        val nextTotal = InfiniteProgressionEngine.saturatingAdd(current.totalXp, boosted)
        val eval = PlayerXpEngine.evaluate(nextTotal)
        val updated = current.copy(totalXp = eval.totalXp, level = eval.level)
        xpDao.upsert(updated)
        updated
    }

    suspend fun claimRoadmapMilestone(level: Int): ExpansionOpResult = database.withTransaction {
        val milestone = PlayerXpEngine.milestones.firstOrNull { it.level == level }
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_invalid_milestone")
        val xp = xpDao.getXp() ?: PlayerXpEntity()
        val eval = PlayerXpEngine.evaluate(xp.totalXp)
        if (eval.level < level) return@withTransaction ExpansionOpResult.Failure("exp_err_level_locked")
        val claimed = PlayerXpEngine.parseClaimedLevels(xp.claimedRoadmapLevelsCsv)
        if (level in claimed) return@withTransaction ExpansionOpResult.Failure("exp_err_already_claimed")

        val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val newBalance = InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, milestone.rewardTaka)
        playerDao.updateMoney(newBalance)
        xpDao.upsert(xp.copy(claimedRoadmapLevelsCsv = PlayerXpEngine.formatClaimedLevels(claimed + level)))
        ExpansionOpResult.Success("exp_toast_milestone_claimed", takaDelta = milestone.rewardTaka)
    }

    suspend fun plantOrHarvestOrchard(treeId: String, currentDay: Int, festivalMult: Float): ExpansionOpResult =
        database.withTransaction {
            val tree = orchardDao.getTree(treeId)
                ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
            val spec = ExpansionCropCatalog.orchard(tree.fruitType)
                ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
            val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
            val xp = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)

            if (!tree.isPlanted) {
                if (xp.level < spec.unlockLevel) {
                    return@withTransaction ExpansionOpResult.Failure("exp_err_level_locked")
                }
                if (player.moneyTaka < spec.plantCostTaka) {
                    return@withTransaction ExpansionOpResult.Failure("exp_err_insufficient_taka")
                }
                playerDao.updateMoney(player.moneyTaka - spec.plantCostTaka)
                orchardDao.upsert(tree.copy(isPlanted = true, plantedDay = currentDay, lastHarvestDay = currentDay))
                grantXpInternal(XpRewards.HARVEST_ORCHARD / 2L)
                ExpansionOpResult.Success("exp_toast_orchard_planted", -spec.plantCostTaka, XpRewards.HARVEST_ORCHARD / 2L)
            } else {
                if (!ExpansionCropCatalog.isOrchardReady(tree.plantedDay, tree.lastHarvestDay, currentDay, spec.regrowDays)) {
                    return@withTransaction ExpansionOpResult.Failure("exp_err_not_ready")
                }
                val unitSell = MarketPriceBoardEngine.quotedPriceTaka(spec.harvestSellTaka, spec.fruitId, currentDay, festivalMult)
                val earned = InfiniteProgressionEngine.saturatingMultiply(unitSell, spec.yieldQty.toDouble())
                playerDao.updateMoney(InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, earned))
                orchardDao.upsert(tree.copy(lastHarvestDay = currentDay))
                grantXpInternal(XpRewards.HARVEST_ORCHARD)
                ExpansionOpResult.Success("exp_toast_orchard_harvested", earned, XpRewards.HARVEST_ORCHARD)
            }
        }

    suspend fun startFactoryBatch(
        recipeId: String,
        currentGameMinute: Double,
    ): ExpansionOpResult = database.withTransaction {
        val recipe = FactoryCatalog.find(recipeId)
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val xp = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)
        if (xp.level < recipe.unlockLevel) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_level_locked")
        }
        if (player.moneyTaka < recipe.fuelFeeTaka) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_insufficient_taka")
        }
        playerDao.updateMoney(player.moneyTaka - recipe.fuelFeeTaka)
        factoryDao.upsert(
            FactoryJobEntity(
                factoryId = recipe.factoryId,
                recipeId = recipe.recipeId,
                batchCount = 1,
                startedGameMinute = currentGameMinute,
                durationMinutes = recipe.durationMinutes,
                outputItemId = recipe.outputItemId,
                outputQty = recipe.outputQty,
                status = FactoryJobEntity.STATUS_RUNNING,
            )
        )
        ExpansionOpResult.Success("exp_toast_factory_started", -recipe.fuelFeeTaka)
    }

    suspend fun collectFactoryJob(
        jobId: Long,
        currentGameMinute: Double,
        currentDay: Int,
        festivalMult: Float,
        storeInColdStorage: Boolean = false,
    ): ExpansionOpResult = database.withTransaction {
        val job = factoryDao.getJob(jobId) ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        val recipe = FactoryCatalog.find(job.recipeId)
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        if (!FactoryCatalog.isJobReady(job.startedGameMinute, job.durationMinutes, currentGameMinute)) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_not_ready")
        }
        factoryDao.upsert(job.copy(status = FactoryJobEntity.STATUS_COLLECTED))
        factoryDao.clearCollected()

        if (storeInColdStorage) {
            val totalStored = storageDao.getAllItems().sumOf { it.quantity }
            if (totalStored + job.outputQty <= FactoryCatalog.MAX_STORAGE_CAPACITY) {
                val existing = storageDao.getItem(job.outputItemId)
                storageDao.upsert(
                    StorageItemEntity(
                        itemId = job.outputItemId,
                        quantity = (existing?.quantity ?: 0) + job.outputQty,
                        preserved = true,
                    )
                )
                grantXpInternal(XpRewards.FACTORY_BATCH)
                return@withTransaction ExpansionOpResult.Success("exp_toast_stored_cold", 0L, XpRewards.FACTORY_BATCH)
            }
        }
        val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val earned = MarketPriceBoardEngine.quotedPriceTaka(recipe.processedValueTaka, recipe.outputItemId, currentDay, festivalMult)
        playerDao.updateMoney(InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, earned))
        grantXpInternal(XpRewards.FACTORY_BATCH)
        ExpansionOpResult.Success("exp_toast_factory_sold", earned, XpRewards.FACTORY_BATCH)
    }

    suspend fun sellStorageItem(itemId: String, currentDay: Int, festivalMult: Float): ExpansionOpResult =
        database.withTransaction {
            val stored = storageDao.getItem(itemId)
                ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
            if (stored.quantity <= 0) return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
            val recipe = FactoryCatalog.recipes.firstOrNull { it.outputItemId == itemId }
            val unitBase = if (recipe != null) {
                (recipe.processedValueTaka / recipe.outputQty.coerceAtLeast(1)).coerceAtLeast(1L)
            } else 100L
            val price = MarketPriceBoardEngine.quotedPriceTaka(unitBase, itemId, currentDay, festivalMult)
            val earned = InfiniteProgressionEngine.saturatingMultiply(price, stored.quantity.toDouble())
            val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
            playerDao.updateMoney(InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, earned))
            storageDao.upsert(stored.copy(quantity = 0))
            grantXpInternal(XpRewards.SELL_ORDER)
            ExpansionOpResult.Success("exp_toast_storage_sold", earned, XpRewards.SELL_ORDER)
        }

    suspend fun toggleHireWorker(workerId: String): ExpansionOpResult = database.withTransaction {
        val worker = workerDao.getWorker(workerId) ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        if (!worker.isHired) {
            val signFee = worker.dailyWageTaka * 2L
            if (player.moneyTaka < signFee) return@withTransaction ExpansionOpResult.Failure("exp_err_insufficient_taka")
            playerDao.updateMoney(player.moneyTaka - signFee)
            workerDao.upsert(worker.copy(isHired = true))
            grantXpInternal(XpRewards.HIRE_WORKER)
            ExpansionOpResult.Success("exp_toast_worker_hired", -signFee, XpRewards.HIRE_WORKER)
        } else {
            workerDao.upsert(worker.copy(isHired = false))
            ExpansionOpResult.Success("exp_toast_worker_released")
        }
    }

    suspend fun runWorkerAutomationShift(elapsedGameHours: Int): WorkerAutomationReport =
        database.withTransaction {
            val workers = workerDao.getWorkers()
            val player = playerDao.getPlayer() ?: return@withTransaction WorkerAutomationReport(0, 0, 0, 0, 0, 0)
            val report = WorkerAutomationEngine.computeReport(workers, elapsedGameHours, player.moneyTaka)
            if (report.tasksCompleted > 0) {
                val updated = InfiniteProgressionEngine.saturatingAdd(
                    (player.moneyTaka - report.wagesPaidTaka).coerceAtLeast(0L),
                    report.grossEarningsTaka,
                )
                playerDao.updateMoney(updated)
                grantXpInternal(report.xpEarned)
                metaDao.upsert(ExpansionMetaEntity("last_worker_shift_net", report.netProfitTaka.toString()))
            }
            report
        }

    suspend fun buyOrUpgradeFleetVehicle(vehicleId: String): ExpansionOpResult = database.withTransaction {
        val spec = FleetVehicleCatalog.find(vehicleId)
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        val state = fleetDao.getVehicle(vehicleId)
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val xp = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)
        if (!state.isOwned) {
            if (xp.level < spec.unlockLevel) return@withTransaction ExpansionOpResult.Failure("exp_err_level_locked")
            if (player.moneyTaka < spec.purchaseCostTaka) {
                return@withTransaction ExpansionOpResult.Failure("exp_err_insufficient_taka")
            }
            playerDao.updateMoney(player.moneyTaka - spec.purchaseCostTaka)
            fleetDao.upsert(state.copy(isOwned = true, fuelPercent = 100f))
            grantXpInternal(120L)
            ExpansionOpResult.Success("exp_toast_vehicle_bought", -spec.purchaseCostTaka, 120L)
        } else {
            val cost = FleetVehicleCatalog.upgradeCostTaka(spec, state.upgradeLevel)
            if (player.moneyTaka < cost) return@withTransaction ExpansionOpResult.Failure("exp_err_insufficient_taka")
            val nextLevel = state.upgradeLevel + 1
            playerDao.updateMoney(player.moneyTaka - cost)
            fleetDao.upsert(
                state.copy(
                    upgradeLevel = nextLevel,
                    cargoCapacity = FleetVehicleCatalog.capacityForLevel(spec, nextLevel),
                    fuelPercent = 100f,
                )
            )
            grantXpInternal(60L)
            ExpansionOpResult.Success("exp_toast_vehicle_upgraded", -cost, 60L)
        }
    }

    suspend fun recallFleetVehicle(vehicleId: String): ExpansionOpResult = database.withTransaction {
        val spec = FleetVehicleCatalog.find(vehicleId)
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        val state = fleetDao.getVehicle(vehicleId)
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        fleetDao.upsert(state.copy(posX = spec.safeRecallX, posZ = spec.safeRecallZ))
        ExpansionOpResult.Success("exp_toast_vehicle_recalled")
    }

    suspend fun stockOrHarvestHatchery(pondId: String, currentDay: Int, festivalMult: Float): ExpansionOpResult =
        database.withTransaction {
            val pond = hatcheryDao.getPond(pondId)
                ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
            val spec = HatcheryCatalog.find(pond.species)
                ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
            val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
            val xp = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)

            if (pond.stockCount <= 0) {
                if (xp.level < spec.unlockLevel) return@withTransaction ExpansionOpResult.Failure("exp_err_level_locked")
                if (player.moneyTaka < spec.stockCostTaka) {
                    return@withTransaction ExpansionOpResult.Failure("exp_err_insufficient_taka")
                }
                playerDao.updateMoney(player.moneyTaka - spec.stockCostTaka)
                hatcheryDao.upsert(pond.copy(stockCount = 10, growthProgress = 1f, isReady = true))
                ExpansionOpResult.Success("exp_toast_hatchery_stocked", -spec.stockCostTaka)
            } else {
                val earned = MarketPriceBoardEngine.quotedPriceTaka(spec.harvestSellTaka, spec.speciesId, currentDay, festivalMult)
                playerDao.updateMoney(InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, earned))
                hatcheryDao.upsert(pond.copy(stockCount = 0, growthProgress = 0f, isReady = false, lastHarvestDay = currentDay))
                grantXpInternal(XpRewards.HARVEST_HATCHERY)
                ExpansionOpResult.Success("exp_toast_hatchery_sold", earned, XpRewards.HARVEST_HATCHERY)
            }
        }

    suspend fun unlockDistrictSector(sectorId: String, currentDay: Int): ExpansionOpResult = database.withTransaction {
        val spec = DistrictSectorCatalog.find(sectorId)
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        val row = sectorDao.getSector(sectorId)
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        if (row.isUnlocked) return@withTransaction ExpansionOpResult.Failure("exp_err_already_unlocked")
        val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val xp = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)
        if (xp.level < spec.requiredPlayerLevel) return@withTransaction ExpansionOpResult.Failure("exp_err_level_locked")
        if (player.moneyTaka < spec.costTaka) return@withTransaction ExpansionOpResult.Failure("exp_err_insufficient_taka")

        playerDao.updateMoney(player.moneyTaka - spec.costTaka)
        sectorDao.upsert(row.copy(isUnlocked = true, unlockedDay = currentDay))
        grantXpInternal(XpRewards.UNLOCK_SECTOR)
        ExpansionOpResult.Success("exp_toast_sector_unlocked", -spec.costTaka, XpRewards.UNLOCK_SECTOR)
    }

    suspend fun placeFurniture(furnitureId: String, gridX: Int, gridY: Int, rotationDeg: Int = 0): ExpansionOpResult =
        database.withTransaction {
            val spec = FurnitureCatalog.find(furnitureId)
                ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
            val xp = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)
            if (xp.level < spec.unlockLevel) return@withTransaction ExpansionOpResult.Failure("exp_err_level_locked")
            val existing = furnitureDao.getPlacedFurniture()
            when (FurnitureGridValidator.validatePlacement(spec.zone, gridX, gridY, existing)) {
                FurniturePlaceResult.OutOfBounds -> return@withTransaction ExpansionOpResult.Failure("exp_err_furn_bounds")
                FurniturePlaceResult.BlockedDoorway -> return@withTransaction ExpansionOpResult.Failure("exp_err_furn_doorway")
                FurniturePlaceResult.OccupiedCell -> return@withTransaction ExpansionOpResult.Failure("exp_err_furn_occupied")
                FurniturePlaceResult.Valid -> Unit
            }
            val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
            if (player.moneyTaka < spec.costTaka) return@withTransaction ExpansionOpResult.Failure("exp_err_insufficient_taka")
            playerDao.updateMoney(player.moneyTaka - spec.costTaka)
            furnitureDao.upsert(
                FurnitureItemEntity(
                    furnitureId = spec.furnitureId,
                    zone = spec.zone,
                    gridX = gridX,
                    gridY = gridY,
                    rotationDeg = rotationDeg % 360,
                    isPlaced = true,
                )
            )
            grantXpInternal(XpRewards.PLACE_FURNITURE)
            ExpansionOpResult.Success("exp_toast_furn_placed", -spec.costTaka, XpRewards.PLACE_FURNITURE)
        }

    suspend fun resetFurnitureZone(zone: String): ExpansionOpResult = database.withTransaction {
        furnitureDao.clearZone(zone)
        ExpansionOpResult.Success("exp_toast_room_reset")
    }

    suspend fun bankDeposit(amount: Long, currentDay: Int): ExpansionOpResult = database.withTransaction {
        if (amount <= 0L) return@withTransaction ExpansionOpResult.Failure("exp_err_invalid_amount")
        val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        if (player.moneyTaka < amount) return@withTransaction ExpansionOpResult.Failure("exp_err_insufficient_taka")
        val acct = bankDao.getAccount() ?: BankAccountEntity(lastInterestDay = currentDay)
        val interest = RuralBankEngine.accruedSavingsInterest(acct.savingsBalance, currentDay - acct.lastInterestDay)
        val nextSavings = InfiniteProgressionEngine.saturatingAdd(
            InfiniteProgressionEngine.saturatingAdd(acct.savingsBalance, interest),
            amount,
        ).coerceAtMost(RuralBankEngine.MAX_SAVINGS)
        playerDao.updateMoney(player.moneyTaka - amount)
        bankDao.upsert(acct.copy(savingsBalance = nextSavings, lastInterestDay = currentDay))
        ExpansionOpResult.Success("exp_toast_bank_deposited", -amount)
    }

    suspend fun bankWithdraw(amount: Long, currentDay: Int): ExpansionOpResult = database.withTransaction {
        if (amount <= 0L) return@withTransaction ExpansionOpResult.Failure("exp_err_invalid_amount")
        val acct = bankDao.getAccount() ?: BankAccountEntity(lastInterestDay = currentDay)
        val interest = RuralBankEngine.accruedSavingsInterest(acct.savingsBalance, currentDay - acct.lastInterestDay)
        val total = InfiniteProgressionEngine.saturatingAdd(acct.savingsBalance, interest)
        if (total < amount) return@withTransaction ExpansionOpResult.Failure("exp_err_insufficient_funds")
        val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        playerDao.updateMoney(InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, amount))
        bankDao.upsert(acct.copy(savingsBalance = total - amount, lastInterestDay = currentDay))
        ExpansionOpResult.Success("exp_toast_bank_withdrawn", amount)
    }

    suspend fun bankBorrow(amount: Long, currentDay: Int): ExpansionOpResult = database.withTransaction {
        val acct = bankDao.getAccount() ?: BankAccountEntity(lastInterestDay = currentDay)
        val xp = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)
        if (!RuralBankEngine.canBorrow(acct.loanPrincipal, amount, xp.level)) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_loan_denied")
        }
        val repayTotal = RuralBankEngine.loanRepaymentTotal(amount)
        val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        playerDao.updateMoney(InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, amount))
        bankDao.upsert(
            acct.copy(
                loanPrincipal = repayTotal,
                loanDueGameDay = currentDay + RuralBankEngine.DEFAULT_LOAN_TERM_DAYS,
            )
        )
        ExpansionOpResult.Success("exp_toast_loan_taken", amount)
    }

    suspend fun bankRepay(amount: Long): ExpansionOpResult = database.withTransaction {
        if (amount <= 0L) return@withTransaction ExpansionOpResult.Failure("exp_err_invalid_amount")
        val acct = bankDao.getAccount() ?: BankAccountEntity()
        val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val maxPay = minOf(amount, player.moneyTaka)
        val (paid, remaining) = RuralBankEngine.applyRepayment(acct.loanPrincipal, maxPay)
        if (paid <= 0L) return@withTransaction ExpansionOpResult.Failure("exp_err_no_loan")
        playerDao.updateMoney(player.moneyTaka - paid)
        bankDao.upsert(acct.copy(loanPrincipal = remaining, loanDueGameDay = if (remaining == 0L) 0 else acct.loanDueGameDay))
        ExpansionOpResult.Success("exp_toast_loan_repaid", -paid)
    }

    private suspend fun grantXpInternal(baseAmount: Long) {
        if (baseAmount <= 0L) return
        val placed = furnitureDao.getPlacedFurniture()
        val comfortPct = FurnitureGridValidator.dailyXpBonusPercent(
            FurnitureGridValidator.totalComfortScore(placed),
        )
        val boosted = InfiniteProgressionEngine.saturatingMultiply(baseAmount, 1.0 + comfortPct / 100.0)
        val current = xpDao.getXp() ?: PlayerXpEntity()
        val eval = PlayerXpEngine.evaluate(InfiniteProgressionEngine.saturatingAdd(current.totalXp, boosted))
        xpDao.upsert(current.copy(totalXp = eval.totalXp, level = eval.level))
    }

    private data class Tuple5<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E,
    )
}
