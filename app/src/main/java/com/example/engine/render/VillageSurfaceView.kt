package com.example.engine.render

import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.viewmodel.EngineCommand
import com.example.viewmodel.GameViewModel

/**
 * Persistent full-screen native SurfaceView bound to [FilamentVillageEngine].
 * Stays mounted underneath all Compose overlays so transitioning between the Main Menu,
 * Pause menu, Settings, and gameplay never destroys the OpenGL ES 3.0 / Filament context.
 */
@Composable
fun VillageSurfaceView(
    viewModel: GameViewModel,
    isReady: Boolean,
    rendererError: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val villageEngine = remember(viewModel) {
        FilamentVillageEngine(
            context = context,
            input = viewModel.inputState,
            audioManager = viewModel.audioManager,
            onReady = viewModel::onRendererReady,
            onError = viewModel::onRendererError,
            onHudUpdated = viewModel::onHudSnapshot,
            onInteractTriggered = viewModel::onInteractTriggered,
        )
    }

    DisposableEffect(lifecycleOwner, villageEngine, viewModel) {
        viewModel.bindEngine(
            onCommand = { cmd ->
                when (cmd) {
                    is EngineCommand.LoadSnapshot -> villageEngine.applyLoadedSave(cmd.snapshot, cmd.enterGameplay)
                    EngineCommand.EnterMenuOrbit -> villageEngine.setMenuMode()
                    is EngineCommand.SetPaused -> villageEngine.setPaused(cmd.paused)
                    is EngineCommand.ApplyGraphics -> villageEngine.applyGraphicsQuality(cmd.quality)
                    is EngineCommand.SetCameraMode -> villageEngine.setCameraMode(cmd.mode, cmd.animate)
                    is EngineCommand.SetThirdPersonDistance -> villageEngine.setThirdPersonDistance(cmd.distance)
                    EngineCommand.RestUntilMorning -> villageEngine.restUntilMorning()
                    EngineCommand.CycleWeather -> villageEngine.cycleWeather()
                    is EngineCommand.SyncCropPlots -> villageEngine.updateCropPlots(cmd.plots)
                    is EngineCommand.SyncBuildings -> villageEngine.updateBuildings(cmd.buildings)
                    is EngineCommand.SyncAnimals -> villageEngine.updateAnimals(cmd.animals)
                    EngineCommand.PlayInteractAnim -> villageEngine.playInteractAnimation()
                    is EngineCommand.SetActiveTalkNpc -> villageEngine.setActiveTalkNpc(cmd.npcId)
                }
            },
            capturePayload = { villageEngine.captureSavePayload() },
            hasDirty = { villageEngine.hasDirtyState() },
            markSaved = { villageEngine.markSaved() },
        )

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> villageEngine.onResume()
                Lifecycle.Event.ON_PAUSE -> villageEngine.onPause()
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            villageEngine.onResume()
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.unbindEngine()
            villageEngine.destroy()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (rendererError == null) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("village_3d_surface"),
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        keepScreenOn = true
                        villageEngine.attach(this)
                    }
                },
            )
            if (!isReady) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = stringResource(R.string.loading_village),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 420.dp)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = stringResource(R.string.cd_error),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = stringResource(R.string.renderer_error_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = rendererError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
