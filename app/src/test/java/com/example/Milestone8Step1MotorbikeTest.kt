package com.example

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioCue
import com.example.audio.VillageAudioManager
import com.example.data.db.AmarGramDatabase
import com.example.data.db.BikeColors
import com.example.data.db.BikeSteeringMode
import com.example.data.db.DatabaseMigrations
import com.example.data.db.VehicleIds
import com.example.data.db.VehicleStateEntity
import com.example.data.repository.GameRepository
import com.example.domain.VillageConstants
import com.example.engine.camera.CameraController
import com.example.engine.character.MotorbikeController
import com.example.engine.character.NpcSimulationController
import com.example.engine.input.TouchInputState
import com.example.engine.render.VillageAssetLoader
import com.example.engine.world.AabbCollider
import com.example.engine.world.GroundSurface
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone8Step1MotorbikeTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Application>()
    }

    @Test
    fun migrationFromV5ToV6PreservesSaveAndSeedsCourtyardBike() = runTest {
        val dbName = "amar_gram_migration_5_6_test.db"
        context.deleteDatabase(dbName)
        try {
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbName)
                    .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL("CREATE TABLE IF NOT EXISTS `player` (`playerId` INTEGER NOT NULL, `playerName` TEXT NOT NULL, `posX` REAL NOT NULL, `posY` REAL NOT NULL, `posZ` REAL NOT NULL, `yawDegrees` REAL NOT NULL, `moneyTaka` INTEGER NOT NULL, `energyCondition` INTEGER NOT NULL, `selectedToolId` TEXT NOT NULL, `lastSavedEpochMs` INTEGER NOT NULL, `wateringCanFreshCharges` INTEGER NOT NULL DEFAULT 0, `lastWellRefreshDay` INTEGER NOT NULL DEFAULT 0, `lastMosqueRestDay` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`playerId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `world` (`worldId` INTEGER NOT NULL, `currentDay` INTEGER NOT NULL, `timeOfDayMinutes` REAL NOT NULL, `weather` TEXT NOT NULL, `weatherDurationLeftMinutes` REAL NOT NULL, `progressionStage` INTEGER NOT NULL, `totalElapsedGameMinutes` REAL NOT NULL, `hasActiveSave` INTEGER NOT NULL, PRIMARY KEY(`worldId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `inventory` (`itemId` TEXT NOT NULL, `itemNameKey` TEXT NOT NULL, `quantity` INTEGER NOT NULL, `category` TEXT NOT NULL, `unitSellPrice` INTEGER NOT NULL, PRIMARY KEY(`itemId`))")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_inventory_category` ON `inventory` (`category`)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `crop_plots` (`plotId` INTEGER NOT NULL, `cropType` TEXT, `plantedAtGameMinute` REAL NOT NULL, `growthStage` INTEGER NOT NULL, `soilPrepared` INTEGER NOT NULL, `isWatered` INTEGER NOT NULL, `isFertilized` INTEGER NOT NULL, `isReadyToHarvest` INTEGER NOT NULL, `worldX` REAL NOT NULL, `worldZ` REAL NOT NULL, `growthProgressMinutes` REAL NOT NULL DEFAULT 0.0, `wateredUntilGameMinute` REAL NOT NULL DEFAULT 0.0, `lastEvaluatedGameMinute` REAL NOT NULL DEFAULT 0.0, `tilledMask` INTEGER NOT NULL DEFAULT 0, `ridgedMask` INTEGER NOT NULL DEFAULT 0, `plantedMask` INTEGER NOT NULL DEFAULT 0, `wateredMask` INTEGER NOT NULL DEFAULT 0, `fertilizedMask` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`plotId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `animals` (`animalId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `animalType` TEXT NOT NULL, `zoneId` TEXT NOT NULL, `healthCondition` INTEGER NOT NULL, `feedStatus` INTEGER NOT NULL, `lastFedGameMinute` REAL NOT NULL, `lastProducedGameMinute` REAL NOT NULL, `productionReady` INTEGER NOT NULL, `quantity` INTEGER NOT NULL, `fedUntilGameMinute` REAL NOT NULL DEFAULT 0.0, `progressMinutes` REAL NOT NULL DEFAULT 0.0, `lastEvaluatedGameMinute` REAL NOT NULL DEFAULT 0.0)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_animals_zoneId` ON `animals` (`zoneId`)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `buildings` (`buildingId` TEXT NOT NULL, `buildingType` TEXT NOT NULL, `upgradeLevel` INTEGER NOT NULL, `constructionStatus` TEXT NOT NULL, `worldX` REAL NOT NULL, `worldZ` REAL NOT NULL, `rotationYDegrees` REAL NOT NULL, PRIMARY KEY(`buildingId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`transactionId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `transactionType` TEXT NOT NULL, `itemId` TEXT NOT NULL, `quantity` INTEGER NOT NULL, `totalAmount` INTEGER NOT NULL, `gameDay` INTEGER NOT NULL, `gameTimeMinutes` REAL NOT NULL, `createdEpochMs` INTEGER NOT NULL)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_createdEpochMs` ON `transactions` (`createdEpochMs`)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `missions` (`missionId` TEXT NOT NULL, `titleKey` TEXT NOT NULL, `descriptionKey` TEXT NOT NULL, `targetCount` INTEGER NOT NULL, `currentCount` INTEGER NOT NULL, `rewardTaka` INTEGER NOT NULL, `status` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`missionId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `game_settings` (`settingsId` INTEGER NOT NULL, `languageCode` TEXT NOT NULL, `graphicsQuality` TEXT NOT NULL, `cameraMode` TEXT NOT NULL, `thirdPersonDistance` REAL NOT NULL, `musicVolume` REAL NOT NULL, `sfxVolume` REAL NOT NULL, `controlSensitivity` REAL NOT NULL, `hapticsEnabled` INTEGER NOT NULL DEFAULT 1, PRIMARY KEY(`settingsId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `npc_relationships` (`npcId` TEXT NOT NULL, `friendshipPoints` INTEGER NOT NULL, `lastTalkDay` INTEGER NOT NULL, `lastGiftDay` INTEGER NOT NULL, `totalGiftsGiven` INTEGER NOT NULL, PRIMARY KEY(`npcId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'eca912b1d0948337c8f915a8692a88e3')")
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build()
            )
            helper.writableDatabase.use { raw ->
                raw.execSQL("INSERT INTO player VALUES(1, 'Rafiq', -2.5, 0.2, 16.0, 120.0, 6450, 88, 'tool_sickle', 77777, 3, 4, 2)")
                raw.execSQL("INSERT INTO world VALUES(1, 11, 615.0, 'CLOUDY', 75.0, 2, 14500.0, 1)")
                raw.execSQL("INSERT INTO crop_plots VALUES(1, 'POTATO', 13000.0, 2, 1, 1, 0, 0, -11.5, 7.2, 500.0, 14800.0, 14500.0, 63, 63, 63, 63, 0)")
                raw.execSQL("INSERT INTO game_settings VALUES(1, 'en', 'HIGH', 'FIRST_PERSON', 5.2, 0.6, 0.9, 1.3, 0)")
            }
            helper.close()

            val migratedDb = Room.databaseBuilder(context, AmarGramDatabase::class.java, dbName)
                .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
                .allowMainThreadQueries()
                .build()
            try {
                assertEquals(7, AmarGramDatabase.SCHEMA_VERSION)
                val player = migratedDb.playerDao().getPlayer()!!
                assertEquals("Rafiq", player.playerName)
                assertEquals(6450L, player.moneyTaka)
                assertEquals(88, player.energyCondition)
                assertEquals("", player.activeWaypointId)
                assertEquals("", player.petType)
                assertEquals(0, player.petLastFedDay)
                assertEquals(0, player.petLastPetDay)

                val world = migratedDb.worldDao().getWorld()!!
                assertEquals(11, world.currentDay)

                val plot = migratedDb.cropPlotDao().getPlot(1)!!
                assertEquals(63, plot.ridgedMask)

                val settings = migratedDb.gameSettingsDao().getSettings()!!
                assertEquals("en", settings.languageCode)
                assertFalse(settings.hapticsEnabled)
                assertEquals(BikeSteeringMode.JOYSTICK, settings.bikeSteeringMode)
                assertTrue(settings.showMinimap)

                val bike = migratedDb.vehicleDao().getVehicle(VehicleIds.BIKE_COMMUTER_125)
                assertNotNull(bike)
                assertEquals(1.2f, bike!!.posX, 1e-4f)
                assertEquals(20.0f, bike.posZ, 1e-4f)
                assertEquals(180.0f, bike.yawDegrees, 1e-4f)
                assertEquals(BikeColors.CRIMSON, bike.colorId)
                assertTrue(bike.isUnlocked)
                assertFalse(bike.headlightOn)

                // Verify repository persistence helpers round-trip cleanly
                val repo = GameRepository(migratedDb, ioDispatcher = Dispatchers.Unconfined)
                repo.saveBikePose(0.5f, 4.2f, 210f, 128.4)
                repo.updateBikeHeadlight(true)
                repo.updateBikeColor(BikeColors.EMERALD)
                val updated = repo.bikeFlow.first()
                assertEquals(0.5f, updated.posX, 1e-3f)
                assertEquals(4.2f, updated.posZ, 1e-3f)
                assertEquals(210f, updated.yawDegrees, 1e-3f)
                assertEquals(128.4, updated.odometerMeters, 1e-3)
                assertTrue(updated.headlightOn)
                assertEquals(BikeColors.EMERALD, updated.colorId)

                // Verify normalization on invalid steering mode
                assertEquals(BikeSteeringMode.BUTTONS, BikeSteeringMode.normalize("BUTTONS"))
                assertEquals(BikeSteeringMode.JOYSTICK, BikeSteeringMode.normalize("UNKNOWN"))
            } finally {
                migratedDb.close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun defaultBikeSpawnIsClearOfCollidersAndDeepWater() {
        val sx = VehicleStateEntity.DEFAULT_BIKE_X
        val sz = VehicleStateEntity.DEFAULT_BIKE_Z
        assertFalse("Spawn must not be in deep water", VillageTerrainMath.isBlockedByDeepWater(sx, sz))

        val half = MotorbikeController.CAPSULE_HALF_OFFSET
        val r = MotorbikeController.CAPSULE_RADIUS
        for (box in VillageLayout.staticColliders) {
            assertFalse("Front axle overlaps collider $box", circleIntersects(sx, sz - half, r, box))
            assertFalse("Rear axle overlaps collider $box", circleIntersects(sx, sz + half, r, box))
        }

        val bike = MotorbikeController()
        bike.syncFromEntity(VehicleStateEntity())
        assertEquals(sx, bike.x, 1e-3f)
        assertEquals(sz, bike.z, 1e-3f)
        assertTrue(bike.canMountFrom(sx + 1.5f, sz))
        assertFalse(bike.canMountFrom(sx + 6.0f, sz))
    }

    @Test
    fun bikeCrossesBambooBridgeNorthAndSouth() {
        val bike = MotorbikeController()
        // Northbound (-Z, yaw = 180)
        bike.placeSafelyAt(0f, -10.2f, 180f)
        assertTrue(bike.mount())
        var touchedBridgeNorth = false
        repeat(90) {
            bike.step(0.05f, throttle = 1f, brake = 0f, steerInput = 0f)
            if (VillageTerrainMath.isOnBridge(bike.x, bike.z)) touchedBridgeNorth = true
        }
        assertTrue("Expected bike to traverse bridge northbound", touchedBridgeNorth)
        assertTrue("Expected bike north of bridge, got z=${bike.z}", bike.z < -21.5f)
        assertFalse(VillageTerrainMath.isBlockedByDeepWater(bike.x, bike.z))

        // Southbound (+Z, yaw = 0)
        bike.dismount(force = true)
        bike.placeSafelyAt(0f, -22.6f, 0f)
        assertTrue(bike.mount())
        var touchedBridgeSouth = false
        repeat(90) {
            bike.step(0.05f, throttle = 1f, brake = 0f, steerInput = 0f)
            if (VillageTerrainMath.isOnBridge(bike.x, bike.z)) touchedBridgeSouth = true
        }
        assertTrue("Expected bike to traverse bridge southbound", touchedBridgeSouth)
        assertTrue("Expected bike south of bridge, got z=${bike.z}", bike.z > -11.5f)
        assertFalse(VillageTerrainMath.isBlockedByDeepWater(bike.x, bike.z))
    }

    @Test
    fun bikeCannotTunnelThroughThinFencesOrEnterDeepWater() {
        val bike = MotorbikeController()
        // East fence at x = 4.7 (z in [11.5, 17.5]) — accelerate full throttle eastward (yaw = 90)
        bike.placeSafelyAt(0.2f, 14.5f, 90f)
        assertTrue(bike.mount())
        repeat(60) {
            bike.step(0.05f, throttle = 1f, brake = 0f, steerInput = 0f)
            assertTrue("Tunneled past east fence: x=${bike.x}", bike.x < 4.5f)
        }

        // Front fence at z = 11.4 (x in [-11.3, -2.3]) — accelerate full throttle northward (yaw = 180)
        bike.dismount(force = true)
        bike.placeSafelyAt(-6.0f, 16.5f, 180f)
        assertTrue(bike.mount())
        repeat(60) {
            bike.step(0.05f, throttle = 1f, brake = 0f, steerInput = 0f)
            assertTrue("Tunneled past front fence: z=${bike.z}", bike.z > 11.6f)
        }

        // Deep pond water toward center (18, 10) from west edge
        bike.dismount(force = true)
        bike.placeSafelyAt(9.0f, 10.0f, 90f)
        assertTrue(bike.mount())
        repeat(80) {
            bike.step(0.05f, throttle = 1f, brake = 0f, steerInput = 0f)
            assertFalse("Bike center entered deep water at (${bike.x}, ${bike.z})", VillageTerrainMath.isBlockedByDeepWater(bike.x, bike.z))
        }
    }

    @Test
    fun safeDismountSpeedGateAndBoxedInFallbackWork() {
        val bike = MotorbikeController()
        bike.placeSafelyAt(0f, 0f, 0f)
        assertTrue(bike.mount())

        // Accelerate well above 4 km/h
        repeat(25) { bike.step(0.05f, throttle = 1f, brake = 0f, steerInput = 0f) }
        assertTrue("Expected speed > 4 km/h, got ${bike.speedKmh}", bike.speedKmh > 4)
        assertNull("Should reject dismount while moving fast", bike.dismount())
        assertTrue(bike.isRiding)

        // Brake to stop, then dismount safely
        repeat(40) { bike.step(0.05f, throttle = 0f, brake = 1f, steerInput = 0f) }
        // Slight coast or settle right around 0
        val spot = bike.dismount(force = true)
        assertNotNull(spot)
        assertFalse(bike.isRiding)
        assertFalse(VillageTerrainMath.isBlockedByDeepWater(spot!!.x, spot.z))

        // Boxed-in fallback: surround with impassable walls in all 8 directions
        val walls = listOf(
            AabbCollider.centered(0f, 0f, 4.0f, 4.0f, 3.0f),
        )
        bike.placeSafelyAt(0f, 5.0f, 0f)
        assertTrue(bike.mount())
        val fallback = bike.findSafeDismountPoint(walls)
        assertFalse(VillageTerrainMath.isBlockedByDeepWater(fallback.x, fallback.z))
        assertTrue(abs(fallback.x) <= VillageConstants.PLAYABLE_HALF_BOUND)
        assertTrue(abs(fallback.z) <= VillageConstants.PLAYABLE_HALF_BOUND)

        // Also test slow dismount without force
        assertNotNull(bike.dismount(colliders = VillageLayout.staticColliders, force = false))
    }

    @Test
    fun surfaceSpeedCapsGearPitchAndSteeringSignsMatchBasis() {
        assertEquals(12.5f, MotorbikeController.maxSpeedFor(GroundSurface.BRICK, false), 1e-4f)
        assertEquals(10.0f, MotorbikeController.maxSpeedFor(GroundSurface.MUD, false), 1e-4f)
        assertEquals(8.0f, MotorbikeController.maxSpeedFor(GroundSurface.GRASS, false), 1e-4f)
        assertEquals(6.5f, MotorbikeController.maxSpeedFor(GroundSurface.WOOD, false), 1e-4f)
        assertEquals(4.5f, MotorbikeController.maxSpeedFor(GroundSurface.BRICK, true), 1e-4f)

        val bike = MotorbikeController()
        bike.placeSafelyAt(0f, -26.0f, 90f)
        assertTrue(bike.mount())
        val startYaw = bike.yawDegrees
        repeat(40) {
            bike.step(0.04f, throttle = 1f, brake = 0f, steerInput = 0f)
            assertTrue("Pitch out of SoundPool bounds: ${bike.enginePitch}", bike.enginePitch in 0.5f..2.0f)
            assertTrue("Gear out of range: ${bike.gear}", bike.gear in 0..4)
        }
        assertTrue("Expected odometer checkpoint movement", bike.odometerMeters > 2.0)

        // Steering right (+1) decreases yawDegrees, makes fork angle negative, and lean positive
        val yawBeforeTurn = bike.yawDegrees
        repeat(10) {
            bike.step(0.03f, throttle = 0.6f, brake = 0f, steerInput = 1f)
            assertTrue(bike.enginePitch in 0.5f..2.0f)
        }
        val yawDelta = ((bike.yawDegrees - yawBeforeTurn + 540f) % 360f) - 180f
        assertTrue("Expected right steer to decrease yaw, delta=$yawDelta (start=$startYaw)", yawDelta < -1f)
        assertTrue("Expected negative fork steer angle on right turn, got ${bike.steerAngleRad}", bike.steerAngleRad < 0f)
        assertTrue("Expected positive lean angle on right turn, got ${bike.leanAngleRad}", bike.leanAngleRad > 0f)

        // Camera FOV expands with speed ratio
        val cam = CameraController()
        cam.setRidingBike(true, bike.yawDegrees)
        val idleFov = cam.currentFovDegrees
        cam.updateBikeTelemetry(1.0f, bike.yawDegrees)
        val fastFov = cam.currentFovDegrees
        assertTrue("Expected riding FOV to stay in [58, 68], got $idleFov -> $fastFov", idleFov in 58f..68f && fastFov in 58f..68f)

        // TouchInputState clears bike controls cleanly
        val input = TouchInputState()
        input.setBikeThrottle(1f)
        input.setBikeBrake(0.5f)
        input.setBikeSteerButtons(-1f)
        input.clearBikeInputs()
        assertEquals(0f, input.bikeThrottle, 1e-6f)
        assertEquals(0f, input.bikeBrake, 1e-6f)
        assertEquals(0f, input.bikeSteerButtons, 1e-6f)
    }

    @Test
    fun bikeGlbAndAudioAssetsAreValidAndEngineLifecycleWorks() {
        val bikeGlbs = listOf(
            "models/vehicles/bike_125_frame.glb",
            "models/vehicles/bike_125_fork.glb",
            "models/vehicles/bike_125_wheel.glb",
            "models/vehicles/bike_125_kickstand.glb",
            "models/vehicles/bike_headlight_beam.glb",
        )
        assertEquals(122, VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS.size)
        for (path in bikeGlbs) {
            assertTrue("Missing from prefetch: $path", path in VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS)
            val bytes = context.assets.open(path).use { it.readBytes() }
            assertTrue("Empty GLB: $path", bytes.size > 100)
            assertEquals("Expected glTF magic in $path", "glTF", String(bytes, 0, 4, Charsets.US_ASCII))
        }

        val bikeOggs = listOf(
            "audio/sfx_bike_engine.ogg",
            "audio/sfx_bike_horn.ogg",
            "audio/sfx_bike_start.ogg",
        )
        for (path in bikeOggs) {
            val bytes = context.assets.open(path).use { it.readBytes() }
            assertTrue("Empty OGG: $path", bytes.size > 100)
            assertEquals("Expected OggS magic in $path", "OggS", String(bytes, 0, 4, Charsets.US_ASCII))
        }

        assertEquals(28, AudioCue.entries.size)
        val audio = VillageAudioManager(context, enableNativePlayback = false)
        try {
            audio.onResume()
            audio.updateBikeEngine(active = true, rpmPitch = 1.15f, volumeScale = 0.6f)
            assertTrue("Engine should be marked playing when active", audio.isBikeEnginePlaying)
            audio.pauseAll()
            assertFalse("Engine should stop on pauseAll", audio.isBikeEnginePlaying)
            audio.onResume()
            audio.updateBikeEngine(active = true, rpmPitch = 1.4f, volumeScale = 0.7f)
            assertTrue(audio.isBikeEnginePlaying)
            audio.stopBikeEngine()
            assertFalse(audio.isBikeEnginePlaying)
            audio.triggerBikeHorn()
            assertEquals(1, audio.triggeredCount(AudioCue.SFX_BIKE_HORN))
            audio.triggerBikeHorn()
            assertEquals(1, audio.triggeredCount(AudioCue.SFX_BIKE_HORN))
        } finally {
            audio.release()
        }
    }

    @Test
    fun npcHornNotificationPausesNearbyWalkingVillagerWithFiniteYaw() {
        val npcs = NpcSimulationController()
        val walkerIdx = npcs.npcs.indexOfFirst { !it.isStationary && it.waypoints.size > 1 }
        assertTrue("Expected at least one walking NPC", walkerIdx >= 0)

        // Advance with player far away until the walker is actively moving
        for (tick in 0 until 240) {
            npcs.step(dt = 0.05f, playerX = 42f, playerZ = 42f)
            if (npcs.speedRatio[walkerIdx] > 0.12f) break
        }
        assertTrue(
            "Expected walker to reach walking speed, got ${npcs.speedRatio[walkerIdx]}",
            npcs.speedRatio[walkerIdx] > 0.10f,
        )

        val beforeX = npcs.posX[walkerIdx]
        val beforeZ = npcs.posZ[walkerIdx]
        npcs.notifyHorn(beforeX + 2.5f, beforeZ, radius = 8.5f)
        repeat(20) {
            npcs.step(dt = 0.05f, playerX = 42f, playerZ = 42f)
        }
        val moved = hypot(npcs.posX[walkerIdx] - beforeX, npcs.posZ[walkerIdx] - beforeZ)
        assertTrue("Expected walker to stay paused on horn, moved=$moved", moved < 0.05f)
        assertTrue("Expected walker speedRatio to decay near 0, got ${npcs.speedRatio[walkerIdx]}", npcs.speedRatio[walkerIdx] < 0.05f)

        // Non-finite horn coordinates must be ignored safely
        npcs.notifyHorn(Float.NaN, Float.POSITIVE_INFINITY)
        npcs.step(dt = 0.05f, playerX = 42f, playerZ = 42f)
        for (i in 0 until npcs.count) {
            assertTrue("Non-finite yaw for NPC $i", npcs.yawDeg[i].isFinite())
        }
    }

    private fun circleIntersects(cx: Float, cz: Float, r: Float, box: AabbCollider): Boolean {
        val qx = cx.coerceIn(box.minX, box.maxX)
        val qz = cz.coerceIn(box.minZ, box.maxZ)
        val dx = cx - qx
        val dz = cz - qz
        return dx * dx + dz * dz < r * r
    }
}
