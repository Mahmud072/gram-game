package com.example.engine.render

import com.example.data.db.WeatherType
import com.example.domain.BangladeshSeason
import com.example.engine.atmosphere.AtmosphereLighting
import com.example.engine.world.VillageTerrainMath
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders the Milestone 5 living Bengali sky & night ambiance:
 *  - Sun and moon traversing smoothly across the sky (inside LOW 115m far clip).
 *  - Upper-hemisphere starfield dome fading in cleanly on clear/cloudy nights.
 *  - Drifting instanced cumulus clouds tinted by time-of-day, weather, and season (extra clouds in Shorot/Borsha).
 *  - Gently pulsing night fireflies (jonaki poka) hovering around the pond, canal, and trees.
 */
class CelestialAndSkyRenderer(
    private val engine: Engine,
    private val scene: Scene,
    loader: VillageAssetLoader,
) {
    private val matScratch = FloatArray(16)

    private val sunAsset: FilamentAsset?
    private val moonAsset: FilamentAsset?
    private val starsAsset: FilamentAsset?
    private val cloudInstances: List<FilamentInstance>
    private val fireflyInstances: List<FilamentInstance>

    private val sunMaterials = ArrayList<MaterialInstance>(2)
    private val moonMaterials = ArrayList<MaterialInstance>(2)
    private val starMaterials = ArrayList<MaterialInstance>(2)
    private val cloudMaterials = ArrayList<MaterialInstance>(MAX_CLOUDS)

    private var sunVisible = false
    private var moonVisible = false
    private var starsVisible = false
    private var visibleCloudCount = 0
    private var visibleFireflyCount = 0
    private var lastCloudTintTimer = 1f
    private var lastStarAlpha = -1f
    private var lastSunGlow = -1f
    private var lastMoonGlow = -1f

    // Deterministic cloud slot properties
    private val cloudX = FloatArray(MAX_CLOUDS)
    private val cloudY = FloatArray(MAX_CLOUDS)
    private val cloudZ = FloatArray(MAX_CLOUDS)
    private val cloudScale = FloatArray(MAX_CLOUDS)
    private val cloudSpeed = FloatArray(MAX_CLOUDS)
    private val cloudYaw = FloatArray(MAX_CLOUDS)

    // Deterministic firefly anchors around pond, canal, and courtyard edge
    private val ffBaseX = FloatArray(MAX_FIREFLIES)
    private val ffBaseY = FloatArray(MAX_FIREFLIES)
    private val ffBaseZ = FloatArray(MAX_FIREFLIES)
    private val ffPhase = FloatArray(MAX_FIREFLIES)

    init {
        val rm = engine.renderableManager
        fun disableShadows(entities: IntArray) {
            for (e in entities) {
                val ri = rm.getInstance(e)
                if (ri != 0) {
                    rm.setCastShadows(ri, false)
                    rm.setReceiveShadows(ri, false)
                }
            }
        }

        sunAsset = loader.loadSingle("models/environment/sky_sun.glb", scene, addToScene = false)?.also { a ->
            disableShadows(a.renderableEntities)
            a.instance?.materialInstances?.let(sunMaterials::addAll)
        }
        moonAsset = loader.loadSingle("models/environment/sky_moon.glb", scene, addToScene = false)?.also { a ->
            disableShadows(a.renderableEntities)
            a.instance?.materialInstances?.let(moonMaterials::addAll)
        }
        starsAsset = loader.loadSingle("models/environment/sky_stars.glb", scene, addToScene = false)?.also { a ->
            disableShadows(a.renderableEntities)
            a.instance?.materialInstances?.let(starMaterials::addAll)
        }
        cloudInstances = loader.loadInstanced("models/environment/sky_cloud.glb", MAX_CLOUDS, scene, addToScene = false)
            ?.second.orEmpty().also { list ->
                for (inst in list) {
                    disableShadows(inst.entities)
                    cloudMaterials.addAll(inst.materialInstances)
                }
            }
        fireflyInstances = loader.loadInstanced("models/environment/firefly.glb", MAX_FIREFLIES, scene, addToScene = false)
            ?.second.orEmpty().also { list ->
                for (inst in list) {
                    disableShadows(inst.entities)
                }
            }

        // Seed clouds evenly across the sky box
        val rawClouds = arrayOf(
            floatArrayOf(-48f, 30f, -34f, 1.35f, 0.72f, 12f),
            floatArrayOf(-12f, 33f, -46f, 1.50f, 0.58f, 44f),
            floatArrayOf(28f, 29f, -38f, 1.25f, 0.80f, -20f),
            floatArrayOf(56f, 32f, -12f, 1.40f, 0.65f, 75f),
            floatArrayOf(-58f, 34f, 6f, 1.15f, 0.85f, -35f),
            floatArrayOf(-20f, 31f, 22f, 1.30f, 0.62f, 18f),
            floatArrayOf(18f, 35f, 28f, 1.45f, 0.55f, 105f),
            floatArrayOf(46f, 28f, 38f, 1.20f, 0.76f, -55f),
            floatArrayOf(-40f, 36f, 44f, 1.55f, 0.52f, 60f),
            floatArrayOf(4f, 32f, -10f, 1.10f, 0.88f, -10f),
            floatArrayOf(-32f, 29f, -12f, 1.28f, 0.70f, 140f),
            floatArrayOf(36f, 34f, 8f, 1.38f, 0.60f, 25f),
            floatArrayOf(-6f, 37f, 56f, 1.48f, 0.50f, -80f),
            floatArrayOf(64f, 31f, -48f, 1.22f, 0.78f, 92f),
        )
        for (i in 0 until MAX_CLOUDS) {
            val c = rawClouds[i]
            cloudX[i] = c[0]
            cloudY[i] = c[1]
            cloudZ[i] = c[2]
            cloudScale[i] = c[3]
            cloudSpeed[i] = c[4]
            cloudYaw[i] = c[5]
        }

        // Seed fireflies around pond banks, northern canal, and garden edges
        val rawFireflies = arrayOf(
            floatArrayOf(10.5f, 14.5f), floatArrayOf(14.0f, 18.2f), floatArrayOf(21.5f, 17.6f),
            floatArrayOf(27.0f, 13.8f), floatArrayOf(27.8f, 7.2f), floatArrayOf(24.0f, 2.5f),
            floatArrayOf(16.2f, 1.6f), floatArrayOf(11.0f, 3.8f), floatArrayOf(18.0f, 10.0f),
            floatArrayOf(6.2f, 11.4f), floatArrayOf(-12.0f, -13.2f), floatArrayOf(-5.5f, -13.6f),
            floatArrayOf(5.8f, -13.4f), floatArrayOf(12.5f, -14.2f), floatArrayOf(-9.0f, -19.8f),
            floatArrayOf(8.5f, -20.0f), floatArrayOf(-14.5f, 16.0f), floatArrayOf(6.8f, 23.0f),
            floatArrayOf(-5.2f, 12.2f), floatArrayOf(2.5f, 12.5f),
        )
        for (i in 0 until MAX_FIREFLIES) {
            val fx = rawFireflies[i][0]
            val fz = rawFireflies[i][1]
            val ground = maxOf(VillageTerrainMath.terrainHeight(fx, fz), VillageTerrainMath.POND_WATER_Y)
            ffBaseX[i] = fx
            ffBaseY[i] = ground + 0.95f + (i % 4) * 0.34f
            ffBaseZ[i] = fz
            ffPhase[i] = i * 1.13f
        }
    }

    fun step(
        dt: Float,
        timeSec: Float,
        timeOfDayMinutes: Float,
        weather: WeatherType,
        season: BangladeshSeason,
        lighting: AtmosphereLighting,
        camX: Float,
        camY: Float,
        camZ: Float,
        windMultiplier: Float,
        lodProfile: LodProfile,
        isFrozen: Boolean,
    ) {
        val tm = engine.transformManager
        val stepDt = if (isFrozen) 0f else dt.coerceIn(0f, 0.05f)

        // 1. Sun
        val sun = sunAsset
        if (sun != null) {
            val showSun = lighting.dayFraction in 0.01f..0.99f && lighting.sunDirY < -0.04f && weather != WeatherType.RAINY
            if (showSun != sunVisible) {
                sunVisible = showSun
                if (showSun) scene.addEntities(sun.entities) else scene.removeEntities(sun.entities)
            }
            if (showSun) {
                val sx = camX - lighting.sunDirX * CELESTIAL_DIST
                val sy = camY - lighting.sunDirY * CELESTIAL_DIST
                val sz = camZ - lighting.sunDirZ * CELESTIAL_DIST
                val ti = tm.getInstance(sun.root)
                if (ti != 0) {
                    val glowScale = if (lighting.dayFraction < 0.14f || lighting.dayFraction > 0.86f) 1.24f else 1.0f
                    tm.setTransform(ti, Matrix4Util.trsYaw(sx, sy, sz, 0f, glowScale, matScratch))
                }
                val glow = if (weather == WeatherType.CLOUDY) 1.65f else 3.25f
                if (kotlin.math.abs(glow - lastSunGlow) > 0.08f) {
                    lastSunGlow = glow
                    val r = lighting.sunColorR * glow
                    val g = lighting.sunColorG * glow
                    val b = lighting.sunColorB * glow * 0.92f
                    for (mi in sunMaterials) {
                        runCatching { mi.setParameter("emissiveFactor", r, g, b) }
                    }
                }
            }
        }

        // 2. Moon
        val moon = moonAsset
        if (moon != null) {
            val showMoon = lighting.dayFraction !in 0.03f..0.97f && weather != WeatherType.RAINY
            if (showMoon != moonVisible) {
                moonVisible = showMoon
                if (showMoon) scene.addEntities(moon.entities) else scene.removeEntities(moon.entities)
            }
            if (showMoon) {
                val m = ((timeOfDayMinutes % 1440f) + 1440f) % 1440f
                val hour = m / 60f
                val nightHours = if (hour >= 18f) hour - 18f else hour + 6f
                val nf = (nightHours / 12f).coerceIn(0f, 1f)
                val elev = sin(nf * PI.toFloat()) * 1.02f + 0.18f
                val azim = (nf - 0.5f) * PI.toFloat() * 0.92f
                val dx = -sin(azim) * cos(elev)
                val dy = sin(elev)
                val dz = -0.32f
                val len = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-4f)
                val mx = camX + (dx / len) * (CELESTIAL_DIST - 2f)
                val my = camY + (dy / len) * (CELESTIAL_DIST - 2f)
                val mz = camZ + (dz / len) * (CELESTIAL_DIST - 2f)
                val ti = tm.getInstance(moon.root)
                if (ti != 0) {
                    tm.setTransform(ti, Matrix4Util.trsYaw(mx, my, mz, 0f, 1f, matScratch))
                }
                val glow = if (weather == WeatherType.CLOUDY) 1.35f else 2.85f
                if (kotlin.math.abs(glow - lastMoonGlow) > 0.08f) {
                    lastMoonGlow = glow
                    for (mi in moonMaterials) {
                        runCatching { mi.setParameter("emissiveFactor", 0.86f * glow, 0.92f * glow, 1.0f * glow) }
                    }
                }
            }
        }

        // 3. Stars
        val stars = starsAsset
        if (stars != null) {
            val showStars = lighting.starAlpha > 0.06f
            if (showStars != starsVisible) {
                starsVisible = showStars
                if (showStars) scene.addEntities(stars.entities) else scene.removeEntities(stars.entities)
            }
            if (showStars) {
                val ti = tm.getInstance(stars.root)
                if (ti != 0) {
                    tm.setTransform(ti, Matrix4Util.trsYaw(camX, camY, camZ, timeSec * 0.22f, 1f, matScratch))
                }
                if (kotlin.math.abs(lighting.starAlpha - lastStarAlpha) > 0.04f) {
                    lastStarAlpha = lighting.starAlpha
                    val s = lighting.starAlpha * 2.9f
                    for (mi in starMaterials) {
                        runCatching { mi.setParameter("emissiveFactor", s, s * 0.98f, s * 1.02f) }
                    }
                }
            }
        }

        // 4. Drifting clouds
        val weatherTarget = when (weather) {
            WeatherType.SUNNY -> if (season == BangladeshSeason.SHOROT) 11 else 7
            WeatherType.CLOUDY -> 11
            WeatherType.RAINY -> 14
        }
        val targetClouds = minOf(cloudInstances.size, lodProfile.maxClouds, weatherTarget).coerceAtLeast(0)
        if (targetClouds != visibleCloudCount) {
            if (targetClouds > visibleCloudCount) {
                for (i in visibleCloudCount until targetClouds) {
                    scene.addEntities(cloudInstances[i].entities)
                }
            } else {
                for (i in targetClouds until visibleCloudCount) {
                    scene.removeEntities(cloudInstances[i].entities)
                }
            }
            visibleCloudCount = targetClouds
        }
        val drift = windMultiplier.coerceIn(0.4f, 2.2f)
        for (i in 0 until visibleCloudCount) {
            cloudX[i] += cloudSpeed[i] * drift * stepDt
            if (cloudX[i] > CLOUD_WRAP) cloudX[i] = -CLOUD_WRAP
            val bob = sin(timeSec * 0.28f + i * 0.9f) * 0.25f
            val ti = tm.getInstance(cloudInstances[i].root)
            if (ti != 0) {
                tm.setTransform(
                    ti,
                    Matrix4Util.trsYaw(cloudX[i], cloudY[i] + bob, cloudZ[i], cloudYaw[i], cloudScale[i], matScratch),
                )
            }
        }
        lastCloudTintTimer += dt
        if (visibleCloudCount > 0 && lastCloudTintTimer >= 0.30f) {
            lastCloudTintTimer = 0f
            val cr = lighting.cloudTintR
            val cg = lighting.cloudTintG
            val cb = lighting.cloudTintB
            val alpha = when (weather) {
                WeatherType.SUNNY -> if (season == BangladeshSeason.SHOROT) 0.92f else 0.82f
                WeatherType.CLOUDY -> 0.90f
                WeatherType.RAINY -> 0.94f
            }
            for (mi in cloudMaterials) {
                runCatching {
                    mi.setParameter("baseColorFactor", cr, cg, cb, alpha)
                    mi.setParameter("emissiveFactor", cr * 0.52f, cg * 0.52f, cb * 0.54f)
                }
            }
        }

        // 5. Night fireflies
        val targetFireflies = if (lighting.starAlpha > 0.14f && !lighting.isRaining) {
            minOf(fireflyInstances.size, lodProfile.maxFireflies).coerceAtLeast(0)
        } else {
            0
        }
        if (targetFireflies != visibleFireflyCount) {
            if (targetFireflies > visibleFireflyCount) {
                for (i in visibleFireflyCount until targetFireflies) {
                    scene.addEntities(fireflyInstances[i].entities)
                }
            } else {
                for (i in targetFireflies until visibleFireflyCount) {
                    scene.removeEntities(fireflyInstances[i].entities)
                }
            }
            visibleFireflyCount = targetFireflies
        }
        for (i in 0 until visibleFireflyCount) {
            val ph = ffPhase[i]
            val fx = ffBaseX[i] + sin(timeSec * 0.85f + ph) * 1.15f
            val fy = ffBaseY[i] + sin(timeSec * 1.55f + ph * 1.7f) * 0.42f
            val fz = ffBaseZ[i] + cos(timeSec * 0.72f + ph * 1.3f) * 1.05f
            val pulse = (0.45f + 0.80f * (0.5f + 0.5f * sin(timeSec * 3.4f + ph * 2.1f))) * lighting.starAlpha
            val ti = tm.getInstance(fireflyInstances[i].root)
            if (ti != 0) {
                tm.setTransform(ti, Matrix4Util.trsYaw(fx, fy, fz, timeSec * 40f + i * 30f, pulse.coerceIn(0.15f, 1.3f), matScratch))
            }
        }
    }

    fun destroy() {
        sunMaterials.clear()
        moonMaterials.clear()
        starMaterials.clear()
        cloudMaterials.clear()
        sunVisible = false
        moonVisible = false
        starsVisible = false
        visibleCloudCount = 0
        visibleFireflyCount = 0
    }

    companion object {
        private const val MAX_CLOUDS = 14
        private const val MAX_FIREFLIES = 20
        private const val CELESTIAL_DIST = 88f
        private const val CLOUD_WRAP = 76f
    }
}
