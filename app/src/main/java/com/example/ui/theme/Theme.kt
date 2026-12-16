package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val AmarGramHudColorScheme = darkColorScheme(
    primary = PaddyGreen,
    onPrimary = RiceCream,
    primaryContainer = MossCanopy,
    onPrimaryContainer = TenderShoot,
    secondary = TerracottaBrick,
    onSecondary = BrickCream,
    secondaryContainer = ClayShadow,
    onSecondaryContainer = WarmClayTint,
    tertiary = HarvestGold,
    onTertiary = DeepSeedInk,
    tertiaryContainer = GoldenHusk,
    onTertiaryContainer = SunlitStraw,
    background = CharcoalBamboo,
    onBackground = WarmParchment,
    surface = CharcoalBamboo,
    onSurface = WarmParchment,
    surfaceVariant = BarkSlate,
    onSurfaceVariant = MutedReed,
    surfaceContainerHigh = DuskEarth,
    surfaceContainerHighest = BarkSlate,
    outline = WeatheredBamboo,
    outlineVariant = WeatheredBamboo.copy(alpha = 0.45f),
    error = LateriteCrimson,
    onError = CrimsonInk,
)

@Composable
fun AmarGramTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AmarGramHudColorScheme,
        typography = AmarGramTypography,
        content = content,
    )
}
