package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PlayerDao {
    @Query("SELECT * FROM player WHERE playerId = 1 LIMIT 1")
    fun observePlayer(): Flow<PlayerEntity?>

    @Query("SELECT * FROM player WHERE playerId = 1 LIMIT 1")
    suspend fun getPlayer(): PlayerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(player: PlayerEntity)

    @Query(
        "UPDATE player SET posX = :x, posY = :y, posZ = :z, yawDegrees = :yaw, lastSavedEpochMs = :epochMs WHERE playerId = 1"
    )
    suspend fun updateTransform(x: Float, y: Float, z: Float, yaw: Float, epochMs: Long)

    @Query("UPDATE player SET moneyTaka = :newBalance WHERE playerId = 1")
    suspend fun updateMoney(newBalance: Long)

    @Query("UPDATE player SET energyCondition = :energy WHERE playerId = 1")
    suspend fun updateEnergy(energy: Int)

    @Query("UPDATE player SET selectedToolId = :toolId WHERE playerId = 1")
    suspend fun updateSelectedTool(toolId: String)

    @Query("UPDATE player SET activeWaypointId = :waypointId WHERE playerId = 1")
    suspend fun updateActiveWaypoint(waypointId: String)

    @Query("UPDATE player SET energyCondition = :energy, wateringCanFreshCharges = :charges, lastWellRefreshDay = :day WHERE playerId = 1")
    suspend fun updateWellRefresh(energy: Int, charges: Int, day: Int)

    @Query("UPDATE player SET wateringCanFreshCharges = :charges WHERE playerId = 1")
    suspend fun updateWateringCanCharges(charges: Int)

    @Query("UPDATE player SET energyCondition = :energy, lastMosqueRestDay = :day WHERE playerId = 1")
    suspend fun updateMosqueRest(energy: Int, day: Int)

    @Query("UPDATE player SET petType = :petType, moneyTaka = :newBalance WHERE playerId = 1")
    suspend fun updatePetAdoption(petType: String, newBalance: Long)

    @Query("UPDATE player SET petLastFedDay = :day, energyCondition = :energy WHERE playerId = 1")
    suspend fun updatePetFed(day: Int, energy: Int)

    @Query("UPDATE player SET petLastPetDay = :day, energyCondition = :energy WHERE playerId = 1")
    suspend fun updatePetPetted(day: Int, energy: Int)

    @Query("DELETE FROM player")
    suspend fun clearAll()
}

@Dao
interface WorldDao {
    @Query("SELECT * FROM world WHERE worldId = 1 LIMIT 1")
    fun observeWorld(): Flow<WorldEntity?>

    @Query("SELECT * FROM world WHERE worldId = 1 LIMIT 1")
    suspend fun getWorld(): WorldEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(world: WorldEntity)

    @Query("DELETE FROM world")
    suspend fun clearAll()
}

@Dao
interface InventoryDao {
    @Query("SELECT * FROM inventory WHERE quantity > 0 ORDER BY category, itemId")
    fun observeInventory(): Flow<List<InventoryEntity>>

    @Query("SELECT * FROM inventory WHERE itemId = :itemId LIMIT 1")
    suspend fun getItem(itemId: String): InventoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: InventoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<InventoryEntity>)

    @Query("DELETE FROM inventory WHERE itemId = :itemId")
    suspend fun deleteItem(itemId: String)

    @Query("DELETE FROM inventory")
    suspend fun clearAll()
}

@Dao
interface CropPlotDao {
    @Query("SELECT * FROM crop_plots ORDER BY plotId ASC")
    fun observePlots(): Flow<List<CropPlotEntity>>

    @Query("SELECT * FROM crop_plots ORDER BY plotId ASC")
    suspend fun getPlots(): List<CropPlotEntity>

    @Query("SELECT * FROM crop_plots WHERE plotId = :plotId LIMIT 1")
    suspend fun getPlot(plotId: Int): CropPlotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(plot: CropPlotEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(plots: List<CropPlotEntity>)

    @Query("DELETE FROM crop_plots")
    suspend fun clearAll()
}

@Dao
interface AnimalDao {
    @Query("SELECT * FROM animals ORDER BY animalId ASC")
    fun observeAnimals(): Flow<List<AnimalEntity>>

    @Query("SELECT * FROM animals ORDER BY animalId ASC")
    suspend fun getAnimals(): List<AnimalEntity>

    @Query("SELECT * FROM animals WHERE animalId = :animalId LIMIT 1")
    suspend fun getAnimal(animalId: Long): AnimalEntity?

    @Query("SELECT * FROM animals WHERE zoneId = :zoneId ORDER BY animalId ASC")
    suspend fun getAnimalsByZone(zoneId: String): List<AnimalEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(animal: AnimalEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(animals: List<AnimalEntity>)

    @Query("DELETE FROM animals WHERE animalId = :animalId")
    suspend fun deleteById(animalId: Long)

    @Query("DELETE FROM animals")
    suspend fun clearAll()
}

@Dao
interface BuildingDao {
    @Query("SELECT * FROM buildings ORDER BY buildingId ASC")
    fun observeBuildings(): Flow<List<BuildingEntity>>

