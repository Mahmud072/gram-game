package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.BangladeshSeason
import com.example.domain.DailyBonusAndSeasonPassEngine
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.formatNumberLocalized

enum class BonusOverlayTab(val testTag: String) {
    DAILY_CALENDAR("v21_tab_daily"),
    SEASON_PASS("v21_tab_pass"),
}

@Composable
fun BonusAndSeasonPassOverlay(
    currentDay: Int,
    season: BangladeshSeason,
    metaMap: Map<String, String>,
    isBengali: Boolean,
    onClaimDaily: () -> Unit,
    onClaimPassTier: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)
    var activeTab by remember { mutableStateOf(BonusOverlayTab.DAILY_CALENDAR) }
    val colors = MaterialTheme.colorScheme
    val daily = remember(currentDay, metaMap) {
        DailyBonusAndSeasonPassEngine.evaluateDailyState(currentDay, metaMap)
    }
    val pass = remember(season, metaMap) {
        DailyBonusAndSeasonPassEngine.evaluateSeasonPass(season.name, metaMap)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.scrim.copy(alpha = 0.62f))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f)
                .widthIn(max = 760.dp)
                .testTag("v21_bonus_overlay"),
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerHigh.copy(alpha = 0.97f),
            contentColor = colors.onSurface,
            border = BorderStroke(
                1.2.dp,
                Brush.horizontalGradient(
                    listOf(colors.tertiary.copy(alpha = 0.8f), colors.primary.copy(alpha = 0.6f))
                ),
            ),
            shadowElevation = 16.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Default.CardGiftcard,
                            contentDescription = null,
                            tint = colors.tertiary,
                            modifier = Modifier.size(24.dp),
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.v21_bonus_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                            Text(
                                text = stringResource(
                                    R.string.v21_bonus_subtitle,
                                    stringResource(seasonNameRes(season)),
                                    formatNumberLocalized(daily.currentStreak, isBengali),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.tertiary,
                            )
                        }
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("v21_bonus_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = colors.onSurface,
                        )
                    }
                }

                // Tab bar (48.dp touch height)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = activeTab == BonusOverlayTab.DAILY_CALENDAR,
                        onClick = { activeTab = BonusOverlayTab.DAILY_CALENDAR },
                        leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        label = { Text(stringResource(R.string.v21_tab_daily), maxLines = 1) },
                        modifier = Modifier.height(48.dp).weight(1f).testTag(BonusOverlayTab.DAILY_CALENDAR.testTag),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.primaryContainer,
                            selectedLabelColor = colors.onPrimaryContainer,
                        ),
                    )
                    FilterChip(
                        selected = activeTab == BonusOverlayTab.SEASON_PASS,
                        onClick = { activeTab = BonusOverlayTab.SEASON_PASS },
                        leadingIcon = { Icon(Icons.Default.Stars, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        label = { Text(stringResource(R.string.v21_tab_pass), maxLines = 1) },
                        modifier = Modifier.height(48.dp).weight(1f).testTag(BonusOverlayTab.SEASON_PASS.testTag),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.tertiaryContainer,
                            selectedLabelColor = colors.onTertiaryContainer,
                        ),
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when (activeTab) {
                        BonusOverlayTab.DAILY_CALENDAR -> DailyCalendarTabBody(
                            daily = daily,
                            isBengali = isBengali,
                            onClaimDaily = onClaimDaily,
                        )
                        BonusOverlayTab.SEASON_PASS -> SeasonPassTabBody(
                            pass = pass,
                            season = season,
                            isBengali = isBengali,
                            onClaimPassTier = onClaimPassTier,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyCalendarTabBody(
    daily: com.example.domain.DailyCalendarSnapshot,
    isBengali: Boolean,
    onClaimDaily: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    // Streak & Shield status card
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(
                        R.string.v21_streak_label,
                        formatNumberLocalized(daily.currentStreak, isBengali),
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
                Text(
                    text = when {
                        daily.clockRollbackBlocked -> stringResource(R.string.v21_clock_warning)
                        daily.shieldWouldProtect -> stringResource(R.string.v21_shield_active_save)
                        daily.alreadyClaimedToday -> stringResource(R.string.v21_daily_done_hint)
                        else -> stringResource(R.string.v21_daily_ready_hint)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (daily.clockRollbackBlocked) colors.error else colors.onSurfaceVariant,
                )
            }
            Surface(
                modifier = Modifier.testTag("v21_shield_badge"),
                shape = RoundedCornerShape(12.dp),
                color = colors.tertiaryContainer,
                contentColor = colors.onTertiaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(
                        text = stringResource(
                            R.string.v21_shields_count,
                            formatNumberLocalized(daily.shieldsOwned, isBengali),
                            formatNumberLocalized(DailyBonusAndSeasonPassEngine.MAX_STREAK_SHIELDS, isBengali),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }

    // 7-day rolling strip
    Text(
        text = stringResource(R.string.v21_weekly_strip_title),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = colors.onSurface,
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DailyBonusAndSeasonPassEngine.weeklyRewards.forEach { day ->
            val isToday = daily.canClaimToday && day.dayInWeek == daily.dayInWeek
            val isPast = if (daily.canClaimToday) {
                day.dayInWeek < daily.dayInWeek
            } else {
                val currentWeekDay = if (daily.currentStreak <= 0) 0 else ((daily.currentStreak - 1) % 7) + 1
                day.dayInWeek <= currentWeekDay
            }
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("v21_day_card_${day.dayInWeek}"),
                shape = RoundedCornerShape(12.dp),
                color = when {
                    isToday -> colors.primaryContainer.copy(alpha = 0.85f)
                    isPast -> colors.surfaceContainerHighest.copy(alpha = 0.7f)
                    else -> colors.surfaceContainerLow
                },
                border = BorderStroke(
                    width = if (isToday) 1.5.dp else 1.dp,
                    color = if (isToday) colors.primary else colors.outlineVariant.copy(alpha = 0.5f),
                ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                R.string.v21_day_number,
                                formatNumberLocalized(day.dayInWeek, isBengali),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isToday) colors.onPrimaryContainer else colors.onSurface,
                        )
                        Text(
                            text = "৳${InfiniteProgressionEngine.compactAmountLabel(day.rewardTaka, isBengali)} · +${formatNumberLocalized(day.rewardXp, isBengali)} XP · +${formatNumberLocalized(day.itemQty, isBengali)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isToday) colors.onPrimaryContainer.copy(alpha = 0.9f) else colors.onSurfaceVariant,
                        )
                    }
                    when {
                        isPast -> Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = stringResource(R.string.v21_claimed),
                            tint = colors.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        isToday -> Text(
                            text = stringResource(R.string.v21_today_badge),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary,
                        )
                        else -> Icon(
                            Icons.Default.Lock,
                            contentDescription = stringResource(R.string.exp_badge_locked),
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }

    // 30-day milestone progress
    val progress = (daily.cycleDay.toFloat() / DailyBonusAndSeasonPassEngine.CALENDAR_CYCLE_DAYS.toFloat()).coerceIn(0f, 1f)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(
                    R.string.v21_monthly_progress,
                    formatNumberLocalized(daily.cycleDay, isBengali),
                    formatNumberLocalized(DailyBonusAndSeasonPassEngine.CALENDAR_CYCLE_DAYS, isBengali),
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
            )
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                color = colors.tertiary,
                trackColor = colors.surfaceContainerHighest,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                DailyBonusAndSeasonPassEngine.milestoneChests.forEach { chest ->
                    val reached = daily.cycleDay >= chest.dayMilestone
                    Text(
                        text = stringResource(
                            R.string.v21_chest_chip,
                            formatNumberLocalized(chest.dayMilestone, isBengali),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (reached) FontWeight.Bold else FontWeight.Medium,
                        color = if (reached) colors.primary else colors.onSurfaceVariant,
                    )
                }
            }
        }
    }

    Button(
        onClick = onClaimDaily,
        enabled = daily.canClaimToday,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("v21_claim_daily_button"),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
        ),
    ) {
        Text(
            text = stringResource(
                when {
                    daily.canClaimToday -> R.string.v21_action_claim_daily
                    daily.clockRollbackBlocked -> R.string.v21_clock_warning
                    else -> R.string.v21_already_claimed_today
                },
            ),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SeasonPassTabBody(
    pass: com.example.domain.SeasonPassSnapshot,
    season: BangladeshSeason,
    isBengali: Boolean,
    onClaimPassTier: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val pct = (pass.points.toFloat() / pass.maxPoints.toFloat()).coerceIn(0f, 1f)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        R.string.v21_pass_header,
                        stringResource(seasonNameRes(season)),
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
                Text(
                    text = "${formatNumberLocalized(pass.points, isBengali)} / ${formatNumberLocalized(pass.maxPoints, isBengali)}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.tertiary,
                )
            }
            LinearProgressIndicator(
                progress = { pct },
                modifier = Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(5.dp)),
                color = colors.primary,
                trackColor = colors.surfaceContainerHighest,
            )
            Text(
                text = stringResource(R.string.v21_pass_serial_hint),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }

    DailyBonusAndSeasonPassEngine.seasonPassTiers.forEach { spec ->
        val isClaimed = spec.tier in pass.claimedTiers
        val prevClaimed = spec.tier == 1 || (spec.tier - 1) in pass.claimedTiers
        val ptsMet = pass.points >= spec.requiredPoints
        val canClaim = !isClaimed && prevClaimed && ptsMet

        Surface(
            modifier = Modifier.fillMaxWidth().testTag("v21_pass_tier_${spec.tier}"),
            shape = RoundedCornerShape(12.dp),
            color = when {
                canClaim -> colors.primaryContainer.copy(alpha = 0.72f)
                isClaimed -> colors.surfaceContainerHighest.copy(alpha = 0.65f)
                else -> colors.surfaceContainerLow
            },
            border = BorderStroke(
                width = if (canClaim) 1.5.dp else 1.dp,
                color = if (canClaim) colors.primary else colors.outlineVariant.copy(alpha = 0.55f),
            ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(
                            R.string.v21_pass_tier_title,
                            formatNumberLocalized(spec.tier, isBengali),
                            formatNumberLocalized(spec.requiredPoints, isBengali),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                    )
                    val shieldPart = if (spec.bonusShields > 0) " · +${formatNumberLocalized(spec.bonusShields, isBengali)} ${stringResource(R.string.v21_shield_short)}" else ""
                    Text(
                        text = "৳${InfiniteProgressionEngine.compactAmountLabel(spec.rewardTaka, isBengali)} · +${formatNumberLocalized(spec.rewardXp, isBengali)} XP$shieldPart",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                    if (!isClaimed && !prevClaimed) {
                        Text(
                            text = stringResource(
                                R.string.v21_pass_prev_required,
                                formatNumberLocalized(spec.tier - 1, isBengali),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.error,
                        )
                    }
                }
                if (isClaimed) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = stringResource(R.string.v21_claimed),
                        tint = colors.primary,
                        modifier = Modifier.size(22.dp),
                    )
                } else {
                    Button(
                        onClick = { onClaimPassTier(spec.tier) },
                        enabled = canClaim,
                        modifier = Modifier.height(48.dp).testTag("v21_pass_claim_${spec.tier}"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                    ) {
                        Text(
                            text = stringResource(if (canClaim) R.string.v21_action_claim else R.string.exp_badge_locked),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
