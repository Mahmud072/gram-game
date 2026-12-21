package com.example.engine.character

import com.example.data.db.BikeColors
import com.example.data.db.VehicleStateEntity
import com.example.domain.VillageConstants
import com.example.domain.ZoneIds
import com.example.engine.world.AabbCollider
import com.example.engine.world.ChunkStreamingEngine
import com.example.engine.world.GroundSurface
import com.example.engine.world.ResolvedPosition2D
import com.example.engine.world.VillageCollision
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure Kotlin controller for the player's 125cc commuter motorbike.
 *
 * Uses right-handed Y-up Filament basis matching [com.example.engine.render.Matrix4Util] and
 * [com.example.engine.camera.CameraController]:
 * - Forward (+Z) = `(sin(yaw), 0, cos(yaw))`
 * - Rider screen-right (`steerInput > 0`) = `(-cos(yaw), 0, sin(yaw))` → decreases `yawDegrees`
 * - Dual-circle collision (front + rear axle circles) with sub-stepping prevents thin-fence
 *   tunneling at top speed while fitting cleanly across the bamboo bridge.
 */
sealed interface RecallBikeResult {
    data class Delivered(val x: Float, val y: Float, val z: Float, val yawDegrees: Float) : RecallBikeResult
    data class RescuedToCourtyard(val x: Float, val y: Float, val z: Float, val yawDegrees: Float) : RecallBikeResult
    data object AlreadyNearby : RecallBikeResult
    data object OnBoat : RecallBikeResult
    data object AlreadyRiding : RecallBikeResult
}

class MotorbikeController {
    var isRiding: Boolean = false
        private set

    var x: Float = VehicleStateEntity.DEFAULT_BIKE_X
        private set

    var y: Float = VillageTerrainMath.getWalkableHeight(
        VehicleStateEntity.DEFAULT_BIKE_X,
        VehicleStateEntity.DEFAULT_BIKE_Z,
    )
        private set

    var z: Float = VehicleStateEntity.DEFAULT_BIKE_Z
        private set

    var yawDegrees: Float = VehicleStateEntity.DEFAULT_BIKE_YAW_DEGREES
        private set

    var speedMps: Float = 0f
        private set

    /** Steering fork visual yaw in radians (negative turns front wheel toward rider's right). */
    var steerAngleRad: Float = 0f
        private set

    /** Smoothed normalized steering input in [-1, 1] (+1 = right). */
    var steerRatio: Float = 0f
        private set

    /** Dynamic cornering lean roll in radians (positive leans toward rider's right). */
    var leanAngleRad: Float = 0f
        private set

    /** Combined slope + brake dive / accel squat pitch in radians (positive dips nose down). */
    var pitchRad: Float = 0f
        private set

    /** Cumulative rolling wheel angle in radians (positive spins forward). */
    var wheelSpinRad: Float = 0f
        private set

    /** Kickstand hinge angle in radians (0 = deployed down, +1.35 = folded back). */
    var kickstandAngleRad: Float = KICKSTAND_DOWN_RAD
        private set

    /** Parked body tilt toward left kickstand in radians (0 when riding). */
    var kickstandRollRad: Float = PARKED_LEAN_RAD
        private set

    var isBraking: Boolean = false
        private set

    var headlightOn: Boolean = false
        private set

    var colorId: String = BikeColors.CRIMSON
        private set

    var odometerMeters: Double = 0.0
        private set

    var fuelPercent: Float = MAX_FUEL_PERCENT
        private set

    val isEcoReserve: Boolean
        get() = fuelPercent <= 0f

    var isDirty: Boolean = false
        private set

    private var lastSafeX: Float = VehicleStateEntity.DEFAULT_BIKE_X
    private var lastSafeZ: Float = VehicleStateEntity.DEFAULT_BIKE_Z
    private var lastSafeYaw: Float = VehicleStateEntity.DEFAULT_BIKE_YAW_DEGREES
    private var dynamicPitchRad: Float = 0f
    private var dustTimerSec: Float = 0f
    private var odometerSinceCheckpoint: Double = 0.0

    val speedKmh: Int
        get() = (abs(speedMps) * 3.6f).roundToInt()

    val speedRatio: Float
        get() = (abs(speedMps) / MAX_SPEED_BRICK_MPS).coerceIn(0f, 1f)

    val gear: Int
        get() {
            val s = abs(speedMps)
            return when {
                s < 0.35f -> 0
                s < 3.8f -> 1
                s < 7.2f -> 2
                s < 10.2f -> 3
                else -> 4
            }
        }

