package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.db.AppLanguage
import com.example.data.db.GameSettingsEntity
import com.example.data.repository.HudPreferenceStore
import com.example.domain.InteractableType
import com.example.domain.InteractableZone
import com.example.domain.SimulationHudSnapshot
import com.example.domain.TargetedSubCell
import com.example.domain.ZoneIds
import com.example.engine.input.TouchInputState
import com.example.ui.screens.GameplayHudOverlay
import com.example.ui.screens.SettingsOverlay
import com.example.ui.screens.SmartHudDefaults
import com.example.ui.screens.isCriticalVitalWarning
import com.example.ui.screens.isNearFarmOrPondContext
import com.example.ui.screens.shouldSuppressIdleFade
import com.example.ui.theme.AmarGramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h380dp-land")
class Milestone13CleanContextHudTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hudPreferenceStorePersistsSmartCleanToggleAcrossInstances() {
        val tmpDir = kotlin.io.path.createTempDirectory("hud_prefs_test").toFile()
        try {
            val prefsFile = File(tmpDir, "ui_prefs.json")
            val storeA = HudPreferenceStore(prefsFile)
            assertTrue("Default should be Smart Clean HUD enabled", storeA.readSmartCleanHud())

            storeA.writeSmartCleanHud(false)
            val storeB = HudPreferenceStore(prefsFile)
            assertFalse("Persisted Classic HUD preference must survive reload", storeB.readSmartCleanHud())

            storeB.writeSmartCleanHud(true)
            assertTrue(HudPreferenceStore(prefsFile).readSmartCleanHud())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun contextAndIdleFadeRulesBehaveSafelyAcrossModes() {
        assertFalse(isNearFarmOrPondContext(SimulationHudSnapshot()))
        assertTrue(
            isNearFarmOrPondContext(
                SimulationHudSnapshot(
                    nearbyInteractable = InteractableZone("plot_1", InteractableType.CROP_PLOT, 0f, 0f, 2f),
                ),
            ),
        )
        assertTrue(
            isNearFarmOrPondContext(
                SimulationHudSnapshot(
                    nearbyInteractable = InteractableZone("ghat", InteractableType.POND_GHAT, 0f, 0f, 2f),
                ),
            ),
        )
        assertTrue(
            isNearFarmOrPondContext(
                SimulationHudSnapshot(targetedSubCell = TargetedSubCell(1, 0, 0f, 0f, 0f)),
            ),
        )
        assertTrue(isNearFarmOrPondContext(SimulationHudSnapshot(canCastFishingRod = true)))

        assertFalse(isCriticalVitalWarning(energyCondition = 55, hud = SimulationHudSnapshot()))
        assertTrue(isCriticalVitalWarning(energyCondition = 15, hud = SimulationHudSnapshot()))
        assertTrue(
            isCriticalVitalWarning(
                energyCondition = 80,
                hud = SimulationHudSnapshot(isRidingBike = true, fuelPercent = 12f),
            ),
        )

        assertFalse(
            shouldSuppressIdleFade(
                smartCleanHud = true,
                isFishing = false,
                isRidingBike = false,
                isBoating = false,
                hasGatePrompt = false,
                hasCriticalWarning = false,
                isMenuExpanded = false,
            ),
        )
        assertTrue(
            shouldSuppressIdleFade(
                smartCleanHud = false,
                isFishing = false,
                isRidingBike = false,
                isBoating = false,
                hasGatePrompt = false,
                hasCriticalWarning = false,
                isMenuExpanded = false,
            ),
        )
        assertTrue(
            shouldSuppressIdleFade(
                smartCleanHud = true,
                isFishing = false,
                isRidingBike = false,
                isBoating = false,
                hasGatePrompt = true,
                hasCriticalWarning = false,
                isMenuExpanded = false,
            ),
        )
        assertTrue(
            shouldSuppressIdleFade(
                smartCleanHud = true,
                isFishing = false,
                isRidingBike = false,
                isBoating = false,
                hasGatePrompt = false,
                hasCriticalWarning = false,
                isMenuExpanded = true,
            ),
        )
        assertTrue("Ghost alpha must remain readable (>= 0.28f)", SmartHudDefaults.IDLE_GHOST_ALPHA >= 0.28f)
    }

    @Test
    fun smartCleanHudCollapsesExtraChromeIntoExpandableMenuWithAlertBadge() {
        var missionsOpened = false
        composeRule.setContent {
            AmarGramTheme {
                GameplayHudOverlay(
                    hud = SimulationHudSnapshot(currentDay = 7), // Haat day
                    moneyTaka = 2_400L,
                    energyCondition = 85,
                    cropPlots = emptyList(),
                    animals = emptyList(),
                    buildings = emptyList(),
                    claimableMissionCount = 2,
                    language = AppLanguage.BENGALI,
                    inputState = TouchInputState(),
                    onOpenMissions = { missionsOpened = true },
                    onOpenInventory = {},
                    onOpenPlotDetails = {},
                    onOpenPondDetails = {},
                    onOpenShelterDetails = {},
                    onPause = {},
                    onSwitchCamera = {},
                    onCycleCameraDistance = {},
                    onToggleRun = {},
                    smartCleanHud = true,
                )
            }
        }

        // Top bar keeps only minimal pill + menu button + pause button
        composeRule.onNodeWithTag("hud_status_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_menu_button").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_menu_alert_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("pause_button").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("hud_season_chip").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("hud_haat_badge").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("toolbelt_bar").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("toolbelt_peek_button").assertIsDisplayed()

        // Expand menu tray -> reveals world status strip and all original testTags
        composeRule.onNodeWithTag("hud_menu_button").performClick()
        composeRule.onNodeWithTag("hud_menu_tray").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_season_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_haat_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_phone_button").assertIsDisplayed()
        composeRule.onNodeWithTag("inventory_button").assertIsDisplayed()
        composeRule.onNodeWithTag("photo_mode_button").assertIsDisplayed()
        composeRule.onNodeWithTag("missions_button").assertIsDisplayed().performClick()

        assertTrue("Clicking missions inside tray must fire callback", missionsOpened)
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("hud_menu_tray").fetchSemanticsNodes().size)
    }

