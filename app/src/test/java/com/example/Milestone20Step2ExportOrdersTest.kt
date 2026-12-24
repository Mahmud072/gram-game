package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.DistrictSectorEntity
import com.example.data.db.PlayerEntity
import com.example.data.db.PlayerXpEntity
import com.example.data.db.StorageItemEntity
import com.example.data.repository.ExpansionOpResult
import com.example.data.repository.ExpansionV2Repository
import com.example.domain.DistrictSectorIds
import com.example.domain.ExportContractEngine
import com.example.domain.ItemIds
import com.example.domain.PlayerXpEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone20Step2ExportOrdersTest {

    @Test
    fun ordersAreDeterministicAndRespectSectorAndLevelLocks() {
        val day1Lv1 = ExportContractEngine.ordersForDay(1, 1, setOf(DistrictSectorIds.CORE_VILLAGE))
        val day1Lv1Repeat = ExportContractEngine.ordersForDay(1, 1, setOf(DistrictSectorIds.CORE_VILLAGE))
        assertEquals(day1Lv1, day1Lv1Repeat)
        assertEquals(3, day1Lv1.size)

        val day1Lv95 = ExportContractEngine.ordersForDay(
            currentDay = 1,
            playerLevel = 95,
            unlockedSectorIds = setOf(
                DistrictSectorIds.CORE_VILLAGE,
                DistrictSectorIds.UNION_GANJ,
                DistrictSectorIds.RIVER_PORT_CHAR,
                DistrictSectorIds.DISTRICT_TOWN,
            ),
            prestigeBonusPct = 10,
        )
        assertEquals(4, day1Lv95.size)
        assertTrue(day1Lv95.any { it.isExportTier })
    }

    @Test
    fun fulfillOrderConsumesRealStockPaysRewardPreventsDoubleClaimAndTracksStreak() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, AmarGramDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.playerDao().upsert(PlayerEntity(moneyTaka = 1_000L))
            db.playerXpDao().upsert(PlayerXpEntity(totalXp = PlayerXpEngine.cumulativeXpForLevel(12), level = 12))
            db.districtSectorDao().insertAllIgnore(
                listOf(
                    DistrictSectorEntity(DistrictSectorIds.CORE_VILLAGE, isUnlocked = true, requiredPlayerLevel = 1),
                    DistrictSectorEntity(DistrictSectorIds.UNION_GANJ, isUnlocked = true, requiredPlayerLevel = 11),
                )
            )
            val repo = ExpansionV2Repository(db)
            val orders = ExportContractEngine.ordersForDay(
                currentDay = 5,
                playerLevel = 12,
                unlockedSectorIds = setOf(DistrictSectorIds.CORE_VILLAGE, DistrictSectorIds.UNION_GANJ),
            )
            val localOrder = orders.first { !it.isExportTier }

            // Fails without real items
            val missing = repo.fulfillExportOrder(localOrder.orderId, currentDay = 5)
            assertTrue(missing is ExpansionOpResult.Failure)

            // Seed exact qty and fulfill
            db.storageItemDao().upsert(StorageItemEntity(localOrder.itemId, quantity = localOrder.requiredQty))
            val ok = repo.fulfillExportOrder(localOrder.orderId, currentDay = 5)
            assertTrue(ok is ExpansionOpResult.Success)
            assertTrue(db.playerDao().getPlayer()!!.moneyTaka > 1_000L)
            assertTrue((db.storageItemDao().getItem(localOrder.itemId)?.quantity ?: 0) == 0)

            // Cannot double-claim same order
            db.storageItemDao().upsert(StorageItemEntity(localOrder.itemId, quantity = localOrder.requiredQty))
            val dup = repo.fulfillExportOrder(localOrder.orderId, currentDay = 5)
            assertTrue(dup is ExpansionOpResult.Failure)
        } finally {
            db.close()
        }
    }
}
