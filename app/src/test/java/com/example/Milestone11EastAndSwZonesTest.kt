package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.ConstructionStatus
import com.example.data.db.CropType
import com.example.data.db.InventoryEntity
import com.example.data.db.ZoneUnlockEntity
import com.example.data.repository.GameRepository
import com.example.data.repository.ZoneUnlockResult
import com.example.domain.BuildingIds
import com.example.domain.EconomyResult
import com.example.domain.FarmActionResult
import com.example.domain.GameCatalog
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.ItemIds
import com.example.domain.SeasonCalendar
import com.example.domain.SimulationHudSnapshot
import com.example.domain.ZoneCatalog
import com.example.domain.ZoneIds
import com.example.engine.world.ChunkStreamingEngine
import com.example.engine.world.EastHaatLayout
import com.example.engine.world.SwAgroHubLayout
import com.example.engine.world.VillageTerrainMath
import com.example.ui.screens.ExpandedVillageMapOverlay
import com.example.ui.theme.AmarGramTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone11EastAndSwZonesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun coreTerrainParityAndEastSwZonesAreFlatGraded() {
        val sampleCoords = listOf(-68f, -40f, -15f, 0f, 15f, 40f, 68f, 78.5f)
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

        // East Asphalt Highway & Mega Haat Terrace
        assertFalse(VillageTerrainMath.isOnEastAsphaltHighway(60f, EastHaatLayout.HIGHWAY_CENTER_Z))
        assertTrue(VillageTerrainMath.isOnEastAsphaltHighway(96f, EastHaatLayout.HIGHWAY_CENTER_Z))
        assertEquals(0.06f, VillageTerrainMath.getWalkableHeight4x(96f, EastHaatLayout.HIGHWAY_CENTER_Z), 0.001f)
        assertEquals(0.0f, VillageTerrainMath.worldTerrainHeight4x(EastHaatLayout.HAAT_SHED_NORTH_X, EastHaatLayout.HAAT_SHED_NORTH_Z), 0.001f)
        assertEquals(0.0f, VillageTerrainMath.worldTerrainHeight4x(EastHaatLayout.HAAT_SHED_SOUTH_X, EastHaatLayout.HAAT_SHED_SOUTH_Z), 0.001f)
        assertEquals(0.0f, VillageTerrainMath.worldTerrainHeight4x(EastHaatLayout.CNG_STAND_X, EastHaatLayout.CNG_STAND_Z), 0.001f)

        // SW Agro Hub Road & Terrace
        assertFalse(VillageTerrainMath.isOnSwAgroRoad(-60f, SwAgroHubLayout.ROAD_Z))
        assertTrue(VillageTerrainMath.isOnSwAgroRoad(-86f, SwAgroHubLayout.ROAD_Z))
        assertEquals(0.05f, VillageTerrainMath.getWalkableHeight4x(-86f, SwAgroHubLayout.ROAD_Z), 0.001f)
        assertTrue(VillageTerrainMath.isOnSwAgroRoad(SwAgroHubLayout.ROAD_END_X, 90f))
        assertEquals(0.05f, VillageTerrainMath.getWalkableHeight4x(SwAgroHubLayout.ROAD_END_X, 90f), 0.001f)
        assertEquals(0.0f, VillageTerrainMath.worldTerrainHeight4x(SwAgroHubLayout.RICE_MILL_X, SwAgroHubLayout.RICE_MILL_Z), 0.001f)
        assertEquals(0.0f, VillageTerrainMath.worldTerrainHeight4x(SwAgroHubLayout.ORCHARD_STORE_X, SwAgroHubLayout.ORCHARD_STORE_Z), 0.001f)
        assertEquals(0.0f, VillageTerrainMath.worldTerrainHeight4x(SwAgroHubLayout.FISHERY_OFFICE_X, SwAgroHubLayout.FISHERY_OFFICE_Z), 0.001f)
    }

    @Test
    fun eastAndSwCollidersStayInside4xBoundsAndOutsideStarterCore() {
        val coreHalf = 68.0f
        val worldHalf = ChunkStreamingEngine.WORLD_HALF_4X

        assertTrue("East colliders must not be empty", EastHaatLayout.colliders.isNotEmpty())
        for (c in EastHaatLayout.colliders) {
            val cx = (c.minX + c.maxX) * 0.5f
            val cz = (c.minZ + c.maxZ) * 0.5f
            assertEquals(ZoneIds.EAST_MEGA_HAAT, ChunkStreamingEngine.zoneIdForPosition(cx, cz))
            assertTrue("East collider must sit outside core X > 68", c.minX > coreHalf)
            assertTrue("East collider must stay inside 4x world", c.maxX < worldHalf && abs(c.minZ) < worldHalf && abs(c.maxZ) < worldHalf)
        }

        assertTrue("SW colliders must not be empty", SwAgroHubLayout.colliders.isNotEmpty())
        for (c in SwAgroHubLayout.colliders) {
            val cx = (c.minX + c.maxX) * 0.5f
            val cz = (c.minZ + c.maxZ) * 0.5f
            assertEquals(ZoneIds.SW_AGRO_HUB, ChunkStreamingEngine.zoneIdForPosition(cx, cz))
            assertTrue("SW collider must sit outside core", c.maxX < -coreHalf || c.minZ > coreHalf)
            assertTrue("SW collider must stay inside 4x world", c.minX > -worldHalf && c.maxZ < worldHalf)
        }
    }

    @Test
    fun eastMegaHaatAppliesExactTwentyPercentWholesaleSellBonusAndIsOverflowSafe() = runTest {
        val dbName = "amar_gram_m11_east_haat_bonus.db"
        app.deleteDatabase(dbName)
        val db = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
            repo.startNewGame(nowEpochMs = 1_000L)

            val riceDef = GameCatalog.findItem(ItemIds.CROP_RICE)!!
            val worldDay = db.worldDao().getWorld()!!.currentDay
            val qty = 10
            val baseTotal = SeasonCalendar.effectiveSellPrice(riceDef.itemId, riceDef.sellPrice, worldDay) * qty
            val expectedBoosted = InfiniteProgressionEngine.saturatingMultiply(
                baseTotal,
                EastHaatLayout.WHOLESALE_SELL_MULTIPLIER,
            )

            // Seed stock for two identical sales (locked vs unlocked)
            db.inventoryDao().upsert(
                InventoryEntity(
                    itemId = riceDef.itemId,
                    itemNameKey = riceDef.nameKey,
                    quantity = qty * 2,
                    category = riceDef.category,
                    unitSellPrice = riceDef.sellPrice,
                )
            )

            // 1. Before unlocking East Mega Haat -> base price
            val lockedSale = repo.sellItem(riceDef.itemId, qty, nowEpochMs = 2_000L) as EconomyResult.Success
            assertEquals(baseTotal, lockedSale.totalAmount)

            // 2. Unlock East Mega Haat via real prerequisite-enforced transaction
            val eastDef = ZoneCatalog.find(ZoneIds.EAST_MEGA_HAAT)!!
            db.buildingDao().upsert(
                db.buildingDao().getBuilding(BuildingIds.MAIN_HOUSE)!!.copy(
                    upgradeLevel = eastDef.requiredHouseLevel,
                    constructionStatus = ConstructionStatus.BUILT,
                )
            )
            db.playerDao().updateMoney(eastDef.costTaka + 1_000L)
            assertTrue(repo.progression.unlockZone(ZoneIds.EAST_MEGA_HAAT) is ZoneUnlockResult.Success)

            // 3. After unlocking East Mega Haat -> exact +20% bonus
            val boostedSale = repo.sellItem(riceDef.itemId, qty, nowEpochMs = 3_000L) as EconomyResult.Success
            assertEquals(expectedBoosted, boostedSale.totalAmount)
            assertTrue("Boosted sale must exceed base total", boostedSale.totalAmount > baseTotal)

            // 4. Overflow safety sanity check
            assertEquals(
                InfiniteProgressionEngine.MAX_SAFE_LONG_COST,
                InfiniteProgressionEngine.saturatingAdd(
                    InfiniteProgressionEngine.MAX_SAFE_LONG_COST - 5L,
                    boostedSale.totalAmount,
                ),
            )
        } finally {
            db.close()
            app.deleteDatabase(dbName)
        }
    }

    @Test
    fun swAgroHubAppliesExactTwentyFivePercentHarvestYieldBonus() = runTest {
        val dbName = "amar_gram_m11_sw_agro_bonus.db"
        app.deleteDatabase(dbName)
        val db = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
            repo.startNewGame(nowEpochMs = 1_000L)

            val riceDef = GameCatalog.cropFor(CropType.RICE)
            val baseYield = riceDef.baseYield
            val expectedBoostedYield = InfiniteProgressionEngine.applyYieldMultiplier(
                baseYield,
                SwAgroHubLayout.AGRO_HARVEST_MULTIPLIER,
            )
            val worldNow = db.worldDao().getWorld()!!.totalElapsedGameMinutes + 5_000.0
            db.playerDao().updateEnergy(100)

            // Make plot 1 and plot 2 both ready to harvest with Rice
            for (plotId in listOf(1, 2)) {
                val p = db.cropPlotDao().getPlot(plotId)!!
                db.cropPlotDao().upsert(
                    p.copy(
                        cropType = CropType.RICE,
                        plantedAtGameMinute = 0.0,
                        growthStage = 3,
                        soilPrepared = true,
                        isWatered = true,
                        isFertilized = false,
                        isReadyToHarvest = true,
                        growthProgressMinutes = riceDef.growthMinutesBase + 10.0,
                        lastEvaluatedGameMinute = worldNow,
                    )
                )
            }

            // 1. Harvest plot 1 before unlocking SW Agro Hub -> base yield
            assertTrue(repo.farming.harvestPlot(1, worldNow, isRaining = false) is FarmActionResult.Success)
            val qtyAfterBase = db.inventoryDao().getItem(riceDef.cropItemId)!!.quantity
            assertEquals(baseYield, qtyAfterBase)

            // 2. Unlock SW Agro Hub via real transaction
            val swDef = ZoneCatalog.find(ZoneIds.SW_AGRO_HUB)!!
            db.buildingDao().upsert(
                db.buildingDao().getBuilding(BuildingIds.MAIN_HOUSE)!!.copy(
                    upgradeLevel = swDef.requiredHouseLevel,
                    constructionStatus = ConstructionStatus.BUILT,
                )
            )
            db.playerDao().updateMoney(swDef.costTaka + 5_000L)
            assertTrue(repo.progression.unlockZone(ZoneIds.SW_AGRO_HUB) is ZoneUnlockResult.Success)

            // 3. Harvest plot 2 after unlocking SW Agro Hub -> exact +25% yield bonus
            assertTrue(repo.farming.harvestPlot(2, worldNow + 1.0, isRaining = false) is FarmActionResult.Success)
            val qtyAfterBoosted = db.inventoryDao().getItem(riceDef.cropItemId)!!.quantity
            assertEquals(baseYield + expectedBoostedYield, qtyAfterBoosted)
            assertTrue("SW Agro Hub bonus must add extra harvested units", expectedBoostedYield > baseYield)
        } finally {
            db.close()
            app.deleteDatabase(dbName)
        }
    }

    @Test
    fun expandedMap4xShowsAllThreeOuterZoneCardsAndSupportsUnlock() {
        val unlockedIds = mutableListOf<String>()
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
                    moneyTaka = 200_000L,
                    mainHouseLevel = 6,
                    zoneUnlocks = mapOf(
                        ZoneIds.NORTH_SCHOOL_CLINIC to ZoneUnlockEntity(
                            zoneId = ZoneIds.NORTH_SCHOOL_CLINIC,
                            isUnlocked = true,
                        ),
                    ),
                    onUnlockZone = { unlockedIds += it },
                )
            }
        }

        composeRule.onNodeWithTag("map_mode_world_4x").performClick()

        for (zoneId in listOf(
            ZoneIds.NORTH_SCHOOL_CLINIC,
            ZoneIds.EAST_MEGA_HAAT,
            ZoneIds.SW_AGRO_HUB,
        )) {
            composeRule.onNodeWithTag("expanded_map_zones_list")
                .performScrollToNode(hasTestTag("zone_card_$zoneId"))
            composeRule.onNodeWithTag("zone_card_$zoneId")
                .assertIsDisplayed()
        }

        composeRule.onNodeWithTag("expanded_map_zones_list")
            .performScrollToNode(hasTestTag("unlock_zone_${ZoneIds.EAST_MEGA_HAAT}"))
        composeRule.onNodeWithTag("unlock_zone_${ZoneIds.EAST_MEGA_HAAT}")
            .performClick()
        composeRule.onNodeWithTag("expanded_map_zones_list")
            .performScrollToNode(hasTestTag("unlock_zone_${ZoneIds.SW_AGRO_HUB}"))
        composeRule.onNodeWithTag("unlock_zone_${ZoneIds.SW_AGRO_HUB}")
            .performClick()

        assertEquals(listOf(ZoneIds.EAST_MEGA_HAAT, ZoneIds.SW_AGRO_HUB), unlockedIds)
    }
}
