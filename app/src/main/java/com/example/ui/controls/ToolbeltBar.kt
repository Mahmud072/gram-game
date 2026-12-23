package com.example.ui.controls

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Phishing
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.CropType
import com.example.data.db.InventoryEntity
import com.example.domain.GameCatalog
import com.example.domain.ItemIds
import com.example.domain.SubCellAction
import com.example.domain.SubCellFarmingEngine
import com.example.domain.formatNumberLocalized
import com.example.ui.screens.cropIcon
import com.example.ui.screens.cropNameRes
import com.example.ui.screens.itemNameRes

/**
 * Compact 7-slot bottom toolbelt for hands-on 3D farming and bamboo rod fishing.
 * Every slot is 48.dp x 48.dp to satisfy accessibility touch targets while fitting comfortably
 * between the bottom-left virtual joystick and bottom-right action cluster in landscape mode.
 */
@Composable
fun ToolbeltBar(
    selectedToolId: String,
    selectedSeedCrop: CropType,
    inventory: List<InventoryEntity>,
    hasSteelHoe: Boolean,
    hasLargeWateringCan: Boolean,
    isBengali: Boolean,
    onSelectTool: (String) -> Unit,
    onCycleSeedCrop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hoeId = if (hasSteelHoe) ItemIds.TOOL_STEEL_HOE else ItemIds.TOOL_HOE
    val waterId = if (hasLargeWateringCan) ItemIds.TOOL_LARGE_WATERING_CAN else ItemIds.TOOL_WATERING_CAN
    val seedId = GameCatalog.cropFor(selectedSeedCrop).seedItemId
    val seedCount = inventory.firstOrNull { it.itemId == seedId }?.quantity ?: 0
    val fertCount = inventory.firstOrNull { it.itemId == ItemIds.FERTILIZER_COMPOST }?.quantity ?: 0

    val seedAccent = when (selectedSeedCrop) {
        CropType.RICE -> MaterialTheme.colorScheme.primary
        CropType.POTATO -> MaterialTheme.colorScheme.tertiary
        CropType.TOMATO -> MaterialTheme.colorScheme.secondary
    }

    val isSeedSelected = SubCellFarmingEngine.isSeedTool(selectedToolId)
    val activeToolName = when {
        selectedToolId == ItemIds.TOOL_HAND -> null
        isSeedSelected -> stringResource(
            R.string.toolbelt_seed_cycle_hint,
            stringResource(itemNameRes(seedId)),
        )
        else -> stringResource(itemNameRes(selectedToolId))
    }

    Column(
        modifier = modifier.widthIn(max = 420.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (activeToolName != null) {
            Surface(
                modifier = Modifier.testTag("toolbelt_active_label"),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.70f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            ) {
                Text(
                    text = activeToolName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }

        Surface(
            modifier = Modifier.testTag("toolbelt_bar"),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.68f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.50f)),
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToolbeltSlot(
                    icon = Icons.Default.PanTool,
                    contentDescription = stringResource(
                        R.string.cd_toolbelt_select,
                        stringResource(R.string.item_tool_hand),
                    ),
                    selected = selectedToolId == ItemIds.TOOL_HAND,
                    testTag = "tool_slot_hand",
                    onClick = { onSelectTool(ItemIds.TOOL_HAND) },
                )
                ToolbeltSlot(
                    icon = Icons.Default.Agriculture,
                    contentDescription = stringResource(
                        R.string.cd_toolbelt_select,
                        stringResource(itemNameRes(hoeId)),
                    ),
                    selected = SubCellFarmingEngine.isHoeTool(selectedToolId),
                    upgraded = hasSteelHoe,
                    testTag = "tool_slot_hoe",
                    onClick = { onSelectTool(hoeId) },
                )
                ToolbeltSlot(
                    icon = cropIcon(selectedSeedCrop),
                    contentDescription = stringResource(
                        R.string.cd_toolbelt_seed_slot,
                        stringResource(itemNameRes(seedId)),
                    ),
                    selected = isSeedSelected,
                    badgeCount = seedCount,
                    isBengali = isBengali,
                    accentDotColor = seedAccent,
                    dimmed = seedCount <= 0,
                    testTag = "tool_slot_seed",
                    onClick = {
                        if (isSeedSelected) {
                            onCycleSeedCrop()
                        } else {
                            onSelectTool(seedId)
                        }
                    },
                )
                ToolbeltSlot(
                    icon = Icons.Default.WaterDrop,
                    contentDescription = stringResource(
                        R.string.cd_toolbelt_select,
                        stringResource(itemNameRes(waterId)),
                    ),
                    selected = SubCellFarmingEngine.isWateringTool(selectedToolId),
                    upgraded = hasLargeWateringCan,
                    testTag = "tool_slot_water",
                    onClick = { onSelectTool(waterId) },
                )
                ToolbeltSlot(
                    icon = Icons.Default.Eco,
                    contentDescription = stringResource(
                        R.string.cd_toolbelt_select,
                        stringResource(R.string.item_fertilizer_compost),
                    ),
                    selected = selectedToolId == ItemIds.FERTILIZER_COMPOST,
                    badgeCount = fertCount,
                    isBengali = isBengali,
                    dimmed = fertCount <= 0,
                    testTag = "tool_slot_fertilizer",
                    onClick = { onSelectTool(ItemIds.FERTILIZER_COMPOST) },
                )
                ToolbeltSlot(
                    icon = Icons.Default.ContentCut,
                    contentDescription = stringResource(
                        R.string.cd_toolbelt_select,
                        stringResource(R.string.item_tool_sickle),
                    ),
                    selected = selectedToolId == ItemIds.TOOL_SICKLE,
                    testTag = "tool_slot_sickle",
                    onClick = { onSelectTool(ItemIds.TOOL_SICKLE) },
                )
                ToolbeltSlot(
                    icon = Icons.Default.Phishing,
                    contentDescription = stringResource(
                        R.string.cd_toolbelt_select,
                        stringResource(R.string.item_tool_fishing_rod),
                    ),
                    selected = selectedToolId == ItemIds.TOOL_FISHING_ROD,
                    testTag = "tool_slot_rod",
                    onClick = { onSelectTool(ItemIds.TOOL_FISHING_ROD) },
                )
            }
        }
    }
}

