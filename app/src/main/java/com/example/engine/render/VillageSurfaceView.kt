package com.example.engine.render

import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.viewmodel.EngineCommand
import com.example.viewmodel.GameViewModel

/**
 * Persistent full-screen native SurfaceView bound to [FilamentVillageEngine].
 * Hosted outside localized configuration wrappers so the [SurfaceView] always receives
 * the genuine Activity context; loading and error overlays are rendered above it in Compose.
 */
@Composable
fun VillageSurfaceView(
    viewModel: GameViewModel,
    retryNonce: Int,
    rendererError: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val villageEngine = remember(viewModel, lifecycleOwner, retryNonce) {
        FilamentVillageEngine(
            context = context,
            input = viewModel.inputState,
            audioManager = viewModel.audioManager,
            onLoadProgress = viewModel::onRendererLoadProgress,
            onReady = viewModel::onRendererReady,
            onError = viewModel::onRendererError,
            onHudUpdated = viewModel::onHudSnapshot,
            onInteractTriggered = viewModel::onInteractTriggered,
            onCustomCharacterLoadFailed = viewModel::onCustomCharacterLoadFailed,
            initialSafeMode = viewModel.uiState.value.isSafeMode,
            startupGuard = viewModel.startupGuard,
            onStartupHealthy = viewModel::onRendererStartupHealthy,
            onLiveFishingChanged = viewModel::onLiveFishingHudChanged,
            onLiveFishingEvent = viewModel::onLiveFishingEvent,
            onBikePoseSaved = viewModel::onBikePosePersisted,
            onBikeHeadlightChanged = viewModel::onBikeHeadlightChanged,
            onBikeDismountRejected = viewModel::onBikeDismountRejected,
            onBikeRideStateChanged = viewModel::onBikeRideStateChanged,
            onBikeRecallResult = viewModel::onBikeRecallResult,
            onWorkerTaskCompleted = viewModel::onWorkerTaskCompleted,
            onWorkerStatusesUpdated = viewModel::onWorkerStatusesUpdated,
            onShowcaseStateChanged = viewModel::onShowcaseStateChanged,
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
                    is EngineCommand.SetSafeMode -> villageEngine.setSafeMode(cmd.enabled)
                    is EngineCommand.SetCameraMode -> villageEngine.setCameraMode(cmd.mode, cmd.animate)
                    is EngineCommand.SetThirdPersonDistance -> villageEngine.setThirdPersonDistance(cmd.distance)
                    EngineCommand.RestUntilMorning -> villageEngine.restUntilMorning()
                    EngineCommand.CycleWeather -> villageEngine.cycleWeather()
                    is EngineCommand.SyncCropPlots -> villageEngine.updateCropPlots(cmd.plots)
                    is EngineCommand.SyncBuildings -> villageEngine.updateBuildings(cmd.buildings)
                    is EngineCommand.SyncUnlockedZones -> villageEngine.updateUnlockedZones(cmd.unlockedZoneIds)
                    is EngineCommand.SyncAnimals -> villageEngine.updateAnimals(cmd.animals)
                    EngineCommand.PlayInteractAnim -> villageEngine.playInteractAnimation()
                    is EngineCommand.SetActiveTalkNpc -> villageEngine.setActiveTalkNpc(cmd.npcId)
                    is EngineCommand.SpawnFxBurst -> villageEngine.spawnFxBurst(cmd.type, cmd.x, cmd.y, cmd.z)
                    is EngineCommand.SetBoating -> villageEngine.setBoating(cmd.boating, cmd.canal)
                    is EngineCommand.SitOnBench -> villageEngine.sitOnBench(cmd.benchId)
                    EngineCommand.StandFromBench -> villageEngine.standFromBench()
                    is EngineCommand.SetPhotoMode -> villageEngine.setPhotoMode(cmd.active, cmd.frozen)
                    is EngineCommand.AdjustPhotoZoom -> villageEngine.adjustPhotoZoom(cmd.deltaMeters)
                    is EngineCommand.ReloadCharacterSlot -> villageEngine.reloadCharacterSlot(cmd.slotId)
                    is EngineCommand.UpdateCharacterAlignment -> villageEngine.updateCharacterAlignment(
                        cmd.slotId,
                        cmd.yawOffsetDeg,
                        cmd.heightMultiplier,
                    )
                    is EngineCommand.SelectTool -> villageEngine.selectTool(cmd.toolId)
                    is EngineCommand.PlayActionAnim -> villageEngine.playActionAnimation(
                        cmd.anim,
                        cmd.durationSec,
                        cmd.targetX,
                        cmd.targetZ,
                    )
                    is EngineCommand.UpdateSubCellReticle -> villageEngine.updateSubCellReticle(cmd.target, cmd.status)
                    EngineCommand.StartLiveFishing -> {
                        if (!villageEngine.startLiveFishing()) {
                            viewModel.onLiveFishingStartRejected()
                        }
                    }
                    is EngineCommand.SetFishingButtonHeld -> villageEngine.setFishingButtonHeld(cmd.held)
                    EngineCommand.ApproveFishingCast -> villageEngine.approveFishingCast()
                    EngineCommand.RejectFishingCast -> villageEngine.rejectFishingCast()
                    EngineCommand.CancelLiveFishing -> villageEngine.cancelLiveFishing()
                    is EngineCommand.SyncBikeState -> villageEngine.syncBikeState(cmd.bike)
                    is EngineCommand.SetBikeSteeringMode -> villageEngine.setBikeSteeringMode(cmd.mode)
                    EngineCommand.MountBike -> villageEngine.mountBike()
                    EngineCommand.DismountBike -> villageEngine.dismountBike()
                    EngineCommand.HonkBikeHorn -> villageEngine.honkBikeHorn()
                    EngineCommand.ToggleBikeHeadlight -> villageEngine.toggleBikeHeadlight()
                    is EngineCommand.SetBikeColor -> villageEngine.setBikeColor(cmd.colorId)
                    is EngineCommand.SetBikeFuel -> villageEngine.setBikeFuel(cmd.fuelPercent)
                    EngineCommand.RecallBike -> villageEngine.recallBikeNearPlayer()
                    is EngineCommand.TriggerFlockFeed -> villageEngine.triggerFlockFeed(cmd.zoneId, cmd.x, cmd.z)
                    is EngineCommand.TriggerFishFeed -> villageEngine.triggerFishFeed(cmd.x, cmd.z)
                    is EngineCommand.ShowHeldProp -> villageEngine.showHeldProp(cmd.propKey, cmd.durationSec)
                    is EngineCommand.SyncPetType -> villageEngine.syncPetType(cmd.petType)
                    EngineCommand.TriggerPetExcited -> villageEngine.triggerPetExcited()
                    is EngineCommand.SyncWorkers -> villageEngine.updateWorkers(cmd.entries, cmd.targets)
                    is EngineCommand.LocateWorker -> villageEngine.locateWorker(cmd.workerId)
                    is EngineCommand.StartCameraShowcase -> villageEngine.startCameraShowcase(cmd.request)
                    EngineCommand.SkipCameraShowcase -> villageEngine.skipCameraShowcase()
                    is EngineCommand.SyncWorldManifestation -> villageEngine.updateWorldManifestation(
                        cmd.sprinklerTier,
                        cmd.solarTier,
                        cmd.placedFurnitureIds,
                    )
                }
            },
            capturePayload = { villageEngine.captureSavePayload() },
            hasDirty = { villageEngine.hasDirtyState() },
            markSaved = { villageEngine.markSaved() },
            capturePhoto = { filter, showWatermark, watermarkText, onComplete ->
                villageEngine.capturePhoto(filter, showWatermark, watermarkText, onComplete)
            },
        )

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> villageEngine.onResume()
                Lifecycle.Event.ON_PAUSE -> villageEngine.onPause()
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                else -> Unit
            }
        }
        // Lifecycle.addObserver automatically replays up to the current state (including ON_RESUME).
        lifecycleOwner.lifecycle.addObserver(observer)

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
            key(retryNonce) {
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
            }
        }
    }
}
