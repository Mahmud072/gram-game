package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.CameraMode
import com.example.data.db.WeatherType
import com.example.domain.DayPeriod
import com.example.domain.SeasonCalendar
import com.example.domain.SimulationHudSnapshot
import com.example.domain.formatNumberLocalized
import com.example.ui.theme.WaterAqua

/**
 * Compact frosted-glass expandable menu tray shown beneath the top-right Menu button
 * in Smart Clean HUD mode. Houses Day, Season, Weather, Haat Day badge, FPS, and secondary actions.
 */
@Composable
fun HudExpandableMenuTray(
    visible: Boolean,
    hud: SimulationHudSnapshot,
    claimableMissionCount: Int,
    hasPhoneAlert: Boolean,
    isBengali: Boolean,
    onDismiss: () -> Unit,
    onToggleSmartphone: () -> Unit,
    onOpenMissions: () -> Unit,
    onOpenInventory: () -> Unit,
    onOpenPhotoMode: () -> Unit,
    onSwitchCamera: () -> Unit,
    modifier: Modifier = Modifier,
    playerLevel: Int = 1,
    onOpenExpansionHub: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val season = SeasonCalendar.seasonForDay(hud.currentDay)
    val isHaatDay = SeasonCalendar.isHaatDay(hud.currentDay)
    val trayBrush = Brush.verticalGradient(
        colors = listOf(
            colors.surfaceContainerHigh.copy(alpha = 0.90f),
            colors.surface.copy(alpha = 0.84f),
        ),
    )

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(180)) + expandVertically(tween(200), expandFrom = Alignment.Top),
        exit = fadeOut(tween(140)) + shrinkVertically(tween(160), shrinkTowards = Alignment.Top),
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 240.dp, max = 356.dp)
                .testTag("hud_menu_tray"),
            shape = RoundedCornerShape(20.dp),
            color = colors.surface.copy(alpha = 0.82f),
            contentColor = colors.onSurface,
            border = BorderStroke(
                1.dp,
                Brush.horizontalGradient(
                    listOf(
                        colors.tertiary.copy(alpha = 0.65f),
                        colors.primary.copy(alpha = 0.45f),
                    ),
                ),
            ),
            shadowElevation = 10.dp,
        ) {
            Column(
                modifier = Modifier
                    .background(trayBrush)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // World status strip: Day · Season · Weather · Haat · FPS
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .testTag("hud_menu_status_strip"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        modifier = Modifier.testTag("hud_level_chip"),
                        shape = RoundedCornerShape(10.dp),
                        color = colors.tertiaryContainer.copy(alpha = 0.92f),
                        contentColor = colors.onTertiaryContainer,
                        border = BorderStroke(0.75.dp, colors.tertiary.copy(alpha = 0.70f)),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.hud_level_chip,
                                formatNumberLocalized(playerLevel, isBengali),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onTertiaryContainer,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarToday,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = stringResource(
                                R.string.hud_day_format,
                                formatNumberLocalized(hud.currentDay, isBengali),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }

                    Surface(
                        modifier = Modifier.testTag("hud_season_chip"),
                        shape = RoundedCornerShape(10.dp),
                        color = colors.primaryContainer.copy(alpha = 0.88f),
                        contentColor = colors.onPrimaryContainer,
                        border = BorderStroke(0.75.dp, colors.primary.copy(alpha = 0.50f)),
                    ) {
                        Text(
                            text = stringResource(seasonNameRes(season)),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onPrimaryContainer,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }

                    if (isHaatDay) {
                        Surface(
                            modifier = Modifier.testTag("hud_haat_badge"),
                            shape = RoundedCornerShape(10.dp),
                            color = colors.tertiary,
                        ) {
                            Text(
                                text = stringResource(R.string.hud_haat_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onTertiary,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }

                    val weatherIcon = when {
                        hud.weather == WeatherType.RAINY -> Icons.Default.WaterDrop
                        hud.weather == WeatherType.CLOUDY -> Icons.Default.Cloud
                        hud.dayPeriod == DayPeriod.NIGHT -> Icons.Default.NightsStay
                        else -> Icons.Default.WbSunny
                    }
                    val weatherTint = when (hud.weather) {
                        WeatherType.RAINY -> colors.onPrimaryContainer
                        WeatherType.CLOUDY -> colors.onSurfaceVariant
                        WeatherType.SUNNY -> colors.tertiary
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = weatherIcon,
                            contentDescription = stringResource(R.string.cd_weather),
                            tint = weatherTint,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(
                                when (hud.weather) {
                                    WeatherType.SUNNY -> R.string.weather_sunny
                                    WeatherType.CLOUDY -> R.string.weather_cloudy
                                    WeatherType.RAINY -> R.string.weather_rainy
                                },
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurface,
                            maxLines = 1,
                        )
                    }

                    if (hud.fpsEstimate > 0) {
                        Text(
                            text = stringResource(
                                R.string.hud_fps_format,
                                formatNumberLocalized(hud.fpsEstimate, isBengali),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }

                // Hairline divider
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.outlineVariant.copy(alpha = 0.55f)),
                )

                // Compact action buttons preserving all original testTags & 48.dp+ touch targets
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    if (!hud.isRidingBike) {
                        MenuTrayActionItem(
                            icon = Icons.Default.Stars,
                            label = stringResource(R.string.hud_menu_item_hub),
                            contentDesc = stringResource(R.string.cd_open_expansion_hub),
                            testTagName = "hud_expansion_hub_button",
                            iconTint = colors.tertiary,
                            onClick = {
                                onDismiss()
                                onOpenExpansionHub()
                            },
                        )
                        MenuTrayActionItem(
                            icon = Icons.Default.Smartphone,
                            label = stringResource(R.string.hud_menu_item_phone),
                            contentDesc = stringResource(R.string.cd_open_phone),
                            testTagName = "hud_phone_button",
                            iconTint = WaterAqua,
                            showDot = hasPhoneAlert,
                            onClick = {
                                onDismiss()
                                onToggleSmartphone()
                            },
                        )
                        MenuTrayActionItem(
                            icon = Icons.Default.EmojiEvents,
                            label = stringResource(R.string.hud_menu_item_missions),
                            contentDesc = stringResource(R.string.cd_missions),
                            testTagName = "missions_button",
                            iconTint = colors.tertiary,
                            badgeCount = claimableMissionCount,
                            isBengali = isBengali,
                            onClick = {
                                onDismiss()
                                onOpenMissions()
                            },
                        )
                        MenuTrayActionItem(
                            icon = Icons.Default.Inventory2,
                            label = stringResource(R.string.hud_menu_item_bag),
                            contentDesc = stringResource(R.string.cd_inventory),
                            testTagName = "inventory_button",
                            iconTint = colors.tertiary,
                            onClick = {
                                onDismiss()
                                onOpenInventory()
                            },
                        )
                        MenuTrayActionItem(
                            icon = Icons.Default.CameraAlt,
                            label = stringResource(R.string.hud_menu_item_photo),
                            contentDesc = stringResource(R.string.cd_photo_mode),
                            testTagName = "photo_mode_button",
                            iconTint = colors.onSurface,
                            onClick = {
                                onDismiss()
                                onOpenPhotoMode()
                            },
                        )
                    }
                    MenuTrayActionItem(
                        icon = Icons.Default.Cameraswitch,
                        label = stringResource(
                            if (hud.activeCameraMode == CameraMode.FIRST_PERSON) {
                                R.string.hud_cam_1p
                            } else {
                                R.string.hud_cam_3p
                            },
                        ),
                        contentDesc = stringResource(R.string.cd_switch_camera),
                        testTagName = "camera_switch_button",
                        iconTint = colors.onSurface,
                        onClick = {
                            onDismiss()
                            onSwitchCamera()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuTrayActionItem(
    icon: ImageVector,
    label: String,
    contentDesc: String,
    testTagName: String,
    iconTint: Color,
    onClick: () -> Unit,
    badgeCount: Int = 0,
    showDot: Boolean = false,
    isBengali: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(modifier = Modifier.size(48.dp)) {
            Surface(
                onClick = onClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag(testTagName),
                shape = CircleShape,
                color = colors.surfaceVariant.copy(alpha = 0.65f),
                contentColor = colors.onSurface,
                border = BorderStroke(
                    1.dp,
                    if (badgeCount > 0 || showDot) {
                        colors.tertiary.copy(alpha = 0.85f)
                    } else {
                        colors.outline.copy(alpha = 0.45f)
                    },
                ),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = contentDesc,
                        tint = iconTint,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            if (badgeCount > 0) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(19.dp),
                    shape = CircleShape,
                    color = colors.tertiary,
                    border = BorderStroke(1.dp, colors.surface),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = formatNumberLocalized(badgeCount.coerceAtMost(9), isBengali),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onTertiary,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                        )
                    }
                }
            } else if (showDot) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 3.dp, end = 3.dp)
                        .size(9.dp),
                    shape = CircleShape,
                    color = colors.tertiary,
                    border = BorderStroke(1.dp, colors.surface),
                ) {}
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Temporary compact warning pill surfaced only when energy or fuel drops below 20%.
 */
@Composable
fun HudCriticalWarningPill(
    lowEnergy: Boolean,
    lowFuel: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val textRes = when {
        lowFuel -> R.string.hud_warning_low_fuel
        lowEnergy -> R.string.hud_warning_low_energy
        else -> return
    }
    val icon = if (lowFuel) Icons.Default.LocalGasStation else Icons.Default.Bolt

    Surface(
        modifier = modifier.testTag("hud_critical_warning_pill"),
        shape = RoundedCornerShape(14.dp),
        color = colors.errorContainer.copy(alpha = 0.90f),
        contentColor = colors.onErrorContainer,
        border = BorderStroke(1.dp, colors.error.copy(alpha = 0.72f)),
        shadowElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.onErrorContainer,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(textRes),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onErrorContainer,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}
