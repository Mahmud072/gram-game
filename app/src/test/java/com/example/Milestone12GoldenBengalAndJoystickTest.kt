package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.data.db.AppLanguage
import com.example.data.db.CameraMode
import com.example.domain.SimulationHudSnapshot
import com.example.domain.ZoneIds
import com.example.engine.atmosphere.AtmosphereController
import com.example.engine.character.BoatRideController
import com.example.engine.character.CharacterController
import com.example.engine.input.TouchInputState
import com.example.engine.render.ProceduralExpansionWorldRenderer
import com.example.engine.world.VillageTerrainMath
import com.example.ui.screens.GameplayHudOverlay
import com.example.ui.screens.MainMenuOverlay
import com.example.ui.theme.AmarGramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone12GoldenBengalAndJoystickTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun characterJoystickMatchesRightHandedScreenBasisAcrossAllFourYawAngles() {
        val yaws = listOf(0f, 90f, 180f, 270f)
        for (yawDeg in yaws) {
            val yawRad = yawDeg * (PI / 180.0).toFloat()
            val fwdX = sin(yawRad)
            val fwdZ = cos(yawRad)
            // Right-handed Y-up: screen-right = forward x up = (-cos yaw, 0, +sin yaw)
            val expectedRightX = -cos(yawRad)
            val expectedRightZ = sin(yawRad)

            // Push RIGHT (+1, 0)
            val charRight = CharacterController().apply { teleport(0f, 0f, 0f, yawDeg) }
            val inputRight = TouchInputState().apply { setJoystick(1f, 0f) }
            repeat(6) {
                charRight.update(0.03f, inputRight, yawDeg, CameraMode.THIRD_PERSON, canMove = true)
            }
            val rdx = charRight.posX
            val rdz = charRight.posZ
            val rLen = hypot(rdx, rdz)
            assertTrue("Character must move when joystick pushed right at yaw=$yawDeg", rLen > 0.05f)
            val rightDot = (rdx * expectedRightX + rdz * expectedRightZ) / rLen
            assertTrue(
                "Joystick RIGHT must move toward screen-right (-cos, +sin) at yaw=$yawDeg, got dot=$rightDot (dx=$rdx, dz=$rdz)",
                rightDot > 0.99f,
            )

            // Push FORWARD (0, +1)
            val charFwd = CharacterController().apply { teleport(0f, 0f, 0f, yawDeg) }
            val inputFwd = TouchInputState().apply { setJoystick(0f, 1f) }
            repeat(6) {
                charFwd.update(0.03f, inputFwd, yawDeg, CameraMode.THIRD_PERSON, canMove = true)
            }
            val fdx = charFwd.posX
            val fdz = charFwd.posZ
            val fLen = hypot(fdx, fdz)
            assertTrue("Character must move forward at yaw=$yawDeg", fLen > 0.05f)
            val fwdDot = (fdx * fwdX + fdz * fwdZ) / fLen
            assertTrue("Joystick UP must move toward camera forward at yaw=$yawDeg, got dot=$fwdDot", fwdDot > 0.99f)

            // Push LEFT (-1, 0)
            val charLeft = CharacterController().apply { teleport(0f, 0f, 0f, yawDeg) }
            val inputLeft = TouchInputState().apply { setJoystick(-1f, 0f) }
            repeat(6) {
                charLeft.update(0.03f, inputLeft, yawDeg, CameraMode.THIRD_PERSON, canMove = true)
            }
            val ldx = charLeft.posX
            val ldz = charLeft.posZ
            val lLen = hypot(ldx, ldz)
            assertTrue("Character must move left at yaw=$yawDeg", lLen > 0.05f)
            val leftDot = (ldx * -expectedRightX + ldz * -expectedRightZ) / lLen
            assertTrue("Joystick LEFT must move opposite screen-right at yaw=$yawDeg, got dot=$leftDot", leftDot > 0.99f)
        }
    }

    @Test
    fun boatJoystickMatchesRightHandedScreenRightBasis() {
        val boat = BoatRideController()
        boat.boardAtGhat()
        assertTrue(boat.isBoating)
        val startX = boat.x
        val startZ = boat.z
        // Camera looking toward +Z (yaw = 0): screen-right = (-1, 0)
        boat.step(
            dtSec = 0.05f,
            timeSec = 1.0f,
            moveX = 1.0f,
            moveY = 0.0f,
            cameraYawRadians = 0f,
        )
        assertTrue("Boat pushing RIGHT at yaw=0 must move toward -X, got dx=${boat.x - startX}", boat.x < startX)
        assertEquals(startZ, boat.z, 0.01f)
    }

    @Test
    fun characterIsBlockedByLockedNorthGateAndWalksOnPakaRoadWhenUnlocked() {
        val lockedChar = CharacterController().apply {
            teleport(0f, 0f, -67.5f, 180f, unlockedZoneIds = setOf(ZoneIds.CORE_VILLAGE))
        }
        val inputNorth = TouchInputState().apply { setJoystick(0f, 1f) }
        repeat(40) {
            lockedChar.update(
                dt = 0.04f,
                input = inputNorth,
                cameraYawDegrees = 180f, // looks toward -Z
                cameraMode = CameraMode.THIRD_PERSON,
                canMove = true,
                colliders = emptyList(),
                unlockedZoneIds = setOf(ZoneIds.CORE_VILLAGE),
            )
        }
        assertTrue("Locked core must prevent crossing past -78.5m, got z=${lockedChar.posZ}", lockedChar.posZ >= -78.5f)

        val northUnlocked = setOf(ZoneIds.CORE_VILLAGE, ZoneIds.NORTH_SCHOOL_CLINIC)
        val openChar = CharacterController().apply {
            teleport(0f, 0f, -74.0f, 180f, unlockedZoneIds = northUnlocked)
        }
        repeat(90) {
            openChar.update(
                dt = 0.04f,
                input = inputNorth,
                cameraYawDegrees = 180f,
                cameraMode = CameraMode.THIRD_PERSON,
                canMove = true,
                colliders = emptyList(),
                unlockedZoneIds = northUnlocked,
            )
        }
        assertTrue("Unlocked North zone must allow walking past -85m, got z=${openChar.posZ}", openChar.posZ < -85f)
        assertEquals(
            VillageTerrainMath.getWalkableHeight4x(openChar.posX, openChar.posZ),
            openChar.posY,
            0.01f,
        )
    }

    @Test
    fun proceduralExpansionWorldAndGateLockGlbBuffersAreValidBinaryGltf2() {
        val worldBuf = ProceduralExpansionWorldRenderer.buildWorldGeometryBuffer().order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, worldBuf.getInt(0)) // "glTF"
        assertEquals(2, worldBuf.getInt(4))          // version 2
        assertEquals(worldBuf.remaining(), worldBuf.getInt(8))
        val jsonLen = worldBuf.getInt(12)
        assertEquals(0x4E4F534A, worldBuf.getInt(16)) // "JSON"
        assertTrue("World GLB must contain substantial outer terrain/road/arch geometry", jsonLen > 500 && worldBuf.remaining() > 10_000)

        for (zoneId in listOf(ZoneIds.NORTH_SCHOOL_CLINIC, ZoneIds.EAST_MEGA_HAAT, ZoneIds.SW_AGRO_HUB)) {
            val barBuf = ProceduralExpansionWorldRenderer.buildGateLockBarBuffer(zoneId, 0f, -68f).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(0x46546C67, barBuf.getInt(0))
            assertEquals(2, barBuf.getInt(4))
            assertEquals(barBuf.remaining(), barBuf.getInt(8))
        }
    }

    @Test
    fun sunnyGoldenBengalHorizonSupportsWide4xVisibility() {
        val noon = AtmosphereController.evaluate(12.5f * 60f, com.example.data.db.WeatherType.SUNNY)
        assertTrue("Sunny horizon fogDist should clearly reveal outer gates (>45m), got ${noon.fogDistance}", noon.fogDistance >= 45f)
    }

    @Test
    fun frostedGlassMainMenuDisplaysGoldenBengalVersionZonesAndStreakChips() {
        composeRule.setContent {
            AmarGramTheme {
                MainMenuOverlay(
                    hasActiveSave = true,
                    language = AppLanguage.BENGALI,
                    unlockedZoneCount = 2,
                    totalZoneCount = 4,
                    streakDays = 5,
                    onContinue = {},
                    onNewGame = {},
                    onSettings = {},
                    onToggleLanguage = {},
                    onAbout = {},
                )
            }
        }
        composeRule.onNodeWithTag("menu_glass_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_version_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_zones_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_streak_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_continue_button").assertIsDisplayed()
    }

    @Test
    fun gameplayHudShowsLiveGateUnlockPromptWhenNearLockedGate() {
        var unlockedZone = ""
        composeRule.setContent {
            AmarGramTheme {
                GameplayHudOverlay(
                    hud = SimulationHudSnapshot(nearbyLockedGateZoneId = ZoneIds.NORTH_SCHOOL_CLINIC),
                    moneyTaka = 30_000L,
                    energyCondition = 80,
                    cropPlots = emptyList(),
                    animals = emptyList(),
                    buildings = emptyList(),
                    claimableMissionCount = 0,
                    language = AppLanguage.BENGALI,
                    inputState = TouchInputState(),
                    onOpenMissions = {},
                    onOpenInventory = {},
                    onOpenPlotDetails = {},
                    onOpenPondDetails = {},
                    onOpenShelterDetails = {},
                    onPause = {},
                    onSwitchCamera = {},
                    onCycleCameraDistance = {},
                    onToggleRun = {},
                    mainHouseLevel = 3,
                    onUnlockZone = { unlockedZone = it },
                )
            }
        }
        composeRule.onNodeWithTag("gate_unlock_prompt_card").assertIsDisplayed()
        composeRule.onNodeWithTag("gate_unlock_prompt_button").performClick()
        assertEquals(ZoneIds.NORTH_SCHOOL_CLINIC, unlockedZone)
    }
}
