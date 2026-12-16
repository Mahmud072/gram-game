package com.example.engine.atmosphere

import android.util.Log
import com.example.data.db.GraphicsQuality
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.IndirectLight
import com.google.android.filament.Scene
import com.google.android.filament.Texture
import com.google.android.filament.ToneMapper
import com.google.android.filament.utils.IBLPrefilterContext
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Provides Milestone 6 realistic PBR lighting helpers on top of [AtmosphereController]:
 * - Dynamic 3-band spherical harmonics (SH) diffuse irradiance matching time-of-day, weather, and
 *   olive-earth rural ground bounce (without double-darkening against `ambientIntensity`).
 * - Runtime procedural tropical-sky equirectangular texture prefiltered into a specular reflection
 *   cubemap via [IBLPrefilterContext] for Medium/High tiers (gracefully falling back to SH-only).
 * - Filmic `AgX` tone mapping and subtle natural color grading for Medium/High tiers.
 */
object RealisticLightingController {
    private const val TAG = "RealisticLighting"
    const val IBL_EQUIRECT_WIDTH = 128
    const val IBL_EQUIRECT_HEIGHT = 64
    const val SH_UPDATE_THRESHOLD = 0.035f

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
     * Fills a direct RGBA8 sRGB equirectangular buffer depicting a balanced tropical rural sky:
     * clear sky-blue zenith, soft warm-white hazy horizon, gentle elevated sun glow for natural
     * specular glints on water/tin/eyes, and muted olive-earth ground hemisphere.
     */
    fun fillSkyEquirectangularRgba(
        width: Int,
        height: Int,
        out: ByteBuffer,
    ) {
        out.clear()
        val sunX = 0.48f
        val sunY = 0.76f
        val sunZ = 0.44f
        val sunLen = sqrt(sunX * sunX + sunY * sunY + sunZ * sunZ)
        val sx = sunX / sunLen
        val sy = sunY / sunLen
        val sz = sunZ / sunLen

        for (y in 0 until height) {
            val v = (y + 0.5f) / height.toFloat() // 0 = zenith (+Y), 1 = nadir (-Y)
            val theta = v * PI.toFloat()
            val sinTheta = sin(theta)
            val dy = cos(theta)
            for (x in 0 until width) {
                val u = (x + 0.5f) / width.toFloat()
                val phi = (u - 0.5f) * (2f * PI.toFloat())
                val dx = sinTheta * cos(phi)
                val dz = sinTheta * sin(phi)

                val r: Float
                val g: Float
                val b: Float
                if (dy >= 0f) {
                    val h = dy.pow(0.58f)
                    // Soft humid horizon -> serene Bengal blue zenith
                    var sr = lerp(0.84f, 0.36f, h)
                    var sg = lerp(0.88f, 0.63f, h)
                    var sb = lerp(0.90f, 0.92f, h)
                    val dot = max(0f, dx * sx + dy * sy + dz * sz)
                    val halo = dot.pow(10f) * 0.24f
                    val core = dot.pow(96f) * 0.55f
                    sr += halo * 1.00f + core * 1.00f
                    sg += halo * 0.94f + core * 0.97f
                    sb += halo * 0.80f + core * 0.88f
                    r = sr
                    g = sg
                    b = sb
                } else {
                    val gAmt = (-dy).pow(0.55f)
                    // Hazy horizon -> sunlit olive grass & warm rural earth bounce
                    r = lerp(0.76f, 0.24f, gAmt)
                    g = lerp(0.80f, 0.31f, gAmt)
                    b = lerp(0.80f, 0.20f, gAmt)
                }

                out.put(toUByte(r))
                out.put(toUByte(g))
                out.put(toUByte(b))
                out.put(0xFF.toByte())
            }
        }
        out.flip()
    }

