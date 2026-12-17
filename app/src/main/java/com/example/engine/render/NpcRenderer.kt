package com.example.engine.render

import android.util.Log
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
 * [CustomCharacterRepository], with automatic fallback to the bundled starter (and static-root
 * positioning if animation setup fails) so a single model never blocks village loading.
 */
class NpcRenderer(
    private val engine: Engine,
    private val scene: Scene,
    private val loader: VillageAssetLoader,
    private val npcs: List<NpcDefinition> = NpcCatalog.allNpcs,
    private val customRepo: CustomCharacterRepository? = null,
    private val allowCustomModels: () -> Boolean = { true },
    private val onCustomLoadFailed: ((String) -> Unit)? = null,
    private val onAnimatorFallback: ((String, Throwable) -> Unit)? = null,
) {
    private val fallbackMatScratch = FloatArray(16)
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
        runCatching {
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
        }.onFailure { t ->
            Log.w(TAG, "Failed to update NPC alignment for $npcId", t)
        }
    }

    private fun loadSlot(index: Int): Boolean {
        val def = npcs[index]
        val customFile = if (allowCustomModels()) customRepo?.fileForSlot(def.id) else null
        if (customFile != null) {
            val customAsset = loader.loadSingleFromFile(customFile, scene)
            if (customAsset != null) {
                val bound = runCatching { bindNpcAsset(def, customAsset, loadedCustom = true) }
                if (bound.isSuccess) {
                    assets[index] = customAsset
                    isCustomLoaded[index] = true
                    animators[index] = bound.getOrNull()
                    return true
                } else {
                    Log.e(TAG, "Custom NPC rig setup failed for ${def.id}; falling back to starter", bound.exceptionOrNull())
                    loader.unloadAsset(customAsset, scene)
                    onCustomLoadFailed?.invoke(def.id)
                }
            } else {
                onCustomLoadFailed?.invoke(def.id)
            }
        }

        val starterAsset = runCatching { loader.loadSingle(def.modelPath, scene) }
            .onFailure { t -> Log.e(TAG, "Failed to load bundled NPC ${def.modelPath}", t) }
            .getOrNull()
            ?: return false

        configureShadows(starterAsset)
        val starterAnimator = runCatching { bindNpcAsset(def, starterAsset, loadedCustom = false) }
            .onFailure { t ->
                Log.e(TAG, "Starter NPC animator failed for ${def.id}; using static fallback", t)
                onAnimatorFallback?.invoke(def.id, t)
            }
            .getOrNull()

        assets[index] = starterAsset
        isCustomLoaded[index] = false
        animators[index] = starterAnimator
        return true
    }

    private fun configureShadows(asset: FilamentAsset) {
        val rm = engine.renderableManager
        for (entity in asset.renderableEntities) {
            val ri = rm.getInstance(entity)
            if (ri != 0) {
                rm.setCastShadows(ri, true)
                rm.setReceiveShadows(ri, true)
            }
        }
    }

    private fun bindNpcAsset(def: NpcDefinition, asset: FilamentAsset, loadedCustom: Boolean): CharacterAnimator {
        configureShadows(asset)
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
        return CharacterAnimator(
            engine = engine,
            asset = asset,
            legStrideScale = def.strideSwingScale,
            normalization = norm,
            allowHumanoidFallback = loadedCustom,
        )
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
        val tm = engine.transformManager
        for (i in 0 until count) {
            val px = controller.posX[i]
            val py = controller.posY[i]
            val pz = controller.posZ[i]
            val yaw = controller.yawDeg[i]
            if (!forceAll) {
                val dx = px - cameraX
                val dz = pz - cameraZ
                val distSq = dx * dx + dz * dz
                if (VillageLodPolicy.shouldSkipAnimationFrame(distSq, frameTick + i, lodProfile)) {
                    continue
                }
            }
            val anim = animators[i]
            if (anim != null) {
                val ok = runCatching {
                    anim.updatePose(
                        posX = px,
                        posY = py,
                        posZ = pz,
                        yawDegrees = yaw,
                        stridePhase = controller.stridePhase[i],
                        speedRatio = controller.speedRatio[i],
                        isGrounded = true,
                        interactProgress = 0f,
                        idleTime = controller.idleTime[i],
                        dtSec = dtSec,
                    )
                }
                if (ok.isFailure) {
                    val err = ok.exceptionOrNull()
                    if (err != null) {
                        Log.e(TAG, "NPC animator update failed for ${npcs[i].id}; switching to static fallback", err)
                        onAnimatorFallback?.invoke(npcs[i].id, err)
                    }
                    animators[i] = null
                    assets[i]?.let { asset ->
                        val rootInst = tm.getInstance(asset.root)
                        if (rootInst != 0) {
                            tm.setTransform(rootInst, Matrix4Util.trsYaw(px, py, pz, yaw, 1f, fallbackMatScratch))
                        }
                    }
                }
            } else {
                val asset = assets[i] ?: continue
                val rootInst = tm.getInstance(asset.root)
                if (rootInst != 0) {
                    tm.setTransform(rootInst, Matrix4Util.trsYaw(px, py, pz, yaw, 1f, fallbackMatScratch))
                }
            }
        }
    }

    companion object {
        private const val TAG = "NpcRenderer"
        private const val DEFAULT_NPC_HEIGHT_M = 1.70f
    }
}
