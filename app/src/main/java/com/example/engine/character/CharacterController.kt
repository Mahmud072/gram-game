package com.example.engine.character

import com.example.data.db.CameraMode
import com.example.domain.CharacterActionAnim
import com.example.domain.InteractableZone
import com.example.domain.VillageConstants
import com.example.domain.ZoneIds
import com.example.engine.input.TouchInputState
import com.example.engine.world.AabbCollider
import com.example.engine.world.ChunkStreamingEngine
import com.example.engine.world.ResolvedPosition2D
import com.example.engine.world.VillageCollision
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

data class CharacterAnimState(
    val stridePhase: Float,
    val speedRatio: Float, // 0 = idle, ~0.55 = walk, 1.0 = run
    val isGrounded: Boolean,
    val interactProgress: Float, // 0 = none, 0..1 = active swing
    val idleTime: Float,
    val actionAnim: CharacterActionAnim = CharacterActionAnim.NONE,
    val actionProgress: Float = 0f,
    val isSittingInBoat: Boolean = false,
    val isRidingBike: Boolean = false,
    val bikeSteerRatio: Float = 0f,
    val bikeLeanRad: Float = 0f,
)

/**
 * Playable villager movement controller with camera-relative locomotion, smooth turn interpolation,
 * jump/gravity physics, terrain snapping, anti-slide stride phase, and proximity interact scanning.
 */
class CharacterController {
    var posX: Float = VillageConstants.SPAWN_X
        private set
    var posY: Float = VillageConstants.SPAWN_Y
        private set
    var posZ: Float = VillageConstants.SPAWN_Z
        private set
    var yawDegrees: Float = VillageConstants.SPAWN_YAW_DEGREES
        private set

    var velX: Float = 0f
        private set
    var velY: Float = 0f
        private set
    var velZ: Float = 0f
        private set
    var isGrounded: Boolean = true
        private set
    var isRunning: Boolean = false
        private set

    var isDirty: Boolean = false
        private set

    private var stridePhase: Float = 0f
    private var idleTime: Float = 0f
    private var interactTimer: Float = 0f
    private var activeActionAnim: CharacterActionAnim = CharacterActionAnim.NONE
    private var activeActionTimer: Float = 0f
    private var activeActionDuration: Float = 0.36f
    private var lastFootstepHalfCycle: Int = 0

    fun teleport(
        x: Float,
        y: Float,
        z: Float,
        yawDeg: Float,
        unlockedZoneIds: Set<String> = setOf(ZoneIds.CORE_VILLAGE),
    ) {
        val clamped = ChunkStreamingEngine.clampToUnlockedWorld(
            prevX = 0f,
            prevZ = 0f,
            desiredX = x,
            desiredZ = z,
            unlockedZones = unlockedZoneIds,
        )
        posX = clamped.x
        posZ = clamped.z
        val ground = VillageTerrainMath.getWalkableHeight4x(posX, posZ)
        posY = if (y.isFinite() && y >= ground - 0.1f && y < ground + 8f) y else ground
        yawDegrees = ((yawDeg % 360f) + 360f) % 360f
        velX = 0f
        velY = 0f
        velZ = 0f
        isGrounded = abs(posY - ground) < 0.08f
        isDirty = false
    }

    fun clearDirty() {
        isDirty = false
    }

    fun triggerInteractAnimation() {
        interactTimer = INTERACT_DURATION
        activeActionAnim = CharacterActionAnim.WAVE
        activeActionDuration = INTERACT_DURATION
        activeActionTimer = INTERACT_DURATION
    }

    fun triggerActionAnimation(anim: CharacterActionAnim, durationSec: Float = 0.36f) {
        if (anim == CharacterActionAnim.NONE) {
            activeActionAnim = CharacterActionAnim.NONE
            activeActionTimer = 0f
            return
        }
        val dur = if (durationSec.isFinite()) durationSec.coerceIn(0.14f, 1.5f) else 0.36f
        activeActionAnim = anim
        activeActionDuration = dur
        activeActionTimer = dur
        interactTimer = dur
    }

    fun setYawDegrees(yawDeg: Float) {
        if (!yawDeg.isFinite()) return
        yawDegrees = ((yawDeg % 360f) + 360f) % 360f
    }

    fun faceToward(worldX: Float, worldZ: Float) {
        val dx = worldX - posX
        val dz = worldZ - posZ
        if (dx * dx + dz * dz < 1e-4f) return
        val targetYaw = atan2(dx, dz) * RAD_TO_DEG
        yawDegrees = lerpAngle(yawDegrees, targetYaw, 0.72f)
    }

