package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.click
import com.example.data.repository.HudPreferenceStore
import com.example.domain.InteriorRoomEngine
import com.example.domain.InteriorRoomState
import com.example.domain.RoomId
import com.example.domain.VillageConstants
import com.example.engine.camera.CameraController
import com.example.engine.input.TouchInputState
import com.example.ui.controls.CameraLookPad
import com.example.ui.controls.computePinchZoomDeltaMeters
import com.example.ui.theme.AmarGramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class Milestone16UnifiedCameraGesturesTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun cameraLookPad_rotatesFromLeftCenterAndRightEmptyAreasAndDismissesMenuOnDrag() {
        val input = TouchInputState()
        var dragStartedCount = 0
        var emptyTapCount = 0

        composeRule.setContent {
            AmarGramTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    CameraLookPad(
                        inputState = input,
                        contentDescriptionText = "Look pad",
                        onDragStart = { dragStartedCount += 1 },
                        onTapEmpty = { emptyTapCount += 1 },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        val scratch = FloatArray(2)
        // Left side (previously 38% dead zone!)
        composeRule.onNodeWithTag("camera_look_pad").performTouchInput {
            swipe(
                start = Offset(width * 0.08f, height * 0.35f),
                end = Offset(width * 0.28f, height * 0.35f),
                durationMillis = 120L,
            )
        }
        composeRule.runOnIdle {
            input.consumeLookDelta(scratch)
            assertTrue("Left-side empty drag MUST rotate camera (dx=${scratch[0]})", scratch[0] > 20f)
            assertEquals("Menu should auto-dismiss on left drag", 1, dragStartedCount)
        }

        // Center area
        composeRule.onNodeWithTag("camera_look_pad").performTouchInput {
            swipe(
                start = Offset(width * 0.45f, height * 0.40f),
                end = Offset(width * 0.55f, height * 0.25f),
                durationMillis = 120L,
            )
        }
        composeRule.runOnIdle {
            input.consumeLookDelta(scratch)
            assertTrue("Center drag MUST rotate camera", abs(scratch[0]) > 10f && abs(scratch[1]) > 10f)
        }

        // Right area
        composeRule.onNodeWithTag("camera_look_pad").performTouchInput {
            swipe(
                start = Offset(width * 0.85f, height * 0.45f),
                end = Offset(width * 0.68f, height * 0.45f),
                durationMillis = 120L,
            )
        }
        composeRule.runOnIdle {
            input.consumeLookDelta(scratch)
            assertTrue("Right drag MUST rotate camera (dx=${scratch[0]})", scratch[0] < -20f)
        }

        // Clean tap on empty space triggers menu dismiss without rotating
        composeRule.onNodeWithTag("camera_look_pad").performTouchInput {
            click(Offset(width * 0.15f, height * 0.25f))
        }
        composeRule.runOnIdle {
            input.consumeLookDelta(scratch)
            assertEquals(0f, scratch[0], 0.001f)
            assertEquals(0f, scratch[1], 0.001f)
            assertEquals(1, emptyTapCount)
        }
    }

    @Test
    fun touchInputState_dpiNormalizationInvertYAndPinchZoomQueueWorkCleanly() {
        val outLow = FloatArray(2)
        val outHigh = FloatArray(2)
        val inputLow = TouchInputState()
        val inputHigh = TouchInputState()

        // Same physical 50dp horizontal swipe on 1x and 3x screens -> identical look delta
        inputLow.addLookDelta(dxPixels = 50f, dyPixels = 20f, density = 1f)
        inputLow.consumeLookDelta(outLow)

        inputHigh.addLookDelta(dxPixels = 150f, dyPixels = 60f, density = 3f)
        inputHigh.consumeLookDelta(outHigh)
        // Reference density = 2f -> 50px * 2 = 100f vs 150px * (2/3) = 100f
        assertEquals(outLow[0], outHigh[0], 0.05f)
        assertEquals(outLow[1], outHigh[1], 0.05f)

        // Invert-Y flips vertical only
        inputHigh.invertCameraY = true
        inputHigh.addLookDelta(dxPixels = 30f, dyPixels = 40f, density = 2f)
        val inverted = FloatArray(2)
        inputHigh.consumeLookDelta(inverted)
        assertEquals(30f, inverted[0], 0.05f)
        assertEquals(-40f, inverted[1], 0.05f)

        // Pinch delta guards and consume-clears
        inputHigh.addPinchZoomDelta(1.5f)
        inputHigh.addPinchZoomDelta(Float.NaN)
        assertEquals(1.5f, inputHigh.consumePinchZoomDelta(), 0.001f)
        assertEquals(0f, inputHigh.consumePinchZoomDelta(), 0.001f)

        // Pure pinch helper direction check
        val zoomOut = computePinchZoomDeltaMeters(previousSpanPx = 300f, currentSpanPx = 200f, density = 2f)
        val zoomIn = computePinchZoomDeltaMeters(previousSpanPx = 200f, currentSpanPx = 300f, density = 2f)
        assertTrue("Pinch inward should zoom out (+delta)", zoomOut > 0f)
        assertTrue("Spread outward should zoom in (-delta)", zoomIn < 0f)
        assertEquals(0f, computePinchZoomDeltaMeters(Float.NaN, 200f, 2f), 0.001f)
    }

    @Test
    fun cameraController_inertiaDampingMenuOrbitAndPinchZoomClampProperly() {
        val cam = CameraController()
        cam.setMenuOrbit(false)
        val startYaw = cam.yawDegrees
        cam.applyLookDelta(dx = -80f, dy = 0f, smoothing = 0.85f)
        val afterDragYaw = cam.yawDegrees
        assertTrue("Immediate drag should turn camera immediately", afterDragYaw != startYaw)

        // Step inertia frames -> camera coasts smoothly further
        var coastSteps = 0
        repeat(10) {
            cam.stepInertia(0.016f, smoothing = 0.85f)
            coastSteps += 1
        }
        assertTrue("Camera should coast softly with high smoothing", cam.yawDegrees != afterDragYaw)

        // Smoothing = 0 stops immediately with zero coast
        val snapYawBefore = cam.yawDegrees
        cam.applyLookDelta(dx = -40f, dy = 0f, smoothing = 0f)
        val snapYawAfter = cam.yawDegrees
        cam.stepInertia(0.016f, smoothing = 0f)
        assertEquals(snapYawAfter, cam.yawDegrees, 0.0001f)
        assertTrue(snapYawAfter != snapYawBefore)

        // Pinch zoom stays strictly within safe min/max bounds
        cam.applyPinchZoom(100f)
        assertEquals(VillageConstants.MAX_TPS_DISTANCE, cam.thirdPersonDistance, 0.001f)
        cam.applyPinchZoom(-100f)
        assertEquals(VillageConstants.MIN_TPS_DISTANCE, cam.thirdPersonDistance, 0.001f)

        // Interactive Main Menu orbit reacts to drag & zoom (advance past opening blend first)
        cam.setMenuOrbit(true)
        repeat(20) { cam.update(0.04f, 0f, 0f, 0f) }
        val menuPoseBefore = cam.update(0.016f, 0f, 0f, 0f)
        cam.applyLookDelta(dx = 160f, dy = -40f, smoothing = 0.5f)
        cam.applyPinchZoom(-3.0f)
        val menuPoseAfter = cam.update(0.016f, 0f, 0f, 0f)
        assertTrue(
            "Main menu orbit camera MUST respond to user drag & pinch (dx=${menuPoseAfter.eyeX - menuPoseBefore.eyeX}, dz=${menuPoseAfter.eyeZ - menuPoseBefore.eyeZ})",
            abs(menuPoseAfter.eyeX - menuPoseBefore.eyeX) > 0.2f ||
                abs(menuPoseAfter.eyeZ - menuPoseBefore.eyeZ) > 0.2f,
        )
    }

    @Test
    fun interiorRoomPanZoom_clampsSafelyLocksDuringSleepAndResetsOnExit() {
        var room = InteriorRoomEngine.enterRoom(
            state = InteriorRoomState(),
            target = RoomId.MAIN_HOUSE,
            outdoorX = 0f,
            outdoorZ = 0f,
            outdoorYawDeg = 0f,
        )
        room = InteriorRoomEngine.applyPanZoom(room, dxNormalized = 5f, dyNormalized = -5f, zoomFactor = 3f)
        assertEquals(1f, room.panX, 0.001f)
        assertEquals(-1f, room.panY, 0.001f)
        assertEquals(1.45f, room.zoom, 0.001f)

        // Locked while sleeping on bed
        room = InteriorRoomEngine.startBedSleep(room)
        val asleepSnapshot = room
        room = InteriorRoomEngine.applyPanZoom(room, dxNormalized = -0.5f, dyNormalized = 0.5f, zoomFactor = 0.8f)
        assertEquals(asleepSnapshot.panX, room.panX, 0.001f)
        assertEquals(asleepSnapshot.zoom, room.zoom, 0.001f)

        // Exit resets pan/zoom cleanly
        room = InteriorRoomEngine.exitToOutside(room)
        assertEquals(0f, room.panX, 0.001f)
        assertEquals(0f, room.panY, 0.001f)
        assertEquals(1f, room.zoom, 0.001f)
    }

    @Test
    fun hudPreferenceStore_persistsInvertYAndSmoothingIndependently() {
        val tmp = File.createTempFile("cam_prefs_test_", ".json")
        tmp.deleteOnExit()
        try {
            val store = HudPreferenceStore(tmp)
            assertFalse(store.readInvertCameraY())
            assertEquals(HudPreferenceStore.DEFAULT_CAMERA_SMOOTHING, store.readCameraSmoothing(), 0.001f)

            store.writeInvertCameraY(true)
            store.writeCameraSmoothing(0.92f)
            assertTrue(store.readInvertCameraY())
            assertEquals(0.92f, store.readCameraSmoothing(), 0.001f)
            assertTrue(store.readSmartCleanHud(true))
            assertTrue(store.readNpcVoiceEnabled(true))
        } finally {
            tmp.delete()
        }
    }
}
