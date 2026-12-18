package com.example.engine.render

import android.util.Log
import com.example.domain.CharacterActionAnim
import com.example.engine.character.CharacterAnimState
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

enum class ClipIntent {
    IDLE,
    WALK,
    RUN,
    INTERACT,
    SIT,
}

/**
 * Pure name-based glTF animation clip resolver supporting Mixamo, MetaPerson, Avaturn,
 * Meshy, Sketchfab, Blender, and Unity Humanoid exports with safe index fallbacks.
 */
object CharacterClipResolver {
    fun resolveClipIndex(names: List<String>, intent: ClipIntent): Int {
        if (names.isEmpty()) return -1
        if (names.size == 1) return 0
        val lowered = names.map { it.lowercase() }

        fun findBy(vararg keywords: String): Int {
            for (kw in keywords) {
                val idx = lowered.indexOfFirst { it.contains(kw) }
                if (idx >= 0) return idx
            }
            return -1
        }

        val matched = when (intent) {
            ClipIntent.IDLE -> findBy("idle", "breath", "stand", "wait", "rest", "tpose")
            ClipIntent.WALK -> findBy("walk", "stroll", "locomot", "move", "stride")
            ClipIntent.RUN -> findBy("run", "sprint", "jog", "dash", "fast")
            ClipIntent.INTERACT -> findBy("interact", "work", "use", "wave", "pick", "talk", "gather", "harvest", "action", "dig", "attack")
            ClipIntent.SIT -> findBy("sit", "seat", "chair", "boat", "crouch")
        }
        if (matched >= 0) return matched

        // Reasonable fallbacks when a clip is absent or has generic names (e.g. "mixamo.com", "Take 001")
        return when (intent) {
            ClipIntent.IDLE -> 0
            ClipIntent.WALK -> if (names.size > 1) 1 else 0
            ClipIntent.RUN -> when {
                names.size > 2 -> 2
                findBy("walk", "stroll") >= 0 -> findBy("walk", "stroll")
                names.size > 1 -> 1
                else -> 0
            }
            ClipIntent.INTERACT -> findBy("idle", "stand").let { if (it >= 0) it else 0 }
            ClipIntent.SIT -> findBy("idle", "stand").let { if (it >= 0) it else 0 }
        }
    }
}

/**
 * Animates a playable or NPC character asset across three modes:
 * 1. **Embedded glTF clips:** Smoothly plays and cross-fades matching `Idle`/`Walk`/`Run`/`Interact`
 *    clips using [CharacterClipResolver] and real frame `dtSec`.
 * 2. **Starter 12-node hierarchy:** Drives pelvis, torso, neck, head, upper/lower arms, and
 *    upper/lower legs with natural knee & elbow flex, breathing, and interact reach.
 * 3. **Humanoid bone fallback (custom un-animated rigs):** When `allowHumanoidFallback` is true and
 *    no embedded clips exist, applies subtle bind-pose-preserving motion to Mixamo/Humanoid bones.
 */
