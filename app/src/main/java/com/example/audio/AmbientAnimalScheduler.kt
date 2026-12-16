package com.example.audio

import com.example.data.db.WeatherType
import com.example.domain.DayPeriod
import com.example.engine.world.VillageLayout
import kotlin.math.hypot

/**
 * Zero-allocation scheduler emitting occasional, gentle, distance-attenuated ambient animal cries
 * strictly for livestock species currently owned by the player.
 */
class AmbientAnimalScheduler(initialSeed: Int = 0x2F6E2B1) {
    private var rngState: Int = if (initialSeed != 0) initialSeed else 0x2F6E2B1

    private var chickenCount: Int = 0
    private var duckCount: Int = 0
    private var cowCount: Int = 0

    private var chickenTimer: Float = nextRange(10f, 18f)
    private var duckTimer: Float = nextRange(14f, 22f)
    private var cowTimer: Float = nextRange(18f, 28f)

    fun updateCounts(chickens: Int, ducks: Int, cows: Int) {
        val nextChicken = chickens.coerceAtLeast(0)
        val nextDuck = ducks.coerceAtLeast(0)
        val nextCow = cows.coerceAtLeast(0)
        if (chickenCount == 0 && nextChicken > 0) chickenTimer = nextRange(6f, 14f)
        if (duckCount == 0 && nextDuck > 0) duckTimer = nextRange(9f, 17f)
        if (cowCount == 0 && nextCow > 0) cowTimer = nextRange(11f, 20f)
        chickenCount = nextChicken
        duckCount = nextDuck
        cowCount = nextCow
    }

    fun step(
        dtSeconds: Float,
        timeOfDayMinutes: Float,
        weather: WeatherType,
        listenerX: Float,
        listenerZ: Float,
        onEmit: (cue: AudioCue, volumeScale: Float) -> Unit,
    ) {
        if (dtSeconds <= 0f || !dtSeconds.isFinite()) return
        val dt = dtSeconds.coerceAtMost(0.5f)
        val isNight = DayPeriod.fromMinutes(timeOfDayMinutes) == DayPeriod.NIGHT
        val weatherScale = if (weather == WeatherType.RAINY) RAIN_SCALE else 1.0f

        if (chickenCount > 0 && !isNight) {
            chickenTimer -= dt
            if (chickenTimer <= 0f) {
                chickenTimer = nextInterval(12f, 25f, chickenCount)
                val att = distanceAttenuation(listenerX, listenerZ, POULTRY_SOURCE_X, POULTRY_SOURCE_Z)
                val gain = att * AMBIENT_ANIMAL_GAIN * weatherScale
                if (gain > MIN_AUDIBLE_GAIN) {
                    onEmit(AudioCue.SFX_ANIMAL_CHICKEN, gain)
                }
            }
        }

        if (duckCount > 0 && !isNight) {
            duckTimer -= dt
            if (duckTimer <= 0f) {
                duckTimer = nextInterval(13f, 26f, duckCount)
                val att = distanceAttenuation(listenerX, listenerZ, POULTRY_SOURCE_X, POULTRY_SOURCE_Z)
                val gain = att * AMBIENT_ANIMAL_GAIN * weatherScale
                if (gain > MIN_AUDIBLE_GAIN) {
                    onEmit(AudioCue.SFX_ANIMAL_DUCK, gain)
                }
            }
        }

        if (cowCount > 0) {
            cowTimer -= dt
            if (cowTimer <= 0f) {
                cowTimer = nextInterval(16f, 30f, cowCount)
                val att = distanceAttenuation(listenerX, listenerZ, COW_SOURCE_X, COW_SOURCE_Z)
                val nightScale = if (isNight) 0.45f else 1.0f
                val gain = att * AMBIENT_ANIMAL_GAIN * weatherScale * nightScale
                if (gain > MIN_AUDIBLE_GAIN) {
                    onEmit(AudioCue.SFX_ANIMAL_COW, gain)
                }
            }
        }
    }

    private fun nextInterval(minSec: Float, maxSec: Float, count: Int): Float {
        val crowdBonus = ((count - 1).coerceIn(0, 4)) * 0.75f
        val lo = (minSec - crowdBonus).coerceAtLeast(10f)
        val hi = (maxSec - crowdBonus).coerceAtLeast(lo + 4f)
        return nextRange(lo, hi)
    }

    private fun nextRange(minVal: Float, maxVal: Float): Float {
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngState = x
        val unit = ((x ushr 1) and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat()
        return minVal + (maxVal - minVal) * unit
    }

    companion object {
        const val FULL_GAIN_DISTANCE = 6.0f
        const val SILENT_DISTANCE = 30.0f
        const val AMBIENT_ANIMAL_GAIN = 0.36f
        const val RAIN_SCALE = 0.65f
        const val MIN_AUDIBLE_GAIN = 0.02f

        const val POULTRY_SOURCE_X = VillageLayout.CHICKEN_SITE_X
        const val POULTRY_SOURCE_Z = 20.5f
        const val COW_SOURCE_X = 16.8f
        const val COW_SOURCE_Z = 22.6f

        fun distanceAttenuation(
            listenerX: Float,
            listenerZ: Float,
            sourceX: Float,
            sourceZ: Float,
        ): Float {
            if (!listenerX.isFinite() || !listenerZ.isFinite()) return 0f
            val d = hypot(listenerX - sourceX, listenerZ - sourceZ)
            if (d <= FULL_GAIN_DISTANCE) return 1f
            if (d >= SILENT_DISTANCE) return 0f
            val linear = 1f - (d - FULL_GAIN_DISTANCE) / (SILENT_DISTANCE - FULL_GAIN_DISTANCE)
            return linear * linear
        }
    }
}
