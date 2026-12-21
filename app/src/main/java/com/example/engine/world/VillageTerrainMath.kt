package com.example.engine.world

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class GroundSurface {
    WOOD,
    BRICK,
    MUD,
    GRASS,
}

/**
 * Deterministic terrain elevation, bridge deck, ghat, and water depth math.
 * The [terrainHeight] formula MUST remain identical to tools/generate_starter_assets.py
 * so character feet, buildings, and camera collision align seamlessly with village_terrain.glb.
 */
object VillageTerrainMath {
    const val POND_CENTER_X = 18.0f
    const val POND_CENTER_Z = 10.0f
    const val POND_RX = 10.5f
    const val POND_RZ = 8.0f
    const val POND_WATER_Y = -0.26f

    const val CANAL_WATER_Y = -0.34f
    const val BRIDGE_CENTER_X = 0.0f
    const val BRIDGE_CENTER_Z = -16.5f
    const val BRIDGE_HALF_WIDTH = 1.08f
    const val BRIDGE_HALF_LENGTH = 3.85f
    const val BRIDGE_ARCH_HEIGHT = 0.48f

    const val GHAT_X = 7.6f
    const val GHAT_Z = 8.8f

    const val RING_ROAD_HALF = 68.0f
    const val RING_ROAD_HALF_WIDTH = 2.45f
    const val RING_ROAD_CORNER_RADIUS = 10.0f
    const val EAST_CULVERT_X = 68.0f
    const val WEST_CULVERT_X = -68.0f
    val EAST_CULVERT_Z: Float = canalCenterZ(EAST_CULVERT_X)
    val WEST_CULVERT_Z: Float = canalCenterZ(WEST_CULVERT_X)
    const val CULVERT_HALF_WIDTH = 2.55f
    const val CULVERT_FLAT_HALF = 3.8f
    const val CULVERT_HALF_LENGTH = 5.4f
    const val CULVERT_DECK_HEIGHT = 0.56f
    const val CULVERT_RAMP_END_HEIGHT = 0.04f

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun canalCenterZ(x: Float): Float = -16.5f + 1.8f * sin(x * 0.085f)

    fun terrainHeight(x: Float, z: Float): Float {
        val distCore = max(abs(x), abs(z) - 4.0f)
        val undulMask = smoothstep(22.0f, 42.0f, distCore)
        var h = (0.16f * sin(x * 0.11f) * cos(z * 0.09f) + 0.08f * cos((x + z) * 0.07f)) * undulMask

        // Pond basin + gentle earthen berm
        val px = (x - POND_CENTER_X) / POND_RX
        val pz = (z - POND_CENTER_Z) / POND_RZ
        val pd = sqrt(px * px + pz * pz)
        if (pd < 1.38f) {
            var berm = exp(-((pd - 1.08f) / 0.15f).let { it * it }) * 0.36f
            val ghatDist = hypot(x - 7.8f, z - 9.0f)
            berm *= smoothstep(1.6f, 4.2f, ghatDist)
            val pit = (1.0f - smoothstep(0.45f, 0.98f, pd)) * 2.15f
            h += berm - pit
        }

        // Small winding northern canal
        val cz = canalCenterZ(x)
        val cd = abs(z - cz)
        if (cd < 4.8f) {
            var cBerm = exp(-((cd - 3.6f) / 0.65f).let { it * it }) * 0.18f
            cBerm *= smoothstep(1.8f, 4.5f, abs(x))
            val cPit = (1.0f - smoothstep(1.1f, 3.1f, cd)) * 1.35f
            h += cBerm - cPit
        }

        // Perimeter tree-lined embankment ([-42, +42] core stays bit-identical)
        val edge = max(abs(x), abs(z))
        if (edge > 82.0f) {
            h += smoothstep(82.0f, 110.0f, edge) * 3.4f
        }
        return h
    }

    fun isOnBridge(x: Float, z: Float): Boolean =
        abs(x - BRIDGE_CENTER_X) <= BRIDGE_HALF_WIDTH &&
            abs(z - BRIDGE_CENTER_Z) <= BRIDGE_HALF_LENGTH

    fun bridgeDeckHeight(z: Float): Float {
        val t = ((z - (BRIDGE_CENTER_Z - BRIDGE_HALF_LENGTH)) / (BRIDGE_HALF_LENGTH * 2f)).coerceIn(0f, 1f)
        return sin(t * PI.toFloat()) * BRIDGE_ARCH_HEIGHT + 0.12f
    }

