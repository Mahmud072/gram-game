package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioCue
import com.example.audio.VillageAudioManager
import com.example.data.db.AmarGramDatabase
import com.example.data.db.GraphicsQuality
import com.example.data.db.VehicleStateEntity
import com.example.domain.VillageConstants
import com.example.engine.render.TrafficRenderer
import com.example.engine.render.VillageAssetLoader
import com.example.engine.render.VillageLodPolicy
import com.example.engine.traffic.TrafficSimulationController
import com.example.engine.traffic.TrafficTrackId
import com.example.engine.traffic.TrafficVehicleType
import com.example.engine.world.AabbCollider
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone8Step7MovingTrafficTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext<Application>()
    }

    private fun AabbCollider.containsXZ(x: Float, z: Float, margin: Float): Boolean =
        x >= minX - margin && x <= maxX + margin && z >= minZ - margin && z <= maxZ + margin

    @Test
    fun trafficCountMatchesLodProfilesAndSafeMode() {
        val low = VillageLodPolicy.profileFor(GraphicsQuality.LOW)
        val med = VillageLodPolicy.profileFor(GraphicsQuality.MEDIUM)
        val high = VillageLodPolicy.profileFor(GraphicsQuality.HIGH)

        assertEquals(1, low.maxTrafficVehicles)
        assertEquals(3, med.maxTrafficVehicles)
        assertEquals(5, high.maxTrafficVehicles)

        val ctrl = TrafficSimulationController()
        ctrl.setMaxActiveVehicles(low.maxTrafficVehicles)
        assertEquals(1, (0 until TrafficSimulationController.MAX_VEHICLES).count { ctrl.isActive(it) })
        assertEquals(TrafficTrackId.MAIN_ROAD_LOOP, ctrl.vehicleTrack(0))

        ctrl.setMaxActiveVehicles(med.maxTrafficVehicles)
        val medTypes = (0 until TrafficSimulationController.MAX_VEHICLES)
            .filter { ctrl.isActive(it) }
            .map { ctrl.vehicleType(it) }
            .toSet()
        assertEquals(
            setOf(TrafficVehicleType.RICKSHAW, TrafficVehicleType.EASYBIKE, TrafficVehicleType.BICYCLE),
            medTypes,
        )

        ctrl.setMaxActiveVehicles(high.maxTrafficVehicles)
        assertEquals(5, (0 until TrafficSimulationController.MAX_VEHICLES).count { ctrl.isActive(it) })

        // Safe mode forces 0 active traffic vehicles
        ctrl.setMaxActiveVehicles(0)
        assertEquals(0, (0 until TrafficSimulationController.MAX_VEHICLES).count { ctrl.isActive(it) })
        // Clamping checks
        ctrl.setMaxActiveVehicles(-4)
        assertEquals(0, ctrl.maxActiveVehicles)
        ctrl.setMaxActiveVehicles(99)
        assertEquals(TrafficSimulationController.MAX_VEHICLES, ctrl.maxActiveVehicles)
    }

    @Test
    fun trafficTracksStayDryInBoundsAndClearOfStaticColliders() {
        val colliders = VillageLayout.staticColliders
        val sample = FloatArray(4)
        val margin = 0.55f

        for (track in TrafficTrackId.entries) {
            val len = TrafficSimulationController.trackLength(track)
            val steps = (len / 0.5f).toInt().coerceAtLeast(200)
            for (k in 0 until steps) {
                val s = (k.toFloat() / steps) * len
                TrafficSimulationController.sampleTrack(track, s, sample)
                val x = sample[0]
                val z = sample[1]
                val tx = sample[2]
                val tz = sample[3]
                assertTrue("$track non-finite at s=$s", x.isFinite() && z.isFinite() && tx.isFinite() && tz.isFinite())
                assertEquals("$track non-unit tangent at s=$s", 1f, hypot(tx, tz), 0.01f)
                assertTrue(
                    "$track ($x, $z) out of playable bounds",
                    abs(x) <= VillageConstants.PLAYABLE_HALF_BOUND && abs(z) <= VillageConstants.PLAYABLE_HALF_BOUND,
                )
                assertFalse("$track ($x, $z) enters deep water", VillageTerrainMath.isBlockedByDeepWater(x, z))
                val y = VillageTerrainMath.getWalkableHeight(x, z)
                assertTrue("$track ($x, $z) invalid walkable height $y", y.isFinite() && y >= -0.25f)
                assertFalse(
                    "$track ($x, $z) hits static collider",
                    colliders.any { it.containsXZ(x, z, margin) },
                )
            }
        }

        // Opposite-lane lateral separations must be >= 2.0m
        assertTrue(TrafficSimulationController.MAIN_ROAD_LANE_OFFSET * 2f >= 2.0f)
        assertTrue(TrafficSimulationController.RING_LANE_OFFSET * 2f >= 2.0f)

        // Main road loop must stay strictly clear of the ±68m ring road inner edge (±65.55m)
        val mainMaxX = TrafficSimulationController.MAIN_ROAD_HALF_STRAIGHT + TrafficSimulationController.MAIN_ROAD_LANE_OFFSET
        val ringInnerEdge = VillageTerrainMath.RING_ROAD_HALF - VillageTerrainMath.RING_ROAD_HALF_WIDTH
        assertTrue("Main loop ($mainMaxX) overlaps ring edge ($ringInnerEdge)", mainMaxX + 1.0f < ringInnerEdge)
    }

    @Test
    fun oppositeLaneVehiclesNeverDeadlockOverLongSimulation() {
        val ctrl = TrafficSimulationController()
        ctrl.setMaxActiveVehicles(TrafficSimulationController.MAX_VEHICLES)

        // 2000 ticks * 0.05s = 100s with player and bike parked safely in the courtyard
        repeat(2000) {
            ctrl.step(
                dtSec = 0.05f,
                playerX = VillageConstants.SPAWN_X,
                playerZ = VillageConstants.SPAWN_Z,
                bikeX = VehicleStateEntity.DEFAULT_BIKE_X,
                bikeZ = VehicleStateEntity.DEFAULT_BIKE_Z,
            )
            // Verify same-lane vehicles never overlap
            for (i in 0 until TrafficSimulationController.MAX_VEHICLES) {
                for (j in i + 1 until TrafficSimulationController.MAX_VEHICLES) {
                    if (ctrl.vehicleTrack(i) == ctrl.vehicleTrack(j)) {
                        val len = TrafficSimulationController.trackLength(ctrl.vehicleTrack(i))
                        val diff = abs(ctrl.trackArcMeters(i) - ctrl.trackArcMeters(j))
                        val cyclicGap = min(diff, len - diff)
                        assertTrue(
                            "Same-lane vehicles $i and $j overlapped (gap=$cyclicGap)",
                            cyclicGap >= TrafficSimulationController.HARD_GUARD_GAP_VEHICLE - 0.1f,
                        )
                    }
                }
            }
        }

        for (i in 0 until TrafficSimulationController.MAX_VEHICLES) {
            assertTrue("Vehicle $i pose non-finite", ctrl.x(i).isFinite() && ctrl.y(i).isFinite() && ctrl.z(i).isFinite())
            assertTrue(
                "Vehicle $i stalled/deadlocked: only moved ${ctrl.distanceMeters(i)}m",
                ctrl.distanceMeters(i) > 120.0,
            )
        }
    }

    @Test
    fun vehicleSmoothlyBrakesBeforePlayerWithSafeGapAndResumes() {
        val ctrl = TrafficSimulationController()
        ctrl.setMaxActiveVehicles(1)
        // Place rickshaw on main road north straight heading east (+X) at s = 30m
        ctrl.placeOnTrack(0, arcMeters = 30f, initialSpeedMps = 4.1f)
        val startX = ctrl.x(0)
        val laneZ = ctrl.z(0)
        val playerX = startX + 10.0f
        val playerZ = laneZ

        var minGap = Float.POSITIVE_INFINITY
        var bellRings = 0
        var sawBraking = false

        // Simulate 6s approaching stationary player (120 * 0.05s)
        repeat(120) {
            ctrl.step(
                dtSec = 0.05f,
                playerX = playerX,
                playerZ = playerZ,
                bikeX = VehicleStateEntity.DEFAULT_BIKE_X,
                bikeZ = VehicleStateEntity.DEFAULT_BIKE_Z,
            ) { _, _, _ -> bellRings++ }
            val gap = hypot(playerX - ctrl.x(0), playerZ - ctrl.z(0))
            if (gap < minGap) minGap = gap
            if (ctrl.isBraking(0)) sawBraking = true
            assertTrue("Vehicle passed the player! x=${ctrl.x(0)} vs $playerX", ctrl.x(0) < playerX)
        }

        assertTrue("Vehicle never entered braking state", sawBraking)
        assertTrue("Vehicle came too close to player: minGap=$minGap", minGap >= 2.3f)
        assertEquals("Vehicle should come to a complete stop", 0f, ctrl.speedMps(0), 0.05f)
        assertTrue("Expected at least 1 bell ring, got $bellRings", bellRings >= 1)
        assertTrue("Bell cooldown failed — rang $bellRings times in 6s", bellRings <= 2)

        // Move player clear off the road and verify vehicle resumes cruising
        val stoppedDist = ctrl.distanceMeters(0)
        repeat(60) {
            ctrl.step(
                dtSec = 0.05f,
                playerX = VillageConstants.SPAWN_X,
                playerZ = VillageConstants.SPAWN_Z,
                bikeX = VehicleStateEntity.DEFAULT_BIKE_X,
                bikeZ = VehicleStateEntity.DEFAULT_BIKE_Z,
            )
        }
        assertTrue("Vehicle failed to resume after player cleared", ctrl.speedMps(0) > 2.5f)
        assertTrue("Vehicle did not travel after resuming", ctrl.distanceMeters(0) > stoppedDist + 5.0)
    }

    @Test
    fun vehicleBrakesBeforeParkedBikeWithoutOverlapping() {
        val ctrl = TrafficSimulationController()
        ctrl.setMaxActiveVehicles(2)
        // Test faster easy-bike (slot 1, 6.2 m/s) on north ring road outer straight heading +X
        ctrl.placeOnTrack(1, arcMeters = 20f, initialSpeedMps = 6.2f)
        val bikeX = ctrl.x(1) + 11.0f
        val bikeZ = ctrl.z(1)

        var minGap = Float.POSITIVE_INFINITY
        repeat(120) {
            ctrl.step(
                dtSec = 0.05f,
                playerX = VillageConstants.SPAWN_X,
                playerZ = VillageConstants.SPAWN_Z,
                bikeX = bikeX,
                bikeZ = bikeZ,
            )
            val gap = hypot(bikeX - ctrl.x(1), bikeZ - ctrl.z(1))
            if (gap < minGap) minGap = gap
            assertTrue("Easy-bike passed parked motorbike!", ctrl.x(1) < bikeX)
        }

        assertTrue("Easy-bike came too close to parked bike: minGap=$minGap", minGap >= 2.3f)
        assertEquals("Easy-bike should stop before parked bike", 0f, ctrl.speedMps(1), 0.05f)
    }

    @Test
    fun step7AssetsAudioAndSchemaV6AreValid() {
        assertEquals(6, AmarGramDatabase.SCHEMA_VERSION)
        assertEquals(122, VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS.size)

        val vehicleGlbs = listOf(
            TrafficRenderer.PATH_RICKSHAW,
            TrafficRenderer.PATH_EASYBIKE,
            TrafficRenderer.PATH_BICYCLE,
        )
        for (path in vehicleGlbs) {
            assertTrue("Missing from prefetch list: $path", path in VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS)
            val bytes = app.assets.open(path).use { it.readBytes() }
            assertTrue("GLB too small ($path): ${bytes.size}", bytes.size > 20_000)
            val bb = ByteBuffer.wrap(bytes, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals("Bad glTF magic in $path", 0x46546C67, bb.int)
            assertEquals("Bad glTF version in $path", 2, bb.int)
            assertEquals("Mismatched GLB length in $path", bytes.size, bb.int)
        }

        assertEquals(28, AudioCue.entries.size)
        val audio = VillageAudioManager(app, enableNativePlayback = false)
        try {
            assertEquals(28, audio.presentCueCount())
            assertTrue(audio.isCueAssetPresent(AudioCue.SFX_RICKSHAW_BELL))
            val ogg = app.assets.open("audio/${AudioCue.SFX_RICKSHAW_BELL.assetFileName}").use { it.readBytes() }
            assertTrue("OGG too small: ${ogg.size}", ogg.size > 500)
            assertEquals("OggS", String(ogg, 0, 4, Charsets.US_ASCII))
        } finally {
            audio.release()
        }
    }
}
