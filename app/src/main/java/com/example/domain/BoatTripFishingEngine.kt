package com.example.domain

import kotlin.math.abs

/**
 * Pure domain engine for Deep-River Boat Trips & Rare Fishing at River Port Char.
 * Zero Room schema bump: trip counts & catch stats persist inside `expansion_meta`.
 */
enum class RiverFishRarity {
    COMMON,
    UNCOMMON,
    RARE,
}

data class RiverFishSpecies(
    val id: String,
    val titleResKey: String,
    val rarity: RiverFishRarity,
    val baseValueTaka: Long,
    val bonusXp: Long,
    val preferredSeason: String? = null,
)

object BoatTripFishingEngine {
    const val MIN_UNLOCK_LEVEL = 22
    const val RARE_LEVEL_UNLOCK = 70
    const val MAX_DAILY_TRIPS = 5
    const val BASE_FUEL_COST_TAKA = 250L

    const val META_TRIPS_PREFIX = "v2_boat_trips_day_"
    const val META_TOTAL_CATCHES = "v2_boat_total_catches"
    const val META_RARE_CATCHES = "v2_boat_rare_catches"
    const val META_LAST_CATCH_ID = "v2_boat_last_catch_id"

    val speciesCatalog: List<RiverFishSpecies> = listOf(
        RiverFishSpecies("fish_rohu", "v2_fish_rohu", RiverFishRarity.COMMON, 380L, 15L),
        RiverFishSpecies("fish_katla", "v2_fish_katla", RiverFishRarity.COMMON, 440L, 18L),
        RiverFishSpecies("fish_air", "v2_fish_air", RiverFishRarity.UNCOMMON, 680L, 30L, preferredSeason = "HEMANTA"),
        RiverFishSpecies("fish_boal", "v2_fish_boal", RiverFishRarity.UNCOMMON, 760L, 36L, preferredSeason = "SHARAT"),
        RiverFishSpecies("fish_gold_prawn", "v2_fish_gold_prawn", RiverFishRarity.RARE, 1_350L, 65L, preferredSeason = "BORSHA"),
        RiverFishSpecies("fish_padma_hilsa", "v2_fish_padma_hilsa", RiverFishRarity.RARE, 1_850L, 90L, preferredSeason = "BORSHA"),
    )

    private val byIdMap: Map<String, RiverFishSpecies> = speciesCatalog.associateBy { it.id }

    fun speciesById(id: String?): RiverFishSpecies? = if (id == null) null else byIdMap[id]

    fun tripsMetaKey(currentDay: Int): String = "$META_TRIPS_PREFIX${currentDay.coerceAtLeast(1)}"

    fun parseTripsUsed(raw: String?): Int = raw?.toIntOrNull()?.coerceIn(0, MAX_DAILY_TRIPS) ?: 0

    fun remainingTrips(tripsUsed: Int): Int = (MAX_DAILY_TRIPS - tripsUsed.coerceAtLeast(0)).coerceAtLeast(0)

    fun isRareTierUnlocked(playerLevel: Int, seasonKey: String, isRainOrStorm: Boolean): Boolean =
        playerLevel >= RARE_LEVEL_UNLOCK ||
            isRainOrStorm ||
            seasonKey.equals("BORSHA", ignoreCase = true) ||
            seasonKey.equals("MONSOON", ignoreCase = true)

    fun tripFuelCost(solarTier: Int): Long =
        UtilityEnergyEngine.discountedFuelFee(BASE_FUEL_COST_TAKA, solarTier)

    /**
     * Deterministic catch selection for repeatable balancing and Robolectric verification.
     */
    fun selectCatch(
        currentDay: Int,
        seedOffset: Int,
        playerLevel: Int,
        seasonKey: String,
        isRainOrStorm: Boolean,
    ): RiverFishSpecies {
        val rareUnlocked = isRareTierUnlocked(playerLevel, seasonKey, isRainOrStorm)
        val roll = abs((currentDay * 31 + seedOffset * 17 + playerLevel * 7) % 100)
        return when {
            rareUnlocked && roll >= 78 -> speciesCatalog.first { it.id == "fish_padma_hilsa" }
            rareUnlocked && roll >= 62 -> speciesCatalog.first { it.id == "fish_gold_prawn" }
            roll >= 42 -> speciesCatalog.first { it.id == "fish_boal" }
            roll >= 24 -> speciesCatalog.first { it.id == "fish_air" }
            roll >= 12 -> speciesCatalog.first { it.id == "fish_katla" }
            else -> speciesCatalog.first { it.id == "fish_rohu" }
        }
    }
}
