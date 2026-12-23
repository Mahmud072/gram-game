package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.CameraMode
import com.example.data.db.WeatherType
import com.example.domain.DayPeriod
import com.example.domain.FarmingBalance
import com.example.domain.MinimapProjection
import com.example.domain.ResolvedWaypoint
import com.example.domain.SeasonCalendar
import com.example.domain.SimulationHudSnapshot
import com.example.domain.formatGameClock
import com.example.domain.formatNumberLocalized
import com.example.ui.controls.CornerMinimapCard
import com.example.ui.theme.WaterAqua

/**
 * Modernized glassmorphic top HUD row:
 * - Top-left: `92x92 dp` North-Up minimap (or compact `48 dp` map icon when hidden in Settings)
 * - Top-middle: warm translucent status pill + optional active waypoint distance chip underneath
 * - Top-right: circular glass action buttons (FPS pill, photo/missions/bag or camera switch, pause)
 */
@Composable
fun HudTopBar(
    hud: SimulationHudSnapshot,
    moneyTaka: Long,
    energyCondition: Int,
    claimableMissionCount: Int,
    isBengali: Boolean,
    showMinimap: Boolean,
    activeWaypoint: ResolvedWaypoint?,
    readyWaypointIds: Set<String>,
    chickenBuilt: Boolean,
    cowBuilt: Boolean,
    onOpenExpandedMap: () -> Unit,
    onClearWaypoint: () -> Unit,
    onOpenPhotoMode: () -> Unit,
    onOpenMissions: () -> Unit,
    onOpenInventory: () -> Unit,
    onSwitchCamera: () -> Unit,
    onPause: () -> Unit,
    modifier: Modifier = Modifier,
    hasPhoneAlert: Boolean = false,
    onToggleSmartphone: () -> Unit = {},
    smartCleanHud: Boolean = true,
    isMenuExpanded: Boolean = false,
    onToggleMenu: () -> Unit = {},
    onDismissMenu: () -> Unit = {},
    playerLevel: Int = 1,
    xpProgressFraction: Float = 0f,
    onOpenExpansionHub: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val lowEnergy = energyCondition < SmartHudDefaults.LOW_ENERGY_THRESHOLD
    val lowFuel = hud.isRidingBike && hud.fuelPercent < SmartHudDefaults.LOW_FUEL_THRESHOLD_PCT
    val hasMenuAlert = claimableMissionCount > 0 ||
        hasPhoneAlert ||
        readyWaypointIds.isNotEmpty() ||
        SeasonCalendar.isHaatDay(hud.currentDay)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // Left anchor: North-Up minimap or compact 48dp map trigger when disabled in Settings
        Box(contentAlignment = Alignment.TopStart) {
            androidx.compose.animation.AnimatedVisibility(
                visible = showMinimap,
                enter = fadeIn(tween(220)) + expandHorizontally(tween(220)),
                exit = fadeOut(tween(180)) + shrinkHorizontally(tween(180)),
            ) {
                CornerMinimapCard(
                    playerX = hud.posX,
                    playerZ = hud.posZ,
                    yawDegrees = hud.yawDegrees,
                    bikeX = hud.bikeX,
                    bikeZ = hud.bikeZ,
                    isRidingBike = hud.isRidingBike,
                    npcDots = hud.npcDots,
                    activeWaypoint = activeWaypoint,
                    readyWaypointIds = readyWaypointIds,
                    chickenBuilt = chickenBuilt,
                    cowBuilt = cowBuilt,
                    onClick = onOpenExpandedMap,
                )
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = !showMinimap,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(120)),
            ) {
                HudCompactMapButton(
                    hasActiveWaypoint = activeWaypoint != null,
                    onClick = onOpenExpandedMap,
                )
            }
        }

        // Center-left stack: glassmorphic status pill + optional active destination chip
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            HudStatusPill(
                hud = hud,
                moneyTaka = moneyTaka,
                energyCondition = energyCondition,
                isBengali = isBengali,
                minimal = smartCleanHud,
                xpProgressFraction = xpProgressFraction,
                showXpHairline = smartCleanHud,
            )
            AnimatedVisibility(
                visible = smartCleanHud && (lowEnergy || lowFuel),
                enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                exit = fadeOut(tween(150)) + shrinkVertically(tween(150)),
            ) {
                HudCriticalWarningPill(
                    lowEnergy = lowEnergy,
                    lowFuel = lowFuel,
                )
            }
            AnimatedVisibility(
                visible = activeWaypoint != null,
                enter = fadeIn(tween(200)) + expandVertically(tween(200)),
                exit = fadeOut(tween(160)) + shrinkVertically(tween(160)),
            ) {
                activeWaypoint?.let { wp ->
                    HudActiveWaypointChip(
                        waypoint = wp,
                        isBengali = isBengali,
                        onOpenMap = onOpenExpandedMap,
                        onClear = onClearWaypoint,
                    )
                }
            }
        }

        // Right cluster: Smart Clean compact Menu+Pause (+ slide-down tray) or Classic full row
        if (smartCleanHud) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(modifier = Modifier.size(48.dp)) {
                        HudGlassCircleButton(
                            icon = if (isMenuExpanded) Icons.Default.Close else Icons.Default.Apps,
                            contentDesc = stringResource(R.string.cd_hud_menu_toggle),
                            testTagName = "hud_menu_button",
                            iconTint = if (isMenuExpanded || hasMenuAlert) colors.tertiary else colors.onSurface,
                            borderColor = if (isMenuExpanded || hasMenuAlert) {
                                colors.tertiary.copy(alpha = 0.85f)
                            } else {
                                colors.outline.copy(alpha = 0.62f)
                            },
                            onClick = onToggleMenu,
                        )
                        if (!isMenuExpanded && claimableMissionCount > 0) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(20.dp)
                                    .testTag("hud_menu_alert_badge"),
                                shape = CircleShape,
                                color = colors.tertiary,
                                border = BorderStroke(1.dp, colors.surface),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = formatNumberLocalized(claimableMissionCount.coerceAtMost(9), isBengali),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onTertiary,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                    )
                                }
                            }
                        } else if (!isMenuExpanded && hasMenuAlert) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 4.dp, end = 4.dp)
                                    .size(10.dp)
                                    .testTag("hud_menu_alert_dot"),
                                shape = CircleShape,
                                color = colors.tertiary,
                                border = BorderStroke(1.dp, colors.surface),
                            ) {}
                        }
                    }
                    HudGlassCircleButton(
                        icon = Icons.Default.Pause,
                        contentDesc = stringResource(R.string.cd_pause),
                        testTagName = "pause_button",
                        iconTint = colors.onSurface,
                        borderColor = colors.outline.copy(alpha = 0.60f),
                        iconSizeDp = 24,
                        onClick = onPause,
                    )
                }

                HudExpandableMenuTray(
                    visible = isMenuExpanded,
                    hud = hud,
                    claimableMissionCount = claimableMissionCount,
                    hasPhoneAlert = hasPhoneAlert,
                    isBengali = isBengali,
                    onDismiss = onDismissMenu,
                    onToggleSmartphone = onToggleSmartphone,
                    onOpenMissions = onOpenMissions,
                    onOpenInventory = onOpenInventory,
                    onOpenPhotoMode = onOpenPhotoMode,
                    onSwitchCamera = onSwitchCamera,
                    playerLevel = playerLevel,
                    onOpenExpansionHub = onOpenExpansionHub,
                )
            }
        } else {
            HudTopActionButtons(
                fpsEstimate = hud.fpsEstimate,
                isRidingBike = hud.isRidingBike,
                activeCameraMode = hud.activeCameraMode,
                claimableMissionCount = claimableMissionCount,
                isBengali = isBengali,
                onOpenPhotoMode = onOpenPhotoMode,
                onOpenMissions = onOpenMissions,
                onOpenInventory = onOpenInventory,
                onSwitchCamera = onSwitchCamera,
                onPause = onPause,
                hasPhoneAlert = hasPhoneAlert,
                onToggleSmartphone = onToggleSmartphone,
            )
        }
    }
}

