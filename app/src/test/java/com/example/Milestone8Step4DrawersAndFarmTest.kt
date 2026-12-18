package com.example

import android.app.Application
import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioCue
import com.example.audio.VillageAudioManager
import com.example.data.db.AmarGramDatabase
import com.example.data.repository.GameRepository
import com.example.domain.BuildingIds
import com.example.domain.NpcIds
import com.example.domain.OverlayScreen
import com.example.domain.SimulationHudSnapshot
import com.example.engine.character.BoatRideController
import com.example.engine.render.AnimalAndFishRenderer
import com.example.engine.render.HeldToolRenderer
import com.example.engine.render.VillageAssetLoader
import com.example.engine.world.VillageTerrainMath
import com.example.viewmodel.EngineCommand
import com.example.viewmodel.GameViewModel
import java.nio.ByteBuffer
import java.nio.ByteOrder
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
class Milestone8Step4DrawersAndFarmTest {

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
    fun overlayDrawerClassificationMatchesExactSevenGameplayPanels() {
        val expectedDrawers = setOf(
            OverlayScreen.MARKET,
            OverlayScreen.INVENTORY,
            OverlayScreen.MISSIONS,
            OverlayScreen.FARM_PLOT,
            OverlayScreen.POND_GHAT,
            OverlayScreen.ANIMAL_SHELTER,
            OverlayScreen.KITCHEN,
        )
        val actualDrawers = OverlayScreen.entries.filter { it.isGameplayDrawer }.toSet()
        assertEquals(expectedDrawers, actualDrawers)

        for (nonDrawer in listOf(
            OverlayScreen.MAIN_MENU,
            OverlayScreen.PLAYING,
            OverlayScreen.PAUSED,
            OverlayScreen.SETTINGS,
            OverlayScreen.ABOUT,
            OverlayScreen.INTERACT,
            OverlayScreen.NPC_DIALOGUE,
            OverlayScreen.FISHING_MINIGAME,
            OverlayScreen.PHOTO_MODE,
        )) {
            assertFalse("$nonDrawer must not be marked as a gameplay drawer", nonDrawer.isGameplayDrawer)
        }

        // SimulationHudSnapshot default remains false
        assertFalse(SimulationHudSnapshot().isNearPondBoat)
    }

    @Test
    fun boatPaddlePhaseAndDirectBoardingRadiusBehaveSafely() {
        val boat = BoatRideController()
        assertEquals(0f, boat.paddlePhase, 1e-6f)
        assertTrue(boat.canBoardFrom(BoatRideController.BOARD_X, BoatRideController.BOARD_Z))
        assertTrue(boat.canBoardFrom(BoatRideController.SHORE_X, BoatRideController.SHORE_Z))
        assertTrue(
            boat.canBoardFrom(
                BoatRideController.SHORE_X - (BoatRideController.DIRECT_BOARD_SHORE_RADIUS - 0.1f),
                BoatRideController.SHORE_Z,
            ),
        )
        assertFalse(boat.canBoardFrom(-20f, -20f))
        assertFalse(boat.canBoardFrom(Float.NaN, BoatRideController.SHORE_Z))
        assertFalse(boat.canBoardFrom(BoatRideController.SHORE_X, Float.POSITIVE_INFINITY))

        boat.boardAtGhat()
        assertFalse("Cannot board while already boating", boat.canBoardFrom(BoatRideController.SHORE_X, BoatRideController.SHORE_Z))

        // Idle gentle paddle drift stays finite and advances
        var t = 0f
        repeat(20) {
            t += 0.03f
            boat.step(0.03f, t, 0f, 0f, 0f)
        }
        val idlePhase = boat.paddlePhase
        assertTrue(idlePhase.isFinite() && idlePhase > 0f)

        // Rowing forward advances phase faster and triggers paddle splash
        var splashCount = 0
        repeat(80) {
            t += 0.03f
            boat.step(0.03f, t, 0f, 1f, 0f, onPaddleSplash = { splashCount += 1 })
        }
        assertTrue(boat.paddlePhase.isFinite() && boat.paddlePhase >= 0f)
        assertTrue("Expected paddle splash while rowing", splashCount >= 1)

        // Disembark and reset clear paddlePhase back to 0
        boat.disembark()
        assertEquals(0f, boat.paddlePhase, 1e-6f)

        boat.boardAtGhat()
        boat.step(0.03f, 5f, 0f, 1f, 0f)
        boat.reset()
        assertEquals(0f, boat.paddlePhase, 1e-6f)
    }

