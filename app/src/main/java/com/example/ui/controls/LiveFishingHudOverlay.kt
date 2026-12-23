package com.example.ui.controls

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Phishing
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.LiveFishingHudState
import com.example.domain.LiveFishingPhase
import com.example.ui.theme.WaterAqua

/**
 * Unobstructed, zero-scrim live 3D bamboo rod fishing HUD.
 * Keeps the pond, canal, flexing rod, taut line, and bobber fully visible while placing
 * only a slim status pill, cancel button, compact vertical meters, and a press-and-hold
 * cast/reel control on the screen edges.
 */
@Composable
fun LiveFishingHudOverlay(
    state: LiveFishingHudState,
    onButtonHeld: (Boolean) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnHeld by rememberUpdatedState(onButtonHeld)
    DisposableEffect(Unit) {
        onDispose { currentOnHeld(false) }
    }
    BackHandler(onBack = onCancel)

    val phaseText = when (state.phase) {
        LiveFishingPhase.IDLE,
        LiveFishingPhase.AIMING -> stringResource(
            if (state.hasValidTarget) R.string.fishing_live_aim else R.string.fishing_live_aim_water,
        )
        LiveFishingPhase.CHARGING -> stringResource(R.string.fishing_live_charge)
        LiveFishingPhase.CASTING -> stringResource(R.string.fishing_live_casting)
        LiveFishingPhase.WAITING -> stringResource(R.string.fishing_live_waiting)
        LiveFishingPhase.BITING -> stringResource(R.string.fishing_live_bite)
        LiveFishingPhase.FIGHTING -> stringResource(
            if (state.isFishSurging) R.string.fishing_live_surge else R.string.fishing_live_reel,
        )
        LiveFishingPhase.CAUGHT -> stringResource(R.string.fishing_live_caught)
        LiveFishingPhase.ESCAPED -> stringResource(R.string.fishing_live_escaped)
    }

    val statusBg by animateColorAsState(
        targetValue = when (state.phase) {
            LiveFishingPhase.BITING -> MaterialTheme.colorScheme.tertiary
            LiveFishingPhase.CAUGHT -> MaterialTheme.colorScheme.primary
            LiveFishingPhase.ESCAPED -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.74f)
        },
        label = "fishing_status_bg",
    )
    val statusFg = when (state.phase) {
        LiveFishingPhase.BITING -> MaterialTheme.colorScheme.onTertiary
        LiveFishingPhase.CAUGHT -> MaterialTheme.colorScheme.onPrimary
        LiveFishingPhase.ESCAPED -> MaterialTheme.colorScheme.onError
        else -> MaterialTheme.colorScheme.onSurface
    }
    val statusBorder by animateColorAsState(
        targetValue = when {
            state.phase == LiveFishingPhase.FIGHTING && state.isFishSurging -> MaterialTheme.colorScheme.error
            state.phase == LiveFishingPhase.FIGHTING -> MaterialTheme.colorScheme.primary
            state.phase == LiveFishingPhase.CHARGING -> MaterialTheme.colorScheme.tertiary
            state.phase == LiveFishingPhase.AIMING && !state.hasValidTarget -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
        },
        label = "fishing_status_border",
    )
    val statusIcon = when (state.phase) {
        LiveFishingPhase.BITING -> Icons.Default.Bolt
        LiveFishingPhase.CAUGHT -> Icons.Default.CheckCircle
        LiveFishingPhase.ESCAPED -> Icons.Default.WarningAmber
        LiveFishingPhase.FIGHTING -> if (state.isFishSurging) Icons.Default.WarningAmber else Icons.Default.Phishing
        else -> Icons.Default.Phishing
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Top-center phase instruction pill
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 64.dp)
                .testTag("live_fishing_status_pill"),
            shape = RoundedCornerShape(22.dp),
            color = statusBg,
            border = BorderStroke(1.5.dp, statusBorder),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = statusIcon,
                    contentDescription = null,
                    tint = statusFg,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = phaseText,
                    style = MaterialTheme.typography.labelLarge,
                    color = statusFg,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Top-right cancel button (48.dp x 48.dp touch target)
        Surface(
            onClick = onCancel,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(48.dp)
                .testTag("live_fishing_cancel_button"),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.cd_fishing_cancel),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        // Right-edge compact meters (above the action button)
        if (state.phase == LiveFishingPhase.CHARGING || state.phase == LiveFishingPhase.FIGHTING) {
            Surface(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 10.dp, bottom = 36.dp)
                    .testTag("live_fishing_meters"),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(
                    1.dp,
                    if (state.phase == LiveFishingPhase.FIGHTING && state.isFishSurging) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.50f)
                    },
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    if (state.phase == LiveFishingPhase.CHARGING) {
                        VerticalFishingMeter(
                            fraction = state.chargePower,
                            fillColor = MaterialTheme.colorScheme.tertiary,
                            label = stringResource(R.string.fishing_meter_power),
                        )
                    } else {
                        val tensionColor by animateColorAsState(
                            targetValue = when {
                                state.lineTension >= 0.78f -> MaterialTheme.colorScheme.error
                                state.lineTension >= 0.55f -> MaterialTheme.colorScheme.tertiary
                                else -> WaterAqua
                            },
                            label = "fishing_tension_color",
                        )
                        VerticalFishingMeter(
                            fraction = state.lineTension,
                            fillColor = tensionColor,
                            label = stringResource(R.string.fishing_meter_tension),
                        )
                        VerticalFishingMeter(
                            fraction = state.catchProgress,
                            fillColor = if (state.catchProgress >= 0.80f) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            label = stringResource(R.string.fishing_meter_catch),
                        )
                    }
                }
            }
        }

        // Bottom-right tactile press-and-hold Cast / Pull / Reel button
        val interactive = state.phase != LiveFishingPhase.CAUGHT && state.phase != LiveFishingPhase.ESCAPED
        val btnLabel = when (state.phase) {
            LiveFishingPhase.IDLE,
            LiveFishingPhase.AIMING -> stringResource(R.string.fishing_btn_cast)
            LiveFishingPhase.CHARGING -> stringResource(R.string.fishing_btn_release)
            LiveFishingPhase.CASTING,
            LiveFishingPhase.WAITING,
            LiveFishingPhase.BITING -> stringResource(R.string.fishing_btn_pull)
            LiveFishingPhase.FIGHTING -> stringResource(
                if (state.isFishSurging) R.string.fishing_btn_ease else R.string.fishing_btn_reel,
            )
            LiveFishingPhase.CAUGHT -> stringResource(R.string.fishing_live_caught)
            LiveFishingPhase.ESCAPED -> stringResource(R.string.fishing_live_escaped)
        }
        val btnBg by animateColorAsState(
            targetValue = when {
                state.phase == LiveFishingPhase.BITING -> MaterialTheme.colorScheme.tertiary
                state.phase == LiveFishingPhase.FIGHTING && state.isFishSurging ->
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.86f)
                state.phase == LiveFishingPhase.FIGHTING -> MaterialTheme.colorScheme.primary
                state.phase == LiveFishingPhase.CHARGING -> MaterialTheme.colorScheme.tertiary
                state.phase == LiveFishingPhase.AIMING && state.hasValidTarget ->
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.92f)
                else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
            },
            label = "fishing_btn_bg",
        )
        val btnFg = when {
            state.phase == LiveFishingPhase.BITING || state.phase == LiveFishingPhase.CHARGING ->
                MaterialTheme.colorScheme.onTertiary
            state.phase == LiveFishingPhase.FIGHTING && !state.isFishSurging ->
                MaterialTheme.colorScheme.onPrimary
            state.phase == LiveFishingPhase.AIMING && state.hasValidTarget ->
                MaterialTheme.colorScheme.onPrimary
            else -> MaterialTheme.colorScheme.onSurface
        }
        val ringFraction = when (state.phase) {
            LiveFishingPhase.CHARGING -> state.chargePower.coerceIn(0f, 1f)
            LiveFishingPhase.FIGHTING -> state.catchProgress.coerceIn(0f, 1f)
            LiveFishingPhase.BITING -> 1f
            else -> 0f
        }
        val ringColor = when (state.phase) {
            LiveFishingPhase.BITING, LiveFishingPhase.CHARGING -> MaterialTheme.colorScheme.tertiary
            LiveFishingPhase.FIGHTING -> if (state.isFishSurging) {
                MaterialTheme.colorScheme.error
            } else {
                WaterAqua
            }
            else -> MaterialTheme.colorScheme.outline
        }
        val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
        val cdAction = stringResource(R.string.cd_fishing_action, btnLabel)

        var isPressed by remember { mutableStateOf(false) }
        val scale by animateFloatAsState(
            targetValue = when {
                isPressed -> 0.93f
                state.phase == LiveFishingPhase.BITING -> 1.07f
                else -> 1.0f
            },
            label = "fishing_btn_scale",
        )

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 8.dp, bottom = 8.dp)
                .size(86.dp)
                .scale(scale)
                .alpha(if (interactive) 1f else 0.45f)
                .testTag("live_fishing_action_button")
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = cdAction
                }
                .pointerInput(interactive) {
                    if (!interactive) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        isPressed = true
                        currentOnHeld(true)
                        try {
                            waitForUpOrCancellation()
                        } finally {
                            isPressed = false
                            currentOnHeld(false)
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokePx = 4.dp.toPx()
                drawArc(
                    color = trackColor,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
                if (ringFraction > 0.01f) {
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = 360f * ringFraction,
                        useCenter = false,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                }
            }
            Surface(
                modifier = Modifier.size(72.dp),
                shape = CircleShape,
                color = btnBg,
                border = BorderStroke(
                    1.5.dp,
                    if (state.phase == LiveFishingPhase.FIGHTING && state.isFishSurging) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
                    },
                ),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = if (state.phase == LiveFishingPhase.BITING) {
                            Icons.Default.Bolt
                        } else {
                            Icons.Default.Phishing
                        },
                        contentDescription = null,
                        tint = btnFg,
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = btnLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = btnFg,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun VerticalFishingMeter(
    fraction: Float,
    fillColor: Color,
    label: String,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .width(16.dp)
                .height(112.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(clamped)
                    .clip(RoundedCornerShape(8.dp))
                    .background(fillColor),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
