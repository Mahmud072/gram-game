package com.example.engine.traffic

import com.example.engine.world.VillageTerrainMath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class TrafficVehicleType {
    RICKSHAW,
    EASYBIKE,
    BICYCLE,
}

enum class TrafficTrackId {
    MAIN_ROAD_LOOP,
    RING_OUTER_CW,
    RING_INNER_CCW,
}

/**
 * Pure-Kotlin, zero-per-frame-allocation controller for autonomous ambient village traffic
 * (rickshaws, easy-bikes, and bicycles) on two disjoint two-lane closed loops:
 *  - Main northern brick road stadium loop (z = -25.0 ± 1.08m, x in [-61.0, +61.0], r = 1.08m)
 *  - Outer ±68m rounded-rectangle ring road (two separate lanes: +1.12m CW, -1.12m CCW)
 *
 * Uses left-hand Bangladeshi lane flow. Vehicles smoothly brake and stop with a safe gap before
 * the player, the motorbike, or slower traffic ahead on the same lane, ring a bell with cooldown,
 * and never push or overlap the player or motorbike.
 */
class TrafficSimulationController {

    private val types = arrayOf(
        TrafficVehicleType.RICKSHAW, // Slot 0: visible on main road even at LOW=1
        TrafficVehicleType.EASYBIKE, // Slot 1: ring outer CW
        TrafficVehicleType.BICYCLE,  // Slot 2: ring inner CCW (MEDIUM=3 shows all 3 types)
        TrafficVehicleType.RICKSHAW, // Slot 3: ring outer CW
        TrafficVehicleType.EASYBIKE, // Slot 4: main road opposite side
    )

    private val tracks = arrayOf(
        TrafficTrackId.MAIN_ROAD_LOOP,
        TrafficTrackId.RING_OUTER_CW,
        TrafficTrackId.RING_INNER_CCW,
        TrafficTrackId.RING_OUTER_CW,
        TrafficTrackId.MAIN_ROAD_LOOP,
    )

    private val initialPhases = floatArrayOf(0.15f, 0.05f, 0.35f, 0.55f, 0.65f)
    private val cruiseSpeeds = floatArrayOf(4.1f, 6.2f, 3.4f, 4.1f, 6.2f)
    private val wheelRadii = floatArrayOf(0.345f, 0.24f, 0.34f, 0.345f, 0.24f)

    private val trackS = FloatArray(MAX_VEHICLES)
    private val totalDistance = DoubleArray(MAX_VEHICLES)
    private val speed = FloatArray(MAX_VEHICLES)
    private val wheelSpin = FloatArray(MAX_VEHICLES)
    private val posX = FloatArray(MAX_VEHICLES)
    private val posY = FloatArray(MAX_VEHICLES)
    private val posZ = FloatArray(MAX_VEHICLES)
    private val tanX = FloatArray(MAX_VEHICLES)
    private val tanZ = FloatArray(MAX_VEHICLES)
    private val yawDeg = FloatArray(MAX_VEHICLES)
    private val pitch = FloatArray(MAX_VEHICLES)
    private val braking = BooleanArray(MAX_VEHICLES)
    private val stoppedForObstacle = BooleanArray(MAX_VEHICLES)
    private val bellCooldown = FloatArray(MAX_VEHICLES)
    private val sampleScratch = FloatArray(4) // x, z, tx, tz
    private var globalBellCooldown: Float = 0f

    var maxActiveVehicles: Int = 3
        private set

    init {
        reset()
    }

    fun reset() {
        globalBellCooldown = 0f
        for (i in 0 until MAX_VEHICLES) {
            val len = trackLength(tracks[i])
            trackS[i] = wrapS(initialPhases[i] * len, len)
            totalDistance[i] = 0.0
            speed[i] = cruiseSpeeds[i] * 0.5f
            wheelSpin[i] = 0f
            braking[i] = false
            stoppedForObstacle[i] = false
            bellCooldown[i] = 0f
            refreshPose(i)
        }
    }

