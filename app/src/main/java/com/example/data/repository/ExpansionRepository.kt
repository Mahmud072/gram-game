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
import com.example.domain.CropGrowthEngine
import com.example.domain.DistrictSectorCatalog
import com.example.domain.ExpansionCropCatalog
import com.example.domain.FactoryCatalog
import com.example.domain.FarmingBalance
import com.example.domain.FleetVehicleCatalog
import com.example.domain.FurnitureCatalog
import com.example.domain.FurnitureGridValidator
import com.example.domain.FurniturePlaceResult
import com.example.domain.GameCatalog
import com.example.domain.HatcheryCatalog
import com.example.domain.HomesteadCatalog
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.LivestockBalance
import com.example.domain.LivestockGrowthEngine
import com.example.domain.MarketPriceBoardEngine
import com.example.domain.MorningWorkerReport
import com.example.domain.PlayerXpEngine
import com.example.domain.ProgressionGraph
import com.example.domain.RuralBankEngine
import com.example.domain.UtilityEnergyEngine
import com.example.domain.SubCellFarmingEngine
import com.example.domain.WorkerAutomationEngine
import com.example.domain.WorkerAutomationReport
import com.example.domain.WorkerSettlementPlanner
import com.example.domain.WorkerTasks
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
    val unpaidWorkerIds: Set<String> = emptySet(),
    val hatcheryStartedMinutes: Map<String, Double> = emptyMap(),
    val inventoryQuantities: Map<String, Int> = emptyMap(),
    val metaMap: Map<String, String> = emptyMap(),
) {
    val xpSnapshot get() = PlayerXpEngine.evaluate(playerXp.totalXp)
    val claimedLevels get() = PlayerXpEngine.parseClaimedLevels(playerXp.claimedRoadmapLevelsCsv)
    val comfortScore get() = FurnitureGridValidator.totalComfortScore(placedFurniture)
    val restEnergyBonus get() = FurnitureGridValidator.restEnergyBonus(comfortScore)
    val dailyXpBonusPct get() = FurnitureGridValidator.dailyXpBonusPercent(comfortScore)
    val unlockedSectorIds: Set<String>
        get() = districtSectors.filter { it.isUnlocked }.map { it.sectorId }.toSet()

    fun availableFactoryInputQty(itemId: String): Int {
        val inv = inventoryQuantities[itemId] ?: 0
        val stored = storageItems.firstOrNull { it.itemId == itemId }?.quantity ?: 0
        return inv + stored
    }
}

sealed interface ExpansionOpResult {
    data class Success(val messageKey: String, val takaDelta: Long = 0L, val xpGain: Long = 0L) : ExpansionOpResult
    data class Failure(val reasonKey: String) : ExpansionOpResult
}

