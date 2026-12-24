package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.domain.CameraShowcasePhase
import com.example.domain.CameraShowcaseRequest
import com.example.domain.CameraShowcaseSnapshot
import com.example.domain.ShowcasePose
import com.example.ui.screens.CameraShowcaseBanner
import com.example.ui.theme.AmarGramTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone21Step3ShowcaseWiringTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun showcaseBannerDisplaysAndSkipButtonInvokesCallback() {
        var skipped = false
        val snap = CameraShowcaseSnapshot(
            phase = CameraShowcasePhase.HOLDING_SPOTLIGHT,
            request = CameraShowcaseRequest(
                showcaseId = "sector_union_ganj",
                targetX = 98f,
                targetY = 2f,
                targetZ = -25f,
                titleResKey = "sector_union_ganj",
                subtitleResKey = "showcase_sub_sector",
            ),
            pose = ShowcasePose(98f, 9f, -10f, 98f, 2f, -25f),
            isInputLocked = true,
            progress01 = 0.55f,
        )

        composeRule.setContent {
            AmarGramTheme {
                CameraShowcaseBanner(
                    showcase = snap,
                    onSkip = { skipped = true },
                )
            }
        }

        composeRule.onNodeWithTag("camera_showcase_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("camera_showcase_skip_button").assertIsDisplayed().performClick()
        assertTrue(skipped)
    }
}
