package com.example.domain

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

object WaypointIds {
    const val HOME = "home"
    const val KITCHEN = "kitchen"
    const val FARMLAND = "farmland"
    const val POND = "pond"
    const val CHICKEN_SHELTER = "chicken_shelter"
    const val COW_SHED = "cow_shed"
    const val TEA_STALL = "tea_stall"
    const val MARKET = "market"
    const val MOSQUE = "mosque"
    const val SCHOOL = "school"
    const val FUEL_PUMP = "fuel_pump"
    const val MELA_GROUND = "mela_ground"
    const val RIVER_VIEWPOINT = "river_viewpoint"
    const val BIKE = "bike"
    const val UNION_GANJ = "union_ganj"
    const val RIVER_PORT_CHAR = "river_port_char"
    const val DISTRICT_TOWN = "district_town"
    const val RICE_MILL = "rice_mill"
    const val ORCHARD_STORE = "orchard_store"
    const val FISHERY_OFFICE = "fishery_office"
}

enum class WaypointCategory {
    VEHICLE,
    HOME,
    FARM,
    WATER,
    LIVESTOCK,
    VILLAGE,
}

data class VillageWaypointDefinition(
    val id: String,
    val category: WaypointCategory,
    val x: Float,
    val z: Float,
    val isDynamic: Boolean = false,
)

data class ResolvedWaypoint(
    val definition: VillageWaypointDefinition,
    val x: Float,
    val z: Float,
    val distanceMeters: Float,
    val isActive: Boolean = false,
    val hasReadyBadge: Boolean = false,
) {
    val id: String get() = definition.id
    val category: WaypointCategory get() = definition.category
    val isDynamic: Boolean get() = definition.isDynamic
}

/**
 * Lightweight immutable snapshot of a villager's 2D map position.
 * Kept as a data class (rather than a primitive array) so [SimulationHudSnapshot]
 * preserves structural equality.
 */
data class MinimapNpcDot(
    val id: String,
    val x: Float,
    val z: Float,
    val isStationary: Boolean = false,
    val isWorker: Boolean = false,
)

/**
 * Normalized North-Up map coordinates where (0, 0) is North-West (top-left)
 * and (1, 1) is South-East (bottom-right).
 * [edgeAngleDeg] rotates an upward-pointing chevron toward the target (0 = North, 90 = East).
 */
data class ProjectedMapPoint(
    val u: Float,
    val v: Float,
    val clampedU: Float,
    val clampedV: Float,
    val isInside: Boolean,
    val edgeAngleDeg: Float,
)

/**
 * Curated offline catalog of navigable village landmarks plus the player's dynamic motorbike pin.
 * Coordinates stay aligned with [com.example.engine.world.VillageLayout] walkable approaches
 * so arriving on foot or by motorbike cleanly clears the active waypoint.
 */
object WaypointCatalog {
    const val ARRIVAL_RADIUS_METERS = 3.5f

    val bikeDefinition = VillageWaypointDefinition(
        id = WaypointIds.BIKE,
        category = WaypointCategory.VEHICLE,
        x = 0f,
        z = 0f,
        isDynamic = true,
    )

