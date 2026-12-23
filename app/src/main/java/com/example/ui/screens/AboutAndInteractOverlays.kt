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
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.SelfImprovement
import com.example.domain.MelaFestivalPlanner
import com.example.domain.PetCatalog
import com.example.domain.SeasonCalendar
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
import com.example.data.db.BuildingProgressionEntity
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
            contentColor = MaterialTheme.colorScheme.onSurface,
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
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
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
    bikeShed: BuildingEntity? = null,
    ownedQuantity: (String) -> Int = { 0 },
    onUpgradeMainHouse: () -> Unit = {},
    onBuildBikeShed: () -> Unit = {},
    onTalkToTeaKeeper: () -> Unit = {},
    currentDay: Int = 1,
    lastMosqueRestDay: Int = 0,
    activeMissionCount: Int = 0,
    onRestAtMosque: () -> Unit = {},
    petType: String = "",
    petLastFedDay: Int = 0,
    petLastPetDay: Int = 0,
    onAdoptPet: (String) -> Unit = {},
    onFeedPet: () -> Unit = {},
    onPetCompanion: () -> Unit = {},
    mainHouseProgression: BuildingProgressionEntity? = null,
    bikeShedProgression: BuildingProgressionEntity? = null,
    onExpandMainHouse: (() -> Unit)? = null,
    onAscendMainHouse: (() -> Unit)? = null,
    onExpandBikeShed: (() -> Unit)? = null,
    onAscendBikeShed: (() -> Unit)? = null,
    onVisitClinic: () -> Unit = {},
    onEnterHomeDoor: () -> Unit = {},
) {
    BackHandler(onBack = onClose)
    val isBengali = language == AppLanguage.BENGALI
    val isHomeDoor = zone.type == InteractableType.HOME_DOOR
    val isTeaStall = zone.type == InteractableType.TEA_STALL
    val isMosque = zone.type == InteractableType.MOSQUE
    val isSchool = zone.type == InteractableType.SCHOOL
    val isMela = zone.type == InteractableType.MELA_GROUND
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
        InteractableType.TUBE_WELL -> R.string.interact_well_desc
        InteractableType.BENCH -> R.string.interact_bench_desc
        InteractableType.MELA_GROUND -> R.string.interact_mela_desc
        InteractableType.PET_COMPANION -> R.string.interact_pet_desc
        InteractableType.HEALTH_CLINIC -> R.string.interact_clinic_desc
    }
    ModalScrimBox(modifier = modifier) {
        Surface(
            modifier = Modifier
                .widthIn(min = 340.dp, max = if (isHomeDoor || isTeaStall) 580.dp else 500.dp)
                .fillMaxWidth(if (isHomeDoor || isTeaStall) 0.86f else 0.78f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            contentColor = MaterialTheme.colorScheme.onSurface,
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
                        progression = mainHouseProgression,
                        onExpand = onExpandMainHouse,
                        onAscendPrestige = onAscendMainHouse,
                    )
                }
                if (isHomeDoor && bikeShed != null) {
                    BuildingUpgradeCard(
                        building = bikeShed,
                        moneyTaka = moneyTaka,
                        ownedQuantity = ownedQuantity,
                        language = language,
                        onUpgrade = onBuildBikeShed,
                        progression = bikeShedProgression,
                        onExpand = onExpandBikeShed,
                        onAscendPrestige = onAscendBikeShed,
                    )
                }
                if (isHomeDoor) {
                    val normalizedPet = PetCatalog.normalizeId(petType)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_pet_companion_card"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Default.Pets,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = stringResource(R.string.pet_card_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            if (normalizedPet.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.pet_card_adopt_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = { onAdoptPet(PetCatalog.PET_DOG_ID) },
                                        enabled = moneyTaka >= PetCatalog.PET_DOG_PRICE_TAKA,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("adopt_dog_button"),
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                R.string.pet_action_adopt_dog,
                                                formatNumberLocalized(PetCatalog.PET_DOG_PRICE_TAKA, isBengali),
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { onAdoptPet(PetCatalog.PET_CAT_ID) },
                                        enabled = moneyTaka >= PetCatalog.PET_CAT_PRICE_TAKA,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("adopt_cat_button"),
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                R.string.pet_action_adopt_cat,
                                                formatNumberLocalized(PetCatalog.PET_CAT_PRICE_TAKA, isBengali),
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            } else {
                                val speciesRes = if (normalizedPet == PetCatalog.PET_CAT_ID) {
                                    R.string.pet_name_cat
                                } else {
                                    R.string.pet_name_dog
                                }
                                Text(
                                    text = stringResource(R.string.pet_card_adopted_status, stringResource(speciesRes)),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                val fedToday = petLastFedDay >= currentDay
                                val pettedToday = petLastPetDay >= currentDay
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Button(
                                        onClick = onFeedPet,
                                        enabled = !fedToday,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("feed_pet_button"),
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (fedToday) R.string.pet_fed_today else R.string.pet_action_feed,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = onPetCompanion,
                                        enabled = !pettedToday,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("pet_companion_button"),
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Icon(Icons.Default.Favorite, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(
                                                if (pettedToday) R.string.pet_petted_today else R.string.pet_action_cuddle,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (isMela) {
                    val melaActive = MelaFestivalPlanner.isMelaActive(currentDay)
                    val daysLeft = MelaFestivalPlanner.daysUntilNextMela(currentDay)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mela_status_card"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    if (melaActive) R.string.mela_status_open else R.string.mela_status_closed_title,
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = if (melaActive) {
                                    stringResource(R.string.mela_status_open_note)
                                } else {
                                    stringResource(
                                        R.string.mela_status_countdown,
                                        formatNumberLocalized(daysLeft, isBengali),
                                    )
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (isSchool) {
                    val season = SeasonCalendar.seasonForDay(currentDay)
                    val haatInfo = SeasonCalendar.haatInfoForDay(currentDay)
                    val haatText = if (haatInfo.isHaatDay) {
                        stringResource(R.string.school_notice_haat_today)
                    } else {
                        stringResource(
                            R.string.school_notice_haat_countdown,
                            formatNumberLocalized(haatInfo.daysUntilNextHaat, isBengali),
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("school_notice_board_card"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.school_notice_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(
                                    R.string.school_notice_season_line,
                                    stringResource(seasonNameRes(season)),
                                    formatNumberLocalized(currentDay, isBengali),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = haatText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(
                                    R.string.school_notice_missions_line,
                                    formatNumberLocalized(activeMissionCount, isBengali),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (zone.type == InteractableType.HOME_DOOR) {
                        OutlinedButton(
                            onClick = onEnterHomeDoor,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("interact_enter_house_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.room_action_enter_house),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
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
                    } else if (isMosque) {
                        val restedToday = lastMosqueRestDay >= currentDay
                        Button(
                            onClick = onRestAtMosque,
                            enabled = !restedToday,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("interact_mosque_rest_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Default.SelfImprovement, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    if (restedToday) R.string.mosque_rested_today else R.string.mosque_action_rest,
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else if (zone.type == InteractableType.HEALTH_CLINIC) {
                        Button(
                            onClick = onVisitClinic,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("interact_clinic_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Default.Favorite, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.interact_clinic_action),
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
