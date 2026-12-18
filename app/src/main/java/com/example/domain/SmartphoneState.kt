package com.example.domain

import com.example.data.db.WeatherType
import java.util.Locale

/**
 * Active destination inside the unpaused right-docked in-game smartphone.
 */
enum class SmartphoneApp {
    HOME,
    MAP,
    CALL_BIKE,
    WEATHER,
    MARKET,
    MISSIONS,
    GARAGE;

    companion object {
        val launcherApps: List<SmartphoneApp> = listOf(
            MAP,
            CALL_BIKE,
            WEATHER,
            MARKET,
            MISSIONS,
            GARAGE,
        )
    }
}

/**
 * Result of invoking the smartphone's "Call Bike" safe rescue action.
 */
enum class BikeRecallOutcome {
    DELIVERED_NEARBY,
    RESCUED_TO_COURTYARD,
    ALREADY_NEARBY,
    ON_BOAT,
    ALREADY_RIDING,
}

/**
 * One row of the deterministic 3-day village weather outlook.
 * Day offset 0 reflects the live in-game weather; future days derive deterministically
 * from [SeasonCalendar.pickWeather] and display the season's true probability weights.
 */
data class DailyWeatherForecast(
    val day: Int,
    val offsetDays: Int,
    val season: BangladeshSeason,
    val dayWithinSeason: Int,
    val expectedWeather: WeatherType,
    val sunnyChancePercent: Int,
    val cloudyChancePercent: Int,
    val rainChancePercent: Int,
    val isLiveToday: Boolean,
)

/**
 * Pure offline forecast and formatting helpers backing the in-game smartphone apps.
 */
object SmartphoneForecast {
    const val FORECAST_DAYS = 3

    fun deterministicDayRoll(day: Int): Int {
        val safeDay = day.coerceIn(1, 100_000)
        // Integer hash using well-mixed unsigned LCG step; always returns 0..99.
        val mixed = ((safeDay.toLong() * 1_103_515_245L) + 12_345L) ushr 16
        return ((mixed % 100L) + 100L).toInt() % 100
    }

    fun buildThreeDayForecast(
        currentDay: Int,
        liveWeather: WeatherType,
    ): List<DailyWeatherForecast> {
        val baseDay = currentDay.coerceAtLeast(1)
        return List(FORECAST_DAYS) { offset ->
            val targetDay = baseDay + offset
            val season = SeasonCalendar.seasonForDay(targetDay)
            val weights = SeasonCalendar.weatherWeights(season)
            val expected = if (offset == 0) {
                liveWeather
            } else {
                SeasonCalendar.pickWeather(season, deterministicDayRoll(targetDay))
            }
            DailyWeatherForecast(
                day = targetDay,
                offsetDays = offset,
                season = season,
                dayWithinSeason = SeasonCalendar.dayWithinSeason(targetDay),
                expectedWeather = expected,
                sunnyChancePercent = weights.sunny,
                cloudyChancePercent = weights.cloudy,
                rainChancePercent = weights.rainy,
                isLiveToday = offset == 0,
            )
        }
    }

    fun formatOdometerKm(odometerMeters: Double, isBengali: Boolean): String {
        val safeKm = if (odometerMeters.isFinite() && odometerMeters > 0.0) {
            (odometerMeters / 1000.0).coerceAtMost(999_999.9)
        } else {
            0.0
        }
        val raw = String.format(Locale.US, "%.1f", safeKm)
        return if (isBengali) toBengaliDigits(raw) else raw
    }
}