    val staticLandmarks: List<VillageWaypointDefinition> = listOf(
        VillageWaypointDefinition(WaypointIds.HOME, WaypointCategory.HOME, -3.5f, 23.7f),
        VillageWaypointDefinition(WaypointIds.KITCHEN, WaypointCategory.HOME, -10.0f, 21.8f),
        VillageWaypointDefinition(WaypointIds.FARMLAND, WaypointCategory.FARM, -13.9f, 1.7f),
        VillageWaypointDefinition(WaypointIds.POND, WaypointCategory.WATER, 7.2f, 8.8f),
        VillageWaypointDefinition(WaypointIds.CHICKEN_SHELTER, WaypointCategory.LIVESTOCK, 10.5f, 20.2f),
        VillageWaypointDefinition(WaypointIds.COW_SHED, WaypointCategory.LIVESTOCK, 14.4f, 24.5f),
        VillageWaypointDefinition(WaypointIds.TEA_STALL, WaypointCategory.VILLAGE, 8.2f, -27.2f),
        VillageWaypointDefinition(WaypointIds.MARKET, WaypointCategory.VILLAGE, 15.2f, -27.2f),
        VillageWaypointDefinition(WaypointIds.MOSQUE, WaypointCategory.VILLAGE, -0.5f, -29.0f),
        VillageWaypointDefinition(WaypointIds.SCHOOL, WaypointCategory.VILLAGE, -17.8f, -27.8f),
        VillageWaypointDefinition(WaypointIds.FUEL_PUMP, WaypointCategory.VEHICLE, 50.0f, -53.0f),
        VillageWaypointDefinition(WaypointIds.MELA_GROUND, WaypointCategory.VILLAGE, -51.5f, -49.0f),
        VillageWaypointDefinition(WaypointIds.RIVER_VIEWPOINT, WaypointCategory.WATER, -52.5f, -7.5f),
    )

    val expansionLandmarks: List<VillageWaypointDefinition> = listOf(
        VillageWaypointDefinition(WaypointIds.UNION_GANJ, WaypointCategory.VILLAGE, 98.0f, -25.0f),
        VillageWaypointDefinition(WaypointIds.RIVER_PORT_CHAR, WaypointCategory.WATER, -96.0f, 88.0f),
        VillageWaypointDefinition(WaypointIds.DISTRICT_TOWN, WaypointCategory.VILLAGE, 0.0f, -112.0f),
        VillageWaypointDefinition(WaypointIds.RICE_MILL, WaypointCategory.FARM, -96.0f, 88.0f),
        VillageWaypointDefinition(WaypointIds.ORCHARD_STORE, WaypointCategory.FARM, -112.0f, 98.0f),
        VillageWaypointDefinition(WaypointIds.FISHERY_OFFICE, WaypointCategory.WATER, -78.0f, 108.0f),
    )

    val allDefinitions: List<VillageWaypointDefinition> = listOf(bikeDefinition) + staticLandmarks

    private val byIdMap: Map<String, VillageWaypointDefinition> =
        (allDefinitions + expansionLandmarks).associateBy { it.id }

    fun byId(id: String?): VillageWaypointDefinition? {
        if (id.isNullOrBlank()) return null
        return byIdMap[id.trim()]
    }

    fun normalizeId(raw: String?): String {
        val def = byId(raw) ?: return ""
        return def.id
    }

    fun resolve(
        id: String?,
        playerX: Float,
        playerZ: Float,
        bikeX: Float,
        bikeZ: Float,
        isRidingBike: Boolean = false,
        activeId: String = "",
        readyIds: Set<String> = emptySet(),
    ): ResolvedWaypoint? {
        val def = byId(id) ?: return null
        if (def.isDynamic && isRidingBike) return null
        val tx = if (def.isDynamic) bikeX else def.x
        val tz = if (def.isDynamic) bikeZ else def.z
        if (!tx.isFinite() || !tz.isFinite()) return null
        val dist = MinimapProjection.distance2D(playerX, playerZ, tx, tz)
        return ResolvedWaypoint(
            definition = def,
            x = tx,
            z = tz,
            distanceMeters = dist,
            isActive = activeId.isNotEmpty() && activeId == def.id,
            hasReadyBadge = def.id in readyIds,
        )
    }

    fun resolveAllForList(
        playerX: Float,
        playerZ: Float,
        bikeX: Float,
        bikeZ: Float,
        isRidingBike: Boolean,
        activeId: String,
        readyIds: Set<String> = emptySet(),
        includeExpansionLandmarks: Boolean = false,
    ): List<ResolvedWaypoint> {
        val bike = if (!isRidingBike) {
            resolve(WaypointIds.BIKE, playerX, playerZ, bikeX, bikeZ, false, activeId, readyIds)
        } else {
            null
        }
        val pool = if (includeExpansionLandmarks) staticLandmarks + expansionLandmarks else staticLandmarks
        val landmarks = pool.mapNotNull { def ->
            resolve(def.id, playerX, playerZ, bikeX, bikeZ, isRidingBike, activeId, readyIds)
        }.sortedWith(
            compareByDescending<ResolvedWaypoint> { it.isActive }
                .thenBy { it.distanceMeters },
        )
        return if (bike != null) listOf(bike) + landmarks else landmarks
    }

