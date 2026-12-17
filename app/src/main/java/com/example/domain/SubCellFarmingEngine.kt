package com.example.domain

import com.example.data.db.CropPlotEntity
import com.example.data.db.CropType
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class SubCellAction {
    TILL,
    RIDGE,
    PLANT,
    WATER,
    FERTILIZE,
    HARVEST,
}

data class ResolvedToolAction(
    val action: SubCellAction?,
    val cropType: CropType? = null,
    val reticleStatus: ReticleStatus = ReticleStatus.MUTED,
    val completedCount: Int = 0,
)

/**
 * Pure deterministic 3x2 (6 sub-cell) farmland grid geometry and tool-resolution rules.
 * Each of the 8 alluvial beds has inner surface 3.6m (X) x 2.4m (Z):
 *   - 3 rows along Z: -0.74m, 0.00m, +0.74m
 *   - 2 halves along X: -0.86m, +0.86m
 * Cell index = row * 2 + col (0..5), packed into 6-bit integer masks (FULL_MASK = 63).
 */
object SubCellFarmingEngine {
    const val ROW_COUNT = 3
    const val COL_COUNT = 2
    const val CELL_COUNT = ROW_COUNT * COL_COUNT
    const val FULL_MASK = (1 shl CELL_COUNT) - 1 // 63

    const val PLOT_INNER_HALF_X = 1.80f
    const val PLOT_INNER_HALF_Z = 1.20f
    const val CELL_WIDTH_X = 1.66f
    const val CELL_DEPTH_Z = 0.68f
    const val LOOK_AHEAD_METERS = 0.68f
    const val EDGE_REACH_MARGIN = 0.62f

    private val COL_OFFSETS_X = floatArrayOf(-0.86f, 0.86f)
    private val ROW_OFFSETS_Z = floatArrayOf(-0.74f, 0.00f, 0.74f)

    fun bitOf(cellIndex: Int): Int =
        if (cellIndex in 0 until CELL_COUNT) 1 shl cellIndex else 0

    fun isSet(mask: Int, cellIndex: Int): Boolean =
        (mask and bitOf(cellIndex)) != 0

    fun countBits(mask: Int): Int = (mask and FULL_MASK).countOneBits()

    fun localOffsetX(cellIndex: Int): Float =
        COL_OFFSETS_X[(cellIndex and 1).coerceIn(0, COL_COUNT - 1)]

    fun localOffsetZ(cellIndex: Int): Float =
        ROW_OFFSETS_Z[(cellIndex / COL_COUNT).coerceIn(0, ROW_COUNT - 1)]

    fun cellWorldX(plotCenterX: Float, cellIndex: Int): Float =
        plotCenterX + localOffsetX(cellIndex)

    fun cellWorldZ(plotCenterZ: Float, cellIndex: Int): Float =
        plotCenterZ + localOffsetZ(cellIndex)

    /**
     * Backward-compatible effective masks for legacy or test-constructed entities where boolean
     * flags were populated directly without explicitly setting the 6-bit mask fields.
     */
    fun effectiveTilledMask(plot: CropPlotEntity): Int =
        if ((plot.soilPrepared || plot.cropType != null) && plot.tilledMask == 0) FULL_MASK
        else plot.tilledMask and FULL_MASK

    fun effectivePlantedMask(plot: CropPlotEntity): Int =
        if (plot.cropType != null && plot.plantedMask == 0) FULL_MASK
        else plot.plantedMask and FULL_MASK

    fun effectiveWateredMask(plot: CropPlotEntity): Int =
        if (plot.isWatered && plot.wateredMask == 0) FULL_MASK
        else plot.wateredMask and FULL_MASK

    fun effectiveFertilizedMask(plot: CropPlotEntity): Int =
        if (plot.isFertilized && plot.fertilizedMask == 0) FULL_MASK
        else plot.fertilizedMask and FULL_MASK

    fun effectiveRidgedMask(plot: CropPlotEntity): Int = plot.ridgedMask and FULL_MASK

    /**
     * Distributes total plot harvest yield deterministically across remaining planted cells
     * (1..6) so summing over all harvested cells equals totalYield exactly, and the final cell
     * always releases at least 1 unit whenever totalYield >= 1.
     */
    fun harvestYieldDelta(totalYield: Int, remainingPlantedBefore: Int): Int {
        if (totalYield <= 0 || remainingPlantedBefore <= 0) return 0
        val rem = remainingPlantedBefore.coerceIn(1, CELL_COUNT)
        val before = (rem * totalYield + (CELL_COUNT - 1)) / CELL_COUNT
        val after = ((rem - 1) * totalYield + (CELL_COUNT - 1)) / CELL_COUNT
        return (before - after).coerceAtLeast(0)
    }

