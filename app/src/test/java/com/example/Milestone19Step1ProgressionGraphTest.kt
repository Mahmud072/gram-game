package com.example

import com.example.domain.DistrictSectorCatalog
import com.example.domain.DistrictSectorIds
import com.example.domain.ExpansionCropCatalog
import com.example.domain.FactoryCatalog
import com.example.domain.FleetVehicleCatalog
import com.example.domain.FurnitureCatalog
import com.example.domain.HatcheryCatalog
import com.example.domain.ProgressionGraph
import com.example.domain.VillageConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Milestone19Step1ProgressionGraphTest {

    @Test
    fun progressionGraph_hasZeroCyclesMonotonicLevelsAndReachableCoordinates() {
        val issues = ProgressionGraph.auditGraphIntegrity()
        assertTrue("Expected zero integrity issues, got: $issues", issues.isEmpty())
    }

    @Test
    fun playableHalfBound_keepsCoreAtStarterAndExpandsWhenDistrictUnlocked() {
        assertEquals(VillageConstants.PLAYABLE_HALF_BOUND, ProgressionGraph.playableHalfBoundFor(emptySet()), 1e-4f)
        assertEquals(
            VillageConstants.PLAYABLE_HALF_BOUND,
            ProgressionGraph.playableHalfBoundFor(setOf(DistrictSectorIds.CORE_VILLAGE)),
            1e-4f,
        )
        assertEquals(
            ProgressionGraph.EXPANDED_WORLD_HALF_BOUND,
            ProgressionGraph.playableHalfBoundFor(setOf(DistrictSectorIds.UNION_GANJ)),
            1e-4f,
        )
    }

    @Test
    fun strictSequentialLocks_blockOutOfOrderSectorsOrchardsFactoriesHatcheriesAndVehicles() {
        val riverPort = DistrictSectorCatalog.find(DistrictSectorIds.RIVER_PORT_CHAR)!!
        val districtTown = DistrictSectorCatalog.find(DistrictSectorIds.DISTRICT_TOWN)!!
        val unionGanj = DistrictSectorCatalog.find(DistrictSectorIds.UNION_GANJ)!!

        // Cannot unlock River Port before Union Ganj even at Lv 50 with huge cash.
        val rpBlocked = ProgressionGraph.checkSectorUnlock(riverPort, 50, emptySet(), 1_000_000L)
        assertFalse(rpBlocked.allowed)
        assertEquals("exp_err_sector_locked", rpBlocked.failureReasonKey)

        // Cannot unlock District Town before River Port.
        val dtBlocked = ProgressionGraph.checkSectorUnlock(districtTown, 50, setOf(DistrictSectorIds.UNION_GANJ), 1_000_000L)
        assertFalse(dtBlocked.allowed)
        assertEquals("exp_err_sector_locked", dtBlocked.failureReasonKey)

        // Union Ganj unlocks cleanly once Lv 11 + 25k.
        assertTrue(ProgressionGraph.checkSectorUnlock(unionGanj, 11, emptySet(), 25_000L).allowed)

        // Litchi & Jackfruit blocked until River Port unlocked.
        val litchi = ExpansionCropCatalog.orchard("LITCHI")!!
        assertFalse(ProgressionGraph.checkOrchardPlant(litchi, 30, setOf(DistrictSectorIds.UNION_GANJ), 100_000L).allowed)
        assertTrue(ProgressionGraph.checkOrchardPlant(litchi, 30, setOf(DistrictSectorIds.RIVER_PORT_CHAR), 100_000L).allowed)

        // Hilsa blocked until River Port unlocked.
        val hilsa = HatcheryCatalog.find("HILSA")!!
        assertFalse(ProgressionGraph.checkHatcheryStock(hilsa, 30, setOf(DistrictSectorIds.UNION_GANJ), 100_000L).allowed)
        assertTrue(ProgressionGraph.checkHatcheryStock(hilsa, 30, setOf(DistrictSectorIds.RIVER_PORT_CHAR), 100_000L).allowed)

        // Rice Mill blocked without Union Ganj or without 2x rice.
        val riceMill = FactoryCatalog.find("mill_rice")!!
        assertEquals(
            "exp_err_sector_locked",
            ProgressionGraph.checkFactoryStart(riceMill, 15, emptySet(), 10, 500L).failureReasonKey,
        )
        assertEquals(
            "exp_err_missing_ingredients",
            ProgressionGraph.checkFactoryStart(riceMill, 15, setOf(DistrictSectorIds.UNION_GANJ), 1, 500L).failureReasonKey,
        )
        assertTrue(ProgressionGraph.checkFactoryStart(riceMill, 15, setOf(DistrictSectorIds.UNION_GANJ), 2, 500L).allowed)

        // Mini Tractor blocked without River Port.
        val tractor = FleetVehicleCatalog.find("mini_tractor")!!
        assertFalse(ProgressionGraph.checkVehicleBuy(tractor, 25, setOf(DistrictSectorIds.UNION_GANJ), 100_000L).allowed)

        // Chandelier blocked without District Town.
        val chandelier = FurnitureCatalog.find("furn_chandelier")!!
        assertFalse(ProgressionGraph.checkFurniturePlace(chandelier, 40, setOf(DistrictSectorIds.RIVER_PORT_CHAR), 50_000L).allowed)
        assertTrue(ProgressionGraph.checkFurniturePlace(chandelier, 40, setOf(DistrictSectorIds.DISTRICT_TOWN), 50_000L).allowed)
    }
}
