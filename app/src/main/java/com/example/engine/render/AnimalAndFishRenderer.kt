package com.example.engine.render

import com.example.data.db.AnimalEntity
import com.example.data.db.AnimalType
import com.example.domain.AnimalZones
import com.example.domain.LivestockBalance
import com.example.domain.LivestockGrowthEngine
import com.example.engine.world.VillageTerrainMath
import com.google.android.filament.Engine
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Renders chickens, ducks, cows, and pond fish using pre-allocated instanced Filament pools
 * with zero per-frame heap allocations. All wandering/swimming bounds are verified clear of
 * shelter colliders, signposts, trees, and deep water.
 */
class AnimalAndFishRenderer(
    private val engine: Engine,
    private val scene: Scene,
    loader: VillageAssetLoader,
) {
    private val matScratch = FloatArray(16)
    private var rngState: Int = 0x5A3C9E17

    private class LandFlockPool(
        val instances: List<FilamentInstance>,
        val centerX: Float,
        val centerZ: Float,
        val radiusX: Float,
        val radiusZ: Float,
        val walkSpeed: Float,
        val hopAmplitude: Float,
        val minWaitSec: Float,
        val maxWaitSec: Float,
    ) {
        val capacity = instances.size
        var activeCount: Int = 0
        val x = FloatArray(capacity)
        val z = FloatArray(capacity)
        val yaw = FloatArray(capacity)
        val targetX = FloatArray(capacity)
        val targetZ = FloatArray(capacity)
        val waitTimer = FloatArray(capacity)
        val phase = FloatArray(capacity)
        var pendingDt: Float = 0f
        var feedRushTimer: Float = 0f
        var feedTargetX: Float = centerX
        var feedTargetZ: Float = centerZ
    }

    private val chickens: LandFlockPool
    private val ducks: LandFlockPool
    private val cows: LandFlockPool

    private val fishInstances: List<FilamentInstance>
    private var activeFishCount: Int = 0
    private var fishPendingDt: Float = 0f
    private var fishProgress: Float = 0f
    private var fishReady: Boolean = false
    private var fishFeedTimer: Float = 0f
    private var fishFeedX: Float = POND_FEED_X
    private var fishFeedZ: Float = POND_FEED_Z
    private var fishFeedRippleTimer: Float = 0f
    private val fishAngle = FloatArray(LivestockBalance.POND_BATCH_FISH_COUNT)
    private val fishRadiusScale = FloatArray(LivestockBalance.POND_BATCH_FISH_COUNT)
    private val fishSpeed = FloatArray(LivestockBalance.POND_BATCH_FISH_COUNT)
    private val fishPhase = FloatArray(LivestockBalance.POND_BATCH_FISH_COUNT)
    private val fishDepthOffset = FloatArray(LivestockBalance.POND_BATCH_FISH_COUNT)

    private var poultryFeedVisible: Boolean = false
    private var cowHayVisible: Boolean = false
    private var fishFeedVisible: Boolean = false
    private val poultryFeedProp: FilamentAsset?
    private val cowHayProp: FilamentAsset?
    private val fishFeedProp: FilamentAsset?

    init {
        val rm = engine.renderableManager

        fun loadPool(path: String, count: Int, castShadows: Boolean): List<FilamentInstance> {
            val loaded = loader.loadInstanced(path, count, scene, addToScene = false) ?: return emptyList()
            for (inst in loaded.second) {
                for (entity in inst.entities) {
                    val ri = rm.getInstance(entity)
                    if (ri != 0) {
                        rm.setCastShadows(ri, castShadows)
                        rm.setReceiveShadows(ri, true)
                    }
                }
            }
            return loaded.second
        }

        chickens = LandFlockPool(
            instances = loadPool("models/animals/chicken.glb", LivestockBalance.MAX_CHICKEN_SHELTER_CAPACITY, castShadows = true),
            centerX = 10.6f,
            centerZ = 19.0f,
            radiusX = 1.8f,
            radiusZ = 1.1f,
            walkSpeed = 0.65f,
            hopAmplitude = 0.032f,
            minWaitSec = 1.5f,
            maxWaitSec = 4.0f,
        )
        ducks = LandFlockPool(
            instances = loadPool("models/animals/duck.glb", LivestockBalance.MAX_CHICKEN_SHELTER_CAPACITY, castShadows = true),
            centerX = 10.6f,
            centerZ = 19.0f,
            radiusX = 1.8f,
            radiusZ = 1.1f,
            walkSpeed = 0.58f,
            hopAmplitude = 0.022f,
            minWaitSec = 1.8f,
            maxWaitSec = 4.4f,
        )
        cows = LandFlockPool(
            instances = loadPool("models/animals/cow.glb", LivestockBalance.MAX_COW_SHED_CAPACITY, castShadows = true),
            centerX = 17.2f,
            centerZ = 20.7f,
            radiusX = 1.8f,
            radiusZ = 1.0f,
            walkSpeed = 0.40f,
            hopAmplitude = 0.012f,
            minWaitSec = 3.0f,
            maxWaitSec = 7.0f,
        )

        initFlock(chickens)
        initFlock(ducks)
        initFlock(cows)

        fishInstances = loadPool("models/animals/pond_fish.glb", LivestockBalance.POND_BATCH_FISH_COUNT, castShadows = false)
        for (i in 0 until LivestockBalance.POND_BATCH_FISH_COUNT) {
            fishAngle[i] = (i.toFloat() / LivestockBalance.POND_BATCH_FISH_COUNT) * TWO_PI
            fishRadiusScale[i] = 0.42f + 0.52f * ((i * 37 % 10) / 10f)
            fishSpeed[i] = (if (i % 2 == 0) 1f else -1f) * (0.20f + 0.045f * i)
            fishPhase[i] = i * 1.15f
            fishDepthOffset[i] = (i % 3) * 0.025f
        }

        fun loadProp(path: String): FilamentAsset? {
            val loaded = runCatching { loader.loadSingle(path, scene, addToScene = false) }.getOrNull() ?: return null
            for (entity in loaded.renderableEntities) {
                val ri = rm.getInstance(entity)
                if (ri != 0) {
                    rm.setCastShadows(ri, false)
                    rm.setReceiveShadows(ri, true)
                }
            }
            return loaded
        }
        poultryFeedProp = loadProp("models/props/prop_feed_scatter.glb")
        cowHayProp = loadProp("models/props/prop_hay_bundle.glb")
        fishFeedProp = loadProp("models/props/prop_feed_scatter.glb")
    }

    fun syncAnimals(animals: List<AnimalEntity>) {
        var chickenCount = 0
        var duckCount = 0
        var cowCount = 0
        var pondBatch: AnimalEntity? = null
        for (animal in animals) {
            when (animal.animalType) {
                AnimalType.CHICKEN -> chickenCount += 1
                AnimalType.DUCK -> duckCount += 1
                AnimalType.COW -> cowCount += 1
                AnimalType.POND_FISH_BATCH -> pondBatch = animal
            }
        }
        updateFlockVisibility(chickens, chickenCount)
        updateFlockVisibility(ducks, duckCount)
        updateFlockVisibility(cows, cowCount)

        val desiredFish = pondBatch?.quantity?.coerceIn(0, fishInstances.size) ?: 0
        fishProgress = pondBatch?.let { LivestockGrowthEngine.progressFraction(it) } ?: 0f
        fishReady = pondBatch?.productionReady == true
        if (desiredFish > activeFishCount) {
            for (i in activeFishCount until desiredFish) {
                scene.addEntities(fishInstances[i].entities)
            }
        } else if (desiredFish < activeFishCount) {
            for (i in desiredFish until activeFishCount) {
                scene.removeEntities(fishInstances[i].entities)
            }
        }
        activeFishCount = desiredFish
        if (activeFishCount > 0) {
            stepFish(0f, null)
        }
    }

    fun triggerFeedRush(zoneId: String, targetX: Float, targetZ: Float) {
        if (zoneId == AnimalZones.COW_SHED) {
            assignFeedTargets(cows, targetX, targetZ, minFanRadius = 0.50f, maxFanRadius = 0.72f)
            val cx = cows.feedTargetX
            val cz = cows.feedTargetZ
            showPropAt(cowHayProp, cx, VillageTerrainMath.terrainHeight(cx, cz), cz, 18f, cowHayVisible) {
                cowHayVisible = it
            }
        } else {
            assignFeedTargets(chickens, targetX, targetZ, minFanRadius = 0.25f, maxFanRadius = 0.68f)
            assignFeedTargets(ducks, targetX, targetZ, minFanRadius = 0.25f, maxFanRadius = 0.68f)
            val cx = chickens.feedTargetX
            val cz = chickens.feedTargetZ
            showPropAt(poultryFeedProp, cx, VillageTerrainMath.terrainHeight(cx, cz) + 0.01f, cz, 0f, poultryFeedVisible) {
                poultryFeedVisible = it
            }
        }
    }

    fun triggerFishFeedSwarm(targetX: Float, targetZ: Float) {
        val rawX = if (targetX.isFinite()) targetX else POND_FEED_X
        val rawZ = if (targetZ.isFinite()) targetZ else POND_FEED_Z
        val nx = (rawX - VillageTerrainMath.POND_CENTER_X) / VillageTerrainMath.POND_RX
        val nz = (rawZ - VillageTerrainMath.POND_CENTER_Z) / VillageTerrainMath.POND_RZ
        val ratio = hypot(nx, nz)
        if (ratio > 0.72f && ratio.isFinite() && ratio > 1e-4f) {
            val scale = 0.72f / ratio
            fishFeedX = VillageTerrainMath.POND_CENTER_X + nx * scale * VillageTerrainMath.POND_RX
            fishFeedZ = VillageTerrainMath.POND_CENTER_Z + nz * scale * VillageTerrainMath.POND_RZ
        } else {
            fishFeedX = rawX
            fishFeedZ = rawZ
        }
        fishFeedTimer = FEED_RUSH_DURATION_SEC
        fishFeedRippleTimer = 0.10f
        showPropAt(
            fishFeedProp,
            fishFeedX,
            VillageTerrainMath.POND_WATER_Y + 0.015f,
            fishFeedZ,
            24f,
            fishFeedVisible,
        ) {
            fishFeedVisible = it
        }
    }

    private fun assignFeedTargets(
        pool: LandFlockPool,
        targetX: Float,
        targetZ: Float,
        minFanRadius: Float,
        maxFanRadius: Float,
    ) {
        val rawX = if (targetX.isFinite()) targetX else pool.centerX
        val rawZ = if (targetZ.isFinite()) targetZ else pool.centerZ
        val nx = (rawX - pool.centerX) / pool.radiusX
        val nz = (rawZ - pool.centerZ) / pool.radiusZ
        val distRatio = hypot(nx, nz)
        val cx = if (distRatio > 0.72f && distRatio.isFinite()) {
            pool.centerX + (nx / distRatio) * pool.radiusX * 0.72f
        } else {
            rawX
        }
        val cz = if (distRatio > 0.72f && distRatio.isFinite()) {
            pool.centerZ + (nz / distRatio) * pool.radiusZ * 0.72f
        } else {
            rawZ
        }
        pool.feedTargetX = cx
        pool.feedTargetZ = cz
        pool.feedRushTimer = FEED_RUSH_DURATION_SEC
        val denom = pool.activeCount.coerceAtLeast(1).toFloat()
        for (i in 0 until pool.capacity) {
            val angle = (i.toFloat() / denom) * TWO_PI + nextFloat01() * 0.45f
            val r = minFanRadius + (maxFanRadius - minFanRadius) * nextFloat01()
            var tx = cx + cos(angle) * r
            var tz = cz + sin(angle) * r
            val enx = (tx - pool.centerX) / pool.radiusX
            val enz = (tz - pool.centerZ) / pool.radiusZ
            val er = hypot(enx, enz)
            if (er > 0.94f && er.isFinite()) {
                val s = 0.94f / er
                tx = pool.centerX + enx * s * pool.radiusX
                tz = pool.centerZ + enz * s * pool.radiusZ
            }
            pool.targetX[i] = tx
            pool.targetZ[i] = tz
            pool.waitTimer[i] = 0f
        }
    }

    private fun showPropAt(
        asset: FilamentAsset?,
        x: Float,
        y: Float,
        z: Float,
        yawDeg: Float,
        wasVisible: Boolean,
        setVisible: (Boolean) -> Unit,
    ) {
        if (asset == null) return
        val ti = engine.transformManager.getInstance(asset.root)
        if (ti != 0) {
            engine.transformManager.setTransform(ti, Matrix4Util.trsYaw(x, y, z, yawDeg, 1f, matScratch))
        }
        if (!wasVisible) {
            scene.addEntities(asset.entities)
            setVisible(true)
        }
    }

    private fun hideProp(asset: FilamentAsset?, wasVisible: Boolean, setVisible: (Boolean) -> Unit) {
        if (asset == null || !wasVisible) return
        scene.removeEntities(asset.entities)
        setVisible(false)
    }

    fun stepAnimation(
        dt: Float,
        cameraX: Float = 0f,
        cameraZ: Float = 0f,
        frameTick: Int = 0,
        lodProfile: LodProfile? = null,
        onFeedRipple: ((Float, Float) -> Unit)? = null,
    ) {
        val clampedDt = dt.coerceIn(0.0f, 0.05f)
        if (chickens.activeCount > 0) {
            stepFlockThrottled(chickens, clampedDt, cameraX, cameraZ, frameTick, lodProfile)
        } else if (chickens.feedRushTimer > 0f) {
            chickens.feedRushTimer = (chickens.feedRushTimer - clampedDt).coerceAtLeast(0f)
        }
        if (ducks.activeCount > 0) {
            stepFlockThrottled(ducks, clampedDt, cameraX, cameraZ, frameTick + 1, lodProfile)
        } else if (ducks.feedRushTimer > 0f) {
            ducks.feedRushTimer = (ducks.feedRushTimer - clampedDt).coerceAtLeast(0f)
        }
        if (cows.activeCount > 0) {
            stepFlockThrottled(cows, clampedDt, cameraX, cameraZ, frameTick + 2, lodProfile)
        } else if (cows.feedRushTimer > 0f) {
            cows.feedRushTimer = (cows.feedRushTimer - clampedDt).coerceAtLeast(0f)
        }

        if (poultryFeedVisible && chickens.feedRushTimer <= 0f && ducks.feedRushTimer <= 0f) {
            hideProp(poultryFeedProp, true) { poultryFeedVisible = it }
        }
        if (cowHayVisible && cows.feedRushTimer <= 0f) {
            hideProp(cowHayProp, true) { cowHayVisible = it }
        }

        if (activeFishCount > 0) {
            fishPendingDt += clampedDt
            val skip = if (lodProfile != null && fishFeedTimer <= 0f) {
                val dx = VillageTerrainMath.POND_CENTER_X - cameraX
                val dz = VillageTerrainMath.POND_CENTER_Z - cameraZ
                VillageLodPolicy.shouldSkipAnimationFrame(dx * dx + dz * dz, frameTick + 3, lodProfile)
            } else {
                false
            }
            if (!skip) {
                val stepDt = fishPendingDt.coerceAtMost(0.10f)
                fishPendingDt = 0f
                stepFish(stepDt, onFeedRipple)
            }
        } else if (fishFeedTimer > 0f) {
            fishFeedTimer = (fishFeedTimer - clampedDt).coerceAtLeast(0f)
        }
        if (fishFeedVisible && fishFeedTimer <= 0f) {
            hideProp(fishFeedProp, true) { fishFeedVisible = it }
        }
    }

    private fun stepFlockThrottled(
        pool: LandFlockPool,
        clampedDt: Float,
        cameraX: Float,
        cameraZ: Float,
        tick: Int,
        lodProfile: LodProfile?,
    ) {
        pool.pendingDt += clampedDt
        if (lodProfile != null && pool.feedRushTimer <= 0f) {
            val dx = pool.centerX - cameraX
            val dz = pool.centerZ - cameraZ
            if (VillageLodPolicy.shouldSkipAnimationFrame(dx * dx + dz * dz, tick, lodProfile)) {
                return
            }
        }
        val stepDt = pool.pendingDt.coerceAtMost(0.10f)
        pool.pendingDt = 0f
        stepFlock(pool, stepDt)
    }

    private fun initFlock(pool: LandFlockPool) {
        for (i in 0 until pool.capacity) {
            val angle = (i.toFloat() / pool.capacity.coerceAtLeast(1)) * TWO_PI
            val r = 0.32f + 0.55f * nextFloat01()
            pool.x[i] = pool.centerX + cos(angle) * pool.radiusX * r
            pool.z[i] = pool.centerZ + sin(angle) * pool.radiusZ * r
            pool.targetX[i] = pool.x[i]
            pool.targetZ[i] = pool.z[i]
            pool.yaw[i] = nextFloat01() * 360f
            pool.waitTimer[i] = 0.4f + nextFloat01() * pool.maxWaitSec
            pool.phase[i] = nextFloat01() * TWO_PI
            writeLandTransform(pool, i, 0f)
        }
    }

    private fun updateFlockVisibility(pool: LandFlockPool, desiredRaw: Int) {
        val desired = desiredRaw.coerceIn(0, pool.capacity)
        if (desired > pool.activeCount) {
            for (i in pool.activeCount until desired) {
                writeLandTransform(pool, i, 0f)
                scene.addEntities(pool.instances[i].entities)
            }
        } else if (desired < pool.activeCount) {
            for (i in desired until pool.activeCount) {
                scene.removeEntities(pool.instances[i].entities)
            }
        }
        pool.activeCount = desired
    }

    private fun stepFlock(pool: LandFlockPool, dt: Float) {
        val rushing = pool.feedRushTimer > 0f
        if (rushing) {
            pool.feedRushTimer = (pool.feedRushTimer - dt).coerceAtLeast(0f)
        }
        val speed = if (rushing) pool.walkSpeed * 1.95f else pool.walkSpeed
        for (i in 0 until pool.activeCount) {
            if (pool.waitTimer[i] > 0f) {
                pool.waitTimer[i] -= dt
                pool.phase[i] += dt * if (rushing) 3.8f else 1.8f
                if (pool.waitTimer[i] <= 0f) {
                    if (rushing) {
                        val angle = nextFloat01() * TWO_PI
                        val r = 0.20f + nextFloat01() * 0.42f
                        var tx = pool.feedTargetX + cos(angle) * r
                        var tz = pool.feedTargetZ + sin(angle) * r
                        val enx = (tx - pool.centerX) / pool.radiusX
                        val enz = (tz - pool.centerZ) / pool.radiusZ
                        val er = hypot(enx, enz)
                        if (er > 0.94f && er.isFinite()) {
                            val s = 0.94f / er
                            tx = pool.centerX + enx * s * pool.radiusX
                            tz = pool.centerZ + enz * s * pool.radiusZ
                        }
                        pool.targetX[i] = tx
                        pool.targetZ[i] = tz
                    } else {
                        val angle = nextFloat01() * TWO_PI
                        val r = sqrt(nextFloat01()) * 0.94f
                        pool.targetX[i] = pool.centerX + cos(angle) * pool.radiusX * r
                        pool.targetZ[i] = pool.centerZ + sin(angle) * pool.radiusZ * r
                    }
                }
                val peckBob = if (rushing) abs(sin(pool.phase[i])) * pool.hopAmplitude * 0.9f else 0f
                writeLandTransform(pool, i, peckBob)
            } else {
                val dx = pool.targetX[i] - pool.x[i]
                val dz = pool.targetZ[i] - pool.z[i]
                val dist = hypot(dx, dz)
                val step = speed * dt
                if (dist <= step + 0.05f) {
                    pool.x[i] = pool.targetX[i]
                    pool.z[i] = pool.targetZ[i]
                    pool.waitTimer[i] = if (rushing) {
                        0.25f + nextFloat01() * 0.25f
                    } else {
                        pool.minWaitSec + nextFloat01() * (pool.maxWaitSec - pool.minWaitSec)
                    }
                    if (rushing) {
                        val fdx = pool.feedTargetX - pool.x[i]
                        val fdz = pool.feedTargetZ - pool.z[i]
                        if (hypot(fdx, fdz) > 0.04f) {
                            pool.yaw[i] = atan2(fdx, fdz) * RAD_TO_DEG
                        }
                    }
                    writeLandTransform(pool, i, 0f)
                } else {
                    val nx = dx / dist
                    val nz = dz / dist
                    pool.x[i] += nx * step
                    pool.z[i] += nz * step
                    val desiredYaw = atan2(nx, nz) * RAD_TO_DEG
                    pool.yaw[i] = lerpAngle(pool.yaw[i], desiredYaw, (dt * if (rushing) 10.0f else 6.0f).coerceAtMost(1f))
                    pool.phase[i] += dt * if (rushing) 14.0f else 9.5f
                    val bob = abs(sin(pool.phase[i])) * pool.hopAmplitude
                    writeLandTransform(pool, i, bob)
                }
            }
        }
    }

    private fun writeLandTransform(pool: LandFlockPool, index: Int, bobY: Float) {
        val inst = pool.instances.getOrNull(index) ?: return
        val ti = engine.transformManager.getInstance(inst.root)
        if (ti == 0) return
        val px = pool.x[index]
        val pz = pool.z[index]
        val py = VillageTerrainMath.terrainHeight(px, pz) + bobY
        engine.transformManager.setTransform(
            ti,
            Matrix4Util.trsYaw(px, py, pz, pool.yaw[index], 1f, matScratch),
        )
    }

    private fun stepFish(dt: Float, onFeedRipple: ((Float, Float) -> Unit)?) {
        val tm = engine.transformManager
        val scale = 0.62f + 0.56f * fishProgress
        val isSwarming = fishFeedTimer > 0f
        if (isSwarming && dt > 0f) {
            fishFeedTimer = (fishFeedTimer - dt).coerceAtLeast(0f)
            fishFeedRippleTimer -= dt
            if (fishFeedRippleTimer <= 0f) {
                fishFeedRippleTimer = 0.65f
                val rx = fishFeedX + (nextFloat01() - 0.5f) * 0.7f
                val rz = fishFeedZ + (nextFloat01() - 0.5f) * 0.7f
                onFeedRipple?.invoke(rx, rz)
            }
        }
        val swarmBlend = if (isSwarming) {
            val fadeOut = (fishFeedTimer / 0.85f).coerceIn(0f, 1f)
            val fadeIn = ((FEED_RUSH_DURATION_SEC - fishFeedTimer) / 0.55f).coerceIn(0f, 1f)
            fadeIn * fadeOut
        } else {
            0f
        }
        val speedBoost = (if (fishReady) 1.35f else 1.0f) * (1f + 1.1f * swarmBlend)
        for (i in 0 until activeFishCount) {
            val inst = fishInstances.getOrNull(i) ?: continue
            val ti = tm.getInstance(inst.root)
            if (ti == 0) continue

            fishAngle[i] += fishSpeed[i] * speedBoost * dt
            fishPhase[i] += dt * if (isSwarming) 7.8f else if (fishReady) 6.5f else 4.2f

            val a = fishAngle[i]
            val rx = POND_SWIM_RX * fishRadiusScale[i]
            val rz = POND_SWIM_RZ * fishRadiusScale[i]
            val wobble = sin(fishPhase[i]) * 0.22f
            val basePx = VillageTerrainMath.POND_CENTER_X + cos(a) * rx
            val basePz = VillageTerrainMath.POND_CENTER_Z + sin(a) * rz + wobble

            val swarmR = 0.28f + 0.60f * fishRadiusScale[i]
            val swarmPx = fishFeedX + cos(a * 1.4f) * swarmR
            val swarmPz = fishFeedZ + sin(a * 1.4f) * swarmR

            val px = basePx + (swarmPx - basePx) * swarmBlend
            val pz = basePz + (swarmPz - basePz) * swarmBlend

            // Analytic ellipse tangent for smooth +Z heading with gentle tail-sway
            val dirSign = if (fishSpeed[i] >= 0f) 1f else -1f
            val baseTx = -sin(a) * rx * dirSign
            val baseTz = cos(a) * rz * dirSign
            val swarmTx = -sin(a * 1.4f) * swarmR * dirSign
            val swarmTz = cos(a * 1.4f) * swarmR * dirSign
            val tx = baseTx + (swarmTx - baseTx) * swarmBlend
            val tz = baseTz + (swarmTz - baseTz) * swarmBlend
            val yaw = atan2(tx, tz) * RAD_TO_DEG + sin(fishPhase[i] * 1.4f) * 6.5f

            val normalY = if (fishReady) {
                VillageTerrainMath.POND_WATER_Y - 0.01f + sin(fishPhase[i]) * 0.025f
            } else {
                VillageTerrainMath.POND_WATER_Y - 0.08f - fishDepthOffset[i] + sin(fishPhase[i]) * 0.012f
            }
            val surfaceY = VillageTerrainMath.POND_WATER_Y - 0.015f + sin(fishPhase[i] * 1.6f) * 0.024f
            val baseY = normalY + (surfaceY - normalY) * swarmBlend
            tm.setTransform(ti, Matrix4Util.trsYaw(px, baseY, pz, yaw, scale, matScratch))
        }
    }

    private fun nextFloat01(): Float {
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngState = x
        return (x ushr 8).toFloat() / 16_777_216f
    }

    private fun lerpAngle(current: Float, target: Float, t: Float): Float {
        var diff = ((target - current + 540f) % 360f) - 180f
        if (diff < -180f) diff += 360f
        return ((current + diff * t) % 360f + 360f) % 360f
    }

    companion object {
        private const val TWO_PI = (PI * 2.0).toFloat()
        private const val RAD_TO_DEG = (180.0 / PI).toFloat()
        private const val POND_SWIM_RX = VillageTerrainMath.POND_RX * 0.56f
        private const val POND_SWIM_RZ = VillageTerrainMath.POND_RZ * 0.56f
        const val FEED_RUSH_DURATION_SEC = 6.0f
        const val POULTRY_FEED_X = 10.6f
        const val POULTRY_FEED_Z = 18.6f
        const val COW_FEED_X = 17.0f
        const val COW_FEED_Z = 20.3f
        const val POND_FEED_X = 11.4f
        const val POND_FEED_Z = 9.0f
    }
}
