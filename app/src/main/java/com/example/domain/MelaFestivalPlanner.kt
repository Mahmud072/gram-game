package com.example.domain

/**
 * Deterministic schedule and placement rules for the seasonal Mela festival ground.
 * Active on Day 1 (grand opening) and every Haat day, strictly inside the 8.2m brick plaza apron
 * and clear of the central dais, twin south arch pillars, and north connector road.
 */
object MelaFestivalPlanner {
    const val MELA_PLAZA_X = -51.5f
    const val MELA_PLAZA_Z = -53.5f
    const val APRON_RADIUS = 8.2f

    const val FERRIS_WHEEL_X = -56.2f
    const val FERRIS_WHEEL_Z = -55.8f
    const val FERRIS_WHEEL_YAW = 135f

    data class StallPlacement(
        val x: Float,
        val z: Float,
        val yawDegrees: Float,
    )

    val stallPlacements: List<StallPlacement> = listOf(
        StallPlacement(x = -46.0f, z = -54.5f, yawDegrees = -90f),
        StallPlacement(x = -51.5f, z = -59.2f, yawDegrees = 0f),
    )

    const val INTERACT_X = MELA_PLAZA_X
    const val INTERACT_Z = MELA_PLAZA_Z + 4.0f
    const val INTERACT_RADIUS = 6.5f

    const val ROTOR_SPEED_RAD_PER_SEC = 0.28f
    const val BULB_EMISSIVE_GAIN = 2.6f

    fun isMelaActive(currentDay: Int): Boolean {
        val safeDay = currentDay.coerceAtLeast(1)
        return safeDay == 1 || SeasonCalendar.isHaatDay(safeDay)
    }

    fun daysUntilNextMela(currentDay: Int): Int {
        val safeDay = currentDay.coerceAtLeast(1)
        if (isMelaActive(safeDay)) return 0
        return SeasonCalendar.haatInfoForDay(safeDay).daysUntilNextHaat
    }

    fun bulbEmissiveFactor(nightGlow: Float, active: Boolean): Float {
        if (!active || !nightGlow.isFinite()) return 0f
        val g = nightGlow.coerceIn(0f, 1f)
        return if (g > 0.04f) g * BULB_EMISSIVE_GAIN else 0f
    }
}
