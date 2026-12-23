package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AppLanguage
import com.example.data.db.CropPlotEntity
import com.example.data.db.CropType
import com.example.domain.CropGrowthEngine
import com.example.domain.FarmingBalance
import com.example.domain.GameCatalog
import com.example.domain.ItemIds
import com.example.domain.formatDurationLocalized
import com.example.domain.formatNumberLocalized
import com.example.ui.controls.RightSideGameplayDrawer
import kotlin.math.roundToInt

@Composable
fun FarmPlotOverlay(
    plot: CropPlotEntity,
    energyCondition: Int,
    isRaining: Boolean,
    hasSteelHoe: Boolean,
    hasLargeWateringCan: Boolean,
    ownedQuantity: (String) -> Int,
    language: AppLanguage,
    onTill: () -> Unit,
    onPlant: (CropType) -> Unit,
    onWater: () -> Unit,
    onFertilize: () -> Unit,
    onHarvest: () -> Unit,
    onUproot: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)
    val isBengali = language == AppLanguage.BENGALI
    var showUprootConfirm by remember(plot.plotId) { mutableStateOf(false) }

    val tillCost = FarmingBalance.tillEnergyCost(hasSteelHoe)
    val waterCost = FarmingBalance.waterEnergyCost(hasLargeWateringCan)
    val compostCount = ownedQuantity(ItemIds.FERTILIZER_COMPOST)
    val isFallow = !plot.soilPrepared && plot.cropType == null
    val isTilledEmpty = plot.soilPrepared && plot.cropType == null
    val crop = plot.cropType

    val statusTextRes = when {
        isFallow -> R.string.plot_status_fallow
        isTilledEmpty -> R.string.plot_status_ready_plant
        plot.isReadyToHarvest -> R.string.plot_status_ready_harvest
        else -> R.string.plot_status_growing
    }
    val statusBg = when {
        plot.isReadyToHarvest -> MaterialTheme.colorScheme.tertiaryContainer
        crop != null -> MaterialTheme.colorScheme.primaryContainer
        isTilledEmpty -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val statusFg = when {
        plot.isReadyToHarvest -> MaterialTheme.colorScheme.onTertiaryContainer
        crop != null -> MaterialTheme.colorScheme.onPrimaryContainer
        isTilledEmpty -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    RightSideGameplayDrawer(testTag = "farm_plot_overlay", modifier = modifier) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.plot_title_format,
                            formatNumberLocalized(plot.plotId, isBengali),
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("plot_close_button"),
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                // Status badge + Energy chip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(shape = RoundedCornerShape(12.dp), color = statusBg) {
                        Text(
                            text = stringResource(statusTextRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = statusFg,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.88f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Default.Bolt,
                                contentDescription = stringResource(R.string.cd_energy),
                                tint = energyTintFor(energyCondition),
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(
                                    R.string.hud_energy_fraction,
                                    formatNumberLocalized(energyCondition, isBengali),
                                    formatNumberLocalized(FarmingBalance.ENERGY_MAX, isBengali),
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Soil & crop summary card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val wet = plot.isWatered || (isRaining && !isFallow)
                            SoilBadge(
                                icon = Icons.Default.WaterDrop,
                                text = stringResource(
                                    when {
                                        isFallow -> R.string.plot_soil_untilled
                                        isRaining && wet -> R.string.plot_soil_rain_wet
                                        wet -> R.string.plot_soil_wet
                                        else -> R.string.plot_soil_dry
                                    }
                                ),
                                highlighted = wet,
                            )
                            if (!isFallow) {
                                SoilBadge(
                                    icon = Icons.Default.Eco,
                                    text = stringResource(
                                        if (plot.isFertilized) R.string.plot_fertilized_yes
                                        else R.string.plot_fertilized_no
                                    ),
                                    highlighted = plot.isFertilized,
                                )
                            }
                        }

                        if (crop != null) {
                            val def = GameCatalog.cropFor(crop)
                            val frac = CropGrowthEngine.growthFraction(plot)
                            val pct = (frac * 100f).roundToInt()
                            val expectedYield = def.baseYield + if (plot.isFertilized) def.fertilizedBonusYield else 0
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = cropIcon(crop),
                                    contentDescription = null,
                                    tint = if (plot.isReadyToHarvest) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = stringResource(cropNameRes(crop)),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = if (plot.isReadyToHarvest) {
                                        stringResource(R.string.plot_stage_ready)
                                    } else {
                                        stringResource(
                                            R.string.plot_stage_format,
                                            formatNumberLocalized(plot.growthStage + 1, isBengali),
                                            formatNumberLocalized(pct, isBengali),
                                        )
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (plot.isReadyToHarvest) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { frac },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = if (plot.isReadyToHarvest) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surface,
                                strokeCap = StrokeCap.Round,
                            )
                            Text(
                                text = when {
                                    plot.isReadyToHarvest -> stringResource(
                                        R.string.plot_yield_ready,
                                        formatNumberLocalized(expectedYield, isBengali),
                                    )
                                    !plot.isWatered && !isRaining -> stringResource(R.string.plot_growth_paused_dry)
                                    else -> stringResource(
                                        R.string.plot_growth_remaining,
                                        formatDurationLocalized(
                                            CropGrowthEngine.remainingEffectiveMinutes(plot),
                                            isBengali,
                                        ),
                                        formatNumberLocalized(expectedYield, isBengali),
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (!plot.isWatered && !isRaining && !plot.isReadyToHarvest) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        } else {
                            Text(
                                text = stringResource(
                                    if (isFallow) R.string.plot_hint_fallow else R.string.plot_hint_choose_seed
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Actions area
                when {
                    isFallow -> {
                        Button(
                            onClick = onTill,
                            enabled = energyCondition >= tillCost,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("plot_till_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Default.Agriculture, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    R.string.plot_action_till_cost,
                                    formatNumberLocalized(tillCost, isBengali),
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    isTilledEmpty -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (type in GameCatalog.orderedCropTypes) {
                                val def = GameCatalog.cropFor(type)
                                val owned = ownedQuantity(def.seedItemId)
                                val canPlant = owned > 0 && energyCondition >= FarmingBalance.ENERGY_PLANT
                                val slug = type.name.lowercase()
                                Surface(
                                    onClick = { onPlant(type) },
                                    enabled = canPlant,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("plot_plant_$slug"),
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (canPlant) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                                    } else {
                                        MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
                                    },
                                    contentColor = if (canPlant) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (canPlant) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Icon(
                                            imageVector = cropIcon(type),
                                            contentDescription = null,
                                            tint = if (canPlant) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = stringResource(cropNameRes(type)),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (canPlant) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = formatDurationLocalized(def.growthMinutesBase, isBengali),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                        Text(
                                            text = if (owned > 0) {
                                                stringResource(
                                                    R.string.plot_seed_owned_cost,
                                                    formatNumberLocalized(owned, isBengali),
                                                    formatNumberLocalized(FarmingBalance.ENERGY_PLANT, isBengali),
                                                )
                                            } else {
                                                stringResource(R.string.plot_seed_none)
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (owned > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!plot.isWatered && !isRaining) {
                                OutlinedButton(
                                    onClick = onWater,
                                    enabled = energyCondition >= waterCost,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("plot_water_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                ) {
                                    Icon(Icons.Default.WaterDrop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.plot_action_water_cost,
                                            formatNumberLocalized(waterCost, isBengali),
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                    )
                                }
                            }
                            if (!plot.isFertilized) {
                                OutlinedButton(
                                    onClick = onFertilize,
                                    enabled = compostCount > 0 && energyCondition >= FarmingBalance.ENERGY_FERTILIZE,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("plot_fertilize_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                ) {
                                    Icon(Icons.Default.Eco, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.plot_action_fertilize_cost,
                                            formatNumberLocalized(compostCount, isBengali),
                                            formatNumberLocalized(FarmingBalance.ENERGY_FERTILIZE, isBengali),
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    crop != null -> {
                        if (plot.isReadyToHarvest) {
                            Button(
                                onClick = onHarvest,
                                enabled = energyCondition >= FarmingBalance.ENERGY_HARVEST,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("plot_harvest_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                    contentColor = MaterialTheme.colorScheme.onTertiary,
                                ),
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(
                                        R.string.plot_action_harvest_cost,
                                        formatNumberLocalized(FarmingBalance.ENERGY_HARVEST, isBengali),
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        } else if (!plot.isWatered && !isRaining) {
                            Button(
                                onClick = onWater,
                                enabled = energyCondition >= waterCost,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("plot_water_button"),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Default.WaterDrop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(
                                        R.string.plot_action_water_cost,
                                        formatNumberLocalized(waterCost, isBengali),
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!plot.isFertilized && !plot.isReadyToHarvest) {
                                OutlinedButton(
                                    onClick = onFertilize,
                                    enabled = compostCount > 0 && energyCondition >= FarmingBalance.ENERGY_FERTILIZE,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("plot_fertilize_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                ) {
                                    Icon(Icons.Default.Eco, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.plot_action_fertilize_cost,
                                            formatNumberLocalized(compostCount, isBengali),
                                            formatNumberLocalized(FarmingBalance.ENERGY_FERTILIZE, isBengali),
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (!plot.isReadyToHarvest) {
                                OutlinedButton(
                                    onClick = { showUprootConfirm = true },
                                    enabled = energyCondition >= FarmingBalance.ENERGY_UPROOT,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("plot_uproot_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.plot_action_uproot),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }

                if (energyCondition < FarmingBalance.ENERGY_TILL_BASE) {
                    Text(
                        text = stringResource(R.string.plot_low_energy_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
    }

    if (showUprootConfirm && crop != null) {
        AlertDialog(
            onDismissRequest = { showUprootConfirm = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.confirm_uproot_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.confirm_uproot_body,
                        stringResource(cropNameRes(crop)),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUprootConfirm = false
                        onUproot()
                    },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("confirm_uproot_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.plot_action_uproot))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showUprootConfirm = false },
                    modifier = Modifier.height(48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun SoilBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    highlighted: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
        },
        contentColor = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            1.dp,
            if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}

@Composable
fun energyTintFor(energy: Int) = when {
    energy <= 15 -> MaterialTheme.colorScheme.error
    energy <= 40 -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.onPrimaryContainer
}