    /**
     * Smooth 4-gear sawtooth playback rate strictly within Android SoundPool bounds `[0.5f, 2.0f]`.
     */
    val enginePitch: Float
        get() {
            val s = abs(speedMps)
            val raw = when {
                s < 0.35f -> 0.70f + (s / 0.35f) * 0.06f
                s < 3.8f -> 0.78f + ((s - 0.35f) / 3.45f) * 0.62f
                s < 7.2f -> 0.96f + ((s - 3.8f) / 3.4f) * 0.54f
                s < 10.2f -> 1.12f + ((s - 7.2f) / 3.0f) * 0.46f
                else -> 1.24f + ((s - 10.2f) / 2.3f).coerceIn(0f, 1f) * 0.42f
            }
            return raw.coerceIn(0.68f, 1.72f)
        }

    val engineVolume: Float
        get() = (0.24f + speedRatio * 0.52f).coerceIn(0.22f, 0.78f)

    val seatX: Float
        get() = x - sin(yawDegrees * DEG_TO_RAD) * SEAT_REAR_OFFSET

    /** Rider root world Y so starter pelvis (bind ~0.90, bike drop ~0.26) rests on the 0.74m saddle. */
    val seatY: Float
        get() = y + SEAT_ROOT_Y_OFFSET

    val seatZ: Float
        get() = z - cos(yawDegrees * DEG_TO_RAD) * SEAT_REAR_OFFSET

    fun syncFromEntity(
        entity: VehicleStateEntity,
        colliders: List<AabbCollider> = VillageLayout.staticColliders,
    ) {
        isRiding = false
        speedMps = 0f
        steerAngleRad = 0f
        steerRatio = 0f
        leanAngleRad = 0f
        dynamicPitchRad = 0f
        isBraking = false
        kickstandAngleRad = KICKSTAND_DOWN_RAD
        kickstandRollRad = PARKED_LEAN_RAD
        dustTimerSec = 0f
        odometerSinceCheckpoint = 0.0
        headlightOn = entity.headlightOn
        colorId = BikeColors.normalize(entity.colorId)
        odometerMeters = if (entity.odometerMeters.isFinite() && entity.odometerMeters >= 0.0) {
            entity.odometerMeters
        } else {
            0.0
        }
        fuelPercent = if (entity.fuelPercent.isFinite()) {
            entity.fuelPercent.coerceIn(0f, MAX_FUEL_PERCENT)
        } else {
            MAX_FUEL_PERCENT
        }
        placeSafelyAt(entity.posX, entity.posZ, entity.yawDegrees, colliders)
        isDirty = false
    }

    fun placeSafelyAt(
        targetX: Float,
        targetZ: Float,
        targetYawDeg: Float,
        colliders: List<AabbCollider> = VillageLayout.staticColliders,
    ) {
        val safeYaw = if (targetYawDeg.isFinite()) normalizeYaw(targetYawDeg) else VehicleStateEntity.DEFAULT_BIKE_YAW_DEGREES
        val rawX = if (targetX.isFinite()) targetX else VehicleStateEntity.DEFAULT_BIKE_X
        val rawZ = if (targetZ.isFinite()) targetZ else VehicleStateEntity.DEFAULT_BIKE_Z
        val resolved = resolveDualCircle(rawX, rawZ, rawX, rawZ, safeYaw, colliders)
        if (isPoseValid(resolved.x, resolved.z, safeYaw, colliders)) {
            x = resolved.x
            z = resolved.z
            yawDegrees = safeYaw
        } else {
            x = VehicleStateEntity.DEFAULT_BIKE_X
            z = VehicleStateEntity.DEFAULT_BIKE_Z
            yawDegrees = VehicleStateEntity.DEFAULT_BIKE_YAW_DEGREES
        }
        y = VillageTerrainMath.getWalkableHeight(x, z)
        pitchRad = computeSlopePitch(x, z, yawDegrees)
        lastSafeX = x
        lastSafeZ = z
        lastSafeYaw = yawDegrees
    }

