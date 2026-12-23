package com.example.ui.controls

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocalGasStation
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.BikeSteeringMode
import com.example.domain.formatNumberLocalized
import com.example.engine.character.MotorbikeController
import com.example.engine.input.TouchInputState
import java.util.Locale

@Composable
fun BikeDrivingHudOverlay(
    speedKmh: Int,
    gear: Int,
    headlightOn: Boolean,
    odometerMeters: Double,
    steeringMode: String,
    isBengali: Boolean,
    inputState: TouchInputState,
    onDismount: () -> Unit,
    onHonk: () -> Unit,
    onToggleHeadlight: () -> Unit,
    onSlowDownToast: () -> Unit,
    modifier: Modifier = Modifier,
    fuelPercent: Float = MotorbikeController.MAX_FUEL_PERCENT,
    isNearFuelPump: Boolean = false,
    onRefuel: () -> Unit = {},
) {
    val currentSpeed by rememberUpdatedState(speedKmh)
    val currentDismount by rememberUpdatedState(onDismount)
    val currentSlowDown by rememberUpdatedState(onSlowDownToast)
    val steerFlags = remember { BooleanArray(2) }

    BackHandler {
        if (currentSpeed <= MotorbikeController.MAX_DISMOUNT_SPEED_KMH) {
            currentDismount()
        } else {
            currentSlowDown()
        }
    }

    DisposableEffect(inputState, steeringMode) {
        onDispose {
            steerFlags[0] = false
            steerFlags[1] = false
            inputState.clearBikeInputs()
        }
    }

    fun updateSteerAxis() {
        val axis = (if (steerFlags[1]) 1f else 0f) - (if (steerFlags[0]) 1f else 0f)
        inputState.setBikeSteerButtons(axis)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("bike_driving_hud"),
    ) {
        // Bottom-left independent left/right steering buttons when BUTTONS mode is selected
        if (steeringMode == BikeSteeringMode.BUTTONS) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HoldSteerButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDesc = stringResource(R.string.cd_bike_steer_left),
                    testTagName = "bike_steer_left_button",
                    inputKey = inputState,
                    onHeldChanged = { held ->
                        steerFlags[0] = held
                        updateSteerAxis()
                    },
                )
                HoldSteerButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDesc = stringResource(R.string.cd_bike_steer_right),
                    testTagName = "bike_steer_right_button",
                    inputKey = inputState,
                    onHeldChanged = { held ->
                        steerFlags[1] = held
                        updateSteerAxis()
                    },
                )
            }
        }

        // Bottom-right cluster: stacked action pills, arc speedometer, brake & gas pedals
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 4.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(if (isNearFuelPump) 6.dp else 8.dp),
                horizontalAlignment = Alignment.End,
            ) {
                if (isNearFuelPump) {
                    BikeActionPill(
                        icon = Icons.Default.LocalGasStation,
                        label = stringResource(R.string.bike_action_refuel),
                        contentDesc = stringResource(R.string.cd_bike_refuel),
                        testTagName = "bike_refuel_button",
                        highlighted = true,
                        onClick = onRefuel,
                    )
                }
                BikeActionPill(
                    icon = Icons.AutoMirrored.Filled.DirectionsWalk,
                    label = stringResource(R.string.bike_action_dismount),
                    contentDesc = stringResource(R.string.cd_bike_dismount),
                    testTagName = "bike_dismount_button",
                    highlighted = false,
                    onClick = onDismount,
                )
                BikeActionPill(
                    icon = Icons.Default.LightMode,
                    label = stringResource(R.string.bike_btn_light),
                    contentDesc = stringResource(R.string.cd_bike_headlight),
                    testTagName = "bike_headlight_button",
                    highlighted = headlightOn,
                    onClick = onToggleHeadlight,
                )
                BikeActionPill(
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    label = stringResource(R.string.bike_btn_horn),
                    contentDesc = stringResource(R.string.cd_bike_horn),
                    testTagName = "bike_horn_button",
                    highlighted = false,
                    onClick = onHonk,
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BikeFuelGaugeBar(
                    fuelPercent = fuelPercent,
                    isBengali = isBengali,
                )
                BikeSpeedometerGauge(
                    speedKmh = speedKmh.coerceAtLeast(0),
                    gear = gear,
                    odometerMeters = odometerMeters,
                    isBengali = isBengali,
                )
            }

            HoldPedalButton(
                icon = Icons.Default.KeyboardArrowDown,
                label = stringResource(R.string.bike_btn_brake),
                contentDesc = stringResource(R.string.cd_bike_brake),
                testTagName = "bike_brake_pedal",
                width = 62.dp,
                height = 92.dp,
                idleContainer = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.84f),
                pressedContainer = MaterialTheme.colorScheme.error.copy(alpha = 0.94f),
                idleContent = MaterialTheme.colorScheme.onErrorContainer,
                pressedContent = MaterialTheme.colorScheme.onError,
                borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.72f),
                inputKey = inputState,
                onHeldChanged = { held -> inputState.setBikeBrake(if (held) 1f else 0f) },
            )

            HoldPedalButton(
                icon = Icons.Default.KeyboardArrowUp,
                label = stringResource(R.string.bike_btn_gas),
                contentDesc = stringResource(R.string.cd_bike_gas),
                testTagName = "bike_gas_pedal",
                width = 66.dp,
                height = 118.dp,
                idleContainer = MaterialTheme.colorScheme.primary.copy(alpha = 0.86f),
                pressedContainer = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.96f),
                idleContent = MaterialTheme.colorScheme.onPrimary,
                pressedContent = MaterialTheme.colorScheme.onTertiary,
                borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.78f),
                inputKey = inputState,
                onHeldChanged = { held -> inputState.setBikeThrottle(if (held) 1f else 0f) },
            )
        }
    }
}

