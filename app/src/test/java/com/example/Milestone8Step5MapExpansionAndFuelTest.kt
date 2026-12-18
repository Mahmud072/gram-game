package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioCue
import com.example.audio.VillageAudioManager
import com.example.data.db.AmarGramDatabase
import com.example.data.db.GraphicsQuality
import com.example.data.db.TransactionType
import com.example.data.repository.GameRepository
import com.example.domain.ItemIds
import com.example.domain.RefuelResult
import com.example.domain.VillageConstants
import com.example.domain.WaypointCatalog
import com.example.domain.WaypointIds
import com.example.engine.character.MotorbikeController
import com.example.engine.render.VillageAssetLoader
import com.example.engine.render.VillageLodPolicy
import com.example.engine.world.AabbCollider
import com.example.engine.world.GroundSurface
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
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
class Milestone8Step5MapExpansionAndFuelTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext<Application>()
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun legacyCoreTerrainHeight(x: Float, z: Float): Float {
        val distCore = max(abs(x), abs(z) - 4.0f)
        val undulMask = smoothstep(22.0f, 42.0f, distCore)
        var h = (0.16f * sin(x * 0.11f) * cos(z * 0.09f) + 0.08f * cos((x + z) * 0.07f)) * undulMask

        val px = (x - 18.0f) / 10.5f
        val pz = (z - 10.0f) / 8.0f
        val pd = sqrt(px * px + pz * pz)
        if (pd < 1.38f) {
            var berm = exp(-((pd - 1.08f) / 0.15f).let { it * it }) * 0.36f
            val ghatDist = hypot(x - 7.8f, z - 9.0f)
            berm *= smoothstep(1.6f, 4.2f, ghatDist)
            val pit = (1.0f - smoothstep(0.45f, 0.98f, pd)) * 2.15f
            h += berm - pit
        }

        val cz = -16.5f + 1.8f * sin(x * 0.085f)
        val cd = abs(z - cz)
        if (cd < 4.8f) {
            var cBerm = exp(-((cd - 3.6f) / 0.65f).let { it * it }) * 0.18f
            cBerm *= smoothstep(1.8f, 4.5f, abs(x))
            val cPit = (1.0f - smoothstep(1.1f, 3.1f, cd)) * 1.35f
            h += cBerm - cPit
        }
        return h
    }

    private fun AabbCollider.containsXZ(x: Float, z: Float): Boolean =
        x >= minX && x <= maxX && z >= minZ && z <= maxZ

    @Test
    fun coreVillageTerrainHeightsRemainBitIdentical() {
        var xi = -40
        while (xi <= 40) {
            var zi = -40
            while (zi <= 40) {
                val x = xi.toFloat()
                val z = zi.toFloat()
                assertEquals(
                    "Terrain height shifted inside core at ($x, $z)",
                    legacyCoreTerrainHeight(x, z),
                    VillageTerrainMath.terrainHeight(x, z),
                    0.0f,
                )
                assertFalse("Ring road must not leak into core at ($x, $z)", VillageTerrainMath.isOnRingRoad(x, z))
                zi += 2
            }
            xi += 2
        }

        assertTrue(VillageTerrainMath.isBlockedByDeepWater(VillageTerrainMath.POND_CENTER_X, VillageTerrainMath.POND_CENTER_Z))
        assertTrue(VillageTerrainMath.isBlockedByDeepWater(15f, VillageTerrainMath.canalCenterZ(15f)))
        assertFalse(VillageTerrainMath.isBlockedByDeepWater(VillageLayout.MAIN_HOUSE_X, VillageLayout.MAIN_HOUSE_Z))
        assertEquals(GroundSurface.GRASS, VillageTerrainMath.surfaceAt(-25f, 18f))
        assertEquals(GroundSurface.GRASS, VillageTerrainMath.surfaceAt(30f, -35f))
    }

    @Test
    fun ringRoadAndBothCulvertBridgesAreWalkableAndDry() {
        val half = VillageTerrainMath.RING_ROAD_HALF
        val radius = VillageTerrainMath.RING_ROAD_CORNER_RADIUS
        val inner = half - radius
        val colliders = VillageLayout.staticColliders

        fun assertDryBrickRoad(x: Float, z: Float, label: String) {
            assertFalse("$label ($x, $z) must be dry", VillageTerrainMath.isBlockedByDeepWater(x, z))
            assertEquals("$label ($x, $z) must be BRICK", GroundSurface.BRICK, VillageTerrainMath.surfaceAt(x, z))
            val y = VillageTerrainMath.getWalkableHeight(x, z)
            assertTrue("$label ($x, $z) height invalid: $y", y.isFinite() && y >= -0.25f)
            assertFalse(
                "$label ($x, $z) blocked by static collider",
                colliders.any { it.containsXZ(x, z) },
            )
        }

        // Four straightaways of the ±68m ring road
        var s = -inner
        while (s <= inner) {
            assertDryBrickRoad(s, -half, "North ring")
            assertDryBrickRoad(s, half, "South ring")
            assertDryBrickRoad(half, s, "East ring")
            assertDryBrickRoad(-half, s, "West ring")
            s += 2.0f
        }

        // Four rounded 10m corners
        val corners = listOf(
            Triple(inner, -inner, -PI / 2.0),
            Triple(inner, inner, 0.0),
            Triple(-inner, inner, PI / 2.0),
            Triple(-inner, -inner, PI),
        )
        for ((cx, cz, startAngle) in corners) {
            for (k in 0..8) {
                val a = startAngle + (PI / 2.0) * (k / 8.0)
                val x = cx + cos(a).toFloat() * radius
                val z = cz + sin(a).toFloat() * radius
                assertDryBrickRoad(x, z, "Corner")
            }
        }

        // East & West connectors joining main brick road (x=±42, z=-25) to ring road
        var cx = 43f
        while (cx <= 66f) {
            assertDryBrickRoad(cx, -25f, "East connector")
            assertDryBrickRoad(-cx, -25f, "West connector")
            cx += 2.0f
        }

        // Both culvert bridge centerlines (dz in -5..5, step 0.25)
        for ((bx, bz, tag) in listOf(
            Triple(VillageTerrainMath.EAST_CULVERT_X, VillageTerrainMath.EAST_CULVERT_Z, "East culvert"),
            Triple(VillageTerrainMath.WEST_CULVERT_X, VillageTerrainMath.WEST_CULVERT_Z, "West culvert"),
        )) {
            assertTrue("$tag center must satisfy isOnAnyBridge", VillageTerrainMath.isOnAnyBridge(bx, bz))
            assertTrue(
                "$tag center deck height must reach ${VillageTerrainMath.CULVERT_DECK_HEIGHT}",
                VillageTerrainMath.getWalkableHeight(bx, bz) >= VillageTerrainMath.CULVERT_DECK_HEIGHT - 1e-4f,
            )
            var stepIdx = -20
            while (stepIdx <= 20) {
                val z = bz + stepIdx * 0.25f
                assertDryBrickRoad(bx, z, tag)
                assertTrue(VillageTerrainMath.getWalkableHeight(bx, z) >= 0f)
                stepIdx += 1
            }
        }
    }

    @Test
    fun allThirteenStaticWaypointsAreInBoundsDryAndClearOfColliders() {
        assertEquals(78.5f, VillageConstants.PLAYABLE_HALF_BOUND, 1e-5f)
        assertEquals(13, WaypointCatalog.staticLandmarks.size)
        assertEquals(14, WaypointCatalog.allDefinitions.size)
        assertNotNull(WaypointCatalog.byId(WaypointIds.FUEL_PUMP))
        assertNotNull(WaypointCatalog.byId(WaypointIds.MELA_GROUND))
        assertNotNull(WaypointCatalog.byId(WaypointIds.RIVER_VIEWPOINT))

        val colliders = VillageLayout.staticColliders
        for (def in WaypointCatalog.staticLandmarks) {
            assertTrue("${def.id} x out of bounds", abs(def.x) <= VillageConstants.PLAYABLE_HALF_BOUND)
            assertTrue("${def.id} z out of bounds", abs(def.z) <= VillageConstants.PLAYABLE_HALF_BOUND)
            assertFalse("${def.id} lies in deep water", VillageTerrainMath.isBlockedByDeepWater(def.x, def.z))
            assertFalse(
                "${def.id} sits inside a static collider",
                colliders.any { it.containsXZ(def.x, def.z) },
            )
        }

        val allOuterTrees = VillageLayout.outerShadeTrees + VillageLayout.outerCoconutTrees + VillageLayout.outerBambooGroves
        assertEquals(40, allOuterTrees.size)
        for (tree in allOuterTrees) {
            assertTrue(
                "Outer tree (${tree.x}, ${tree.z}) must stay strictly outside [-74, +74]",
                max(abs(tree.x), abs(tree.z)) > 74.0f,
            )
            assertTrue(
                "Outer tree (${tree.x}, ${tree.z}) is too close to the canal",
                abs(tree.z - VillageTerrainMath.canalCenterZ(tree.x)) > 3.5f,
            )
        }
    }

    @Test
    fun motorbikeFuelDrainsAndCapsAtEcoReserve() {
        val bike = MotorbikeController()
        // Open southern ring-road straightaway facing +X (yaw=90 -> forward=(+1, 0, 0))
        bike.placeSafelyAt(-50f, VillageTerrainMath.RING_ROAD_HALF, 90f, VillageLayout.staticColliders)
        assertTrue(bike.mount())
        assertEquals(MotorbikeController.MAX_FUEL_PERCENT, bike.fuelPercent, 1e-5f)
        assertFalse(bike.isEcoReserve)

        repeat(120) {
            bike.step(0.05f, throttle = 1f, brake = 0f, steerInput = 0f, colliders = VillageLayout.staticColliders)
        }
        val moved = bike.odometerMeters.toFloat()
        assertTrue("Expected bike to travel > 25m, moved $moved", moved > 25f)
        assertTrue("Fuel should drain below 100%, was ${bike.fuelPercent}", bike.fuelPercent < 100f)
        assertTrue("Fuel must never be negative", bike.fuelPercent >= 0f)
        val expectedDrop = moved / MotorbikeController.FUEL_METERS_PER_PERCENT
        assertEquals(expectedDrop, 100f - bike.fuelPercent, 0.08f)

        // Drain into eco-reserve mode and verify speed cap
        bike.placeSafelyAt(-50f, VillageTerrainMath.RING_ROAD_HALF, 90f, VillageLayout.staticColliders)
        bike.setFuel(0.15f)
        repeat(120) {
            bike.step(0.05f, throttle = 1f, brake = 0f, steerInput = 0f, colliders = VillageLayout.staticColliders)
        }
        assertEquals(0f, bike.fuelPercent, 1e-6f)
        assertTrue("Bike should enter eco reserve at 0% fuel", bike.isEcoReserve)
        assertTrue(
            "Eco reserve speed ${bike.speedMps} exceeded cap ${MotorbikeController.ECO_RESERVE_SPEED_MPS}",
            abs(bike.speedMps) <= MotorbikeController.ECO_RESERVE_SPEED_MPS + 0.05f,
        )

        // Clamping & restoration safety
        bike.setFuel(-12f)
        assertEquals(0f, bike.fuelPercent, 1e-6f)
        bike.setFuel(Float.NaN)
        assertEquals(MotorbikeController.MAX_FUEL_PERCENT, bike.fuelPercent, 1e-6f)
        assertFalse(bike.isEcoReserve)
    }

    @Test
    fun refuelBikeTransactionPersistsAndValidatesFunds() = runTest {
        val db = Room.inMemoryDatabaseBuilder(app, AmarGramDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
            val snap = repo.startNewGame(nowEpochMs = 1_000L)
            val startMoney = snap.player.moneyTaka

            assertEquals(RefuelResult.AlreadyFull, repo.refuelBike(nowEpochMs = 2_000L))
            assertEquals(MotorbikeController.MIN_REFUEL_COST_TAKA, MotorbikeController.computeRefuelCostTaka(99f))
            assertEquals(0L, MotorbikeController.computeRefuelCostTaka(100f))

            repo.saveBikePose(50f, -53f, 0f, 180.0, fuelPercent = 40f)
            assertEquals(40f, db.vehicleDao().getVehicle()!!.fuelPercent, 1e-5f)

            val success = repo.refuelBike(nowEpochMs = 3_000L)
            assertEquals(RefuelResult.Success(costTaka = 60L, newBalance = startMoney - 60L), success)
            assertEquals(100f, db.vehicleDao().getVehicle()!!.fuelPercent, 1e-5f)
            assertEquals(startMoney - 60L, db.playerDao().getPlayer()!!.moneyTaka)

            val txs = db.transactionDao().observeRecent().first()
            val fuelTx = txs.firstOrNull {
                it.transactionType == TransactionType.BUY && it.itemId == ItemIds.SERVICE_FUEL_REFILL
            }
            assertNotNull("Expected SERVICE_FUEL_REFILL BUY transaction", fuelTx)
            assertEquals(60L, fuelTx!!.totalAmount)

            // Insufficient funds leaves both balance and fuel untouched
            repo.saveBikePose(50f, -53f, 0f, 200.0, fuelPercent = 20f)
            db.playerDao().updateMoney(10L)
            val denied = repo.refuelBike(nowEpochMs = 4_000L)
            assertEquals(RefuelResult.InsufficientFunds(available = 10L, required = 80L), denied)
            assertEquals(10L, db.playerDao().getPlayer()!!.moneyTaka)
            assertEquals(20f, db.vehicleDao().getVehicle()!!.fuelPercent, 1e-5f)
        } finally {
            db.close()
        }
    }

    @Test
    fun step5AssetsAudioLodAndSchemaV6AreValid() {
        assertEquals(6, AmarGramDatabase.SCHEMA_VERSION)
        assertEquals(111, VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS.size)

        val newStep5Glbs = listOf(
            "models/environment/ring_road.glb",
            "models/structures/culvert_bridge.glb",
            "models/structures/fuel_pump_station.glb",
            "models/structures/mela_plaza.glb",
            "models/structures/river_viewpoint.glb",
        )
        val refreshedGlbs = listOf(
            "models/environment/village_terrain.glb",
            "models/environment/village_water.glb",
            "models/environment/village_roads.glb",
        )
        for (path in newStep5Glbs) {
            assertTrue("Missing from prefetch list: $path", path in VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS)
        }
        for (path in newStep5Glbs + refreshedGlbs) {
            val bytes = app.assets.open(path).use { it.readBytes() }
            assertTrue("GLB too small ($path): ${bytes.size}", bytes.size > 5_000)
            val bb = ByteBuffer.wrap(bytes, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals("Bad glTF magic in $path", 0x46546C67, bb.int)
            assertEquals("Bad glTF version in $path", 2, bb.int)
            assertEquals("Mismatched GLB byte length in $path", bytes.size, bb.int)
        }

        assertEquals(24, AudioCue.entries.size)
        val audio = VillageAudioManager(app, enableNativePlayback = false)
        try {
            assertEquals(24, audio.presentCueCount())
            assertTrue(audio.isCueAssetPresent(AudioCue.SFX_FUEL_REFILL))
            val ogg = app.assets.open("audio/${AudioCue.SFX_FUEL_REFILL.assetFileName}").use { it.readBytes() }
            assertTrue("OGG too small: ${ogg.size}", ogg.size > 500)
            assertEquals("OggS", String(ogg, 0, 4, Charsets.US_ASCII))
        } finally {
            audio.release()
        }

        val low = VillageLodPolicy.profileFor(GraphicsQuality.LOW)
        val med = VillageLodPolicy.profileFor(GraphicsQuality.MEDIUM)
        val high = VillageLodPolicy.profileFor(GraphicsQuality.HIGH)
        assertTrue(low.cameraFarClip >= 260f)
        assertTrue(low.cameraFarClip < med.cameraFarClip && med.cameraFarClip < high.cameraFarClip)
        assertTrue(low.fogDistanceScale >= 1.15f)
        assertTrue(low.fogDistanceScale < med.fogDistanceScale && med.fogDistanceScale < high.fogDistanceScale)
    }
}