@Composable
private fun ToolbeltSlot(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    badgeCount: Int? = null,
    isBengali: Boolean = false,
    upgraded: Boolean = false,
    dimmed: Boolean = false,
    accentDotColor: Color? = null,
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.58f)
        },
        label = "tool_slot_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.tertiary
        } else {
            MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        },
        label = "tool_slot_border",
    )
    val iconTint = when {
        dimmed && !selected -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
        selected -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f)
    }
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 0.96f,
        label = "tool_slot_scale",
    )

    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier
                    .size(23.dp)
                    .scale(iconScale),
            )
            if (upgraded) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiary),
                )
            }
            if (accentDotColor != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accentDotColor),
                )
            }
            if (badgeCount != null) {
                val capped = badgeCount.coerceIn(0, 99)
                Text(
                    text = formatNumberLocalized(capped, isBengali),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (capped > 0) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 4.dp, bottom = 2.dp),
                )
            }
        }
    }
}

@Composable
fun farmSubCellActionLabel(
    action: SubCellAction,
    cropType: CropType?,
    completedCount: Int,
    isBengali: Boolean,
): String {
    val done = formatNumberLocalized(completedCount.coerceIn(0, SubCellFarmingEngine.CELL_COUNT), isBengali)
    val total = formatNumberLocalized(SubCellFarmingEngine.CELL_COUNT, isBengali)
    return when (action) {
        SubCellAction.TILL -> stringResource(R.string.farm_cell_till, done, total)
        SubCellAction.RIDGE -> stringResource(R.string.farm_cell_ridge, done, total)
        SubCellAction.PLANT -> stringResource(
            R.string.farm_cell_plant,
            stringResource(cropNameRes(cropType ?: CropType.RICE)),
            done,
            total,
        )
        SubCellAction.WATER -> stringResource(R.string.farm_cell_water, done, total)
        SubCellAction.FERTILIZE -> stringResource(R.string.farm_cell_fertilize, done, total)
        SubCellAction.HARVEST -> stringResource(R.string.farm_cell_harvest, done, total)
    }
}

fun farmSubCellActionIcon(action: SubCellAction, cropType: CropType?): ImageVector = when (action) {
    SubCellAction.TILL -> Icons.Default.Agriculture
    SubCellAction.RIDGE -> Icons.Default.Landscape
    SubCellAction.PLANT -> cropIcon(cropType ?: CropType.RICE)
    SubCellAction.WATER -> Icons.Default.WaterDrop
    SubCellAction.FERTILIZE -> Icons.Default.Eco
    SubCellAction.HARVEST -> Icons.Default.ContentCut
}
