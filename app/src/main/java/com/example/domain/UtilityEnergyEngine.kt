package com.example.domain

/**
 * Pure domain engine for Smart Sprinkler Irrigation & Solar Power Grid upgrades.
 * Persisted cleanly via `expansion_meta` key-value rows (zero Room schema bump).
 */
data class UtilityTierSpec(
    val tier: Int,
    val requiredLevel: Int,
    val requiredSectorId: String,
    val costTaka: Long,
    val effectValue: Int, // Sprinkler: max plots auto-watered/day; Solar: fuel discount %
    val speedBonusPct: Int = 0, // Solar: factory processing speed bonus %
)

object UtilityEnergyEngine {
    const val META_SPRINKLER_TIER = "v2_sprinkler_tier"
    const val META_SPRINKLER_LAST_DAY = "v2_sprinkler_last_day"
    const val META_SOLAR_TIER = "v2_solar_tier"
    const val WATER_DURATION_GAME_MINUTES = 180.0

    val sprinklerTiers: List<UtilityTierSpec> = listOf(
        UtilityTierSpec(1, 18, DistrictSectorIds.UNION_GANJ, 8_500L, effectValue = 4),
        UtilityTierSpec(2, 38, DistrictSectorIds.RIVER_PORT_CHAR, 26_000L, effectValue = 8),
        UtilityTierSpec(3, 60, DistrictSectorIds.DISTRICT_TOWN, 72_000L, effectValue = 16),
    )

    val solarTiers: List<UtilityTierSpec> = listOf(
        UtilityTierSpec(1, 14, DistrictSectorIds.UNION_GANJ, 6_500L, effectValue = 25, speedBonusPct = 10),
        UtilityTierSpec(2, 42, DistrictSectorIds.RIVER_PORT_CHAR, 32_000L, effectValue = 55, speedBonusPct = 22),
        UtilityTierSpec(3, 85, DistrictSectorIds.DISTRICT_TOWN, 95_000L, effectValue = 85, speedBonusPct = 35),
    )

    fun nextSprinklerTier(currentTier: Int): UtilityTierSpec? =
        sprinklerTiers.firstOrNull { it.tier == currentTier.coerceAtLeast(0) + 1 }

    fun nextSolarTier(currentTier: Int): UtilityTierSpec? =
        solarTiers.firstOrNull { it.tier == currentTier.coerceAtLeast(0) + 1 }

    fun maxPlotsWateredForTier(tier: Int): Int =
        sprinklerTiers.firstOrNull { it.tier == tier }?.effectValue ?: 0

    fun solarFuelDiscountPercent(tier: Int): Int =
        solarTiers.firstOrNull { it.tier == tier }?.effectValue ?: 0

    fun solarSpeedBonusPercent(tier: Int): Int =
        solarTiers.firstOrNull { it.tier == tier }?.speedBonusPct ?: 0

    fun discountedFuelFee(baseFee: Long, solarTier: Int): Long {
        if (baseFee <= 0L) return 0L
        val discount = solarFuelDiscountPercent(solarTier).coerceIn(0, 90)
        return ((baseFee * (100 - discount)) / 100L).coerceAtLeast(0L)
    }

    /**
     * Night warm-lamp boost multiplier (0..1) capped strictly so Filament stays <= 20 lights.
     */
    fun nightSolarGlowFactor(solarTier: Int): Float = when (solarTier.coerceIn(0, 3)) {
        1 -> 0.35f
        2 -> 0.68f
        3 -> 1.0f
        else -> 0f
    }
}
