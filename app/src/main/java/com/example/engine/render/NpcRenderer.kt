package com.example.engine.render

import com.example.data.repository.CustomCharacterRepository
import com.example.domain.CharacterSlotCatalog
import com.example.domain.NpcCatalog
import com.example.domain.NpcDefinition
import com.example.engine.character.NpcSimulationController
import com.google.android.filament.Engine
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset

/**
 * Loads and animates the 5 villager NPC models using [CharacterAnimator].
 * Supports both bundled starter `.glb` models and user-imported custom `.glb` replacements from
 * [CustomCharacterRepository], with automatic fallback to the bundled starter on load failure.
 */
class NpcRenderer(
    private val engine: Engine,
    private val scene: Scene,
    private val loader: VillageAssetLoader,
    private val npcs: List<NpcDefinition> = NpcCatalog.allNpcs,
    private val customRepo: CustomCharacterRepository? = null,
    private val onCustomLoadFailed: ((String) -> Unit)? = null,
) {
    private val animators: Array<CharacterAnimator?> = arrayOfNulls(npcs.size)
    private val assets: Array<FilamentAsset?> = arrayOfNulls(npcs.size)
    private val isCustomLoaded: BooleanArray = BooleanArray(npcs.size)

    init {
        for (i in npcs.indices) {
            loadSlot(i)
        }
    }

    fun reloadSlot(npcId: String): Boolean {
        val index = npcs.indexOfFirst { it.id == npcId }
        if (index !in npcs.indices) return false
        assets[index]?.let { old ->
            loader.unloadAsset(old, scene)
            assets[index] = null
        }
        animators[index] = null
        isCustomLoaded[index] = false
        return loadSlot(index)
    }

    fun updateSlotAlignment(npcId: String, yawOffsetDeg: Int, heightMultiplier: Float) {
        val index = npcs.indexOfFirst { it.id == npcId }
        if (index !in npcs.indices || !isCustomLoaded[index]) return
        val asset = assets[index] ?: return
        val anim = animators[index] ?: return
        val targetHeight = CharacterSlotCatalog.byId(npcId)?.targetHeightMeters ?: DEFAULT_NPC_HEIGHT_M
        val box = asset.boundingBox
        val c = box.center
        val h = box.halfExtent
        val norm = CharacterRigNormalizer.computeFromBounds(
            centerX = c[0],
            centerY = c[1],
            centerZ = c[2],
            halfX = h[0],
            halfY = h[1],
            halfZ = h[2],
            targetHeightMeters = targetHeight,
            heightMultiplier = heightMultiplier,
            yawOffsetDeg = yawOffsetDeg.toFloat(),
        )
        anim.updateNormalization(norm)
    }

    private fun loadSlot(index: Int): Boolean {
        val def = npcs[index]
        var asset: FilamentAsset? = null
        var loadedCustom = false

        val customFile = customRepo?.fileForSlot(def.id)
        if (customFile != null) {
            asset = loader.loadSingleFromFile(customFile, scene)
            if (asset != null) {
                loadedCustom = true
            } else {
                onCustomLoadFailed?.invoke(def.id)
            }
        }
        if (asset == null) {
            asset = loader.loadSingle(def.modelPath, scene)
        }
        if (asset == null) return false

        val rm = engine.renderableManager
        for (entity in asset.renderableEntities) {
            val ri = rm.getInstance(entity)
            if (ri != 0) {
                rm.setCastShadows(ri, true)
                rm.setReceiveShadows(ri, true)
            }
        }

        val norm = if (loadedCustom) {
            val override = customRepo?.overrideForSlot(def.id)
            val targetHeight = CharacterSlotCatalog.byId(def.id)?.targetHeightMeters ?: DEFAULT_NPC_HEIGHT_M
            val box = asset.boundingBox
            val c = box.center
            val h = box.halfExtent
            CharacterRigNormalizer.computeFromBounds(
                centerX = c[0],
                centerY = c[1],
                centerZ = c[2],
                halfX = h[0],
                halfY = h[1],
                halfZ = h[2],
                targetHeightMeters = targetHeight,
                heightMultiplier = override?.heightMultiplier ?: 1.0f,
                yawOffsetDeg = (override?.yawOffsetDeg ?: 0).toFloat(),
            )
        } else {
            RigNormalization.IDENTITY
        }

        assets[index] = asset
        isCustomLoaded[index] = loadedCustom
        animators[index] = CharacterAnimator(
            engine = engine,
            asset = asset,
            legStrideScale = def.strideSwingScale,
            normalization = norm,
            allowHumanoidFallback = loadedCustom,
        )
        return true
    }

    fun syncFromController(
        controller: NpcSimulationController,
        cameraX: Float,
        cameraZ: Float,
        frameTick: Int,
        lodProfile: LodProfile,
        forceAll: Boolean = false,
        dtSec: Float = 1f / 60f,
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
                dtSec = dtSec,
            )
        }
    }

    companion object {
        private const val DEFAULT_NPC_HEIGHT_M = 1.70f
    }
}
