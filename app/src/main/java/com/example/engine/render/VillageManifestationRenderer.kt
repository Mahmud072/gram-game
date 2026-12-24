package com.example.engine.render

import android.util.Log
import com.example.domain.WorldManifestationLayout
import com.example.domain.WorldPropSlot
import com.example.engine.world.VillageTerrainMath
import com.google.android.filament.Engine
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset
import java.nio.ByteBuffer

/**
 * Renders lightweight, zero-extra-light 3D props for player upgrades so every purchase
 * visibly transforms the village:
 * - Smart Sprinkler nozzle stands + cyan water-mist ring
 * - Solar Power panel arrays + golden frames
 * - Placed Homestead courtyard & home decor props
 */
class VillageManifestationRenderer(
    private val engine: Engine,
    private val scene: Scene,
    private val loader: VillageAssetLoader,
) {
    private val sprinklerAssets = HashMap<String, FilamentAsset>()
    private val solarAssets = HashMap<String, FilamentAsset>()
    private val decorAssets = HashMap<String, FilamentAsset>()

    private var lastSprinklerTier: Int = -1
    private var lastSolarTier: Int = -1
    private var lastDecorIds: Set<String> = emptySet()

    fun sync(sprinklerTier: Int, solarTier: Int, placedFurnitureIds: Set<String>) {
        if (sprinklerTier != lastSprinklerTier) {
            lastSprinklerTier = sprinklerTier
            syncPool(
                targetSlots = WorldManifestationLayout.activeSprinklers(sprinklerTier),
                assetMap = sprinklerAssets,
                bufferFactory = ::buildSprinklerBuffer,
            )
        }
        if (solarTier != lastSolarTier) {
            lastSolarTier = solarTier
            syncPool(
                targetSlots = WorldManifestationLayout.activeSolarPanels(solarTier),
                assetMap = solarAssets,
                bufferFactory = ::buildSolarPanelBuffer,
            )
        }
        if (placedFurnitureIds != lastDecorIds) {
            lastDecorIds = placedFurnitureIds
            syncPool(
                targetSlots = WorldManifestationLayout.activeDecor(placedFurnitureIds),
                assetMap = decorAssets,
                bufferFactory = ::buildDecorBuffer,
            )
        }
    }

    private fun syncPool(
        targetSlots: List<WorldPropSlot>,
        assetMap: HashMap<String, FilamentAsset>,
        bufferFactory: (WorldPropSlot) -> ByteBuffer,
    ) {
        val wantedIds = targetSlots.map { it.id }.toSet()
        // Hide removed items
        for ((id, asset) in assetMap) {
            if (id !in wantedIds) {
                runCatching { scene.removeEntities(asset.entities) }
            }
        }
        // Build & show active items
        for (slot in targetSlots) {
            val existing = assetMap[slot.id]
            if (existing != null) {
                runCatching { scene.addEntities(existing.entities) }
                continue
            }
            runCatching {
                val buf = bufferFactory(slot)
                val built = loader.loadFromBuffer(buf, scene, addToScene = true) ?: return@runCatching
                val rm = engine.renderableManager
                for (entity in built.entities) {
                    val ri = rm.getInstance(entity)
                    if (ri != 0) {
                        rm.setCastShadows(ri, false)
                        rm.setReceiveShadows(ri, true)
                    }
                }
                assetMap[slot.id] = built
            }.onFailure {
                Log.w(TAG, "Failed to manifest prop ${slot.id}", it)
            }
        }
    }

    fun destroy() {
        listOf(sprinklerAssets, solarAssets, decorAssets).forEach { map ->
            map.values.forEach { asset ->
                runCatching {
                    loader.unloadAsset(asset, scene)
                }
            }
            map.clear()
        }
    }

    companion object {
        private const val TAG = "VillageManifestation"

        fun buildSprinklerBuffer(slot: WorldPropSlot): ByteBuffer {
            val b = ProceduralGlbBuilder()
            val y = VillageTerrainMath.getWalkableHeight4x(slot.x, slot.z)
            val matPipe = b.addMaterial(ProceduralGlbBuilder.MaterialSpec("spr_pipe", 0.22f, 0.54f, 0.36f, metallic = 0.35f, roughness = 0.45f))
            val matBrass = b.addMaterial(ProceduralGlbBuilder.MaterialSpec("spr_brass", 0.88f, 0.68f, 0.22f, metallic = 0.65f, roughness = 0.28f))
            val matMist = b.addMaterial(
                ProceduralGlbBuilder.MaterialSpec(
                    "spr_mist", 0.42f, 0.82f, 0.96f, roughness = 0.15f,
                    emissiveR = 0.08f, emissiveG = 0.24f, emissiveB = 0.34f,
                )
            )
            b.addBox(matPipe, slot.x, y + 0.42f, slot.z, 0.14f, 0.84f, 0.14f)
            b.addBox(matBrass, slot.x, y + 0.88f, slot.z, 0.56f, 0.10f, 0.10f)
            b.addBox(matMist, slot.x, y + 0.95f, slot.z, 0.92f, 0.04f, 0.92f)
            return b.buildGlbDirectBuffer()
        }

        fun buildSolarPanelBuffer(slot: WorldPropSlot): ByteBuffer {
            val b = ProceduralGlbBuilder()
            val y = VillageTerrainMath.getWalkableHeight4x(slot.x, slot.z)
            val matStand = b.addMaterial(ProceduralGlbBuilder.MaterialSpec("sol_stand", 0.35f, 0.38f, 0.42f, metallic = 0.5f, roughness = 0.45f))
            val matFrame = b.addMaterial(
                ProceduralGlbBuilder.MaterialSpec(
                    "sol_frame", 0.86f, 0.72f, 0.34f, metallic = 0.55f, roughness = 0.32f,
                    emissiveR = 0.14f, emissiveG = 0.10f, emissiveB = 0.02f,
                )
            )
            val matCell = b.addMaterial(
                ProceduralGlbBuilder.MaterialSpec(
                    "sol_cell", 0.10f, 0.24f, 0.52f, metallic = 0.35f, roughness = 0.18f,
                    emissiveR = 0.03f, emissiveG = 0.09f, emissiveB = 0.22f,
                )
            )
            b.addBox(matStand, slot.x, y + 0.55f, slot.z, 0.16f, 1.1f, 0.16f)
            b.addBox(matFrame, slot.x, y + 1.16f, slot.z, 1.65f, 0.10f, 1.15f)
            b.addBox(matCell, slot.x, y + 1.23f, slot.z, 1.48f, 0.05f, 0.98f)
            return b.buildGlbDirectBuffer()
        }

        fun buildDecorBuffer(slot: WorldPropSlot): ByteBuffer {
            val b = ProceduralGlbBuilder()
            val y = VillageTerrainMath.getWalkableHeight4x(slot.x, slot.z)
            val matWood = b.addMaterial(ProceduralGlbBuilder.MaterialSpec("dec_wood", 0.46f, 0.28f, 0.14f, roughness = 0.72f))
            val matAccent = b.addMaterial(
                ProceduralGlbBuilder.MaterialSpec(
                    "dec_gold", 0.94f, 0.68f, 0.26f, roughness = 0.38f,
                    emissiveR = 0.16f, emissiveG = 0.10f, emissiveB = 0.02f,
                )
            )
            if (slot.furnitureId == "furn_gazebo_bench") {
                b.addBox(matWood, slot.x, y + 0.42f, slot.z, 1.8f, 0.14f, 0.65f)
                b.addBox(matWood, slot.x - 0.7f, y + 0.21f, slot.z, 0.16f, 0.42f, 0.55f)
                b.addBox(matWood, slot.x + 0.7f, y + 0.21f, slot.z, 0.16f, 0.42f, 0.55f)
                b.addBox(matAccent, slot.x, y + 0.78f, slot.z - 0.26f, 1.8f, 0.18f, 0.10f)
            } else {
                b.addBox(matWood, slot.x, y + 0.32f, slot.z, 0.56f, 0.64f, 0.56f)
                b.addBox(matAccent, slot.x, y + 0.74f, slot.z, 0.72f, 0.28f, 0.72f)
            }
            return b.buildGlbDirectBuffer()
        }
    }
}
