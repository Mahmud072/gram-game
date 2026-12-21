package com.example.engine.character

import com.example.engine.world.VillageTerrainMath
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

data class ShorePoint(
    val x: Float,
    val y: Float,
    val z: Float,
    val yawDegrees: Float,
)

enum class ActiveBoat {
    NONE,
    POND,
    CANAL,
}

/**
 * Pure Kotlin controller steering the village pond's dingi boat inside a safe elliptical boundary
 * (pd <= 0.76) and the northern canal's dingi boat inside the west canal corridor
 * (x in -58..-4.8, |z - canalCenterZ(x)| <= 1.25), strictly clear of the bamboo bridge and culverts.
 * Always provides a verified dry shore coordinate for disembarking and save persistence.
 */
class BoatRideController {
    var activeBoat: ActiveBoat = ActiveBoat.NONE
        private set
    val isBoating: Boolean
        get() = activeBoat != ActiveBoat.NONE
    val isBoatingCanal: Boolean
        get() = activeBoat == ActiveBoat.CANAL

    var x: Float = BOARD_X
        private set
    var z: Float = BOARD_Z
        private set
    var yawDegrees: Float = BOARD_YAW_DEGREES
        private set
    var vx: Float = 0f
        private set
    var vz: Float = 0f
        private set
    var speedRatio: Float = 0f
        private set
    var bobYOffset: Float = 0f
        private set
    var pitchRad: Float = 0f
        private set
    var rollRad: Float = 0f
        private set
    var paddlePhase: Float = 0f
        private set

    private var canalMooredX: Float = CANAL_MOORED_X
    private var canalMooredZ: Float = CANAL_MOORED_Z
    private var pondMooredX: Float = BOARD_X
    private var pondMooredZ: Float = BOARD_Z
    private var rippleTimerSec: Float = 0f
    private var splashTimerSec: Float = 0f

    val waterY: Float
        get() = if (activeBoat == ActiveBoat.CANAL) {
            VillageTerrainMath.CANAL_WATER_Y
        } else {
            VillageTerrainMath.POND_WATER_Y
        }

    val seatY: Float
        get() = waterY + 0.36f + bobYOffset

    fun boardAtGhat() {
        activeBoat = ActiveBoat.POND
        x = BOARD_X
        z = BOARD_Z
        yawDegrees = BOARD_YAW_DEGREES
        vx = 0f
        vz = 0f
        speedRatio = 0f
        paddlePhase = 0f
        rippleTimerSec = 0f
        splashTimerSec = 0.35f
        clampToSafePond()
    }

    fun boardAtCanal() {
        activeBoat = ActiveBoat.CANAL
        x = canalMooredX.coerceIn(CANAL_MIN_X, CANAL_MAX_X)
        z = VillageTerrainMath.canalCenterZ(x)
        yawDegrees = CANAL_BOARD_YAW_DEGREES
        vx = 0f
        vz = 0f
        speedRatio = 0f
        paddlePhase = 0f
        rippleTimerSec = 0f
        splashTimerSec = 0.35f
        clampToSafeCanal()
    }

    fun disembark(): ShorePoint {
        val wasCanal = activeBoat == ActiveBoat.CANAL
        if (wasCanal) {
            canalMooredX = x.coerceIn(CANAL_MIN_X, CANAL_MAX_X)
            canalMooredZ = VillageTerrainMath.canalCenterZ(canalMooredX)
        } else if (activeBoat == ActiveBoat.POND) {
            pondMooredX = x
            pondMooredZ = z
        }
        activeBoat = ActiveBoat.NONE
        vx = 0f
        vz = 0f
        speedRatio = 0f
        pitchRad = 0f
        rollRad = 0f
        paddlePhase = 0f
        return if (wasCanal) safeCanalShorePoint(canalMooredX) else safeShorePoint()
    }

    fun reset() {
        activeBoat = ActiveBoat.NONE
        x = BOARD_X
        z = BOARD_Z
        pondMooredX = BOARD_X
        pondMooredZ = BOARD_Z
        canalMooredX = CANAL_MOORED_X
        canalMooredZ = CANAL_MOORED_Z
        yawDegrees = BOARD_YAW_DEGREES
        vx = 0f
        vz = 0f
        speedRatio = 0f
        bobYOffset = 0f
        pitchRad = 0f
        rollRad = 0f
        paddlePhase = 0f
        rippleTimerSec = 0f
        splashTimerSec = 0f
    }

    /**
     * Returns true when the player is standing close enough to the pond ghat or moored pond dingi
     * boat to hop aboard directly with a single tap.
     */
    fun canBoardFrom(playerX: Float, playerZ: Float): Boolean {
        if (isBoating || !playerX.isFinite() || !playerZ.isFinite()) return false
        val distToBoat = hypot(playerX - pondMooredX, playerZ - pondMooredZ)
        val distToShore = hypot(playerX - SHORE_X, playerZ - SHORE_Z)
        return distToBoat <= DIRECT_BOARD_BOAT_RADIUS || distToShore <= DIRECT_BOARD_SHORE_RADIUS
    }

