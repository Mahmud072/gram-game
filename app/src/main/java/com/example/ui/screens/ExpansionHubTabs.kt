package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.repository.ExpansionUiSnapshot
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.graphics.Color
import com.example.domain.DistrictSectorIds
import com.example.domain.FactoryCatalog
import com.example.domain.FleetVehicleCatalog
import com.example.domain.FurnitureCatalog
import com.example.domain.FurnitureSpec
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.ProgressionGraph
import com.example.domain.ProgressionUnlockCheck
import com.example.domain.RuralBankEngine
import com.example.domain.WaypointIds
import com.example.domain.WorkerCatalog
import com.example.domain.WorkerLiveStatus
import com.example.domain.WorkerSimPhase
import com.example.domain.WorkerTasks
import com.example.domain.formatNumberLocalized

@Composable
internal fun ExpGlassCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface.copy(alpha = 0.80f),
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}

@Composable
internal fun ExpStatusBadge(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExpPrereqChecklistRow(
    check: ProgressionUnlockCheck,
    isBengali: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val levelMark = if (check.levelMet) "✓" else "✗"
        ExpStatusBadge(
            label = "$levelMark Lv ${formatNumberLocalized(check.requiredLevel, isBengali)}",
            containerColor = if (check.levelMet) colors.primaryContainer else colors.errorContainer,
            contentColor = if (check.levelMet) colors.onPrimaryContainer else colors.onErrorContainer,
        )
        val reqSector = check.requiredSectorId
        if (!reqSector.isNullOrBlank() && reqSector != DistrictSectorIds.CORE_VILLAGE) {
            val sectorMark = if (check.sectorMet) "✓" else "✗"
            ExpStatusBadge(
                label = "$sectorMark ${stringResource(R.string.exp_req_sector, stringResource(sectorTitleRes(reqSector)))}",
                containerColor = if (check.sectorMet) colors.primaryContainer else colors.errorContainer,
                contentColor = if (check.sectorMet) colors.onPrimaryContainer else colors.onErrorContainer,
            )
        }
        if (check.requiredInputQty > 0) {
            val inputMark = if (check.inputMet) "✓" else "✗"
            ExpStatusBadge(
                label = "$inputMark ${stringResource(
                    R.string.exp_req_input,
                    formatNumberLocalized(check.availableInputQty, isBengali),
                    formatNumberLocalized(check.requiredInputQty, isBengali),
                )}",
                containerColor = if (check.inputMet) colors.primaryContainer else colors.errorContainer,
                contentColor = if (check.inputMet) colors.onPrimaryContainer else colors.onErrorContainer,
            )
        }
    }
}

