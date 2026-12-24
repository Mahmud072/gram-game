package com.example

import com.example.domain.VillageConstants
import com.example.domain.WorldManifestationLayout
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Milestone21Step4WorldManifestationTest {

    @Test
    fun manifestationSlotsStayWithinCoreBoundsAndZeroExtraLights() {
        assertEquals(0, WorldManifestationLayout.EXTRA_DYNAMIC_LIGHTS_ADDED)
        assertTrue(WorldManifestationLayout.MAX_SPRINKLER_BURST_PARTICLES <= 30)

        val allSlots = WorldManifestationLayout.sprinklerSlots +
            WorldManifestationLayout.solarSlots +
            WorldManifestationLayout.decorSlots
        for (slot in allSlots) {
            assertTrue("Slot ${slot.id} X out of bound", abs(slot.x) < VillageConstants.PLAYABLE_HALF_BOUND)
            assertTrue("Slot ${slot.id} Z out of bound", abs(slot.z) < VillageConstants.PLAYABLE_HALF_BOUND)
        }
    }

    @Test
    fun tierScalingAndDecorFilteringWorkMonotonically() {
        assertEquals(0, WorldManifestationLayout.activeSprinklers(0).size)
        assertTrue(WorldManifestationLayout.activeSprinklers(1).isNotEmpty())
        assertTrue(WorldManifestationLayout.activeSprinklers(2).size > WorldManifestationLayout.activeSprinklers(1).size)
        assertTrue(WorldManifestationLayout.activeSprinklers(3).size > WorldManifestationLayout.activeSprinklers(2).size)

        assertEquals(0, WorldManifestationLayout.activeSolarPanels(0).size)
        assertTrue(WorldManifestationLayout.activeSolarPanels(3).size > WorldManifestationLayout.activeSolarPanels(1).size)

        val decor = WorldManifestationLayout.activeDecor(setOf("furn_flower_pot", "furn_gazebo_bench"))
        assertEquals(2, decor.size)
    }
}
