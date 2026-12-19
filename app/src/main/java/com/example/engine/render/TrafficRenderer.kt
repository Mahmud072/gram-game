package com.example.engine.render

import com.example.engine.traffic.TrafficSimulationController
import com.example.engine.traffic.TrafficVehicleType
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import kotlin.math.PI
import kotlin.math.abs

/**
 * Renders up to 5 instanced ambient village traffic vehicles (2 rickshaws, 2 easy-bikes, 1 bicycle)
 * driven by [TrafficSimulationController]. Uses `castShadows = false`, zero extra dynamic point
 * lights, emissive night headlamps (`traffic_headlight`), per-instance `traffic_body_paint`
 * tinting, and local X-axis spinning wheel child nodes.
 */
class TrafficRenderer(
    private val engine: Engine,
    private val scene: Scene,
    loader: VillageAssetLoader,
) {
    private class WheelBinding(
        val entity: Int,
        val ox: Float,
        val oy: Float,
        val oz: Float,
    )

    private class VehicleVisual(
        val instance: FilamentInstance,
        val wheels: List<WheelBinding>,
        val headlights: List<MaterialInstance>,
        var inScene: Boolean = false,
        var lastHeadlightEmissive: Float = -1f,
    )

    private val tm = engine.transformManager
    private val rm = engine.renderableManager
    private val matScratch = FloatArray(16)
    private val wheelMatScratch = FloatArray(16)
    private val slots = arrayOfNulls<VehicleVisual>(TrafficSimulationController.MAX_VEHICLES)

    init {
        val rickshawLoaded = runCatching {
            loader.loadInstanced(PATH_RICKSHAW, 2, scene, addToScene = false)
        }.getOrNull()
        val easybikeLoaded = runCatching {
            loader.loadInstanced(PATH_EASYBIKE, 2, scene, addToScene = false)
        }.getOrNull()
        val bicycleLoaded = runCatching {
            loader.loadInstanced(PATH_BICYCLE, 1, scene, addToScene = false)
        }.getOrNull()

        var rickIdx = 0
        var easyIdx = 0
        var bikeIdx = 0

        for (i in 0 until TrafficSimulationController.MAX_VEHICLES) {
            val pair: Pair<FilamentAsset, List<FilamentInstance>>?
            val localIdx: Int
            val paintRgb: FloatArray
            when (i) {
                0, 3 -> {
                    pair = rickshawLoaded
                    localIdx = rickIdx++
                    paintRgb = if (localIdx == 0) COLOR_RICKSHAW_CRIMSON else COLOR_RICKSHAW_EMERALD
                }
                1, 4 -> {
                    pair = easybikeLoaded
                    localIdx = easyIdx++
                    paintRgb = if (localIdx == 0) COLOR_EASYBIKE_TEAL else COLOR_EASYBIKE_COBALT
                }
                else -> {
                    pair = bicycleLoaded
                    localIdx = bikeIdx++
                    paintRgb = COLOR_BICYCLE_FOREST
                }
            }
            val asset = pair?.first ?: continue
            val inst = pair.second.getOrNull(localIdx) ?: continue
            slots[i] = bindInstance(asset, inst, paintRgb)
        }
    }

    private fun bindInstance(
        asset: FilamentAsset,
        inst: FilamentInstance,
        paintRgb: FloatArray,
    ): VehicleVisual {
        val wheels = ArrayList<WheelBinding>(3)
        for (entity in inst.entities) {
            val ri = rm.getInstance(entity)
            if (ri != 0) {
                rm.setCastShadows(ri, false)
                rm.setReceiveShadows(ri, true)
            }
            if (entity == inst.root) continue
            val nodeName = runCatching { asset.getName(entity) }.getOrNull().orEmpty()
            val ti = tm.getInstance(entity)
            if (ti != 0) {
                tm.getTransform(ti, wheelMatScratch)
                val ox = wheelMatScratch[12]
                val oy = wheelMatScratch[13]
                val oz = wheelMatScratch[14]
                if (nodeName.startsWith("wheel_") || oy > 0.15f) {
                    wheels.add(WheelBinding(entity, ox, oy, oz))
                }
            }
        }

        val headlights = ArrayList<MaterialInstance>(2)
        for (mi in inst.materialInstances) {
            val name = mi.name.orEmpty()
            if (name.contains("traffic_body_paint", ignoreCase = true)) {
                runCatching {
                    mi.setParameter("baseColorFactor", paintRgb[0], paintRgb[1], paintRgb[2], 1.0f)
                }
            } else if (name.contains("traffic_headlight", ignoreCase = true)) {
                headlights.add(mi)
                runCatching { mi.setParameter("emissiveFactor", 0f, 0f, 0f) }
            }
        }
        return VehicleVisual(inst, wheels, headlights)
    }

    fun sync(controller: TrafficSimulationController, nightGlow: Float) {
        val glow = if (nightGlow.isFinite()) nightGlow.coerceIn(0f, 1f) else 0f
        val targetEmissive = if (glow > 0.03f) glow * HEADLIGHT_EMISSIVE_GAIN else 0f

        for (i in 0 until TrafficSimulationController.MAX_VEHICLES) {
            val visual = slots[i] ?: continue
            val wantVisible = controller.isActive(i)
            if (wantVisible != visual.inScene) {
                visual.inScene = wantVisible
                if (wantVisible) {
                    runCatching { scene.addEntities(visual.instance.entities) }
                } else {
                    runCatching { scene.removeEntities(visual.instance.entities) }
                }
            }
            if (!wantVisible) continue

            val rootTi = tm.getInstance(visual.instance.root)
            if (rootTi != 0) {
                Matrix4Util.trsRotX(
                    tx = controller.x(i),
                    ty = controller.y(i),
                    tz = controller.z(i),
                    rotXRad = controller.pitchRad(i),
                    rotYRad = controller.yawDegrees(i) * DEG_TO_RAD,
                    rotZRad = 0f,
                    out = matScratch,
                )
                tm.setTransform(rootTi, matScratch)
            }

            val spin = controller.wheelSpinRad(i)
            for (w in 0 until visual.wheels.size) {
                val wb = visual.wheels[w]
                val wTi = tm.getInstance(wb.entity)
                if (wTi != 0) {
                    Matrix4Util.trsRotX(
                        tx = wb.ox,
                        ty = wb.oy,
                        tz = wb.oz,
                        rotXRad = spin,
                        rotYRad = 0f,
                        rotZRad = 0f,
                        out = wheelMatScratch,
                    )
                    tm.setTransform(wTi, wheelMatScratch)
                }
            }

            if (abs(targetEmissive - visual.lastHeadlightEmissive) > 0.02f) {
                visual.lastHeadlightEmissive = targetEmissive
                val r = targetEmissive * 1.00f
                val g = targetEmissive * 0.94f
                val b = targetEmissive * 0.78f
                for (h in 0 until visual.headlights.size) {
                    runCatching { visual.headlights[h].setParameter("emissiveFactor", r, g, b) }
                }
            }
        }
    }

    fun destroy() {
        for (i in 0 until slots.size) {
            val visual = slots[i] ?: continue
            if (visual.inScene) {
                runCatching { scene.removeEntities(visual.instance.entities) }
                visual.inScene = false
            }
            slots[i] = null
        }
    }

    companion object {
        const val PATH_RICKSHAW = "models/vehicles/traffic_rickshaw.glb"
        const val PATH_EASYBIKE = "models/vehicles/traffic_easybike.glb"
        const val PATH_BICYCLE = "models/vehicles/traffic_bicycle.glb"

        private const val DEG_TO_RAD = (PI / 180.0).toFloat()
        private const val HEADLIGHT_EMISSIVE_GAIN = 2.8f

        private val COLOR_RICKSHAW_CRIMSON = floatArrayOf(0.76f, 0.10f, 0.15f)
        private val COLOR_RICKSHAW_EMERALD = floatArrayOf(0.08f, 0.46f, 0.24f)
        private val COLOR_EASYBIKE_TEAL = floatArrayOf(0.06f, 0.50f, 0.42f)
        private val COLOR_EASYBIKE_COBALT = floatArrayOf(0.10f, 0.30f, 0.70f)
        private val COLOR_BICYCLE_FOREST = floatArrayOf(0.08f, 0.30f, 0.16f)

        fun assetPathFor(type: TrafficVehicleType): String = when (type) {
            TrafficVehicleType.RICKSHAW -> PATH_RICKSHAW
            TrafficVehicleType.EASYBIKE -> PATH_EASYBIKE
            TrafficVehicleType.BICYCLE -> PATH_BICYCLE
        }
    }
}