    fun buildColorGrading(engine: Engine, quality: GraphicsQuality): ColorGrading? {
        if (quality == GraphicsQuality.LOW) return null
        return runCatching {
            val isHigh = quality == GraphicsQuality.HIGH
            ColorGrading.Builder()
                .quality(if (isHigh) ColorGrading.QualityLevel.HIGH else ColorGrading.QualityLevel.MEDIUM)
                .toneMapper(ToneMapper.Agx())
                .gamutMapping(true)
                .contrast(if (isHigh) 1.06f else 1.04f)
                .vibrance(if (isHigh) 1.08f else 1.05f)
                .saturation(if (isHigh) 1.03f else 1.02f)
                .build(engine)
        }.onFailure {
            Log.w(TAG, "AgX color grading unavailable; falling back to default tone mapping", it)
        }.getOrNull()
    }

    /**
     * Generates and prefilters a specular IBL reflection cubemap once on the Filament thread.
     * Destroys all temporary resources before returning; returns `null` if the GPU/driver rejects
     * runtime prefiltering so callers fall back seamlessly to SH-only ambient lighting.
     */
    fun buildPrefilteredReflections(engine: Engine): Texture? {
        var prefilterCtx: IBLPrefilterContext? = null
        var eqToCube: IBLPrefilterContext.EquirectangularToCubemap? = null
        var specFilter: IBLPrefilterContext.SpecularFilter? = null
        var equirectTex: Texture? = null
        var rawCubemap: Texture? = null
        return try {
            val pixels = ByteBuffer.allocateDirect(IBL_EQUIRECT_WIDTH * IBL_EQUIRECT_HEIGHT * 4)
            fillSkyEquirectangularRgba(IBL_EQUIRECT_WIDTH, IBL_EQUIRECT_HEIGHT, pixels)

            equirectTex = Texture.Builder()
                .width(IBL_EQUIRECT_WIDTH)
                .height(IBL_EQUIRECT_HEIGHT)
                .levels(1)
                .sampler(Texture.Sampler.SAMPLER_2D)
                .format(Texture.InternalFormat.SRGB8_A8)
                .usage(Texture.Usage.DEFAULT)
                .build(engine)
            equirectTex.setImage(
                engine,
                0,
                Texture.PixelBufferDescriptor(pixels, Texture.Format.RGBA, Texture.Type.UBYTE),
            )

            prefilterCtx = IBLPrefilterContext(engine)
            eqToCube = IBLPrefilterContext.EquirectangularToCubemap(prefilterCtx)
            rawCubemap = eqToCube.run(equirectTex)
            specFilter = IBLPrefilterContext.SpecularFilter(prefilterCtx)
            specFilter.run(rawCubemap)
        } catch (t: Throwable) {
            Log.w(TAG, "Runtime IBL reflection prefilter failed; continuing with SH-only IBL", t)
            null
        } finally {
            rawCubemap?.let { runCatching { engine.destroyTexture(it) } }
            equirectTex?.let { runCatching { engine.destroyTexture(it) } }
            specFilter?.let { runCatching { it.destroy() } }
            eqToCube?.let { runCatching { it.destroy() } }
            prefilterCtx?.let { runCatching { it.destroy() } }
        }
    }

    fun applyIndirectLight(
        engine: Engine,
        scene: Scene,
        current: IndirectLight?,
        reflectionCubemap: Texture?,
        sh: FloatArray,
        intensity: Float,
    ): IndirectLight {
        val builder = IndirectLight.Builder()
            .irradiance(3, sh)
            .intensity(intensity)
        if (reflectionCubemap != null) {
            builder.reflections(reflectionCubemap)
        }
        val next = builder.build(engine)
        scene.indirectLight = next
        if (current != null && current !== next) {
            runCatching { engine.destroyIndirectLight(current) }
        }
        return next
    }

    private fun safeChannel(v: Float): Float = if (v.isFinite()) v.coerceIn(0f, 1.5f) else 0.5f

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun toUByte(v: Float): Byte = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
}
