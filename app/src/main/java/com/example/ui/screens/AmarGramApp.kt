package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.db.AppLanguage
import com.example.data.db.WeatherType
import com.example.domain.BuildingIds
import com.example.domain.DayPeriod
import com.example.domain.FishingMiniGameEngine
import com.example.domain.HapticKind
import com.example.domain.ItemIds
import com.example.domain.NpcIds
import com.example.domain.OverlayScreen
import com.example.domain.RoomId
import com.example.domain.SceneLoadStage
import com.example.domain.formatNumberLocalized
import com.example.engine.render.VillageSurfaceView
import com.example.ui.controls.CameraLookPad
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.theme.AmarGramTheme
import com.example.viewmodel.GameViewModel
import kotlinx.coroutines.delay

@Composable
fun AmarGramApp(viewModel: GameViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isBengali = state.language == AppLanguage.BENGALI

    val haptic = LocalHapticFeedback.current
    LaunchedEffect(state.toastCounter) {
        if (state.toast != null) {
            delay(2_200L)
            viewModel.clearToast()
        }
    }
    LaunchedEffect(state.hapticSignal?.id) {
        val signal = state.hapticSignal ?: return@LaunchedEffect
        if (state.settings.hapticsEnabled) {
            val feedbackType = when (signal.kind) {
                HapticKind.REWARD -> HapticFeedbackType.LongPress
                HapticKind.LIGHT, HapticKind.CONFIRM -> HapticFeedbackType.TextHandleMove
            }
            haptic.performHapticFeedback(feedbackType)
        }
        viewModel.consumeHaptic()
    }

    AmarGramTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            // Single persistent live 3D Filament surface mounted outside ProvideAppLocale so
            // SurfaceView always receives the genuine Activity context rather than a ContextWrapper.
            // Blocked until the user chooses Safe Mode or Normal Mode when the recovery gate is active.
            if (!state.requiresRecoveryGate) {
                VillageSurfaceView(
                    viewModel = viewModel,
                    retryNonce = state.rendererRetryNonce,
                    rendererError = state.rendererError,
                )
            }

            val baseActivityContext = LocalContext.current
            ProvideAppLocale(language = state.language) {
                val clipboardLabel = stringResource(R.string.safety_clipboard_label)
                val copyReport: (String?) -> Unit = { report ->
                    if (!report.isNullOrBlank() && copyCrashReportToClipboard(baseActivityContext, clipboardLabel, report)) {
                        viewModel.onCrashReportCopied()
                    }
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    val startupError = state.startupError
                    val rendererError = state.rendererError
                    when {
                        state.requiresRecoveryGate -> StartupRecoveryGateOverlay(
                            crashReport = state.lastCrashReport,
                            failureCount = state.consecutiveStartupFailures,
                            isBengali = isBengali,
                            onCopyReport = { copyReport(state.lastCrashReport) },
                            onOpenSafeMode = { viewModel.launchFromRecoveryGate(safeMode = true) },
                            onTryNormalMode = { viewModel.launchFromRecoveryGate(safeMode = false) },
                        )
                        startupError != null -> FullScreenStartupErrorOverlay(
                            title = stringResource(R.string.startup_error_title),
                            primaryMessage = stringResource(R.string.startup_error_save_safe),
                            secondaryDetail = startupError,
                            overlayTestTag = "startup_error_overlay",
                            retryTestTag = "startup_error_retry_button",
                            onRetry = viewModel::retryStartupInitialization,
                            copyTestTag = "startup_error_copy_report_button",
                            onCopyReport = { copyReport(state.lastCrashReport ?: startupError) },
                        )
                        rendererError != null -> FullScreenStartupErrorOverlay(
                            title = stringResource(R.string.renderer_error_title),
                            primaryMessage = if (state.rendererUnsupportedGles) {
                                stringResource(R.string.renderer_error_gles3)
                            } else {
                                stringResource(R.string.renderer_error_hint)
                            },
                            secondaryDetail = if (state.rendererUnsupportedGles) {
                                stringResource(R.string.renderer_error_hint)
                            } else {
                                rendererError
                            },
                            overlayTestTag = "renderer_error_overlay",
                            retryTestTag = "renderer_error_retry_button",
                            onRetry = viewModel::retryRenderer,
                            safeModeTestTag = "renderer_error_safe_mode_button",
                            onTrySafeMode = if (!state.rendererUnsupportedGles && !state.isSafeMode) {
                                viewModel::retryRendererInSafeMode
                            } else {
                                null
                            },
                            copyTestTag = "renderer_error_copy_report_button",
                            onCopyReport = { copyReport(state.lastCrashReport ?: rendererError) },
                        )
                        !state.isRendererReady -> VillageLoadingOverlay(
                            progress = state.rendererLoadProgress,
                            stage = state.rendererLoadStage,
                            isBengali = isBengali,
                            isSafeMode = state.isSafeMode,
                        )
                        else -> {
                            // Back button during active gameplay opens Pause instead of exiting abruptly
                            if (state.overlay == OverlayScreen.PLAYING &&
                                !state.isExpandedMapOpen &&
                                !state.isSmartphoneOpen &&
                                !state.isExpansionHubOpen &&
                                state.interiorRoom.currentRoom == RoomId.OUTSIDE &&
                                state.liveFishing == null &&
                                !state.hud.isRidingBike
                            ) {
                                BackHandler(onBack = viewModel::openPause)
                            }

                if (state.overlay.isGameplayDrawer) {
                    CameraLookPad(
                        inputState = viewModel.inputState,
                        contentDescriptionText = stringResource(R.string.cd_camera_pad),
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                when (state.overlay) {
                    OverlayScreen.MAIN_MENU -> MainMenuOverlay(
                        hasActiveSave = state.hasActiveSave,
                        hasEverPlayed = state.hasEverPlayed,
                        isInitialSaveCheckComplete = state.isInitialSaveCheckComplete,
                        language = state.language,
                        isSafeMode = state.isSafeMode,
                        unlockedZoneCount = (1 + state.zoneUnlocks.values.count { it.isUnlocked }).coerceIn(1, 4),
                        totalZoneCount = 4,
                        streakDays = state.streakState.currentStreakDays,
                        onContinue = viewModel::onContinueClicked,
                        onNewGame = viewModel::onNewGameClicked,
                        onSettings = viewModel::openSettings,
                        onToggleLanguage = viewModel::toggleLanguage,
                        onAbout = viewModel::openAbout,
                        inputState = viewModel.inputState,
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
                        onOpenPhotoMode = viewModel::openPhotoMode,
                        onCastRod = viewModel::startRodFishing,
                        onBoardBoat = viewModel::boardPondBoat,
                        onBoardCanalBoat = viewModel::boardCanalBoat,
                        onStandFromBench = viewModel::standFromBench,
                        onStepAshore = viewModel::disembarkPondBoat,
                        inventory = state.inventory,
                        selectedToolId = state.selectedToolId,
                        selectedSeedCrop = state.selectedSeedCrop,
                        hasSteelHoe = state.hasSteelHoe,
                        hasLargeWateringCan = state.hasLargeWateringCan,
                        liveFishing = state.liveFishing,
                        onSelectTool = viewModel::selectTool,
                        onCycleSeedCrop = viewModel::cycleSeedCrop,
                        onUseFarmTool = { viewModel.useFarmTool(isRepeat = false) },
                        onUseFarmToolRepeat = { viewModel.useFarmTool(isRepeat = true) },
                        onUseFarmToolWholePlot = { viewModel.useFarmToolWholePlot() },
                        onReleaseFarmTool = viewModel::releaseFarmTool,
                        onFishingButtonHeld = viewModel::setFishingButtonHeld,
                        onCancelLiveFishing = viewModel::cancelLiveFishing,
                        bikeSteeringMode = state.settings.bikeSteeringMode,
                        onMountBike = viewModel::mountBike,
                        onDismountBike = viewModel::dismountBike,
                        onHonkBike = viewModel::honkBikeHorn,
                        onToggleBikeHeadlight = viewModel::toggleBikeHeadlight,
                        onSlowDownToDismount = viewModel::onBikeDismountRejected,
                        showMinimap = state.settings.showMinimap,
                        activeWaypointId = state.activeWaypointId,
                        onOpenExpandedMap = viewModel::openExpandedMap,
                        onClearWaypoint = viewModel::clearWaypoint,
                        onToggleSmartphone = viewModel::toggleSmartphone,
                        onRefuelBike = viewModel::refuelBike,
                        mainHouseLevel = state.buildings.firstOrNull { it.buildingId == com.example.domain.BuildingIds.MAIN_HOUSE }?.upgradeLevel ?: 1,
                        onUnlockZone = viewModel::unlockZone,
                        smartCleanHud = state.smartCleanHud,
                        playerLevel = state.expansion.xpSnapshot.level,
                        xpProgressFraction = state.expansion.xpSnapshot.progressFraction,
                        onOpenExpansionHub = viewModel::openExpansionHub,
                        onEnterRoom = viewModel::enterInteriorRoom,
                    )
                    OverlayScreen.PAUSED -> PauseOverlay(
                        currentWeather = state.hud.weather,
                        onResume = viewModel::resumeGame,
                        onSave = viewModel::manualSave,
                        onSettings = viewModel::openSettings,
                        onCycleWeather = viewModel::cycleWeatherForPreview,
                        onMainMenu = viewModel::returnToMainMenu,
                        onOpenPhotoMode = viewModel::openPhotoMode,
                    )
                    OverlayScreen.SETTINGS -> SettingsOverlay(
                        settings = state.settings,
                        presentAudioCount = viewModel.audioManager.presentCueCount(),
                        onLanguageChange = viewModel::setLanguage,
                        onGraphicsChange = viewModel::setGraphicsQuality,
                        onCameraModeChange = viewModel::setCameraMode,
                        onBikeSteeringModeChange = viewModel::setBikeSteeringMode,
                        onSensitivityChange = viewModel::setControlSensitivity,
                        onMusicVolumeChange = viewModel::setMusicVolume,
                        onSfxVolumeChange = viewModel::setSfxVolume,
                        onSfxVolumeChangeFinished = viewModel::previewSfxVolume,
                        onToggleHaptics = viewModel::setHapticsEnabled,
                        onToggleShowMinimap = viewModel::setShowMinimap,
                        smartCleanHud = state.smartCleanHud,
                        onToggleSmartCleanHud = viewModel::setSmartCleanHud,
                        npcVoiceEnabled = state.npcVoiceEnabled,
                        onToggleNpcVoice = viewModel::setNpcVoiceEnabled,
                        invertCameraY = state.invertCameraY,
                        onToggleInvertCameraY = viewModel::setInvertCameraY,
                        cameraSmoothing = state.cameraSmoothing,
                        onCameraSmoothingChange = viewModel::setCameraSmoothing,
                        customCharacters = state.customCharacters,
                        importingCharacterSlotId = state.importingCharacterSlotId,
                        onImportCustomCharacter = viewModel::importCustomCharacter,
                        onRotateCustomCharacter = viewModel::rotateCustomCharacter,
                        onAdjustCustomCharacterHeight = viewModel::adjustCustomCharacterHeight,
                        onResetCustomCharacter = viewModel::resetCustomCharacter,
                        isSafeMode = state.isSafeMode,
                        lastCrashReport = state.lastCrashReport,
                        onExitSafeMode = viewModel::exitSafeMode,
                        onCopyCrashReport = { copyReport(state.lastCrashReport) },
                        onClearCrashReport = viewModel::clearCrashReport,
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
                                bikeShed = state.buildingById(BuildingIds.BIKE_SHED),
                                ownedQuantity = state::ownedQuantity,
                                onUpgradeMainHouse = { viewModel.upgradeOrBuildBuilding(BuildingIds.MAIN_HOUSE) },
                                onBuildBikeShed = { viewModel.upgradeOrBuildBuilding(BuildingIds.BIKE_SHED) },
                                onTalkToTeaKeeper = { viewModel.openNpcDialogue(NpcIds.KARIM_TEA) },
                                onRestUntilMorning = viewModel::restAtHomeUntilMorning,
                                onBuyTea = viewModel::buyTeaAtStall,
                                currentDay = state.hud.currentDay,
                                lastMosqueRestDay = state.lastMosqueRestDay,
                                activeMissionCount = state.missions.count { it.status == com.example.data.db.MissionStatus.ACTIVE },
                                onRestAtMosque = viewModel::restAtMosque,
                                petType = state.petType,
                                petLastFedDay = state.petLastFedDay,
                                petLastPetDay = state.petLastPetDay,
                                onAdoptPet = viewModel::adoptPet,
                                onFeedPet = viewModel::feedPet,
                                onPetCompanion = viewModel::petCompanion,
                                mainHouseProgression = state.progressionFor(BuildingIds.MAIN_HOUSE),
                                bikeShedProgression = state.progressionFor(BuildingIds.BIKE_SHED),
                                onExpandMainHouse = { viewModel.expandBuilding(BuildingIds.MAIN_HOUSE) },
                                onAscendMainHouse = { viewModel.ascendPrestige(BuildingIds.MAIN_HOUSE) },
                                onExpandBikeShed = { viewModel.expandBuilding(BuildingIds.BIKE_SHED) },
                                onAscendBikeShed = { viewModel.ascendPrestige(BuildingIds.BIKE_SHED) },
                                onVisitClinic = viewModel::visitHealthClinic,
                                onEnterHomeDoor = { viewModel.enterInteriorRoom(RoomId.MAIN_HOUSE) },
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
                        energyCondition = state.energyCondition,
                        onEatFood = viewModel::eatFood,
                        onClose = viewModel::resumeGame,
                    )
                    OverlayScreen.MARKET -> MarketOverlay(
                        moneyTaka = state.moneyTaka,
                        inventory = state.inventory,
                        transactions = state.recentTransactions,
                        language = state.language,
                        currentDay = state.hud.currentDay,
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
                        onRideBoat = viewModel::boardPondBoat,
                        onCastRod = viewModel::startRodFishing,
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
                                progression = state.progressionFor(building.buildingId),
                                onExpand = { viewModel.expandBuilding(building.buildingId) },
                                onAscendPrestige = { viewModel.ascendPrestige(building.buildingId) },
                                onClose = viewModel::resumeGame,
                            )
                        }
                    }
                    OverlayScreen.MISSIONS -> MissionsOverlay(
                        missions = state.missions,
                        moneyTaka = state.moneyTaka,
                        language = state.language,
                        onClaimMission = viewModel::claimMission,
                        endlessQuests = state.endlessQuests,
                        achievements = state.achievements,
                        streakState = state.streakState,
                        currentDay = state.hud.currentDay,
                        progressionStage = state.buildings.maxOfOrNull { it.upgradeLevel } ?: 1,
                        onClaimEndlessQuest = viewModel::claimEndlessQuest,
                        onClaimAchievement = viewModel::claimAchievementTier,
                        onClaimStreak = viewModel::claimDailyStreak,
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
                                relationship = state.npcRelationships[activeNpcId],
                                inventory = state.inventory,
                                currentDay = state.hud.currentDay,
                                giftFeedback = state.lastGiftFeedback,
                                onGiveGift = viewModel::giveNpcGift,
                                npcVoiceEnabled = state.npcVoiceEnabled,
                                isNpcSpeaking = state.isNpcSpeaking,
                                onSpeakLine = { text -> viewModel.speakNpcDialogueLine(activeNpcId, text) },
                                onToggleNpcVoice = { viewModel.setNpcVoiceEnabled(!state.npcVoiceEnabled) },
                                onClose = viewModel::resumeGame,
                            )
                        }
                    }
                    OverlayScreen.KITCHEN -> KitchenOverlay(
                        energyCondition = state.energyCondition,
                        ownedQuantity = state::ownedQuantity,
                        language = state.language,
                        onCook = viewModel::cookRecipe,
                        onEat = viewModel::eatFood,
                        onClose = viewModel::resumeGame,
                    )
                    OverlayScreen.FISHING_MINIGAME -> FishingMiniGameOverlay(
                        initialState = state.fishingState ?: FishingMiniGameEngine.initial(),
                        language = state.language,
                        onFinished = viewModel::finishRodFishing,
                        onCancel = viewModel::cancelRodFishing,
                    )
                    OverlayScreen.PHOTO_MODE -> PhotoModeOverlay(
                        state = state.photoMode,
                        onLookDelta = viewModel.inputState::addLookDelta,
                        onZoomDelta = viewModel::adjustPhotoZoom,
                        onSelectFilter = viewModel::selectPhotoFilter,
                        onToggleGrid = viewModel::togglePhotoGrid,
                        onToggleFreeze = viewModel::togglePhotoFreeze,
                        onToggleWatermark = viewModel::togglePhotoWatermark,
                        onCapture = viewModel::capturePhoto,
                        onSaveToSafUri = viewModel::savePhotoToSafUri,
                        onClose = viewModel::closePhotoMode,
                        inputState = viewModel.inputState,
                    )
                }

                val showExpandedMap = state.overlay == OverlayScreen.PLAYING &&
                    state.isExpandedMapOpen &&
                    state.liveFishing == null
                AnimatedVisibility(
                    visible = showExpandedMap,
                    enter = fadeIn(tween(190)) + scaleIn(initialScale = 0.96f, animationSpec = tween(190)),
                    exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.97f, animationSpec = tween(150)),
                ) {
                    ExpandedVillageMapOverlay(
                        hud = state.hud,
                        cropPlots = state.cropPlots,
                        animals = state.animals,
                        buildings = state.buildings,
                        activeWaypointId = state.activeWaypointId,
                        isBengali = isBengali,
                        backEnabled = showExpandedMap,
                        onSelectWaypoint = viewModel::setActiveWaypoint,
                        onClearWaypoint = viewModel::clearWaypoint,
                        onClose = viewModel::closeExpandedMap,
                        zoneUnlocks = state.zoneUnlocks,
                        moneyTaka = state.moneyTaka,
                        mainHouseLevel = state.buildingById(BuildingIds.MAIN_HOUSE)?.upgradeLevel ?: 1,
                        onUnlockZone = viewModel::unlockZone,
                    )
                }

                val showSmartphone = state.overlay == OverlayScreen.PLAYING &&
                    state.isSmartphoneOpen &&
                    state.liveFishing == null &&
                    !state.hud.isRidingBike &&
                    !state.isExpandedMapOpen
                AnimatedVisibility(
                    visible = showSmartphone,
                    enter = slideInHorizontally(animationSpec = tween(190)) { it / 2 } + fadeIn(tween(190)),
                    exit = slideOutHorizontally(animationSpec = tween(150)) { it / 2 } + fadeOut(tween(150)),
                ) {
                    SmartphoneOverlay(
                        activeApp = state.smartphoneApp,
                        hud = state.hud,
                        bike = state.bike,
                        cropPlots = state.cropPlots,
                        animals = state.animals,
                        buildings = state.buildings,
                        missions = state.missions,
                        inventory = state.inventory,
                        claimableMissionCount = state.claimableMissionCount,
                        activeWaypointId = state.activeWaypointId,
                        isBengali = isBengali,
                        backEnabled = showSmartphone,
                        onSelectApp = viewModel::selectSmartphoneApp,
                        onBack = viewModel::navigateSmartphoneBack,
                        onClose = viewModel::closeSmartphone,
                        onOpenFullMap = viewModel::openExpandedMap,
                        onSelectWaypoint = viewModel::setActiveWaypoint,
                        onClearWaypoint = viewModel::clearWaypoint,
                        onCallBike = viewModel::callBike,
                        onSelectBikeColor = viewModel::setBikeColor,
                        onClaimMission = viewModel::claimMission,
                        onOpenPhotoMode = viewModel::openPhotoMode,
                    )
                }

                val showExpansionHub = state.overlay == OverlayScreen.PLAYING &&
                    state.isExpansionHubOpen &&
                    state.liveFishing == null
                AnimatedVisibility(
                    visible = showExpansionHub,
                    enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.96f, animationSpec = tween(180)),
                    exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.97f, animationSpec = tween(140)),
                ) {
                    ExpansionHubOverlay(
                        snapshot = state.expansion,
                        moneyTaka = state.moneyTaka,
                        currentDay = state.hud.currentDay,
                        currentGameMinute = state.hud.totalElapsedGameMinutes,
                        playerX = state.hud.posX,
                        playerZ = state.hud.posZ,
                        isBengali = isBengali,
                        onClaimMilestone = viewModel::claimRoadmapMilestone,
                        onUnlockSector = viewModel::unlockDistrictSector,
                        onOrchardAction = viewModel::orchardAction,
                        onHatcheryAction = viewModel::hatcheryAction,
                        onStartFactory = viewModel::startFactory,
                        onCollectFactory = viewModel::collectFactory,
                        onSellStorage = viewModel::sellStorageItem,
                        onToggleWorker = viewModel::toggleWorker,
                        onSetWorkerTask = viewModel::setWorkerTask,
                        onToggleWorkerPaused = viewModel::toggleWorkerPaused,
                        onLocateWorker = viewModel::locateWorker,
                        onRunWorkerShift = viewModel::runWorkerShift,
                        onVehicleBuyUpgrade = viewModel::buyOrUpgradeFleetVehicle,
                        onVehicleRecall = viewModel::recallFleetVehicle,
                        onPlaceFurniture = viewModel::placeFurniture,
                        onResetFurniture = viewModel::resetFurnitureZone,
                        onBankDeposit = viewModel::bankDeposit,
                        onBankWithdraw = viewModel::bankWithdraw,
                        onBankBorrow = viewModel::bankBorrow,
                        onBankRepay = viewModel::bankRepay,
                        onClose = viewModel::closeExpansionHub,
                        workerLiveStatuses = state.workerLiveStatuses,
                        onLocatePlace = viewModel::locateExpansionWaypoint,
                        onBuyFactorySupply = viewModel::buyFactorySupply,
                        isMonsoonOrRain = state.hud.weather == com.example.data.db.WeatherType.RAINY,
                        inventoryByItemId = state.inventory.associate { it.itemId to it.quantity },
                        onFulfillOrder = viewModel::fulfillExportOrder,
                        onUpgradeSprinkler = viewModel::upgradeSprinkler,
                        onUpgradeSolar = viewModel::upgradeSolarPanel,
                        onPlayMelaMiniGame = viewModel::playMelaMiniGame,
                        onRunBoatFishingTrip = viewModel::runBoatFishingTrip,
                        onOpenBonusHub = viewModel::openBonusHub,
                    )
                }

                if (state.overlay == OverlayScreen.PLAYING && state.isBonusHubOpen) {
                    val simDay = state.hud.currentDay
                    BonusAndSeasonPassOverlay(
                        currentDay = simDay,
                        season = com.example.domain.SeasonCalendar.seasonForDay(simDay),
                        metaMap = state.expansion.metaMap,
                        isBengali = isBengali,
                        onClaimDaily = viewModel::claimDailyCalendarBonus,
                        onClaimPassTier = viewModel::claimSeasonalPassTier,
                        onClose = viewModel::closeBonusHub,
                    )
                }

                val showInteriorRoom = state.overlay == OverlayScreen.PLAYING &&
                    state.interiorRoom.currentRoom != RoomId.OUTSIDE &&
                    !state.isExpandedMapOpen &&
                    !state.isSmartphoneOpen &&
                    !state.isExpansionHubOpen &&
                    !state.isBonusHubOpen &&
                    state.liveFishing == null
                AnimatedVisibility(
                    visible = showInteriorRoom,
                    enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.96f, animationSpec = tween(220)),
                    exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.97f, animationSpec = tween(180)),
                ) {
                    val period = state.hud.dayPeriod
                    InteriorRoomOverlay(
                        roomState = state.interiorRoom,
                        isNight = period == DayPeriod.NIGHT || period == DayPeriod.EVENING,
                        isRaining = state.hud.weather == WeatherType.RAINY,
                        placedFurnitureCount = state.expansion.placedFurniture.count { it.isPlaced },
                        onToggleDoor = viewModel::toggleInteriorDoor,
                        onExitRoom = viewModel::exitInteriorRoom,
                        onSleepOnBed = viewModel::sleepOnBedInRoom,
                        onWakeUpFromBed = viewModel::wakeUpFromBedInRoom,
                        onOpenCooking = viewModel::openCookingFromKitchenRoom,
                        onOpenHomeDecor = viewModel::openDecorFromBedroom,
                        inputState = viewModel.inputState,
                        onPanZoomRoom = viewModel::panZoomInteriorRoom,
                    )
                }

                val morningSummary = state.morningSummary
                if (morningSummary != null && state.overlay == OverlayScreen.PLAYING) {
                    MorningSummaryOverlay(
                        summary = morningSummary,
                        language = state.language,
                        onDismiss = viewModel::dismissMorningSummary,
                    )
                }

                val crashBannerReport = state.lastCrashReport
                if (state.overlay == OverlayScreen.MAIN_MENU &&
                    state.showCrashBannerOnMenu &&
                    !crashBannerReport.isNullOrBlank()
                ) {
                    MenuCrashReportBanner(
                        crashReport = crashBannerReport,
                        isSafeMode = state.isSafeMode,
                        onCopyReport = { copyReport(crashBannerReport) },
                        onExitSafeMode = viewModel::exitSafeMode,
                        onDismiss = viewModel::dismissCrashBanner,
                    )
                }

                if (state.showNewGameConfirm && !state.hasActiveSave && !state.hasEverPlayed) {
                    ConfirmNewGameDialog(
                        onConfirm = viewModel::confirmStartNewGame,
                        onDismiss = viewModel::dismissNewGameConfirm,
                    )
                }

                val waypointChipVisible = state.overlay == OverlayScreen.PLAYING &&
                    state.activeWaypointId.isNotEmpty() &&
                    state.liveFishing == null &&
                    !state.isExpandedMapOpen
                val popupTopOffsetDp = when {
                    state.toast != null && state.overlay == OverlayScreen.PLAYING && waypointChipVisible -> 146
                    state.toast != null && state.overlay == OverlayScreen.PLAYING -> 108
                    state.toast != null -> 52
                    state.overlay == OverlayScreen.PLAYING && waypointChipVisible -> 106
                    state.overlay == OverlayScreen.PLAYING -> 66
                    else -> 10
                }
                FloatingPopupsOverlay(
                    popups = state.floatingPopups,
                    topOffsetDp = popupTopOffsetDp,
                )
                CameraShowcaseBanner(
                    showcase = state.activeShowcase,
                    onSkip = viewModel::skipCameraShowcase,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(bottom = 22.dp),
                )
                        }
                    }

                    // Non-intrusive top-center status toast visible on all screens including recovery/error overlays
                    val toastTopPadding = when {
                        state.isRendererReady && state.overlay == OverlayScreen.PLAYING &&
                            state.activeWaypointId.isNotEmpty() && state.liveFishing == null && !state.isExpandedMapOpen -> 106.dp
                        state.isRendererReady && state.overlay == OverlayScreen.PLAYING -> 66.dp
                        else -> 10.dp
                    }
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
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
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
}

