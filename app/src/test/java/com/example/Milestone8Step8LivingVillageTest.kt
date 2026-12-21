package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioCue
import com.example.audio.VillageAudioManager
import com.example.data.db.AmarGramDatabase
import com.example.data.db.DatabaseMigrations
import com.example.data.repository.GameRepository
import com.example.data.repository.MosqueRestResult
import com.example.data.repository.VillageLifeRepository
import com.example.data.repository.WellRefreshResult
import com.example.domain.FarmingBalance
import com.example.domain.InteractableType
import com.example.domain.ItemIds
import com.example.engine.camera.CameraController
import com.example.engine.character.ActiveBoat
import com.example.engine.character.BenchSeatController
import com.example.engine.character.BoatRideController
import com.example.engine.render.HeldToolRenderer
import com.example.engine.render.VillageAssetLoader
import com.example.engine.world.VillageCollision
import com.example.engine.world.VillageDressingLayout
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone8Step8LivingVillageTest {

    private lateinit var app: Application
    private lateinit var db: AmarGramDatabase
    private lateinit var repo: GameRepository

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, AmarGramDatabase::class.java)
            .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun tubeWellRefreshIsOncePerDayAndPersistsInRoomV6() = runTest {
        repo.startNewGame()
        db.playerDao().updateEnergy(60)

        val day1First = repo.villageLife.refreshAtTubeWell(currentDay = 1)
        assertTrue(day1First is WellRefreshResult.Success)
        day1First as WellRefreshResult.Success
        assertEquals(VillageLifeRepository.WELL_REFRESH_ENERGY, day1First.energyRestored)
        assertEquals(70, day1First.newEnergy)
        assertEquals(VillageLifeRepository.WELL_FRESH_WATER_CHARGES, day1First.freshCharges)

        val persisted = db.playerDao().getPlayer()!!
        assertEquals(1, persisted.lastWellRefreshDay)
        assertEquals(VillageLifeRepository.WELL_FRESH_WATER_CHARGES, persisted.wateringCanFreshCharges)

        val day1Second = repo.villageLife.refreshAtTubeWell(currentDay = 1)
        assertEquals(WellRefreshResult.AlreadyRefreshedToday, day1Second)

        val day2 = repo.villageLife.refreshAtTubeWell(currentDay = 2)
        assertTrue(day2 is WellRefreshResult.Success)
        assertEquals(80, (day2 as WellRefreshResult.Success).newEnergy)
    }

    @Test
    fun mosqueRestIsOncePerDayCapsEnergyAndPersistsInRoomV6() = runTest {
        repo.startNewGame()
        db.playerDao().updateEnergy(85)

        val first = repo.villageLife.restAtMosque(currentDay = 1)
        assertTrue(first is MosqueRestResult.Success)
        first as MosqueRestResult.Success
        assertEquals(FarmingBalance.ENERGY_MAX - 85, first.energyRestored)
        assertEquals(FarmingBalance.ENERGY_MAX, first.newEnergy)
        assertEquals(1, db.playerDao().getPlayer()!!.lastMosqueRestDay)

        val duplicate = repo.villageLife.restAtMosque(currentDay = 1)
        assertEquals(MosqueRestResult.AlreadyRestedToday, duplicate)

        db.playerDao().updateEnergy(50)
        val nextDay = repo.villageLife.restAtMosque(currentDay = 2)
        assertTrue(nextDay is MosqueRestResult.Success)
        assertEquals(75, (nextDay as MosqueRestResult.Success).newEnergy)
    }

    @Test
    fun allFourBenchesSitAndExitSafelyClearOfCollidersAndWater() {
        val benches = VillageLayout.interactableZones.filter { it.type == InteractableType.BENCH }
        assertEquals(4, benches.size)
        val wells = VillageLayout.interactableZones.filter { it.type == InteractableType.TUBE_WELL }
        assertEquals(2, wells.size)

        val controller = BenchSeatController()
        val colliders = VillageLayout.staticColliders
        for (i in VillageDressingLayout.woodenBenches.indices) {
            assertTrue("Failed to sit on bench $i", controller.sitAtIndex(i))
            assertTrue(controller.isSitting)
            val peeked = controller.peekExitPoint(colliders)
            assertTrue("peekExitPoint must not stand player up", controller.isSitting)
            assertFalse("Exit in deep water for bench $i", VillageTerrainMath.isBlockedByDeepWater(peeked.x, peeked.z))
            assertFalse(
                "Exit overlaps collider for bench $i",
                VillageCollision.overlapsAny(peeked.x, peeked.z, 0.36f, colliders),
            )
            val exit = controller.standUp(colliders)
            assertFalse(controller.isSitting)
            assertEquals(peeked.x, exit.x, 1e-4f)
            assertEquals(peeked.z, exit.z, 1e-4f)
        }
    }

    @Test
    fun canalBoatStaysWithinWestCorridorClearOfBridgeAndCulvertsAndDisembarksDry() {
        val boat = BoatRideController()
        assertTrue(boat.canBoardCanalFrom(BoatRideController.CANAL_MOORED_X, BoatRideController.CANAL_MOORED_Z - 3.2f))
        boat.boardAtCanal()
        assertEquals(ActiveBoat.CANAL, boat.activeBoat)
        assertTrue(boat.isBoatingCanal)

        // Drive aggressively east toward bamboo bridge and north/south toward banks
        repeat(240) {
            boat.step(0.05f, it * 0.05f, moveX = 0.5f, moveY = 1f, cameraYawRadians = (Math.PI / 2.0).toFloat())
            assertTrue("Canal boat exceeded west bound: ${boat.x}", boat.x >= BoatRideController.CANAL_MIN_X - 1e-3f)
            assertTrue("Canal boat approached bamboo bridge: ${boat.x}", boat.x <= BoatRideController.CANAL_MAX_X + 1e-3f)
            val cz = VillageTerrainMath.canalCenterZ(boat.x)
            assertTrue(
                "Canal boat escaped corridor: z=${boat.z}, center=$cz",
                abs(boat.z - cz) <= BoatRideController.CANAL_HALF_CORRIDOR + 1e-3f,
            )
        }

        // Drive aggressively west toward west culvert
        repeat(420) {
            boat.step(0.05f, it * 0.05f, moveX = 0f, moveY = 1f, cameraYawRadians = (-Math.PI / 2.0).toFloat())
            assertTrue("Canal boat hit culvert: ${boat.x}", boat.x >= BoatRideController.CANAL_MIN_X - 1e-3f)
        }

        val shore = boat.disembark()
        assertEquals(ActiveBoat.NONE, boat.activeBoat)
        assertFalse("Canal disembark landed in deep water: (${shore.x}, ${shore.z})", VillageTerrainMath.isBlockedByDeepWater(shore.x, shore.z))
        assertTrue("Canal disembark should be north of canal centerline", shore.z < VillageTerrainMath.canalCenterZ(shore.x))
    }

    @Test
    fun nightLanternThresholdAndDialogueTwoShotCameraWorkCleanly() {
        assertFalse(HeldToolRenderer.shouldShowNightLantern(ItemIds.TOOL_HAND, nightGlow = 0.1f, isSittingInBoat = false))
        assertTrue(HeldToolRenderer.shouldShowNightLantern(ItemIds.TOOL_HAND, nightGlow = 0.75f, isSittingInBoat = false))
        assertFalse(HeldToolRenderer.shouldShowNightLantern(ItemIds.TOOL_HOE, nightGlow = 0.85f, isSittingInBoat = false))
        assertFalse(HeldToolRenderer.shouldShowNightLantern(ItemIds.TOOL_HAND, nightGlow = 0.85f, isSittingInBoat = true))
        assertFalse(
            HeldToolRenderer.shouldShowNightLantern(
                ItemIds.TOOL_HAND,
                nightGlow = 0.85f,
                isSittingInBoat = false,
                overridePropKey = HeldToolRenderer.KEY_MILK_PAIL,
            )
        )

        val cam = CameraController()
        cam.setMenuOrbit(false)
        cam.snapToPlayer(0f, 0f, 18f, 0f, com.example.data.db.CameraMode.THIRD_PERSON)
        cam.setDialogueFocus(0f, 0f, 18f, 0f, 0f, 20f)
        val pose = cam.update(0.5f, 0f, 0f, 18f, VillageLayout.staticColliders)
        assertEquals(0f, pose.targetX, 0.2f)
        assertEquals(19f, pose.targetZ, 0.2f)
        assertFalse(pose.hideFullCharacter)
        assertTrue("Two-shot camera should frame from the side", abs(pose.eyeX - pose.targetX) > 1.2f)
        cam.clearDialogueFocus()
    }

    @Test
    fun step8AssetsAudioAndRoomSchemaV6AreValid() {
        assertEquals(7, AmarGramDatabase.SCHEMA_VERSION)
        assertEquals(122, VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS.size)
        val path = "models/tools/tool_hand_lantern.glb"
        assertTrue("Lantern GLB missing from prefetch list", path in VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS)
        val bytes = app.assets.open(path).use { it.readBytes() }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, bb.int)
        assertEquals(2, bb.int)
        assertEquals(bytes.size, bb.int)

        assertEquals(28, AudioCue.entries.size)
        val audio = VillageAudioManager(app, enableNativePlayback = false)
        try {
            assertEquals(28, audio.presentCueCount())
            assertTrue(audio.isCueAssetPresent(AudioCue.SFX_WELL_PUMP))
            val ogg = app.assets.open("audio/${AudioCue.SFX_WELL_PUMP.assetFileName}").use { it.readBytes() }
            assertEquals("OggS", String(ogg, 0, 4, Charsets.US_ASCII))
            assertTrue(ogg.size > 500)
        } finally {
            audio.release()
        }
    }
}
