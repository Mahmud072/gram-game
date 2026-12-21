package com.example

import android.app.Application
import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.AnimalEntity
import com.example.data.db.AnimalType
import com.example.data.db.BuildingEntity
import com.example.data.db.ConstructionStatus
import com.example.data.db.CropPlotEntity
import com.example.data.db.WeatherType
import com.example.data.repository.GameRepository
import com.example.domain.AnimalZones
import com.example.domain.BuildingIds
import com.example.domain.LiveFishingHudState
import com.example.domain.LiveFishingPhase
import com.example.domain.MinimapNpcDot
import com.example.domain.MinimapProjection
import com.example.domain.OverlayScreen
import com.example.domain.SaveStatePayload
import com.example.domain.SimulationHudSnapshot
import com.example.domain.UiToast
import com.example.domain.VillageConstants
import com.example.domain.WaypointCatalog
import com.example.domain.WaypointIds
import com.example.engine.world.VillageTerrainMath
import com.example.ui.controls.computeReadyWaypointIds
import com.example.viewmodel.GameViewModel
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone8Step2MinimapHudTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext<Application>()
    }

    private suspend fun idleUntil(timeoutMs: Long = 3_000L, predicate: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun northUpProjectionMapsCardinalDirectionsAndFutureSpan() {
        val span = 42f
        val center = MinimapProjection.projectNorthUp(0f, 0f, viewHalfSpan = span)
        assertTrue(center.isInside)
        assertEquals(0.5f, center.u, 1e-4f)
        assertEquals(0.5f, center.v, 1e-4f)

        // North (-Z) is top, South (+Z) is bottom, East (+X) is right, West (-X) is left
        val north = MinimapProjection.projectNorthUp(0f, -21f, viewHalfSpan = span)
        assertEquals(0.5f, north.u, 1e-4f)
        assertEquals(0.25f, north.v, 1e-4f)

        val south = MinimapProjection.projectNorthUp(0f, 21f, viewHalfSpan = span)
        assertEquals(0.5f, south.u, 1e-4f)
        assertEquals(0.75f, south.v, 1e-4f)

        val east = MinimapProjection.projectNorthUp(21f, 0f, viewHalfSpan = span)
        assertEquals(0.75f, east.u, 1e-4f)
        assertEquals(0.5f, east.v, 1e-4f)

        val west = MinimapProjection.projectNorthUp(-21f, 0f, viewHalfSpan = span)
        assertEquals(0.25f, west.u, 1e-4f)
        assertEquals(0.5f, west.v, 1e-4f)

        // Out-of-bounds clamping & edge chevron direction
        val farEast = MinimapProjection.projectNorthUp(100f, 0f, viewHalfSpan = span)
        assertFalse(farEast.isInside)
        assertTrue(farEast.clampedU > 0.9f && farEast.clampedU < 1f)
        assertEquals(90f, farEast.edgeAngleDeg, 0.5f)

        val farNorth = MinimapProjection.projectNorthUp(0f, -100f, viewHalfSpan = span)
        assertFalse(farNorth.isInside)
        assertTrue(farNorth.clampedV in 0.01f..0.1f)
        assertTrue(abs(farNorth.edgeAngleDeg) < 0.5f || abs(farNorth.edgeAngleDeg - 360f) < 0.5f)

        // Future Step 5 expanded map span compatibility
        val expanded = MinimapProjection.projectNorthUp(40f, -40f, viewHalfSpan = 80f)
        assertTrue(expanded.isInside)
        assertEquals(0.75f, expanded.u, 1e-4f)
        assertEquals(0.25f, expanded.v, 1e-4f)
    }

    @Test
    fun playerArrowRotationMatchesWorldYawConvention() {
        // Forward vector is (sin(yaw), 0, cos(yaw)): 180 = North (0° UP), 90 = East (90° RIGHT)
        assertEquals(0f, MinimapProjection.playerArrowRotationDegrees(180f), 1e-3f)
        assertEquals(90f, MinimapProjection.playerArrowRotationDegrees(90f), 1e-3f)
        assertEquals(180f, MinimapProjection.playerArrowRotationDegrees(0f), 1e-3f)
        assertEquals(270f, MinimapProjection.playerArrowRotationDegrees(270f), 1e-3f)
        assertEquals(270f, MinimapProjection.playerArrowRotationDegrees(-90f), 1e-3f)
        assertEquals(0f, MinimapProjection.playerArrowRotationDegrees(540f), 1e-3f)
        assertEquals(0f, MinimapProjection.playerArrowRotationDegrees(Float.NaN), 1e-3f)
        assertEquals(0f, MinimapProjection.playerArrowRotationDegrees(Float.POSITIVE_INFINITY), 1e-3f)
        assertEquals(0f, MinimapProjection.playerArrowRotationDegrees(Float.NEGATIVE_INFINITY), 1e-3f)
    }

    @Test
    fun nonFiniteInputsAreSafelySanitized() {
        val nanPos = MinimapProjection.projectNorthUp(Float.NaN, 5f)
        assertFalse(nanPos.isInside)
        assertEquals(0.5f, nanPos.u, 1e-4f)
        assertEquals(0.5f, nanPos.v, 1e-4f)

        val nanSpan = MinimapProjection.projectNorthUp(0f, 0f, viewHalfSpan = Float.NaN)
        assertFalse(nanSpan.isInside)
        assertTrue(nanSpan.clampedU.isFinite() && nanSpan.clampedV.isFinite())

        assertEquals(0f, MinimapProjection.distance2D(Float.NaN, 0f, 10f, 10f), 1e-4f)
        assertEquals(0f, MinimapProjection.distance2D(Float.POSITIVE_INFINITY, 0f, 0f, 0f), 1e-4f)
        assertEquals(5f, MinimapProjection.distance2D(0f, 0f, 3f, 4f), 1e-4f)

        assertEquals(0, MinimapProjection.roundedMeters(Float.NaN))
        assertEquals(0, MinimapProjection.roundedMeters(-4.2f))
        assertEquals(5, MinimapProjection.roundedMeters(4.6f))

        assertFalse(WaypointCatalog.hasArrived(Float.NaN))
        assertFalse(WaypointCatalog.hasArrived(Float.POSITIVE_INFINITY))
        assertTrue(WaypointCatalog.hasArrived(WaypointCatalog.ARRIVAL_RADIUS_METERS))
        assertFalse(WaypointCatalog.hasArrived(WaypointCatalog.ARRIVAL_RADIUS_METERS + 0.05f))

        assertNull(
            WaypointCatalog.resolve(
                id = WaypointIds.BIKE,
                playerX = 0f,
                playerZ = 0f,
                bikeX = Float.NaN,
                bikeZ = 0f,
            ),
        )
    }

    @Test
    fun waypointCatalogResolvesStaticAndDynamicBikeAndReadyBadges() {
        assertEquals(13, WaypointCatalog.staticLandmarks.size)
        assertEquals(14, WaypointCatalog.allDefinitions.size)
        assertEquals(14, WaypointCatalog.allDefinitions.map { it.id }.distinct().size)

        // Every static landmark approach lies inside playable bounds and outside deep water
        for (def in WaypointCatalog.staticLandmarks) {
            assertTrue("${def.id} x out of bounds", abs(def.x) <= VillageConstants.PLAYABLE_HALF_BOUND)
            assertTrue("${def.id} z out of bounds", abs(def.z) <= VillageConstants.PLAYABLE_HALF_BOUND)
            assertFalse(
                "${def.id} should not sit in deep water",
                VillageTerrainMath.isBlockedByDeepWater(def.x, def.z),
            )
            assertNotNull(WaypointCatalog.byId(def.id))
        }

        assertEquals(WaypointIds.MARKET, WaypointCatalog.normalizeId("  market  "))
        assertEquals("", WaypointCatalog.normalizeId("unknown_place"))
        assertEquals("", WaypointCatalog.normalizeId(null))

        val parkedBike = WaypointCatalog.resolve(
            id = WaypointIds.BIKE,
            playerX = 0f,
            playerZ = 0f,
            bikeX = 6f,
            bikeZ = 8f,
            isRidingBike = false,
        )
        assertNotNull(parkedBike)
        assertEquals(10f, parkedBike!!.distanceMeters, 1e-3f)

        val ridingBike = WaypointCatalog.resolve(
            id = WaypointIds.BIKE,
            playerX = 0f,
            playerZ = 0f,
            bikeX = 6f,
            bikeZ = 8f,
            isRidingBike = true,
        )
        assertNull(ridingBike)

        val listParked = WaypointCatalog.resolveAllForList(
            playerX = -3.5f,
            playerZ = 23.7f,
            bikeX = 20f,
            bikeZ = 20f,
            isRidingBike = false,
            activeId = WaypointIds.MOSQUE,
        )
        assertEquals(WaypointIds.BIKE, listParked.first().id)
        assertEquals(WaypointIds.MOSQUE, listParked[1].id)

        val listRiding = WaypointCatalog.resolveAllForList(
            playerX = -3.5f,
            playerZ = 23.7f,
            bikeX = -3.5f,
            bikeZ = 23.7f,
            isRidingBike = true,
            activeId = "",
        )
        assertFalse(listRiding.any { it.id == WaypointIds.BIKE })
        assertEquals(WaypointIds.HOME, listRiding.first().id)

        // Ready badge computation respects built state for shelters
        val ready = computeReadyWaypointIds(
            cropPlots = listOf(CropPlotEntity(plotId = 1, isReadyToHarvest = true, worldX = -11.5f, worldZ = 7.2f)),
            animals = listOf(
                AnimalEntity(animalType = AnimalType.POND_FISH_BATCH, zoneId = AnimalZones.POND_GHAT, productionReady = true),
                AnimalEntity(animalType = AnimalType.CHICKEN, zoneId = AnimalZones.CHICKEN_SHELTER, productionReady = true),
                AnimalEntity(animalType = AnimalType.COW, zoneId = AnimalZones.COW_SHED, productionReady = true),
            ),
            buildings = listOf(
                BuildingEntity(
                    buildingId = BuildingIds.CHICKEN_SHELTER,
                    buildingType = BuildingIds.CHICKEN_SHELTER,
                    constructionStatus = ConstructionStatus.BUILT,
                    upgradeLevel = 1,
                    worldX = -10.0f,
                    worldZ = 19.0f,
                ),
                BuildingEntity(
                    buildingId = BuildingIds.COW_SHED,
                    buildingType = BuildingIds.COW_SHED,
                    constructionStatus = ConstructionStatus.SITE,
                    upgradeLevel = 0,
                    worldX = 8.0f,
                    worldZ = 21.0f,
                ),
            ),
        )
        assertTrue(WaypointIds.FARMLAND in ready)
        assertTrue(WaypointIds.POND in ready)
        assertTrue(WaypointIds.CHICKEN_SHELTER in ready)
        assertFalse(WaypointIds.COW_SHED in ready)

        // SimulationHudSnapshot structural equality with List<MinimapNpcDot>
        val s1 = SimulationHudSnapshot(npcDots = listOf(MinimapNpcDot("a", 1f, 2f, false)))
        val s2 = SimulationHudSnapshot(npcDots = listOf(MinimapNpcDot("a", 1f, 2f, false)))
        val s3 = SimulationHudSnapshot(npcDots = listOf(MinimapNpcDot("a", 1.5f, 2f, false)))
        assertEquals(s1, s2)
        assertNotEquals(s1, s3)
    }

    @Test
    fun roomV6PersistsActiveWaypointAndShowMinimapWithoutSchemaBump() = runTest {
        assertEquals(7, AmarGramDatabase.SCHEMA_VERSION)
        val dbName = "amar_gram_step2_persistence_test.db"
        app.deleteDatabase(dbName)
        val db = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
            val started = repo.startNewGame(nowEpochMs = 1_000L)
            assertEquals("", started.player.activeWaypointId)
            assertTrue(started.settings.showMinimap)

            repo.updateActiveWaypoint(WaypointIds.MARKET)
            // Saving transform must NOT clobber activeWaypointId
            repo.saveProgress(
                SaveStatePayload(
                    posX = 2f,
                    posY = 0.1f,
                    posZ = 4f,
                    yawDegrees = 90f,
                    currentDay = 2,
                    timeOfDayMinutes = 540f,
                    weather = WeatherType.SUNNY,
                    weatherDurationLeftMinutes = 120f,
                    totalElapsedGameMinutes = 1_980.0,
                ),
            )
            assertEquals(WaypointIds.MARKET, repo.loadActiveSave()!!.player.activeWaypointId)

            repo.updateActiveWaypoint("invalid_id")
            assertEquals("", repo.loadActiveSave()!!.player.activeWaypointId)

            repo.updateActiveWaypoint(WaypointIds.MOSQUE)
            repo.updateSettings { it.copy(showMinimap = false) }
            assertFalse(db.gameSettingsDao().getSettings()!!.showMinimap)

            // New game clears waypoint but preserves user's showMinimap preference
            val fresh = repo.startNewGame(nowEpochMs = 2_000L)
            assertEquals("", fresh.player.activeWaypointId)
            assertFalse(fresh.settings.showMinimap)
        } finally {
            db.close()
            app.deleteDatabase(dbName)
        }
    }

    @Test
    fun viewModelManagesExpandedMapWaypointsArrivalAndMinimapToggle() = runTest {
        val dbName = "amar_gram_step2_vm_test.db"
        app.deleteDatabase(dbName)
        val db = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        val store = ViewModelStore()
        try {
            val repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
            val factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
                    GameViewModel(app, repo) as T
            }
            val vm = ViewModelProvider.create(store, factory)[GameViewModel::class.java]
            idleUntil { vm.uiState.value.isInitialized }

            // Cannot open expanded map from main menu
            vm.openExpandedMap()
            assertFalse(vm.uiState.value.isExpandedMapOpen)

            vm.confirmStartNewGame()
            idleUntil { vm.uiState.value.overlay == OverlayScreen.PLAYING && vm.uiState.value.hasActiveSave }
            assertEquals("", vm.uiState.value.activeWaypointId)

            // Expanded map stays unpaused (overlay remains PLAYING)
            vm.openExpandedMap()
            assertTrue(vm.uiState.value.isExpandedMapOpen)
            assertEquals(OverlayScreen.PLAYING, vm.uiState.value.overlay)

            // Set & toggle same waypoint off
            vm.setActiveWaypoint(WaypointIds.MARKET)
            assertEquals(WaypointIds.MARKET, vm.uiState.value.activeWaypointId)
            assertEquals(UiToast.WaypointSet(WaypointIds.MARKET), vm.uiState.value.toast)

            vm.setActiveWaypoint(WaypointIds.MARKET)
            assertEquals("", vm.uiState.value.activeWaypointId)
            assertEquals(UiToast.WaypointCleared, vm.uiState.value.toast)

            // Arrival auto-clears waypoint within 3.5m
            vm.setActiveWaypoint(WaypointIds.POND)
            assertEquals(WaypointIds.POND, vm.uiState.value.activeWaypointId)
            val pond = WaypointCatalog.byId(WaypointIds.POND)!!
            vm.onHudSnapshot(SimulationHudSnapshot(posX = pond.x + 1.0f, posZ = pond.z))
            assertEquals("", vm.uiState.value.activeWaypointId)
            assertEquals(UiToast.WaypointArrived(WaypointIds.POND), vm.uiState.value.toast)

            // Bike waypoint clears silently on mount, and cannot be set while riding
            vm.setActiveWaypoint(WaypointIds.BIKE)
            assertEquals(WaypointIds.BIKE, vm.uiState.value.activeWaypointId)
            vm.onBikeRideStateChanged(isRiding = true)
            assertEquals("", vm.uiState.value.activeWaypointId)
            assertEquals(UiToast.MountedBike, vm.uiState.value.toast)
            vm.setActiveWaypoint(WaypointIds.BIKE)
            assertEquals("", vm.uiState.value.activeWaypointId)
            vm.onBikeRideStateChanged(isRiding = false)

            // Expanded map closes automatically on pause & live fishing
            vm.openExpandedMap()
            assertTrue(vm.uiState.value.isExpandedMapOpen)
            vm.openPause()
            assertFalse(vm.uiState.value.isExpandedMapOpen)
            vm.resumeGame()
            vm.openExpandedMap()
            assertTrue(vm.uiState.value.isExpandedMapOpen)
            vm.onLiveFishingHudChanged(LiveFishingHudState(LiveFishingPhase.AIMING))
            assertFalse(vm.uiState.value.isExpandedMapOpen)
            vm.onLiveFishingHudChanged(null)

            // Minimap visibility toggle updates settings flow & Room
            vm.setShowMinimap(false)
            idleUntil { !vm.uiState.value.settings.showMinimap }
            assertFalse(vm.uiState.value.settings.showMinimap)
            assertFalse(db.gameSettingsDao().getSettings()!!.showMinimap)

            // Save a waypoint and confirm onContinueClicked restores it on a fresh ViewModel
            vm.setActiveWaypoint(WaypointIds.SCHOOL)
            idleUntil { db.playerDao().getPlayer()?.activeWaypointId == WaypointIds.SCHOOL }
            val store2 = ViewModelStore()
            try {
                val vm2 = ViewModelProvider.create(store2, factory)[GameViewModel::class.java]
                idleUntil { vm2.uiState.value.isInitialized }
                vm2.onContinueClicked()
                idleUntil { vm2.uiState.value.overlay == OverlayScreen.PLAYING }
                assertEquals(WaypointIds.SCHOOL, vm2.uiState.value.activeWaypointId)
                assertFalse(vm2.uiState.value.isExpandedMapOpen)
            } finally {
                store2.clear()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }
        } finally {
            store.clear()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            db.close()
            app.deleteDatabase(dbName)
        }
    }
}
