package com.example

import com.example.domain.CameraShowcaseDirector
import com.example.domain.CameraShowcasePhase
import com.example.domain.CameraShowcaseRequest
import com.example.domain.ShowcasePose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Milestone21Step2CameraShowcaseTest {

    private val origin = ShowcasePose(0f, 5f, 10f, 0f, 1f, 0f)
    private val req = CameraShowcaseRequest(
        showcaseId = "sector_union_ganj",
        targetX = 98f,
        targetY = 1.5f,
        targetZ = -25f,
        titleResKey = "sector_union_ganj",
        subtitleResKey = "showcase_sub_sector",
        flyDurationSec = 0.8f,
        holdDurationSec = 1.4f,
        returnDurationSec = 0.7f,
    )

    @Test
    fun fullCycleFliesToTargetSpotlightsAndRestoresOriginCleanly() {
        val dir = CameraShowcaseDirector()
        assertFalse(dir.isActive)
        dir.start(req, origin)
        assertEquals(CameraShowcasePhase.FLYING_TO, dir.phase)

        var sawHold = false
        var sawReturn = false
        var lastSnap = dir.step(0.05f)
        repeat(90) {
            if (!dir.isActive) return@repeat
            lastSnap = dir.step(0.05f)
            if (lastSnap.phase == CameraShowcasePhase.HOLDING_SPOTLIGHT) {
                sawHold = true
                assertTrue(lastSnap.isInputLocked)
                assertEquals(98f, lastSnap.pose!!.targetX, 0.01f)
            }
            if (lastSnap.phase == CameraShowcasePhase.RETURNING) sawReturn = true
        }
        assertTrue("Expected spotlight hold phase", sawHold)
        assertTrue("Expected smooth return phase", sawReturn)
        assertEquals(CameraShowcasePhase.IDLE, dir.phase)
        assertFalse(lastSnap.isInputLocked)
        assertEquals(origin.eyeX, lastSnap.pose!!.eyeX, 0.01f)
        assertEquals(origin.eyeZ, lastSnap.pose!!.eyeZ, 0.01f)
    }

    @Test
    fun skipAndCancelImmediateNeverTrapCamera() {
        val dir = CameraShowcaseDirector()
        dir.start(req, origin)
        dir.step(0.1f)
        dir.skip()
        assertEquals(CameraShowcasePhase.RETURNING, dir.phase)
        repeat(15) {
            if (dir.isActive) dir.step(0.05f)
        }
        assertEquals(CameraShowcasePhase.IDLE, dir.phase)

        // Rapid coalescing preserves original player camera pose
        dir.start(req, origin)
        dir.step(0.1f)
        val midPose = dir.step(0.1f).pose!!
        dir.start(req.copy(showcaseId = "second", targetX = -96f, targetZ = 88f), midPose)
        val restored = dir.cancelImmediate()
        assertNotNull(restored)
        assertEquals(origin.eyeX, restored!!.eyeX, 0.01f)
        assertEquals(CameraShowcasePhase.IDLE, dir.phase)
    }
}
