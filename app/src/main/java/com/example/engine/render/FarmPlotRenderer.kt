package com.example.engine.render

import com.example.data.db.CropPlotEntity
import com.example.data.db.CropType
import com.example.engine.atmosphere.WindField
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import com.google.android.filament.Engine
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance

/**
 * Renders the 8 interactive farmland plots using pre-allocated instanced Filament pools.
 * Avoids runtime GLB loading/stutter, toggles visibility only on state deltas, and controls
 * each individual plot's tilled-soil roughness and tint independently for dry/wet/fertilized clarity.
 */
class FarmPlotRenderer(
    private val engine: Engine,
    private val scene: Scene,
    loader: VillageAssetLoader,
) {
    private val plotPositions = VillageLayout.cropPlotPositions
    private val slotCount = plotPositions.size
    private val matScratch = FloatArray(16)
    private val swayScratch = FloatArray(2)

    private val dryBeds: List<FilamentInstance>
    private val tilledBeds: List<FilamentInstance>
    private val cropPools: Map<Pair<CropType, Int>, List<FilamentInstance>>
    private val highlightAsset: FilamentAsset?

    private val showingTilled = BooleanArray(slotCount)
    private val activeCropKey = arrayOfNulls<Pair<CropType, Int>>(slotCount)
    private val lastSoilTintCode = IntArray(slotCount) { -1 }

    private var lastPlots: List<CropPlotEntity> = emptyList()
    private var isRaining: Boolean = false
    private var highlightedSlot: Int = -1

    init {
        val tm = engine.transformManager
        val rm = engine.renderableManager

        fun loadPool(path: String, castShadows: Boolean, receiveShadows: Boolean, initiallyVisible: Boolean): List<FilamentInstance> {
            val loaded = loader.loadInstanced(path, slotCount, scene, addToScene = initiallyVisible) ?: return emptyList()
            val instances = loaded.second
            for (i in instances.indices) {
                val inst = instances[i]
                val (x, z) = plotPositions[i]
                val y = VillageTerrainMath.terrainHeight(x, z) + BED_Y_OFFSET
                val ti = tm.getInstance(inst.root)
                if (ti != 0) {
                    tm.setTransform(ti, Matrix4Util.trsYaw(x, y, z, 0f, 1f, matScratch))
                }
                for (entity in inst.entities) {
                    val ri = rm.getInstance(entity)
                    if (ri != 0) {
                        rm.setCastShadows(ri, castShadows)
                        rm.setReceiveShadows(ri, receiveShadows)
                    }
                }
            }
            return instances
        }

        // Start with all 8 dry fallow beds visible; tilled beds & crop stages hidden until needed
        dryBeds = loadPool("models/farming/crop_plot_dry.glb", castShadows = false, receiveShadows = true, initiallyVisible = true)
        tilledBeds = loadPool("models/farming/crop_plot_tilled.glb", castShadows = false, receiveShadows = true, initiallyVisible = false)

        val pools = HashMap<Pair<CropType, Int>, List<FilamentInstance>>(12)
        for (crop in CropType.entries) {
            val slug = when (crop) {
                CropType.RICE -> "rice"
                CropType.POTATO -> "potato"
                CropType.TOMATO -> "tomato"
            }
            for (stage in 0..3) {
                pools[crop to stage] = loadPool(
                    path = "models/farming/crop_${slug}_s$stage.glb",
                    castShadows = stage >= 1,
                    receiveShadows = true,
                    initiallyVisible = false,
                )
            }
        }
        cropPools = pools

        highlightAsset = loader.loadSingle("models/farming/crop_plot_highlight.glb", scene, addToScene = false)?.also { asset ->
            for (entity in asset.renderableEntities) {
                val ri = rm.getInstance(entity)
                if (ri != 0) {
                    rm.setCastShadows(ri, false)
                    rm.setReceiveShadows(ri, false)
                }
            }
        }
    }

    fun setRaining(raining: Boolean) {
        if (isRaining == raining) return
        isRaining = raining
        if (lastPlots.isNotEmpty()) {
            syncPlots(lastPlots)
        }
    }

    fun syncPlots(plots: List<CropPlotEntity>) {
        lastPlots = plots
        for (plot in plots) {
            val slot = plot.plotId - 1
            if (slot !in 0 until slotCount) continue

            val wantTilled = plot.soilPrepared || plot.cropType != null
            if (wantTilled != showingTilled[slot]) {
                showingTilled[slot] = wantTilled
                if (wantTilled) {
                    dryBeds.getOrNull(slot)?.let { scene.removeEntities(it.entities) }
                    tilledBeds.getOrNull(slot)?.let { scene.addEntities(it.entities) }
                    lastSoilTintCode[slot] = -1 // force material sync on newly visible bed
                } else {
                    tilledBeds.getOrNull(slot)?.let { scene.removeEntities(it.entities) }
                    dryBeds.getOrNull(slot)?.let { scene.addEntities(it.entities) }
                }
            }

            if (wantTilled) {
                val wet = plot.isWatered || isRaining
                val fert = plot.isFertilized
                val code = (if (wet) 2 else 0) or (if (fert) 1 else 0)
                if (code != lastSoilTintCode[slot]) {
                    lastSoilTintCode[slot] = code
                    applyTilledSoilAppearance(slot, wet, fert)
                }
            }

            val desiredCropKey = plot.cropType?.let { it to plot.growthStage.coerceIn(0, 3) }
            val currentCropKey = activeCropKey[slot]
            if (desiredCropKey != currentCropKey) {
                if (currentCropKey != null) {
                    cropPools[currentCropKey]?.getOrNull(slot)?.let { scene.removeEntities(it.entities) }
                }
                if (desiredCropKey != null) {
                    cropPools[desiredCropKey]?.getOrNull(slot)?.let { scene.addEntities(it.entities) }
                }
                activeCropKey[slot] = desiredCropKey
            }
        }
    }

    fun stepWind(timeSec: Float, windMultiplier: Float, camX: Float, camZ: Float, lodProfile: LodProfile) {
        val tm = engine.transformManager
        val maxDistSq = lodProfile.windSwayDist * lodProfile.windSwayDist
        for (slot in 0 until slotCount) {
            val key = activeCropKey[slot] ?: continue
            val stage = key.second
            if (stage < 1) continue
            val inst = cropPools[key]?.getOrNull(slot) ?: continue
            val (x, z) = plotPositions[slot]
            val dx = x - camX
            val dz = z - camZ
            if (dx * dx + dz * dz > maxDistSq) continue
            val amp = when (stage) {
                1 -> 0.024f
                2 -> 0.036f
                else -> 0.044f
            }
            WindField.writeSway(timeSec, x, z, windMultiplier, amp, swayScratch)
            val y = VillageTerrainMath.terrainHeight(x, z) + BED_Y_OFFSET
            val ti = tm.getInstance(inst.root)
            if (ti != 0) {
                tm.setTransform(
                    ti,
                    Matrix4Util.trsRotX(
                        tx = x,
                        ty = y,
                        tz = z,
                        rotXRad = swayScratch[0],
                        rotYRad = 0f,
                        rotZRad = swayScratch[1],
                        out = matScratch,
                        scale = 1f,
                    ),
                )
            }
        }
    }

    fun setHighlightedPlot(plotId: Int?) {
        val asset = highlightAsset ?: return
        val nextSlot = if (plotId != null && plotId in 1..slotCount) plotId - 1 else -1
        if (nextSlot == highlightedSlot) return
        if (nextSlot == -1) {
            if (highlightedSlot != -1) {
                scene.removeEntities(asset.entities)
            }
        } else {
            val (x, z) = plotPositions[nextSlot]
            val y = VillageTerrainMath.terrainHeight(x, z) + BED_Y_OFFSET
            val ti = engine.transformManager.getInstance(asset.root)
            if (ti != 0) {
                engine.transformManager.setTransform(ti, Matrix4Util.trsYaw(x, y, z, 0f, 1f, matScratch))
            }
            if (highlightedSlot == -1) {
                scene.addEntities(asset.entities)
            }
        }
        highlightedSlot = nextSlot
    }

    private fun applyTilledSoilAppearance(slot: Int, wet: Boolean, fertilized: Boolean) {
        val inst = tilledBeds.getOrNull(slot) ?: return
        val roughness = when {
            wet && fertilized -> 0.22f
            wet -> 0.24f
            fertilized -> 0.90f
            else -> 0.92f
        }
        val r: Float
        val g: Float
        val b: Float
        when {
            wet && fertilized -> {
                r = 0.40f; g = 0.35f; b = 0.30f
            }
            wet -> {
                r = 0.48f; g = 0.42f; b = 0.36f
            }
            fertilized -> {
                r = 0.72f; g = 0.64f; b = 0.54f
            }
            else -> {
                r = 0.86f; g = 0.78f; b = 0.68f
            }
        }
        for (mi in inst.materialInstances) {
            val name = mi.name.orEmpty()
            if (name.contains("plot_soil_tilled", ignoreCase = true)) {
                runCatching {
                    mi.setParameter("roughnessFactor", roughness)
                    mi.setParameter("baseColorFactor", r, g, b, 1.0f)
                }
            }
        }
    }

    companion object {
        private const val BED_Y_OFFSET = 0.02f
    }
}
