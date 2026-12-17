package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Phishing
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AnimalEntity
import com.example.data.db.AnimalType
import com.example.data.db.AppLanguage
import com.example.data.db.BuildingEntity
import com.example.data.db.CameraMode
import com.example.data.db.ConstructionStatus
import com.example.data.db.CropPlotEntity
import com.example.data.db.CropType
import com.example.data.db.InventoryEntity
import com.example.data.db.WeatherType
import com.example.domain.AnimalZones
import com.example.domain.BuildingIds
import com.example.domain.CropGrowthEngine
import com.example.domain.DayPeriod
import com.example.domain.FarmingBalance
import com.example.domain.GameCatalog
import com.example.domain.InteractableType
import com.example.domain.ItemIds
import com.example.domain.LiveFishingHudState
import com.example.domain.LiveFishingPhase
import com.example.domain.NpcDialogueCatalog
import com.example.domain.PlotQuickAction
import com.example.domain.SeasonCalendar
import com.example.domain.SimulationHudSnapshot
import com.example.domain.SubCellAction
import com.example.domain.SubCellFarmingEngine
import com.example.domain.formatGameClock
import com.example.domain.formatNumberLocalized
import com.example.engine.input.TouchInputState
import com.example.ui.controls.ActionButtonsCluster
import com.example.ui.controls.CameraLookPad
import com.example.ui.controls.LiveFishingHudOverlay
import com.example.ui.controls.ToolbeltBar
import com.example.ui.controls.VirtualJoystick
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
    onReleaseFarmTool: () -> Unit = {},
    onFishingButtonHeld: (Boolean) -> Unit = {},
    onCancelLiveFishing: () -> Unit = {},
) {
    val isBengali = language == AppLanguage.BENGALI
    val clampedEnergy = energyCondition.coerceIn(0, FarmingBalance.ENERGY_MAX)
    val energyFrac = clampedEnergy.toFloat() / FarmingBalance.ENERGY_MAX.toFloat()
    val energyColor = energyTintFor(clampedEnergy)

    Box(modifier = modifier.fillMaxSize()) {
        // Full right-side camera drag pad beneath buttons (allows sweeping view without conflicts)
        CameraLookPad(
            inputState = inputState,
            contentDescriptionText = stringResource(R.string.cd_camera_pad),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxWidth(0.62f)
                .fillMaxHeight(),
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

        // Safe-area anchored HUD chrome
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            // Top bar laid out as a single responsive row (hidden during live 3D fishing to keep the water unobstructed)
            if (liveFishing == null) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Top-left compact status pill: Money, Energy, Day, Clock, Weather
                Surface(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = 10.dp)
                        .testTag("hud_status_bar"),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.68f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.50f)),
                ) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Default.AccountBalanceWallet,
                                contentDescription = stringResource(R.string.cd_money),
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(
                                    R.string.hud_taka_format,
                                    formatNumberLocalized(moneyTaka, isBengali),
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.tertiary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }

                        Row(
                            modifier = Modifier.testTag("hud_energy_chip"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Default.Bolt,
                                contentDescription = stringResource(R.string.cd_energy),
                                tint = energyColor,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = formatNumberLocalized(clampedEnergy, isBengali),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                            Box(
                                modifier = Modifier
                                    .width(28.dp)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(energyFrac)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(energyColor),
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Default.CalendarToday,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(
                                    R.string.hud_day_format,
                                    formatNumberLocalized(hud.currentDay, isBengali),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }

                        val season = SeasonCalendar.seasonForDay(hud.currentDay)
                        Surface(
                            modifier = Modifier.testTag("hud_season_chip"),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                        ) {
                            Text(
                                text = stringResource(seasonNameRes(season)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }

                        if (SeasonCalendar.isHaatDay(hud.currentDay)) {
                            Surface(
                                modifier = Modifier.testTag("hud_haat_badge"),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.tertiary,
                            ) {
                                Text(
                                    text = stringResource(R.string.hud_haat_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiary,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Default.Schedule,
                                contentDescription = stringResource(R.string.cd_time),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = formatGameClock(hud.timeOfDayMinutes, isBengali),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }

                        val weatherIcon = when {
                            hud.weather == WeatherType.RAINY -> Icons.Default.WaterDrop
                            hud.weather == WeatherType.CLOUDY -> Icons.Default.Cloud
                            hud.dayPeriod == DayPeriod.NIGHT -> Icons.Default.NightsStay
                            else -> Icons.Default.WbSunny
                        }
                        val weatherTint = when (hud.weather) {
                            WeatherType.RAINY -> MaterialTheme.colorScheme.onPrimaryContainer
                            WeatherType.CLOUDY -> MaterialTheme.colorScheme.onSurfaceVariant
                            WeatherType.SUNNY -> MaterialTheme.colorScheme.tertiary
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                weatherIcon,
                                contentDescription = stringResource(R.string.cd_weather),
                                tint = weatherTint,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(
                                    when (hud.weather) {
                                        WeatherType.SUNNY -> R.string.weather_sunny
                                        WeatherType.CLOUDY -> R.string.weather_cloudy
                                        WeatherType.RAINY -> R.string.weather_rainy
                                    }
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Top-right: subtle FPS pill (once measured), Inventory button, Pause button (Market is in-world only)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (hud.fpsEstimate > 0) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.50f),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.hud_fps_format,
                                    formatNumberLocalized(hud.fpsEstimate, isBengali),
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                maxLines = 1,
                            )
                        }
                    }
                    Surface(
                        onClick = onOpenPhotoMode,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("photo_mode_button"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.68f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.CameraAlt,
                                contentDescription = stringResource(R.string.cd_photo_mode),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }
                    Box(modifier = Modifier.size(48.dp)) {
                        Surface(
                            onClick = onOpenMissions,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("missions_button"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.68f),
                            border = BorderStroke(
                                1.dp,
                                if (claimableMissionCount > 0) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                                },
                            ),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.EmojiEvents,
                                    contentDescription = stringResource(R.string.cd_missions),
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        if (claimableMissionCount > 0) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(20.dp),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.tertiary,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.surface),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = formatNumberLocalized(claimableMissionCount.coerceAtMost(9), isBengali),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiary,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    Surface(
                        onClick = onOpenInventory,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("inventory_button"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.68f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Inventory2,
                                contentDescription = stringResource(R.string.cd_inventory),
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Surface(
                        onClick = onPause,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("pause_button"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.68f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Pause,
                                contentDescription = stringResource(R.string.cd_pause),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
            }

            // Bottom-left: Virtual Joystick (kept mounted during live fishing so steering remains responsive in AIMING)
            val dimJoystick = liveFishing != null && liveFishing.phase != LiveFishingPhase.AIMING
            VirtualJoystick(
                inputState = inputState,
                contentDescriptionText = stringResource(R.string.cd_joystick),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 8.dp, bottom = 6.dp)
                    .alpha(if (dimJoystick) 0.28f else 1f),
            )

            if (liveFishing != null) {
                LiveFishingHudOverlay(
                    state = liveFishing,
                    onButtonHeld = onFishingButtonHeld,
                    onCancel = onCancelLiveFishing,
                )
                return@Box
            }

            // Bottom-center: 7-slot scrollable toolbelt (hidden while steering the dingi boat)
            if (!hud.isBoating) {
                ToolbeltBar(
                    selectedToolId = selectedToolId,
                    selectedSeedCrop = selectedSeedCrop,
                    inventory = inventory,
                    hasSteelHoe = hasSteelHoe,
                    hasLargeWateringCan = hasLargeWateringCan,
                    isBengali = isBengali,
                    onSelectTool = onSelectTool,
                    onCycleSeedCrop = onCycleSeedCrop,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 164.dp, end = 150.dp, bottom = 6.dp),
                )
            }

            // Bottom-right: Jump, Run, Camera Switch, TPS Zoom, Contextual Interact (+ Details chip)
            val nearby = hud.nearbyInteractable
            val nearbyPlotId = if (nearby?.type == InteractableType.CROP_PLOT) nearby.plotId else null
            val nearbyPlot = nearbyPlotId?.let { id -> cropPlots.firstOrNull { it.plotId == id } }
            val pondReady = animals.any { it.animalType == AnimalType.POND_FISH_BATCH && it.productionReady }
            val chickenBuilt = buildings.firstOrNull { it.buildingId == BuildingIds.CHICKEN_SHELTER }
                ?.constructionStatus == ConstructionStatus.BUILT
            val chickenReady = chickenBuilt && animals.any {
                it.zoneId == AnimalZones.CHICKEN_SHELTER && it.productionReady
            }
            val cowBuilt = buildings.firstOrNull { it.buildingId == BuildingIds.COW_SHED }
                ?.constructionStatus == ConstructionStatus.BUILT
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
                holdRepeatInteract = holdRepeatPrimary,
                onInteractRepeat = onUseFarmToolRepeat,
                onInteractRelease = onReleaseFarmTool,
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
                    .padding(end = 4.dp, bottom = 6.dp),
            )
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
}