    fun hasArrived(distanceMeters: Float, radiusMeters: Float = ARRIVAL_RADIUS_METERS): Boolean {
        if (!distanceMeters.isFinite() || !radiusMeters.isFinite() || radiusMeters <= 0f) return false
        return distanceMeters <= radiusMeters
    }
}

/**
 * Pure North-Up coordinate math shared by the corner minimap and the expanded village map.
 * World convention: -Z = North (top), +Z = South (bottom), +X = East (right), -X = West (left).
 * Parameterized by [viewHalfSpan] so future map expansions (e.g. Step 5) reuse the exact same math.
 */
object MinimapProjection {
    const val DEFAULT_PADDING_METERS = 1.5f
    const val FULL_VILLAGE_HALF_SPAN = VillageConstants.PLAYABLE_HALF_BOUND + DEFAULT_PADDING_METERS
    private const val EDGE_MARGIN = 0.055f

    fun projectNorthUp(
        worldX: Float,
        worldZ: Float,
        centerX: Float = 0f,
        centerZ: Float = 0f,
        viewHalfSpan: Float = FULL_VILLAGE_HALF_SPAN,
    ): ProjectedMapPoint {
        if (!worldX.isFinite() || !worldZ.isFinite() || !centerX.isFinite() || !centerZ.isFinite() || !viewHalfSpan.isFinite()) {
            return ProjectedMapPoint(0.5f, 0.5f, 0.5f, 0.5f, isInside = false, edgeAngleDeg = 0f)
        }
        val safeSpan = viewHalfSpan.coerceAtLeast(1f)
        val dx = (worldX - centerX) / safeSpan
        val dz = (worldZ - centerZ) / safeSpan
        val u = 0.5f + dx * 0.5f
        val v = 0.5f + dz * 0.5f
        val inside = u in 0f..1f && v in 0f..1f
        val clampedU = u.coerceIn(EDGE_MARGIN, 1f - EDGE_MARGIN)
        val clampedV = v.coerceIn(EDGE_MARGIN, 1f - EDGE_MARGIN)
        val angleRad = atan2(dz.toDouble(), dx.toDouble())
        val angleDeg = ((((angleRad * 180.0 / PI).toFloat() + 90f) % 360f) + 360f) % 360f
        return ProjectedMapPoint(
            u = u,
            v = v,
            clampedU = clampedU,
            clampedV = clampedV,
            isInside = inside,
            edgeAngleDeg = if (angleDeg.isFinite()) angleDeg else 0f,
        )
    }

    /**
     * Converts player world yaw into clockwise degrees for a North-Up chevron icon whose 0° points UP.
     * Forward vector is (sin(yaw), 0, cos(yaw)): yaw 180° = North (0°), 90° = East (90°),
     * 0° = South (180°), 270° = West (270°).
     */
    fun playerArrowRotationDegrees(yawDegrees: Float): Float {
        if (!yawDegrees.isFinite()) return 0f
        val normalized = (((180f - yawDegrees) % 360f) + 360f) % 360f
        return if (normalized == 360f) 0f else normalized
    }

    fun distance2D(ax: Float, az: Float, bx: Float, bz: Float): Float {
        if (!ax.isFinite() || !az.isFinite() || !bx.isFinite() || !bz.isFinite()) return 0f
        val d = hypot((bx - ax).toDouble(), (bz - az).toDouble()).toFloat()
        return if (d.isFinite() && d >= 0f) d else 0f
    }

    fun roundedMeters(distanceMeters: Float): Int {
        if (!distanceMeters.isFinite() || distanceMeters <= 0f) return 0
        return distanceMeters.roundToInt()
    }
}
