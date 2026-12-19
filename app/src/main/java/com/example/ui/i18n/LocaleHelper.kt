package com.example.ui.i18n

import android.content.res.Configuration
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSavedStateRegistryOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.example.data.db.AppLanguage
import java.util.Locale

/**
 * Provides both updated LocalContext and LocalConfiguration via CompositionLocalProvider so
 * toggling between Bengali (bn) and English (en) updates all stringResource() calls immediately
 * without recreating MainActivity or interrupting the live Filament 3D rendering surface.
 *
 * Because createConfigurationContext() returns a detached Context that does not wrap the hosting
 * ComponentActivity, all Activity-backed AndroidX owners are captured beforehand and explicitly
 * forwarded into the nested CompositionLocalProvider so rememberLauncherForActivityResult,
 * BackHandler, Lifecycle, ViewModelStore, and SavedState callers always resolve the real Activity.
 */
@Composable
fun ProvideAppLocale(
    language: AppLanguage,
    content: @Composable () -> Unit,
) {
    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val activityResultRegistryOwner = LocalActivityResultRegistryOwner.current
    val onBackPressedDispatcherOwner = LocalOnBackPressedDispatcherOwner.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val viewModelStoreOwner = LocalViewModelStoreOwner.current
    val savedStateRegistryOwner = LocalSavedStateRegistryOwner.current

    val (localizedConfig, localizedContext) = remember(baseContext, baseConfig, language) {
        val locale = Locale.forLanguageTag(language.code)
        val config = Configuration(baseConfig).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        config to baseContext.createConfigurationContext(config)
    }

    val providers = remember(
        localizedConfig,
        localizedContext,
        activityResultRegistryOwner,
        onBackPressedDispatcherOwner,
        lifecycleOwner,
        viewModelStoreOwner,
        savedStateRegistryOwner,
    ) {
        buildList<ProvidedValue<*>>(7) {
            add(LocalConfiguration provides localizedConfig)
            add(LocalContext provides localizedContext)
            activityResultRegistryOwner?.let { add(LocalActivityResultRegistryOwner provides it) }
            onBackPressedDispatcherOwner?.let { add(LocalOnBackPressedDispatcherOwner provides it) }
            add(LocalLifecycleOwner provides lifecycleOwner)
            viewModelStoreOwner?.let { add(LocalViewModelStoreOwner provides it) }
            add(LocalSavedStateRegistryOwner provides savedStateRegistryOwner)
        }.toTypedArray()
    }

    CompositionLocalProvider(
        values = providers,
        content = content,
    )
}
