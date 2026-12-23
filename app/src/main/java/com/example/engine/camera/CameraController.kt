package com.example.engine.camera

import com.example.data.db.CameraMode
import com.example.domain.VillageConstants
import com.example.engine.world.AabbCollider
import com.example.engine.world.VillageCollision
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

data class CameraPose(
    val eyeX: Float,
    val eyeY: Float,
    val eyeZ: Float,
    val targetX: Float,
    val targetY: Float,
    val targetZ: Float,
    val hideCharacterHead: Boolean,
    val hideFullCharacter: Boolean,
)

/**
 * Dual-camera controller supporting:
 * - Live scenic orbiting camera for the transparent Main Menu.
 * - First Person eye-level camera with smooth look controls and pitch clamp.
 * - Third Person smooth-follow orbit camera with distance control and wall/terrain collision pullback.
 * - Smooth cubic-eased transitions when switching between modes without resetting player state.
 */
class CameraController {
    var mode: CameraMode = CameraMode.THIRD_PERSON
        private set

    var isMenuOrbit: Boolean = true
        private set

    var isPhotoMode: Boolean = false
        private set

    var isBoating: Boolean = false
        private set

    var isRidingBike: Boolean = false
        private set

    var currentFovDegrees: Float = BASE_FOV_DEGREES
        private set

    var yawDegrees: Float = VillageConstants.SPAWN_YAW_DEGREES
    var pitchDegrees: Float = 14f
    var thirdPersonDistance: Float = VillageConstants.DEFAULT_TPS_DISTANCE

    private var bikeSpeedRatio: Float = 0f
    private var bikeYawDegrees: Float = VillageConstants.SPAWN_YAW_DEGREES
    private var timeSinceManualLookSec: Float = 2f

    private var photoFocusX: Float = VillageConstants.SPAWN_X
    private var photoFocusY: Float = VillageConstants.SPAWN_Y + 1.48f
    private var photoFocusZ: Float = VillageConstants.SPAWN_Z
    private var photoDistance: Float = 6.5f
    private var savedModeBeforePhoto: CameraMode = CameraMode.THIRD_PERSON

    private var dialogueActive: Boolean = false
    private var dialoguePlayerX: Float = 0f
    private var dialoguePlayerY: Float = 0f
    private var dialoguePlayerZ: Float = 0f
    private var dialogueNpcX: Float = 0f
    private var dialogueNpcY: Float = 0f
    private var dialogueNpcZ: Float = 0f

    private var menuOrbitAngleRad: Float = 0.52f
    private var menuOrbitManualOffsetRad: Float = 0f
    private var menuOrbitPitchOffsetDeg: Float = 0f
    private var menuOrbitZoomOffset: Float = 0f
    private var menuManualIdleSec: Float = 10f
    private var yawVelDegPerSec: Float = 0f
    private var pitchVelDegPerSec: Float = 0f
    private var lastAppliedSmoothing: Float = 0.65f
    private var smoothedFocusX: Float = VillageConstants.SPAWN_X
    private var smoothedFocusY: Float = VillageConstants.SPAWN_Y + 1.48f
    private var smoothedFocusZ: Float = VillageConstants.SPAWN_Z
    private var smoothedTpsDist: Float = VillageConstants.DEFAULT_TPS_DISTANCE

    private var lastPose = CameraPose(
        eyeX = 4.5f,
        eyeY = 6.2f,
        eyeZ = 6.5f,
        targetX = -3.0f,
        targetY = 2.1f,
        targetZ = 22.0f,
        hideCharacterHead = false,
        hideFullCharacter = false,
    )
    private var blendFromPose: CameraPose? = null
    private var blendElapsed: Float = 0f
    private var blendDuration: Float = 0.34f

    fun snapToPlayer(px: Float, py: Float, pz: Float, yawDeg: Float, targetMode: CameraMode) {
        yawDegrees = normalizeYaw(yawDeg)
        mode = targetMode
        pitchDegrees = if (targetMode == CameraMode.FIRST_PERSON) 2f else 15f
        smoothedFocusX = px
        smoothedFocusY = py + 1.48f
        smoothedFocusZ = pz
        smoothedTpsDist = thirdPersonDistance
        blendFromPose = null
    }