    /**
     * Returns true when the player stands close enough along the northern canal banks to board
     * the canal dingi boat.
     */
    fun canBoardCanalFrom(playerX: Float, playerZ: Float): Boolean {
        if (isBoating || !playerX.isFinite() || !playerZ.isFinite()) return false
        val distToBoat = hypot(playerX - canalMooredX, playerZ - canalMooredZ)
        return distToBoat <= CANAL_BOARD_RADIUS
    }

    /**
     * Advances boat position using camera-relative joystick input.
     * [moveX] is right (+1) / left (-1); [moveY] is forward (+1) / backward (-1).
     * Invokes optional wake ripple & paddle splash callbacks when gliding.
     */
    fun step(
        dtSec: Float,
        timeSec: Float,
        moveX: Float,
        moveY: Float,
        cameraYawRadians: Float,
        windMultiplier: Float = 1f,
        onWakeRipple: ((Float, Float) -> Unit)? = null,
        onPaddleSplash: (() -> Unit)? = null,
    ) {
        if (!isBoating) return
        val dt = if (dtSec.isFinite()) dtSec.coerceIn(0f, 0.06f) else 0f
        if (dt <= 0f) return

        val sinY = sin(cameraYawRadians)
        val cosY = cos(cameraYawRadians)
        // Forward matches CharacterController right-handed Y-up basis:
        // forward = (sinY, cosY), screen-right = forward x up = (-cosY, sinY)
        val wishX = sinY * moveY - cosY * moveX
        val wishZ = cosY * moveY + sinY * moveX
        val wishLen = hypot(wishX, wishZ)
        val normX = if (wishLen > 1f) wishX / wishLen else wishX
        val normZ = if (wishLen > 1f) wishZ / wishLen else wishZ

        vx += normX * ACCEL_MPS2 * dt
        vz += normZ * ACCEL_MPS2 * dt

        val drag = (1f - DRAG_PER_SEC * dt).coerceIn(0.65f, 1f)
        vx *= drag
        vz *= drag

        val speed = hypot(vx, vz)
        if (speed > MAX_SPEED_MPS) {
            val s = MAX_SPEED_MPS / speed
            vx *= s
            vz *= s
        }

        x += vx * dt
        z += vz * dt
        if (activeBoat == ActiveBoat.CANAL) {
            if (clampToSafeCanal()) {
                val cz = VillageTerrainMath.canalCenterZ(x)
                if (x <= CANAL_MIN_X || x >= CANAL_MAX_X) vx *= -0.15f
                if (kotlin.math.abs(z - cz) >= CANAL_HALF_CORRIDOR) vz *= 0.25f
            }
            canalMooredX = x
            canalMooredZ = z
        } else {
            if (clampToSafePond()) {
                // Softly damp radial momentum against the safe pond ellipse
                val nx = (x - VillageTerrainMath.POND_CENTER_X) / VillageTerrainMath.POND_RX
                val nz = (z - VillageTerrainMath.POND_CENTER_Z) / VillageTerrainMath.POND_RZ
                val nLen = hypot(nx, nz).coerceAtLeast(1e-4f)
                val ux = nx / nLen
                val uz = nz / nLen
                val outward = vx * ux + vz * uz
                if (outward > 0f) {
                    vx -= ux * outward * 1.1f
                    vz -= uz * outward * 1.1f
                }
            }
            pondMooredX = x
            pondMooredZ = z
        }

        val finalSpeed = hypot(vx, vz)
        speedRatio = (finalSpeed / MAX_SPEED_MPS).coerceIn(0f, 1f)
        if (finalSpeed > 0.14f) {
            val targetYaw = Math.toDegrees(atan2(vx.toDouble(), vz.toDouble())).toFloat()
            val diff = wrapAngleDegrees(targetYaw - yawDegrees)
            yawDegrees = ((yawDegrees + diff * (TURN_RATE * dt).coerceAtMost(1f)) % 360f + 360f) % 360f
        }

        val waveAmp = 0.025f * windMultiplier.coerceIn(0.7f, 1.8f)
        bobYOffset = sin(timeSec * 2.1f) * waveAmp + speedRatio * 0.015f
        pitchRad = sin(timeSec * 1.7f + 0.6f) * 0.028f + speedRatio * 0.045f
        rollRad = cos(timeSec * 2.3f) * 0.036f - normX * 0.04f

        val strokeRate = if (speedRatio > 0.08f) 2.2f + speedRatio * 4.4f else 0.7f
        paddlePhase = (paddlePhase + strokeRate * dt) % TWO_PI

        if (speedRatio > 0.18f) {
            rippleTimerSec -= dt
            if (rippleTimerSec <= 0f) {
                rippleTimerSec = 0.42f - 0.16f * speedRatio
                onWakeRipple?.invoke(x, z)
            }
            splashTimerSec -= dt
            if (splashTimerSec <= 0f) {
                splashTimerSec = 1.05f - 0.25f * speedRatio
                onPaddleSplash?.invoke()
            }
        }
    }

