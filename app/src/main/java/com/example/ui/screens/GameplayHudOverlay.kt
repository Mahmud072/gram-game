package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.EventSeat
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Phishing
import androidx.compose.material.icons.filled.Sailing
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AnimalEntity
import com.example.data.db.AnimalType
import com.example.data.db.AppLanguage
import com.example.data.db.BikeSteeringMode
import com.example.data.db.BuildingEntity
import com.example.data.db.CameraMode
import com.example.data.db.ConstructionStatus
import com.example.data.db.CropPlotEntity
import com.example.data.db.CropType
import com.example.data.db.InventoryEntity
import com.example.domain.AnimalZones
import com.example.domain.BuildingIds
import com.example.domain.CropGrowthEngine
import com.example.domain.GameCatalog
import com.example.domain.InteractableType
import com.example.domain.ItemIds
import com.example.domain.LiveFishingHudState
import com.example.domain.LiveFishingPhase
import com.example.domain.NpcDialogueCatalog
import com.example.domain.PlotQuickAction
import com.example.domain.RoomId
import com.example.domain.SimulationHudSnapshot
import com.example.domain.SubCellAction
import com.example.domain.SubCellFarmingEngine
import com.example.domain.WaypointCatalog
import com.example.domain.formatNumberLocalized
import com.example.engine.input.TouchInputState
import com.example.engine.world.VillageLayout
import kotlin.math.abs
import com.example.ui.controls.ActionButtonsCluster
import com.example.ui.controls.BikeDrivingHudOverlay
import com.example.ui.controls.CameraLookPad
import com.example.ui.controls.LiveFishingHudOverlay
import com.example.ui.controls.ToolbeltBar
import com.example.ui.controls.VirtualJoystick
import com.example.ui.controls.computeReadyWaypointIds
import com.example.ui.controls.farmSubCellActionIcon
import com.example.ui.controls.farmSubCellActionLabel

