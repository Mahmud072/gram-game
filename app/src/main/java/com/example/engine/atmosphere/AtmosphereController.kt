package com.example.engine.atmosphere

import com.example.data.db.WeatherType
import com.example.domain.BangladeshSeason
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

data class AtmosphereLighting(
    val sunDirX: Float,
    val sunDirY: Float,
    val sunDirZ: Float,
    val sunColorR: Float,
    val sunColorG: Float,
    val sunColorB: Float,
    val sunIntensityLux: Float,
    val ambientIntensity: Float,
    val skyR: Float,
    val skyG: Float,
    val skyB: Float,
    val fogR: Float,
    val fogG: Float,
    val fogB: Float,
    val fogDistance: Float,
    val fogDensity: Float,
    val wetnessFactor: Float, // 0 = dry, 1 = soaked
    val isRaining: Boolean,
    val dayFraction: Float = 0.5f,
    val starAlpha: Float = 0f,
    val cloudTintR: Float = 0.96f,
    val cloudTintG: Float = 0.96f,
    val cloudTintB: Float = 0.98f,
)

/**
 * Evaluates physically grounded Bangladeshi day/night lighting & weather transitions across
 * Morning, Noon, Afternoon, Evening, and Night.
 */
object AtmosphereController {
    private data class Keyframe(
        val hour: Float,
        val sky: FloatArray,
        val fog: FloatArray,
        val sun: FloatArray,
        val sunLux: Float,
        val ambient: Float,
    )

    // Linear-friendly natural Bengal atmospheric keyframes (golden sunrise, bright humid noon, warm dusk, calm moonlit night)
    private val keyframes = listOf(
        Keyframe(0.0f, floatArrayOf(0.04f, 0.06f, 0.12f), floatArrayOf(0.05f, 0.07f, 0.13f), floatArrayOf(0.55f, 0.68f, 0.96f), 8_500f, 5_500f),
        Keyframe(5.0f, floatArrayOf(0.11f, 0.14f, 0.24f), floatArrayOf(0.18f, 0.19f, 0.27f), floatArrayOf(0.95f, 0.72f, 0.56f), 14_000f, 10_000f),
        Keyframe(6.2f, floatArrayOf(0.80f, 0.56f, 0.38f), floatArrayOf(0.88f, 0.68f, 0.50f), floatArrayOf(1.00f, 0.80f, 0.52f), 68_000f, 26_000f),
        Keyframe(8.0f, floatArrayOf(0.48f, 0.72f, 0.90f), floatArrayOf(0.78f, 0.84f, 0.84f), floatArrayOf(1.00f, 0.93f, 0.78f), 102_000f, 38_000f),
        Keyframe(12.5f, floatArrayOf(0.38f, 0.66f, 0.94f), floatArrayOf(0.72f, 0.82f, 0.88f), floatArrayOf(1.00f, 0.96f, 0.88f), 122_000f, 46_000f),
        Keyframe(16.2f, floatArrayOf(0.54f, 0.68f, 0.84f), floatArrayOf(0.84f, 0.78f, 0.74f), floatArrayOf(1.00f, 0.88f, 0.68f), 94_000f, 35_000f),
        Keyframe(18.0f, floatArrayOf(0.82f, 0.48f, 0.32f), floatArrayOf(0.86f, 0.56f, 0.38f), floatArrayOf(1.00f, 0.66f, 0.42f), 50_000f, 22_000f),
        Keyframe(19.3f, floatArrayOf(0.14f, 0.17f, 0.30f), floatArrayOf(0.16f, 0.19f, 0.28f), floatArrayOf(0.62f, 0.72f, 0.95f), 10_500f, 8_000f),
        Keyframe(24.0f, floatArrayOf(0.04f, 0.06f, 0.12f), floatArrayOf(0.05f, 0.07f, 0.13f), floatArrayOf(0.55f, 0.68f, 0.96f), 8_500f, 5_500f),
    )

