package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.WaterDrop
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.repository.ExpansionUiSnapshot
import com.example.domain.BoatTripFishingEngine
import com.example.domain.DistrictSectorIds
import com.example.domain.ExportContractEngine
import com.example.domain.FestivalMiniGameEngine
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.ItemIds
import com.example.domain.MelaMiniGameId
import com.example.domain.ProgressionGraph
import com.example.domain.SeasonCalendar
import com.example.domain.UtilityEnergyEngine
import com.example.domain.WaypointIds
import com.example.domain.formatNumberLocalized

@Composable
internal fun ExpansionV2TabContent(
    snapshot: ExpansionUiSnapshot,
    moneyTaka: Long,
    currentDay: Int,
    inventoryByItemId: Map<String, Int>,
    isMonsoonOrRain: Boolean,
    isBengali: Boolean,
    onFulfillOrder: (String) -> Unit,
    onUpgradeSprinkler: () -> Unit,
    onUpgradeSolar: () -> Unit,
    onPlayMelaMiniGame: (MelaMiniGameId, Int) -> Unit,
    onRunBoatFishingTrip: () -> Unit,
    onLocatePlace: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val xp = snapshot.xpSnapshot
    val meta = snapshot.metaMap
    val unlockedSectors = remember(snapshot.districtSectors) {
        snapshot.districtSectors.filter { it.isUnlocked }.map { it.sectorId }.toSet()
    }
    val storageMap = remember(snapshot.storageItems) {
        snapshot.storageItems.associate { it.itemId to it.quantity }
    }
    val season = SeasonCalendar.seasonForDay(currentDay)

    // Daily Orders & Export Contracts
    val orders = remember(currentDay, xp.level, unlockedSectors, xp.prestigeBonusPercent) {
        ExportContractEngine.ordersForDay(
            currentDay = currentDay,
            playerLevel = xp.level,
            unlockedSectorIds = unlockedSectors,
            prestigeBonusPct = xp.prestigeBonusPercent,
        )
    }
    val doneOrderIds = remember(meta, currentDay) {
        ExportContractEngine.parseDoneIds(meta[ExportContractEngine.doneMetaKey(currentDay)])
    }
    val streak = meta[ExportContractEngine.META_STREAK_KEY]?.toIntOrNull() ?: 0
    val streakPct = ExportContractEngine.streakBonusPercent(streak)

    // Smart Sprinkler & Solar Grid
    val sprinklerTier = meta[UtilityEnergyEngine.META_SPRINKLER_TIER]?.toIntOrNull() ?: 0
    val solarTier = meta[UtilityEnergyEngine.META_SOLAR_TIER]?.toIntOrNull() ?: 0
    val nextSprinkler = UtilityEnergyEngine.nextSprinklerTier(sprinklerTier)
    val nextSolar = UtilityEnergyEngine.nextSolarTier(solarTier)

    // Mela Mini-Games
    val melaPlaysUsed = FestivalMiniGameEngine.parsePlaysUsed(meta[FestivalMiniGameEngine.playsMetaKey(currentDay)])
    val melaPlaysLeft = FestivalMiniGameEngine.remainingPlays(melaPlaysUsed)
    val isFestival = FestivalMiniGameEngine.isFestivalDay(currentDay)
    var activeMiniGame by remember { mutableStateOf<MelaMiniGameId?>(null) }
    var miniGameScore by remember { mutableIntStateOf(0) }

    // Boat Trip & Rare Fishing
    val boatTripsUsed = BoatTripFishingEngine.parseTripsUsed(meta[BoatTripFishingEngine.tripsMetaKey(currentDay)])
    val boatTripsLeft = BoatTripFishingEngine.remainingTrips(boatTripsUsed)
    val boatFuel = BoatTripFishingEngine.tripFuelCost(solarTier)
    val rareUnlocked = BoatTripFishingEngine.isRareTierUnlocked(xp.level, season.name, isMonsoonOrRain)
    val lastCatchSpecies = BoatTripFishingEngine.speciesById(meta[BoatTripFishingEngine.META_LAST_CATCH_ID])
    val totalCatches = meta[BoatTripFishingEngine.META_TOTAL_CATCHES]?.toIntOrNull() ?: 0
    val rareCatches = meta[BoatTripFishingEngine.META_RARE_CATCHES]?.toIntOrNull() ?: 0

    Column(
        modifier = Modifier.fillMaxWidth().testTag("v2_empire_tab_content"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Daily Orders & Export Contracts
        ExpGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Default.LocalShipping, contentDescription = null, tint = colors.tertiary, modifier = Modifier.size(20.dp))
                    Text(
                        text = stringResource(R.string.v2_orders_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                    )
                }
                if (streak > 0) {
                    ExpStatusBadge(
                        label = stringResource(
                            R.string.v2_orders_streak,
                            formatNumberLocalized(streak, isBengali),
                            formatNumberLocalized(streakPct, isBengali),
                        ),
                        containerColor = colors.tertiaryContainer,
                        contentColor = colors.onTertiaryContainer,
                    )
                }
            }
            orders.forEach { order ->
                val isDone = order.orderId in doneOrderIds
                val haveQty = (inventoryByItemId[order.itemId] ?: 0) + (storageMap[order.itemId] ?: 0)
                val levelMet = xp.level >= order.requiredLevel
                val sectorMet = ProgressionGraph.isSectorUnlocked(order.requiredSectorId, unlockedSectors)
                val canFulfill = !isDone && levelMet && sectorMet && haveQty >= order.requiredQty
                Surface(
                    modifier = Modifier.fillMaxWidth().testTag("exp_order_${order.orderId}"),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceContainerLow,
                    border = BorderStroke(1.dp, if (isDone) colors.primary.copy(alpha = 0.5f) else colors.outlineVariant.copy(alpha = 0.6f)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(v2ItemTitleRes(order.itemId)),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface,
                                )
                                ExpStatusBadge(
                                    label = stringResource(if (order.isExportTier) R.string.v2_order_export_badge else R.string.v2_order_local_badge),
                                    containerColor = if (order.isExportTier) colors.secondaryContainer else colors.surfaceContainerHighest,
                                    contentColor = if (order.isExportTier) colors.onSecondaryContainer else colors.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = "${stringResource(R.string.v2_order_have_need, formatNumberLocalized(haveQty, isBengali), formatNumberLocalized(order.requiredQty, isBengali))} • ৳${InfiniteProgressionEngine.compactAmountLabel(order.rewardTaka, isBengali)} • +${formatNumberLocalized(order.rewardXp, isBengali)} XP",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        if (isDone) {
                            ExpStatusBadge(
                                label = stringResource(R.string.v2_order_completed),
                                containerColor = colors.primaryContainer,
                                contentColor = colors.onPrimaryContainer,
                            )
                        } else {
                            Button(
                                onClick = { onFulfillOrder(order.orderId) },
                                enabled = canFulfill,
                                modifier = Modifier.height(48.dp).testTag("exp_order_fulfill_${order.orderId}"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.primary,
                                    contentColor = colors.onPrimary,
                                ),
                            ) {
                                Text(stringResource(R.string.v2_action_fulfill))
                            }
                        }
                    }
                }
            }
        }

        // 2. Smart Irrigation & Solar Power Grid
        ExpGlassCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Default.Bolt, contentDescription = null, tint = colors.tertiary, modifier = Modifier.size(20.dp))
                Text(
                    text = stringResource(R.string.v2_utilities_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
            }
            // Solar row (unlocks earlier in progression)
            UtilityUpgradeRow(
                icon = { Icon(Icons.Default.Bolt, contentDescription = null, tint = colors.tertiary, modifier = Modifier.size(20.dp)) },
                title = stringResource(R.string.v2_solar_title),
                tier = solarTier,
                effectText = stringResource(
                    R.string.v2_solar_effect,
                    formatNumberLocalized(UtilityEnergyEngine.solarFuelDiscountPercent(solarTier), isBengali),
                    formatNumberLocalized(UtilityEnergyEngine.solarSpeedBonusPercent(solarTier), isBengali),
                ),
                nextCostTaka = nextSolar?.costTaka,
                reqLevel = nextSolar?.requiredLevel,
                reqSectorId = nextSolar?.requiredSectorId,
                canAffordAndMeet = nextSolar != null &&
                    xp.level >= nextSolar.requiredLevel &&
                    ProgressionGraph.isSectorUnlocked(nextSolar.requiredSectorId, unlockedSectors) &&
                    moneyTaka >= nextSolar.costTaka,
                isBengali = isBengali,
                buttonTag = "exp_upgrade_solar",
                onUpgrade = onUpgradeSolar,
            )
            // Sprinkler row (unlocks after Solar grid)
            UtilityUpgradeRow(
                icon = { Icon(Icons.Default.WaterDrop, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp)) },
                title = stringResource(R.string.v2_sprinkler_title),
                tier = sprinklerTier,
                effectText = stringResource(
                    R.string.v2_sprinkler_effect,
                    formatNumberLocalized(UtilityEnergyEngine.maxPlotsWateredForTier(sprinklerTier), isBengali),
                ),
                nextCostTaka = nextSprinkler?.costTaka,
                reqLevel = nextSprinkler?.requiredLevel,
                reqSectorId = nextSprinkler?.requiredSectorId,
                canAffordAndMeet = nextSprinkler != null &&
                    xp.level >= nextSprinkler.requiredLevel &&
                    ProgressionGraph.isSectorUnlocked(nextSprinkler.requiredSectorId, unlockedSectors) &&
                    moneyTaka >= nextSprinkler.costTaka,
                isBengali = isBengali,
                buttonTag = "exp_upgrade_sprinkler",
                onUpgrade = onUpgradeSprinkler,
            )
        }

        // 3. Mela Mini-Games & Seasonal Festival
        ExpGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Default.Celebration, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(20.dp))
                    Text(
                        text = stringResource(R.string.v2_mela_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                    )
                }
                ExpStatusBadge(
                    label = stringResource(
                        R.string.v2_mela_plays_left,
                        formatNumberLocalized(melaPlaysLeft, isBengali),
                        formatNumberLocalized(FestivalMiniGameEngine.MAX_DAILY_PLAYS, isBengali),
                    ),
                    containerColor = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                ExpStatusBadge(
                    label = stringResource(v2FestivalTitleRes(season.name)),
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                )
                if (isFestival) {
                    ExpStatusBadge(
                        label = stringResource(R.string.v2_festival_active),
                        containerColor = colors.tertiaryContainer,
                        contentColor = colors.onTertiaryContainer,
                    )
                }
            }
            MelaMiniGameId.entries.forEach { game ->
                val canPlay = xp.level >= FestivalMiniGameEngine.MIN_UNLOCK_LEVEL && melaPlaysLeft > 0
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceContainerLow,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(v2MelaTitleRes(game)),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                            )
                            Text(
                                text = stringResource(v2MelaDescRes(game)),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = {
                                miniGameScore = 0
                                activeMiniGame = game
                            },
                            enabled = canPlay,
                            modifier = Modifier.height(48.dp).testTag("exp_mela_play_${game.id}"),
                        ) {
                            Text(stringResource(R.string.v2_mela_play_btn))
                        }
                    }
                }
            }
        }

        // 4. Deep-River Boat Trips & Rare Fishing
        val riverUnlocked = ProgressionGraph.isSectorUnlocked(DistrictSectorIds.RIVER_PORT_CHAR, unlockedSectors)
        val canSail = riverUnlocked && xp.level >= BoatTripFishingEngine.MIN_UNLOCK_LEVEL && boatTripsLeft > 0 && moneyTaka >= boatFuel
        ExpGlassCard(modifier = Modifier.testTag("exp_boat_trip_card")) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Default.DirectionsBoat, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                    Text(
                        text = stringResource(R.string.v2_boat_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                    )
                }
                ExpStatusBadge(
                    label = stringResource(
                        R.string.v2_boat_trips_left,
                        formatNumberLocalized(boatTripsLeft, isBengali),
                        formatNumberLocalized(BoatTripFishingEngine.MAX_DAILY_TRIPS, isBengali),
                    ),
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                ExpStatusBadge(
                    label = stringResource(if (rareUnlocked) R.string.v2_boat_rare_unlocked else R.string.v2_boat_rare_hint),
                    containerColor = if (rareUnlocked) colors.tertiaryContainer else colors.surfaceContainerHighest,
                    contentColor = if (rareUnlocked) colors.onTertiaryContainer else colors.onSurfaceVariant,
                )
                ExpStatusBadge(
                    label = stringResource(
                        R.string.v2_boat_fuel_cost,
                        InfiniteProgressionEngine.compactAmountLabel(boatFuel, isBengali),
                    ),
                    containerColor = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer,
                )
            }
            Text(
                text = stringResource(
                    R.string.v2_boat_stats,
                    formatNumberLocalized(totalCatches, isBengali),
                    formatNumberLocalized(rareCatches, isBengali),
                ) + (lastCatchSpecies?.let { " • " + stringResource(R.string.v2_boat_last_catch, stringResource(v2FishTitleRes(it.id))) } ?: ""),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExpLocateButton(
                    label = stringResource(R.string.exp_action_locate_place),
                    testTag = "exp_boat_locate_ghat",
                    onClick = { onLocatePlace(WaypointIds.RIVER_PORT_CHAR) },
                )
                Button(
                    onClick = onRunBoatFishingTrip,
                    enabled = canSail,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("exp_boat_launch_btn"),
                ) {
                    Text(stringResource(R.string.v2_boat_launch_btn))
                }
            }
        }
    }

    // Interactive Mela Mini-Game Modal Dialog (floats centered above scroll container)
    val currentGame = activeMiniGame
    if (currentGame != null) {
        Dialog(
            onDismissRequest = { activeMiniGame = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            BackHandler { activeMiniGame = null }
            val pulseScale by animateFloatAsState(
                targetValue = if (miniGameScore >= 80) 1.04f else 1.0f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                label = "mela_score_pulse",
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .testTag("v2_mela_minigame_sheet"),
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceContainerHigh,
                border = BorderStroke(1.5.dp, colors.tertiary),
                shadowElevation = 12.dp,
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(v2MelaTitleRes(currentGame)),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.v2_mela_tap_instruction),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.v2_mela_score_label, formatNumberLocalized(miniGameScore, isBengali)),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary,
                        modifier = Modifier.scale(pulseScale),
                    )
                    LinearProgressIndicator(
                        progress = { (miniGameScore / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(6.dp)),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = { miniGameScore = (miniGameScore + 12).coerceAtMost(100) },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("v2_mela_tap_btn"),
                        ) {
                            Text(stringResource(R.string.v2_mela_tap_action))
                        }
                        Button(
                            onClick = {
                                onPlayMelaMiniGame(currentGame, miniGameScore)
                                activeMiniGame = null
                            },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("v2_mela_claim_btn"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.tertiary,
                                contentColor = colors.onTertiary,
                            ),
                        ) {
                            Text(stringResource(R.string.v2_mela_finish_btn))
                        }
                    }
                    OutlinedButton(
                        onClick = { activeMiniGame = null },
                        modifier = Modifier.height(48.dp).testTag("v2_mela_cancel_btn"),
                    ) {
                        Text(stringResource(R.string.action_close))
                    }
                }
            }
        }
    }
}