    fun setMenuOrbit(enabled: Boolean) {
        if (isMenuOrbit == enabled) return
        blendFromPose = lastPose
        blendElapsed = 0f
        blendDuration = if (enabled) 0.65f else 0.55f
        isMenuOrbit = enabled
    }

    fun setCameraMode(newMode: CameraMode, animate: Boolean = true) {
        if (mode == newMode) return
        if (animate && !isMenuOrbit) {
            blendFromPose = lastPose
            blendElapsed = 0f
            blendDuration = 0.32f
        }
        mode = newMode
        pitchDegrees = when (newMode) {
            CameraMode.FIRST_PERSON -> pitchDegrees.coerceIn(-68f, 68f)
            CameraMode.THIRD_PERSON -> pitchDegrees.coerceIn(-12f, 58f).let { if (it < 0f) 10f else it }
        }
    }

    fun setDistance(distance: Float) {
        thirdPersonDistance = distance.coerceIn(
            VillageConstants.MIN_TPS_DISTANCE,
            VillageConstants.MAX_TPS_DISTANCE,
        )
    }

    fun setBoating(boating: Boolean) {
        isBoating = boating
    }

    fun setRidingBike(riding: Boolean, bikeYawDeg: Float = bikeYawDegrees) {
        isRidingBike = riding
        if (bikeYawDeg.isFinite()) {
            bikeYawDegrees = normalizeYaw(bikeYawDeg)
        }
        if (riding) {
            timeSinceManualLookSec = 0.8f
            yawDegrees = bikeYawDegrees
            if (mode == CameraMode.THIRD_PERSON) {
                pitchDegrees = 14f
            } else {
                pitchDegrees = -2f
            }
        } else {
            bikeSpeedRatio = 0f
        }
    }

    fun updateBikeTelemetry(speedRatio: Float, bikeYawDeg: Float) {
        bikeSpeedRatio = if (speedRatio.isFinite()) speedRatio.coerceIn(0f, 1f) else 0f
        if (bikeYawDeg.isFinite()) {
            bikeYawDegrees = normalizeYaw(bikeYawDeg)
        }
    }

    fun setPhotoMode(enabled: Boolean, focusX: Float = smoothedFocusX, focusY: Float = smoothedFocusY, focusZ: Float = smoothedFocusZ) {
        if (isPhotoMode == enabled) return
        if (enabled) {
            savedModeBeforePhoto = mode
            photoFocusX = focusX
            photoFocusY = focusY
            photoFocusZ = focusZ
            photoDistance = (thirdPersonDistance + 1.8f).coerceIn(2.6f, 16f)
            pitchDegrees = pitchDegrees.coerceIn(-4f, 62f)
            isPhotoMode = true
        } else {
            isPhotoMode = false
            mode = savedModeBeforePhoto
            blendFromPose = lastPose
            blendElapsed = 0f
            blendDuration = 0.28f
        }
    }

    fun adjustPhotoZoom(deltaMeters: Float) {
        if (!deltaMeters.isFinite()) return
        photoDistance = (photoDistance + deltaMeters).coerceIn(2.2f, 18.0f)
    }

    fun setDialogueFocus(
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        npcX: Float,
        npcY: Float,
        npcZ: Float,
    ) {
        if (!playerX.isFinite() || !playerZ.isFinite() || !npcX.isFinite() || !npcZ.isFinite()) return
        dialoguePlayerX = playerX
        dialoguePlayerY = playerY
        dialoguePlayerZ = playerZ
        dialogueNpcX = npcX
        dialogueNpcY = npcY
        dialogueNpcZ = npcZ
        if (!dialogueActive) {
            dialogueActive = true
            blendFromPose = lastPose
            blendElapsed = 0f
            blendDuration = 0.36f
        }
    }

    fun clearDialogueFocus() {
        if (!dialogueActive) return
        dialogueActive = false
        blendFromPose = lastPose
        blendElapsed = 0f
        blendDuration = 0.32f
    }

