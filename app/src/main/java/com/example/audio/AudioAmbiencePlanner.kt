package com.example.audio

import com.example.data.db.WeatherType
import kotlin.math.abs
import kotlin.math.exp

/**
 * Multiplier applied to looping ambience based on the active screen so menus and overlays
 * feel calm while the Settings screen lets the player audition true ambience volume.
 */
enum class AudioDuckMode(val gain: Float) {
    NORMAL(1.0f),
    SETTINGS_PREVIEW(1.0f),
    OVERLAY(0.76f),
    PAUSED(0.55f),
}

/**
 * Target linear volumes (0..1) for the 5 looping rural Bangladesh ambience layers.
 */
data class AmbienceMix(
    val day: Float,
    val night: Float,
    val birds: Float,
    val wind: Float,
    val rain: Float,
) {
    fun weightFor(cue: AudioCue): Float = when (cue) {
        AudioCue.AMBIENCE_VILLAGE_DAY -> day
        AudioCue.AMBIENCE_VILLAGE_NIGHT -> night
        AudioCue.AMBIENCE_BIRDS -> birds
        AudioCue.AMBIENCE_WIND -> wind
        AudioCue.AMBIENCE_RAIN -> rain
        else -> 0f
    }

    companion object {
        val SILENT = AmbienceMix(0f, 0f, 0f, 0f, 0f)
    }
}

/**
 * Pure, deterministic ambience planner that derives smooth per-layer targets from in-game
 * clock minutes (0..1440), weather, master ambience volume, overlay ducking, and audio focus.
 */
object AudioAmbiencePlanner {
    private const val BASE_DAY_GAIN = 0.56f
    private const val BASE_NIGHT_GAIN = 0.58f
    private const val BASE_BIRDS_GAIN = 0.54f
    private const val SNAP_EPSILON = 0.002f

    fun computeTargetMix(
        timeOfDayMinutes: Float,
        weather: WeatherType,
        masterMusicVolume: Float,
        duckMode: AudioDuckMode = AudioDuckMode.NORMAL,
        focusGain: Float = 1f,
    ): AmbienceMix {
        val master = masterMusicVolume.coerceIn(0f, 1f) * duckMode.gain * focusGain.coerceIn(0f, 1f)
        if (master <= 0.0005f || !timeOfDayMinutes.isFinite()) {
            return AmbienceMix.SILENT
        }

        val m = ((timeOfDayMinutes % 1440f) + 1440f) % 1440f

        // Smooth dawn (05:00-06:30) and dusk (17:45-19:45)
        val dawn = smoothstep(300f, 390f, m)
        val dusk = 1f - smoothstep(1065f, 1185f, m)
        val dayFactor = (dawn * dusk).coerceIn(0f, 1f)
        val nightFactor = (1f - dayFactor).coerceIn(0f, 1f)

        val dayWeatherMult = when (weather) {
            WeatherType.SUNNY -> 1.0f
            WeatherType.CLOUDY -> 0.85f
            WeatherType.RAINY -> 0.55f
        }
        val nightWeatherMult = when (weather) {
            WeatherType.SUNNY -> 1.0f
            WeatherType.CLOUDY -> 0.90f
            WeatherType.RAINY -> 0.50f
        }

        // Birds peak in morning (05:30-11:00) & afternoon (15:00-17:30), quiet at night & in rain
        val birdDawn = smoothstep(320f, 380f, m)
        val birdDusk = 1f - smoothstep(1050f, 1125f, m)
        val noonDip = 1f - 0.58f * smoothstep(640f, 740f, m) * (1f - smoothstep(860f, 940f, m))
        val birdTimeFactor = (birdDawn * birdDusk * noonDip).coerceIn(0f, 1f)
        val birdWeatherMult = when (weather) {
            WeatherType.SUNNY -> 1.0f
            WeatherType.CLOUDY -> 0.55f
            WeatherType.RAINY -> 0.0f
        }

        val windBase = when (weather) {
            WeatherType.SUNNY -> if (nightFactor > 0.5f) 0.20f else 0.25f
            WeatherType.CLOUDY -> 0.48f
            WeatherType.RAINY -> 0.62f
        }
        val rainBase = if (weather == WeatherType.RAINY) 0.78f else 0.0f

        return AmbienceMix(
            day = (dayFactor * dayWeatherMult * BASE_DAY_GAIN * master).coerceIn(0f, 1f),
            night = (nightFactor * nightWeatherMult * BASE_NIGHT_GAIN * master).coerceIn(0f, 1f),
            birds = (birdTimeFactor * birdWeatherMult * BASE_BIRDS_GAIN * master).coerceIn(0f, 1f),
            wind = (windBase * master).coerceIn(0f, 1f),
            rain = (rainBase * master).coerceIn(0f, 1f),
        )
    }

    fun stepToward(
        current: Float,
        target: Float,
        dtSeconds: Float,
        ratePerSecond: Float = 1.6f,
    ): Float {
        if (!current.isFinite() || !target.isFinite()) return 0f
        if (abs(target - current) <= SNAP_EPSILON || dtSeconds <= 0f) return target.coerceIn(0f, 1f)
        val clampedDt = dtSeconds.coerceAtMost(0.25f)
        val blend = 1f - exp(-ratePerSecond.coerceAtLeast(0.1f) * clampedDt)
        val next = current + (target - current) * blend
        return if (abs(target - next) <= SNAP_EPSILON) target.coerceIn(0f, 1f) else next.coerceIn(0f, 1f)
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
