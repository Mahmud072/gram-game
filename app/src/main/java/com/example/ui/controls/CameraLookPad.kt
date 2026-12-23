package com.example.ui.controls

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.engine.input.TouchInputState
import kotlin.math.hypot

/**
 * Pure gesture math helper for testing and zero-allocation runtime pinch-zoom calculation.
 * Returns delta in meters: positive = zoom out (pinch in), negative = zoom in (spread out).
 */
fun computePinchZoomDeltaMeters(
    previousSpanPx: Float,
    currentSpanPx: Float,
    density: Float,
    metersPerDp: Float = 0.026f,
): Float {
    if (!previousSpanPx.isFinite() || !currentSpanPx.isFinite() || previousSpanPx < 4f || currentSpanPx < 4f) {
        return 0f
    }
    val safeDensity = if (density.isFinite() && density > 0.25f) density else 1f
    val deltaDp = (previousSpanPx - currentSpanPx) / safeDensity
    return (deltaDp * metersPerDp).coerceIn(-2.5f, 2.5f)
}

/**
 * Unified 100% full-screen multi-touch camera gesture layer.
 *
 * Placed underneath interactive HUD controls (joystick, buttons, pills, menus) so controls always
 * win pointer consumption first. Any unconsumed touch anywhere on the viewport—left, center, or
 * right—smoothly rotates the camera, while two unconsumed fingers perform smooth pinch-to-zoom.
 *
 * Tracks pointer IDs independently so simultaneous left-thumb joystick movement and free-screen
 * camera orbit/pinch work seamlessly without stealing input.
 */
@Composable
fun CameraLookPad(
    inputState: TouchInputState,
    contentDescriptionText: String,
    modifier: Modifier = Modifier,
    onInteractionStart: () -> Unit = {},
    onDragStart: () -> Unit = {},
    onTapEmpty: () -> Unit = {},
    onPinchZoomMeters: (Float) -> Unit = {},
    onLookDeltaDp: ((dxDp: Float, dyDp: Float) -> Unit)? = null,
    enabled: Boolean = true,
) {
    val density = LocalDensity.current.density
    val currentOnInteractionStart by rememberUpdatedState(onInteractionStart)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnTapEmpty by rememberUpdatedState(onTapEmpty)
    val currentOnPinchZoomMeters by rememberUpdatedState(onPinchZoomMeters)
    val currentOnLookDeltaDp by rememberUpdatedState(onLookDeltaDp)

    Box(
        modifier = modifier
            .testTag("camera_look_pad")
            .semantics { contentDescription = contentDescriptionText }
            .pointerInput(inputState, density, enabled) {
                if (!enabled) return@pointerInput
                val touchSlop = viewConfiguration.touchSlop
                // Active unconsumed pointers owned by this camera layer
                val downPositions = HashMap<PointerId, Offset>(4)
                val lastPositions = HashMap<PointerId, Offset>(4)
                val draggedIds = HashSet<PointerId>(4)
                var prevPinchSpan = 0f
                var pinchActive = false

                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val changes: List<PointerInputChange> = event.changes

                        // Register any newly pressed unconsumed pointers
                        for (change in changes) {
                            if (change.pressed && !change.previousPressed && !change.isConsumed) {
                                if (!downPositions.containsKey(change.id)) {
                                    downPositions[change.id] = change.position
                                    lastPositions[change.id] = change.position
                                    currentOnInteractionStart()
                                }
                            }
                        }

                        // Collect currently pressed pointers owned by this layer
                        val activeChanges = changes.filter { it.id in downPositions && it.pressed }

                        if (activeChanges.size >= 2) {
                            val p0 = activeChanges[0]
                            val p1 = activeChanges[1]
                            val span = hypot(p1.position.x - p0.position.x, p1.position.y - p0.position.y)
                            val centroidDelta = (p0.positionChange() + p1.positionChange()) * 0.5f

                            if (!pinchActive) {
                                pinchActive = true
                                prevPinchSpan = span
                                draggedIds.add(p0.id)
                                draggedIds.add(p1.id)
                                currentOnDragStart()
                            } else {
                                val zoomDelta = computePinchZoomDeltaMeters(prevPinchSpan, span, density)
                                prevPinchSpan = span
                                if (zoomDelta != 0f) {
                                    inputState.addPinchZoomDelta(zoomDelta)
                                    currentOnPinchZoomMeters(zoomDelta)
                                }
                                if (centroidDelta.x != 0f || centroidDelta.y != 0f) {
                                    val custom = currentOnLookDeltaDp
                                    if (custom != null) {
                                        val safeD = if (density > 0.25f) density else 1f
                                        custom(centroidDelta.x / safeD, centroidDelta.y / safeD)
                                    } else {
                                        inputState.addLookDelta(centroidDelta.x, centroidDelta.y, density)
                                    }
                                }
                            }
                            lastPositions[p0.id] = p0.position
                            lastPositions[p1.id] = p1.position
                            p0.consume()
                            p1.consume()
                        } else if (activeChanges.size == 1) {
                            pinchActive = false
                            prevPinchSpan = 0f
                            val c = activeChanges[0]
                            val origin = downPositions[c.id] ?: c.position
                            val delta = c.positionChange()
                            val movedFromOrigin = hypot(c.position.x - origin.x, c.position.y - origin.y)

                            val wasDragged = c.id in draggedIds
                            if (!wasDragged && movedFromOrigin >= touchSlop) {
                                draggedIds.add(c.id)
                                currentOnDragStart()
                            }

                            if (wasDragged || c.id in draggedIds) {
                                if (delta.x != 0f || delta.y != 0f) {
                                    val custom = currentOnLookDeltaDp
                                    if (custom != null) {
                                        val safeD = if (density > 0.25f) density else 1f
                                        custom(delta.x / safeD, delta.y / safeD)
                                    } else {
                                        inputState.addLookDelta(delta.x, delta.y, density)
                                    }
                                }
                                c.consume()
                            }
                            lastPositions[c.id] = c.position
                        } else {
                            pinchActive = false
                            prevPinchSpan = 0f
                        }

                        // Handle lifts / cancels for owned pointers
                        for (change in changes) {
                            if (!change.pressed && change.id in downPositions) {
                                val wasDragged = change.id in draggedIds
                                downPositions.remove(change.id)
                                lastPositions.remove(change.id)
                                draggedIds.remove(change.id)
                                if (!wasDragged) {
                                    currentOnTapEmpty()
                                } else {
                                    change.consume()
                                }
                            }
                        }

                        if (downPositions.isEmpty()) {
                            pinchActive = false
                            prevPinchSpan = 0f
                        }
                    }
                }
            }
    )
}
