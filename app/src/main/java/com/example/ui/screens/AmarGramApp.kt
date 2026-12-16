package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.AppLanguage
import com.example.data.db.WeatherType
import com.example.domain.BuildingIds
import com.example.domain.ItemIds
import com.example.domain.NpcIds
import com.example.domain.OverlayScreen
import com.example.engine.render.VillageSurfaceView
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.theme.AmarGramTheme
import com.example.viewmodel.GameViewModel
import kotlinx.coroutines.delay

@Composable
fun AmarGramApp(viewModel: GameViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isBengali = state.language == AppLanguage.BENGALI

    LaunchedEffect(state.toastCounter) {
        if (state.toast != null) {
            delay(2_200L)
            viewModel.clearToast()
        }
    }

    AmarGramTheme {
        ProvideAppLocale(language = state.language) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Single persistent live 3D Filament surface beneath every overlay
                VillageSurfaceView(
                    viewModel = viewModel,
                    isReady = state.isRendererReady,
                    rendererError = state.rendererError,
                )

                // Back button during active gameplay opens Pause instead of exiting abruptly
                if (state.overlay == OverlayScreen.PLAYING) {
                    BackHandler(onBack = viewModel::openPause)
                }

                when (state.overlay) {
                    OverlayScreen.MAIN_MENU -> MainMenuOverlay(
                        hasActiveSave = state.hasActiveSave,
                        language = state.language,
                        onContinue = viewModel::onContinueClicked,
                        onNewGame = viewModel::onNewGameClicked,
                        onSettings = viewModel::openSettings,
                        onToggleLanguage = viewModel::toggleLanguage,
                        onAbout = viewModel::openAbout,
                    )
                    OverlayScreen.PLAYING -> GameplayHudOverlay(
                        hud = state.hud,
                        moneyTaka = state.moneyTaka,
                        energyCondition = state.energyCondition,
                        cropPlots = state.cropPlots,
                        animals = state.animals,
                        buildings = state.buildings,
                        claimableMissionCount = state.claimableMissionCount,
                        language = state.language,
                        inputState = viewModel.inputState,
                        onOpenMissions = viewModel::openMissions,
                        onOpenInventory = viewModel::openInventory,
                        onOpenPlotDetails = viewModel::openPlotSheet,
                        onOpenPondDetails = viewModel::openPondGhat,
                        onOpenShelterDetails = viewModel::openAnimalShelter,
                        onTalkToNpc = viewModel::openNpcDialogue,
                        onPause = viewModel::openPause,
                        onSwitchCamera = viewModel::toggleCameraMode,
                        onCycleCameraDistance = viewModel::cycleThirdPersonDistance,
                        onToggleRun = viewModel::toggleRun,
                    )
                    OverlayScreen.PAUSED -> PauseOverlay(
                        currentWeather = state.hud.weather,
                        onResume = viewModel::resumeGame,
                        onSave = viewModel::manualSave,
                        onSettings = viewModel::openSettings,
                        onCycleWeather = viewModel::cycleWeatherForPreview,
                        onMainMenu = viewModel::returnToMainMenu,
                    )
                    OverlayScreen.SETTINGS -> SettingsOverlay(
                        settings = state.settings,
                        presentAudioCount = viewModel.audioManager.presentCueCount(),
                        onLanguageChange = viewModel::setLanguage,
                        onGraphicsChange = viewModel::setGraphicsQuality,
                        onCameraModeChange = viewModel::setCameraMode,
                        onSensitivityChange = viewModel::setControlSensitivity,
                        onMusicVolumeChange = viewModel::setMusicVolume,
                        onSfxVolumeChange = viewModel::setSfxVolume,
                        onSfxVolumeChangeFinished = viewModel::previewSfxVolume,
                        onClose = viewModel::closeSecondaryOverlay,
                    )
                    OverlayScreen.ABOUT -> AboutOverlay(
                        onClose = viewModel::closeSecondaryOverlay,
                    )
                    OverlayScreen.INTERACT -> {
                        val zone = state.activeInteractable
                        if (zone != null) {
                            InteractSheetOverlay(
                                zone = zone,
                                moneyTaka = state.moneyTaka,
                                energyCondition = state.energyCondition,
                                language = state.language,
                                mainHouse = state.buildingById(BuildingIds.MAIN_HOUSE),
                                ownedQuantity = state::ownedQuantity,
                                onUpgradeMainHouse = { viewModel.upgradeOrBuildBuilding(BuildingIds.MAIN_HOUSE) },
                                onTalkToTeaKeeper = { viewModel.openNpcDialogue(NpcIds.KARIM_TEA) },
                                onRestUntilMorning = viewModel::restAtHomeUntilMorning,
                                onBuyTea = viewModel::buyTeaAtStall,
                                onClose = viewModel::resumeGame,
                            )
                        }
                    }
                    OverlayScreen.FARM_PLOT -> {
                        val plot = state.selectedPlotId?.let { id ->
                            state.cropPlots.firstOrNull { it.plotId == id }
                        }
                        if (plot != null) {
                            FarmPlotOverlay(
                                plot = plot,
                                energyCondition = state.energyCondition,
                                isRaining = state.hud.weather == WeatherType.RAINY,
                                hasSteelHoe = state.hasSteelHoe,
                                hasLargeWateringCan = state.hasLargeWateringCan,
                                ownedQuantity = state::ownedQuantity,
                                language = state.language,
                                onTill = { viewModel.tillPlot(plot.plotId) },
                                onPlant = { crop -> viewModel.plantCrop(plot.plotId, crop) },
                                onWater = { viewModel.waterPlot(plot.plotId) },
                                onFertilize = { viewModel.fertilizePlot(plot.plotId) },
                                onHarvest = { viewModel.harvestPlot(plot.plotId) },
                                onUproot = { viewModel.uprootPlot(plot.plotId) },
                                onClose = viewModel::resumeGame,
                            )
                        }
                    }
                    OverlayScreen.INVENTORY -> InventoryOverlay(
                        inventory = state.inventory,
                        moneyTaka = state.moneyTaka,
                        language = state.language,
                        onClose = viewModel::resumeGame,
                    )
                    OverlayScreen.MARKET -> MarketOverlay(
                        moneyTaka = state.moneyTaka,
                        inventory = state.inventory,
                        transactions = state.recentTransactions,
                        language = state.language,
                        onBuy = viewModel::buyMarketItem,
                        onSell = viewModel::sellInventoryItem,
                        onTalkToShopkeeper = { viewModel.openNpcDialogue(NpcIds.RAHIM_BAZAR) },
                        onClose = viewModel::resumeGame,
                    )
                    OverlayScreen.POND_GHAT -> PondGhatOverlay(
                        fishBatch = state.pondFishBatch,
                        nowGameMinute = state.hud.totalElapsedGameMinutes,
                        moneyTaka = state.moneyTaka,
                        energyCondition = state.energyCondition,
                        ownedFishFeed = state.ownedQuantity(ItemIds.FEED_FISH),
                        language = state.language,
                        onStockFingerlings = viewModel::stockPondFingerlings,
                        onFeedFish = viewModel::feedPondFish,
                        onCatchFish = viewModel::catchPondFish,
                        onClose = viewModel::resumeGame,
                    )
                    OverlayScreen.ANIMAL_SHELTER -> {
                        val building = state.selectedShelterBuildingId?.let(state::buildingById)
                        if (building != null) {
                            AnimalShelterOverlay(
                                building = building,
                                animals = state.animalsInZone(building.buildingId),
                                nowGameMinute = state.hud.totalElapsedGameMinutes,
                                moneyTaka = state.moneyTaka,
                                energyCondition = state.energyCondition,
                                ownedQuantity = state::ownedQuantity,
                                language = state.language,
                                onBuyAnimal = viewModel::buyAnimal,
                                onFeedAnimal = viewModel::feedAnimal,
                                onFeedAll = { viewModel.feedAllAnimals(building.buildingId) },
                                onCollectAnimal = viewModel::collectAnimal,
                                onCollectAll = { viewModel.collectAllAnimals(building.buildingId) },
                                onUpgradeOrBuild = { viewModel.upgradeOrBuildBuilding(building.buildingId) },
                                onClose = viewModel::resumeGame,
                            )
                        }
                    }
                    OverlayScreen.MISSIONS -> MissionsOverlay(
                        missions = state.missions,
                        moneyTaka = state.moneyTaka,
                        language = state.language,
                        onClaimMission = viewModel::claimMission,
                        onClose = viewModel::resumeGame,
                    )
                    OverlayScreen.NPC_DIALOGUE -> {
                        val activeNpcId = state.activeNpcId
                        if (activeNpcId != null) {
                            NpcDialogueOverlay(
                                npcId = activeNpcId,
                                topic = state.npcDialogueTopic,
                                lineIndex = state.npcDialogueIndex,
                                context = buildNpcDialogueContext(state),
                                moneyTaka = state.moneyTaka,
                                energyCondition = state.energyCondition,
                                language = state.language,
                                onSelectTopic = viewModel::selectNpcDialogueTopic,
                                onNextLine = viewModel::nextNpcDialogueLine,
                                onBuyTea = viewModel::buyTeaAtStall,
                                onOpenMarket = viewModel::openMarketFromDialogue,
                                onClose = viewModel::resumeGame,
                            )
                        }
                    }
                }

                if (state.showNewGameConfirm) {
                    ConfirmNewGameDialog(
                        onConfirm = viewModel::confirmStartNewGame,
                        onDismiss = viewModel::dismissNewGameConfirm,
                    )
                }

                // Non-intrusive top-center status toast positioned below the top HUD pill during gameplay
                val toastTopPadding = if (state.overlay == OverlayScreen.PLAYING) 66.dp else 10.dp
                AnimatedVisibility(
                    visible = state.toast != null,
                    enter = fadeIn() + slideInVertically { -it },
                    exit = fadeOut() + slideOutVertically { -it },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(top = toastTopPadding),
                ) {
                    state.toast?.let { toast ->
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)),
                        ) {
                            Text(
                                text = formatToastMessage(toast, isBengali),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
