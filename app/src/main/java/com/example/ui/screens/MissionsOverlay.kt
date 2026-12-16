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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AppLanguage
import com.example.data.db.MissionEntity
import com.example.data.db.MissionStatus
import com.example.domain.formatNumberLocalized

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MissionsOverlay(
    missions: List<MissionEntity>,
    moneyTaka: Long,
    language: AppLanguage,
    onClaimMission: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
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

    ModalScrimBox(modifier = modifier) {
        Surface(
            modifier = Modifier
                .widthIn(min = 380.dp, max = 760.dp)
                .fillMaxWidth(0.90f)
                .testTag("missions_overlay"),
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
                            imageVector = Icons.Default.EmojiEvents,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(26.dp),
                        )
                        Text(
                            text = stringResource(R.string.missions_title),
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
                            .testTag("missions_close_button"),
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

                if (sorted.isEmpty()) {
                    Text(
                        text = stringResource(R.string.missions_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    sorted.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            for (mission in pair) {
                                MissionCard(
                                    mission = mission,
                                    isBengali = isBengali,
                                    onClaim = { onClaimMission(mission.missionId) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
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
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, border),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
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