@Composable
private fun BikeActionPill(
    icon: ImageVector,
    label: String,
    contentDesc: String,
    testTagName: String,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val container = if (highlighted) {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.92f)
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
    }
    val content = if (highlighted) {
        MaterialTheme.colorScheme.onTertiary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val border = if (highlighted) {
        MaterialTheme.colorScheme.onTertiary.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.60f)
    }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .height(48.dp)
            .widthIn(min = 88.dp)
            .testTag(testTagName)
            .semantics { contentDescription = contentDesc },
        shape = RoundedCornerShape(24.dp),
        color = container,
        contentColor = content,
        border = BorderStroke(1.2.dp, border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BikeFuelGaugeBar(
    fuelPercent: Float,
    isBengali: Boolean,
) {
    val safeFuel = if (fuelPercent.isFinite()) {
        fuelPercent.coerceIn(0f, MotorbikeController.MAX_FUEL_PERCENT)
    } else {
        MotorbikeController.MAX_FUEL_PERCENT
    }
    val rounded = safeFuel.toInt().coerceIn(0, 100)
    val isEco = safeFuel <= 0f
    val colors = MaterialTheme.colorScheme
    val fillColor = when {
        safeFuel <= MotorbikeController.CRITICAL_FUEL_PERCENT -> colors.error
        safeFuel <= MotorbikeController.LOW_FUEL_WARN_PERCENT -> colors.tertiary
        else -> colors.primary
    }
    val labelText = if (isEco) {
        stringResource(R.string.bike_fuel_eco)
    } else {
        "${formatNumberLocalized(rounded, isBengali)}%"
    }
    val desc = if (isEco) {
        stringResource(R.string.cd_bike_fuel_eco)
    } else {
        stringResource(R.string.cd_bike_fuel, formatNumberLocalized(rounded, isBengali))
    }

    Surface(
        modifier = Modifier
            .width(106.dp)
            .testTag("bike_fuel_gauge")
            .semantics(mergeDescendants = true) { contentDescription = desc },
        shape = RoundedCornerShape(12.dp),
        color = colors.surface.copy(alpha = 0.78f),
        contentColor = colors.onSurface,
        border = BorderStroke(
            1.dp,
            if (safeFuel <= MotorbikeController.CRITICAL_FUEL_PERCENT) {
                colors.error.copy(alpha = 0.80f)
            } else {
                colors.outline.copy(alpha = 0.58f)
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = Icons.Default.LocalGasStation,
                contentDescription = null,
                tint = fillColor,
                modifier = Modifier.size(13.dp),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(5.dp)
                    .background(colors.surfaceVariant.copy(alpha = 0.80f), RoundedCornerShape(3.dp)),
            ) {
                val frac = (safeFuel / MotorbikeController.MAX_FUEL_PERCENT).coerceIn(0f, 1f)
                if (frac > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(frac)
                            .height(5.dp)
                            .background(fillColor, RoundedCornerShape(3.dp)),
                    )
                }
            }
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelSmall,
                color = if (safeFuel <= MotorbikeController.LOW_FUEL_WARN_PERCENT) fillColor else colors.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BikeSpeedometerGauge(
    speedKmh: Int,
    gear: Int,
    odometerMeters: Double,
    isBengali: Boolean,
) {
    val speedText = formatNumberLocalized(speedKmh, isBengali)
    val gearText = if (gear <= 0) {
        stringResource(R.string.bike_gear_neutral)
    } else {
        stringResource(R.string.bike_gear_format, formatNumberLocalized(gear, isBengali))
    }
    val odoDigits = formatOdometerKm(odometerMeters, isBengali)
    val odoText = stringResource(R.string.bike_unit_km, odoDigits)
    val gaugeDesc = stringResource(R.string.cd_bike_speedometer, speedText, gearText, odoDigits)
    val fraction = (speedKmh / MAX_DISPLAY_KMH).coerceIn(0f, 1f)

    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
    val arcColor = when {
        fraction >= 0.85f -> MaterialTheme.colorScheme.error
        fraction >= 0.58f -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        modifier = Modifier
            .size(106.dp)
            .testTag("bike_speedometer")
            .semantics(mergeDescendants = true) { contentDescription = gaugeDesc },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.74f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.58f)),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp),
            ) {
                val strokeWidth = 7.dp.toPx()
                val inset = strokeWidth * 0.5f
                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                val topLeft = Offset(inset, inset)
                drawArc(
                    color = trackColor,
                    startAngle = 150f,
                    sweepAngle = 240f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
                if (fraction > 0.01f) {
                    drawArc(
                        color = arcColor,
                        startAngle = 150f,
                        sweepAngle = 240f * fraction,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                    )
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Text(
                    text = speedText,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
                Text(
                    text = stringResource(R.string.bike_unit_kmh),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Surface(
                    modifier = Modifier.padding(top = 2.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Text(
                        text = gearText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
                Text(
                    text = odoText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun HoldPedalButton(
    icon: ImageVector,
    label: String,
    contentDesc: String,
    testTagName: String,
    width: Dp,
    height: Dp,
    idleContainer: Color,
    pressedContainer: Color,
    idleContent: Color,
    pressedContent: Color,
    borderColor: Color,
    inputKey: Any,
    onHeldChanged: (Boolean) -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    val currentOnHeld by rememberUpdatedState(onHeldChanged)

    DisposableEffect(inputKey) {
        onDispose {
            pressed = false
            currentOnHeld(false)
        }
    }

    Surface(
        modifier = Modifier
            .size(width = width, height = height)
            .testTag(testTagName)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = contentDesc
                onClick {
                    currentOnHeld(true)
                    currentOnHeld(false)
                    true
                }
            }
            .pointerInput(inputKey) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    currentOnHeld(true)
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        pressed = false
                        currentOnHeld(false)
                    }
                }
            },
        shape = RoundedCornerShape(18.dp),
        color = if (pressed) pressedContainer else idleContainer,
        contentColor = if (pressed) pressedContent else idleContent,
        border = BorderStroke(1.5.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HoldSteerButton(
    icon: ImageVector,
    contentDesc: String,
    testTagName: String,
    inputKey: Any,
    onHeldChanged: (Boolean) -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    val currentOnHeld by rememberUpdatedState(onHeldChanged)

    DisposableEffect(inputKey) {
        onDispose {
            pressed = false
            currentOnHeld(false)
        }
    }

    Surface(
        modifier = Modifier
            .size(64.dp)
            .testTag(testTagName)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = contentDesc
            }
            .pointerInput(inputKey) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    currentOnHeld(true)
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        pressed = false
                        currentOnHeld(false)
                    }
                }
            },
        shape = CircleShape,
        color = if (pressed) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.90f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.68f)
        },
        contentColor = if (pressed) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        border = BorderStroke(
            1.5.dp,
            if (pressed) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline.copy(alpha = 0.60f),
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(34.dp),
            )
        }
    }
}

private fun formatOdometerKm(odometerMeters: Double, isBengali: Boolean): String {
    val km = if (odometerMeters.isFinite() && odometerMeters > 0.0) odometerMeters / 1000.0 else 0.0
    val raw = String.format(Locale.US, "%.1f", km)
    if (!isBengali) return raw
    return buildString(raw.length) {
        for (ch in raw) {
            append(if (ch in '0'..'9') ('০'.code + (ch - '0')).toChar() else ch)
        }
    }
}

private const val MAX_DISPLAY_KMH = 45f
