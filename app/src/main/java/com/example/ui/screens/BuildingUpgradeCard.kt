package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Construction
import androidx.compose.material.icons.filled.Upgrade
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AppLanguage
import com.example.data.db.BuildingEntity
import com.example.data.db.BuildingProgressionEntity
import com.example.data.db.ConstructionStatus
import com.example.data.db.ItemCategory
import com.example.domain.BuildingIds
import com.example.domain.HomesteadCatalog
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.formatNumberLocalized
import java.util.Locale

/**
 * Shared compact Material 3 construction/upgrade card reused by both [AnimalShelterOverlay]
 * (Chicken Shelter & Cow Shed) and the Main House home-door sheet inside [InteractSheetOverlay].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuildingUpgradeCard(
    building: BuildingEntity,
    moneyTaka: Long,
    ownedQuantity: (String) -> Int,
    language: AppLanguage,
    onUpgrade: () -> Unit,
    modifier: Modifier = Modifier,
    progression: BuildingProgressionEntity? = null,
    onExpand: (() -> Unit)? = null,
    onAscendPrestige: (() -> Unit)? = null,
) {
    val isBengali = language == AppLanguage.BENGALI
    val nextTier = HomesteadCatalog.nextUpgrade(building)
    val maxStructured = HomesteadCatalog.maxLevelFor(building.buildingId)
    val isBuilt = building.constructionStatus == ConstructionStatus.BUILT && building.upgradeLevel >= 1
    val currentTierTitle = buildingTierDisplayLabel(building.buildingId, building.upgradeLevel, isBengali)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (nextTier == null) {
                            stringResource(R.string.building_current_tier_label, currentTierTitle)
                        } else if (!isBuilt) {
                            stringResource(
                                R.string.building_build_heading,
                                buildingTierDisplayLabel(nextTier.buildingId, nextTier.toLevel, isBengali),
                            )
                        } else {
                            stringResource(
                                R.string.building_upgrade_heading,
                                currentTierTitle,
                                buildingTierDisplayLabel(nextTier.buildingId, nextTier.toLevel, isBengali),
                            )
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                    if (nextTier != null && nextTier.newCapacity > 0) {
                        Text(
                            text = stringResource(
                                R.string.building_capacity_benefit,
                                formatNumberLocalized(nextTier.newCapacity, isBengali),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    } else if (nextTier != null) {
                        val benefitRes = if (nextTier.buildingId == BuildingIds.BIKE_SHED) {
                            R.string.building_bike_shed_benefit
                        } else {
                            R.string.building_house_benefit
                        }
                        Text(
                            text = stringResource(benefitRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (isBuilt) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (nextTier == null) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (nextTier == null) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            val stars = progression?.prestigeStars ?: 0
                            Text(
                                text = if (stars > 0) {
                                    "${stringResource(R.string.building_level_badge, formatNumberLocalized(building.upgradeLevel, isBengali), formatNumberLocalized(maxStructured, isBengali))} · ${stringResource(R.string.building_prestige_stars, formatNumberLocalized(stars, isBengali))}"
                                } else {
                                    stringResource(
                                        R.string.building_level_badge,
                                        formatNumberLocalized(building.upgradeLevel, isBengali),
                                        formatNumberLocalized(maxStructured, isBengali),
                                    )
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (nextTier == null) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            if (nextTier != null) {
                val hasTaka = moneyTaka >= nextTier.costTaka
                val hasAllMaterials = nextTier.materials.all { ownedQuantity(it.itemId) >= it.quantity }
                val canProceed = hasTaka && hasAllMaterials

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RequirementChip(
                        icon = Icons.Default.AccountBalanceWallet,
                        label = stringResource(
                            R.string.hud_taka_format,
                            formatNumberLocalized(nextTier.costTaka, isBengali),
                        ),
                        met = hasTaka,
                    )
                    for (req in nextTier.materials) {
                        val owned = ownedQuantity(req.itemId)
                        RequirementChip(
                            icon = itemIcon(req.itemId, ItemCategory.BUILDING_MATERIAL),
                            label = stringResource(
                                R.string.building_material_ratio,
                                stringResource(itemNameRes(req.itemId)),
                                formatNumberLocalized(owned, isBengali),
                                formatNumberLocalized(req.quantity, isBengali),
                            ),
                            met = owned >= req.quantity,
                        )
                    }
                }

                if (!hasAllMaterials) {
                    Text(
                        text = stringResource(R.string.building_buy_materials_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Button(
                    onClick = onUpgrade,
                    enabled = canProceed,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("building_upgrade_${nextTier.buildingId}"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Icon(
                        imageVector = if (isBuilt) Icons.Default.Upgrade else Icons.Default.Construction,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isBuilt) {
                            stringResource(
                                R.string.building_action_upgrade,
                                formatNumberLocalized(nextTier.costTaka, isBengali),
                            )
                        } else {
                            stringResource(
                                R.string.building_action_build,
                                formatNumberLocalized(nextTier.costTaka, isBengali),
                            )
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else if (onExpand != null) {
                val prog = progression ?: BuildingProgressionEntity(buildingId = building.buildingId)
                val nextExpCost = InfiniteProgressionEngine.nextExpansionCostTaka(
                    building.buildingId,
                    prog.expansionLevel,
                    prog.prestigeStars,
                )
                val currentMult = InfiniteProgressionEngine.yieldMultiplierFor(
                    building.upgradeLevel,
                    prog.expansionLevel,
                    prog.prestigeStars,
                )
                val nextMult = InfiniteProgressionEngine.yieldMultiplierFor(
                    building.upgradeLevel,
                    prog.expansionLevel + 1,
                    prog.prestigeStars,
                )
                val speedPct = InfiniteProgressionEngine.speedBonusPercent(prog.prestigeStars)
                val reqForStar = InfiniteProgressionEngine.requiredExpansionForNextStar(prog.prestigeStars)
                val canAscend = onAscendPrestige != null && prog.expansionLevel >= reqForStar
                val starBonus = InfiniteProgressionEngine.prestigeAscensionBonusTaka(
                    building.buildingId,
                    prog.prestigeStars + 1,
                )

                Text(
                    text = stringResource(
                        R.string.building_expansion_heading,
                        formatNumberLocalized(prog.expansionLevel, isBengali),
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(
                        R.string.building_expansion_multiplier,
                        formatMultiplierLabel(currentMult, isBengali),
                        formatNumberLocalized(speedPct, isBengali),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(
                        R.string.building_expansion_next_hint,
                        formatMultiplierLabel(nextMult, isBengali),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onExpand,
                    enabled = moneyTaka >= nextExpCost,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("building_expand_${building.buildingId}"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.Upgrade, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            R.string.building_action_expand,
                            InfiniteProgressionEngine.compactAmountLabel(nextExpCost, isBengali),
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (canAscend) {
                    Button(
                        onClick = onAscendPrestige!!,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("building_prestige_${building.buildingId}"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary,
                        ),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.building_action_ascend_star,
                                formatNumberLocalized(prog.prestigeStars + 1, isBengali),
                                InfiniteProgressionEngine.compactAmountLabel(starBonus, isBengali),
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(
                        text = stringResource(
                            R.string.building_ascend_progress,
                            formatNumberLocalized(prog.prestigeStars + 1, isBengali),
                            formatNumberLocalized(reqForStar, isBengali),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun buildingTierDisplayLabel(buildingId: String, level: Int, isBengali: Boolean): String {
    val num = formatNumberLocalized(level, isBengali)
    return when {
        buildingId == BuildingIds.MAIN_HOUSE && level >= 5 -> stringResource(R.string.tier_estate_level, num)
        buildingId == BuildingIds.CHICKEN_SHELTER && level >= 3 -> stringResource(R.string.tier_coop_expanded, num)
        buildingId == BuildingIds.COW_SHED && level >= 3 -> stringResource(R.string.tier_cowshed_expanded, num)
        buildingId == BuildingIds.BIKE_SHED && level >= 2 -> stringResource(R.string.tier_bike_shed_expanded, num)
        else -> stringResource(buildingTierTitleRes(buildingId, level))
    }
}

private fun formatMultiplierLabel(value: Float, isBengali: Boolean): String {
    val text = String.format(Locale.US, "%.2f", value)
    return if (isBengali) com.example.domain.toBengaliDigits(text) else text
}

@Composable
private fun RequirementChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    met: Boolean,
) {
    val bg = if (met) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
    } else {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
    }
    val fg = if (met) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }
    val border = if (met) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
