package com.example.engine.world

import com.example.domain.VillageConstants
import com.example.domain.ZoneCatalog
import com.example.domain.ZoneIds
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

data class ChunkCoord(val cx: Int, val cz: Int)

data class ZoneGate(
    val zoneId: String,
    val x: Float,
    val z: Float,
    val labelKey: String,
)

/**
 * Pure 4x4 chunk streaming & zoned boundary controller covering the 4x-area village map
 * (`[-136m, +136m] x [-136m, +136m]`, 68m chunks).
 *
 * Starter core `[-78.5m, +78.5m]` remains permanently open so legacy saves, ring-road traffic,
 * and existing collision checks stay bit-identical. Outer zones open progressively with Taka.
 */
object ChunkStreamingEngine {
    const val GRID_COUNT = 4
    const val CHUNK_SIZE = ZoneCatalog.CHUNK_SIZE_METERS // 68.0f
    const val WORLD_HALF_4X = ZoneCatalog.WORLD_HALF_EXTENT_4X // 136.0f
    const val SAFE_EDGE_PADDING = 4.0f
    const val PLAYABLE_HALF_4X = WORLD_HALF_4X - SAFE_EDGE_PADDING // 132.0f
    const val DEFAULT_HYSTERESIS_METERS = 8.0f

    val zoneGates: List<ZoneGate> = listOf(
        ZoneGate(ZoneIds.NORTH_SCHOOL_CLINIC, 0.0f, -68.0f, "zone_north_school_clinic"),
        ZoneGate(ZoneIds.EAST_MEGA_HAAT, 68.0f, -25.0f, "zone_east_mega_haat"),
        ZoneGate(ZoneIds.SW_AGRO_HUB, -68.0f, 40.0f, "zone_sw_agro_hub"),
    )

    fun worldToChunk(x: Float, z: Float): ChunkCoord {
        val cx = floor((x + WORLD_HALF_4X) / CHUNK_SIZE).toInt().coerceIn(0, GRID_COUNT - 1)
        val cz = floor((z + WORLD_HALF_4X) / CHUNK_SIZE).toInt().coerceIn(0, GRID_COUNT - 1)
        return ChunkCoord(cx, cz)
    }

    fun chunkBounds(coord: ChunkCoord): AabbCollider {
        val minX = -WORLD_HALF_4X + coord.cx * CHUNK_SIZE
        val minZ = -WORLD_HALF_4X + coord.cz * CHUNK_SIZE
        return AabbCollider(minX, -10f, minZ, minX + CHUNK_SIZE, 30f, minZ + CHUNK_SIZE, blocksCamera = false)
    }

    /**
     * Computes which 4x4 chunks remain loaded/active around `(camX, camZ)`.
     * Already-active chunks stay loaded until the camera moves at least [hysteresisMeters]
     * past their nearest 1-ring boundary, preventing rapid load/unload flicker across seams.
     */
    fun computeActiveChunks(
        camX: Float,
        camZ: Float,
        previousActive: Set<ChunkCoord> = emptySet(),
        hysteresisMeters: Float = DEFAULT_HYSTERESIS_METERS,
    ): Set<ChunkCoord> {
        val center = worldToChunk(camX, camZ)
        val active = HashSet<ChunkCoord>(12)
        for (dz in -1..1) {
            for (dx in -1..1) {
                val cx = (center.cx + dx).coerceIn(0, GRID_COUNT - 1)
                val cz = (center.cz + dz).coerceIn(0, GRID_COUNT - 1)
                active.add(ChunkCoord(cx, cz))
            }
        }
        if (hysteresisMeters > 0f && previousActive.isNotEmpty()) {
            val retainRadius = CHUNK_SIZE * 1.5f + hysteresisMeters
            for (chunk in previousActive) {
                if (chunk in active) continue
                val cxCenter = -WORLD_HALF_4X + (chunk.cx + 0.5f) * CHUNK_SIZE
                val czCenter = -WORLD_HALF_4X + (chunk.cz + 0.5f) * CHUNK_SIZE
                if (abs(camX - cxCenter) <= retainRadius && abs(camZ - czCenter) <= retainRadius) {
                    active.add(chunk)
                }
            }
        }
        return active
    }

    /**
     * Maps a world coordinate to its owning expansion [ZoneIds] entry.
     * Inside the starter core/ring buffer (`[-78.5, +78.5]`), always returns [ZoneIds.CORE_VILLAGE].
     */
    fun zoneIdForPosition(x: Float, z: Float): String {
        val coreLimit = VillageConstants.PLAYABLE_HALF_BOUND
        if (abs(x) <= coreLimit && abs(z) <= coreLimit) return ZoneIds.CORE_VILLAGE
        return when {
            z < -coreLimit -> ZoneIds.NORTH_SCHOOL_CLINIC
            x > coreLimit -> ZoneIds.EAST_MEGA_HAAT
            else -> ZoneIds.SW_AGRO_HUB
        }
    }

    fun isPositionUnlocked(x: Float, z: Float, unlockedZones: Set<String>): Boolean {
        val zoneId = zoneIdForPosition(x, z)
        return zoneId == ZoneIds.CORE_VILLAGE || zoneId in unlockedZones
    }

