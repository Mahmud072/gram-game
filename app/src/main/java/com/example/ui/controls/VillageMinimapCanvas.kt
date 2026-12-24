package com.example.ui.controls

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.Cabin
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.filled.Egg
import androidx.compose.material.icons.filled.Factory
import androidx.compose.material.icons.filled.Festival
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mosque
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Phishing
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.Water
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AnimalEntity
import com.example.data.db.AnimalType
import com.example.data.db.BuildingEntity
import com.example.data.db.ConstructionStatus
import com.example.data.db.CropPlotEntity
import com.example.domain.AnimalZones
import com.example.domain.BuildingIds
import com.example.domain.MinimapNpcDot
import com.example.domain.MinimapProjection
import com.example.domain.ResolvedWaypoint
import com.example.domain.WaypointCategory
import com.example.domain.WaypointIds
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import com.example.ui.theme.WaterAqua

private data class MapBuildingFootprint(
    val cx: Float,
    val cz: Float,
    val widthX: Float,
    val depthZ: Float,
    val isAccent: Boolean = false,
    val isHero: Boolean = false,
    val isMosque: Boolean = false,
    val isCircle: Boolean = false,
)

private val STATIC_MAP_BUILDINGS = listOf(
    MapBuildingFootprint(VillageLayout.MAIN_HOUSE_X, VillageLayout.MAIN_HOUSE_Z, 8.6f, 6.0f, isHero = true),
    MapBuildingFootprint(-10.8f, 24.5f, 3.8f, 2.9f),
    MapBuildingFootprint(-20.2f, 26.5f, 6.6f, 4.8f),
    MapBuildingFootprint(14.5f, 30.2f, 6.6f, 4.8f),
    MapBuildingFootprint(24.5f, -31.8f, 7.8f, 5.6f, isAccent = true),
    MapBuildingFootprint(8.2f, -30.2f, 4.5f, 3.0f, isAccent = true),
    MapBuildingFootprint(15.2f, -30.2f, 5.5f, 3.4f, isAccent = true),
    MapBuildingFootprint(-0.5f, -34.8f, 10.4f, 8.8f, isHero = true, isMosque = true),
    MapBuildingFootprint(-17.8f, -32.2f, 14.0f, 6.0f, isAccent = true),
    MapBuildingFootprint(VillageLayout.FUEL_PUMP_X, VillageLayout.FUEL_PUMP_Z, 10.8f, 8.8f, isAccent = true),
    MapBuildingFootprint(VillageLayout.MELA_PLAZA_X, VillageLayout.MELA_PLAZA_Z, 16.4f, 16.4f, isHero = true, isCircle = true),
    MapBuildingFootprint(VillageLayout.RIVER_VIEWPOINT_X, VillageLayout.RIVER_VIEWPOINT_Z, 7.2f, 4.4f),
)

private val READY_MARKER_COORDS = mapOf(
    WaypointIds.FARMLAND to (-13.9f to 1.7f),
    WaypointIds.POND to (7.2f to 8.8f),
    WaypointIds.CHICKEN_SHELTER to (VillageLayout.CHICKEN_SITE_X to VillageLayout.CHICKEN_SITE_Z),
    WaypointIds.COW_SHED to (VillageLayout.COW_SITE_X to VillageLayout.COW_SITE_Z),
)

/**
 * Compact `92x92 dp` glassmorphic North-Up corner minimap card.
 * Tapping opens the expanded unpaused village map.
 */