class CharacterAnimator(
    engine: Engine,
    internal val asset: FilamentAsset,
    private val legStrideScale: Float = 1.0f,
    normalization: RigNormalization = RigNormalization.IDENTITY,
    allowHumanoidFallback: Boolean = false,
) {
    private val tm = engine.transformManager
    private val matScratch = FloatArray(16)
    private val deltaScratch = FloatArray(16)
    private val worldMatScratch = FloatArray(16)
    private var normalization: RigNormalization = normalization
    private var isAddedToScene = true

    // Starter 12-node articulated hierarchy
    private val pelvis = asset.getFirstEntityByName("pelvis")
    private val torso = asset.getFirstEntityByName("torso")
    private val neck = asset.getFirstEntityByName("neck")
    private val head = asset.getFirstEntityByName("head")
    private val armLeft = asset.getFirstEntityByName("arm_left")
    private val armRight = asset.getFirstEntityByName("arm_right")
    private val forearmLeft = asset.getFirstEntityByName("forearm_left")
    private val forearmRight = asset.getFirstEntityByName("forearm_right")
    private val legLeft = asset.getFirstEntityByName("leg_left")
    private val legRight = asset.getFirstEntityByName("leg_right")
    private val shinLeft = asset.getFirstEntityByName("shin_left")
    private val shinRight = asset.getFirstEntityByName("shin_right")

    private val hasStarterRig: Boolean =
        pelvis != 0 && torso != 0 && (legLeft != 0 || armLeft != 0)

    private val pelvisBind = readBindTranslation(pelvis, matScratch, 0f, 0.90f, 0f)
    private val torsoBind = readBindTranslation(torso, matScratch, 0f, 0.06f, 0f)
    private val neckBind = readBindTranslation(neck, matScratch, 0f, 0.48f, 0f)
    private val headBind = readBindTranslation(head, matScratch, 0f, if (neck != 0) 0.10f else 0.56f, 0f)
    private val armLeftBind = readBindTranslation(armLeft, matScratch, -0.22f, 0.44f, 0f)
    private val armRightBind = readBindTranslation(armRight, matScratch, 0.22f, 0.44f, 0f)
    private val forearmLeftBind = readBindTranslation(forearmLeft, matScratch, 0f, -0.28f, 0f)
    private val forearmRightBind = readBindTranslation(forearmRight, matScratch, 0f, -0.28f, 0f)
    private val legLeftBind = readBindTranslation(legLeft, matScratch, -0.105f, -0.02f, 0f)
    private val legRightBind = readBindTranslation(legRight, matScratch, 0.105f, -0.02f, 0f)
    private val shinLeftBind = readBindTranslation(shinLeft, matScratch, 0f, -0.42f, 0f)
    private val shinRightBind = readBindTranslation(shinRight, matScratch, 0f, -0.42f, 0f)

    // Embedded clip state
    private val clipNames: List<String>
    private var hasEmbeddedClips: Boolean
    private val idleClipIdx: Int
    private val walkClipIdx: Int
    private val runClipIdx: Int
    private val interactClipIdx: Int
    private val sitClipIdx: Int
    private var activeClipIdx: Int = -1
    private var prevClipIdx: Int = -1
    private var activeClipTime: Float = 0f
    private var prevClipTime: Float = 0f
    private var crossFadeElapsed: Float = CROSS_FADE_SEC

    // Optional Mixamo / Humanoid bone fallback for custom un-animated rigs
    private data class BoundBone(val entity: Int, val bindMatrix: FloatArray)
    private val useHumanoidFallback: Boolean
    private val humHips: BoundBone?
    private val humSpine: BoundBone?
    private val humHead: BoundBone?
    private val humLeftUpLeg: BoundBone?
    private val humRightUpLeg: BoundBone?
    private val humLeftArm: BoundBone?
    private val humRightArm: BoundBone?
    private val rightHandBoneEntity: Int

    init {
        val animator = runCatching { asset.instance?.animator }.getOrNull()
        val count = runCatching { animator?.animationCount ?: 0 }.getOrDefault(0).coerceAtLeast(0)
        clipNames = if (animator != null && count > 0) {
            List(count) { idx -> runCatching { animator.getAnimationName(idx).orEmpty() }.getOrDefault("") }
        } else {
            emptyList()
        }
        hasEmbeddedClips = clipNames.isNotEmpty()
        idleClipIdx = CharacterClipResolver.resolveClipIndex(clipNames, ClipIntent.IDLE)
        walkClipIdx = CharacterClipResolver.resolveClipIndex(clipNames, ClipIntent.WALK)
        runClipIdx = CharacterClipResolver.resolveClipIndex(clipNames, ClipIntent.RUN)
        interactClipIdx = CharacterClipResolver.resolveClipIndex(clipNames, ClipIntent.INTERACT)
        sitClipIdx = CharacterClipResolver.resolveClipIndex(clipNames, ClipIntent.SIT)
        activeClipIdx = idleClipIdx
        rightHandBoneEntity = when {
            hasStarterRig && forearmRight != 0 -> forearmRight
            else -> findFirstAliveEntity(
                "mixamorig:RightHand", "mixamorig1:RightHand", "RightHand", "rightHand",
                "hand_R", "hand.R", "Hand_R", "hand_r", "mixamorig:RightForeArm",
            )
        }

        if (!hasEmbeddedClips && !hasStarterRig && allowHumanoidFallback) {
            humHips = findBoundBone("mixamorig:Hips", "mixamorig1:Hips", "Hips", "hips", "pelvis", "Pelvis")
            humSpine = findBoundBone("mixamorig:Spine1", "mixamorig:Spine", "Spine1", "Spine", "spine", "chest")
            humHead = findBoundBone("mixamorig:Head", "Head", "head")
            humLeftUpLeg = findBoundBone("mixamorig:LeftUpLeg", "LeftUpLeg", "leftUpLeg", "thigh_L", "thigh.L")
            humRightUpLeg = findBoundBone("mixamorig:RightUpLeg", "RightUpLeg", "rightUpLeg", "thigh_R", "thigh.R")
            humLeftArm = findBoundBone("mixamorig:LeftArm", "LeftArm", "leftArm", "upper_arm_L", "upper_arm.L")
            humRightArm = findBoundBone("mixamorig:RightArm", "RightArm", "rightArm", "upper_arm_R", "upper_arm.R")
            useHumanoidFallback = humHips != null || humSpine != null || humLeftUpLeg != null || humLeftArm != null
        } else {
            humHips = null
            humSpine = null
            humHead = null
            humLeftUpLeg = null
            humRightUpLeg = null
            humLeftArm = null
            humRightArm = null
            useHumanoidFallback = false
        }
    }

    fun updateNormalization(newNorm: RigNormalization) {
        normalization = newNorm
    }

    fun setVisible(scene: Scene, visible: Boolean) {
        if (visible == isAddedToScene) return
        if (visible) {
            scene.addEntities(asset.entities)
        } else {
            scene.removeEntities(asset.entities)
        }
        isAddedToScene = visible
    }

    /**
     * Writes the finite 4x4 world transform of the player's right hand grip into [out].
     * Returns false on missing/dead/non-finite bones so callers fall back cleanly.
     */
    fun writeRightHandWorldMatrix(out: FloatArray): Boolean {
        if (out.size < 16 || rightHandBoneEntity == 0 || !EntityManager.get().isAlive(rightHandBoneEntity)) {
            return false
        }
        val inst = tm.getInstance(rightHandBoneEntity)
        if (inst == 0) return false
        val resolved = runCatching { tm.getWorldTransform(inst, worldMatScratch) }.getOrNull() ?: return false
        if (!Matrix4Util.isFiniteMatrix(resolved)) return false
        if (hasStarterRig && rightHandBoneEntity == forearmRight) {
            // Offset down to wrist tip along starter forearm (-Y) and slightly forward (+Z)
            Matrix4Util.trsRotX(0f, -0.25f, 0.04f, rotXRad = 0f, rotYRad = 0f, rotZRad = 0f, out = deltaScratch)
            Matrix4Util.multiply(resolved, deltaScratch, out)
        } else {
            resolved.copyInto(out, 0, 0, 16)
        }
        return Matrix4Util.isFiniteMatrix(out)
    }

    fun update(
        posX: Float,
        posY: Float,
        posZ: Float,
        yawDegrees: Float,
        anim: CharacterAnimState,
        dtSec: Float = DEFAULT_DT_SEC,
    ) {
        updatePose(
            posX = posX,
            posY = posY,
            posZ = posZ,
            yawDegrees = yawDegrees,
            stridePhase = anim.stridePhase,
            speedRatio = anim.speedRatio,
            isGrounded = anim.isGrounded,
            interactProgress = anim.interactProgress,
            idleTime = anim.idleTime,
            dtSec = dtSec,
            actionAnim = anim.actionAnim,
            actionProgress = anim.actionProgress,
            isSittingInBoat = anim.isSittingInBoat,
            isRidingBike = anim.isRidingBike,
            bikeSteerRatio = anim.bikeSteerRatio,
            bikeLeanRad = anim.bikeLeanRad,
        )
    }

    fun updatePose(
        posX: Float,
        posY: Float,
        posZ: Float,
        yawDegrees: Float,
        stridePhase: Float,
        speedRatio: Float,
        isGrounded: Boolean,
        interactProgress: Float,
        idleTime: Float,
        dtSec: Float = DEFAULT_DT_SEC,
        actionAnim: CharacterActionAnim = CharacterActionAnim.NONE,
        actionProgress: Float = 0f,
        isSittingInBoat: Boolean = false,
        isRidingBike: Boolean = false,
        bikeSteerRatio: Float = 0f,
        bikeLeanRad: Float = 0f,
    ) {
        val rootInst = tm.getInstance(asset.root)
        if (rootInst != 0) {
            tm.setTransform(
                rootInst,
                CharacterRigNormalizer.composeWorldTransform(
                    worldX = posX,
                    worldY = posY,
                    worldZ = posZ,
                    worldYawDeg = yawDegrees,
                    norm = normalization,
                    out = matScratch,
                ),
            )
        }

        val safeDt = if (dtSec.isFinite()) dtSec.coerceIn(0f, MAX_DT_SEC) else DEFAULT_DT_SEC

        if (hasEmbeddedClips) {
            updateEmbeddedClips(speedRatio, interactProgress, safeDt, isSittingInBoat || isRidingBike)
            return
        }

        if (useHumanoidFallback) {
            updateHumanoidFallback(stridePhase, speedRatio, interactProgress, idleTime)
            return
        }

        updateStarterHierarchy(
            stridePhase = stridePhase,
            speedRatio = speedRatio,
            isGrounded = isGrounded,
            interactProgress = interactProgress,
            idleTime = idleTime,
            actionAnim = actionAnim,
            actionProgress = actionProgress,
            isSittingInBoat = isSittingInBoat,
            isRidingBike = isRidingBike,
            bikeSteerRatio = bikeSteerRatio,
            bikeLeanRad = bikeLeanRad,
        )
    }

    private fun updateEmbeddedClips(
        speedRatio: Float,
        interactProgress: Float,
        dtSec: Float,
        isSittingInBoat: Boolean = false,
    ) {
        val animator = runCatching { asset.instance?.animator }.getOrNull()
        if (animator == null) {
            hasEmbeddedClips = false
            prevClipIdx = -1
            return
        }
        val applied = runCatching {
            val clipCount = animator.animationCount
            if (clipCount <= 0) {
                hasEmbeddedClips = false
                prevClipIdx = -1
                return@runCatching
            }

            val desired = when {
                isSittingInBoat && sitClipIdx != idleClipIdx && sitClipIdx in 0 until clipCount -> sitClipIdx
                interactProgress > 0.01f && interactClipIdx != idleClipIdx && interactClipIdx in 0 until clipCount -> interactClipIdx
                speedRatio > 0.68f && runClipIdx in 0 until clipCount -> runClipIdx
                speedRatio > 0.08f && walkClipIdx in 0 until clipCount -> walkClipIdx
                idleClipIdx in 0 until clipCount -> idleClipIdx
                else -> 0
            }

            if (desired != activeClipIdx) {
                if (activeClipIdx in 0 until clipCount) {
                    prevClipIdx = activeClipIdx
                    prevClipTime = activeClipTime
                    crossFadeElapsed = 0f
                } else {
                    prevClipIdx = -1
                    crossFadeElapsed = CROSS_FADE_SEC
                }
                activeClipIdx = desired
                activeClipTime = 0f
            }

            val curDuration = sanitizeClipDuration(animator.getAnimationDuration(activeClipIdx))
            val rate = when {
                activeClipIdx == walkClipIdx && walkClipIdx != idleClipIdx -> (0.72f + speedRatio * 0.62f).coerceIn(0.6f, 1.35f)
                activeClipIdx == runClipIdx && runClipIdx != idleClipIdx -> (0.85f + (speedRatio - 0.65f).coerceAtLeast(0f) * 0.5f).coerceIn(0.85f, 1.35f)
                else -> 1.0f
            }
            activeClipTime = ((activeClipTime + dtSec * rate) % curDuration).takeIf { it.isFinite() } ?: 0f
            animator.applyAnimation(activeClipIdx, activeClipTime)

            if (prevClipIdx in 0 until clipCount && prevClipIdx != activeClipIdx && crossFadeElapsed < CROSS_FADE_SEC) {
                crossFadeElapsed += dtSec
                val prevDur = sanitizeClipDuration(animator.getAnimationDuration(prevClipIdx))
                prevClipTime = ((prevClipTime + dtSec) % prevDur).takeIf { it.isFinite() } ?: 0f
                val alpha = (crossFadeElapsed / CROSS_FADE_SEC).coerceIn(0f, 1f)
                if (alpha < 0.999f) {
                    // Filament applyCrossFade: alpha 0 = previous animation, alpha 1 = current animation.
                    animator.applyCrossFade(prevClipIdx, prevClipTime, alpha)
                } else {
                    prevClipIdx = -1
                }
            }
            animator.updateBoneMatrices()
        }
        if (applied.isFailure) {
            Log.w(TAG, "Disabling embedded glTF clips after playback error; falling back to static/procedural pose", applied.exceptionOrNull())
            hasEmbeddedClips = false
            prevClipIdx = -1
        }
    }

    private fun updateStarterHierarchy(
        stridePhase: Float,
        speedRatio: Float,
        isGrounded: Boolean,
        interactProgress: Float,
        idleTime: Float,
        actionAnim: CharacterActionAnim = CharacterActionAnim.NONE,
        actionProgress: Float = 0f,
        isSittingInBoat: Boolean = false,
        isRidingBike: Boolean = false,
        bikeSteerRatio: Float = 0f,
        bikeLeanRad: Float = 0f,
    ) {
        val moveAmt = if (isSittingInBoat || isRidingBike) 0f else speedRatio.coerceIn(0f, 1f)
        val runBoost = ((moveAmt - 0.62f) / 0.38f).coerceIn(0f, 1f)
        val strideSin = sin(stridePhase)
        val strideCos = cos(stridePhase)
        val breathe = sin(idleTime * 2.2f)
        val idleSway = sin(idleTime * 1.15f) * (1f - moveAmt)
        val p = actionProgress.coerceIn(0f, 1f)
        val arc = sin(p * PI.toFloat())

        // Compute expressive upper-body / torso / pelvis deltas for hands-on farming & fishing poses
        var extraPelvisY = 0f
        var extraTorsoX = 0f
        var extraTorsoY = 0f
        var leftArmX: Float? = null
        var leftArmY = 0f
        var leftArmZ = 0.06f + 0.04f * runBoost
        var rightArmX: Float? = null
        var rightArmY = 0f
        var rightArmZ = -0.06f - 0.04f * runBoost
        var leftElbowOverride: Float? = null
        var rightElbowOverride: Float? = null

        when (actionAnim) {
            CharacterActionAnim.HOE_CHOP -> {
                // Overhead windup (0..0.38) then brisk downward chop (0.38..1.0)
                val swing = if (p < 0.38f) {
                    val u = p / 0.38f
                    -2.15f * sin(u * PI.toFloat() * 0.5f)
                } else {
                    val u = (p - 0.38f) / 0.62f
                    -2.15f + 2.05f * sin(u * PI.toFloat() * 0.5f)
                }
                val dip = if (p > 0.38f) sin(((p - 0.38f) / 0.62f) * PI.toFloat()) else 0f
                extraPelvisY = -0.08f * dip
                extraTorsoX = 0.42f * dip - 0.14f * (1f - dip)
                rightArmX = swing
                rightArmZ = -0.14f
                rightElbowOverride = -0.45f - 0.35f * (1f - dip)
                leftArmX = swing * 0.85f
                leftArmZ = 0.22f
                leftElbowOverride = -0.55f
            }
            CharacterActionAnim.RIDGE_PULL -> {
                // Reach forward-low and pull earth firmly back to heap a potato ridge
                val pull = sin(p * PI.toFloat())
                extraPelvisY = -0.13f * pull
                extraTorsoX = 0.48f * pull
                extraTorsoY = -0.16f * sin(p * PI.toFloat() * 2f)
                rightArmX = -1.25f + 1.15f * p
                rightArmZ = -0.18f
                rightElbowOverride = -0.35f - 0.85f * pull
                leftArmX = -1.10f + 0.95f * p
                leftArmZ = 0.24f
                leftElbowOverride = -0.45f - 0.70f * pull
            }
            CharacterActionAnim.SEED_SOW -> {
                extraPelvisY = -0.07f * arc
                extraTorsoX = 0.34f * arc
                extraTorsoY = sin(p * PI.toFloat() * 2f) * 0.22f
                rightArmX = -0.95f * arc - 0.25f
                rightArmY = -0.55f + 1.10f * p
                rightArmZ = -0.26f * arc
                rightElbowOverride = -0.62f
                leftArmX = -0.58f
                leftArmZ = 0.18f
                leftElbowOverride = -0.95f
            }
            CharacterActionAnim.WATER_POUR -> {
                extraTorsoX = 0.20f * arc + 0.08f
                rightArmX = -0.78f - 0.35f * arc
                rightArmY = sin(p * PI.toFloat() * 2f) * 0.28f
                rightArmZ = -0.15f
                rightElbowOverride = -0.30f - 0.18f * arc
            }
            CharacterActionAnim.FERTILIZE -> {
                extraPelvisY = -0.06f * arc
                extraTorsoX = 0.28f * arc
                extraTorsoY = sin(p * PI.toFloat() * 2f) * 0.26f
                rightArmX = -0.85f * arc - 0.20f
                rightArmY = -0.68f + 1.36f * p
                rightElbowOverride = -0.48f
                leftArmX = -0.62f
                leftElbowOverride = -0.88f
            }
            CharacterActionAnim.SICKLE_SWEEP -> {
                extraPelvisY = -0.16f * arc
                extraTorsoX = 0.50f * arc
                extraTorsoY = -0.45f + 0.90f * p
                rightArmX = -0.92f
                rightArmY = -0.85f + 1.75f * p
                rightArmZ = -0.32f
                rightElbowOverride = -0.38f
                leftArmX = -0.72f
                leftArmZ = 0.28f
                leftElbowOverride = -0.70f
            }
            CharacterActionAnim.ROD_AIM -> {
                extraTorsoX = 0.06f
                extraTorsoY = -0.08f
                rightArmX = -1.05f + breathe * 0.03f
                rightArmZ = -0.08f
                rightElbowOverride = -0.52f
                leftArmX = -0.35f
                leftElbowOverride = -0.45f
            }
            CharacterActionAnim.ROD_CHARGE -> {
                val c = p
                extraTorsoX = -0.22f * c
                extraTorsoY = -0.26f * c
                rightArmX = -1.15f - 1.35f * c
                rightArmZ = -0.16f
                rightElbowOverride = -0.55f - 0.65f * c
                leftArmX = -0.65f
                leftElbowOverride = -0.65f
            }
            CharacterActionAnim.ROD_CAST -> {
                val whip = sin(p * PI.toFloat() * 0.5f)
                extraTorsoX = -0.18f + 0.44f * whip
                extraTorsoY = -0.22f + 0.42f * whip
                rightArmX = -2.35f + 1.55f * whip
                rightElbowOverride = -0.95f + 0.68f * whip
                leftArmX = -0.45f
                leftElbowOverride = -0.50f
            }
            CharacterActionAnim.ROD_WAIT -> {
                extraTorsoX = 0.05f + breathe * 0.015f
                rightArmX = -0.98f + breathe * 0.04f
                rightArmZ = -0.07f
                rightElbowOverride = -0.48f
                leftArmX = -0.28f
                leftElbowOverride = -0.36f
            }
            CharacterActionAnim.ROD_REEL -> {
                val pull = 0.35f + 0.65f * p
                val tremor = sin(idleTime * 22f) * 0.04f * pull
                extraTorsoX = -0.24f * pull
                extraTorsoY = -0.14f * pull
                rightArmX = -1.35f - 0.48f * pull + tremor
                rightArmZ = -0.14f
                rightElbowOverride = -0.68f - 0.32f * pull
                leftArmX = -0.92f
                leftArmZ = 0.28f
                leftElbowOverride = -1.05f + sin(idleTime * 14f) * 0.14f * pull
            }
            CharacterActionAnim.CROUCH -> {
                extraPelvisY = -0.22f
                extraTorsoX = 0.40f
                rightArmX = -0.78f
                rightElbowOverride = -0.55f
            }
            CharacterActionAnim.WAVE -> {
                val w = sin(p * PI.toFloat())
                rightArmX = -w * 1.15f
                rightElbowOverride = -0.18f - w * 0.42f
            }
            CharacterActionAnim.NONE -> Unit
        }

        if (isRidingBike) {
            val steer = bikeSteerRatio.coerceIn(-1f, 1f)
            extraTorsoX = 0.26f
            extraTorsoY = -steer * 0.08f
            // Starter rig names -X as arm_left (rider's right grip) and +X as arm_right (left grip)
            leftArmX = -0.92f + steer * 0.14f
            rightArmX = -0.92f - steer * 0.14f
            leftArmY = -0.18f
            rightArmY = 0.18f
            leftArmZ = -0.18f
            rightArmZ = 0.18f
            leftElbowOverride = -0.44f
            rightElbowOverride = -0.44f
        }

        // Subtle pelvis bob + seated boat/bike drop
        val bobY = when {
            isRidingBike -> pelvisBind[1] - 0.30f + breathe * 0.005f
            isSittingInBoat -> pelvisBind[1] - 0.30f + breathe * 0.006f
            isGrounded -> pelvisBind[1] + abs(strideCos) * (0.036f + 0.016f * runBoost) * moveAmt + breathe * 0.007f + extraPelvisY
            else -> pelvisBind[1] + 0.045f + extraPelvisY
        }
        val swayX = pelvisBind[0] + strideSin * 0.014f * moveAmt + idleSway * 0.008f
        setLocal(
            pelvis,
            swayX,
            bobY,
            pelvisBind[2] + if (isSittingInBoat) -0.06f else 0f,
            rotX = when {
                isRidingBike -> 0.06f
                isSittingInBoat -> -0.04f
                else -> 0f
            },
            rotY = strideSin * 0.065f * moveAmt,
            rotZ = if (isRidingBike) bikeLeanRad.coerceIn(-0.35f, 0.35f) * 0.65f else -strideSin * 0.025f * moveAmt * legStrideScale,
        )

        // Forward lean + gentle breathing twist in torso, counter-stabilized neck & head
        val leanX = 0.045f * moveAmt + 0.11f * runBoost + breathe * 0.014f + extraTorsoX
        val torsoYaw = -strideSin * 0.085f * moveAmt + extraTorsoY
        setLocal(torso, torsoBind[0], torsoBind[1], torsoBind[2], rotX = leanX, rotY = torsoYaw)

        if (neck != 0) {
            setLocal(
                neck,
                neckBind[0],
                neckBind[1],
                neckBind[2],
                rotX = -leanX * 0.35f + breathe * 0.01f,
                rotY = -torsoYaw * 0.35f,
            )
        }
        setLocal(
            head,
            headBind[0],
            headBind[1],
            headBind[2],
            rotX = -leanX * (if (neck != 0) 0.25f else 0.55f) + breathe * 0.012f,
            rotY = idleSway * 0.06f - torsoYaw * 0.30f,
        )

        // Thigh swing + anatomically bent knee (+rotX flexes shin backward -Z)
        val legAmp = (0.64f + 0.20f * runBoost) * moveAmt * legStrideScale
        when {
            isRidingBike -> {
                setLocal(legLeft, legLeftBind[0], legLeftBind[1], legLeftBind[2], rotX = -1.02f, rotY = -0.26f)
                setLocal(legRight, legRightBind[0], legRightBind[1], legRightBind[2], rotX = -1.02f, rotY = 0.26f)
                setLocal(shinLeft, shinLeftBind[0], shinLeftBind[1], shinLeftBind[2], rotX = 1.24f)
                setLocal(shinRight, shinRightBind[0], shinRightBind[1], shinRightBind[2], rotX = 1.24f)
            }
            isSittingInBoat -> {
                setLocal(legLeft, legLeftBind[0], legLeftBind[1], legLeftBind[2], rotX = -1.32f, rotY = -0.10f)
                setLocal(legRight, legRightBind[0], legRightBind[1], legRightBind[2], rotX = -1.32f, rotY = 0.10f)
                setLocal(shinLeft, shinLeftBind[0], shinLeftBind[1], shinLeftBind[2], rotX = 1.35f)
                setLocal(shinRight, shinRightBind[0], shinRightBind[1], shinRightBind[2], rotX = 1.35f)
            }
            isGrounded -> {
                val crouchKnee = (-extraPelvisY * 2.8f).coerceIn(0f, 0.72f)
                setLocal(legLeft, legLeftBind[0], legLeftBind[1], legLeftBind[2], rotX = -strideSin * legAmp - crouchKnee * 0.65f)
                setLocal(legRight, legRightBind[0], legRightBind[1], legRightBind[2], rotX = strideSin * legAmp - crouchKnee * 0.65f)

                val kneeGain = (0.56f + 0.28f * runBoost) * moveAmt * legStrideScale
                val leftKnee = 0.03f * legStrideScale + crouchKnee + max(0f, strideCos) * kneeGain + max(0f, -strideSin) * 0.20f * moveAmt * legStrideScale
                val rightKnee = 0.03f * legStrideScale + crouchKnee + max(0f, -strideCos) * kneeGain + max(0f, strideSin) * 0.20f * moveAmt * legStrideScale
                setLocal(shinLeft, shinLeftBind[0], shinLeftBind[1], shinLeftBind[2], rotX = leftKnee)
                setLocal(shinRight, shinRightBind[0], shinRightBind[1], shinRightBind[2], rotX = rightKnee)
            }
            else -> {
                setLocal(legLeft, legLeftBind[0], legLeftBind[1], legLeftBind[2], rotX = -0.34f * legStrideScale)
                setLocal(legRight, legRightBind[0], legRightBind[1], legRightBind[2], rotX = 0.24f * legStrideScale)
                setLocal(shinLeft, shinLeftBind[0], shinLeftBind[1], shinLeftBind[2], rotX = 0.44f * legStrideScale)
                setLocal(shinRight, shinRightBind[0], shinRightBind[1], shinRightBind[2], rotX = 0.22f * legStrideScale)
            }
        }

        // Opposite shoulder swing + forward elbow bend (-rotX flexes forearm forward +Z)
        val armAmp = (0.52f + 0.24f * runBoost) * moveAmt
        val interactArc = if (actionAnim == CharacterActionAnim.NONE && interactProgress > 0f) {
            sin(interactProgress * PI.toFloat())
        } else 0f
        val interactSwing = -interactArc * 1.05f
        val baseElbow = -0.14f - 0.34f * runBoost + breathe * 0.018f
        setLocal(
            armLeft,
            armLeftBind[0],
            armLeftBind[1],
            armLeftBind[2],
            rotX = leftArmX ?: (strideSin * armAmp),
            rotY = leftArmY,
            rotZ = leftArmZ,
        )
        setLocal(
            armRight,
            armRightBind[0],
            armRightBind[1],
            armRightBind[2],
            rotX = rightArmX ?: (-strideSin * armAmp + interactSwing),
            rotY = rightArmY,
            rotZ = rightArmZ,
        )
        val leftElbow = leftElbowOverride
            ?: (baseElbow - max(0f, -strideSin) * 0.36f * moveAmt - max(0f, strideSin) * 0.10f * moveAmt)
        val rightElbow = rightElbowOverride
            ?: (baseElbow - max(0f, strideSin) * 0.36f * moveAmt - max(0f, -strideSin) * 0.10f * moveAmt - interactArc * 0.38f)
        setLocal(forearmLeft, forearmLeftBind[0], forearmLeftBind[1], forearmLeftBind[2], rotX = leftElbow)
        setLocal(forearmRight, forearmRightBind[0], forearmRightBind[1], forearmRightBind[2], rotX = rightElbow)
    }

    private fun updateHumanoidFallback(
        stridePhase: Float,
        speedRatio: Float,
        interactProgress: Float,
        idleTime: Float,
    ) {
        val moveAmt = speedRatio.coerceIn(0f, 1f)
        val strideSin = sin(stridePhase)
        val breathe = sin(idleTime * 2.1f)
        val interactArc = if (interactProgress > 0f) sin(interactProgress * PI.toFloat()) else 0f

        // Gentle bind-pose-preserving offsets avoid distorting differing exporter rest axes.
        humHips?.let {
            applyBoneDelta(it, rotX = 0f, rotY = strideSin * 0.05f * moveAmt, rotZ = 0f)
        }
        humSpine?.let {
            applyBoneDelta(it, rotX = 0.03f * moveAmt + breathe * 0.015f, rotY = -strideSin * 0.06f * moveAmt, rotZ = 0f)
        }
        humHead?.let {
            applyBoneDelta(it, rotX = breathe * 0.012f, rotY = sin(idleTime * 1.1f) * 0.05f * (1f - moveAmt), rotZ = 0f)
        }
        val legSwing = 0.38f * moveAmt * legStrideScale
        humLeftUpLeg?.let { applyBoneDelta(it, rotX = -strideSin * legSwing, rotY = 0f, rotZ = 0f) }
        humRightUpLeg?.let { applyBoneDelta(it, rotX = strideSin * legSwing, rotY = 0f, rotZ = 0f) }
        val armSwing = 0.28f * moveAmt
        humLeftArm?.let { applyBoneDelta(it, rotX = strideSin * armSwing, rotY = 0f, rotZ = 0f) }
        humRightArm?.let { applyBoneDelta(it, rotX = -strideSin * armSwing - interactArc * 0.55f, rotY = 0f, rotZ = 0f) }

        runCatching { asset.instance?.animator?.updateBoneMatrices() }
    }

    private fun findFirstAliveEntity(vararg names: String): Int {
        for (name in names) {
            val entity = runCatching { asset.getFirstEntityByName(name) }.getOrDefault(0)
            if (entity != 0 && EntityManager.get().isAlive(entity)) return entity
        }
        return 0
    }

    private fun findBoundBone(vararg names: String): BoundBone? {
        for (name in names) {
            val entity = asset.getFirstEntityByName(name)
            if (entity != 0 && EntityManager.get().isAlive(entity)) {
                val inst = tm.getInstance(entity)
                if (inst != 0) {
                    val bind = FloatArray(16)
                    val resolved = runCatching { tm.getTransform(inst, bind) }.getOrNull() ?: continue
                    if (resolved.size >= 16) {
                        return BoundBone(entity, if (resolved === bind) bind else resolved.copyOf(16))
                    }
                }
            }
        }
        return null
    }

    private fun applyBoneDelta(bone: BoundBone, rotX: Float, rotY: Float, rotZ: Float) {
        if (!EntityManager.get().isAlive(bone.entity)) return
        val inst = tm.getInstance(bone.entity)
        if (inst != 0) {
            Matrix4Util.trsRotX(0f, 0f, 0f, rotX, rotY, rotZ, deltaScratch)
            Matrix4Util.multiply(bone.bindMatrix, deltaScratch, matScratch)
            tm.setTransform(inst, matScratch)
        }
    }

    private fun readBindTranslation(
        entity: Int,
        scratch: FloatArray,
        defX: Float,
        defY: Float,
        defZ: Float,
    ): FloatArray {
        if (entity != 0 && EntityManager.get().isAlive(entity)) {
            val inst = tm.getInstance(entity)
            if (inst != 0) {
                val matrix = runCatching { tm.getTransform(inst, scratch) }.getOrNull()
                return extractBindTranslation(matrix, defX, defY, defZ)
            }
        }
        return floatArrayOf(defX, defY, defZ)
    }

    private fun setLocal(
        entity: Int,
        tx: Float,
        ty: Float,
        tz: Float,
        rotX: Float = 0f,
        rotY: Float = 0f,
        rotZ: Float = 0f,
    ) {
        if (entity == 0 || !EntityManager.get().isAlive(entity)) return
        val inst = tm.getInstance(entity)
        if (inst != 0) {
            tm.setTransform(inst, Matrix4Util.trsRotX(tx, ty, tz, rotX, rotY, rotZ, matScratch))
        }
    }

    companion object {
        private const val TAG = "CharacterAnimator"
        private const val DEFAULT_DT_SEC = 1f / 60f
        private const val MAX_DT_SEC = 0.1f
        private const val CROSS_FADE_SEC = 0.24f
        internal const val MIN_CLIP_DURATION_SEC = 0.05f

        internal fun extractBindTranslation(
            matrix: FloatArray?,
            defX: Float,
            defY: Float,
            defZ: Float,
        ): FloatArray {
            if (matrix != null && matrix.size >= 16) {
                val tx = matrix[12]
                val ty = matrix[13]
                val tz = matrix[14]
                if (tx.isFinite() && ty.isFinite() && tz.isFinite()) {
                    return floatArrayOf(tx, ty, tz)
                }
            }
            return floatArrayOf(defX, defY, defZ)
        }

        internal fun sanitizeClipDuration(rawDuration: Float): Float =
            if (rawDuration.isFinite() && rawDuration >= MIN_CLIP_DURATION_SEC) {
                rawDuration
            } else {
                MIN_CLIP_DURATION_SEC
            }
    }
}
