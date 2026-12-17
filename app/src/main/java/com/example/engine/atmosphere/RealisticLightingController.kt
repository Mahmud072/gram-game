package com.example.engine.atmosphere

import android.os.Build
import android.util.Log
import com.example.data.db.GraphicsQuality
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.IndirectLight
import com.google.android.filament.Scene
import com.google.android.filament.ToneMapper
import java.lang.ref.Reference
import kotlin.math.abs
import kotlin.math.max

/**
 * Provides safe, deterministic realistic PBR lighting helpers on top of [AtmosphereController]:
 * - Dynamic 3-band spherical harmonics (SH) diffuse irradiance matching time-of-day, weather, and
 *   olive-earth rural ground bounce (without double-darkening against `ambientIntensity`).
 * - Filmic `AgX` tone mapping and subtle natural color grading for Medium/High tiers (deferred
 *   until after baseline startup frames complete and disabled automatically in Safe Mode).
 *
 * Runtime `IBLPrefilterContext` cubemap prefiltering is intentionally removed because Filament
 * 1.68.5 enforces native `PreconditionPanic` (`SIGABRT`) checks (full mipmap chain + offscreen
 * filter targets) that bypass Kotlin `try/catch` and abort the process on mobile GPUs.
 */
object RealisticLightingController {
    private const val TAG = "RealisticLighting"
    const val SH_UPDATE_THRESHOLD = 0.035f
    const val RUNTIME_IBL_PREFILTER_ENABLED = false
    const val TIN_SH_ONLY_METALLIC = 0.24f
    const val TIN_SH_ONLY_ROUGHNESS = 0.50f

    /**
     * Computes 9 RGB 3-band spherical harmonics coefficients (27 floats) in Filament's Y-up layout
     * (`L00`, `L1,-1` [+Y], `L1,0` [+Z], `L1,1` [+X], `L2,*`).
     *
     * Because [IndirectLight.setIntensity] already carries the full day-to-night lux range
     * (`5,500..44,000`), this function preserves chromaticity and normalizes overall irradiance so
     * night stays calm and readable instead of being double-darkened.
     */
    fun computeDynamicSh(
        lighting: AtmosphereLighting,
        out: FloatArray = FloatArray(27),
    ): FloatArray {
        out.fill(0f)

        val rawSkyR = safeChannel(lighting.skyR)
        val rawSkyG = safeChannel(lighting.skyG)
        val rawSkyB = safeChannel(lighting.skyB)
        val rawFogR = safeChannel(lighting.fogR)
        val rawFogG = safeChannel(lighting.fogG)
        val rawFogB = safeChannel(lighting.fogB)
        val rawSunR = safeChannel(lighting.sunColorR)
        val rawSunG = safeChannel(lighting.sunColorG)
        val rawSunB = safeChannel(lighting.sunColorB)

        val skyLum = max(0.05f, 0.2126f * rawSkyR + 0.7152f * rawSkyG + 0.0722f * rawSkyB)
        val fogLum = max(0.05f, 0.2126f * rawFogR + 0.7152f * rawFogG + 0.0722f * rawFogB)

        // Normalize sky & horizon chromaticity into a balanced 0.62..1.05 working range
        val skyScale = (0.92f / skyLum).coerceIn(0.85f, 4.5f)
        val skyR = (rawSkyR * skyScale).coerceIn(0.28f, 1.05f)
        val skyG = (rawSkyG * skyScale).coerceIn(0.32f, 1.05f)
        val skyB = (rawSkyB * skyScale).coerceIn(0.36f, 1.15f)

        val fogScale = (0.86f / fogLum).coerceIn(0.80f, 3.8f)
        val fogR = (rawFogR * fogScale).coerceIn(0.30f, 1.00f)
        val fogG = (rawFogG * fogScale).coerceIn(0.32f, 1.00f)
        val fogB = (rawFogB * fogScale).coerceIn(0.34f, 1.05f)

        // Olive-earth rural ground bounce modulated by ambient horizon & rain darkening
        val wetDim = 1f - lighting.wetnessFactor.coerceIn(0f, 1f) * 0.22f
        val gndR = (0.34f * 0.5f + fogR * 0.36f) * wetDim
        val gndG = (0.40f * 0.5f + fogG * 0.40f) * wetDim
        val gndB = (0.28f * 0.5f + fogB * 0.30f) * wetDim

        // L00 (DC): hemisphere average (sky 0.40, horizon 0.36, ground bounce 0.24)
        out[0] = (skyR * 0.40f + fogR * 0.36f + gndR * 0.24f).coerceIn(0.36f, 0.94f)
        out[1] = (skyG * 0.40f + fogG * 0.36f + gndG * 0.24f).coerceIn(0.38f, 0.94f)
        out[2] = (skyB * 0.40f + fogB * 0.36f + gndB * 0.24f).coerceIn(0.40f, 0.98f)

        // L1,-1 (+Y): sky zenith vs. rural ground contrast
        val vertGain = if (lighting.isRaining) 0.22f else 0.34f
        out[3] = ((skyR - gndR) * vertGain).coerceIn(-0.45f, 0.45f)
        out[4] = ((skyG - gndG) * vertGain).coerceIn(-0.45f, 0.45f)
        out[5] = ((skyB - gndB) * vertGain).coerceIn(-0.45f, 0.45f)

        // L1,0 (+Z) & L1,1 (+X): soft directional sun/moon scatter (sunDir points light -> scene)
        val toSunX = if (lighting.sunDirX.isFinite()) -lighting.sunDirX else 0.35f
        val toSunZ = if (lighting.sunDirZ.isFinite()) -lighting.sunDirZ else 0.30f
        val scatterGain = when {
            lighting.isRaining -> 0.05f
            lighting.sunIntensityLux < 18_000f -> 0.10f
            else -> 0.16f
        }
        out[6] = (toSunZ * rawSunR * scatterGain).coerceIn(-0.30f, 0.30f)
        out[7] = (toSunZ * rawSunG * scatterGain).coerceIn(-0.30f, 0.30f)
        out[8] = (toSunZ * rawSunB * scatterGain).coerceIn(-0.30f, 0.30f)

        out[9] = (toSunX * rawSunR * scatterGain).coerceIn(-0.30f, 0.30f)
        out[10] = (toSunX * rawSunG * scatterGain).coerceIn(-0.30f, 0.30f)
        out[11] = (toSunX * rawSunB * scatterGain).coerceIn(-0.30f, 0.30f)

        // L2,0: subtle zenith/equator tonal depth
        out[18] = (0.04f * (1f - lighting.wetnessFactor.coerceIn(0f, 1f) * 0.35f)).coerceIn(0.01f, 0.06f)
        out[19] = (0.042f * (1f - lighting.wetnessFactor.coerceIn(0f, 1f) * 0.35f)).coerceIn(0.01f, 0.06f)
        out[20] = (0.050f * (1f - lighting.wetnessFactor.coerceIn(0f, 1f) * 0.30f)).coerceIn(0.01f, 0.07f)

        return out
    }

