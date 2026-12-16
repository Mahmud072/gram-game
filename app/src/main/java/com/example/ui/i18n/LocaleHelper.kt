package com.example.ui.i18n

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.example.data.db.AppLanguage
import java.util.Locale

/**
 * Provides both updated LocalContext and LocalConfiguration via CompositionLocalProvider so
 * toggling between Bengali (bn) and English (en) updates all stringResource() calls immediately
 * without recreating MainActivity or interrupting the live Filament 3D rendering surface.
 */
@Composable
fun ProvideAppLocale(
    language: AppLanguage,
    content: @Composable () -> Unit,
) {
    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val (localizedConfig, localizedContext) = remember(baseContext, baseConfig, language) {
        val locale = Locale.forLanguageTag(language.code)
        val config = Configuration(baseConfig).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        config to baseContext.createConfigurationContext(config)
    }
    CompositionLocalProvider(
        LocalConfiguration provides localizedConfig,
        LocalContext provides localizedContext,
        content = content,
    )
}
