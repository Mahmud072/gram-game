package com.example.engine.render

import com.example.data.db.CropPlotEntity
import com.example.data.db.CropType
import com.example.domain.ReticleStatus
import com.example.domain.SubCellFarmingEngine
import com.example.domain.TargetedSubCell
import com.example.engine.atmosphere.WindField
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import com.google.android.filament.Engine
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance

/**
 * Renders the 8 interactive farmland plots using pre-allocated instanced Filament pools.
 * Uses a hybrid fast path: uniform full-bed plots render as 1 tilled bed + 1 full crop GLB
 * (minimal draw calls), while partially worked, ridged (আলুর কান্দি), or partially harvested
 * plots seamlessly display individual 3x2 sub-cell tilled pads, sculpted potato ridges, and
 * single-cell crop clusters with per-cell dry/wet/fertilized tints and a live targeting reticle.
 */
class FarmPlotRenderer(
    private val engine: Engine,
    private val scene: Scene,
    loader: VillageAssetLoader,
) {
    private val plotPositions = VillageLayout.cropPlotPositions
    private val slotCount = plotPositions.size
    private val cellsPerPlot = SubCellFarmingEngine.CELL_COUNT
    private val totalCells = slotCount * cellsPerPlot
    private val matScratch = FloatArray(16)
    private val swayScratch = FloatArray(2)

    private val showingDry = BooleanArray(slotCount) { true }
    private val showingTilled = BooleanArray(slotCount)
    private val activeCropKey = arrayOfNulls<Pair<CropType, Int>>(slotCount)
    private val lastSoilTintCode = IntArray(slotCount) { -1 }

    private val showingSubTilled = BooleanArray(totalCells)
    private val showingSubRidge = BooleanArray(totalCells)
    private val lastCellSoilTintCode = IntArray(totalCells) { -1 }
    private val activeCellCropKey = arrayOfNulls<Pair<CropType, Int>>(totalCells)
    private val activeCellCropRidged = BooleanArray(totalCells)

    private var lastPlots: List<CropPlotEntity> = emptyList()
    private var isRaining: Boolean = false
    private var highlightedSlot: Int = -1
    private var reticleVisible: Boolean = false
    private var reticlePlotId: Int = -1
    private var reticleCellIndex: Int = -1
    private var reticleStatus: ReticleStatus = ReticleStatus.HIDDEN

    private val dryBeds: List<FilamentInstance>
    private val tilledBeds: List<FilamentInstance>
    private val cropPools: Map<Pair<CropType, Int>, List<FilamentInstance>>
    private val subCellTilled: List<FilamentInstance>
    private val subCellRidge: List<FilamentInstance>
    private val cropCellPools: Map<Pair<CropType, Int>, List<FilamentInstance>>
    private val highlightAsset: FilamentAsset?
    private val reticleAsset: FilamentAsset?

    init {
        val tm = engine.transformManager
        val rm = engine.renderableManager

        fun configureShadows(inst: FilamentInstance, castShadows: Boolean, receiveShadows: Boolean) {
            for (entity in inst.entities) {
                val ri = rm.getInstance(entity)
                if (ri != 0) {
                    rm.setCastShadows(ri, castShadows)
                    rm.setReceiveShadows(ri, receiveShadows)
                }
            }
        }

        fun loadPlotPool(path: String, castShadows: Boolean, receiveShadows: Boolean, initiallyVisible: Boolean): List<FilamentInstance> {
            val loaded = runCatching {
                loader.loadInstanced(path, slotCount, scene, addToScene = initiallyVisible)
            }.getOrNull() ?: return emptyList()
            val instances = loaded.second
            for (i in instances.indices) {
                val inst = instances[i]
                val (x, z) = plotPositions[i]
                val y = VillageTerrainMath.terrainHeight(x, z) + BED_Y_OFFSET
                val ti = tm.getInstance(inst.root)
                if (ti != 0) {
                    tm.setTransform(ti, Matrix4Util.trsYaw(x, y, z, 0f, 1f, matScratch))
                }
                configureShadows(inst, castShadows, receiveShadows)
            }
            return instances
        }

        fun loadCellPool(path: String, castShadows: Boolean, receiveShadows: Boolean): List<FilamentInstance> {
            val loaded = runCatching {
                loader.loadInstanced(path, totalCells, scene, addToScene = false)
            }.getOrNull() ?: return emptyList()
            val instances = loaded.second
            for (i in instances.indices) {
                val slot = i / cellsPerPlot
                val cell = i % cellsPerPlot
                val (px, pz) = plotPositions[slot]
                val wx = SubCellFarmingEngine.cellWorldX(px, cell)
                val wz = SubCellFarmingEngine.cellWorldZ(pz, cell)
                val wy = VillageTerrainMath.terrainHeight(px, pz) + BED_Y_OFFSET
                val inst = instances[i]
                val ti = tm.getInstance(inst.root)
                if (ti != 0) {
                    tm.setTransform(ti, Matrix4Util.trsYaw(wx, wy, wz, 0f, 1f, matScratch))
                }
                configureShadows(inst, castShadows, receiveShadows)
            }
            return instances
        }

        dryBeds = loadPlotPool("models/farming/crop_plot_dry.glb", castShadows = false, receiveShadows = true, initiallyVisible = true)
        tilledBeds = loadPlotPool("models/farming/crop_plot_tilled.glb", castShadows = false, receiveShadows = true, initiallyVisible = false)

        val pools = HashMap<Pair<CropType, Int>, List<FilamentInstance>>(12)
        val cellPools = HashMap<Pair<CropType, Int>, List<FilamentInstance>>(12)
        for (crop in CropType.entries) {
            val slug = slugFor(crop)
            for (stage in 0..3) {
                pools[crop to stage] = loadPlotPool(
                    path = "models/farming/crop_${slug}_s$stage.glb",
                    castShadows = stage >= 1,
                    receiveShadows = true,
                    initiallyVisible = false,
                )
                cellPools[crop to stage] = loadCellPool(
                    path = "models/farming/crop_cell_${slug}_s$stage.glb",
                    castShadows = false,
                    receiveShadows = true,
                )
            }
        }
        cropPools = pools
        cropCellPools = cellPools

        subCellTilled = loadCellPool("models/farming/subcell_tilled.glb", castShadows = false, receiveShadows = true)
        subCellRidge = loadCellPool("models/farming/subcell_ridge.glb", castShadows = false, receiveShadows = true)

        highlightAsset = runCatching {
            loader.loadSingle("models/farming/crop_plot_highlight.glb", scene, addToScene = false)
        }.getOrNull()?.also { asset -> disableAssetShadows(asset) }

        reticleAsset = runCatching {
            loader.loadSingle("models/farming/subcell_reticle.glb", scene, addToScene = false)
        }.getOrNull()?.also { asset -> disableAssetShadows(asset) }
    }

    private fun disableAssetShadows(asset: FilamentAsset) {
        val rm = engine.renderableManager
        for (entity in asset.renderableEntities) {
            val ri = rm.getInstance(entity)
            if (ri != 0) {
                rm.setCastShadows(ri, false)
                rm.setReceiveShadows(ri, false)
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
        val fullMask = SubCellFarmingEngine.FULL_MASK
        val tm = engine.transformManager
        for (plot in plots) {
            val slot = plot.plotId - 1
            if (slot !in 0 until slotCount) continue

            val tilledMask = SubCellFarmingEngine.effectiveTilledMask(plot)
            val ridgedMask = SubCellFarmingEngine.effectiveRidgedMask(plot)
            val plantedMask = SubCellFarmingEngine.effectivePlantedMask(plot)
            val wateredMask = if (isRaining) tilledMask or plantedMask else SubCellFarmingEngine.effectiveWateredMask(plot)
            val fertilizedMask = SubCellFarmingEngine.effectiveFertilizedMask(plot)

            val uniformFullTilled = tilledMask == fullMask &&
                ridgedMask == 0 &&
                (wateredMask == 0 || wateredMask == fullMask) &&
                (fertilizedMask == 0 || fertilizedMask == fullMask)

            val wantDry = !uniformFullTilled
            if (wantDry != showingDry[slot]) {
                showingDry[slot] = wantDry
                dryBeds.getOrNull(slot)?.let {
                    if (wantDry) scene.addEntities(it.entities) else scene.removeEntities(it.entities)
                }
            }
            if (uniformFullTilled != showingTilled[slot]) {
                showingTilled[slot] = uniformFullTilled
                tilledBeds.getOrNull(slot)?.let {
                    if (uniformFullTilled) {
                        scene.addEntities(it.entities)
                        lastSoilTintCode[slot] = -1
                    } else {
                        scene.removeEntities(it.entities)
                    }
                }
            }

            if (uniformFullTilled) {
                val wet = wateredMask == fullMask || isRaining
                val fert = fertilizedMask == fullMask
                val code = (if (wet) 2 else 0) or (if (fert) 1 else 0)
                if (code != lastSoilTintCode[slot]) {
                    lastSoilTintCode[slot] = code
                    tilledBeds.getOrNull(slot)?.let { applySoilTint(it, wet, fert) }
                }
                hideAllSubCells(slot)
            } else {
                for (cell in 0 until cellsPerPlot) {
                    val idx = slot * cellsPerPlot + cell
                    val bit = 1 shl cell
                    val wantRidge = (ridgedMask and bit) != 0
                    val wantSubTilled = !wantRidge && (tilledMask and bit) != 0
                    if (wantRidge != showingSubRidge[idx]) {
                        showingSubRidge[idx] = wantRidge
                        subCellRidge.getOrNull(idx)?.let {
                            if (wantRidge) scene.addEntities(it.entities) else scene.removeEntities(it.entities)
                        }
                        if (wantRidge) lastCellSoilTintCode[idx] = -1
                    }
                    if (wantSubTilled != showingSubTilled[idx]) {
                        showingSubTilled[idx] = wantSubTilled
                        subCellTilled.getOrNull(idx)?.let {
                            if (wantSubTilled) scene.addEntities(it.entities) else scene.removeEntities(it.entities)
                        }
                        if (wantSubTilled) lastCellSoilTintCode[idx] = -1
                    }
                    if (wantRidge || wantSubTilled) {
                        val wet = (wateredMask and bit) != 0 || isRaining
                        val fert = (fertilizedMask and bit) != 0
                        val code = (if (wet) 2 else 0) or (if (fert) 1 else 0)
                        if (code != lastCellSoilTintCode[idx]) {
                            lastCellSoilTintCode[idx] = code
                            val inst = if (wantRidge) subCellRidge.getOrNull(idx) else subCellTilled.getOrNull(idx)
                            if (inst != null) applySoilTint(inst, wet, fert)
                        }
                    }
                }
            }

            // Hybrid crop rendering: 1 full-bed mesh when all 6 cells planted & flat; 3x2 cell meshes otherwise
            val crop = plot.cropType
            val stage = plot.growthStage.coerceIn(0, 3)
            val useFullCropMesh = crop != null && plantedMask == fullMask && ridgedMask == 0
            val desiredFullKey = if (useFullCropMesh) crop to stage else null
            val currentFullKey = activeCropKey[slot]
            if (desiredFullKey != currentFullKey) {
                if (currentFullKey != null) {
                    cropPools[currentFullKey]?.getOrNull(slot)?.let { scene.removeEntities(it.entities) }
                }
                if (desiredFullKey != null) {
                    cropPools[desiredFullKey]?.getOrNull(slot)?.let { scene.addEntities(it.entities) }
                }
                activeCropKey[slot] = desiredFullKey
            }

            val (px, pz) = plotPositions[slot]
            val basePlotY = VillageTerrainMath.terrainHeight(px, pz) + BED_Y_OFFSET
            for (cell in 0 until cellsPerPlot) {
                val idx = slot * cellsPerPlot + cell
                val bit = 1 shl cell
                val wantCellCrop = !useFullCropMesh && crop != null && (plantedMask and bit) != 0
                val desiredCellKey = if (wantCellCrop) crop to stage else null
                val currentCellKey = activeCellCropKey[idx]
                val isRidged = (ridgedMask and bit) != 0
                if (desiredCellKey != currentCellKey) {
                    if (currentCellKey != null) {
                        cropCellPools[currentCellKey]?.getOrNull(idx)?.let { scene.removeEntities(it.entities) }
                    }
                    if (desiredCellKey != null) {
                        val inst = cropCellPools[desiredCellKey]?.getOrNull(idx)
                        if (inst != null) {
                            positionCellCrop(tm, inst, px, basePlotY, pz, cell, isRidged)
                            scene.addEntities(inst.entities)
                        }
                    }
                    activeCellCropKey[idx] = desiredCellKey
                    activeCellCropRidged[idx] = isRidged
                } else if (desiredCellKey != null && activeCellCropRidged[idx] != isRidged) {
                    cropCellPools[desiredCellKey]?.getOrNull(idx)?.let { inst ->
                        positionCellCrop(tm, inst, px, basePlotY, pz, cell, isRidged)
                    }
                    activeCellCropRidged[idx] = isRidged
                }
            }
        }
    }

    private fun hideAllSubCells(slot: Int) {
        for (cell in 0 until cellsPerPlot) {
            val idx = slot * cellsPerPlot + cell
            if (showingSubTilled[idx]) {
                showingSubTilled[idx] = false
                subCellTilled.getOrNull(idx)?.let { scene.removeEntities(it.entities) }
            }
            if (showingSubRidge[idx]) {
                showingSubRidge[idx] = false
                subCellRidge.getOrNull(idx)?.let { scene.removeEntities(it.entities) }
            }
        }
    }

    private fun positionCellCrop(
        tm: com.google.android.filament.TransformManager,
        inst: FilamentInstance,
        plotX: Float,
        basePlotY: Float,
        plotZ: Float,
        cell: Int,
        isRidged: Boolean,
    ) {
        val wx = SubCellFarmingEngine.cellWorldX(plotX, cell)
        val wz = SubCellFarmingEngine.cellWorldZ(plotZ, cell)
        val wy = basePlotY + if (isRidged) RIDGE_CROP_LIFT else 0f
        val ti = tm.getInstance(inst.root)
        if (ti != 0) {
            tm.setTransform(ti, Matrix4Util.trsYaw(wx, wy, wz, 0f, 1f, matScratch))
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

    fun setSubCellReticle(target: TargetedSubCell?, status: ReticleStatus) {
        val asset = reticleAsset ?: return
        if (target == null || status == ReticleStatus.HIDDEN || target.plotId !in 1..slotCount) {
            if (reticleVisible) {
                scene.removeEntities(asset.entities)
                reticleVisible = false
            }
            reticlePlotId = -1
            reticleCellIndex = -1
            reticleStatus = ReticleStatus.HIDDEN
            return
        }
        val slot = target.plotId - 1
        val cell = target.cellIndex.coerceIn(0, cellsPerPlot - 1)
        val idx = slot * cellsPerPlot + cell
        if (reticlePlotId != target.plotId || reticleCellIndex != cell || !reticleVisible) {
            val (px, pz) = plotPositions[slot]
            val wx = SubCellFarmingEngine.cellWorldX(px, cell)
            val wz = SubCellFarmingEngine.cellWorldZ(pz, cell)
            val lift = if (showingSubRidge[idx]) RIDGE_CROP_LIFT else 0f
            val wy = VillageTerrainMath.terrainHeight(px, pz) + BED_Y_OFFSET + lift
            val ti = engine.transformManager.getInstance(asset.root)
            if (ti != 0) {
                engine.transformManager.setTransform(ti, Matrix4Util.trsYaw(wx, wy, wz, 0f, 1f, matScratch))
            }
            if (!reticleVisible) {
                scene.addEntities(asset.entities)
                reticleVisible = true
            }
            reticlePlotId = target.plotId
            reticleCellIndex = cell
        }
        if (reticleStatus != status) {
            reticleStatus = status
            val (r, g, b, a) = when (status) {
                ReticleStatus.VALID -> floatArrayOf(0.26f, 0.88f, 0.44f, 0.90f)
                ReticleStatus.HARVEST -> floatArrayOf(0.96f, 0.78f, 0.22f, 0.94f)
                ReticleStatus.MUTED -> floatArrayOf(0.74f, 0.72f, 0.66f, 0.36f)
                ReticleStatus.HIDDEN -> floatArrayOf(0f, 0f, 0f, 0f)
            }
            asset.instance?.materialInstances?.forEach { mi ->
                runCatching { mi.setParameter("baseColorFactor", r, g, b, a) }
            }
        }
    }

    private fun applySoilTint(inst: FilamentInstance, wet: Boolean, fertilized: Boolean) {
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
        private const val RIDGE_CROP_LIFT = 0.068f

        private fun slugFor(crop: CropType): String = when (crop) {
            CropType.RICE -> "rice"
            CropType.POTATO -> "potato"
            CropType.TOMATO -> "tomato"
        }
    }
}
