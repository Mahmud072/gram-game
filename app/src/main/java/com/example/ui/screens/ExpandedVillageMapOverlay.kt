package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AnimalEntity
import com.example.data.db.BuildingEntity
import com.example.data.db.ConstructionStatus
import com.example.data.db.CropPlotEntity
import com.example.data.db.ZoneUnlockEntity
import com.example.domain.BuildingIds
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.MinimapProjection
import com.example.domain.ResolvedWaypoint
import com.example.domain.SimulationHudSnapshot
import com.example.domain.WaypointCatalog
import com.example.domain.ZoneCatalog
import com.example.domain.ZoneDefinition
import com.example.domain.ZoneIds
import com.example.domain.formatNumberLocalized
import com.example.ui.controls.VillageMinimapCanvas
import com.example.ui.controls.computeReadyWaypointIds
import com.example.ui.controls.waypointIconFor
import com.example.ui.controls.waypointTintFor
import com.example.ui.theme.TiroBanglaFontFamily
import com.example.ui.theme.WaterAqua
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Unpaused expanded village map overlay mounted above the gameplay HUD.
 * Its [BackHandler] stays strictly active while mounted, taking priority over
 * motorbike dismount and pause handlers so Back closes the map cleanly.
 */
@Composable
fun ExpandedVillageMapOverlay(
    hud: SimulationHudSnapshot,
    cropPlots: List<CropPlotEntity>,
    animals: List<AnimalEntity>,
    buildings: List<BuildingEntity>,
    activeWaypointId: String,
    isBengali: Boolean,
    onSelectWaypoint: (String) -> Unit,
    onClearWaypoint: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    backEnabled: Boolean = true,
    zoneUnlocks: Map<String, ZoneUnlockEntity> = emptyMap(),
    moneyTaka: Long = 0L,
    mainHouseLevel: Int = 1,
    onUnlockZone: (String) -> Unit = {},
) {
    BackHandler(enabled = backEnabled, onBack = onClose)
    var showWorld4x by remember { mutableStateOf(false) }

    val colors = MaterialTheme.colorScheme
    val readyIds = remember(cropPlots, animals, buildings) {
        computeReadyWaypointIds(cropPlots, animals, buildings)
    }
    val chickenBuilt = remember(buildings) {
        buildings.any { it.buildingId == BuildingIds.CHICKEN_SHELTER && it.constructionStatus == ConstructionStatus.BUILT }
    }
    val cowBuilt = remember(buildings) {
        buildings.any { it.buildingId == BuildingIds.COW_SHED && it.constructionStatus == ConstructionStatus.BUILT }
    }
    val hasExpansionZones = remember(zoneUnlocks) {
        zoneUnlocks.values.any { it.zoneId != ZoneIds.CORE_VILLAGE && it.isUnlocked }
    }
    val showExpansionPins = showWorld4x || hasExpansionZones ||
        WaypointCatalog.expansionLandmarks.any { it.id == activeWaypointId }
    val waypoints = remember(
        hud.posX, hud.posZ, hud.bikeX, hud.bikeZ, hud.isRidingBike,
        activeWaypointId, readyIds, showExpansionPins,
    ) {
        WaypointCatalog.resolveAllForList(
            playerX = hud.posX,
            playerZ = hud.posZ,
            bikeX = hud.bikeX,
            bikeZ = hud.bikeZ,
            isRidingBike = hud.isRidingBike,
            activeId = activeWaypointId,
            readyIds = readyIds,
            includeExpansionLandmarks = showExpansionPins,
        )
    }
    val activeWaypoint = remember(waypoints, activeWaypointId, hud.posX, hud.posZ, hud.bikeX, hud.bikeZ, hud.isRidingBike) {
        if (activeWaypointId.isEmpty()) null
        else waypoints.firstOrNull { it.id == activeWaypointId }
            ?: WaypointCatalog.resolve(
                id = activeWaypointId,
                playerX = hud.posX,
                playerZ = hud.posZ,
                bikeX = hud.bikeX,
                bikeZ = hud.bikeZ,
                isRidingBike = hud.isRidingBike,
                activeId = activeWaypointId,
                readyIds = readyIds,
            )
    }

    val cardBrush = Brush.verticalGradient(
        colors = listOf(
            colors.surfaceContainerHigh.copy(alpha = 0.94f),
            colors.surface.copy(alpha = 0.96f),
        ),
    )

    // Translucent scrim blocks drag leaks into CameraLookPad behind it; tapping outside closes the map.
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background.copy(alpha = 0.42f))
            .pointerInput(onClose) {
                detectTapGestures(onTap = { onClose() })
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ -> change.consume() }
            }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("expanded_map_overlay"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 680.dp)
                .fillMaxHeight(0.92f)
                .heightIn(max = 324.dp)
                .pointerInput(Unit) {
                    detectTapGestures { /* absorb taps inside card */ }
                },
            shape = RoundedCornerShape(22.dp),
            color = colors.surface.copy(alpha = 0.92f),
            contentColor = colors.onSurface,
            border = BorderStroke(1.2.dp, colors.outline.copy(alpha = 0.72f)),
            shadowElevation = 12.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(cardBrush)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                // Header row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.map_expanded_title),
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = TiroBanglaFontFamily),
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.map_expanded_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Button(
                            onClick = { showWorld4x = false },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("map_mode_core"),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (!showWorld4x) colors.primary else colors.surfaceContainerHighest,
                                contentColor = if (!showWorld4x) colors.onPrimary else colors.onSurface,
                            ),
                        ) {
                            Text(
                                text = stringResource(R.string.map_mode_core),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                        Button(
                            onClick = { showWorld4x = true },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("map_mode_world_4x"),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (showWorld4x) colors.tertiary else colors.surfaceContainerHighest,
                                contentColor = if (showWorld4x) colors.onTertiary else colors.onSurface,
                            ),
                        ) {
                            Text(
                                text = stringResource(R.string.map_mode_world_4x),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("expanded_map_close_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.cd_map_close),
                                tint = colors.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Dual-pane body: Left interactive North-Up map, Right destination & POI list
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(1.05f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.background),
                        ) {
                            InteractiveExpandedMapPane(
                                hud = hud,
                                waypoints = waypoints,
                                activeWaypoint = activeWaypoint,
                                readyIds = readyIds,
                                chickenBuilt = chickenBuilt,
                                cowBuilt = cowBuilt,
                                onSelectWaypoint = onSelectWaypoint,
                                viewHalfSpan = if (showWorld4x) ZoneCatalog.WORLD_HALF_EXTENT_4X else MinimapProjection.FULL_VILLAGE_HALF_SPAN,
                                zoneUnlocks = zoneUnlocks,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Spacer(Modifier.height(5.dp))
                        MapLegendRow()
                    }

                    // Right pane: active destination summary + scrollable landmark or 4x Zone Unlock list
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(1f),
                    ) {
                        ActiveDestinationBanner(
                            activeWaypoint = activeWaypoint,
                            isBengali = isBengali,
                            onClear = onClearWaypoint,
                        )
                        Spacer(Modifier.height(6.dp))
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.55f))
                        Spacer(Modifier.height(4.dp))
                        if (showWorld4x) {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .testTag("expanded_map_zones_list"),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                contentPadding = PaddingValues(vertical = 2.dp),
                            ) {
                                item(key = "zones_header") {
                                    Text(
                                        text = stringResource(R.string.map_zones_section_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.onSurface,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                items(
                                    items = ZoneCatalog.definitions.filter { it.zoneId != ZoneIds.CORE_VILLAGE },
                                    key = { it.zoneId },
                                ) { def ->
                                    val unlocked = zoneUnlocks[def.zoneId]?.isUnlocked == true
                                    ExpansionZoneCard(
                                        zone = def,
                                        unlocked = unlocked,
                                        moneyTaka = moneyTaka,
                                        mainHouseLevel = mainHouseLevel,
                                        isBengali = isBengali,
                                        onUnlock = { onUnlockZone(def.zoneId) },
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .testTag("expanded_map_waypoint_list"),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                contentPadding = PaddingValues(vertical = 2.dp),
                            ) {
                                items(waypoints, key = { it.id }) { item ->
                                    WaypointListRow(
                                        waypoint = item,
                                        isBengali = isBengali,
                                        onClick = { onSelectWaypoint(item.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveExpandedMapPane(
    hud: SimulationHudSnapshot,
    waypoints: List<ResolvedWaypoint>,
    activeWaypoint: ResolvedWaypoint?,
    readyIds: Set<String>,
    chickenBuilt: Boolean,
    cowBuilt: Boolean,
    onSelectWaypoint: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewHalfSpan: Float = MinimapProjection.FULL_VILLAGE_HALF_SPAN,
    zoneUnlocks: Map<String, ZoneUnlockEntity> = emptyMap(),
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val hitRadiusPx = with(density) { 32.dp.toPx() }
    val pinSizeDp = 24.dp
    val pinHalfPx = with(density) { (pinSizeDp / 2).toPx() }

    BoxWithConstraints(
        modifier = modifier
            .pointerInput(waypoints) {
                detectTapGestures { tap ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    var best: ResolvedWaypoint? = null
                    var bestDist = hitRadiusPx
                    for (wp in waypoints) {
                        val proj = MinimapProjection.projectNorthUp(wp.x, wp.z)
                        val px = proj.clampedU * w
                        val py = proj.clampedV * h
                        val d = hypot((tap.x - px).toDouble(), (tap.y - py).toDouble()).toFloat()
                        if (d < bestDist) {
                            bestDist = d
                            best = wp
                        }
                    }
                    if (best != null) {
                        onSelectWaypoint(best.id)
                    }
                }
            }
            .testTag("expanded_map_canvas"),
    ) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }

        VillageMinimapCanvas(
            playerX = hud.posX,
            playerZ = hud.posZ,
            yawDegrees = hud.yawDegrees,
            bikeX = hud.bikeX,
            bikeZ = hud.bikeZ,
            isRidingBike = hud.isRidingBike,
            npcDots = hud.npcDots,
            activeWaypoint = activeWaypoint,
            readyWaypointIds = readyIds,
            chickenBuilt = chickenBuilt,
            cowBuilt = cowBuilt,
            isExpanded = true,
            viewHalfSpan = viewHalfSpan,
            modifier = Modifier.fillMaxSize(),
        )

        // Subtle locked-zone fog badges in 4x World view
        if (viewHalfSpan > MinimapProjection.FULL_VILLAGE_HALF_SPAN) {
            for (def in ZoneCatalog.definitions) {
                if (def.zoneId == ZoneIds.CORE_VILLAGE) continue
                val unlocked = zoneUnlocks[def.zoneId]?.isUnlocked == true
                if (!unlocked) {
                    val cx = (def.minX + def.maxX) * 0.5f
                    val cz = (def.minZ + def.maxZ) * 0.5f
                    val px = ((cx / viewHalfSpan) * 0.5f + 0.5f) * widthPx
                    val py = ((cz / viewHalfSpan) * 0.5f + 0.5f) * heightPx
                    Surface(
                        modifier = Modifier
                            .offset { IntOffset((px - 14.dp.toPx()).roundToInt(), (py - 14.dp.toPx()).roundToInt()) }
                            .size(28.dp),
                        shape = CircleShape,
                        color = colors.surfaceContainerHighest.copy(alpha = 0.88f),
                        contentColor = colors.onSurface,
                        border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.7f)),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = stringResource(zoneTitleRes(def.zoneId)),
                                tint = colors.tertiary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        // Visual pin badges positioned at each landmark's projected North-Up coordinate
        for (wp in waypoints) {
            val proj = MinimapProjection.projectNorthUp(wp.x, wp.z, viewHalfSpan = viewHalfSpan)
            if (!proj.isInside) continue
            val ox = (proj.u * widthPx - pinHalfPx).roundToInt()
            val oy = (proj.v * heightPx - pinHalfPx).roundToInt()
            val bgColor = when {
                wp.isActive -> colors.tertiary
                wp.isDynamic -> colors.surface.copy(alpha = 0.94f)
                else -> colors.surfaceContainerHigh.copy(alpha = 0.92f)
            }
            val borderColor = when {
                wp.isActive -> colors.onSurface
                wp.isDynamic -> WaterAqua
                wp.hasReadyBadge -> colors.tertiary
                else -> colors.outline.copy(alpha = 0.85f)
            }
            val iconTint = if (wp.isActive) colors.onTertiary else waypointTintFor(wp.category)

            Box(
                modifier = Modifier
                    .offset { IntOffset(ox, oy) }
                    .size(pinSizeDp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = bgColor,
                    border = BorderStroke(if (wp.isActive) 1.6.dp else 1.dp, borderColor),
                    modifier = Modifier.size(if (wp.isActive) 24.dp else 21.dp),
                    shadowElevation = if (wp.isActive) 4.dp else 1.dp,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = waypointIconFor(wp.id),
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(if (wp.isActive) 14.dp else 12.dp),
                        )
                    }
                }
                if (wp.hasReadyBadge && !wp.isActive) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(colors.tertiary),
                    )
                }
            }
        }

        // Crisp inner frame border
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(16.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.65f)),
        ) {}
    }
}

@Composable
private fun ActiveDestinationBanner(
    activeWaypoint: ResolvedWaypoint?,
    isBengali: Boolean,
    onClear: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("expanded_map_active_banner"),
        shape = RoundedCornerShape(14.dp),
        color = if (activeWaypoint != null) {
            colors.tertiaryContainer.copy(alpha = 0.72f)
        } else {
            colors.surfaceVariant.copy(alpha = 0.45f)
        },
        contentColor = if (activeWaypoint != null) colors.onTertiaryContainer else colors.onSurface,
        border = BorderStroke(
            1.dp,
            if (activeWaypoint != null) {
                colors.tertiary.copy(alpha = 0.72f)
            } else {
                colors.outlineVariant.copy(alpha = 0.55f)
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (activeWaypoint != null) Icons.Default.Navigation else Icons.Default.LocationOn,
                contentDescription = null,
                tint = if (activeWaypoint != null) colors.tertiary else colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.map_active_destination_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
                if (activeWaypoint != null) {
                    val distText = stringResource(
                        R.string.map_distance_meters,
                        formatNumberLocalized(MinimapProjection.roundedMeters(activeWaypoint.distanceMeters), isBengali),
                    )
                    Text(
                        text = "${stringResource(waypointNameRes(activeWaypoint.id))} • $distText",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onTertiaryContainer,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.map_no_destination),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (activeWaypoint != null) {
                TextButton(
                    onClick = onClear,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("expanded_map_clear_button"),
                ) {
                    Text(
                        text = stringResource(R.string.map_action_clear),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.tertiary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun WaypointListRow(
    waypoint: ResolvedWaypoint,
    isBengali: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val name = stringResource(waypointNameRes(waypoint.id))
    val distText = stringResource(
        R.string.map_distance_meters,
        formatNumberLocalized(MinimapProjection.roundedMeters(waypoint.distanceMeters), isBengali),
    )
    val rowDesc = stringResource(R.string.cd_map_pin, name, distText)

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { contentDescription = rowDesc }
            .testTag("map_waypoint_row_${waypoint.id}"),
        shape = RoundedCornerShape(12.dp),
        color = if (waypoint.isActive) {
            colors.primaryContainer.copy(alpha = 0.85f)
        } else {
            colors.surfaceContainerHigh.copy(alpha = 0.62f)
        },
        contentColor = if (waypoint.isActive) colors.onPrimaryContainer else colors.onSurface,
        border = BorderStroke(
            1.dp,
            when {
                waypoint.isActive -> colors.tertiary.copy(alpha = 0.82f)
                waypoint.isDynamic -> WaterAqua.copy(alpha = 0.50f)
                else -> colors.outlineVariant.copy(alpha = 0.45f)
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = if (waypoint.isActive) colors.tertiary else colors.surfaceVariant.copy(alpha = 0.82f),
                contentColor = if (waypoint.isActive) colors.onTertiary else colors.onSurface,
                modifier = Modifier.size(30.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = waypointIconFor(waypoint.id),
                        contentDescription = null,
                        tint = if (waypoint.isActive) colors.onTertiary else waypointTintFor(waypoint.category),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                color = if (waypoint.isActive) colors.onPrimaryContainer else colors.onSurface,
                fontWeight = if (waypoint.isActive) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (waypoint.hasReadyBadge) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colors.tertiaryContainer,
                    border = BorderStroke(0.75.dp, colors.tertiary.copy(alpha = 0.65f)),
                ) {
                    Text(
                        text = stringResource(R.string.map_ready_tag),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onTertiaryContainer,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = distText,
                style = MaterialTheme.typography.labelMedium,
                color = if (waypoint.isActive) colors.tertiary else colors.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MapLegendRow() {
    val colors = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LegendDot(color = colors.onSurface, label = stringResource(R.string.map_legend_you))
        LegendDot(color = WaterAqua, label = stringResource(R.string.map_legend_bike))
        LegendDot(color = colors.onPrimaryContainer, label = stringResource(R.string.map_legend_villager))
        LegendDot(color = colors.tertiary, label = stringResource(R.string.map_legend_ready))
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(0.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun ExpansionZoneCard(
    zone: ZoneDefinition,
    unlocked: Boolean,
    moneyTaka: Long,
    mainHouseLevel: Int,
    isBengali: Boolean,
    onUnlock: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val meetsHouse = mainHouseLevel >= zone.requiredHouseLevel
    val canAfford = moneyTaka >= zone.costTaka
    val canUnlock = !unlocked && meetsHouse && canAfford

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("zone_card_${zone.zoneId}"),
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerLow.copy(alpha = 0.92f),
        contentColor = colors.onSurface,
        border = BorderStroke(
            1.dp,
            if (unlocked) colors.primary.copy(alpha = 0.65f) else colors.outline.copy(alpha = 0.45f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(zoneTitleRes(zone.zoneId)),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (unlocked) Icons.Default.CheckCircle else Icons.Default.Lock,
                    contentDescription = stringResource(
                        if (unlocked) R.string.zone_status_unlocked else R.string.zone_status_locked,
                    ),
                    tint = if (unlocked) colors.primary else colors.tertiary,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = stringResource(zoneDescRes(zone.zoneId)),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (unlocked) {
                Text(
                    text = stringResource(R.string.zone_status_unlocked),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            } else {
                if (!meetsHouse) {
                    Text(
                        text = stringResource(
                            R.string.zone_req_house_level,
                            formatNumberLocalized(zone.requiredHouseLevel, isBengali),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.error,
                    )
                }
                Button(
                    onClick = onUnlock,
                    enabled = canUnlock,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("unlock_zone_${zone.zoneId}"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.tertiary,
                        contentColor = colors.onTertiary,
                    ),
                ) {
                    Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            R.string.zone_action_unlock,
                            InfiniteProgressionEngine.compactAmountLabel(zone.costTaka, isBengali),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

