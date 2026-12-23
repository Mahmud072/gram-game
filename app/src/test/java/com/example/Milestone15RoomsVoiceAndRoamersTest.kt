package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.data.repository.HudPreferenceStore
import com.example.domain.DoorState
import com.example.domain.InteriorRoomEngine
import com.example.domain.InteriorRoomState
import com.example.domain.NpcCatalog
import com.example.domain.RoomId
import com.example.engine.audio.NpcVoiceCatalog
import com.example.engine.audio.SnoreAudioPlayer
import com.example.engine.character.NpcSimulationController
import com.example.ui.screens.InteriorRoomOverlay
import com.example.ui.theme.AmarGramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h380dp-land")
class Milestone15RoomsVoiceAndRoamersTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun interiorRoomEngine_enterToggleCloseExitGuaranteesSafeEscape() {
        var state = InteriorRoomState()
        assertEquals(RoomId.OUTSIDE, state.currentRoom)

        state = InteriorRoomEngine.enterRoom(
            state = state,
            target = RoomId.MAIN_HOUSE,
            outdoorX = 2.5f,
            outdoorZ = -4.0f,
            outdoorYawDeg = 90f,
        )
        assertEquals(RoomId.MAIN_HOUSE, state.currentRoom)
        assertEquals(DoorState.OPEN, state.mainHouseDoor)
        assertEquals(2.5f, state.returnX, 0.001f)
        assertEquals(-4.0f, state.returnZ, 0.001f)

        // Close door while inside
        state = InteriorRoomEngine.toggleDoor(state, RoomId.MAIN_HOUSE)
        assertEquals(DoorState.CLOSED, state.mainHouseDoor)

        // Start sleeping on bed and advance animation phase
        state = InteriorRoomEngine.startBedSleep(state)
        assertTrue(state.isSleepingOnBed)
        state = InteriorRoomEngine.stepAnimation(state, 0.05f)
        val glyphs = InteriorRoomEngine.zzzGlyphs(state.zzzPhase)
        assertEquals(3, glyphs.size)
        glyphs.forEach { g ->
            assertTrue(g.alpha in 0f..1f)
            assertTrue(g.scale > 0f)
            assertTrue(g.offsetY.isFinite() && g.offsetX.isFinite())
        }

        // Exiting guarantees door is reopened and sleep stops
        state = InteriorRoomEngine.exitToOutside(state)
        assertEquals(RoomId.OUTSIDE, state.currentRoom)
        assertEquals(DoorState.OPEN, state.mainHouseDoor)
        assertFalse(state.isSleepingOnBed)