    /**
     * Safely summons the parked motorbike to a valid dry spot beside the player using an
     * expanding 2-pass ring search (preferring open land/roads/courtyard over crop beds or the
     * narrow bamboo bridge, then allowing them if no other dry spot fits). Never spawns inside
     * deep water or a collider, never adds to [odometerMeters], and falls back to the home
     * courtyard if the player is completely enclosed.
     */
    fun recallNearPlayer(
        playerX: Float,
        playerZ: Float,
        playerYawDeg: Float,
        colliders: List<AabbCollider> = VillageLayout.staticColliders,
        isBoating: Boolean = false,
    ): RecallBikeResult {
        if (isRiding) return RecallBikeResult.AlreadyRiding
        if (isBoating) return RecallBikeResult.OnBoat

        if (!playerX.isFinite() || !playerZ.isFinite()) {
            return parkRecalledAtCourtyard(colliders)
        }

        val currentDist = hypot(playerX - x, playerZ - z)
        if (currentDist <= RECALL_ALREADY_NEAR_METERS &&
            isPoseValid(x, z, yawDegrees, colliders) &&
            !VillageTerrainMath.isBlockedByDeepWater(x, z)
        ) {
            return RecallBikeResult.AlreadyNearby
        }

        val safePlayerYaw = if (playerYawDeg.isFinite()) normalizeYaw(playerYawDeg) else VehicleStateEntity.DEFAULT_BIKE_YAW_DEGREES
        val yawRad = safePlayerYaw * DEG_TO_RAD
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        val leftX = cos(yawRad)
        val leftZ = -sin(yawRad)
        val bound = VillageConstants.PLAYABLE_HALF_BOUND - CAPSULE_HALF_OFFSET - 0.1f
        val playerGroundY = VillageTerrainMath.getWalkableHeight(playerX, playerZ)
        val preferredYaw = normalizeYaw(safePlayerYaw - 90f)
        val altYaw = safePlayerYaw

        for (pass in 0..1) {
            val allowCropOrBridge = pass == 1
            for (dist in RECALL_RADII) {
                for (i in RECALL_DIR_LEFT.indices) {
                    val dl = RECALL_DIR_LEFT[i]
                    val df = RECALL_DIR_FWD[i]
                    val cx = (playerX + (leftX * dl + fwdX * df) * dist).coerceIn(-bound, bound)
                    val cz = (playerZ + (leftZ * dl + fwdZ * df) * dist).coerceIn(-bound, bound)
                    if (hypot(cx - playerX, cz - playerZ) < RECALL_MIN_CLEARANCE_METERS) continue
                    if (VillageTerrainMath.isBlockedByDeepWater(cx, cz)) continue
                    if (!allowCropOrBridge && (isInsideCropPlot(cx, cz) || VillageTerrainMath.isOnAnyBridge(cx, cz))) {
                        continue
                    }
                    val groundY = VillageTerrainMath.getWalkableHeight(cx, cz)
                    if (abs(groundY - playerGroundY) > RECALL_MAX_HEIGHT_DIFF_METERS) continue

                    val chosenYaw = when {
                        isPoseValid(cx, cz, preferredYaw, colliders) -> preferredYaw
                        isPoseValid(cx, cz, altYaw, colliders) -> altYaw
                        else -> null
                    }
                    if (chosenYaw != null) {
                        applyRecalledPose(cx, cz, chosenYaw)
                        return RecallBikeResult.Delivered(x, y, z, yawDegrees)
                    }
                }
            }
        }
        return parkRecalledAtCourtyard(colliders)
    }

    private fun applyRecalledPose(targetX: Float, targetZ: Float, targetYawDeg: Float) {
        x = targetX
        z = targetZ
        yawDegrees = normalizeYaw(targetYawDeg)
        y = VillageTerrainMath.getWalkableHeight(x, z)
        speedMps = 0f
        isBraking = false
        steerAngleRad = 0f
        steerRatio = 0f
        leanAngleRad = 0f
        dynamicPitchRad = 0f
        kickstandAngleRad = KICKSTAND_DOWN_RAD
        kickstandRollRad = PARKED_LEAN_RAD
        pitchRad = computeSlopePitch(x, z, yawDegrees)
        lastSafeX = x
        lastSafeZ = z
        lastSafeYaw = yawDegrees
        isDirty = true
    }

    private fun parkRecalledAtCourtyard(colliders: List<AabbCollider>): RecallBikeResult {
        placeSafelyAt(
            VehicleStateEntity.DEFAULT_BIKE_X,
            VehicleStateEntity.DEFAULT_BIKE_Z,
            VehicleStateEntity.DEFAULT_BIKE_YAW_DEGREES,
            colliders,
        )
        applyRecalledPose(x, z, yawDegrees)
        return RecallBikeResult.RescuedToCourtyard(x, y, z, yawDegrees)
    }

    fun canMountFrom(playerX: Float, playerZ: Float): Boolean {
        if (isRiding || !playerX.isFinite() || !playerZ.isFinite()) return false
        return hypot(playerX - x, playerZ - z) <= MOUNT_RADIUS
    }

    fun mount(): Boolean {
        if (isRiding) return false
        isRiding = true
        speedMps = 0f
        isBraking = false
        dustTimerSec = 0f
        kickstandAngleRad = KICKSTAND_UP_RAD
        kickstandRollRad = 0f
        return true
    }

    fun dismount(
        colliders: List<AabbCollider> = VillageLayout.staticColliders,
        force: Boolean = false,
    ): ShorePoint? {
        if (!isRiding) return null
        if (!force && speedKmh > MAX_DISMOUNT_SPEED_KMH) return null
        val point = findSafeDismountPoint(colliders)
        isRiding = false
        speedMps = 0f
        isBraking = false
        steerAngleRad = 0f
        steerRatio = 0f
        leanAngleRad = 0f
        dynamicPitchRad = 0f
        kickstandAngleRad = KICKSTAND_DOWN_RAD
        kickstandRollRad = PARKED_LEAN_RAD
        pitchRad = computeSlopePitch(x, z, yawDegrees)
        odometerSinceCheckpoint = 0.0
        isDirty = true
        return point
    }