@Composable
fun GameplayHudOverlay(
    hud: SimulationHudSnapshot,
    moneyTaka: Long,
    energyCondition: Int,
    cropPlots: List<CropPlotEntity>,
    animals: List<AnimalEntity>,
    buildings: List<BuildingEntity>,
    claimableMissionCount: Int,
    language: AppLanguage,
    inputState: TouchInputState,
    onOpenMissions: () -> Unit,
    onOpenInventory: () -> Unit,
    onOpenPlotDetails: (Int) -> Unit,
    onOpenPondDetails: () -> Unit,
    onOpenShelterDetails: (String) -> Unit,
    onTalkToNpc: (String) -> Unit = {},
    onPause: () -> Unit,
    onSwitchCamera: () -> Unit,
    onCycleCameraDistance: () -> Unit,
    onToggleRun: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenPhotoMode: () -> Unit = {},
    onCastRod: () -> Unit = {},
    onBoardBoat: () -> Unit = {},
    onStepAshore: () -> Unit = {},
    inventory: List<InventoryEntity> = emptyList(),
    selectedToolId: String = ItemIds.TOOL_HAND,
    selectedSeedCrop: CropType = CropType.RICE,
    hasSteelHoe: Boolean = false,
    hasLargeWateringCan: Boolean = false,
    liveFishing: LiveFishingHudState? = null,
    onSelectTool: (String) -> Unit = {},
    onCycleSeedCrop: () -> Unit = {},
    onUseFarmTool: () -> Unit = {},
    onUseFarmToolRepeat: () -> Unit = {},
    onUseFarmToolWholePlot: (() -> Unit)? = null,
    onReleaseFarmTool: () -> Unit = {},
    onFishingButtonHeld: (Boolean) -> Unit = {},
    onCancelLiveFishing: () -> Unit = {},
    bikeSteeringMode: String = BikeSteeringMode.JOYSTICK,
    onMountBike: () -> Unit = {},
    onDismountBike: () -> Unit = {},
    onHonkBike: () -> Unit = {},
    onToggleBikeHeadlight: () -> Unit = {},
    onSlowDownToDismount: () -> Unit = {},
    showMinimap: Boolean = true,
    activeWaypointId: String = "",
    onOpenExpandedMap: () -> Unit = {},
    onClearWaypoint: () -> Unit = {},
    onToggleSmartphone: () -> Unit = {},
    onRefuelBike: () -> Unit = {},
    onBoardCanalBoat: () -> Unit = {},
    onStandFromBench: () -> Unit = {},
    mainHouseLevel: Int = 1,
    onUnlockZone: (String) -> Unit = {},
    smartCleanHud: Boolean = true,
    playerLevel: Int = 1,
    xpProgressFraction: Float = 0f,
    onOpenExpansionHub: () -> Unit = {},
    onEnterRoom: (RoomId) -> Unit = {},
) {
    val isBengali = language == AppLanguage.BENGALI
    var isMenuExpanded by remember(smartCleanHud) { mutableStateOf(false) }
    val nearFarmOrPond = remember(
        hud.nearbyInteractable?.type,
        hud.targetedSubCell,
        hud.canCastFishingRod,
    ) {
        isNearFarmOrPondContext(hud)
    }
    val hasCriticalWarning = isCriticalVitalWarning(energyCondition = energyCondition, hud = hud)
    val hasGatePrompt = hud.nearbyLockedGateZoneId != null && liveFishing == null
    val suppressIdleFade = shouldSuppressIdleFade(
        smartCleanHud = smartCleanHud,
        isFishing = liveFishing != null,
        isRidingBike = hud.isRidingBike,
        isBoating = hud.isBoating,
        hasGatePrompt = hasGatePrompt,
        hasCriticalWarning = hasCriticalWarning,
        isMenuExpanded = isMenuExpanded,
    )
    val smartHud = rememberSmartHudState(
        smartCleanHud = smartCleanHud,
        nearFarmOrPond = nearFarmOrPond,
        suppressIdleFade = suppressIdleFade,
    )
    val controlAlpha by animateFloatAsState(
        targetValue = if (smartHud.isIdleDimmed && !suppressIdleFade) {
            SmartHudDefaults.IDLE_GHOST_ALPHA
        } else {
            SmartHudDefaults.ACTIVE_ALPHA
        },
        animationSpec = tween(
            durationMillis = if (smartHud.isIdleDimmed) {
                SmartHudDefaults.IDLE_FADE_MS
            } else {
                SmartHudDefaults.WAKE_FADE_MS
            },
        ),
        label = "hud_controls_idle_alpha",
    )
    BackHandler(enabled = isMenuExpanded) {
        isMenuExpanded = false
    }
    val chickenBuilt = remember(buildings) {
        buildings.firstOrNull { it.buildingId == BuildingIds.CHICKEN_SHELTER }
            ?.constructionStatus == ConstructionStatus.BUILT
    }
    val cowBuilt = remember(buildings) {
        buildings.firstOrNull { it.buildingId == BuildingIds.COW_SHED }
            ?.constructionStatus == ConstructionStatus.BUILT
    }
    val readyWaypointIds = remember(cropPlots, animals, buildings) {
        computeReadyWaypointIds(cropPlots, animals, buildings)
    }
    val activeWaypoint = remember(
        activeWaypointId,
        hud.posX,
        hud.posZ,
        hud.bikeX,
        hud.bikeZ,
        hud.isRidingBike,
        readyWaypointIds,
    ) {
        if (activeWaypointId.isEmpty()) {
            null
        } else {
            WaypointCatalog.resolve(
                id = activeWaypointId,
                playerX = hud.posX,
                playerZ = hud.posZ,
                bikeX = hud.bikeX,
                bikeZ = hud.bikeZ,
                isRidingBike = hud.isRidingBike,
                activeId = activeWaypointId,
                readyIds = readyWaypointIds,
            )
        }
    }

    var pinchIndicatorVisible by remember { mutableStateOf(false) }
    var lastPinchDelta by remember { mutableStateOf(0f) }
    var pinchEventSeq by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(pinchEventSeq) {
        if (pinchEventSeq > 0) {
            pinchIndicatorVisible = true
            kotlinx.coroutines.delay(950L)
            pinchIndicatorVisible = false
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 100% full-screen multi-touch camera drag & pinch-zoom layer beneath all HUD controls.
        // Controls above always win consumption first; any empty spot anywhere (left, center, right)
        // seamlessly rotates the camera, dismisses an open top menu, and wakes idle Smart HUD.
        CameraLookPad(
            inputState = inputState,
            contentDescriptionText = stringResource(R.string.cd_camera_pad),
            onInteractionStart = { smartHud.wakeControls() },
            onDragStart = {
                smartHud.wakeControls()
                if (isMenuExpanded) isMenuExpanded = false
            },
            onTapEmpty = {
                smartHud.wakeControls()
                if (isMenuExpanded) isMenuExpanded = false
            },
            onPinchZoomMeters = { delta ->
                lastPinchDelta = delta
                pinchEventSeq += 1
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Subtle center reticle dot in First Person mode
        if (hud.activeCameraMode == CameraMode.FIRST_PERSON) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)),
            )
        }

        // Transient translucent zoom direction pill when pinching in Third Person
        AnimatedVisibility(
            visible = pinchIndicatorVisible && hud.activeCameraMode == CameraMode.THIRD_PERSON && liveFishing == null,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(240)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = 72.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
                modifier = Modifier.testTag("camera_pinch_zoom_pill"),
            ) {
                Text(
                    text = stringResource(
                        if (lastPinchDelta < 0f) R.string.camera_zoom_in else R.string.camera_zoom_out
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }

        // Safe-area anchored HUD chrome
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            // Top bar laid out as a single responsive row (hidden during live 3D fishing to keep the water unobstructed)
            if (liveFishing == null) {
                HudTopBar(
                    hud = hud,
                    moneyTaka = moneyTaka,
                    energyCondition = energyCondition,
                    claimableMissionCount = claimableMissionCount,
                    isBengali = isBengali,
                    showMinimap = showMinimap,
                    activeWaypoint = activeWaypoint,
                    readyWaypointIds = readyWaypointIds,
                    chickenBuilt = chickenBuilt,
                    cowBuilt = cowBuilt,
                    onOpenExpandedMap = {
                        isMenuExpanded = false
                        onOpenExpandedMap()
                    },
                    onClearWaypoint = onClearWaypoint,
                    onOpenPhotoMode = onOpenPhotoMode,
                    onOpenMissions = onOpenMissions,
                    onOpenInventory = onOpenInventory,
                    onSwitchCamera = onSwitchCamera,
                    onPause = {
                        isMenuExpanded = false
                        onPause()
                    },
                    modifier = Modifier.align(Alignment.TopCenter),
                    hasPhoneAlert = claimableMissionCount > 0 || readyWaypointIds.isNotEmpty(),
                    onToggleSmartphone = onToggleSmartphone,
                    smartCleanHud = smartCleanHud,
                    isMenuExpanded = isMenuExpanded,
                    onToggleMenu = {
                        smartHud.wakeControls()
                        isMenuExpanded = !isMenuExpanded
                    },
                    onDismissMenu = { isMenuExpanded = false },
                    playerLevel = playerLevel,
                    xpProgressFraction = xpProgressFraction,
                    onOpenExpansionHub = {
                        isMenuExpanded = false
                        onOpenExpansionHub()
                    },
                )
            }

            // Bottom-left: Virtual Joystick (auto-fades smoothly when idle; non-consuming initial pass wakes & closes menu)
            if (!(hud.isRidingBike && bikeSteeringMode == BikeSteeringMode.BUTTONS)) {
                val dimJoystick = liveFishing != null && liveFishing.phase != LiveFishingPhase.AIMING
                val currentMenuExpanded by rememberUpdatedState(isMenuExpanded)
                VirtualJoystick(
                    inputState = inputState,
                    contentDescriptionText = stringResource(R.string.cd_joystick),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 8.dp, bottom = 6.dp)
                        .pointerInput(smartHud) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.changes.any { it.pressed }) {
                                        smartHud.wakeControls()
                                        if (currentMenuExpanded) isMenuExpanded = false
                                    }
                                }
                            }
                        }
                        .graphicsLayer {
                            alpha = if (dimJoystick) 0.28f else controlAlpha
                        },
                )
            }

            if (liveFishing != null) {
                LiveFishingHudOverlay(
                    state = liveFishing,
                    onButtonHeld = onFishingButtonHeld,
                    onCancel = onCancelLiveFishing,
                )
                return@Box
            }

            if (hud.isRidingBike) {
                val nearFuelPump = abs(hud.bikeX - VillageLayout.FUEL_PUMP_X) <= 6.2f &&
                    abs(hud.bikeZ - VillageLayout.FUEL_PUMP_Z) <= 5.4f
                BikeDrivingHudOverlay(
                    speedKmh = hud.bikeSpeedKmh,
                    gear = hud.bikeGear,
                    headlightOn = hud.bikeHeadlightOn,
                    odometerMeters = hud.bikeOdometerMeters,
                    steeringMode = bikeSteeringMode,
                    isBengali = isBengali,
                    inputState = inputState,
                    onDismount = onDismountBike,
                    onHonk = onHonkBike,
                    onToggleHeadlight = onToggleBikeHeadlight,
                    onSlowDownToast = onSlowDownToDismount,
                    fuelPercent = hud.fuelPercent,
                    isNearFuelPump = nearFuelPump,
                    onRefuel = onRefuelBike,
                )
                return@Box
            }

            // Bottom-center: Context-aware 7-slot toolbelt (auto-shows near farmland/pond with hysteresis, or via peek icon)
            if (!hud.isBoating) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 164.dp, end = 150.dp, bottom = 6.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    AnimatedVisibility(
                        visible = smartHud.effectiveToolbeltVisible,
                        enter = fadeIn(tween(200)) + slideInVertically(tween(220)) { it / 2 },
                        exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 2 },
                    ) {
                        ToolbeltBar(
                            selectedToolId = selectedToolId,
                            selectedSeedCrop = selectedSeedCrop,
                            inventory = inventory,
                            hasSteelHoe = hasSteelHoe,
                            hasLargeWateringCan = hasLargeWateringCan,
                            isBengali = isBengali,
                            onSelectTool = { toolId ->
                                smartHud.wakeControls()
                                onSelectTool(toolId)
                            },
                            onCycleSeedCrop = {
                                smartHud.wakeControls()
                                onCycleSeedCrop()
                            },
                            modifier = Modifier.pointerInput(smartHud) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        if (event.changes.any { it.pressed }) {
                                            smartHud.wakeControls()
                                        }
                                    }
                                }
                            },
                        )
                    }
                    AnimatedVisibility(
                        visible = smartCleanHud && !smartHud.effectiveToolbeltVisible,
                        enter = fadeIn(tween(180)),
                        exit = fadeOut(tween(140)),
                    ) {
                        Surface(
                            onClick = { smartHud.peekToolbelt() },
                            modifier = Modifier
                                .size(48.dp)
                                .graphicsLayer { alpha = controlAlpha }
                                .testTag("toolbelt_peek_button"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.62f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                            shadowElevation = 3.dp,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Agriculture,
                                    contentDescription = stringResource(R.string.cd_toolbelt_peek),
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Bottom-right: Jump, Run, Camera Switch, TPS Zoom, Contextual Interact (+ Details chip)
            val nearby = hud.nearbyInteractable
            val nearbyPlotId = if (nearby?.type == InteractableType.CROP_PLOT) nearby.plotId else null
            val nearbyPlot = nearbyPlotId?.let { id -> cropPlots.firstOrNull { it.plotId == id } }
            val pondReady = animals.any { it.animalType == AnimalType.POND_FISH_BATCH && it.productionReady }
            val chickenReady = chickenBuilt && animals.any {
                it.zoneId == AnimalZones.CHICKEN_SHELTER && it.productionReady
            }
            val cowReady = cowBuilt && animals.any {
                it.zoneId == AnimalZones.COW_SHED && it.productionReady
            }

            val targetedCell = hud.targetedSubCell
            val targetPlot = targetedCell?.let { t -> cropPlots.firstOrNull { it.plotId == t.plotId } }
            val activeSeedId = GameCatalog.cropFor(selectedSeedCrop).seedItemId
            val ownedSeedCount = inventory.firstOrNull { it.itemId == activeSeedId }?.quantity ?: 0
            val ownedFertCount = inventory.firstOrNull { it.itemId == ItemIds.FERTILIZER_COMPOST }?.quantity ?: 0
            val isFarmToolSelected = selectedToolId != ItemIds.TOOL_HAND &&
                selectedToolId != ItemIds.TOOL_FISHING_ROD
            val resolvedFarm = if (
                targetedCell != null &&
                targetPlot != null &&
                !hud.isBoating &&
                (isFarmToolSelected || selectedToolId == ItemIds.TOOL_HAND)
            ) {
                SubCellFarmingEngine.resolveToolAction(
                    toolId = selectedToolId,
                    selectedSeed = selectedSeedCrop,
                    plot = targetPlot,
                    cellIndex = targetedCell.cellIndex,
                    hasSeedInBag = ownedSeedCount > 0,
                    hasFertilizerInBag = ownedFertCount > 0,
                )
            } else null

            val directRodCast = selectedToolId == ItemIds.TOOL_FISHING_ROD &&
                hud.canCastFishingRod &&
                !hud.isBoating
            val directFarmAction = resolvedFarm?.action?.takeIf {
                isFarmToolSelected || (selectedToolId == ItemIds.TOOL_HAND && it == SubCellAction.HARVEST)
            }
            val missingSeedOnCell = isFarmToolSelected &&
                directFarmAction == null &&
                targetedCell != null &&
                targetPlot != null &&
                SubCellFarmingEngine.isSeedTool(selectedToolId) &&
                ownedSeedCount <= 0 &&
                targetPlot.cropType == null &&
                !targetPlot.isReadyToHarvest &&
                SubCellFarmingEngine.isSet(SubCellFarmingEngine.effectiveTilledMask(targetPlot), targetedCell.cellIndex)
            val missingFertOnCell = isFarmToolSelected &&
                directFarmAction == null &&
                targetedCell != null &&
                targetPlot != null &&
                selectedToolId == ItemIds.FERTILIZER_COMPOST &&
                ownedFertCount <= 0 &&
                SubCellFarmingEngine.effectiveFertilizedMask(targetPlot) == 0 &&
                !targetPlot.isReadyToHarvest &&
                (SubCellFarmingEngine.isSet(SubCellFarmingEngine.effectiveTilledMask(targetPlot), targetedCell.cellIndex) ||
                    SubCellFarmingEngine.isSet(SubCellFarmingEngine.effectivePlantedMask(targetPlot), targetedCell.cellIndex))

            var primaryIcon = Icons.Default.TouchApp
            var holdRepeatPrimary = false
            var primaryAction: () -> Unit = { inputState.requestInteract() }
            var primaryTestTag = "interact_button"

            val interactLabel = when {
                directRodCast -> {
                    primaryIcon = Icons.Default.Phishing
                    primaryAction = onCastRod
                    stringResource(R.string.boat_action_cast_rod)
                }
                directFarmAction != null && resolvedFarm != null -> {
                    primaryIcon = farmSubCellActionIcon(directFarmAction, resolvedFarm.cropType)
                    holdRepeatPrimary = true
                    primaryAction = onUseFarmTool
                    farmSubCellActionLabel(
                        action = directFarmAction,
                        cropType = resolvedFarm.cropType,
                        completedCount = resolvedFarm.completedCount,
                        isBengali = isBengali,
                    )
                }
                missingSeedOnCell -> {
                    primaryIcon = cropIcon(selectedSeedCrop)
                    primaryAction = onUseFarmTool
                    stringResource(R.string.plot_seed_none)
                }
                missingFertOnCell -> {
                    primaryIcon = Icons.Default.Eco
                    primaryAction = onUseFarmTool
                    stringResource(R.string.farm_cell_no_compost)
                }
                hud.isNearBike && !hud.isBoating -> {
                    primaryIcon = Icons.Default.TwoWheeler
                    primaryAction = onMountBike
                    primaryTestTag = "mount_bike_button"
                    stringResource(R.string.bike_action_mount)
                }
                hud.isSittingOnBench -> {
                    primaryIcon = Icons.Default.DirectionsWalk
                    primaryAction = onStandFromBench
                    primaryTestTag = "stand_bench_button"
                    stringResource(R.string.bench_action_stand)
                }
                nearby == null && hud.isNearPondBoat && !hud.isBoating && !hud.isRidingBike -> {
                    primaryIcon = Icons.Default.Sailing
                    primaryAction = onBoardBoat
                    primaryTestTag = "board_boat_button"
                    stringResource(R.string.boat_action_board_direct)
                }
                nearby == null && hud.isNearCanalBoat && !hud.isBoating && !hud.isRidingBike -> {
                    primaryIcon = Icons.Default.Sailing
                    primaryAction = onBoardCanalBoat
                    primaryTestTag = "board_canal_boat_button"
                    stringResource(R.string.boat_action_board_canal)
                }
                nearby == null -> null
                nearby.type == InteractableType.CROP_PLOT -> {
                    val res = when (nearbyPlot?.let { CropGrowthEngine.nextQuickAction(it) }) {
                        PlotQuickAction.TILL -> R.string.interact_quick_till
                        PlotQuickAction.PLANT -> R.string.interact_quick_plant
                        PlotQuickAction.WATER -> R.string.interact_quick_water
                        PlotQuickAction.HARVEST -> R.string.interact_quick_harvest
                        PlotQuickAction.INSPECT, null -> R.string.interact_quick_inspect_plot
                    }
                    stringResource(res)
                }
                nearby.type == InteractableType.MARKET_STALL -> stringResource(R.string.interact_open_market)
                nearby.type == InteractableType.KITCHEN -> stringResource(R.string.interact_open_kitchen)
                nearby.type == InteractableType.FUEL_PUMP -> {
                    primaryIcon = Icons.Default.LocalGasStation
                    primaryAction = onRefuelBike
                    primaryTestTag = "refuel_bike_button"
                    stringResource(R.string.bike_action_refuel)
                }
                nearby.type == InteractableType.POND_GHAT -> stringResource(
                    if (pondReady) R.string.interact_quick_catch_fish else R.string.pond_title,
                )
                nearby.type == InteractableType.CHICKEN_SITE -> stringResource(
                    when {
                        !chickenBuilt -> R.string.interact_quick_build_coop
                        chickenReady -> R.string.interact_quick_collect_eggs
                        else -> R.string.building_chicken_shelter
                    },
                )
                nearby.type == InteractableType.COW_SITE -> stringResource(
                    when {
                        !cowBuilt -> R.string.interact_quick_build_cowshed
                        cowReady -> R.string.interact_quick_collect_milk
                        else -> R.string.building_cow_shed
                    },
                )
                nearby.type == InteractableType.TUBE_WELL -> {
                    primaryIcon = Icons.Default.WaterDrop
                    primaryTestTag = "pump_well_button"
                    stringResource(R.string.well_action_pump)
                }
                nearby.type == InteractableType.BENCH -> {
                    primaryIcon = Icons.Default.EventSeat
                    primaryTestTag = "sit_bench_button"
                    stringResource(R.string.bench_action_sit)
                }
                nearby.type == InteractableType.PET_COMPANION -> {
                    primaryIcon = Icons.Default.Pets
                    primaryTestTag = "pet_quick_button"
                    stringResource(R.string.pet_action_cuddle)
                }
                nearby.type == InteractableType.VILLAGER_NPC -> stringResource(
                    R.string.interact_talk_npc,
                    stringResource(NpcDialogueCatalog.nameRes(nearby.npcId.orEmpty())),
                )
                else -> {
                    val targetName = stringResource(interactableTitleRes(nearby.type))
                    stringResource(R.string.interact_button_inspect, targetName)
                }
            }
            var secondaryInteractLabel: String? = null
            var secondaryInteractAction: (() -> Unit)? = null
            var secondaryTestTag = "interact_plot_details_button"
            val inspectPlotId = if (isFarmToolSelected || directFarmAction != null) {
                targetedCell?.plotId ?: nearbyPlotId
            } else {
                nearbyPlotId
            }
            when {
                directRodCast && nearby?.type == InteractableType.POND_GHAT -> {
                    secondaryInteractLabel = stringResource(R.string.pond_title)
                    secondaryInteractAction = onOpenPondDetails
                    secondaryTestTag = "interact_pond_details_button"
                }
                inspectPlotId != null -> {
                    secondaryInteractLabel = stringResource(
                        R.string.interact_plot_details_chip,
                        formatNumberLocalized(inspectPlotId, isBengali),
                    )
                    secondaryInteractAction = { onOpenPlotDetails(inspectPlotId) }
                    secondaryTestTag = "interact_plot_details_button"
                }
                nearby?.type == InteractableType.POND_GHAT && pondReady -> {
                    secondaryInteractLabel = stringResource(R.string.interact_details_chip)
                    secondaryInteractAction = onOpenPondDetails
                    secondaryTestTag = "interact_pond_details_button"
                }
                nearby?.type == InteractableType.CHICKEN_SITE && chickenReady -> {
                    secondaryInteractLabel = stringResource(R.string.interact_details_chip)
                    secondaryInteractAction = { onOpenShelterDetails(BuildingIds.CHICKEN_SHELTER) }
                    secondaryTestTag = "interact_shelter_details_button"
                }
                nearby?.type == InteractableType.COW_SITE && cowReady -> {
                    secondaryInteractLabel = stringResource(R.string.interact_details_chip)
                    secondaryInteractAction = { onOpenShelterDetails(BuildingIds.COW_SHED) }
                    secondaryTestTag = "interact_shelter_details_button"
                }
                primaryTestTag != "refuel_bike_button" &&
                    nearby?.type == InteractableType.FUEL_PUMP &&
                    !hud.isBoating -> {
                    secondaryInteractLabel = stringResource(R.string.bike_action_refuel)
                    secondaryInteractAction = onRefuelBike
                    secondaryTestTag = "refuel_bike_button"
                }
                primaryTestTag != "board_boat_button" &&
                    hud.isNearPondBoat &&
                    !hud.isBoating &&
                    !hud.isRidingBike -> {
                    secondaryInteractLabel = stringResource(R.string.boat_action_board_direct)
                    secondaryInteractAction = onBoardBoat
                    secondaryTestTag = "board_boat_button"
                }
                primaryTestTag != "board_canal_boat_button" &&
                    hud.isNearCanalBoat &&
                    !hud.isBoating &&
                    !hud.isRidingBike -> {
                    secondaryInteractLabel = stringResource(R.string.boat_action_board_canal)
                    secondaryInteractAction = onBoardCanalBoat
                    secondaryTestTag = "board_canal_boat_button"
                }
                nearby?.type == InteractableType.HOME_DOOR && !hud.isBoating && !hud.isRidingBike -> {
                    secondaryInteractLabel = stringResource(R.string.room_action_enter_house)
                    secondaryInteractAction = { onEnterRoom(RoomId.MAIN_HOUSE) }
                    secondaryTestTag = "hud_enter_house_chip"
                }
                nearby?.type == InteractableType.KITCHEN && !hud.isBoating && !hud.isRidingBike -> {
                    secondaryInteractLabel = stringResource(R.string.room_action_enter_kitchen)
                    secondaryInteractAction = { onEnterRoom(RoomId.KITCHEN) }
                    secondaryTestTag = "hud_enter_kitchen_chip"
                }
                hud.nearbyNpcId != null && nearby?.type != InteractableType.VILLAGER_NPC -> {
                    val talkId = hud.nearbyNpcId
                    secondaryInteractLabel = stringResource(R.string.interact_talk_chip)
                    secondaryInteractAction = { onTalkToNpc(talkId) }
                    secondaryTestTag = "interact_talk_npc_chip"
                }
            }

            ActionButtonsCluster(
                cameraMode = hud.activeCameraMode,
                isRunning = hud.isRunning,
                interactLabel = interactLabel,
                interactIcon = primaryIcon,
                interactTestTag = primaryTestTag,
                holdRepeatInteract = holdRepeatPrimary,
                onInteractRepeat = onUseFarmToolRepeat,
                onInteractRelease = onReleaseFarmTool,
                onInteractHoldWholePlot = if (directFarmAction != null) onUseFarmToolWholePlot else null,
                holdWholePlotLabel = if (directFarmAction != null) stringResource(R.string.cd_hold_whole_plot) else null,
                secondaryInteractLabel = secondaryInteractLabel,
                onSecondaryInteract = secondaryInteractAction,
                secondaryTestTag = secondaryTestTag,
                isBoating = hud.isBoating,
                onCastRod = onCastRod,
                onStepAshore = onStepAshore,
                onJump = { inputState.requestJump() },
                onToggleRun = onToggleRun,
                onSwitchCamera = onSwitchCamera,
                onCycleCameraDistance = onCycleCameraDistance,
                onInteract = primaryAction,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 4.dp, bottom = 6.dp)
                    .pointerInput(smartHud) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.any { it.pressed }) {
                                    smartHud.wakeControls()
                                }
                            }
                        }
                    }
                    .graphicsLayer { alpha = controlAlpha },
            )
        }

        // Live 3D Gate Arch Proximity Unlock Prompt
        val gateZoneId = hud.nearbyLockedGateZoneId
        val gateZoneDef = gateZoneId?.let { com.example.domain.ZoneCatalog.find(it) }
        if (gateZoneDef != null && liveFishing == null) {
            val meetsHouse = mainHouseLevel >= gateZoneDef.requiredHouseLevel
            val canAfford = moneyTaka >= gateZoneDef.costTaka
            val canUnlock = meetsHouse && canAfford
            val colors = MaterialTheme.colorScheme
            androidx.compose.material3.Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 84.dp, start = 16.dp, end = 16.dp)
                    .testTag("gate_unlock_prompt_card"),
                shape = RoundedCornerShape(18.dp),
                color = colors.surface.copy(alpha = 0.80f),
                contentColor = colors.onSurface,
                border = BorderStroke(1.2.dp, colors.tertiary.copy(alpha = 0.78f)),
                shadowElevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(
                                R.string.gate_prompt_locked_title,
                                stringResource(zoneTitleRes(gateZoneDef.zoneId)),
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurface,
                            fontWeight = FontWeight.Bold,
                        )
                        if (!meetsHouse) {
                            Text(
                                text = stringResource(
                                    R.string.zone_req_house_level,
                                    formatNumberLocalized(gateZoneDef.requiredHouseLevel, isBengali),
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.error,
                            )
                        }
                    }
                    androidx.compose.material3.Button(
                        onClick = { onUnlockZone(gateZoneDef.zoneId) },
                        enabled = canUnlock,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("gate_unlock_prompt_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = colors.tertiary,
                            contentColor = colors.onTertiary,
                        ),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.gate_prompt_unlock_action,
                                com.example.domain.InfiniteProgressionEngine.compactAmountLabel(gateZoneDef.costTaka, isBengali),
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

fun interactableTitleRes(type: InteractableType): Int = when (type) {
    InteractableType.HOME_DOOR -> R.string.interact_home_title
    InteractableType.FARMLAND, InteractableType.CROP_PLOT -> R.string.interact_farmland_title
    InteractableType.POND_GHAT -> R.string.interact_pond_title
    InteractableType.CHICKEN_SITE -> R.string.interact_chicken_title
    InteractableType.COW_SITE -> R.string.interact_cow_title
    InteractableType.TEA_STALL -> R.string.interact_tea_title
    InteractableType.MARKET_STALL -> R.string.interact_market_title
    InteractableType.MOSQUE -> R.string.interact_mosque_title
    InteractableType.SCHOOL -> R.string.interact_school_title
    InteractableType.VILLAGER_NPC -> R.string.interact_talk_chip
    InteractableType.KITCHEN -> R.string.interact_kitchen_title
    InteractableType.FUEL_PUMP -> R.string.interact_fuel_pump_title
    InteractableType.TUBE_WELL -> R.string.interact_well_title
    InteractableType.BENCH -> R.string.interact_bench_title
    InteractableType.MELA_GROUND -> R.string.interact_mela_title
    InteractableType.PET_COMPANION -> R.string.interact_pet_title
    InteractableType.HEALTH_CLINIC -> R.string.interact_clinic_title
}
