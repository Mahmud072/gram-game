package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AnimalEntity
import com.example.data.db.BuildingEntity
import com.example.data.db.ConstructionStatus
import com.example.data.db.CropPlotEntity
import com.example.data.db.VehicleStateEntity
import com.example.domain.BangladeshSeason
import com.example.domain.BuildingIds
import com.example.domain.DailyWeatherForecast
import com.example.domain.DayPeriod
import com.example.domain.MinimapProjection
import com.example.domain.ResolvedWaypoint
import com.example.domain.SeasonCalendar
import com.example.domain.SimulationHudSnapshot
import com.example.domain.SmartphoneForecast
import com.example.domain.WaypointCatalog
import com.example.domain.formatDurationLocalized
import com.example.domain.formatNumberLocalized
import com.example.engine.character.MotorbikeController
import com.example.ui.controls.VillageMinimapCanvas
import com.example.ui.controls.computeReadyWaypointIds
import com.example.ui.controls.waypointIconFor
import com.example.ui.controls.waypointTintFor
import com.example.ui.theme.WaterAqua

/**
 * Phone App 1: Compact live North-Up village map preview, full-map launcher, and quick waypoint list.
 */
@Composable
internal fun PhoneMapApp(
    hud: SimulationHudSnapshot,
    cropPlots: List<CropPlotEntity>,
    animals: List<AnimalEntity>,
    buildings: List<BuildingEntity>,
    activeWaypointId: String,
    isBengali: Boolean,
    onOpenFullMap: () -> Unit,
    onSelectWaypoint: (String) -> Unit,
    onClearWaypoint: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val readyIds = remember(cropPlots, animals, buildings) {
        computeReadyWaypointIds(cropPlots, animals, buildings)
    }
    val chickenBuilt = remember(buildings) {
        buildings.any { it.buildingId == BuildingIds.CHICKEN_SHELTER && it.constructionStatus == ConstructionStatus.BUILT }
    }
    val cowBuilt = remember(buildings) {
        buildings.any { it.buildingId == BuildingIds.COW_SHED && it.constructionStatus == ConstructionStatus.BUILT }
    }
    val waypoints = remember(hud.posX, hud.posZ, hud.bikeX, hud.bikeZ, hud.isRidingBike, activeWaypointId, readyIds) {
        WaypointCatalog.resolveAllForList(
            playerX = hud.posX,
            playerZ = hud.posZ,
            bikeX = hud.bikeX,
            bikeZ = hud.bikeZ,
            isRidingBike = hud.isRidingBike,
            activeId = activeWaypointId,
            readyIds = readyIds,
        )
    }
    val activeWaypoint = remember(waypoints, activeWaypointId) {
        if (activeWaypointId.isEmpty()) null else waypoints.firstOrNull { it.id == activeWaypointId }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("phone_map_screen"),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(key = "map_preview") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.background),
            ) {
                VillageMinimapCanvas(
                    playerX = hud.posX,
                    playerZ = hud.posZ,
                    yawDegrees = hud.yawDegrees,
                    bikeX = hud.bikeX,
                    bikeZ = hud.bikeZ,
                    isRidingBike = hud.isRidingBike,
                    npcDots = hud.npcDots,
                    activeWaypoint = activeWaypoint,
                    readyWaypointIds = readyIds,
                    chickenBuilt = chickenBuilt,
                    cowBuilt = cowBuilt,
                    isExpanded = false,
                    modifier = Modifier.fillMaxSize(),
                )
                IconButton(
                    onClick = onOpenFullMap,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .testTag("phone_map_open_full_button"),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colors.surface.copy(alpha = 0.88f),
                        contentColor = colors.onSurface,
                        border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.7f)),
                        modifier = Modifier.size(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.OpenInFull,
                                contentDescription = stringResource(R.string.cd_phone_open_full_map),
                                tint = colors.tertiary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        if (activeWaypoint != null) {
            item(key = "active_banner") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.tertiaryContainer.copy(alpha = 0.80f),
                    contentColor = colors.onTertiaryContainer,
                    border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.72f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(start = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Navigation,
                            contentDescription = null,
                            tint = colors.tertiary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${stringResource(waypointNameRes(activeWaypoint.id))} · " + stringResource(
                                R.string.map_distance_meters,
                                formatNumberLocalized(MinimapProjection.roundedMeters(activeWaypoint.distanceMeters), isBengali),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onTertiaryContainer,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = onClearWaypoint,
                            modifier = Modifier.testTag("phone_map_clear_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.cd_waypoint_clear),
                                tint = colors.onTertiaryContainer,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        items(waypoints, key = { it.id }) { wp ->
            PhoneWaypointRow(
                waypoint = wp,
                isBengali = isBengali,
                onClick = { onSelectWaypoint(wp.id) },
            )
        }
    }
}

@Composable
private fun PhoneWaypointRow(
    waypoint: ResolvedWaypoint,
    isBengali: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tint = waypointTintFor(waypoint.category)
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("phone_waypoint_row_${waypoint.id}"),
        shape = RoundedCornerShape(12.dp),
        color = if (waypoint.isActive) {
            colors.primaryContainer.copy(alpha = 0.72f)
        } else {
            colors.surfaceContainerHigh.copy(alpha = 0.68f)
        },
        contentColor = if (waypoint.isActive) colors.onPrimaryContainer else colors.onSurface,
        border = BorderStroke(
            width = if (waypoint.isActive) 1.dp else 0.75.dp,
            color = if (waypoint.isActive) colors.tertiary else colors.outlineVariant.copy(alpha = 0.45f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = waypointIconFor(waypoint.id),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(waypointNameRes(waypoint.id)),
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (waypoint.hasReadyBadge) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.tertiary),
                )
            }
            Text(
                text = stringResource(
                    R.string.map_distance_meters,
                    formatNumberLocalized(MinimapProjection.roundedMeters(waypoint.distanceMeters), isBengali),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/**
 * Phone App 2: Safe motorbike rescue ("Call Bike") with live distance and pin-on-map shortcut.
 */
@Composable
internal fun PhoneCallBikeApp(
    hud: SimulationHudSnapshot,
    bike: VehicleStateEntity,
    bikeDistanceMeters: Float,
    isBikePinned: Boolean,
    isBengali: Boolean,
    onCallBike: () -> Unit,
    onTogglePinBike: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isAlreadyNearby = bikeDistanceMeters <= MotorbikeController.RECALL_ALREADY_NEAR_METERS
    val distText = stringResource(
        R.string.map_distance_meters,
        formatNumberLocalized(MinimapProjection.roundedMeters(bikeDistanceMeters), isBengali),
    )
    val odoText = stringResource(
        R.string.bike_unit_km,
        SmartphoneForecast.formatOdometerKm(maxOf(bike.odometerMeters, hud.bikeOdometerMeters), isBengali),
    )
    val statusText = when {
        hud.isBoating -> stringResource(R.string.phone_bike_status_boat)
        isAlreadyNearby -> stringResource(R.string.phone_bike_status_nearby)
        else -> stringResource(R.string.phone_bike_status_parked, distText)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("phone_call_bike_screen"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.surfaceContainerHigh.copy(alpha = 0.85f),
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, WaterAqua.copy(alpha = 0.55f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = bikePaintColorFor(bike.colorId).copy(alpha = 0.22f),
                        contentColor = colors.onSurface,
                        border = BorderStroke(1.5.dp, bikePaintColorFor(bike.colorId)),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.TwoWheeler,
                                contentDescription = null,
                                tint = WaterAqua,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.phone_bike_model),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isAlreadyNearby) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = WaterAqua,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = distText,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurface,
                            maxLines = 1,
                        )
                    }
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            tint = colors.tertiary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = odoText,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurface,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        Button(
            onClick = onCallBike,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("phone_call_bike_button"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
            ),
        ) {
            Icon(
                imageVector = Icons.Default.MyLocation,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.phone_call_bike_action),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        }

        OutlinedButton(
            onClick = onTogglePinBike,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("phone_pin_bike_button"),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, WaterAqua.copy(alpha = 0.72f)),
        ) {
            Icon(
                imageVector = Icons.Default.LocationOn,
                contentDescription = null,
                tint = WaterAqua,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(
                    if (isBikePinned) R.string.phone_unpin_bike_action else R.string.phone_pin_bike_action,
                ),
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurface,
            )
        }

        Text(
            text = stringResource(R.string.phone_call_bike_hint),
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
    }
}

/**
 * Phone App 3: 3-day deterministic weather outlook and 6-season Bangla (Shoro-Ritu) calendar.
 */
@Composable
internal fun PhoneWeatherApp(
    hud: SimulationHudSnapshot,
    isBengali: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val forecast = remember(hud.currentDay, hud.weather) {
        SmartphoneForecast.buildThreeDayForecast(hud.currentDay, hud.weather)
    }
    val currentSeason = SeasonCalendar.seasonForDay(hud.currentDay)
    val remainingLabel = formatDurationLocalized(hud.weatherDurationLeftMinutes.toDouble(), isBengali)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("phone_weather_screen"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        forecast.forEach { dayForecast ->
            WeatherForecastCard(
                item = dayForecast,
                dayPeriod = if (dayForecast.isLiveToday) hud.dayPeriod else DayPeriod.MORNING,
                remainingLabel = if (dayForecast.isLiveToday) remainingLabel else null,
                isBengali = isBengali,
            )
        }

        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.phone_weather_seasons_title),
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurface,
            fontWeight = FontWeight.Bold,
        )

        val seasonPairs = remember { BangladeshSeason.entries.chunked(2) }
        seasonPairs.forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                pair.forEach { season ->
                    val isCurrent = season == currentSeason
                    val favored = SeasonCalendar.favoredCrops(season)
                        .map { stringResource(cropNameRes(it)) }
                        .joinToString(", ")
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        color = if (isCurrent) {
                            colors.primaryContainer.copy(alpha = 0.85f)
                        } else {
                            colors.surfaceContainerHigh.copy(alpha = 0.58f)
                        },
                        contentColor = if (isCurrent) colors.onPrimaryContainer else colors.onSurface,
                        border = BorderStroke(
                            width = if (isCurrent) 1.dp else 0.75.dp,
                            color = if (isCurrent) colors.tertiary else colors.outlineVariant.copy(alpha = 0.4f),
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(seasonNameRes(season)),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isCurrent) colors.onPrimaryContainer else colors.onSurface,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                            )
                            Text(
                                text = stringResource(R.string.phone_season_crop_bonus, favored),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = stringResource(R.string.phone_weather_note),
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun WeatherForecastCard(
    item: DailyWeatherForecast,
    dayPeriod: DayPeriod,
    remainingLabel: String?,
    isBengali: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val dayTitle = when (item.offsetDays) {
        0 -> stringResource(R.string.phone_weather_today)
        1 -> stringResource(R.string.phone_weather_tomorrow)
        else -> stringResource(R.string.phone_weather_day_after)
    }
    val subtitle = if (remainingLabel != null) {
        stringResource(
            R.string.phone_weather_today_meta,
            stringResource(seasonNameRes(item.season)),
            formatNumberLocalized(item.dayWithinSeason, isBengali),
            formatNumberLocalized(SeasonCalendar.DAYS_PER_SEASON, isBengali),
            remainingLabel,
        )
    } else {
        stringResource(
            R.string.phone_weather_future_meta,
            formatNumberLocalized(item.day, isBengali),
            stringResource(seasonNameRes(item.season)),
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("phone_weather_day_${item.offsetDays}"),
        shape = RoundedCornerShape(12.dp),
        color = if (item.isLiveToday) {
            colors.surfaceContainerHigh.copy(alpha = 0.88f)
        } else {
            colors.surfaceContainerHigh.copy(alpha = 0.62f)
        },
        contentColor = colors.onSurface,
        border = BorderStroke(
            width = if (item.isLiveToday) 1.dp else 0.75.dp,
            color = if (item.isLiveToday) colors.tertiary.copy(alpha = 0.72f) else colors.outlineVariant.copy(alpha = 0.45f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = phoneWeatherIcon(item.expectedWeather, dayPeriod),
                contentDescription = null,
                tint = phoneWeatherTint(item.expectedWeather),
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$dayTitle · ${stringResource(weatherLabelRes(item.expectedWeather))}",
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
            Text(
                text = stringResource(
                    R.string.phone_weather_rain_chance,
                    formatNumberLocalized(item.rainChancePercent, isBengali),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = WaterAqua,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}
