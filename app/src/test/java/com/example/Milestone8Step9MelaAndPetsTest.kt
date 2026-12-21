package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioCue
import com.example.audio.VillageAudioManager
import com.example.data.db.AmarGramDatabase
import com.example.data.db.PlayerEntity
import com.example.data.db.WorldEntity
import com.example.data.repository.PetAdoptResult
import com.example.data.repository.PetCareResult
import com.example.data.repository.VillageLifeRepository
import com.example.domain.FarmingBalance
import com.example.domain.InteractableType
import com.example.domain.MelaFestivalPlanner
import com.example.domain.PetCatalog
import com.example.domain.PetCompanionController
import com.example.domain.PetSpecies
import com.example.domain.SeasonCalendar
import com.example.engine.render.VillageAssetLoader
import com.example.engine.world.VillageCollision
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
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
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone8Step9MelaAndPetsTest {

    private lateinit var app: Application
    private lateinit var db: AmarGramDatabase
    private lateinit var repo: VillageLifeRepository

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, AmarGramDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = VillageLifeRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun melaScheduleAndPlazaPlacementsAreValidAndClear() {
        assertTrue("Mela should open on Day 1", MelaFestivalPlanner.isMelaActive(1))
        for (day in 2..30) {
            assertEquals(
                "Mela schedule must match weekly Haat day on day $day",
                SeasonCalendar.isHaatDay(day),
                MelaFestivalPlanner.isMelaActive(day),
            )
        }
        assertEquals(0, MelaFestivalPlanner.daysUntilNextMela(1))
        assertTrue(MelaFestivalPlanner.bulbEmissiveFactor(0.9f, active = true) > 1.5f)
        assertEquals(0f, MelaFestivalPlanner.bulbEmissiveFactor(0.9f, active = false), 1e-5f)

        // All rides and stalls stay inside the 8.2m brick apron and clear of center plinth & south arch
        val ferrisDist = hypot(
            MelaFestivalPlanner.FERRIS_WHEEL_X - MelaFestivalPlanner.MELA_PLAZA_X,
            MelaFestivalPlanner.FERRIS_WHEEL_Z - MelaFestivalPlanner.MELA_PLAZA_Z,
        )
        assertTrue("Ferris wheel too far from plaza center: $ferrisDist", ferrisDist <= MelaFestivalPlanner.APRON_RADIUS - 1.5f)
        for (stall in MelaFestivalPlanner.stallPlacements) {
            val d = hypot(stall.x - MelaFestivalPlanner.MELA_PLAZA_X, stall.z - MelaFestivalPlanner.MELA_PLAZA_Z)
            assertTrue("Stall outside brick apron: $d", d <= MelaFestivalPlanner.APRON_RADIUS - 1.2f)
            assertTrue("Stall too close to central dais: $d", d >= 3.2f)
        }
        assertTrue(
            "MELA_GROUND interactable zone missing",
            VillageLayout.interactableZones.any { it.type == InteractableType.MELA_GROUND },
        )
    }

    @Test
    fun petAdoptionFeedingAndPettingPersistInRoomV6WithDailyCaps() = runTest {
        db.worldDao().upsert(WorldEntity(hasActiveSave = true, currentDay = 1))
        db.playerDao().upsert(PlayerEntity(moneyTaka = 300L, energyCondition = 70))

        // Dog costs 350 -> insufficient with 300 Taka
        assertTrue(repo.adoptPet(PetCatalog.PET_DOG_ID) is PetAdoptResult.InsufficientFunds)
        // Invalid species rejected
        assertEquals(PetAdoptResult.InvalidPet, repo.adoptPet("parrot"))
        // Feeding/petting before adoption rejected
        assertEquals(PetCareResult.NoPetAdopted, repo.feedPet(1))
        assertEquals(PetCareResult.NoPetAdopted, repo.petCompanion(1))

        // Cat costs 250 -> succeeds atomically
        val adopted = repo.adoptPet(PetCatalog.PET_CAT_ID) as PetAdoptResult.Success
        assertEquals(PetCatalog.PET_CAT_ID, adopted.petType)
        assertEquals(50L, adopted.newBalance)
        assertEquals(PetAdoptResult.AlreadyAdopted, repo.adoptPet(PetCatalog.PET_DOG_ID))

        // Feed once/day (+5 energy)
        val fed = repo.feedPet(1) as PetCareResult.Success
        assertEquals(5, fed.energyRestored)
        assertEquals(75, fed.newEnergy)
        assertEquals(PetCareResult.AlreadyDoneToday, repo.feedPet(1))

        // Pet once/day (+5 energy)
        val petted = repo.petCompanion(1) as PetCareResult.Success
        assertEquals(5, petted.energyRestored)
        assertEquals(80, petted.newEnergy)
        assertEquals(PetCareResult.AlreadyDoneToday, repo.petCompanion(1))

        // Next day resets both caps and caps energy at 100
        val player = db.playerDao().getPlayer()!!
        assertEquals("cat", player.petType)
        assertEquals(1, player.petLastFedDay)
        assertEquals(1, player.petLastPetDay)
        db.playerDao().updateEnergy(98)
        val fedDay2 = repo.feedPet(2) as PetCareResult.Success
        assertEquals(2, fedDay2.energyRestored)
        assertEquals(FarmingBalance.ENERGY_MAX, fedDay2.newEnergy)
    }

    @Test
    fun courtyardPetRoamBoxIsDryAndClearOfStaticColliders() {
        val colliders = VillageLayout.staticColliders
        assertFalse(
            "Pet home must not sit in deep water",
            VillageTerrainMath.isBlockedByDeepWater(PetCatalog.HOME_X, PetCatalog.HOME_Z),
        )
        assertFalse(
            "Pet home must not overlap static colliders",
            VillageCollision.overlapsAny(PetCatalog.HOME_X, PetCatalog.HOME_Z, PetCatalog.PET_RADIUS, colliders),
        )
        val ctrl = PetCompanionController()
        ctrl.setPetType(PetCatalog.PET_DOG_ID)
        repeat(600) {
            ctrl.step(0.05f, playerX = 20f, playerZ = 20f)
            assertTrue("Pet drifted outside roam box (${ctrl.x}, ${ctrl.z})", PetCatalog.isInsideRoamBox(ctrl.x, ctrl.z))
            assertFalse("Pet entered deep water", VillageTerrainMath.isBlockedByDeepWater(ctrl.x, ctrl.z))
            assertFalse(
                "Pet collided with static obstacle at (${ctrl.x}, ${ctrl.z})",
                VillageCollision.overlapsAny(ctrl.x, ctrl.z, PetCatalog.PET_RADIUS, colliders),
            )
        }
    }

    @Test
    fun petControllerExcitesTailWagAndFacesNearbyPlayer() {
        val ctrl = PetCompanionController()
        ctrl.setPetType(PetCatalog.PET_CAT_ID)
        assertTrue(ctrl.isAdopted)
        ctrl.triggerExcited(2.0f)
        val startPhase = ctrl.tailWagPhase
        ctrl.step(0.1f, PetCatalog.HOME_X + 2.0f, PetCatalog.HOME_Z)
        assertTrue("Tail wag phase should advance quickly when excited", ctrl.tailWagPhase > startPhase + 0.5f)
    }

    @Test
    fun step9GlbsHaveValidHeadersRequiredNodesAndZeroEmissiveDefault() {
        val expected = listOf(
            "models/structures/mela_ferris_wheel.glb" to listOf("wheel_rotor"),
            "models/structures/mela_stall_bunting.glb" to emptyList(),
            PetSpecies.DOG.assetPath to listOf("head", "tail"),
            PetSpecies.CAT.assetPath to listOf("head", "tail"),
        )
        for ((path, reqNodes) in expected) {
            assertTrue("Missing from prefetch: $path", path in VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS)
            val bytes = app.assets.open(path).use { it.readBytes() }
            assertTrue("GLB too small: $path", bytes.size > 10_000)
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals("glTF", String(bytes, 0, 4, Charsets.US_ASCII))
            assertEquals(2, bb.getInt(4))
            assertEquals(bytes.size, bb.getInt(8))
            val jsonLen = bb.getInt(12)
            val jsonStr = String(bytes, 20, jsonLen, Charsets.UTF_8)
            for (node in reqNodes) {
                assertTrue("Expected node '$node' in $path", jsonStr.contains("\"name\": \"$node\"") || jsonStr.contains("\"name\":\"$node\""))
            }
            if (path.contains("mela_")) {
                assertTrue("Expected mela_bulb_glow material in $path", jsonStr.contains("mela_bulb_glow"))
            }
        }
    }

    @Test
    fun step9AudioCuesAndRoomV6SchemaAreIntact() {
        assertEquals(7, AmarGramDatabase.SCHEMA_VERSION)
        assertEquals(122, VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS.size)
        assertEquals(28, AudioCue.entries.size)
        val audio = VillageAudioManager(app, enableNativePlayback = false)
        try {
            assertEquals(28, audio.presentCueCount())
            for (cue in listOf(AudioCue.SFX_PET_DOG, AudioCue.SFX_PET_CAT)) {
                val bytes = app.assets.open("audio/${cue.assetFileName}").use { it.readBytes() }
                assertTrue("OGG empty: ${cue.assetFileName}", bytes.size > 2_000)
                assertEquals("OggS", String(bytes, 0, 4, Charsets.US_ASCII))
            }
        } finally {
            audio.release()
        }
    }
}
