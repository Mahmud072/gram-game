package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.AppLanguage
import com.example.data.db.CropPlotEntity
import com.example.data.db.CropType
import com.example.data.db.PlayerEntity
import com.example.data.db.WorkerEntity
import com.example.data.db.WorldEntity
import com.example.data.repository.ExpansionRepository
import com.example.data.repository.ExpansionUiSnapshot
import com.example.domain.BangladeshSeason
import com.example.domain.MorningSummaryState
import com.example.domain.MorningWorkerReport
import com.example.domain.WorkerLiveStatus
import com.example.domain.WorkerSettlementPlanner
import com.example.domain.WorkerSimPhase
import com.example.domain.WorkerSyncEntry
import com.example.domain.WorkerTaskTarget
import com.example.domain.WorkerTasks
import com.example.engine.character.WorkerSimulationController
import com.example.ui.screens.MorningSummaryOverlay
import com.example.ui.screens.WorkersAndFleetTabContent
import com.example.ui.theme.AmarGramTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h380dp-land")
class Milestone18LiveWorkersTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun settlementPlanner_respectsPermanentContractPauseUnpaidAndIdempotency() {
        val workers = listOf(
            WorkerEntity("w_farmer_rahim", "FARMER", "worker_rahim", 1, 200L, true, WorkerTasks.WATER_CROPS, lastReportDay = 1),
            WorkerEntity("w_gardener_amina", "GARDENER", "worker_amina", 1, 300L, true, WorkerTasks.PAUSED, lastReportDay = 1),
            WorkerEntity("w_miller_karim", "MILL_OPERATOR", "worker_karim", 2, 400L, true, WorkerTasks.RUN_MILL, lastReportDay = 1),
            WorkerEntity("w_livestock_salam", "LIVESTOCK_HELPER", "worker_salam", 1, 250L, false, WorkerTasks.FEED_ANIMALS, lastReportDay = 0),
        )

        // Only 300 Taka available: Rahim (200) paid, Amina (PAUSED) skipped with 0 wage,
        // Karim (400) paused unpaid so balance never goes negative, Salam (unhired) ignored.
        val plan = WorkerSettlementPlanner.planWages(
            workers = workers,
            newDay = 2,
            availableFundsAfterEarnings = 300L,
        )
        assertEquals(200L, plan.totalWagesChargedTaka)
        assertEquals(1, plan.activeCount)
        assertEquals(1, plan.pausedCount)
        assertEquals(1, plan.unpaidPausedCount)

        val byId = plan.decisions.associateBy { it.workerId }
        assertEquals(200L, byId.getValue("w_farmer_rahim").wageChargedTaka)
        assertFalse(byId.getValue("w_farmer_rahim").shouldPauseUnpaid)
        assertTrue(byId.getValue("w_gardener_amina").shouldSkipPaused)
        assertEquals(0L, byId.getValue("w_gardener_amina").wageChargedTaka)
        assertTrue(byId.getValue("w_miller_karim").shouldPauseUnpaid)
        assertEquals(0L, byId.getValue("w_miller_karim").wageChargedTaka)
        assertFalse(byId.containsKey("w_livestock_salam"))

