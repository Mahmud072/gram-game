package com.example.engine.render

import com.example.data.db.GraphicsQuality
import com.google.android.filament.Engine
import com.google.android.filament.LightManager
import com.google.android.filament.View

/**
 * Scales Filament rendering cost cleanly across entry-level, mid-range, and flagship Android GPUs.
 */
object GraphicsProfileApplier {
    fun apply(
        quality: GraphicsQuality,
        engine: Engine,
        view: View,
        sunEntity: Int,
    ) {
        val dynRes = View.DynamicResolutionOptions()
        val ao = View.AmbientOcclusionOptions()
        val msaa = View.MultiSampleAntiAliasingOptions()
        val lm = engine.lightManager
        val sunInst = lm.getInstance(sunEntity)

        when (quality) {
            GraphicsQuality.LOW -> {
                dynRes.enabled = true
                dynRes.minScale = 0.65f
                dynRes.maxScale = 0.78f
                view.antiAliasing = View.AntiAliasing.NONE
                msaa.enabled = false
                ao.enabled = false
                view.setShadowingEnabled(false)
                view.dithering = View.Dithering.NONE
                if (sunInst != 0) lm.setShadowCaster(sunInst, false)
            }
            GraphicsQuality.MEDIUM -> {
                dynRes.enabled = true
                dynRes.minScale = 0.78f
                dynRes.maxScale = 0.92f
                view.antiAliasing = View.AntiAliasing.FXAA
                msaa.enabled = false
                ao.enabled = false
                view.setShadowingEnabled(true)
                view.dithering = View.Dithering.TEMPORAL
                if (sunInst != 0) {
                    lm.setShadowCaster(sunInst, true)
                }
            }
            GraphicsQuality.HIGH -> {
                dynRes.enabled = false
                view.antiAliasing = View.AntiAliasing.FXAA
                msaa.enabled = true
                msaa.sampleCount = 2
                ao.enabled = true
                ao.resolution = 0.5f
                ao.radius = 0.45f
                ao.intensity = 1.0f
                view.setShadowingEnabled(true)
                view.dithering = View.Dithering.TEMPORAL
                if (sunInst != 0) {
                    lm.setShadowCaster(sunInst, true)
                }
            }
        }

        view.dynamicResolutionOptions = dynRes
        view.multiSampleAntiAliasingOptions = msaa
        view.ambientOcclusionOptions = ao
    }

    fun initialShadowOptions(): LightManager.ShadowOptions = LightManager.ShadowOptions().apply {
        mapSize = 1024
        shadowCascades = 2
        shadowFar = 48f
        shadowNearHint = 1f
        shadowFarHint = 56f
        stable = true
        constantBias = 0.002f
        normalBias = 0.02f
    }
}
