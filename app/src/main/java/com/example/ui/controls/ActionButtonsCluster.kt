package com.example.ui.controls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Phishing
import androidx.compose.material.icons.filled.Sailing
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.CameraMode
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

const val HOLD_WHOLE_PLOT_DURATION_MS = 420L

@Composable
fun ActionButtonsCluster(
    cameraMode: CameraMode,
    isRunning: Boolean,
    interactLabel: String?,
    onJump: () -> Unit,
    onToggleRun: () -> Unit,
    onSwitchCamera: () -> Unit,
    onCycleCameraDistance: () -> Unit,
    onInteract: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryInteractLabel: String? = null,
    onSecondaryInteract: (() -> Unit)? = null,
    secondaryTestTag: String = "interact_plot_details_button",
    secondaryContentDescription: String? = null,
    isBoating: Boolean = false,
    onCastRod: (() -> Unit)? = null,
    onStepAshore: (() -> Unit)? = null,
    interactIcon: ImageVector = Icons.Default.TouchApp,
    holdRepeatInteract: Boolean = false,
    onInteractRepeat: (() -> Unit)? = null,
    onInteractRelease: (() -> Unit)? = null,
    onInteractHoldWholePlot: (() -> Unit)? = null,
    holdWholePlotLabel: String? = null,
    interactTestTag: String = "interact_button",
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Contextual interact row appears strictly when in range of a registered hotspot
        AnimatedVisibility(
            visible = interactLabel != null,
            enter = fadeIn() + scaleIn(initialScale = 0.86f),
            exit = fadeOut() + scaleOut(targetScale = 0.86f),
        ) {
            if (interactLabel != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (secondaryInteractLabel != null && onSecondaryInteract != null) {
                        Surface(
                            onClick = onSecondaryInteract,
                            modifier = Modifier
                                .height(50.dp)
                                .testTag(secondaryTestTag),
                            shape = RoundedCornerShape(25.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = secondaryContentDescription ?: stringResource(R.string.cd_plot_details),
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = secondaryInteractLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (holdRepeatInteract && onInteractHoldWholePlot != null) {
                        val currentOnInteract by rememberUpdatedState(onInteract)
                        val currentOnHoldWholePlot by rememberUpdatedState(onInteractHoldWholePlot)
                        val currentOnRelease by rememberUpdatedState(onInteractRelease)
                        val holdProgress = remember { Animatable(0f) }
                        val haptics = LocalHapticFeedback.current
                        val fillColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.42f)
                        val ringColor = MaterialTheme.colorScheme.onTertiary.copy(alpha = 0.92f)
                        val a11yWholeLabel = holdWholePlotLabel ?: stringResource(R.string.cd_hold_whole_plot)
                        DisposableEffect(Unit) {
                            onDispose { currentOnRelease?.invoke() }
                        }
                        Surface(
                            modifier = Modifier
                                .height(50.dp)
                                .testTag(interactTestTag)
                                .semantics(mergeDescendants = true) {
                                    role = Role.Button
                                    contentDescription = "$interactLabel — $a11yWholeLabel"
                                    onClick {
                                        currentOnInteract()
                                        currentOnRelease?.invoke()
                                        true
                                    }
                                    customActions = listOf(
                                        CustomAccessibilityAction(label = a11yWholeLabel) {
                                            currentOnHoldWholePlot()
                                            currentOnRelease?.invoke()
                                            true
                                        }
                                    )
                                }
                                .pointerInput(Unit) {
                                    coroutineScope {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            down.consume()
                                            var holdConsumed = false
                                            val holdJob = launch {
                                                holdProgress.snapTo(0f)
                                                holdProgress.animateTo(
                                                    targetValue = 1f,
                                                    animationSpec = tween(
                                                        durationMillis = HOLD_WHOLE_PLOT_DURATION_MS.toInt(),
                                                        easing = LinearEasing,
                                                    ),
                                                )
                                                if (isActive) {
                                                    holdConsumed = true
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    currentOnHoldWholePlot()
                                                    holdProgress.snapTo(0f)
                                                }
                                            }
                                            val up = try {
                                                waitForUpOrCancellation()
                                            } finally {
                                                holdJob.cancel()
                                            }
                                            launch { holdProgress.snapTo(0f) }
                                            if (!holdConsumed && up != null) {
                                                currentOnInteract()
                                            }
                                            currentOnRelease?.invoke()
                                        }
                                    }
                                }
                                .drawWithContent {
                                    drawContent()
                                    val p = holdProgress.value
                                    if (p > 0.01f) {
                                        val r = size.height / 2f
                                        drawRoundRect(
                                            color = fillColor,
                                            size = Size(width = size.width * p, height = size.height),
                                            cornerRadius = CornerRadius(r, r),
                                        )
                                        drawRoundRect(
                                            color = ringColor,
                                            size = size,
                                            cornerRadius = CornerRadius(r, r),
                                            style = Stroke(width = 3.dp.toPx()),
                                        )
                                    }
                                },
                            shape = RoundedCornerShape(25.dp),
                            color = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary,
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onTertiary.copy(alpha = 0.45f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = interactIcon,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = interactLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else if (holdRepeatInteract) {
                        val currentOnInteract by rememberUpdatedState(onInteract)
                        val currentOnRepeat by rememberUpdatedState(onInteractRepeat)
                        val currentOnRelease by rememberUpdatedState(onInteractRelease)
                        DisposableEffect(Unit) {
                            onDispose { currentOnRelease?.invoke() }
                        }
                        Surface(
                            modifier = Modifier
                                .height(50.dp)
                                .testTag(interactTestTag)
                                .semantics(mergeDescendants = true) {
                                    role = Role.Button
                                    contentDescription = interactLabel
                                    onClick {
                                        currentOnInteract()
                                        currentOnRelease?.invoke()
                                        true
                                    }
                                }
                                .pointerInput(Unit) {
                                    coroutineScope {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            down.consume()
                                            currentOnInteract()
                                            val repeatJob = launch {
                                                while (isActive) {
                                                    delay(340L)
                                                    (currentOnRepeat ?: currentOnInteract)()
                                                }
                                            }
                                            try {
                                                waitForUpOrCancellation()
                                            } finally {
                                                repeatJob.cancel()
                                                currentOnRelease?.invoke()
                                            }
                                        }
                                    }
                                },
                            shape = RoundedCornerShape(25.dp),
                            color = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary,
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onTertiary.copy(alpha = 0.45f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = interactIcon,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = interactLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
                        Button(
                            onClick = onInteract,
                            modifier = Modifier
                                .height(50.dp)
                                .testTag(interactTestTag),
                            shape = RoundedCornerShape(25.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary,
                            ),
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onTertiary.copy(alpha = 0.45f)),
                        ) {
                            Icon(
                                imageVector = interactIcon,
                                contentDescription = stringResource(R.string.cd_interact),
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = interactLabel,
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

        // Top row: TPS zoom distance (only in 3P) + Camera switch (1P/3P)
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (cameraMode == CameraMode.THIRD_PERSON) {
                RoundHudActionButton(
                    icon = Icons.Default.ZoomOutMap,
                    label = stringResource(R.string.cd_camera_distance),
                    onClick = onCycleCameraDistance,
                    size = 50.dp,
                    testTag = "camera_distance_button",
                )
            }
            RoundHudActionButton(
                icon = Icons.Default.Cameraswitch,
                label = stringResource(R.string.cd_switch_camera),
                badgeText = if (cameraMode == CameraMode.FIRST_PERSON) {
                    stringResource(R.string.hud_cam_1p)
                } else {
                    stringResource(R.string.hud_cam_3p)
                },
                onClick = onSwitchCamera,
                size = 56.dp,
                testTag = "camera_switch_button",
            )
        }

        // Bottom row: Boat actions when riding the dingi, otherwise Run toggle + Jump
        if (isBoating) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onStepAshore != null) {
                    Surface(
                        onClick = onStepAshore,
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("step_ashore_button"),
                        shape = RoundedCornerShape(25.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Sailing,
                                contentDescription = stringResource(R.string.boat_action_step_ashore),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.boat_action_step_ashore),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (onCastRod != null) {
                    Button(
                        onClick = onCastRod,
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("cast_rod_button"),
                        shape = RoundedCornerShape(25.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary,
                        ),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onTertiary.copy(alpha = 0.45f)),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Phishing,
                            contentDescription = stringResource(R.string.boat_action_cast_rod),
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.boat_action_cast_rod),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundHudActionButton(
                    icon = Icons.AutoMirrored.Filled.DirectionsRun,
                    label = stringResource(R.string.cd_run_toggle),
                    isActive = isRunning,
                    onClick = onToggleRun,
                    size = 58.dp,
                    testTag = "run_button",
                )
                RoundHudActionButton(
                    icon = Icons.Default.ArrowUpward,
                    label = stringResource(R.string.cd_jump),
                    onClick = onJump,
                    size = 66.dp,
                    testTag = "jump_button",
                )
            }
        }
    }
}

@Composable
private fun RoundHudActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    size: Dp,
    testTag: String,
    isActive: Boolean = false,
    badgeText: String? = null,
) {
    val bg = if (isActive) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.90f)
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.56f)
    }
    val border = if (isActive) {
        MaterialTheme.colorScheme.tertiary
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f)
    }
    val tint = if (isActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface

    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(size)
            .testTag(testTag),
        shape = CircleShape,
        color = bg,
        border = BorderStroke(1.5.dp, border),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(if (badgeText != null) 20.dp else 26.dp),
            )
            if (badgeText != null) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = tint,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