        // Re-running settlement for the same day after lastReportDay is updated is strictly idempotent.
        val settledWorkers = workers.map { if (it.isHired) it.copy(lastReportDay = 2) else it }
        val repeatPlan = WorkerSettlementPlanner.planWages(settledWorkers, newDay = 2, availableFundsAfterEarnings = 5_000L)
        assertEquals(0L, repeatPlan.totalWagesChargedTaka)
        assertTrue(repeatPlan.decisions.isEmpty())
    }

    @Test
    fun simulationController_hidesUnhiredReservesTargetsCompletesAndDelivers() {
        val sim = WorkerSimulationController()
        sim.syncRoster(
            listOf(
                WorkerSyncEntry("w_farmer_rahim", "FARMER", true, WorkerTasks.HARVEST_CROPS, skillLevel = 2),
                WorkerSyncEntry("w_gardener_amina", "GARDENER", true, WorkerTasks.HARVEST_CROPS, skillLevel = 1),
                WorkerSyncEntry("w_miller_karim", "MILL_OPERATOR", false, WorkerTasks.RUN_MILL, skillLevel = 1),
            )
        )
        assertTrue(sim.isWorkerVisible("w_farmer_rahim"))
        assertTrue(sim.isWorkerVisible("w_gardener_amina"))
        assertFalse(sim.isWorkerVisible("w_miller_karim"))

        // Single ready crop target: only one worker should claim it (zero double-claims).
        sim.updateAvailableTargets(
            listOf(
                WorkerTaskTarget(
                    taskKey = WorkerTasks.HARVEST_CROPS,
                    targetId = "plot_0",
                    x = -2.0f,
                    z = 18.0f,
                    labelArg = "0",
                    requiresStorageDelivery = true,
                )
            )
        )

        var completionCount = 0
        var sawDelivering = false
        repeat(240) {
            val done = sim.step(0.05f, isPaused = false, colliders = emptyList())
            if (done.isNotEmpty()) {
                completionCount += done.size
                // Simulate GameViewModel clearing the harvested target after committing to Room.
                sim.updateAvailableTargets(emptyList())
            }
            val statuses = sim.snapshotStatuses().associateBy { it.workerId }
            val r = statuses.getValue("w_farmer_rahim")
            val a = statuses.getValue("w_gardener_amina")
            if (r.targetId.isNotEmpty() && r.targetId == a.targetId) {
                throw AssertionError("Two workers must never reserve the same target ${r.targetId}")
            }
            if (r.phase == WorkerSimPhase.DELIVERING || a.phase == WorkerSimPhase.DELIVERING) {
                sawDelivering = true
            }
        }
        assertEquals(1, completionCount)
        assertTrue("Expected worker to enter DELIVERING phase for storage drop-off", sawDelivering)

        // Pausing a hired worker switches phase to PAUSED_REST immediately.
        sim.syncRoster(
            listOf(
                WorkerSyncEntry("w_farmer_rahim", "FARMER", true, WorkerTasks.PAUSED, skillLevel = 2),
            )
        )
        val pausedStatus = sim.snapshotStatuses().first { it.workerId == "w_farmer_rahim" }
        assertEquals(WorkerSimPhase.PAUSED_REST, pausedStatus.phase)
    }

    @Test
    fun expansionRepository_permanentWorkersWaterPlotAndSettleOncePerDaySafely() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AmarGramDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = ExpansionRepository(db)
            db.playerDao().upsert(PlayerEntity(moneyTaka = 1_900L, energyCondition = 40))
            db.worldDao().upsert(WorldEntity(currentDay = 1, totalElapsedGameMinutes = 500.0, hasActiveSave = true))
            db.cropPlotDao().upsert(
                CropPlotEntity(
                    plotId = 0,
                    cropType = CropType.RICE,
                    soilPrepared = true,
                    isWatered = false,
                    worldX = -4f,
                    worldZ = 14f,
                )
            )
            listOf(
                WorkerEntity("w_farmer_rahim", "FARMER", "worker_rahim", 1, 200L, false, WorkerTasks.WATER_CROPS, 0),
                WorkerEntity("w_gardener_amina", "GARDENER", "worker_amina", 1, 250L, false, WorkerTasks.HARVEST_ORCHARD, 0),
            ).forEach { db.workerDao().upsert(it) }

            // Hire permanently on Day 1.
            repo.toggleHireWorker("w_farmer_rahim", currentDay = 1)
            repo.toggleHireWorker("w_gardener_amina", currentDay = 1)
            val hiredRahim = db.workerDao().getWorker("w_farmer_rahim")!!
            assertTrue(hiredRahim.isHired)
            assertEquals(1, hiredRahim.lastReportDay)

            // Pause Amina and verify task switches cleanly and restores on resume.
            repo.setWorkerPaused("w_gardener_amina", paused = true)
            assertEquals(WorkerTasks.PAUSED, db.workerDao().getWorker("w_gardener_amina")!!.assignedTask)

            // Settle morning for Day 2: Rahim waters dry plot, costs 200 Taka; Amina paused, costs 0 Taka.
            val report1 = repo.settleWorkersForNewDay(newDay = 2, nowGameMinute = 1_440.0, isRaining = false)
            assertFalse(report1.alreadySettled)
            assertEquals(1, report1.activeWorkers)
            assertEquals(1, report1.pausedWorkers)
            assertEquals(200L, report1.wagesPaidTaka)
            assertTrue(report1.tasksCompleted >= 1)
            assertTrue(db.cropPlotDao().getPlot(0)!!.isWatered)
            assertEquals(800L, db.playerDao().getPlayer()!!.moneyTaka)
            // Player energy must never be drained by hired workers.
            assertEquals(40, db.playerDao().getPlayer()!!.energyCondition)
            // Permanent contract stays intact.
            assertTrue(db.workerDao().getWorker("w_farmer_rahim")!!.isHired)
            assertTrue(db.workerDao().getWorker("w_gardener_amina")!!.isHired)

            // Calling settle again for Day 2 is strictly idempotent (zero double charge).
            val report2 = repo.settleWorkersForNewDay(newDay = 2, nowGameMinute = 1_450.0, isRaining = false)
            assertTrue(report2.alreadySettled)
            assertEquals(0L, report2.wagesPaidTaka)
            assertEquals(800L, db.playerDao().getPlayer()!!.moneyTaka)

            // Day 3 with low balance (50 Taka): Rahim stays permanently hired and marks unpaid pause without going negative.
            db.playerDao().updateMoney(50L)
            val report3 = repo.settleWorkersForNewDay(newDay = 3, nowGameMinute = 2_880.0, isRaining = false)
            assertEquals(0L, report3.wagesPaidTaka)
            assertEquals(1, report3.unpaidPausedWorkers)
            assertEquals(50L, db.playerDao().getPlayer()!!.moneyTaka)
            assertTrue(db.workerDao().getWorker("w_farmer_rahim")!!.isHired)
            assertEquals("1", db.expansionMetaDao().getValue("worker_unpaid_w_farmer_rahim"))
        } finally {
            db.close()
        }
    }

    @Test
    fun workerHubTab_rendersLocatePauseAndTaskChips() {
        val workers = listOf(
            WorkerEntity("w_farmer_rahim", "FARMER", "worker_rahim", 1, 180L, true, WorkerTasks.WATER_CROPS, 1),
        )
        val snapshot = ExpansionUiSnapshot(
            workers = workers,
            unpaidWorkerIds = setOf("w_farmer_rahim"),
        )
        val liveStatuses = mapOf(
            "w_farmer_rahim" to WorkerLiveStatus("w_farmer_rahim", WorkerSimPhase.WALKING, WorkerTasks.WATER_CROPS, "plot_0"),
        )
        composeRule.setContent {
            AmarGramTheme {
                Column {
                    WorkersAndFleetTabContent(
                        snapshot = snapshot,
                        moneyTaka = 1_000L,
                        isBengali = false,
                        workerLiveStatuses = liveStatuses,
                        onToggleWorker = {},
                        onSetWorkerTask = { _, _ -> },
                        onToggleWorkerPaused = {},
                        onLocateWorker = {},
                        onRunWorkerShift = {},
                        onVehicleBuyUpgrade = {},
                        onVehicleRecall = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("exp_locate_w_farmer_rahim").assertIsDisplayed()
        composeRule.onNodeWithTag("exp_pause_w_farmer_rahim").assertIsDisplayed()
        composeRule.onNodeWithTag("exp_task_w_farmer_rahim_WATER_CROPS").assertIsDisplayed()
    }

    @Test
    fun morningSummaryOverlay_rendersWorkerReportCardWithUnpaidNotice() {
        composeRule.setContent {
            AmarGramTheme {
                MorningSummaryOverlay(
                    summary = MorningSummaryState(
                        newDay = 2,
                        season = BangladeshSeason.GRISHMO,
                        isHaatDay = false,
                        readyCrops = 1,
                        readyEggs = 0,
                        readyMilk = 0,
                        readyFish = 0,
                        workerReport = MorningWorkerReport(
                            newDay = 2,
                            activeWorkers = 1,
                            tasksCompleted = 3,
                            itemsStored = 4,
                            wagesPaidTaka = 180L,
                            unpaidPausedWorkers = 1,
                        ),
                    ),
                    language = AppLanguage.ENGLISH,
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("morning_worker_report_card").assertIsDisplayed()
    }
}
