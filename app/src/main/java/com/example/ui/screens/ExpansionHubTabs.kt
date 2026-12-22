package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.example.domain.FactoryCatalog
import com.example.domain.FleetVehicleCatalog
import com.example.domain.FurnitureCatalog
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.RuralBankEngine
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
internal fun FactoryAndStorageTabContent(
    snapshot: ExpansionUiSnapshot,
    currentGameMinute: Double,
    isBengali: Boolean,
    onStartFactory: (String) -> Unit,
    onCollectFactory: (Long, Boolean) -> Unit,
    onSellStorage: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = stringResource(R.string.exp_section_factories),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = colors.onSurface,
    )
    FactoryCatalog.recipes.forEach { recipe ->
        val activeJob = snapshot.factoryJobs.firstOrNull { it.recipeId == recipe.recipeId }
        val isReady = activeJob != null && FactoryCatalog.isJobReady(
            activeJob.startedGameMinute,
            activeJob.durationMinutes,
            currentGameMinute,
        )
        ExpGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(recipeTitleRes(recipe.recipeId)),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Lv ${formatNumberLocalized(recipe.unlockLevel, isBengali)} · ৳${formatNumberLocalized(recipe.processedValueTaka, isBengali)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (activeJob == null) {
                    Button(
                        onClick = { onStartFactory(recipe.recipeId) },
                        modifier = Modifier.height(48.dp).testTag("exp_start_${recipe.recipeId}"),
                    ) {
                        Text(stringResource(R.string.exp_action_process), maxLines = 1)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { onCollectFactory(activeJob.jobId, true) },
                            enabled = isReady,
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text(stringResource(R.string.exp_action_store), maxLines = 1)
                        }
                        Button(
                            onClick = { onCollectFactory(activeJob.jobId, false) },
                            enabled = isReady,
                            modifier = Modifier.height(48.dp).testTag("exp_collect_${recipe.recipeId}"),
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
    onToggleWorker: (String) -> Unit,
    onRunWorkerShift: () -> Unit,
    onVehicleBuyUpgrade: (String) -> Unit,
    onVehicleRecall: (String) -> Unit,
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
    snapshot.workers.forEach { w ->
        ExpGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(workerTitleRes(w.workerId)),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "৳${formatNumberLocalized(w.dailyWageTaka, isBengali)}/day · ${w.role}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = { onToggleWorker(w.workerId) },
                    modifier = Modifier.height(48.dp).testTag("exp_worker_${w.workerId}"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (w.isHired) colors.secondary else colors.primary,
                    ),
                ) {
                    Text(
                        stringResource(if (w.isHired) R.string.exp_action_release else R.string.exp_action_hire),
                        maxLines = 1,
                    )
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
        ExpGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(vehicleTitleRes(v.vehicleId)),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (!v.isOwned) {
                            "Lv ${formatNumberLocalized(spec.unlockLevel, isBengali)} · ৳${InfiniteProgressionEngine.compactAmountLabel(cost, isBengali)}"
                        } else {
                            "Lv ${formatNumberLocalized(v.upgradeLevel, isBengali)} · Cap ${formatNumberLocalized(v.cargoCapacity, isBengali)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (v.isOwned) {
                        OutlinedButton(
                            onClick = { onVehicleRecall(v.vehicleId) },
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text(stringResource(R.string.exp_action_recall), maxLines = 1)
                        }
                    }
                    Button(
                        onClick = { onVehicleBuyUpgrade(v.vehicleId) },
                        enabled = moneyTaka >= cost,
                        modifier = Modifier.height(48.dp).testTag("exp_vehicle_${v.vehicleId}"),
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

    FurnitureCatalog.specs.take(4).forEach { furn ->
        ExpGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(furnitureTitleRes(furn.furnitureId)),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "৳${formatNumberLocalized(furn.costTaka, isBengali)} · +${formatNumberLocalized(furn.comfortPoints, isBengali)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = { onPlaceFurniture(furn.furnitureId, selectedX, selectedY) },
                    enabled = moneyTaka >= furn.costTaka,
                    modifier = Modifier.height(48.dp).testTag("exp_place_${furn.furnitureId}"),
                ) {
                    Text(stringResource(R.string.exp_action_place), maxLines = 1)
                }
            }
        }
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
