package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import com.example.data.db.AchievementEntity
import com.example.data.db.EndlessQuestEntity
import com.example.data.db.QuestCadenceValues
import com.example.data.db.QuestStatusValues
import com.example.data.db.StreakStateEntity
import com.example.domain.AchievementCatalog
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.StreakRewardCalculator
import com.example.domain.formatNumberLocalized

@Composable
fun EndlessQuestListSection(
    quests: List<EndlessQuestEntity>,
    isBengali: Boolean,
    showCadenceBadge: Boolean,
    onClaimQuest: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (quests.isEmpty()) {
            Text(
                text = stringResource(R.string.quest_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        val sorted = quests.sortedWith(
            compareBy<EndlessQuestEntity> {
                when (it.status) {
                    QuestStatusValues.COMPLETED -> 0
                    QuestStatusValues.ACTIVE -> 1
                    else -> 2
                }
            }.thenBy { it.cadence }.thenBy { it.sortOrder }
        )
        for (quest in sorted) {
            val target = quest.targetCount.coerceAtLeast(1)
            val current = quest.currentCount.coerceIn(0, target)
            val fraction = current.toFloat() / target.toFloat()
            val isReady = quest.status == QuestStatusValues.COMPLETED
            val isClaimed = quest.status == QuestStatusValues.CLAIMED
            val border = when {
                isReady -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f)
                isClaimed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.40f)
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("endless_quest_${quest.questId}"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.9f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, border),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (showCadenceBadge) {
                                Text(
                                    text = stringResource(
                                        if (quest.cadence == QuestCadenceValues.SEASONAL) {
                                            R.string.quest_cadence_seasonal
                                        } else {
                                            R.string.quest_cadence_weekly
                                        }
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                text = stringResource(endlessQuestTitleRes(quest.titleKey)),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.hud_taka_format,
                                    InfiniteProgressionEngine.compactAmountLabel(quest.rewardTaka, isBengali),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = when {
                                isReady -> stringResource(R.string.mission_status_ready)
                                isClaimed -> stringResource(R.string.mission_status_claimed)
                                else -> stringResource(R.string.mission_status_active)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isReady) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(
                                R.string.missions_ratio_format,
                                formatNumberLocalized(current, isBengali),
                                formatNumberLocalized(target, isBengali),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = if (isReady) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )

                    if (isReady) {
                        Button(
                            onClick = { onClaimQuest(quest.questId) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("claim_endless_${quest.questId}"),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary,
                            ),
                        ) {
                            Icon(Icons.Default.EmojiEvents, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    R.string.mission_action_claim,
                                    InfiniteProgressionEngine.compactAmountLabel(quest.rewardTaka, isBengali),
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

@Composable
fun BadgesAndStreakSection(
    streakState: StreakStateEntity,
    currentDay: Int,
    progressionStage: Int,
    achievements: Map<String, AchievementEntity>,
    isBengali: Boolean,
    onClaimStreak: () -> Unit,
    onClaimAchievement: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val canClaimStreak = StreakRewardCalculator.canClaimToday(streakState, currentDay)
    val nextStreakDay = StreakRewardCalculator.nextStreakDayIndex(streakState, currentDay)
    val streakReward = StreakRewardCalculator.rewardForStreakDay(nextStreakDay, progressionStage)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Daily Play-Day Streak Card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("streak_reward_card"),
            shape = RoundedCornerShape(14.dp),
            color = if (canClaimStreak) {
                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            contentColor = if (canClaimStreak) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(
                1.dp,
                if (canClaimStreak) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.75f)
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
            ),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.LocalFireDepartment,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                R.string.streak_card_title,
                                formatNumberLocalized(streakState.currentStreakDays, isBengali),
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(
                                R.string.streak_card_desc,
                                formatNumberLocalized(streakState.longestStreakDays, isBengali),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (canClaimStreak) {
                    Button(
                        onClick = onClaimStreak,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("streak_claim_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary,
                        ),
                    ) {
                        Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                R.string.streak_action_claim,
                                formatNumberLocalized(nextStreakDay, isBengali),
                                InfiniteProgressionEngine.compactAmountLabel(streakReward, isBengali),
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.streak_claimed_today),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // 5-tier Lifetime Achievement Badges
        for (def in AchievementCatalog.definitions) {
            val entity = achievements[def.achievementId] ?: AchievementEntity(def.achievementId, 0L, 0)
            val isMax = entity.claimedTier >= AchievementCatalog.MAX_TIER
            val target = AchievementCatalog.nextTargetFor(def, entity.claimedTier) ?: def.tierTargets.last()
            val reward = AchievementCatalog.nextRewardFor(def, entity.claimedTier) ?: 0L
            val canClaim = AchievementCatalog.canClaimNextTier(entity, def)
            val progress = if (isMax) 1f else (entity.currentValue.toFloat() / target.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("achievement_card_${def.achievementId}"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.9f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(
                    1.dp,
                    if (canClaim) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f)
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                ),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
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
                                imageVector = Icons.Default.MilitaryTech,
                                contentDescription = null,
                                tint = if (entity.claimedTier > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(achievementTitleRes(def.achievementId)),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = stringResource(achievementTierRes(entity.claimedTier)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (isMax) {
                                stringResource(R.string.ach_max_tier)
                            } else {
                                stringResource(
                                    R.string.missions_ratio_format,
                                    InfiniteProgressionEngine.compactAmountLabel(entity.currentValue, isBengali),
                                    InfiniteProgressionEngine.compactAmountLabel(target, isBengali),
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (!isMax) {
                            Text(
                                text = stringResource(
                                    R.string.hud_taka_format,
                                    InfiniteProgressionEngine.compactAmountLabel(reward, isBengali),
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = if (canClaim || isMax) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )

                    if (canClaim) {
                        Button(
                            onClick = { onClaimAchievement(def.achievementId) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("claim_achievement_${def.achievementId}"),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary,
                            ),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.ach_action_claim,
                                    formatNumberLocalized(entity.claimedTier + 1, isBengali),
                                    InfiniteProgressionEngine.compactAmountLabel(reward, isBengali),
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
