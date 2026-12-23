package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AppLanguage
import com.example.data.db.InventoryEntity
import com.example.data.db.ItemCategory
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionType
import com.example.domain.GameCatalog
import com.example.domain.ItemDefinition
import com.example.domain.SeasonCalendar
import com.example.domain.formatGameClock
import com.example.domain.formatNumberLocalized
import com.example.ui.controls.RightSideGameplayDrawer

private enum class MarketTab { BUY, SELL, HISTORY }

private enum class BuyFilter(val category: ItemCategory?) {
    ALL(null),
    SEED(ItemCategory.SEED),
    FERTILIZER(ItemCategory.FERTILIZER),
    TOOL(ItemCategory.TOOL),
    FEED(ItemCategory.ANIMAL_FEED),
    MATERIAL(ItemCategory.BUILDING_MATERIAL),
}

@Composable
fun MarketOverlay(
    moneyTaka: Long,
    inventory: List<InventoryEntity>,
    transactions: List<TransactionEntity>,
    language: AppLanguage,
    onBuy: (itemId: String, quantity: Int) -> Unit,
    onSell: (itemId: String, quantity: Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    currentDay: Int = 1,
    onTalkToShopkeeper: () -> Unit = {},
) {
    BackHandler(onBack = onClose)
    val isBengali = language == AppLanguage.BENGALI
    var activeTab by remember { mutableStateOf(MarketTab.BUY) }
    var buyFilter by remember { mutableStateOf(BuyFilter.ALL) }

    val ownedMap = remember(inventory) { inventory.associate { it.itemId to it.quantity } }
    val sellableItems = remember(inventory) {
        inventory.filter { it.unitSellPrice > 0L && it.quantity > 0 }
    }
    val filteredCatalog = remember(buyFilter) {
        val cat = buyFilter.category
        if (cat == null) GameCatalog.marketBuyCatalog else GameCatalog.marketBuyCatalog.filter { it.category == cat }
    }

    RightSideGameplayDrawer(testTag = "market_overlay", modifier = modifier) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        Icons.Default.Storefront,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = stringResource(R.string.interact_market_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(
                        onClick = onTalkToShopkeeper,
                        modifier = Modifier.testTag("market_talk_shopkeeper_button"),
                    ) {
                        Icon(
                            Icons.Default.ChatBubbleOutline,
                            contentDescription = stringResource(R.string.interact_talk_chip),
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("market_close_button"),
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                // Wallet pill + Weekly Haat Day banner/countdown
                val haatInfo = remember(currentDay) { SeasonCalendar.haatInfoForDay(currentDay) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.90f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Default.AccountBalanceWallet,
                                contentDescription = stringResource(R.string.cd_money),
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = stringResource(
                                    R.string.hud_taka_format,
                                    formatNumberLocalized(moneyTaka, isBengali),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.tertiary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (haatInfo.isHaatDay) {
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.90f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f)
                    },
                    contentColor = if (haatInfo.isHaatDay) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(
                        1.dp,
                        if (haatInfo.isHaatDay) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("market_haat_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Storefront,
                            contentDescription = null,
                            tint = if (haatInfo.isHaatDay) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            },
                            modifier = Modifier.size(18.dp),
                        )
                        if (haatInfo.isHaatDay && haatInfo.featuredSellItemIds.size >= 2) {
                            Text(
                                text = "${stringResource(R.string.haat_banner_active_title)} ${
                                    stringResource(
                                        R.string.haat_banner_active_desc,
                                        stringResource(itemNameRes(haatInfo.featuredSellItemIds[0])),
                                        stringResource(itemNameRes(haatInfo.featuredSellItemIds[1])),
                                    )
                                }",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            Text(
                                text = stringResource(
                                    R.string.haat_banner_countdown,
                                    formatNumberLocalized(haatInfo.daysUntilNextHaat, isBengali),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                }

                // Segmented tab row: Buy / Sell / History
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MarketTabButton(
                        selected = activeTab == MarketTab.BUY,
                        icon = Icons.Default.ShoppingCart,
                        label = stringResource(R.string.market_tab_buy),
                        testTag = "market_tab_buy",
                        onClick = { activeTab = MarketTab.BUY },
                        modifier = Modifier.weight(1f),
                    )
                    MarketTabButton(
                        selected = activeTab == MarketTab.SELL,
                        icon = Icons.Default.Sell,
                        label = stringResource(
                            R.string.market_tab_sell_count,
                            formatNumberLocalized(sellableItems.size, isBengali),
                        ),
                        testTag = "market_tab_sell",
                        onClick = { activeTab = MarketTab.SELL },
                        modifier = Modifier.weight(1f),
                    )
                    MarketTabButton(
                        selected = activeTab == MarketTab.HISTORY,
                        icon = Icons.Default.ReceiptLong,
                        label = stringResource(R.string.market_tab_history),
                        testTag = "market_tab_history",
                        onClick = { activeTab = MarketTab.HISTORY },
                        modifier = Modifier.weight(1f),
                    )
                }

                when (activeTab) {
                    MarketTab.BUY -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (filter in BuyFilter.entries) {
                                val res = when (filter) {
                                    BuyFilter.ALL -> R.string.cat_all
                                    BuyFilter.SEED -> R.string.cat_seed
                                    BuyFilter.FERTILIZER -> R.string.cat_fertilizer
                                    BuyFilter.TOOL -> R.string.cat_tool
                                    BuyFilter.FEED -> R.string.cat_animal_feed
                                    BuyFilter.MATERIAL -> R.string.cat_building_material
                                }
                                FilterChip(
                                    selected = buyFilter == filter,
                                    onClick = { buyFilter = filter },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    label = { Text(stringResource(res), style = MaterialTheme.typography.labelMedium) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                )
                            }
                        }

                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 290.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(filteredCatalog, key = { it.itemId }) { def ->
                                MarketBuyCard(
                                    def = def,
                                    owned = ownedMap[def.itemId] ?: 0,
                                    moneyTaka = moneyTaka,
                                    currentDay = currentDay,
                                    isBengali = isBengali,
                                    onBuy = { qty -> onBuy(def.itemId, qty) },
                                )
                            }
                        }
                    }

                    MarketTab.SELL -> {
                        if (sellableItems.isEmpty()) {
                            MarketEmptyState(
                                icon = Icons.Default.Sell,
                                message = stringResource(R.string.market_empty_sell),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                            )
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 290.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentPadding = PaddingValues(vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(sellableItems, key = { it.itemId }) { item ->
                                    MarketSellCard(
                                        item = item,
                                        currentDay = currentDay,
                                        isBengali = isBengali,
                                        onSell = { qty -> onSell(item.itemId, qty) },
                                    )
                                }
                            }
                        }
                    }

                    MarketTab.HISTORY -> {
                        if (transactions.isEmpty()) {
                            MarketEmptyState(
                                icon = Icons.Default.ReceiptLong,
                                message = stringResource(R.string.market_empty_history),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(vertical = 2.dp),
                            ) {
                                items(transactions, key = { it.transactionId }) { tx ->
                                    TransactionLedgerRow(tx = tx, isBengali = isBengali)
                                }
                            }
                        }
                    }
                }
            }
    }
}

@Composable
private fun MarketTabButton(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .height(48.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MarketBuyCard(
    def: ItemDefinition,
    owned: Int,
    moneyTaka: Long,
    currentDay: Int,
    isBengali: Boolean,
    onBuy: (Int) -> Unit,
) {
    val basePrice = def.buyPrice ?: return
    val isDiscounted = SeasonCalendar.isHaatDiscountedBuy(def.category, currentDay)
    val unitPrice = SeasonCalendar.effectiveBuyPrice(def.category, basePrice, currentDay)
    val isAlreadyOwned = def.maxOwned != null && owned >= def.maxOwned
    var qty by remember(def.itemId) { mutableIntStateOf(1) }
    val total = unitPrice * qty.toLong()
    val canAfford = moneyTaka >= total
    val hintRes = itemHintRes(def.itemId)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.88f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier.size(40.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = itemIcon(def.itemId, def.category),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(itemNameRes(def.itemId)),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (def.upcomingMilestone != null) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.badge_milestone_format,
                                        formatNumberLocalized(def.upcomingMilestone, isBengali),
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                    if (hintRes != null) {
                        Text(
                            text = stringResource(hintRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (isDiscounted) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.haat_badge_discount),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.hud_taka_format, formatNumberLocalized(unitPrice, isBengali)),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (owned > 0 && !isAlreadyOwned) {
                        Text(
                            text = stringResource(R.string.owned_count_format, formatNumberLocalized(owned, isBengali)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (isAlreadyOwned) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.label_already_owned),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            } else if (def.isUniqueTool) {
                Button(
                    onClick = { onBuy(1) },
                    enabled = canAfford,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("market_buy_${def.itemId}"),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = if (canAfford) {
                            stringResource(R.string.market_buy_for, formatNumberLocalized(unitPrice, isBengali))
                        } else {
                            stringResource(R.string.market_need_taka)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    QuantityStepper(
                        quantity = qty,
                        min = 1,
                        max = 99,
                        isBengali = isBengali,
                        onQuantityChange = { qty = it },
                    )
                    OutlinedButton(
                        onClick = { qty = if (qty == 1) 5 else (qty + 5).coerceAtMost(99) },
                        modifier = Modifier.height(48.dp),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.market_quick_plus_five),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Button(
                        onClick = {
                            onBuy(qty)
                            qty = 1
                        },
                        enabled = canAfford,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("market_buy_${def.itemId}"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.market_buy_for, formatNumberLocalized(total, isBengali)),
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
}

@Composable
private fun MarketSellCard(
    item: InventoryEntity,
    currentDay: Int,
    isBengali: Boolean,
    onSell: (Int) -> Unit,
) {
    var qty by remember(item.itemId) { mutableIntStateOf(1) }
    LaunchedEffect(item.quantity) {
        if (qty > item.quantity) qty = item.quantity.coerceAtLeast(1)
    }
    val isFeatured = SeasonCalendar.isHaatFeaturedSell(item.itemId, currentDay)
    val effectiveUnitPrice = SeasonCalendar.effectiveSellPrice(item.itemId, item.unitSellPrice, currentDay)
    val total = effectiveUnitPrice * qty.toLong()

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.88f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier.size(40.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = itemIcon(item.itemId, item.category),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(itemNameRes(item.itemId)),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            R.string.owned_count_format,
                            formatNumberLocalized(item.quantity, isBengali),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (isFeatured) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                        ) {
                            Text(
                                text = stringResource(R.string.haat_badge_bonus),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Text(
                        text = stringResource(
                            R.string.unit_sell_price_format,
                            formatNumberLocalized(effectiveUnitPrice, isBengali),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                QuantityStepper(
                    quantity = qty,
                    min = 1,
                    max = item.quantity.coerceAtLeast(1),
                    isBengali = isBengali,
                    onQuantityChange = { qty = it },
                )
                OutlinedButton(
                    onClick = { qty = item.quantity.coerceAtLeast(1) },
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.market_quick_all),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                Button(
                    onClick = {
                        onSell(qty)
                        qty = 1
                    },
                    enabled = item.quantity >= qty && qty > 0,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("market_sell_${item.itemId}"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary,
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.market_sell_for, formatNumberLocalized(total, isBengali)),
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

@Composable
private fun QuantityStepper(
    quantity: Int,
    min: Int,
    max: Int,
    isBengali: Boolean,
    onQuantityChange: (Int) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { if (quantity > min) onQuantityChange(quantity - 1) },
                enabled = quantity > min,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.cd_decrease_qty), modifier = Modifier.size(16.dp))
            }
            Text(
                text = formatNumberLocalized(quantity, isBengali),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.widthIn(min = 18.dp),
                maxLines = 1,
            )
            IconButton(
                onClick = { if (quantity < max) onQuantityChange(quantity + 1) },
                enabled = quantity < max,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_increase_qty), modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun TransactionLedgerRow(tx: TransactionEntity, isBengali: Boolean) {
    val isIncome = tx.transactionType == TransactionType.SELL || tx.transactionType == TransactionType.REWARD
    val badgeBg = if (isIncome) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
    val badgeFg = if (isIncome) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
    val amountColor = if (isIncome) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.secondary
    val typeRes = when (tx.transactionType) {
        TransactionType.BUY -> R.string.tx_type_buy
        TransactionType.SELL -> R.string.tx_type_sell
        TransactionType.UPGRADE -> R.string.tx_type_upgrade
        TransactionType.REWARD -> R.string.tx_type_reward
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(shape = RoundedCornerShape(8.dp), color = badgeBg) {
                Text(
                    text = stringResource(typeRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeFg,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        R.string.tx_item_qty_format,
                        stringResource(itemNameRes(tx.itemId)),
                        formatNumberLocalized(tx.quantity, isBengali),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(
                        R.string.tx_time_format,
                        formatNumberLocalized(tx.gameDay, isBengali),
                        formatGameClock(tx.gameTimeMinutes, isBengali),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(
                    if (isIncome) R.string.tx_amount_plus else R.string.tx_amount_minus,
                    formatNumberLocalized(tx.totalAmount, isBengali),
                ),
                style = MaterialTheme.typography.titleSmall,
                color = amountColor,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun MarketEmptyState(
    icon: ImageVector,
    message: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
