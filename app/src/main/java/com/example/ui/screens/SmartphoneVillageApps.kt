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
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.BikeColors
import com.example.data.db.MissionEntity
import com.example.data.db.MissionStatus
import com.example.data.db.VehicleStateEntity
import com.example.domain.GameCatalog
import com.example.domain.ItemDefinition
import com.example.domain.MinimapProjection
import com.example.domain.SeasonCalendar
import com.example.domain.SimulationHudSnapshot
import com.example.domain.SmartphoneForecast
import com.example.domain.formatNumberLocalized
import com.example.ui.controls.waypointIconFor
import com.example.ui.theme.WaterAqua

/**
 * Phone App 4: Read-only live Haat Bazar rates, weekly Haat Day discounts/bonuses, and route shortcut.
 */
@Composable
internal fun PhoneMarketApp(
    currentDay: Int,
    ownedCounts: Map<String, Int>,
    isBengali: Boolean,
    onRouteToMarket: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var showSellTab by remember { mutableStateOf(false) }
    val haatInfo = remember(currentDay) { SeasonCalendar.haatInfoForDay(currentDay) }
    val sellItems = remember(currentDay) {
        GameCatalog.allItems
            .filter { it.isSellable && it.buyPrice == null }
            .sortedByDescending { SeasonCalendar.isHaatFeaturedSell(it.itemId, currentDay) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("phone_market_screen"),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(key = "haat_banner") {
            val featuredNames = haatInfo.featuredSellItemIds
                .map { stringResource(itemNameRes(it)) }
                .joinToString(", ")
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (haatInfo.isHaatDay) {
                    colors.tertiaryContainer.copy(alpha = 0.88f)
                } else {
                    colors.surfaceContainerHigh.copy(alpha = 0.72f)
                },
                contentColor = if (haatInfo.isHaatDay) colors.onTertiaryContainer else colors.onSurface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (haatInfo.isHaatDay) colors.tertiary else colors.outlineVariant.copy(alpha = 0.5f),
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Storefront,
                            contentDescription = null,
                            tint = colors.tertiary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (haatInfo.isHaatDay) {
                                stringResource(R.string.haat_banner_active_title)
                            } else {
                                stringResource(
                                    R.string.haat_banner_countdown,
                                    formatNumberLocalized(haatInfo.daysUntilNextHaat, isBengali),
                                )
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (haatInfo.isHaatDay) colors.onTertiaryContainer else colors.onSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                        )
                    }
                    Text(
                        text = stringResource(R.string.phone_market_featured_line, featuredNames),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (haatInfo.isHaatDay) colors.onTertiaryContainer else colors.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
            }
        }

        item(key = "market_tabs") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MarketTabChip(
                    label = stringResource(R.string.phone_market_tab_buy),
                    selected = !showSellTab,
                    testTagName = "phone_market_buy_tab",
                    onClick = { showSellTab = false },
                    modifier = Modifier.weight(1f),
                )
                MarketTabChip(
                    label = stringResource(R.string.phone_market_tab_sell),
                    selected = showSellTab,
                    testTagName = "phone_market_sell_tab",
                    onClick = { showSellTab = true },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (!showSellTab) {
            items(GameCatalog.marketBuyCatalog, key = { "buy_${it.itemId}" }) { item ->
                val basePrice = item.buyPrice ?: 0L
                val effective = SeasonCalendar.effectiveBuyPrice(item.category, basePrice, currentDay)
                val discounted = SeasonCalendar.isHaatDiscountedBuy(item.category, currentDay)
                MarketRateRow(
                    item = item,
                    basePrice = basePrice,
                    effectivePrice = effective,
                    badgeText = if (discounted) stringResource(R.string.haat_badge_discount) else null,
                    ownedCount = null,
                    isBengali = isBengali,
                )
            }
        } else {
            items(sellItems, key = { "sell_${it.itemId}" }) { item ->
                val effective = SeasonCalendar.effectiveSellPrice(item.itemId, item.sellPrice, currentDay)
                val bonus = SeasonCalendar.isHaatFeaturedSell(item.itemId, currentDay)
                MarketRateRow(
                    item = item,
                    basePrice = item.sellPrice,
                    effectivePrice = effective,
                    badgeText = if (bonus) stringResource(R.string.haat_badge_bonus) else null,
                    ownedCount = ownedCounts[item.itemId] ?: 0,
                    isBengali = isBengali,
                )
            }
        }

        item(key = "route_market") {
            Spacer(Modifier.height(2.dp))
            OutlinedButton(
                onClick = onRouteToMarket,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("phone_market_pin_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.7f)),
            ) {
                Icon(
                    imageVector = Icons.Default.Navigation,
                    contentDescription = null,
                    tint = colors.tertiary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.phone_market_route_action),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurface,
                )
            }
        }
    }
}

@Composable
private fun MarketTabChip(
    label: String,
    selected: Boolean,
    testTagName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTagName),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh.copy(alpha = 0.6f),
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        border = BorderStroke(
            width = if (selected) 1.dp else 0.75.dp,
            color = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.45f),
        ),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MarketRateRow(
    item: ItemDefinition,
    basePrice: Long,
    effectivePrice: Long,
    badgeText: String?,
    ownedCount: Int?,
    isBengali: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.surfaceContainerHigh.copy(alpha = 0.62f),
        contentColor = colors.onSurface,
        border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = itemIcon(item.itemId, item.category),
                contentDescription = null,
                tint = colors.onPrimaryContainer,
                modifier = Modifier.size(17.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(itemNameRes(item.itemId)),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (ownedCount != null && ownedCount > 0) {
                    Text(
                        text = stringResource(
                            R.string.phone_market_in_bag,
                            formatNumberLocalized(ownedCount, isBengali),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            if (badgeText != null) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = colors.tertiary,
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onTertiary,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
            if (effectivePrice != basePrice) {
                Text(
                    text = stringResource(R.string.hud_taka_format, formatNumberLocalized(basePrice, isBengali)),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    textDecoration = TextDecoration.LineThrough,
                    maxLines = 1,
                )
            }
            Text(
                text = stringResource(R.string.hud_taka_format, formatNumberLocalized(effectivePrice, isBengali)),
                style = MaterialTheme.typography.labelMedium,
                color = colors.tertiary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

/**
 * Phone App 5: Ready-to-harvest/collect alerts and claimable village missions.
 */
@Composable
internal fun PhoneMissionsApp(
    missions: List<MissionEntity>,
    readyWaypointIds: Set<String>,
    isBengali: Boolean,
    onClaimMission: (String) -> Unit,
    onRouteToReady: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val sortedMissions = remember(missions) {
        missions.sortedWith(
            compareBy<MissionEntity> {
                when (it.status) {
                    MissionStatus.COMPLETED -> 0
                    MissionStatus.ACTIVE -> 1
                    MissionStatus.CLAIMED -> 2
                }
            }.thenBy { it.sortOrder },
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("phone_missions_screen"),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(key = "ready_alerts") {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (readyWaypointIds.isNotEmpty()) {
                    colors.tertiaryContainer.copy(alpha = 0.72f)
                } else {
                    colors.surfaceContainerHigh.copy(alpha = 0.62f)
                },
                contentColor = if (readyWaypointIds.isNotEmpty()) colors.onTertiaryContainer else colors.onSurface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (readyWaypointIds.isNotEmpty()) colors.tertiary.copy(alpha = 0.75f) else colors.outlineVariant.copy(alpha = 0.45f),
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = colors.tertiary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.phone_ready_alerts_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurface,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (readyWaypointIds.isEmpty()) {
                        Text(
                            text = stringResource(R.string.phone_ready_alerts_empty),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    } else {
                        readyWaypointIds.forEach { wpId ->
                            Surface(
                                onClick = { onRouteToReady(wpId) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("phone_ready_alert_$wpId"),
                                shape = RoundedCornerShape(10.dp),
                                color = colors.surface.copy(alpha = 0.78f),
                                contentColor = colors.onSurface,
                                border = BorderStroke(0.75.dp, colors.tertiary.copy(alpha = 0.6f)),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = waypointIconFor(wpId),
                                        contentDescription = null,
                                        tint = colors.tertiary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.phone_ready_item_format,
                                            stringResource(waypointNameRes(wpId)),
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.onSurface,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Icon(
                                        imageVector = Icons.Default.Navigation,
                                        contentDescription = null,
                                        tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        items(sortedMissions, key = { it.missionId }) { mission ->
            PhoneMissionCard(
                mission = mission,
                isBengali = isBengali,
                onClaim = { onClaimMission(mission.missionId) },
            )
        }
    }
}

@Composable
private fun PhoneMissionCard(
    mission: MissionEntity,
    isBengali: Boolean,
    onClaim: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isCompleted = mission.status == MissionStatus.COMPLETED
    val isClaimed = mission.status == MissionStatus.CLAIMED
    val target = mission.targetCount.coerceAtLeast(1)
    val current = mission.currentCount.coerceIn(0, target)
    val progress = current.toFloat() / target.toFloat()

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = when {
            isCompleted -> colors.primaryContainer.copy(alpha = 0.78f)
            isClaimed -> colors.surfaceContainerHigh.copy(alpha = 0.40f)
            else -> colors.surfaceContainerHigh.copy(alpha = 0.68f)
        },
        contentColor = when { isCompleted -> colors.onPrimaryContainer; isClaimed -> colors.onSurfaceVariant; else -> colors.onSurface },
        border = BorderStroke(
            width = if (isCompleted) 1.dp else 0.75.dp,
            color = if (isCompleted) colors.tertiary else colors.outlineVariant.copy(alpha = 0.42f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(missionTitleRes(mission.missionId)),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isClaimed) colors.onSurfaceVariant else colors.onSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (isClaimed) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = stringResource(R.string.phone_mission_claimed_cd),
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    Text(
                        text = stringResource(
                            R.string.hud_taka_format,
                            formatNumberLocalized(mission.rewardTaka, isBengali),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.tertiary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (!isClaimed && !isCompleted) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .weight(1f)
                            .height(5.dp)
                            .clip(RoundedCornerShape(50)),
                        color = colors.primary,
                        trackColor = colors.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                    )
                    Text(
                        text = "${formatNumberLocalized(current, isBengali)}/${formatNumberLocalized(target, isBengali)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            if (isCompleted) {
                Button(
                    onClick = onClaim,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("phone_claim_mission_${mission.missionId}"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.tertiary,
                        contentColor = colors.onTertiary,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.phone_mission_claim_action),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/**
 * Phone App 6: Motorbike garage (live 4-color paint picker synced to 3D + Room v6) and Photo Studio launcher.
 */
@Composable
internal fun PhoneGarageApp(
    hud: SimulationHudSnapshot,
    bike: VehicleStateEntity,
    bikeDistanceMeters: Float,
    isBengali: Boolean,
    onSelectBikeColor: (String) -> Unit,
    onOpenCallBike: () -> Unit,
    onOpenPhotoMode: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val activeColorId = BikeColors.normalize(bike.colorId)
    val odoText = stringResource(
        R.string.bike_unit_km,
        SmartphoneForecast.formatOdometerKm(maxOf(bike.odometerMeters, hud.bikeOdometerMeters), isBengali),
    )
    val distText = stringResource(
        R.string.map_distance_meters,
        formatNumberLocalized(MinimapProjection.roundedMeters(bikeDistanceMeters), isBengali),
    )
    val headlightOn = hud.bikeHeadlightOn || bike.headlightOn

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("phone_garage_screen"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.phone_garage_paint_title),
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurface,
            fontWeight = FontWeight.Bold,
        )

        val colorPairs = remember { BikeColors.ALL.chunked(2) }
        colorPairs.forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pair.forEach { colorId ->
                    val selected = colorId == activeColorId
                    val swatch = bikePaintColorFor(colorId)
                    Surface(
                        onClick = { onSelectBikeColor(colorId) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .testTag("phone_bike_color_$colorId"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) {
                            colors.primaryContainer.copy(alpha = 0.78f)
                        } else {
                            colors.surfaceContainerHigh.copy(alpha = 0.68f)
                        },
                        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 0.75.dp,
                            color = if (selected) colors.tertiary else colors.outlineVariant.copy(alpha = 0.5f),
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(swatch),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = colors.onSurface,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                            Text(
                                text = stringResource(bikeColorNameRes(colorId)),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurface,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.surfaceContainerHigh.copy(alpha = 0.72f),
            contentColor = colors.onSurface,
            border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.45f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            tint = colors.tertiary,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = odoText,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurface,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lightbulb,
                            contentDescription = null,
                            tint = if (headlightOn) colors.tertiary else colors.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(
                                if (headlightOn) R.string.phone_garage_light_on else R.string.phone_garage_light_off,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                OutlinedButton(
                    onClick = onOpenCallBike,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("phone_garage_call_bike_button"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, WaterAqua.copy(alpha = 0.65f)),
                ) {
                    Icon(
                        imageVector = Icons.Default.TwoWheeler,
                        contentDescription = null,
                        tint = WaterAqua,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${stringResource(R.string.phone_app_call_bike)} ($distText)",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }

        Button(
            onClick = onOpenPhotoMode,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("phone_open_photo_button"),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.secondary,
                contentColor = colors.onSecondary,
            ),
        ) {
            Icon(
                imageVector = Icons.Default.CameraAlt,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.phone_garage_open_photo),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
