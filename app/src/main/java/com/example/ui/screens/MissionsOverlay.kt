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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.data.db.AppLanguage
import com.example.data.db.EndlessQuestEntity
import com.example.data.db.MissionEntity
import com.example.data.db.MissionStatus
import com.example.data.db.QuestCadenceValues
import com.example.data.db.QuestStatusValues
import com.example.data.db.StreakStateEntity
import com.example.domain.AchievementCatalog
import com.example.domain.StreakRewardCalculator
import com.example.domain.formatNumberLocalized
import com.example.ui.controls.RightSideGameplayDrawer

private enum class MissionsTab { STORY, DAILY, SEASON, BADGES }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MissionsOverlay(
    missions: List<MissionEntity>,
    moneyTaka: Long,
    language: AppLanguage,
    onClaimMission: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    endlessQuests: List<EndlessQuestEntity> = emptyList(),
    achievements: Map<String, AchievementEntity> = emptyMap(),
    streakState: StreakStateEntity = StreakStateEntity(),
    currentDay: Int = 1,
    progressionStage: Int = 1,
    onClaimEndlessQuest: (String) -> Unit = {},
    onClaimAchievement: (String) -> Unit = {},
    onClaimStreak: () -> Unit = {},
) {
    BackHandler(onBack = onClose)
    val isBengali = language == AppLanguage.BENGALI

    val sorted = remember(missions) {
        missions.sortedWith(
            compareBy<MissionEntity> {
                when (it.status) {
                    MissionStatus.COMPLETED -> 0
                    MissionStatus.ACTIVE -> 1
                    MissionStatus.CLAIMED -> 2
                }
            }.thenBy { it.sortOrder }
        )
    }
    val completedCount = missions.count { it.status == MissionStatus.COMPLETED || it.status == MissionStatus.CLAIMED }
    var selectedTab by remember { mutableStateOf(MissionsTab.STORY) }
    val dailyQuests = remember(endlessQuests) {
        endlessQuests.filter { it.cadence == QuestCadenceValues.DAILY }
    }
    val seasonQuests = remember(endlessQuests) {
        endlessQuests.filter {
            it.cadence == QuestCadenceValues.WEEKLY || it.cadence == QuestCadenceValues.SEASONAL
        }
    }
    val storyBadge = missions.count { it.status == MissionStatus.COMPLETED }
    val dailyBadge = dailyQuests.count { it.status == QuestStatusValues.COMPLETED }
    val seasonBadge = seasonQuests.count { it.status == QuestStatusValues.COMPLETED }
    val badgesClaimable = AchievementCatalog.definitions.count { def ->
        val entity = achievements[def.achievementId] ?: return@count false
        AchievementCatalog.canClaimNextTier(entity, def)
    } + if (StreakRewardCalculator.canClaimToday(streakState, currentDay)) 1 else 0

    RightSideGameplayDrawer(testTag = "missions_overlay", modifier = modifier) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.EmojiEvents,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = stringResource(R.string.missions_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("missions_close_button"),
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
                        icon = Icons.Default.CheckCircle,
                        text = stringResource(
                            R.string.missions_progress_summary,
                            formatNumberLocalized(completedCount, isBengali),
                            formatNumberLocalized(missions.size, isBengali),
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val tabs = listOf(
                        Triple(MissionsTab.STORY, R.string.missions_tab_story, storyBadge),
                        Triple(MissionsTab.DAILY, R.string.missions_tab_daily, dailyBadge),
                        Triple(MissionsTab.SEASON, R.string.missions_tab_weekly, seasonBadge),
                        Triple(MissionsTab.BADGES, R.string.missions_tab_badges, badgesClaimable),
                    )
                    for ((tab, labelRes, readyCount) in tabs) {
                        val selected = selectedTab == tab
                        val tag = when (tab) {
                            MissionsTab.STORY -> "missions_tab_story"
                            MissionsTab.DAILY -> "missions_tab_daily"
                            MissionsTab.SEASON -> "missions_tab_season"
                            MissionsTab.BADGES -> "missions_tab_badges"
                        }
                        Button(
                            onClick = { selectedTab = tab },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag(tag),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                contentColor = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            ),
                        ) {
                            val label = stringResource(labelRes)
                            Text(
                                text = if (readyCount > 0) "$label (${formatNumberLocalized(readyCount, isBengali)})" else label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected || readyCount > 0) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                when (selectedTab) {
                    MissionsTab.STORY -> {
                        if (sorted.isEmpty()) {
                            Text(
                                text = stringResource(R.string.missions_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            for (mission in sorted) {
                                MissionCard(
                                    mission = mission,
                                    isBengali = isBengali,
                                    onClaim = { onClaimMission(mission.missionId) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    MissionsTab.DAILY -> EndlessQuestListSection(
                        quests = dailyQuests,
                        isBengali = isBengali,
                        showCadenceBadge = false,
                        onClaimQuest = onClaimEndlessQuest,
                    )
                    MissionsTab.SEASON -> EndlessQuestListSection(
                        quests = seasonQuests,
                        isBengali = isBengali,
                        showCadenceBadge = true,
                        onClaimQuest = onClaimEndlessQuest,
                    )
                    MissionsTab.BADGES -> BadgesAndStreakSection(
                        streakState = streakState,
                        currentDay = currentDay,
                        progressionStage = progressionStage,
                        achievements = achievements,
                        isBengali = isBengali,
                        onClaimStreak = onClaimStreak,
                        onClaimAchievement = onClaimAchievement,
                    )
                }
            }
    }
}

@Composable
private fun MissionCard(
    mission: MissionEntity,
    isBengali: Boolean,
    onClaim: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val target = mission.targetCount.coerceAtLeast(1)
    val current = mission.currentCount.coerceIn(0, target)
    val fraction = current.toFloat() / target.toFloat()
    val border = when (mission.status) {
        MissionStatus.COMPLETED -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.80f)
        MissionStatus.CLAIMED -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        MissionStatus.ACTIVE -> MaterialTheme.colorScheme.outline.copy(alpha = 0.40f)
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.88f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, border),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = stringResource(missionTitleRes(mission.missionId)),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    Text(
                        text = stringResource(
                            R.string.hud_taka_format,
                            formatNumberLocalized(mission.rewardTaka, isBengali),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Text(
                text = stringResource(missionDescRes(mission.missionId)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = when (mission.status) {
                            MissionStatus.COMPLETED -> stringResource(R.string.mission_status_ready)
                            MissionStatus.CLAIMED -> stringResource(R.string.mission_status_claimed)
                            MissionStatus.ACTIVE -> stringResource(R.string.mission_status_active)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = when (mission.status) {
                            MissionStatus.COMPLETED -> MaterialTheme.colorScheme.tertiary
                            MissionStatus.CLAIMED -> MaterialTheme.colorScheme.onPrimaryContainer
                            MissionStatus.ACTIVE -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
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
                    color = when (mission.status) {
                        MissionStatus.COMPLETED -> MaterialTheme.colorScheme.tertiary
                        MissionStatus.CLAIMED -> MaterialTheme.colorScheme.primary
                        MissionStatus.ACTIVE -> MaterialTheme.colorScheme.primary
                    },
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }

            if (mission.status == MissionStatus.COMPLETED) {
                Button(
                    onClick = onClaim,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("mission_claim_${mission.missionId}"),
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
                            formatNumberLocalized(mission.rewardTaka, isBengali),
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