@Composable
private fun HudGlassPillBrush(): Brush {
    val colors = MaterialTheme.colorScheme
    return Brush.verticalGradient(
        colors = listOf(
            colors.surfaceContainerHigh.copy(alpha = 0.72f),
            colors.surface.copy(alpha = 0.60f),
        ),
    )
}

@Composable
fun HudStatusPill(
    hud: SimulationHudSnapshot,
    moneyTaka: Long,
    energyCondition: Int,
    isBengali: Boolean,
    modifier: Modifier = Modifier,
    minimal: Boolean = false,
    xpProgressFraction: Float = 0f,
    showXpHairline: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val clampedEnergy = energyCondition.coerceIn(0, FarmingBalance.ENERGY_MAX)
    val energyFrac = clampedEnergy.toFloat() / FarmingBalance.ENERGY_MAX.toFloat()
    val energyColor = energyTintFor(clampedEnergy)
    val glassBrush = HudGlassPillBrush()

    Surface(
        modifier = modifier.testTag("hud_status_bar"),
        shape = RoundedCornerShape(24.dp),
        color = colors.surface.copy(alpha = 0.56f),
        contentColor = colors.onSurface,
        border = BorderStroke(
            1.dp,
            Brush.horizontalGradient(
                listOf(
                    colors.tertiary.copy(alpha = 0.62f),
                    colors.primary.copy(alpha = 0.42f),
                )
            ),
        ),
        shadowElevation = 6.dp,
    ) {
        Column(modifier = Modifier.background(glassBrush)) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            // Money
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.AccountBalanceWallet,
                    contentDescription = stringResource(R.string.cd_money),
                    tint = colors.tertiary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(
                        R.string.hud_taka_format,
                        formatNumberLocalized(moneyTaka, isBengali),
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.tertiary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }

            // Energy + progress bar
            Row(
                modifier = Modifier.testTag("hud_energy_chip"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Bolt,
                    contentDescription = stringResource(R.string.cd_energy),
                    tint = energyColor,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = formatNumberLocalized(clampedEnergy, isBengali),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Box(
                    modifier = Modifier
                        .width(28.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(colors.surfaceVariant.copy(alpha = 0.90f)),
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

            // Subtle vertical hairline divider between vitals and world clock
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(14.dp)
                    .background(colors.outlineVariant.copy(alpha = 0.70f)),
            )

            if (!minimal) {
                // Day
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarToday,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(
                            R.string.hud_day_format,
                            formatNumberLocalized(hud.currentDay, isBengali),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                    )
                }

                // Season badge
                val season = SeasonCalendar.seasonForDay(hud.currentDay)
                Surface(
                    modifier = Modifier.testTag("hud_season_chip"),
                    shape = RoundedCornerShape(10.dp),
                    color = colors.primaryContainer.copy(alpha = 0.85f),
                    contentColor = colors.onPrimaryContainer,
                    border = BorderStroke(0.75.dp, colors.primary.copy(alpha = 0.50f)),
                ) {
                    Text(
                        text = stringResource(seasonNameRes(season)),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onPrimaryContainer,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }

                // Optional Haat day badge
                if (SeasonCalendar.isHaatDay(hud.currentDay)) {
                    Surface(
                        modifier = Modifier.testTag("hud_haat_badge"),
                        shape = RoundedCornerShape(10.dp),
                        color = colors.tertiary,
                    ) {
                        Text(
                            text = stringResource(R.string.hud_haat_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onTertiary,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            // Clock
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = stringResource(R.string.cd_time),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = formatGameClock(hud.timeOfDayMinutes, isBengali),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                )
            }

            if (!minimal) {
                // Weather
                val weatherIcon = when {
                    hud.weather == WeatherType.RAINY -> Icons.Default.WaterDrop
                    hud.weather == WeatherType.CLOUDY -> Icons.Default.Cloud
                    hud.dayPeriod == DayPeriod.NIGHT -> Icons.Default.NightsStay
                    else -> Icons.Default.WbSunny
                }
                val weatherTint = when (hud.weather) {
                    WeatherType.RAINY -> colors.onPrimaryContainer
                    WeatherType.CLOUDY -> colors.onSurfaceVariant
                    WeatherType.SUNNY -> colors.tertiary
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = weatherIcon,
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
                            },
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
        if (showXpHairline) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(colors.surfaceVariant.copy(alpha = 0.50f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(xpProgressFraction.coerceIn(0f, 1f))
                        .background(colors.tertiary),
                )
            }
        }
        }
    }
}

/**
 * Slim active-waypoint distance chip. Both the open-map body and the clear `×` button
 * preserve full `48.dp` accessible touch targets around a crisp `32.dp` visual glass pill.
 */
@Composable
fun HudActiveWaypointChip(
    waypoint: ResolvedWaypoint,
    isBengali: Boolean,
    onOpenMap: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val name = stringResource(waypointNameRes(waypoint.id))
    val distText = stringResource(
        R.string.map_distance_meters,
        formatNumberLocalized(MinimapProjection.roundedMeters(waypoint.distanceMeters), isBengali),
    )
    val openDesc = stringResource(R.string.cd_waypoint_open_map, name, distText)

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("hud_waypoint_chip"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(
                    role = Role.Button,
                    onClickLabel = openDesc,
                    onClick = onOpenMap,
                )
                .semantics {
                    role = Role.Button
                    contentDescription = openDesc
                }
                .testTag("hud_waypoint_open_button"),
            contentAlignment = Alignment.CenterStart,
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.tertiaryContainer.copy(alpha = 0.86f),
                contentColor = colors.onTertiaryContainer,
                border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.78f)),
                shadowElevation = 3.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Navigation,
                        contentDescription = null,
                        tint = colors.tertiary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "$name • $distText",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onTertiaryContainer,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 200.dp),
                    )
                }
            }
        }
        IconButton(
            onClick = onClear,
            modifier = Modifier.testTag("hud_waypoint_clear_button"),
        ) {
            Surface(
                shape = CircleShape,
                color = colors.surface.copy(alpha = 0.80f),
                contentColor = colors.onSurface,
                border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.60f)),
                modifier = Modifier.size(28.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.cd_waypoint_clear),
                        tint = colors.onSurface,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HudCompactMapButton(
    hasActiveWaypoint: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    HudGlassCircleButton(
        icon = Icons.Default.Map,
        contentDesc = stringResource(R.string.cd_minimap_open),
        testTagName = "hud_open_map_button",
        iconTint = if (hasActiveWaypoint) colors.tertiary else colors.onSurface,
        borderColor = if (hasActiveWaypoint) colors.tertiary.copy(alpha = 0.82f) else colors.outline.copy(alpha = 0.62f),
        onClick = onClick,
    )
}