    fun evaluate(
        timeOfDayMinutes: Float,
        weather: WeatherType,
        season: BangladeshSeason? = null,
    ): AtmosphereLighting {
        val m = ((timeOfDayMinutes % 1440f) + 1440f) % 1440f
        val hour = m / 60f

        var k0 = keyframes.first()
        var k1 = keyframes.last()
        for (i in 0 until keyframes.lastIndex) {
            if (hour >= keyframes[i].hour && hour <= keyframes[i + 1].hour) {
                k0 = keyframes[i]
                k1 = keyframes[i + 1]
                break
            }
        }
        val span = max(0.001f, k1.hour - k0.hour)
        val t = ((hour - k0.hour) / span).coerceIn(0f, 1f)

        var skyR = lerp(k0.sky[0], k1.sky[0], t)
        var skyG = lerp(k0.sky[1], k1.sky[1], t)
        var skyB = lerp(k0.sky[2], k1.sky[2], t)
        var fogR = lerp(k0.fog[0], k1.fog[0], t)
        var fogG = lerp(k0.fog[1], k1.fog[1], t)
        var fogB = lerp(k0.fog[2], k1.fog[2], t)
        var sunR = lerp(k0.sun[0], k1.sun[0], t)
        var sunG = lerp(k0.sun[1], k1.sun[1], t)
        var sunB = lerp(k0.sun[2], k1.sun[2], t)
        var sunLux = lerp(k0.sunLux, k1.sunLux, t)
        var ambient = lerp(k0.ambient, k1.ambient, t)

        // Sun rises east (+X) at ~05:45 and sets west (-X) at ~18:15; at night use soft high moonlight arc
        val dayFraction = ((hour - 5.75f) / 12.5f)
        val (dirX, dirY, dirZ) = if (dayFraction in 0f..1f) {
            val elev = sin(dayFraction * PI.toFloat()).coerceAtLeast(0.12f) * 1.22f
            val azim = (dayFraction - 0.5f) * PI.toFloat() * 0.95f
            // Filament directional light vector points FROM light TOWARD scene
            val sx = -sin(azim) * cos(elev)
            val sy = -sin(elev).coerceAtLeast(0.22f)
            val sz = -0.34f
            normalize(-sx, sy, sz)
        } else {
            normalize(-0.35f, -0.78f, 0.35f)
        }

        // Weather modulation — wide Golden Bengal clear horizon so outer zones and arches stay crisp
        var fogDist = 54f
        var fogDensity = 0.0065f
        var wetness = 0f
        when (weather) {
            WeatherType.SUNNY -> Unit
            WeatherType.CLOUDY -> {
                skyR = lerp(skyR, 0.50f, 0.42f)
                skyG = lerp(skyG, 0.54f, 0.42f)
                skyB = lerp(skyB, 0.58f, 0.40f)
                fogR = lerp(fogR, 0.52f, 0.45f)
                fogG = lerp(fogG, 0.56f, 0.45f)
                fogB = lerp(fogB, 0.58f, 0.45f)
                sunLux *= 0.62f
                ambient *= 0.90f
                fogDist = 22f
                fogDensity = 0.016f
                wetness = 0.25f
            }
            WeatherType.RAINY -> {
                skyR = lerp(skyR, 0.28f, 0.62f)
                skyG = lerp(skyG, 0.34f, 0.60f)
                skyB = lerp(skyB, 0.39f, 0.56f)
                fogR = lerp(fogR, 0.34f, 0.66f)
                fogG = lerp(fogG, 0.39f, 0.64f)
                fogB = lerp(fogB, 0.43f, 0.62f)
                sunR = lerp(sunR, 0.72f, 0.55f)
                sunG = lerp(sunG, 0.78f, 0.55f)
                sunB = lerp(sunB, 0.84f, 0.50f)
                sunLux *= 0.36f
                ambient *= 0.78f
                fogDist = 14f
                fogDensity = 0.025f
                wetness = 1.0f
            }
        }

        // Seasonal atmospheric palette modulation (omitted when season == null for M1-M4 exact parity)
        val isDaytime = dayFraction in 0.02f..0.98f
        if (season != null) {
            when (season) {
                BangladeshSeason.GRISHMO -> {
                    if (isDaytime) {
                        sunR = lerp(sunR, 1.0f, 0.14f)
                        sunG = lerp(sunG, 0.92f, 0.10f)
                        fogR = lerp(fogR, 0.90f, 0.10f)
                    }
                    fogDist *= 1.06f
                }
                BangladeshSeason.BORSHA -> {
                    skyR = lerp(skyR, 0.34f, 0.16f)
                    skyG = lerp(skyG, 0.44f, 0.14f)
                    skyB = lerp(skyB, 0.50f, 0.12f)
                    fogR = lerp(fogR, 0.42f, 0.16f)
                    fogG = lerp(fogG, 0.49f, 0.14f)
                    fogB = lerp(fogB, 0.54f, 0.14f)
                    fogDist *= 0.88f
                    fogDensity *= 1.12f
                }
                BangladeshSeason.SHOROT -> {
                    if (isDaytime && weather == WeatherType.SUNNY) {
                        skyR = lerp(skyR, 0.30f, 0.16f)
                        skyG = lerp(skyG, 0.64f, 0.12f)
                        skyB = lerp(skyB, 0.98f, 0.22f)
                    }
                    fogDist *= 1.18f
                    fogDensity *= 0.85f
                }
                BangladeshSeason.HEMONTO -> {
                    if (isDaytime) {
                        sunR = lerp(sunR, 1.0f, 0.18f)
                        sunG = lerp(sunG, 0.84f, 0.16f)
                        sunB = lerp(sunB, 0.62f, 0.16f)
                        fogR = lerp(fogR, 0.88f, 0.18f)
                        fogG = lerp(fogG, 0.78f, 0.14f)
                        fogB = lerp(fogB, 0.62f, 0.14f)
                    }
                }
                BangladeshSeason.SHEET -> {
                    val morningMist = if (hour in 4.6f..10.8f) {
                        val peak = 1f - (kotlin.math.abs(hour - 7.0f) / 3.8f).coerceIn(0f, 1f)
                        peak
                    } else {
                        0.18f
                    }
                    fogR = lerp(fogR, 0.78f, 0.34f * morningMist)
                    fogG = lerp(fogG, 0.84f, 0.34f * morningMist)
                    fogB = lerp(fogB, 0.90f, 0.38f * morningMist)
                    fogDist *= (1f - 0.38f * morningMist)
                    fogDensity *= (1f + 0.58f * morningMist)
                }
                BangladeshSeason.BOSHONTO -> {
                    if (isDaytime) {
                        skyR = lerp(skyR, 0.52f, 0.10f)
                        skyG = lerp(skyG, 0.76f, 0.10f)
                        skyB = lerp(skyB, 0.94f, 0.10f)
                    }
                    fogDist *= 1.08f
                }
            }
        }

        val baseNight = NightLightingPlanner.computeNightGlowFactor(m, WeatherType.SUNNY)
        val starWeather = when (weather) {
            WeatherType.SUNNY -> 1.0f
            WeatherType.CLOUDY -> 0.42f
            WeatherType.RAINY -> 0.06f
        }
        val starAlpha = (baseNight * starWeather).coerceIn(0f, 1f)

        var cloudR = lerp(0.98f, 0.34f, baseNight * 0.78f)
        var cloudG = lerp(0.97f, 0.39f, baseNight * 0.75f)
        var cloudB = lerp(1.00f, 0.54f, baseNight * 0.66f)
        if (weather == WeatherType.CLOUDY) {
            cloudR = lerp(cloudR, 0.72f, 0.38f)
            cloudG = lerp(cloudG, 0.75f, 0.38f)
            cloudB = lerp(cloudB, 0.80f, 0.35f)
        } else if (weather == WeatherType.RAINY) {
            cloudR = lerp(cloudR, 0.44f, 0.64f)
            cloudG = lerp(cloudG, 0.48f, 0.62f)
            cloudB = lerp(cloudB, 0.54f, 0.58f)
        } else if (season == BangladeshSeason.HEMONTO && isDaytime) {
            cloudR = lerp(cloudR, 1.0f, 0.14f)
            cloudG = lerp(cloudG, 0.90f, 0.12f)
            cloudB = lerp(cloudB, 0.76f, 0.12f)
        }
        if (hour in 5.2f..7.2f || hour in 16.8f..19.0f) {
            cloudR = lerp(cloudR, 1.0f, 0.28f)
            cloudG = lerp(cloudG, 0.78f, 0.24f)
            cloudB = lerp(cloudB, 0.64f, 0.22f)
        }

        return AtmosphereLighting(
            sunDirX = dirX,
            sunDirY = dirY,
            sunDirZ = dirZ,
            sunColorR = sunR,
            sunColorG = sunG,
            sunColorB = sunB,
            sunIntensityLux = sunLux,
            ambientIntensity = ambient,
            skyR = skyR,
            skyG = skyG,
            skyB = skyB,
            fogR = fogR,
            fogG = fogG,
            fogB = fogB,
            fogDistance = fogDist,
            fogDensity = fogDensity,
            wetnessFactor = wetness,
            isRaining = weather == WeatherType.RAINY,
            dayFraction = dayFraction,
            starAlpha = starAlpha,
            cloudTintR = cloudR,
            cloudTintG = cloudG,
            cloudTintB = cloudB,
        )
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun normalize(x: Float, y: Float, z: Float): Triple<Float, Float, Float> {
        val len = kotlin.math.sqrt(x * x + y * y + z * z).coerceAtLeast(1e-5f)
        return Triple(x / len, y / len, z / len)
    }
}
