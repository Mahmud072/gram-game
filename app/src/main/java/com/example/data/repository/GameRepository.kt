package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.db.AmarGramDatabase
import com.example.data.db.AnimalEntity
import com.example.data.db.BikeColors
import com.example.data.db.BikeSteeringMode
import com.example.data.db.BuildingEntity
import com.example.data.db.CameraMode
import com.example.data.db.ConstructionStatus
import com.example.data.db.CropPlotEntity
import com.example.data.db.GameSettingsEntity
import com.example.data.db.InventoryEntity
import com.example.data.db.ItemCategory
import com.example.data.db.MissionEntity
import com.example.data.db.PlayerEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionType
import com.example.data.db.VehicleStateEntity
import com.example.data.db.WeatherType
import com.example.data.db.WorldEntity
import com.example.domain.BuildingIds
import com.example.domain.EconomyResult
import com.example.domain.FarmingBalance
import com.example.domain.GameCatalog
import com.example.domain.GrowthSyncResult
import com.example.domain.ItemIds
import com.example.domain.LoadedSaveSnapshot
import com.example.domain.MissionIds
import com.example.domain.RefuelResult
import com.example.data.db.NpcRelationshipEntity
import com.example.domain.SaveStatePayload
import com.example.domain.SeasonCalendar
import com.example.domain.VillageConstants
import com.example.engine.character.MotorbikeController
import com.example.engine.world.VillageLayout
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class GameRepository(
    private val database: AmarGramDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val playerDao = database.playerDao()
    private val worldDao = database.worldDao()
    private val inventoryDao = database.inventoryDao()
    private val cropPlotDao = database.cropPlotDao()
    private val animalDao = database.animalDao()
    private val buildingDao = database.buildingDao()
    private val transactionDao = database.transactionDao()
    private val missionDao = database.missionDao()
    private val settingsDao = database.gameSettingsDao()
    private val npcRelationshipDao = database.npcRelationshipDao()
    private val vehicleDao = database.vehicleDao()

    val farming = FarmingRepository(database, ioDispatcher)
    val homestead = HomesteadRepository(database, ioDispatcher)
    val villageLife = VillageLifeRepository(database, ioDispatcher)
    val progression = ProgressionRepository(database, ioDispatcher)

    val settingsFlow: Flow<GameSettingsEntity> =
        settingsDao.observeSettings().map { it ?: GameSettingsEntity() }

    val playerFlow: Flow<PlayerEntity?> = playerDao.observePlayer()
    val worldFlow: Flow<WorldEntity?> = worldDao.observeWorld()
    val hasActiveSaveFlow: Flow<Boolean> =
        worldDao.observeWorld().map { it?.hasActiveSave == true }

    val inventoryFlow: Flow<List<InventoryEntity>> = inventoryDao.observeInventory()
    val cropPlotsFlow: Flow<List<CropPlotEntity>> = cropPlotDao.observePlots()
    val animalsFlow: Flow<List<AnimalEntity>> = animalDao.observeAnimals()
    val buildingsFlow: Flow<List<BuildingEntity>> = buildingDao.observeBuildings()
    val missionsFlow: Flow<List<MissionEntity>> = missionDao.observeMissions()
    val recentTransactionsFlow: Flow<List<TransactionEntity>> = transactionDao.observeRecent()
    val npcRelationshipsFlow: Flow<Map<String, NpcRelationshipEntity>> = villageLife.observeRelationshipsMap()
    val bikeFlow: Flow<VehicleStateEntity> =
        vehicleDao.observeVehicle().map { it ?: VehicleStateEntity() }
    val zoneUnlocksFlow = progression.zoneUnlocksFlow
    val buildingProgressionsFlow = progression.buildingProgressionsFlow
    val endlessQuestsFlow = progression.endlessQuestsFlow
    val achievementsFlow = progression.achievementsFlow
    val streakStateFlow = progression.streakStateFlow

    /**
     * Ensures singleton settings exist on first launch without creating a fake active save.
     */
    suspend fun ensureInitialized(): GameSettingsEntity = withContext(ioDispatcher) {
        database.withTransaction {
            val existing = settingsDao.getSettings()
            if (existing != null) {
                existing
            } else {
                val defaults = GameSettingsEntity()
                settingsDao.upsert(defaults)
                defaults
            }
        }
    }

    suspend fun updateSettings(transform: (GameSettingsEntity) -> GameSettingsEntity): GameSettingsEntity =
        withContext(ioDispatcher) {
            database.withTransaction {
                val current = settingsDao.getSettings() ?: GameSettingsEntity()
                val updated = sanitizeSettings(transform(current))
                settingsDao.upsert(updated)
                updated
            }
        }

    /**
     * Atomically creates a fresh village save while preserving the player's saved preferences.
     */
    suspend fun startNewGame(nowEpochMs: Long = System.currentTimeMillis()): LoadedSaveSnapshot =
        withContext(ioDispatcher) {
            database.withTransaction {
                val settings = settingsDao.getSettings() ?: GameSettingsEntity().also {
                    settingsDao.upsert(it)
                }

                playerDao.clearAll()
                worldDao.clearAll()
                inventoryDao.clearAll()
                cropPlotDao.clearAll()
                animalDao.clearAll()
                buildingDao.clearAll()
                transactionDao.clearAll()
                missionDao.clearAll()
                npcRelationshipDao.clearAll()
                vehicleDao.clearAll()

                val player = PlayerEntity(
                    playerId = PlayerEntity.SINGLETON_ID,
                    playerName = VillageConstants.DEFAULT_PLAYER_NAME,
                    posX = VillageConstants.SPAWN_X,
                    posY = VillageConstants.SPAWN_Y,
                    posZ = VillageConstants.SPAWN_Z,
                    yawDegrees = VillageConstants.SPAWN_YAW_DEGREES,
                    moneyTaka = VillageConstants.STARTING_MONEY_TAKA,
                    energyCondition = 100,
                    selectedToolId = "tool_hand",
                    lastSavedEpochMs = nowEpochMs,
                )
                val world = WorldEntity(
                    worldId = WorldEntity.SINGLETON_ID,
                    currentDay = 1,
                    timeOfDayMinutes = VillageConstants.STARTING_TIME_MINUTES,
                    weather = WeatherType.SUNNY,
                    weatherDurationLeftMinutes = 240f,
                    progressionStage = 1,
                    totalElapsedGameMinutes = VillageConstants.STARTING_TIME_MINUTES.toDouble(),
                    hasActiveSave = true,
                )
                val starterInventory = listOf(
                    InventoryEntity(ItemIds.TOOL_HAND, "item_tool_hand", 1, ItemCategory.TOOL, 0L),
                    InventoryEntity(ItemIds.TOOL_HOE, "item_tool_hoe", 1, ItemCategory.TOOL, 0L),
                    InventoryEntity(ItemIds.TOOL_WATERING_CAN, "item_tool_watering_can", 1, ItemCategory.TOOL, 0L),
                    InventoryEntity(ItemIds.TOOL_SICKLE, "item_tool_sickle", 1, ItemCategory.TOOL, 0L),
                    InventoryEntity(ItemIds.TOOL_FISHING_ROD, "item_tool_fishing_rod", 1, ItemCategory.TOOL, 0L),
                    InventoryEntity(ItemIds.SEED_RICE, "item_seed_rice", 6, ItemCategory.SEED, 12L),
                    InventoryEntity(ItemIds.SEED_POTATO, "item_seed_potato", 3, ItemCategory.SEED, 15L),
                    InventoryEntity(ItemIds.FERTILIZER_COMPOST, "item_fertilizer_compost", 2, ItemCategory.FERTILIZER, 12L),
                )
                val starterPlots = VillageLayout.cropPlotPositions.mapIndexed { index, (x, z) ->
                    CropPlotEntity(plotId = index + 1, worldX = x, worldZ = z)
                }
                val starterBuildings = listOf(
                    BuildingEntity(
                        buildingId = BuildingIds.MAIN_HOUSE,
                        buildingType = "tin_house",
                        upgradeLevel = 1,
                        constructionStatus = ConstructionStatus.BUILT,
                        worldX = VillageLayout.MAIN_HOUSE_X,
                        worldZ = VillageLayout.MAIN_HOUSE_Z,
                        rotationYDegrees = 0f,
                    ),
                    BuildingEntity(
                        buildingId = BuildingIds.COURTYARD,
                        buildingType = "courtyard_earth",
                        upgradeLevel = 1,
                        constructionStatus = ConstructionStatus.BUILT,
                        worldX = -3.5f,
                        worldZ = 18.0f,
                    ),
                    BuildingEntity(
                        buildingId = BuildingIds.OUTDOOR_KITCHEN,
                        buildingType = "outdoor_kitchen",
                        upgradeLevel = 1,
                        constructionStatus = ConstructionStatus.BUILT,
                        worldX = -10.8f,
                        worldZ = 24.5f,
                        rotationYDegrees = 15f,
                    ),
                    BuildingEntity(
                        buildingId = BuildingIds.CHICKEN_SHELTER,
                        buildingType = "chicken_shelter",
                        upgradeLevel = 0,
                        constructionStatus = ConstructionStatus.SITE,
                        worldX = VillageLayout.CHICKEN_SITE_X,
                        worldZ = VillageLayout.CHICKEN_SITE_Z,
                        rotationYDegrees = VillageLayout.CHICKEN_SITE_YAW,
                    ),
                    BuildingEntity(
                        buildingId = BuildingIds.COW_SHED,
                        buildingType = "cow_shed",
                        upgradeLevel = 0,
                        constructionStatus = ConstructionStatus.SITE,
                        worldX = VillageLayout.COW_SITE_X,
                        worldZ = VillageLayout.COW_SITE_Z,
                        rotationYDegrees = VillageLayout.COW_SITE_YAW,
                    ),
                    BuildingEntity(
                        buildingId = BuildingIds.BIKE_SHED,
                        buildingType = "bike_shed",
                        upgradeLevel = 0,
                        constructionStatus = ConstructionStatus.SITE,
                        worldX = VillageLayout.BIKE_SHED_X,
                        worldZ = VillageLayout.BIKE_SHED_Z,
                        rotationYDegrees = VillageLayout.BIKE_SHED_YAW,
                    ),
                )

                playerDao.upsert(player)
                worldDao.upsert(world)
                inventoryDao.upsertAll(starterInventory)
                cropPlotDao.upsertAll(starterPlots)
                buildingDao.upsertAll(starterBuildings)
                val starterBike = VehicleStateEntity()
                vehicleDao.upsert(starterBike)
                MissionTracker.seedFreshMissionsLocked(missionDao)
                progression.seedFreshLocked()

                LoadedSaveSnapshot(
                    player = player,
                    world = world,
                    settings = settings,
                    bike = starterBike,
                )
            }
        }

    suspend fun loadActiveSave(): LoadedSaveSnapshot? = withContext(ioDispatcher) {
        database.withTransaction {
            val world = worldDao.getWorld() ?: return@withTransaction null
            if (!world.hasActiveSave) return@withTransaction null
            val player = playerDao.getPlayer() ?: return@withTransaction null
            val settings = settingsDao.getSettings() ?: GameSettingsEntity().also {
                settingsDao.upsert(it)
            }
            // Non-destructive backfill so Milestone 1 saves also carry the starter hoe
            if (inventoryDao.getItem(ItemIds.TOOL_HOE) == null) {
                inventoryDao.upsert(
                    InventoryEntity(ItemIds.TOOL_HOE, "item_tool_hoe", 1, ItemCategory.TOOL, 0L)
                )
            }
            if (inventoryDao.getItem(ItemIds.TOOL_SICKLE) == null) {
                inventoryDao.upsert(
                    InventoryEntity(ItemIds.TOOL_SICKLE, "item_tool_sickle", 1, ItemCategory.TOOL, 0L)
                )
            }
            if (inventoryDao.getItem(ItemIds.TOOL_FISHING_ROD) == null) {
                inventoryDao.upsert(
                    InventoryEntity(ItemIds.TOOL_FISHING_ROD, "item_tool_fishing_rod", 1, ItemCategory.TOOL, 0L)
                )
            }
            farming.evaluateAndPersistAllLocked(
                nowGameMinute = world.totalElapsedGameMinutes,
                isRaining = world.weather == WeatherType.RAINY,
                currentDay = world.currentDay,
            )
            homestead.evaluateAndPersistAllLocked(world.totalElapsedGameMinutes)
            MissionTracker.backfillAndReconcileLocked(database)
            buildingDao.insertIgnore(
                BuildingEntity(
                    buildingId = BuildingIds.BIKE_SHED,
                    buildingType = "bike_shed",
                    upgradeLevel = 0,
                    constructionStatus = ConstructionStatus.SITE,
                    worldX = VillageLayout.BIKE_SHED_X,
                    worldZ = VillageLayout.BIKE_SHED_Z,
                    rotationYDegrees = VillageLayout.BIKE_SHED_YAW,
                )
            )
            val bike = vehicleDao.getVehicle() ?: VehicleStateEntity().also {
                vehicleDao.insertIgnore(it)
            }
            LoadedSaveSnapshot(player = player, world = world, settings = settings, bike = bike)
        }
    }

    /**
     * Atomically saves player transform and world clock/weather without rewriting static rows.
     */
    suspend fun saveProgress(
        payload: SaveStatePayload,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Boolean = withContext(ioDispatcher) {
        if (!payload.posX.isFinite() || !payload.posY.isFinite() || !payload.posZ.isFinite() || !payload.yawDegrees.isFinite()) {
            return@withContext false
        }
        database.withTransaction {
            val existingWorld = worldDao.getWorld() ?: return@withTransaction false
            val existingPlayer = playerDao.getPlayer() ?: return@withTransaction false
            val clampedX = payload.posX.coerceIn(-VillageConstants.PLAYABLE_HALF_BOUND, VillageConstants.PLAYABLE_HALF_BOUND)
            val clampedZ = payload.posZ.coerceIn(-VillageConstants.PLAYABLE_HALF_BOUND, VillageConstants.PLAYABLE_HALF_BOUND)
            val normalizedYaw = ((payload.yawDegrees % 360f) + 360f) % 360f
            val normalizedTime = ((payload.timeOfDayMinutes % 1440f) + 1440f) % 1440f

            playerDao.updateTransform(
                x = clampedX,
                y = payload.posY.coerceIn(-5f, 30f),
                z = clampedZ,
                yaw = normalizedYaw,
                epochMs = nowEpochMs,
            )
            worldDao.upsert(
                existingWorld.copy(
                    currentDay = payload.currentDay.coerceAtLeast(1),
                    timeOfDayMinutes = normalizedTime,
                    weather = payload.weather,
                    weatherDurationLeftMinutes = payload.weatherDurationLeftMinutes.coerceAtLeast(1f),
                    totalElapsedGameMinutes = payload.totalElapsedGameMinutes.coerceAtLeast(existingWorld.totalElapsedGameMinutes),
                    hasActiveSave = true,
                )
            )
            // Keep money non-negative defensively
            if (existingPlayer.moneyTaka < 0L) {
                playerDao.updateMoney(0L)
            }
            true
        }
    }

    suspend fun updateSelectedTool(toolId: String) = withContext(ioDispatcher) {
        if (toolId.isBlank() || toolId.length > 48) return@withContext
        playerDao.updateSelectedTool(toolId)
    }

    suspend fun updateActiveWaypoint(waypointId: String) = withContext(ioDispatcher) {
        val normalized = com.example.domain.WaypointCatalog.normalizeId(waypointId)
        playerDao.updateActiveWaypoint(normalized)
    }

    suspend fun saveBikePose(
        x: Float,
        z: Float,
        yawDegrees: Float,
        odometerMeters: Double,
        fuelPercent: Float? = null,
    ) = withContext(ioDispatcher) {
        if (!x.isFinite() || !z.isFinite() || !yawDegrees.isFinite() || !odometerMeters.isFinite()) {
            return@withContext
        }
        val clampedX = x.coerceIn(-VillageConstants.PLAYABLE_HALF_BOUND, VillageConstants.PLAYABLE_HALF_BOUND)
        val clampedZ = z.coerceIn(-VillageConstants.PLAYABLE_HALF_BOUND, VillageConstants.PLAYABLE_HALF_BOUND)
        val normalizedYaw = ((yawDegrees % 360f) + 360f) % 360f
        val safeOdo = odometerMeters.coerceAtLeast(0.0)
        val safeFuel = fuelPercent?.takeIf { it.isFinite() }?.coerceIn(0f, MotorbikeController.MAX_FUEL_PERCENT)
        database.withTransaction {
            val existing = vehicleDao.getVehicle()
            if (existing == null) {
                vehicleDao.insertIgnore(
                    VehicleStateEntity(
                        posX = clampedX,
                        posZ = clampedZ,
                        yawDegrees = normalizedYaw,
                        odometerMeters = safeOdo,
                        fuelPercent = safeFuel ?: MotorbikeController.MAX_FUEL_PERCENT,
                    )
                )
            } else if (safeFuel != null) {
                vehicleDao.updatePoseOdometerAndFuel(
                    x = clampedX,
                    z = clampedZ,
                    yawDegrees = normalizedYaw,
                    odometerMeters = safeOdo.coerceAtLeast(existing.odometerMeters),
                    fuelPercent = safeFuel,
                )
            } else {
                vehicleDao.updatePoseAndOdometer(
                    x = clampedX,
                    z = clampedZ,
                    yawDegrees = normalizedYaw,
                    odometerMeters = safeOdo.coerceAtLeast(existing.odometerMeters),
                )
            }
        }
    }

    /**
     * Atomically tops up the motorbike fuel tank to 100%, deducts the exact Taka cost,
     * and logs a BUY transaction for [ItemIds.SERVICE_FUEL_REFILL].
     */
    suspend fun refuelBike(
        nowEpochMs: Long = System.currentTimeMillis(),
        currentFuelPercent: Float? = null,
    ): RefuelResult = withContext(ioDispatcher) {
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction RefuelResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction RefuelResult.NoActiveSave
            val existingBike = vehicleDao.getVehicle()
            val storedFuel = existingBike?.fuelPercent ?: MotorbikeController.MAX_FUEL_PERCENT
            val effectiveFuel = currentFuelPercent
                ?.takeIf { it.isFinite() }
                ?.coerceIn(0f, MotorbikeController.MAX_FUEL_PERCENT)
                ?: storedFuel.takeIf { it.isFinite() }?.coerceIn(0f, MotorbikeController.MAX_FUEL_PERCENT)
                ?: MotorbikeController.MAX_FUEL_PERCENT
            val cost = MotorbikeController.computeRefuelCostTaka(effectiveFuel)
            if (cost <= 0L) {
                return@withTransaction RefuelResult.AlreadyFull
            }
            if (player.moneyTaka < cost) {
                return@withTransaction RefuelResult.InsufficientFunds(player.moneyTaka, cost)
            }
            val newBalance = player.moneyTaka - cost
            playerDao.updateMoney(newBalance)
            if (existingBike == null) {
                vehicleDao.insertIgnore(VehicleStateEntity(fuelPercent = MotorbikeController.MAX_FUEL_PERCENT))
            } else {
                vehicleDao.updateFuel(MotorbikeController.MAX_FUEL_PERCENT)
            }
            transactionDao.insert(
                TransactionEntity(
                    transactionType = TransactionType.BUY,
                    itemId = ItemIds.SERVICE_FUEL_REFILL,
                    quantity = 1,
                    totalAmount = cost,
                    gameDay = world.currentDay,
                    gameTimeMinutes = world.timeOfDayMinutes,
                    createdEpochMs = nowEpochMs,
                )
            )
            RefuelResult.Success(costTaka = cost, newBalance = newBalance)
        }
    }

    suspend fun updateBikeHeadlight(headlightOn: Boolean) = withContext(ioDispatcher) {
        database.withTransaction {
            if (vehicleDao.getVehicle() == null) {
                vehicleDao.insertIgnore(VehicleStateEntity(headlightOn = headlightOn))
            } else {
                vehicleDao.updateHeadlight(headlightOn)
            }
        }
    }

    suspend fun updateBikeColor(colorId: String) = withContext(ioDispatcher) {
        val safeColor = BikeColors.normalize(colorId)
        database.withTransaction {
            if (vehicleDao.getVehicle() == null) {
                vehicleDao.insertIgnore(VehicleStateEntity(colorId = safeColor))
            } else {
                vehicleDao.updateColor(safeColor)
            }
        }
    }

    /**
     * Atomically persists overnight sleep, restores energy to 100, and evaluates crop growth
     * across the elapsed watered window (including rain on the new morning).
     */
    suspend fun restAndAdvanceWorld(
        payload: SaveStatePayload,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): GrowthSyncResult? = withContext(ioDispatcher) {
        if (!payload.posX.isFinite() || !payload.posY.isFinite() || !payload.posZ.isFinite() || !payload.yawDegrees.isFinite()) {
            return@withContext null
        }
        database.withTransaction {
            val existingWorld = worldDao.getWorld() ?: return@withTransaction null
            val existingPlayer = playerDao.getPlayer() ?: return@withTransaction null
            val clampedX = payload.posX.coerceIn(-VillageConstants.PLAYABLE_HALF_BOUND, VillageConstants.PLAYABLE_HALF_BOUND)
            val clampedZ = payload.posZ.coerceIn(-VillageConstants.PLAYABLE_HALF_BOUND, VillageConstants.PLAYABLE_HALF_BOUND)
            val normalizedYaw = ((payload.yawDegrees % 360f) + 360f) % 360f
            val normalizedTime = ((payload.timeOfDayMinutes % 1440f) + 1440f) % 1440f
            val newTotalMinutes = payload.totalElapsedGameMinutes.coerceAtLeast(existingWorld.totalElapsedGameMinutes)

            playerDao.updateTransform(clampedX, payload.posY.coerceIn(-5f, 30f), clampedZ, normalizedYaw, nowEpochMs)
            playerDao.updateEnergy(FarmingBalance.ENERGY_MAX)
            if (existingPlayer.moneyTaka < 0L) {
                playerDao.updateMoney(0L)
            }
            worldDao.upsert(
                existingWorld.copy(
                    currentDay = payload.currentDay.coerceAtLeast(1),
                    timeOfDayMinutes = normalizedTime,
                    weather = payload.weather,
                    weatherDurationLeftMinutes = payload.weatherDurationLeftMinutes.coerceAtLeast(1f),
                    totalElapsedGameMinutes = newTotalMinutes,
                    hasActiveSave = true,
                )
            )
            val cropSync = farming.evaluateAndPersistAllLocked(
                nowGameMinute = newTotalMinutes,
                isRaining = payload.weather == WeatherType.RAINY,
                currentDay = payload.currentDay.coerceAtLeast(1),
            )
            val livestockSync = homestead.evaluateAndPersistAllLocked(newTotalMinutes)
            cropSync.copy(livestockNewlyReadyCount = livestockSync.newlyReadyCount)
        }
    }

    /**
     * Transaction-safe item purchase used by Milestone 2+ market and verified in M1 tests.
     * Prevents invalid quantities, duplicate item rows, and negative player balances.
     */
    suspend fun buyItem(
        itemId: String,
        itemNameKey: String,
        category: ItemCategory,
        quantity: Int,
        unitBuyPrice: Long,
        unitSellPrice: Long,
        maxOwned: Int? = GameCatalog.findItem(itemId)?.maxOwned,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): EconomyResult = withContext(ioDispatcher) {
        if (itemId.isBlank() || quantity <= 0 || unitBuyPrice < 0L || unitSellPrice < 0L) {
            return@withContext EconomyResult.InvalidInput
        }
        val totalCost = runCatching { Math.multiplyExact(unitBuyPrice, quantity.toLong()) }
            .getOrElse { return@withContext EconomyResult.InvalidInput }

        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction EconomyResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction EconomyResult.NoActiveSave
            val existing = inventoryDao.getItem(itemId)
            val currentQty = existing?.quantity ?: 0
            if (maxOwned != null && currentQty.toLong() + quantity.toLong() > maxOwned.toLong()) {
                return@withTransaction EconomyResult.AlreadyOwned
            }
            if (player.moneyTaka < totalCost) {
                return@withTransaction EconomyResult.InsufficientFunds(player.moneyTaka, totalCost)
            }
            val updatedQty = runCatching { Math.addExact(currentQty, quantity) }
                .getOrElse { return@withTransaction EconomyResult.InvalidInput }
            val newBalance = player.moneyTaka - totalCost
            playerDao.updateMoney(newBalance)
            inventoryDao.upsert(
                InventoryEntity(
                    itemId = itemId,
                    itemNameKey = itemNameKey,
                    quantity = updatedQty,
                    category = category,
                    unitSellPrice = unitSellPrice,
                )
            )
            transactionDao.insert(
                TransactionEntity(
                    transactionType = TransactionType.BUY,
                    itemId = itemId,
                    quantity = quantity,
                    totalAmount = totalCost,
                    gameDay = world.currentDay,
                    gameTimeMinutes = world.timeOfDayMinutes,
                    createdEpochMs = nowEpochMs,
                )
            )
            EconomyResult.Success(newBalance = newBalance, totalAmount = totalCost)
        }
    }

    /**
     * Transaction-safe item sale. Rejects zero/negative quantities or selling more than owned.
     */
    suspend fun sellItem(
        itemId: String,
        quantity: Int,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): EconomyResult = withContext(ioDispatcher) {
        if (itemId.isBlank() || quantity <= 0) return@withContext EconomyResult.InvalidInput

        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction EconomyResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction EconomyResult.NoActiveSave
            val existing = inventoryDao.getItem(itemId)
            if (existing == null || existing.quantity < quantity) {
                return@withTransaction EconomyResult.InsufficientStock(existing?.quantity ?: 0, quantity)
            }
            if (existing.unitSellPrice <= 0L) {
                return@withTransaction EconomyResult.NotSellable
            }
            val effectiveUnitPrice = SeasonCalendar.effectiveSellPrice(
                itemId = existing.itemId,
                baseSellPrice = existing.unitSellPrice,
                day = world.currentDay,
            )
            val baseEarned = runCatching { Math.multiplyExact(effectiveUnitPrice, quantity.toLong()) }
                .getOrElse { return@withTransaction EconomyResult.InvalidInput }
            val hasMegaHaat = database.zoneUnlockDao()
                .getZone(com.example.domain.ZoneIds.EAST_MEGA_HAAT)?.isUnlocked == true
            val totalEarned = if (hasMegaHaat) {
                com.example.domain.InfiniteProgressionEngine.saturatingMultiply(
                    baseEarned,
                    com.example.engine.world.EastHaatLayout.WHOLESALE_SELL_MULTIPLIER,
                ).coerceAtLeast(baseEarned)
            } else {
                baseEarned
            }
            val remaining = existing.quantity - quantity
            if (remaining == 0) {
                inventoryDao.deleteItem(itemId)
            } else {
                inventoryDao.upsert(existing.copy(quantity = remaining))
            }
            val newBalance = com.example.domain.InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, totalEarned)
            playerDao.updateMoney(newBalance)
            transactionDao.insert(
                TransactionEntity(
                    transactionType = TransactionType.SELL,
                    itemId = itemId,
                    quantity = quantity,
                    totalAmount = totalEarned,
                    gameDay = world.currentDay,
                    gameTimeMinutes = world.timeOfDayMinutes,
                    createdEpochMs = nowEpochMs,
                )
            )
            val completed = buildList {
                MissionTracker.incrementMissionLocked(missionDao, MissionIds.BAZAR_TRADER, 1)?.let { add(it) }
                if (SeasonCalendar.isHaatDay(world.currentDay)) {
                    MissionTracker.incrementMissionLocked(missionDao, MissionIds.HAAT_DAY_TRADER, 1)?.let { add(it) }
                }
            }
            EconomyResult.Success(
                newBalance = newBalance,
                totalAmount = totalEarned,
                completedMissionIds = completed,
            )
        }
    }

    /**
     * Buys a hot cup of rural tea at the roadside Tea Stall to restore light farming energy.
     */
    suspend fun buyTeaAtStall(nowEpochMs: Long = System.currentTimeMillis()): EconomyResult =
        withContext(ioDispatcher) {
            database.withTransaction {
                val player = playerDao.getPlayer() ?: return@withTransaction EconomyResult.NoActiveSave
                val world = worldDao.getWorld() ?: return@withTransaction EconomyResult.NoActiveSave
                if (player.energyCondition >= FarmingBalance.ENERGY_MAX) {
                    return@withTransaction EconomyResult.EnergyFull
                }
                val cost = FarmingBalance.TEA_PRICE_TAKA
                if (player.moneyTaka < cost) {
                    return@withTransaction EconomyResult.InsufficientFunds(player.moneyTaka, cost)
                }
                val newBalance = player.moneyTaka - cost
                val newEnergy = (player.energyCondition + FarmingBalance.TEA_ENERGY_RESTORE)
                    .coerceAtMost(FarmingBalance.ENERGY_MAX)
                playerDao.updateMoney(newBalance)
                playerDao.updateEnergy(newEnergy)
                transactionDao.insert(
                    TransactionEntity(
                        transactionType = TransactionType.BUY,
                        itemId = ItemIds.SERVICE_TEA_CUP,
                        quantity = 1,
                        totalAmount = cost,
                        gameDay = world.currentDay,
                        gameTimeMinutes = world.timeOfDayMinutes,
                        createdEpochMs = nowEpochMs,
                    )
                )
                EconomyResult.Success(newBalance = newBalance, totalAmount = cost)
            }
        }

    private fun sanitizeSettings(s: GameSettingsEntity): GameSettingsEntity = s.copy(
        thirdPersonDistance = s.thirdPersonDistance.coerceIn(
            VillageConstants.MIN_TPS_DISTANCE,
            VillageConstants.MAX_TPS_DISTANCE,
        ),
        musicVolume = s.musicVolume.coerceIn(0f, 1f),
        sfxVolume = s.sfxVolume.coerceIn(0f, 1f),
        controlSensitivity = s.controlSensitivity.coerceIn(0.4f, 2.0f),
        cameraMode = if (s.cameraMode in CameraMode.entries) s.cameraMode else CameraMode.THIRD_PERSON,
        bikeSteeringMode = BikeSteeringMode.normalize(s.bikeSteeringMode),
    )
}