    fun resolveAgainstColliders(colliders: List<AabbCollider>): Boolean {
        val resolved = VillageCollision.resolvePlayerPosition(
            prevX = posX,
            prevZ = posZ,
            desiredX = posX,
            desiredZ = posZ,
            colliders = colliders,
        )
        val moved = hypot(resolved.x - posX, resolved.z - posZ) > 1e-4f
        if (moved) {
            posX = resolved.x
            posZ = resolved.z
            val ground = VillageTerrainMath.getWalkableHeight4x(posX, posZ)
            if (isGrounded || posY < ground) {
                posY = ground
            }
            velX = 0f
            velZ = 0f
            isDirty = true
        }
        return moved
    }

    fun update(
        dt: Float,
        input: TouchInputState,
        cameraYawDegrees: Float,
        cameraMode: CameraMode,
        canMove: Boolean,
        colliders: List<AabbCollider> = VillageLayout.staticColliders,
        unlockedZoneIds: Set<String> = setOf(ZoneIds.CORE_VILLAGE),
        onFootstep: () -> Unit = {},
    ): CharacterAnimState {
        val clampedDt = dt.coerceIn(0.001f, 0.05f)
        idleTime += clampedDt
        if (interactTimer > 0f) {
            interactTimer = (interactTimer - clampedDt).coerceAtLeast(0f)
        }
        if (activeActionTimer > 0f) {
            activeActionTimer = (activeActionTimer - clampedDt).coerceAtLeast(0f)
            if (activeActionTimer <= 0f) {
                activeActionAnim = CharacterActionAnim.NONE
            }
        }

        val rawX = if (canMove) input.moveX else 0f
        val rawY = if (canMove) input.moveY else 0f
        val mag = hypot(rawX, rawY)
        val deadZone = 0.12f
        val normalizedMag = if (mag <= deadZone) 0f else ((mag - deadZone) / (1f - deadZone)).coerceIn(0f, 1f)
        val dirInX = if (mag > deadZone) rawX / mag else 0f
        val dirInY = if (mag > deadZone) rawY / mag else 0f

        val sprintActive = canMove && normalizedMag > 0.35f && input.isRunToggled
        isRunning = sprintActive
        val maxSpeed = if (sprintActive) VillageConstants.RUN_SPEED_MPS else VillageConstants.WALK_SPEED_MPS

        // Camera-relative basis in right-handed Y-up:
        // forward = (sin yaw, 0, cos yaw)
        // screen-right = forward x up = (-cos yaw, 0, sin yaw)
        val camRad = cameraYawDegrees * DEG_TO_RAD
        val fwdX = sin(camRad)
        val fwdZ = cos(camRad)
        val rightX = -cos(camRad)
        val rightZ = sin(camRad)

        val targetVx = (fwdX * dirInY + rightX * dirInX) * maxSpeed * normalizedMag
        val targetVz = (fwdZ * dirInY + rightZ * dirInX) * maxSpeed * normalizedMag
        val accelRate = if (normalizedMag > 0f) 11.5f else 14.0f
        val blend = 1f - exp(-accelRate * clampedDt)
        velX += (targetVx - velX) * blend
        velZ += (targetVz - velZ) * blend

        if (canMove && input.consumeJump() && isGrounded) {
            velY = VillageConstants.JUMP_VELOCITY_MPS
            isGrounded = false
        } else if (!canMove) {
            input.consumeJump()
        }

        // Integrate horizontal displacement + sliding collision + 4x unlocked zone boundary
        val prevX = posX
        val prevZ = posZ
        val desiredX = posX + velX * clampedDt
        val desiredZ = posZ + velZ * clampedDt
        val zoneClamped = ChunkStreamingEngine.clampToUnlockedWorld(
            prevX = prevX,
            prevZ = prevZ,
            desiredX = desiredX,
            desiredZ = desiredZ,
            unlockedZones = unlockedZoneIds,
        )
        val expandedLimit = if (unlockedZoneIds.size > 1) {
            ChunkStreamingEngine.PLAYABLE_HALF_4X
        } else {
            VillageConstants.PLAYABLE_HALF_BOUND
        }
        val resolved = if (expandedLimit > VillageConstants.PLAYABLE_HALF_BOUND) {
            resolveExpandedColliderSlide(prevX, prevZ, zoneClamped.x, zoneClamped.z, colliders, unlockedZoneIds)
        } else {
            VillageCollision.resolvePlayerPosition(
                prevX = prevX,
                prevZ = prevZ,
                desiredX = zoneClamped.x,
                desiredZ = zoneClamped.z,
                colliders = colliders,
            )
        }
        val actualDx = resolved.x - prevX
        val actualDz = resolved.z - prevZ
        val actualHorizDist = hypot(actualDx, actualDz)
        posX = resolved.x
        posZ = resolved.z
        if (actualHorizDist > 1e-4f) {
            isDirty = true
        }

        // Integrate vertical motion & 4x terrain/bridge grounding
        velY += VillageConstants.GRAVITY_MPS2 * clampedDt
        posY += velY * clampedDt
        val groundY = VillageTerrainMath.getWalkableHeight4x(posX, posZ)
        if (posY <= groundY + if (isGrounded && velY <= 0f) 0.22f else 0f) {
            posY = groundY
            velY = 0f
            isGrounded = true
        } else {
            isGrounded = false
        }

        // Character facing rotation
        if (cameraMode == CameraMode.FIRST_PERSON && canMove) {
            yawDegrees = ((cameraYawDegrees % 360f) + 360f) % 360f
        } else if (normalizedMag > 0.08f) {
            val desiredYaw = atan2(targetVx, targetVz) * RAD_TO_DEG
            yawDegrees = lerpAngle(yawDegrees, desiredYaw, 1f - exp(-10.5f * clampedDt))
            isDirty = true
        }

        // Advance stride phase directly from actual moved distance so feet do not slide when stopped by walls
        val actualSpeed = actualHorizDist / clampedDt
        val speedRatio = (actualSpeed / VillageConstants.RUN_SPEED_MPS).coerceIn(0f, 1f)
        if (isGrounded && actualHorizDist > 0.002f) {
            stridePhase += actualHorizDist * STRIDE_RAD_PER_METER
            val halfCycle = (stridePhase / PI.toFloat()).toInt()
            if (halfCycle != lastFootstepHalfCycle) {
                lastFootstepHalfCycle = halfCycle
                onFootstep()
            }
        }

        return CharacterAnimState(
            stridePhase = stridePhase,
            speedRatio = if (isGrounded) speedRatio else min(speedRatio, 0.35f),
            isGrounded = isGrounded,
            interactProgress = if (interactTimer > 0f) (1f - (interactTimer / activeActionDuration.coerceAtLeast(0.1f))).coerceIn(0f, 1f) else 0f,
            idleTime = idleTime,
            actionAnim = activeActionAnim,
            actionProgress = if (activeActionTimer > 0f) (1f - (activeActionTimer / activeActionDuration.coerceAtLeast(0.1f))).coerceIn(0f, 1f) else 0f,
            isSittingInBoat = false,
        )
    }

