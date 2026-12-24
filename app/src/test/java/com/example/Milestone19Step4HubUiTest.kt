package com.example

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.db.DistrictSectorEntity
import com.example.data.db.HatcheryPondEntity
import com.example.data.db.PlayerXpEntity
import com.example.data.repository.ExpansionUiSnapshot
import com.example.domain.DistrictSectorIds
import com.example.domain.FurnitureCatalog
import com.example.domain.PlayerXpEngine
import com.example.domain.WaypointIds
import com.example.ui.screens.ExpansionHubOverlay
import com.example.ui.theme.AmarGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h480dp-land")
class Milestone19Step4HubUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun renderHub(
        snapshot: ExpansionUiSnapshot,
        moneyTaka: Long = 100_000L,
        currentGameMinute: Double = 100.0,
        onLocatePlace: (String) -> Unit = {},
        onBuyFactorySupply: (String) -> Unit = {},
    ) {
        composeRule.setContent {
            AmarGramTheme {
                ExpansionHubOverlay(
                    snapshot = snapshot,
                    moneyTaka = moneyTaka,
                    currentDay = 5,
                    currentGameMinute = currentGameMinute,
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
                    onLocatePlace = onLocatePlace,
                    onBuyFactorySupply = onBuyFactorySupply,
                )
            }
        }
    }

    private fun xpForLevel(targetLevel: Int): Long {
        var total = 0L
        for (lv in 1 until targetLevel) {
            total += PlayerXpEngine.xpRequiredForLevelStep(lv)
        }
        return total
    }

    @Test
    fun sectorsTabShowsSequentialLockAndLocateButtonForUnlockedSector() {
        val xpLv40 = xpForLevel(40)
        val snap = ExpansionUiSnapshot(
            playerXp = PlayerXpEntity(totalXp = xpLv40, level = 40),
            districtSectors = listOf(
                DistrictSectorEntity(DistrictSectorIds.CORE_VILLAGE, isUnlocked = true, requiredPlayerLevel = 1),
                DistrictSectorEntity(DistrictSectorIds.UNION_GANJ, isUnlocked = true, requiredPlayerLevel = 11, costTaka = 2_500L),
                DistrictSectorEntity(DistrictSectorIds.RIVER_PORT_CHAR, isUnlocked = false, requiredPlayerLevel = 22, costTaka = 12_000L),
                DistrictSectorEntity(DistrictSectorIds.DISTRICT_TOWN, isUnlocked = false, requiredPlayerLevel = 35, costTaka = 45_000L),
            ),
        )
        val located = mutableListOf<String>()
        renderHub(snap, moneyTaka = 200_000L, onLocatePlace = { located.add(it) })

        composeRule.onNodeWithTag("exp_tab_sectors").performClick()
        // Unlocked UNION_GANJ shows Locate button and triggers real waypoint
        composeRule.onNodeWithTag("exp_locate_sector_union_ganj").performScrollTo().performClick()
        assertEquals(listOf(WaypointIds.UNION_GANJ), located)

        // RIVER_PORT_CHAR can now unlock (UNION_GANJ unlocked, Lv40 >= 22, funds ok)
        composeRule.onNodeWithTag("exp_unlock_river_port_char").performScrollTo().assertIsEnabled()

        // DISTRICT_TOWN MUST stay disabled until RIVER_PORT_CHAR is unlocked
        composeRule.onNodeWithTag("exp_unlock_district_town").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun cropsTabShowsHatcheryGrowthBarAndLocateButtons() {
        val xpLv20 = xpForLevel(20)
        val snap = ExpansionUiSnapshot(
            playerXp = PlayerXpEntity(totalXp = xpLv20, level = 20),
            districtSectors = listOf(
                DistrictSectorEntity(DistrictSectorIds.CORE_VILLAGE, isUnlocked = true, requiredPlayerLevel = 1),
                DistrictSectorEntity(DistrictSectorIds.UNION_GANJ, isUnlocked = true, requiredPlayerLevel = 11),
            ),
            hatcheryPonds = listOf(
                HatcheryPondEntity(
                    pondId = "hatchery_rohu",
                    species = "ROHU",
                    stockCount = 20,
                    isReady = false,
                ),
            ),
            hatcheryStartedMinutes = mapOf("hatchery_rohu" to 95.0),
        )
        val located = mutableListOf<String>()
        renderHub(snap, currentGameMinute = 100.0, onLocatePlace = { located.add(it) })

        composeRule.onNodeWithTag("exp_tab_crops").performClick()
        composeRule.onNodeWithTag("exp_locate_orchard_hub").performScrollTo().performClick()
        composeRule.onNodeWithTag("exp_locate_fishery_hub").performScrollTo().performClick()
        assertEquals(listOf(WaypointIds.ORCHARD_STORE, WaypointIds.FISHERY_OFFICE), located)

        composeRule.onNodeWithTag("exp_hatchery_progress_hatchery_rohu").performScrollTo().assertExists()
        composeRule.onNodeWithTag("exp_hatchery_hatchery_rohu").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun factoryTabRequiresRawInputsAndSupportsBuySupplyAndLocate() {
        val xpLv20 = xpForLevel(20)
        val snap = ExpansionUiSnapshot(
            playerXp = PlayerXpEntity(totalXp = xpLv20, level = 20),
            districtSectors = listOf(
                DistrictSectorEntity(DistrictSectorIds.CORE_VILLAGE, isUnlocked = true, requiredPlayerLevel = 1),
                DistrictSectorEntity(DistrictSectorIds.UNION_GANJ, isUnlocked = true, requiredPlayerLevel = 11),
            ),
            inventoryQuantities = emptyMap(),
        )
        val located = mutableListOf<String>()
        val bought = mutableListOf<String>()
        renderHub(
            snap,
            moneyTaka = 50_000L,
            onLocatePlace = { located.add(it) },
            onBuyFactorySupply = { bought.add(it) },
        )

        composeRule.onNodeWithTag("exp_tab_factory").performClick()
        composeRule.onNodeWithTag("exp_locate_factory_hub").performScrollTo().performClick()
        assertEquals(listOf(WaypointIds.RICE_MILL), located)

        // Cannot start mill_rice with 0 raw rice
        composeRule.onNodeWithTag("exp_start_mill_rice").performScrollTo().assertIsNotEnabled()

        // Mustard supply can be purchased when UNION_GANJ + level + taka are met
        composeRule.onNodeWithTag("exp_buy_supply_press_mustard_oil")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals(listOf("press_mustard_oil"), bought)
    }

    @Test
    fun homeDecorTabShowsAllEightFurnitureItems() {
        val xpLv40 = xpForLevel(40)
        val snap = ExpansionUiSnapshot(
            playerXp = PlayerXpEntity(totalXp = xpLv40, level = 40),
            districtSectors = listOf(
                DistrictSectorEntity(DistrictSectorIds.CORE_VILLAGE, isUnlocked = true, requiredPlayerLevel = 1),
                DistrictSectorEntity(DistrictSectorIds.UNION_GANJ, isUnlocked = true, requiredPlayerLevel = 11),
                DistrictSectorEntity(DistrictSectorIds.RIVER_PORT_CHAR, isUnlocked = true, requiredPlayerLevel = 22),
                DistrictSectorEntity(DistrictSectorIds.DISTRICT_TOWN, isUnlocked = true, requiredPlayerLevel = 35),
            ),
        )
        renderHub(snap, moneyTaka = 100_000L)

        composeRule.onNodeWithTag("exp_tab_home_bank").performClick()
        assertEquals(8, FurnitureCatalog.specs.size)
        for (spec in FurnitureCatalog.specs) {
            composeRule.onNodeWithTag("exp_place_${spec.furnitureId}")
                .performScrollTo()
                .assertExists()
        }
    }
}
