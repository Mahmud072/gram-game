package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AppLanguage
import com.example.domain.formatNumberLocalized
import com.example.engine.input.TouchInputState
import com.example.ui.controls.CameraLookPad

/**
 * Transparent left-anchored Main Menu overlaid directly on top of the live 3D village.
 * Keeps ~65%+ of the viewport completely open so the orbiting rural scene remains the hero.
 */
@Composable
fun MainMenuOverlay(
    hasActiveSave: Boolean,
    language: AppLanguage,
    onContinue: () -> Unit,
    onNewGame: () -> Unit,
    onSettings: () -> Unit,
    onToggleLanguage: () -> Unit,
    onAbout: () -> Unit,
    modifier: Modifier = Modifier,
    isSafeMode: Boolean = false,
    unlockedZoneCount: Int = 1,
    totalZoneCount: Int = 4,
    streakDays: Int = 0,
    inputState: TouchInputState? = null,
    hasEverPlayed: Boolean = false,
    isInitialSaveCheckComplete: Boolean = true,
) {
    val isBengali = language == AppLanguage.BENGALI
    val colors = MaterialTheme.colorScheme
    val scrim = colors.background
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.0f to scrim.copy(alpha = 0.68f),
                        0.40f to scrim.copy(alpha = 0.34f),
                        0.72f to Color.Transparent,
                        1.0f to Color.Transparent,
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp, vertical = 14.dp),
    ) {
        if (inputState != null) {
            CameraLookPad(
                inputState = inputState,
                contentDescriptionText = stringResource(R.string.cd_camera_pad),
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Left frosted-glass Golden Bengal editorial menu panel
        Surface(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(308.dp)
                .testTag("menu_glass_panel"),
            shape = RoundedCornerShape(22.dp),
            color = colors.surface.copy(alpha = 0.66f),
            contentColor = colors.onSurface,
            border = BorderStroke(
                1.dp,
                Brush.verticalGradient(
                    listOf(
                        colors.tertiary.copy(alpha = 0.72f),
                        colors.primary.copy(alpha = 0.42f),
                    )
                ),
            ),
            shadowElevation = 10.dp,
        ) {
            Column(
                modifier = Modifier
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                colors.surfaceContainerHigh.copy(alpha = 0.76f),
                                colors.surface.copy(alpha = 0.62f),
                            )
                        )
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = colors.tertiaryContainer.copy(alpha = 0.88f),
                    contentColor = colors.onTertiaryContainer,
                    border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.68f)),
                    modifier = Modifier.testTag("menu_version_badge"),
                ) {
                    Text(
                        text = stringResource(R.string.menu_milestone_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onTertiaryContainer,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.app_title_bangla),
                    style = MaterialTheme.typography.displayLarge,
                    color = colors.onSurface,
                )
                Text(
                    text = if (isBengali) {
                        "Amar Gram · ${stringResource(R.string.app_subtitle)}"
                    } else {
                        "Amar Gram — ${stringResource(R.string.app_subtitle)}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = colors.primaryContainer.copy(alpha = 0.78f),
                        contentColor = colors.onPrimaryContainer,
                        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("menu_zones_chip"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Default.Map, contentDescription = null, tint = colors.primary, modifier = Modifier.size(14.dp))
                            Text(
                                text = stringResource(
                                    R.string.menu_zones_unlocked_chip,
                                    formatNumberLocalized(unlockedZoneCount, isBengali),
                                    formatNumberLocalized(totalZoneCount, isBengali),
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    if (streakDays > 0) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = colors.tertiaryContainer.copy(alpha = 0.80f),
                            contentColor = colors.onTertiaryContainer,
                            border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.50f)),
                            modifier = Modifier.testTag("menu_streak_chip"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Default.LocalFireDepartment, contentDescription = null, tint = colors.tertiary, modifier = Modifier.size(14.dp))
                                Text(
                                    text = stringResource(
                                        R.string.menu_streak_chip,
                                        formatNumberLocalized(streakDays, isBengali),
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onTertiaryContainer,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))

            val showContinue = hasActiveSave || hasEverPlayed
            val showNewGame = isInitialSaveCheckComplete && !hasActiveSave && !hasEverPlayed
            if (showContinue) {
                Button(
                    onClick = onContinue,
                    enabled = hasActiveSave,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("menu_continue_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.menu_continue),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else if (showNewGame) {
                Button(
                    onClick = onNewGame,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("menu_new_game_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.menu_new_game),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            MenuSecondaryButton(
                text = stringResource(R.string.menu_settings),
                icon = Icons.Default.Settings,
                testTag = "menu_settings_button",
                onClick = onSettings,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MenuSecondaryButton(
                    text = if (language == AppLanguage.BENGALI) {
                        stringResource(R.string.menu_lang_switch_en)
                    } else {
                        stringResource(R.string.menu_lang_switch_bn)
                    },
                    icon = Icons.Default.Language,
                    testTag = "menu_language_button",
                    onClick = onToggleLanguage,
                    modifier = Modifier.weight(1f),
                )
                MenuSecondaryButton(
                    text = stringResource(R.string.menu_about),
                    icon = Icons.Default.Info,
                    testTag = "menu_about_button",
                    onClick = onAbout,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        }

        // Subtle top-right Safe Mode pill (when active) & quick language toggle
        Row(
            modifier = Modifier.align(Alignment.TopEnd),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isSafeMode) {
                Surface(
                    onClick = onSettings,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("menu_safe_mode_pill"),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.92f),
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = stringResource(R.string.cd_safe_mode),
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.safety_safe_mode_badge),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            }
            Surface(
                onClick = onToggleLanguage,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("menu_top_language_pill"),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.68f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Language,
                        contentDescription = stringResource(R.string.cd_language),
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (language == AppLanguage.BENGALI) "বাংলা | EN" else "EN | বাংলা",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.align(Alignment.BottomEnd),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Text(
                text = stringResource(R.string.menu_controls_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun MenuSecondaryButton(
    text: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.64f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.60f)),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text = text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}
