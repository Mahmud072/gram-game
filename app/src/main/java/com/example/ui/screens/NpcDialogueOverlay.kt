package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Phishing
import androidx.compose.material.icons.filled.Sailing
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WavingHand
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AnimalType
import com.example.data.db.AppLanguage
import com.example.data.db.ConstructionStatus
import com.example.data.db.InventoryEntity
import com.example.data.db.NpcRelationshipEntity
import com.example.domain.BuildingIds
import com.example.domain.DialogueTopic
import com.example.domain.FarmingBalance
import com.example.domain.GameUiState
import com.example.domain.GiftFeedbackState
import com.example.domain.LivestockGrowthEngine
import com.example.domain.NpcCatalog
import com.example.domain.NpcDefinition
import com.example.domain.NpcDialogueCatalog
import com.example.domain.NpcDialogueContext
import com.example.domain.NpcFriendshipCatalog
import com.example.domain.NpcIds
import com.example.domain.NpcRole
import com.example.domain.formatNumberLocalized
import com.example.ui.theme.HeartRose

fun buildNpcDialogueContext(state: GameUiState): NpcDialogueContext {
    val nowMin = state.hud.totalElapsedGameMinutes
    val pondBatch = state.pondFishBatch
    return NpcDialogueContext(
        dayPeriod = state.hud.dayPeriod,
        weather = state.hud.weather,
        currentDay = state.hud.currentDay,
        energyCondition = state.energyCondition,
        emptyPlotCount = state.cropPlots.count { it.cropType == null },
        dryPlotCount = state.cropPlots.count { it.cropType != null && !it.isReadyToHarvest && !it.isWatered },
        readyPlotCount = state.cropPlots.count { it.isReadyToHarvest },
        hasPondFish = pondBatch != null && pondBatch.quantity > 0,
        pondFishReady = pondBatch?.productionReady == true,
        chickenShelterBuilt = state.buildingById(BuildingIds.CHICKEN_SHELTER)?.constructionStatus == ConstructionStatus.BUILT,
        cowShedBuilt = state.buildingById(BuildingIds.COW_SHED)?.constructionStatus == ConstructionStatus.BUILT,
        hungryAnimalCount = state.animals.count { LivestockGrowthEngine.canFeed(it, nowMin) },
        readyAnimalCount = state.animals.count { it.animalType != AnimalType.POND_FISH_BATCH && it.productionReady },
        claimableMissionCount = state.claimableMissionCount,
        mainHouseLevel = state.buildingById(BuildingIds.MAIN_HOUSE)?.upgradeLevel ?: 1,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NpcDialogueOverlay(
    npcId: String,
    topic: DialogueTopic,
    lineIndex: Int,
    context: NpcDialogueContext,
    moneyTaka: Long,
    energyCondition: Int,
    language: AppLanguage,
    onSelectTopic: (DialogueTopic) -> Unit,
    onNextLine: () -> Unit,
    onBuyTea: () -> Unit,
    onOpenMarket: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    relationship: NpcRelationshipEntity? = null,
    inventory: List<InventoryEntity> = emptyList(),
    currentDay: Int = 1,
    giftFeedback: GiftFeedbackState? = null,
    onGiveGift: (npcId: String, itemId: String) -> Unit = { _, _ -> },
    npcVoiceEnabled: Boolean = true,
    isNpcSpeaking: Boolean = false,
    onSpeakLine: (String) -> Unit = {},
    onToggleNpcVoice: () -> Unit = {},
) {
    BackHandler(onBack = onClose)
    val npc: NpcDefinition = remember(npcId) { NpcCatalog.byId(npcId) ?: NpcCatalog.allNpcs.first() }
    val isBengali = language == AppLanguage.BENGALI

    val storyList = remember(npc.id) { NpcDialogueCatalog.storiesFor(npc.id) }
    val tipList = remember(npc.id, context) { NpcDialogueCatalog.tipsFor(npc.id, context) }

    val totalLines: Int
    val displayIndex: Int
    val bodyRes: Int
    when (topic) {
        DialogueTopic.GREETING -> {
            totalLines = 1
            displayIndex = 0
            bodyRes = NpcDialogueCatalog.resolveGreetingRes(npc.id, context.dayPeriod, context.weather)
        }
        DialogueTopic.STORY -> {
            totalLines = storyList.size.coerceAtLeast(1)
            displayIndex = ((lineIndex % totalLines) + totalLines) % totalLines
            bodyRes = storyList[displayIndex]
        }
        DialogueTopic.TIP -> {
            totalLines = tipList.size.coerceAtLeast(1)
            displayIndex = ((lineIndex % totalLines) + totalLines) % totalLines
            bodyRes = tipList[displayIndex]
        }
        DialogueTopic.GIFT -> {
            totalLines = 1
            displayIndex = 0
            bodyRes = NpcDialogueCatalog.resolveGreetingRes(npc.id, context.dayPeriod, context.weather)
        }
    }
    val bodyText = stringResource(bodyRes)
    LaunchedEffect(npc.id, bodyRes, npcVoiceEnabled) {
        if (npcVoiceEnabled && bodyText.isNotBlank()) {
            onSpeakLine(bodyText)
        }
    }
    val points = NpcFriendshipCatalog.clampPoints(relationship?.friendshipPoints ?: 0)
    val hearts = NpcFriendshipCatalog.heartsFor(points)
    val tier = NpcFriendshipCatalog.tierFor(points)
    val alreadyGiftedToday = (relationship?.lastGiftDay ?: 0) >= currentDay.coerceAtLeast(1)
    val giftableItems = remember(inventory) {
        inventory.filter { it.quantity > 0 && NpcFriendshipCatalog.isGiftable(it.category) }
    }

    val (avatarBg, avatarFg, avatarIcon) = roleBadgeStyle(npc.role)
    val scrimBottom = MaterialTheme.colorScheme.background.copy(alpha = 0.62f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.42f to Color.Transparent,
                    1.0f to scrimBottom,
                ),
            ),
    ) {
        // Tap upper unobstructed 3D scene to close calmly
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose,
                ),
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(min = 360.dp, max = 720.dp)
                    .fillMaxWidth(0.92f)
                    .heightIn(max = 350.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .testTag("npc_dialogue_overlay"),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.62f)),
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Header: villager emblem, name, role badge, topic chips (compact), close button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            modifier = Modifier.size(44.dp),
                            shape = CircleShape,
                            color = avatarBg,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = avatarIcon,
                                    contentDescription = null,
                                    tint = avatarFg,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(NpcDialogueCatalog.nameRes(npc.id)),
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("npc_dialogue_name"),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = avatarBg.copy(alpha = 0.72f),
                                    contentColor = avatarFg,
                                ) {
                                    Text(
                                        text = stringResource(NpcDialogueCatalog.roleRes(npc.role)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = avatarFg,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                                    modifier = Modifier.testTag("npc_friendship_hearts"),
                                ) {
                                    repeat(NpcFriendshipCatalog.MAX_HEARTS) { idx ->
                                        Icon(
                                            imageVector = if (idx < hearts) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                            contentDescription = if (idx == 0) stringResource(R.string.cd_friendship_heart) else null,
                                            tint = if (idx < hearts) HeartRose else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = stringResource(
                                        R.string.npc_hearts_points_format,
                                        stringResource(friendshipTierRes(tier)),
                                        formatNumberLocalized(points, isBengali),
                                        formatNumberLocalized(NpcFriendshipCatalog.MAX_POINTS, isBengali),
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                if (npcVoiceEnabled && !isNpcSpeaking) onSpeakLine(bodyText) else onToggleNpcVoice()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("npc_voice_button"),
                        ) {
                            Icon(
                                imageVector = if (npcVoiceEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                                contentDescription = stringResource(
                                    if (npcVoiceEnabled) R.string.cd_npc_voice_on else R.string.cd_npc_voice_off
                                ),
                                tint = when {
                                    isNpcSpeaking -> MaterialTheme.colorScheme.tertiary
                                    npcVoiceEnabled -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("npc_dialogue_close_icon"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.action_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // Topic tabs: Greeting / Story / Tips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DialogueTopicChip(
                            label = stringResource(R.string.npc_tab_greeting),
                            icon = Icons.Default.WavingHand,
                            selected = topic == DialogueTopic.GREETING,
                            testTag = "npc_tab_greeting",
                            onClick = { onSelectTopic(DialogueTopic.GREETING) },
                        )
                        DialogueTopicChip(
                            label = stringResource(R.string.npc_tab_story),
                            icon = Icons.Default.AutoStories,
                            selected = topic == DialogueTopic.STORY,
                            testTag = "npc_tab_story",
                            onClick = { onSelectTopic(DialogueTopic.STORY) },
                        )
                        DialogueTopicChip(
                            label = stringResource(R.string.npc_tab_tip),
                            icon = Icons.Default.Lightbulb,
                            selected = topic == DialogueTopic.TIP,
                            testTag = "npc_tab_tip",
                            onClick = { onSelectTopic(DialogueTopic.TIP) },
                        )
                        DialogueTopicChip(
                            label = stringResource(R.string.npc_tab_gift),
                            icon = Icons.Default.CardGiftcard,
                            selected = topic == DialogueTopic.GIFT,
                            testTag = "npc_tab_gift",
                            onClick = { onSelectTopic(DialogueTopic.GIFT) },
                        )
                    }

                    if (topic == DialogueTopic.GIFT) {
                        NpcGiftPanel(
                            npcId = npc.id,
                            giftableItems = giftableItems,
                            alreadyGiftedToday = alreadyGiftedToday,
                            giftFeedback = giftFeedback?.takeIf { it.npcId == npc.id },
                            isBengali = isBengali,
                            onGiveGift = { itemId -> onGiveGift(npc.id, itemId) },
                        )
                    } else {
                        // Editorial dialogue line with warm amber accent bar
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 66.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(42.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.tertiary),
                                )
                                AnimatedContent(
                                    targetState = bodyRes,
                                    transitionSpec = {
                                        fadeIn(animationSpec = tween(180)) togetherWith
                                            fadeOut(animationSpec = tween(140))
                                    },
                                    label = "npc_dialogue_line",
                                    modifier = Modifier.weight(1f),
                                ) { targetRes ->
                                    Text(
                                        text = stringResource(targetRes),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.testTag("npc_dialogue_body"),
                                    )
                                }
                            }
                        }
                    }

                    // Footer: optional shopkeeper shortcut on the left, Next/counter + Close on the right
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when (npc.id) {
                            NpcIds.KARIM_TEA -> {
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
                                        .testTag("npc_karim_buy_tea_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary,
                                    ),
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
                            NpcIds.RAHIM_BAZAR -> {
                                Button(
                                    onClick = onOpenMarket,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("npc_rahim_open_market_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary,
                                    ),
                                ) {
                                    Icon(Icons.Default.Storefront, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.interact_open_market),
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f, fill = true))

                        if (topic != DialogueTopic.GREETING && topic != DialogueTopic.GIFT && totalLines > 1) {
                            Text(
                                text = stringResource(
                                    R.string.npc_counter_format,
                                    formatNumberLocalized(displayIndex + 1, isBengali),
                                    formatNumberLocalized(totalLines, isBengali),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .testTag("npc_dialogue_counter"),
                            )
                            Button(
                                onClick = onNextLine,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("npc_dialogue_next_button"),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.npc_action_next),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onClose,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("npc_dialogue_close_button"),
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NpcGiftPanel(
    npcId: String,
    giftableItems: List<InventoryEntity>,
    alreadyGiftedToday: Boolean,
    giftFeedback: GiftFeedbackState?,
    isBengali: Boolean,
    onGiveGift: (String) -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("npc_gift_panel"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (giftFeedback != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (giftFeedback.isFavorite) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(
                            if (giftFeedback.isFavorite) {
                                R.string.npc_gift_reaction_favorite
                            } else {
                                R.string.npc_gift_reaction_normal
                            },
                            formatNumberLocalized(giftFeedback.pointsGained, isBengali),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (giftFeedback.isFavorite) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            when {
                alreadyGiftedToday -> {
                    Text(
                        text = stringResource(R.string.npc_gift_already_today),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                giftableItems.isEmpty() -> {
                    Text(
                        text = stringResource(R.string.npc_gift_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    Text(
                        text = stringResource(R.string.npc_gift_prompt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (item in giftableItems) {
                            val isFav = NpcFriendshipCatalog.isFavorite(npcId, item.itemId)
                            Surface(
                                onClick = { onGiveGift(item.itemId) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("npc_gift_item_${item.itemId}"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (isFav) {
                                    MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                contentColor = if (isFav) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isFav) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = itemIcon(item.itemId, item.category),
                                        contentDescription = null,
                                        tint = if (isFav) {
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "${stringResource(itemNameRes(item.itemId))} (${
                                            formatNumberLocalized(item.quantity, isBengali)
                                        })",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isFav) {
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                    if (isFav) {
                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = stringResource(R.string.npc_gift_favorite_tag),
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(15.dp),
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
}

@Composable
private fun DialogueTopicChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = Modifier
            .height(48.dp)
            .testTag(testTag),
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        },
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

@Composable
private fun roleBadgeStyle(role: NpcRole): Triple<Color, Color, ImageVector> = when (role) {
    NpcRole.TEA_KEEPER -> Triple(
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.onSecondaryContainer,
        Icons.Default.LocalCafe,
    )
    NpcRole.SHOPKEEPER -> Triple(
        MaterialTheme.colorScheme.tertiaryContainer,
        MaterialTheme.colorScheme.onTertiaryContainer,
        Icons.Default.Storefront,
    )
    NpcRole.FARMER -> Triple(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.onPrimaryContainer,
        Icons.Default.Agriculture,
    )
    NpcRole.ELDER -> Triple(
        MaterialTheme.colorScheme.tertiaryContainer,
        MaterialTheme.colorScheme.onTertiaryContainer,
        Icons.Default.MenuBook,
    )
    NpcRole.NEIGHBOR -> Triple(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.onPrimaryContainer,
        Icons.Default.Home,
    )
    NpcRole.FISHERMAN -> Triple(
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.onSecondaryContainer,
        Icons.Default.Phishing,
    )
    NpcRole.WEAVER -> Triple(
        MaterialTheme.colorScheme.tertiaryContainer,
        MaterialTheme.colorScheme.onTertiaryContainer,
        Icons.Default.Checkroom,
    )
    NpcRole.HAWKER -> Triple(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.onPrimaryContainer,
        Icons.Default.LocalShipping,
    )
    NpcRole.STUDENT -> Triple(
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.onSecondaryContainer,
        Icons.Default.School,
    )
    NpcRole.ARTISAN,
    NpcRole.BLACKSMITH -> Triple(
        MaterialTheme.colorScheme.tertiaryContainer,
        MaterialTheme.colorScheme.onTertiaryContainer,
        Icons.Default.Build,
    )
    NpcRole.BOATMAN -> Triple(
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.onSecondaryContainer,
        Icons.Default.Sailing,
    )
    NpcRole.MILKMAN -> Triple(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.onPrimaryContainer,
        Icons.Default.WaterDrop,
    )
    NpcRole.FLORIST -> Triple(
        MaterialTheme.colorScheme.tertiaryContainer,
        MaterialTheme.colorScheme.onTertiaryContainer,
        Icons.Default.LocalFlorist,
    )
    NpcRole.HERDER -> Triple(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.onPrimaryContainer,
        Icons.Default.Pets,
    )
}