    @Query("SELECT * FROM buildings ORDER BY buildingId ASC")
    suspend fun getBuildings(): List<BuildingEntity>

    @Query("SELECT * FROM buildings WHERE buildingId = :buildingId LIMIT 1")
    suspend fun getBuilding(buildingId: String): BuildingEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(building: BuildingEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(buildings: List<BuildingEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(building: BuildingEntity)

    @Query("DELETE FROM buildings")
    suspend fun clearAll()
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY createdEpochMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<TransactionEntity>>

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(tx: TransactionEntity): Long

    @Query("DELETE FROM transactions")
    suspend fun clearAll()
}

@Dao
interface MissionDao {
    @Query("SELECT * FROM missions ORDER BY sortOrder ASC")
    fun observeMissions(): Flow<List<MissionEntity>>

    @Query("SELECT * FROM missions ORDER BY sortOrder ASC")
    suspend fun getMissions(): List<MissionEntity>

    @Query("SELECT * FROM missions WHERE missionId = :missionId LIMIT 1")
    suspend fun getMission(missionId: String): MissionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(mission: MissionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(missions: List<MissionEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(missions: List<MissionEntity>)

    @Query("DELETE FROM missions WHERE missionId = :missionId")
    suspend fun deleteById(missionId: String)

    @Query("DELETE FROM missions")
    suspend fun clearAll()
}

@Dao
interface GameSettingsDao {
    @Query("SELECT * FROM game_settings WHERE settingsId = 1 LIMIT 1")
    fun observeSettings(): Flow<GameSettingsEntity?>

    @Query("SELECT * FROM game_settings WHERE settingsId = 1 LIMIT 1")
    suspend fun getSettings(): GameSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(settings: GameSettingsEntity)
}

@Dao
interface NpcRelationshipDao {
    @Query("SELECT * FROM npc_relationships ORDER BY npcId ASC")
    fun observeAll(): Flow<List<NpcRelationshipEntity>>

    @Query("SELECT * FROM npc_relationships ORDER BY npcId ASC")
    suspend fun getAll(): List<NpcRelationshipEntity>

    @Query("SELECT * FROM npc_relationships WHERE npcId = :npcId LIMIT 1")
    suspend fun getByNpcId(npcId: String): NpcRelationshipEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(relationship: NpcRelationshipEntity)

    @Query("DELETE FROM npc_relationships")
    suspend fun clearAll()
}

@Dao
interface VehicleDao {
    @Query("SELECT * FROM vehicle_state WHERE vehicleId = :vehicleId LIMIT 1")
    fun observeVehicle(vehicleId: String = VehicleIds.BIKE_COMMUTER_125): Flow<VehicleStateEntity?>

    @Query("SELECT * FROM vehicle_state WHERE vehicleId = :vehicleId LIMIT 1")
    suspend fun getVehicle(vehicleId: String = VehicleIds.BIKE_COMMUTER_125): VehicleStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(vehicle: VehicleStateEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(vehicle: VehicleStateEntity)

    @Query(
        "UPDATE vehicle_state SET posX = :x, posZ = :z, yawDegrees = :yawDegrees, odometerMeters = :odometerMeters WHERE vehicleId = :vehicleId"
    )
    suspend fun updatePoseAndOdometer(
        x: Float,
        z: Float,
        yawDegrees: Float,
        odometerMeters: Double,
        vehicleId: String = VehicleIds.BIKE_COMMUTER_125,
    )

    @Query("UPDATE vehicle_state SET headlightOn = :headlightOn WHERE vehicleId = :vehicleId")
    suspend fun updateHeadlight(
        headlightOn: Boolean,
        vehicleId: String = VehicleIds.BIKE_COMMUTER_125,
    )

    @Query("UPDATE vehicle_state SET colorId = :colorId WHERE vehicleId = :vehicleId")
    suspend fun updateColor(
        colorId: String,
        vehicleId: String = VehicleIds.BIKE_COMMUTER_125,
    )

    @Query(
        "UPDATE vehicle_state SET posX = :x, posZ = :z, yawDegrees = :yawDegrees, odometerMeters = :odometerMeters, fuelPercent = :fuelPercent WHERE vehicleId = :vehicleId"
    )
    suspend fun updatePoseOdometerAndFuel(
        x: Float,
        z: Float,
        yawDegrees: Float,
        odometerMeters: Double,
        fuelPercent: Float,
        vehicleId: String = VehicleIds.BIKE_COMMUTER_125,
    )

    @Query("UPDATE vehicle_state SET fuelPercent = :fuelPercent WHERE vehicleId = :vehicleId")
    suspend fun updateFuel(
        fuelPercent: Float,
        vehicleId: String = VehicleIds.BIKE_COMMUTER_125,
    )

    @Query("DELETE FROM vehicle_state")
    suspend fun clearAll()
}
