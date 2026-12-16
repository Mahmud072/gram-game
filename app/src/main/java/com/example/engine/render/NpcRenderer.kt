package com.example.engine.render

import com.example.domain.NpcCatalog
import com.example.domain.NpcDefinition
import com.example.engine.character.NpcSimulationController
import com.google.android.filament.Engine
import com.google.android.filament.Scene

/**
 * Loads and animates the 5 distinct starter villager NPC models using [CharacterAnimator].
 * Each villager is loaded from its own .glb path so users can drop in custom replacement models
 * individually with zero code changes.
 */
class NpcRenderer(
    engine: Engine,
    scene: Scene,
    loader: VillageAssetLoader,
    npcs: List<NpcDefinition> = NpcCatalog.allNpcs,
) {
    private val animators: Array<CharacterAnimator?> = arrayOfNulls(npcs.size)

    init {
        val rm = engine.renderableManager
        for (i in npcs.indices) {
            val def = npcs[i]
            val asset = loader.loadSingle(def.modelPath, scene) ?: continue
            for (entity in asset.renderableEntities) {
                val ri = rm.getInstance(entity)
                if (ri != 0) {
                    rm.setCastShadows(ri, true)
                    rm.setReceiveShadows(ri, true)
                }
            }
            animators[i] = CharacterAnimator(engine, asset, legStrideScale = def.strideSwingScale)
        }
    }

    fun syncFromController(
        controller: NpcSimulationController,
        cameraX: Float,
        cameraZ: Float,
        frameTick: Int,
        lodProfile: LodProfile,
        forceAll: Boolean = false,
    ) {
        val count = minOf(animators.size, controller.count)
        for (i in 0 until count) {
            val anim = animators[i] ?: continue
            val px = controller.posX[i]
            val pz = controller.posZ[i]
            if (!forceAll) {
                val dx = px - cameraX
                val dz = pz - cameraZ
                val distSq = dx * dx + dz * dz
                if (VillageLodPolicy.shouldSkipAnimationFrame(distSq, frameTick + i, lodProfile)) {
                    continue
                }
            }
            anim.updatePose(
                posX = px,
                posY = controller.posY[i],
                posZ = pz,
                yawDegrees = controller.yawDeg[i],
                stridePhase = controller.stridePhase[i],
                speedRatio = controller.speedRatio[i],
                isGrounded = true,
                interactProgress = 0f,
                idleTime = controller.idleTime[i],
            )
        }
    }
}
