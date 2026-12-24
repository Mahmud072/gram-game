package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Chair
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Factory
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.repository.ExpansionUiSnapshot
import com.example.domain.DistrictSectorCatalog
import com.example.domain.DynamicWeatherEvent
import com.example.domain.ExpansionCropCatalog
import com.example.domain.FestivalWeatherCalendarEngine
import com.example.domain.HatcheryCatalog
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.MarketPriceBoardEngine
import com.example.domain.MelaMiniGameId
import com.example.domain.PlayerRankTier
import com.example.domain.PlayerXpEngine
import com.example.domain.ProgressionGraph
import com.example.domain.SeasonCalendar
import com.example.domain.SectorStreamingManager
import com.example.domain.VillageFestivalType
import com.example.domain.WaypointIds
import com.example.domain.WorkerLiveStatus
import com.example.domain.formatNumberLocalized
import kotlin.math.ceil
import kotlin.math.max

enum class ExpansionHubTab(val testTag: String) {
    ROADMAP("exp_tab_roadmap"),
    SECTORS("exp_tab_sectors"),
    CROPS_MARKET("exp_tab_crops"),
    FACTORY("exp_tab_factory"),
    WORKERS_FLEET("exp_tab_workers"),
    HOME_BANK("exp_tab_home_bank"),
    V2_EMPIRE("exp_tab_v2_empire"),
}

