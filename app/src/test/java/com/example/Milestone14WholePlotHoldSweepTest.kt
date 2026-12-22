package com.example

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.down
import androidx.compose.ui.test.up
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.CameraMode
import com.example.data.db.CropType
import com.example.data.db.InventoryEntity
import com.example.data.db.ItemCategory
import com.example.data.repository.GameRepository
import com.example.domain.BulkPlotActionResult
import com.example.domain.BulkStopReason
import com.example.domain.FarmActionResult
import com.example.domain.FarmingBalance
import com.example.domain.GameCatalog
import com.example.domain.ItemIds
import com.example.domain.MissionIds
import com.example.domain.SubCellAction
import com.example.domain.SubCellFarmingEngine
import com.example.ui.controls.ActionButtonsCluster
import com.example.ui.controls.HOLD_WHOLE_PLOT_DURATION_MS
import com.example.ui.theme.AmarGramTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h380dp-land")
class Milestone14WholePlotHoldSweepTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: AmarGramDatabase
    private lateinit var repo: GameRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AmarGramDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun startFreshWithSupplies() {
        repo.startNewGame()
        db.playerDao().updateEnergy(100)
        val riceDef = GameCatalog.cropFor(CropType.RICE)
        val potatoDef = GameCatalog.cropFor(CropType.POTATO)
        db.inventoryDao().upsert(
            InventoryEntity(
                itemId = riceDef.seedItemId,
                itemNameKey = "item_seed_rice",
                quantity = 3,
                category = ItemCategory.SEED,
                unitSellPrice = 10L,
            )
        )
        db.inventoryDao().upsert(
            InventoryEntity(
                itemId = potatoDef.seedItemId,
                itemNameKey = "item_seed_potato",
                quantity = 2,
                category = ItemCategory.SEED,
                unitSellPrice = 12L,
            )
        )
        db.inventoryDao().upsert(
            InventoryEntity(
                itemId = ItemIds.FERTILIZER_COMPOST,
                itemNameKey = "item_fertilizer_compost",
                quantity = 2,
                category = GameCatalog.findItem(ItemIds.FERTILIZER_COMPOST)!!.category,
                unitSellPrice = 15L,
            )
        )
    }

    @Test
    fun fullCycleWholePlotTillPlantWaterFertilizeHarvestConsumesSingleSeedAndCompost() = runTest {
        startFreshWithSupplies()
        val plotId = 1

        // 1. Whole-plot TILL (6/6)
        val tillRes = repo.farming.performWholePlotAction(
            plotId = plotId,
            action = SubCellAction.TILL,
            nowGameMinute = 100.0,
            isRaining = false,
        ) as BulkPlotActionResult.Success
        assertEquals(6, tillRes.cellsAppliedNow)
        assertEquals(6, tillRes.completedCellCount)
        assertTrue(tillRes.isPlotCompleted)
        assertEquals(BulkStopReason.NONE, tillRes.stoppedReason)
        assertEquals(SubCellFarmingEngine.FULL_MASK, tillRes.plot.tilledMask)

        // 2. Whole-plot PLANT (6/6, consumes EXACTLY 1 seed packet)
        val riceSeedId = GameCatalog.cropFor(CropType.RICE).seedItemId
        val seedsBefore = db.inventoryDao().getItem(riceSeedId)?.quantity ?: 0
        val plantRes = repo.farming.performWholePlotAction(
            plotId = plotId,
            action = SubCellAction.PLANT,
            cropType = CropType.RICE,
            nowGameMinute = 105.0,
            isRaining = false,
        ) as BulkPlotActionResult.Success
        assertEquals(6, plantRes.cellsAppliedNow)
        assertTrue(plantRes.isPlotCompleted)
        assertEquals(SubCellFarmingEngine.FULL_MASK, plantRes.plot.plantedMask)
        assertEquals(seedsBefore - 1, db.inventoryDao().getItem(riceSeedId)?.quantity ?: 0)

        // 3. Whole-plot WATER (6/6)
        val waterRes = repo.farming.performWholePlotAction(
            plotId = plotId,
            action = SubCellAction.WATER,
            nowGameMinute = 106.0,
            isRaining = false,
        ) as BulkPlotActionResult.Success
        assertEquals(6, waterRes.cellsAppliedNow)
        assertTrue(waterRes.isPlotCompleted)
        assertEquals(SubCellFarmingEngine.FULL_MASK, waterRes.plot.wateredMask)

        // 4. Whole-plot FERTILIZE (6/6, consumes EXACTLY 1 compost)
        val fertBefore = db.inventoryDao().getItem(ItemIds.FERTILIZER_COMPOST)?.quantity ?: 0
        val fertRes = repo.farming.performWholePlotAction(
            plotId = plotId,
            action = SubCellAction.FERTILIZE,
            nowGameMinute = 107.0,
            isRaining = false,
        ) as BulkPlotActionResult.Success
        assertEquals(6, fertRes.cellsAppliedNow)
        assertTrue(fertRes.isPlotCompleted)
        assertEquals(SubCellFarmingEngine.FULL_MASK, fertRes.plot.fertilizedMask)
        assertEquals(fertBefore - 1, db.inventoryDao().getItem(ItemIds.FERTILIZER_COMPOST)?.quantity ?: 0)

        // 5. Mark ready & whole-plot HARVEST (6/6 -> fallow + exact yield + mission)
        val readyPlot = db.cropPlotDao().getPlot(plotId)!!.copy(isReadyToHarvest = true, growthStage = 3)
        db.cropPlotDao().upsert(readyPlot)
        val harvestRes = repo.farming.performWholePlotAction(
            plotId = plotId,
            action = SubCellAction.HARVEST,
            nowGameMinute = 500.0,
            isRaining = false,
        ) as BulkPlotActionResult.Success
        val riceDef = GameCatalog.cropFor(CropType.RICE)
        assertEquals(6, harvestRes.cellsAppliedNow)
        assertTrue(harvestRes.isPlotCompleted)
        assertEquals(riceDef.baseYield + riceDef.fertilizedBonusYield, harvestRes.harvestedQuantity)
        assertNull(harvestRes.plot.cropType)
        assertEquals(0, harvestRes.plot.plantedMask)
        val mission = db.missionDao().getMission(MissionIds.FIRST_HARVEST)
        assertEquals(1, mission?.currentCount)
    }

    @Test
    fun resumePartiallyPlantedPlotConsumesZeroExtraSeeds() = runTest {
        startFreshWithSupplies()
        val plotId = 2
        val riceSeedId = GameCatalog.cropFor(CropType.RICE).seedItemId
        repo.farming.performWholePlotAction(plotId, SubCellAction.TILL, nowGameMinute = 100.0, isRaining = false)

        // Manually plant 2 sub-cells first
        val seedsBefore = db.inventoryDao().getItem(riceSeedId)?.quantity ?: 0
        assertTrue(repo.farming.performSubCellAction(plotId, 0, SubCellAction.PLANT, CropType.RICE, 101.0, false) is FarmActionResult.Success)
        assertTrue(repo.farming.performSubCellAction(plotId, 1, SubCellAction.PLANT, CropType.RICE, 102.0, false) is FarmActionResult.Success)
        assertEquals(seedsBefore - 1, db.inventoryDao().getItem(riceSeedId)?.quantity ?: 0)

        // Sweep remaining 4 sub-cells -> must consume 0 extra seeds!
        val res = repo.farming.performWholePlotAction(plotId, SubCellAction.PLANT, CropType.RICE, 103.0, false) as BulkPlotActionResult.Success
        assertEquals(4, res.cellsAppliedNow)
        assertEquals(6, res.completedCellCount)
        assertTrue(res.isPlotCompleted)
        assertEquals(seedsBefore - 1, db.inventoryDao().getItem(riceSeedId)?.quantity ?: 0)
    }

    @Test
    fun partialEnergyCommitsCompletedSubCellsAndReportsLowEnergy() = runTest {
        startFreshWithSupplies()
        val plotId = 3
        // Give enough energy for only ~3 cells of tilling (total cost = 8 -> 3 cells cost 4 energy)
        val totalCost = FarmingBalance.tillEnergyCost(hasSteelHoe = false)
        val partialBudget = FarmingBalance.subCellEnergyDelta(totalCost, 0) +
            FarmingBalance.subCellEnergyDelta(totalCost, 1) +
            FarmingBalance.subCellEnergyDelta(totalCost, 2)
        db.playerDao().updateEnergy(partialBudget)

        val res = repo.farming.performWholePlotAction(
            plotId = plotId,
            action = SubCellAction.TILL,
            nowGameMinute = 100.0,
            isRaining = false,
        ) as BulkPlotActionResult.Success
        assertEquals(3, res.cellsAppliedNow)
        assertEquals(3, res.completedCellCount)
        assertFalse(res.isPlotCompleted)
        assertEquals(BulkStopReason.LOW_ENERGY, res.stoppedReason)
        assertEquals(0, res.remainingEnergy)

        // With 0 energy left, next attempt returns InsufficientEnergy cleanly without corrupting mask
        val blocked = repo.farming.performWholePlotAction(
            plotId = plotId,
            action = SubCellAction.TILL,
            nowGameMinute = 101.0,
            isRaining = false,
        )
        assertTrue(blocked is BulkPlotActionResult.InsufficientEnergy)
        assertEquals(3, SubCellFarmingEngine.countBits(db.cropPlotDao().getPlot(plotId)!!.tilledMask))
    }

    @Test
    fun missingSeedAndCompostReturnMissingItemWithoutMutatingPlot() = runTest {
        startFreshWithSupplies()
        val plotId = 4
        repo.farming.performWholePlotAction(plotId, SubCellAction.TILL, nowGameMinute = 100.0, isRaining = false)
        val riceSeedId = GameCatalog.cropFor(CropType.RICE).seedItemId
        db.inventoryDao().deleteItem(riceSeedId)
        db.inventoryDao().deleteItem(ItemIds.FERTILIZER_COMPOST)

        val noSeed = repo.farming.performWholePlotAction(plotId, SubCellAction.PLANT, CropType.RICE, 101.0, false)
        assertTrue(noSeed is BulkPlotActionResult.MissingItem)
        assertEquals(0, db.cropPlotDao().getPlot(plotId)!!.plantedMask)

        val noFert = repo.farming.performWholePlotAction(plotId, SubCellAction.FERTILIZE, nowGameMinute = 102.0, isRaining = false)
        assertTrue(noFert is BulkPlotActionResult.MissingItem)
        assertEquals(0, db.cropPlotDao().getPlot(plotId)!!.fertilizedMask)
    }

    @Test
    fun wholePlotPotatoRidgeHarvestGrantsRidgeBonusYield() = runTest {
        startFreshWithSupplies()
        val plotId = 5
        repo.farming.performWholePlotAction(plotId, SubCellAction.TILL, nowGameMinute = 100.0, isRaining = false)
        val ridgeRes = repo.farming.performWholePlotAction(plotId, SubCellAction.RIDGE, nowGameMinute = 101.0, isRaining = false) as BulkPlotActionResult.Success
        assertTrue(ridgeRes.isPlotCompleted)
        repo.farming.performWholePlotAction(plotId, SubCellAction.PLANT, CropType.POTATO, 102.0, false)
        repo.farming.performWholePlotAction(plotId, SubCellAction.FERTILIZE, nowGameMinute = 103.0, isRaining = false)
        db.cropPlotDao().upsert(db.cropPlotDao().getPlot(plotId)!!.copy(isReadyToHarvest = true, growthStage = 3))

        val harvestRes = repo.farming.performWholePlotAction(plotId, SubCellAction.HARVEST, nowGameMinute = 600.0, isRaining = false) as BulkPlotActionResult.Success
        val potatoDef = GameCatalog.cropFor(CropType.POTATO)
        val expected = potatoDef.baseYield + potatoDef.fertilizedBonusYield + FarmingBalance.POTATO_RIDGE_BONUS_YIELD
        assertTrue(harvestRes.ridgeBonusApplied)
        assertEquals(expected, harvestRes.harvestedQuantity)
    }

    @Test
    fun actionButtonShortTapCallsSingleCellAndLongHoldCallsWholePlotWithoutGhostTap() {
        var singleCalls = 0
        var wholeCalls = 0
        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            AmarGramTheme {
                ActionButtonsCluster(
                    cameraMode = CameraMode.THIRD_PERSON,
                    isRunning = false,
                    interactLabel = "Plant (0/6)",
                    onJump = {},
                    onToggleRun = {},
                    onSwitchCamera = {},
                    onCycleCameraDistance = {},
                    onInteract = { singleCalls += 1 },
                    holdRepeatInteract = true,
                    onInteractHoldWholePlot = { wholeCalls += 1 },
                    holdWholePlotLabel = "Hold for all 6 sections",
                )
            }
        }

        // Short tap (< 420ms) -> single-cell only
        composeRule.onNodeWithTag("interact_button").performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.onNodeWithTag("interact_button").performTouchInput { up() }
        composeRule.mainClock.advanceTimeBy(50L)
        assertEquals(1, singleCalls)
        assertEquals(0, wholeCalls)

        // Long hold (>= 420ms) -> whole-plot only, NO trailing single tap on release
        composeRule.onNodeWithTag("interact_button").performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(HOLD_WHOLE_PLOT_DURATION_MS + 120L)
        composeRule.onNodeWithTag("interact_button").performTouchInput { up() }
        composeRule.mainClock.advanceTimeBy(50L)
        assertEquals(1, singleCalls)
        assertEquals(1, wholeCalls)
    }
}
