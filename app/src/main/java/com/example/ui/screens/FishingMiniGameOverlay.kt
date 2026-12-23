package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Phishing
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AppLanguage
import com.example.domain.FishingMiniGameEngine
import com.example.domain.FishingMiniGamePhase
import com.example.domain.FishingMiniGameState
import com.example.domain.formatNumberLocalized
import com.example.ui.theme.WaterAqua
import kotlin.math.ceil
import kotlin.random.Random

@Composable
fun FishingMiniGameOverlay(
    initialState: FishingMiniGameState,
    language: AppLanguage,
    onFinished: (caught: Boolean, isPerfect: Boolean) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onCancel)
    val isBengali = language == AppLanguage.BENGALI
    var simState by remember(initialState) { mutableStateOf(initialState) }
    var isReeling by remember { mutableStateOf(false) }
    val latestOnFinished by rememberUpdatedState(onFinished)

    LaunchedEffect(initialState) {
        val rng = Random(System.nanoTime())
        var lastNanos = 0L
        var current = initialState
        var reported = false
        while (!reported && current.phase == FishingMiniGamePhase.ACTIVE) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) * 1e-9).toFloat().coerceIn(0f, 0.06f)
                    current = FishingMiniGameEngine.step(
                        state = current,
                        dtSec = dt,
                        isReeling = isReeling,
                        targetRoll0To1 = rng.nextFloat(),
                    )
                    simState = current
                    if (current.phase != FishingMiniGamePhase.ACTIVE && !reported) {
                        reported = true
                        latestOnFinished(
                            current.phase == FishingMiniGamePhase.CAUGHT,
                            current.isPerfect,
                        )
                    }
                }
                lastNanos = now
            }
        }
    }

    val colors = MaterialTheme.colorScheme
    val pct = (simState.progress * 100f).toInt().coerceIn(0, 100)
    val secLeft = ceil(simState.remainingSec.toDouble()).toInt().coerceAtLeast(0)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background.copy(alpha = 0.42f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag("fishing_minigame_overlay"),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 380.dp, max = 640.dp)
                .fillMaxWidth(0.88f),
            shape = RoundedCornerShape(22.dp),
            color = colors.surfaceContainerHigh.copy(alpha = 0.94f),
            contentColor = colors.onSurface,
            border = BorderStroke(
                1.5.dp,
                if (simState.isOverlapping) colors.tertiary else WaterAqua.copy(alpha = 0.75f),
            ),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Phishing,
                        contentDescription = null,
                        tint = WaterAqua,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.fishing_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.onSurface,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.fishing_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceVariant,
                    ) {
                        Text(
                            text = stringResource(
                                R.string.fishing_timer_format,
                                formatNumberLocalized(secLeft, isBengali),
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (secLeft <= 3) colors.error else colors.tertiary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                    IconButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("fishing_cancel_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.action_cancel),
                            tint = colors.onSurfaceVariant,
                        )
                    }
                }

                // Horizontal pond track with sliding bamboo capture zone & fish silhouette
                val trackBg = colors.surfaceContainerLowest
                val trackBorder = WaterAqua.copy(alpha = 0.7f)
                val zoneColor = if (simState.isOverlapping) colors.primary else colors.primary.copy(alpha = 0.55f)
                val zoneBorder = if (simState.isOverlapping) colors.tertiary else colors.onPrimaryContainer
                val fishColor = if (simState.isOverlapping) colors.tertiary else colors.onSurface

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp)),
                ) {
                    val corner = CornerRadius(16.dp.toPx(), 16.dp.toPx())
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(trackBg, WaterAqua.copy(alpha = 0.24f), trackBg),
                        ),
                        cornerRadius = corner,
                    )
                    drawRoundRect(
                        color = trackBorder,
                        cornerRadius = corner,
                        style = Stroke(width = 2.dp.toPx()),
                    )

                    val zoneLeft = ((simState.zonePos - simState.zoneHalfWidth).coerceIn(0f, 1f)) * size.width
                    val zoneWidth = (simState.zoneHalfWidth * 2f * size.width).coerceAtLeast(16f)
                    val padY = 5.dp.toPx()
                    drawRoundRect(
                        color = zoneColor,
                        topLeft = Offset(zoneLeft, padY),
                        size = Size(zoneWidth, size.height - padY * 2f),
                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                    )
                    drawRoundRect(
                        color = zoneBorder,
                        topLeft = Offset(zoneLeft, padY),
                        size = Size(zoneWidth, size.height - padY * 2f),
                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                        style = Stroke(width = 2.dp.toPx()),
                    )

                    val fishCx = simState.fishPos.coerceIn(0.05f, 0.95f) * size.width
                    val fishCy = size.height * 0.5f
                    val facingRight = simState.fishVel >= -0.02f
                    val dir = if (facingRight) 1f else -1f
                    val bodyRx = 14.dp.toPx()
                    val bodyRy = 8.dp.toPx()
                    drawOval(
                        color = fishColor,
                        topLeft = Offset(fishCx - bodyRx, fishCy - bodyRy),
                        size = Size(bodyRx * 2f, bodyRy * 2f),
                    )
                    val tail = Path().apply {
                        moveTo(fishCx - dir * bodyRx * 0.85f, fishCy)
                        lineTo(fishCx - dir * (bodyRx + 9.dp.toPx()), fishCy - 7.dp.toPx())
                        lineTo(fishCx - dir * (bodyRx + 9.dp.toPx()), fishCy + 7.dp.toPx())
                        close()
                    }
                    drawPath(path = tail, color = fishColor)
                    drawCircle(
                        color = trackBg,
                        radius = 2.2.dp.toPx(),
                        center = Offset(fishCx + dir * bodyRx * 0.45f, fishCy - 1.5.dp.toPx()),
                    )
                }

                // Catch progress meter
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(
                                if (simState.isOverlapping) R.string.fishing_on_hook else R.string.fishing_keep_steady,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (simState.isOverlapping) colors.tertiary else colors.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(
                                R.string.fishing_progress_format,
                                formatNumberLocalized(pct, isBengali),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurface,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { simState.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp)),
                        color = if (simState.isOverlapping) colors.tertiary else WaterAqua,
                        trackColor = colors.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                    )
                }

                // Hold-to-reel tactile pad
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    isReeling = true
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        isReeling = false
                                    }
                                },
                            )
                        }
                        .testTag("fishing_reel_button"),
                    shape = RoundedCornerShape(16.dp),
                    color = if (isReeling) colors.tertiary else colors.primary,
                    border = BorderStroke(
                        1.5.dp,
                        if (isReeling) colors.onSurface.copy(alpha = 0.55f) else colors.tertiary.copy(alpha = 0.7f),
                    ),
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Phishing,
                            contentDescription = null,
                            tint = if (isReeling) colors.onTertiary else colors.onPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                if (isReeling) R.string.fishing_reeling_active else R.string.fishing_hold_to_reel,
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isReeling) colors.onTertiary else colors.onPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}
