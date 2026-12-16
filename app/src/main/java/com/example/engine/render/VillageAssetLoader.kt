package com.example.engine.render

import android.content.res.AssetManager
import android.util.Log
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.nio.ByteBuffer

/**
 * Loads binary glTF 2.0 (.glb) assets through Filament's gltfio UbershaderProvider.
 * Supports both shared external textures under assets/textures/ (for lean starter assets)
 * and self-contained embedded-texture .glb files (for user Blender/CC0 drop-in replacements).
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
    private val sharedTextureCache = HashMap<String, ByteBuffer>()

    fun loadSingle(assetPath: String, scene: Scene, addToScene: Boolean = true): FilamentAsset? {
        val glbBuffer = readDirectBuffer(assetPath) ?: return null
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

    fun loadInstanced(
        assetPath: String,
        count: Int,
        scene: Scene,
        addToScene: Boolean = true,
    ): Pair<FilamentAsset, List<FilamentInstance>>? {
        if (count <= 0) return null
        val glbBuffer = readDirectBuffer(assetPath) ?: return null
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
     * Releases CPU-side texture staging buffers after all initial village assets finish uploading.
     */
    fun releaseStagingMemory() {
        sharedTextureCache.clear()
        resourceLoader.evictResourceData()
    }

    /**
     * Strictly removes and destroys native gltfio objects before destroying the Filament Engine.
     */
    fun destroy(scene: Scene) {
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
                found = readDirectBuffer(candidate)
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

    private fun readDirectBuffer(path: String): ByteBuffer? = runCatching {
        assetManager.open(path).use { input ->
            val bytes = input.readBytes()
            ByteBuffer.allocateDirect(bytes.size).apply {
                put(bytes)
                flip()
            }
        }
    }.getOrNull()

    companion object {
        private const val TAG = "VillageAssetLoader"
    }
}