    @Test
    fun openingSevenDrawersNeverPausesWorldAndClearsTransientInput() = runTest {
        assertEquals(6, AmarGramDatabase.SCHEMA_VERSION)
        val dbName = "amar_gram_step4_drawers_test.db"
        app.deleteDatabase(dbName)
        val db = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        val store = ViewModelStore()
        val dispatched = mutableListOf<EngineCommand>()
        var vm: GameViewModel? = null
        try {
            val repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
            val created = ViewModelProvider.create(store, newVmFactory(repo))[GameViewModel::class.java]
            vm = created
            idleUntil { created.uiState.value.isInitialized }
            created.bindEngine(
                onCommand = { dispatched += it },
                capturePayload = { null },
                hasDirty = { false },
                markSaved = {},
            )

            created.confirmStartNewGame()
            idleUntil { created.uiState.value.overlay == OverlayScreen.PLAYING && created.uiState.value.hasActiveSave }

            val openActions: List<Pair<OverlayScreen, () -> Unit>> = listOf(
                OverlayScreen.MARKET to { created.openMarket() },
                OverlayScreen.INVENTORY to { created.openInventory() },
                OverlayScreen.MISSIONS to { created.openMissions() },
                OverlayScreen.FARM_PLOT to { created.openPlotSheet(1) },
                OverlayScreen.POND_GHAT to { created.openPondGhat() },
                OverlayScreen.ANIMAL_SHELTER to { created.openAnimalShelter(BuildingIds.CHICKEN_SHELTER) },
                OverlayScreen.KITCHEN to { created.openKitchen() },
            )

            for ((expectedOverlay, openAction) in openActions) {
                dispatched.clear()
                created.inputState.setJoystick(0.85f, -0.6f)
                openAction()
                assertEquals(expectedOverlay, created.uiState.value.overlay)
                assertTrue(created.uiState.value.overlay.isGameplayDrawer)
                assertEquals(0f, created.inputState.moveX, 1e-6f)
                assertEquals(0f, created.inputState.moveY, 1e-6f)
                assertFalse(
                    "Opening $expectedOverlay must not pause the 3D engine",
                    dispatched.any { it == EngineCommand.SetPaused(true) },
                )
                created.resumeGame()
                assertEquals(OverlayScreen.PLAYING, created.uiState.value.overlay)
            }

            // Re-binding while a gameplay drawer is open keeps the engine unpaused
            created.openMarket()
            dispatched.clear()
            created.unbindEngine()
            created.bindEngine(
                onCommand = { dispatched += it },
                capturePayload = { null },
                hasDirty = { false },
                markSaved = {},
            )
            assertTrue(dispatched.any { it == EngineCommand.SetPaused(false) })
            assertFalse(dispatched.any { it == EngineCommand.SetPaused(true) })
            created.resumeGame()

            // NPC dialogue still pauses, and switching to Market drawer from dialogue unpauses
            dispatched.clear()
            created.openNpcDialogue(NpcIds.RAHIM_BAZAR)
            assertEquals(OverlayScreen.NPC_DIALOGUE, created.uiState.value.overlay)
            assertTrue(dispatched.any { it == EngineCommand.SetPaused(true) })

            dispatched.clear()
            created.inputState.setJoystick(0.5f, 0.5f)
            created.openMarketFromDialogue()
            assertEquals(OverlayScreen.MARKET, created.uiState.value.overlay)
            assertEquals(0f, created.inputState.moveX, 1e-6f)
            assertTrue(dispatched.any { it == EngineCommand.SetPaused(false) })
            created.resumeGame()

            // Pause screen still dispatches SetPaused(true)
            dispatched.clear()
            created.openPause()
            assertEquals(OverlayScreen.PAUSED, created.uiState.value.overlay)
            assertTrue(dispatched.any { it == EngineCommand.SetPaused(true) })
        } finally {
            vm?.unbindEngine()
            vm?.audioManager?.release()
            store.clear()
            db.close()
            app.deleteDatabase(dbName)
        }
    }

