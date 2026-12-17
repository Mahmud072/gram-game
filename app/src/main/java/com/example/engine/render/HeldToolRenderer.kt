package com.example.engine.render

import com.example.domain.CharacterActionAnim
import com.example.domain.ItemIds
import com.example.engine.camera.CameraPose
import com.google.android.filament.Engine
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentAsset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Renders the currently selected 3D farming tool attached to the player's right hand bone
 * in Third-Person (with a safe player-relative fallback if any custom rig lacks a hand bone)
 * and anchored as a crisp lower-right viewmodel in First-Person.
 *
 * The bamboo fishing rod is intentionally excluded here because [LiveFishingRenderer] draws
 * the articulated 3-piece flexing rod, line, and bobber whenever the rod is equipped or active.
 */
class HeldToolRenderer(
    private val engine: Engine,
    private val scene: Scene,
    loader: VillageAssetLoader,
) {
    private val handMat = FloatArray(16)
    private val offsetMat = FloatArray(16)
    private val finalMat = FloatArray(16)
    private val camMat = FloatArray(16)

    private var activeMeshKey: String? = null
    private val assets: Map<String, FilamentAsset>

    init {
        val rm = engine.renderableManager
        val specs = listOf(
            ItemIds.TOOL_HOE to "models/tools/tool_hoe.glb",
            ItemIds.TOOL_STEEL_HOE to "models/tools/tool_steel_hoe.glb",
            ItemIds.TOOL_WATERING_CAN to "models/tools/tool_watering_can.glb",
            ItemIds.TOOL_LARGE_WATERING_CAN to "models/tools/tool_large_watering_can.glb",
            KEY_SEED_POUCH to "models/tools/tool_seed_pouch.glb",
            ItemIds.FERTILIZER_COMPOST to "models/tools/tool_fertilizer.glb",
            ItemIds.TOOL_SICKLE to "models/tools/tool_sickle.glb",
        )
        val map = HashMap<String, FilamentAsset>(specs.size)
        for ((key, path) in specs) {
            val loaded = runCatching { loader.loadSingle(path, scene, addToScene = false) }.getOrNull()
            if (loaded != null) {
                for (entity in loaded.renderableEntities) {
                    val ri = rm.getInstance(entity)
                    if (ri != 0) {
                        rm.setCastShadows(ri, false)
                        rm.setReceiveShadows(ri, true)
                    }
                }
                map[key] = loaded
            }
        }
        assets = map
    }

    fun hide() {
        val prev = activeMeshKey ?: return
        assets[prev]?.let { scene.removeEntities(it.entities) }
        activeMeshKey = null
    }

    fun update(
        selectedToolId: String,
        visible: Boolean,
        animator: CharacterAnimator?,
        hideFullCharacter: Boolean,
        cameraPose: CameraPose,
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        playerYawDeg: Float,
        isSittingInBoat: Boolean,
        actionAnim: CharacterActionAnim,
        actionProgress: Float,
        idleTime: Float,
    ) {
        val desiredKey = if (visible) resolveMeshKey(selectedToolId) else null
        if (desiredKey != activeMeshKey) {
            activeMeshKey?.let { prev -> assets[prev]?.let { scene.removeEntities(it.entities) } }
            activeMeshKey = if (desiredKey != null && assets.containsKey(desiredKey)) {
                scene.addEntities(assets.getValue(desiredKey).entities)
                desiredKey
            } else {
                null
            }
        }
        val key = activeMeshKey ?: return
        val asset = assets[key] ?: return
        val ti = engine.transformManager.getInstance(asset.root)
        if (ti == 0) return

        val p = actionProgress.coerceIn(0f, 1f)
        val arc = if (actionAnim != CharacterActionAnim.NONE) sin(p * PI.toFloat()) else 0f

        if (hideFullCharacter) {
            // First-person lower-right viewmodel anchor derived directly from camera lookAt basis
            if (!buildCameraBasis(cameraPose, camMat)) return
            val swayY = sin(idleTime * 2.4f) * 0.008f
            val pitchSwing = when (actionAnim) {
                CharacterActionAnim.HOE_CHOP -> if (p < 0.35f) -0.95f * (p / 0.35f) else -0.95f + 1.85f * ((p - 0.35f) / 0.65f)
                CharacterActionAnim.RIDGE_PULL -> 0.55f * arc
                CharacterActionAnim.WATER_POUR -> 0.72f * arc
                CharacterActionAnim.SEED_SOW, CharacterActionAnim.FERTILIZE -> 0.25f * arc
                CharacterActionAnim.SICKLE_SWEEP -> 0.20f * arc
                else -> 0f
            }
            val yawSwing = when (actionAnim) {
                CharacterActionAnim.SICKLE_SWEEP -> -0.65f + 1.45f * p
                CharacterActionAnim.SEED_SOW, CharacterActionAnim.FERTILIZE -> sin(p * PI.toFloat() * 2f) * 0.35f
                else -> -0.18f
            }
            val pullZ = when (actionAnim) {
                CharacterActionAnim.RIDGE_PULL -> -0.14f * p
                else -> 0.08f * arc
            }
            val ox = if (key == ItemIds.TOOL_WATERING_CAN || key == ItemIds.TOOL_LARGE_WATERING_CAN) 0.26f else 0.24f
            val oy = (if (key == KEY_SEED_POUCH) -0.20f else -0.24f) + swayY
            val oz = -0.54f - pullZ
            Matrix4Util.trsRotX(
                ox, oy, oz,
                rotXRad = -pitchSwing,
                rotYRad = PI.toFloat() + yawSwing,
                rotZRad = 0.10f,
                out = offsetMat,
                scale = 0.72f,
            )
            Matrix4Util.multiply(camMat, offsetMat, finalMat)
        } else {
            // Third-person right-hand bone attachment with safe player-relative fallback
            val hasBone = animator?.writeRightHandWorldMatrix(handMat) == true
            if (!hasBone) {
                val rad = Math.toRadians(playerYawDeg.toDouble())
                val fx = sin(rad).toFloat()
                val fz = cos(rad).toFloat()
                val rx = cos(rad).toFloat()
                val rz = -sin(rad).toFloat()
                val hy = playerY + if (isSittingInBoat) 0.68f else 0.96f
                Matrix4Util.trsYaw(playerX + rx * 0.26f + fx * 0.18f, hy, playerZ + rz * 0.26f + fz * 0.18f, playerYawDeg, 1f, handMat)
            }
            val extraPitch = when (key) {
                ItemIds.TOOL_WATERING_CAN, ItemIds.TOOL_LARGE_WATERING_CAN ->
                    if (actionAnim == CharacterActionAnim.WATER_POUR) 0.65f * arc else 0.12f
                ItemIds.TOOL_HOE, ItemIds.TOOL_STEEL_HOE -> 0.15f
                ItemIds.TOOL_SICKLE -> 0.05f
                else -> 0f
            }
            Matrix4Util.trsRotX(0f, 0f, 0f, rotXRad = extraPitch, rotYRad = 0f, rotZRad = 0f, out = offsetMat)
            Matrix4Util.multiply(handMat, offsetMat, finalMat)
        }

        if (Matrix4Util.isFiniteMatrix(finalMat)) {
            engine.transformManager.setTransform(ti, finalMat)
        }
    }

    private fun resolveMeshKey(toolId: String): String? = when (toolId) {
        ItemIds.TOOL_HOE -> ItemIds.TOOL_HOE
        ItemIds.TOOL_STEEL_HOE -> ItemIds.TOOL_STEEL_HOE
        ItemIds.TOOL_WATERING_CAN -> ItemIds.TOOL_WATERING_CAN
        ItemIds.TOOL_LARGE_WATERING_CAN -> ItemIds.TOOL_LARGE_WATERING_CAN
        ItemIds.SEED_RICE, ItemIds.SEED_POTATO, ItemIds.SEED_TOMATO -> KEY_SEED_POUCH
        ItemIds.FERTILIZER_COMPOST -> ItemIds.FERTILIZER_COMPOST
        ItemIds.TOOL_SICKLE -> ItemIds.TOOL_SICKLE
        else -> null
    }

    companion object {
        private const val KEY_SEED_POUCH = "tool_seed_pouch"

        /**
         * Builds a proper right-handed (det = +1) camera basis matrix:
         * col 0 = screen-right (fwd x worldUp), col 1 = screen-up (right x fwd), col 2 = back (-fwd).
         */
        internal fun buildCameraBasis(pose: CameraPose, out: FloatArray): Boolean {
            var fx = pose.targetX - pose.eyeX
            var fy = pose.targetY - pose.eyeY
            var fz = pose.targetZ - pose.eyeZ
            val fl = sqrt(fx * fx + fy * fy + fz * fz)
            if (!fl.isFinite() || fl < 1e-4f) return false
            fx /= fl; fy /= fl; fz /= fl

            var rx = -fz
            var ry = 0f
            var rz = fx
            val rl = sqrt(rx * rx + rz * rz)
            if (rl < 1e-4f) {
                rx = 1f; ry = 0f; rz = 0f
            } else {
                rx /= rl; rz /= rl
            }
            val ux = ry * fz - rz * fy
            val uy = rz * fx - rx * fz
            val uz = rx * fy - ry * fx

            out[0] = rx; out[1] = ry; out[2] = rz; out[3] = 0f
            out[4] = ux; out[5] = uy; out[6] = uz; out[7] = 0f
            out[8] = -fx; out[9] = -fy; out[10] = -fz; out[11] = 0f
            out[12] = pose.eyeX; out[13] = pose.eyeY; out[14] = pose.eyeZ; out[15] = 1f
            return Matrix4Util.isFiniteMatrix(out)
        }
    }
}
