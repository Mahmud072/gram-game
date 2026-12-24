package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PlayerXpDao {
    @Query("SELECT * FROM player_xp WHERE id = 1 LIMIT 1")
    fun observeXp(): Flow<PlayerXpEntity?>

    @Query("SELECT * FROM player_xp WHERE id = 1 LIMIT 1")
    suspend fun getXp(): PlayerXpEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(xp: PlayerXpEntity)
}

@Dao
interface OrchardTreeDao {
    @Query("SELECT * FROM orchard_trees ORDER BY treeId ASC")
    fun observeTrees(): Flow<List<OrchardTreeEntity>>

    @Query("SELECT * FROM orchard_trees ORDER BY treeId ASC")
    suspend fun getTrees(): List<OrchardTreeEntity>

    @Query("SELECT * FROM orchard_trees WHERE treeId = :treeId LIMIT 1")
    suspend fun getTree(treeId: String): OrchardTreeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(tree: OrchardTreeEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(trees: List<OrchardTreeEntity>)
}

@Dao
interface FactoryJobDao {
    @Query("SELECT * FROM factory_jobs WHERE status != 'COLLECTED' ORDER BY jobId DESC")
    fun observeActiveJobs(): Flow<List<FactoryJobEntity>>

    @Query("SELECT * FROM factory_jobs WHERE status != 'COLLECTED' ORDER BY jobId ASC")
    suspend fun getActiveJobs(): List<FactoryJobEntity>

    @Query("SELECT * FROM factory_jobs WHERE jobId = :jobId LIMIT 1")
    suspend fun getJob(jobId: Long): FactoryJobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(job: FactoryJobEntity): Long

    @Query("DELETE FROM factory_jobs WHERE status = 'COLLECTED'")
    suspend fun clearCollected()
}

@Dao
interface StorageItemDao {
    @Query("SELECT * FROM storage_items WHERE quantity > 0 ORDER BY itemId ASC")
    fun observeItems(): Flow<List<StorageItemEntity>>

    @Query("SELECT * FROM storage_items WHERE itemId = :itemId LIMIT 1")
    suspend fun getItem(itemId: String): StorageItemEntity?

    @Query("SELECT * FROM storage_items WHERE quantity > 0")
    suspend fun getAllItems(): List<StorageItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: StorageItemEntity)
}

@Dao
interface WorkerDao {
    @Query("SELECT * FROM workers ORDER BY dailyWageTaka ASC, workerId ASC")
    fun observeWorkers(): Flow<List<WorkerEntity>>

    @Query("SELECT * FROM workers ORDER BY dailyWageTaka ASC, workerId ASC")
    suspend fun getWorkers(): List<WorkerEntity>

    @Query("SELECT * FROM workers WHERE workerId = :workerId LIMIT 1")
    suspend fun getWorker(workerId: String): WorkerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(worker: WorkerEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(workers: List<WorkerEntity>)
}

@Dao
interface FleetVehicleDao {
    @Query("SELECT * FROM fleet_vehicles ORDER BY vehicleId ASC")
    fun observeVehicles(): Flow<List<FleetVehicleEntity>>

    @Query("SELECT * FROM fleet_vehicles ORDER BY vehicleId ASC")
    suspend fun getVehicles(): List<FleetVehicleEntity>

    @Query("SELECT * FROM fleet_vehicles WHERE vehicleId = :vehicleId LIMIT 1")
    suspend fun getVehicle(vehicleId: String): FleetVehicleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(vehicle: FleetVehicleEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(vehicles: List<FleetVehicleEntity>)
}

@Dao
interface HatcheryPondDao {
    @Query("SELECT * FROM hatchery_ponds ORDER BY pondId ASC")
    fun observePonds(): Flow<List<HatcheryPondEntity>>

    @Query("SELECT * FROM hatchery_ponds ORDER BY pondId ASC")
    suspend fun getPonds(): List<HatcheryPondEntity>

    @Query("SELECT * FROM hatchery_ponds WHERE pondId = :pondId LIMIT 1")
    suspend fun getPond(pondId: String): HatcheryPondEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pond: HatcheryPondEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(ponds: List<HatcheryPondEntity>)
}

@Dao
interface FurnitureItemDao {
    @Query("SELECT * FROM furniture_items WHERE isPlaced = 1 ORDER BY instanceId ASC")
    fun observePlacedFurniture(): Flow<List<FurnitureItemEntity>>

    @Query("SELECT * FROM furniture_items WHERE isPlaced = 1 ORDER BY instanceId ASC")
    suspend fun getPlacedFurniture(): List<FurnitureItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: FurnitureItemEntity): Long

    @Query("DELETE FROM furniture_items WHERE instanceId = :instanceId")
    suspend fun deleteById(instanceId: Long)

    @Query("DELETE FROM furniture_items WHERE zone = :zone")
    suspend fun clearZone(zone: String)
}

@Dao
interface BankAccountDao {
    @Query("SELECT * FROM bank_account WHERE accountId = 1 LIMIT 1")
    fun observeAccount(): Flow<BankAccountEntity?>

    @Query("SELECT * FROM bank_account WHERE accountId = 1 LIMIT 1")
    suspend fun getAccount(): BankAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: BankAccountEntity)
}

@Dao
interface DistrictSectorDao {
    @Query("SELECT * FROM district_sectors ORDER BY requiredPlayerLevel ASC, sectorId ASC")
    fun observeSectors(): Flow<List<DistrictSectorEntity>>

    @Query("SELECT * FROM district_sectors ORDER BY requiredPlayerLevel ASC, sectorId ASC")
    suspend fun getSectors(): List<DistrictSectorEntity>

    @Query("SELECT * FROM district_sectors WHERE sectorId = :sectorId LIMIT 1")
    suspend fun getSector(sectorId: String): DistrictSectorEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(sector: DistrictSectorEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(sectors: List<DistrictSectorEntity>)
}

@Dao
interface ExpansionMetaDao {
    @Query("SELECT * FROM expansion_meta")
    fun observeAll(): Flow<List<ExpansionMetaEntity>>

    @Query("SELECT * FROM expansion_meta")
    suspend fun getAllEntries(): List<ExpansionMetaEntity>

    @Query("SELECT metaValue FROM expansion_meta WHERE metaKey = :key LIMIT 1")
    suspend fun getValue(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: ExpansionMetaEntity)
}