@Composable
private fun UtilityUpgradeRow(
    icon: @Composable () -> Unit,
    title: String,
    tier: Int,
    effectText: String,
    nextCostTaka: Long?,
    reqLevel: Int?,
    reqSectorId: String?,
    canAffordAndMeet: Boolean,
    isBengali: Boolean,
    buttonTag: String,
    onUpgrade: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val animatedProgress by animateFloatAsState(
        targetValue = (tier / 3f).coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "utility_tier_bar",
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    icon()
                    Column {
                        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                        Text(
                            text = "${stringResource(R.string.v2_tier_label, formatNumberLocalized(tier, isBengali), formatNumberLocalized(3, isBengali))} • $effectText",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                if (nextCostTaka == null) {
                    ExpStatusBadge(
                        label = stringResource(R.string.v2_badge_max),
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                    )
                } else {
                    Button(
                        onClick = onUpgrade,
                        enabled = canAffordAndMeet,
                        modifier = Modifier.height(48.dp).testTag(buttonTag),
                    ) {
                        Text(
                            stringResource(
                                R.string.v2_action_upgrade,
                                InfiniteProgressionEngine.compactAmountLabel(nextCostTaka, isBengali),
                            )
                        )
                    }
                }
            }
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
            )
            if (reqLevel != null && !reqSectorId.isNullOrBlank()) {
                Text(
                    text = "Lv ${formatNumberLocalized(reqLevel, isBengali)} • ${stringResource(sectorTitleRes(reqSectorId))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

private fun v2ItemTitleRes(itemId: String): Int = when (itemId) {
    ItemIds.CROP_RICE -> R.string.item_crop_rice
    ItemIds.EGG_CHICKEN -> R.string.item_egg_chicken
    ItemIds.MILK_FRESH -> R.string.item_milk_fresh
    "prod_muri_pitha" -> R.string.v2_item_muri_pitha
    "prod_mustard_oil" -> R.string.v2_item_mustard_oil
    "prod_sugarcane_gur" -> R.string.v2_item_sugarcane_gur
    "prod_village_cake" -> R.string.v2_item_village_cake
    "prod_dairy_ghee" -> R.string.v2_item_dairy_ghee
    else -> R.string.item_crop_rice
}

private fun v2MelaTitleRes(game: MelaMiniGameId): Int = when (game) {
    MelaMiniGameId.RING_TOSS -> R.string.v2_mela_game_ring_title
    MelaMiniGameId.CROP_SORT -> R.string.v2_mela_game_sort_title
    MelaMiniGameId.PITHA_RACE -> R.string.v2_mela_game_pitha_title
}

private fun v2MelaDescRes(game: MelaMiniGameId): Int = when (game) {
    MelaMiniGameId.RING_TOSS -> R.string.v2_mela_game_ring_desc
    MelaMiniGameId.CROP_SORT -> R.string.v2_mela_game_sort_desc
    MelaMiniGameId.PITHA_RACE -> R.string.v2_mela_game_pitha_desc
}

private fun v2FestivalTitleRes(seasonName: String): Int = when (FestivalMiniGameEngine.festivalTitleResKeyForSeason(seasonName)) {
    "v2_festival_boishakh" -> R.string.v2_festival_boishakh
    "v2_festival_borsha" -> R.string.v2_festival_borsha
    "v2_festival_sharat" -> R.string.v2_festival_sharat
    "v2_festival_nabanna" -> R.string.v2_festival_nabanna
    "v2_festival_poush" -> R.string.v2_festival_poush
    else -> R.string.v2_festival_bosonto
}

private fun v2FishTitleRes(fishId: String): Int = when (fishId) {
    "fish_rohu" -> R.string.v2_fish_rohu
    "fish_katla" -> R.string.v2_fish_katla
    "fish_air" -> R.string.v2_fish_air
    "fish_boal" -> R.string.v2_fish_boal
    "fish_gold_prawn" -> R.string.v2_fish_gold_prawn
    "fish_padma_hilsa" -> R.string.v2_fish_padma_hilsa
    else -> R.string.v2_fish_rohu
}