    fun findSafeDismountPoint(
        colliders: List<AabbCollider> = VillageLayout.staticColliders,
    ): ShorePoint {
        val yawRad = yawDegrees * DEG_TO_RAD
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        // Right-handed Y-up screen-left is (+cos, -sin); commuter riders step off left side first.
        val leftX = cos(yawRad)
        val leftZ = -sin(yawRad)
        val bound = VillageConstants.PLAYABLE_HALF_BOUND - 0.5f

        for (dist in DISMOUNT_RADII) {
            for (i in DISMOUNT_DIR_LEFT.indices) {
                val dl = DISMOUNT_DIR_LEFT[i]
                val df = DISMOUNT_DIR_FWD[i]
                val cx = (x + (leftX * dl + fwdX * df) * dist).coerceIn(-bound, bound)
                val cz = (z + (leftZ * dl + fwdZ * df) * dist).coerceIn(-bound, bound)
                if (VillageTerrainMath.isBlockedByDeepWater(cx, cz)) continue
                val resolved = VillageCollision.resolvePlayerPosition(
                    prevX = cx,
                    prevZ = cz,
                    desiredX = cx,
                    desiredZ = cz,
                    radius = VillageConstants.PLAYER_RADIUS,
                    colliders = colliders,
                )
                if (hypot(resolved.x - cx, resolved.z - cz) <= 0.12f &&
                    !VillageTerrainMath.isBlockedByDeepWater(resolved.x, resolved.z)
                ) {
                    val ground = VillageTerrainMath.getWalkableHeight(resolved.x, resolved.z)
                    return ShorePoint(resolved.x, ground, resolved.z, yawDegrees)
                }
            }
        }
        val fbX = if (!VillageTerrainMath.isBlockedByDeepWater(lastSafeX, lastSafeZ)) lastSafeX else VillageConstants.SPAWN_X
        val fbZ = if (!VillageTerrainMath.isBlockedByDeepWater(lastSafeX, lastSafeZ)) lastSafeZ else VillageConstants.SPAWN_Z
        return ShorePoint(fbX, VillageTerrainMath.getWalkableHeight(fbX, fbZ), fbZ, lastSafeYaw)
    }

    fun resetForMenu() {
        isRiding = false
        speedMps = 0f
        steerAngleRad = 0f
        steerRatio = 0f
        leanAngleRad = 0f
        dynamicPitchRad = 0f
        isBraking = false
        kickstandAngleRad = KICKSTAND_DOWN_RAD
        kickstandRollRad = PARKED_LEAN_RAD
        pitchRad = computeSlopePitch(x, z, yawDegrees)
    }

    fun setHeadlight(on: Boolean) {
        headlightOn = on
    }

    fun setColor(newColorId: String) {
        colorId = BikeColors.normalize(newColorId)
    }

    fun setFuel(percent: Float) {
        fuelPercent = if (percent.isFinite()) percent.coerceIn(0f, MAX_FUEL_PERCENT) else MAX_FUEL_PERCENT
    }

    fun clearDirty() {
        isDirty = false
    }

