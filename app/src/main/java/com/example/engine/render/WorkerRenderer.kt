package com.example.engine.render

import android.util.Log
import com.example.domain.WorkerTasks
import com.example.engine.character.WorkerSimulationController
import com.google.android.filament.Engine
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset

/**
 * Lazily spawns and animates hired permanent workers in the 3D Filament village.
 * Workers are only added to the scene when `isHired == true`, keeping draw calls low
 * while immediately making every hired worker visibly walk and work alongside the player.
 */
class WorkerRenderer(
    private val engine: Engine,
    private val scene: Scene,
    private val loader: VillageAssetLoader,
    private val workerIds: List<String>,
) {
    private val fallbackMatScratch = FloatArray(16)
    private val assets: Array<FilamentAsset?> = arrayOfNulls(workerIds.size)
    private val animators: Array<CharacterAnimator?> = arrayOfNulls(workerIds.size)
    private val inScene = BooleanArray(workerIds.size)

    fun syncFromController(
        controller: WorkerSimulationController,
        cameraX: Float,
        cameraZ: Float,
        frameTick: Int,
        lodProfile: LodProfile,
        forceAll: Boolean = false,
        dtSec: Float = 1f / 60f,
    ) {
        val count = minOf(workerIds.size, controller.count)
        val tm = engine.transformManager
        for (i in 0 until count) {
            val shouldBeVisible = controller.isVisible[i]
            if (!shouldBeVisible) {
                if (inScene[i]) {
                    assets[i]?.let { scene.removeEntities(it.entities) }
                    inScene[i] = false
                }
                continue
            }
            if (assets[i] == null) {
                loadWorkerAsset(i, workerIds[i])
            }
            val asset = assets[i] ?: continue
            if (!inScene[i]) {
                scene.addEntities(asset.entities)
                inScene[i] = true
            }
            val px = controller.posX[i]
            val py = controller.posY[i]
            val pz = controller.posZ[i]
            val yaw = controller.yawDeg[i]
            if (!forceAll) {
                val dx = px - cameraX
                val dz = pz - cameraZ
                if (VillageLodPolicy.shouldSkipAnimationFrame(dx * dx + dz * dz, frameTick + i + 3, lodProfile)) {
                    continue
                }
            }
            val anim = animators[i]
            if (anim != null) {
                val ok = runCatching {
                    anim.updatePose(
                        posX = px,
                        posY = py,
                        posZ = pz,
                        yawDegrees = yaw,
                        stridePhase = controller.stridePhase[i],
                        speedRatio = controller.speedRatio[i],
                        isGrounded = true,
                        interactProgress = controller.workProgress[i],
                        idleTime = controller.idleTime[i],
                        dtSec = dtSec,
                    )
                }
                if (ok.isFailure) {
                    Log.w(TAG, "Worker animator fallback for ${workerIds[i]}", ok.exceptionOrNull())
                    animators[i] = null
                }
            } else {
                val rootInst = tm.getInstance(asset.root)
                if (rootInst != 0) {
                    tm.setTransform(rootInst, Matrix4Util.trsYaw(px, py, pz, yaw, 1f, fallbackMatScratch))
                }
            }
        }
    }

    private fun loadWorkerAsset(index: Int, workerId: String) {
        val modelPath = WorkerTasks.modelPathForWorker(workerId)
        val asset = runCatching { loader.loadSingle(modelPath, scene) }
            .onFailure { Log.e(TAG, "Failed to load worker model $modelPath for $workerId", it) }
            .getOrNull() ?: return
        val rm = engine.renderableManager
        for (entity in asset.renderableEntities) {
            val ri = rm.getInstance(entity)
            if (ri != 0) {
                rm.setCastShadows(ri, true)
                rm.setReceiveShadows(ri, true)
            }
        }
        val anim = runCatching {
            CharacterAnimator(
                engine = engine,
                asset = asset,
                legStrideScale = 1.02f,
                normalization = RigNormalization.IDENTITY,
                allowHumanoidFallback = false,
            )
        }.onFailure {
            Log.w(TAG, "Worker CharacterAnimator failed for $workerId; using static root transform", it)
        }.getOrNull()

        assets[index] = asset
        animators[index] = anim
        inScene[index] = true
    }

    companion object {
        private const val TAG = "WorkerRenderer"
    }
}
