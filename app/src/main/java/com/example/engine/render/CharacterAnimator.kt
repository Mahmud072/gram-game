package com.example.engine.render

import com.example.engine.character.CharacterAnimState
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Animates the playable character asset.
 * - If the dropped-in player_villager.glb contains skeletal/node glTF animation clips,
 *   Filament's Animator plays the matching clip automatically.
 * - Otherwise, smoothly drives the starter articulated villager's hierarchical limb nodes
 *   (pelvis, torso, head, arm_left, arm_right, leg_left, leg_right).
 */
class CharacterAnimator(
    private val engine: Engine,
    private val asset: FilamentAsset,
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
        val rootInst = tm.getInstance(asset.root)
        if (rootInst != 0) {
            tm.setTransform(rootInst, Matrix4Util.trsYaw(posX, posY, posZ, yawDegrees, 1f, matScratch))
        }

        if (hasEmbeddedClips) {
            val animator = asset.instance.animator
            val clipCount = animator.animationCount
            val clipIdx = when {
                anim.speedRatio > 0.72f && clipCount > 2 -> 2
                anim.speedRatio > 0.08f && clipCount > 1 -> 1
                else -> 0
            }
            val duration = animator.getAnimationDuration(clipIdx).coerceAtLeast(0.1f)
            animator.applyAnimation(clipIdx, (anim.idleTime % duration))
            animator.updateBoneMatrices()
            return
        }

        val moveAmt = anim.speedRatio.coerceIn(0f, 1f)
        val strideSin = sin(anim.stridePhase)
        val strideCos = cos(anim.stridePhase)
        val breathe = sin(anim.idleTime * 2.3f)

        // Subtle pelvis bob synchronized to footsteps
        val bobY = if (anim.isGrounded) {
            0.90f + kotlin.math.abs(strideCos) * 0.045f * moveAmt + breathe * 0.008f
        } else {
            0.94f
        }
        setLocal(pelvis, 0f, bobY, 0f, rotX = 0f, rotY = strideSin * 0.06f * moveAmt)

        // Slight forward lean when running/walking
        val leanX = 0.05f * moveAmt + if (moveAmt > 0.7f) 0.10f * (moveAmt - 0.7f) else 0f
        setLocal(torso, 0f, 0.06f, 0f, rotX = leanX, rotY = -strideSin * 0.08f * moveAmt)
        setLocal(head, 0f, 0.56f, 0f, rotX = -leanX * 0.55f + breathe * 0.015f, rotY = 0f)

        // Leg stride swing
        val legAmp = 0.72f * moveAmt
        if (anim.isGrounded) {
            setLocal(legLeft, -0.105f, -0.02f, 0f, rotX = -strideSin * legAmp)
            setLocal(legRight, 0.105f, -0.02f, 0f, rotX = strideSin * legAmp)
        } else {
            setLocal(legLeft, -0.105f, -0.02f, 0f, rotX = -0.32f)
            setLocal(legRight, 0.105f, -0.02f, 0f, rotX = 0.28f)
        }

        // Opposite arm swing + forward interact reach on right arm
        val armAmp = 0.58f * moveAmt
        val interactSwing = if (anim.interactProgress > 0f) {
            -sin(anim.interactProgress * PI.toFloat()) * 1.15f
        } else {
            0f
        }
        setLocal(armLeft, -0.24f, 0.46f, 0f, rotX = strideSin * armAmp, rotZ = 0.06f)
        setLocal(armRight, 0.24f, 0.46f, 0f, rotX = -strideSin * armAmp + interactSwing, rotZ = -0.06f)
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
