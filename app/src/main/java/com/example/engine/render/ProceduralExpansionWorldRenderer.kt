package com.example.engine.render

import android.util.Log
import com.example.domain.ZoneIds
import com.example.engine.world.ChunkStreamingEngine
import com.example.engine.world.EastHaatLayout
import com.example.engine.world.NorthZoneLayout
import com.example.engine.world.SwAgroHubLayout
import com.example.engine.world.VillageTerrainMath
import com.google.android.filament.Engine
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.max

/**
 * Generates and manages the real 3D 4x expansion world geometry beyond the starter core:
 * - Seamless lush green-gold outer terrain ring (`[-136, +136]` minus starter core `[-77, +77]`)
 * - North paka road + school/clinic terracotta courtyard terrace
 * - East wide asphalt highway with golden lane markings + Mega Haat terrace
 * - SW Agro Hub brick connector road/spur + rice mill/orchard/fishery terrace
 * - 3 brick-and-gold entrance gate arches (তোরণ) with toggleable locked barrier bars
 */
class ProceduralExpansionWorldRenderer(
    private val engine: Engine,
    private val scene: Scene,
    private val loader: VillageAssetLoader,
) {
    private var worldAsset: FilamentAsset? = null
    private val gateLockBarAssets = HashMap<String, FilamentAsset>()
    private val gateLockVisible = HashMap<String, Boolean>()

    fun build(unlockedZoneIds: Set<String>) {
        // 1. Static outer terrain, roads, terraces & permanent open gate arches
        runCatching {
            val buf = buildWorldGeometryBuffer()
            worldAsset = loader.loadFromBuffer(buf, scene, addToScene = true)?.also { asset ->
                val rm = engine.renderableManager
                for (entity in asset.entities) {
                    val ri = rm.getInstance(entity)
                    if (ri != 0) {
                        rm.setCastShadows(ri, false)
                        rm.setReceiveShadows(ri, true)
                    }
                }
            }
        }.onFailure {
            Log.e(TAG, "Failed to build procedural 4x expansion terrain/roads", it)
        }

        // 2. Toggleable crimson-gold lock barriers suspended across each zone gate arch
        for (gate in ChunkStreamingEngine.zoneGates) {
            runCatching {
                val barBuf = buildGateLockBarBuffer(gate.zoneId, gate.x, gate.z)
                val barAsset = loader.loadFromBuffer(barBuf, scene, addToScene = false) ?: return@runCatching
                gateLockBarAssets[gate.zoneId] = barAsset
                val shouldLock = !unlockedZoneIds.contains(gate.zoneId)
                gateLockVisible[gate.zoneId] = shouldLock
                if (shouldLock) {
                    scene.addEntities(barAsset.entities)
                }
            }.onFailure {
                Log.e(TAG, "Failed to build lock bar for gate ${gate.zoneId}", it)
            }
        }
    }

    fun syncUnlockedZones(unlockedZoneIds: Set<String>) {
        for (gate in ChunkStreamingEngine.zoneGates) {
            val shouldLock = !unlockedZoneIds.contains(gate.zoneId)
            val prev = gateLockVisible[gate.zoneId]
            if (prev == shouldLock) continue
            gateLockVisible[gate.zoneId] = shouldLock
            val asset = gateLockBarAssets[gate.zoneId] ?: continue
            runCatching {
                if (shouldLock) {
                    scene.addEntities(asset.entities)
                } else {
                    scene.removeEntities(asset.entities)
                }
            }
        }
    }

    fun destroy() {
        worldAsset?.let { loader.unloadAsset(it, scene) }
        worldAsset = null
        for ((_, asset) in gateLockBarAssets) {
            loader.unloadAsset(asset, scene)
        }
        gateLockBarAssets.clear()
        gateLockVisible.clear()
    }

    companion object {
        private const val TAG = "ExpansionWorld3D"
        private const val CORE_INNER_HALF = 76.5f
        private const val OUTER_HALF = ChunkStreamingEngine.WORLD_HALF_4X // 136f
        private const val CELL_SIZE = 8.5f

        /**
         * Pure static GLB builder so Robolectric can verify binary validity, magic header,
         * non-empty geometry, and finite vertices without requiring a Filament GPU context.
         */
        fun buildWorldGeometryBuffer(): ByteBuffer {
            val b = ProceduralGlbBuilder()
            val matMeadow = b.addMaterial(ProceduralGlbBuilder.MaterialSpec("meadow", 0.24f, 0.44f, 0.19f, roughness = 0.94f))
            val matMeadowWarm = b.addMaterial(ProceduralGlbBuilder.MaterialSpec("meadow_warm", 0.30f, 0.49f, 0.21f, roughness = 0.92f))
            val matPaka = b.addMaterial(ProceduralGlbBuilder.MaterialSpec("paka_road", 0.56f, 0.54f, 0.50f, roughness = 0.84f))
            val matAsphalt = b.addMaterial(ProceduralGlbBuilder.MaterialSpec("asphalt_road", 0.18f, 0.19f, 0.21f, roughness = 0.72f))
            val matLaterite = b.addMaterial(ProceduralGlbBuilder.MaterialSpec("laterite_road", 0.58f, 0.36f, 0.24f, roughness = 0.88f))
            val matCourtyard = b.addMaterial(ProceduralGlbBuilder.MaterialSpec("courtyard", 0.68f, 0.62f, 0.50f, roughness = 0.86f))
            val matGoldStripe = b.addMaterial(ProceduralGlbBuilder.MaterialSpec("gold_stripe", 0.90f, 0.69f, 0.20f, roughness = 0.52f))
            val matBrick = b.addMaterial(ProceduralGlbBuilder.MaterialSpec("terracotta_brick", 0.69f, 0.29f, 0.19f, roughness = 0.80f))
            val matCream = b.addMaterial(ProceduralGlbBuilder.MaterialSpec("cream_concrete", 0.92f, 0.89f, 0.80f, roughness = 0.72f))
            val matLantern = b.addMaterial(
                ProceduralGlbBuilder.MaterialSpec(
                    "gate_lantern",
                    1.0f, 0.84f, 0.38f,
                    roughness = 0.30f,
                    emissiveR = 0.85f, emissiveG = 0.62f, emissiveB = 0.18f,
                )
            )

            // 1. Outer 4x green meadow ring seamlessly surrounding core [-76.5, +76.5]
            var z = -OUTER_HALF
            var zi = 0
            while (z < OUTER_HALF - 0.01f) {
                val zNext = (z + CELL_SIZE).coerceAtMost(OUTER_HALF)
                var x = -OUTER_HALF
                var xi = 0
                while (x < OUTER_HALF - 0.01f) {
                    val xNext = (x + CELL_SIZE).coerceAtMost(OUTER_HALF)
                    val cx = (x + xNext) * 0.5f
                    val cz = (z + zNext) * 0.5f
                    if (max(abs(cx), abs(cz)) >= CORE_INNER_HALF) {
                        val y00 = outerGroundHeight(x, z)
                        val y10 = outerGroundHeight(xNext, z)
                        val y11 = outerGroundHeight(xNext, zNext)
                        val y01 = outerGroundHeight(x, zNext)
                        val mat = if ((xi + zi) % 2 == 0) matMeadow else matMeadowWarm
                        b.addQuadUp(
                            mat,
                            x, y01, zNext,
                            xNext, y11, zNext,
                            xNext, y10, z,
                            x, y00, z,
                        )
                    }
                    x = xNext
                    xi++
                }
                z = zNext
                zi++
            }

            // 2. North Paka Road & School/Clinic Campus Courtyard
            val northHalf = NorthZoneLayout.PAKA_ROAD_HALF_WIDTH
            val northStartZ = -68.0f
            val northEndZ = NorthZoneLayout.PAKA_ROAD_END_Z
            b.addFlatRect(matPaka, -northHalf, northHalf, northEndZ, northStartZ, 0.05f)
            b.addFlatRect(matBrick, -northHalf - 0.35f, -northHalf, northEndZ, northStartZ, 0.055f)
            b.addFlatRect(matBrick, northHalf, northHalf + 0.35f, northEndZ, northStartZ, 0.055f)
            var dz = northEndZ + 2f
            while (dz < northStartZ - 2f) {
                b.addFlatRect(matGoldStripe, -0.14f, 0.14f, dz, (dz + 3.0f).coerceAtMost(northStartZ), 0.062f)
                dz += 6.5f
            }
            b.addFlatRect(matCourtyard, -28f, 28f, -120f, -86f, 0.025f)
            b.addFlatRect(matBrick, -28.4f, 28.4f, -120.4f, -120f, 0.035f)
            b.addFlatRect(matBrick, -28.4f, 28.4f, -86f, -85.6f, 0.035f)

            // 3. East Wide Asphalt Highway & Mega Haat Terrace
            val eastHalf = EastHaatLayout.HIGHWAY_HALF_WIDTH
            val eastZ = EastHaatLayout.HIGHWAY_CENTER_Z
            b.addFlatRect(matAsphalt, EastHaatLayout.HIGHWAY_START_X, EastHaatLayout.HIGHWAY_END_X, eastZ - eastHalf, eastZ + eastHalf, 0.06f)
            b.addFlatRect(matCream, EastHaatLayout.HIGHWAY_START_X, EastHaatLayout.HIGHWAY_END_X, eastZ - eastHalf - 0.35f, eastZ - eastHalf, 0.065f)
            b.addFlatRect(matCream, EastHaatLayout.HIGHWAY_START_X, EastHaatLayout.HIGHWAY_END_X, eastZ + eastHalf, eastZ + eastHalf + 0.35f, 0.065f)
            var dx = EastHaatLayout.HIGHWAY_START_X + 2f
            while (dx < EastHaatLayout.HIGHWAY_END_X - 2f) {
                b.addFlatRect(matGoldStripe, dx, (dx + 3.5f).coerceAtMost(EastHaatLayout.HIGHWAY_END_X), eastZ - 0.16f, eastZ + 0.16f, 0.072f)
                dx += 7.5f
            }
            b.addFlatRect(matCourtyard, 86f, 122f, -46f, -4f, 0.025f)

            // 4. SW Agro Hub Brick Connector Road, Spur & Terrace
            val swHalf = SwAgroHubLayout.ROAD_HALF_WIDTH
            b.addFlatRect(matLaterite, SwAgroHubLayout.ROAD_END_X, SwAgroHubLayout.ROAD_START_X, SwAgroHubLayout.ROAD_Z - swHalf, SwAgroHubLayout.ROAD_Z + swHalf, 0.05f)
            b.addFlatRect(matLaterite, SwAgroHubLayout.ROAD_END_X - swHalf, SwAgroHubLayout.ROAD_END_X + swHalf, SwAgroHubLayout.ROAD_Z, SwAgroHubLayout.SPUR_END_Z, 0.05f)
            b.addFlatRect(matCourtyard, -122f, -68f, 78f, 118f, 0.025f)

            // 5. Three Traditional Brick-and-Gold Entrance Gate Arches (তোরণ)
            addEntranceArch(b, ZoneIds.NORTH_SCHOOL_CLINIC, 0f, -68f, acrossX = true, matBrick, matCream, matGoldStripe, matLantern)
            addEntranceArch(b, ZoneIds.EAST_MEGA_HAAT, 68f, -25f, acrossX = false, matBrick, matCream, matGoldStripe, matLantern)
            addEntranceArch(b, ZoneIds.SW_AGRO_HUB, -68f, 40f, acrossX = false, matBrick, matCream, matGoldStripe, matLantern)

            return b.buildGlbDirectBuffer()
        }

        fun buildGateLockBarBuffer(zoneId: String, gx: Float, gz: Float): ByteBuffer {
            val b = ProceduralGlbBuilder()
            val matLockRed = b.addMaterial(
                ProceduralGlbBuilder.MaterialSpec(
                    "lock_crimson",
                    0.82f, 0.22f, 0.16f,
                    roughness = 0.45f,
                    emissiveR = 0.25f, emissiveG = 0.04f, emissiveB = 0.02f,
                )
            )
            val matLockGold = b.addMaterial(
                ProceduralGlbBuilder.MaterialSpec(
                    "lock_gold",
                    0.94f, 0.72f, 0.20f,
                    metallic = 0.45f,
                    roughness = 0.32f,
                    emissiveR = 0.35f, emissiveG = 0.24f, emissiveB = 0.04f,
                )
            )
            val acrossX = zoneId == ZoneIds.NORTH_SCHOOL_CLINIC
            val baseY = VillageTerrainMath.getWalkableHeight4x(gx, gz)
            if (acrossX) {
                b.addBox(matLockRed, gx, baseY + 1.15f, gz, 6.2f, 0.26f, 0.22f)
                b.addBox(matLockGold, gx, baseY + 1.15f, gz, 0.9f, 0.72f, 0.36f)
            } else {
                b.addBox(matLockRed, gx, baseY + 1.15f, gz, 0.22f, 0.26f, 6.2f)
                b.addBox(matLockGold, gx, baseY + 1.15f, gz, 0.36f, 0.72f, 0.9f)
            }
            return b.buildGlbDirectBuffer()
        }

        private fun addEntranceArch(
            b: ProceduralGlbBuilder,
            @Suppress("UNUSED_PARAMETER") zoneId: String,
            gx: Float,
            gz: Float,
            acrossX: Boolean,
            matBrick: Int,
            matCream: Int,
            matGold: Int,
            matLantern: Int,
        ) {
            val baseY = VillageTerrainMath.getWalkableHeight4x(gx, gz)
            val halfSpan = 3.6f
            val pillarH = 4.6f
            if (acrossX) {
                b.addBox(matBrick, gx - halfSpan, baseY + pillarH * 0.5f, gz, 0.95f, pillarH, 0.95f)
                b.addBox(matBrick, gx + halfSpan, baseY + pillarH * 0.5f, gz, 0.95f, pillarH, 0.95f)
                b.addBox(matCream, gx - halfSpan, baseY + pillarH + 0.18f, gz, 1.25f, 0.36f, 1.25f)
                b.addBox(matCream, gx + halfSpan, baseY + pillarH + 0.18f, gz, 1.25f, 0.36f, 1.25f)
                b.addBox(matGold, gx, baseY + pillarH + 0.62f, gz, halfSpan * 2f + 1.6f, 0.72f, 0.85f)
                b.addBox(matCream, gx, baseY + pillarH + 1.18f, gz, 4.6f, 0.42f, 0.95f)
                b.addBox(matLantern, gx - halfSpan, baseY + pillarH - 0.6f, gz + 0.62f, 0.38f, 0.48f, 0.38f)
                b.addBox(matLantern, gx + halfSpan, baseY + pillarH - 0.6f, gz + 0.62f, 0.38f, 0.48f, 0.38f)
            } else {
                b.addBox(matBrick, gx, baseY + pillarH * 0.5f, gz - halfSpan, 0.95f, pillarH, 0.95f)
                b.addBox(matBrick, gx, baseY + pillarH * 0.5f, gz + halfSpan, 0.95f, pillarH, 0.95f)
                b.addBox(matCream, gx, baseY + pillarH + 0.18f, gz - halfSpan, 1.25f, 0.36f, 1.25f)
                b.addBox(matCream, gx, baseY + pillarH + 0.18f, gz + halfSpan, 1.25f, 0.36f, 1.25f)
                b.addBox(matGold, gx, baseY + pillarH + 0.62f, gz, 0.85f, 0.72f, halfSpan * 2f + 1.6f)
                b.addBox(matCream, gx, baseY + pillarH + 1.18f, gz, 0.95f, 0.42f, 4.6f)
                b.addBox(matLantern, gx - 0.62f, baseY + pillarH - 0.6f, gz - halfSpan, 0.38f, 0.48f, 0.38f)
                b.addBox(matLantern, gx - 0.62f, baseY + pillarH - 0.6f, gz + halfSpan, 0.38f, 0.48f, 0.38f)
            }
        }

        private fun outerGroundHeight(x: Float, z: Float): Float {
            val h = VillageTerrainMath.worldTerrainHeight4x(x, z)
            // Keep inner seam tucked 2cm below core terrain to prevent Z-fighting
            return if (max(abs(x), abs(z)) <= 79.5f) h - 0.02f else h
        }
    }
}