    fun step(
        dtSec: Float,
        throttle: Float,
        brake: Float,
        steerInput: Float,
        colliders: List<AabbCollider> = VillageLayout.staticColliders,
        isRaining: Boolean = false,
        onDustBurst: ((Float, Float, Float, Boolean) -> Unit)? = null,
        onOdometerCheckpoint: (() -> Unit)? = null,
        unlockedZoneIds: Set<String> = setOf(ZoneIds.CORE_VILLAGE),
    ) {
        val dt = if (dtSec.isFinite()) dtSec.coerceIn(0f, MAX_DT_SEC) else 0f
        if (dt <= 0f) return

        val standAlpha = 1f - exp(-10f * dt)
        val targetStand = if (isRiding) KICKSTAND_UP_RAD else KICKSTAND_DOWN_RAD
        val targetStandRoll = if (isRiding) 0f else PARKED_LEAN_RAD
        kickstandAngleRad += (targetStand - kickstandAngleRad) * standAlpha
        kickstandRollRad += (targetStandRoll - kickstandRollRad) * standAlpha

        if (!isRiding) {
            speedMps = 0f
            isBraking = false
            leanAngleRad *= (1f - standAlpha)
            steerAngleRad *= (1f - standAlpha)
            steerRatio *= (1f - standAlpha)
            dynamicPitchRad *= (1f - standAlpha)
            pitchRad = computeSlopePitch(x, z, yawDegrees)
            return
        }

        val rawThrottle = if (throttle.isFinite()) throttle.coerceIn(0f, 1f) else 0f
        val rawBrake = if (brake.isFinite()) brake.coerceIn(0f, 1f) else 0f
        val rawSteer = if (steerInput.isFinite()) steerInput.coerceIn(-1f, 1f) else 0f
        val deadSteer = if (abs(rawSteer) < STEER_DEADZONE) 0f else rawSteer

        val surface = VillageTerrainMath.surfaceAt(x, z)
        val onCropPlot = isInsideCropPlot(x, z)
        val baseMax = maxSpeedFor(surface, onCropPlot)
        val maxForward = if (isEcoReserve) min(baseMax, ECO_RESERVE_SPEED_MPS) else baseMax
        val rainGrip = if (isRaining) 0.88f else 1.0f

        var accel = 0f
        isBraking = rawBrake > 0.08f
        if (rawThrottle > 0.05f && rawBrake <= 0.1f) {
            if (speedMps < -0.1f) {
                accel = BRAKE_DECEL_MPS2 * rawThrottle * rainGrip
            } else {
                val torqueCurve = (1.0f - (speedMps / (maxForward + 2.5f)).coerceIn(0f, 0.55f))
                accel = ACCEL_MPS2 * rawThrottle * torqueCurve * rainGrip
            }
        } else if (rawBrake > 0.05f) {
            if (speedMps > 0.18f) {
                accel = -BRAKE_DECEL_MPS2 * rawBrake * rainGrip
            } else {
                accel = -REVERSE_ACCEL_MPS2 * rawBrake
            }
        } else {
            val drag = COAST_DRAG_MPS2 * if (surface == GroundSurface.GRASS || onCropPlot) 1.45f else 1.0f
            if (abs(speedMps) <= drag * dt) {
                speedMps = 0f
            } else {
                accel = if (speedMps > 0f) -drag else drag
            }
        }

        speedMps += accel * dt
        // Gently bleed overspeed when entering a slower surface (e.g. brick -> mud/crop plot)
        if (speedMps > maxForward) {
            speedMps = (speedMps - SURFACE_BLEED_MPS2 * dt).coerceAtLeast(maxForward)
        } else if (speedMps < MAX_REVERSE_MPS) {
            speedMps = MAX_REVERSE_MPS
        }

        // Steering response + speed-sensitive turn rate (screen-right -> negative yaw delta)
        val steerBlend = 1f - exp(-11f * dt)
        steerRatio += (deadSteer - steerRatio) * steerBlend
        val absSpeed = abs(speedMps)
        val moveGate = (absSpeed / 1.15f).coerceIn(0f, 1f)
        val highSpeedScale = 1f - 0.36f * speedRatio
        val reverseSign = if (speedMps < -0.05f) -1f else 1f
        val yawRateDeg = MAX_YAW_RATE_DEG_SEC * steerRatio * moveGate * highSpeedScale * reverseSign
        yawDegrees = normalizeYaw(yawDegrees - yawRateDeg * dt)

        // Subtle rail-centering nudge on the narrow bamboo bridge when riding nearly straight
        if (VillageTerrainMath.isOnBridge(x, z) && abs(deadSteer) < 0.2f && speedMps > 1.2f) {
            val targetHeading = if (cos(yawDegrees * DEG_TO_RAD) >= 0f) 0f else 180f
            val headingDiff = shortestAngleDelta(yawDegrees, targetHeading)
            if (abs(headingDiff) < 30f) {
                yawDegrees = normalizeYaw(yawDegrees + headingDiff * (1f - exp(-2.2f * dt)))
            }
        }

        // Sub-stepped dual-circle translation prevents tunneling thin 0.35m fences at 12.5 m/s
        val yawRad = yawDegrees * DEG_TO_RAD
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        val totalDist = speedMps * dt
        val steps = if (abs(totalDist) > SUBSTEP_MAX_METERS) {
            ceil(abs(totalDist) / SUBSTEP_MAX_METERS).toInt().coerceIn(1, MAX_SUBSTEPS)
        } else {
            1
        }
        val stepDist = totalDist / steps.toFloat()
        val prevX = x
        val prevZ = z
        var hitObstacle = false

        for (s in 0 until steps) {
            val desiredX = x + fwdX * stepDist
            val desiredZ = z + fwdZ * stepDist
            val resolved = resolveDualCircle(x, z, desiredX, desiredZ, yawDegrees, colliders, unlockedZoneIds)
            val pushed = hypot(resolved.x - desiredX, resolved.z - desiredZ)
            x = resolved.x
            z = resolved.z
            if (pushed > 0.04f) {
                hitObstacle = true
            }
        }

        val movedDist = hypot(x - prevX, z - prevZ)
        if (hitObstacle && abs(totalDist) > 1e-4f) {
            val progressRatio = (movedDist / abs(totalDist)).coerceIn(0f, 1f)
            if (progressRatio < 0.25f) {
                speedMps *= 0.22f
            } else {
                speedMps *= (0.65f + 0.35f * progressRatio)
            }
        }

        y = VillageTerrainMath.getWalkableHeight4x(x, z)
        if (isPoseValid(x, z, yawDegrees, colliders)) {
            lastSafeX = x
            lastSafeZ = z
            lastSafeYaw = yawDegrees
        }

        if (movedDist > 1e-4f) {
            val signedMoved = if (speedMps >= 0f) movedDist else -movedDist
            wheelSpinRad = (wheelSpinRad + signedMoved / WHEEL_RADIUS) % TWO_PI
            odometerMeters += movedDist.toDouble()
            odometerSinceCheckpoint += movedDist.toDouble()
            if (fuelPercent > 0f) {
                fuelPercent = (fuelPercent - movedDist / FUEL_METERS_PER_PERCENT).coerceAtLeast(0f)
            }
            isDirty = true
            if (odometerSinceCheckpoint >= ODOMETER_CHECKPOINT_METERS) {
                odometerSinceCheckpoint = 0.0
                onOdometerCheckpoint?.invoke()
            }
        }

        // Visual fork angle, cornering lean, and brake-dive / accel-squat pitch
        val forkTarget = -steerRatio * MAX_FORK_STEER_RAD * (1f - 0.30f * speedRatio)
        steerAngleRad += (forkTarget - steerAngleRad) * steerBlend
        val leanTarget = steerRatio * MAX_LEAN_RAD * (absSpeed / 7.5f).coerceIn(0f, 1f) * reverseSign
        leanAngleRad += (leanTarget - leanAngleRad) * (1f - exp(-8.5f * dt))

        val targetDynPitch = when {
            isBraking && speedMps > 0.8f -> 0.075f * rawBrake
            rawThrottle > 0.3f && accel > 1.0f -> -0.055f * rawThrottle
            else -> 0f
        }
        dynamicPitchRad += (targetDynPitch - dynamicPitchRad) * (1f - exp(-9.0f * dt))
        val targetPitch = computeSlopePitch(x, z, yawDegrees) + dynamicPitchRad
        pitchRad += (targetPitch - pitchRad) * (1f - exp(-12.0f * dt))

        // Rear-tire dust puff (mud/grass) or rain splash
        val shouldEmitDust = absSpeed > 3.2f && (isRaining || surface == GroundSurface.MUD || surface == GroundSurface.GRASS)
        if (shouldEmitDust && onDustBurst != null) {
            dustTimerSec -= dt
            if (dustTimerSec <= 0f) {
                dustTimerSec = (0.18f - 0.07f * speedRatio).coerceAtLeast(0.09f)
                val rearX = x - fwdX * HALF_WHEELBASE
                val rearZ = z - fwdZ * HALF_WHEELBASE
                onDustBurst(rearX, y + 0.08f, rearZ, isRaining)
            }
        }
    }