    fun setMaxActiveVehicles(count: Int) {
        maxActiveVehicles = count.coerceIn(0, MAX_VEHICLES)
    }

    fun isActive(index: Int): Boolean = index in 0 until maxActiveVehicles

    fun vehicleType(index: Int): TrafficVehicleType = types[index]

    fun vehicleTrack(index: Int): TrafficTrackId = tracks[index]

    fun x(index: Int): Float = posX[index]

    fun y(index: Int): Float = posY[index]

    fun z(index: Int): Float = posZ[index]

    fun tangentX(index: Int): Float = tanX[index]

    fun tangentZ(index: Int): Float = tanZ[index]

    fun yawDegrees(index: Int): Float = yawDeg[index]

    fun pitchRad(index: Int): Float = pitch[index]

    fun speedMps(index: Int): Float = speed[index]

    fun wheelSpinRad(index: Int): Float = wheelSpin[index]

    fun isBraking(index: Int): Boolean = braking[index]

    fun distanceMeters(index: Int): Double = totalDistance[index]

    fun trackArcMeters(index: Int): Float = trackS[index]

    /**
     * Repositions a vehicle slot along its assigned track (intended for deterministic tests or
     * re-seeding after scene reload).
     */
    fun placeOnTrack(index: Int, arcMeters: Float, initialSpeedMps: Float = cruiseSpeeds[index]) {
        if (index !in 0 until MAX_VEHICLES) return
        val len = trackLength(tracks[index])
        trackS[index] = wrapS(if (arcMeters.isFinite()) arcMeters else 0f, len)
        speed[index] = if (initialSpeedMps.isFinite()) initialSpeedMps.coerceIn(0f, cruiseSpeeds[index]) else 0f
        braking[index] = false
        stoppedForObstacle[index] = false
        bellCooldown[index] = 0f
        refreshPose(index)
    }