    private fun clampToSafePond(): Boolean {
        val px = (x - VillageTerrainMath.POND_CENTER_X) / VillageTerrainMath.POND_RX
        val pz = (z - VillageTerrainMath.POND_CENTER_Z) / VillageTerrainMath.POND_RZ
        val pd = sqrt(px * px + pz * pz)
        if (pd > SAFE_ELLIPSE_RATIO && pd.isFinite() && pd > 1e-5f) {
            val scale = SAFE_ELLIPSE_RATIO / pd
            x = VillageTerrainMath.POND_CENTER_X + px * scale * VillageTerrainMath.POND_RX
            z = VillageTerrainMath.POND_CENTER_Z + pz * scale * VillageTerrainMath.POND_RZ
            return true
        }
        return false
    }

    private fun clampToSafeCanal(): Boolean {
        var clamped = false
        val cx = x.coerceIn(CANAL_MIN_X, CANAL_MAX_X)
        if (cx != x) {
            x = cx
            clamped = true
        }
        val centerZ = VillageTerrainMath.canalCenterZ(x)
        val cz = z.coerceIn(centerZ - CANAL_HALF_CORRIDOR, centerZ + CANAL_HALF_CORRIDOR)
        if (cz != z) {
            z = cz
            clamped = true
        }
        return clamped
    }

    private fun wrapAngleDegrees(deg: Float): Float {
        var d = ((deg + 180f) % 360f + 360f) % 360f - 180f
        if (d < -180f) d += 360f
        return d
    }

    companion object {
        const val SAFE_ELLIPSE_RATIO = 0.76f
        const val BOARD_X = 10.6f
        const val BOARD_Z = 9.2f
        const val BOARD_YAW_DEGREES = 90f

        const val SHORE_X = 7.2f
        const val SHORE_Z = 8.8f
        const val SHORE_YAW_DEGREES = 270f

        // West canal corridor strictly clear of bamboo bridge (x=0) and west culvert (x=-68)
        const val CANAL_MOORED_X = -10.5f
        val CANAL_MOORED_Z: Float get() = VillageTerrainMath.canalCenterZ(CANAL_MOORED_X)
        const val CANAL_BOARD_YAW_DEGREES = 270f
        const val CANAL_MIN_X = -58.0f
        const val CANAL_MAX_X = -4.8f
        const val CANAL_HALF_CORRIDOR = 1.25f
        const val CANAL_BOARD_RADIUS = 6.0f
        const val CANAL_NORTH_BANK_OFFSET = -3.8f

        private const val MAX_SPEED_MPS = 3.1f
        private const val ACCEL_MPS2 = 5.4f
        private const val DRAG_PER_SEC = 1.85f
        private const val TURN_RATE = 4.6f
        private const val TWO_PI = (Math.PI * 2.0).toFloat()
        const val DIRECT_BOARD_BOAT_RADIUS = 4.5f
        const val DIRECT_BOARD_SHORE_RADIUS = 2.8f

        fun pondEllipseRatio(worldX: Float, worldZ: Float): Float {
            val px = (worldX - VillageTerrainMath.POND_CENTER_X) / VillageTerrainMath.POND_RX
            val pz = (worldZ - VillageTerrainMath.POND_CENTER_Z) / VillageTerrainMath.POND_RZ
            return sqrt(px * px + pz * pz)
        }

        fun safeShorePoint(): ShorePoint = ShorePoint(
            x = SHORE_X,
            y = VillageTerrainMath.getWalkableHeight(SHORE_X, SHORE_Z),
            z = SHORE_Z,
            yawDegrees = SHORE_YAW_DEGREES,
        )

        fun safeCanalShorePoint(boatX: Float): ShorePoint {
            val sx = boatX.coerceIn(CANAL_MIN_X, CANAL_MAX_X)
            var sz = VillageTerrainMath.canalCenterZ(sx) + CANAL_NORTH_BANK_OFFSET
            if (VillageTerrainMath.isBlockedByDeepWater(sx, sz)) {
                sz = VillageTerrainMath.canalCenterZ(sx) - 4.8f
            }
            return ShorePoint(
                x = sx,
                y = VillageTerrainMath.getWalkableHeight(sx, sz),
                z = sz,
                yawDegrees = 0f,
            )
        }
    }
}