    @Test
    fun step4GlbAndAudioAssetsAndFeedConstantsAreValid() {
        assertEquals(111, VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS.size)
        val step4Glbs = listOf(
            "models/tools/tool_boat_paddle.glb",
            "models/tools/prop_egg_basket.glb",
            "models/tools/prop_milk_pail.glb",
            "models/props/prop_hay_bundle.glb",
            "models/props/prop_feed_scatter.glb",
        )
        for (path in step4Glbs) {
            assertTrue("Missing from prefetch list: $path", path in VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS)
            val bytes = app.assets.open(path).use { it.readBytes() }
            assertTrue("GLB too small ($path): ${bytes.size}", bytes.size > 10_000)
            val bb = ByteBuffer.wrap(bytes, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals("Bad glTF magic in $path", 0x46546C67, bb.int)
            assertEquals("Bad glTF version in $path", 2, bb.int)
            assertEquals("Mismatched GLB byte length in $path", bytes.size, bb.int)
        }

        assertEquals(24, AudioCue.entries.size)
        val step4Cues = listOf(
            AudioCue.SFX_PADDLE_STROKE,
            AudioCue.SFX_FEED_SCATTER,
            AudioCue.SFX_MILK_POUR,
        )
        val audio = VillageAudioManager(app, enableNativePlayback = false)
        try {
            assertEquals(24, audio.presentCueCount())
            for (cue in step4Cues) {
                assertTrue("Missing cue asset: $cue", audio.isCueAssetPresent(cue))
                val bytes = app.assets.open("audio/${cue.assetFileName}").use { it.readBytes() }
                assertTrue("OGG too small (${cue.assetFileName}): ${bytes.size}", bytes.size > 500)
                assertEquals("OggS", String(bytes, 0, 4, Charsets.US_ASCII))
            }
        } finally {
            audio.release()
        }

        // Prop keys are non-blank and distinct
        val keys = setOf(
            HeldToolRenderer.KEY_BOAT_PADDLE,
            HeldToolRenderer.KEY_EGG_BASKET,
            HeldToolRenderer.KEY_MILK_PAIL,
        )
        assertEquals(3, keys.size)
        assertTrue(keys.all { it.isNotBlank() })

        // Feed anchor constants are finite and pond feed point sits safely inside the pond ellipse
        val coords = floatArrayOf(
            AnimalAndFishRenderer.FEED_RUSH_DURATION_SEC,
            AnimalAndFishRenderer.POULTRY_FEED_X,
            AnimalAndFishRenderer.POULTRY_FEED_Z,
            AnimalAndFishRenderer.COW_FEED_X,
            AnimalAndFishRenderer.COW_FEED_Z,
            AnimalAndFishRenderer.POND_FEED_X,
            AnimalAndFishRenderer.POND_FEED_Z,
        )
        assertTrue(coords.all { it.isFinite() })
        assertTrue(AnimalAndFishRenderer.FEED_RUSH_DURATION_SEC > 0f)
        val pondRatio = BoatRideController.pondEllipseRatio(
            AnimalAndFishRenderer.POND_FEED_X,
            AnimalAndFishRenderer.POND_FEED_Z,
        )
        assertTrue("Pond feed point ratio $pondRatio should stay inside pond", pondRatio < 0.72f)
        assertTrue(
            VillageTerrainMath.terrainHeight(
                AnimalAndFishRenderer.POULTRY_FEED_X,
                AnimalAndFishRenderer.POULTRY_FEED_Z,
            ).isFinite(),
        )
    }
}
