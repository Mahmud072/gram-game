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
import com.example.data.db.BikeColors
import com.example.data.db.VehicleStateEntity
import com.example.data.db.WeatherType
import com.example.data.repository.GameRepository
import com.example.domain.BikeRecallOutcome
import com.example.domain.LiveFishingHudState
import com.example.domain.LiveFishingPhase
import com.example.domain.OverlayScreen
import com.example.domain.SeasonCalendar
import com.example.domain.SimulationHudSnapshot
import com.example.domain.SmartphoneApp
import com.example.domain.SmartphoneForecast
import com.example.domain.UiToast
import com.example.domain.VillageConstants
import com.example.domain.WaypointCatalog
import com.example.domain.WaypointIds
import com.example.engine.character.MotorbikeController
import com.example.engine.character.RecallBikeResult
import com.example.engine.world.AabbCollider
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import com.example.viewmodel.EngineCommand
import com.example.viewmodel.GameViewModel
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone8Step3SmartphoneTest {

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

    private fun newVmFactory(repo: GameRepository): ViewModelProvider.Factory =
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
                GameViewModel(app, repo) as T
        }

    @Test
    fun smartphoneForecastIsDeterministicCoversSeasonTransitionsAndFormatsOdometer() {
        assertEquals(6, SmartphoneApp.launcherApps.size)
        assertFalse(SmartphoneApp.HOME in SmartphoneApp.launcherApps)
        assertEquals(6, SmartphoneApp.launcherApps.distinct().size)

        // Day rolls always lie inside 0..99 and stay deterministic across repeated calls
        for (day in listOf(-5, 0, 1, 2, 7, 15, 42, 999, 150_000)) {
            val r1 = SmartphoneForecast.deterministicDayRoll(day)
            val r2 = SmartphoneForecast.deterministicDayRoll(day)
            assertEquals(r1, r2)
            assertTrue("Roll $r1 out of range for day $day", r1 in 0..99)
        }

        // Across a season boundary, day 0 uses live weather regardless of forecast weights
        val boundaryDay = SeasonCalendar.DAYS_PER_SEASON
        val forecastA = SmartphoneForecast.buildThreeDayForecast(boundaryDay, WeatherType.RAINY)
        val forecastB = SmartphoneForecast.buildThreeDayForecast(boundaryDay, WeatherType.SUNNY)
        assertEquals(3, forecastA.size)
        assertTrue(forecastA[0].isLiveToday)
        assertEquals(WeatherType.RAINY, forecastA[0].expectedWeather)
        assertEquals(WeatherType.SUNNY, forecastB[0].expectedWeather)
        assertEquals(boundaryDay, forecastA[0].day)
        assertEquals(SeasonCalendar.seasonForDay(boundaryDay), forecastA[0].season)

        // Future days are independent of live today weather and match SeasonCalendar roll
        for (offset in 1..2) {
            assertFalse(forecastA[offset].isLiveToday)
            assertEquals(boundaryDay + offset, forecastA[offset].day)
            assertEquals(forecastA[offset].expectedWeather, forecastB[offset].expectedWeather)
            val expectedSeason = SeasonCalendar.seasonForDay(boundaryDay + offset)
            assertEquals(expectedSeason, forecastA[offset].season)
            val expectedWeather = SeasonCalendar.pickWeather(
                expectedSeason,
                SmartphoneForecast.deterministicDayRoll(boundaryDay + offset),
            )
            assertEquals(expectedWeather, forecastA[offset].expectedWeather)
            val totalWeight = forecastA[offset].sunnyChancePercent +
                forecastA[offset].cloudyChancePercent +
                forecastA[offset].rainChancePercent
            assertEquals(100, totalWeight)
        }
        assertTrue(forecastA[0].season != forecastA[1].season)

        // Clamped non-positive day defaults to day 1
        val clamped = SmartphoneForecast.buildThreeDayForecast(0, WeatherType.CLOUDY)
        assertEquals(1, clamped[0].day)

        // Odometer formatting sanitizes invalid/negative values and localizes Bengali digits
        assertEquals("0.0", SmartphoneForecast.formatOdometerKm(0.0, isBengali = false))
        assertEquals("0.0", SmartphoneForecast.formatOdometerKm(-125.0, isBengali = false))
        assertEquals("0.0", SmartphoneForecast.formatOdometerKm(Double.NaN, isBengali = false))
        assertEquals("0.0", SmartphoneForecast.formatOdometerKm(Double.POSITIVE_INFINITY, isBengali = false))
        assertEquals("12.4", SmartphoneForecast.formatOdometerKm(12_360.0, isBengali = false))
        assertEquals("১২.৪", SmartphoneForecast.formatOdometerKm(12_360.0, isBengali = true))
        assertEquals("999999.9", SmartphoneForecast.formatOdometerKm(9_999_999_999.0, isBengali = false))
    }

    @Test
    fun motorbikeRecallDeliversSafelyWithoutAddingOdometerAndHandlesGuards() {
        val controller = MotorbikeController()
        val initialOdometer = 4_250.5
        controller.syncFromEntity(
            VehicleStateEntity(
                posX = VehicleStateEntity.DEFAULT_BIKE_X,
                posZ = VehicleStateEntity.DEFAULT_BIKE_Z,
                yawDegrees = VehicleStateEntity.DEFAULT_BIKE_YAW_DEGREES,
                odometerMeters = initialOdometer,
            ),
        )

        // Already nearby returns AlreadyNearby without moving bike
        val nearResult = controller.recallNearPlayer(
            playerX = controller.x + 1.5f,
            playerZ = controller.z,
            playerYawDeg = 0f,
        )
        assertTrue(nearResult is RecallBikeResult.AlreadyNearby)
        assertEquals(initialOdometer, controller.odometerMeters, 1e-6)

        // On boat guard
        val boatResult = controller.recallNearPlayer(
            playerX = 20f,
            playerZ = -10f,
            playerYawDeg = 0f,
            isBoating = true,
        )
        assertTrue(boatResult is RecallBikeResult.OnBoat)

        // Already riding guard
        assertTrue(controller.mount())
        val ridingResult = controller.recallNearPlayer(
            playerX = 20f,
            playerZ = -10f,
            playerYawDeg = 0f,
        )
        assertTrue(ridingResult is RecallBikeResult.AlreadyRiding)
        controller.syncFromEntity(
            VehicleStateEntity(
                posX = VehicleStateEntity.DEFAULT_BIKE_X,
                posZ = VehicleStateEntity.DEFAULT_BIKE_Z,
                yawDegrees = VehicleStateEntity.DEFAULT_BIKE_YAW_DEGREES,
                odometerMeters = initialOdometer,
            ),
        )

        // Far away at market delivers safely nearby outside deep water & colliders with >= 1.85m clearance
        val market = WaypointCatalog.byId(WaypointIds.MARKET)!!
        val delivered = controller.recallNearPlayer(
            playerX = market.x,
            playerZ = market.z,
            playerYawDeg = 180f,
        )
        assertTrue("Expected Delivered at market, got $delivered", delivered is RecallBikeResult.Delivered)
        val d = delivered as RecallBikeResult.Delivered
        val distToPlayer = hypot(d.x - market.x, d.z - market.z)
        assertTrue("Clearance $distToPlayer < 1.85m", distToPlayer >= 1.85f)
        assertTrue("Delivered too far: $distToPlayer", distToPlayer <= 8.0f)
        assertTrue(abs(d.x) <= VillageConstants.PLAYABLE_HALF_BOUND)
        assertTrue(abs(d.z) <= VillageConstants.PLAYABLE_HALF_BOUND)
        assertFalse(VillageTerrainMath.isBlockedByDeepWater(d.x, d.z))
        assertEquals(0f, controller.speedMps, 1e-4f)
        assertEquals(0f, controller.kickstandAngleRad, 1e-4f)
        assertTrue(controller.kickstandRollRad < 0f)
        assertFalse(controller.isRiding)
        assertEquals(initialOdometer, controller.odometerMeters, 1e-6)
        assertTrue(controller.isDirty)

        // When standing near the farmland plots, pass 0 prefers keeping the bike off crop beds & bridge
        val farm = WaypointCatalog.byId(WaypointIds.FARMLAND)!!
        val farmResult = controller.recallNearPlayer(
            playerX = farm.x,
            playerZ = farm.z,
            playerYawDeg = 90f,
        )
        assertTrue(farmResult is RecallBikeResult.Delivered)
        val fd = farmResult as RecallBikeResult.Delivered
        assertFalse(MotorbikeController.isInsideCropPlot(fd.x, fd.z))
        assertFalse(VillageTerrainMath.isOnBridge(fd.x, fd.z))
        assertEquals(initialOdometer, controller.odometerMeters, 1e-6)

        // Completely enclosed around market falls back safely to the home courtyard
        val enclosedColliders = VillageLayout.staticColliders + AabbCollider.centered(
            cx = market.x,
            cz = market.z,
            widthX = 20f,
            depthZ = 20f,
            heightY = 4f,
        )
        val rescued = controller.recallNearPlayer(
            playerX = market.x,
            playerZ = market.z,
            playerYawDeg = 0f,
            colliders = enclosedColliders,
        )
        assertTrue("Expected RescuedToCourtyard, got $rescued", rescued is RecallBikeResult.RescuedToCourtyard)
        val rc = rescued as RecallBikeResult.RescuedToCourtyard
        assertEquals(VehicleStateEntity.DEFAULT_BIKE_X, rc.x, 1.5f)
        assertEquals(VehicleStateEntity.DEFAULT_BIKE_Z, rc.z, 1.5f)
        assertEquals(initialOdometer, controller.odometerMeters, 1e-6)

        // Non-finite player coordinates rescue cleanly to courtyard without NaN
        val nanRescued = controller.recallNearPlayer(
            playerX = Float.NaN,
            playerZ = Float.POSITIVE_INFINITY,
            playerYawDeg = Float.NaN,
        )
        assertTrue(nanRescued is RecallBikeResult.RescuedToCourtyard)
        assertTrue(controller.x.isFinite() && controller.y.isFinite() && controller.z.isFinite())
        assertTrue(controller.yawDegrees.isFinite())
        assertEquals(initialOdometer, controller.odometerMeters, 1e-6)
    }

    @Test
    fun viewModelManagesSmartphoneLifecycleRecallAndBikeColorPersistence() = runTest {
        assertEquals(6, AmarGramDatabase.SCHEMA_VERSION)
        val dbName = "amar_gram_step3_smartphone_test.db"
        app.deleteDatabase(dbName)
        val db = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        val store = ViewModelStore()
        val dispatched = mutableListOf<EngineCommand>()
        var vm: GameViewModel? = null
        try {
            val repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
            val factory = newVmFactory(repo)
            val created = ViewModelProvider.create(store, factory)[GameViewModel::class.java]
            vm = created
            idleUntil { created.uiState.value.isInitialized }
            created.bindEngine(
                onCommand = { dispatched += it },
                capturePayload = { null },
                hasDirty = { false },
                markSaved = {},
            )

            // Blocked on main menu
            created.openSmartphone()
            assertFalse(created.uiState.value.isSmartphoneOpen)

            created.confirmStartNewGame()
            idleUntil { created.uiState.value.overlay == OverlayScreen.PLAYING && created.uiState.value.hasActiveSave }
            dispatched.clear()

            // Opens unpaused on HOME, switches apps, and Back pops app -> HOME -> closed
            created.toggleSmartphone()
            assertTrue(created.uiState.value.isSmartphoneOpen)
            assertEquals(SmartphoneApp.HOME, created.uiState.value.smartphoneApp)
            assertEquals(OverlayScreen.PLAYING, created.uiState.value.overlay)

            created.selectSmartphoneApp(SmartphoneApp.WEATHER)
            assertEquals(SmartphoneApp.WEATHER, created.uiState.value.smartphoneApp)

            created.navigateSmartphoneBack()
            assertTrue(created.uiState.value.isSmartphoneOpen)
            assertEquals(SmartphoneApp.HOME, created.uiState.value.smartphoneApp)

            created.navigateSmartphoneBack()
            assertFalse(created.uiState.value.isSmartphoneOpen)

            // Mutually exclusive with expanded map
            created.openSmartphone(SmartphoneApp.MAP)
            assertTrue(created.uiState.value.isSmartphoneOpen)
            assertFalse(created.uiState.value.isExpandedMapOpen)
            created.openExpandedMap()
            assertTrue(created.uiState.value.isExpandedMapOpen)
            assertFalse(created.uiState.value.isSmartphoneOpen)
            assertEquals(SmartphoneApp.HOME, created.uiState.value.smartphoneApp)
            created.openSmartphone(SmartphoneApp.GARAGE)
            assertTrue(created.uiState.value.isSmartphoneOpen)
            assertFalse(created.uiState.value.isExpandedMapOpen)

            // Closes automatically on pause
            created.openPause()
            assertFalse(created.uiState.value.isSmartphoneOpen)
            created.resumeGame()

            // Closes automatically on photo mode
            created.openSmartphone(SmartphoneApp.GARAGE)
            created.openPhotoMode()
            idleUntil { created.uiState.value.overlay == OverlayScreen.PHOTO_MODE }
            assertFalse(created.uiState.value.isSmartphoneOpen)
            created.closePhotoMode()
            idleUntil { created.uiState.value.overlay == OverlayScreen.PLAYING }

            // Closes and stays blocked during live fishing
            created.openSmartphone()
            created.onLiveFishingHudChanged(LiveFishingHudState(LiveFishingPhase.AIMING))
            assertFalse(created.uiState.value.isSmartphoneOpen)
            created.openSmartphone()
            assertFalse(created.uiState.value.isSmartphoneOpen)
            created.onLiveFishingHudChanged(null)

            // Closes and stays blocked while riding bike; callBike reports AlreadyRiding
            created.openSmartphone()
            created.onBikeRideStateChanged(isRiding = true)
            assertFalse(created.uiState.value.isSmartphoneOpen)
            created.openSmartphone()
            assertFalse(created.uiState.value.isSmartphoneOpen)
            dispatched.clear()
            created.callBike()
            assertTrue(dispatched.isEmpty())
            assertEquals(UiToast.BikeCallAlreadyRiding, created.uiState.value.toast)
            created.onBikeRideStateChanged(isRiding = false)

            // callBike while boating emits OnBoat without dispatching RecallBike
            created.onHudSnapshot(SimulationHudSnapshot(isBoating = true))
            dispatched.clear()
            created.callBike()
            assertTrue(dispatched.isEmpty())
            assertEquals(UiToast.BikeCallOnBoat, created.uiState.value.toast)
            created.onHudSnapshot(SimulationHudSnapshot(isBoating = false))

            // callBike on foot dispatches RecallBike
            dispatched.clear()
            created.callBike()
            assertEquals(listOf(EngineCommand.RecallBike), dispatched)

            // onBikeRecallResult updates bike/hud coords and silently clears bike waypoint on DELIVERED_NEARBY
            created.setActiveWaypoint(WaypointIds.BIKE)
            assertEquals(WaypointIds.BIKE, created.uiState.value.activeWaypointId)
            created.onBikeRecallResult(BikeRecallOutcome.DELIVERED_NEARBY, -12.5f, -18.25f)
            assertEquals(-12.5f, created.uiState.value.bike.posX, 1e-4f)
            assertEquals(-18.25f, created.uiState.value.bike.posZ, 1e-4f)
            assertEquals(-12.5f, created.uiState.value.hud.bikeX, 1e-4f)
            assertEquals(-18.25f, created.uiState.value.hud.bikeZ, 1e-4f)
            assertEquals("", created.uiState.value.activeWaypointId)
            assertEquals(UiToast.BikeRecalledNearby, created.uiState.value.toast)

            // Rescued to courtyard preserves non-bike waypoint and emits courtyard toast
            created.setActiveWaypoint(WaypointIds.MARKET)
            created.onBikeRecallResult(
                BikeRecallOutcome.RESCUED_TO_COURTYARD,
                VehicleStateEntity.DEFAULT_BIKE_X,
                VehicleStateEntity.DEFAULT_BIKE_Z,
            )
            assertEquals(WaypointIds.MARKET, created.uiState.value.activeWaypointId)
            assertEquals(UiToast.BikeRecalledCourtyard, created.uiState.value.toast)

            // Non-finite coordinates do not corrupt stored bike coords
            created.onBikeRecallResult(BikeRecallOutcome.DELIVERED_NEARBY, Float.NaN, Float.POSITIVE_INFINITY)
            assertTrue(created.uiState.value.bike.posX.isFinite())
            assertTrue(created.uiState.value.bike.posZ.isFinite())

            // Bike repaint dispatches SetBikeColor, normalizes invalid values, and persists in Room v6
            assertEquals(BikeColors.CRIMSON, created.uiState.value.bike.colorId)
            dispatched.clear()
            created.setBikeColor(BikeColors.EMERALD)
            assertEquals(BikeColors.EMERALD, created.uiState.value.bike.colorId)
            assertEquals(UiToast.BikeColorChanged(BikeColors.EMERALD), created.uiState.value.toast)
            assertEquals(listOf(EngineCommand.SetBikeColor(BikeColors.EMERALD)), dispatched)
            idleUntil { db.vehicleDao().getVehicle()?.colorId == BikeColors.EMERALD }
            assertEquals(BikeColors.EMERALD, db.vehicleDao().getVehicle()?.colorId)

            // Invalid color falls back to crimson
            dispatched.clear()
            created.setBikeColor("neon_rainbow")
            assertEquals(BikeColors.CRIMSON, created.uiState.value.bike.colorId)
            assertEquals(listOf(EngineCommand.SetBikeColor(BikeColors.CRIMSON)), dispatched)
            idleUntil { db.vehicleDao().getVehicle()?.colorId == BikeColors.CRIMSON }

            // Set cobalt and confirm a brand-new ViewModel restores it onContinueClicked()
            created.setBikeColor(BikeColors.COBALT)
            idleUntil { db.vehicleDao().getVehicle()?.colorId == BikeColors.COBALT }
            val store2 = ViewModelStore()
            try {
                val vm2 = ViewModelProvider.create(store2, factory)[GameViewModel::class.java]
                idleUntil { vm2.uiState.value.isInitialized }
                vm2.onContinueClicked()
                idleUntil {
                    vm2.uiState.value.overlay == OverlayScreen.PLAYING &&
                        vm2.uiState.value.bike.colorId == BikeColors.COBALT
                }
                assertEquals(BikeColors.COBALT, vm2.uiState.value.bike.colorId)
                assertFalse(vm2.uiState.value.isSmartphoneOpen)
            } finally {
                store2.clear()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }
        } finally {
            vm?.unbindEngine()
            store.clear()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            db.close()
            app.deleteDatabase(dbName)
        }
    }
}
