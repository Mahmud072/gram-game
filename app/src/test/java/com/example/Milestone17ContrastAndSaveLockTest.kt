package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.AppLanguage
import com.example.data.repository.GameRepository
import com.example.data.repository.HudPreferenceStore
import com.example.domain.OverlayScreen
import com.example.ui.screens.ExpGlassCard
import com.example.ui.screens.MainMenuOverlay
import com.example.ui.theme.AmarGramHudColorScheme
import com.example.ui.theme.AmarGramTheme
import com.example.ui.theme.WarmParchment
import com.example.viewmodel.GameViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h380dp-land")
class Milestone17ContrastAndSaveLockTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun relativeLuminance(color: Color): Double {
        fun channel(v: Float): Double {
            val c = v.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }

    private fun wcagContrast(fg: Color, bg: Color): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun idleUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition not met within ${timeoutMs}ms", predicate())
    }

    @Test
    fun themeColorPairs_allMeetWcagAaMinimumContrast() {
        val s = AmarGramHudColorScheme
        val pairs = listOf(
            "onPrimary / primary" to (s.onPrimary to s.primary),
            "onPrimaryContainer / primaryContainer" to (s.onPrimaryContainer to s.primaryContainer),
            "onSecondary / secondary" to (s.onSecondary to s.secondary),
            "onSecondaryContainer / secondaryContainer" to (s.onSecondaryContainer to s.secondaryContainer),
            "onTertiary / tertiary" to (s.onTertiary to s.tertiary),
            "onTertiaryContainer / tertiaryContainer" to (s.onTertiaryContainer to s.tertiaryContainer),
            "onBackground / background" to (s.onBackground to s.background),
            "onSurface / surface" to (s.onSurface to s.surface),
            "onSurface / surfaceContainerLow" to (s.onSurface to s.surfaceContainerLow),
            "onSurface / surfaceContainerHigh" to (s.onSurface to s.surfaceContainerHigh),
            "onSurface / surfaceContainerHighest" to (s.onSurface to s.surfaceContainerHighest),
            "onSurfaceVariant / surface" to (s.onSurfaceVariant to s.surface),
            "onSurfaceVariant / surfaceContainerHigh" to (s.onSurfaceVariant to s.surfaceContainerHigh),
            "onSurfaceVariant / surfaceVariant" to (s.onSurfaceVariant to s.surfaceVariant),
            "onError / error" to (s.onError to s.error),
            "onErrorContainer / errorContainer" to (s.onErrorContainer to s.errorContainer),
        )
        pairs.forEach { (label, pair) ->
            val ratio = wcagContrast(pair.first, pair.second)
            assertTrue("$label contrast $ratio must be >= 4.5:1", ratio >= 4.5)
        }
    }

    @Test
    fun rootThemeAndExpGlassCard_provideWarmParchmentContentColorNeverBlack() {
        var rootContentColor = Color.Unspecified
        var cardContentColor = Color.Unspecified
        composeRule.setContent {
            AmarGramTheme {
                val root = LocalContentColor.current
                LaunchedEffect(root) { rootContentColor = root }
                ExpGlassCard {
                    val insideCard = LocalContentColor.current
                    LaunchedEffect(insideCard) { cardContentColor = insideCard }
                    Text("শ্রমিক রহিম")
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(WarmParchment, rootContentColor)
        assertEquals(WarmParchment, cardContentColor)
        val contrast = wcagContrast(cardContentColor, AmarGramHudColorScheme.surface)
        assertTrue("ExpGlassCard text contrast $contrast must be >= 4.5:1", contrast >= 4.5)
    }

    @Test
    fun mainMenu_showsNewGameOnlyForBrandNewInstall() {
        composeRule.setContent {
            AmarGramTheme {
                MainMenuOverlay(
                    hasActiveSave = false,
                    hasEverPlayed = false,
                    isInitialSaveCheckComplete = true,
                    language = AppLanguage.BENGALI,
                    onContinue = {},
                    onNewGame = {},
                    onSettings = {},
                    onToggleLanguage = {},
                    onAbout = {},
                )
            }
        }
        composeRule.onNodeWithTag("menu_new_game_button").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_continue_button").assertDoesNotExist()
    }

    @Test
    fun mainMenu_hidesNewGameDuringInitialSaveCheck() {
        composeRule.setContent {
            AmarGramTheme {
                MainMenuOverlay(
                    hasActiveSave = false,
                    hasEverPlayed = false,
                    isInitialSaveCheckComplete = false,
                    language = AppLanguage.BENGALI,
                    onContinue = {},
                    onNewGame = {},
                    onSettings = {},
                    onToggleLanguage = {},
                    onAbout = {},
                )
            }
        }
        composeRule.onNodeWithTag("menu_new_game_button").assertDoesNotExist()
        composeRule.onNodeWithTag("menu_continue_button").assertDoesNotExist()
    }

    @Test
    fun mainMenu_hidesNewGamePermanentlyWhenSaveExistsOrEverPlayed() {
        composeRule.setContent {
            AmarGramTheme {
                MainMenuOverlay(
                    hasActiveSave = true,
                    hasEverPlayed = true,
                    isInitialSaveCheckComplete = true,
                    language = AppLanguage.BENGALI,
                    onContinue = {},
                    onNewGame = {},
                    onSettings = {},
                    onToggleLanguage = {},
                    onAbout = {},
                )
            }
        }
        composeRule.onNodeWithTag("menu_continue_button").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_new_game_button").assertDoesNotExist()
    }

    @Test
    fun mainMenu_hidesNewGameWhenOnlyStickyFlagIsSet() {
        composeRule.setContent {
            AmarGramTheme {
                MainMenuOverlay(
                    hasActiveSave = false,
                    hasEverPlayed = true,
                    isInitialSaveCheckComplete = true,
                    language = AppLanguage.BENGALI,
                    onContinue = {},
                    onNewGame = {},
                    onSettings = {},
                    onToggleLanguage = {},
                    onAbout = {},
                )
            }
        }
        composeRule.onNodeWithTag("menu_new_game_button").assertDoesNotExist()
        composeRule.onNodeWithTag("menu_continue_button").assertIsDisplayed()
    }

    @Test
    fun hudPreferenceStore_persistsStickyHasEverPlayedFlag() {
        val tempFile = File.createTempFile("ui_prefs_test_", ".json")
        tempFile.delete()
        try {
            val writer = HudPreferenceStore(tempFile)
            assertFalse(writer.readHasEverPlayed())
            writer.writeHasEverPlayedTrue()
            val reader = HudPreferenceStore(tempFile)
            assertTrue(reader.readHasEverPlayed())
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun viewModel_tripleLockBlocksResetAfterFirstSave() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefsFile = File(app.filesDir, "ui_prefs.json")
        prefsFile.delete()
        val dbName = "milestone17_savelock_test.db"
        app.deleteDatabase(dbName)
        val db = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        val store = ViewModelStore()
        try {
            val repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
            val factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
                    GameViewModel(app, repo) as T
            }
            val vm = ViewModelProvider.create(store, factory)[GameViewModel::class.java]
            idleUntil { vm.uiState.value.isInitialized && vm.uiState.value.isInitialSaveCheckComplete }
            assertFalse(vm.uiState.value.hasActiveSave)
            assertFalse(vm.uiState.value.hasEverPlayed)

            vm.confirmStartNewGame()
            idleUntil { vm.uiState.value.overlay == OverlayScreen.PLAYING && vm.uiState.value.hasActiveSave }
            assertTrue(vm.uiState.value.hasEverPlayed)
            assertTrue(HudPreferenceStore(app).readHasEverPlayed())

            // Modify saved money so we can prove subsequent reset calls cannot wipe it.
            val sentinelTaka = 98_765L
            runBlocking {
                val player = db.playerDao().getPlayer()!!
                db.playerDao().upsert(player.copy(moneyTaka = sentinelTaka))
            }

            vm.onNewGameClicked()
            assertFalse(vm.uiState.value.showNewGameConfirm)
            vm.confirmStartNewGame()
            shadowOf(Looper.getMainLooper()).idle()

            val persistedMoney = runBlocking { db.playerDao().getPlayer()?.moneyTaka }
            assertEquals(sentinelTaka, persistedMoney)
        } finally {
            store.clear()
            db.close()
            app.deleteDatabase(dbName)
            prefsFile.delete()
        }
    }
}
