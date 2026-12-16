package com.example.engine.render

import com.example.domain.FxBurstType
import com.example.engine.world.VillageTerrainMath
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentInstance
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Zero-allocation pooled Filament renderer for Milestone 5 micro-atmosphere & game-feel FX:
 *  - Gentle continuous chimney smoke rising from the outdoor clay kitchen (-10.8, 2.75, 24.5).
 *  - Expanding water ripple rings on the pond & northern canal (ambient + rain + boat wakes).
 *  - Action particle bursts (dirt, water splash, golden sparkle, friendship heart rose).
 */
class VillageParticleRenderer(
    private val engine: Engine,
    private val scene: Scene,
    loader: VillageAssetLoader,
) {
    private val matScratch = FloatArray(16)
    private val rng = Random(5151)

    // Kitchen smoke pool
    private val smokeInstances: List<FilamentInstance>
    private val smokeMats: Array<MaterialInstance?>
    private val smokeActive = BooleanArray(MAX_SMOKE)
    private val smokeX = FloatArray(MAX_SMOKE)
    private val smokeY = FloatArray(MAX_SMOKE)
    private val smokeZ = FloatArray(MAX_SMOKE)
    private val smokeAge = FloatArray(MAX_SMOKE)
    private val smokeLife = FloatArray(MAX_SMOKE)
    private val smokeYaw = FloatArray(MAX_SMOKE)
    private var smokeEmitTimer = 0.2f

    // Water ripple pool
    private val rippleInstances: List<FilamentInstance>
    private val rippleMats: Array<MaterialInstance?>
    private val rippleActive = BooleanArray(MAX_RIPPLES)
    private val rippleX = FloatArray(MAX_RIPPLES)
    private val rippleY = FloatArray(MAX_RIPPLES)
    private val rippleZ = FloatArray(MAX_RIPPLES)
    private val rippleAge = FloatArray(MAX_RIPPLES)
    private val rippleLife = FloatArray(MAX_RIPPLES)
    private val rippleMaxScale = FloatArray(MAX_RIPPLES)
    private var ambientRippleTimer = 0.4f

    // Action particle orb pool
    private val orbInstances: List<FilamentInstance>
    private val orbMats: Array<MaterialInstance?>
    private val orbActive = BooleanArray(MAX_PARTICLES)
    private val orbX = FloatArray(MAX_PARTICLES)
    private val orbY = FloatArray(MAX_PARTICLES)
    private val orbZ = FloatArray(MAX_PARTICLES)
    private val orbVx = FloatArray(MAX_PARTICLES)
    private val orbVy = FloatArray(MAX_PARTICLES)
    private val orbVz = FloatArray(MAX_PARTICLES)
    private val orbGravity = FloatArray(MAX_PARTICLES)
    private val orbAge = FloatArray(MAX_PARTICLES)
    private val orbLife = FloatArray(MAX_PARTICLES)
    private val orbBaseScale = FloatArray(MAX_PARTICLES)

    private var maxAllowedParticles = 24
    private var maxAllowedRipples = 6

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

        smokeInstances = loader.loadInstanced("models/environment/fx_smoke_puff.glb", MAX_SMOKE, scene, addToScene = false)
            ?.second.orEmpty().also { list -> list.forEach { disableShadows(it.entities) } }
        smokeMats = Array(MAX_SMOKE) { i -> smokeInstances.getOrNull(i)?.materialInstances?.firstOrNull() }

        rippleInstances = loader.loadInstanced("models/environment/water_ripple.glb", MAX_RIPPLES, scene, addToScene = false)
            ?.second.orEmpty().also { list -> list.forEach { disableShadows(it.entities) } }
        rippleMats = Array(MAX_RIPPLES) { i -> rippleInstances.getOrNull(i)?.materialInstances?.firstOrNull() }

        orbInstances = loader.loadInstanced("models/environment/fx_particle_orb.glb", MAX_PARTICLES, scene, addToScene = false)
            ?.second.orEmpty().also { list -> list.forEach { disableShadows(it.entities) } }
        orbMats = Array(MAX_PARTICLES) { i -> orbInstances.getOrNull(i)?.materialInstances?.firstOrNull() }
    }

    fun applyLodProfile(profile: LodProfile) {
        maxAllowedParticles = profile.maxParticles.coerceIn(0, orbInstances.size)
        maxAllowedRipples = profile.maxRipples.coerceIn(0, rippleInstances.size)
        for (i in maxAllowedParticles until orbInstances.size) {
            if (orbActive[i]) {
                orbActive[i] = false
                scene.removeEntities(orbInstances[i].entities)
            }
        }
        for (i in maxAllowedRipples until rippleInstances.size) {
            if (rippleActive[i]) {
                rippleActive[i] = false
                scene.removeEntities(rippleInstances[i].entities)
            }
        }
    }

    fun spawnRipple(worldX: Float, worldZ: Float, waterY: Float = VillageTerrainMath.POND_WATER_Y, maxScale: Float = 1.65f) {
        val limit = minOf(maxAllowedRipples, rippleInstances.size)
        if (limit <= 0) return
        var slot = -1
        for (i in 0 until limit) {
            if (!rippleActive[i]) {
                slot = i
                break
            }
        }
        if (slot == -1) return
        rippleActive[slot] = true
        rippleX[slot] = worldX
        rippleY[slot] = waterY + 0.03f
        rippleZ[slot] = worldZ
        rippleAge[slot] = 0f
        rippleLife[slot] = 1.9f + rng.nextFloat() * 0.8f
        rippleMaxScale[slot] = maxScale
        scene.addEntities(rippleInstances[slot].entities)
    }

    fun spawnBurst(type: FxBurstType, worldX: Float, worldY: Float, worldZ: Float) {
        if (type == FxBurstType.SMOKE) {
            repeat(4) {
                spawnSmokePuff(
                    worldX + (rng.nextFloat() - 0.5f) * 0.45f,
                    worldY + rng.nextFloat() * 0.25f,
                    worldZ + (rng.nextFloat() - 0.5f) * 0.45f,
                )
            }
        }
        val limit = minOf(maxAllowedParticles, orbInstances.size)
        if (limit <= 0) return
        val count = when (type) {
            FxBurstType.DIRT -> 9
            FxBurstType.SPLASH -> 10
            FxBurstType.SPARKLE -> 12
            FxBurstType.HEART -> 8
            FxBurstType.SMOKE -> 4
        }
        val (r, g, b, emScale) = when (type) {
            FxBurstType.DIRT -> Quad(0.46f, 0.33f, 0.20f, 0.15f)
            FxBurstType.SPLASH -> Quad(0.60f, 0.90f, 0.98f, 0.65f)
            FxBurstType.SPARKLE -> Quad(1.0f, 0.84f, 0.28f, 2.2f)
            FxBurstType.HEART -> Quad(1.0f, 0.36f, 0.52f, 2.0f)
            FxBurstType.SMOKE -> Quad(0.86f, 0.84f, 0.80f, 0.25f)
        }
        var spawned = 0
        for (i in 0 until limit) {
            if (orbActive[i]) continue
            val angle = rng.nextFloat() * 6.283185f
            val horiz = when (type) {
                FxBurstType.HEART -> 0.45f + rng.nextFloat() * 0.75f
                FxBurstType.SPARKLE -> 0.85f + rng.nextFloat() * 1.45f
                else -> 0.70f + rng.nextFloat() * 1.25f
            }
            orbActive[i] = true
            orbX[i] = worldX + cos(angle) * 0.12f
            orbY[i] = worldY + rng.nextFloat() * 0.18f
            orbZ[i] = worldZ + sin(angle) * 0.12f
            orbVx[i] = cos(angle) * horiz
            orbVz[i] = sin(angle) * horiz
            orbVy[i] = when (type) {
                FxBurstType.HEART -> 1.25f + rng.nextFloat() * 0.85f
                FxBurstType.SPARKLE -> 1.85f + rng.nextFloat() * 1.15f
                else -> 2.10f + rng.nextFloat() * 1.30f
            }
            orbGravity[i] = when (type) {
                FxBurstType.HEART -> -1.1f
                FxBurstType.SPARKLE -> -3.8f
                else -> -8.2f
            }
            orbAge[i] = 0f
            orbLife[i] = when (type) {
                FxBurstType.HEART -> 1.15f + rng.nextFloat() * 0.35f
                FxBurstType.SPARKLE -> 0.85f + rng.nextFloat() * 0.35f
                else -> 0.60f + rng.nextFloat() * 0.30f
            }
            orbBaseScale[i] = when (type) {
                FxBurstType.HEART -> 1.15f
                FxBurstType.SPARKLE -> 1.0f
                else -> 0.85f + rng.nextFloat() * 0.35f
            }
            orbMats[i]?.let { mi ->
                runCatching {
                    mi.setParameter("baseColorFactor", r, g, b, 1.0f)
                    mi.setParameter("emissiveFactor", r * emScale, g * emScale, b * emScale)
                }
            }
            scene.addEntities(orbInstances[i].entities)
            spawned += 1
            if (spawned >= count) break
        }
    }

    fun step(dt: Float, windMultiplier: Float, isRaining: Boolean, isFrozen: Boolean) {
        if (isFrozen) return
        val clampedDt = dt.coerceIn(0f, 0.05f)
        if (clampedDt <= 0f) return
        val tm = engine.transformManager
        val wind = windMultiplier.coerceIn(0.4f, 2.2f)

        // 1. Kitchen chimney smoke emitter
        if (smokeInstances.isNotEmpty()) {
            smokeEmitTimer -= clampedDt
            if (smokeEmitTimer <= 0f) {
                smokeEmitTimer = 1.05f + rng.nextFloat() * 0.45f
                spawnSmokePuff(
                    KITCHEN_SMOKE_X + (rng.nextFloat() - 0.5f) * 0.18f,
                    KITCHEN_SMOKE_Y,
                    KITCHEN_SMOKE_Z + (rng.nextFloat() - 0.5f) * 0.18f,
                )
            }
            for (i in smokeInstances.indices) {
                if (!smokeActive[i]) continue
                smokeAge[i] += clampedDt
                val t = smokeAge[i] / smokeLife[i]
                if (t >= 1f) {
                    smokeActive[i] = false
                    scene.removeEntities(smokeInstances[i].entities)
                    continue
                }
                smokeX[i] += 0.32f * wind * clampedDt
                smokeY[i] += (0.68f - 0.18f * t) * clampedDt
                smokeZ[i] += 0.08f * wind * clampedDt
                smokeYaw[i] += 18f * clampedDt
                val scale = 0.36f + t * 1.18f
                val alpha = (1f - t) * (1f - t) * 0.42f
                val ti = tm.getInstance(smokeInstances[i].root)
                if (ti != 0) {
                    tm.setTransform(ti, Matrix4Util.trsYaw(smokeX[i], smokeY[i], smokeZ[i], smokeYaw[i], scale, matScratch))
                }
                smokeMats[i]?.let { mi ->
                    runCatching { mi.setParameter("baseColorFactor", 0.88f, 0.87f, 0.84f, alpha) }
                }
            }
        }

        // 2. Ambient water ripples (pond + northern canal)
        if (maxAllowedRipples > 0 && rippleInstances.isNotEmpty()) {
            ambientRippleTimer -= clampedDt
            if (ambientRippleTimer <= 0f) {
                ambientRippleTimer = if (isRaining) 0.32f + rng.nextFloat() * 0.25f else 1.25f + rng.nextFloat() * 0.95f
                if (rng.nextFloat() < 0.72f) {
                    val a = rng.nextFloat() * 6.283185f
                    val r = kotlin.math.sqrt(rng.nextFloat()) * 0.78f
                    val rx = VillageTerrainMath.POND_CENTER_X + cos(a) * r * VillageTerrainMath.POND_RX
                    val rz = VillageTerrainMath.POND_CENTER_Z + sin(a) * r * VillageTerrainMath.POND_RZ
                    spawnRipple(rx, rz, VillageTerrainMath.POND_WATER_Y, maxScale = if (isRaining) 1.05f else 1.75f)
                } else {
                    val rx = -20f + rng.nextFloat() * 40f
                    val rz = VillageTerrainMath.canalCenterZ(rx) + (rng.nextFloat() - 0.5f) * 2.4f
                    spawnRipple(rx, rz, VillageTerrainMath.CANAL_WATER_Y, maxScale = 1.15f)
                }
            }
            for (i in 0 until minOf(maxAllowedRipples, rippleInstances.size)) {
                if (!rippleActive[i]) continue
                rippleAge[i] += clampedDt
                val t = rippleAge[i] / rippleLife[i]
                if (t >= 1f) {
                    rippleActive[i] = false
                    scene.removeEntities(rippleInstances[i].entities)
                    continue
                }
                val scale = 0.22f + t * rippleMaxScale[i]
                val alpha = (1f - t) * 0.46f
                val ti = tm.getInstance(rippleInstances[i].root)
                if (ti != 0) {
                    tm.setTransform(ti, Matrix4Util.trsYaw(rippleX[i], rippleY[i], rippleZ[i], 0f, scale, matScratch))
                }
                rippleMats[i]?.let { mi ->
                    runCatching { mi.setParameter("baseColorFactor", 0.88f, 0.97f, 0.97f, alpha) }
                }
            }
        }

        // 3. Action particle orbs
        for (i in 0 until minOf(maxAllowedParticles, orbInstances.size)) {
            if (!orbActive[i]) continue
            orbAge[i] += clampedDt
            val t = orbAge[i] / orbLife[i]
            if (t >= 1f) {
                orbActive[i] = false
                scene.removeEntities(orbInstances[i].entities)
                continue
            }
            orbVy[i] += orbGravity[i] * clampedDt
            orbX[i] += orbVx[i] * clampedDt
            orbY[i] += orbVy[i] * clampedDt
            orbZ[i] += orbVz[i] * clampedDt
            val scale = orbBaseScale[i] * (1f - t * t).coerceAtLeast(0.08f)
            val ti = tm.getInstance(orbInstances[i].root)
            if (ti != 0) {
                tm.setTransform(ti, Matrix4Util.trsYaw(orbX[i], orbY[i], orbZ[i], orbAge[i] * 160f + i * 25f, scale, matScratch))
            }
        }
    }

    private fun spawnSmokePuff(x: Float, y: Float, z: Float) {
        if (smokeInstances.isEmpty()) return
        var slot = -1
        for (i in smokeInstances.indices) {
            if (!smokeActive[i]) {
                slot = i
                break
            }
        }
        if (slot == -1) return
        smokeActive[slot] = true
        smokeX[slot] = x
        smokeY[slot] = y
        smokeZ[slot] = z
        smokeAge[slot] = 0f
        smokeLife[slot] = 3.2f + rng.nextFloat() * 1.1f
        smokeYaw[slot] = rng.nextFloat() * 360f
        scene.addEntities(smokeInstances[slot].entities)
    }

    fun destroy() {
        for (i in smokeActive.indices) {
            smokeActive[i] = false
            smokeMats[i] = null
        }
        for (i in rippleActive.indices) {
            rippleActive[i] = false
            rippleMats[i] = null
        }
        for (i in orbActive.indices) {
            orbActive[i] = false
            orbMats[i] = null
        }
    }

    private data class Quad(val r: Float, val g: Float, val b: Float, val em: Float)

    companion object {
        const val KITCHEN_SMOKE_X = -10.8f
        const val KITCHEN_SMOKE_Y = 2.75f
        const val KITCHEN_SMOKE_Z = 24.5f

        private const val MAX_SMOKE = 10
        private const val MAX_RIPPLES = 10
        private const val MAX_PARTICLES = 40
    }
}
