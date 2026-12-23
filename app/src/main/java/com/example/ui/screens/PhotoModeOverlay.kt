package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.PhotoFilter
import com.example.domain.PhotoModeState
import com.example.engine.input.TouchInputState
import com.example.ui.controls.CameraLookPad
import com.example.ui.theme.PhotoGoldenTint
import com.example.ui.theme.PhotoMonsoonTint

@Composable
fun PhotoModeOverlay(
    state: PhotoModeState,
    onLookDelta: (dx: Float, dy: Float) -> Unit,
    onZoomDelta: (deltaMeters: Float) -> Unit,
    onSelectFilter: (PhotoFilter) -> Unit,
    onToggleGrid: () -> Unit,
    onToggleFreeze: () -> Unit,
    onToggleWatermark: () -> Unit,
    onCapture: (watermarkText: String, onNeedsSafSave: (ByteArray, String) -> Unit) -> Unit,
    onSaveToSafUri: (Uri?, ByteArray) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    inputState: TouchInputState? = null,
) {
    BackHandler(onBack = onClose)
    var pendingSafBytes by remember { mutableStateOf<ByteArray?>(null) }
    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png"),
    ) { uri ->
        val bytes = pendingSafBytes
        pendingSafBytes = null
        if (bytes != null) {
            onSaveToSafUri(uri, bytes)
        }
    }

    val watermarkText = stringResource(R.string.photo_watermark_text)
    val colors = MaterialTheme.colorScheme
    val tintColor = when (state.filter) {
        PhotoFilter.NATURAL -> Color.Transparent
        PhotoFilter.GOLDEN -> PhotoGoldenTint
        PhotoFilter.MONSOON -> PhotoMonsoonTint
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("photo_mode_overlay"),
    ) {
        // Subtle live filter tone preview matching the exported PixelCopy bitmap
        if (tintColor != Color.Transparent) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(tintColor),
            )
        }

        // Optional rule-of-thirds composition grid
        if (state.showGrid) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val lineColor = Color.White.copy(alpha = 0.28f)
                val stroke = 1.dp.toPx()
                val thirdW = size.width / 3f
                val thirdH = size.height / 3f
                drawLine(lineColor, Offset(thirdW, 0f), Offset(thirdW, size.height), strokeWidth = stroke)
                drawLine(lineColor, Offset(thirdW * 2f, 0f), Offset(thirdW * 2f, size.height), strokeWidth = stroke)
                drawLine(lineColor, Offset(0f, thirdH), Offset(size.width, thirdH), strokeWidth = stroke)
                drawLine(lineColor, Offset(0f, thirdH * 2f), Offset(size.width, thirdH * 2f), strokeWidth = stroke)
            }
        }

        // Full-screen drag-to-orbit and pinch-to-zoom layer beneath HUD pills
        if (inputState != null) {
            CameraLookPad(
                inputState = inputState,
                contentDescriptionText = stringResource(R.string.cd_camera_pad),
                onPinchZoomMeters = onZoomDelta,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            if (pan.x != 0f || pan.y != 0f) {
                                onLookDelta(pan.x, pan.y)
                            }
                            if (zoom != 1f && zoom.isFinite() && zoom > 0.05f) {
                                onZoomDelta((1f - zoom) * 5.5f)
                            }
                        }
                    },
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            // Top bar: hint + exit button
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surface.copy(alpha = 0.62f),
                    contentColor = colors.onSurface,
                    border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.45f)),
                ) {
                    Text(
                        text = if (state.isSaving) {
                            stringResource(R.string.photo_saving)
                        } else {
                            stringResource(R.string.photo_drag_hint)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
                Surface(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("photo_close_button"),
                    shape = CircleShape,
                    color = colors.surface.copy(alpha = 0.72f),
                    contentColor = colors.onSurface,
                    border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.55f)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.cd_photo_close),
                            tint = colors.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            // Optional corner watermark preview
            if (state.showWatermark) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(bottom = 84.dp, end = 4.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.background.copy(alpha = 0.54f),
                    contentColor = colors.onBackground,
                    border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.40f)),
                ) {
                    Text(
                        text = watermarkText,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }

            // Bottom floating control pill
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 2.dp),
                shape = RoundedCornerShape(32.dp),
                color = colors.surface.copy(alpha = 0.78f),
                contentColor = colors.onSurface,
                border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.55f)),
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (filter in PhotoFilter.entries) {
                        FilterChip(
                            selected = state.filter == filter,
                            onClick = { onSelectFilter(filter) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("photo_filter_${filter.name.lowercase()}"),
                            label = {
                                Text(
                                    text = stringResource(photoFilterRes(filter)),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.tertiaryContainer,
                                selectedLabelColor = colors.onTertiaryContainer,
                            ),
                        )
                    }

                    IconButton(
                        onClick = onToggleGrid,
                        modifier = Modifier.testTag("photo_grid_button"),
                    ) {
                        Icon(
                            imageVector = if (state.showGrid) Icons.Default.GridOn else Icons.Default.GridOff,
                            contentDescription = stringResource(R.string.cd_photo_grid),
                            tint = if (state.showGrid) colors.tertiary else colors.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    IconButton(
                        onClick = onToggleFreeze,
                        modifier = Modifier.testTag("photo_freeze_button"),
                    ) {
                        Icon(
                            imageVector = if (state.isFrozen) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = stringResource(R.string.cd_photo_freeze),
                            tint = if (state.isFrozen) colors.tertiary else colors.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    IconButton(
                        onClick = onToggleWatermark,
                        modifier = Modifier.testTag("photo_watermark_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.BrandingWatermark,
                            contentDescription = stringResource(R.string.cd_photo_watermark),
                            tint = if (state.showWatermark) colors.tertiary else colors.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    IconButton(
                        onClick = { onZoomDelta(1.5f) },
                        modifier = Modifier.testTag("photo_zoom_out_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = stringResource(R.string.cd_photo_zoom_out),
                            tint = colors.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    IconButton(
                        onClick = { onZoomDelta(-1.5f) },
                        modifier = Modifier.testTag("photo_zoom_in_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.cd_photo_zoom_in),
                            tint = colors.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Surface(
                        onClick = {
                            if (!state.isSaving) {
                                onCapture(watermarkText) { bytes, fileName ->
                                    pendingSafBytes = bytes
                                    runCatching {
                                        safLauncher.launch(fileName)
                                    }.onFailure {
                                        pendingSafBytes = null
                                        onSaveToSafUri(null, bytes)
                                    }
                                }
                            }
                        },
                        enabled = !state.isSaving,
                        modifier = Modifier
                            .size(56.dp)
                            .testTag("photo_shutter_button"),
                        shape = CircleShape,
                        color = colors.tertiary,
                        border = BorderStroke(2.5.dp, Color.White.copy(alpha = 0.85f)),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (state.isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = colors.onTertiary,
                                    strokeWidth = 2.5.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.CameraAlt,
                                    contentDescription = stringResource(R.string.cd_photo_shutter),
                                    tint = colors.onTertiary,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
