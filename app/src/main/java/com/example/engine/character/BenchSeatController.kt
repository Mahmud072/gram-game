package com.example.engine.character

import com.example.engine.world.AabbCollider
import com.example.engine.world.VillageCollision
import com.example.engine.world.VillageDressingLayout
import com.example.engine.world.VillageTerrainMath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class BenchExitPoint(
    val x: Float,
    val y: Float,
    val z: Float,
    val yawDegrees: Float,
)

/**
 * Pure Kotlin seating controller for the 4 wooden village benches.
 * Always computes a verified dry, collider-free standing position in front of the bench
 * so the player can never get stuck seated.
 */
class BenchSeatController {
    var isSitting: Boolean = false
        private set
    var activeBenchIndex: Int = -1
        private set
    var seatX: Float = 0f
        private set
    var seatY: Float = 0f
        private set
    var seatZ: Float = 0f
        private set
    var seatYawDegrees: Float = 0f
        private set

    fun sitOnBench(benchId: String): Boolean {
        val idx = benchId.removePrefix("bench_").toIntOrNull()?.minus(1) ?: return false
        return sitAtIndex(idx)
    }

    fun sitAtIndex(index: Int): Boolean {
        val bench = VillageDressingLayout.woodenBenches.getOrNull(index) ?: return false
        val groundY = VillageTerrainMath.terrainHeight(bench.x, bench.z) + bench.yOffset
        val yawRad = bench.yawDegrees * DEG_TO_RAD
        // Local +Z is the front facing direction of wooden_bench.glb
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        isSitting = true
        activeBenchIndex = index
        seatX = bench.x + fwdX * 0.08f
        seatZ = bench.z + fwdZ * 0.08f
        seatY = groundY + SEAT_HEIGHT_OFFSET
        seatYawDegrees = normalizeYaw(bench.yawDegrees)
        return true
    }

    fun peekExitPoint(colliders: List<AabbCollider>): BenchExitPoint {
        val idx = activeBenchIndex
        val bench = VillageDressingLayout.woodenBenches.getOrNull(idx)
        val baseX = bench?.x ?: seatX
        val baseZ = bench?.z ?: seatZ
        val yawDeg = bench?.yawDegrees ?: seatYawDegrees
        return computeExitPoint(baseX, baseZ, yawDeg, colliders)
    }

    fun standUp(colliders: List<AabbCollider>): BenchExitPoint {
        val exit = peekExitPoint(colliders)
        isSitting = false
        activeBenchIndex = -1
        return exit
    }

    private fun computeExitPoint(
        baseX: Float,
        baseZ: Float,
        yawDeg: Float,
        colliders: List<AabbCollider>,
    ): BenchExitPoint {

        val yawRad = yawDeg * DEG_TO_RAD
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        val rightX = cos(yawRad)
        val rightZ = -sin(yawRad)
        val candidates = listOf(
            baseX + fwdX * 1.15f to baseZ + fwdZ * 1.15f,
            baseX - fwdX * 1.15f to baseZ - fwdZ * 1.15f,
            baseX + rightX * 1.65f to baseZ + rightZ * 1.65f,
            baseX - rightX * 1.65f to baseZ - rightZ * 1.65f,
            baseX + fwdX * 1.85f to baseZ + fwdZ * 1.85f,
        )
        for ((cx, cz) in candidates) {
            if (!VillageTerrainMath.isBlockedByDeepWater(cx, cz) &&
                !VillageCollision.overlapsAny(cx, cz, PLAYER_STAND_RADIUS, colliders)
            ) {
                return BenchExitPoint(
                    x = cx,
                    y = VillageTerrainMath.getWalkableHeight(cx, cz),
                    z = cz,
                    yawDegrees = normalizeYaw(yawDeg),
                )
            }
        }
        val fallbackX = baseX + fwdX * 1.45f
        val fallbackZ = baseZ + fwdZ * 1.45f
        val resolved = VillageCollision.resolvePlayerPosition(
            prevX = fallbackX,
            prevZ = fallbackZ,
            desiredX = fallbackX,
            desiredZ = fallbackZ,
            radius = PLAYER_STAND_RADIUS,
            colliders = colliders,
        )
        return BenchExitPoint(
            x = resolved.x,
            y = VillageTerrainMath.getWalkableHeight(resolved.x, resolved.z),
            z = resolved.z,
            yawDegrees = normalizeYaw(yawDeg),
        )
    }

    fun reset() {
        isSitting = false
        activeBenchIndex = -1
    }

    private fun normalizeYaw(deg: Float): Float = ((deg % 360f) + 360f) % 360f

    companion object {
        const val SEAT_HEIGHT_OFFSET = 0.24f
        private const val PLAYER_STAND_RADIUS = 0.36f
        private const val DEG_TO_RAD = (PI / 180.0).toFloat()
    }
}