@Composable
fun CornerMinimapCard(
    playerX: Float,
    playerZ: Float,
    yawDegrees: Float,
    bikeX: Float,
    bikeZ: Float,
    isRidingBike: Boolean,
    npcDots: List<MinimapNpcDot>,
    activeWaypoint: ResolvedWaypoint?,
    readyWaypointIds: Set<String>,
    chickenBuilt: Boolean,
    cowBuilt: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardSize: Dp = 92.dp,
) {
    val colors = MaterialTheme.colorScheme
    val openDesc = stringResource(R.string.cd_minimap_open)
    val shape = RoundedCornerShape(18.dp)
    val borderColor = if (activeWaypoint != null) {
        colors.tertiary.copy(alpha = 0.78f)
    } else {
        colors.outline.copy(alpha = 0.72f)
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .size(cardSize)
            .semantics {
                role = Role.Button
                contentDescription = openDesc
            }
            .testTag("hud_minimap_card"),
        shape = shape,
        color = colors.surface.copy(alpha = 0.84f),
        contentColor = colors.onSurface,
        border = BorderStroke(1.25.dp, borderColor),
        shadowElevation = 6.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp)
                .clip(RoundedCornerShape(14.dp)),
        ) {
            VillageMinimapCanvas(
                playerX = playerX,
                playerZ = playerZ,
                yawDegrees = yawDegrees,
                bikeX = bikeX,
                bikeZ = bikeZ,
                isRidingBike = isRidingBike,
                npcDots = npcDots,
                activeWaypoint = activeWaypoint,
                readyWaypointIds = readyWaypointIds,
                chickenBuilt = chickenBuilt,
                cowBuilt = cowBuilt,
                isExpanded = false,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Shared North-Up village map renderer used by both the corner minimap and the expanded map overlay.
 * The static terrain, canal, pond, roads, bamboo bridge, farmland, and buildings are cached via
 * [Modifier.drawWithCache] so player/NPC motion never rebuilds geometry paths.
 */
@Composable
fun VillageMinimapCanvas(
    playerX: Float,
    playerZ: Float,
    yawDegrees: Float,
    bikeX: Float,
    bikeZ: Float,
    isRidingBike: Boolean,
    npcDots: List<MinimapNpcDot>,
    activeWaypoint: ResolvedWaypoint?,
    readyWaypointIds: Set<String>,
    chickenBuilt: Boolean,
    cowBuilt: Boolean,
    isExpanded: Boolean,
    modifier: Modifier = Modifier,
    viewCenterX: Float = 0f,
    viewCenterZ: Float = 0f,
    viewHalfSpan: Float = MinimapProjection.FULL_VILLAGE_HALF_SPAN,
) {
    val colors = MaterialTheme.colorScheme
    val arrowPath = remember { Path() }
    val chevronPath = remember { Path() }
    val routeDash = remember(isExpanded) {
        val dash = if (isExpanded) 10f else 6f
        PathEffect.dashPathEffect(floatArrayOf(dash, dash * 0.8f), 0f)
    }

    // Only run the infinite pulse animation when a destination waypoint is actively displayed.
    val waypointPulse = if (activeWaypoint != null) {
        val transition = rememberInfiniteTransition(label = "waypoint_pulse")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1_350, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "waypoint_pulse_progress",
        )
        value
    } else {
        0f
    }

    val safeSpan = if (viewHalfSpan.isFinite()) viewHalfSpan.coerceAtLeast(1f) else MinimapProjection.FULL_VILLAGE_HALF_SPAN
    val safeCenterX = if (viewCenterX.isFinite()) viewCenterX else 0f
    val safeCenterZ = if (viewCenterZ.isFinite()) viewCenterZ else 0f

    val bgTop = colors.surfaceContainerHigh
    val bgBottom = colors.background
    val grassTint = colors.primaryContainer.copy(alpha = 0.52f)
    val paddyTint = colors.primary.copy(alpha = 0.24f)
    val farmPatchTint = colors.primary.copy(alpha = 0.50f)
    val farmBedTint = colors.onPrimaryContainer.copy(alpha = 0.26f)
    val waterBankColor = colors.surfaceVariant.copy(alpha = 0.82f)
    val waterFillColor = WaterAqua.copy(alpha = 0.84f)
    val mudRoadColor = colors.tertiaryContainer.copy(alpha = 0.72f)
    val brickRoadColor = colors.secondary.copy(alpha = 0.84f)
    val ringRoadColor = colors.onSurfaceVariant.copy(alpha = 0.78f)
    val bridgeDeckColor = colors.tertiary.copy(alpha = 0.78f)
    val bridgeRailColor = colors.surface.copy(alpha = 0.90f)
    val buildingNeutral = colors.onSurfaceVariant.copy(alpha = 0.62f)
    val buildingAccent = colors.secondary.copy(alpha = 0.92f)
    val buildingHero = colors.onSurface.copy(alpha = 0.84f)
    val buildingOutline = colors.surface.copy(alpha = 0.88f)
    val gridLineColor = colors.outlineVariant.copy(alpha = if (isExpanded) 0.30f else 0.16f)

    Box(modifier = modifier) {
        // Layer 1: Cached static village geometry (rebuilt only on resize, pan/span, or coop/shed build)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val pxPerMeterX = w / (safeSpan * 2f)
                    val pxPerMeterZ = h / (safeSpan * 2f)

                    fun toPxX(wx: Float): Float = ((wx - safeCenterX) / safeSpan * 0.5f + 0.5f) * w
                    fun toPxY(wz: Float): Float = ((wz - safeCenterZ) / safeSpan * 0.5f + 0.5f) * h

                    val backdropBrush = Brush.verticalGradient(colors = listOf(bgTop, bgBottom))
                    val grassBrush = Brush.radialGradient(
                        colors = listOf(grassTint, Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.52f),
                        radius = maxOf(w, h) * 0.76f,
                    )

                    val canalPath = Path()
                    val steps = 56
                    val startX = safeCenterX - safeSpan - 6f
                    val endX = safeCenterX + safeSpan + 6f
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps.toFloat()
                        val wx = startX + (endX - startX) * t
                        val wz = VillageTerrainMath.canalCenterZ(wx)
                        val px = toPxX(wx)
                        val py = toPxY(wz)
                        if (i == 0) canalPath.moveTo(px, py) else canalPath.lineTo(px, py)
                    }
                    val canalBankStroke = Stroke(
                        width = (6.0f * pxPerMeterZ).coerceAtLeast(3f),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    val canalWaterStroke = Stroke(
                        width = (4.6f * pxPerMeterZ).coerceAtLeast(2.2f),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    val buildingStroke = Stroke(width = if (isExpanded) 1.5f else 0.9f)
                    val laneStrokeMain = Stroke(width = (2.5f * pxPerMeterX).coerceAtLeast(1.6f), cap = StrokeCap.Round)
                    val laneStrokeBranch = Stroke(width = (2.0f * pxPerMeterZ).coerceAtLeast(1.3f), cap = StrokeCap.Round)
                    val brickStrokeMain = Stroke(width = (3.5f * pxPerMeterZ).coerceAtLeast(2.0f), cap = StrokeCap.Butt)
                    val ringStroke = Stroke(
                        width = (VillageTerrainMath.RING_ROAD_HALF_WIDTH * 2f * pxPerMeterX).coerceAtLeast(2.2f),
                        join = StrokeJoin.Round,
                    )

                    val pondBankTopLeft = Offset(
                        toPxX(VillageTerrainMath.POND_CENTER_X - VillageTerrainMath.POND_RX - 0.8f),
                        toPxY(VillageTerrainMath.POND_CENTER_Z - VillageTerrainMath.POND_RZ - 0.8f),
                    )
                    val pondBankSize = Size(
                        (VillageTerrainMath.POND_RX + 0.8f) * 2f * pxPerMeterX,
                        (VillageTerrainMath.POND_RZ + 0.8f) * 2f * pxPerMeterZ,
                    )
                    val pondTopLeft = Offset(
                        toPxX(VillageTerrainMath.POND_CENTER_X - VillageTerrainMath.POND_RX),
                        toPxY(VillageTerrainMath.POND_CENTER_Z - VillageTerrainMath.POND_RZ),
                    )
                    val pondSize = Size(
                        VillageTerrainMath.POND_RX * 2f * pxPerMeterX,
                        VillageTerrainMath.POND_RZ * 2f * pxPerMeterZ,
                    )

                    val buildings = buildList(STATIC_MAP_BUILDINGS.size + 2) {
                        addAll(STATIC_MAP_BUILDINGS)
                        if (chickenBuilt) {
                            add(MapBuildingFootprint(VillageLayout.CHICKEN_SITE_X, VillageLayout.CHICKEN_SITE_Z, 3.9f, 2.7f))
                        }
                        if (cowBuilt) {
                            add(MapBuildingFootprint(VillageLayout.COW_SITE_X, VillageLayout.COW_SITE_Z, 2.9f, 4.0f))
                        }
                    }

                    onDrawBehind {
                        drawRect(brush = backdropBrush)
                        drawRect(brush = grassBrush)

                        // Subtle perimeter grid for spatial orientation
                        val quarterW = w * 0.25f
                        val quarterH = h * 0.25f
                        for (i in 1..3) {
                            drawLine(gridLineColor, Offset(quarterW * i, 0f), Offset(quarterW * i, h), strokeWidth = 0.75f)
                            drawLine(gridLineColor, Offset(0f, quarterH * i), Offset(w, quarterH * i), strokeWidth = 0.75f)
                        }

                        // Decorative surrounding paddy fields
                        for (p in VillageLayout.paddyFieldPlacements) {
                            val fw = if (p.yawDegrees == 90f) 7.4f else 10.2f
                            val fd = if (p.yawDegrees == 90f) 10.2f else 7.4f
                            drawRoundRect(
                                color = paddyTint,
                                topLeft = Offset(toPxX(p.x - fw * 0.5f), toPxY(p.z - fd * 0.5f)),
                                size = Size(fw * pxPerMeterX, fd * pxPerMeterZ),
                                cornerRadius = CornerRadius(3f, 3f),
                            )
                        }

                        // Courtyard (uthan)
                        drawRoundRect(
                            color = mudRoadColor.copy(alpha = 0.62f),
                            topLeft = Offset(toPxX(-11.5f), toPxY(11.5f)),
                            size = Size(16.0f * pxPerMeterX, 13.0f * pxPerMeterZ),
                            cornerRadius = CornerRadius(4f, 4f),
                        )

                        // Muddy village lanes
                        drawLine(mudRoadColor, Offset(toPxX(0f), toPxY(-13.2f)), Offset(toPxX(0f), toPxY(12.7f)), laneStrokeMain.width, StrokeCap.Round)
                        drawLine(mudRoadColor, Offset(toPxX(-0.5f), toPxY(8.8f)), Offset(toPxX(7.8f), toPxY(8.8f)), laneStrokeBranch.width, StrokeCap.Round)
                        drawLine(mudRoadColor, Offset(toPxX(-16.2f), toPxY(3.0f)), Offset(toPxX(0.5f), toPxY(3.0f)), laneStrokeBranch.width, StrokeCap.Round)
                        drawLine(mudRoadColor, Offset(toPxX(-0.5f), toPxY(-8.5f)), Offset(toPxX(16.2f), toPxY(-8.5f)), laneStrokeBranch.width, StrokeCap.Round)
                        drawLine(mudRoadColor, Offset(toPxX(0f), toPxY(18f)), Offset(toPxX(11.5f), toPxY(22f)), laneStrokeBranch.width, StrokeCap.Round)

                        // Playable 8-bed farmland patch
                        drawRoundRect(
                            color = farmPatchTint,
                            topLeft = Offset(toPxX(-18.5f), toPxY(-5.5f)),
                            size = Size(9.2f * pxPerMeterX, 14.4f * pxPerMeterZ),
                            cornerRadius = CornerRadius(3f, 3f),
                        )
                        if (isExpanded) {
                            for (bed in VillageLayout.cropPlotPositions) {
                                drawRect(
                                    color = farmBedTint,
                                    topLeft = Offset(toPxX(bed.first - 1.75f), toPxY(bed.second - 1.1f)),
                                    size = Size(3.5f * pxPerMeterX, 2.2f * pxPerMeterZ),
                                )
                            }
                        }

                        // Winding northern canal
                        drawPath(canalPath, color = waterBankColor, style = canalBankStroke)
                        drawPath(canalPath, color = waterFillColor, style = canalWaterStroke)

                        // Pond ellipse + ghat steps
                        drawOval(color = waterBankColor, topLeft = pondBankTopLeft, size = pondBankSize)
                        drawOval(color = waterFillColor, topLeft = pondTopLeft, size = pondSize)
                        drawRect(
                            color = brickRoadColor,
                            topLeft = Offset(toPxX(VillageTerrainMath.GHAT_X - 0.5f), toPxY(VillageTerrainMath.GHAT_Z - 1.35f)),
                            size = Size(2.7f * pxPerMeterX, 2.7f * pxPerMeterZ),
                        )

                        // Outer paved ring road (±68m rounded loop), E/W connectors & 3 landmark spurs
                        val ringHalf = VillageTerrainMath.RING_ROAD_HALF
                        drawRoundRect(
                            color = ringRoadColor,
                            topLeft = Offset(toPxX(-ringHalf), toPxY(-ringHalf)),
                            size = Size(ringHalf * 2f * pxPerMeterX, ringHalf * 2f * pxPerMeterZ),
                            cornerRadius = CornerRadius(
                                VillageTerrainMath.RING_ROAD_CORNER_RADIUS * pxPerMeterX,
                                VillageTerrainMath.RING_ROAD_CORNER_RADIUS * pxPerMeterZ,
                            ),
                            style = ringStroke,
                        )
                        drawLine(brickRoadColor, Offset(toPxX(-ringHalf), toPxY(-25.0f)), Offset(toPxX(-42.0f), toPxY(-25.0f)), brickStrokeMain.width)
                        drawLine(brickRoadColor, Offset(toPxX(42.0f), toPxY(-25.0f)), Offset(toPxX(ringHalf), toPxY(-25.0f)), brickStrokeMain.width)
                        drawLine(ringRoadColor, Offset(toPxX(VillageLayout.FUEL_PUMP_X), toPxY(-ringHalf)), Offset(toPxX(VillageLayout.FUEL_PUMP_X), toPxY(-60.0f)), brickStrokeMain.width)
                        drawLine(brickRoadColor, Offset(toPxX(VillageLayout.MELA_PLAZA_X), toPxY(-ringHalf)), Offset(toPxX(VillageLayout.MELA_PLAZA_X), toPxY(-61.2f)), brickStrokeMain.width)
                        drawLine(brickRoadColor, Offset(toPxX(-ringHalf), toPxY(VillageLayout.RIVER_VIEWPOINT_Z)), Offset(toPxX(-55.8f), toPxY(VillageLayout.RIVER_VIEWPOINT_Z)), laneStrokeMain.width)

                        // 4x Expansion: North paka road, School, Health Clinic & Bus Stop footprints
                        if (safeSpan > MinimapProjection.FULL_VILLAGE_HALF_SPAN) {
                            drawLine(
                                color = ringRoadColor,
                                start = Offset(toPxX(0f), toPxY(-ringHalf)),
                                end = Offset(toPxX(0f), toPxY(com.example.engine.world.NorthZoneLayout.PAKA_ROAD_END_Z)),
                                strokeWidth = (com.example.engine.world.NorthZoneLayout.PAKA_ROAD_HALF_WIDTH * 2f * pxPerMeterX).coerceAtLeast(2.6f),
                                cap = StrokeCap.Round,
                            )
                            drawRoundRect(
                                color = buildingAccent,
                                topLeft = Offset(toPxX(com.example.engine.world.NorthZoneLayout.SCHOOL_X - 7f), toPxY(com.example.engine.world.NorthZoneLayout.SCHOOL_Z - 3.1f)),
                                size = Size(14f * pxPerMeterX, 6.2f * pxPerMeterZ),
                                cornerRadius = CornerRadius(2f, 2f),
                            )
                            drawRoundRect(
                                color = buildingHero,
                                topLeft = Offset(toPxX(com.example.engine.world.NorthZoneLayout.CLINIC_X - 4.1f), toPxY(com.example.engine.world.NorthZoneLayout.CLINIC_Z - 2.9f)),
                                size = Size(8.2f * pxPerMeterX, 5.8f * pxPerMeterZ),
                                cornerRadius = CornerRadius(2f, 2f),
                            )
                            drawRoundRect(
                                color = bridgeDeckColor,
                                topLeft = Offset(toPxX(com.example.engine.world.NorthZoneLayout.BUS_STOP_X - 2.4f), toPxY(com.example.engine.world.NorthZoneLayout.BUS_STOP_Z - 1.6f)),
                                size = Size(4.8f * pxPerMeterX, 3.2f * pxPerMeterZ),
                                cornerRadius = CornerRadius(2f, 2f),
                            )

                            // East Mega Haat highway & wholesale sheds
                            drawLine(
                                color = ringRoadColor,
                                start = Offset(toPxX(com.example.engine.world.EastHaatLayout.HIGHWAY_START_X), toPxY(com.example.engine.world.EastHaatLayout.HIGHWAY_CENTER_Z)),
                                end = Offset(toPxX(com.example.engine.world.EastHaatLayout.HIGHWAY_END_X), toPxY(com.example.engine.world.EastHaatLayout.HIGHWAY_CENTER_Z)),
                                strokeWidth = (com.example.engine.world.EastHaatLayout.HIGHWAY_HALF_WIDTH * 2f * pxPerMeterZ).coerceAtLeast(3.0f),
                                cap = StrokeCap.Round,
                            )
                            drawRoundRect(
                                color = buildingAccent,
                                topLeft = Offset(toPxX(com.example.engine.world.EastHaatLayout.HAAT_SHED_NORTH_X - 3.8f), toPxY(com.example.engine.world.EastHaatLayout.HAAT_SHED_NORTH_Z - 2.3f)),
                                size = Size(7.6f * pxPerMeterX, 4.6f * pxPerMeterZ),
                                cornerRadius = CornerRadius(2f, 2f),
                            )
                            drawRoundRect(
                                color = buildingAccent,
                                topLeft = Offset(toPxX(com.example.engine.world.EastHaatLayout.HAAT_SHED_SOUTH_X - 3.8f), toPxY(com.example.engine.world.EastHaatLayout.HAAT_SHED_SOUTH_Z - 2.3f)),
                                size = Size(7.6f * pxPerMeterX, 4.6f * pxPerMeterZ),
                                cornerRadius = CornerRadius(2f, 2f),
                            )
                            drawRoundRect(
                                color = bridgeDeckColor,
                                topLeft = Offset(toPxX(com.example.engine.world.EastHaatLayout.CNG_STAND_X - 2.5f), toPxY(com.example.engine.world.EastHaatLayout.CNG_STAND_Z - 1.8f)),
                                size = Size(5.0f * pxPerMeterX, 3.6f * pxPerMeterZ),
                                cornerRadius = CornerRadius(2f, 2f),
                            )

                            // SW Agro Hub road, Rice Mill, Orchard & Fishery Office
                            drawLine(
                                color = ringRoadColor,
                                start = Offset(toPxX(com.example.engine.world.SwAgroHubLayout.ROAD_START_X), toPxY(com.example.engine.world.SwAgroHubLayout.ROAD_Z)),
                                end = Offset(toPxX(com.example.engine.world.SwAgroHubLayout.ROAD_END_X), toPxY(com.example.engine.world.SwAgroHubLayout.ROAD_Z)),
                                strokeWidth = (com.example.engine.world.SwAgroHubLayout.ROAD_HALF_WIDTH * 2f * pxPerMeterZ).coerceAtLeast(2.4f),
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = ringRoadColor,
                                start = Offset(toPxX(com.example.engine.world.SwAgroHubLayout.ROAD_END_X), toPxY(com.example.engine.world.SwAgroHubLayout.ROAD_Z)),
                                end = Offset(toPxX(com.example.engine.world.SwAgroHubLayout.ROAD_END_X), toPxY(com.example.engine.world.SwAgroHubLayout.SPUR_END_Z)),
                                strokeWidth = (com.example.engine.world.SwAgroHubLayout.ROAD_HALF_WIDTH * 2f * pxPerMeterX).coerceAtLeast(2.4f),
                                cap = StrokeCap.Round,
                            )
                            drawRoundRect(
                                color = farmPatchTint,
                                topLeft = Offset(toPxX(-122f), toPxY(78f)),
                                size = Size(54f * pxPerMeterX, 40f * pxPerMeterZ),
                                cornerRadius = CornerRadius(4f, 4f),
                            )
                            drawRoundRect(
                                color = buildingHero,
                                topLeft = Offset(toPxX(com.example.engine.world.SwAgroHubLayout.RICE_MILL_X - 4.3f), toPxY(com.example.engine.world.SwAgroHubLayout.RICE_MILL_Z - 3.0f)),
                                size = Size(8.6f * pxPerMeterX, 6.0f * pxPerMeterZ),
                                cornerRadius = CornerRadius(2f, 2f),
                            )
                            drawRoundRect(
                                color = buildingNeutral,
                                topLeft = Offset(toPxX(com.example.engine.world.SwAgroHubLayout.ORCHARD_STORE_X - 3.4f), toPxY(com.example.engine.world.SwAgroHubLayout.ORCHARD_STORE_Z - 2.5f)),
                                size = Size(6.8f * pxPerMeterX, 5.0f * pxPerMeterZ),
                                cornerRadius = CornerRadius(2f, 2f),
                            )
                            drawRoundRect(
                                color = waterFillColor,
                                topLeft = Offset(toPxX(com.example.engine.world.SwAgroHubLayout.FISHERY_OFFICE_X - 3.0f), toPxY(com.example.engine.world.SwAgroHubLayout.FISHERY_OFFICE_Z - 2.1f)),
                                size = Size(6.0f * pxPerMeterX, 4.2f * pxPerMeterZ),
                                cornerRadius = CornerRadius(2f, 2f),
                            )
                        }

                        // Main northern brick road + bridge connector
                        drawLine(
                            color = brickRoadColor,
                            start = Offset(toPxX(-44.2f), toPxY(-25.0f)),
                            end = Offset(toPxX(44.2f), toPxY(-25.0f)),
                            strokeWidth = brickStrokeMain.width,
                        )
                        drawLine(
                            color = brickRoadColor,
                            start = Offset(toPxX(0f), toPxY(-24.7f)),
                            end = Offset(toPxX(0f), toPxY(-19.8f)),
                            strokeWidth = laneStrokeMain.width,
                            cap = StrokeCap.Round,
                        )

                        // East & West concrete culvert bridges across canal
                        val cvW = (VillageTerrainMath.CULVERT_HALF_WIDTH * 2f * pxPerMeterX).coerceAtLeast(3.0f)
                        val cvH = (VillageTerrainMath.CULVERT_HALF_LENGTH * 2f * pxPerMeterZ).coerceAtLeast(5.4f)
                        for (cx in floatArrayOf(VillageTerrainMath.EAST_CULVERT_X, VillageTerrainMath.WEST_CULVERT_X)) {
                            val cz = VillageTerrainMath.canalCenterZ(cx)
                            val cLeft = toPxX(cx - VillageTerrainMath.CULVERT_HALF_WIDTH)
                            val cTop = toPxY(cz - VillageTerrainMath.CULVERT_HALF_LENGTH)
                            drawRoundRect(ringRoadColor, Offset(cLeft, cTop), Size(cvW, cvH), CornerRadius(2f, 2f))
                            drawRoundRect(bridgeRailColor, Offset(cLeft, cTop), Size(cvW, cvH), CornerRadius(2f, 2f), style = buildingStroke)
                        }

                        // Bamboo bridge across canal
                        val brLeft = toPxX(VillageTerrainMath.BRIDGE_CENTER_X - VillageTerrainMath.BRIDGE_HALF_WIDTH)
                        val brTop = toPxY(VillageTerrainMath.BRIDGE_CENTER_Z - VillageTerrainMath.BRIDGE_HALF_LENGTH)
                        val brW = (VillageTerrainMath.BRIDGE_HALF_WIDTH * 2f * pxPerMeterX).coerceAtLeast(2.4f)
                        val brH = (VillageTerrainMath.BRIDGE_HALF_LENGTH * 2f * pxPerMeterZ).coerceAtLeast(5f)
                        drawRoundRect(
                            color = bridgeDeckColor,
                            topLeft = Offset(brLeft, brTop),
                            size = Size(brW, brH),
                            cornerRadius = CornerRadius(2f, 2f),
                        )
                        drawRoundRect(
                            color = bridgeRailColor,
                            topLeft = Offset(brLeft, brTop),
                            size = Size(brW, brH),
                            cornerRadius = CornerRadius(2f, 2f),
                            style = buildingStroke,
                        )

                        // Building footprints
                        for (b in buildings) {
                            val fill = when {
                                b.isHero -> buildingHero
                                b.isAccent -> buildingAccent
                                else -> buildingNeutral
                            }
                            val left = toPxX(b.cx - b.widthX * 0.5f)
                            val top = toPxY(b.cz - b.depthZ * 0.5f)
                            val bw = (b.widthX * pxPerMeterX).coerceAtLeast(2.6f)
                            val bh = (b.depthZ * pxPerMeterZ).coerceAtLeast(2.2f)
                            val corner = if (b.isCircle) CornerRadius(bw * 0.5f, bh * 0.5f) else CornerRadius(2f, 2f)
                            drawRoundRect(
                                color = fill,
                                topLeft = Offset(left, top),
                                size = Size(bw, bh),
                                cornerRadius = corner,
                            )
                            drawRoundRect(
                                color = buildingOutline,
                                topLeft = Offset(left, top),
                                size = Size(bw, bh),
                                cornerRadius = corner,
                                style = buildingStroke,
                            )
                            if (b.isMosque) {
                                drawCircle(
                                    color = bridgeDeckColor,
                                    radius = (minOf(bw, bh) * 0.28f).coerceAtLeast(1.8f),
                                    center = Offset(left + bw * 0.5f, top + bh * 0.5f),
                                )
                            }
                        }
                    }
                },
        )

        // Layer 2: Dynamic live markers (player, bike, NPCs, ready badges, active waypoint)
        val surfaceColor = colors.surface
        val playerColor = colors.onSurface
        val waypointColor = colors.tertiary
        val npcWalkColor = colors.onPrimaryContainer
        val npcStationaryColor = colors.onSurfaceVariant
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val scale = if (isExpanded) 1.55f else 1f
            val playerProj = MinimapProjection.projectNorthUp(playerX, playerZ, safeCenterX, safeCenterZ, safeSpan)
            val playerOffset = Offset(playerProj.clampedU * w, playerProj.clampedV * h)

            // Subtle dashed route line to active destination
            if (activeWaypoint != null) {
                val wpProj = MinimapProjection.projectNorthUp(activeWaypoint.x, activeWaypoint.z, safeCenterX, safeCenterZ, safeSpan)
                val wpOffset = Offset(wpProj.clampedU * w, wpProj.clampedV * h)
                drawLine(
                    color = waypointColor.copy(alpha = 0.62f),
                    start = playerOffset,
                    end = wpOffset,
                    strokeWidth = if (isExpanded) 2.2f else 1.5f,
                    pathEffect = routeDash,
                )
            }

            // Subtle gold indicator dots for ready crops/fish/eggs/milk on corner minimap
            if (!isExpanded && readyWaypointIds.isNotEmpty()) {
                for (readyId in readyWaypointIds) {
                    if (activeWaypoint?.id == readyId) continue
                    val coord = READY_MARKER_COORDS[readyId] ?: continue
                    val rp = MinimapProjection.projectNorthUp(coord.first, coord.second, safeCenterX, safeCenterZ, safeSpan)
                    if (!rp.isInside) continue
                    val center = Offset(rp.u * w, rp.v * h)
                    drawCircle(color = surfaceColor.copy(alpha = 0.85f), radius = 3.2f.dp.toPx(), center = center)
                    drawCircle(color = waypointColor, radius = 2.0f.dp.toPx(), center = center)
                }
            }

            // Villager NPC dots + distinct hired autonomous worker markers
            for (i in npcDots.indices) {
                val npc = npcDots[i]
                val np = MinimapProjection.projectNorthUp(npc.x, npc.z, safeCenterX, safeCenterZ, safeSpan)
                if (!np.isInside) continue
                val center = Offset(np.u * w, np.v * h)
                if (npc.isWorker) {
                    val wr = 2.8f.dp.toPx() * scale
                    drawCircle(color = surfaceColor.copy(alpha = 0.92f), radius = wr + 1.4f.dp.toPx(), center = center)
                    drawCircle(color = WaterAqua, radius = wr + 0.6f.dp.toPx(), center = center)
                    drawCircle(color = waypointColor, radius = wr * 0.72f, center = center)
                } else {
                    val r = (if (npc.isStationary) 1.7f else 2.1f).dp.toPx() * scale
                    drawCircle(color = surfaceColor.copy(alpha = 0.85f), radius = r + 0.9f.dp.toPx(), center = center)
                    drawCircle(
                        color = if (npc.isStationary) npcStationaryColor else npcWalkColor,
                        radius = r,
                        center = center,
                    )
                }
            }

            // Parked motorbike pin in WaterAqua (omitted on expanded map if badge overlay draws it)
            if (!isRidingBike && !isExpanded) {
                val bp = MinimapProjection.projectNorthUp(bikeX, bikeZ, safeCenterX, safeCenterZ, safeSpan)
                val bc = Offset(bp.clampedU * w, bp.clampedV * h)
                drawCircle(color = surfaceColor, radius = 4.0f.dp.toPx(), center = bc)
                drawCircle(color = WaterAqua, radius = 2.8f.dp.toPx(), center = bc)
                drawCircle(color = playerColor, radius = 1.0f.dp.toPx(), center = bc)
            }

            // Active destination waypoint (pulsing halo or edge-clamped chevron if off-screen)
            if (activeWaypoint != null) {
                val wp = MinimapProjection.projectNorthUp(activeWaypoint.x, activeWaypoint.z, safeCenterX, safeCenterZ, safeSpan)
                val wc = Offset(wp.clampedU * w, wp.clampedV * h)
                if (wp.isInside) {
                    val pulseRadius = (4.5f + waypointPulse * 9.5f).dp.toPx() * scale
                    val pulseAlpha = (1f - waypointPulse) * 0.72f
                    drawCircle(
                        color = waypointColor.copy(alpha = pulseAlpha),
                        radius = pulseRadius,
                        center = wc,
                        style = Stroke(width = 1.8f.dp.toPx()),
                    )
                    if (!isExpanded) {
                        drawCircle(color = surfaceColor, radius = 4.3f.dp.toPx(), center = wc)
                        drawCircle(color = waypointColor, radius = 3.0f.dp.toPx(), center = wc)
                    }
                } else {
                    val sz = 5.2f.dp.toPx() * scale
                    chevronPath.reset()
                    chevronPath.moveTo(wc.x, wc.y - sz)
                    chevronPath.lineTo(wc.x + sz * 0.78f, wc.y + sz * 0.65f)
                    chevronPath.lineTo(wc.x, wc.y + sz * 0.25f)
                    chevronPath.lineTo(wc.x - sz * 0.78f, wc.y + sz * 0.65f)
                    chevronPath.close()
                    rotate(degrees = wp.edgeAngleDeg, pivot = wc) {
                        drawPath(chevronPath, color = waypointColor)
                        drawPath(chevronPath, color = surfaceColor, style = Stroke(width = 1.2f.dp.toPx()))
                    }
                }
            }

            // Rotating player arrow (0° = UP / North)
            val arrowAngle = MinimapProjection.playerArrowRotationDegrees(yawDegrees)
            val aSize = 5.4f.dp.toPx() * scale
            arrowPath.reset()
            arrowPath.moveTo(playerOffset.x, playerOffset.y - aSize)
            arrowPath.lineTo(playerOffset.x + aSize * 0.74f, playerOffset.y + aSize * 0.72f)
            arrowPath.lineTo(playerOffset.x, playerOffset.y + aSize * 0.30f)
            arrowPath.lineTo(playerOffset.x - aSize * 0.74f, playerOffset.y + aSize * 0.72f)
            arrowPath.close()
            rotate(degrees = arrowAngle, pivot = playerOffset) {
                drawPath(arrowPath, color = if (isRidingBike) WaterAqua else playerColor)
                drawPath(
                    arrowPath,
                    color = surfaceColor,
                    style = Stroke(width = (1.4f * scale).dp.toPx(), join = StrokeJoin.Round),
                )
            }
        }

        // Subtle North compass badge (N / উ)
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = if (isExpanded) 6.dp else 3.dp),
            shape = RoundedCornerShape(6.dp),
            color = colors.surface.copy(alpha = 0.80f),
            contentColor = colors.onSurface,
            border = BorderStroke(0.75.dp, colors.tertiary.copy(alpha = 0.60f)),
        ) {
            Text(
                text = stringResource(R.string.map_compass_north),
                style = MaterialTheme.typography.labelSmall,
                color = colors.tertiary,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = if (isExpanded) 6.dp else 4.dp, vertical = 1.dp),
            )
        }
    }
}