    /**
     * Finds the sub-cell immediately in front of the player (or under their feet / within reach
     * of a bed edge) across all 8 canonical farmland plots.
     */
    fun findTargetCell(
        playerX: Float,
        playerZ: Float,
        yawDegrees: Float,
        plots: List<Pair<Float, Float>> = VillageLayout.cropPlotPositions,
    ): TargetedSubCell? {
        if (!playerX.isFinite() || !playerZ.isFinite() || !yawDegrees.isFinite()) return null
        val yawRad = yawDegrees.toDouble() * (PI / 180.0)
        val probeX = playerX + sin(yawRad).toFloat() * LOOK_AHEAD_METERS
        val probeZ = playerZ + cos(yawRad).toFloat() * LOOK_AHEAD_METERS

        // 1. Prefer exact inner bed hit at the look-ahead probe point
        matchPlot(probeX, probeZ, 0.08f, plots)?.let { return it }
        // 2. Fallback to player's standing position inside a bed
        matchPlot(playerX, playerZ, 0.08f, plots)?.let { return it }
        // 3. Allow working an edge row while standing on the bund/lane right beside a bed
        var best: TargetedSubCell? = null
        var bestDist = Float.MAX_VALUE
        for (i in plots.indices) {
            val (px, pz) = plots[i]
            val dx = abs(probeX - px)
            val dz = abs(probeZ - pz)
            if (dx <= PLOT_INNER_HALF_X + EDGE_REACH_MARGIN && dz <= PLOT_INNER_HALF_Z + EDGE_REACH_MARGIN) {
                val cell = nearestCellIndex(probeX - px, probeZ - pz)
                val wx = px + localOffsetX(cell)
                val wz = pz + localOffsetZ(cell)
                val d = hypot(probeX - wx, probeZ - wz)
                if (d < bestDist) {
                    bestDist = d
                    best = TargetedSubCell(
                        plotId = i + 1,
                        cellIndex = cell,
                        worldX = wx,
                        worldY = VillageTerrainMath.terrainHeight(wx, wz) + 0.11f,
                        worldZ = wz,
                    )
                }
            }
        }
        return best
    }

    private fun matchPlot(
        x: Float,
        z: Float,
        margin: Float,
        plots: List<Pair<Float, Float>>,
    ): TargetedSubCell? {
        for (i in plots.indices) {
            val (px, pz) = plots[i]
            if (abs(x - px) <= PLOT_INNER_HALF_X + margin && abs(z - pz) <= PLOT_INNER_HALF_Z + margin) {
                val cell = nearestCellIndex(x - px, z - pz)
                val wx = px + localOffsetX(cell)
                val wz = pz + localOffsetZ(cell)
                return TargetedSubCell(
                    plotId = i + 1,
                    cellIndex = cell,
                    worldX = wx,
                    worldY = VillageTerrainMath.terrainHeight(wx, wz) + 0.11f,
                    worldZ = wz,
                )
            }
        }
        return null
    }

    fun nearestCellIndex(localX: Float, localZ: Float): Int {
        val col = if (localX < 0f) 0 else 1
        val row = when {
            localZ < -0.37f -> 0
            localZ > 0.37f -> 2
            else -> 1
        }
        return row * COL_COUNT + col
    }

    fun isHoeTool(toolId: String): Boolean =
        toolId == ItemIds.TOOL_HOE || toolId == ItemIds.TOOL_STEEL_HOE

    fun isWateringTool(toolId: String): Boolean =
        toolId == ItemIds.TOOL_WATERING_CAN || toolId == ItemIds.TOOL_LARGE_WATERING_CAN

    fun isSeedTool(toolId: String): Boolean =
        toolId == ItemIds.SEED_RICE || toolId == ItemIds.SEED_POTATO || toolId == ItemIds.SEED_TOMATO

    fun canRidgeCell(plot: CropPlotEntity, cellIndex: Int): Boolean {
        if (cellIndex !in 0 until CELL_COUNT || plot.isReadyToHarvest) return false
        val tilled = effectiveTilledMask(plot)
        val ridged = effectiveRidgedMask(plot)
        return isSet(tilled, cellIndex) && !isSet(ridged, cellIndex)
    }

