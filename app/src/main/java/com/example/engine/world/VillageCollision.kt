package com.example.engine.world

import com.example.domain.VillageConstants
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class ResolvedPosition2D(val x: Float, val z: Float)

object VillageCollision {
    fun overlapsAny(
        x: Float,
        z: Float,
        radius: Float = VillageConstants.PLAYER_RADIUS,
        colliders: List<AabbCollider> = VillageLayout.staticColliders,
    ): Boolean {
        val rSq = radius * radius
        for (box in colliders) {
            val closestX = x.coerceIn(box.minX, box.maxX)
            val closestZ = z.coerceIn(box.minZ, box.maxZ)
            val dx = x - closestX
            val dz = z - closestZ
            if (dx * dx + dz * dz < rSq) return true
        }
        return false
    }

    fun resolvePlayerPosition(
        prevX: Float,
        prevZ: Float,
        desiredX: Float,
        desiredZ: Float,
        radius: Float = VillageConstants.PLAYER_RADIUS,
        colliders: List<AabbCollider> = VillageLayout.staticColliders,
        maxBound: Float = VillageConstants.PLAYABLE_HALF_BOUND,
    ): ResolvedPosition2D {
        val bound = maxBound
        var x = desiredX.coerceIn(-bound, bound)
        var z = desiredZ.coerceIn(-bound, bound)

        // Two relaxation passes prevent corner tunneling
        repeat(2) {
            for (box in colliders) {
                val closestX = x.coerceIn(box.minX, box.maxX)
                val closestZ = z.coerceIn(box.minZ, box.maxZ)
                val dx = x - closestX
                val dz = z - closestZ
                val distSq = dx * dx + dz * dz
                if (distSq < radius * radius) {
                    if (distSq > 1e-8f) {
                        val dist = sqrt(distSq)
                        val push = radius - dist
                        x += (dx / dist) * push
                        z += (dz / dist) * push
                    } else {
                        // Circle center lies inside AABB; eject along shallowest axis
                        val penLeft = abs(x - box.minX) + radius
                        val penRight = abs(box.maxX - x) + radius
                        val penBack = abs(z - box.minZ) + radius
                        val penFront = abs(box.maxZ - z) + radius
                        val minPen = min(min(penLeft, penRight), min(penBack, penFront))
                        when (minPen) {
                            penLeft -> x = box.minX - radius
                            penRight -> x = box.maxX + radius
                            penBack -> z = box.minZ - radius
                            else -> z = box.maxZ + radius
                        }
                    }
                }
            }
        }

        // Prevent walking into deep pond or canal water; slide along shoreline if possible
        if (VillageTerrainMath.isBlockedByDeepWater(x, z)) {
            val tryX = !VillageTerrainMath.isBlockedByDeepWater(x, prevZ)
            val tryZ = !VillageTerrainMath.isBlockedByDeepWater(prevX, z)
            when {
                tryX -> z = prevZ
                tryZ -> x = prevX
                else -> {
                    x = prevX
                    z = prevZ
                }
            }
        }

        return ResolvedPosition2D(x.coerceIn(-bound, bound), z.coerceIn(-bound, bound))
    }

    /**
     * Slab raycast against camera-blocking AABBs. Returns hit distance in [0, maxDist], or maxDist if clear.
     */
    fun raycastCamera(
        ox: Float,
        oy: Float,
        oz: Float,
        dx: Float,
        dy: Float,
        dz: Float,
        maxDist: Float,
        colliders: List<AabbCollider> = VillageLayout.staticColliders,
    ): Float {
        var nearest = maxDist
        for (box in colliders) {
            if (!box.blocksCamera) continue
            val t = rayVsAabb(ox, oy, oz, dx, dy, dz, nearest, box)
            if (t != null && t < nearest) {
                nearest = t
            }
        }
        return nearest
    }

    private fun rayVsAabb(
        ox: Float,
        oy: Float,
        oz: Float,
        dx: Float,
        dy: Float,
        dz: Float,
        maxT: Float,
        box: AabbCollider,
    ): Float? {
        var tMin = 0.0f
        var tMax = maxT

        fun slab(o: Float, d: Float, mn: Float, mx: Float): Boolean {
            if (abs(d) < 1e-6f) {
                return o in mn..mx
            }
            val inv = 1f / d
            var t0 = (mn - o) * inv
            var t1 = (mx - o) * inv
            if (t0 > t1) {
                val tmp = t0
                t0 = t1
                t1 = tmp
            }
            tMin = max(tMin, t0)
            tMax = min(tMax, t1)
            return tMax >= tMin
        }

        if (!slab(ox, dx, box.minX, box.maxX)) return null
        if (!slab(oy, dy, box.minY, box.maxY)) return null
        if (!slab(oz, dz, box.minZ, box.maxZ)) return null
        return tMin.takeIf { it in 0.05f..maxT }
    }
}