    fun isOnEastCulvertBridge(x: Float, z: Float): Boolean =
        abs(x - EAST_CULVERT_X) <= CULVERT_HALF_WIDTH &&
            abs(z - EAST_CULVERT_Z) <= CULVERT_HALF_LENGTH

    fun isOnWestCulvertBridge(x: Float, z: Float): Boolean =
        abs(x - WEST_CULVERT_X) <= CULVERT_HALF_WIDTH &&
            abs(z - WEST_CULVERT_Z) <= CULVERT_HALF_LENGTH

    fun isOnCulvertBridge(x: Float, z: Float): Boolean =
        isOnEastCulvertBridge(x, z) || isOnWestCulvertBridge(x, z)

    fun isOnAnyBridge(x: Float, z: Float): Boolean =
        isOnBridge(x, z) || isOnCulvertBridge(x, z)

    fun culvertDeckHeight(z: Float, centerZ: Float): Float {
        val dz = abs(z - centerZ)
        if (dz <= CULVERT_FLAT_HALF) return CULVERT_DECK_HEIGHT
        val rampLen = (CULVERT_HALF_LENGTH - CULVERT_FLAT_HALF).coerceAtLeast(0.01f)
        val t = ((dz - CULVERT_FLAT_HALF) / rampLen).coerceIn(0f, 1f)
        return CULVERT_DECK_HEIGHT + (CULVERT_RAMP_END_HEIGHT - CULVERT_DECK_HEIGHT) * t
    }

    /**
     * True inside the paved ±68m rounded-rectangle ring road, E/W main-road connectors,
     * or the three landmark service spurs (always false inside the [-42, +42] core).
     */
    fun isOnRingRoad(x: Float, z: Float, extraHalfWidth: Float = 0f): Boolean {
        if (max(abs(x), abs(z)) <= 42.0f) return false
        val hw = RING_ROAD_HALF_WIDTH + extraHalfWidth
        val inner = RING_ROAD_HALF - RING_ROAD_CORNER_RADIUS
        val dx = abs(x) - inner
        val dz = abs(z) - inner
        val sdf = hypot(max(dx, 0f), max(dz, 0f)) + min(max(dx, dz), 0f) - RING_ROAD_CORNER_RADIUS
        if (abs(sdf) <= hw) return true
        if (abs(x) in 42.0f..RING_ROAD_HALF && abs(z + 25.0f) <= 1.90f + extraHalfWidth) return true
        if (abs(x - VillageLayout.FUEL_PUMP_X) <= 2.10f + extraHalfWidth && z in -RING_ROAD_HALF..-59.5f) return true
        if (abs(x - VillageLayout.MELA_PLAZA_X) <= 2.00f + extraHalfWidth && z in -RING_ROAD_HALF..-60.5f) return true
        if (x in -RING_ROAD_HALF..-55.5f && abs(z - VillageLayout.RIVER_VIEWPOINT_Z) <= 1.50f + extraHalfWidth) return true
        return false
    }

    fun getWalkableHeight(x: Float, z: Float): Float {
        var h = terrainHeight(x, z)
        if (isOnBridge(x, z)) {
            h = max(h, bridgeDeckHeight(z))
        }
        // Pond ghat steps facing east (+X)
        if (x in (GHAT_X - 0.4f)..(GHAT_X + 2.2f) && abs(z - GHAT_Z) <= 1.35f) {
            val stepT = ((x - (GHAT_X - 0.3f)) / 2.4f).coerceIn(0f, 1f)
            val stepY = 0.08f - stepT * 0.85f
            h = max(h, stepY)
        }
        // Subtle road/courtyard lift so shoes rest on top of the road strip
        if (z in -26.8f..-23.2f || (x in -11.5f..4.5f && z in 11.5f..24.5f)) {
            h += 0.045f
        }
        // Raised alluvial crop plot beds (matches BED_Y_OFFSET + slab height in FarmPlotRenderer)
        if (x in -18.3f..-9.5f && z in -5.2f..8.6f) {
            val plots = VillageLayout.cropPlotPositions
            for (i in plots.indices) {
                val p = plots[i]
                if (abs(x - p.first) <= 1.85f && abs(z - p.second) <= 1.25f) {
                    h = max(h, terrainHeight(x, z) + 0.09f)
                    break
                }
            }
        }
        // Outer ring-road, culvert decks, and landmark aprons (guarded to preserve [-42, +42] parity)
        if (max(abs(x), abs(z)) > 42.0f) {
            when {
                isOnEastCulvertBridge(x, z) -> h = max(h, culvertDeckHeight(z, EAST_CULVERT_Z))
                isOnWestCulvertBridge(x, z) -> h = max(h, culvertDeckHeight(z, WEST_CULVERT_Z))
                z !in -26.8f..-23.2f && isOnRingRoad(x, z) -> h += 0.048f
            }
            if (abs(x - VillageLayout.FUEL_PUMP_X) <= 5.4f && abs(z - VillageLayout.FUEL_PUMP_Z) <= 4.4f) {
                h = max(h, terrainHeight(VillageLayout.FUEL_PUMP_X, VillageLayout.FUEL_PUMP_Z) + 0.08f)
            }
            if (hypot(x - VillageLayout.MELA_PLAZA_X, z - VillageLayout.MELA_PLAZA_Z) <= 8.2f) {
                h = max(h, terrainHeight(VillageLayout.MELA_PLAZA_X, VillageLayout.MELA_PLAZA_Z) + 0.10f)
            }
            if (abs(x - VillageLayout.RIVER_VIEWPOINT_X) <= 3.6f && abs(z - VillageLayout.RIVER_VIEWPOINT_Z) <= 2.2f) {
                h = max(h, terrainHeight(VillageLayout.RIVER_VIEWPOINT_X, VillageLayout.RIVER_VIEWPOINT_Z) + 0.36f)
            }
        }
        return h
    }