@Composable
private fun VillageLoadingOverlay(
    progress: Float,
    stage: SceneLoadStage,
    isBengali: Boolean,
    isSafeMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val clamped = progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(durationMillis = 160),
        label = "village_load_progress",
    )
    val percent = (clamped * 100f).toInt().coerceIn(0, 100)
    val colors = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        colors.background,
                        colors.surfaceContainerHigh,
                        colors.background,
                    ),
                ),
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 32.dp, vertical = 24.dp)
            .testTag("village_loading_overlay"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = colors.primaryContainer.copy(alpha = 0.85f),
                contentColor = colors.onPrimaryContainer,
                border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.45f)),
            ) {
                Text(
                    text = stringResource(R.string.menu_milestone_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
            if (isSafeMode) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = colors.tertiaryContainer,
                    border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.65f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = colors.onTertiaryContainer,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(R.string.safety_loading_safe_mode),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onTertiaryContainer,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.app_title_bangla),
                style = MaterialTheme.typography.displayLarge,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.app_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .testTag("village_loading_progress"),
                color = colors.tertiary,
                trackColor = colors.surfaceVariant,
                strokeCap = StrokeCap.Round,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(stageLabelRes(stage)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "${formatNumberLocalized(percent, isBengali)}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.tertiary,
                )
            }
        }
    }
}

