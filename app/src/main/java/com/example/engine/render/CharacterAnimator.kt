package com.example.engine.render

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

    private val pelvisBind = readBindTranslation(pelvis, 0f, 0.90f, 0f)
    private val torsoBind = readBindTranslation(torso, 0f, 0.06f, 0f)
    private val neckBind = readBindTranslation(neck, 0f, 0.48f, 0f)
    private val headBind = readBindTranslation(head, 0f, if (neck != 0) 0.10f else 0.56f, 0f)
    private val armLeftBind = readBindTranslation(armLeft, -0.22f, 0.44f, 0f)
    private val armRightBind = readBindTranslation(armRight, 0.22f, 0.44f, 0f)
    private val forearmLeftBind = readBindTranslation(forearmLeft, 0f, -0.28f, 0f)
    private val forearmRightBind = readBindTranslation(forearmRight, 0f, -0.28f, 0f)
    private val legLeftBind = readBindTranslation(legLeft, -0.105f, -0.02f, 0f)
    private val legRightBind = readBindTranslation(legRight, 0.105f, -0.02f, 0f)
    private val shinLeftBind = readBindTranslation(shinLeft, 0f, -0.42f, 0f)
    private val shinRightBind = readBindTranslation(shinRight, 0f, -0.42f, 0f)

    // Embedded clip state
    private val clipNames: List<String>
    private val hasEmbeddedClips: Boolean
    private val idleClipIdx: Int
    private val walkClipIdx: Int
    private val runClipIdx: Int
    private val interactClipIdx: Int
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

    private val matScratch = FloatArray(16)
    private val deltaScratch = FloatArray(16)

    init {
        val animator = asset.instance.animator
        val count = animator.animationCount
        clipNames = List(count) { idx -> animator.getAnimationName(idx).orEmpty() }
        hasEmbeddedClips = count > 0
        idleClipIdx = CharacterClipResolver.resolveClipIndex(clipNames, ClipIntent.IDLE)
        walkClipIdx = CharacterClipResolver.resolveClipIndex(clipNames, ClipIntent.WALK)
        runClipIdx = CharacterClipResolver.resolveClipIndex(clipNames, ClipIntent.RUN)
        interactClipIdx = CharacterClipResolver.resolveClipIndex(clipNames, ClipIntent.INTERACT)
        activeClipIdx = idleClipIdx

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
            updateEmbeddedClips(speedRatio, interactProgress, safeDt)
            return
        }

        if (useHumanoidFallback) {
            updateHumanoidFallback(stridePhase, speedRatio, interactProgress, idleTime)
            return
        }

        updateStarterHierarchy(stridePhase, speedRatio, isGrounded, interactProgress, idleTime)
    }

    private fun updateEmbeddedClips(speedRatio: Float, interactProgress: Float, dtSec: Float) {
        val animator = asset.instance.animator
        val clipCount = animator.animationCount
        if (clipCount <= 0) return

        val desired = when {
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

        val curDuration = animator.getAnimationDuration(activeClipIdx).coerceAtLeast(0.05f)
        val rate = when {
            activeClipIdx == walkClipIdx && walkClipIdx != idleClipIdx -> (0.72f + speedRatio * 0.62f).coerceIn(0.6f, 1.35f)
            activeClipIdx == runClipIdx && runClipIdx != idleClipIdx -> (0.85f + (speedRatio - 0.65f).coerceAtLeast(0f) * 0.5f).coerceIn(0.85f, 1.35f)
            else -> 1.0f
        }
        activeClipTime = (activeClipTime + dtSec * rate) % curDuration
        animator.applyAnimation(activeClipIdx, activeClipTime)

        if (prevClipIdx in 0 until clipCount && prevClipIdx != activeClipIdx && crossFadeElapsed < CROSS_FADE_SEC) {
            crossFadeElapsed += dtSec
            val prevDur = animator.getAnimationDuration(prevClipIdx).coerceAtLeast(0.05f)
            prevClipTime = (prevClipTime + dtSec) % prevDur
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

    private fun updateStarterHierarchy(
        stridePhase: Float,
        speedRatio: Float,
        isGrounded: Boolean,
        interactProgress: Float,
        idleTime: Float,
    ) {
        val moveAmt = speedRatio.coerceIn(0f, 1f)
        val runBoost = ((moveAmt - 0.62f) / 0.38f).coerceIn(0f, 1f)
        val strideSin = sin(stridePhase)
        val strideCos = cos(stridePhase)
        val breathe = sin(idleTime * 2.2f)
        val idleSway = sin(idleTime * 1.15f) * (1f - moveAmt)

        // Subtle pelvis bob + lateral shift synchronized to footsteps & idle weight shift
        val bobY = if (isGrounded) {
            pelvisBind[1] + abs(strideCos) * (0.036f + 0.016f * runBoost) * moveAmt + breathe * 0.007f
        } else {
            pelvisBind[1] + 0.045f
        }
        val swayX = pelvisBind[0] + strideSin * 0.014f * moveAmt + idleSway * 0.008f
        setLocal(
            pelvis,
            swayX,
            bobY,
            pelvisBind[2],
            rotX = 0f,
            rotY = strideSin * 0.065f * moveAmt,
            rotZ = -strideSin * 0.025f * moveAmt * legStrideScale,
        )

        // Forward lean + gentle breathing twist in torso, counter-stabilized neck & head
        val leanX = 0.045f * moveAmt + 0.11f * runBoost + breathe * 0.014f
        val torsoYaw = -strideSin * 0.085f * moveAmt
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
        if (isGrounded) {
            setLocal(legLeft, legLeftBind[0], legLeftBind[1], legLeftBind[2], rotX = -strideSin * legAmp)
            setLocal(legRight, legRightBind[0], legRightBind[1], legRightBind[2], rotX = strideSin * legAmp)

            val kneeGain = (0.56f + 0.28f * runBoost) * moveAmt * legStrideScale
            val leftKnee = 0.03f * legStrideScale + max(0f, strideCos) * kneeGain + max(0f, -strideSin) * 0.20f * moveAmt * legStrideScale
            val rightKnee = 0.03f * legStrideScale + max(0f, -strideCos) * kneeGain + max(0f, strideSin) * 0.20f * moveAmt * legStrideScale
            setLocal(shinLeft, shinLeftBind[0], shinLeftBind[1], shinLeftBind[2], rotX = leftKnee)
            setLocal(shinRight, shinRightBind[0], shinRightBind[1], shinRightBind[2], rotX = rightKnee)
        } else {
            setLocal(legLeft, legLeftBind[0], legLeftBind[1], legLeftBind[2], rotX = -0.34f * legStrideScale)
            setLocal(legRight, legRightBind[0], legRightBind[1], legRightBind[2], rotX = 0.24f * legStrideScale)
            setLocal(shinLeft, shinLeftBind[0], shinLeftBind[1], shinLeftBind[2], rotX = 0.44f * legStrideScale)
            setLocal(shinRight, shinRightBind[0], shinRightBind[1], shinRightBind[2], rotX = 0.22f * legStrideScale)
        }

        // Opposite shoulder swing + forward elbow bend (-rotX flexes forearm forward +Z)
        val armAmp = (0.52f + 0.24f * runBoost) * moveAmt
        val interactArc = if (interactProgress > 0f) sin(interactProgress * PI.toFloat()) else 0f
        val interactSwing = -interactArc * 1.05f
        val baseElbow = -0.14f - 0.34f * runBoost + breathe * 0.018f
        setLocal(
            armLeft,
            armLeftBind[0],
            armLeftBind[1],
            armLeftBind[2],
            rotX = strideSin * armAmp,
            rotZ = 0.06f + 0.04f * runBoost,
        )
        setLocal(
            armRight,
            armRightBind[0],
            armRightBind[1],
            armRightBind[2],
            rotX = -strideSin * armAmp + interactSwing,
            rotZ = -0.06f - 0.04f * runBoost,
        )
        val leftElbow = baseElbow - max(0f, -strideSin) * 0.36f * moveAmt - max(0f, strideSin) * 0.10f * moveAmt
        val rightElbow = baseElbow - max(0f, strideSin) * 0.36f * moveAmt - max(0f, -strideSin) * 0.10f * moveAmt - interactArc * 0.38f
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

        runCatching { asset.instance.animator.updateBoneMatrices() }
    }

    private fun findBoundBone(vararg names: String): BoundBone? {
        for (name in names) {
            val entity = asset.getFirstEntityByName(name)
            if (entity != 0 && EntityManager.get().isAlive(entity)) {
                val inst = tm.getInstance(entity)
                if (inst != 0) {
                    val bind = FloatArray(16)
                    tm.getTransform(inst, bind)
                    return BoundBone(entity, bind)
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

    private fun readBindTranslation(entity: Int, defX: Float, defY: Float, defZ: Float): FloatArray {
        if (entity != 0 && EntityManager.get().isAlive(entity)) {
            val inst = tm.getInstance(entity)
            if (inst != 0) {
                tm.getTransform(inst, matScratch)
                return floatArrayOf(matScratch[12], matScratch[13], matScratch[14])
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
        private const val DEFAULT_DT_SEC = 1f / 60f
        private const val MAX_DT_SEC = 0.1f
        private const val CROSS_FADE_SEC = 0.24f
    }
}