    fun step(
        dtSec: Float,
        playerX: Float,
        playerZ: Float,
        bikeX: Float,
        bikeZ: Float,
        onRingBell: ((TrafficVehicleType, Float, Float) -> Unit)? = null,
    ) {
        if (!dtSec.isFinite() || dtSec <= 0f) return
        val dt = dtSec.coerceAtMost(MAX_DT_SEC)
        val activeCount = maxActiveVehicles
        if (activeCount <= 0) return

        globalBellCooldown = max(0f, globalBellCooldown - dt)
        val safePx = if (playerX.isFinite()) playerX else 0f
        val safePz = if (playerZ.isFinite()) playerZ else 0f
        val safeBx = if (bikeX.isFinite()) bikeX else 0f
        val safeBz = if (bikeZ.isFinite()) bikeZ else 0f

        for (i in 0 until activeCount) {
            bellCooldown[i] = max(0f, bellCooldown[i] - dt)
            val vx = posX[i]
            val vz = posZ[i]
            val tx = tanX[i]
            val tz = tanZ[i]
            val track = tracks[i]
            val len = trackLength(track)
            val cruise = cruiseSpeeds[i]

            var nearestExternalFwd = Float.POSITIVE_INFINITY
            var nearestExternalDist = Float.POSITIVE_INFINITY

            // Check player obstacle in forward corridor
            val pDx = safePx - vx
            val pDz = safePz - vz
            val pFwd = pDx * tx + pDz * tz
            val pLat = abs(-pDx * tz + pDz * tx)
            if (pFwd >= -0.25f && pFwd <= BRAKE_LOOKAHEAD && pLat <= CORRIDOR_HALF_WIDTH) {
                nearestExternalFwd = min(nearestExternalFwd, pFwd)
                nearestExternalDist = min(nearestExternalDist, hypot(pDx, pDz))
            }

            // Check motorbike obstacle in forward corridor
            val bDx = safeBx - vx
            val bDz = safeBz - vz
            val bFwd = bDx * tx + bDz * tz
            val bLat = abs(-bDx * tz + bDz * tx)
            if (bFwd >= -0.25f && bFwd <= BRAKE_LOOKAHEAD && bLat <= CORRIDOR_HALF_WIDTH) {
                nearestExternalFwd = min(nearestExternalFwd, bFwd)
                nearestExternalDist = min(nearestExternalDist, hypot(bDx, bDz))
            }

            // Check slower/stopped vehicles ahead on the exact same cyclic track
            var nearestSameLaneGap = Float.POSITIVE_INFINITY
            var leaderSpeed = cruise
            for (j in 0 until activeCount) {
                if (j == i || tracks[j] != track) continue
                var dS = trackS[j] - trackS[i]
                if (dS <= 0f) dS += len
                if (dS < nearestSameLaneGap) {
                    nearestSameLaneGap = dS
                    leaderSpeed = speed[j]
                }
            }

            // Compute desired speed
            var desiredSpeed = cruise
            var blockedByExternal = false

            if (nearestExternalFwd.isFinite()) {
                val effectiveStop = if (stoppedForObstacle[i]) RESUME_GAP_EXTERNAL else STOP_GAP_EXTERNAL
                if (nearestExternalFwd <= effectiveStop) {
                    desiredSpeed = 0f
                    blockedByExternal = true
                } else {
                    val frac = ((nearestExternalFwd - STOP_GAP_EXTERNAL) /
                        (BRAKE_LOOKAHEAD - STOP_GAP_EXTERNAL)).coerceIn(0f, 1f)
                    val target = cruise * frac
                    if (target < desiredSpeed) {
                        desiredSpeed = target
                        blockedByExternal = true
                    }
                }
            }

            if (nearestSameLaneGap <= SAME_LANE_LOOKAHEAD) {
                val effectiveVehStop = if (stoppedForObstacle[i]) RESUME_GAP_VEHICLE else STOP_GAP_VEHICLE
                if (nearestSameLaneGap <= effectiveVehStop) {
                    desiredSpeed = 0f
                } else {
                    val frac = ((nearestSameLaneGap - STOP_GAP_VEHICLE) /
                        (SAME_LANE_LOOKAHEAD - STOP_GAP_VEHICLE)).coerceIn(0f, 1f)
                    val target = leaderSpeed + (cruise - leaderSpeed) * frac
                    if (target < desiredSpeed) {
                        desiredSpeed = target.coerceAtLeast(0f)
                    }
                }
            }

            val prevSpeed = speed[i]
            val nextSpeed = if (desiredSpeed < prevSpeed) {
                max(desiredSpeed, prevSpeed - DECEL_MPS2 * dt)
            } else {
                min(desiredSpeed, prevSpeed + ACCEL_MPS2 * dt)
            }
            speed[i] = nextSpeed
            val isActivelyBraking = blockedByExternal && (desiredSpeed < cruise * 0.85f)
            braking[i] = isActivelyBraking || nextSpeed < prevSpeed - 0.05f
            stoppedForObstacle[i] = nextSpeed < 0.05f && desiredSpeed <= 0.05f

            // Ring bell when braking/stopped for player or motorbike within hearing range
            if (blockedByExternal && nearestExternalDist <= BELL_TRIGGER_DIST &&
                bellCooldown[i] <= 0f && globalBellCooldown <= 0f
            ) {
                bellCooldown[i] = PER_VEHICLE_BELL_COOLDOWN_SEC
                globalBellCooldown = GLOBAL_BELL_COOLDOWN_SEC
                onRingBell?.invoke(types[i], vx, vz)
            }

            // Advance arc distance with defensive hard guards (never enter stop buffer or deep water)
            var ds = nextSpeed * dt
            if (nearestExternalFwd.isFinite() && nearestExternalFwd > 0f) {
                val maxSafeDs = (nearestExternalFwd - HARD_GUARD_GAP_EXTERNAL).coerceAtLeast(0f)
                if (ds > maxSafeDs) {
                    ds = maxSafeDs
                    speed[i] = 0f
                    stoppedForObstacle[i] = true
                }
            }
            if (nearestSameLaneGap < Float.POSITIVE_INFINITY) {
                val maxSafeDs = (nearestSameLaneGap - HARD_GUARD_GAP_VEHICLE).coerceAtLeast(0f)
                if (ds > maxSafeDs) {
                    ds = maxSafeDs
                    speed[i] = min(speed[i], leaderSpeed)
                }
            }

            if (ds > 1e-6f) {
                val candidateS = wrapS(trackS[i] + ds, len)
                sampleTrack(track, candidateS, sampleScratch)
                if (!VillageTerrainMath.isBlockedByDeepWater(sampleScratch[0], sampleScratch[1])) {
                    trackS[i] = candidateS
                    totalDistance[i] += ds.toDouble()
                    wheelSpin[i] = ((wheelSpin[i] + ds / wheelRadii[i]) % TWO_PI)
                    refreshPose(i)
                } else {
                    speed[i] = 0f
                }
            }
        }
    }