    /**
     * Resolves what action (if any) the currently held tool performs on the targeted sub-cell,
     * along with the live ground reticle highlight color.
     */
    fun resolveToolAction(
        toolId: String,
        selectedSeed: CropType,
        plot: CropPlotEntity,
        cellIndex: Int,
        ridgeMode: Boolean = false,
        hasSeedInBag: Boolean = true,
        hasFertilizerInBag: Boolean = true,
    ): ResolvedToolAction {
        if (cellIndex !in 0 until CELL_COUNT) return ResolvedToolAction(null)
        val tilled = effectiveTilledMask(plot)
        val ridged = effectiveRidgedMask(plot)
        val planted = effectivePlantedMask(plot)
        val watered = effectiveWateredMask(plot)
        val fertilized = effectiveFertilizedMask(plot)

        if (isHoeTool(toolId)) {
            if (ridgeMode) {
                return if (canRidgeCell(plot, cellIndex)) {
                    ResolvedToolAction(SubCellAction.RIDGE, null, ReticleStatus.VALID, countBits(ridged))
                } else {
                    ResolvedToolAction(null, null, ReticleStatus.MUTED, countBits(ridged))
                }
            }
            return when {
                !plot.isReadyToHarvest && !isSet(tilled, cellIndex) && !isSet(planted, cellIndex) ->
                    ResolvedToolAction(SubCellAction.TILL, null, ReticleStatus.VALID, countBits(tilled))
                canRidgeCell(plot, cellIndex) ->
                    ResolvedToolAction(SubCellAction.RIDGE, null, ReticleStatus.VALID, countBits(ridged))
                else ->
                    ResolvedToolAction(null, null, ReticleStatus.MUTED, countBits(tilled))
            }
        }

        if (isSeedTool(toolId)) {
            val crop = when (toolId) {
                ItemIds.SEED_POTATO -> CropType.POTATO
                ItemIds.SEED_TOMATO -> CropType.TOMATO
                else -> selectedSeed
            }
            val sameOrEmpty = plot.cropType == null || (plot.cropType == crop && plot.growthStage == 0)
            val needsPacket = plot.cropType == null
            val valid = !plot.isReadyToHarvest &&
                isSet(tilled, cellIndex) &&
                !isSet(planted, cellIndex) &&
                sameOrEmpty &&
                (!needsPacket || hasSeedInBag)
            return if (valid) {
                ResolvedToolAction(SubCellAction.PLANT, crop, ReticleStatus.VALID, countBits(planted))
            } else {
                ResolvedToolAction(null, crop, ReticleStatus.MUTED, countBits(planted))
            }
        }

        if (isWateringTool(toolId)) {
            val valid = !plot.isReadyToHarvest &&
                (isSet(tilled, cellIndex) || isSet(planted, cellIndex)) &&
                !isSet(watered, cellIndex)
            return if (valid) {
                ResolvedToolAction(SubCellAction.WATER, null, ReticleStatus.VALID, countBits(watered))
            } else {
                ResolvedToolAction(null, null, ReticleStatus.MUTED, countBits(watered))
            }
        }

        if (toolId == ItemIds.FERTILIZER_COMPOST) {
            val needsBag = fertilized == 0
            val valid = !plot.isReadyToHarvest &&
                (isSet(tilled, cellIndex) || isSet(planted, cellIndex)) &&
                !isSet(fertilized, cellIndex) &&
                (!needsBag || hasFertilizerInBag)
            return if (valid) {
                ResolvedToolAction(SubCellAction.FERTILIZE, null, ReticleStatus.VALID, countBits(fertilized))
            } else {
                ResolvedToolAction(null, null, ReticleStatus.MUTED, countBits(fertilized))
            }
        }

        if (toolId == ItemIds.TOOL_SICKLE || toolId == ItemIds.TOOL_HAND) {
            val canHarvest = plot.cropType != null && plot.isReadyToHarvest && isSet(planted, cellIndex)
            return if (canHarvest) {
                ResolvedToolAction(SubCellAction.HARVEST, plot.cropType, ReticleStatus.HARVEST, CELL_COUNT - countBits(planted))
            } else {
                ResolvedToolAction(null, null, ReticleStatus.MUTED, 0)
            }
        }

        return ResolvedToolAction(null)
    }

    /**
     * Maps a concrete farming sub-cell action to its procedural 3D character animation clip.
     */
    fun animationFor(action: SubCellAction): CharacterActionAnim = when (action) {
        SubCellAction.TILL -> CharacterActionAnim.HOE_CHOP
        SubCellAction.RIDGE -> CharacterActionAnim.RIDGE_PULL
        SubCellAction.PLANT -> CharacterActionAnim.SEED_SOW
        SubCellAction.WATER -> CharacterActionAnim.WATER_POUR
        SubCellAction.FERTILIZE -> CharacterActionAnim.FERTILIZE
        SubCellAction.HARVEST -> CharacterActionAnim.SICKLE_SWEEP
    }
}