    fun applyLookDelta(dx: Float, dy: Float, smoothing: Float = lastAppliedSmoothing) {
        if (!dx.isFinite() || !dy.isFinite()) return
        val clampedSmooth = if (smoothing.isFinite()) smoothing.coerceIn(0f, 1f) else 0.65f
        lastAppliedSmoothing = clampedSmooth
        if (dx == 0f && dy == 0f) return
        val degPerDp = 0.22f
        val dYaw = -dx * degPerDp
        val dPitch = if (mode == CameraMode.FIRST_PERSON && !isPhotoMode && !isMenuOrbit) {
            -dy * degPerDp
        } else {
            dy * degPerDp
        }

        if (isMenuOrbit) {
            menuManualIdleSec = 0f
            menuOrbitManualOffsetRad = (menuOrbitManualOffsetRad + dYaw * DEG_TO_RAD * 0.72f).coerceIn(-PI.toFloat(), PI.toFloat())
            menuOrbitPitchOffsetDeg = (menuOrbitPitchOffsetDeg + dPitch * 0.38f).coerceIn(-10f, 14f)
            if (clampedSmooth > 0.04f) {
                yawVelDegPerSec = (yawVelDegPerSec * 0.45f + dYaw * 16f).coerceIn(-220f, 220f)
                pitchVelDegPerSec = (pitchVelDegPerSec * 0.45f + dPitch * 12f).coerceIn(-120f, 120f)
            } else {
                yawVelDegPerSec = 0f
                pitchVelDegPerSec = 0f
            }
            return
        }

        timeSinceManualLookSec = 0f
        yawDegrees = normalizeYaw(yawDegrees + dYaw)
        pitchDegrees = clampPitch(pitchDegrees + dPitch)
        if (clampedSmooth > 0.04f) {
            // Seed velocity for silky exponential coast after finger lift
            yawVelDegPerSec = (yawVelDegPerSec * 0.42f + dYaw * 18f).coerceIn(-260f, 260f)
            pitchVelDegPerSec = (pitchVelDegPerSec * 0.42f + dPitch * 14f).coerceIn(-140f, 140f)
        } else {
            yawVelDegPerSec = 0f
            pitchVelDegPerSec = 0f
        }
    }

    /**
     * Advances smooth exponential inertia coast after touch release. Safe to call once per frame.
     */
    fun stepInertia(dt: Float, smoothing: Float = lastAppliedSmoothing) {
        val clampedDt = if (dt.isFinite()) dt.coerceIn(0f, 0.05f) else return
        val clampedSmooth = if (smoothing.isFinite()) smoothing.coerceIn(0f, 1f) else 0.65f
        lastAppliedSmoothing = clampedSmooth
        if (yawVelDegPerSec == 0f && pitchVelDegPerSec == 0f) return
        if (clampedSmooth <= 0.04f) {
            yawVelDegPerSec = 0f
            pitchVelDegPerSec = 0f
            return
        }
        val decayRate = lerp(22f, 4.2f, clampedSmooth)
        val damping = kotlin.math.exp(-decayRate * clampedDt)
        val stepYaw = yawVelDegPerSec * clampedDt
        val stepPitch = pitchVelDegPerSec * clampedDt
        if (isMenuOrbit) {
            menuOrbitManualOffsetRad = (menuOrbitManualOffsetRad + stepYaw * DEG_TO_RAD * 0.55f).coerceIn(-PI.toFloat(), PI.toFloat())
            menuOrbitPitchOffsetDeg = (menuOrbitPitchOffsetDeg + stepPitch * 0.30f).coerceIn(-10f, 14f)
        } else {
            yawDegrees = normalizeYaw(yawDegrees + stepYaw)
            pitchDegrees = clampPitch(pitchDegrees + stepPitch)
        }
        yawVelDegPerSec *= damping
        pitchVelDegPerSec *= damping
        if (kotlin.math.abs(yawVelDegPerSec) < 0.8f) yawVelDegPerSec = 0f
        if (kotlin.math.abs(pitchVelDegPerSec) < 0.8f) pitchVelDegPerSec = 0f
    }

    /**
     * Unified pinch-to-zoom handler across Main Menu, Photo Mode, and Gameplay/Bike/Boat cameras.
     * Positive delta moves farther back (zoom out); negative zooms closer.
     */
    fun applyPinchZoom(deltaMeters: Float) {
        if (!deltaMeters.isFinite() || deltaMeters == 0f) return
        when {
            isPhotoMode -> adjustPhotoZoom(deltaMeters)
            isMenuOrbit -> {
                menuManualIdleSec = 0f
                menuOrbitZoomOffset = (menuOrbitZoomOffset + deltaMeters).coerceIn(-5.5f, 8.5f)
            }
            else -> setDistance(thirdPersonDistance + deltaMeters)
        }
    }

