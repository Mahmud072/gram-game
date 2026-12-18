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
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.domain.FarmingBalance
import com.example.domain.InteractableType
import com.example.domain.InteractableZone
import com.example.domain.NpcDialogueCatalog
import com.example.domain.NpcIds
import com.example.domain.formatNumberLocalized

@Composable
fun AboutOverlay(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)
    ModalScrimBox(modifier = modifier) {
        Surface(
            modifier = Modifier
                .widthIn(min = 340.dp, max = 560.dp)
                .fillMaxWidth(0.84f)
                .verticalScroll(rememberScrollState()),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.about_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.about_version),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                Text(
                    text = stringResource(R.string.about_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.about_storage_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(R.string.about_storage_warning),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.about_assets_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.about_assets_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(
                        onClick = onClose,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("about_close_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(stringResource(R.string.action_close), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InteractSheetOverlay(
    zone: InteractableZone,
    moneyTaka: Long,
    energyCondition: Int,
    language: AppLanguage,
    onRestUntilMorning: () -> Unit,
    onBuyTea: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    mainHouse: BuildingEntity? = null,
    ownedQuantity: (String) -> Int = { 0 },
    onUpgradeMainHouse: () -> Unit = {},
    onTalkToTeaKeeper: () -> Unit = {},
) {
    BackHandler(onBack = onClose)
    val isBengali = language == AppLanguage.BENGALI
    val isHomeDoor = zone.type == InteractableType.HOME_DOOR
    val isTeaStall = zone.type == InteractableType.TEA_STALL
    val descRes = when (zone.type) {
        InteractableType.HOME_DOOR -> R.string.interact_home_desc
        InteractableType.FARMLAND, InteractableType.CROP_PLOT -> R.string.interact_farmland_desc
        InteractableType.POND_GHAT -> R.string.interact_pond_desc
        InteractableType.CHICKEN_SITE -> R.string.interact_chicken_desc
        InteractableType.COW_SITE -> R.string.interact_cow_desc
        InteractableType.TEA_STALL -> R.string.interact_tea_desc
        InteractableType.MARKET_STALL -> R.string.interact_market_desc
        InteractableType.MOSQUE -> R.string.interact_mosque_desc
        InteractableType.SCHOOL -> R.string.interact_school_desc
        InteractableType.VILLAGER_NPC -> R.string.interact_tea_desc
        InteractableType.KITCHEN -> R.string.interact_kitchen_desc
        InteractableType.FUEL_PUMP -> R.string.interact_fuel_pump_desc
    }
    ModalScrimBox(modifier = modifier) {
        Surface(
            modifier = Modifier
                .widthIn(min = 340.dp, max = if (isHomeDoor || isTeaStall) 580.dp else 500.dp)
                .fillMaxWidth(if (isHomeDoor || isTeaStall) 0.86f else 0.78f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(interactableTitleRes(zone.type)),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(descRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isHomeDoor && mainHouse != null) {
                    BuildingUpgradeCard(
                        building = mainHouse,
                        moneyTaka = moneyTaka,
                        ownedQuantity = ownedQuantity,
                        language = language,
                        onUpgrade = onUpgradeMainHouse,
                    )
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (zone.type == InteractableType.HOME_DOOR) {
                        Button(
                            onClick = onRestUntilMorning,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("interact_rest_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Default.NightsStay, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.interact_home_rest),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else if (zone.type == InteractableType.TEA_STALL) {
                        OutlinedButton(
                            onClick = onTalkToTeaKeeper,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("interact_tea_talk_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Default.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    R.string.interact_talk_to_keeper,
                                    stringResource(NpcDialogueCatalog.nameRes(NpcIds.KARIM_TEA)),
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val isEnergyFull = energyCondition >= FarmingBalance.ENERGY_MAX
                        val canAfford = moneyTaka >= FarmingBalance.TEA_PRICE_TAKA
                        val teaLabel = when {
                            isEnergyFull -> stringResource(R.string.interact_tea_energy_full)
                            !canAfford -> stringResource(R.string.interact_tea_need_taka)
                            else -> stringResource(
                                R.string.interact_tea_buy,
                                formatNumberLocalized(FarmingBalance.TEA_PRICE_TAKA, isBengali),
                                formatNumberLocalized(FarmingBalance.TEA_ENERGY_RESTORE, isBengali),
                            )
                        }
                        Button(
                            onClick = onBuyTea,
                            enabled = !isEnergyFull && canAfford,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("interact_buy_tea_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Default.LocalCafe, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = teaLabel,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onClose,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("interact_close_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.action_close),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ConfirmNewGameDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = stringResource(R.string.confirm_new_game_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Text(
                text = stringResource(R.string.confirm_new_game_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("confirm_new_game_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(stringResource(R.string.action_start_new))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("cancel_new_game_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