    /**
     * Clamps movement against the 4x world edge and softly blocks entry into locked outer zones
     * while preserving slide-along behavior and leaving starter core `[-78.5, +78.5]` untouched.
     */
    fun clampToUnlockedWorld(
        prevX: Float,
        prevZ: Float,
        desiredX: Float,
        desiredZ: Float,
        unlockedZones: Set<String>,
    ): ResolvedPosition2D {
        val x = desiredX.coerceIn(-PLAYABLE_HALF_4X, PLAYABLE_HALF_4X)
        val z = desiredZ.coerceIn(-PLAYABLE_HALF_4X, PLAYABLE_HALF_4X)
        if (isPositionUnlocked(x, z, unlockedZones)) {
            return ResolvedPosition2D(x, z)
        }
        // Allow sliding along locked zone border axis
        if (isPositionUnlocked(x, prevZ, unlockedZones)) {
            return ResolvedPosition2D(x, prevZ.coerceIn(-PLAYABLE_HALF_4X, PLAYABLE_HALF_4X))
        }
        if (isPositionUnlocked(prevX, z, unlockedZones)) {
            return ResolvedPosition2D(prevX.coerceIn(-PLAYABLE_HALF_4X, PLAYABLE_HALF_4X), z)
        }
        val fallback = VillageConstants.PLAYABLE_HALF_BOUND
        return ResolvedPosition2D(
            x.coerceIn(-fallback, fallback),
            z.coerceIn(-fallback, fallback),
        )
    }

    fun nearbyLockedGate(
        x: Float,
        z: Float,
        unlockedZones: Set<String>,
        radius: Float = 10.5f,
    ): ZoneGate? {
        var best: ZoneGate? = null
        var bestDist = radius
        for (gate in zoneGates) {
            if (gate.zoneId in unlockedZones) continue
            val d = hypot((x - gate.x).toDouble(), (z - gate.z).toDouble()).toFloat()
            if (d <= bestDist) {
                bestDist = d
                best = gate
            }
        }
        return best
    }
}

/**
 * Curated coordinates for Milestone 4 — North High School, Community Health Clinic & Paka Road.
 * All structures reuse existing low-poly GLBs for minimal APK size overhead.
 */
object NorthZoneLayout {
    const val PAKA_ROAD_HALF_WIDTH = 3.0f
    const val PAKA_ROAD_END_Z = -116.0f

    const val SCHOOL_X = -18.0f
    const val SCHOOL_Z = -98.0f

    const val CLINIC_X = 18.0f
    const val CLINIC_Z = -98.0f

    const val BUS_STOP_X = 0.0f
    const val BUS_STOP_Z = -112.0f

    val campusColliders: List<AabbCollider> = listOf(
        AabbCollider.centered(SCHOOL_X, SCHOOL_Z, 14.0f, 6.2f, 5.0f),
        AabbCollider.centered(CLINIC_X, CLINIC_Z, 8.2f, 5.8f, 4.4f),
        AabbCollider.centered(BUS_STOP_X, BUS_STOP_Z, 4.8f, 3.2f, 3.0f),
    )
}

/**
 * Curated coordinates & bonus config for Milestone 5 — East Mega Haat & Wholesale Highway.
 */
object EastHaatLayout {
    const val HIGHWAY_HALF_WIDTH = 3.6f
    const val HIGHWAY_CENTER_Z = -25.0f
    const val HIGHWAY_START_X = 68.0f
    const val HIGHWAY_END_X = 118.0f

    const val HAAT_SHED_NORTH_X = 98.0f
    const val HAAT_SHED_NORTH_Z = -36.0f
    const val HAAT_SHED_SOUTH_X = 98.0f
    const val HAAT_SHED_SOUTH_Z = -14.0f
    const val LIVESTOCK_CORNER_X = 112.0f
    const val LIVESTOCK_CORNER_Z = -12.0f
    const val CNG_STAND_X = 112.0f
    const val CNG_STAND_Z = -34.0f

    const val WHOLESALE_SELL_MULTIPLIER = 1.20

    val colliders: List<AabbCollider> = listOf(
        AabbCollider.centered(HAAT_SHED_NORTH_X, HAAT_SHED_NORTH_Z, 7.6f, 4.6f, 3.6f),
        AabbCollider.centered(HAAT_SHED_SOUTH_X, HAAT_SHED_SOUTH_Z, 7.6f, 4.6f, 3.6f),
        AabbCollider.centered(LIVESTOCK_CORNER_X, LIVESTOCK_CORNER_Z, 5.6f, 4.2f, 3.2f),
        AabbCollider.centered(CNG_STAND_X, CNG_STAND_Z, 5.0f, 3.6f, 3.0f),
    )
}

/**
 * Curated coordinates & bonus config for Milestone 5 — SW Agro Hub, Rice Mill & Orchard.
 */
object SwAgroHubLayout {
    const val ROAD_HALF_WIDTH = 2.8f
    const val ROAD_Z = 40.0f
    const val ROAD_START_X = -68.0f
    const val ROAD_END_X = -96.0f
    const val SPUR_END_Z = 104.0f

    const val RICE_MILL_X = -96.0f
    const val RICE_MILL_Z = 88.0f
    const val ORCHARD_STORE_X = -112.0f
    const val ORCHARD_STORE_Z = 98.0f
    const val FISHERY_OFFICE_X = -78.0f
    const val FISHERY_OFFICE_Z = 108.0f

    const val AGRO_HARVEST_MULTIPLIER = 1.25f

    val colliders: List<AabbCollider> = listOf(
        AabbCollider.centered(RICE_MILL_X, RICE_MILL_Z, 8.6f, 6.0f, 4.8f),
        AabbCollider.centered(ORCHARD_STORE_X, ORCHARD_STORE_Z, 6.8f, 5.0f, 4.0f),
        AabbCollider.centered(FISHERY_OFFICE_X, FISHERY_OFFICE_Z, 6.0f, 4.2f, 3.4f),
    )
}