    private fun clampPitch(value: Float): Float = when {
        mode == CameraMode.FIRST_PERSON && !isPhotoMode -> value.coerceIn(-68f, 68f)
        isPhotoMode -> value.coerceIn(-6f, 68f)
        else -> value.coerceIn(-10f, 58f)
    }

    fun update(
        dt: Float,
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        colliders: List<AabbCollider> = VillageLayout.staticColliders,
    ): CameraPose {
        val clampedDt = if (dt.isFinite()) dt.coerceIn(0f, 0.05f) else 0f
        stepInertia(clampedDt, lastAppliedSmoothing)
        val targetFov = if (isRidingBike && !isMenuOrbit && !isPhotoMode) {
            BASE_FOV_DEGREES + bikeSpeedRatio * MAX_BIKE_FOV_BOOST
        } else {
            BASE_FOV_DEGREES
        }
        currentFovDegrees = lerp(currentFovDegrees, targetFov, 1f - kotlin.math.exp(-5.5f * clampedDt))

        val desired = if (isMenuOrbit) {
            computeMenuOrbit(dt)
        } else if (isPhotoMode) {
            computePhotoOrbit()
        } else if (dialogueActive) {
            computeDialogueTwoShot(colliders)
        } else if (mode == CameraMode.FIRST_PERSON) {
            computeFirstPerson(clampedDt, playerX, playerY, playerZ)
        } else {
            computeThirdPerson(dt, playerX, playerY, playerZ, colliders)
        }

        val result = blendFromPose?.let { from ->
            blendElapsed += dt
            val rawT = (blendElapsed / blendDuration).coerceIn(0f, 1f)
            val t = easeInOutCubic(rawT)
            if (rawT >= 1f) {
                blendFromPose = null
                desired
            } else {
                CameraPose(
                    eyeX = lerp(from.eyeX, desired.eyeX, t),
                    eyeY = lerp(from.eyeY, desired.eyeY, t),
                    eyeZ = lerp(from.eyeZ, desired.eyeZ, t),
                    targetX = lerp(from.targetX, desired.targetX, t),
                    targetY = lerp(from.targetY, desired.targetY, t),
                    targetZ = lerp(from.targetZ, desired.targetZ, t),
                    hideCharacterHead = mode == CameraMode.FIRST_PERSON && !isMenuOrbit && t > 0.72f,
                    hideFullCharacter = mode == CameraMode.FIRST_PERSON && !isMenuOrbit && t > 0.80f,
                )
            }
        } ?: desired

        lastPose = result
        return result
    }

    private fun computeMenuOrbit(dt: Float): CameraPose {
        val clampedDt = if (dt.isFinite()) dt.coerceIn(0f, 0.05f) else 0f
        menuManualIdleSec += clampedDt
        if (menuManualIdleSec > 3.5f) {
            menuOrbitAngleRad += clampedDt * 0.085f
            val easeBack = 1f - kotlin.math.exp(-0.9f * clampedDt)
            menuOrbitManualOffsetRad = lerp(menuOrbitManualOffsetRad, 0f, easeBack)
            menuOrbitPitchOffsetDeg = lerp(menuOrbitPitchOffsetDeg, 0f, easeBack)
            menuOrbitZoomOffset = lerp(menuOrbitZoomOffset, 0f, easeBack)
        }
        // Frame the hero tin house, courtyard, coconut trees, and pond glinting on the right
        val targetX = -1.5f
        val targetY = 2.0f
        val targetZ = 21.5f
        val radius = (16.5f + menuOrbitZoomOffset).coerceIn(11f, 25f)
        val angle = PI.toFloat() + sin(menuOrbitAngleRad) * 0.78f + menuOrbitManualOffsetRad
        val eyeX = targetX + sin(angle) * radius
        val eyeZ = targetZ + cos(angle) * radius
        val pitchLift = sin(menuOrbitPitchOffsetDeg * DEG_TO_RAD) * radius * 0.48f
        val eyeY = max(
            VillageTerrainMath.terrainHeight(eyeX, eyeZ) + 2.4f,
            5.8f + sin(menuOrbitAngleRad * 0.6f) * 0.7f + pitchLift,
        )
        return CameraPose(
            eyeX = eyeX,
            eyeY = eyeY,
            eyeZ = eyeZ,
            targetX = targetX,
            targetY = targetY,
            targetZ = targetZ,
            hideCharacterHead = false,
            hideFullCharacter = false,
        )
    }

