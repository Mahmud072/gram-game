package com.example.engine.atmosphere

import com.example.data.db.WeatherType
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Pure planner driving dusk-to-dawn lantern and window glow intensity with subtle monsoon
 * twilight warmth and gentle oil-lantern (hariken) flicker.
 */
object NightLightingPlanner {
    // Tuned against AtmosphereController's night moonlight (8,500 lux / 5,500 ambient, ISO 240)
    const val MAX_LANTERN_LUMENS = 165_000f
    const val LANTERN_FALLOFF_METERS = 9.5f
    const val VISIBILITY_EPSILON = 0.015f

    const val WARM_COLOR_R = 1.00f
    const val WARM_COLOR_G = 0.72f
    const val WARM_COLOR_B = 0.34f

    fun computeNightGlowFactor(timeOfDayMinutes: Float, weather: WeatherType): Float {
        if (!timeOfDayMinutes.isFinite()) return 0f
        val m = ((timeOfDayMinutes % 1440f) + 1440f) % 1440f

        // Smooth dawn turn-off (05:00-06:30) and dusk turn-on (17:30-19:30)
        val dawnOff = smoothstep(300f, 390f, m)
        val duskOn = smoothstep(1050f, 1170f, m)
        val baseNight = max(1f - dawnOff, duskOn)

        // Subtle early warmth in cloudy/rainy twilight hours (never triggers at bright sunny noon)
        val weatherBoost = when (weather) {
            WeatherType.SUNNY -> 0f
            WeatherType.CLOUDY -> 0.18f
            WeatherType.RAINY -> 0.35f
        }
        val twilightMask = if (weatherBoost > 0f) {
            val earlyMorning = 1f - smoothstep(390f, 510f, m) // 06:30-08:30
            val lateAfternoon = smoothstep(960f, 1065f, m)    // 16:00-17:45
            max(earlyMorning, lateAfternoon)
        } else {
            0f
        }

        return (baseNight + twilightMask * weatherBoost).coerceIn(0f, 1f)
    }

    fun applyCandleFlicker(baseGlow: Float, elapsedSeconds: Float, phaseOffset: Float = 0f): Float {
        if (baseGlow <= VISIBILITY_EPSILON) return 0f
        val wave = sin(elapsedSeconds * 5.2f + phaseOffset) * cos(elapsedSeconds * 3.1f + phaseOffset * 0.7f)
        val factor = 0.965f + 0.035f * wave
        return (baseGlow * factor).coerceIn(0f, 1.05f)
    }

    fun computePointLightIntensityLumens(glow: Float, maxLumens: Float = MAX_LANTERN_LUMENS): Float =
        (glow.coerceIn(0f, 1.05f) * maxLumens).coerceAtLeast(0f)

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
