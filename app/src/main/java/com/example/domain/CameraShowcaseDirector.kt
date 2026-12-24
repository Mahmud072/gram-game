package com.example.domain

import kotlin.math.cos
import kotlin.math.sin

/**
 * Deterministic, zero-trap 3D Camera Fly-To & Return Showcase state machine.
 * Pure Kotlin so transitions, skip, coalescing, and timeout safety are 100% unit-testable.
 */
enum class CameraShowcasePhase {
    IDLE,
    FLYING_TO,
    HOLDING_SPOTLIGHT,
    RETURNING,
}

data class ShowcasePose(
    val eyeX: Float,
    val eyeY: Float,
    val eyeZ: Float,
    val targetX: Float,
    val targetY: Float,
    val targetZ: Float,
)

data class CameraShowcaseRequest(
    val showcaseId: String,
    val targetX: Float,
    val targetY: Float = 1.2f,
    val targetZ: Float,
    val titleResKey: String,
    val subtitleResKey: String,
    val flyDurationSec: Float = 0.85f,
    val holdDurationSec: Float = 1.6f,
    val returnDurationSec: Float = 0.75f,
    val orbitRadius: Float = 11.5f,
    val elevation: Float = 6.4f,
)

data class CameraShowcaseSnapshot(
    val phase: CameraShowcasePhase,
    val request: CameraShowcaseRequest?,
    val pose: ShowcasePose?,
    val isInputLocked: Boolean,
    val progress01: Float,
)

class CameraShowcaseDirector {
    companion object {
        const val MAX_TOTAL_DURATION_SEC = 4.5f
        const val SKIP_RETURN_DURATION_SEC = 0.35f
        const val SPOTLIGHT_ORBIT_SWEEP_RAD = 0.42f
    }

    var phase: CameraShowcasePhase = CameraShowcasePhase.IDLE
        private set

    private var activeRequest: CameraShowcaseRequest? = null
    private var savedOriginPose: ShowcasePose? = null
    private var transitionStartPose: ShowcasePose? = null
    private var currentPose: ShowcasePose? = null
    private var phaseElapsedSec: Float = 0f
    private var totalElapsedSec: Float = 0f
    private var activeReturnDurationSec: Float = 0.75f
    private var baseOrbitAngleRad: Float = 0.72f

    val isActive: Boolean
        get() = phase != CameraShowcasePhase.IDLE

    fun start(request: CameraShowcaseRequest, currentCameraPose: ShowcasePose) {
        val safeRequest = request.copy(
            flyDurationSec = request.flyDurationSec.coerceIn(0.25f, 1.5f),
            holdDurationSec = request.holdDurationSec.coerceIn(0.4f, 2.2f),
            returnDurationSec = request.returnDurationSec.coerceIn(0.25f, 1.3f),
            orbitRadius = request.orbitRadius.coerceIn(5.0f, 24.0f),
            elevation = request.elevation.coerceIn(2.8f, 15.0f),
        )
        // Preserve original player camera pose when coalescing rapid unlock triggers
        if (phase == CameraShowcasePhase.IDLE || savedOriginPose == null) {
            savedOriginPose = currentCameraPose
        }
        transitionStartPose = currentPose ?: currentCameraPose
        currentPose = transitionStartPose
        activeRequest = safeRequest
        activeReturnDurationSec = safeRequest.returnDurationSec
        baseOrbitAngleRad = kotlin.math.atan2(
            (currentCameraPose.eyeX - safeRequest.targetX).toDouble(),
            (currentCameraPose.eyeZ - safeRequest.targetZ).toDouble(),
        ).toFloat()
        phase = CameraShowcasePhase.FLYING_TO
        phaseElapsedSec = 0f
        totalElapsedSec = 0f
    }

    /**
     * Smoothly accelerates camera return to player without snapping harshly.
     */
    fun skip() {
        if (phase == CameraShowcasePhase.IDLE || phase == CameraShowcasePhase.RETURNING) return
        transitionStartPose = currentPose ?: savedOriginPose
        activeReturnDurationSec = SKIP_RETURN_DURATION_SEC
        phase = CameraShowcasePhase.RETURNING
        phaseElapsedSec = 0f
    }

    /**
     * Immediate failsafe restore used on app pause/stop/destroy.
     */
    fun cancelImmediate(): ShowcasePose? {
        val restore = savedOriginPose
        reset()
        return restore
    }

