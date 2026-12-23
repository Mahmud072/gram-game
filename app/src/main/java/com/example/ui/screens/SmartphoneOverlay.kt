package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AnimalEntity
import com.example.data.db.BikeColors
import com.example.data.db.BuildingEntity
import com.example.data.db.CropPlotEntity
import com.example.data.db.InventoryEntity
import com.example.data.db.MissionEntity
import com.example.data.db.VehicleStateEntity
import com.example.data.db.WeatherType
import com.example.domain.DayPeriod
import com.example.domain.MinimapProjection
import com.example.domain.SeasonCalendar
import com.example.domain.SimulationHudSnapshot
import com.example.domain.SmartphoneApp
import com.example.domain.formatGameClock
import com.example.domain.formatNumberLocalized
import com.example.ui.controls.computeReadyWaypointIds
import com.example.ui.theme.BikePaintCobalt
import com.example.ui.theme.BikePaintCrimson
import com.example.ui.theme.BikePaintEmerald
import com.example.ui.theme.BikePaintObsidian
import com.example.ui.theme.TiroBanglaFontFamily
import com.example.ui.theme.WaterAqua

/**
 * Right-docked, unpaused in-game smartphone overlay (`<= 40%` width) so the live 3D village
 * continues animating clearly on the left. Pointer taps and drags are absorbed strictly inside
 * the phone chassis without darkening or blocking the open left-side scene.
 */
@Composable
fun SmartphoneOverlay(
    activeApp: SmartphoneApp,
    hud: SimulationHudSnapshot,
    bike: VehicleStateEntity,
    cropPlots: List<CropPlotEntity>,
    animals: List<AnimalEntity>,
    buildings: List<BuildingEntity>,
    missions: List<MissionEntity>,
    inventory: List<InventoryEntity>,
    claimableMissionCount: Int,
    activeWaypointId: String,
    isBengali: Boolean,
    onSelectApp: (SmartphoneApp) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onOpenFullMap: () -> Unit,
    onSelectWaypoint: (String) -> Unit,
    onClearWaypoint: () -> Unit,
    onCallBike: () -> Unit,
    onSelectBikeColor: (String) -> Unit,
    onClaimMission: (String) -> Unit,
    onOpenPhotoMode: () -> Unit,
    modifier: Modifier = Modifier,
    backEnabled: Boolean = true,
) {
    BackHandler(enabled = backEnabled, onBack = onBack)

    val colors = MaterialTheme.colorScheme
    val readyIds = remember(cropPlots, animals, buildings) {
        computeReadyWaypointIds(cropPlots, animals, buildings)
    }
    val ownedCounts = remember(inventory) {
        inventory.associate { it.itemId to it.quantity }
    }
    val bikeDistanceMeters = remember(hud.posX, hud.posZ, hud.bikeX, hud.bikeZ) {
        MinimapProjection.distance2D(hud.posX, hud.posZ, hud.bikeX, hud.bikeZ)
    }
    val currentSeason = remember(hud.currentDay) {
        SeasonCalendar.seasonForDay(hud.currentDay)
    }
    val isHaatDay = remember(hud.currentDay) {
        SeasonCalendar.isHaatDay(hud.currentDay)
    }

    val wallpaperBrush = Brush.verticalGradient(
        colors = listOf(
            colors.surfaceContainerHigh.copy(alpha = 0.92f),
            colors.surface.copy(alpha = 0.94f),
            colors.primaryContainer.copy(alpha = 0.45f),
        ),
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(end = 14.dp, top = 8.dp, bottom = 8.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.40f)
                .widthIn(min = 252.dp, max = 312.dp)
                .fillMaxHeight(0.96f)
                .heightIn(max = 336.dp)
                .pointerInput(Unit) {
                    detectTapGestures { /* absorb taps so HUD behind phone is not triggered */ }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ -> change.consume() }
                }
                .testTag("smartphone_overlay"),
            shape = RoundedCornerShape(26.dp),
            color = colors.background.copy(alpha = 0.90f),
            contentColor = colors.onBackground,
            border = BorderStroke(2.dp, colors.outline.copy(alpha = 0.86f)),
            shadowElevation = 14.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(5.dp)
                    .clip(RoundedCornerShape(21.dp))
                    .background(wallpaperBrush),
            ) {
                SmartphoneStatusBar(
                    timeOfDayMinutes = hud.timeOfDayMinutes,
                    weather = hud.weather,
                    dayPeriod = hud.dayPeriod,
                    isBengali = isBengali,
                )

                SmartphoneHeader(
                    activeApp = activeApp,
                    currentDay = hud.currentDay,
                    seasonName = stringResource(seasonNameRes(currentSeason)),
                    isBengali = isBengali,
                    onBack = onBack,
                    onClose = onClose,
                )

                HorizontalDivider(
                    color = colors.outlineVariant.copy(alpha = 0.45f),
                    modifier = Modifier.padding(horizontal = 10.dp),
                )

                AnimatedContent(
                    targetState = activeApp,
                    transitionSpec = {
                        fadeIn(tween(150)) togetherWith fadeOut(tween(110))
                    },
                    label = "smartphone_app_content",
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) { app ->
                    when (app) {
                        SmartphoneApp.HOME -> SmartphoneHomeGrid(
                            hud = hud,
                            bikeColorId = bike.colorId,
                            bikeDistanceMeters = bikeDistanceMeters,
                            hasActiveWaypoint = activeWaypointId.isNotEmpty(),
                            isHaatDay = isHaatDay,
                            alertCount = claimableMissionCount + readyIds.size,
                            isBengali = isBengali,
                            onSelectApp = onSelectApp,
                        )
                        SmartphoneApp.MAP -> PhoneMapApp(
                            hud = hud,
                            cropPlots = cropPlots,
                            animals = animals,
                            buildings = buildings,
                            activeWaypointId = activeWaypointId,
                            isBengali = isBengali,
                            onOpenFullMap = onOpenFullMap,
                            onSelectWaypoint = onSelectWaypoint,
                            onClearWaypoint = onClearWaypoint,
                        )
                        SmartphoneApp.CALL_BIKE -> PhoneCallBikeApp(
                            hud = hud,
                            bike = bike,
                            bikeDistanceMeters = bikeDistanceMeters,
                            isBikePinned = activeWaypointId == com.example.domain.WaypointIds.BIKE,
                            isBengali = isBengali,
                            onCallBike = onCallBike,
                            onTogglePinBike = { onSelectWaypoint(com.example.domain.WaypointIds.BIKE) },
                        )
                        SmartphoneApp.WEATHER -> PhoneWeatherApp(
                            hud = hud,
                            isBengali = isBengali,
                        )
                        SmartphoneApp.MARKET -> PhoneMarketApp(
                            currentDay = hud.currentDay,
                            ownedCounts = ownedCounts,
                            isBengali = isBengali,
                            onRouteToMarket = { onSelectWaypoint(com.example.domain.WaypointIds.MARKET) },
                        )
                        SmartphoneApp.MISSIONS -> PhoneMissionsApp(
                            missions = missions,
                            readyWaypointIds = readyIds,
                            isBengali = isBengali,
                            onClaimMission = onClaimMission,
                            onRouteToReady = { waypointId -> onSelectWaypoint(waypointId) },
                        )
                        SmartphoneApp.GARAGE -> PhoneGarageApp(
                            hud = hud,
                            bike = bike,
                            bikeDistanceMeters = bikeDistanceMeters,
                            isBengali = isBengali,
                            onSelectBikeColor = onSelectBikeColor,
                            onOpenCallBike = { onSelectApp(SmartphoneApp.CALL_BIKE) },
                            onOpenPhotoMode = onOpenPhotoMode,
                        )
                    }
                }

                // Slim decorative gesture indicator matching modern Android handsets
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(46.dp)
                            .height(3.5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(colors.onSurfaceVariant.copy(alpha = 0.42f)),
                    )
                }
            }
        }
    }
}