data class LiveWorkerActionOutcome(
    val executed: Boolean,
    val taskKey: String,
    val targetId: String,
    val itemsStored: Int = 0,
    val earnedTaka: Long = 0L,
    val plotsChanged: Boolean = false,
    val animalsChanged: Boolean = false,
)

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
    private val worldDao = database.worldDao()
    private val cropPlotDao = database.cropPlotDao()
    private val animalDao = database.animalDao()
    private val inventoryDao = database.inventoryDao()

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
        val metaDerivedFlow = metaDao.observeAll().map { entries ->
            val unpaid = entries.filter { it.metaKey.startsWith(META_UNPAID_PREFIX) && it.metaValue == "1" }
                .map { it.metaKey.removePrefix(META_UNPAID_PREFIX) }
                .toSet()
            val hatchStarts = entries.filter { it.metaKey.startsWith(META_HATCHERY_START_PREFIX) }
                .mapNotNull { e -> e.metaValue.toDoubleOrNull()?.let { e.metaKey.removePrefix(META_HATCHERY_START_PREFIX) to it } }
                .toMap()
            val allMeta = entries.associate { it.metaKey to it.metaValue }
            Triple(unpaid, hatchStarts, allMeta)
        }
        val invQtyFlow = inventoryDao.observeInventory().map { rows ->
            rows.associate { it.itemId to it.quantity }
        }
        return combine(partA, partB, metaDerivedFlow, invQtyFlow) { a, b, meta, invQty ->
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
                unpaidWorkerIds = meta.first,
                hatcheryStartedMinutes = meta.second,
                inventoryQuantities = invQty,
                metaMap = meta.third,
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
                val unlocked = sectorDao.getSectors().filter { it.isUnlocked }.map { it.sectorId }.toSet()
                val check = ProgressionGraph.checkOrchardPlant(spec, xp.level, unlocked, player.moneyTaka)
                if (!check.allowed) {
                    return@withTransaction ExpansionOpResult.Failure(check.failureReasonKey ?: "exp_err_level_locked")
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

    suspend fun buyFactorySupply(recipeId: String): ExpansionOpResult = database.withTransaction {
        val recipe = FactoryCatalog.find(recipeId)
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        if (recipe.supplyBuyCostTaka <= 0L) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        }
        val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val xp = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)
        val unlocked = sectorDao.getSectors().filter { it.isUnlocked }.map { it.sectorId }.toSet()
        if (!ProgressionGraph.isSectorUnlocked(recipe.requiredSectorId, unlocked)) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_sector_locked")
        }
        if (xp.level < recipe.unlockLevel) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_level_locked")
        }
        val totalCost = recipe.supplyBuyCostTaka * recipe.inputQty.coerceAtLeast(1)
        if (player.moneyTaka < totalCost) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_insufficient_taka")
        }
        playerDao.updateMoney(player.moneyTaka - totalCost)
        val existing = storageDao.getItem(recipe.inputItemId)
        val newQty = (existing?.quantity ?: 0) + recipe.inputQty
        storageDao.upsert(StorageItemEntity(recipe.inputItemId, newQty, preserved = true))
        ExpansionOpResult.Success("exp_toast_supply_bought", -totalCost)
    }

    suspend fun startFactoryBatch(
        recipeId: String,
        currentGameMinute: Double,
    ): ExpansionOpResult = database.withTransaction {
        val recipe = FactoryCatalog.find(recipeId)
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val xp = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)
        val unlocked = sectorDao.getSectors().filter { it.isUnlocked }.map { it.sectorId }.toSet()
        val invRow = inventoryDao.getItem(recipe.inputItemId)
        val storRow = storageDao.getItem(recipe.inputItemId)
        val availableQty = (invRow?.quantity ?: 0) + (storRow?.quantity ?: 0)
        val check = ProgressionGraph.checkFactoryStart(recipe, xp.level, unlocked, availableQty, player.moneyTaka)
        if (!check.allowed) {
            return@withTransaction ExpansionOpResult.Failure(check.failureReasonKey ?: "exp_err_level_locked")
        }

        // Atomically consume real raw ingredients from inventory first, then cold storage.
        var toConsume = recipe.inputQty
        if (invRow != null && invRow.quantity > 0 && toConsume > 0) {
            val take = minOf(invRow.quantity, toConsume)
            inventoryDao.upsert(invRow.copy(quantity = invRow.quantity - take))
            toConsume -= take
        }
        if (storRow != null && storRow.quantity > 0 && toConsume > 0) {
            val take = minOf(storRow.quantity, toConsume)
            storageDao.upsert(storRow.copy(quantity = storRow.quantity - take))
            toConsume -= take
        }

        val solarTier = metaDao.getValue(UtilityEnergyEngine.META_SOLAR_TIER)?.toIntOrNull() ?: 0
        val effectiveFuel = UtilityEnergyEngine.discountedFuelFee(recipe.fuelFeeTaka, solarTier)
        val speedPct = UtilityEnergyEngine.solarSpeedBonusPercent(solarTier)
        val effectiveDuration = (recipe.durationMinutes * (100 - speedPct) / 100.0).coerceAtLeast(1.0)
        playerDao.updateMoney(player.moneyTaka - effectiveFuel)
        factoryDao.upsert(
            FactoryJobEntity(
                factoryId = recipe.factoryId,
                recipeId = recipe.recipeId,
                batchCount = 1,
                startedGameMinute = currentGameMinute,
                durationMinutes = effectiveDuration,
                outputItemId = recipe.outputItemId,
                outputQty = recipe.outputQty,
                status = FactoryJobEntity.STATUS_RUNNING,
            )
        )
        ExpansionOpResult.Success("exp_toast_factory_started", -effectiveFuel)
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

    suspend fun toggleHireWorker(workerId: String, currentDay: Int = 1): ExpansionOpResult = database.withTransaction {
        val worker = workerDao.getWorker(workerId) ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val effectiveDay = maxOf(currentDay, worldDao.getWorld()?.currentDay ?: currentDay).coerceAtLeast(1)
        if (!worker.isHired) {
            val signFee = worker.dailyWageTaka * 2L
            val xp = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)
            val unlockedSectors = sectorDao.getSectors().filter { it.isUnlocked }.map { it.sectorId }.toSet()
            val hiredIds = workerDao.getWorkers().filter { it.isHired }.map { it.workerId }.toSet()
            val check = ProgressionGraph.checkWorkerHire(
                workerId = workerId,
                playerLevel = xp.level,
                unlockedSectorIds = unlockedSectors,
                hiredWorkerIds = hiredIds,
                moneyTaka = player.moneyTaka,
                signFeeTaka = signFee,
            )
            if (!check.allowed) {
                return@withTransaction ExpansionOpResult.Failure(check.failureReasonKey ?: "exp_err_level_locked")
            }
            playerDao.updateMoney(player.moneyTaka - signFee)
            val resumeTask = if (WorkerTasks.isPaused(worker.assignedTask)) {
                metaDao.getValue("$META_LAST_TASK_PREFIX$workerId")
                    ?.takeIf { WorkerTasks.isValidAssignable(it) }
                    ?: WorkerTasks.defaultTaskForRole(worker.role)
            } else {
                worker.assignedTask
            }
            workerDao.upsert(
                worker.copy(
                    isHired = true,
                    assignedTask = resumeTask,
                    lastReportDay = effectiveDay,
                )
            )
            metaDao.upsert(ExpansionMetaEntity("$META_UNPAID_PREFIX$workerId", "0"))
            metaDao.upsert(ExpansionMetaEntity("$META_LAST_TASK_PREFIX$workerId", resumeTask))
            grantXpInternal(XpRewards.HIRE_WORKER)
            ExpansionOpResult.Success("exp_toast_worker_hired", -signFee, XpRewards.HIRE_WORKER)
        } else {
            workerDao.upsert(worker.copy(isHired = false))
            metaDao.upsert(ExpansionMetaEntity("$META_UNPAID_PREFIX$workerId", "0"))
            ExpansionOpResult.Success("exp_toast_worker_released")
        }
    }

    suspend fun setWorkerTask(workerId: String, taskKey: String): ExpansionOpResult = database.withTransaction {
        val worker = workerDao.getWorker(workerId) ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        if (!WorkerTasks.isValidAssignable(taskKey)) return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        workerDao.upsert(worker.copy(assignedTask = taskKey))
        metaDao.upsert(ExpansionMetaEntity("$META_LAST_TASK_PREFIX$workerId", taskKey))
        metaDao.upsert(ExpansionMetaEntity("$META_UNPAID_PREFIX$workerId", "0"))
        ExpansionOpResult.Success("exp_toast_worker_task_updated")
    }

    suspend fun setWorkerPaused(workerId: String, paused: Boolean): ExpansionOpResult = database.withTransaction {
        val worker = workerDao.getWorker(workerId) ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        if (paused) {
            if (!WorkerTasks.isPaused(worker.assignedTask)) {
                metaDao.upsert(ExpansionMetaEntity("$META_LAST_TASK_PREFIX$workerId", worker.assignedTask))
            }
            workerDao.upsert(worker.copy(assignedTask = WorkerTasks.PAUSED))
            ExpansionOpResult.Success("exp_toast_worker_paused")
        } else {
            val prev = metaDao.getValue("$META_LAST_TASK_PREFIX$workerId")
                ?.takeIf { WorkerTasks.isValidAssignable(it) }
                ?: WorkerTasks.defaultTaskForRole(worker.role)
            workerDao.upsert(worker.copy(assignedTask = prev))
            metaDao.upsert(ExpansionMetaEntity("$META_UNPAID_PREFIX$workerId", "0"))
            ExpansionOpResult.Success("exp_toast_worker_resumed")
        }
    }

    /**
     * Executes a single real game action performed by a live 3D hired worker.
     * Runs atomically inside a Room transaction, never drains player energy, and safely
     * stores harvested/collected items in cold storage (falling back to market sale if full).
     */
    suspend fun executeLiveWorkerTask(
        workerId: String,
        taskKey: String,
        targetId: String,
        nowGameMinute: Double,
        currentDay: Int,
        isRaining: Boolean = false,
        festivalMult: Float = 1f,
    ): LiveWorkerActionOutcome = database.withTransaction {
        val worker = workerDao.getWorker(workerId)
            ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
        if (!worker.isHired || WorkerTasks.isPaused(worker.assignedTask)) {
            return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
        }
        val unpaid = metaDao.getValue("$META_UNPAID_PREFIX$workerId") == "1"
        if (unpaid) {
            return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
        }
        val world = worldDao.getWorld() ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
        if (!world.hasActiveSave) return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
        val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)
        val safeDay = maxOf(currentDay, world.currentDay).coerceAtLeast(1)

        when (taskKey) {
            WorkerTasks.WATER_CROPS -> {
                val plotId = targetId.removePrefix("plot_").toIntOrNull()
                    ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                val plot = cropPlotDao.getPlot(plotId)
                    ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                if ((!plot.soilPrepared && plot.cropType == null) || plot.isWatered) {
                    return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                }
                val updated = plot.copy(
                    isWatered = true,
                    wateredUntilGameMinute = safeNow + FarmingBalance.WATER_DURATION_MINUTES,
                    lastEvaluatedGameMinute = safeNow,
                    wateredMask = SubCellFarmingEngine.FULL_MASK,
                )
                cropPlotDao.upsert(updated)
                grantXpInternal(4L)
                LiveWorkerActionOutcome(true, taskKey, targetId, plotsChanged = true)
            }
            WorkerTasks.HARVEST_CROPS -> {
                val plotId = targetId.removePrefix("plot_").toIntOrNull()
                    ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                val rawPlot = cropPlotDao.getPlot(plotId)
                    ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                val evalPlot = CropGrowthEngine.evaluatePlot(
                    plot = rawPlot,
                    nowGameMinute = safeNow,
                    isRaining = isRaining,
                    seasonSpeedMultiplier = 1.0,
                ).plot
                val crop = evalPlot.cropType ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                if (!evalPlot.isReadyToHarvest) {
                    return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                }
                val def = GameCatalog.cropFor(crop)
                val qty = def.baseYield + if (evalPlot.isFertilized) def.fertilizedBonusYield else 0
                val (stored, earned) = depositToStorageOrSellLocked(def.cropItemId, qty, safeDay, festivalMult)
                cropPlotDao.upsert(
                    evalPlot.copy(
                        cropType = null,
                        plantedAtGameMinute = 0.0,
                        growthStage = 0,
                        growthProgressMinutes = 0.0,
                        isReadyToHarvest = false,
                        isFertilized = false,
                        isWatered = isRaining,
                        wateredUntilGameMinute = if (isRaining) safeNow + FarmingBalance.WATER_DURATION_MINUTES else 0.0,
                        lastEvaluatedGameMinute = safeNow,
                        wateredMask = if (isRaining) SubCellFarmingEngine.FULL_MASK else 0,
                        plantedMask = 0,
                        fertilizedMask = 0,
                        ridgedMask = 0,
                    )
                )
                grantXpInternal(8L)
                LiveWorkerActionOutcome(true, taskKey, targetId, itemsStored = stored, earnedTaka = earned, plotsChanged = true)
            }
            WorkerTasks.HARVEST_ORCHARD -> {
                val treeId = targetId.removePrefix("orchard_")
                val tree = orchardDao.getTree(treeId)
                    ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                val spec = ExpansionCropCatalog.orchard(tree.fruitType)
                    ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                if (!tree.isPlanted || !ExpansionCropCatalog.isOrchardReady(tree.plantedDay, tree.lastHarvestDay, safeDay, spec.regrowDays)) {
                    return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                }
                val (stored, earned) = depositToStorageOrSellLocked(spec.fruitId, spec.yieldQty, safeDay, festivalMult, spec.harvestSellTaka)
                orchardDao.upsert(tree.copy(lastHarvestDay = safeDay))
                grantXpInternal(10L)
                LiveWorkerActionOutcome(true, taskKey, targetId, itemsStored = stored, earnedTaka = earned)
            }
            WorkerTasks.FEED_ANIMALS -> {
                val animalId = targetId.removePrefix("animal_").toLongOrNull()
                    ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                val rawAnimal = animalDao.getAnimal(animalId)
                    ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                val animal = LivestockGrowthEngine.evaluateAnimal(rawAnimal, safeNow).animal
                if (!LivestockGrowthEngine.canFeed(animal, safeNow)) {
                    return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                }
                val feedId = HomesteadCatalog.animalFor(animal.animalType).feedItemId
                val feedRow = inventoryDao.getItem(feedId)
                if (feedRow != null && feedRow.quantity > 0) {
                    inventoryDao.upsert(feedRow.copy(quantity = feedRow.quantity - 1))
                }
                animalDao.upsert(
                    animal.copy(
                        healthCondition = 100,
                        feedStatus = 100,
                        lastFedGameMinute = safeNow,
                        fedUntilGameMinute = safeNow + LivestockBalance.FEED_DURATION_MINUTES,
                        lastEvaluatedGameMinute = safeNow,
                    )
                )
                grantXpInternal(5L)
                LiveWorkerActionOutcome(true, taskKey, targetId, animalsChanged = true)
            }
            WorkerTasks.COLLECT_PRODUCTS -> {
                val animalId = targetId.removePrefix("animal_").toLongOrNull()
                    ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                val rawAnimal = animalDao.getAnimal(animalId)
                    ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                val animal = LivestockGrowthEngine.evaluateAnimal(rawAnimal, safeNow).animal
                if (!animal.productionReady) {
                    return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                }
                val def = HomesteadCatalog.animalFor(animal.animalType)
                val qty = (def.produceYield * animal.quantity.coerceAtLeast(1)).coerceAtLeast(1)
                val (stored, earned) = depositToStorageOrSellLocked(def.produceItemId, qty, safeDay, festivalMult)
                animalDao.upsert(
                    animal.copy(
                        productionReady = false,
                        progressMinutes = 0.0,
                        lastProducedGameMinute = safeNow,
                        lastEvaluatedGameMinute = safeNow,
                    )
                )
                grantXpInternal(8L)
                LiveWorkerActionOutcome(true, taskKey, targetId, itemsStored = stored, earnedTaka = earned, animalsChanged = true)
            }
            WorkerTasks.RUN_MILL -> {
                val jobId = targetId.removePrefix("job_").toLongOrNull()
                    ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                val job = factoryDao.getJob(jobId)
                    ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                if (!FactoryCatalog.isJobReady(job.startedGameMinute, job.durationMinutes, safeNow)) {
                    return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                }
                val (stored, earned) = depositToStorageOrSellLocked(job.outputItemId, job.outputQty, safeDay, festivalMult)
                factoryDao.upsert(job.copy(status = FactoryJobEntity.STATUS_COLLECTED))
                factoryDao.clearCollected()
                grantXpInternal(XpRewards.FACTORY_BATCH)
                LiveWorkerActionOutcome(true, taskKey, targetId, itemsStored = stored, earnedTaka = earned)
            }
            WorkerTasks.SELL_SURPLUS -> {
                val itemId = targetId.removePrefix("storage_")
                val stored = storageDao.getItem(itemId)
                    ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                if (stored.quantity <= 0) {
                    return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                }
                val unitBase = estimateItemUnitSellPrice(itemId)
                val unitPrice = MarketPriceBoardEngine.quotedPriceTaka(unitBase, itemId, safeDay, festivalMult)
                val earned = InfiniteProgressionEngine.saturatingMultiply(unitPrice, stored.quantity.toDouble())
                val player = playerDao.getPlayer() ?: return@withTransaction LiveWorkerActionOutcome(false, taskKey, targetId)
                playerDao.updateMoney(InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, earned))
                storageDao.upsert(stored.copy(quantity = 0))
                grantXpInternal(XpRewards.SELL_ORDER)
                LiveWorkerActionOutcome(true, taskKey, targetId, earnedTaka = earned)
            }
            else -> LiveWorkerActionOutcome(false, taskKey, targetId)
        }
    }

    /**
     * Idempotent once-per-day morning settlement for permanent hired workers:
     * - Runs strictly once per `worker.lastReportDay < newDay`.
     * - Paused workers incur zero wage and stay resting.
     * - Active workers perform real overnight actions (water, harvest, feed, collect, mill, sell).
     * - Wages NEVER push balance below 0; unpaid workers enter `PAUSED_UNPAID` while staying hired.
     */
    suspend fun settleWorkersForNewDay(
        newDay: Int,
        nowGameMinute: Double,
        isRaining: Boolean = false,
        festivalMult: Float = 1f,
    ): MorningWorkerReport = database.withTransaction {
        val world = worldDao.getWorld() ?: return@withTransaction MorningWorkerReport(newDay = newDay)
        val player = playerDao.getPlayer() ?: return@withTransaction MorningWorkerReport(newDay = newDay)
        val safeDay = maxOf(newDay, world.currentDay).coerceAtLeast(1)
        val safeNow = maxOf(nowGameMinute, world.totalElapsedGameMinutes)

        val workers = workerDao.getWorkers()
        val eligible = workers.filter { it.isHired && it.lastReportDay < safeDay }
        if (eligible.isEmpty()) {
            return@withTransaction MorningWorkerReport(newDay = safeDay, alreadySettled = true)
        }

        val initialPlan = WorkerSettlementPlanner.planWages(
            workers = workers,
            newDay = safeDay,
            availableFundsAfterEarnings = player.moneyTaka,
        )
        var tasksCompleted = 0
        var itemsStored = 0
        var earningsTaka = 0L

        // Perform real overnight work for workers that are neither PAUSED nor UNPAID.
        val payableWorkerIds = initialPlan.decisions
            .filter { !it.shouldSkipPaused && !it.shouldPauseUnpaid }
            .map { it.workerId }
            .toSet()

        for (w in eligible) {
            if (w.workerId !in payableWorkerIds) continue
            val maxTasks = (2 + w.skillLevel.coerceAtLeast(1)).coerceAtMost(8)
            var done = 0
            while (done < maxTasks) {
                val res = performOneOvernightTaskLocked(w.assignedTask, safeNow, safeDay, isRaining, festivalMult)
                if (!res.executed) break
                done += 1
                tasksCompleted += 1
                itemsStored += res.itemsStored
                earningsTaka = InfiniteProgressionEngine.saturatingAdd(earningsTaka, res.earnedTaka)
            }
        }

        // Re-evaluate final wage charging using post-earnings balance so nobody ever goes negative.
        val freshPlayer = playerDao.getPlayer() ?: player
        val finalPlan = WorkerSettlementPlanner.planWages(
            workers = workers,
            newDay = safeDay,
            availableFundsAfterEarnings = freshPlayer.moneyTaka,
        )
        if (finalPlan.totalWagesChargedTaka > 0L) {
            playerDao.updateMoney((freshPlayer.moneyTaka - finalPlan.totalWagesChargedTaka).coerceAtLeast(0L))
        }
        val decisionsById = finalPlan.decisions.associateBy { it.workerId }
        for (w in eligible) {
            val d = decisionsById[w.workerId]
            workerDao.upsert(w.copy(lastReportDay = safeDay))
            val unpaidFlag = if (d?.shouldPauseUnpaid == true) "1" else "0"
            metaDao.upsert(ExpansionMetaEntity("$META_UNPAID_PREFIX${w.workerId}", unpaidFlag))
        }
        if (tasksCompleted > 0) {
            grantXpInternal((tasksCompleted * 6L).coerceAtMost(240L))
        }
        metaDao.upsert(
            ExpansionMetaEntity(
                "last_worker_morning_summary",
                "$safeDay:${finalPlan.activeCount}:$tasksCompleted:$itemsStored:${finalPlan.totalWagesChargedTaka}:$earningsTaka",
            )
        )
        MorningWorkerReport(
            newDay = safeDay,
            activeWorkers = finalPlan.activeCount,
            pausedWorkers = finalPlan.pausedCount,
            unpaidPausedWorkers = finalPlan.unpaidPausedCount,
            tasksCompleted = tasksCompleted,
            itemsStored = itemsStored,
            wagesPaidTaka = finalPlan.totalWagesChargedTaka,
            earningsTaka = earningsTaka,
            alreadySettled = false,
        )
    }

    private suspend fun performOneOvernightTaskLocked(
        taskKey: String,
        safeNow: Double,
        safeDay: Int,
        isRaining: Boolean,
        festivalMult: Float,
    ): LiveWorkerActionOutcome {
        return when (taskKey) {
            WorkerTasks.WATER_CROPS -> {
                val dry = cropPlotDao.getPlots().firstOrNull { (it.soilPrepared || it.cropType != null) && !it.isWatered }
                    ?: return LiveWorkerActionOutcome(false, taskKey, "")
                cropPlotDao.upsert(
                    dry.copy(
                        isWatered = true,
                        wateredUntilGameMinute = safeNow + FarmingBalance.WATER_DURATION_MINUTES,
                        lastEvaluatedGameMinute = safeNow,
                        wateredMask = SubCellFarmingEngine.FULL_MASK,
                    )
                )
                LiveWorkerActionOutcome(true, taskKey, "plot_${dry.plotId}", plotsChanged = true)
            }
            WorkerTasks.HARVEST_CROPS -> {
                val ready = cropPlotDao.getPlots().firstOrNull { it.cropType != null && it.isReadyToHarvest }
                    ?: return LiveWorkerActionOutcome(false, taskKey, "")
                val crop = ready.cropType ?: return LiveWorkerActionOutcome(false, taskKey, "")
                val def = GameCatalog.cropFor(crop)
                val qty = def.baseYield + if (ready.isFertilized) def.fertilizedBonusYield else 0
                val (stored, earned) = depositToStorageOrSellLocked(def.cropItemId, qty, safeDay, festivalMult)
                cropPlotDao.upsert(
                    ready.copy(
                        cropType = null,
                        plantedAtGameMinute = 0.0,
                        growthStage = 0,
                        growthProgressMinutes = 0.0,
                        isReadyToHarvest = false,
                        isFertilized = false,
                        isWatered = isRaining,
                        wateredUntilGameMinute = if (isRaining) safeNow + FarmingBalance.WATER_DURATION_MINUTES else 0.0,
                        lastEvaluatedGameMinute = safeNow,
                        wateredMask = if (isRaining) SubCellFarmingEngine.FULL_MASK else 0,
                        plantedMask = 0,
                        fertilizedMask = 0,
                        ridgedMask = 0,
                    )
                )
                LiveWorkerActionOutcome(true, taskKey, "plot_${ready.plotId}", itemsStored = stored, earnedTaka = earned, plotsChanged = true)
            }
            WorkerTasks.HARVEST_ORCHARD -> {
                val tree = orchardDao.getTrees().firstOrNull { t ->
                    val spec = ExpansionCropCatalog.orchard(t.fruitType)
                    spec != null && t.isPlanted && ExpansionCropCatalog.isOrchardReady(t.plantedDay, t.lastHarvestDay, safeDay, spec.regrowDays)
                } ?: return LiveWorkerActionOutcome(false, taskKey, "")
                val spec = ExpansionCropCatalog.orchard(tree.fruitType)
                    ?: return LiveWorkerActionOutcome(false, taskKey, "")
                val (stored, earned) = depositToStorageOrSellLocked(spec.fruitId, spec.yieldQty, safeDay, festivalMult, spec.harvestSellTaka)
                orchardDao.upsert(tree.copy(lastHarvestDay = safeDay))
                LiveWorkerActionOutcome(true, taskKey, "orchard_${tree.treeId}", itemsStored = stored, earnedTaka = earned)
            }
            WorkerTasks.FEED_ANIMALS -> {
                val hungry = animalDao.getAnimals().firstOrNull { LivestockGrowthEngine.canFeed(it, safeNow) }
                    ?: return LiveWorkerActionOutcome(false, taskKey, "")
                val feedId = HomesteadCatalog.animalFor(hungry.animalType).feedItemId
                val feedRow = inventoryDao.getItem(feedId)
                if (feedRow != null && feedRow.quantity > 0) {
                    inventoryDao.upsert(feedRow.copy(quantity = feedRow.quantity - 1))
                }
                animalDao.upsert(
                    hungry.copy(
                        healthCondition = 100,
                        feedStatus = 100,
                        lastFedGameMinute = safeNow,
                        fedUntilGameMinute = safeNow + LivestockBalance.FEED_DURATION_MINUTES,
                        lastEvaluatedGameMinute = safeNow,
                    )
                )
                LiveWorkerActionOutcome(true, taskKey, "animal_${hungry.animalId}", animalsChanged = true)
            }
            WorkerTasks.COLLECT_PRODUCTS -> {
                val ready = animalDao.getAnimals().firstOrNull { it.productionReady }
                    ?: return LiveWorkerActionOutcome(false, taskKey, "")
                val def = HomesteadCatalog.animalFor(ready.animalType)
                val qty = (def.produceYield * ready.quantity.coerceAtLeast(1)).coerceAtLeast(1)
                val (stored, earned) = depositToStorageOrSellLocked(def.produceItemId, qty, safeDay, festivalMult)
                animalDao.upsert(
                    ready.copy(
                        productionReady = false,
                        progressMinutes = 0.0,
                        lastProducedGameMinute = safeNow,
                        lastEvaluatedGameMinute = safeNow,
                    )
                )
                LiveWorkerActionOutcome(true, taskKey, "animal_${ready.animalId}", itemsStored = stored, earnedTaka = earned, animalsChanged = true)
            }
            WorkerTasks.RUN_MILL -> {
                val job = factoryDao.getActiveJobs().firstOrNull {
                    FactoryCatalog.isJobReady(it.startedGameMinute, it.durationMinutes, safeNow)
                } ?: return LiveWorkerActionOutcome(false, taskKey, "")
                val (stored, earned) = depositToStorageOrSellLocked(job.outputItemId, job.outputQty, safeDay, festivalMult)
                factoryDao.upsert(job.copy(status = FactoryJobEntity.STATUS_COLLECTED))
                factoryDao.clearCollected()
                LiveWorkerActionOutcome(true, taskKey, "job_${job.jobId}", itemsStored = stored, earnedTaka = earned)
            }
            WorkerTasks.SELL_SURPLUS -> {
                val item = storageDao.getAllItems().firstOrNull { it.quantity > 0 }
                    ?: return LiveWorkerActionOutcome(false, taskKey, "")
                val unitPrice = MarketPriceBoardEngine.quotedPriceTaka(estimateItemUnitSellPrice(item.itemId), item.itemId, safeDay, festivalMult)
                val earned = InfiniteProgressionEngine.saturatingMultiply(unitPrice, item.quantity.toDouble())
                val player = playerDao.getPlayer() ?: return LiveWorkerActionOutcome(false, taskKey, "")
                playerDao.updateMoney(InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, earned))
                storageDao.upsert(item.copy(quantity = 0))
                LiveWorkerActionOutcome(true, taskKey, "storage_${item.itemId}", earnedTaka = earned)
            }
            else -> LiveWorkerActionOutcome(false, taskKey, "")
        }
    }

    private suspend fun depositToStorageOrSellLocked(
        itemId: String,
        qty: Int,
        currentDay: Int,
        festivalMult: Float,
        fallbackUnitBase: Long? = null,
    ): Pair<Int, Long> {
        val safeQty = qty.coerceAtLeast(1)
        val totalStored = storageDao.getAllItems().sumOf { it.quantity }
        return if (totalStored + safeQty <= FactoryCatalog.MAX_STORAGE_CAPACITY) {
            val existing = storageDao.getItem(itemId)
            storageDao.upsert(
                StorageItemEntity(
                    itemId = itemId,
                    quantity = (existing?.quantity ?: 0) + safeQty,
                    preserved = true,
                )
            )
            safeQty to 0L
        } else {
            val unitBase = fallbackUnitBase ?: estimateItemUnitSellPrice(itemId)
            val price = MarketPriceBoardEngine.quotedPriceTaka(unitBase, itemId, currentDay, festivalMult)
            val earned = InfiniteProgressionEngine.saturatingMultiply(price, safeQty.toDouble())
            val player = playerDao.getPlayer()
            if (player != null) {
                playerDao.updateMoney(InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, earned))
            }
            0 to earned
        }
    }

    private fun estimateItemUnitSellPrice(itemId: String): Long {
        val catalogSell = GameCatalog.findItem(itemId)?.sellPrice
        if (catalogSell != null && catalogSell > 0L) return catalogSell
        val recipe = FactoryCatalog.recipes.firstOrNull { it.outputItemId == itemId }
        if (recipe != null) {
            return (recipe.processedValueTaka / recipe.outputQty.coerceAtLeast(1)).coerceAtLeast(1L)
        }
        val orchard = ExpansionCropCatalog.orchards.firstOrNull { it.fruitId == itemId }
        if (orchard != null && orchard.harvestSellTaka > 0L) return orchard.harvestSellTaka
        return 80L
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

    companion object {
        private const val META_LAST_TASK_PREFIX = "worker_last_task_"
        private const val META_UNPAID_PREFIX = "worker_unpaid_"
        private const val META_HATCHERY_START_PREFIX = "hatchery_start_"
    }

    suspend fun buyOrUpgradeFleetVehicle(vehicleId: String): ExpansionOpResult = database.withTransaction {
        val spec = FleetVehicleCatalog.find(vehicleId)
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        val state = fleetDao.getVehicle(vehicleId)
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val xp = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)
        if (!state.isOwned) {
            val unlocked = sectorDao.getSectors().filter { it.isUnlocked }.map { it.sectorId }.toSet()
            val check = ProgressionGraph.checkVehicleBuy(spec, xp.level, unlocked, player.moneyTaka)
            if (!check.allowed) return@withTransaction ExpansionOpResult.Failure(check.failureReasonKey ?: "exp_err_level_locked")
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

    suspend fun stockOrHarvestHatchery(
        pondId: String,
        currentDay: Int,
        festivalMult: Float,
        currentGameMinute: Double = 0.0,
        isMonsoonOrRain: Boolean = false,
    ): ExpansionOpResult =
        database.withTransaction {
            val pond = hatcheryDao.getPond(pondId)
                ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
            val spec = HatcheryCatalog.find(pond.species)
                ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
            val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
            val worldNow = worldDao.getWorld()?.totalElapsedGameMinutes ?: 0.0
            val safeNow = maxOf(currentGameMinute, worldNow)
            val xp = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)

            if (pond.stockCount <= 0) {
                val unlocked = sectorDao.getSectors().filter { it.isUnlocked }.map { it.sectorId }.toSet()
                val check = ProgressionGraph.checkHatcheryStock(spec, xp.level, unlocked, player.moneyTaka)
                if (!check.allowed) return@withTransaction ExpansionOpResult.Failure(check.failureReasonKey ?: "exp_err_level_locked")
                playerDao.updateMoney(player.moneyTaka - spec.stockCostTaka)
                val growMins = HatcheryCatalog.effectiveGrowMinutes(spec, isMonsoonOrRain).toDouble()
                hatcheryDao.upsert(
                    pond.copy(
                        stockCount = 10,
                        fedUntilGameMinute = safeNow + growMins,
                        growthProgress = 0f,
                        isReady = false,
                    )
                )
                metaDao.upsert(ExpansionMetaEntity("$META_HATCHERY_START_PREFIX$pondId", safeNow.toString()))
                ExpansionOpResult.Success("exp_toast_hatchery_stocked", -spec.stockCostTaka)
            } else {
                val startedAt = metaDao.getValue("$META_HATCHERY_START_PREFIX$pondId")?.toDoubleOrNull()
                val readyNow = if (startedAt != null) {
                    val growMins = HatcheryCatalog.effectiveGrowMinutes(spec, isMonsoonOrRain).toDouble()
                    safeNow >= startedAt + growMins
                } else {
                    // Legacy save safety: ponds already marked ready before timer tracking stay harvestable.
                    pond.isReady
                }
                if (!readyNow) {
                    return@withTransaction ExpansionOpResult.Failure("exp_err_not_ready")
                }
                val earned = MarketPriceBoardEngine.quotedPriceTaka(spec.harvestSellTaka, spec.speciesId, currentDay, festivalMult)
                playerDao.updateMoney(InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, earned))
                hatcheryDao.upsert(pond.copy(stockCount = 0, fedUntilGameMinute = 0.0, growthProgress = 0f, isReady = false, lastHarvestDay = currentDay))
                metaDao.upsert(ExpansionMetaEntity("$META_HATCHERY_START_PREFIX$pondId", ""))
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
        val unlocked = sectorDao.getSectors().filter { it.isUnlocked }.map { it.sectorId }.toSet()
        val check = ProgressionGraph.checkSectorUnlock(spec, xp.level, unlocked, player.moneyTaka)
        if (!check.allowed) return@withTransaction ExpansionOpResult.Failure(check.failureReasonKey ?: "exp_err_level_locked")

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
            val unlocked = sectorDao.getSectors().filter { it.isUnlocked }.map { it.sectorId }.toSet()
            val player = playerDao.getPlayer() ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
            val check = ProgressionGraph.checkFurniturePlace(spec, xp.level, unlocked, player.moneyTaka)
            if (!check.allowed && check.failureReasonKey != "exp_err_insufficient_taka") {
                return@withTransaction ExpansionOpResult.Failure(check.failureReasonKey ?: "exp_err_level_locked")
            }
            val existing = furnitureDao.getPlacedFurniture()
            when (FurnitureGridValidator.validatePlacement(spec.zone, gridX, gridY, existing)) {
                FurniturePlaceResult.OutOfBounds -> return@withTransaction ExpansionOpResult.Failure("exp_err_furn_bounds")
                FurniturePlaceResult.BlockedDoorway -> return@withTransaction ExpansionOpResult.Failure("exp_err_furn_doorway")
                FurniturePlaceResult.OccupiedCell -> return@withTransaction ExpansionOpResult.Failure("exp_err_furn_occupied")
                FurniturePlaceResult.Valid -> Unit
            }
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