@Composable
fun ExpansionHubOverlay(
    snapshot: ExpansionUiSnapshot,
    moneyTaka: Long,
    currentDay: Int,
    currentGameMinute: Double,
    playerX: Float,
    playerZ: Float,
    isBengali: Boolean,
    onClaimMilestone: (Int) -> Unit,
    onUnlockSector: (String) -> Unit,
    onOrchardAction: (String) -> Unit,
    onHatcheryAction: (String) -> Unit,
    onStartFactory: (String) -> Unit,
    onCollectFactory: (Long, Boolean) -> Unit,
    onSellStorage: (String) -> Unit,
    onToggleWorker: (String) -> Unit,
    onSetWorkerTask: (String, String) -> Unit = { _, _ -> },
    onToggleWorkerPaused: (String) -> Unit = {},
    onLocateWorker: (String) -> Unit = {},
    onRunWorkerShift: () -> Unit,
    onVehicleBuyUpgrade: (String) -> Unit,
    onVehicleRecall: (String) -> Unit,
    onPlaceFurniture: (String, Int, Int) -> Unit,
    onResetFurniture: (String) -> Unit,
    onBankDeposit: (Long) -> Unit,
    onBankWithdraw: (Long) -> Unit,
    onBankBorrow: (Long) -> Unit,
    onBankRepay: (Long) -> Unit,
    onClose: () -> Unit,
    workerLiveStatuses: Map<String, WorkerLiveStatus> = emptyMap(),
    onLocatePlace: (String) -> Unit = {},
    onBuyFactorySupply: (String) -> Unit = {},
    isMonsoonOrRain: Boolean = false,
    inventoryByItemId: Map<String, Int> = emptyMap(),
    onFulfillOrder: (String) -> Unit = {},
    onUpgradeSprinkler: () -> Unit = {},
    onUpgradeSolar: () -> Unit = {},
    onPlayMelaMiniGame: (MelaMiniGameId, Int) -> Unit = { _, _ -> },
    onRunBoatFishingTrip: () -> Unit = {},
    onOpenBonusHub: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)
    var activeTab by remember { mutableStateOf(ExpansionHubTab.ROADMAP) }
    val colors = MaterialTheme.colorScheme
    val xp = snapshot.xpSnapshot
    val season = SeasonCalendar.seasonForDay(currentDay)
    val festivalSnap = remember(currentDay, season) {
        FestivalWeatherCalendarEngine.evaluate(currentDay, season)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.scrim.copy(alpha = 0.56f))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.94f)
                .widthIn(max = 820.dp)
                .testTag("expansion_hub_overlay"),
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerHigh.copy(alpha = 0.96f),
            contentColor = colors.onSurface,
            border = BorderStroke(
                1.2.dp,
                Brush.horizontalGradient(
                    listOf(colors.tertiary.copy(alpha = 0.72f), colors.primary.copy(alpha = 0.55f))
                ),
            ),
            shadowElevation = 14.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.exp_hub_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.onSurface,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(
                                R.string.exp_hub_subtitle,
                                formatNumberLocalized(xp.level, isBengali),
                                stringResource(rankTitleRes(xp.rank)),
                                InfiniteProgressionEngine.compactAmountLabel(moneyTaka, isBengali),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.tertiary,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onOpenBonusHub,
                            modifier = Modifier.testTag("exp_open_bonus_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.CardGiftcard,
                                contentDescription = stringResource(R.string.v21_open_bonus_cd),
                                tint = colors.tertiary,
                            )
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("expansion_hub_close_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.action_close),
                                tint = colors.onSurface,
                            )
                        }
                    }
                }

                // Scrollable tabs with 48.dp touch height
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HubTabChip(ExpansionHubTab.ROADMAP, Icons.Default.Stars, R.string.exp_tab_roadmap, activeTab == ExpansionHubTab.ROADMAP) { activeTab = ExpansionHubTab.ROADMAP }
                    HubTabChip(ExpansionHubTab.SECTORS, Icons.Default.Map, R.string.exp_tab_sectors, activeTab == ExpansionHubTab.SECTORS) { activeTab = ExpansionHubTab.SECTORS }
                    HubTabChip(ExpansionHubTab.CROPS_MARKET, Icons.Default.Agriculture, R.string.exp_tab_crops, activeTab == ExpansionHubTab.CROPS_MARKET) { activeTab = ExpansionHubTab.CROPS_MARKET }
                    HubTabChip(ExpansionHubTab.FACTORY, Icons.Default.Factory, R.string.exp_tab_factory, activeTab == ExpansionHubTab.FACTORY) { activeTab = ExpansionHubTab.FACTORY }
                    HubTabChip(ExpansionHubTab.WORKERS_FLEET, Icons.Default.Groups, R.string.exp_tab_workers, activeTab == ExpansionHubTab.WORKERS_FLEET) { activeTab = ExpansionHubTab.WORKERS_FLEET }
                    HubTabChip(ExpansionHubTab.HOME_BANK, Icons.Default.Chair, R.string.exp_tab_home_bank, activeTab == ExpansionHubTab.HOME_BANK) { activeTab = ExpansionHubTab.HOME_BANK }
                    HubTabChip(ExpansionHubTab.V2_EMPIRE, Icons.Default.LocalShipping, R.string.exp_tab_v2_empire, activeTab == ExpansionHubTab.V2_EMPIRE) { activeTab = ExpansionHubTab.V2_EMPIRE }
                }

                // Scrollable body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when (activeTab) {
                        ExpansionHubTab.ROADMAP -> RoadmapTabContent(
                            snapshot = snapshot,
                            isBengali = isBengali,
                            onClaimMilestone = onClaimMilestone,
                        )
                        ExpansionHubTab.SECTORS -> SectorsAndFestivalTabContent(
                            snapshot = snapshot,
                            moneyTaka = moneyTaka,
                            playerX = playerX,
                            playerZ = playerZ,
                            festival = festivalSnap.festival,
                            weatherEvent = festivalSnap.weatherEvent,
                            daysUntilFestival = festivalSnap.daysUntilNextFestival,
                            isBengali = isBengali,
                            onUnlockSector = onUnlockSector,
                            onLocatePlace = onLocatePlace,
                        )
                        ExpansionHubTab.CROPS_MARKET -> CropsMarketHatcheryTabContent(
                            snapshot = snapshot,
                            moneyTaka = moneyTaka,
                            currentDay = currentDay,
                            currentGameMinute = currentGameMinute,
                            isMonsoonOrRain = isMonsoonOrRain,
                            festivalMult = festivalSnap.festival.priceBonusMult,
                            isBengali = isBengali,
                            onOrchardAction = onOrchardAction,
                            onHatcheryAction = onHatcheryAction,
                            onLocatePlace = onLocatePlace,
                        )
                        ExpansionHubTab.FACTORY -> FactoryAndStorageTabContent(
                            snapshot = snapshot,
                            moneyTaka = moneyTaka,
                            currentGameMinute = currentGameMinute,
                            isBengali = isBengali,
                            onStartFactory = onStartFactory,
                            onBuyFactorySupply = onBuyFactorySupply,
                            onCollectFactory = onCollectFactory,
                            onSellStorage = onSellStorage,
                            onLocatePlace = onLocatePlace,
                        )
                        ExpansionHubTab.WORKERS_FLEET -> WorkersAndFleetTabContent(
                            snapshot = snapshot,
                            moneyTaka = moneyTaka,
                            isBengali = isBengali,
                            workerLiveStatuses = workerLiveStatuses,
                            onToggleWorker = onToggleWorker,
                            onSetWorkerTask = onSetWorkerTask,
                            onToggleWorkerPaused = onToggleWorkerPaused,
                            onLocateWorker = onLocateWorker,
                            onRunWorkerShift = onRunWorkerShift,
                            onVehicleBuyUpgrade = onVehicleBuyUpgrade,
                            onVehicleRecall = onVehicleRecall,
                            onLocatePlace = onLocatePlace,
                        )
                        ExpansionHubTab.HOME_BANK -> HomeDecorAndBankTabContent(
                            snapshot = snapshot,
                            moneyTaka = moneyTaka,
                            isBengali = isBengali,
                            onPlaceFurniture = onPlaceFurniture,
                            onResetFurniture = onResetFurniture,
                            onBankDeposit = onBankDeposit,
                            onBankWithdraw = onBankWithdraw,
                            onBankBorrow = onBankBorrow,
                            onBankRepay = onBankRepay,
                        )
                        ExpansionHubTab.V2_EMPIRE -> ExpansionV2TabContent(
                            snapshot = snapshot,
                            moneyTaka = moneyTaka,
                            currentDay = currentDay,
                            inventoryByItemId = inventoryByItemId,
                            isMonsoonOrRain = isMonsoonOrRain,
                            isBengali = isBengali,
                            onFulfillOrder = onFulfillOrder,
                            onUpgradeSprinkler = onUpgradeSprinkler,
                            onUpgradeSolar = onUpgradeSolar,
                            onPlayMelaMiniGame = onPlayMelaMiniGame,
                            onRunBoatFishingTrip = onRunBoatFishingTrip,
                            onLocatePlace = onLocatePlace,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HubTabChip(
    tab: ExpansionHubTab,
    icon: ImageVector,
    labelRes: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(stringResource(labelRes), maxLines = 1) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
        modifier = Modifier
            .height(48.dp)
            .testTag(tab.testTag),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.tertiary,
            selectedLabelColor = MaterialTheme.colorScheme.onTertiary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onTertiary,
        ),
    )
}