    private fun refreshPose(index: Int) {
        val track = tracks[index]
        val s = trackS[index]
        val len = trackLength(track)
        sampleTrack(track, s, sampleScratch)
        val x = sampleScratch[0]
        val z = sampleScratch[1]
        val tx = sampleScratch[2]
        val tz = sampleScratch[3]
        val y = VillageTerrainMath.getWalkableHeight(x, z)

        // Small forward/backward finite difference for smooth pitch on culvert bridge ramps
        sampleTrack(track, wrapS(s + 0.65f, len), sampleScratch)
        val yAhead = VillageTerrainMath.getWalkableHeight(sampleScratch[0], sampleScratch[1])
        sampleTrack(track, wrapS(s - 0.65f, len), sampleScratch)
        val yBehind = VillageTerrainMath.getWalkableHeight(sampleScratch[0], sampleScratch[1])
        // Matrix4Util.trsRotX maps local +Z to (0, -sin(rotX), cos(rotX)), so uphill (+dy) is negative pitch
        val slopePitch = -atan2((yAhead - yBehind).toDouble(), 1.30).toFloat()

        posX[index] = x
        posY[index] = y
        posZ[index] = z
        tanX[index] = tx
        tanZ[index] = tz
        yawDeg[index] = Math.toDegrees(atan2(tx.toDouble(), tz.toDouble())).toFloat()
        pitch[index] = slopePitch.coerceIn(-0.32f, 0.32f)
    }

