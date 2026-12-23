package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Egg
import androidx.compose.material.icons.filled.Grass
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.SetMeal
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AppLanguage
import com.example.domain.FloatingPopup
import com.example.domain.MorningSummaryState
import com.example.domain.formatNumberLocalized

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MorningSummaryOverlay(
    summary: MorningSummaryState,
    language: AppLanguage,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onDismiss)
    val isBengali = language == AppLanguage.BENGALI
    val colors = MaterialTheme.colorScheme
    val hasAnyReady = summary.readyCrops > 0 || summary.readyEggs > 0 ||
        summary.readyMilk > 0 || summary.readyFish > 0

    ModalScrimBox(modifier = modifier) {
        Surface(
            modifier = Modifier
                .widthIn(min = 340.dp, max = 480.dp)
                .fillMaxWidth(0.84f)
                .testTag("morning_summary_overlay"),
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerHigh.copy(alpha = 0.96f),
            contentColor = colors.onSurface,
            border = BorderStroke(1.5.dp, colors.tertiary.copy(alpha = 0.72f)),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = colors.tertiaryContainer,
                    modifier = Modifier.size(54.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.WbSunny,
                            contentDescription = null,
                            tint = colors.onTertiaryContainer,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.morning_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(
                        R.string.morning_day_season,
                        formatNumberLocalized(summary.newDay, isBengali),
                        stringResource(seasonNameRes(summary.season)),
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.tertiary,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )

                if (summary.isHaatDay) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.tertiaryContainer,
                        border = BorderStroke(1.dp, colors.tertiary),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Storefront,
                                contentDescription = null,
                                tint = colors.onTertiaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.morning_haat_notice),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onTertiaryContainer,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.morning_energy_restored),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                    )
                }

                if (hasAnyReady) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (summary.readyCrops > 0) {
                            OverlayStatPill(
                                icon = Icons.Default.Grass,
                                text = stringResource(
                                    R.string.morning_ready_crops,
                                    formatNumberLocalized(summary.readyCrops, isBengali),
                                ),
                                accent = true,
                            )
                        }
                        if (summary.readyEggs > 0) {
                            OverlayStatPill(
                                icon = Icons.Default.Egg,
                                text = stringResource(
                                    R.string.morning_ready_eggs,
                                    formatNumberLocalized(summary.readyEggs, isBengali),
                                ),
                            )
                        }
                        if (summary.readyMilk > 0) {
                            OverlayStatPill(
                                icon = Icons.Default.LocalDrink,
                                text = stringResource(
                                    R.string.morning_ready_milk,
                                    formatNumberLocalized(summary.readyMilk, isBengali),
                                ),
                            )
                        }
                        if (summary.readyFish > 0) {
                            OverlayStatPill(
                                icon = Icons.Default.SetMeal,
                                text = stringResource(
                                    R.string.morning_ready_fish,
                                    formatNumberLocalized(summary.readyFish, isBengali),
                                ),
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.morning_quiet_farm),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }

                summary.workerReport?.let { wr ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.primaryContainer.copy(alpha = 0.72f),
                        contentColor = colors.onPrimaryContainer,
                        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("morning_worker_report_card"),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.morning_workers_title,
                                    formatNumberLocalized(wr.activeWorkers, isBengali),
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onPrimaryContainer,
                            )
                            Text(
                                text = stringResource(
                                    R.string.morning_workers_stats,
                                    formatNumberLocalized(wr.tasksCompleted, isBengali),
                                    formatNumberLocalized(wr.itemsStored, isBengali),
                                    formatNumberLocalized(wr.wagesPaidTaka, isBengali),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onPrimaryContainer,
                                textAlign = TextAlign.Center,
                            )
                            if (wr.unpaidPausedWorkers > 0) {
                                Text(
                                    text = stringResource(
                                        R.string.morning_workers_unpaid_notice,
                                        formatNumberLocalized(wr.unpaidPausedWorkers, isBengali),
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.tertiary,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 260.dp)
                        .height(48.dp)
                        .testTag("morning_summary_dismiss_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.morning_action_begin),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
fun FloatingPopupsOverlay(
    popups: List<FloatingPopup>,
    topOffsetDp: Int,
    modifier: Modifier = Modifier,
) {
    if (popups.isEmpty()) return
    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = topOffsetDp.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (popup in popups) {
                key(popup.id) {
                    val resolvedText = when (popup.labelRes) {
                        R.string.popup_plus_item -> {
                            val itemLabel = stringResource(itemNameRes(popup.arg2))
                            stringResource(R.string.popup_plus_item, popup.arg1, itemLabel)
                        }
                        R.string.popup_plus_taka,
                        R.string.popup_plus_energy,
                        R.string.popup_plus_hearts -> stringResource(popup.labelRes, popup.arg1)
                        else -> if (popup.arg1.isNotEmpty() && popup.arg2.isNotEmpty()) {
                            stringResource(popup.labelRes, popup.arg1, popup.arg2)
                        } else if (popup.arg1.isNotEmpty()) {
                            stringResource(popup.labelRes, popup.arg1)
                        } else {
                            stringResource(popup.labelRes)
                        }
                    }
                    val bg = if (popup.isGold) {
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.94f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
                    }
                    val fg = if (popup.isGold) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    } else if (popup.isPositive) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                    val border = if (popup.isGold) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = bg,
                        border = BorderStroke(1.dp, border),
                    ) {
                        Text(
                            text = resolvedText,
                            style = MaterialTheme.typography.labelLarge,
                            color = fg,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }
}
