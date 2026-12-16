package com.example.engine.atmosphere

import kotlin.math.cos
import kotlin.math.sin

/**
 * Zero-allocation deterministic breeze evaluator shared by trees, bushes, bamboo, paddy fields,
 * and growing crops. Writes pitch (rotX) and roll (rotZ) in radians into a caller-owned array.
 */
object WindField {
    fun writeSway(
        timeSec: Float,
        worldX: Float,
        worldZ: Float,
        windMultiplier: Float,
        amplitudeRad: Float,
        outPitchRoll: FloatArray,
    ) {
        val phase = worldX * 0.21f + worldZ * 0.17f
        val gust = 0.72f + 0.28f * sin(timeSec * 0.55f + phase * 0.35f)
        val primary = sin(timeSec * 1.45f + phase)
        val secondary = cos(timeSec * 2.15f + phase * 1.37f)
        val scale = amplitudeRad * windMultiplier.coerceIn(0.25f, 2.5f) * gust
        outPitchRoll[0] = (primary * 0.80f + secondary * 0.20f) * scale
        outPitchRoll[1] = (secondary * 0.65f - primary * 0.25f) * scale
    }
}
