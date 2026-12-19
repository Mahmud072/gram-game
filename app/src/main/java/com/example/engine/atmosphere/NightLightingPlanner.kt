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

    const val SOLAR_MAX_LUMENS = 210_000f
    const val SOLAR_FALLOFF_METERS = 13.5f
    const val SOLAR_COLOR_R = 0.96f
    const val SOLAR_COLOR_G = 0.98f
    const val SOLAR_COLOR_B = 1.00f

    const val ROAD_SOAK_SECONDS = 14.0f
    const val ROAD_DRY_SECONDS = 55.0f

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

    /**
     * Smoothly advances surface wetness in [0, 1]: soaks briskly during rain and dries slowly
     * once rain stops so paved roads retain a glossy sheen after monsoon showers.
     */
    fun stepRoadWetness(current: Float, isRaining: Boolean, dtSec: Float): Float {
        val safeCur = if (current.isFinite()) current.coerceIn(0f, 1f) else 0f
        if (!dtSec.isFinite() || dtSec <= 0f) return safeCur
        val delta = if (isRaining) dtSec / ROAD_SOAK_SECONDS else -(dtSec / ROAD_DRY_SECONDS)
        return (safeCur + delta).coerceIn(0f, 1f)
    }

    fun roadWetRoughness(wetness: Float, isPaved: Boolean): Float {
        val w = if (wetness.isFinite()) wetness.coerceIn(0f, 1f) else 0f
        return if (isPaved) {
            0.86f - w * 0.62f
        } else {
            0.92f - w * 0.34f
        }
    }

    fun roadWetAlbedoMultiplier(wetness: Float, isPaved: Boolean): Float {
        val w = if (wetness.isFinite()) wetness.coerceIn(0f, 1f) else 0f
        return if (isPaved) {
            1.0f - w * 0.30f
        } else {
            1.0f - w * 0.24f
        }
    }

    /**
     * Selects up to [maxBudget] nearest emitter indices around ([focusX], [focusZ]) into
     * [outIndices] sorted ascending by squared distance, performing zero heap allocations.
     */
    fun selectNearestLights(
        focusX: Float,
        focusZ: Float,
        xs: FloatArray,
        zs: FloatArray,
        count: Int,
        maxBudget: Int,
        outIndices: IntArray,
        outDistsSq: FloatArray,
    ): Int {
        val safeCount = minOf(count, xs.size, zs.size).coerceAtLeast(0)
        val cap = minOf(maxBudget, outIndices.size, outDistsSq.size, safeCount).coerceAtLeast(0)
        if (cap == 0) return 0
        val fx = if (focusX.isFinite()) focusX else 0f
        val fz = if (focusZ.isFinite()) focusZ else 0f
        var selected = 0
        for (i in 0 until safeCount) {
            val dx = xs[i] - fx
            val dz = zs[i] - fz
            val dSq = dx * dx + dz * dz
            if (selected == cap && dSq >= outDistsSq[selected - 1]) continue
            var pos = if (selected < cap) selected++ else cap - 1
            while (pos > 0 && dSq < outDistsSq[pos - 1]) {
                outDistsSq[pos] = outDistsSq[pos - 1]
                outIndices[pos] = outIndices[pos - 1]
                pos--
            }
            outDistsSq[pos] = dSq
            outIndices[pos] = i
        }
        return selected
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
