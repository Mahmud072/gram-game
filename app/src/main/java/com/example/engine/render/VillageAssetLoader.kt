package com.example.engine.render

import android.content.res.AssetManager
import android.util.Log
import com.example.domain.GlbFileValidator
import com.example.domain.NpcCatalog
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer

/**
 * Raw direct [ByteBuffer]s pre-read on a background I/O thread prior to staged Filament upload.
 * Holds zero native Filament handles so it can be constructed and discarded on any thread safely.
 */
class PrefetchedAssets(
    val glbBuffers: Map<String, ByteBuffer>,
    val textureBuffers: Map<String, ByteBuffer>,
)

/**
 * Loads binary glTF 2.0 (.glb) assets through Filament's gltfio UbershaderProvider.
 * Supports both shared external textures under assets/textures/ (for lean starter assets)
 * and self-contained embedded-texture .glb files (for user Blender/CC0 drop-in replacements).
 *
 * All instance methods must be called on the Filament engine thread. Background disk I/O is
 * performed solely through [prefetchOnIo] and [readAssetDirectBuffer].
 */
class VillageAssetLoader(
    engine: Engine,
    private val assetManager: AssetManager,
) {
    private val materialProvider = UbershaderProvider(engine)
    private val assetLoader = AssetLoader(engine, materialProvider, EntityManager.get())
    private val resourceLoader = ResourceLoader(engine, true)

    private val loadedAssets = mutableListOf<FilamentAsset>()
    private val loadedInstances = mutableListOf<FilamentInstance>()
    private val prefetchedGlbBuffers = HashMap<String, ByteBuffer>()
    private val sharedTextureCache = HashMap<String, ByteBuffer>()

    /**
     * Installs direct buffers pre-read on a background I/O thread into staging caches.
     * Must be invoked on the Filament engine thread before staged [loadSingle]/[loadInstanced] calls.
     */
    fun installPrefetched(prefetched: PrefetchedAssets) {
        prefetchedGlbBuffers.putAll(prefetched.glbBuffers)
        sharedTextureCache.putAll(prefetched.textureBuffers)
    }

    fun loadSingle(assetPath: String, scene: Scene, addToScene: Boolean = true): FilamentAsset? {
        val glbBuffer = readGlbBuffer(assetPath) ?: return null
        val asset = assetLoader.createAsset(glbBuffer)
        if (asset == null) {
            Log.e(TAG, "Failed to parse GLB asset: $assetPath")
            return null
        }
        bindExternalResources(asset, assetPath)
        resourceLoader.loadResources(asset)
        asset.releaseSourceData()
        if (addToScene) {
            scene.addEntities(asset.entities)
        }
        loadedAssets.add(asset)
        return asset
    }

    /**
     * Loads a self-contained binary `.glb` from an app-private file (capped at
     * [GlbFileValidator.MAX_FILE_BYTES]). Returns `null` and destroys any partial native asset if
     * parsing or resource upload fails so callers can safely fall back to the bundled starter.
     */
    fun loadSingleFromFile(file: File, scene: Scene, addToScene: Boolean = true): FilamentAsset? {
        val glbBuffer = readFileDirectBuffer(file) ?: return null
        val asset = runCatching { assetLoader.createAsset(glbBuffer) }.getOrNull()
        if (asset == null) {
            Log.e(TAG, "Failed to parse custom GLB file: ${file.name}")
            return null
        }
        val uploaded = runCatching {
            if (asset.resourceUris.isNotEmpty()) {
                Log.w(TAG, "Custom GLB '${file.name}' references external URIs (${asset.resourceUris.joinToString()}); self-contained GLB is recommended.")
            }
            resourceLoader.loadResources(asset)
            asset.releaseSourceData()
        }
        if (uploaded.isFailure) {
            Log.e(TAG, "Failed to upload custom GLB resources: ${file.name}", uploaded.exceptionOrNull())
            runCatching { assetLoader.destroyAsset(asset) }
            return null
        }
        if (addToScene) {
            scene.addEntities(asset.entities)
        }
        loadedAssets.add(asset)
        return asset
    }

    /**
     * Removes a single dynamically loaded asset from [scene] and destroys its native gltfio handle
     * so custom character replacements can hot-reload without leaking GPU memory.
     */
    fun unloadAsset(asset: FilamentAsset, scene: Scene) {
        runCatching { scene.removeEntities(asset.entities) }
        loadedAssets.remove(asset)
        runCatching { assetLoader.destroyAsset(asset) }
    }

    /**
     * Loads a self-contained in-memory binary glTF 2.0 (.glb) buffer produced by
     * [ProceduralGlbBuilder] using Filament's built-in UbershaderProvider.
     */
    fun loadFromBuffer(
        glbBuffer: ByteBuffer,
        scene: Scene,
        addToScene: Boolean = true,
    ): FilamentAsset? {
        val asset = runCatching { assetLoader.createAsset(glbBuffer) }.getOrNull()
        if (asset == null) {
            Log.e(TAG, "Failed to parse procedural GLB buffer")
            return null
        }
        val uploaded = runCatching {
            resourceLoader.loadResources(asset)
            asset.releaseSourceData()
        }
        if (uploaded.isFailure) {
            Log.e(TAG, "Failed to upload procedural GLB buffer", uploaded.exceptionOrNull())
            runCatching { assetLoader.destroyAsset(asset) }
            return null
        }
        if (addToScene) {
            scene.addEntities(asset.entities)
        }
        loadedAssets.add(asset)
        return asset
    }

    fun loadInstanced(
        assetPath: String,
        count: Int,
        scene: Scene,
        addToScene: Boolean = true,
    ): Pair<FilamentAsset, List<FilamentInstance>>? {
        if (count <= 0) return null
        val glbBuffer = readGlbBuffer(assetPath) ?: return null
        val outInstances = arrayOfNulls<FilamentInstance>(count)
        val asset = assetLoader.createInstancedAsset(glbBuffer, outInstances)
        if (asset == null) {
            Log.e(TAG, "Failed to parse instanced GLB asset: $assetPath")
            return null
        }
        bindExternalResources(asset, assetPath)
        resourceLoader.loadResources(asset)
        asset.releaseSourceData()
        val valid = outInstances.filterNotNull()
        if (addToScene) {
            for (instance in valid) {
                scene.addEntities(instance.entities)
            }
        }
        loadedAssets.add(asset)
        loadedInstances.addAll(valid)
        return asset to valid
    }

    /**
     * Releases CPU-side GLB and texture staging buffers after all initial village assets finish uploading.
     */
    fun releaseStagingMemory() {
        prefetchedGlbBuffers.clear()
        sharedTextureCache.clear()
        resourceLoader.evictResourceData()
    }

    /**
     * Strictly removes and destroys native gltfio objects before destroying the Filament Engine.
     */
    fun destroy(scene: Scene) {
        prefetchedGlbBuffers.clear()
        sharedTextureCache.clear()
        for (inst in loadedInstances) {
            runCatching { scene.removeEntities(inst.entities) }
        }
        loadedInstances.clear()
        for (asset in loadedAssets) {
            runCatching { scene.removeEntities(asset.entities) }
            runCatching { assetLoader.destroyAsset(asset) }
        }
        loadedAssets.clear()
        runCatching { resourceLoader.evictResourceData() }
        runCatching { resourceLoader.destroy() }
        runCatching { materialProvider.destroyMaterials() }
        runCatching { materialProvider.destroy() }
        runCatching { assetLoader.destroy() }
    }

    private fun readGlbBuffer(assetPath: String): ByteBuffer? {
        val cached = prefetchedGlbBuffers[assetPath]
        if (cached != null) return cached.duplicate()
        return readAssetDirectBuffer(assetManager, assetPath)
    }

    private fun bindExternalResources(asset: FilamentAsset, modelAssetPath: String) {
        val parentDir = modelAssetPath.substringBeforeLast('/', "")
        for (uri in asset.resourceUris) {
            val cached = sharedTextureCache[uri]
            if (cached != null) {
                resourceLoader.addResourceData(uri, cached.duplicate())
                continue
            }
            val candidatePaths = listOfNotNull(
                if (parentDir.isNotEmpty()) "$parentDir/$uri" else null,
                "textures/$uri",
                uri,
            )
            var found: ByteBuffer? = null
            for (candidate in candidatePaths) {
                found = readAssetDirectBuffer(assetManager, candidate)
                if (found != null) break
            }
            if (found != null) {
                sharedTextureCache[uri] = found
                resourceLoader.addResourceData(uri, found.duplicate())
            } else {
                Log.w(TAG, "Missing external glTF resource '$uri' referenced by $modelAssetPath")
            }
        }
    }

    companion object {
        private const val TAG = "VillageAssetLoader"
        private const val STREAM_CHUNK_BYTES = 16 * 1024

        /**
         * Canonical deduplicated list of the 96 .glb models loaded during staged village startup.
         */
        val STAGE_PREFETCH_GLB_PATHS: List<String> by lazy {
            buildList(120) {
                // Core terrain, water & landmarks (5)
                add("models/environment/village_terrain.glb")
                add("models/environment/village_roads.glb")
                add("models/environment/village_water.glb")
                add("models/environment/pond_ghat.glb")
                add("models/environment/bamboo_bridge.glb")
                // Upgradeable homestead tiers (8 unique)
                add("models/buildings/tin_house.glb")
                add("models/buildings/tin_house_l2.glb")
                add("models/buildings/brick_house.glb")
                add("models/environment/build_site.glb")
                add("models/buildings/chicken_shelter_l1.glb")
                add("models/buildings/chicken_shelter_l2.glb")
                add("models/buildings/cow_shed_l1.glb")
                add("models/buildings/cow_shed_l2.glb")
                // Static village buildings (6 additional unique)
                add("models/buildings/outdoor_kitchen.glb")
                add("models/buildings/mud_house.glb")
                add("models/buildings/tea_stall.glb")
                add("models/buildings/market_stall.glb")
                add("models/buildings/mosque.glb")
                add("models/buildings/school.glb")
                // Farmland plots & crop growth pools (15)
                add("models/farming/crop_plot_dry.glb")
                add("models/farming/crop_plot_tilled.glb")
                add("models/farming/crop_plot_highlight.glb")
                for (slug in listOf("rice", "potato", "tomato")) {
                    for (stage in 0..3) {
                        add("models/farming/crop_${slug}_s$stage.glb")
                    }
                }
                // Sub-cell 3x2 direct farming & potato ridge assets (15)
                add("models/farming/subcell_tilled.glb")
                add("models/farming/subcell_ridge.glb")
                add("models/farming/subcell_reticle.glb")
                for (slug in listOf("rice", "potato", "tomato")) {
                    for (stage in 0..3) {
                        add("models/farming/crop_cell_${slug}_s$stage.glb")
                    }
                }
                // Held 3D tools & live bamboo rod fishing assets (11)
                add("models/tools/tool_hoe.glb")
                add("models/tools/tool_steel_hoe.glb")
                add("models/tools/tool_watering_can.glb")
                add("models/tools/tool_large_watering_can.glb")
                add("models/tools/tool_seed_pouch.glb")
                add("models/tools/tool_fertilizer.glb")
                add("models/tools/tool_sickle.glb")
                add("models/tools/fishing_rod_seg.glb")
                add("models/tools/fishing_bobber.glb")
                add("models/tools/fishing_line_seg.glb")
                add("models/tools/fishing_aim_ring.glb")
                // Field & environment props (3)
                add("models/environment/paddy_field.glb")
                add("models/environment/bamboo_fence.glb")
                add("models/environment/signpost.glb")
                // Trees & vegetation (6)
                add("models/trees/coconut_tree.glb")
                add("models/trees/betel_nut_tree.glb")
                add("models/trees/banana_tree.glb")
                add("models/trees/shade_tree.glb")
                add("models/trees/bamboo_grove.glb")
                add("models/vegetation/bush.glb")
                // Livestock & pond fish (4)
                add("models/animals/chicken.glb")
                add("models/animals/duck.glb")
                add("models/animals/cow.glb")
                add("models/animals/pond_fish.glb")
                // Rural dressing, boats & night lighting (8)
                add("models/environment/haystack.glb")
                add("models/environment/tube_well.glb")
                add("models/environment/wooden_bench.glb")
                add("models/environment/clay_pots.glb")
                add("models/environment/market_baskets.glb")
                add("models/environment/dingi_boat.glb")
                add("models/environment/lantern_post.glb")
                add("models/environment/window_glow.glb")
                // Sky celestials, fireflies, water ripples & FX particles (8)
                add("models/environment/sky_sun.glb")
                add("models/environment/sky_moon.glb")
                add("models/environment/sky_stars.glb")
                add("models/environment/sky_cloud.glb")
                add("models/environment/firefly.glb")
                add("models/environment/water_ripple.glb")
                add("models/environment/fx_smoke_puff.glb")
                add("models/environment/fx_particle_orb.glb")
                // Weather & playable character (2)
                add("models/environment/rain_sheet.glb")
                add("models/characters/player_villager.glb")
                // Villager NPCs (5)
                for (npc in NpcCatalog.allNpcs) {
                    add(npc.modelPath)
                }
                // Commuter 125cc motorbike (5)
                add("models/vehicles/bike_125_frame.glb")
                add("models/vehicles/bike_125_fork.glb")
                add("models/vehicles/bike_125_wheel.glb")
                add("models/vehicles/bike_125_kickstand.glb")
                add("models/vehicles/bike_headlight_beam.glb")
                // Boat paddle & farm-action props (5)
                add("models/tools/tool_boat_paddle.glb")
                add("models/tools/prop_egg_basket.glb")
                add("models/tools/prop_milk_pail.glb")
                add("models/props/prop_hay_bundle.glb")
                add("models/props/prop_feed_scatter.glb")
                // Expanded map ring road, culverts & landmarks (5)
                add("models/environment/ring_road.glb")
                add("models/structures/culvert_bridge.glb")
                add("models/structures/fuel_pump_station.glb")
                add("models/structures/mela_plaza.glb")
                add("models/structures/river_viewpoint.glb")
                // Step 6: L4 duplex house, bike parking shed & solar street light (3)
                add("models/buildings/duplex_house_l4.glb")
                add("models/buildings/bike_shed.glb")
                add("models/structures/solar_street_light.glb")
                // Step 7: Moving ambient village traffic vehicles (3)
                add("models/vehicles/traffic_rickshaw.glb")
                add("models/vehicles/traffic_easybike.glb")
                add("models/vehicles/traffic_bicycle.glb")
                // Step 8: Handheld kerosene hariken lantern for night exploration (1)
                add("models/tools/tool_hand_lantern.glb")
                // Step 9: Seasonal Mela rides/stalls & courtyard pet companions (4)
                add("models/structures/mela_ferris_wheel.glb")
                add("models/structures/mela_stall_bunting.glb")
                add("models/animals/pet_dog.glb")
                add("models/animals/pet_cat.glb")
            }.distinct()
        }

        /**
         * Reads all startup GLB and texture files into direct [ByteBuffer]s off the Main Thread.
         * Touches zero Filament APIs and aborts promptly when [isCancelled] returns true.
         */
        fun prefetchOnIo(
            assetManager: AssetManager,
            isCancelled: () -> Boolean,
            onProgress: (Float) -> Unit = {},
        ): PrefetchedAssets {
            val glbPaths = STAGE_PREFETCH_GLB_PATHS
            val texNames = runCatching { assetManager.list("textures")?.toList().orEmpty() }
                .getOrDefault(emptyList())
                .filter { it.endsWith(".png", ignoreCase = true) || it.endsWith(".jpg", ignoreCase = true) }
            val total = (glbPaths.size + texNames.size).coerceAtLeast(1)
            val glbMap = HashMap<String, ByteBuffer>(glbPaths.size)
            val texMap = HashMap<String, ByteBuffer>(texNames.size)
            val scratch = ByteArray(STREAM_CHUNK_BYTES)
            var done = 0

            for (path in glbPaths) {
                if (isCancelled()) return PrefetchedAssets(emptyMap(), emptyMap())
                readAssetDirectBuffer(assetManager, path, scratch)?.let { glbMap[path] = it }
                done += 1
                if (done % 8 == 0 || done == total) {
                    onProgress(done.toFloat() / total.toFloat())
                }
            }
            for (name in texNames) {
                if (isCancelled()) return PrefetchedAssets(emptyMap(), emptyMap())
                readAssetDirectBuffer(assetManager, "textures/$name", scratch)?.let { texMap[name] = it }
                done += 1
                if (done % 8 == 0 || done == total) {
                    onProgress(done.toFloat() / total.toFloat())
                }
            }
            return PrefetchedAssets(glbMap, texMap)
        }

        /**
         * Reads an asset directly into a [ByteBuffer]. Uncompressed assets (such as .glb) stream
         * through a bounded scratch buffer without allocating a second full-file heap ByteArray.
         */
        fun readAssetDirectBuffer(
            assetManager: AssetManager,
            path: String,
            scratch: ByteArray = ByteArray(STREAM_CHUNK_BYTES),
        ): ByteBuffer? = runCatching {
            val streamed = runCatching {
                assetManager.openFd(path).use { afd ->
                    val lenLong = afd.length
                    if (lenLong !in 1L..Int.MAX_VALUE.toLong()) return@use null
                    val len = lenLong.toInt()
                    val buf = ByteBuffer.allocateDirect(len)
                    afd.createInputStream().use { stream ->
                        var remaining = len
                        while (remaining > 0) {
                            val read = stream.read(scratch, 0, minOf(scratch.size, remaining))
                            if (read <= 0) break
                            buf.put(scratch, 0, read)
                            remaining -= read
                        }
                    }
                    buf.flip()
                    if (buf.remaining() == len) buf else null
                }
            }.getOrNull()
            if (streamed != null) return@runCatching streamed

            assetManager.open(path).use { input ->
                val bytes = input.readBytes()
                ByteBuffer.allocateDirect(bytes.size).apply {
                    put(bytes)
                    flip()
                }
            }
        }.getOrNull()

        fun readFileDirectBuffer(file: File): ByteBuffer? = runCatching {
            if (!file.isFile) return@runCatching null
            val lenLong = file.length()
            if (lenLong !in GlbFileValidator.MIN_FILE_BYTES..GlbFileValidator.MAX_FILE_BYTES) {
                return@runCatching null
            }
            val len = lenLong.toInt()
            val buf = ByteBuffer.allocateDirect(len)
            val scratch = ByteArray(STREAM_CHUNK_BYTES)
            FileInputStream(file).use { input ->
                var remaining = len
                while (remaining > 0) {
                    val read = input.read(scratch, 0, minOf(scratch.size, remaining))
                    if (read <= 0) break
                    buf.put(scratch, 0, read)
                    remaining -= read
                }
            }
            buf.flip()
            if (buf.remaining() == len) buf else null
        }.getOrNull()
    }
}
