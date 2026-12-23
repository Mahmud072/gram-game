package com.example.ui.controls

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * Shared right-docked, translucent gameplay drawer (`<= 48%` screen width) so the open left
 * `>= 52%` displays the live, unpaused 3D village without a dark modal scrim.
 *
 * Pointer taps and drags are absorbed strictly inside the drawer surface so scrolling or tapping
 * panel controls never rotates the camera behind it.
 */
@Composable
fun RightSideGameplayDrawer(
    testTag: String,
    modifier: Modifier = Modifier,
    accentBorder: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(end = 10.dp, top = 8.dp, bottom = 8.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.48f)
                .widthIn(min = 296.dp, max = 396.dp)
                .fillMaxHeight(0.96f)
                .pointerInput(Unit) {
                    detectTapGestures { /* absorb stray taps inside drawer */ }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ -> change.consume() }
                }
                .testTag(testTag),
            shape = RoundedCornerShape(22.dp),
            color = colors.surfaceContainerHigh.copy(alpha = 0.82f),
            contentColor = colors.onSurface,
            border = BorderStroke(
                1.dp,
                if (accentBorder) colors.tertiary.copy(alpha = 0.58f) else colors.outline.copy(alpha = 0.65f),
            ),
            shadowElevation = 12.dp,
            content = content,
        )
    }
}
