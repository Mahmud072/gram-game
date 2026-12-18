package com.example.engine.render

import com.example.data.db.BikeColors
import com.example.data.db.GraphicsQuality
import com.example.engine.character.MotorbikeController
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * Renders the articulated 5-part 125cc commuter motorbike (frame, steering fork, 2 instanced
 * wheels, kickstand, and emissive headlight beam cone) plus a single quality-gated focused spot
 * light that shares the scene's dynamic night-light budget with [VillageDressingRenderer].
 */
class MotorbikeRenderer(
    private val engine: Engine,
    private val scene: Scene,
    loader: VillageAssetLoader,
) {
    private val tm = engine.transformManager
    private val lm = engine.lightManager
    private val rm = engine.renderableManager

    private val frameMat = FloatArray(16)
    private val forkLocal = FloatArray(16)
    private val forkWorld = FloatArray(16)
    private val partLocal = FloatArray(16)
    private val partWorld = FloatArray(16)

    private val paintMaterials = ArrayList<MaterialInstance>(4)
    private val headlightMaterials = ArrayList<MaterialInstance>(2)
    private val taillightMaterials = ArrayList<MaterialInstance>(2)

    private val frameAsset: FilamentAsset?
    private val forkAsset: FilamentAsset?
    private val rearWheelInst: FilamentInstance?
    private val frontWheelInst: FilamentInstance?
    private val kickstandAsset: FilamentAsset?
    private val beamAsset: FilamentAsset?

    private var spotLightEntity: Int = 0
    private var beamVisible: Boolean = false
    private var appliedColorId: String = ""
    private var appliedHeadlightOn: Boolean? = null
    private var appliedTailMode: Int = -1

    var isSpotLightActive: Boolean = false
        private set

    init {
        frameAsset = runCatching {
            loader.loadSingle(PATH_FRAME, scene, addToScene = true)
        }.getOrNull()
        forkAsset = runCatching {
            loader.loadSingle(PATH_FORK, scene, addToScene = true)
        }.getOrNull()
        val wheels = runCatching {
            loader.loadInstanced(PATH_WHEEL, 2, scene, addToScene = true)?.second
        }.getOrNull().orEmpty()
        rearWheelInst = wheels.getOrNull(0)
        frontWheelInst = wheels.getOrNull(1)
        kickstandAsset = runCatching {
            loader.loadSingle(PATH_KICKSTAND, scene, addToScene = true)
        }.getOrNull()
        beamAsset = runCatching {
            loader.loadSingle(PATH_BEAM, scene, addToScene = false)
        }.getOrNull()

        frameAsset?.let {
            configureShadows(it.entities, cast = true, receive = true)
            collectMaterials(it.instance?.materialInstances)
        }
        forkAsset?.let {
            configureShadows(it.entities, cast = true, receive = true)
            collectMaterials(it.instance?.materialInstances)
        }
        rearWheelInst?.let { configureShadows(it.entities, cast = true, receive = true) }
        frontWheelInst?.let { configureShadows(it.entities, cast = true, receive = true) }
        kickstandAsset?.let { configureShadows(it.entities, cast = true, receive = true) }
        beamAsset?.let { configureShadows(it.entities, cast = false, receive = false) }

        spotLightEntity = runCatching {
            val entity = EntityManager.get().create()
            LightManager.Builder(LightManager.Type.FOCUSED_SPOT)
                .color(1.0f, 0.96f, 0.86f)
                .intensity(HEADLIGHT_INTENSITY_LUMENS)
                .position(0f, 0.85f, 0f)
                .direction(0f, -0.14f, 1f)
                .falloff(HEADLIGHT_FALLOFF_METERS)
                .spotLightCone(INNER_CONE_RAD, OUTER_CONE_RAD)
                .castShadows(false)
                .build(engine, entity)
            entity
        }.getOrDefault(0)

        setColor(BikeColors.CRIMSON)
    }

    fun setColor(colorId: String) {
        val normalized = BikeColors.normalize(colorId)
        if (normalized == appliedColorId) return
        appliedColorId = normalized
        val (r, g, b) = when (normalized) {
            BikeColors.COBALT -> Triple(0.09f, 0.28f, 0.72f)
            BikeColors.OBSIDIAN -> Triple(0.09f, 0.10f, 0.12f)
            BikeColors.EMERALD -> Triple(0.07f, 0.42f, 0.24f)
            else -> Triple(0.68f, 0.08f, 0.11f)
        }
        for (i in 0 until paintMaterials.size) {
            runCatching { paintMaterials[i].setParameter("baseColorFactor", r, g, b, 1.0f) }
        }
    }

    fun update(
        controller: MotorbikeController,
        cameraX: Float,
        cameraZ: Float,
        quality: GraphicsQuality,
        nightGlow: Float,
    ) {
        if (controller.colorId != appliedColorId) {
            setColor(controller.colorId)
        }

        val yawRad = controller.yawDegrees * DEG_TO_RAD
        val rollRad = controller.leanAngleRad + controller.kickstandRollRad
        Matrix4Util.trsRotX(
            tx = controller.x,
            ty = controller.y,
            tz = controller.z,
            rotXRad = controller.pitchRad,
            rotYRad = yawRad,
            rotZRad = rollRad,
            out = frameMat,
        )
        applyTransform(frameAsset?.root ?: 0, frameMat)

        Matrix4Util.trsRotX(
            tx = 0f,
            ty = FORK_PIVOT_Y,
            tz = FORK_PIVOT_Z,
            rotXRad = 0f,
            rotYRad = controller.steerAngleRad,
            rotZRad = 0f,
            out = forkLocal,
        )
        Matrix4Util.multiply(frameMat, forkLocal, forkWorld)
        applyTransform(forkAsset?.root ?: 0, forkWorld)

        Matrix4Util.trsRotX(
            tx = 0f,
            ty = FRONT_WHEEL_IN_FORK_Y,
            tz = FRONT_WHEEL_IN_FORK_Z,
            rotXRad = controller.wheelSpinRad,
            out = partLocal,
        )
        Matrix4Util.multiply(forkWorld, partLocal, partWorld)
        applyTransform(frontWheelInst?.root ?: 0, partWorld)

        Matrix4Util.trsRotX(
            tx = 0f,
            ty = REAR_WHEEL_Y,
            tz = REAR_WHEEL_Z,
            rotXRad = controller.wheelSpinRad,
            out = partLocal,
        )
        Matrix4Util.multiply(frameMat, partLocal, partWorld)
        applyTransform(rearWheelInst?.root ?: 0, partWorld)

        Matrix4Util.trsRotX(
            tx = KICKSTAND_X,
            ty = KICKSTAND_Y,
            tz = KICKSTAND_Z,
            rotXRad = controller.kickstandAngleRad,
            out = partLocal,
        )
        Matrix4Util.multiply(frameMat, partLocal, partWorld)
        applyTransform(kickstandAsset?.root ?: 0, partWorld)

        val headlightOn = controller.headlightOn
        if (headlightOn) {
            Matrix4Util.trsRotX(
                tx = 0f,
                ty = LAMP_IN_FORK_Y,
                tz = LAMP_IN_FORK_Z,
                rotXRad = 0.08f,
                out = partLocal,
            )
            Matrix4Util.multiply(forkWorld, partLocal, partWorld)
            applyTransform(beamAsset?.root ?: 0, partWorld)
        }
        val beam = beamAsset
        if (beam != null && headlightOn != beamVisible) {
            beamVisible = headlightOn
            runCatching {
                if (headlightOn) scene.addEntities(beam.entities) else scene.removeEntities(beam.entities)
            }
        }

        updateEmissives(headlightOn, controller.isBraking && controller.isRiding, nightGlow)
        updateSpotLight(controller, cameraX, cameraZ, quality, headlightOn)
    }

    fun destroy() {
        val beam = beamAsset
        if (beam != null && beamVisible) {
            runCatching { scene.removeEntities(beam.entities) }
            beamVisible = false
        }
        val light = spotLightEntity
        if (light != 0) {
            if (isSpotLightActive) {
                runCatching { scene.removeEntity(light) }
                isSpotLightActive = false
            }
            runCatching { engine.destroyEntity(light) }
            runCatching { EntityManager.get().destroy(light) }
            spotLightEntity = 0
        }
        paintMaterials.clear()
        headlightMaterials.clear()
        taillightMaterials.clear()
    }

    private fun updateEmissives(headlightOn: Boolean, brakeActive: Boolean, nightGlow: Float) {
        if (appliedHeadlightOn != headlightOn) {
            appliedHeadlightOn = headlightOn
            val er = if (headlightOn) 2.8f else 0.05f
            val eg = if (headlightOn) 2.65f else 0.05f
            val eb = if (headlightOn) 2.2f else 0.04f
            for (i in 0 until headlightMaterials.size) {
                runCatching { headlightMaterials[i].setParameter("emissiveFactor", er, eg, eb) }
            }
        }
        val tailMode = when {
            brakeActive -> 2
            headlightOn || nightGlow > 0.2f -> 1
            else -> 0
        }
        if (tailMode != appliedTailMode) {
            appliedTailMode = tailMode
            val (r, g, b) = when (tailMode) {
                2 -> Triple(3.2f, 0.14f, 0.08f)
                1 -> Triple(0.85f, 0.05f, 0.04f)
                else -> Triple(0.12f, 0.01f, 0.01f)
            }
            for (i in 0 until taillightMaterials.size) {
                runCatching { taillightMaterials[i].setParameter("emissiveFactor", r, g, b) }
            }
        }
    }

    private fun updateSpotLight(
        controller: MotorbikeController,
        cameraX: Float,
        cameraZ: Float,
        quality: GraphicsQuality,
        headlightOn: Boolean,
    ) {
        val light = spotLightEntity
        if (light == 0) return
        val dxCam = controller.x - cameraX
        val dzCam = controller.z - cameraZ
        val shouldEnable = headlightOn &&
            quality != GraphicsQuality.LOW &&
            (controller.isRiding || dxCam * dxCam + dzCam * dzCam < SPOT_MAX_DIST_SQ)

        if (shouldEnable != isSpotLightActive) {
            isSpotLightActive = shouldEnable
            runCatching {
                if (shouldEnable) scene.addEntity(light) else scene.removeEntity(light)
            }
        }
        if (!shouldEnable) return

        val inst = lm.getInstance(light)
        if (inst == 0) return
        // Transform lamp origin (0, LAMP_IN_FORK_Y, LAMP_IN_FORK_Z) by forkWorld
        val lx = forkWorld[4] * LAMP_IN_FORK_Y + forkWorld[8] * LAMP_IN_FORK_Z + forkWorld[12]
        val ly = forkWorld[5] * LAMP_IN_FORK_Y + forkWorld[9] * LAMP_IN_FORK_Z + forkWorld[13]
        val lz = forkWorld[6] * LAMP_IN_FORK_Y + forkWorld[10] * LAMP_IN_FORK_Z + forkWorld[14]
        var dirX = forkWorld[8]
        var dirY = forkWorld[9] - 0.14f
        var dirZ = forkWorld[10]
        val len = sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ)
        if (len > 1e-4f && lx.isFinite() && ly.isFinite() && lz.isFinite()) {
            dirX /= len; dirY /= len; dirZ /= len
            lm.setPosition(inst, lx, ly, lz)
            lm.setDirection(inst, dirX, dirY, dirZ)
        }
    }

    private fun applyTransform(rootEntity: Int, matrix: FloatArray) {
        if (rootEntity == 0 || !Matrix4Util.isFiniteMatrix(matrix)) return
        val inst = tm.getInstance(rootEntity)
        if (inst != 0) {
            tm.setTransform(inst, matrix)
        }
    }

    private fun configureShadows(entities: IntArray, cast: Boolean, receive: Boolean) {
        for (e in entities) {
            val ri = rm.getInstance(e)
            if (ri != 0) {
                rm.setCastShadows(ri, cast)
                rm.setReceiveShadows(ri, receive)
            }
        }
    }

    private fun collectMaterials(instances: Array<MaterialInstance>?) {
        if (instances == null) return
        for (mi in instances) {
            val name = mi.name.orEmpty()
            when {
                name.contains("mat_bike_paint", ignoreCase = true) -> paintMaterials.add(mi)
                name.contains("mat_bike_headlight", ignoreCase = true) -> headlightMaterials.add(mi)
                name.contains("mat_bike_taillight", ignoreCase = true) -> taillightMaterials.add(mi)
            }
        }
    }

    companion object {
        private const val PATH_FRAME = "models/vehicles/bike_125_frame.glb"
        private const val PATH_FORK = "models/vehicles/bike_125_fork.glb"
        private const val PATH_WHEEL = "models/vehicles/bike_125_wheel.glb"
        private const val PATH_KICKSTAND = "models/vehicles/bike_125_kickstand.glb"
        private const val PATH_BEAM = "models/vehicles/bike_headlight_beam.glb"

        private const val FORK_PIVOT_Y = 0.78f
        private const val FORK_PIVOT_Z = 0.44f
        private const val FRONT_WHEEL_IN_FORK_Y = -0.48f
        private const val FRONT_WHEEL_IN_FORK_Z = 0.14f
        private const val REAR_WHEEL_Y = 0.30f
        private const val REAR_WHEEL_Z = -0.58f
        private const val KICKSTAND_X = 0.14f
        private const val KICKSTAND_Y = 0.28f
        private const val KICKSTAND_Z = -0.06f
        private const val LAMP_IN_FORK_Y = 0.065f
        private const val LAMP_IN_FORK_Z = 0.19f

        private const val HEADLIGHT_INTENSITY_LUMENS = 260_000f
        private const val HEADLIGHT_FALLOFF_METERS = 18f
        private const val SPOT_MAX_DIST_SQ = 16f * 16f
        private val INNER_CONE_RAD = Math.toRadians(16.0).toFloat()
        private val OUTER_CONE_RAD = Math.toRadians(30.0).toFloat()
        private const val DEG_TO_RAD = (PI / 180.0).toFloat()
    }
}
