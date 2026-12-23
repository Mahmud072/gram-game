package com.example.engine.character

import com.example.domain.NpcCatalog
import com.example.domain.NpcDefinition
import com.example.engine.world.AabbCollider
import com.example.engine.world.VillageCollision
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Pure, zero-allocation runtime controller for the 5 village NPCs:
 * - Stationary shopkeepers remain safely anchored behind their stall counters and glance toward
 *   nearby visitors.
 * - Walking villagers stroll calmly along verified waypoint loops, pause at each stop, resolve
 *   against static/built colliders and deep water, yield briefly when the player stands close,
 *   and turn smoothly to face the player during conversation.
 */
class NpcSimulationController(
    val npcs: List<NpcDefinition> = NpcCatalog.allNpcs,
) {
    val count: Int = npcs.size

    val posX = FloatArray(count)
    val posY = FloatArray(count)
    val posZ = FloatArray(count)
    val yawDeg = FloatArray(count)
    val speedRatio = FloatArray(count)
    val stridePhase = FloatArray(count)
    val idleTime = FloatArray(count)

    private val waitTimer = FloatArray(count)
    private val waypointIndex = IntArray(count)
    private val stuckTimer = FloatArray(count)
    private val hornPauseTimer = FloatArray(count)
    private val hornLookX = FloatArray(count)
    private val hornLookZ = FloatArray(count)
    private var rngState: Int = 0x3F91C42B

    init {
        resetToHome()
    }

    fun resetToHome() {
        rngState = 0x3F91C42B
        for (i in 0 until count) {
            val def = npcs[i]
            posX[i] = def.homeX
            posZ[i] = def.homeZ
            posY[i] = if (def.isStationary) {
                VillageTerrainMath.terrainHeight(def.homeX, def.homeZ) + def.homeYOffset
            } else {
                VillageTerrainMath.getWalkableHeight(def.homeX, def.homeZ) + def.homeYOffset
            }
            yawDeg[i] = normalizeAngle(def.homeYawDegrees)
            speedRatio[i] = 0f
            stridePhase[i] = i * 0.9f
            idleTime[i] = i * 1.37f
            waypointIndex[i] = if (def.waypoints.size > 1) 1 else 0
            waitTimer[i] = if (def.isStationary) 0f else 1.2f + i * 0.85f
            stuckTimer[i] = 0f
            hornPauseTimer[i] = 0f
            hornLookX[i] = 0f
            hornLookZ[i] = 0f
        }
    }

    fun notifyHorn(x: Float, z: Float, radius: Float = HORN_REACT_RADIUS) {
        if (!x.isFinite() || !z.isFinite() || !radius.isFinite() || radius <= 0f) return
        val rSq = radius * radius
        for (i in 0 until count) {
            val dx = posX[i] - x
            val dz = posZ[i] - z
            if (dx * dx + dz * dz <= rSq) {
                hornPauseTimer[i] = HORN_PAUSE_SEC
                hornLookX[i] = x
                hornLookZ[i] = z
            }
        }
    }

    fun step(
        dt: Float,
        playerX: Float,
        playerZ: Float,
        activeTalkNpcId: String? = null,
        isPaused: Boolean = false,
        isRaining: Boolean = false,
        colliders: List<AabbCollider> = VillageLayout.staticColliders,
    ) {
        val clampedDt = dt.coerceIn(0.001f, 0.05f)
        if (isPaused && activeTalkNpcId == null) return

        val turnBlend = 1f - exp(-7.5f * clampedDt)
        val stopBlend = 1f - exp(-10.0f * clampedDt)

        for (i in 0 until count) {
            val def = npcs[i]
            val isTalking = activeTalkNpcId != null && def.id == activeTalkNpcId
            if (isPaused && !isTalking) continue

            idleTime[i] += clampedDt
            val hornActive = hornPauseTimer[i] > 0f
            if (hornActive) {
                hornPauseTimer[i] = (hornPauseTimer[i] - clampedDt).coerceAtLeast(0f)
            }

            if (def.isStationary) {
                speedRatio[i] = 0f
                val dx = playerX - posX[i]
                val dz = playerZ - posZ[i]
                val distSq = dx * dx + dz * dz
                val targetYaw = when {
                    isTalking || distSq <= SHOPKEEPER_LOOK_DIST_SQ -> {
                        val raw = atan2(dx, dz) * RAD_TO_DEG
                        val delta = shortestAngleDelta(def.homeYawDegrees, raw).coerceIn(-58f, 58f)
                        normalizeAngle(def.homeYawDegrees + delta)
                    }
                    hornActive -> {
                        val raw = atan2(hornLookX[i] - posX[i], hornLookZ[i] - posZ[i]) * RAD_TO_DEG
                        val delta = shortestAngleDelta(def.homeYawDegrees, raw).coerceIn(-58f, 58f)
                        normalizeAngle(def.homeYawDegrees + delta)
                    }
                    else -> def.homeYawDegrees
                }
                yawDeg[i] = lerpAngle(yawDeg[i], targetYaw, turnBlend)
                continue
            }

            // While talking, halt stride and smoothly turn toward the player
            if (isTalking) {
                speedRatio[i] *= (1f - stopBlend)
                val targetYaw = atan2(playerX - posX[i], playerZ - posZ[i]) * RAD_TO_DEG
                yawDeg[i] = lerpAngle(yawDeg[i], targetYaw, turnBlend)
                continue
            }

            // Briefly yield and look toward a nearby motorbike horn
            if (hornActive) {
                speedRatio[i] *= (1f - stopBlend)
                val targetYaw = atan2(hornLookX[i] - posX[i], hornLookZ[i] - posZ[i]) * RAD_TO_DEG
                yawDeg[i] = lerpAngle(yawDeg[i], targetYaw, turnBlend * 0.85f)
                continue
            }

            // Soft personal-space yield so walking villagers never shove through the player
            val pDx = playerX - posX[i]
            val pDz = playerZ - posZ[i]
            val pDistSq = pDx * pDx + pDz * pDz
            if (pDistSq < YIELD_TO_PLAYER_DIST_SQ) {
                speedRatio[i] *= (1f - stopBlend)
                val targetYaw = atan2(pDx, pDz) * RAD_TO_DEG
                yawDeg[i] = lerpAngle(yawDeg[i], targetYaw, turnBlend * 0.7f)
                continue
            }

            val waypoints = def.waypoints
            if (waypoints.isEmpty()) {
                speedRatio[i] = 0f
                continue
            }

            if (waitTimer[i] > 0f) {
                waitTimer[i] -= clampedDt
                speedRatio[i] *= (1f - stopBlend)
                val prevIdx = (waypointIndex[i] - 1 + waypoints.size) % waypoints.size
                val lookYaw = waypoints[prevIdx].lookYawDegrees
                if (lookYaw != null) {
                    yawDeg[i] = lerpAngle(yawDeg[i], lookYaw, turnBlend * 0.35f)
                }
                continue
            }

            val wp = waypoints[waypointIndex[i] % waypoints.size]
            val dx = wp.x - posX[i]
            val dz = wp.z - posZ[i]
            val dist = hypot(dx, dz)
            val rainScale = if (isRaining && def.isRandomRoamer) 1.18f else if (isRaining) 0.92f else 1.0f
            val moveSpeed = def.walkSpeedMps * rainScale
            val stepDist = moveSpeed * clampedDt

            if (dist <= WAYPOINT_ARRIVE_RADIUS) {
                waypointIndex[i] = pickNextWaypointIndex(def, waypointIndex[i])
                waitTimer[i] = if (def.isRandomRoamer) {
                    1.6f + nextFloat01() * 3.8f
                } else {
                    MIN_WAIT_SEC + nextFloat01() * (MAX_WAIT_SEC - MIN_WAIT_SEC)
                }
                stuckTimer[i] = 0f
                speedRatio[i] *= (1f - stopBlend)
                continue
            }

            var nx = dx / dist
            var nz = dz / dist
            // Soft inter-NPC separation prevents 17 villagers from bunching/overlapping
            var sepX = 0f
            var sepZ = 0f
            for (j in 0 until count) {
                if (i == j) continue
                val odx = posX[i] - posX[j]
                val odz = posZ[i] - posZ[j]
                val oDistSq = odx * odx + odz * odz
                if (oDistSq in 0.0001f..NPC_SEPARATION_DIST_SQ) {
                    val oDist = kotlin.math.sqrt(oDistSq)
                    val push = (NPC_SEPARATION_DIST - oDist) / NPC_SEPARATION_DIST
                    sepX += (odx / oDist) * push * 0.65f
                    sepZ += (odz / oDist) * push * 0.65f
                }
            }
            val combX = nx + sepX
            val combZ = nz + sepZ
            val combLen = hypot(combX, combZ)
            if (combLen > 0.01f) {
                nx = combX / combLen
                nz = combZ / combLen
            }

            val prevX = posX[i]
            val prevZ = posZ[i]
            val resolved = VillageCollision.resolvePlayerPosition(
                prevX = prevX,
                prevZ = prevZ,
                desiredX = prevX + nx * stepDist,
                desiredZ = prevZ + nz * stepDist,
                radius = NPC_COLLISION_RADIUS,
                colliders = colliders,
            )
            val actualDist = hypot(resolved.x - prevX, resolved.z - prevZ)
            posX[i] = resolved.x
            posZ[i] = resolved.z
            posY[i] = VillageTerrainMath.getWalkableHeight(resolved.x, resolved.z) + def.homeYOffset

            val desiredYaw = atan2(nx, nz) * RAD_TO_DEG
            yawDeg[i] = lerpAngle(yawDeg[i], desiredYaw, turnBlend * 0.65f)

            if (actualDist < stepDist * 0.25f) {
                stuckTimer[i] += clampedDt
                speedRatio[i] *= (1f - stopBlend)
                if (stuckTimer[i] >= STUCK_SKIP_SEC) {
                    waypointIndex[i] = pickNextWaypointIndex(def, waypointIndex[i])
                    waitTimer[i] = 1.2f
                    stuckTimer[i] = 0f
                }
            } else {
                stuckTimer[i] = 0f
                stridePhase[i] += actualDist * STRIDE_RAD_PER_METER
                val targetRatio = ((actualDist / clampedDt) / REFERENCE_RUN_SPEED).coerceIn(0f, 0.58f)
                speedRatio[i] += (targetRatio - speedRatio[i]) * turnBlend
            }
        }
    }

    private fun pickNextWaypointIndex(def: NpcDefinition, currentIdx: Int): Int {
        val size = def.waypoints.size
        if (size <= 1) return 0
        if (!def.isRandomRoamer) return (currentIdx + 1) % size
        val offset = 1 + (nextFloat01() * (size - 1)).toInt().coerceIn(0, size - 2)
        return (currentIdx + offset) % size
    }

    /**
     * Finds the nearest walking villager within talk radius (facing-biased).
     * Stationary shopkeepers are accessed via their linked stall interactable zone so they
     * never steal focus from quick Tea Stall / Rural Bazar actions.
     */
    fun findNearestWalkingNpcId(playerX: Float, playerZ: Float, playerYawDeg: Float): String? {
        val rad = playerYawDeg * DEG_TO_RAD
        val fwdX = sin(rad)
        val fwdZ = cos(rad)
        var bestId: String? = null
        var bestScore = Float.MAX_VALUE
        for (i in 0 until count) {
            val def = npcs[i]
            if (def.isStationary) continue
            val dx = posX[i] - playerX
            val dz = posZ[i] - playerZ
            val d = hypot(dx, dz)
            if (d <= def.talkRadius) {
                val dot = if (d > 0.05f) (dx * fwdX + dz * fwdZ) / d else 1f
                val score = d - dot * 0.40f
                if (score < bestScore) {
                    bestScore = score
                    bestId = def.id
                }
            }
        }
        return bestId
    }

    private fun nextFloat01(): Float {
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngState = x
        return (x ushr 8).toFloat() / 16_777_216f
    }

    private fun normalizeAngle(deg: Float): Float = ((deg % 360f) + 360f) % 360f

    private fun shortestAngleDelta(fromDeg: Float, toDeg: Float): Float {
        var diff = ((toDeg - fromDeg + 540f) % 360f) - 180f
        if (diff < -180f) diff += 360f
        return diff
    }

    private fun lerpAngle(current: Float, target: Float, t: Float): Float {
        val diff = shortestAngleDelta(current, target)
        return if (abs(diff) < 0.01f) normalizeAngle(target) else normalizeAngle(current + diff * t)
    }

    companion object {
        private const val DEG_TO_RAD = (PI / 180.0).toFloat()
        private const val RAD_TO_DEG = (180.0 / PI).toFloat()
        private const val NPC_COLLISION_RADIUS = 0.34f
        private const val NPC_SEPARATION_DIST = 1.05f
        private const val NPC_SEPARATION_DIST_SQ = NPC_SEPARATION_DIST * NPC_SEPARATION_DIST
        private const val SHOPKEEPER_LOOK_DIST_SQ = 4.6f * 4.6f
        private const val YIELD_TO_PLAYER_DIST_SQ = 1.25f * 1.25f
        private const val WAYPOINT_ARRIVE_RADIUS = 0.28f
        private const val MIN_WAIT_SEC = 4.0f
        private const val MAX_WAIT_SEC = 7.5f
        private const val STUCK_SKIP_SEC = 1.6f
        private const val STRIDE_RAD_PER_METER = 4.25f
        private const val REFERENCE_RUN_SPEED = 5.4f
        private const val HORN_REACT_RADIUS = 8.5f
        private const val HORN_PAUSE_SEC = 1.8f
    }
}