    private fun computeFirstPerson(dt: Float, px: Float, py: Float, pz: Float): CameraPose {
        if (isRidingBike) {
            timeSinceManualLookSec += dt
            if (timeSinceManualLookSec > 1.2f && bikeSpeedRatio > 0.05f) {
                yawDegrees = lerpAngle(yawDegrees, bikeYawDegrees, 1f - kotlin.math.exp(-5.0f * dt))
            }
        }
        val yawRad = yawDegrees * DEG_TO_RAD
        val pitchRad = pitchDegrees * DEG_TO_RAD
        val cp = cos(pitchRad)
        val fx = sin(yawRad) * cp
        val fy = sin(pitchRad)
        val fz = cos(yawRad) * cp
        val eyeY = if (isRidingBike) py + 1.38f else py + VillageConstants.PLAYER_EYE_HEIGHT
        val fwdOffset = if (isRidingBike) 0.14f else 0.08f
        val eyeX = px + sin(yawRad) * fwdOffset
        val eyeZ = pz + cos(yawRad) * fwdOffset
        smoothedFocusX = px
        smoothedFocusY = if (isRidingBike) py + 1.24f else py + 1.48f
        smoothedFocusZ = pz
        return CameraPose(
            eyeX = eyeX,
            eyeY = eyeY,
            eyeZ = eyeZ,
            targetX = eyeX + fx * 12f,
            targetY = eyeY + fy * 12f,
            targetZ = eyeZ + fz * 12f,
            hideCharacterHead = true,
            hideFullCharacter = true,
        )
    }

    private fun computeThirdPerson(
        dt: Float,
        px: Float,
        py: Float,
        pz: Float,
        colliders: List<AabbCollider>,
    ): CameraPose {
        val clampedDt = dt.coerceIn(0f, 0.05f)
        if (isRidingBike) {
            timeSinceManualLookSec += clampedDt
            if (timeSinceManualLookSec > 1.4f && bikeSpeedRatio > 0.12f) {
                yawDegrees = lerpAngle(yawDegrees, bikeYawDegrees, 1f - kotlin.math.exp(-3.8f * clampedDt))
            }
        }
        val followAlpha = 1f - kotlin.math.exp(-(if (isRidingBike) 16f else 12f) * clampedDt)
        val targetFocusX = px
        val targetFocusY = py + if (isRidingBike) 1.26f else 1.48f
        val targetFocusZ = pz
        smoothedFocusX = lerp(smoothedFocusX, targetFocusX, followAlpha)
        smoothedFocusY = lerp(smoothedFocusY, targetFocusY, followAlpha)
        smoothedFocusZ = lerp(smoothedFocusZ, targetFocusZ, followAlpha)

        val yawRad = yawDegrees * DEG_TO_RAD
        val pitchRad = pitchDegrees * DEG_TO_RAD
        val cp = cos(pitchRad)
        // Direction FROM focus TOWARD camera (behind the player)
        val backX = -sin(yawRad) * cp
        val backY = sin(pitchRad)
        val backZ = -cos(yawRad) * cp

        val baseDist = when {
            isBoating -> (thirdPersonDistance + 1.6f).coerceAtMost(8.8f)
            isRidingBike -> (thirdPersonDistance + 1.1f + bikeSpeedRatio * 1.1f).coerceAtMost(8.2f)
            else -> thirdPersonDistance
        }
        val hitDist = VillageCollision.raycastCamera(
            smoothedFocusX,
            smoothedFocusY,
            smoothedFocusZ,
            backX,
            backY,
            backZ,
            baseDist + 0.35f,
            colliders = colliders,
        )
        val desiredDist = (hitDist - 0.35f).coerceIn(1.15f, baseDist)
        val distAlpha = if (desiredDist < smoothedTpsDist) {
            1f - kotlin.math.exp(-20f * dt.coerceAtMost(0.05f)) // Pull inward promptly when wall hits
        } else {
            1f - kotlin.math.exp(-6.5f * dt.coerceAtMost(0.05f)) // Ease outward smoothly once clear
        }
        smoothedTpsDist = lerp(smoothedTpsDist, desiredDist, distAlpha)

        val eyeX = smoothedFocusX + backX * smoothedTpsDist
        val eyeZ = smoothedFocusZ + backZ * smoothedTpsDist
        val minGroundY = VillageTerrainMath.getWalkableHeight(eyeX, eyeZ) + 0.45f
        val eyeY = max(smoothedFocusY + backY * smoothedTpsDist, minGroundY)

        return CameraPose(
            eyeX = eyeX,
            eyeY = eyeY,
            eyeZ = eyeZ,
            targetX = smoothedFocusX,
            targetY = smoothedFocusY,
            targetZ = smoothedFocusZ,
            hideCharacterHead = false,
            hideFullCharacter = false,
        )
    }

