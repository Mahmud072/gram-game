package com.example.engine.render

import com.example.domain.PetCatalog
import com.example.domain.PetCompanionController
import com.example.domain.PetSpecies
import com.example.engine.world.VillageTerrainMath
import com.google.android.filament.Engine
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset
import kotlin.math.PI

/**
 * Renders the adopted courtyard companion (`pet_dog.glb` or `pet_cat.glb`) with
 * articulated `head` pitch bobbing and `tail` Y-axis wagging driven by [PetCompanionController].
 */
class PetRenderer(
    private val engine: Engine,
    private val scene: Scene,
    loader: VillageAssetLoader,
) {
    private class PetVisual(
        val asset: FilamentAsset,
        val headEntity: Int,
        val headOx: Float,
        val headOy: Float,
        val headOz: Float,
        val tailEntity: Int,
        val tailOx: Float,
        val tailOy: Float,
        val tailOz: Float,
        var inScene: Boolean = false,
    )

    private val tm = engine.transformManager
    private val rm = engine.renderableManager
    private val matScratch = FloatArray(16)
    private val childScratch = FloatArray(16)

    private val dogVisual: PetVisual?
    private val catVisual: PetVisual?

    init {
        dogVisual = loadPet(loader, PetSpecies.DOG.assetPath)
        catVisual = loadPet(loader, PetSpecies.CAT.assetPath)
    }

    private fun loadPet(loader: VillageAssetLoader, path: String): PetVisual? {
        val asset = runCatching { loader.loadSingle(path, scene, addToScene = false) }.getOrNull() ?: return null
        var headEntity = 0
        var hox = 0f; var hoy = 0f; var hoz = 0f
        var tailEntity = 0
        var tox = 0f; var toy = 0f; var toz = 0f
        for (entity in asset.entities) {
            val ri = rm.getInstance(entity)
            if (ri != 0) {
                rm.setCastShadows(ri, false)
                rm.setReceiveShadows(ri, true)
            }
            val name = runCatching { asset.getName(entity) }.getOrNull().orEmpty()
            val ti = tm.getInstance(entity)
            if (ti != 0 && (name == "head" || name == "tail")) {
                tm.getTransform(ti, childScratch)
                if (name == "head") {
                    headEntity = entity
                    hox = childScratch[12]; hoy = childScratch[13]; hoz = childScratch[14]
                } else {
                    tailEntity = entity
                    tox = childScratch[12]; toy = childScratch[13]; toz = childScratch[14]
                }
            }
        }
        return PetVisual(asset, headEntity, hox, hoy, hoz, tailEntity, tox, toy, toz)
    }

    fun sync(controller: PetCompanionController) {
        val activeSpecies = PetSpecies.fromId(controller.activeType)
        updateVisibility(dogVisual, activeSpecies == PetSpecies.DOG)
        updateVisibility(catVisual, activeSpecies == PetSpecies.CAT)

        val visual = when (activeSpecies) {
            PetSpecies.DOG -> dogVisual
            PetSpecies.CAT -> catVisual
            null -> null
        } ?: return

        val rootTi = tm.getInstance(visual.asset.root)
        if (rootTi != 0) {
            val wy = VillageTerrainMath.terrainHeight(controller.x, controller.z)
            Matrix4Util.trsYaw(controller.x, wy, controller.z, controller.yawDegrees, 1f, matScratch)
            tm.setTransform(rootTi, matScratch)
        }
        if (visual.headEntity != 0) {
            val hti = tm.getInstance(visual.headEntity)
            if (hti != 0) {
                Matrix4Util.trsRotX(
                    tx = visual.headOx,
                    ty = visual.headOy,
                    tz = visual.headOz,
                    rotXRad = controller.headPitchRad(),
                    rotYRad = 0f,
                    rotZRad = 0f,
                    out = childScratch,
                )
                tm.setTransform(hti, childScratch)
            }
        }
        if (visual.tailEntity != 0) {
            val tti = tm.getInstance(visual.tailEntity)
            if (tti != 0) {
                Matrix4Util.trsRotX(
                    tx = visual.tailOx,
                    ty = visual.tailOy,
                    tz = visual.tailOz,
                    rotXRad = 0f,
                    rotYRad = controller.tailWagAngleRad(),
                    rotZRad = 0f,
                    out = childScratch,
                )
                tm.setTransform(tti, childScratch)
            }
        }
    }

    private fun updateVisibility(visual: PetVisual?, show: Boolean) {
        if (visual == null || visual.inScene == show) return
        visual.inScene = show
        runCatching {
            if (show) scene.addEntities(visual.asset.entities) else scene.removeEntities(visual.asset.entities)
        }
    }

    fun destroy() {
        updateVisibility(dogVisual, false)
        updateVisibility(catVisual, false)
    }

    companion object {
        const val DEFAULT_ROAM_HOME_X = PetCatalog.HOME_X
        const val DEFAULT_ROAM_HOME_Z = PetCatalog.HOME_Z
    }
}
