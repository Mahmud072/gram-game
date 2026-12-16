package com.example.ui.controls

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.engine.input.TouchInputState
import kotlin.math.hypot

/**
 * Multi-touch isolated virtual joystick for landscape movement.
 * Tracks only its own pointer ID so dragging the camera pad or tapping jump never steals input.
 */
@Composable
fun VirtualJoystick(
    inputState: TouchInputState,
    contentDescriptionText: String,
    modifier: Modifier = Modifier,
    size: Dp = 148.dp,
    knobRadius: Dp = 28.dp,
) {
    val density = LocalDensity.current
    val maxRadiusPx = with(density) { ((size / 2) - knobRadius - 6.dp).toPx() }
    val knobRadiusPx = with(density) { knobRadius.toPx() }
    val ringColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
    val baseFill = MaterialTheme.colorScheme.surface.copy(alpha = 0.34f)
    val knobFill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
    val activeAccent = MaterialTheme.colorScheme.tertiary

    var thumbOffset by remember { mutableStateOf(Offset.Zero) }
    var isPressed by remember { mutableStateOf(false) }

    Canvas(
        modifier = modifier
            .size(size)
            .testTag("virtual_joystick")
            .semantics { contentDescription = contentDescriptionText }
            .pointerInput(inputState, maxRadiusPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    val activeId: PointerId = down.id
                    down.consume()
                    val center = Offset(this.size.width / 2f, this.size.height / 2f)
                    isPressed = true

                    fun updateFrom(pos: Offset) {
                        val dx = pos.x - center.x
                        val dy = pos.y - center.y
                        val dist = hypot(dx, dy)
                        val clamped = if (dist > maxRadiusPx && dist > 1e-4f) {
                            Offset(dx / dist * maxRadiusPx, dy / dist * maxRadiusPx)
                        } else {
                            Offset(dx, dy)
                        }
                        thumbOffset = clamped
                        // Screen +Y is down, so negate Y for forward (+1)
                        inputState.setJoystick(
                            x = clamped.x / maxRadiusPx,
                            y = -clamped.y / maxRadiusPx,
                        )
                    }

                    updateFrom(down.position)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == activeId } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        change.consume()
                        updateFrom(change.position)
                    }
                    isPressed = false
                    thumbOffset = Offset.Zero
                    inputState.clearJoystick()
                }
            }
    ) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val outerR = this.size.minDimension / 2f - 4f

        drawCircle(color = baseFill, radius = outerR, center = center)
        drawCircle(
            color = if (isPressed) activeAccent.copy(alpha = 0.65f) else ringColor,
            radius = outerR,
            center = center,
            style = Stroke(width = 2.5.dp.toPx()),
        )
        // Subtle directional tick marks
        val tickR = outerR * 0.72f
        val tickColor = Color.White.copy(alpha = 0.22f)
        drawCircle(tickColor, 3.dp.toPx(), Offset(center.x, center.y - tickR))
        drawCircle(tickColor, 3.dp.toPx(), Offset(center.x, center.y + tickR))
        drawCircle(tickColor, 3.dp.toPx(), Offset(center.x - tickR, center.y))
        drawCircle(tickColor, 3.dp.toPx(), Offset(center.x + tickR, center.y))

        val knobCenter = center + thumbOffset
        drawCircle(
            color = if (isPressed) activeAccent.copy(alpha = 0.90f) else knobFill,
            radius = knobRadiusPx,
            center = knobCenter,
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.24f),
            radius = knobRadiusPx,
            center = knobCenter,
            style = Stroke(width = 2.dp.toPx()),
        )
    }
}