    /**
     * Blocks walking directly into deep pond or canal water while allowing the ghat steps and bridge.
     */
    fun isBlockedByDeepWater(x: Float, z: Float): Boolean {
        if (isOnAnyBridge(x, z)) return false
        val px = (x - POND_CENTER_X) / POND_RX
        val pz = (z - POND_CENTER_Z) / POND_RZ
        val pd = sqrt(px * px + pz * pz)
        if (pd < 0.88f) return true
        val cd = abs(z - canalCenterZ(x))
        if (cd < 2.25f) return true
        return min(terrainHeight(x, z), 0f) < -0.52f
    }

    /**
     * Classifies the walkable ground material matching tools/generate_starter_assets.py roads,
     * courtyard, bamboo bridge, ghat steps, and playable farmland beds (zero allocations).
     */
    fun surfaceAt(x: Float, z: Float): GroundSurface {
        if (isOnBridge(x, z)) return GroundSurface.WOOD

        // Pond ghat masonry steps, main northern brick road, and north bridge brick connector
        if (x in (GHAT_X - 0.5f)..(GHAT_X + 2.3f) && abs(z - GHAT_Z) <= 1.45f) return GroundSurface.BRICK
        if (z in -26.75f..-23.25f && x in -44.2f..44.2f) return GroundSurface.BRICK
        if (abs(x) <= 1.25f && z in -24.7f..-19.8f) return GroundSurface.BRICK
        if (isOnCulvertBridge(x, z) || isOnRingRoad(x, z)) return GroundSurface.BRICK
        if (abs(x - VillageLayout.FUEL_PUMP_X) <= 5.4f && abs(z - VillageLayout.FUEL_PUMP_Z) <= 4.4f) return GroundSurface.BRICK
        if (hypot(x - VillageLayout.MELA_PLAZA_X, z - VillageLayout.MELA_PLAZA_Z) <= 8.2f) return GroundSurface.BRICK
        if (abs(x - VillageLayout.RIVER_VIEWPOINT_X) <= 3.6f && abs(z - VillageLayout.RIVER_VIEWPOINT_Z) <= 2.2f) return GroundSurface.BRICK

        // Compacted earthen courtyard (uthan)
        if (x in -11.5f..4.5f && z in 11.5f..24.5f) return GroundSurface.MUD
        // Muddy village lanes and branches
        if (abs(x) <= 1.25f && z in -13.2f..12.7f) return GroundSurface.MUD
        if (x in -0.5f..7.8f && abs(z - 8.8f) <= 1.05f) return GroundSurface.MUD
        if (x in -16.2f..0.5f && abs(z - 3.0f) <= 1.05f) return GroundSurface.MUD
        if (x in -0.5f..16.2f && abs(z + 8.5f) <= 0.9f) return GroundSurface.MUD
        if (distSqToSegment(x, z, 0f, 18f, 11.5f, 22f) <= 1.0f) return GroundSurface.MUD
        // Playable 8-bed farmland patch
        if (x in -18.5f..-9.3f && z in -5.5f..8.9f) return GroundSurface.MUD

        return GroundSurface.GRASS
    }

