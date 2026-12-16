package com.example.ui.controls

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.engine.input.TouchInputState

/**
 * Invisible drag area covering the right side of the landscape screen for smooth camera rotation.
 * Placed underneath the action buttons so button taps consume first without rotating the camera.
 */
@Composable
fun CameraLookPad(
    inputState: TouchInputState,
    contentDescriptionText: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .testTag("camera_look_pad")
            .semantics { contentDescription = contentDescriptionText }
            .pointerInput(inputState) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    val activeId = down.id
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == activeId } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        val delta = change.positionChange()
                        if (delta.x != 0f || delta.y != 0f) {
                            inputState.addLookDelta(delta.x, delta.y)
                        }
                        change.consume()
                    }
                }
            }
    )
}