    @Test
    fun toolbeltAutoShowsNearFarmAndPeeksWhenAway() {
        composeRule.mainClock.autoAdvance = false
        var currentHud by mutableStateOf(SimulationHudSnapshot())
        composeRule.setContent {
            AmarGramTheme {
                GameplayHudOverlay(
                    hud = currentHud,
                    moneyTaka = 1_500L,
                    energyCondition = 80,
                    cropPlots = emptyList(),
                    animals = emptyList(),
                    buildings = emptyList(),
                    claimableMissionCount = 0,
                    language = AppLanguage.ENGLISH,
                    inputState = TouchInputState(),
                    onOpenMissions = {},
                    onOpenInventory = {},
                    onOpenPlotDetails = {},
                    onOpenPondDetails = {},
                    onOpenShelterDetails = {},
                    onPause = {},
                    onSwitchCamera = {},
                    onCycleCameraDistance = {},
                    onToggleRun = {},
                    smartCleanHud = true,
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()

        // Walking far from plots/pond -> toolbelt hidden, peek button visible
        assertEquals(0, composeRule.onAllNodesWithTag("toolbelt_bar").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("toolbelt_peek_button").performClick()
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toolbelt_bar").assertIsDisplayed()

        // Move near a crop plot -> stays visible immediately
        currentHud = SimulationHudSnapshot(
            nearbyInteractable = InteractableZone("plot_1", InteractableType.CROP_PLOT, 0f, 0f, 2f),
        )
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toolbelt_bar").assertIsDisplayed()

        // Step away -> hysteresis holds it visible for 1.8s before dismissing
        currentHud = SimulationHudSnapshot()
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(800L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toolbelt_bar").assertIsDisplayed()

        composeRule.mainClock.advanceTimeBy(1_400L)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(350L)
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("toolbelt_bar").fetchSemanticsNodes().size)
    }

    @Test
    fun lowEnergySurfacesCriticalWarningPillAndClassicModeShowsFullHud() {
        var smartMode by mutableStateOf(true)
        composeRule.setContent {
            AmarGramTheme {
                GameplayHudOverlay(
                    hud = SimulationHudSnapshot(
                        currentDay = 7,
                        nearbyLockedGateZoneId = ZoneIds.NORTH_SCHOOL_CLINIC,
                    ),
                    moneyTaka = 1_200L,
                    energyCondition = 12,
                    cropPlots = emptyList(),
                    animals = emptyList(),
                    buildings = emptyList(),
                    claimableMissionCount = 0,
                    language = AppLanguage.BENGALI,
                    inputState = TouchInputState(),
                    onOpenMissions = {},
                    onOpenInventory = {},
                    onOpenPlotDetails = {},
                    onOpenPondDetails = {},
                    onOpenShelterDetails = {},
                    onPause = {},
                    onSwitchCamera = {},
                    onCycleCameraDistance = {},
                    onToggleRun = {},
                    smartCleanHud = smartMode,
                )
            }
        }
        composeRule.onNodeWithTag("hud_critical_warning_pill").assertIsDisplayed()

        // Switching to Classic mode restores always-on toolbelt & full status bar
        smartMode = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toolbelt_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_season_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_haat_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_phone_button").assertIsDisplayed()
    }

    @Test
    fun settingsOverlayExposesSmartCleanHudToggle() {
        var toggledValue: Boolean? = null
        composeRule.setContent {
            AmarGramTheme {
                SettingsOverlay(
                    settings = GameSettingsEntity(),
                    presentAudioCount = 0,
                    onLanguageChange = {},
                    onGraphicsChange = {},
                    onCameraModeChange = {},
                    onSensitivityChange = {},
                    onMusicVolumeChange = {},
                    onSfxVolumeChange = {},
                    smartCleanHud = true,
                    onToggleSmartCleanHud = { toggledValue = it },
                    onClose = {},
                )
            }
        }
        composeRule.onNodeWithTag("settings_smart_clean_hud_switch").performScrollTo().performClick()
        assertEquals(false, toggledValue)
    }
}