@Composable
fun HudTopActionButtons(
    fpsEstimate: Int,
    isRidingBike: Boolean,
    activeCameraMode: CameraMode,
    claimableMissionCount: Int,
    isBengali: Boolean,
    onOpenPhotoMode: () -> Unit,
    onOpenMissions: () -> Unit,
    onOpenInventory: () -> Unit,
    onSwitchCamera: () -> Unit,
    onPause: () -> Unit,
    modifier: Modifier = Modifier,
    hasPhoneAlert: Boolean = false,
    onToggleSmartphone: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val defaultBorder = colors.outline.copy(alpha = 0.60f)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (fpsEstimate > 0) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surface.copy(alpha = 0.56f),
                contentColor = colors.onSurface,
                border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.55f)),
            ) {
                Text(
                    text = stringResource(
                        R.string.hud_fps_format,
                        formatNumberLocalized(fpsEstimate, isBengali),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    maxLines = 1,
                )
            }
        }
        if (!isRidingBike) {
            Box(modifier = Modifier.size(48.dp)) {
                HudGlassCircleButton(
                    icon = Icons.Default.Smartphone,
                    contentDesc = stringResource(R.string.cd_open_phone),
                    testTagName = "hud_phone_button",
                    iconTint = WaterAqua,
                    borderColor = if (hasPhoneAlert) colors.tertiary.copy(alpha = 0.85f) else defaultBorder,
                    onClick = onToggleSmartphone,
                )
                if (hasPhoneAlert) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 4.dp, end = 4.dp)
                            .size(9.dp),
                        shape = CircleShape,
                        color = colors.tertiary,
                        border = BorderStroke(1.dp, colors.surface),
                    ) {}
                }
            }
            HudGlassCircleButton(
                icon = Icons.Default.CameraAlt,
                contentDesc = stringResource(R.string.cd_photo_mode),
                testTagName = "photo_mode_button",
                iconTint = colors.onSurface,
                borderColor = defaultBorder,
                onClick = onOpenPhotoMode,
            )
            Box(modifier = Modifier.size(48.dp)) {
                HudGlassCircleButton(
                    icon = Icons.Default.EmojiEvents,
                    contentDesc = stringResource(R.string.cd_missions),
                    testTagName = "missions_button",
                    iconTint = colors.tertiary,
                    borderColor = if (claimableMissionCount > 0) colors.tertiary else defaultBorder,
                    onClick = onOpenMissions,
                )
                if (claimableMissionCount > 0) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(20.dp),
                        shape = CircleShape,
                        color = colors.tertiary,
                        border = BorderStroke(1.dp, colors.surface),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = formatNumberLocalized(claimableMissionCount.coerceAtMost(9), isBengali),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onTertiary,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            HudGlassCircleButton(
                icon = Icons.Default.Inventory2,
                contentDesc = stringResource(R.string.cd_inventory),
                testTagName = "inventory_button",
                iconTint = colors.tertiary,
                borderColor = defaultBorder,
                onClick = onOpenInventory,
            )
        } else {
            val glassBrush = HudGlassPillBrush()
            Surface(
                onClick = onSwitchCamera,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("camera_switch_button"),
                shape = CircleShape,
                color = colors.surface.copy(alpha = 0.64f),
                contentColor = colors.onSurface,
                border = BorderStroke(1.dp, defaultBorder),
                shadowElevation = 4.dp,
            ) {
                Column(
                    modifier = Modifier.background(glassBrush),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Cameraswitch,
                        contentDescription = stringResource(R.string.cd_switch_camera),
                        tint = colors.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(
                            if (activeCameraMode == CameraMode.FIRST_PERSON) {
                                R.string.hud_cam_1p
                            } else {
                                R.string.hud_cam_3p
                            },
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurface,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
        }
        HudGlassCircleButton(
            icon = Icons.Default.Pause,
            contentDesc = stringResource(R.string.cd_pause),
            testTagName = "pause_button",
            iconTint = colors.onSurface,
            borderColor = defaultBorder,
            iconSizeDp = 24,
            onClick = onPause,
        )
    }
}

@Composable
private fun HudGlassCircleButton(
    icon: ImageVector,
    contentDesc: String,
    testTagName: String,
    iconTint: Color,
    borderColor: Color,
    onClick: () -> Unit,
    iconSizeDp: Int = 21,
) {
    val glassBrush = HudGlassPillBrush()
    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .testTag(testTagName),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.64f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 4.dp,
    ) {
        Box(
            modifier = Modifier.background(glassBrush),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = iconTint,
                modifier = Modifier.size(iconSizeDp.dp),
            )
        }
    }
}
