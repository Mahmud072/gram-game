package com.example.domain

import com.example.engine.world.VillageTerrainMath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class LiveFishingPhase {
    IDLE,
    AIMING,
    CHARGING,
    CASTING,
    WAITING,
    BITING,
    FIGHTING,
    CAUGHT,
    ESCAPED,
}

enum class LiveFishingEscapeReason {
    LINE_SNAPPED,
    MISSED_BITE,
    LOST_FISH,
}

enum class LiveFishingEvent {
    NONE,
    REQUEST_CAST,
    SPLASH_LAND,
    NIBBLE,
    BITE,
    CAUGHT,
    ESCAPED_SNAP,
    ESCAPED_MISS,
    ESCAPED_TIMEOUT,
}

data class WaterTarget(
    val x: Float,
    val z: Float,
    val waterY: Float,
    val isPond: Boolean,
)

/**
 * Pure, zero-allocation live 3D bamboo rod fishing simulation shared by the 60fps engine
 * and JVM unit tests. Supports casting from the pond ghat, pond bank, winding northern canal,
 * and from inside the dingi boat without pausing or darkening the village world.
 */
class LiveFishingEngine(
    initialSeed: Long = 0x51A7F00DL,
) {
    private var rngState: Long = if (initialSeed != 0L) initialSeed else 0x51A7F00DL

    var phase: LiveFishingPhase = LiveFishingPhase.IDLE
        private set
    var aimYawRad: Float = 0f
        private set
    var aimDistance: Float = DEFAULT_AIM_DIST
        private set
    var chargePower: Float = 0f
        private set
    var targetX: Float = 0f
        private set
    var targetZ: Float = 0f
        private set
    var waterY: Float = VillageTerrainMath.POND_WATER_Y
        private set
    var hasValidTarget: Boolean = false
        private set

    var castStartX: Float = 0f
        private set
    var castStartY: Float = 1.6f
        private set
    var castStartZ: Float = 0f
        private set
    var bobberX: Float = 0f
        private set
    var bobberY: Float = VillageTerrainMath.POND_WATER_Y
        private set
    var bobberZ: Float = 0f
        private set
    var bobberDip: Float = 0f
        private set

    var castProgress: Float = 0f
        private set
    var catchProgress: Float = 0f
        private set
    var lineTension: Float = 0f
        private set
    var isFishSurging: Boolean = false
        private set
    var rodFlex: Float = 0f
        private set
    var lastCatchPerfect: Boolean = false
        private set
    var lastEscapeReason: LiveFishingEscapeReason? = null
        private set
    var caughtArcProgress: Float = 0f
        private set

    private var phaseTimer: Float = 0f
    private var chargePhase: Float = 0f
    private var waitTargetSec: Float = 3.0f
    private var nextNibbleSec: Float = 1.4f
    private var nibbleAnimTimer: Float = 0f
    private var surgeTimer: Float = 1.4f
    private var maxTension: Float = 0f
    private var awaitingCastApproval: Boolean = false
    private var approvalTimeout: Float = 0f
    private var buttonHeld: Boolean = false
    private var prevButtonHeld: Boolean = false
    private var hookedOriginX: Float = 0f
    private var hookedOriginZ: Float = 0f
    private var anchorX: Float = 0f
    private var anchorZ: Float = 0f
    private var bobClock: Float = 0f

    val isActive: Boolean get() = phase != LiveFishingPhase.IDLE
    val blocksWalking: Boolean get() = phase != LiveFishingPhase.IDLE

    fun reset() {
        phase = LiveFishingPhase.IDLE
        chargePower = 0f
        chargePhase = 0f
        phaseTimer = 0f
        castProgress = 0f
        catchProgress = 0f
        lineTension = 0f
        isFishSurging = false
        rodFlex = 0f
        bobberDip = 0f
        nibbleAnimTimer = 0f
        caughtArcProgress = 0f
        awaitingCastApproval = false
        approvalTimeout = 0f
        buttonHeld = false
        prevButtonHeld = false
        lastCatchPerfect = false
        lastEscapeReason = null
    }

    fun startAiming(playerX: Float, playerZ: Float, playerYawDeg: Float, isBoating: Boolean): Boolean {
        if (!canStartFishing(playerX, playerZ, isBoating)) return false
        reset()
        anchorX = playerX
        anchorZ = playerZ
        val rawYawRad = playerYawDeg * DEG_TO_RAD
        aimDistance = DEFAULT_AIM_DIST
        val initial = resolveWaterTarget(playerX, playerZ, rawYawRad, aimDistance, isBoating)
        if (initial != null) {
            aimYawRad = rawYawRad
            applyTarget(initial)
        } else {
            // Gently orient toward the nearest open water point so the floating ring is immediately visible
            val autoYaw = preferredWaterYawRad(playerX, playerZ)
            aimYawRad = autoYaw
            val fallback = resolveWaterTarget(playerX, playerZ, autoYaw, aimDistance, isBoating)
                ?: return false
            applyTarget(fallback)
        }
        bobberX = targetX
        bobberY = waterY
        bobberZ = targetZ
        phase = LiveFishingPhase.AIMING
        return true
    }

    fun setButtonHeld(held: Boolean) {
        buttonHeld = held
    }

    fun approveCast(rodTipX: Float, rodTipY: Float, rodTipZ: Float) {
        if (!awaitingCastApproval || phase != LiveFishingPhase.CHARGING) return
        awaitingCastApproval = false
        castStartX = rodTipX
        castStartY = rodTipY
        castStartZ = rodTipZ
        castProgress = 0f
        phaseTimer = 0f
        phase = LiveFishingPhase.CASTING
    }

    fun rejectCast() {
        awaitingCastApproval = false
        if (phase == LiveFishingPhase.CHARGING) {
            phase = LiveFishingPhase.AIMING
            chargePower = 0f
            chargePhase = 0f
        }
    }

    fun step(
        dtRaw: Float,
        playerX: Float,
        playerZ: Float,
        steerX: Float,
        steerY: Float,
        isBoating: Boolean,
    ): LiveFishingEvent {
        if (phase == LiveFishingPhase.IDLE) return LiveFishingEvent.NONE
        val dt = if (dtRaw.isFinite()) dtRaw.coerceIn(0f, 0.08f) else 0f
        anchorX = playerX
        anchorZ = playerZ
        bobClock += dt
        val justPressed = buttonHeld && !prevButtonHeld
        val justReleased = !buttonHeld && prevButtonHeld
        prevButtonHeld = buttonHeld

        var event = LiveFishingEvent.NONE
        phaseTimer += dt

        when (phase) {
            LiveFishingPhase.IDLE -> Unit

            LiveFishingPhase.AIMING -> {
                if (steerX.isFinite() && abs(steerX) > 0.05f) {
                    aimYawRad = wrapAngleRad(aimYawRad - steerX * AIM_TURN_SPEED * dt)
                }
                if (steerY.isFinite() && abs(steerY) > 0.05f) {
                    aimDistance = (aimDistance + steerY * AIM_DIST_SPEED * dt)
                        .coerceIn(MIN_CAST_DIST, MAX_CAST_DIST)
                }
                val resolved = resolveWaterTarget(playerX, playerZ, aimYawRad, aimDistance, isBoating)
                hasValidTarget = resolved != null
                if (resolved != null) {
                    applyTarget(resolved)
                }
                rodFlex = lerp(rodFlex, 0.04f, dt * 8f)
                if (justPressed && hasValidTarget) {
                    phase = LiveFishingPhase.CHARGING
                    phaseTimer = 0f
                    chargePhase = 0f
                    chargePower = 0.2f
                    awaitingCastApproval = false
                }
            }

            LiveFishingPhase.CHARGING -> {
                if (awaitingCastApproval) {
                    approvalTimeout += dt
                    if (approvalTimeout >= 1.0f) {
                        rejectCast()
                    }
                    return LiveFishingEvent.NONE
                }
                chargePhase += dt / CHARGE_CYCLE_SEC
                chargePower = 0.5f - 0.5f * cos(chargePhase * TWO_PI)
                val dist = MIN_CAST_DIST + chargePower * (MAX_CAST_DIST - MIN_CAST_DIST)
                val resolved = resolveWaterTarget(playerX, playerZ, aimYawRad, dist, isBoating)
                if (resolved != null) {
                    hasValidTarget = true
                    applyTarget(resolved)
                }
                rodFlex = lerp(rodFlex, 0.15f + chargePower * 0.65f, dt * 14f)
                if (justReleased) {
                    if (phaseTimer < 0.09f) {
                        // Gentle tap casts comfortably into open water rather than right at the toes
                        chargePower = max(chargePower, 0.44f)
                        val tapDist = MIN_CAST_DIST + chargePower * (MAX_CAST_DIST - MIN_CAST_DIST)
                        resolveWaterTarget(playerX, playerZ, aimYawRad, tapDist, isBoating)?.let {
                            hasValidTarget = true
                            applyTarget(it)
                        }
                    }
                    if (hasValidTarget) {
                        awaitingCastApproval = true
                        approvalTimeout = 0f
                        event = LiveFishingEvent.REQUEST_CAST
                    } else {
                        phase = LiveFishingPhase.AIMING
                        chargePower = 0f
                    }
                }
            }

            LiveFishingPhase.CASTING -> {
                castProgress = (phaseTimer / CAST_DURATION_SEC).coerceIn(0f, 1f)
                val arcHeight = 1.65f + chargePower * 1.45f
                bobberX = lerp(castStartX, targetX, castProgress)
                bobberZ = lerp(castStartZ, targetZ, castProgress)
                bobberY = lerp(castStartY, waterY, castProgress) +
                    sin(castProgress * PI.toFloat()) * arcHeight
                bobberDip = 0f
                rodFlex = lerp(rodFlex, (1f - castProgress) * 0.45f, dt * 12f)
                if (castProgress >= 1f) {
                    phase = LiveFishingPhase.WAITING
                    phaseTimer = 0f
                    waitTargetSec = 2.1f + nextFloat() * 2.5f
                    nextNibbleSec = 0.95f + nextFloat() * 1.15f
                    bobberX = targetX
                    bobberY = waterY
                    bobberZ = targetZ
                    event = LiveFishingEvent.SPLASH_LAND
                }
            }

            LiveFishingPhase.WAITING -> {
                if (justPressed && phaseTimer > 0.25f) {
                    // Player yanked early before any bite — reel back to aiming without losing fish
                    phase = LiveFishingPhase.AIMING
                    phaseTimer = 0f
                    rodFlex = 0.1f
                    return LiveFishingEvent.NONE
                }
                if (phaseTimer >= nextNibbleSec && phaseTimer < waitTargetSec - 0.55f) {
                    nibbleAnimTimer = 0.28f
                    nextNibbleSec = phaseTimer + 1.25f + nextFloat() * 1.0f
                    event = LiveFishingEvent.NIBBLE
                }
                if (nibbleAnimTimer > 0f) {
                    nibbleAnimTimer = (nibbleAnimTimer - dt).coerceAtLeast(0f)
                }
                val gentleBob = sin(bobClock * 3.1f) * 0.025f
                val nibbleDip = if (nibbleAnimTimer > 0f) {
                    sin((nibbleAnimTimer / 0.28f) * PI.toFloat()) * 0.095f
                } else 0f
                bobberDip = nibbleDip
                bobberY = waterY + gentleBob - nibbleDip
                rodFlex = lerp(rodFlex, 0.08f + nibbleDip * 1.2f, dt * 10f)

                if (phaseTimer >= waitTargetSec) {
                    phase = LiveFishingPhase.BITING
                    phaseTimer = 0f
                    bobberDip = 0.22f
                    event = LiveFishingEvent.BITE
                }
            }

            LiveFishingPhase.BITING -> {
                val pulse = 0.5f + 0.5f * sin(bobClock * 18f)
                bobberDip = 0.19f + pulse * 0.08f
                bobberY = waterY - bobberDip
                rodFlex = lerp(rodFlex, 0.42f + pulse * 0.16f, dt * 16f)
                if (justPressed) {
                    phase = LiveFishingPhase.FIGHTING
                    phaseTimer = 0f
                    catchProgress = 0.28f
                    lineTension = 0.36f
                    maxTension = lineTension
                    isFishSurging = false
                    surgeTimer = 1.25f + nextFloat() * 0.7f
                    hookedOriginX = targetX
                    hookedOriginZ = targetZ
                } else if (phaseTimer >= BITE_WINDOW_SEC) {
                    phase = LiveFishingPhase.ESCAPED
                    phaseTimer = 0f
                    lastEscapeReason = LiveFishingEscapeReason.MISSED_BITE
                    event = LiveFishingEvent.ESCAPED_MISS
                }
            }

            LiveFishingPhase.FIGHTING -> {
                surgeTimer -= dt
                if (surgeTimer <= 0f) {
                    isFishSurging = !isFishSurging
                    surgeTimer = if (isFishSurging) {
                        0.85f + nextFloat() * 0.65f
                    } else {
                        1.25f + nextFloat() * 0.90f
                    }
                }
                if (buttonHeld) {
                    lineTension += (if (isFishSurging) 0.54f else 0.24f) * dt
                    catchProgress += (if (isFishSurging) 0.13f else 0.28f) * dt
                } else {
                    lineTension -= 0.44f * dt
                    catchProgress -= (if (isFishSurging) 0.10f else 0.035f) * dt
                }
                lineTension = lineTension.coerceIn(0f, 1f)
                catchProgress = catchProgress.coerceIn(0f, 1f)
                maxTension = max(maxTension, lineTension)
                rodFlex = lerp(rodFlex, 0.28f + lineTension * 0.70f, dt * 14f)

                // Pull bobber toward player with lively lateral darting when the fish surges
                val pullT = (catchProgress * 0.68f).coerceIn(0f, 0.68f)
                val baseX = lerp(hookedOriginX, playerX + sin(aimYawRad) * 1.4f, pullT)
                val baseZ = lerp(hookedOriginZ, playerZ + cos(aimYawRad) * 1.4f, pullT)
                val perpX = cos(aimYawRad)
                val perpZ = -sin(aimYawRad)
                val dartAmp = if (isFishSurging) 0.42f else 0.16f
                val dart = sin(bobClock * if (isFishSurging) 11f else 5.2f) * dartAmp
                bobberX = baseX + perpX * dart
                bobberZ = baseZ + perpZ * dart
                bobberDip = 0.12f + lineTension * 0.14f
                bobberY = waterY - bobberDip

                when {
                    lineTension >= 0.98f -> {
                        phase = LiveFishingPhase.ESCAPED
                        phaseTimer = 0f
                        lastEscapeReason = LiveFishingEscapeReason.LINE_SNAPPED
                        event = LiveFishingEvent.ESCAPED_SNAP
                    }
                    catchProgress >= 1.0f -> {
                        val fightElapsed = phaseTimer
                        phase = LiveFishingPhase.CAUGHT
                        phaseTimer = 0f
                        caughtArcProgress = 0f
                        lastCatchPerfect = fightElapsed <= 6.5f && maxTension < 0.86f
                        event = LiveFishingEvent.CAUGHT
                    }
                    catchProgress <= 0.01f || phaseTimer >= MAX_FIGHT_SEC -> {
                        phase = LiveFishingPhase.ESCAPED
                        phaseTimer = 0f
                        lastEscapeReason = LiveFishingEscapeReason.LOST_FISH
                        event = LiveFishingEvent.ESCAPED_TIMEOUT
                    }
                }
            }

            LiveFishingPhase.CAUGHT -> {
                caughtArcProgress = (phaseTimer / CAUGHT_ARC_SEC).coerceIn(0f, 1f)
                rodFlex = lerp(rodFlex, 0.18f * (1f - caughtArcProgress), dt * 10f)
                if (caughtArcProgress >= 1f) {
                    reset()
                }
            }

            LiveFishingPhase.ESCAPED -> {
                rodFlex = lerp(rodFlex, 0f, dt * 10f)
                bobberDip = lerp(bobberDip, 0f, dt * 8f)
                if (phaseTimer >= ESCAPE_HOLD_SEC) {
                    reset()
                }
            }
        }
        return event
    }

    fun toHudSnapshot(): LiveFishingHudState? {
        if (phase == LiveFishingPhase.IDLE) return null
        return LiveFishingHudState(
            phase = phase,
            chargePower = chargePower,
            catchProgress = catchProgress,
            lineTension = lineTension,
            isFishSurging = isFishSurging,
            hasValidTarget = hasValidTarget,
        )
    }

    private fun applyTarget(t: WaterTarget) {
        targetX = t.x
        targetZ = t.z
        waterY = t.waterY
        hasValidTarget = true
    }

    private fun nextFloat(): Float {
        // xorshift64* deterministic RNG
        var x = rngState
        x = x xor (x ushr 12)
        x = x xor (x shl 25)
        x = x xor (x ushr 27)
        rngState = x
        val v = ((x * 2685821657736338717L) ushr 40).toInt()
        return (v and 0xFFFFFF) / 16777216f
    }

    companion object {
        const val MIN_CAST_DIST = 3.0f
        const val MAX_CAST_DIST = 10.2f
        const val DEFAULT_AIM_DIST = 5.6f
        const val AIM_TURN_SPEED = 1.65f
        const val AIM_DIST_SPEED = 4.2f
        const val CHARGE_CYCLE_SEC = 1.15f
        const val CAST_DURATION_SEC = 0.52f
        const val BITE_WINDOW_SEC = 1.85f
        const val MAX_FIGHT_SEC = 15.0f
        const val CAUGHT_ARC_SEC = 0.95f
        const val ESCAPE_HOLD_SEC = 0.90f

        private const val DEG_TO_RAD = (PI / 180.0).toFloat()
        private const val TWO_PI = (PI * 2.0).toFloat()
        private const val POND_CAST_RATIO = 1.38f
        private const val POND_OPEN_WATER_RATIO = 0.84f
        private const val CANAL_CAST_HALF_Z = 5.6f
        private const val CANAL_OPEN_HALF_Z = 1.95f
        private const val CANAL_MAX_ABS_X = 39.0f
        private const val BRIDGE_AVOID_HALF_X = 1.45f

        fun pondEllipseRatio(x: Float, z: Float): Float {
            val dx = (x - VillageTerrainMath.POND_CENTER_X) / VillageTerrainMath.POND_RX
            val dz = (z - VillageTerrainMath.POND_CENTER_Z) / VillageTerrainMath.POND_RZ
            return sqrt(dx * dx + dz * dz)
        }

        fun canStartFishing(playerX: Float, playerZ: Float, isBoating: Boolean): Boolean {
            if (!playerX.isFinite() || !playerZ.isFinite()) return false
            if (isBoating) return true
            if (pondEllipseRatio(playerX, playerZ) <= POND_CAST_RATIO) return true
            if (abs(playerX) <= CANAL_MAX_ABS_X &&
                abs(playerZ - VillageTerrainMath.canalCenterZ(playerX)) <= CANAL_CAST_HALF_Z
            ) {
                return true
            }
            return false
        }

        fun preferredWaterYawRad(playerX: Float, playerZ: Float): Float {
            val pd = pondEllipseRatio(playerX, playerZ)
            val cz = VillageTerrainMath.canalCenterZ(playerX)
            val cd = abs(playerZ - cz)
            return if (pd <= POND_CAST_RATIO + 0.15f && pd * 8f <= cd) {
                atan2(
                    VillageTerrainMath.POND_CENTER_X - playerX,
                    VillageTerrainMath.POND_CENTER_Z - playerZ,
                )
            } else {
                val tx = if (abs(playerX) < BRIDGE_AVOID_HALF_X) {
                    if (playerX >= 0f) 3.0f else -3.0f
                } else playerX
                atan2(tx - playerX, VillageTerrainMath.canalCenterZ(tx) - playerZ)
            }
        }

        /**
         * Resolves and clamps a cast aim point inside the open pond ellipse or the winding
         * northern canal (excluding the bamboo bridge deck). Returns null if the player is not
         * near fishable water.
         */
        fun resolveWaterTarget(
            playerX: Float,
            playerZ: Float,
            yawRad: Float,
            distanceMeters: Float,
            isBoating: Boolean,
        ): WaterTarget? {
            if (!canStartFishing(playerX, playerZ, isBoating)) return null
            val dist = distanceMeters.coerceIn(MIN_CAST_DIST, MAX_CAST_DIST)
            val desiredX = playerX + sin(yawRad) * dist
            val desiredZ = playerZ + cos(yawRad) * dist

            val usePond = isBoating || pondEllipseRatio(playerX, playerZ) <= POND_CAST_RATIO
            if (usePond) {
                val dx = desiredX - VillageTerrainMath.POND_CENTER_X
                val dz = desiredZ - VillageTerrainMath.POND_CENTER_Z
                val ratio = pondEllipseRatio(desiredX, desiredZ)
                val (cx, cz) = if (ratio <= POND_OPEN_WATER_RATIO) {
                    desiredX to desiredZ
                } else {
                    val scale = POND_OPEN_WATER_RATIO / max(ratio, 1e-4f)
                    (VillageTerrainMath.POND_CENTER_X + dx * scale) to
                        (VillageTerrainMath.POND_CENTER_Z + dz * scale)
                }
                // Ensure the target isn't right under the player/boat
                if (hypot(cx - playerX, cz - playerZ) < 1.6f) {
                    return null
                }
                return WaterTarget(cx, cz, VillageTerrainMath.POND_WATER_Y, isPond = true)
            }

            // Winding northern canal
            var cx = desiredX.coerceIn(-CANAL_MAX_ABS_X, CANAL_MAX_ABS_X)
            if (abs(cx - VillageTerrainMath.BRIDGE_CENTER_X) < BRIDGE_AVOID_HALF_X) {
                cx = if (desiredX >= VillageTerrainMath.BRIDGE_CENTER_X) {
                    VillageTerrainMath.BRIDGE_CENTER_X + BRIDGE_AVOID_HALF_X
                } else {
                    VillageTerrainMath.BRIDGE_CENTER_X - BRIDGE_AVOID_HALF_X
                }
            }
            val centerZ = VillageTerrainMath.canalCenterZ(cx)
            val cz = desiredZ.coerceIn(centerZ - CANAL_OPEN_HALF_Z, centerZ + CANAL_OPEN_HALF_Z)
            if (hypot(cx - playerX, cz - playerZ) < 1.6f) {
                return null
            }
            return WaterTarget(cx, cz, VillageTerrainMath.CANAL_WATER_Y, isPond = false)
        }

        /**
         * Samples a parabolic catenary curve point along the fishing line into [out] (length >= 3).
         */
        fun sampleLinePoint(
            t: Float,
            tipX: Float,
            tipY: Float,
            tipZ: Float,
            bobX: Float,
            bobY: Float,
            bobZ: Float,
            sagMeters: Float,
            out: FloatArray,
        ) {
            val u = t.coerceIn(0f, 1f)
            out[0] = lerp(tipX, bobX, u)
            out[1] = lerp(tipY, bobY, u) - sagMeters * 4f * u * (1f - u)
            out[2] = lerp(tipZ, bobZ, u)
        }

        private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * min(max(t, 0f), 1f)

        private fun wrapAngleRad(a: Float): Float {
            var r = a % TWO_PI
            if (r > PI.toFloat()) r -= TWO_PI
            if (r < -PI.toFloat()) r += TWO_PI
            return r
        }
    }
}