fun waypointIconFor(waypointId: String): ImageVector = when (waypointId) {
    WaypointIds.BIKE -> Icons.Default.TwoWheeler
    WaypointIds.HOME -> Icons.Default.Home
    WaypointIds.KITCHEN -> Icons.Default.Restaurant
    WaypointIds.FARMLAND -> Icons.Default.Agriculture
    WaypointIds.POND -> Icons.Default.Water
    WaypointIds.CHICKEN_SHELTER -> Icons.Default.Egg
    WaypointIds.COW_SHED -> Icons.Default.Cabin
    WaypointIds.TEA_STALL -> Icons.Default.LocalCafe
    WaypointIds.MARKET -> Icons.Default.Storefront
    WaypointIds.MOSQUE -> Icons.Default.Mosque
    WaypointIds.SCHOOL -> Icons.Default.School
    WaypointIds.FUEL_PUMP -> Icons.Default.LocalGasStation
    WaypointIds.MELA_GROUND -> Icons.Default.Festival
    WaypointIds.RIVER_VIEWPOINT -> Icons.Default.Landscape
    WaypointIds.UNION_GANJ -> Icons.Default.Storefront
    WaypointIds.RIVER_PORT_CHAR -> Icons.Default.DirectionsBoat
    WaypointIds.DISTRICT_TOWN -> Icons.Default.LocationCity
    WaypointIds.RICE_MILL -> Icons.Default.Factory
    WaypointIds.ORCHARD_STORE -> Icons.Default.Park
    WaypointIds.FISHERY_OFFICE -> Icons.Default.Phishing
    else -> Icons.Default.LocationOn
}