@Composable
private fun SmartphoneStatusBar(
    timeOfDayMinutes: Float,
    weather: WeatherType,
    dayPeriod: DayPeriod,
    isBengali: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.background.copy(alpha = 0.42f))
            .padding(horizontal = 12.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = formatGameClock(timeOfDayMinutes, isBengali),
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .width(34.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(50))
                .background(colors.outline.copy(alpha = 0.65f)),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = phoneWeatherIcon(weather, dayPeriod),
                contentDescription = null,
                tint = phoneWeatherTint(weather),
                modifier = Modifier.size(12.dp),
            )
            Icon(
                imageVector = Icons.Default.BatteryFull,
                contentDescription = null,
                tint = colors.onPrimaryContainer,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
private fun SmartphoneHeader(
    activeApp: SmartphoneApp,
    currentDay: Int,
    seasonName: String,
    isBengali: Boolean,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isHome = activeApp == SmartphoneApp.HOME
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(start = if (isHome) 12.dp else 2.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isHome) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("phone_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_phone_back),
                    tint = colors.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(phoneAppTitleRes(activeApp)),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = TiroBanglaFontFamily),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isHome) {
                Text(
                    text = stringResource(
                        R.string.phone_home_subtitle,
                        formatNumberLocalized(currentDay, isBengali),
                        seasonName,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier.testTag("phone_close_button"),
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.cd_phone_close),
                tint = colors.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SmartphoneHomeGrid(
    hud: SimulationHudSnapshot,
    bikeColorId: String,
    bikeDistanceMeters: Float,
    hasActiveWaypoint: Boolean,
    isHaatDay: Boolean,
    alertCount: Int,
    isBengali: Boolean,
    onSelectApp: (SmartphoneApp) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val bikeDistLabel = stringResource(
        R.string.map_distance_meters,
        formatNumberLocalized(MinimapProjection.roundedMeters(bikeDistanceMeters), isBengali),
    )
    val weatherLabel = stringResource(weatherLabelRes(hud.weather))
    val marketSub = if (isHaatDay) stringResource(R.string.hud_haat_badge) else stringResource(R.string.phone_app_market_sub)
    val mapSub = if (hasActiveWaypoint) stringResource(R.string.phone_app_map_active) else stringResource(R.string.phone_app_map_sub)
    val missionsSub = if (alertCount > 0) {
        stringResource(R.string.phone_alerts_count, formatNumberLocalized(alertCount, isBengali))
    } else {
        stringResource(R.string.phone_app_missions_sub)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("smartphone_home_grid"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PhoneAppTile(
                app = SmartphoneApp.MAP,
                icon = Icons.Default.Map,
                accent = colors.onPrimaryContainer,
                badgeColor = if (hasActiveWaypoint) colors.tertiary else null,
                subtitle = mapSub,
                onClick = { onSelectApp(SmartphoneApp.MAP) },
                modifier = Modifier.weight(1f),
            )
            PhoneAppTile(
                app = SmartphoneApp.CALL_BIKE,
                icon = Icons.Default.TwoWheeler,
                accent = WaterAqua,
                badgeColor = null,
                subtitle = bikeDistLabel,
                onClick = { onSelectApp(SmartphoneApp.CALL_BIKE) },
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PhoneAppTile(
                app = SmartphoneApp.WEATHER,
                icon = phoneWeatherIcon(hud.weather, hud.dayPeriod),
                accent = phoneWeatherTint(hud.weather),
                badgeColor = null,
                subtitle = weatherLabel,
                onClick = { onSelectApp(SmartphoneApp.WEATHER) },
                modifier = Modifier.weight(1f),
            )
            PhoneAppTile(
                app = SmartphoneApp.MARKET,
                icon = Icons.Default.Storefront,
                accent = colors.tertiary,
                badgeColor = if (isHaatDay) colors.tertiary else null,
                subtitle = marketSub,
                onClick = { onSelectApp(SmartphoneApp.MARKET) },
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PhoneAppTile(
                app = SmartphoneApp.MISSIONS,
                icon = Icons.Default.EmojiEvents,
                accent = colors.tertiary,
                badgeColor = if (alertCount > 0) colors.tertiary else null,
                subtitle = missionsSub,
                onClick = { onSelectApp(SmartphoneApp.MISSIONS) },
                modifier = Modifier.weight(1f),
            )
            PhoneAppTile(
                app = SmartphoneApp.GARAGE,
                icon = Icons.Default.Palette,
                accent = colors.onSecondaryContainer,
                badgeColor = bikePaintColorFor(bikeColorId),
                subtitle = stringResource(bikeColorNameRes(bikeColorId)),
                onClick = { onSelectApp(SmartphoneApp.GARAGE) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PhoneAppTile(
    app: SmartphoneApp,
    icon: ImageVector,
    accent: Color,
    badgeColor: Color?,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(phoneAppTitleRes(app))
    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 66.dp)
            .semantics { contentDescription = "$label, $subtitle" }
            .testTag("phone_app_${app.name.lowercase()}"),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerHigh.copy(alpha = 0.84f),
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.48f)),
        shadowElevation = 2.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            if (badgeColor != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(badgeColor),
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.18f),
                    contentColor = colors.onSurface,
                    modifier = Modifier.size(28.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@StringRes
fun phoneAppTitleRes(app: SmartphoneApp): Int = when (app) {
    SmartphoneApp.HOME -> R.string.phone_title
    SmartphoneApp.MAP -> R.string.phone_app_map
    SmartphoneApp.CALL_BIKE -> R.string.phone_app_call_bike
    SmartphoneApp.WEATHER -> R.string.phone_app_weather
    SmartphoneApp.MARKET -> R.string.phone_app_market
    SmartphoneApp.MISSIONS -> R.string.phone_app_missions
    SmartphoneApp.GARAGE -> R.string.phone_app_garage
}

@StringRes
internal fun weatherLabelRes(weather: WeatherType): Int = when (weather) {
    WeatherType.SUNNY -> R.string.weather_sunny
    WeatherType.CLOUDY -> R.string.weather_cloudy
    WeatherType.RAINY -> R.string.weather_rainy
}

internal fun phoneWeatherIcon(weather: WeatherType, dayPeriod: DayPeriod): ImageVector = when {
    weather == WeatherType.RAINY -> Icons.Default.WaterDrop
    weather == WeatherType.CLOUDY -> Icons.Default.Cloud
    dayPeriod == DayPeriod.NIGHT -> Icons.Default.NightsStay
    else -> Icons.Default.WbSunny
}

@Composable
internal fun phoneWeatherTint(weather: WeatherType): Color {
    val colors = MaterialTheme.colorScheme
    return when (weather) {
        WeatherType.RAINY -> WaterAqua
        WeatherType.CLOUDY -> colors.onSurfaceVariant
        WeatherType.SUNNY -> colors.tertiary
    }
}

internal fun bikePaintColorFor(colorId: String): Color = when (BikeColors.normalize(colorId)) {
    BikeColors.COBALT -> BikePaintCobalt
    BikeColors.OBSIDIAN -> BikePaintObsidian
    BikeColors.EMERALD -> BikePaintEmerald
    else -> BikePaintCrimson
}