    companion object {
        const val MAX_VEHICLES = 5
        private const val MAX_DT_SEC = 0.05f
        private const val TWO_PI = (2.0 * PI).toFloat()

        // Main northern brick road stadium loop (z = -25.0 ± 1.08m, strictly inside [-65.55, +65.55])
        const val MAIN_ROAD_CENTER_Z = -25.0f
        const val MAIN_ROAD_HALF_STRAIGHT = 61.0f
        const val MAIN_ROAD_LANE_OFFSET = 1.08f
        private val MAIN_STRAIGHT_LEN = MAIN_ROAD_HALF_STRAIGHT * 2.0f
        private val MAIN_ARC_LEN = (PI * MAIN_ROAD_LANE_OFFSET).toFloat()
        private val MAIN_LOOP_LEN = MAIN_STRAIGHT_LEN * 2.0f + MAIN_ARC_LEN * 2.0f

        // Ring road rounded-rectangle lanes (left-hand traffic: outer +1.12m CW, inner -1.12m CCW)
        const val RING_LANE_OFFSET = 1.12f
        private val RING_INNER_HALF = VillageTerrainMath.RING_ROAD_HALF - VillageTerrainMath.RING_ROAD_CORNER_RADIUS
        private val RING_STRAIGHT_LEN = RING_INNER_HALF * 2.0f
        private val RING_OUTER_CORNER_R = VillageTerrainMath.RING_ROAD_CORNER_RADIUS + RING_LANE_OFFSET
        private val RING_INNER_CORNER_R = VillageTerrainMath.RING_ROAD_CORNER_RADIUS - RING_LANE_OFFSET
        private val RING_OUTER_ARC_LEN = (PI * 0.5 * RING_OUTER_CORNER_R).toFloat()
        private val RING_INNER_ARC_LEN = (PI * 0.5 * RING_INNER_CORNER_R).toFloat()
        private val RING_OUTER_LEN = RING_STRAIGHT_LEN * 4.0f + RING_OUTER_ARC_LEN * 4.0f
        private val RING_INNER_LEN = RING_STRAIGHT_LEN * 4.0f + RING_INNER_ARC_LEN * 4.0f

        // Safe-stop braking constants
        const val CORRIDOR_HALF_WIDTH = 1.22f
        const val BRAKE_LOOKAHEAD = 6.5f
        const val STOP_GAP_EXTERNAL = 2.65f
        const val RESUME_GAP_EXTERNAL = 3.70f
        const val HARD_GUARD_GAP_EXTERNAL = 2.45f

        const val SAME_LANE_LOOKAHEAD = 6.8f
        const val STOP_GAP_VEHICLE = 3.40f
        const val RESUME_GAP_VEHICLE = 4.40f
        const val HARD_GUARD_GAP_VEHICLE = 3.00f

        private const val ACCEL_MPS2 = 3.2f
        private const val DECEL_MPS2 = 7.2f

        const val BELL_TRIGGER_DIST = 10.5f
        const val PER_VEHICLE_BELL_COOLDOWN_SEC = 4.5f
        const val GLOBAL_BELL_COOLDOWN_SEC = 2.5f

        fun trackLength(track: TrafficTrackId): Float = when (track) {
            TrafficTrackId.MAIN_ROAD_LOOP -> MAIN_LOOP_LEN
            TrafficTrackId.RING_OUTER_CW -> RING_OUTER_LEN
            TrafficTrackId.RING_INNER_CCW -> RING_INNER_LEN
        }

        private fun wrapS(s: Float, len: Float): Float {
            val m = s % len
            return if (m < 0f) m + len else m
        }

        /**
         * Analytically writes (x, z, unitTangentX, unitTangentZ) into [out4] for arc-length [arcMeters]
         * along [track]. Performs zero heap allocations.
         */
        fun sampleTrack(track: TrafficTrackId, arcMeters: Float, out4: FloatArray) {
            when (track) {
                TrafficTrackId.MAIN_ROAD_LOOP -> sampleMainLoop(wrapS(arcMeters, MAIN_LOOP_LEN), out4)
                TrafficTrackId.RING_OUTER_CW -> sampleRoundedRect(
                    s = wrapS(arcMeters, RING_OUTER_LEN),
                    cornerR = RING_OUTER_CORNER_R,
                    arcLen = RING_OUTER_ARC_LEN,
                    clockwise = true,
                    out4 = out4,
                )
                TrafficTrackId.RING_INNER_CCW -> sampleRoundedRect(
                    s = wrapS(arcMeters, RING_INNER_LEN),
                    cornerR = RING_INNER_CORNER_R,
                    arcLen = RING_INNER_ARC_LEN,
                    clockwise = false,
                    out4 = out4,
                )
            }
        }

        private fun sampleMainLoop(s0: Float, out4: FloatArray) {
            var s = s0
            val r = MAIN_ROAD_LANE_OFFSET
            val hs = MAIN_ROAD_HALF_STRAIGHT
            val cz = MAIN_ROAD_CENTER_Z
            // 1. North lane heading east (+X)
            if (s < MAIN_STRAIGHT_LEN) {
                out4[0] = -hs + s
                out4[1] = cz - r
                out4[2] = 1f
                out4[3] = 0f
                return
            }
            s -= MAIN_STRAIGHT_LEN
            // 2. East semicircular turnaround (angle -PI/2 -> +PI/2 around (+hs, cz))
            if (s < MAIN_ARC_LEN) {
                val a = (-PI * 0.5 + (s / r)).toFloat()
                val ca = cos(a)
                val sa = sin(a)
                out4[0] = hs + r * ca
                out4[1] = cz + r * sa
                out4[2] = -sa
                out4[3] = ca
                return
            }
            s -= MAIN_ARC_LEN
            // 3. South lane heading west (-X)
            if (s < MAIN_STRAIGHT_LEN) {
                out4[0] = hs - s
                out4[1] = cz + r
                out4[2] = -1f
                out4[3] = 0f
                return
            }
            s -= MAIN_STRAIGHT_LEN
            // 4. West semicircular turnaround (angle +PI/2 -> +3*PI/2 around (-hs, cz))
            val a = (PI * 0.5 + (s / r)).toFloat()
            val ca = cos(a)
            val sa = sin(a)
            out4[0] = -hs + r * ca
            out4[1] = cz + r * sa
            out4[2] = -sa
            out4[3] = ca
        }

        /**
         * Samples a rounded rectangle centered at origin with straight edges spanning [-inner, +inner]
         * and quarter-circle corners of radius [cornerR]. Clockwise is as viewed from +Y (east=+X, south=+Z).
         */
        private fun sampleRoundedRect(
            s: Float,
            cornerR: Float,
            arcLen: Float,
            clockwise: Boolean,
            out4: FloatArray,
        ) {
            val total = RING_STRAIGHT_LEN * 4f + arcLen * 4f
            var u = if (clockwise) s else wrapS(total - s, total)
            val inner = RING_INNER_HALF
            val half = inner + cornerR
            val st = RING_STRAIGHT_LEN
            var x: Float
            var z: Float
            var tx: Float
            var tz: Float

            if (u < st) {
                // North straight: (-inner, -half) -> (+inner, -half), dir (+1, 0)
                x = -inner + u; z = -half; tx = 1f; tz = 0f
            } else if (u < st + arcLen) {
                // NE corner centered (+inner, -inner), angle -PI/2 -> 0
                val a = (-PI * 0.5 + (u - st) / cornerR).toFloat()
                val ca = cos(a); val sa = sin(a)
                x = inner + cornerR * ca; z = -inner + cornerR * sa; tx = -sa; tz = ca
            } else if (u < 2f * st + arcLen) {
                // East straight: (+half, -inner) -> (+half, +inner), dir (0, +1)
                val d = u - (st + arcLen)
                x = half; z = -inner + d; tx = 0f; tz = 1f
            } else if (u < 2f * st + 2f * arcLen) {
                // SE corner centered (+inner, +inner), angle 0 -> +PI/2
                val a = ((u - (2f * st + arcLen)) / cornerR).toFloat()
                val ca = cos(a); val sa = sin(a)
                x = inner + cornerR * ca; z = inner + cornerR * sa; tx = -sa; tz = ca
            } else if (u < 3f * st + 2f * arcLen) {
                // South straight: (+inner, +half) -> (-inner, +half), dir (-1, 0)
                val d = u - (2f * st + 2f * arcLen)
                x = inner - d; z = half; tx = -1f; tz = 0f
            } else if (u < 3f * st + 3f * arcLen) {
                // SW corner centered (-inner, +inner), angle +PI/2 -> PI
                val a = (PI * 0.5 + (u - (3f * st + 2f * arcLen)) / cornerR).toFloat()
                val ca = cos(a); val sa = sin(a)
                x = -inner + cornerR * ca; z = inner + cornerR * sa; tx = -sa; tz = ca
            } else if (u < 4f * st + 3f * arcLen) {
                // West straight: (-half, +inner) -> (-half, -inner), dir (0, -1)
                val d = u - (3f * st + 3f * arcLen)
                x = -half; z = inner - d; tx = 0f; tz = -1f
            } else {
                // NW corner centered (-inner, -inner), angle PI -> 3*PI/2
                val a = (PI + (u - (4f * st + 3f * arcLen)) / cornerR).toFloat()
                val ca = cos(a); val sa = sin(a)
                x = -inner + cornerR * ca; z = -inner + cornerR * sa; tx = -sa; tz = ca
            }

            out4[0] = x
            out4[1] = z
            if (clockwise) {
                out4[2] = tx
                out4[3] = tz
            } else {
                out4[2] = -tx
                out4[3] = -tz
            }
        }
    }
}