    fun findNearestInteractable(
        zones: List<InteractableZone> = VillageLayout.interactableZones,
    ): InteractableZone? {
        val yawRad = yawDegrees * DEG_TO_RAD
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        var best: InteractableZone? = null
        var bestScore = Float.MAX_VALUE
        for (zone in zones) {
            val dx = zone.x - posX
            val dz = zone.z - posZ
            val d = hypot(dx, dz)
            if (d <= zone.radius) {
                val facingDot = if (d > 0.05f) (dx * fwdX + dz * fwdZ) / d else 1f
                val score = d - facingDot * 0.45f
                if (score < bestScore) {
                    bestScore = score
                    best = zone
                }
            }
        }
        return best
    }

    private fun resolveExpandedColliderSlide(
        prevX: Float,
        prevZ: Float,
        desiredX: Float,
        desiredZ: Float,
        colliders: List<AabbCollider>,
        unlockedZoneIds: Set<String>,
    ): ResolvedPosition2D {
        val collided = VillageCollision.resolvePlayerPosition(
            prevX = prevX,
            prevZ = prevZ,
            desiredX = desiredX,
            desiredZ = desiredZ,
            colliders = colliders,
            maxBound = ChunkStreamingEngine.PLAYABLE_HALF_4X,
        )
        return ChunkStreamingEngine.clampToUnlockedWorld(
            prevX = prevX,
            prevZ = prevZ,
            desiredX = collided.x,
            desiredZ = collided.z,
            unlockedZones = unlockedZoneIds,
        )
    }

    private fun lerpAngle(current: Float, target: Float, t: Float): Float {
        var diff = ((target - current + 540f) % 360f) - 180f
        if (diff < -180f) diff += 360f
        return ((current + diff * t) % 360f + 360f) % 360f
    }

    companion object {
        private const val DEG_TO_RAD = (PI / 180.0).toFloat()
        private const val RAD_TO_DEG = (180.0 / PI).toFloat()
        private const val STRIDE_RAD_PER_METER = 4.15f
        private const val INTERACT_DURATION = 0.42f
    }
}
