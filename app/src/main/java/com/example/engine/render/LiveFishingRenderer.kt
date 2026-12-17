package com.example.engine.render

import com.example.domain.ItemIds
import com.example.domain.LiveFishingEngine
import com.example.domain.LiveFishingPhase
import com.example.engine.camera.CameraPose
import com.google.android.filament.Engine
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders the articulated 3-piece flexing bamboo fishing rod (বাঁশের ছিপ), 8-segment parabolic
 * fishing line, red-white shola bobber (শোলা ফাতনা), floating water target ring, and leaping
 * caught fish (reusing pond_fish.glb) with zero per-frame allocations.
 */
class LiveFishingRenderer(
    private val engine: Engine,
    private val scene: Scene,
    loader: VillageAssetLoader,
) {
    private val handMat = FloatArray(16)
    private val camMat = FloatArray(16)
    private val segMat = FloatArray(16)
    private val spineX = FloatArray(ROD_SEGS + 1)
    private val spineY = FloatArray(ROD_SEGS + 1)
    private val spineZ = FloatArray(ROD_SEGS + 1)
    private val linePtA = FloatArray(3)
    private val linePtB = FloatArray(3)

    private var rodVisible = false
    private var lineVisible = false
    private var bobberVisible = false
    private var ringVisible = false
    private var fishVisible = false

    var tipX: Float = 0f
        private set
    var tipY: Float = 1.8f
        private set
    var tipZ: Float = 0f
        private set

    private val rodSegs: List<FilamentInstance>
    private val lineSegs: List<FilamentInstance>
    private val bobberAsset: FilamentAsset?
    private val aimRingAsset: FilamentAsset?
    private val fishAsset: FilamentAsset?

    init {
        val rm = engine.renderableManager
        fun noShadows(entities: IntArray) {
            for (e in entities) {
                val ri = rm.getInstance(e)
                if (ri != 0) {
                    rm.setCastShadows(ri, false)
                    rm.setReceiveShadows(ri, false)
                }
            }
        }
        rodSegs = runCatching {
            loader.loadInstanced("models/tools/fishing_rod_seg.glb", ROD_SEGS, scene, addToScene = false)?.second
        }.getOrNull().orEmpty().also { list -> list.forEach { noShadows(it.entities) } }

        lineSegs = runCatching {
            loader.loadInstanced("models/tools/fishing_line_seg.glb", LINE_SEGS, scene, addToScene = false)?.second
        }.getOrNull().orEmpty().also { list -> list.forEach { noShadows(it.entities) } }

        bobberAsset = runCatching {
            loader.loadSingle("models/tools/fishing_bobber.glb", scene, addToScene = false)
        }.getOrNull()?.also { noShadows(it.renderableEntities) }

        aimRingAsset = runCatching {
            loader.loadSingle("models/tools/fishing_aim_ring.glb", scene, addToScene = false)
        }.getOrNull()?.also { noShadows(it.renderableEntities) }

        fishAsset = runCatching {
            loader.loadSingle("models/animals/pond_fish.glb", scene, addToScene = false)
        }.getOrNull()?.also { noShadows(it.renderableEntities) }
    }

    fun hideAll() {
        setPoolVisible(rodSegs, false, rodVisible) { rodVisible = it }
        setPoolVisible(lineSegs, false, lineVisible) { lineVisible = it }
        setAssetVisible(bobberAsset, false, bobberVisible) { bobberVisible = it }
        setAssetVisible(aimRingAsset, false, ringVisible) { ringVisible = it }
        setAssetVisible(fishAsset, false, fishVisible) { fishVisible = it }
    }

    fun update(
        fishing: LiveFishingEngine,
        selectedToolId: String,
        isGameplayActive: Boolean,
        animator: CharacterAnimator?,
        hideFullCharacter: Boolean,
        cameraPose: CameraPose,
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        playerYawDeg: Float,
        isSittingInBoat: Boolean,
        timeSec: Float,
    ) {
        val phase = fishing.phase
        val showRod = isGameplayActive && (selectedToolId == ItemIds.TOOL_FISHING_ROD || fishing.isActive)
        if (!showRod) {
            hideAll()
            return
        }

        // Determine rod butt world position (right hand bone, player-relative fallback, or 1P lower-right)
        val buttX: Float
        val buttY: Float
        val buttZ: Float
        val aimYawRad = if (fishing.isActive) fishing.aimYawRad else Math.toRadians(playerYawDeg.toDouble()).toFloat()
        val fwdX = sin(aimYawRad)
        val fwdZ = cos(aimYawRad)

        if (hideFullCharacter && HeldToolRenderer.buildCameraBasis(cameraPose, camMat)) {
            buttX = camMat[12] + camMat[0] * 0.24f - camMat[4] * 0.22f - camMat[8] * 0.36f
            buttY = camMat[13] + camMat[1] * 0.24f - camMat[5] * 0.22f - camMat[9] * 0.36f
            buttZ = camMat[14] + camMat[2] * 0.24f - camMat[6] * 0.22f - camMat[10] * 0.36f
        } else if (animator?.writeRightHandWorldMatrix(handMat) == true) {
            buttX = handMat[12]
            buttY = handMat[13]
            buttZ = handMat[14]
        } else {
            val rx = cos(aimYawRad)
            val rz = -sin(aimYawRad)
            buttX = playerX + rx * 0.26f + fwdX * 0.16f
            buttY = playerY + if (isSittingInBoat) 0.72f else 1.02f
            buttZ = playerZ + rz * 0.26f + fwdZ * 0.16f
        }

        // Compute base elevation pitch & smooth quadratic bamboo bend along 4 spine points
        val basePitch = when (phase) {
            LiveFishingPhase.IDLE -> 0.58f + sin(timeSec * 2.2f) * 0.03f
            LiveFishingPhase.AIMING -> 0.44f + sin(timeSec * 2.4f) * 0.025f
            LiveFishingPhase.CHARGING -> 0.55f + fishing.chargePower * 0.85f
            LiveFishingPhase.CASTING -> 1.18f - fishing.castProgress * 0.92f
            LiveFishingPhase.WAITING -> 0.38f + sin(timeSec * 2.0f) * 0.02f
            LiveFishingPhase.BITING -> 0.34f - sin(timeSec * 18f) * 0.08f
            LiveFishingPhase.FIGHTING -> 0.62f + fishing.lineTension * 0.28f
            LiveFishingPhase.CAUGHT -> 0.95f
            LiveFishingPhase.ESCAPED -> 0.45f
        }
        val flexDown = when (phase) {
            LiveFishingPhase.CHARGING -> -fishing.chargePower * 0.36f // bends backward during windup
            LiveFishingPhase.FIGHTING -> 0.26f + fishing.lineTension * 0.88f + if (fishing.isFishSurging) sin(timeSec * 24f) * 0.08f else 0f
            LiveFishingPhase.BITING -> 0.32f + fishing.bobberDip * 1.1f
            LiveFishingPhase.WAITING -> 0.09f + fishing.bobberDip * 0.8f
            else -> 0.08f
        }

        val cosP = cos(basePitch)
        val sinP = sin(basePitch)
        val totalLen = ROD_LENGTH_METERS
        for (i in 0..ROD_SEGS) {
            val t = i.toFloat() / ROD_SEGS.toFloat()
            val bend = t * t * flexDown
            spineX[i] = buttX + fwdX * (cosP * t * totalLen)
            spineY[i] = buttY + sinP * t * totalLen - bend * totalLen * 0.38f
            spineZ[i] = buttZ + fwdZ * (cosP * t * totalLen)
        }
        tipX = spineX[ROD_SEGS]
        tipY = spineY[ROD_SEGS]
        tipZ = spineZ[ROD_SEGS]

        val tm = engine.transformManager
        setPoolVisible(rodSegs, true, rodVisible) { rodVisible = it }
        for (i in 0 until minOf(ROD_SEGS, rodSegs.size)) {
            val ti = tm.getInstance(rodSegs[i].root)
            if (ti != 0) {
                val radiusScale = 1.0f - i * 0.26f
                Matrix4Util.trsSegment(
                    spineX[i], spineY[i], spineZ[i],
                    spineX[i + 1], spineY[i + 1], spineZ[i + 1],
                    radiusScale = radiusScale,
                    out = segMat,
                )
                tm.setTransform(ti, segMat)
            }
        }

        // Water aim ring during AIMING & CHARGING
        val showRing = (phase == LiveFishingPhase.AIMING || phase == LiveFishingPhase.CHARGING) && fishing.hasValidTarget
        setAssetVisible(aimRingAsset, showRing, ringVisible) { ringVisible = it }
        if (showRing) {
            aimRingAsset?.let { asset ->
                val pulse = 1.0f + sin(timeSec * 5.2f) * 0.09f + if (phase == LiveFishingPhase.CHARGING) fishing.chargePower * 0.22f else 0f
                val ti = tm.getInstance(asset.root)
                if (ti != 0) {
                    tm.setTransform(ti, Matrix4Util.trsYaw(fishing.targetX, fishing.waterY + 0.02f, fishing.targetZ, timeSec * 40f, pulse, segMat))
                }
                val r = if (phase == LiveFishingPhase.CHARGING) 0.96f else 0.24f
                val g = if (phase == LiveFishingPhase.CHARGING) 0.80f else 0.88f
                val b = if (phase == LiveFishingPhase.CHARGING) 0.24f else 0.84f
                asset.instance?.materialInstances?.forEach { mi ->
                    runCatching { mi.setParameter("baseColorFactor", r, g, b, 0.86f) }
                }
            }
        }

        // Bobber & 8-segment catenary fishing line
        val showLineAndBobber = phase == LiveFishingPhase.CASTING ||
            phase == LiveFishingPhase.WAITING ||
            phase == LiveFishingPhase.BITING ||
            phase == LiveFishingPhase.FIGHTING
        setAssetVisible(bobberAsset, showLineAndBobber, bobberVisible) { bobberVisible = it }
        setPoolVisible(lineSegs, showLineAndBobber, lineVisible) { lineVisible = it }
        if (showLineAndBobber) {
            val bobX = fishing.bobberX
            val bobY = fishing.bobberY
            val bobZ = fishing.bobberZ
            bobberAsset?.let { asset ->
                val tilt = if (phase == LiveFishingPhase.BITING || phase == LiveFishingPhase.FIGHTING) {
                    sin(timeSec * 16f) * 0.35f
                } else {
                    sin(timeSec * 2.5f) * 0.06f
                }
                val ti = tm.getInstance(asset.root)
                if (ti != 0) {
                    tm.setTransform(ti, Matrix4Util.trsRotX(bobX, bobY, bobZ, tilt, 0f, tilt * 0.6f, segMat))
                }
            }
            val sag = when (phase) {
                LiveFishingPhase.CASTING -> 0.42f * sin(fishing.castProgress * PI.toFloat())
                LiveFishingPhase.WAITING -> 0.48f
                LiveFishingPhase.BITING -> 0.14f
                LiveFishingPhase.FIGHTING -> ((1f - fishing.lineTension) * 0.32f + 0.02f).coerceAtLeast(0.02f)
                else -> 0.2f
            }
            val attachY = bobY + 0.20f
            for (i in 0 until minOf(LINE_SEGS, lineSegs.size)) {
                val t0 = i.toFloat() / LINE_SEGS.toFloat()
                val t1 = (i + 1).toFloat() / LINE_SEGS.toFloat()
                LiveFishingEngine.sampleLinePoint(t0, tipX, tipY, tipZ, bobX, attachY, bobZ, sag, linePtA)
                LiveFishingEngine.sampleLinePoint(t1, tipX, tipY, tipZ, bobX, attachY, bobZ, sag, linePtB)
                val ti = tm.getInstance(lineSegs[i].root)
                if (ti != 0) {
                    Matrix4Util.trsSegment(
                        linePtA[0], linePtA[1], linePtA[2],
                        linePtB[0], linePtB[1], linePtB[2],
                        radiusScale = 1.0f,
                        out = segMat,
                    )
                    tm.setTransform(ti, segMat)
                }
            }
        }

        // Leaping caught fish arc reusing existing pond_fish.glb
        val showFish = phase == LiveFishingPhase.CAUGHT
        setAssetVisible(fishAsset, showFish, fishVisible) { fishVisible = it }
        if (showFish) {
            fishAsset?.let { asset ->
                val t = fishing.caughtArcProgress.coerceIn(0f, 1f)
                val fx = fishing.bobberX + (playerX - fishing.bobberX) * t
                val fz = fishing.bobberZ + (playerZ - fishing.bobberZ) * t
                val fy = fishing.waterY + (playerY + 1.15f - fishing.waterY) * t + sin(t * PI.toFloat()) * 2.1f
                val yaw = Math.toDegrees(atan2((playerX - fishing.bobberX).toDouble(), (playerZ - fishing.bobberZ).toDouble())).toFloat()
                val flop = sin(t * 24f) * 0.55f
                val ti = tm.getInstance(asset.root)
                if (ti != 0) {
                    tm.setTransform(
                        ti,
                        Matrix4Util.trsRotX(
                            fx, fy, fz,
                            rotXRad = flop,
                            rotYRad = Math.toRadians(yaw.toDouble()).toFloat(),
                            rotZRad = flop * 0.7f,
                            out = segMat,
                            scale = 1.45f,
                        ),
                    )
                }
            }
        }
    }

    private inline fun setPoolVisible(
        pool: List<FilamentInstance>,
        want: Boolean,
        current: Boolean,
        update: (Boolean) -> Unit,
    ) {
        if (want == current || pool.isEmpty()) return
        for (inst in pool) {
            if (want) scene.addEntities(inst.entities) else scene.removeEntities(inst.entities)
        }
        update(want)
    }

    private inline fun setAssetVisible(
        asset: FilamentAsset?,
        want: Boolean,
        current: Boolean,
        update: (Boolean) -> Unit,
    ) {
        if (want == current || asset == null) return
        if (want) scene.addEntities(asset.entities) else scene.removeEntities(asset.entities)
        update(want)
    }

    companion object {
        private const val ROD_SEGS = 3
        private const val LINE_SEGS = 8
        private const val ROD_LENGTH_METERS = 2.95f
    }
}