    /**
     * True inside the graded North connector paka road leading to the High School & Health Clinic.
     * Always false inside the starter `[-68, +68]` village core.
     */
    fun isOnNorthPakaRoad(x: Float, z: Float): Boolean =
        z in NorthZoneLayout.PAKA_ROAD_END_Z..-RING_ROAD_HALF &&
            abs(x) <= NorthZoneLayout.PAKA_ROAD_HALF_WIDTH

    /**
     * True on the leveled campus terrace for North High School, Community Health Clinic & Bus Stop.
     */
    fun isOnNorthCampusTerrace(x: Float, z: Float): Boolean =
        z in -118.0f..-88.0f && abs(x) <= 28.0f

    /**
     * True inside the wide East asphalt connector highway leading to the Mega Haat.
     */
    fun isOnEastAsphaltHighway(x: Float, z: Float): Boolean =
        x in EastHaatLayout.HIGHWAY_START_X..EastHaatLayout.HIGHWAY_END_X &&
            abs(z - EastHaatLayout.HIGHWAY_CENTER_Z) <= EastHaatLayout.HIGHWAY_HALF_WIDTH

    /**
     * True on the leveled Mega Haat wholesale market & CNG stand terrace.
     */
    fun isOnEastHaatTerrace(x: Float, z: Float): Boolean =
        x in 86.0f..122.0f && z in -46.0f..-4.0f

    /**
     * True inside the SW Agro Hub connector road.
     */
    fun isOnSwAgroRoad(x: Float, z: Float): Boolean =
        (x in SwAgroHubLayout.ROAD_END_X..SwAgroHubLayout.ROAD_START_X && abs(z - SwAgroHubLayout.ROAD_Z) <= SwAgroHubLayout.ROAD_HALF_WIDTH) ||
            (abs(x - SwAgroHubLayout.ROAD_END_X) <= SwAgroHubLayout.ROAD_HALF_WIDTH && z in SwAgroHubLayout.ROAD_Z..SwAgroHubLayout.SPUR_END_Z)

    /**
     * True on the leveled SW Agro Hub terrace (Rice Mill, Orchard & Fishery Office).
     */
    fun isOnSwAgroTerrace(x: Float, z: Float): Boolean =
        x in -122.0f..-68.0f && z in 78.0f..118.0f

    /**
     * Deterministic elevation for the full 4x expansion world `[-136, +136]`.
     * Core `[-78.5, +78.5]` delegates bit-identically to [terrainHeight].
     */
    fun worldTerrainHeight4x(x: Float, z: Float): Float {
        if (max(abs(x), abs(z)) <= 78.5f) return terrainHeight(x, z)
        if (
            isOnNorthPakaRoad(x, z) ||
            isOnNorthCampusTerrace(x, z) ||
            isOnEastAsphaltHighway(x, z) ||
            isOnEastHaatTerrace(x, z) ||
            isOnSwAgroRoad(x, z) ||
            isOnSwAgroTerrace(x, z)
        ) {
            return 0.0f
        }
        val gentleOuter = 0.22f * sin(x * 0.045f) * cos(z * 0.045f)
        val edge = max(abs(x), abs(z))
        val rim = if (edge > 122.0f) smoothstep(122.0f, 136.0f, edge) * 2.8f else 0f
        return gentleOuter + rim
    }

    /**
     * Walkable ground height for the full 4x expansion world `[-136, +136]`.
     * Core `[-78.5, +78.5]` delegates bit-identically to [getWalkableHeight].
     */
    fun getWalkableHeight4x(x: Float, z: Float): Float {
        if (max(abs(x), abs(z)) <= 78.5f) return getWalkableHeight(x, z)
        val h = worldTerrainHeight4x(x, z)
        return when {
            isOnNorthPakaRoad(x, z) -> h + 0.05f
            isOnEastAsphaltHighway(x, z) -> h + 0.06f
            isOnSwAgroRoad(x, z) -> h + 0.05f
            else -> h
        }
    }

    private fun distSqToSegment(
        px: Float,
        pz: Float,
        ax: Float,
        az: Float,
        bx: Float,
        bz: Float,
    ): Float {
        val abx = bx - ax
        val abz = bz - az
        val lenSq = abx * abx + abz * abz
        val t = if (lenSq > 1e-6f) (((px - ax) * abx + (pz - az) * abz) / lenSq).coerceIn(0f, 1f) else 0f
        val dx = px - (ax + abx * t)
        val dz = pz - (az + abz * t)
        return dx * dx + dz * dz
    }
}

