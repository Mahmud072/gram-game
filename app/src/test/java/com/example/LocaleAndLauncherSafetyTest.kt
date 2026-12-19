package com.example

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSavedStateRegistryOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import com.example.data.db.AppLanguage
import com.example.data.db.GameSettingsEntity
import com.example.domain.CharacterSlotCatalog
import com.example.domain.PhotoModeState
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.screens.CustomCharacterSettingsCard
import com.example.ui.screens.PhotoModeOverlay
import com.example.ui.screens.SettingsOverlay
import com.example.ui.theme.AmarGramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocaleAndLauncherSafetyTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun provideAppLocalePreservesAllActivityOwnersInBengaliAndEnglish() {
        val activeLanguage = mutableStateOf(AppLanguage.BENGALI)

        var outerActivityOwner: ActivityResultRegistryOwner? = null
        var outerBackOwner: OnBackPressedDispatcherOwner? = null
        var outerLifecycleOwner: LifecycleOwner? = null
        var outerViewModelOwner: ViewModelStoreOwner? = null
        var outerSavedStateOwner: SavedStateRegistryOwner? = null

        var innerActivityOwner: ActivityResultRegistryOwner? = null
        var innerBackOwner: OnBackPressedDispatcherOwner? = null
        var innerLifecycleOwner: LifecycleOwner? = null
        var innerViewModelOwner: ViewModelStoreOwner? = null
        var innerSavedStateOwner: SavedStateRegistryOwner? = null
        var innerLanguageTag: String? = null

        composeRule.setContent {
            AmarGramTheme {
                outerActivityOwner = LocalActivityResultRegistryOwner.current
                outerBackOwner = LocalOnBackPressedDispatcherOwner.current
                outerLifecycleOwner = LocalLifecycleOwner.current
                outerViewModelOwner = LocalViewModelStoreOwner.current
                outerSavedStateOwner = LocalSavedStateRegistryOwner.current

                ProvideAppLocale(language = activeLanguage.value) {
                    innerActivityOwner = LocalActivityResultRegistryOwner.current
                    innerBackOwner = LocalOnBackPressedDispatcherOwner.current
                    innerLifecycleOwner = LocalLifecycleOwner.current
                    innerViewModelOwner = LocalViewModelStoreOwner.current
                    innerSavedStateOwner = LocalSavedStateRegistryOwner.current
                    innerLanguageTag = LocalConfiguration.current.locales[0].language
                }
            }
        }

        composeRule.waitForIdle()
        assertNotNull(outerActivityOwner)
        assertSame(outerActivityOwner, innerActivityOwner)
        assertSame(outerBackOwner, innerBackOwner)
        assertSame(outerLifecycleOwner, innerLifecycleOwner)
        assertSame(outerViewModelOwner, innerViewModelOwner)
        assertSame(outerSavedStateOwner, innerSavedStateOwner)
        assertEquals(AppLanguage.BENGALI.code, innerLanguageTag)

        composeRule.runOnIdle { activeLanguage.value = AppLanguage.ENGLISH }
        composeRule.waitForIdle()
        assertSame(outerActivityOwner, innerActivityOwner)
        assertSame(outerBackOwner, innerBackOwner)
        assertSame(outerLifecycleOwner, innerLifecycleOwner)
        assertSame(outerViewModelOwner, innerViewModelOwner)
        assertSame(outerSavedStateOwner, innerSavedStateOwner)
        assertEquals(AppLanguage.ENGLISH.code, innerLanguageTag)
    }

    @Test
    fun settingsOverlayWithCustomCharacterCardMountsWithoutCrashInBothLanguages() {
        val activeLanguage = mutableStateOf(AppLanguage.BENGALI)

        composeRule.setContent {
            AmarGramTheme {
                ProvideAppLocale(language = activeLanguage.value) {
                    SettingsOverlay(
                        settings = GameSettingsEntity(languageCode = activeLanguage.value.code),
                        presentAudioCount = 28,
                        onLanguageChange = {},
                        onGraphicsChange = {},
                        onCameraModeChange = {},
                        onSensitivityChange = {},
                        onMusicVolumeChange = {},
                        onSfxVolumeChange = {},
                        onClose = {},
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_custom_characters_section").assertExists()

        composeRule.runOnIdle { activeLanguage.value = AppLanguage.ENGLISH }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_custom_characters_section").assertExists()
    }

    @Test
    fun photoModeOverlayMountsWithoutCrashInBothLanguages() {
        val activeLanguage = mutableStateOf(AppLanguage.BENGALI)

        composeRule.setContent {
            AmarGramTheme {
                ProvideAppLocale(language = activeLanguage.value) {
                    PhotoModeOverlay(
                        state = PhotoModeState(),
                        onLookDelta = { _, _ -> },
                        onZoomDelta = {},
                        onSelectFilter = {},
                        onToggleGrid = {},
                        onToggleFreeze = {},
                        onToggleWatermark = {},
                        onCapture = { _, _ -> },
                        onSaveToSafUri = { _, _ -> },
                        onClose = {},
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("photo_mode_overlay").assertIsDisplayed()

        composeRule.runOnIdle { activeLanguage.value = AppLanguage.ENGLISH }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("photo_mode_overlay").assertIsDisplayed()
    }

    @Test
    fun pickerAndSafLaunchFailuresAreContainedGracefully() {
        val throwingRegistryOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry =
                object : ActivityResultRegistry() {
                    override fun <I, O> onLaunch(
                        requestCode: Int,
                        contract: ActivityResultContract<I, O>,
                        input: I,
                        options: ActivityOptionsCompat?,
                    ) {
                        throw ActivityNotFoundException("No document picker available")
                    }
                }
        }

        val showPhoto = mutableStateOf(false)
        var pickerFailureCalled = false
        var safFallbackCalled = false
        var safReturnedUri: Uri? = Uri.parse("content://sentinel")
        val sampleBytes = byteArrayOf(1, 2, 3)

        composeRule.setContent {
            AmarGramTheme {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides throwingRegistryOwner) {
                    ProvideAppLocale(language = AppLanguage.BENGALI) {
                        if (!showPhoto.value) {
                            CustomCharacterSettingsCard(
                                overrides = emptyMap(),
                                importingSlotId = null,
                                isBengali = true,
                                onImportModel = { _, _ -> },
                                onRotateModel = {},
                                onAdjustHeight = { _, _ -> },
                                onResetModel = {},
                                onLaunchFailed = { pickerFailureCalled = true },
                            )
                        } else {
                            PhotoModeOverlay(
                                state = PhotoModeState(),
                                onLookDelta = { _, _ -> },
                                onZoomDelta = {},
                                onSelectFilter = {},
                                onToggleGrid = {},
                                onToggleFreeze = {},
                                onToggleWatermark = {},
                                onCapture = { _, onNeedsSafSave ->
                                    onNeedsSafSave(sampleBytes, "amar_gram_test.png")
                                },
                                onSaveToSafUri = { uri, bytes ->
                                    safFallbackCalled = bytes.contentEquals(sampleBytes)
                                    safReturnedUri = uri
                                },
                                onClose = {},
                            )
                        }
                    }
                }
            }
        }

        val firstSlotId = CharacterSlotCatalog.allSlots.first().slotId
        composeRule.onNodeWithTag("custom_char_pick_$firstSlotId").performClick()
        composeRule.waitForIdle()
        assertTrue("Expected onLaunchFailed callback when document picker throws", pickerFailureCalled)

        composeRule.runOnIdle { showPhoto.value = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("photo_shutter_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue("Expected onSaveToSafUri fallback when SAF CreateDocument throws", safFallbackCalled)
        assertNull(safReturnedUri)
    }
}