@Composable
private fun RoadmapTabContent(
    snapshot: ExpansionUiSnapshot,
    isBengali: Boolean,
    onClaimMilestone: (Int) -> Unit,
) {
    val xp = snapshot.xpSnapshot
    val claimed = snapshot.claimedLevels
    val colors = MaterialTheme.colorScheme

    ExpGlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(
                    R.string.exp_xp_progress_title,
                    formatNumberLocalized(xp.level, isBengali),
                    stringResource(rankTitleRes(xp.rank)),
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
            )
            Text(
                text = "${formatNumberLocalized(xp.xpIntoLevel, isBengali)} / ${formatNumberLocalized(xp.xpForNextLevel, isBengali)} XP",
                style = MaterialTheme.typography.labelMedium,
                color = colors.tertiary,
            )
        }
        LinearProgressIndicator(
            progress = { xp.progressFraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .testTag("exp_roadmap_xp_bar"),
            color = colors.tertiary,
            trackColor = colors.surfaceVariant,
        )
    }

    if (xp.level >= PlayerXpEngine.MAX_ROADMAP_LEVEL || xp.prestigeStars > 0) {
        ExpGlassCard(modifier = Modifier.testTag("exp_prestige_star_card")) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        R.string.exp_prestige_stars_title,
                        formatNumberLocalized(xp.prestigeStars, isBengali),
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.tertiary,
                )
                Text(
                    text = stringResource(
                        R.string.exp_prestige_bonus_badge,
                        formatNumberLocalized(xp.prestigeBonusPercent, isBengali),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                    fontWeight = FontWeight.Bold,
                )
            }
            LinearProgressIndicator(
                progress = { xp.prestigeProgressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .testTag("exp_prestige_progress_bar"),
                color = colors.primary,
                trackColor = colors.surfaceVariant,
            )
        }
    }

    PlayerXpEngine.milestones.forEach { milestone ->
        val unlocked = xp.level >= milestone.level
        val isClaimed = milestone.level in claimed
        ExpGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(
                            R.string.exp_milestone_row_title,
                            formatNumberLocalized(milestone.level, isBengali),
                            InfiniteProgressionEngine.compactAmountLabel(milestone.rewardTaka, isBengali),
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (unlocked) colors.tertiary else colors.onSurface,
                    )
                    val descRes = milestoneTitleRes(milestone.level)
                    Text(
                        text = stringResource(descRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = { onClaimMilestone(milestone.level) },
                    enabled = unlocked && !isClaimed,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("exp_claim_lv_${milestone.level}"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.tertiary,
                        contentColor = colors.onTertiary,
                    ),
                ) {
                    Text(
                        text = stringResource(
                            when {
                                isClaimed -> R.string.exp_state_claimed
                                unlocked -> R.string.exp_action_claim
                                else -> R.string.exp_state_locked
                            }
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectorsAndFestivalTabContent(
    snapshot: ExpansionUiSnapshot,
    moneyTaka: Long,
    playerX: Float,
    playerZ: Float,
    festival: VillageFestivalType,
    weatherEvent: DynamicWeatherEvent,
    daysUntilFestival: Int,
    isBengali: Boolean,
    onUnlockSector: (String) -> Unit,
    onLocatePlace: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val xp = snapshot.xpSnapshot
    val lodMap = remember(playerX, playerZ, snapshot.unlockedSectorIds) {
        SectorStreamingManager.evaluateLodMap(playerX, playerZ, snapshot.unlockedSectorIds)
    }

    // Dynamic Festival & Weather banner
    ExpGlassCard(modifier = Modifier.testTag("exp_festival_card")) {
        Text(
            text = stringResource(festivalTitleRes(festival)),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colors.tertiary,
        )
        Text(
            text = stringResource(
                R.string.exp_weather_event_line,
                stringResource(weatherEventTitleRes(weatherEvent)),
                formatNumberLocalized(daysUntilFestival, isBengali),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }

    DistrictSectorCatalog.specs.filter { it.sectorId != "core_village" }.forEach { spec ->
        val row = snapshot.districtSectors.firstOrNull { it.sectorId == spec.sectorId }
        val isUnlocked = row?.isUnlocked == true
        val check = ProgressionGraph.checkSectorUnlock(
            spec = spec,
            playerLevel = xp.level,
            unlockedSectorIds = snapshot.unlockedSectorIds,
            moneyTaka = moneyTaka,
        )
        val lod = lodMap[spec.sectorId]
        val badgeLabel = stringResource(
            when {
                isUnlocked -> R.string.exp_badge_active
                check.allowed -> R.string.exp_badge_ready
                else -> R.string.exp_badge_locked
            }
        )
        val badgeBg = when {
            isUnlocked -> colors.primaryContainer
            check.allowed -> colors.tertiaryContainer
            else -> colors.surfaceVariant
        }
        val badgeFg = when {
            isUnlocked -> colors.onPrimaryContainer
            check.allowed -> colors.onTertiaryContainer
            else -> colors.onSurfaceVariant
        }
        ExpGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(sectorTitleRes(spec.sectorId)),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        ExpStatusBadge(label = badgeLabel, containerColor = badgeBg, contentColor = badgeFg)
                    }
                    Text(
                        text = stringResource(
                            R.string.exp_sector_req_line,
                            formatNumberLocalized(spec.requiredPlayerLevel, isBengali),
                            InfiniteProgressionEngine.compactAmountLabel(spec.costTaka, isBengali),
                            lod?.name ?: "UNLOADED",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    if (!isUnlocked) {
                        ExpPrereqChecklistRow(check = check, isBengali = isBengali)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isUnlocked) {
                    ExpLocateButton(
                        label = stringResource(R.string.exp_action_locate_place),
                        testTag = "exp_locate_sector_${spec.sectorId}",
                        onClick = { onLocatePlace(spec.waypointId) },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Button(
                        onClick = { onUnlockSector(spec.sectorId) },
                        enabled = check.allowed,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("exp_unlock_${spec.sectorId}"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.exp_action_unlock),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CropsMarketHatcheryTabContent(
    snapshot: ExpansionUiSnapshot,
    moneyTaka: Long,
    currentDay: Int,
    currentGameMinute: Double,
    isMonsoonOrRain: Boolean,
    festivalMult: Float,
    isBengali: Boolean,
    onOrchardAction: (String) -> Unit,
    onHatcheryAction: (String) -> Unit,
    onLocatePlace: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val playerLevel = snapshot.xpSnapshot.level
    Text(
        text = stringResource(R.string.exp_section_market_board),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = colors.onSurface,
    )
    ExpansionCropCatalog.crops.forEach { crop ->
        val quoted = MarketPriceBoardEngine.quotedPriceTaka(crop.baseSellTaka, crop.cropId, currentDay, festivalMult)
        val delta = MarketPriceBoardEngine.trendDeltaPercent(crop.cropId, currentDay)
        val sign = if (delta >= 0) "+" else ""
        ExpGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${stringResource(cropTitleRes(crop.cropId))} (Lv ${formatNumberLocalized(crop.unlockLevel, isBengali)})",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
                Text(
                    text = "৳${formatNumberLocalized(quoted, isBengali)} ($sign${formatNumberLocalized(delta, isBengali)}%)",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (delta >= 0) colors.primary else colors.error,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.exp_section_orchards),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
        )
        ExpLocateButton(
            label = stringResource(R.string.exp_action_locate_place),
            testTag = "exp_locate_orchard_hub",
            onClick = { onLocatePlace(WaypointIds.ORCHARD_STORE) },
        )
    }
    snapshot.orchards.forEach { tree ->
        val spec = ExpansionCropCatalog.orchard(tree.fruitType) ?: return@forEach
        val ready = tree.isPlanted && ExpansionCropCatalog.isOrchardReady(tree.plantedDay, tree.lastHarvestDay, currentDay, spec.regrowDays)
        val check = ProgressionGraph.checkOrchardPlant(
            spec = spec,
            playerLevel = playerLevel,
            unlockedSectorIds = snapshot.unlockedSectorIds,
            moneyTaka = moneyTaka,
        )
        val statusLabel = stringResource(
            when {
                tree.isPlanted && ready -> R.string.exp_state_ready
                tree.isPlanted -> R.string.exp_state_growing
                check.allowed -> R.string.exp_badge_ready
                else -> R.string.exp_badge_locked
            }
        )
        ExpGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(orchardTitleRes(tree.fruitType)),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        ExpStatusBadge(
                            label = statusLabel,
                            containerColor = when {
                                tree.isPlanted && ready -> colors.primaryContainer
                                !tree.isPlanted && check.allowed -> colors.tertiaryContainer
                                else -> colors.surfaceVariant
                            },
                            contentColor = when {
                                tree.isPlanted && ready -> colors.onPrimaryContainer
                                !tree.isPlanted && check.allowed -> colors.onTertiaryContainer
                                else -> colors.onSurfaceVariant
                            },
                        )
                    }
                    Text(
                        text = if (!tree.isPlanted) {
                            "৳${formatNumberLocalized(spec.plantCostTaka, isBengali)}"
                        } else if (ready) {
                            stringResource(R.string.exp_state_ready)
                        } else {
                            stringResource(R.string.exp_state_growing)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    if (!tree.isPlanted) {
                        ExpPrereqChecklistRow(check = check, isBengali = isBengali)
                    }
                }
                Button(
                    onClick = { onOrchardAction(tree.treeId) },
                    enabled = if (!tree.isPlanted) check.allowed else ready,
                    modifier = Modifier.height(48.dp).testTag("exp_orchard_${tree.treeId}"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                ) {
                    Text(
                        text = stringResource(if (!tree.isPlanted) R.string.exp_action_plant else R.string.exp_action_harvest),
                        maxLines = 1,
                    )
                }
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.exp_section_hatchery),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
        )
        ExpLocateButton(
            label = stringResource(R.string.exp_action_locate_place),
            testTag = "exp_locate_fishery_hub",
            onClick = { onLocatePlace(WaypointIds.FISHERY_OFFICE) },
        )
    }
    snapshot.hatcheryPonds.forEach { pond ->
        val spec = HatcheryCatalog.find(pond.species) ?: return@forEach
        val check = ProgressionGraph.checkHatcheryStock(
            spec = spec,
            playerLevel = playerLevel,
            unlockedSectorIds = snapshot.unlockedSectorIds,
            moneyTaka = moneyTaka,
        )
        val startedAt = snapshot.hatcheryStartedMinutes[pond.pondId]
        val requiredMins = HatcheryCatalog.effectiveGrowMinutes(spec, isMonsoonOrRain).toDouble().coerceAtLeast(1.0)
        val elapsedMins = if (startedAt != null) max(0.0, currentGameMinute - startedAt) else requiredMins
        val isStocked = pond.stockCount > 0
        val isHarvestReady = isStocked && (pond.isReady || startedAt == null || elapsedMins >= requiredMins)
        val remainingMins = ceil(max(0.0, requiredMins - elapsedMins)).toInt()
        val growthProgress = if (isStocked) (elapsedMins / requiredMins).toFloat().coerceIn(0f, 1f) else 0f

        ExpGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(hatcheryTitleRes(pond.species)),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        ExpStatusBadge(
                            label = stringResource(
                                when {
                                    isHarvestReady -> R.string.exp_state_ready
                                    isStocked -> R.string.exp_state_growing
                                    check.allowed -> R.string.exp_badge_ready
                                    else -> R.string.exp_badge_locked
                                }
                            ),
                            containerColor = when {
                                isHarvestReady -> colors.primaryContainer
                                isStocked -> colors.tertiaryContainer
                                check.allowed -> colors.tertiaryContainer
                                else -> colors.surfaceVariant
                            },
                            contentColor = when {
                                isHarvestReady -> colors.onPrimaryContainer
                                isStocked -> colors.onTertiaryContainer
                                check.allowed -> colors.onTertiaryContainer
                                else -> colors.onSurfaceVariant
                            },
                        )
                    }
                    Text(
                        text = when {
                            isHarvestReady -> stringResource(R.string.exp_state_ready)
                            isStocked -> stringResource(R.string.exp_hatchery_growing, formatNumberLocalized(remainingMins, isBengali))
                            else -> "৳${formatNumberLocalized(spec.stockCostTaka, isBengali)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    if (!isStocked) {
                        ExpPrereqChecklistRow(check = check, isBengali = isBengali)
                    }
                }
                Button(
                    onClick = { onHatcheryAction(pond.pondId) },
                    enabled = if (!isStocked) check.allowed else isHarvestReady,
                    modifier = Modifier.height(48.dp).testTag("exp_hatchery_${pond.pondId}"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                ) {
                    Text(
                        text = stringResource(if (!isStocked) R.string.exp_action_stock else R.string.exp_action_harvest),
                        maxLines = 1,
                    )
                }
            }
            if (isStocked && !isHarvestReady) {
                LinearProgressIndicator(
                    progress = { growthProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .testTag("exp_hatchery_progress_${pond.pondId}"),
                    color = colors.tertiary,
                    trackColor = colors.surfaceVariant,
                )
            }
        }
    }
}

internal fun rankTitleRes(rank: PlayerRankTier): Int = when (rank) {
    PlayerRankTier.NOVICE_FARMER -> R.string.rank_novice_farmer
    PlayerRankTier.IDEAL_HOMESTEADER -> R.string.rank_ideal_homesteader
    PlayerRankTier.AGRO_MAHAJAN -> R.string.rank_agro_mahajan
    PlayerRankTier.DISTRICT_LEADER -> R.string.rank_district_leader
    PlayerRankTier.MYTHIC_VISIONARY -> R.string.rank_mythic_visionary
    PlayerRankTier.EXPORT_EMPEROR -> R.string.rank_export_emperor
    PlayerRankTier.GOLDEN_VILLAGE_MASTER -> R.string.rank_golden_village_master
    PlayerRankTier.LEGENDARY_VISIONARY -> R.string.rank_legendary_visionary
}

internal fun milestoneTitleRes(level: Int): Int = when (level) {
    2 -> R.string.roadmap_m_lv2
    5 -> R.string.roadmap_m_lv5
    8 -> R.string.roadmap_m_lv8
    11 -> R.string.roadmap_m_lv11
    16 -> R.string.roadmap_m_lv16
    22 -> R.string.roadmap_m_lv22
    28 -> R.string.roadmap_m_lv28
    35 -> R.string.roadmap_m_lv35
    42 -> R.string.roadmap_m_lv42
    50 -> R.string.roadmap_m_lv50
    55 -> R.string.roadmap_m_lv55
    60 -> R.string.roadmap_m_lv60
    65 -> R.string.roadmap_m_lv65
    70 -> R.string.roadmap_m_lv70
    75 -> R.string.roadmap_m_lv75
    80 -> R.string.roadmap_m_lv80
    85 -> R.string.roadmap_m_lv85
    90 -> R.string.roadmap_m_lv90
    95 -> R.string.roadmap_m_lv95
    else -> R.string.roadmap_m_lv100
}

internal fun sectorTitleRes(id: String): Int = when (id) {
    "union_ganj" -> R.string.sector_union_ganj
    "river_port_char" -> R.string.sector_river_port
    "district_town" -> R.string.sector_district_town
    else -> R.string.sector_core_village
}

internal fun festivalTitleRes(f: VillageFestivalType): Int = when (f) {
    VillageFestivalType.POHELA_BOISHAKH -> R.string.festival_boishakh
    VillageFestivalType.NABANNO -> R.string.festival_nabanno
    VillageFestivalType.PITHA_UTSAB -> R.string.festival_pitha
    VillageFestivalType.GRAND_DISTRICT_FAIR -> R.string.festival_district_fair
    VillageFestivalType.NONE -> R.string.festival_none
}

internal fun weatherEventTitleRes(e: DynamicWeatherEvent): Int = when (e) {
    DynamicWeatherEvent.KALBOISHAKHI_STORM -> R.string.event_kalboishakhi
    DynamicWeatherEvent.WINTER_FOG -> R.string.event_winter_fog
    DynamicWeatherEvent.MONSOON_HILSA -> R.string.event_monsoon_hilsa
    DynamicWeatherEvent.CLEAR_GOLDEN -> R.string.event_clear_golden
}

internal fun cropTitleRes(id: String): Int = when (id) {
    "corn" -> R.string.exp_crop_corn
    "mustard" -> R.string.exp_crop_mustard
    "sugarcane" -> R.string.exp_crop_sugarcane
    "onion" -> R.string.exp_crop_onion
    else -> R.string.exp_crop_chili
}

internal fun orchardTitleRes(id: String): Int = when (id) {
    "MANGO" -> R.string.orchard_mango
    "BANANA" -> R.string.orchard_banana
    "LITCHI" -> R.string.orchard_litchi
    else -> R.string.orchard_jackfruit
}

internal fun hatcheryTitleRes(id: String): Int = when (id) {
    "ROHU" -> R.string.hatchery_rohu
    "KATLA" -> R.string.hatchery_katla
    "PANGAS" -> R.string.hatchery_pangas
    else -> R.string.hatchery_hilsa
}