    fun maxShDelta(a: FloatArray, b: FloatArray): Float {
        val len = minOf(a.size, b.size)
        var worst = 0f
        for (i in 0 until len) {
            val d = abs(a[i] - b[i])
            if (d > worst) worst = d
        }
        return worst
    }

    /**
     * Builds filmic `AgX` color grading for Medium/High tiers.
     *
     * Filament's `ColorGrading.Builder.toneMapper(...)` forwards a raw native pointer without
     * retaining a strong Java reference to the [ToneMapper] instance, while [ToneMapper] frees
     * its native handle in `finalize()`. We therefore pin [toneMapper] alive across `build(engine)`
     * and release it immediately afterward without retaining any global reference.
     */
    fun buildColorGrading(engine: Engine, quality: GraphicsQuality): ColorGrading? {
        if (quality == GraphicsQuality.LOW) return null
        return runCatching {
            val isHigh = quality == GraphicsQuality.HIGH
            val toneMapper = ToneMapper.Agx()
            val built = try {
                ColorGrading.Builder()
                    .quality(if (isHigh) ColorGrading.QualityLevel.HIGH else ColorGrading.QualityLevel.MEDIUM)
                    .toneMapper(toneMapper)
                    .gamutMapping(true)
                    .contrast(if (isHigh) 1.06f else 1.04f)
                    .vibrance(if (isHigh) 1.08f else 1.05f)
                    .saturation(if (isHigh) 1.03f else 1.02f)
                    .build(engine)
            } finally {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    Reference.reachabilityFence(toneMapper)
                } else if (System.identityHashCode(toneMapper) == Int.MIN_VALUE) {
                    Log.v(TAG, "ToneMapper pinned during ColorGrading build")
                }
            }
            built
        }.onFailure {
            Log.w(TAG, "AgX color grading unavailable; falling back to default tone mapping", it)
        }.getOrNull()
    }

    fun applyIndirectLight(
        engine: Engine,
        scene: Scene,
        current: IndirectLight?,
        sh: FloatArray,
        intensity: Float,
    ): IndirectLight {
        val next = IndirectLight.Builder()
            .irradiance(3, sh)
            .intensity(intensity)
            .build(engine)
        scene.indirectLight = next
        if (current != null && current !== next) {
            runCatching { engine.destroyIndirectLight(current) }
        }
        return next
    }

    private fun safeChannel(v: Float): Float = if (v.isFinite()) v.coerceIn(0f, 1.5f) else 0.5f
}
