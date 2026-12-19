package com.example.engine.render

import com.example.domain.MelaFestivalPlanner
import com.example.engine.world.VillageTerrainMath
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import kotlin.math.PI
import kotlin.math.abs

/**
 * Renders the seasonal Mela Ferris wheel (with Z-axis spinning `wheel_rotor` child node)
 * and 2 bunting-draped stalls on the brick Mela plaza.
 * Visible only on active festival days (Day 1 and Haat days).
 * Uses emissive `mela_bulb_glow` materials at dusk/night — zero extra dynamic point lights.
 */
class MelaRenderer(
    private val engine: Engine,
    private val scene: Scene,
    loader: VillageAssetLoader,
) {
    private val tm = engine.transformManager
    private val rm = engine.renderableManager
    private val matScratch = FloatArray(16)
    private val rotorScratch = FloatArray(16)

    private val ferrisAsset: FilamentAsset?
    private val rotorEntity: Int
    private val rotorOx: Float
    private val rotorOy: Float
    private val rotorOz: Float

    private val stallInstances: List<FilamentInstance>
    private val bulbMaterials = ArrayList<MaterialInstance>(4)

    private var inScene: Boolean = false
    private var rotorAngleRad: Float = 0f
    private var lastEmissive: Float = -1f

    init {
        ferrisAsset = runCatching {
            loader.loadSingle(PATH_FERRIS_WHEEL, scene, addToScene = false)
        }.getOrNull()

        var foundRotor = 0
        var rx = 0f
        var ry = 4.9f
        var rz = 0f
        ferrisAsset?.let { asset ->
            for (entity in asset.entities) {
                val ri = rm.getInstance(entity)
                if (ri != 0) {
                    rm.setCastShadows(ri, false)
                    rm.setReceiveShadows(ri, true)
                }
                val name = runCatching { asset.getName(entity) }.getOrNull().orEmpty()
                if (name == "wheel_rotor") {
                    foundRotor = entity
                    val ti = tm.getInstance(entity)
                    if (ti != 0) {
                        tm.getTransform(ti, rotorScratch)
                        rx = rotorScratch[12]
                        ry = rotorScratch[13]
                        rz = rotorScratch[14]
                    }
                }
            }
            val rootTi = tm.getInstance(asset.root)
            if (rootTi != 0) {
                val wy = VillageTerrainMath.terrainHeight(
                    MelaFestivalPlanner.FERRIS_WHEEL_X,
                    MelaFestivalPlanner.FERRIS_WHEEL_Z,
                )
                Matrix4Util.trsYaw(
                    tx = MelaFestivalPlanner.FERRIS_WHEEL_X,
                    ty = wy,
                    tz = MelaFestivalPlanner.FERRIS_WHEEL_Z,
                    yawDegrees = MelaFestivalPlanner.FERRIS_WHEEL_YAW,
                    scale = 1f,
                    out = matScratch,
                )
                tm.setTransform(rootTi, matScratch)
            }
            for (mi in asset.instance.materialInstances) {
                if (mi.name.orEmpty().contains("mela_bulb_glow", ignoreCase = true)) {
                    bulbMaterials.add(mi)
                    runCatching { mi.setParameter("emissiveFactor", 0f, 0f, 0f) }
                }
            }
        }
        rotorEntity = foundRotor
        rotorOx = rx
        rotorOy = ry
        rotorOz = rz

        val stalls = runCatching {
            loader.loadInstanced(
                PATH_MELA_STALL,
                MelaFestivalPlanner.stallPlacements.size,
                scene,
                addToScene = false,
            )?.second.orEmpty()
        }.getOrDefault(emptyList())
        stallInstances = stalls

        stalls.forEachIndexed { idx, inst ->
            val p = MelaFestivalPlanner.stallPlacements.getOrNull(idx) ?: return@forEachIndexed
            for (entity in inst.entities) {
                val ri = rm.getInstance(entity)
                if (ri != 0) {
                    rm.setCastShadows(ri, false)
                    rm.setReceiveShadows(ri, true)
                }
            }
            val rootTi = tm.getInstance(inst.root)
            if (rootTi != 0) {
                val wy = VillageTerrainMath.terrainHeight(p.x, p.z)
                Matrix4Util.trsYaw(p.x, wy, p.z, p.yawDegrees, 1f, matScratch)
                tm.setTransform(rootTi, matScratch)
            }
            for (mi in inst.materialInstances) {
                if (mi.name.orEmpty().contains("mela_bulb_glow", ignoreCase = true)) {
                    bulbMaterials.add(mi)
                    runCatching { mi.setParameter("emissiveFactor", 0f, 0f, 0f) }
                }
            }
        }
    }

    fun step(dtSec: Float, currentDay: Int, nightGlow: Float, frozen: Boolean) {
        val active = MelaFestivalPlanner.isMelaActive(currentDay)
        if (active != inScene) {
            inScene = active
            ferrisAsset?.let { asset ->
                runCatching {
                    if (active) scene.addEntities(asset.entities) else scene.removeEntities(asset.entities)
                }
            }
            for (inst in stallInstances) {
                runCatching {
                    if (active) scene.addEntities(inst.entities) else scene.removeEntities(inst.entities)
                }
            }
        }
        if (!active) return

        if (!frozen && dtSec.isFinite() && dtSec > 0f) {
            rotorAngleRad = (rotorAngleRad + dtSec.coerceAtMost(0.1f) * MelaFestivalPlanner.ROTOR_SPEED_RAD_PER_SEC) % TWO_PI
        }
        if (rotorEntity != 0) {
            val ti = tm.getInstance(rotorEntity)
            if (ti != 0) {
                Matrix4Util.trsRotX(
                    tx = rotorOx,
                    ty = rotorOy,
                    tz = rotorOz,
                    rotXRad = 0f,
                    rotYRad = 0f,
                    rotZRad = rotorAngleRad,
                    out = rotorScratch,
                )
                tm.setTransform(ti, rotorScratch)
            }
        }

        val targetEmissive = MelaFestivalPlanner.bulbEmissiveFactor(nightGlow, active = true)
        if (abs(targetEmissive - lastEmissive) > 0.03f) {
            lastEmissive = targetEmissive
            val r = targetEmissive * 1.00f
            val g = targetEmissive * 0.80f
            val b = targetEmissive * 0.36f
            for (i in 0 until bulbMaterials.size) {
                runCatching { bulbMaterials[i].setParameter("emissiveFactor", r, g, b) }
            }
        }
    }

    fun destroy() {
        if (inScene) {
            ferrisAsset?.let { runCatching { scene.removeEntities(it.entities) } }
            for (inst in stallInstances) {
                runCatching { scene.removeEntities(inst.entities) }
            }
            inScene = false
        }
        bulbMaterials.clear()
    }

    companion object {
        const val PATH_FERRIS_WHEEL = "models/structures/mela_ferris_wheel.glb"
        const val PATH_MELA_STALL = "models/structures/mela_stall_bunting.glb"
        private const val TWO_PI = (PI * 2.0).toFloat()
    }
}
