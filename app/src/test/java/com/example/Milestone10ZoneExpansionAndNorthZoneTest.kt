package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.ConstructionStatus
import com.example.data.repository.GameRepository
import com.example.data.repository.ZoneUnlockResult
import com.example.domain.BuildingIds
import com.example.domain.SimulationHudSnapshot
import com.example.domain.ZoneCatalog
import com.example.domain.ZoneIds
import com.example.engine.world.ChunkCoord
import com.example.engine.world.ChunkStreamingEngine
import com.example.engine.world.NorthZoneLayout
import com.example.engine.world.VillageTerrainMath
import com.example.ui.screens.ExpandedVillageMapOverlay
import com.example.ui.theme.AmarGramTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone10ZoneExpansionAndNorthZoneTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun coreTerrainParityIsBitIdenticalAndNorthZoneIsFlatGraded() {
        val sampleCoords = listOf(-68f, -42f, -18f, 0f, 18f, 42f, 68f, 78.5f)
        for (x in sampleCoords) {
            for (z in sampleCoords) {
                assertEquals(
                    "worldTerrainHeight4x must stay bit-identical inside core at ($x,$z)",
                    VillageTerrainMath.terrainHeight(x, z),
                    VillageTerrainMath.worldTerrainHeight4x(x, z),
                    0f,
                )
                assertEquals(
                    "getWalkableHeight4x must stay bit-identical inside core at ($x,$z)",
                    VillageTerrainMath.getWalkableHeight(x, z),
                    VillageTerrainMath.getWalkableHeight4x(x, z),
                    0f,
                )
            }
        }
        assertFalse(VillageTerrainMath.isOnNorthPakaRoad(0f, -60f))
        assertTrue(VillageTerrainMath.isOnNorthPakaRoad(0f, -92f))
        assertEquals(0.05f, VillageTerrainMath.getWalkableHeight4x(0f, -92f), 0.001f)
        assertEquals(0.0f, VillageTerrainMath.worldTerrainHeight4x(NorthZoneLayout.SCHOOL_X, NorthZoneLayout.SCHOOL_Z), 0.001f)
        assertEquals(0.0f, VillageTerrainMath.worldTerrainHeight4x(NorthZoneLayout.CLINIC_X, NorthZoneLayout.CLINIC_Z), 0.001f)
        assertEquals(0.0f, VillageTerrainMath.worldTerrainHeight4x(NorthZoneLayout.BUS_STOP_X, NorthZoneLayout.BUS_STOP_Z), 0.001f)
    }

    @Test
    fun chunkStreamingGridCovers4xWorldWithHysteresisNoFlicker() {
        assertEquals(4, ChunkStreamingEngine.GRID_COUNT)
        assertEquals(68.0f, ChunkStreamingEngine.CHUNK_SIZE, 0.001f)
        assertEquals(136.0f, ChunkStreamingEngine.WORLD_HALF_4X, 0.001f)

        assertEquals(ChunkCoord(0, 0), ChunkStreamingEngine.worldToChunk(-130f, -130f))
        assertEquals(ChunkCoord(3, 3), ChunkStreamingEngine.worldToChunk(130f, 130f))

        val initial = ChunkStreamingEngine.computeActiveChunks(0f, 0f)
        assertTrue(initial.contains(ChunkCoord(1, 1)))
        assertTrue(initial.contains(ChunkCoord(2, 2)))

        // Stepping slightly past chunk edge retains prior active chunks inside hysteresis buffer
        val stepped = ChunkStreamingEngine.computeActiveChunks(69f, 0f, previousActive = initial, hysteresisMeters = 8.0f)
        assertTrue("Hysteresis must retain previous adjacent chunk", stepped.containsAll(initial.filter { it.cx >= 1 }))
    }

    @Test
    fun lockedOuterZonesBlockEntryUntilUnlockedAndAllowSeamlessDriveWhenUnlocked() {
        val coreOnly = setOf(ZoneIds.CORE_VILLAGE)
        assertEquals(ZoneIds.CORE_VILLAGE, ChunkStreamingEngine.zoneIdForPosition(0f, 0f))
        assertEquals(ZoneIds.NORTH_SCHOOL_CLINIC, ChunkStreamingEngine.zoneIdForPosition(0f, -100f))
        assertEquals(ZoneIds.EAST_MEGA_HAAT, ChunkStreamingEngine.zoneIdForPosition(100f, 0f))
        assertEquals(ZoneIds.SW_AGRO_HUB, ChunkStreamingEngine.zoneIdForPosition(-100f, 100f))

        val blocked = ChunkStreamingEngine.clampToUnlockedWorld(0f, -70f, 0f, -95f, coreOnly)
        assertTrue("Locked North zone must clamp Z inside core boundary", blocked.z >= -78.5f)
        assertNotNull(ChunkStreamingEngine.nearbyLockedGate(0f, -64f, coreOnly))

        val northUnlocked = setOf(ZoneIds.CORE_VILLAGE, ZoneIds.NORTH_SCHOOL_CLINIC)
        val allowed = ChunkStreamingEngine.clampToUnlockedWorld(0f, -70f, 0f, -105f, northUnlocked)
        assertEquals(-105f, allowed.z, 0.001f)
        assertNull(ChunkStreamingEngine.nearbyLockedGate(0f, -64f, northUnlocked))
    }

    @Test
    fun unlockZoneTransactionEnforcesPrerequisitesDeductsTakaAndPersists() = runTest {
        val dbName = "amar_gram_m10_zone_unlock_test.db"
        app.deleteDatabase(dbName)
        val db = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
            repo.startNewGame(nowEpochMs = 1_000L)

            val northDef = ZoneCatalog.find(ZoneIds.NORTH_SCHOOL_CLINIC)!!
            // House level 1 < required 2
            val lvlFail = repo.progression.unlockZone(ZoneIds.NORTH_SCHOOL_CLINIC)
            assertTrue(lvlFail is ZoneUnlockResult.HouseLevelRequired)

            // Raise house to L2, still low funds
            db.buildingDao().upsert(
                db.buildingDao().getBuilding(BuildingIds.MAIN_HOUSE)!!.copy(upgradeLevel = 2, constructionStatus = ConstructionStatus.BUILT)
            )
            db.playerDao().updateMoney(500L)
            val fundFail = repo.progression.unlockZone(ZoneIds.NORTH_SCHOOL_CLINIC)
            assertTrue(fundFail is ZoneUnlockResult.InsufficientFunds)

            // Grant sufficient Taka and unlock
            db.playerDao().updateMoney(25_000L)
            val ok = repo.progression.unlockZone(ZoneIds.NORTH_SCHOOL_CLINIC) as ZoneUnlockResult.Success
            assertEquals(10_000L, ok.newBalance)
            assertEquals(ZoneUnlockResult.AlreadyUnlocked, repo.progression.unlockZone(ZoneIds.NORTH_SCHOOL_CLINIC))
            assertEquals(10_000L, db.playerDao().getPlayer()!!.moneyTaka)
            db.close()

            // Confirm persistence across DB reopen
            val reopened = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
                .allowMainThreadQueries()
                .build()
            try {
                val z = reopened.zoneUnlockDao().getZone(ZoneIds.NORTH_SCHOOL_CLINIC)
                assertNotNull(z)
                assertTrue(z!!.isUnlocked)
                assertEquals(northDef.costTaka, z.costTaka)
            } finally {
                reopened.close()
            }
        } finally {
            app.deleteDatabase(dbName)
        }
    }

    @Test
    fun expandedMap4xToggleAndZoneUnlockButtonWorkInCompose() {
        var unlockedZoneId = ""
        composeRule.setContent {
            AmarGramTheme {
                ExpandedVillageMapOverlay(
                    hud = SimulationHudSnapshot(),
                    cropPlots = emptyList(),
                    animals = emptyList(),
                    buildings = emptyList(),
                    activeWaypointId = "",
                    isBengali = true,
                    onSelectWaypoint = {},
                    onClearWaypoint = {},
                    onClose = {},
                    moneyTaka = 25_000L,
                    mainHouseLevel = 2,
                    onUnlockZone = { unlockedZoneId = it },
                )
            }
        }
        composeRule.onNodeWithTag("map_mode_world_4x").performClick()
        composeRule.onNodeWithTag("expanded_map_zones_list").assertIsDisplayed()
        composeRule.onNodeWithTag("unlock_zone_${ZoneIds.NORTH_SCHOOL_CLINIC}").performClick()
        assertEquals(ZoneIds.NORTH_SCHOOL_CLINIC, unlockedZoneId)
    }
}