@Composable
private fun FullScreenStartupErrorOverlay(
    title: String,
    primaryMessage: String,
    secondaryDetail: String?,
    overlayTestTag: String,
    retryTestTag: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    safeModeTestTag: String? = null,
    onTrySafeMode: (() -> Unit)? = null,
    copyTestTag: String? = null,
    onCopyReport: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        colors.background,
                        colors.surfaceContainerHigh,
                        colors.background,
                    ),
                ),
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp)
            .testTag(overlayTestTag),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp),
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerHigh,
            border = BorderStroke(1.dp, colors.outline),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = colors.error.copy(alpha = 0.16f),
                    contentColor = colors.onSurface,
                    border = BorderStroke(1.dp, colors.error.copy(alpha = 0.45f)),
                    modifier = Modifier.size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = stringResource(R.string.cd_error),
                            tint = colors.error,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = primaryMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                )
                if (!secondaryDetail.isNullOrBlank()) {
                    Text(
                        text = secondaryDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onRetry,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 260.dp)
                        .heightIn(min = 48.dp)
                        .testTag(retryTestTag),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_retry),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                if (onTrySafeMode != null || onCopyReport != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 420.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (onTrySafeMode != null) {
                            OutlinedButton(
                                onClick = onTrySafeMode,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .then(
                                        if (safeModeTestTag != null) Modifier.testTag(safeModeTestTag) else Modifier,
                                    ),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.7f)),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.safety_try_safe_mode),
                                    style = MaterialTheme.typography.labelMedium,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        if (onCopyReport != null) {
                            FilledTonalButton(
                                onClick = onCopyReport,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .then(
                                        if (copyTestTag != null) Modifier.testTag(copyTestTag) else Modifier,
                                    ),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.safety_copy_report),
                                    style = MaterialTheme.typography.labelMedium,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@StringRes
private fun stageLabelRes(stage: SceneLoadStage): Int = when (stage) {
    SceneLoadStage.PREPARING -> R.string.load_stage_preparing
    SceneLoadStage.TERRAIN -> R.string.load_stage_terrain
    SceneLoadStage.HOMESTEAD -> R.string.load_stage_homestead
    SceneLoadStage.BUILDINGS -> R.string.load_stage_buildings
    SceneLoadStage.FARMLAND -> R.string.load_stage_farmland
    SceneLoadStage.FOLIAGE -> R.string.load_stage_foliage
    SceneLoadStage.TREES -> R.string.load_stage_trees
    SceneLoadStage.ANIMALS -> R.string.load_stage_animals
    SceneLoadStage.DRESSING -> R.string.load_stage_dressing
    SceneLoadStage.CHARACTERS -> R.string.load_stage_characters
    SceneLoadStage.FINALIZING -> R.string.load_stage_finalizing
}
