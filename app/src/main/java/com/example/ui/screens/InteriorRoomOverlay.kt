package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Chair
import androidx.compose.material.icons.filled.DoorFront
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.DoorState
import com.example.domain.InteriorRoomEngine
import com.example.domain.InteriorRoomState
import com.example.domain.RoomId
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Rich, 3D-perspective enterable interior scene for Zomidar Bari (bedroom with carved bed,
 * animated Zzz floating sleep visual & hinged door) and the clay Kitchen (flickering chula,
 * rising steam & cooking station).
 */
@Composable
fun InteriorRoomOverlay(
    roomState: InteriorRoomState,
    isNight: Boolean,
    isRaining: Boolean,
    placedFurnitureCount: Int,
    onToggleDoor: () -> Unit,
    onExitRoom: () -> Unit,
    onSleepOnBed: () -> Unit,
    onWakeUpFromBed: () -> Unit,
    onOpenCooking: () -> Unit,
    onOpenHomeDecor: () -> Unit,
    modifier: Modifier = Modifier,
    inputState: com.example.engine.input.TouchInputState? = null,
    onPanZoomRoom: (dxNorm: Float, dyNorm: Float, zoomFactor: Float) -> Unit = { _, _, _ -> },
) {
    if (roomState.currentRoom == RoomId.OUTSIDE) return
    val isKitchen = roomState.currentRoom == RoomId.KITCHEN
    val doorOpen = roomState.doorStateFor(roomState.currentRoom) == DoorState.OPEN
    val doorSwing by animateFloatAsState(
        targetValue = if (doorOpen) 1f else 0f,
        animationSpec = tween(durationMillis = 420),
        label = "door_swing",
    )
    val inf = rememberInfiniteTransition(label = "interior_anim")
    val zzzPhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "zzz_phase",
    )
    val flamePhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "flame_phase",
    )

    BackHandler(enabled = true) {
        if (roomState.isSleepingOnBed) onWakeUpFromBed() else onExitRoom()
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF1A120B))
            .testTag(if (isKitchen) "interior_kitchen_overlay" else "interior_main_house_overlay"),
    ) {
        val roomW = constraints.maxWidth.toFloat()
        val roomH = constraints.maxHeight.toFloat()
        val animZoom by animateFloatAsState(
            targetValue = if (roomState.isSleepingOnBed) 1.0f else roomState.zoom.coerceIn(1f, 1.45f),
            animationSpec = spring(stiffness = 220f),
            label = "room_zoom",
        )
        val animPanX by animateFloatAsState(
            targetValue = if (roomState.isSleepingOnBed) 0f else roomState.panX.coerceIn(-1f, 1f),
            animationSpec = spring(stiffness = 220f),
            label = "room_pan_x",
        )
        val animPanY by animateFloatAsState(
            targetValue = if (roomState.isSleepingOnBed) 0f else roomState.panY.coerceIn(-1f, 1f),
            animationSpec = spring(stiffness = 220f),
            label = "room_pan_y",
        )
        // Gentle 6% overscan at rest guarantees zero black borders while panning in 3D rooms
        val renderScale = animZoom * 1.08f
        val maxShiftX = (roomW * (renderScale - 1f) * 0.44f).coerceAtLeast(0f)
        val maxShiftY = (roomH * (renderScale - 1f) * 0.44f).coerceAtLeast(0f)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = renderScale
                    scaleY = renderScale
                    translationX = animPanX * maxShiftX
                    translationY = animPanY * maxShiftY
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (isKitchen) {
                    drawKitchenInterior(doorSwing, flamePhase, isNight, isRaining)
                } else {
                    drawZomidarBedroomInterior(
                        doorSwing = doorSwing,
                        flamePhase = flamePhase,
                        isNight = isNight,
                        isRaining = isRaining,
                        isSleeping = roomState.isSleepingOnBed,
                        placedFurnitureCount = placedFurnitureCount,
                    )
                }
            }
        }

        // Full-screen drag-to-pan & pinch-to-zoom layer beneath room controls
        if (inputState != null && !roomState.isSleepingOnBed) {
            com.example.ui.controls.CameraLookPad(
                inputState = inputState,
                contentDescriptionText = stringResource(R.string.cd_camera_pad),
                enabled = !roomState.isSleepingOnBed,
                onLookDeltaDp = { dxDp, dyDp ->
                    val ySign = if (inputState.invertCameraY) -1f else 1f
                    onPanZoomRoom(dxDp * 0.0045f * inputState.sensitivity, dyDp * 0.0045f * inputState.sensitivity * ySign, 1f)
                },
                onPinchZoomMeters = { deltaMeters ->
                    val factor = (1f - deltaMeters * 0.14f).coerceIn(0.85f, 1.18f)
                    onPanZoomRoom(0f, 0f, factor)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Animated rising Zzz glyphs directly above the carved wooden bed while sleeping
        if (!isKitchen && roomState.isSleepingOnBed) {
            val glyphs = InteriorRoomEngine.zzzGlyphs(zzzPhase)
            glyphs.forEach { g ->
                val xPx = (roomW * (0.28f + g.offsetX)).roundToInt()
                val yPx = (roomH * (0.50f - g.offsetY * 0.25f)).roundToInt()
                Text(
                    text = g.label,
                    color = Color(0xFFFFE082).copy(alpha = g.alpha),
                    fontSize = (22f * g.scale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .offset { IntOffset(xPx, yPx) }
                        .testTag("sleep_zzz_glyph"),
                )
            }
            // Gentle restful night vignette while asleep
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color(0x880B1024)),
                        )
                    )
            )
        }

        // Top minimal room title + door status chip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (isKitchen) Icons.Default.LocalFireDepartment else Icons.Default.MeetingRoom,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(
                            if (isKitchen) R.string.room_kitchen_title else R.string.room_main_house_title
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            ) {
                Text(
                    text = stringResource(
                        if (doorOpen) R.string.room_door_state_open else R.string.room_door_state_closed
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (doorOpen) Color(0xFF9BE7A8) else Color(0xFFFFCA8A),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        // Bottom contextual room controls
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!isKitchen && roomState.isSleepingOnBed) {
                Button(
                    onClick = onWakeUpFromBed,
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("room_wake_up_button"),
                    shape = RoundedCornerShape(25.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary,
                    ),
                ) {
                    Icon(Icons.Default.WbSunny, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.room_action_wake_up), fontWeight = FontWeight.Bold)
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = onToggleDoor,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("room_toggle_door_button"),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Default.DoorFront, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = stringResource(
                                    if (doorOpen) R.string.room_action_close_door else R.string.room_action_open_door
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    if (isKitchen) {
                        Button(
                            onClick = onOpenCooking,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("room_cook_button"),
                            shape = RoundedCornerShape(24.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary,
                            ),
                        ) {
                            Icon(Icons.Default.LocalFireDepartment, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.room_action_cook_stove), fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = onSleepOnBed,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("room_sleep_bed_button"),
                            shape = RoundedCornerShape(24.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary,
                            ),
                        ) {
                            Icon(Icons.Default.Bedtime, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.room_action_sleep_bed), fontWeight = FontWeight.Bold)
                        }

                        Surface(
                            onClick = onOpenHomeDecor,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("room_decor_button"),
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Default.Chair, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(stringResource(R.string.room_action_decorate), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                    Surface(
                        onClick = onExitRoom,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("room_exit_button"),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(stringResource(R.string.room_action_exit), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawZomidarBedroomInterior(
    doorSwing: Float,
    flamePhase: Float,
    isNight: Boolean,
    isRaining: Boolean,
    isSleeping: Boolean,
    placedFurnitureCount: Int,
) {
    val w = size.width
    val h = size.height
    val wallBottom = h * 0.66f

    // Warm cream plaster back wall + subtle ceiling beam perspective
    drawRect(
        brush = Brush.verticalGradient(
            colors = if (isNight || isSleeping) {
                listOf(Color(0xFF28222B), Color(0xFF3E312B))
            } else {
                listOf(Color(0xFFE7D3B5), Color(0xFFD1B38A))
            }
        ),
        size = Size(w, wallBottom),
    )
    // Ceiling timber rafters
    drawRect(color = Color(0xFF4A2E1B), size = Size(w, h * 0.08f))
    for (i in 1..4) {
        val bx = w * (i / 5f)
        drawLine(Color(0xFF3B2416), Offset(bx, 0f), Offset(bx, h * 0.08f), strokeWidth = 10f)
    }

    // Teak plank floor with perspective lines
    drawRect(
        brush = Brush.verticalGradient(
            colors = if (isNight || isSleeping) {
                listOf(Color(0xFF342216), Color(0xFF24160E))
            } else {
                listOf(Color(0xFF8B5E3C), Color(0xFF5D3A22))
            }
        ),
        topLeft = Offset(0f, wallBottom),
        size = Size(w, h - wallBottom),
    )
    for (i in 0..8) {
        val topX = w * (i / 8f)
        val botX = w * 0.5f + (topX - w * 0.5f) * 1.6f
        drawLine(Color(0x33000000), Offset(topX, wallBottom), Offset(botX, h), strokeWidth = 2f)
    }

    // Woven Bangladeshi Nakshi carpet
    val carpet = Path().apply {
        moveTo(w * 0.25f, h * 0.72f)
        lineTo(w * 0.75f, h * 0.72f)
        lineTo(w * 0.84f, h * 0.90f)
        lineTo(w * 0.16f, h * 0.90f)
        close()
    }
    drawPath(carpet, color = if (isNight || isSleeping) Color(0xFF5A2524) else Color(0xFF9E3430))
    drawPath(carpet, color = Color(0xFFD9A641), style = Stroke(width = 4f))

    // Window showing live sky / night moon / rain
    val winL = w * 0.44f
    val winT = h * 0.19f
    val winW = w * 0.18f
    val winH = h * 0.27f
    drawRoundRect(Color(0xFF4A2E1B), Offset(winL - 8f, winT - 8f), Size(winW + 16f, winH + 16f), CornerRadius(10f, 10f))
    drawRect(
        brush = Brush.verticalGradient(
            if (isNight || isSleeping) listOf(Color(0xFF101B3C), Color(0xFF1E325C))
            else listOf(Color(0xFF6EC6F2), Color(0xFFE8F6FF))
        ),
        topLeft = Offset(winL, winT),
        size = Size(winW, winH),
    )
    if (isNight || isSleeping) {
        drawCircle(Color(0xFFFFF1A8), radius = 16f, center = Offset(winL + winW * 0.72f, winT + winH * 0.28f))
    } else {
        drawCircle(Color(0xFFFFE066), radius = 18f, center = Offset(winL + winW * 0.30f, winT + winH * 0.28f))
    }
    if (isRaining) {
        for (i in 0..5) {
            val rx = winL + winW * (0.12f + i * 0.15f)
            val ry = winT + ((flamePhase + i * 0.2f) % 1f) * winH
            drawLine(Color(0x99CFEFFF), Offset(rx, ry), Offset(rx - 6f, (ry + 18f).coerceAtMost(winT + winH)), strokeWidth = 2f)
        }
    }
    drawLine(Color(0xFF4A2E1B), Offset(winL + winW / 2f, winT), Offset(winL + winW / 2f, winT + winH), strokeWidth = 5f)
    drawLine(Color(0xFF4A2E1B), Offset(winL, winT + winH / 2f), Offset(winL + winW, winT + winH / 2f), strokeWidth = 5f)

    // Hinged Wooden Door on right side
    val doorL = w * 0.76f
    val doorT = h * 0.22f
    val doorW = w * 0.14f
    val doorH = wallBottom - doorT
    drawRect(Color(0xFF3A2112), Offset(doorL - 8f, doorT - 8f), Size(doorW + 16f, doorH + 8f))
    // Courtyard glimpse behind door when opened
    drawRect(
        color = if (isNight) Color(0xFF1A2540) else Color(0xFFA9DF9F),
        topLeft = Offset(doorL, doorT),
        size = Size(doorW, doorH),
    )
    // Swinging door leaf
    val leafW = (doorW * (1f - doorSwing * 0.80f)).coerceAtLeast(10f)
    drawRect(Color(0xFF6B3E22), Offset(doorL, doorT), Size(leafW, doorH))
    drawCircle(Color(0xFFE0B45A), radius = 5f, center = Offset(doorL + leafW * 0.80f, doorT + doorH * 0.52f))

    // Teak wardrobe / Almira (grows richer with placed decor)
    val almL = w * 0.63f
    val almT = h * 0.34f
    drawRoundRect(Color(0xFF5A341C), Offset(almL, almT), Size(w * 0.09f, wallBottom - almT + 14f), CornerRadius(6f, 6f))
    drawLine(Color(0xFF331B0C), Offset(almL + w * 0.045f, almT + 8f), Offset(almL + w * 0.045f, wallBottom + 6f), strokeWidth = 3f)
    if (placedFurnitureCount > 0) {
        // Framed wall brass clock above bed
        val cx = w * 0.27f
        val cy = h * 0.28f
        drawCircle(Color(0xFFD6A442), radius = 18f, center = Offset(cx, cy))
        drawCircle(Color(0xFFFFF5DD), radius = 13f, center = Offset(cx, cy))
    }

    // Hanging brass lamp & warm radial light pool
    val lampX = w * 0.52f
    val lampY = h * 0.16f
    val glowPulse = 0.90f + 0.10f * sin((flamePhase * 2f * PI).toFloat())
    drawLine(Color(0xFF2B1B10), Offset(lampX, 0f), Offset(lampX, lampY), strokeWidth = 4f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x77FFE082).copy(alpha = 0.45f * glowPulse), Color.Transparent),
            center = Offset(lampX, lampY + 12f),
            radius = w * (if (isSleeping) 0.14f else 0.26f),
        ),
        center = Offset(lampX, lampY + 12f),
        radius = w * (if (isSleeping) 0.14f else 0.26f),
    )
    drawCircle(Color(0xFFFFD56B), radius = 12f, center = Offset(lampX, lampY + 6f))

    // Carved Wooden Bed (খাট) on left side
    val bedL = w * 0.10f
    val bedT = h * 0.53f
    val bedW = w * 0.28f
    val bedH = h * 0.23f
    // Headboard & bedposts
    drawRoundRect(Color(0xFF4A2A15), Offset(bedL, bedT - 34f), Size(bedW * 0.34f, bedH + 34f), CornerRadius(8f, 8f))
    drawRoundRect(Color(0xFF5D361C), Offset(bedL, bedT + 14f), Size(bedW, bedH - 8f), CornerRadius(10f, 10f))
    // Crisp white sheet & pillow
    drawRoundRect(Color(0xFFF6EFE2), Offset(bedL + 12f, bedT + 6f), Size(bedW - 24f, bedH * 0.58f), CornerRadius(12f, 12f))
    drawRoundRect(Color(0xFFFFFAF0), Offset(bedL + 22f, bedT - 4f), Size(bedW * 0.26f, bedH * 0.30f), CornerRadius(10f, 10f))
    // Red-gold Bangladeshi Kantha quilt
    drawRoundRect(
        color = if (isSleeping) Color(0xFF8C2D2D) else Color(0xFFB83E3A),
        topLeft = Offset(bedL + bedW * 0.30f, bedT + 8f),
        size = Size(bedW * 0.66f, bedH * 0.54f),
        cornerRadius = CornerRadius(10f, 10f),
    )
    // Peaceful sleeping head resting on pillow with gentle breathing rise when sleeping
    if (isSleeping) {
        val breathe = sin((flamePhase * 2f * PI).toFloat()) * 2.5f
        drawCircle(Color(0xFFC98C62), radius = 16f, center = Offset(bedL + bedW * 0.20f, bedT + 8f + breathe))
        drawArc(
            color = Color(0xFF2B1B10),
            startAngle = 195f,
            sweepAngle = 150f,
            useCenter = true,
            topLeft = Offset(bedL + bedW * 0.20f - 16f, bedT - 8f + breathe),
            size = Size(32f, 24f),
        )
    }
}

private fun DrawScope.drawKitchenInterior(
    doorSwing: Float,
    flamePhase: Float,
    isNight: Boolean,
    isRaining: Boolean,
) {
    val w = size.width
    val h = size.height
    val wallBottom = h * 0.68f

    // Warm clay walls (মাটির দেয়াল)
    drawRect(
        brush = Brush.verticalGradient(
            if (isNight) listOf(Color(0xFF3A291E), Color(0xFF291B12))
            else listOf(Color(0xFFC99E72), Color(0xFF9B6F47))
        ),
        size = Size(w, wallBottom),
    )
    // Bamboo roof beams
    drawRect(Color(0xFF4F341D), size = Size(w, h * 0.09f))
    // Earthen floor
    drawRect(
        brush = Brush.verticalGradient(
            if (isNight) listOf(Color(0xFF302016), Color(0xFF1F140E))
            else listOf(Color(0xFF7B5639), Color(0xFF563922))
        ),
        topLeft = Offset(0f, wallBottom),
        size = Size(w, h - wallBottom),
    )

    // Spice shelf & jars
    drawRect(Color(0xFF5A371E), Offset(w * 0.42f, h * 0.26f), Size(w * 0.22f, 12f))
    listOf(Color(0xFFD99B26), Color(0xFFB53B2F), Color(0xFF4D8A43), Color(0xFFE7D3B5)).forEachIndexed { i, c ->
        drawRoundRect(c, Offset(w * (0.44f + i * 0.048f), h * 0.20f), Size(20f, 26f), CornerRadius(5f, 5f))
    }

    // Window slit with rain indicator
    drawRect(Color(0xFF4A2E1B), Offset(w * 0.14f, h * 0.21f), Size(w * 0.14f, h * 0.20f))
    drawRect(if (isNight) Color(0xFF152038) else Color(0xFF78C9F2), Offset(w * 0.148f, h * 0.22f), Size(w * 0.124f, h * 0.18f))
    if (isRaining) {
        drawLine(Color(0xAAD9F4FF), Offset(w * 0.20f, h * 0.25f), Offset(w * 0.19f, h * 0.36f), strokeWidth = 2f)
    }

    // Hinged Wooden Exit Door (right)
    val doorL = w * 0.76f
    val doorT = h * 0.22f
    val doorW = w * 0.14f
    val doorH = wallBottom - doorT
    drawRect(Color(0xFF3A2112), Offset(doorL - 8f, doorT - 8f), Size(doorW + 16f, doorH + 8f))
    drawRect(if (isNight) Color(0xFF1A2540) else Color(0xFFA9DF9F), Offset(doorL, doorT), Size(doorW, doorH))
    val leafW = (doorW * (1f - doorSwing * 0.80f)).coerceAtLeast(10f)
    drawRect(Color(0xFF6B3E22), Offset(doorL, doorT), Size(leafW, doorH))
    drawCircle(Color(0xFFE0B45A), radius = 5f, center = Offset(doorL + leafW * 0.80f, doorT + doorH * 0.52f))

    // Traditional clay stove (মাটির চুলা) with flickering fire & rising steam
    val stoveX = w * 0.36f
    val stoveY = h * 0.62f
    val flicker = 0.85f + 0.15f * sin((flamePhase * 4f * PI).toFloat())
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x99FF942E).copy(alpha = 0.55f * flicker), Color.Transparent),
            center = Offset(stoveX + w * 0.08f, stoveY + 18f),
            radius = w * 0.20f,
        ),
        center = Offset(stoveX + w * 0.08f, stoveY + 18f),
        radius = w * 0.20f,
    )
    drawRoundRect(Color(0xFF8C6244), Offset(stoveX, stoveY), Size(w * 0.16f, h * 0.15f), CornerRadius(14f, 14f))
    drawOval(Color(0xFFFF8C2B), Offset(stoveX + w * 0.055f, stoveY + h * 0.07f), Size(w * 0.05f, h * 0.05f))
    drawOval(Color(0xFFFFE066), Offset(stoveX + w * 0.068f, stoveY + h * 0.085f), Size(w * 0.025f, h * 0.03f))
    // Clay cooking pot (হাঁড়ি)
    drawOval(Color(0xFF6E3B25), Offset(stoveX + w * 0.035f, stoveY - h * 0.06f), Size(w * 0.09f, h * 0.09f))
    // Animated rising steam wisps
    for (i in 0..2) {
        val sp = ((flamePhase + i * 0.33f) % 1f)
        val sx = stoveX + w * 0.08f + sin((sp * 2f * PI).toFloat()) * 14f
        val sy = stoveY - h * 0.08f - sp * h * 0.22f
        drawCircle(Color.White.copy(alpha = (1f - sp) * 0.36f), radius = 12f + sp * 18f, center = Offset(sx, sy))
    }

    // Clay water pitcher (কলসি)
    drawOval(Color(0xFF9E4B2F), Offset(w * 0.15f, h * 0.64f), Size(w * 0.07f, h * 0.11f))
}