    private fun resolveDualCircle(
        prevX: Float,
        prevZ: Float,
        desiredX: Float,
        desiredZ: Float,
        yawDeg: Float,
        colliders: List<AabbCollider>,
        unlockedZoneIds: Set<String> = setOf(ZoneIds.CORE_VILLAGE),
    ): ResolvedPosition2D {
        val zoneClamped = ChunkStreamingEngine.clampToUnlockedWorld(
            prevX = prevX,
            prevZ = prevZ,
            desiredX = desiredX,
            desiredZ = desiredZ,
            unlockedZones = unlockedZoneIds,
        )
        val bound = if (unlockedZoneIds.size > 1) {
            ChunkStreamingEngine.PLAYABLE_HALF_4X - CAPSULE_HALF_OFFSET
        } else {
            VillageConstants.PLAYABLE_HALF_BOUND - CAPSULE_HALF_OFFSET
        }
        val yawRad = yawDeg * DEG_TO_RAD
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        var cx = zoneClamped.x.coerceIn(-bound, bound)
        var cz = zoneClamped.z.coerceIn(-bound, bound)

        repeat(2) {
            val fx = cx + fwdX * CAPSULE_HALF_OFFSET
            val fz = cz + fwdZ * CAPSULE_HALF_OFFSET
            val resF = VillageCollision.resolvePlayerPosition(
                prevX = prevX + fwdX * CAPSULE_HALF_OFFSET,
                prevZ = prevZ + fwdZ * CAPSULE_HALF_OFFSET,
                desiredX = fx,
                desiredZ = fz,
                radius = CAPSULE_RADIUS,
                colliders = colliders,
                maxBound = bound,
            )
            val rx = cx - fwdX * CAPSULE_HALF_OFFSET
            val rz = cz - fwdZ * CAPSULE_HALF_OFFSET
            val resR = VillageCollision.resolvePlayerPosition(
                prevX = prevX - fwdX * CAPSULE_HALF_OFFSET,
                prevZ = prevZ - fwdZ * CAPSULE_HALF_OFFSET,
                desiredX = rx,
                desiredZ = rz,
                radius = CAPSULE_RADIUS,
                colliders = colliders,
                maxBound = bound,
            )
            cx = ((resF.x + resR.x) * 0.5f).coerceIn(-bound, bound)
            cz = ((resF.z + resR.z) * 0.5f).coerceIn(-bound, bound)
        }

        // Strict deep-water gate for center, front axle, and rear axle with shoreline slide
        if (touchesDeepWater(cx, cz, fwdX, fwdZ)) {
            val slideX = !touchesDeepWater(cx, prevZ, fwdX, fwdZ)
            val slideZ = !touchesDeepWater(prevX, cz, fwdX, fwdZ)
            when {
                slideX -> cz = prevZ
                slideZ -> cx = prevX
                else -> {
                    cx = prevX
                    cz = prevZ
                }
            }
        }

        // Final pushout safety on center if an opposite-side pinch occurred
        val centerRes = VillageCollision.resolvePlayerPosition(
            prevX = prevX,
            prevZ = prevZ,
            desiredX = cx,
            desiredZ = cz,
            radius = CAPSULE_RADIUS,
            colliders = colliders,
        )
        return ResolvedPosition2D(
            centerRes.x.coerceIn(-bound, bound),
            centerRes.z.coerceIn(-bound, bound),
        )
    }