    private fun computePhotoOrbit(): CameraPose {
        val yawRad = yawDegrees * DEG_TO_RAD
        val pitchRad = pitchDegrees * DEG_TO_RAD
        val cp = cos(pitchRad)
        val backX = -sin(yawRad) * cp
        val backY = sin(pitchRad)
        val backZ = -cos(yawRad) * cp
        val eyeX = photoFocusX + backX * photoDistance
        val eyeZ = photoFocusZ + backZ * photoDistance
        val minY = max(VillageTerrainMath.getWalkableHeight(eyeX, eyeZ), VillageTerrainMath.POND_WATER_Y) + 0.55f
        val eyeY = max(photoFocusY + backY * photoDistance, minY)
        return CameraPose(
            eyeX = eyeX,
            eyeY = eyeY,
            eyeZ = eyeZ,
            targetX = photoFocusX,
            targetY = photoFocusY,
            targetZ = photoFocusZ,
            hideCharacterHead = false,
            hideFullCharacter = false,
        )
    }

    private fun computeDialogueTwoShot(colliders: List<AabbCollider>): CameraPose {
        val midX = (dialoguePlayerX + dialogueNpcX) * 0.5f
        val midY = max(dialoguePlayerY, dialogueNpcY) + 1.38f
        val midZ = (dialoguePlayerZ + dialogueNpcZ) * 0.5f
        val dx = dialogueNpcX - dialoguePlayerX
        val dz = dialogueNpcZ - dialoguePlayerZ
        val len = kotlin.math.hypot(dx, dz).coerceAtLeast(0.25f)
        // Side perpendicular vector with a slight player over-shoulder bias
        val perpX = -dz / len
        val perpZ = dx / len
        val dirX = perpX * 0.88f - (dx / len) * 0.47f
        val dirZ = perpZ * 0.88f - (dz / len) * 0.47f
        val dirLen = kotlin.math.hypot(dirX, dirZ).coerceAtLeast(1e-4f)
        val nx = dirX / dirLen
        val nz = dirZ / dirLen
        val maxDist = 3.25f
        val hitDist = VillageCollision.raycastCamera(midX, midY, midZ, nx, 0.14f, nz, maxDist + 0.35f, colliders)
        val dist = (hitDist - 0.35f).coerceIn(1.55f, maxDist)
        val eyeX = midX + nx * dist
        val eyeZ = midZ + nz * dist
        val eyeY = max(midY + 0.34f, VillageTerrainMath.getWalkableHeight(eyeX, eyeZ) + 0.85f)
        return CameraPose(
            eyeX = eyeX,
            eyeY = eyeY,
            eyeZ = eyeZ,
            targetX = midX,
            targetY = midY,
            targetZ = midZ,
            hideCharacterHead = false,
            hideFullCharacter = false,
        )
    }

    private fun easeInOutCubic(t: Float): Float =
        if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).let { it * it * it } / 2f

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun normalizeYaw(deg: Float): Float = ((deg % 360f) + 360f) % 360f

    private fun lerpAngle(current: Float, target: Float, t: Float): Float {
        var diff = ((target - current + 540f) % 360f) - 180f
        if (diff < -180f) diff += 360f
        return normalizeYaw(current + diff * t)
    }

    companion object {
        const val BASE_FOV_DEGREES = 58f
        const val MAX_BIKE_FOV_BOOST = 10f
        private const val DEG_TO_RAD = (PI / 180.0).toFloat()
    }
}
