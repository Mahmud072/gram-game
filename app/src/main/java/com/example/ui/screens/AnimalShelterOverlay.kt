package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Egg
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Roofing
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.data.db.AnimalType
import com.example.data.db.AppLanguage
import com.example.data.db.BuildingEntity
import com.example.data.db.ConstructionStatus
import com.example.domain.BuildingIds
import com.example.domain.HomesteadCatalog
import com.example.domain.LivestockGrowthEngine
import com.example.domain.formatDurationLocalized
import com.example.domain.formatNumberLocalized

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnimalShelterOverlay(
    building: BuildingEntity,
    animals: List<AnimalEntity>,
    nowGameMinute: Double,
    moneyTaka: Long,
    energyCondition: Int,
    ownedQuantity: (String) -> Int,
    language: AppLanguage,
    onBuyAnimal: (AnimalType) -> Unit,
    onFeedAnimal: (Long) -> Unit,
    onFeedAll: () -> Unit,
    onCollectAnimal: (Long) -> Unit,
    onCollectAll: () -> Unit,
    onUpgradeOrBuild: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)
    val isBengali = language == AppLanguage.BENGALI
    val isBuilt = building.constructionStatus == ConstructionStatus.BUILT && building.upgradeLevel >= 1
    val capacity = HomesteadCatalog.capacityFor(building)
    val maxLevel = HomesteadCatalog.maxLevelFor(building.buildingId)
    val allowedTypes = HomesteadCatalog.allowedAnimalsForShelter(building.buildingId)
    val feedItemId = HomesteadCatalog.feedItemForShelter(building.buildingId)
    val ownedFeed = feedItemId?.let(ownedQuantity) ?: 0
    val isCowShed = building.buildingId == BuildingIds.COW_SHED

    ModalScrimBox(modifier = modifier) {
        Surface(
            modifier = Modifier
                .widthIn(min = 380.dp, max = 780.dp)
                .fillMaxWidth(0.90f)
                .testTag("shelter_overlay"),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Roofing,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(26.dp),
                        )
                        Text(
                            text = stringResource(buildingNameRes(building.buildingId)),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("shelter_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OverlayStatPill(
                        icon = Icons.Default.Roofing,
                        text = stringResource(
                            R.string.shelter_level_pill,
                            formatNumberLocalized(building.upgradeLevel, isBengali),
                            formatNumberLocalized(maxLevel, isBengali),
                        ),
                    )
                    if (isBuilt) {
                        OverlayStatPill(
                            icon = Icons.Default.Pets,
                            text = stringResource(
                                R.string.shelter_capacity_pill,
                                formatNumberLocalized(animals.size, isBengali),
                                formatNumberLocalized(capacity, isBengali),
                            ),
                        )
                        if (feedItemId != null) {
                            OverlayStatPill(
                                icon = Icons.Default.Restaurant,
                                text = stringResource(
                                    R.string.shelter_feed_pill,
                                    stringResource(itemNameRes(feedItemId)),
                                    formatNumberLocalized(ownedFeed, isBengali),
                                ),
                            )
                        }
                    }
                    OverlayStatPill(
                        icon = Icons.Default.AccountBalanceWallet,
                        text = stringResource(
                            R.string.hud_taka_format,
                            formatNumberLocalized(moneyTaka, isBengali),
                        ),
                        accent = true,
                    )
                }

                if (!isBuilt) {
                    Text(
                        text = stringResource(
                            if (isCowShed) R.string.shelter_site_cow_desc else R.string.shelter_site_chicken_desc,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    BuildingUpgradeCard(
                        building = building,
                        moneyTaka = moneyTaka,
                        ownedQuantity = ownedQuantity,
                        language = language,
                        onUpgrade = onUpgradeOrBuild,
                    )
                } else {
                    val hungryCount = animals.count { LivestockGrowthEngine.canFeed(it, nowGameMinute) }
                    val readyCount = animals.count { it.productionReady }
                    val minFeedEnergy = allowedTypes.minOfOrNull { HomesteadCatalog.animalFor(it).feedEnergyCost } ?: 2
                    val minCollectEnergy = allowedTypes.minOfOrNull { HomesteadCatalog.animalFor(it).collectEnergyCost } ?: 2

                    // Quick Buy + Feed All + Collect All
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (type in allowedTypes) {
                            val def = HomesteadCatalog.animalFor(type)
                            val canBuy = animals.size < capacity && moneyTaka >= def.buyPriceTaka
                            Button(
                                onClick = { onBuyAnimal(type) },
                                enabled = canBuy,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("shelter_buy_${type.name.lowercase()}"),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = stringResource(
                                        R.string.shelter_action_buy_animal,
                                        stringResource(animalNameRes(type)),
                                        formatNumberLocalized(def.buyPriceTaka, isBengali),
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        if (animals.isNotEmpty()) {
                            OutlinedButton(
                                onClick = onFeedAll,
                                enabled = hungryCount > 0 && ownedFeed > 0 && energyCondition >= minFeedEnergy,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("shelter_feed_all_button"),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Default.Restaurant, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        R.string.shelter_action_feed_all,
                                        formatNumberLocalized(hungryCount, isBengali),
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Button(
                                onClick = onCollectAll,
                                enabled = readyCount > 0 && energyCondition >= minCollectEnergy,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("shelter_collect_all_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                    contentColor = MaterialTheme.colorScheme.onTertiary,
                                ),
                            ) {
                                Icon(
                                    imageVector = if (isCowShed) Icons.Default.LocalDrink else Icons.Default.Egg,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        R.string.shelter_action_collect_all,
                                        formatNumberLocalized(readyCount, isBengali),
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    if (animals.isEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        ) {
                            Text(
                                text = stringResource(R.string.shelter_empty_animals),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    } else {
                        if (hungryCount > 0 && ownedFeed == 0) {
                            Text(
                                text = stringResource(R.string.shelter_buy_feed_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        // Two-column non-nested rows inside the sheet scroll container
                        val rows = animals.chunked(2)
                        rows.forEachIndexed { rowIdx, pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                pair.forEachIndexed { colIdx, animal ->
                                    val displayNumber = rowIdx * 2 + colIdx + 1
                                    AnimalCareCard(
                                        animal = animal,
                                        displayNumber = displayNumber,
                                        nowGameMinute = nowGameMinute,
                                        energyCondition = energyCondition,
                                        ownedFeed = ownedFeed,
                                        isBengali = isBengali,
                                        onFeed = { onFeedAnimal(animal.animalId) },
                                        onCollect = { onCollectAnimal(animal.animalId) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    BuildingUpgradeCard(
                        building = building,
                        moneyTaka = moneyTaka,
                        ownedQuantity = ownedQuantity,
                        language = language,
                        onUpgrade = onUpgradeOrBuild,
                    )
                }
            }
        }
    }
}

@Composable
private fun AnimalCareCard(
    animal: AnimalEntity,
    displayNumber: Int,
    nowGameMinute: Double,
    energyCondition: Int,
    ownedFeed: Int,
    isBengali: Boolean,
    onFeed: () -> Unit,
    onCollect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val def = HomesteadCatalog.animalFor(animal.animalType)
    val isFed = LivestockGrowthEngine.isFed(animal, nowGameMinute)
    val canFeed = LivestockGrowthEngine.canFeed(animal, nowGameMinute)
    val progress = LivestockGrowthEngine.progressFraction(animal)
    val remaining = LivestockGrowthEngine.remainingCycleMinutes(animal)
    val readyLabel = stringResource(
        if (animal.animalType == AnimalType.COW) R.string.shelter_status_milk_ready else R.string.shelter_status_egg_ready,
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (animal.productionReady) {
                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.40f)
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = animalIcon(animal.animalType),
                        contentDescription = null,
                        tint = if (animal.productionReady) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(
                            R.string.shelter_animal_label,
                            stringResource(animalNameRes(animal.animalType)),
                            formatNumberLocalized(displayNumber, isBengali),
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                CareStatusBadge(
                    ready = animal.productionReady,
                    isFed = isFed,
                    readyLabel = readyLabel,
                    fedLabel = stringResource(R.string.status_fed),
                    hungryLabel = stringResource(R.string.status_hungry_paused),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (animal.productionReady) {
                        stringResource(
                            R.string.shelter_yield_ready,
                            formatNumberLocalized(def.produceYield, isBengali),
                            stringResource(itemNameRes(def.produceItemId)),
                        )
                    } else {
                        stringResource(
                            R.string.status_time_remaining,
                            formatDurationLocalized(remaining, isBengali),
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = if (animal.productionReady) {
                        MaterialTheme.colorScheme.tertiary
                    } else if (isFed) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onFeed,
                    enabled = canFeed && ownedFeed > 0 && energyCondition >= def.feedEnergyCost,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("shelter_feed_${animal.animalId}"),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = when {
                            !canFeed && !animal.productionReady -> stringResource(R.string.action_well_fed)
                            else -> stringResource(R.string.action_feed)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = onCollect,
                    enabled = animal.productionReady && energyCondition >= def.collectEnergyCost,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("shelter_collect_${animal.animalId}"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary,
                    ),
                ) {
                    Icon(Icons.Default.Inventory, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.action_collect),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
