package com.example.engine.render

import com.example.engine.character.CharacterAnimState
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Animates a playable or NPC articulated character asset.
 * - If the glTF asset contains skeletal/node animation clips, Filament's Animator plays the
 *   matching clip automatically.
 * - Otherwise, smoothly drives the hierarchical limb nodes (pelvis, torso, head, arm_left,
 *   arm_right, leg_left, leg_right) anchored to each node's actual bind translation so characters
 *   of different heights and silhouettes (including saree-draped villagers) never float or detach.
 */
class CharacterAnimator(
    engine: Engine,
    private val asset: FilamentAsset,
    private val legStrideScale: Float = 1.0f,
) {
    private val tm = engine.transformManager
    private val pelvis = asset.getFirstEntityByName("pelvis")
    private val torso = asset.getFirstEntityByName("torso")
    private val head = asset.getFirstEntityByName("head")
    private val armLeft = asset.getFirstEntityByName("arm_left")
    private val armRight = asset.getFirstEntityByName("arm_right")
    private val legLeft = asset.getFirstEntityByName("leg_left")
    private val legRight = asset.getFirstEntityByName("leg_right")

    private val hasEmbeddedClips: Boolean = asset.instance.animator.animationCount > 0
    private val matScratch = FloatArray(16)
    private var isAddedToScene = true

    private val pelvisBind = readBindTranslation(pelvis, 0f, 0.90f, 0f)
    private val torsoBind = readBindTranslation(torso, 0f, 0.06f, 0f)
    private val headBind = readBindTranslation(head, 0f, 0.56f, 0f)
    private val armLeftBind = readBindTranslation(armLeft, -0.24f, 0.46f, 0f)
    private val armRightBind = readBindTranslation(armRight, 0.24f, 0.46f, 0f)
    private val legLeftBind = readBindTranslation(legLeft, -0.105f, -0.02f, 0f)
    private val legRightBind = readBindTranslation(legRight, 0.105f, -0.02f, 0f)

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
    ) {
        val rootInst = tm.getInstance(asset.root)
        if (rootInst != 0) {
            tm.setTransform(rootInst, Matrix4Util.trsYaw(posX, posY, posZ, yawDegrees, 1f, matScratch))
        }

        if (hasEmbeddedClips) {
            val animator = asset.instance.animator
            val clipCount = animator.animationCount
            val clipIdx = when {
                speedRatio > 0.72f && clipCount > 2 -> 2
                speedRatio > 0.08f && clipCount > 1 -> 1
                else -> 0
            }
            val duration = animator.getAnimationDuration(clipIdx).coerceAtLeast(0.1f)
            animator.applyAnimation(clipIdx, (idleTime % duration))
            animator.updateBoneMatrices()
            return
        }

        val moveAmt = speedRatio.coerceIn(0f, 1f)
        val strideSin = sin(stridePhase)
        val strideCos = cos(stridePhase)
        val breathe = sin(idleTime * 2.3f)

        // Subtle pelvis bob synchronized to footsteps
        val bobY = if (isGrounded) {
            pelvisBind[1] + abs(strideCos) * 0.042f * moveAmt + breathe * 0.008f
        } else {
            pelvisBind[1] + 0.04f
        }
        setLocal(pelvis, pelvisBind[0], bobY, pelvisBind[2], rotX = 0f, rotY = strideSin * 0.06f * moveAmt)

        // Slight forward lean when running/walking
        val leanX = 0.05f * moveAmt + if (moveAmt > 0.7f) 0.10f * (moveAmt - 0.7f) else 0f
        setLocal(torso, torsoBind[0], torsoBind[1], torsoBind[2], rotX = leanX, rotY = -strideSin * 0.08f * moveAmt)
        setLocal(head, headBind[0], headBind[1], headBind[2], rotX = -leanX * 0.55f + breathe * 0.015f, rotY = 0f)

        // Leg stride swing scaled gently per silhouette (e.g. shorter swing for draped saree)
        val legAmp = 0.72f * moveAmt * legStrideScale
        if (isGrounded) {
            setLocal(legLeft, legLeftBind[0], legLeftBind[1], legLeftBind[2], rotX = -strideSin * legAmp)
            setLocal(legRight, legRightBind[0], legRightBind[1], legRightBind[2], rotX = strideSin * legAmp)
        } else {
            setLocal(legLeft, legLeftBind[0], legLeftBind[1], legLeftBind[2], rotX = -0.32f * legStrideScale)
            setLocal(legRight, legRightBind[0], legRightBind[1], legRightBind[2], rotX = 0.28f * legStrideScale)
        }

        // Opposite arm swing + forward interact reach on right arm
        val armAmp = 0.58f * moveAmt
        val interactSwing = if (interactProgress > 0f) {
            -sin(interactProgress * PI.toFloat()) * 1.15f
        } else {
            0f
        }
        setLocal(armLeft, armLeftBind[0], armLeftBind[1], armLeftBind[2], rotX = strideSin * armAmp, rotZ = 0.06f)
        setLocal(armRight, armRightBind[0], armRightBind[1], armRightBind[2], rotX = -strideSin * armAmp + interactSwing, rotZ = -0.06f)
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
}
