package com.example.engine.render

import com.example.data.db.GraphicsQuality
import com.google.android.filament.Engine
import com.google.android.filament.Scene

/**
 * Throttled, zero-allocation distance LOD controller that:
 * - Culls fine/medium dressing props and bushes beyond quality-tiered distances with hysteresis.
 * - Toggles shadow-casting on distant trees and fences so the directional shadow map focuses on
 *   the foreground village while keeping distant silhouettes visible.
 */
class SceneLodManager(
    private val engine: Engine,
    private val scene: Scene,
) {
    private class CullEntry(
        val x: Float,
        val z: Float,
        val entities: IntArray,
        val tier: LodTier,
        var visible: Boolean = true,
    )

    private class ShadowEntry(
        val x: Float,
        val z: Float,
        val renderableEntities: IntArray,
        var casting: Boolean = true,
    )

    private val cullEntries = ArrayList<CullEntry>(64)
    private val shadowEntries = ArrayList<ShadowEntry>(80)

    private var timer: Float = 0f
    private var lastCamX: Float = Float.NaN
    private var lastCamZ: Float = Float.NaN
    private var lastQuality: GraphicsQuality? = null

    fun registerCullable(x: Float, z: Float, entities: IntArray, tier: LodTier) {
        if (entities.isEmpty()) return
        cullEntries.add(CullEntry(x, z, entities, tier, visible = true))
    }

    fun registerShadowCaster(x: Float, z: Float, entities: IntArray) {
        if (entities.isEmpty()) return
        val rm = engine.renderableManager
        var renderableCount = 0
        for (e in entities) {
            if (rm.getInstance(e) != 0) renderableCount += 1
        }
        if (renderableCount == 0) return
        val filtered = IntArray(renderableCount)
        var cursor = 0
        for (e in entities) {
            if (rm.getInstance(e) != 0) {
                filtered[cursor++] = e
            }
        }
        shadowEntries.add(ShadowEntry(x, z, filtered, casting = true))
    }

    fun update(dt: Float, camX: Float, camZ: Float, quality: GraphicsQuality, force: Boolean = false) {
        timer += dt
        val qualityChanged = quality != lastQuality
        if (!force && !qualityChanged) {
            if (timer < VillageLodPolicy.UPDATE_INTERVAL_SECONDS) return
            if (!lastCamX.isNaN()) {
                val dx = camX - lastCamX
                val dz = camZ - lastCamZ
                if (dx * dx + dz * dz < VillageLodPolicy.CAMERA_MOVE_THRESHOLD_SQ) return
            }
        }
        timer = 0f
        lastCamX = camX
        lastCamZ = camZ
        lastQuality = quality

        val profile = VillageLodPolicy.profileFor(quality)
        val allowShadows = quality != GraphicsQuality.LOW && profile.shadowCasterCutoffDist > 0f

        for (i in 0 until cullEntries.size) {
            val entry = cullEntries[i]
            val dx = entry.x - camX
            val dz = entry.z - camZ
            val cutoff = VillageLodPolicy.cutoffFor(profile, entry.tier)
            val desired = VillageLodPolicy.shouldBeVisible(dx * dx + dz * dz, entry.visible, cutoff)
            if (desired != entry.visible) {
                entry.visible = desired
                if (desired) {
                    scene.addEntities(entry.entities)
                } else {
                    scene.removeEntities(entry.entities)
                }
            }
        }

        val rm = engine.renderableManager
        for (i in 0 until shadowEntries.size) {
            val entry = shadowEntries[i]
            val desired = if (!allowShadows) {
                false
            } else {
                val dx = entry.x - camX
                val dz = entry.z - camZ
                VillageLodPolicy.shouldBeVisible(
                    dx * dx + dz * dz,
                    entry.casting,
                    profile.shadowCasterCutoffDist,
                )
            }
            if (desired != entry.casting) {
                entry.casting = desired
                val list = entry.renderableEntities
                for (k in list.indices) {
                    val ri = rm.getInstance(list[k])
                    if (ri != 0) {
                        rm.setCastShadows(ri, desired)
                    }
                }
            }
        }
    }

    fun clear() {
        cullEntries.clear()
        shadowEntries.clear()
        lastQuality = null
        lastCamX = Float.NaN
        lastCamZ = Float.NaN
    }
}
