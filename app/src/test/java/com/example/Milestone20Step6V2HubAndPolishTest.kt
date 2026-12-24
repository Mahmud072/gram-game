package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.DistrictSectorEntity
import com.example.data.db.ExpansionMetaEntity
import com.example.data.db.PlayerEntity
import com.example.data.db.PlayerXpEntity
import com.example.data.db.StorageItemEntity
import com.example.data.repository.ExpansionOpResult
import com.example.data.repository.ExpansionRepository
import com.example.data.repository.ExpansionUiSnapshot
import com.example.data.repository.PreMigrationBackupHelper
import com.example.domain.DistrictSectorIds
import com.example.domain.ItemIds
import com.example.domain.MelaMiniGameId
import com.example.domain.PlayerXpEngine
import com.example.domain.UtilityEnergyEngine
import com.example.ui.screens.ExpansionHubOverlay
import com.example.ui.theme.AmarGramTheme
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone20Step6V2HubAndPolishTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun v2StringsExistInBothEnglishAndBengaliXml() {
        val enText = File("src/main/res/values/strings.xml").readText()
        val bnText = File("src/main/res/values-bn/strings.xml").readText()
        val nameRegex = Regex("""<string name="((?:v2_|exp_tab_v2_|exp_toast_order_|exp_toast_sprinkler_|exp_toast_solar_|exp_toast_mela_|exp_toast_boat_|exp_err_order_|exp_err_already_max|exp_err_mela_|exp_err_boat_)[^"]*)">""")
        val enKeys = nameRegex.findAll(enText).map { it.groupValues[1] }.toSet()
        val bnKeys = nameRegex.findAll(bnText).map { it.groupValues[1] }.toSet()
        assertTrue("Expected v2 keys to be populated", enKeys.size >= 40)
        assertEquals("EN/BN v2 string keys must match exactly", enKeys, bnKeys)
    }

    @Test
    fun solarTierDiscountsFactoryFuelFeeAndAcceleratesDuration() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, AmarGramDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.playerDao().upsert(PlayerEntity(moneyTaka = 10_000L))
            db.playerXpDao().upsert(PlayerXpEntity(totalXp = PlayerXpEngine.cumulativeXpForLevel(25), level = 25))
            db.districtSectorDao().insertAllIgnore(
                listOf(
                    DistrictSectorEntity(DistrictSectorIds.CORE_VILLAGE, isUnlocked = true, requiredPlayerLevel = 1),
                    DistrictSectorEntity(DistrictSectorIds.UNION_GANJ, isUnlocked = true, requiredPlayerLevel = 11),
                )
            )
            db.storageItemDao().upsert(StorageItemEntity(ItemIds.CROP_RICE, quantity = 10, preserved = true))
            db.expansionMetaDao().upsert(ExpansionMetaEntity(UtilityEnergyEngine.META_SOLAR_TIER, "2")) // 55% discount, 22% speed

            val recipe = com.example.domain.FactoryCatalog.find("mill_rice")!!
            val repo = ExpansionRepository(db, PreMigrationBackupHelper(app.filesDir))
            val res = repo.startFactoryBatch("mill_rice", currentGameMinute = 10.0)
            assertTrue(res is ExpansionOpResult.Success)
            val job = db.factoryJobDao().getActiveJobs().first()
            assertTrue("Expected accelerated duration under solar tier 2", job.durationMinutes < recipe.durationMinutes)
            assertTrue("Expected reduced fuel fee under solar tier 2", -(res as ExpansionOpResult.Success).takaDelta < recipe.fuelFeeTaka)
        } finally {
            db.close()
        }
    }

    @Test
    fun v2EmpireTabRendersInteractiveMelaSheetAndBoatLocator() {
        var locatedWaypoint: String? = null
        var submittedGame: MelaMiniGameId? = null
        var submittedScore = -1
        var boatLaunched = false

        val snapshot = ExpansionUiSnapshot(
            playerXp = PlayerXpEntity(totalXp = PlayerXpEngine.cumulativeXpForLevel(30), level = 30),
            districtSectors = listOf(
                DistrictSectorEntity(DistrictSectorIds.CORE_VILLAGE, isUnlocked = true, requiredPlayerLevel = 1),
                DistrictSectorEntity(DistrictSectorIds.UNION_GANJ, isUnlocked = true, requiredPlayerLevel = 11),
                DistrictSectorEntity(DistrictSectorIds.RIVER_PORT_CHAR, isUnlocked = true, requiredPlayerLevel = 22),
            ),
        )

        composeRule.setContent {
            AmarGramTheme {
                ExpansionHubOverlay(
                    snapshot = snapshot,
                    moneyTaka = 50_000L,
                    currentDay = 3, // Festival day!
                    currentGameMinute = 100.0,
                    playerX = 0f,
                    playerZ = 0f,
                    isBengali = false,
                    onClaimMilestone = {},
                    onUnlockSector = {},
                    onOrchardAction = {},
                    onHatcheryAction = {},
                    onStartFactory = {},
                    onCollectFactory = { _, _ -> },
                    onSellStorage = {},
                    onToggleWorker = {},
                    onRunWorkerShift = {},
                    onVehicleBuyUpgrade = {},
                    onVehicleRecall = {},
                    onPlaceFurniture = { _, _, _ -> },
                    onResetFurniture = {},
                    onBankDeposit = {},
                    onBankWithdraw = {},
                    onBankBorrow = {},
                    onBankRepay = {},
                    onClose = {},
                    isMonsoonOrRain = true,
                    onLocatePlace = { locatedWaypoint = it },
                    onPlayMelaMiniGame = { g, s ->
                        submittedGame = g
                        submittedScore = s
                    },
                    onRunBoatFishingTrip = { boatLaunched = true },
                )
            }
        }

        // Open v2 Empire tab
        composeRule.onNodeWithTag("exp_tab_v2_empire").performScrollTo().performClick()
        composeRule.onNodeWithTag("v2_empire_tab_content").assertIsDisplayed()

        // Verify boat trip locator & launch
        composeRule.onNodeWithTag("exp_boat_locate_ghat").performScrollTo().performClick()
        assertEquals("river_port_char", locatedWaypoint)
        composeRule.onNodeWithTag("exp_boat_launch_btn").performScrollTo().performClick()
        assertTrue(boatLaunched)

        // Open Mela mini-game sheet, tap twice (+24), claim reward
        composeRule.onNodeWithTag("exp_mela_play_ring_toss").performScrollTo().performClick()
        composeRule.onNodeWithTag("v2_mela_minigame_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("v2_mela_tap_btn").performClick()
        composeRule.onNodeWithTag("v2_mela_tap_btn").performClick()
        composeRule.onNodeWithTag("v2_mela_claim_btn").performClick()

        assertEquals(MelaMiniGameId.RING_TOSS, submittedGame)
        assertEquals(24, submittedScore)
    }
}