    private fun touchesDeepWater(cx: Float, cz: Float, fwdX: Float, fwdZ: Float): Boolean {
        if (VillageTerrainMath.isBlockedByDeepWater(cx, cz)) return true
        val fx = cx + fwdX * CAPSULE_HALF_OFFSET
        val fz = cz + fwdZ * CAPSULE_HALF_OFFSET
        if (VillageTerrainMath.isBlockedByDeepWater(fx, fz)) return true
        val rx = cx - fwdX * CAPSULE_HALF_OFFSET
        val rz = cz - fwdZ * CAPSULE_HALF_OFFSET
        return VillageTerrainMath.isBlockedByDeepWater(rx, rz)
    }

    private fun isPoseValid(
        cx: Float,
        cz: Float,
        yawDeg: Float,
        colliders: List<AabbCollider>,
    ): Boolean {
        val yawRad = yawDeg * DEG_TO_RAD
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        if (touchesDeepWater(cx, cz, fwdX, fwdZ)) return false
        val fx = cx + fwdX * CAPSULE_HALF_OFFSET
        val fz = cz + fwdZ * CAPSULE_HALF_OFFSET
        val rx = cx - fwdX * CAPSULE_HALF_OFFSET
        val rz = cz - fwdZ * CAPSULE_HALF_OFFSET
        for (box in colliders) {
            if (circleHitsBox(fx, fz, CAPSULE_RADIUS * 0.85f, box)) return false
            if (circleHitsBox(rx, rz, CAPSULE_RADIUS * 0.85f, box)) return false
        }
        return true
    }

    private fun circleHitsBox(cx: Float, cz: Float, radius: Float, box: AabbCollider): Boolean {
        val qx = cx.coerceIn(box.minX, box.maxX)
        val qz = cz.coerceIn(box.minZ, box.maxZ)
        val dx = cx - qx
        val dz = cz - qz
        return dx * dx + dz * dz < radius * radius
    }

    private fun computeSlopePitch(cx: Float, cz: Float, yawDeg: Float): Float {
        val yawRad = yawDeg * DEG_TO_RAD
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        val frontY = VillageTerrainMath.getWalkableHeight(cx + fwdX * HALF_WHEELBASE, cz + fwdZ * HALF_WHEELBASE)
        val rearY = VillageTerrainMath.getWalkableHeight(cx - fwdX * HALF_WHEELBASE, cz - fwdZ * HALF_WHEELBASE)
        // Positive rotX in Matrix4Util dips +Z nose downward, so climbing requires negative pitch.
        return (-atan2(frontY - rearY, HALF_WHEELBASE * 2f)).coerceIn(-0.42f, 0.42f)
    }

    private fun normalizeYaw(deg: Float): Float = ((deg % 360f) + 360f) % 360f

    private fun shortestAngleDelta(fromDeg: Float, toDeg: Float): Float {
        var diff = ((toDeg - fromDeg + 540f) % 360f) - 180f
        if (diff < -180f) diff += 360f
        return diff
    }