@Composable
fun waypointTintFor(category: WaypointCategory): Color {
    val colors = MaterialTheme.colorScheme
    return when (category) {
        WaypointCategory.VEHICLE -> WaterAqua
        WaypointCategory.HOME -> colors.onSurface
        WaypointCategory.FARM -> colors.onPrimaryContainer
        WaypointCategory.WATER -> WaterAqua
        WaypointCategory.LIVESTOCK -> colors.tertiary
        WaypointCategory.VILLAGE -> colors.onSecondaryContainer
    }
}

fun computeReadyWaypointIds(
    cropPlots: List<CropPlotEntity>,
    animals: List<AnimalEntity>,
    buildings: List<BuildingEntity>,
): Set<String> = buildSet {
    if (cropPlots.any { it.isReadyToHarvest }) {
        add(WaypointIds.FARMLAND)
    }
    if (animals.any { it.animalType == AnimalType.POND_FISH_BATCH && it.productionReady }) {
        add(WaypointIds.POND)
    }
    val chickenBuilt = buildings.any {
        it.buildingId == BuildingIds.CHICKEN_SHELTER && it.constructionStatus == ConstructionStatus.BUILT
    }
    if (chickenBuilt && animals.any { it.zoneId == AnimalZones.CHICKEN_SHELTER && it.productionReady }) {
        add(WaypointIds.CHICKEN_SHELTER)
    }
    val cowBuilt = buildings.any {
        it.buildingId == BuildingIds.COW_SHED && it.constructionStatus == ConstructionStatus.BUILT
    }
    if (cowBuilt && animals.any { it.zoneId == AnimalZones.COW_SHED && it.productionReady }) {
        add(WaypointIds.COW_SHED)
    }
}
