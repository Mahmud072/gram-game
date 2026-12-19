package com.example.engine.render

import com.example.data.db.BuildingEntity
import com.example.data.db.ConstructionStatus
import com.example.domain.BuildingIds
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import com.google.android.filament.Engine
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset

/**
 * Pre-loads and swaps the 3 upgradeable homestead structures (Main House, Chicken Shelter,
 * Cow Shed) by toggling scene entities strictly on level changes without runtime GLB stalls.
 */
class BuildingRenderer(
    private val engine: Engine,
    private val scene: Scene,
    loader: VillageAssetLoader,
) {
    private val matScratch = FloatArray(16)

    private val mainHouseTiers: Map<Int, FilamentAsset>
    private val chickenTiers: Map<Int, FilamentAsset>
    private val cowTiers: Map<Int, FilamentAsset>
    private val bikeShedAsset: FilamentAsset?

    private var activeMainHouseLevel: Int = 1
    private var activeChickenLevel: Int = 0
    private var activeCowLevel: Int = 0
    private var activeBikeShedBuilt: Boolean = false

    init {
        fun loadTier(
            path: String,
            x: Float,
            z: Float,
            yawDegrees: Float,
            castShadows: Boolean,
            initiallyVisible: Boolean,
        ): FilamentAsset? {
            val asset = loader.loadSingle(path, scene, addToScene = initiallyVisible) ?: return null
            val y = VillageTerrainMath.terrainHeight(x, z)
            val ti = engine.transformManager.getInstance(asset.root)
            if (ti != 0) {
                engine.transformManager.setTransform(ti, Matrix4Util.trsYaw(x, y, z, yawDegrees, 1f, matScratch))
            }
            val rm = engine.renderableManager
            for (entity in asset.renderableEntities) {
                val ri = rm.getInstance(entity)
                if (ri != 0) {
                    rm.setCastShadows(ri, castShadows)
                    rm.setReceiveShadows(ri, true)
                }
            }
            asset.instance?.let { inst ->
                for (mi in inst.materialInstances) {
                    if (mi.name.orEmpty().contains("tin", ignoreCase = true)) {
                        runCatching {
                            mi.setParameter("metallicFactor", 0.24f)
                            mi.setParameter("roughnessFactor", 0.50f)
                        }
                    }
                }
            }
            return asset
        }

        // Main house: L1 & L2 doors face -Z; existing brick_house.glb door faces +Z -> rotate 180 deg
        mainHouseTiers = buildMap {
            loadTier(
                path = "models/buildings/tin_house.glb",
                x = VillageLayout.MAIN_HOUSE_X,
                z = VillageLayout.MAIN_HOUSE_Z,
                yawDegrees = 0f,
                castShadows = true,
                initiallyVisible = true,
            )?.let { put(1, it) }
            loadTier(
                path = "models/buildings/tin_house_l2.glb",
                x = VillageLayout.MAIN_HOUSE_X,
                z = VillageLayout.MAIN_HOUSE_Z,
                yawDegrees = 0f,
                castShadows = true,
                initiallyVisible = false,
            )?.let { put(2, it) }
            loadTier(
                path = "models/buildings/brick_house.glb",
                x = VillageLayout.MAIN_HOUSE_X,
                z = VillageLayout.MAIN_HOUSE_Z,
                yawDegrees = 180f,
                castShadows = true,
                initiallyVisible = false,
            )?.let { put(3, it) }
            runCatching {
                loadTier(
                    path = "models/buildings/duplex_house_l4.glb",
                    x = VillageLayout.MAIN_HOUSE_X,
                    z = VillageLayout.MAIN_HOUSE_Z,
                    yawDegrees = 0f,
                    castShadows = true,
                    initiallyVisible = false,
                )
            }.getOrNull()?.let { put(4, it) }
        }

        // Chicken shelter: canonical front yaw = 0 deg
        chickenTiers = buildMap {
            loadTier(
                path = "models/environment/build_site.glb",
                x = VillageLayout.CHICKEN_SITE_X,
                z = VillageLayout.CHICKEN_SITE_Z,
                yawDegrees = VillageLayout.CHICKEN_SITE_YAW,
                castShadows = false,
                initiallyVisible = true,
            )?.let { put(0, it) }
            loadTier(
                path = "models/buildings/chicken_shelter_l1.glb",
                x = VillageLayout.CHICKEN_SITE_X,
                z = VillageLayout.CHICKEN_SITE_Z,
                yawDegrees = VillageLayout.CHICKEN_SITE_YAW,
                castShadows = true,
                initiallyVisible = false,
            )?.let { put(1, it) }
            loadTier(
                path = "models/buildings/chicken_shelter_l2.glb",
                x = VillageLayout.CHICKEN_SITE_X,
                z = VillageLayout.CHICKEN_SITE_Z,
                yawDegrees = VillageLayout.CHICKEN_SITE_YAW,
                castShadows = true,
                initiallyVisible = false,
            )?.let { put(2, it) }
        }

        // Cow shed: canonical rotated yaw = 90 deg so legacy M1/M2 saves also match collider & plot
        cowTiers = buildMap {
            loadTier(
                path = "models/environment/build_site.glb",
                x = VillageLayout.COW_SITE_X,
                z = VillageLayout.COW_SITE_Z,
                yawDegrees = VillageLayout.COW_SITE_YAW,
                castShadows = false,
                initiallyVisible = true,
            )?.let { put(0, it) }
            loadTier(
                path = "models/buildings/cow_shed_l1.glb",
                x = VillageLayout.COW_SITE_X,
                z = VillageLayout.COW_SITE_Z,
                yawDegrees = VillageLayout.COW_SITE_YAW,
                castShadows = true,
                initiallyVisible = false,
            )?.let { put(1, it) }
            loadTier(
                path = "models/buildings/cow_shed_l2.glb",
                x = VillageLayout.COW_SITE_X,
                z = VillageLayout.COW_SITE_Z,
                yawDegrees = VillageLayout.COW_SITE_YAW,
                castShadows = true,
                initiallyVisible = false,
            )?.let { put(2, it) }
        }

        // Open-front motorbike parking shed centered over the courtyard bike parking spot
        bikeShedAsset = runCatching {
            loadTier(
                path = "models/buildings/bike_shed.glb",
                x = VillageLayout.BIKE_SHED_X,
                z = VillageLayout.BIKE_SHED_Z,
                yawDegrees = VillageLayout.BIKE_SHED_YAW,
                castShadows = true,
                initiallyVisible = false,
            )
        }.getOrNull()
    }

    fun syncBuildings(buildings: List<BuildingEntity>) {
        var desiredHouse = 1
        var desiredChicken = 0
        var desiredCow = 0
        var desiredBikeShed = false
        for (b in buildings) {
            when (b.buildingId) {
                BuildingIds.MAIN_HOUSE -> desiredHouse = b.upgradeLevel.coerceIn(1, 4)
                BuildingIds.CHICKEN_SHELTER -> desiredChicken =
                    if (b.constructionStatus == ConstructionStatus.BUILT) b.upgradeLevel.coerceIn(1, 2) else 0
                BuildingIds.COW_SHED -> desiredCow =
                    if (b.constructionStatus == ConstructionStatus.BUILT) b.upgradeLevel.coerceIn(1, 2) else 0
                BuildingIds.BIKE_SHED -> desiredBikeShed =
                    b.constructionStatus == ConstructionStatus.BUILT && b.upgradeLevel >= 1
            }
        }
        activeMainHouseLevel = swapTier(mainHouseTiers, activeMainHouseLevel, desiredHouse)
        activeChickenLevel = swapTier(chickenTiers, activeChickenLevel, desiredChicken)
        activeCowLevel = swapTier(cowTiers, activeCowLevel, desiredCow)
        if (desiredBikeShed != activeBikeShedBuilt) {
            val shed = bikeShedAsset
            if (shed != null) {
                runCatching {
                    if (desiredBikeShed) scene.addEntities(shed.entities) else scene.removeEntities(shed.entities)
                }
                activeBikeShedBuilt = desiredBikeShed
            }
        }
    }

    private fun swapTier(
        tiers: Map<Int, FilamentAsset>,
        currentLevel: Int,
        desiredLevel: Int,
    ): Int {
        if (currentLevel == desiredLevel) return currentLevel
        val nextAsset = tiers[desiredLevel] ?: return currentLevel
        tiers[currentLevel]?.let { scene.removeEntities(it.entities) }
        scene.addEntities(nextAsset.entities)
        return desiredLevel
    }
}
