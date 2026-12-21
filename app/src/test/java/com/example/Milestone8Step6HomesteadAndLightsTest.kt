package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioCue
import com.example.audio.VillageAudioManager
import com.example.data.db.AmarGramDatabase
import com.example.data.db.BuildingEntity
import com.example.data.db.ConstructionStatus
import com.example.data.db.GraphicsQuality
import com.example.data.db.InventoryEntity
import com.example.data.db.TransactionType
import com.example.data.db.VehicleStateEntity
import com.example.data.repository.GameRepository
import com.example.domain.BuildingActionResult
import com.example.domain.BuildingIds
import com.example.domain.GameCatalog
import com.example.domain.HomesteadCatalog
import com.example.domain.ItemIds
import com.example.domain.VillageConstants
import com.example.engine.atmosphere.NightLightingPlanner
import com.example.engine.character.MotorbikeController
import com.example.engine.render.VillageAssetLoader
import com.example.engine.render.VillageLodPolicy
import com.example.engine.world.AabbCollider
import com.example.engine.world.VillageDressingLayout
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone8Step6HomesteadAndLightsTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext<Application>()
    }

    private suspend fun grantItem(db: AmarGramDatabase, itemId: String, quantity: Int) {
        val def = GameCatalog.findItem(itemId) ?: error("Unknown item: $itemId")
        val existing = db.inventoryDao().getItem(itemId)
        db.inventoryDao().upsert(
            InventoryEntity(
                itemId = def.itemId,
                itemNameKey = def.nameKey,
                quantity = (existing?.quantity ?: 0) + quantity,
                category = def.category,
                unitSellPrice = def.sellPrice,
            ),
        )
    }

    private fun AabbCollider.containsXZ(x: Float, z: Float, margin: Float = 0f): Boolean =
        x >= minX - margin && x <= maxX + margin && z >= minZ - margin && z <= maxZ + margin

    @Test
    fun mainHouseUpgradesToL4DuplexAndPersistsAndStopsAtMax() = runTest {
        val dbName = "amar_gram_step6_duplex_test.db"
        app.deleteDatabase(dbName)
        val db = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
            repo.startNewGame(nowEpochMs = 1_000L)
            db.playerDao().updateMoney(10_000L)

            // L1 -> L2
            grantItem(db, ItemIds.MAT_BAMBOO, 8)
            grantItem(db, ItemIds.MAT_BRICK, 10)
            grantItem(db, ItemIds.MAT_TIN, 4)
            assertTrue(repo.homestead.upgradeOrBuildBuilding(BuildingIds.MAIN_HOUSE, 2_000L) is BuildingActionResult.Success)

            // L2 -> L3
            grantItem(db, ItemIds.MAT_BRICK, 18)
            grantItem(db, ItemIds.MAT_TIN, 4)
            assertTrue(repo.homestead.upgradeOrBuildBuilding(BuildingIds.MAIN_HOUSE, 3_000L) is BuildingActionResult.Success)

            // L3 -> L4 missing materials rejected cleanly
            assertTrue(repo.homestead.upgradeOrBuildBuilding(BuildingIds.MAIN_HOUSE) is BuildingActionResult.MissingMaterials)
            val moneyBeforeL4 = db.playerDao().getPlayer()!!.moneyTaka
            assertEquals(6_300L, moneyBeforeL4)

            // L3 -> L4 succeeds (4200 Taka, 8 bamboo, 24 brick, 4 tin)
            grantItem(db, ItemIds.MAT_BAMBOO, 8)
            grantItem(db, ItemIds.MAT_BRICK, 24)
            grantItem(db, ItemIds.MAT_TIN, 4)
            val res = repo.homestead.upgradeOrBuildBuilding(BuildingIds.MAIN_HOUSE, 4_000L) as BuildingActionResult.Success
            assertFalse(res.isNewConstruction)
            assertEquals(4, res.building.upgradeLevel)
            assertEquals("duplex_house_l4", res.building.buildingType)
            assertEquals(2_100L, res.newBalance)
            assertEquals(4, db.worldDao().getWorld()!!.progressionStage)
            assertEquals(12, HomesteadCatalog.maxLevelFor(BuildingIds.MAIN_HOUSE))
            assertTrue(repo.homestead.upgradeOrBuildBuilding(BuildingIds.MAIN_HOUSE) is BuildingActionResult.InsufficientFunds)
            db.close()

            // Reopen database and confirm L4 duplex persists
            val reopened = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
                .allowMainThreadQueries()
                .build()
            try {
                val house = reopened.buildingDao().getBuilding(BuildingIds.MAIN_HOUSE)
                assertNotNull(house)
                assertEquals(4, house!!.upgradeLevel)
                assertEquals("duplex_house_l4", house.buildingType)
                assertEquals(ConstructionStatus.BUILT, house.constructionStatus)
                assertEquals(4, reopened.worldDao().getWorld()!!.progressionStage)
            } finally {
                reopened.close()
            }
        } finally {
            app.deleteDatabase(dbName)
        }
    }

    @Test
    fun bikeShedBuildsFromSiteBackfillsLegacySaveAndPersists() = runTest {
        val dbName = "amar_gram_step6_bikeshed_test.db"
        app.deleteDatabase(dbName)
        val db = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
            repo.startNewGame(nowEpochMs = 1_000L)
            assertEquals(6, db.buildingDao().getBuildings().size)
            val initial = db.buildingDao().getBuilding(BuildingIds.BIKE_SHED)
            assertNotNull(initial)
            assertEquals(ConstructionStatus.SITE, initial!!.constructionStatus)
            assertEquals(0, initial.upgradeLevel)

            // Simulate a legacy v6 save without bike_shed row and verify loadActiveSave backfills it
            db.openHelper.writableDatabase.execSQL("DELETE FROM buildings WHERE buildingId = 'bike_shed'")
            assertEquals(5, db.buildingDao().getBuildings().size)
            val loaded = repo.loadActiveSave()
            assertNotNull(loaded)
            assertEquals(6, db.buildingDao().getBuildings().size)
            val backfilled = db.buildingDao().getBuilding(BuildingIds.BIKE_SHED)
            assertNotNull(backfilled)
            assertEquals(ConstructionStatus.SITE, backfilled!!.constructionStatus)

            // Build L0 -> L1 (480 Taka, 4 bamboo, 4 brick, 3 tin)
            val startMoney = db.playerDao().getPlayer()!!.moneyTaka
            grantItem(db, ItemIds.MAT_BAMBOO, 4)
            grantItem(db, ItemIds.MAT_BRICK, 4)
            grantItem(db, ItemIds.MAT_TIN, 3)
            val built = repo.homestead.upgradeOrBuildBuilding(BuildingIds.BIKE_SHED, 2_000L) as BuildingActionResult.Success
            assertTrue(built.isNewConstruction)
            assertEquals(1, built.building.upgradeLevel)
            assertEquals("bike_shed", built.building.buildingType)
            assertEquals(ConstructionStatus.BUILT, built.building.constructionStatus)
            assertEquals(startMoney - 480L, built.newBalance)
            assertEquals(10, HomesteadCatalog.maxLevelFor(BuildingIds.BIKE_SHED))
            assertTrue(repo.homestead.upgradeOrBuildBuilding(BuildingIds.BIKE_SHED) is BuildingActionResult.MissingMaterials)

            val txs = repo.recentTransactionsFlow.first()
            assertTrue(txs.any { it.transactionType == TransactionType.UPGRADE && it.itemId == ItemIds.UPGRADE_BIKE_SHED })
            db.close()

            val reopened = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
                .allowMainThreadQueries()
                .build()
            try {
                val persisted = reopened.buildingDao().getBuilding(BuildingIds.BIKE_SHED)
                assertNotNull(persisted)
                assertEquals(ConstructionStatus.BUILT, persisted!!.constructionStatus)
                assertEquals(1, persisted.upgradeLevel)
            } finally {
                reopened.close()
            }
        } finally {
            app.deleteDatabase(dbName)
        }
    }

    @Test
    fun duplexAndBikeShedCollidersLeavePlayerAndBikeSpawnClear() {
        val allBuilt = listOf(
            BuildingEntity(
                buildingId = BuildingIds.MAIN_HOUSE,
                buildingType = "duplex_house_l4",
                upgradeLevel = 4,
                constructionStatus = ConstructionStatus.BUILT,
                worldX = VillageLayout.MAIN_HOUSE_X,
                worldZ = VillageLayout.MAIN_HOUSE_Z,
                rotationYDegrees = 0f,
            ),
            BuildingEntity(
                buildingId = BuildingIds.BIKE_SHED,
                buildingType = "bike_shed",
                upgradeLevel = 1,
                constructionStatus = ConstructionStatus.BUILT,
                worldX = VillageLayout.BIKE_SHED_X,
                worldZ = VillageLayout.BIKE_SHED_Z,
                rotationYDegrees = VillageLayout.BIKE_SHED_YAW,
            ),
        )
        val colliders = VillageLayout.activeCollidersFor(allBuilt)
        assertEquals(VillageLayout.staticColliders.size + 1 + VillageLayout.bikeShedColliders.size, colliders.size)
        assertTrue(VillageLayout.bikeShedColliders.all { !it.blocksCamera })

        // Player spawn must stay clear
        assertFalse(
            "Player spawn overlaps built collider",
            colliders.any { it.containsXZ(VillageConstants.SPAWN_X, VillageConstants.SPAWN_Z, VillageConstants.PLAYER_RADIUS) },
        )

        // Bike spawn & straight ride-out lane (-Z toward courtyard gate) must stay clear
        val rideOutSpots = listOf(
            VehicleStateEntity.DEFAULT_BIKE_X to VehicleStateEntity.DEFAULT_BIKE_Z,
            1.2f to 18.0f,
            1.2f to 16.0f,
            1.2f to 14.0f,
        )
        for ((x, z) in rideOutSpots) {
            assertFalse(
                "Bike bay / ride-out ($x, $z) overlaps collider",
                colliders.any { it.containsXZ(x, z, 0.45f) },
            )
        }

        // Placing bike safely at default spawn must not displace it when bike shed is built
        val bike = MotorbikeController()
        bike.placeSafelyAt(
            VehicleStateEntity.DEFAULT_BIKE_X,
            VehicleStateEntity.DEFAULT_BIKE_Z,
            VehicleStateEntity.DEFAULT_BIKE_YAW_DEGREES,
            colliders,
        )
        assertEquals(
            "Bike was displaced by bike shed colliders",
            0f,
            hypot(bike.x - VehicleStateEntity.DEFAULT_BIKE_X, bike.z - VehicleStateEntity.DEFAULT_BIKE_Z),
            0.05f,
        )
    }

    @Test
    fun sharedPointLightPoolRespectsBudgetAndSelectsNearestEmitters() {
        assertEquals(0, VillageLodPolicy.profileFor(GraphicsQuality.LOW).maxNightPointLights)
        assertEquals(3, VillageLodPolicy.profileFor(GraphicsQuality.MEDIUM).maxNightPointLights)
        assertEquals(5, VillageLodPolicy.profileFor(GraphicsQuality.HIGH).maxNightPointLights)

        val lanterns = VillageDressingLayout.lanternPosts
        val solars = VillageDressingLayout.solarStreetLights
        assertEquals(16, solars.size)

        val colliders = VillageLayout.staticColliders
        for (pole in solars) {
            assertTrue("Non-finite solar pole $pole", pole.x.isFinite() && pole.z.isFinite() && pole.yawDegrees.isFinite())
            assertTrue("Solar pole out of [-75, 75]: $pole", abs(pole.x) <= 75f && abs(pole.z) <= 75f)
            assertFalse("Solar pole in deep water: $pole", VillageTerrainMath.isBlockedByDeepWater(pole.x, pole.z))
            assertFalse("Solar pole encroaches ring road: $pole", VillageTerrainMath.isOnRingRoad(pole.x, pole.z, 0.4f))
            assertFalse(
                "Solar pole encroaches main brick road: $pole",
                abs(pole.x) <= 68f && pole.z in -27.1f..-22.9f,
            )
            assertFalse("Solar pole hits static collider: $pole", colliders.any { it.containsXZ(pole.x, pole.z, 0.35f) })
        }

        val total = lanterns.size + solars.size
        val xs = FloatArray(total)
        val zs = FloatArray(total)
        for (i in lanterns.indices) {
            xs[i] = lanterns[i].x
            zs[i] = lanterns[i].z
        }
        for (i in solars.indices) {
            xs[lanterns.size + i] = solars[i].x
            zs[lanterns.size + i] = solars[i].z
        }

        val outIdx = IntArray(5)
        val outDistSq = FloatArray(5)

        // LOW budget = 0
        assertEquals(0, NightLightingPlanner.selectNearestLights(0f, 0f, xs, zs, total, 0, outIdx, outDistSq))

        // MEDIUM minus 1 reserved bike headlight = 2 near east ring road -> picks solar lights
        val nearRing = NightLightingPlanner.selectNearestLights(68f, 0f, xs, zs, total, 2, outIdx, outDistSq)
        assertEquals(2, nearRing)
        assertTrue(outIdx[0] >= lanterns.size && outIdx[1] >= lanterns.size)
        assertTrue(outDistSq[0] <= outDistSq[1])

        // HIGH budget = 5 near courtyard -> picks lanterns first
        val nearYard = NightLightingPlanner.selectNearestLights(-3f, 20f, xs, zs, total, 5, outIdx, outDistSq)
        assertEquals(5, nearYard)
        assertTrue("Nearest emitter to courtyard should be a lantern", outIdx[0] < lanterns.size)
        assertTrue((0 until 4).all { outDistSq[it] <= outDistSq[it + 1] })
        assertEquals(5, outIdx.take(5).distinct().size)
    }

    @Test
    fun wetRoadCurveSoaksInRainDriesSlowlyAndStaysClamped() {
        var w = 0f
        repeat(14) {
            w = NightLightingPlanner.stepRoadWetness(w, isRaining = true, dtSec = 1f)
        }
        assertEquals(1f, w, 0.01f)

        // Clamping against invalid inputs
        assertEquals(1f, NightLightingPlanner.stepRoadWetness(w, isRaining = true, dtSec = 100f), 1e-6f)
        assertEquals(0.5f, NightLightingPlanner.stepRoadWetness(0.5f, isRaining = true, dtSec = Float.NaN), 1e-6f)
        assertEquals(0.5f, NightLightingPlanner.stepRoadWetness(0.5f, isRaining = false, dtSec = -5f), 1e-6f)

        // Dries slower than it soaks (14s dry still well above 0.5)
        var dryAfter14 = 1f
        repeat(14) {
            dryAfter14 = NightLightingPlanner.stepRoadWetness(dryAfter14, isRaining = false, dtSec = 1f)
        }
        assertTrue("Expected slow drying (> 0.65 after 14s), got $dryAfter14", dryAfter14 > 0.65f)
        val fullyDry = NightLightingPlanner.stepRoadWetness(dryAfter14, isRaining = false, dtSec = 60f)
        assertEquals(0f, fullyDry, 1e-6f)

        // Roughness & albedo darkening
        val pavedDryR = NightLightingPlanner.roadWetRoughness(0f, isPaved = true)
        val pavedWetR = NightLightingPlanner.roadWetRoughness(1f, isPaved = true)
        val dirtWetR = NightLightingPlanner.roadWetRoughness(1f, isPaved = false)
        assertTrue("Paved wet roughness $pavedWetR must be < 0.30", pavedWetR < 0.30f)
        assertTrue("Paved wet ($pavedWetR) must be glossier than unpaved wet ($dirtWetR)", pavedWetR < dirtWetR)
        assertTrue("Unpaved wet ($dirtWetR) must be lower than paved dry ($pavedDryR)", dirtWetR < pavedDryR)
        assertTrue(NightLightingPlanner.roadWetAlbedoMultiplier(1f, isPaved = true) < 0.8f)
        assertTrue(NightLightingPlanner.roadWetAlbedoMultiplier(1f, isPaved = false) < 0.85f)
        assertEquals(1f, NightLightingPlanner.roadWetAlbedoMultiplier(0f, isPaved = true), 1e-6f)
    }

    @Test
    fun step6AssetsWindowGlowsAndSchemaV6AreValid() {
        assertEquals(7, AmarGramDatabase.SCHEMA_VERSION)
        assertEquals(122, VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS.size)

        val step6Glbs = listOf(
            "models/buildings/duplex_house_l4.glb",
            "models/buildings/bike_shed.glb",
            "models/structures/solar_street_light.glb",
        )
        for (path in step6Glbs) {
            assertTrue("Missing from prefetch list: $path", path in VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS)
            val bytes = app.assets.open(path).use { it.readBytes() }
            assertTrue("GLB too small ($path): ${bytes.size}", bytes.size > 10_000)
            val bb = ByteBuffer.wrap(bytes, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals("Bad glTF magic in $path", 0x46546C67, bb.int)
            assertEquals("Bad glTF version in $path", 2, bb.int)
            assertEquals("Mismatched GLB length in $path", bytes.size, bb.int)
        }

        assertEquals(11, VillageDressingLayout.fixedWindowGlows.size)
        assertEquals(6, VillageDressingLayout.mainHouseWindowGlows(4).size)
        assertEquals(28, AudioCue.entries.size)
        val audio = VillageAudioManager(app, enableNativePlayback = false)
        try {
            assertEquals(28, audio.presentCueCount())
        } finally {
            audio.release()
        }
    }
}