    companion object {
        const val WHEEL_RADIUS = 0.30f
        const val HALF_WHEELBASE = 0.58f
        const val CAPSULE_RADIUS = 0.42f
        const val CAPSULE_HALF_OFFSET = 0.56f
        const val MOUNT_RADIUS = 2.65f
        const val MAX_DISMOUNT_SPEED_KMH = 4

        const val MAX_SPEED_BRICK_MPS = 12.5f
        const val MAX_SPEED_MUD_MPS = 10.0f
        const val MAX_SPEED_GRASS_MPS = 8.0f
        const val MAX_SPEED_WOOD_MPS = 6.5f
        const val MAX_SPEED_CROP_PLOT_MPS = 4.5f
        const val MAX_REVERSE_MPS = -2.4f

        const val MAX_FUEL_PERCENT = 100f
        const val FUEL_METERS_PER_PERCENT = 45.0f
        const val ECO_RESERVE_SPEED_MPS = 4.2f
        const val LOW_FUEL_WARN_PERCENT = 25f
        const val CRITICAL_FUEL_PERCENT = 15f
        const val MIN_REFUEL_COST_TAKA = 5L
        const val FULL_TANK_EPSILON = 0.5f

        private const val ACCEL_MPS2 = 7.4f
        private const val BRAKE_DECEL_MPS2 = 13.5f
        private const val REVERSE_ACCEL_MPS2 = 4.2f
        private const val COAST_DRAG_MPS2 = 2.6f
        private const val SURFACE_BLEED_MPS2 = 6.8f
        private const val MAX_YAW_RATE_DEG_SEC = 108f
        private const val MAX_FORK_STEER_RAD = 0.52f
        private const val MAX_LEAN_RAD = 0.28f
        private const val KICKSTAND_DOWN_RAD = 0f
        private const val KICKSTAND_UP_RAD = 1.35f
        private const val PARKED_LEAN_RAD = -0.14f
        private const val STEER_DEADZONE = 0.08f
        private const val SUBSTEP_MAX_METERS = 0.18f
        private const val MAX_SUBSTEPS = 5
        private const val MAX_DT_SEC = 0.05f
        private const val ODOMETER_CHECKPOINT_METERS = 10.0
        private const val SEAT_REAR_OFFSET = 0.20f
        private const val SEAT_ROOT_Y_OFFSET = 0.18f
        private const val DEG_TO_RAD = (PI / 180.0).toFloat()
        private const val TWO_PI = (PI * 2.0).toFloat()

        const val RECALL_ALREADY_NEAR_METERS = 2.8f
        private const val RECALL_MIN_CLEARANCE_METERS = 1.85f
        private const val RECALL_MAX_HEIGHT_DIFF_METERS = 1.25f

        private val DISMOUNT_RADII = floatArrayOf(1.05f, 1.45f)
        // Left, right, back-left, back-right, front-left, front-right, back, front
        private val DISMOUNT_DIR_LEFT = floatArrayOf(1f, -1f, 0.707f, -0.707f, 0.707f, -0.707f, 0f, 0f)
        private val DISMOUNT_DIR_FWD = floatArrayOf(0f, 0f, -0.707f, -0.707f, 0.707f, 0.707f, -1f, 1f)

        private val RECALL_RADII = floatArrayOf(2.35f, 3.0f, 3.8f, 4.8f, 6.0f, 7.6f)
        // 12 directions preferring front-side and side arrival in player's peripheral view
        private val RECALL_DIR_LEFT = floatArrayOf(
            -0.707f, 0.707f, -1f, 1f, 0f, -0.5f, 0.5f, -0.866f, 0.866f, -0.707f, 0.707f, 0f,
        )
        private val RECALL_DIR_FWD = floatArrayOf(
            0.707f, 0.707f, 0f, 0f, 1f, 0.866f, 0.866f, -0.5f, -0.5f, -0.707f, -0.707f, -1f,
        )

        fun maxSpeedFor(surface: GroundSurface, onCropPlot: Boolean): Float {
            if (onCropPlot) return MAX_SPEED_CROP_PLOT_MPS
            return when (surface) {
                GroundSurface.BRICK -> MAX_SPEED_BRICK_MPS
                GroundSurface.MUD -> MAX_SPEED_MUD_MPS
                GroundSurface.GRASS -> MAX_SPEED_GRASS_MPS
                GroundSurface.WOOD -> MAX_SPEED_WOOD_MPS
            }
        }

        fun isInsideCropPlot(x: Float, z: Float): Boolean {
            if (x !in -18.5f..-9.3f || z !in -5.5f..8.9f) return false
            val plots = VillageLayout.cropPlotPositions
            for (i in plots.indices) {
                val p = plots[i]
                if (abs(x - p.first) <= 1.85f && abs(z - p.second) <= 1.25f) return true
            }
            return false
        }

        fun computeRefuelCostTaka(fuelPercent: Float): Long {
            if (!fuelPercent.isFinite() || fuelPercent >= MAX_FUEL_PERCENT - FULL_TANK_EPSILON) return 0L
            val missing = (MAX_FUEL_PERCENT - fuelPercent.coerceIn(0f, MAX_FUEL_PERCENT)).toDouble()
            return ceil(missing).toLong().coerceAtLeast(MIN_REFUEL_COST_TAKA)
        }
    }
}