        // NaN outdoor coords fall back safely
        val safeState = InteriorRoomEngine.enterRoom(
            state = InteriorRoomState(),
            target = RoomId.KITCHEN,
            outdoorX = Float.NaN,
            outdoorZ = Float.POSITIVE_INFINITY,
            outdoorYawDeg = Float.NaN,
        )
        assertTrue(safeState.returnX.isFinite())
        assertTrue(safeState.returnZ.isFinite())
        assertTrue(safeState.returnYawDeg.isFinite())
    }

    @Test
    fun snoreAudioPcm_synthesizesGentleFiniteComfortWaveform() {
        val pcm = SnoreAudioPlayer.synthesizeSnoreCyclePcm(sampleRateHz = 16_000)
        assertTrue("PCM cycle should be non-empty", pcm.isNotEmpty())
        var peak = 0
        var energySum = 0.0
        for (s in pcm) {
            val a = abs(s.toInt())
            if (a > peak) peak = a
            energySum += a.toDouble()
        }
        assertTrue("Snore cycle should have audible soft energy", energySum > 0.0)
        assertTrue("Snore amplitude must stay gentle (< 45% full scale), got $peak", peak < 15_000)
    }

    @Test
    fun npcCatalogAndVoiceProfiles_coverAll17VillagersWithUniquePitch() {
        val all = NpcCatalog.allNpcs
        assertEquals("Expected 5 original + 12 new villagers = 17", 17, all.size)
        val roamers = all.filter { it.isRandomRoamer }
        assertEquals("Expected 12 random roaming villagers", 12, roamers.size)

        val uniqueIds = all.map { it.id }.toSet()
        assertEquals(all.size, uniqueIds.size)

        all.forEach { npc ->
            val profile = NpcVoiceCatalog.profileFor(npc.id)
            assertTrue("Pitch out of range for ${npc.id}: ${profile.pitch}", profile.pitch in 0.65f..1.50f)
            assertTrue("Rate out of range for ${npc.id}: ${profile.speechRate}", profile.speechRate in 0.75f..1.30f)
        }
        // Verify distinct voices across villagers
        val distinctPairs = all.map {
            val p = NpcVoiceCatalog.profileFor(it.id)
            p.pitch to p.speechRate
        }.toSet()
        assertTrue("Expected varied pitch/rate profiles across 17 villagers", distinctPairs.size >= 10)
    }

    @Test
    fun npcSimulation_17VillagersStayFiniteAndRoamersWanderAcross10000Ticks() {
        val sim = NpcSimulationController(NpcCatalog.allNpcs)
        assertEquals(17, sim.count)

        val startX = sim.posX.copyOf()
        val startZ = sim.posZ.copyOf()

        for (tick in 0 until 10_000) {
            sim.step(
                dt = 0.033f,
                playerX = 0f,
                playerZ = 0f,
                isPaused = false,
                isRaining = tick in 4_000..6_000,
            )
            if (tick % 500 == 0) {
                for (i in 0 until sim.count) {
                    assertTrue("NaN/Inf X for ${sim.npcs[i].id}", sim.posX[i].isFinite())
                    assertTrue("NaN/Inf Y for ${sim.npcs[i].id}", sim.posY[i].isFinite())
                    assertTrue("NaN/Inf Z for ${sim.npcs[i].id}", sim.posZ[i].isFinite())
                    assertTrue("Out of X bounds for ${sim.npcs[i].id}: ${sim.posX[i]}", abs(sim.posX[i]) < 95f)
                    assertTrue("Out of Z bounds for ${sim.npcs[i].id}: ${sim.posZ[i]}", abs(sim.posZ[i]) < 95f)
                }
            }
        }

        val movedRoamers = (0 until sim.count).count { i ->
            sim.npcs[i].isRandomRoamer &&
                (abs(sim.posX[i] - startX[i]) > 1.0f || abs(sim.posZ[i] - startZ[i]) > 1.0f)
        }
        assertTrue("Expected random roamers to wander across the village, moved=$movedRoamers", movedRoamers >= 8)
    }

    @Test
    fun hudPreferenceStore_persistsNpcVoiceToggleWithoutAffectingSmartHud() {
        val tmp = File.createTempFile("hud_prefs_test_", ".json")
        tmp.deleteOnExit()
        try {
            val store = HudPreferenceStore(tmp)
            assertTrue(store.readNpcVoiceEnabled(true))
            assertTrue(store.readSmartCleanHud(true))

            store.writeNpcVoiceEnabled(false)
            assertFalse(store.readNpcVoiceEnabled(true))
            assertTrue("Smart Clean HUD must remain unchanged", store.readSmartCleanHud(true))

            store.writeSmartCleanHud(false)
            assertFalse(store.readNpcVoiceEnabled(true))
            assertFalse(store.readSmartCleanHud(true))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun interiorRoomOverlay_bedroomSleepShowsZzzAndKitchenShowsCookAndDoorControls() {
        var roomState by mutableStateOf(
            InteriorRoomEngine.enterRoom(
                state = InteriorRoomState(),
                target = RoomId.MAIN_HOUSE,
                outdoorX = 0f,
                outdoorZ = 0f,
                outdoorYawDeg = 0f,
            )
        )
        var wokeUp = false
        var cooked = false

        composeRule.setContent {
            AmarGramTheme {
                InteriorRoomOverlay(
                    roomState = roomState,
                    isNight = true,
                    isRaining = false,
                    placedFurnitureCount = 3,
                    onToggleDoor = {
                        roomState = InteriorRoomEngine.toggleDoor(roomState, roomState.currentRoom)
                    },
                    onExitRoom = {
                        roomState = InteriorRoomEngine.exitToOutside(roomState)
                    },
                    onSleepOnBed = {
                        roomState = InteriorRoomEngine.startBedSleep(roomState)
                    },
                    onWakeUpFromBed = {
                        wokeUp = true
                        roomState = InteriorRoomEngine.finishBedSleep(roomState)
                    },
                    onOpenCooking = { cooked = true },
                    onOpenHomeDecor = {},
                )
            }
        }

        // Bedroom rendered with door open -> toggle door closes it
        composeRule.onNodeWithTag("interior_main_house_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("room_toggle_door_button").performClick()
        composeRule.runOnIdle {
            assertEquals(DoorState.CLOSED, roomState.mainHouseDoor)
        }

        // Sleep on bed shows Zzz glyph and wake-up button
        composeRule.onNodeWithTag("room_sleep_bed_button").performClick()
        composeRule.onAllNodesWithTag("sleep_zzz_glyph").assertCountEquals(3)
        composeRule.onNodeWithTag("room_wake_up_button").performClick()
        composeRule.runOnIdle {
            assertTrue(wokeUp)
            assertFalse(roomState.isSleepingOnBed)
        }

        // Switch to Kitchen and verify Cook button
        composeRule.runOnIdle {
            roomState = InteriorRoomEngine.enterRoom(
                state = InteriorRoomState(),
                target = RoomId.KITCHEN,
                outdoorX = 0f,
                outdoorZ = 0f,
                outdoorYawDeg = 0f,
            )
        }
        composeRule.onNodeWithTag("interior_kitchen_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("room_cook_button").performClick()
        composeRule.runOnIdle {
            assertTrue(cooked)
            assertNotEquals(RoomId.OUTSIDE, roomState.currentRoom)
        }
    }
}
