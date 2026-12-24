package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.DistrictSectorEntity
import com.example.data.db.PlayerEntity
import com.example.data.db.PlayerXpEntity
import com.example.data.repository.ExpansionOpResult
import com.example.data.repository.ExpansionRepository
import com.example.data.repository.PreMigrationBackupHelper
import com.example.domain.DistrictSectorIds
import com.example.domain.PlayerXpEngine
import com.example.domain.ProgressionGraph
import com.example.domain.WorkerAutomationEngine
import com.example.domain.WorkerCatalog
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone21Step1SerialAuditTest {

    @Test
    fun fullProgressionGraphAuditReportsZeroIssuesAcrossAllCatalogs() {
        val issues = ProgressionGraph.auditGraphIntegrity()
        assertTrue("Expected 0 progression graph issues, got: $issues", issues.isEmpty())
    }

    @Test
    fun workerCatalogIsStrictlySerialAndSorted() {
        val rosterIds = WorkerAutomationEngine.defaultRoster.map { it.workerId }
        val catalogIds = WorkerCatalog.specs.map { it.workerId }
        assertEquals(catalogIds, rosterIds)
        val shuffled = WorkerAutomationEngine.defaultRoster.reversed()
        assertEquals(catalogIds, WorkerCatalog.sortedRoster(shuffled).map { it.workerId })
    }

    @Test
    fun workersCannotBeHiredOutOfOrderOrBeforeRequiredSectorAndLevel() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, AmarGramDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.playerDao().upsert(PlayerEntity(moneyTaka = 100_000L))
            db.playerXpDao().upsert(PlayerXpEntity(totalXp = 0L, level = 1))
            db.districtSectorDao().insertAllIgnore(
                listOf(
                    DistrictSectorEntity(DistrictSectorIds.CORE_VILLAGE, isUnlocked = true, requiredPlayerLevel = 1),
                    DistrictSectorEntity(DistrictSectorIds.UNION_GANJ, isUnlocked = false, requiredPlayerLevel = 11),
                    DistrictSectorEntity(DistrictSectorIds.RIVER_PORT_CHAR, isUnlocked = false, requiredPlayerLevel = 22),
                )
            )
            WorkerAutomationEngine.defaultRoster.forEach { db.workerDao().upsert(it) }
            val repo = ExpansionRepository(db, PreMigrationBackupHelper(app.filesDir))

            // Out-of-order: cannot hire Amina before Rahim
            val skipAmina = repo.toggleHireWorker("w_gardener_amina", currentDay = 1)
            assertEquals("exp_err_prereq_worker_locked", (skipAmina as ExpansionOpResult.Failure).reasonKey)

            // Out-of-order: cannot hire Karim (Mill Operator) at Level 1
            val skipKarim = repo.toggleHireWorker("w_miller_karim", currentDay = 1)
            assertTrue(skipKarim is ExpansionOpResult.Failure)

            // Valid serial step 1 & 2: Rahim then Amina at Level 1
            assertTrue(repo.toggleHireWorker("w_farmer_rahim", currentDay = 1) is ExpansionOpResult.Success)
            assertTrue(repo.toggleHireWorker("w_gardener_amina", currentDay = 1) is ExpansionOpResult.Success)

            // Salam requires Lv 6
            val salamLv1 = repo.toggleHireWorker("w_livestock_salam", currentDay = 1)
            assertEquals("exp_err_level_locked", (salamLv1 as ExpansionOpResult.Failure).reasonKey)

            // Reach Lv 6 -> Salam unlocks cleanly
            db.playerXpDao().upsert(PlayerXpEntity(totalXp = PlayerXpEngine.cumulativeXpForLevel(6), level = 6))
            assertTrue(repo.toggleHireWorker("w_livestock_salam", currentDay = 1) is ExpansionOpResult.Success)

            // Karim requires UNION_GANJ unlocked AND Lv 11
            db.playerXpDao().upsert(PlayerXpEntity(totalXp = PlayerXpEngine.cumulativeXpForLevel(11), level = 11))
            val karimLockedSec = repo.toggleHireWorker("w_miller_karim", currentDay = 1)
            assertEquals("exp_err_sector_locked", (karimLockedSec as ExpansionOpResult.Failure).reasonKey)

            db.districtSectorDao().upsert(DistrictSectorEntity(DistrictSectorIds.UNION_GANJ, isUnlocked = true, requiredPlayerLevel = 11))
            assertTrue(repo.toggleHireWorker("w_miller_karim", currentDay = 1) is ExpansionOpResult.Success)

            // Babul requires RIVER_PORT_CHAR unlocked AND Lv 22
            val babulLocked = repo.toggleHireWorker("w_delivery_babul", currentDay = 1)
            assertEquals("exp_err_sector_locked", (babulLocked as ExpansionOpResult.Failure).reasonKey)
            db.districtSectorDao().upsert(DistrictSectorEntity(DistrictSectorIds.RIVER_PORT_CHAR, isUnlocked = true, requiredPlayerLevel = 22))
            db.playerXpDao().upsert(PlayerXpEntity(totalXp = PlayerXpEngine.cumulativeXpForLevel(22), level = 22))
            assertTrue(repo.toggleHireWorker("w_delivery_babul", currentDay = 1) is ExpansionOpResult.Success)

            // Grandfather check: releasing a worker still works cleanly at any level
            assertTrue(repo.toggleHireWorker("w_delivery_babul", currentDay = 1) is ExpansionOpResult.Success)
        } finally {
            db.close()
        }
    }
}