@Composable
internal fun ExpLocateButton(
    label: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(48.dp).testTag(testTag),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Icon(
            imageVector = Icons.Default.MyLocation,
            contentDescription = null,
            tint = colors.onSurface,
            modifier = Modifier.size(16.dp).padding(end = 2.dp),
        )
        Text(
            text = label,
            color = colors.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
internal fun FactoryAndStorageTabContent(
    snapshot: ExpansionUiSnapshot,
    moneyTaka: Long,
    currentGameMinute: Double,
    isBengali: Boolean,
    onStartFactory: (String) -> Unit,
    onBuyFactorySupply: (String) -> Unit,
    onCollectFactory: (Long, Boolean) -> Unit,
    onSellStorage: (String) -> Unit,
    onLocatePlace: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val playerLevel = snapshot.xpSnapshot.level
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.exp_section_factories),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
        )
        ExpLocateButton(
            label = stringResource(R.string.exp_action_locate_place),
            testTag = "exp_locate_factory_hub",
            onClick = { onLocatePlace(WaypointIds.RICE_MILL) },
        )
    }
    FactoryCatalog.recipes.forEach { recipe ->
        val activeJob = snapshot.factoryJobs.firstOrNull { it.recipeId == recipe.recipeId }
        val isReady = activeJob != null && FactoryCatalog.isJobReady(
            activeJob.startedGameMinute,
            activeJob.durationMinutes,
            currentGameMinute,
        )
        val availableInput = snapshot.availableFactoryInputQty(recipe.inputItemId)
        val check = ProgressionGraph.checkFactoryStart(
            recipe = recipe,
            playerLevel = playerLevel,
            unlockedSectorIds = snapshot.unlockedSectorIds,
            availableInputQty = availableInput,
            moneyTaka = moneyTaka,
        )
        val canBuySupply = recipe.supplyBuyCostTaka > 0L &&
            check.sectorMet &&
            check.levelMet &&
            moneyTaka >= (recipe.supplyBuyCostTaka * recipe.inputQty)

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
                            text = stringResource(recipeTitleRes(recipe.recipeId)),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        ExpStatusBadge(
                            label = stringResource(
                                when {
                                    isReady -> R.string.exp_state_ready
                                    activeJob != null -> R.string.exp_state_running
                                    check.allowed -> R.string.exp_badge_ready
                                    else -> R.string.exp_badge_locked
                                }
                            ),
                            containerColor = when {
                                isReady -> colors.primaryContainer
                                activeJob != null -> colors.tertiaryContainer
                                check.allowed -> colors.primaryContainer
                                else -> colors.surfaceVariant
                            },
                            contentColor = when {
                                isReady -> colors.onPrimaryContainer
                                activeJob != null -> colors.onTertiaryContainer
                                check.allowed -> colors.onPrimaryContainer
                                else -> colors.onSurfaceVariant
                            },
                        )
                    }
                    Text(
                        text = "৳${formatNumberLocalized(recipe.processedValueTaka, isBengali)} · ${formatNumberLocalized(recipe.durationMinutes.toInt(), isBengali)} min",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    if (activeJob == null) {
                        ExpPrereqChecklistRow(check = check, isBengali = isBengali)
                    }
                }
            }
            if (activeJob == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (recipe.supplyBuyCostTaka > 0L) {
                        val supplyTotal = recipe.supplyBuyCostTaka * recipe.inputQty
                        OutlinedButton(
                            onClick = { onBuyFactorySupply(recipe.recipeId) },
                            enabled = canBuySupply,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("exp_buy_supply_${recipe.recipeId}"),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                            border = BorderStroke(1.dp, colors.outlineVariant),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.exp_action_buy_supply,
                                    formatNumberLocalized(supplyTotal, isBengali),
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                    Button(
                        onClick = { onStartFactory(recipe.recipeId) },
                        enabled = check.allowed,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("exp_start_${recipe.recipeId}"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                    ) {
                        Text(stringResource(R.string.exp_action_process), maxLines = 1)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onCollectFactory(activeJob.jobId, true) },
                        enabled = isReady,
                        modifier = Modifier.weight(1f).height(48.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                    ) {
                        Text(stringResource(R.string.exp_action_store), maxLines = 1)
                    }
                    Button(
                        onClick = { onCollectFactory(activeJob.jobId, false) },
                        enabled = isReady,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("exp_collect_${recipe.recipeId}"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                    ) {
                        Text(
                            stringResource(if (isReady) R.string.exp_action_sell else R.string.exp_state_running),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    Text(
        text = stringResource(R.string.exp_section_storage),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = colors.onSurface,
    )
    if (snapshot.storageItems.isEmpty()) {
        ExpGlassCard {
            Text(
                text = stringResource(R.string.exp_storage_empty),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    } else {
        snapshot.storageItems.forEach { item ->
            ExpGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${item.itemId} ×${formatNumberLocalized(item.quantity, isBengali)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Button(
                        onClick = { onSellStorage(item.itemId) },
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text(stringResource(R.string.exp_action_sell), maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
internal fun WorkersAndFleetTabContent(
    snapshot: ExpansionUiSnapshot,
    moneyTaka: Long,
    isBengali: Boolean,
    workerLiveStatuses: Map<String, WorkerLiveStatus>,
    onToggleWorker: (String) -> Unit,
    onSetWorkerTask: (String, String) -> Unit,
    onToggleWorkerPaused: (String) -> Unit,
    onLocateWorker: (String) -> Unit,
    onRunWorkerShift: () -> Unit,
    onVehicleBuyUpgrade: (String) -> Unit,
    onVehicleRecall: (String) -> Unit,
    onLocatePlace: (String) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = stringResource(R.string.exp_section_workers),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = colors.onSurface,
    )
    ExpGlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(
                    R.string.exp_workers_active_count,
                    formatNumberLocalized(snapshot.workers.count { it.isHired }, isBengali),
                ),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
            )
            Button(
                onClick = onRunWorkerShift,
                enabled = snapshot.workers.any { it.isHired },
                modifier = Modifier.height(48.dp).testTag("exp_run_worker_shift"),
            ) {
                Text(stringResource(R.string.exp_action_run_shift), maxLines = 1)
            }
        }
    }
    val hiredWorkerIds = snapshot.workers.filter { it.isHired }.map { it.workerId }.toSet()
    WorkerCatalog.sortedRoster(snapshot.workers).forEach { w ->
        val spec = WorkerCatalog.find(w.workerId)
        val signFee = if (w.isHired) 0L else (w.dailyWageTaka * 2L)
        val hireCheck = ProgressionGraph.checkWorkerHire(
            workerId = w.workerId,
            playerLevel = snapshot.xpSnapshot.level,
            unlockedSectorIds = snapshot.unlockedSectorIds,
            hiredWorkerIds = hiredWorkerIds,
            moneyTaka = moneyTaka,
            signFeeTaka = signFee,
        )
        val prereqWorkerMissing = !w.isHired &&
            spec?.prerequisiteWorkerId != null &&
            spec.prerequisiteWorkerId !in hiredWorkerIds
        val isPaused = WorkerTasks.isPaused(w.assignedTask)
        val isUnpaid = w.workerId in snapshot.unpaidWorkerIds
        val liveStatus = workerLiveStatuses[w.workerId]
        val effectivePhase = when {
            !w.isHired -> WorkerSimPhase.HIDDEN
            isPaused -> WorkerSimPhase.PAUSED_REST
            isUnpaid -> WorkerSimPhase.PAUSED_UNPAID
            else -> liveStatus?.phase ?: WorkerSimPhase.IDLE
        }
        val statusDotColor = when (effectivePhase) {
            WorkerSimPhase.WORKING, WorkerSimPhase.DELIVERING -> colors.primary
            WorkerSimPhase.WALKING -> colors.tertiary
            WorkerSimPhase.PAUSED_UNPAID -> colors.error
            WorkerSimPhase.PAUSED_REST -> colors.outline
            else -> colors.secondary
        }
        ExpGlassCard(modifier = Modifier.testTag("exp_worker_card_${w.workerId}")) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (spec != null) {
                            ExpStatusBadge(
                                label = "#${formatNumberLocalized(spec.serialOrder, isBengali)}",
                                containerColor = if (w.isHired || hireCheck.allowed) colors.primaryContainer else colors.surfaceVariant,
                                contentColor = if (w.isHired || hireCheck.allowed) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = stringResource(workerTitleRes(w.workerId)),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                    }
                    Text(
                        text = "৳${formatNumberLocalized(w.dailyWageTaka, isBengali)}/day · ${stringResource(workerTaskLabelRes(w.assignedTask))}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    if (!w.isHired) {
                        ExpPrereqChecklistRow(check = hireCheck, isBengali = isBengali)
                        if (prereqWorkerMissing) {
                            Text(
                                text = stringResource(R.string.v21_worker_prereq_prev),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.error,
                            )
                        }
                    }
                    if (w.isHired) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = colors.primaryContainer.copy(alpha = 0.85f),
                                contentColor = colors.onPrimaryContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.exp_worker_permanent_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            if (isUnpaid) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = colors.errorContainer.copy(alpha = 0.90f),
                                    contentColor = colors.onErrorContainer,
                                ) {
                                    Text(
                                        text = stringResource(R.string.exp_worker_unpaid_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                Button(
                    onClick = { onToggleWorker(w.workerId) },
                    enabled = w.isHired || hireCheck.allowed,
                    modifier = Modifier.height(48.dp).testTag("exp_worker_${w.workerId}"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (w.isHired) colors.secondary else colors.primary,
                        contentColor = if (w.isHired) colors.onSecondary else colors.onPrimary,
                    ),
                ) {
                    Text(
                        stringResource(
                            when {
                                w.isHired -> R.string.exp_action_release
                                hireCheck.allowed -> R.string.exp_action_hire
                                else -> R.string.exp_badge_locked
                            },
                        ),
                        maxLines = 1,
                    )
                }
            }
            if (w.isHired) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(statusDotColor, CircleShape),
                    )
                    Text(
                        text = stringResource(workerStatusLabelRes(effectivePhase)),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurface,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onLocateWorker(w.workerId) },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("exp_locate_${w.workerId}"),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Icon(
                            imageVector = Icons.Default.MyLocation,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp).padding(end = 2.dp),
                        )
                        Text(
                            text = stringResource(R.string.exp_worker_action_locate),
                            maxLines = 1,
                        )
                    }
                    Button(
                        onClick = { onToggleWorkerPaused(w.workerId) },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("exp_pause_${w.workerId}"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isPaused) colors.primary else colors.surfaceVariant,
                            contentColor = if (isPaused) colors.onPrimary else colors.onSurface,
                        ),
                    ) {
                        Icon(
                            imageVector = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp).padding(end = 2.dp),
                        )
                        Text(
                            text = stringResource(
                                if (isPaused) R.string.exp_worker_action_resume else R.string.exp_worker_action_pause
                            ),
                            maxLines = 1,
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WorkerTasks.assignableTasks.forEach { taskKey ->
                        val selected = w.assignedTask == taskKey
                        FilterChip(
                            selected = selected,
                            onClick = { onSetWorkerTask(w.workerId, taskKey) },
                            label = {
                                Text(
                                    text = stringResource(workerTaskLabelRes(taskKey)),
                                    maxLines = 1,
                                )
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("exp_task_${w.workerId}_$taskKey"),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = colors.surfaceVariant.copy(alpha = 0.72f),
                                labelColor = colors.onSurface,
                                selectedContainerColor = colors.tertiary,
                                selectedLabelColor = colors.onTertiary,
                            ),
                        )
                    }
                }
            }
        }
    }

    Text(
        text = stringResource(R.string.exp_section_fleet),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = colors.onSurface,
    )
    snapshot.fleetVehicles.forEach { v ->
        val spec = FleetVehicleCatalog.find(v.vehicleId) ?: return@forEach
        val cost = if (!v.isOwned) spec.purchaseCostTaka else FleetVehicleCatalog.upgradeCostTaka(spec, v.upgradeLevel)
        val check = ProgressionGraph.checkVehicleBuy(
            spec = spec,
            playerLevel = snapshot.xpSnapshot.level,
            unlockedSectorIds = snapshot.unlockedSectorIds,
            moneyTaka = moneyTaka,
        )
        val canAction = if (!v.isOwned) check.allowed else moneyTaka >= cost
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
                            text = stringResource(vehicleTitleRes(v.vehicleId)),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        if (!v.isOwned) {
                            ExpStatusBadge(
                                label = stringResource(if (check.allowed) R.string.exp_badge_ready else R.string.exp_badge_locked),
                                containerColor = if (check.allowed) colors.tertiaryContainer else colors.surfaceVariant,
                                contentColor = if (check.allowed) colors.onTertiaryContainer else colors.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        text = if (!v.isOwned) {
                            "৳${InfiniteProgressionEngine.compactAmountLabel(cost, isBengali)}"
                        } else {
                            "Lv ${formatNumberLocalized(v.upgradeLevel, isBengali)} · Cap ${formatNumberLocalized(v.cargoCapacity, isBengali)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    if (!v.isOwned) {
                        ExpPrereqChecklistRow(check = check, isBengali = isBengali)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (v.isOwned) {
                        OutlinedButton(
                            onClick = { onVehicleRecall(v.vehicleId) },
                            modifier = Modifier.height(48.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                        ) {
                            Text(stringResource(R.string.exp_action_recall), maxLines = 1)
                        }
                    }
                    Button(
                        onClick = { onVehicleBuyUpgrade(v.vehicleId) },
                        enabled = canAction,
                        modifier = Modifier.height(48.dp).testTag("exp_vehicle_${v.vehicleId}"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                    ) {
                        Text(stringResource(if (!v.isOwned) R.string.exp_action_buy else R.string.exp_action_upgrade), maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
internal fun HomeDecorAndBankTabContent(
    snapshot: ExpansionUiSnapshot,
    moneyTaka: Long,
    isBengali: Boolean,
    onPlaceFurniture: (String, Int, Int) -> Unit,
    onResetFurniture: (String) -> Unit,
    onBankDeposit: (Long) -> Unit,
    onBankWithdraw: (Long) -> Unit,
    onBankBorrow: (Long) -> Unit,
    onBankRepay: (Long) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var selectedX by remember { mutableIntStateOf(0) }
    var selectedY by remember { mutableIntStateOf(0) }

    Text(
        text = stringResource(
            R.string.exp_section_home_decor,
            formatNumberLocalized(snapshot.comfortScore, isBengali),
            formatNumberLocalized(snapshot.restEnergyBonus, isBengali),
            formatNumberLocalized(snapshot.dailyXpBonusPct, isBengali),
        ),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = colors.onSurface,
    )

    // Compact 6x5 interior grid with reserved doorway cells highlighted
    ExpGlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Grid (${selectedX}, ${selectedY})",
                style = MaterialTheme.typography.labelLarge,
                color = colors.tertiary,
            )
            OutlinedButton(
                onClick = { onResetFurniture(FurnitureCatalog.ZONE_INTERIOR) },
                modifier = Modifier.height(48.dp).testTag("exp_room_reset_button"),
            ) {
                Text(stringResource(R.string.exp_action_reset_room), maxLines = 1)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (y in 0 until FurnitureCatalog.GRID_ROWS) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (x in 0 until FurnitureCatalog.GRID_COLS) {
                        val isDoor = (x to y) in FurnitureCatalog.RESERVED_DOORWAY_CELLS
                        val isOccupied = snapshot.placedFurniture.any {
                            it.zone == FurnitureCatalog.ZONE_INTERIOR && it.gridX == x && it.gridY == y
                        }
                        val isSelected = selectedX == x && selectedY == y
                        val bg = when {
                            isDoor -> colors.errorContainer.copy(alpha = 0.7f)
                            isOccupied -> colors.primaryContainer
                            isSelected -> colors.tertiary.copy(alpha = 0.45f)
                            else -> colors.surfaceVariant.copy(alpha = 0.55f)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .background(bg, RoundedCornerShape(6.dp))
                                .clickable(enabled = !isDoor) {
                                    selectedX = x
                                    selectedY = y
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = when {
                                    isDoor -> "×"
                                    isOccupied -> "■"
                                    else -> "$x,$y"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }

    val interiorItems = remember { FurnitureCatalog.specs.filter { it.zone == FurnitureCatalog.ZONE_INTERIOR } }
    val courtyardItems = remember { FurnitureCatalog.specs.filter { it.zone == FurnitureCatalog.ZONE_COURTYARD } }

    Text(
        text = stringResource(R.string.exp_section_interior),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = colors.tertiary,
    )
    interiorItems.forEach { furn ->
        FurnitureCatalogCard(
            furn = furn,
            snapshot = snapshot,
            moneyTaka = moneyTaka,
            selectedX = selectedX,
            selectedY = selectedY,
            isBengali = isBengali,
            onPlaceFurniture = onPlaceFurniture,
        )
    }

    Text(
        text = stringResource(R.string.exp_section_courtyard),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = colors.tertiary,
    )
    courtyardItems.forEach { furn ->
        FurnitureCatalogCard(
            furn = furn,
            snapshot = snapshot,
            moneyTaka = moneyTaka,
            selectedX = selectedX,
            selectedY = selectedY,
            isBengali = isBengali,
            onPlaceFurniture = onPlaceFurniture,
        )
    }

    // Rural Bank Savings & Loan
    val bank = snapshot.bankAccount
    val maxLoan = RuralBankEngine.maxLoanForLevel(snapshot.xpSnapshot.level)
    Text(
        text = stringResource(R.string.exp_section_bank),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = colors.onSurface,
    )
    ExpGlassCard(modifier = Modifier.testTag("exp_bank_card")) {
        Text(
            text = stringResource(
                R.string.exp_bank_summary,
                InfiniteProgressionEngine.compactAmountLabel(bank.savingsBalance, isBengali),
                InfiniteProgressionEngine.compactAmountLabel(bank.loanPrincipal, isBengali),
            ),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { onBankDeposit(1_000L) },
                enabled = moneyTaka >= 1_000L,
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Text(stringResource(R.string.exp_bank_deposit), maxLines = 1)
            }
            OutlinedButton(
                onClick = { onBankWithdraw(1_000L) },
                enabled = bank.savingsBalance >= 1_000L,
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Text(stringResource(R.string.exp_bank_withdraw), maxLines = 1)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { onBankBorrow(minOf(5_000L, maxLoan)) },
                enabled = bank.loanPrincipal == 0L && maxLoan >= 1_000L,
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Text(stringResource(R.string.exp_bank_borrow), maxLines = 1)
            }
            OutlinedButton(
                onClick = { onBankRepay(5_000L) },
                enabled = bank.loanPrincipal > 0L && moneyTaka > 0L,
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Text(stringResource(R.string.exp_bank_repay), maxLines = 1)
            }
        }
    }
}

@Composable
private fun FurnitureCatalogCard(
    furn: FurnitureSpec,
    snapshot: ExpansionUiSnapshot,
    moneyTaka: Long,
    selectedX: Int,
    selectedY: Int,
    isBengali: Boolean,
    onPlaceFurniture: (String, Int, Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val check = ProgressionGraph.checkFurniturePlace(
        spec = furn,
        playerLevel = snapshot.xpSnapshot.level,
        unlockedSectorIds = snapshot.unlockedSectorIds,
        moneyTaka = moneyTaka,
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
                        text = stringResource(furnitureTitleRes(furn.furnitureId)),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                    )
                    ExpStatusBadge(
                        label = stringResource(if (check.allowed) R.string.exp_badge_ready else R.string.exp_badge_locked),
                        containerColor = if (check.allowed) colors.primaryContainer else colors.surfaceVariant,
                        contentColor = if (check.allowed) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    )
                }
                Text(
                    text = "৳${formatNumberLocalized(furn.costTaka, isBengali)} · +${formatNumberLocalized(furn.comfortPoints, isBengali)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                ExpPrereqChecklistRow(check = check, isBengali = isBengali)
            }
            Button(
                onClick = { onPlaceFurniture(furn.furnitureId, selectedX, selectedY) },
                enabled = check.allowed,
                modifier = Modifier.height(48.dp).testTag("exp_place_${furn.furnitureId}"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                ),
            ) {
                Text(stringResource(R.string.exp_action_place), maxLines = 1)
            }
        }
    }
}

private fun recipeTitleRes(id: String): Int = when (id) {
    "mill_rice" -> R.string.recipe_mill_rice
    "press_mustard_oil" -> R.string.recipe_mustard_oil
    "boil_sugarcane_gur" -> R.string.recipe_sugarcane_gur
    "bake_village_cake" -> R.string.recipe_bakery_cake
    else -> R.string.recipe_dairy_ghee
}

private fun workerTitleRes(id: String): Int = when (id) {
    "w_farmer_rahim" -> R.string.worker_rahim
    "w_gardener_amina" -> R.string.worker_amina
    "w_miller_karim" -> R.string.worker_karim
    "w_livestock_salam" -> R.string.worker_salam
    else -> R.string.worker_babul
}

private fun workerTaskLabelRes(taskKey: String): Int = when (taskKey) {
    WorkerTasks.WATER_CROPS -> R.string.worker_task_water_crops
    WorkerTasks.HARVEST_CROPS -> R.string.worker_task_harvest_crops
    WorkerTasks.HARVEST_ORCHARD -> R.string.worker_task_harvest_orchard
    WorkerTasks.FEED_ANIMALS -> R.string.worker_task_feed_animals
    WorkerTasks.COLLECT_PRODUCTS -> R.string.worker_task_collect_products
    WorkerTasks.RUN_MILL -> R.string.worker_task_run_mill
    WorkerTasks.SELL_SURPLUS -> R.string.worker_task_sell_surplus
    WorkerTasks.PAUSED -> R.string.worker_status_paused
    else -> R.string.worker_status_idle
}

private fun workerStatusLabelRes(phase: WorkerSimPhase): Int = when (phase) {
    WorkerSimPhase.HIDDEN -> R.string.worker_status_hidden
    WorkerSimPhase.PAUSED_REST -> R.string.worker_status_paused
    WorkerSimPhase.PAUSED_UNPAID -> R.string.worker_status_unpaid
    WorkerSimPhase.IDLE -> R.string.worker_status_idle
    WorkerSimPhase.WALKING -> R.string.worker_status_walking
    WorkerSimPhase.WORKING -> R.string.worker_status_working
    WorkerSimPhase.DELIVERING -> R.string.worker_status_delivering
}

private fun vehicleTitleRes(id: String): Int = when (id) {
    "cargo_van" -> R.string.vehicle_cargo_van
    "mini_tractor" -> R.string.vehicle_mini_tractor
    else -> R.string.vehicle_engine_trawler
}

private fun furnitureTitleRes(id: String): Int = when (id) {
    "furn_wooden_bed" -> R.string.furn_wooden_bed
    "furn_almira" -> R.string.furn_almira
    "furn_sofa_set" -> R.string.furn_sofa_set
    "furn_wall_clock" -> R.string.furn_wall_clock
    "furn_chandelier" -> R.string.furn_chandelier
    "furn_carpet" -> R.string.furn_carpet
    "furn_flower_pot" -> R.string.furn_flower_pot
    else -> R.string.furn_gazebo_bench
}
