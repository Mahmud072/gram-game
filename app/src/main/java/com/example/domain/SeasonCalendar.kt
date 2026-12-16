package com.example.domain

import com.example.data.db.CropType
import com.example.data.db.ItemCategory
import com.example.data.db.WeatherType
import kotlin.math.roundToLong

/**
 * Traditional 6-season Bangla calendar (Shoro-Ritu): 5 in-game days per season, 30-day cycle.
 */
enum class BangladeshSeason {
    GRISHMO,   // Days 1–5: Summer (warm, sunlit)
    BORSHA,    // Days 6–10: Monsoon (lush rain, breeze)
    SHOROT,    // Days 11–15: Autumn (crisp blue sky, white clouds)
    HEMONTO,   // Days 16–20: Late Autumn / Harvest (golden glow)
    SHEET,     // Days 21–25: Winter (soft morning mist, calm air)
    BOSHONTO,  // Days 26–30: Spring (fresh breeze, gentle bloom)
}

data class SeasonWeatherWeights(
    val sunny: Int,
    val cloudy: Int,
    val rainy: Int,
) {
    init {
        require(sunny + cloudy + rainy == 100) { "Weather weights must sum to 100" }
    }
}

data class HaatDayInfo(
    val isHaatDay: Boolean,
    val daysUntilNextHaat: Int,
    val featuredSellItemIds: List<String>,
)

/**
 * Pure, deterministic calendar driving Bangla seasons, weather odds, wind strength,
 * +20% favored crop growth, and weekly Haat Day market bonuses (every 7th day).
 */
object SeasonCalendar {
    const val DAYS_PER_SEASON = 5
    const val DAYS_PER_YEAR = DAYS_PER_SEASON * 6 // 30
    const val HAAT_DAY_INTERVAL = 7
    const val FAVORED_CROP_MULTIPLIER = 1.20
    const val HAAT_BUY_DISCOUNT_MULTIPLIER = 0.85  // -15% on seeds & animal feed
    const val HAAT_SELL_BONUS_MULTIPLIER = 1.30    // +30% on 2 rotating featured items

    private val featuredPairs: List<List<String>> = listOf(
        listOf(ItemIds.CROP_RICE, ItemIds.FISH_POND),
        listOf(ItemIds.CROP_POTATO, ItemIds.EGG_CHICKEN),
        listOf(ItemIds.CROP_TOMATO, ItemIds.MILK_FRESH),
        listOf(ItemIds.FOOD_MACHH_BHAT, ItemIds.EGG_DUCK),
        listOf(ItemIds.FOOD_PAYESH, ItemIds.CROP_RICE),
    )

    fun seasonForDay(day: Int): BangladeshSeason {
        val safeDay = day.coerceAtLeast(1)
        val index = ((safeDay - 1) / DAYS_PER_SEASON) % BangladeshSeason.entries.size
        return BangladeshSeason.entries[index]
    }

    fun dayWithinSeason(day: Int): Int {
        val safeDay = day.coerceAtLeast(1)
        return ((safeDay - 1) % DAYS_PER_SEASON) + 1
    }

    fun weatherWeights(season: BangladeshSeason): SeasonWeatherWeights = when (season) {
        BangladeshSeason.GRISHMO -> SeasonWeatherWeights(sunny = 65, cloudy = 25, rainy = 10)
        BangladeshSeason.BORSHA -> SeasonWeatherWeights(sunny = 15, cloudy = 30, rainy = 55)
        BangladeshSeason.SHOROT -> SeasonWeatherWeights(sunny = 60, cloudy = 30, rainy = 10)
        BangladeshSeason.HEMONTO -> SeasonWeatherWeights(sunny = 65, cloudy = 25, rainy = 10)
        BangladeshSeason.SHEET -> SeasonWeatherWeights(sunny = 55, cloudy = 40, rainy = 5)
        BangladeshSeason.BOSHONTO -> SeasonWeatherWeights(sunny = 65, cloudy = 25, rainy = 10)
    }

