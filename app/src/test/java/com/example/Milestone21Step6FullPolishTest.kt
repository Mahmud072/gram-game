package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.PlayerXpEntity
import com.example.data.repository.ExpansionUiSnapshot
import com.example.domain.BangladeshSeason
import com.example.domain.DailyBonusAndSeasonPassEngine
import com.example.domain.DistrictSectorIds
import com.example.domain.WorkerAutomationEngine
import com.example.ui.screens.BonusAndSeasonPassOverlay
import com.example.ui.screens.WorkersAndFleetTabContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Milestone21Step6FullPolishTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun v21AndShowcaseStringsHaveExactEnBnParity() {
        val enFile = File("src/main/res/values/strings.xml")
        val bnFile = File("src/main/res/values-bn/strings.xml")
        assertTrue("Missing EN strings.xml", enFile.exists())
        assertTrue("Missing BN strings.xml", bnFile.exists())

        val enKeys = parseStringNames(enFile)
        val bnKeys = parseStringNames(bnFile)
        val targetPrefixes = listOf("v21_", "showcase_", "exp_toast_daily_", "exp_err_daily_", "exp_toast_pass_", "exp_err_pass_")
        val trackedEn = enKeys.filter { key ->
            targetPrefixes.any { key.startsWith(it) } || key == "exp_err_prereq_worker_locked"
        }.toSet()
        val trackedBn = bnKeys.filter { key ->
            targetPrefixes.any { key.startsWith(it) } || key == "exp_err_prereq_worker_locked"
        }.toSet()
        assertTrue("Expected v2.1 keys in EN strings.xml", trackedEn.size >= 35)
        assertEquals("EN/BN parity mismatch for v2.1 keys", trackedEn, trackedBn)
    }

    @Test
    fun bonusOverlayRendersDailyAndEnforcesSerialPassLocks() {
        var dailyClicks = 0
        val claimedTierClicks = mutableListOf<Int>()
        val meta = mapOf(
            DailyBonusAndSeasonPassEngine.META_PASS_SEASON_KEY to BangladeshSeason.BOSHONTO.name,
            DailyBonusAndSeasonPassEngine.META_PASS_POINTS to "250",
            DailyBonusAndSeasonPassEngine.META_STREAK_SHIELDS to "2",
        )
        composeRule.setContent {
            MaterialTheme {
                BonusAndSeasonPassOverlay(
                    currentDay = 3,
                    season = BangladeshSeason.BOSHONTO,
                    metaMap = meta,
                    isBengali = false,
                    onClaimDaily = { dailyClicks++ },
                    onClaimPassTier = { claimedTierClicks.add(it) },
                    onClose = {},
                )
            }
        }
        composeRule.onNodeWithTag("v21_bonus_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("v21_shield_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("v21_claim_daily_button").performScrollTo().assertIsEnabled().performClick()
        assertEquals(1, dailyClicks)

        // Switch to Season Pass tab: Tier 1 enabled, Tier 2 locked until Tier 1 claimed!
        composeRule.onNodeWithTag("v21_tab_pass").performClick()
        composeRule.onNodeWithTag("v21_pass_claim_1").performScrollTo().assertIsEnabled().performClick()
        assertEquals(listOf(1), claimedTierClicks)
        composeRule.onNodeWithTag("v21_pass_claim_2").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun workersTabSortsSeriallyAndLocksSecondWorkerUntilFirstHired() {
        // Deliberately pass scrambled worker order to confirm UI enforces serial ordering!
        val scrambled = WorkerAutomationEngine.defaultRoster.reversed()
        val snap = ExpansionUiSnapshot(
            playerXp = PlayerXpEntity(totalXp = 0L, level = 5),
            workers = scrambled,
            districtSectors = listOf(
                com.example.data.db.DistrictSectorEntity(
                    sectorId = DistrictSectorIds.CORE_VILLAGE,
                    isUnlocked = true,
                ),
            ),
        )
        composeRule.setContent {
            MaterialTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    WorkersAndFleetTabContent(
                        snapshot = snap,
                        moneyTaka = 5_000L,
                        isBengali = false,
                        workerLiveStatuses = emptyMap(),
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
        // #1 Rahim enabled; #2-#5 locked because previous worker isn't hired yet!
        composeRule.onNodeWithTag("exp_worker_w_farmer_rahim").performScrollTo().assertIsEnabled()
        composeRule.onNodeWithTag("exp_worker_w_gardener_amina").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("exp_worker_w_livestock_salam").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("exp_worker_w_miller_karim").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("exp_worker_w_delivery_babul").performScrollTo().assertIsNotEnabled()
    }

    private fun parseStringNames(file: File): Set<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val set = mutableSetOf<String>()
        for (i in 0 until nodes.length) {
            val name = nodes.item(i).attributes?.getNamedItem("name")?.nodeValue
            if (!name.isNullOrBlank()) set.add(name)
        }
        return set
    }
}
