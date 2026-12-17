package com.example.engine.render

import com.example.data.db.GraphicsQuality
import com.google.android.filament.Engine
import com.google.android.filament.LightManager
import com.google.android.filament.View

/**
 * Scales Filament rendering cost cleanly across entry-level, mid-range, and flagship Android GPUs,
 * synchronized with [VillageLodPolicy] shadow, bloom, and distance budgets.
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
        val bloom = View.BloomOptions()
        val vignette = View.VignetteOptions()
        val lod = VillageLodPolicy.profileFor(quality)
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
                vignette.enabled = false
                if (sunInst != 0) lm.setShadowCaster(sunInst, false)
            }
            GraphicsQuality.MEDIUM -> {
                dynRes.enabled = true
                dynRes.minScale = 0.78f
                dynRes.maxScale = 0.92f
                view.antiAliasing = View.AntiAliasing.FXAA
                msaa.enabled = false
                ao.enabled = false
                view.setShadowType(View.ShadowType.PCF)
                view.setShadowingEnabled(true)
                view.dithering = View.Dithering.TEMPORAL
                vignette.enabled = false
                if (sunInst != 0) lm.setShadowCaster(sunInst, true)
            }
            GraphicsQuality.HIGH -> {
                dynRes.enabled = false
                view.antiAliasing = View.AntiAliasing.FXAA
                msaa.enabled = true
                msaa.sampleCount = 2
                ao.enabled = true
                ao.resolution = 0.5f
                ao.radius = 0.38f
                ao.power = 1.15f
                ao.intensity = 0.90f
                view.setShadowType(View.ShadowType.PCF)
                view.setShadowingEnabled(true)
                view.dithering = View.Dithering.TEMPORAL
                vignette.enabled = true
                vignette.midPoint = 0.72f
                vignette.roundness = 0.75f
                vignette.feather = 0.45f
                vignette.color = floatArrayOf(0.05f, 0.06f, 0.05f, 0.55f)
                if (sunInst != 0) lm.setShadowCaster(sunInst, true)
            }
        }

        bloom.enabled = lod.enableNightBloom
        bloom.strength = if (lod.enableNightBloom) 0.08f else 0f
        bloom.threshold = true
        bloom.highlight = 1000f

        view.dynamicResolutionOptions = dynRes
        view.multiSampleAntiAliasingOptions = msaa
        view.ambientOcclusionOptions = ao
        view.bloomOptions = bloom
        view.vignetteOptions = vignette
    }

    fun initialShadowOptions(): LightManager.ShadowOptions = shadowOptionsFor(GraphicsQuality.MEDIUM)

    fun shadowOptionsFor(quality: GraphicsQuality): LightManager.ShadowOptions =
        LightManager.ShadowOptions().apply {
            mapSize = if (quality == GraphicsQuality.HIGH) 2048 else 1024
            shadowCascades = if (quality == GraphicsQuality.HIGH) 3 else 2
            shadowFar = if (quality == GraphicsQuality.HIGH) 60f else 44f
            shadowNearHint = 1f
            shadowFarHint = if (quality == GraphicsQuality.HIGH) 68f else 52f
            stable = true
            constantBias = if (quality == GraphicsQuality.HIGH) 0.0015f else 0.002f
            normalBias = if (quality == GraphicsQuality.HIGH) 0.025f else 0.02f
        }
}
