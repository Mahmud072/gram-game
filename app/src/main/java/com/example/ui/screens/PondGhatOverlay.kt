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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Phishing
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Sailing
import androidx.compose.material.icons.filled.SetMeal
import androidx.compose.material.icons.filled.WaterDrop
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
import com.example.domain.FishingMiniGameEngine
import com.example.domain.HomesteadCatalog
import com.example.domain.ItemIds
import com.example.domain.LivestockBalance
import com.example.domain.LivestockGrowthEngine
import com.example.domain.formatDurationLocalized
import com.example.domain.formatNumberLocalized

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PondGhatOverlay(
    fishBatch: AnimalEntity?,
    nowGameMinute: Double,
    moneyTaka: Long,
    energyCondition: Int,
    ownedFishFeed: Int,
    language: AppLanguage,
    onStockFingerlings: () -> Unit,
    onFeedFish: () -> Unit,
    onCatchFish: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onRideBoat: () -> Unit = {},
    onCastRod: () -> Unit = {},
) {
    BackHandler(onBack = onClose)
    val isBengali = language == AppLanguage.BENGALI
    val def = HomesteadCatalog.animalFor(AnimalType.POND_FISH_BATCH)

    ModalScrimBox(modifier = modifier) {
        Surface(
            modifier = Modifier
                .widthIn(min = 360.dp, max = 600.dp)
                .fillMaxWidth(0.86f)
                .testTag("pond_overlay"),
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
                            imageVector = Icons.Default.SetMeal,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(26.dp),
                        )
                        Text(
                            text = stringResource(R.string.pond_title),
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
                            .testTag("pond_close_button"),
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
                        icon = Icons.Default.Restaurant,
                        text = stringResource(
                            R.string.shelter_feed_pill,
                            stringResource(itemNameRes(ItemIds.FEED_FISH)),
                            formatNumberLocalized(ownedFishFeed, isBengali),
                        ),
                    )
                    OverlayStatPill(
                        icon = Icons.Default.AccountBalanceWallet,
                        text = stringResource(
                            R.string.hud_taka_format,
                            formatNumberLocalized(moneyTaka, isBengali),
                        ),
                        accent = true,
                    )
                }

                // Quick actions: Ride Dingi Boat & Rod Fishing Mini-Game
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onRideBoat,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("ride_boat_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Default.Sailing, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.pond_action_ride_boat),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = onCastRod,
                        enabled = energyCondition >= FishingMiniGameEngine.ENERGY_COST,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pond_cast_rod_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                        ),
                    ) {
                        Icon(Icons.Default.Phishing, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                R.string.pond_action_cast_rod,
                                formatNumberLocalized(FishingMiniGameEngine.ENERGY_COST, isBengali),
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (fishBatch == null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.40f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WaterDrop,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = stringResource(R.string.pond_empty_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                text = stringResource(
                                    R.string.pond_empty_desc,
                                    formatNumberLocalized(def.defaultQuantity, isBengali),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val canStock = moneyTaka >= def.buyPriceTaka &&
                                energyCondition >= LivestockBalance.ENERGY_STOCK_POND
                            Button(
                                onClick = onStockFingerlings,
                                enabled = canStock,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("pond_stock_button"),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Default.SetMeal, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(
                                        R.string.pond_action_stock,
                                        formatNumberLocalized(def.defaultQuantity, isBengali),
                                        formatNumberLocalized(def.buyPriceTaka, isBengali),
                                        formatNumberLocalized(LivestockBalance.ENERGY_STOCK_POND, isBengali),
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                } else {
                    val isFed = LivestockGrowthEngine.isFed(fishBatch, nowGameMinute)
                    val canFeed = LivestockGrowthEngine.canFeed(fishBatch, nowGameMinute)
                    val progress = LivestockGrowthEngine.progressFraction(fishBatch)
                    val pct = (progress * 100f).toInt().coerceIn(0, 100)
                    val remaining = LivestockGrowthEngine.remainingCycleMinutes(fishBatch)
                    val fishCount = fishBatch.quantity.coerceAtLeast(1)

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            1.dp,
                            if (fishBatch.productionReady) {
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.70f)
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            },
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.pond_batch_count,
                                        formatNumberLocalized(fishCount, isBengali),
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                )
                                CareStatusBadge(
                                    ready = fishBatch.productionReady,
                                    isFed = isFed,
                                    readyLabel = stringResource(R.string.pond_status_ready),
                                    fedLabel = stringResource(R.string.status_fed),
                                    hungryLabel = stringResource(R.string.status_hungry_paused),
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = if (fishBatch.productionReady) {
                                            stringResource(R.string.pond_ready_hint)
                                        } else {
                                            stringResource(
                                                R.string.status_time_remaining,
                                                formatDurationLocalized(remaining, isBengali),
                                            )
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.status_percent_format,
                                            formatNumberLocalized(pct, isBengali),
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = if (fishBatch.productionReady) {
                                        MaterialTheme.colorScheme.tertiary
                                    } else if (isFed) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    },
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                )
                            }

                            if (!fishBatch.productionReady && ownedFishFeed == 0 && canFeed) {
                                Text(
                                    text = stringResource(R.string.pond_buy_feed_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                val feedEnabled = canFeed && ownedFishFeed > 0 && energyCondition >= def.feedEnergyCost
                                val feedLabel = when {
                                    fishBatch.productionReady -> stringResource(R.string.pond_status_ready)
                                    !canFeed -> stringResource(R.string.action_well_fed)
                                    ownedFishFeed <= 0 -> stringResource(R.string.action_no_feed)
                                    else -> stringResource(
                                        R.string.pond_action_feed,
                                        formatNumberLocalized(def.feedEnergyCost, isBengali),
                                    )
                                }
                                OutlinedButton(
                                    onClick = onFeedFish,
                                    enabled = feedEnabled,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("pond_feed_button"),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Default.Restaurant, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = feedLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Button(
                                    onClick = onCatchFish,
                                    enabled = fishBatch.productionReady && energyCondition >= def.collectEnergyCost,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("pond_catch_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.tertiary,
                                        contentColor = MaterialTheme.colorScheme.onTertiary,
                                    ),
                                ) {
                                    Icon(Icons.Default.SetMeal, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.pond_action_catch,
                                            formatNumberLocalized(fishCount, isBengali),
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun OverlayStatPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    accent: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (accent) {
                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (accent) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = if (accent) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun CareStatusBadge(
    ready: Boolean,
    isFed: Boolean,
    readyLabel: String,
    fedLabel: String,
    hungryLabel: String,
) {
    val bg = when {
        ready -> MaterialTheme.colorScheme.tertiaryContainer
        isFed -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
    }
    val fg = when {
        ready -> MaterialTheme.colorScheme.onTertiaryContainer
        isFed -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    val label = when {
        ready -> readyLabel
        isFed -> fedLabel
        else -> hungryLabel
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}
