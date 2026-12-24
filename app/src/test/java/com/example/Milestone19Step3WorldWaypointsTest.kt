package com.example

import com.example.domain.DistrictSectorCatalog
import com.example.domain.DistrictSectorIds
import com.example.domain.FactoryCatalog
import com.example.domain.ProgressionGraph
import com.example.domain.VillageConstants
import com.example.domain.WaypointCatalog
import com.example.domain.WaypointIds
import com.example.domain.ZoneIds
import com.example.ui.screens.waypointNameRes
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Milestone19Step3WorldWaypointsTest {

    @Test
    fun staticLandmarksStayInsideCoreVillageBounds() {
        for (wp in WaypointCatalog.staticLandmarks) {
            assertTrue(
                "Static landmark ${wp.id} outside ${VillageConstants.PLAYABLE_HALF_BOUND}",
                abs(wp.x) <= VillageConstants.PLAYABLE_HALF_BOUND &&
                    abs(wp.z) <= VillageConstants.PLAYABLE_HALF_BOUND,
            )
        }
    }

    @Test
    fun expansionLandmarksResolveAndStayInsideExpandedBounds() {
        val expectedIds = listOf(
            WaypointIds.UNION_GANJ,
            WaypointIds.RIVER_PORT_CHAR,
            WaypointIds.DISTRICT_TOWN,
            WaypointIds.RICE_MILL,
            WaypointIds.ORCHARD_STORE,
            WaypointIds.FISHERY_OFFICE,
        )
        assertEquals(expectedIds.size, WaypointCatalog.expansionLandmarks.size)
        for (id in expectedIds) {
            val resolved = WaypointCatalog.byId(id)
            assertNotNull("Expected waypoint $id to resolve via byId", resolved)
            assertEquals(id, WaypointCatalog.normalizeId(id))
            assertTrue(
                "Expansion waypoint $id (${resolved!!.x}, ${resolved.z}) outside ${ProgressionGraph.EXPANDED_WORLD_HALF_BOUND}",
                abs(resolved.x) <= ProgressionGraph.EXPANDED_WORLD_HALF_BOUND &&
                    abs(resolved.z) <= ProgressionGraph.EXPANDED_WORLD_HALF_BOUND,
            )
            assertNotEquals(
                "Waypoint $id must have its own dedicated label resource",
                R.string.waypoint_home,
                waypointNameRes(id),
            )
        }
    }

    @Test
    fun allSectorAndFactoryWaypointsResolveToRealPins() {
        for (sector in DistrictSectorCatalog.specs) {
            if (sector.sectorId == DistrictSectorIds.CORE_VILLAGE) continue
            assertNotNull(
                "Sector ${sector.sectorId} waypointId=${sector.waypointId} must resolve",
                WaypointCatalog.byId(sector.waypointId),
            )
        }
        for (recipe in FactoryCatalog.recipes) {
            assertNotNull(
                "Factory recipe ${recipe.recipeId} waypointId=${recipe.waypointId} must resolve",
                WaypointCatalog.byId(recipe.waypointId),
            )
        }
    }

    @Test
    fun mappedZoneIdsForAlignsSectorsWith3dZones() {
        val base = ProgressionGraph.mappedZoneIdsFor(setOf(DistrictSectorIds.CORE_VILLAGE))
        assertEquals(setOf(ZoneIds.CORE_VILLAGE), base)

        val ganj = ProgressionGraph.mappedZoneIdsFor(setOf(DistrictSectorIds.UNION_GANJ))
        assertTrue(ZoneIds.CORE_VILLAGE in ganj)
        assertTrue(ZoneIds.EAST_MEGA_HAAT in ganj)

        val char = ProgressionGraph.mappedZoneIdsFor(
            unlockedSectorIds = setOf(DistrictSectorIds.RIVER_PORT_CHAR),
            extraUnlockedZoneIds = setOf(ZoneIds.NORTH_SCHOOL_CLINIC),
        )
        assertTrue(ZoneIds.CORE_VILLAGE in char)
        assertTrue(ZoneIds.SW_AGRO_HUB in char)
        assertTrue(ZoneIds.NORTH_SCHOOL_CLINIC in char)

        val all = ProgressionGraph.mappedZoneIdsFor(
            setOf(
                DistrictSectorIds.UNION_GANJ,
                DistrictSectorIds.RIVER_PORT_CHAR,
                DistrictSectorIds.DISTRICT_TOWN,
            ),
        )
        assertEquals(
            setOf(
                ZoneIds.CORE_VILLAGE,
                ZoneIds.EAST_MEGA_HAAT,
                ZoneIds.SW_AGRO_HUB,
                ZoneIds.NORTH_SCHOOL_CLINIC,
            ),
            all,
        )
    }

    @Test
    fun resolveAllForListGuardsLegacySizeAndExposesExpansionWhenRequested() {
        val defaultList = WaypointCatalog.resolveAllForList(
            playerX = 0f,
            playerZ = 0f,
            bikeX = 5f,
            bikeZ = 5f,
            isRidingBike = true,
            activeId = "",
        )
        assertEquals(WaypointCatalog.staticLandmarks.size, defaultList.size)

        val expandedList = WaypointCatalog.resolveAllForList(
            playerX = 0f,
            playerZ = 0f,
            bikeX = 5f,
            bikeZ = 5f,
            isRidingBike = true,
            activeId = "",
            includeExpansionLandmarks = true,
        )
        assertEquals(
            WaypointCatalog.staticLandmarks.size + WaypointCatalog.expansionLandmarks.size,
            expandedList.size,
        )
    }
}
