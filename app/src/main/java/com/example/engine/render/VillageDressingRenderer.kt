package com.example.engine.render

import com.example.data.db.WeatherType
import com.example.engine.atmosphere.NightLightingPlanner
import com.example.engine.world.BoatPlacement
import com.example.engine.world.ModelPlacement
import com.example.engine.world.VillageDressingLayout
import com.example.engine.world.VillageTerrainMath
import com.example.engine.world.WindowGlowPlacement
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentInstance
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders Milestone 4 rural dressing props, 2 gently bobbing wooden dingi boats, 8 bamboo
 * hanging hariken lantern posts, flush dusk-to-dawn glowing window accents (including Main House
 * L1/L2/L3 alignment), and up to 5 quality-tiered warm Filament point lights.
 */
class VillageDressingRenderer(
    private val engine: Engine,
    private val scene: Scene,
    loader: VillageAssetLoader,
    lodManager: SceneLodManager,
) {
    private val matScratch = FloatArray(16)
    private val xzScratch = FloatArray(2)

    private val boatPlacements: List<BoatPlacement> = VillageDressingLayout.dingiBoats
    private val boatInstances: List<FilamentInstance>

    private val lanternGlassMaterials = ArrayList<MaterialInstance>(8)
    private val solarLampMaterials = ArrayList<MaterialInstance>(VillageDressingLayout.solarStreetLights.size)
    private val windowGlowInstances: List<FilamentInstance>
    private val windowGlowInScene: BooleanArray
    private val windowGlowMaterials = ArrayList<MaterialInstance>(24)
    private var windowsVisible = false
    private var lastMainHouseLevel = 1
    private var activeMainHouseWindowCount = 2

    // Combined light emitter table (lanterns first, then solar street lights) sharing the 5-light pool
    private val emitterX: FloatArray
    private val emitterY: FloatArray
    private val emitterZ: FloatArray
    private val emitterIsSolar: BooleanArray
    private val emitterCount: Int

    // Up to 5 shared dynamic Filament POINT lights (LOW=0, MEDIUM=3, HIGH=5, minus bike headlight)
    private val pointLightEntities: IntArray
    private val pointLightInScene: BooleanArray
    private val assignedEmitterForSlot = IntArray(MAX_POINT_LIGHTS) { -1 }
    private val selectedLightIndices = IntArray(MAX_POINT_LIGHTS)
    private val selectedLightDistsSq = FloatArray(MAX_POINT_LIGHTS)
    private var maxAllowedPointLights: Int = 3
    private var reservedExternalLights: Int = 0
    private var lastLightFocusX: Float = Float.NaN
    private var lastLightFocusZ: Float = Float.NaN
    private var lastLightBudget: Int = -1

    private var elapsedSec: Float = 0f
    private var lastAppliedGlow: Float = -1f
    private var flickerTimer: Float = 0f

    private var pondBoatOverrideActive = false
    private var pondBoatX = 0f
    private var pondBoatY = 0f
    private var pondBoatZ = 0f
    private var pondBoatYawRad = 0f
    private var pondBoatPitchRad = 0f
    private var pondBoatRollRad = 0f

    private var canalBoatOverrideActive = false
    private var canalBoatX = 0f
    private var canalBoatY = 0f
    private var canalBoatZ = 0f
    private var canalBoatYawRad = 0f
    private var canalBoatPitchRad = 0f
    private var canalBoatRollRad = 0f

    init {
        val tm = engine.transformManager
        val rm = engine.renderableManager

        fun configureShadows(entities: IntArray, cast: Boolean, receive: Boolean) {
            for (e in entities) {
                val ri = rm.getInstance(e)
                if (ri != 0) {
                    rm.setCastShadows(ri, cast)
                    rm.setReceiveShadows(ri, receive)
                }
            }
        }

        fun placePropGroup(
            path: String,
            placements: List<ModelPlacement>,
            tier: LodTier,
            castShadows: Boolean,
        ): List<FilamentInstance> {
            if (placements.isEmpty()) return emptyList()
            val loaded = loader.loadInstanced(path, placements.size, scene, addToScene = true)
                ?: return emptyList()
            val instances = loaded.second
            for (i in placements.indices) {
                val p = placements[i]
                val inst = instances.getOrNull(i) ?: continue
                val py = VillageTerrainMath.terrainHeight(p.x, p.z) + p.yOffset
                val ti = tm.getInstance(inst.root)
                if (ti != 0) {
                    tm.setTransform(ti, Matrix4Util.trsYaw(p.x, py, p.z, p.yawDegrees, p.scale, matScratch))
                }
                configureShadows(inst.entities, cast = castShadows, receive = true)
                lodManager.registerCullable(p.x, p.z, inst.entities, tier)
            }
            return instances
        }

        // Static rural dressing props registered with distance LOD tiers
        placePropGroup("models/environment/haystack.glb", VillageDressingLayout.haystacks, LodTier.MEDIUM_PROP, castShadows = true)
        placePropGroup("models/environment/tube_well.glb", VillageDressingLayout.tubeWells, LodTier.MEDIUM_PROP, castShadows = true)
        placePropGroup("models/environment/wooden_bench.glb", VillageDressingLayout.woodenBenches, LodTier.FINE_PROP, castShadows = true)
        placePropGroup("models/environment/clay_pots.glb", VillageDressingLayout.clayPots, LodTier.FINE_PROP, castShadows = false)
        placePropGroup("models/environment/market_baskets.glb", VillageDressingLayout.marketBaskets, LodTier.FINE_PROP, castShadows = false)

        // 2 wooden dingi boats (always visible as recognizable pond/canal landmarks)
        boatInstances = loader.loadInstanced("models/environment/dingi_boat.glb", boatPlacements.size, scene, addToScene = true)
            ?.second
            ?: emptyList()
        for (i in boatInstances.indices) {
            configureShadows(boatInstances[i].entities, cast = true, receive = true)
        }
        updateBoats(0f, isRaining = false)

        // 8 bamboo hanging hariken lantern posts
        val lanterns = VillageDressingLayout.lanternPosts
        val lanternLoaded = loader.loadInstanced("models/environment/lantern_post.glb", lanterns.size, scene, addToScene = true)
        val lanternInstances = lanternLoaded?.second ?: emptyList()
        for (i in lanterns.indices) {
            val lp = lanterns[i]
            val inst = lanternInstances.getOrNull(i) ?: continue
            val py = VillageTerrainMath.terrainHeight(lp.x, lp.z)
            val ti = tm.getInstance(inst.root)
            if (ti != 0) {
                tm.setTransform(ti, Matrix4Util.trsYaw(lp.x, py, lp.z, lp.yawDegrees, 1f, matScratch))
            }
            configureShadows(inst.entities, cast = false, receive = true)
            for (mi in inst.materialInstances) {
                if (mi.name.orEmpty().contains("lantern_glass", ignoreCase = true)) {
                    lanternGlassMaterials.add(mi)
                }
            }
            lodManager.registerCullable(lp.x, lp.z, inst.entities, LodTier.MEDIUM_PROP)
        }

        // 16 solar LED street lights along main brick road & ±68m ring road
        val solarPosts = VillageDressingLayout.solarStreetLights
        val solarLoaded = runCatching {
            loader.loadInstanced("models/structures/solar_street_light.glb", solarPosts.size, scene, addToScene = true)
        }.getOrNull()
        val solarInstances = solarLoaded?.second ?: emptyList()
        for (i in solarPosts.indices) {
            val sp = solarPosts[i]
            val inst = solarInstances.getOrNull(i) ?: continue
            val py = VillageTerrainMath.terrainHeight(sp.x, sp.z) + sp.yOffset
            val ti = tm.getInstance(inst.root)
            if (ti != 0) {
                tm.setTransform(ti, Matrix4Util.trsYaw(sp.x, py, sp.z, sp.yawDegrees, sp.scale, matScratch))
            }
            configureShadows(inst.entities, cast = false, receive = true)
            for (mi in inst.materialInstances) {
                if (mi.name.orEmpty().contains("solar_lamp_glow", ignoreCase = true)) {
                    solarLampMaterials.add(mi)
                }
            }
            lodManager.registerCullable(sp.x, sp.z, inst.entities, LodTier.MEDIUM_PROP)
        }

        // Flatten all lantern globes (0, 2.22, 0.54) and solar LED diffusers (0, 4.42, 0.86)
        emitterCount = lanterns.size + solarPosts.size
        emitterX = FloatArray(emitterCount)
        emitterY = FloatArray(emitterCount)
        emitterZ = FloatArray(emitterCount)
        emitterIsSolar = BooleanArray(emitterCount)
        for (i in lanterns.indices) {
            val lp = lanterns[i]
            VillageDressingLayout.writeLocalToWorld(lp.x, lp.z, lp.yawDegrees, 0f, 0.54f, xzScratch)
            emitterX[i] = xzScratch[0]
            emitterY[i] = VillageTerrainMath.terrainHeight(lp.x, lp.z) + 2.22f
            emitterZ[i] = xzScratch[1]
            emitterIsSolar[i] = false
        }
        for (i in solarPosts.indices) {
            val sp = solarPosts[i]
            val idx = lanterns.size + i
            VillageDressingLayout.writeLocalToWorld(sp.x, sp.z, sp.yawDegrees, 0f, 0.86f, xzScratch)
            emitterX[idx] = xzScratch[0]
            emitterY[idx] = VillageTerrainMath.terrainHeight(sp.x, sp.z) + 4.42f
            emitterZ[idx] = xzScratch[1]
            emitterIsSolar[idx] = true
        }

        // Shared pool of 5 real Filament POINT lights dynamically assigned to nearest active emitters
        pointLightEntities = IntArray(MAX_POINT_LIGHTS)
        pointLightInScene = BooleanArray(MAX_POINT_LIGHTS)
        val em = EntityManager.get()
        for (i in 0 until MAX_POINT_LIGHTS) {
            val entity = em.create()
            LightManager.Builder(LightManager.Type.POINT)
                .color(
                    NightLightingPlanner.WARM_COLOR_R,
                    NightLightingPlanner.WARM_COLOR_G,
                    NightLightingPlanner.WARM_COLOR_B,
                )
                .intensity(0f)
                .position(0f, 3f, 0f)
                .falloff(NightLightingPlanner.LANTERN_FALLOFF_METERS)
                .castShadows(false)
                .build(engine, entity)
            pointLightEntities[i] = entity
            pointLightInScene[i] = false
        }

        // 11 fixed + up to 6 Main House flush emissive window glow panes (start hidden in daylight)
        val fixedCount = VillageDressingLayout.fixedWindowGlows.size
        val totalWindows = fixedCount + VillageDressingLayout.MAX_MAIN_HOUSE_WINDOWS
        val winLoaded = loader.loadInstanced("models/environment/window_glow.glb", totalWindows, scene, addToScene = false)
        windowGlowInstances = winLoaded?.second ?: emptyList()
        windowGlowInScene = BooleanArray(windowGlowInstances.size)
        for (i in 0 until fixedCount) {
            val inst = windowGlowInstances.getOrNull(i) ?: continue
            placeWindow(inst, VillageDressingLayout.fixedWindowGlows[i])
            configureShadows(inst.entities, cast = false, receive = false)
            collectWindowMaterials(inst)
        }
        for (i in fixedCount until windowGlowInstances.size) {
            val inst = windowGlowInstances[i]
            configureShadows(inst.entities, cast = false, receive = false)
            collectWindowMaterials(inst)
        }
        applyMainHouseWindowTransforms(lastMainHouseLevel)
    }

    fun applyLodProfile(profile: LodProfile) {
        maxAllowedPointLights = profile.maxNightPointLights.coerceIn(0, pointLightEntities.size)
        trimExcessPointLights()
        lastAppliedGlow = -1f
    }

    fun setReservedExternalLights(count: Int) {
        val clamped = count.coerceIn(0, 1)
        if (clamped == reservedExternalLights) return
        reservedExternalLights = clamped
        trimExcessPointLights()
        lastAppliedGlow = -1f
    }

    private fun effectivePointLightBudget(): Int =
        (maxAllowedPointLights - reservedExternalLights).coerceAtLeast(0)

    private fun trimExcessPointLights() {
        val budget = effectivePointLightBudget()
        for (i in budget until pointLightEntities.size) {
            if (pointLightInScene[i]) {
                runCatching { scene.removeEntity(pointLightEntities[i]) }
                pointLightInScene[i] = false
            }
        }
    }

    fun setMainHouseLevel(level: Int) {
        val clamped = level.coerceIn(1, 4)
        if (clamped == lastMainHouseLevel) return
        lastMainHouseLevel = clamped
        applyMainHouseWindowTransforms(clamped)
        syncWindowVisibility(windowsVisible)
    }

    fun setPondBoatOverride(
        active: Boolean,
        x: Float = 0f,
        y: Float = 0f,
        z: Float = 0f,
        yawRad: Float = 0f,
        pitchRad: Float = 0f,
        rollRad: Float = 0f,
    ) {
        pondBoatOverrideActive = active
        if (active) {
            pondBoatX = x
            pondBoatY = y
            pondBoatZ = z
            pondBoatYawRad = yawRad
            pondBoatPitchRad = pitchRad
            pondBoatRollRad = rollRad
        }
        updateBoats(elapsedSec, isRaining = false)
    }

    fun setCanalBoatOverride(
        active: Boolean,
        x: Float = 0f,
        y: Float = 0f,
        z: Float = 0f,
        yawRad: Float = 0f,
        pitchRad: Float = 0f,
        rollRad: Float = 0f,
    ) {
        canalBoatOverrideActive = active
        if (active) {
            canalBoatX = x
            canalBoatY = y
            canalBoatZ = z
            canalBoatYawRad = yawRad
            canalBoatPitchRad = pitchRad
            canalBoatRollRad = rollRad
        }
        updateBoats(elapsedSec, isRaining = false)
    }

    fun step(
        dt: Float,
        timeOfDayMinutes: Float,
        weather: WeatherType,
        isPaused: Boolean,
        forceLighting: Boolean = false,
        focusX: Float = 0f,
        focusZ: Float = 0f,
    ) {
        val clampedDt = dt.coerceIn(0f, 0.05f)
        val isRaining = weather == WeatherType.RAINY
        if (!isPaused) {
            elapsedSec += clampedDt
            updateBoats(elapsedSec, isRaining)
        }

        val baseGlow = NightLightingPlanner.computeNightGlowFactor(timeOfDayMinutes, weather)
        val active = baseGlow > NightLightingPlanner.VISIBILITY_EPSILON
        val budget = effectivePointLightBudget()
        val fdx = if (lastLightFocusX.isFinite()) focusX - lastLightFocusX else Float.MAX_VALUE
        val fdz = if (lastLightFocusZ.isFinite()) focusZ - lastLightFocusZ else Float.MAX_VALUE
        val focusMoved = active && (fdx * fdx + fdz * fdz > LIGHT_REASSIGN_DIST_SQ || budget != lastLightBudget)
        flickerTimer += clampedDt
        val glowChanged = abs(baseGlow - lastAppliedGlow) > 0.01f
        val shouldFlicker = active && !isPaused && flickerTimer >= 0.08f
        if (!forceLighting && !glowChanged && !shouldFlicker && !focusMoved) return
        if (shouldFlicker) flickerTimer = 0f
        val wasActive = windowsVisible
        lastAppliedGlow = baseGlow

        if (active != windowsVisible) {
            windowsVisible = active
            syncWindowVisibility(active)
        }

        val emissiveScale = if (active) {
            NightLightingPlanner.applyCandleFlicker(baseGlow, elapsedSec, 0f) * 2.1f
        } else {
            0f
        }
        val er = NightLightingPlanner.WARM_COLOR_R * emissiveScale
        val eg = NightLightingPlanner.WARM_COLOR_G * emissiveScale
        val eb = NightLightingPlanner.WARM_COLOR_B * emissiveScale

        // Lantern frosted glass shifts from cool daytime parchment to warm glowing amber
        val lr = 0.78f + (1.0f - 0.78f) * baseGlow
        val lg = 0.74f + (0.82f - 0.74f) * baseGlow
        val lb = 0.64f * (1f - 0.55f * baseGlow)
        for (i in 0 until lanternGlassMaterials.size) {
            val mi = lanternGlassMaterials[i]
            runCatching {
                mi.setParameter("emissiveFactor", er, eg, eb)
                mi.setParameter("baseColorFactor", lr, lg, lb, 1.0f)
            }
        }

        // Solar street light LED diffusers glow steady warm-white at night (no candle flicker)
        val solarScale = if (active) baseGlow * 2.45f else 0f
        val sr = NightLightingPlanner.SOLAR_COLOR_R * solarScale
        val sg = NightLightingPlanner.SOLAR_COLOR_G * solarScale
        val sb = NightLightingPlanner.SOLAR_COLOR_B * solarScale
        for (i in 0 until solarLampMaterials.size) {
            val mi = solarLampMaterials[i]
            runCatching {
                mi.setParameter("emissiveFactor", sr, sg, sb)
            }
        }

        if (active) {
            val alpha = (baseGlow * 0.88f).coerceIn(0.05f, 0.90f)
            for (i in 0 until windowGlowMaterials.size) {
                val mi = windowGlowMaterials[i]
                runCatching {
                    mi.setParameter("emissiveFactor", er * 0.85f, eg * 0.85f, eb * 0.85f)
                    mi.setParameter("baseColorFactor", 1.0f, 0.78f, 0.34f, alpha)
                }
            }
        }

        val lm = engine.lightManager
        if (active && (focusMoved || forceLighting || !wasActive)) {
            val chosen = NightLightingPlanner.selectNearestLights(
                focusX = focusX,
                focusZ = focusZ,
                xs = emitterX,
                zs = emitterZ,
                count = emitterCount,
                maxBudget = budget,
                outIndices = selectedLightIndices,
                outDistsSq = selectedLightDistsSq,
            )
            lastLightFocusX = focusX
            lastLightFocusZ = focusZ
            lastLightBudget = budget
            for (i in 0 until pointLightEntities.size) {
                if (i >= chosen) {
                    assignedEmitterForSlot[i] = -1
                    continue
                }
                val emitterIdx = selectedLightIndices[i]
                if (emitterIdx != assignedEmitterForSlot[i]) {
                    assignedEmitterForSlot[i] = emitterIdx
                    val inst = lm.getInstance(pointLightEntities[i])
                    if (inst != 0) {
                        lm.setPosition(inst, emitterX[emitterIdx], emitterY[emitterIdx], emitterZ[emitterIdx])
                        if (emitterIsSolar[emitterIdx]) {
                            lm.setColor(
                                inst,
                                NightLightingPlanner.SOLAR_COLOR_R,
                                NightLightingPlanner.SOLAR_COLOR_G,
                                NightLightingPlanner.SOLAR_COLOR_B,
                            )
                            lm.setFalloff(inst, NightLightingPlanner.SOLAR_FALLOFF_METERS)
                        } else {
                            lm.setColor(
                                inst,
                                NightLightingPlanner.WARM_COLOR_R,
                                NightLightingPlanner.WARM_COLOR_G,
                                NightLightingPlanner.WARM_COLOR_B,
                            )
                            lm.setFalloff(inst, NightLightingPlanner.LANTERN_FALLOFF_METERS)
                        }
                    }
                }
            }
        }

        for (i in pointLightEntities.indices) {
            val entity = pointLightEntities[i]
            val emitterIdx = assignedEmitterForSlot[i]
            val shouldEnable = active && i < budget && emitterIdx >= 0
            if (shouldEnable != pointLightInScene[i]) {
                pointLightInScene[i] = shouldEnable
                if (shouldEnable) scene.addEntity(entity) else runCatching { scene.removeEntity(entity) }
            }
            if (shouldEnable) {
                val inst = lm.getInstance(entity)
                if (inst != 0) {
                    val lumens = if (emitterIsSolar[emitterIdx]) {
                        NightLightingPlanner.computePointLightIntensityLumens(baseGlow, NightLightingPlanner.SOLAR_MAX_LUMENS)
                    } else {
                        val flickered = NightLightingPlanner.applyCandleFlicker(baseGlow, elapsedSec, i * 1.7f)
                        NightLightingPlanner.computePointLightIntensityLumens(flickered)
                    }
                    lm.setIntensity(inst, lumens)
                }
            }
        }
    }

    fun destroy() {
        val em = EntityManager.get()
        for (i in pointLightEntities.indices) {
            val entity = pointLightEntities[i]
            if (entity != 0) {
                if (pointLightInScene[i]) {
                    runCatching { scene.removeEntity(entity) }
                    pointLightInScene[i] = false
                }
                runCatching { engine.destroyEntity(entity) }
                runCatching { em.destroy(entity) }
                pointLightEntities[i] = 0
            }
        }
        lanternGlassMaterials.clear()
        solarLampMaterials.clear()
        windowGlowMaterials.clear()
    }

    private fun updateBoats(timeSec: Float, isRaining: Boolean) {
        val tm = engine.transformManager
        val amp = if (isRaining) 1.45f else 1.0f
        val count = minOf(boatInstances.size, boatPlacements.size)
        for (i in 0 until count) {
            val bp = boatPlacements[i]
            val inst = boatInstances[i]
            val ti = tm.getInstance(inst.root)
            if (ti == 0) continue
            if (i == 0 && pondBoatOverrideActive) {
                tm.setTransform(
                    ti,
                    Matrix4Util.trsRotX(
                        tx = pondBoatX,
                        ty = pondBoatY,
                        tz = pondBoatZ,
                        rotXRad = pondBoatPitchRad,
                        rotYRad = pondBoatYawRad,
                        rotZRad = pondBoatRollRad,
                        out = matScratch,
                        scale = bp.scale,
                    ),
                )
                continue
            }
            if (i == 1 && canalBoatOverrideActive) {
                tm.setTransform(
                    ti,
                    Matrix4Util.trsRotX(
                        tx = canalBoatX,
                        ty = canalBoatY,
                        tz = canalBoatZ,
                        rotXRad = canalBoatPitchRad,
                        rotYRad = canalBoatYawRad,
                        rotZRad = canalBoatRollRad,
                        out = matScratch,
                        scale = bp.scale,
                    ),
                )
                continue
            }
            val t = timeSec + bp.phaseOffset
            val bobY = sin(t * 1.45f) * 0.028f * amp
            val pitchRad = cos(t * 1.15f) * 0.022f * amp
            val rollRad = sin(t * 1.65f + 0.8f) * 0.036f * amp
            val yawRad = (bp.yawDegrees + sin(t * 0.42f) * 1.6f) * DEG_TO_RAD
            tm.setTransform(
                ti,
                Matrix4Util.trsRotX(
                    tx = bp.x,
                    ty = bp.waterY + 0.02f + bobY,
                    tz = bp.z,
                    rotXRad = pitchRad,
                    rotYRad = yawRad,
                    rotZRad = rollRad,
                    out = matScratch,
                    scale = bp.scale,
                ),
            )
        }
    }

    private fun applyMainHouseWindowTransforms(level: Int) {
        val fixedCount = VillageDressingLayout.fixedWindowGlows.size
        val mainWindows = VillageDressingLayout.mainHouseWindowGlows(level)
        activeMainHouseWindowCount = mainWindows.size.coerceAtMost(VillageDressingLayout.MAX_MAIN_HOUSE_WINDOWS)
        for (i in 0 until activeMainHouseWindowCount) {
            val inst = windowGlowInstances.getOrNull(fixedCount + i) ?: continue
            placeWindow(inst, mainWindows[i])
        }
    }

    private fun syncWindowVisibility(active: Boolean) {
        val fixedCount = VillageDressingLayout.fixedWindowGlows.size
        val visibleLimit = if (active) (fixedCount + activeMainHouseWindowCount).coerceAtMost(windowGlowInstances.size) else 0
        for (i in windowGlowInstances.indices) {
            val shouldShow = i < visibleLimit
            if (shouldShow != windowGlowInScene[i]) {
                windowGlowInScene[i] = shouldShow
                val entities = windowGlowInstances[i].entities
                if (shouldShow) scene.addEntities(entities) else runCatching { scene.removeEntities(entities) }
            }
        }
    }

    private fun placeWindow(inst: FilamentInstance, wp: WindowGlowPlacement) {
        VillageDressingLayout.writeLocalToWorld(
            wp.buildingX,
            wp.buildingZ,
            wp.buildingYawDegrees,
            wp.localX,
            wp.localZ,
            xzScratch,
        )
        val wy = VillageTerrainMath.terrainHeight(wp.buildingX, wp.buildingZ) + wp.localY
        val yaw = wp.buildingYawDegrees + wp.facingOffsetYaw
        val ti = engine.transformManager.getInstance(inst.root)
        if (ti != 0) {
            engine.transformManager.setTransform(
                ti,
                Matrix4Util.trsYaw(xzScratch[0], wy, xzScratch[1], yaw, wp.scale, matScratch),
            )
        }
    }

    private fun collectWindowMaterials(inst: FilamentInstance) {
        for (mi in inst.materialInstances) {
            if (mi.name.orEmpty().contains("window_glow", ignoreCase = true)) {
                windowGlowMaterials.add(mi)
            }
        }
    }

    companion object {
        private const val MAX_POINT_LIGHTS = 5
        private const val LIGHT_REASSIGN_DIST_SQ = 6.25f // 2.5m hysteresis
        private const val DEG_TO_RAD = (PI / 180.0).toFloat()
    }
}
