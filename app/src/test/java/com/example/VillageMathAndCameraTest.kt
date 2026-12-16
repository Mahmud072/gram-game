package com.example

import com.example.data.db.CameraMode
import com.example.data.db.WeatherType
import com.example.domain.DayPeriod
import com.example.domain.VillageConstants
import com.example.domain.formatGameClock
import com.example.engine.atmosphere.AtmosphereController
import com.example.engine.camera.CameraController
import com.example.engine.world.VillageCollision
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VillageMathAndCameraTest {

    @Test
    fun pondAndCanalAreBlockedExceptOverBambooBridge() {
        assertTrue(VillageTerrainMath.isBlockedByDeepWater(18.0f, 10.0f)) // Pond center
        assertTrue(VillageTerrainMath.isBlockedByDeepWater(10.0f, VillageTerrainMath.canalCenterZ(10.0f))) // Canal
        assertFalse(VillageTerrainMath.isBlockedByDeepWater(0.0f, VillageTerrainMath.BRIDGE_CENTER_Z)) // Bridge deck
        assertTrue(
            VillageTerrainMath.getWalkableHeight(0.0f, VillageTerrainMath.BRIDGE_CENTER_Z) >
                VillageTerrainMath.terrainHeight(0.0f, VillageTerrainMath.BRIDGE_CENTER_Z) + 1.0f
        )
    }

    @Test
    fun spawnPositionIsUnobstructedAndWithinBounds() {
        val resolved = VillageCollision.resolvePlayerPosition(
            prevX = VillageConstants.SPAWN_X,
            prevZ = VillageConstants.SPAWN_Z,
            desiredX = VillageConstants.SPAWN_X,
            desiredZ = VillageConstants.SPAWN_Z,
        )
        assertEquals(VillageConstants.SPAWN_X, resolved.x, 0.001f)
        assertEquals(VillageConstants.SPAWN_Z, resolved.z, 0.001f)
        assertFalse(VillageTerrainMath.isBlockedByDeepWater(resolved.x, resolved.z))
    }

    @Test
    fun playerCannotWalkThroughMainHouseWall() {
        val resolved = VillageCollision.resolvePlayerPosition(
            prevX = VillageLayout.MAIN_HOUSE_X,
            prevZ = 22.0f,
            desiredX = VillageLayout.MAIN_HOUSE_X,
            desiredZ = VillageLayout.MAIN_HOUSE_Z,
        )
        assertTrue(resolved.z <= VillageLayout.MAIN_HOUSE_Z - 2.9f)
    }

    @Test
    fun cameraSwitchingAndPullbackRespectWallCollision() {
        val cam = CameraController()
        cam.setMenuOrbit(false)
        // Place player just north of main house facing north (-Z), so TPS camera looks back (+Z) into house wall
        cam.snapToPlayer(VillageLayout.MAIN_HOUSE_X, 0.05f, 23.0f, 180f, CameraMode.THIRD_PERSON)
        cam.setDistance(6.5f)
        var pose = cam.update(0.016f, VillageLayout.MAIN_HOUSE_X, 0.05f, 23.0f)
        repeat(60) {
            pose = cam.update(0.016f, VillageLayout.MAIN_HOUSE_X, 0.05f, 23.0f)
        }
        // Camera must stay strictly in front of the house wall instead of clipping inside z=27.6
        assertTrue(pose.eyeZ < 24.85f)
        assertFalse(pose.hideFullCharacter)

        // Switching to first person hides full character once transition settles
        cam.setCameraMode(CameraMode.FIRST_PERSON, animate = true)
        repeat(30) {
            pose = cam.update(0.02f, VillageLayout.MAIN_HOUSE_X, 0.05f, 23.0f)
        }
        assertTrue(pose.hideFullCharacter)
        assertEquals(VillageLayout.MAIN_HOUSE_X, pose.eyeX, 0.15f)
    }

    @Test
    fun dayPeriodsAndAtmosphereRespondToRain() {
        assertEquals(DayPeriod.MORNING, DayPeriod.fromMinutes(450f))
        assertEquals(DayPeriod.NOON, DayPeriod.fromMinutes(780f))
        assertEquals(DayPeriod.AFTERNOON, DayPeriod.fromMinutes(960f))
        assertEquals(DayPeriod.EVENING, DayPeriod.fromMinutes(1100f))
        assertEquals(DayPeriod.NIGHT, DayPeriod.fromMinutes(60f))

        val sunny = AtmosphereController.evaluate(720f, WeatherType.SUNNY)
        val rainy = AtmosphereController.evaluate(720f, WeatherType.RAINY)
        assertTrue(rainy.sunIntensityLux < sunny.sunIntensityLux)
        assertTrue(rainy.wetnessFactor > sunny.wetnessFactor)
        assertTrue(rainy.isRaining)
        assertTrue(formatGameClock(450f, isBengali = false).contains("07:30"))
        assertTrue(formatGameClock(450f, isBengali = true).contains("০৭:৩০"))
    }
}