    fun step(rawDtSec: Float): CameraShowcaseSnapshot {
        val req = activeRequest
        val origin = savedOriginPose
        if (phase == CameraShowcasePhase.IDLE || req == null || origin == null) {
            return CameraShowcaseSnapshot(CameraShowcasePhase.IDLE, null, null, false, 0f)
        }

        val dt = rawDtSec.coerceIn(0f, 0.1f)
        phaseElapsedSec += dt
        totalElapsedSec += dt

        // Hard timeout failsafe guarantees camera can NEVER remain stuck
        if (totalElapsedSec >= MAX_TOTAL_DURATION_SEC) {
            val donePose = origin
            reset()
            return CameraShowcaseSnapshot(CameraShowcasePhase.IDLE, null, donePose, false, 1f)
        }

        when (phase) {
            CameraShowcasePhase.FLYING_TO -> {
                val start = transitionStartPose ?: origin
                val end = heroPose(req, 0f)
                val t = (phaseElapsedSec / req.flyDurationSec).coerceIn(0f, 1f)
                val eased = smoothStep(t)
                currentPose = lerpPose(start, end, eased)
                if (t >= 1f) {
                    phase = CameraShowcasePhase.HOLDING_SPOTLIGHT
                    phaseElapsedSec = 0f
                }
            }
            CameraShowcasePhase.HOLDING_SPOTLIGHT -> {
                val t = (phaseElapsedSec / req.holdDurationSec).coerceIn(0f, 1f)
                val sweepAngle = SPOTLIGHT_ORBIT_SWEEP_RAD * sin(t * Math.PI.toFloat())
                currentPose = heroPose(req, sweepAngle)
                if (t >= 1f) {
                    transitionStartPose = currentPose
                    activeReturnDurationSec = req.returnDurationSec
                    phase = CameraShowcasePhase.RETURNING
                    phaseElapsedSec = 0f
                }
            }
            CameraShowcasePhase.RETURNING -> {
                val start = transitionStartPose ?: heroPose(req, 0f)
                val t = (phaseElapsedSec / activeReturnDurationSec).coerceIn(0f, 1f)
                val eased = smoothStep(t)
                val pose = lerpPose(start, origin, eased)
                currentPose = pose
                if (t >= 1f) {
                    reset()
                    return CameraShowcaseSnapshot(CameraShowcasePhase.IDLE, null, origin, false, 1f)
                }
            }
            CameraShowcasePhase.IDLE -> Unit
        }

        val approxTotal = (req.flyDurationSec + req.holdDurationSec + activeReturnDurationSec).coerceAtLeast(0.5f)
        return CameraShowcaseSnapshot(
            phase = phase,
            request = req,
            pose = currentPose,
            isInputLocked = phase != CameraShowcasePhase.IDLE,
            progress01 = (totalElapsedSec / approxTotal).coerceIn(0f, 1f),
        )
    }

    private fun heroPose(req: CameraShowcaseRequest, angleOffsetRad: Float): ShowcasePose {
        val angle = baseOrbitAngleRad + angleOffsetRad
        return ShowcasePose(
            eyeX = req.targetX + sin(angle) * req.orbitRadius,
            eyeY = req.targetY + req.elevation,
            eyeZ = req.targetZ + cos(angle) * req.orbitRadius,
            targetX = req.targetX,
            targetY = req.targetY,
            targetZ = req.targetZ,
        )
    }

    private fun smoothStep(t: Float): Float = t * t * (3f - 2f * t)

    private fun lerpPose(a: ShowcasePose, b: ShowcasePose, t: Float): ShowcasePose = ShowcasePose(
        eyeX = a.eyeX + (b.eyeX - a.eyeX) * t,
        eyeY = a.eyeY + (b.eyeY - a.eyeY) * t,
        eyeZ = a.eyeZ + (b.eyeZ - a.eyeZ) * t,
        targetX = a.targetX + (b.targetX - a.targetX) * t,
        targetY = a.targetY + (b.targetY - a.targetY) * t,
        targetZ = a.targetZ + (b.targetZ - a.targetZ) * t,
    )

    private fun reset() {
        phase = CameraShowcasePhase.IDLE
        activeRequest = null
        savedOriginPose = null
        transitionStartPose = null
        currentPose = null
        phaseElapsedSec = 0f
        totalElapsedSec = 0f
    }
}