    fun pickWeather(season: BangladeshSeason, roll0To99: Int): WeatherType {
        val r = ((roll0To99 % 100) + 100) % 100
        val w = weatherWeights(season)
        return when {
            r < w.sunny -> WeatherType.SUNNY
            r < w.sunny + w.cloudy -> WeatherType.CLOUDY
            else -> WeatherType.RAINY
        }
    }

    fun windMultiplier(season: BangladeshSeason, weather: WeatherType = WeatherType.SUNNY): Float {
        val base = when (season) {
            BangladeshSeason.GRISHMO -> 1.05f
            BangladeshSeason.BORSHA -> 1.45f
            BangladeshSeason.SHOROT -> 0.95f
            BangladeshSeason.HEMONTO -> 0.90f
            BangladeshSeason.SHEET -> 0.72f
            BangladeshSeason.BOSHONTO -> 1.18f
        }
        val weatherBoost = when (weather) {
            WeatherType.SUNNY -> 1.0f
            WeatherType.CLOUDY -> 1.18f
            WeatherType.RAINY -> 1.55f
        }
        return base * weatherBoost
    }

    fun favoredCrops(season: BangladeshSeason): Set<CropType> = when (season) {
        BangladeshSeason.GRISHMO -> setOf(CropType.TOMATO)
        BangladeshSeason.BORSHA -> setOf(CropType.RICE)
        BangladeshSeason.SHOROT -> setOf(CropType.RICE)
        BangladeshSeason.HEMONTO -> setOf(CropType.RICE)
        BangladeshSeason.SHEET -> setOf(CropType.POTATO, CropType.TOMATO)
        BangladeshSeason.BOSHONTO -> setOf(CropType.TOMATO, CropType.POTATO)
    }

    fun cropGrowthMultiplier(season: BangladeshSeason, cropType: CropType): Double =
        if (cropType in favoredCrops(season)) FAVORED_CROP_MULTIPLIER else 1.0

    fun isHaatDay(day: Int): Boolean = day > 0 && day % HAAT_DAY_INTERVAL == 0

    fun haatInfoForDay(day: Int): HaatDayInfo {
        val safeDay = day.coerceAtLeast(1)
        val isHaat = safeDay % HAAT_DAY_INTERVAL == 0
        val rem = safeDay % HAAT_DAY_INTERVAL
        val daysUntil = if (isHaat) 0 else HAAT_DAY_INTERVAL - rem
        val weekIndex = ((safeDay - 1) / HAAT_DAY_INTERVAL) % featuredPairs.size
        return HaatDayInfo(
            isHaatDay = isHaat,
            daysUntilNextHaat = daysUntil,
            featuredSellItemIds = featuredPairs[weekIndex],
        )
    }

    fun isHaatDiscountedBuy(category: ItemCategory, day: Int): Boolean =
        isHaatDay(day) && (category == ItemCategory.SEED || category == ItemCategory.ANIMAL_FEED)

    fun effectiveBuyPrice(category: ItemCategory, basePrice: Long, day: Int): Long {
        if (basePrice <= 0L) return 0L
        return if (isHaatDiscountedBuy(category, day)) {
            (basePrice * HAAT_BUY_DISCOUNT_MULTIPLIER).roundToLong().coerceAtLeast(1L)
        } else {
            basePrice
        }
    }

    fun isHaatFeaturedSell(itemId: String, day: Int): Boolean {
        val info = haatInfoForDay(day)
        return info.isHaatDay && itemId in info.featuredSellItemIds
    }

    fun effectiveSellPrice(itemId: String, baseSellPrice: Long, day: Int): Long {
        if (baseSellPrice <= 0L) return 0L
        return if (isHaatFeaturedSell(itemId, day)) {
            (baseSellPrice * HAAT_SELL_BONUS_MULTIPLIER).roundToLong().coerceAtLeast(1L)
        } else {
            baseSellPrice
        }
    }
}
