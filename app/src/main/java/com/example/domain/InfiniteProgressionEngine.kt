package com.example.domain

import java.util.Locale
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Identifiers and economic metadata for the 4x zoned village expansion map.
 * Zone 1 (CORE_VILLAGE) is always unlocked; outer zones unlock progressively with Taka.
 */
object ZoneIds {
    const val CORE_VILLAGE = "core_village"
    const val NORTH_SCHOOL_CLINIC = "north_school_clinic"
    const val EAST_MEGA_HAAT = "east_mega_haat"
    const val SW_AGRO_HUB = "sw_agro_hub"

    val all: List<String> = listOf(
        CORE_VILLAGE,
        NORTH_SCHOOL_CLINIC,
        EAST_MEGA_HAAT,
        SW_AGRO_HUB,
    )
}

data class ZoneDefinition(
    val zoneId: String,
    val costTaka: Long,
    val requiredHouseLevel: Int,
    val minX: Float,
    val maxX: Float,
    val minZ: Float,
    val maxZ: Float,
)

object ZoneCatalog {
    // 4x area world (272m x 272m total, half-extent 136m) preserving starter [-68, +68] core untouched.
    const val WORLD_HALF_EXTENT_4X = 136.0f
    const val CHUNK_SIZE_METERS = 68.0f

    val definitions: List<ZoneDefinition> = listOf(
        ZoneDefinition(ZoneIds.CORE_VILLAGE, 0L, 1, -68f, 68f, -68f, 68f),
        ZoneDefinition(ZoneIds.NORTH_SCHOOL_CLINIC, 15_000L, 2, -136f, 136f, -136f, -68f),
        ZoneDefinition(ZoneIds.EAST_MEGA_HAAT, 35_000L, 3, 68f, 136f, -68f, 136f),
        ZoneDefinition(ZoneIds.SW_AGRO_HUB, 65_000L, 4, -136f, 68f, 68f, 136f),
    )

    fun find(zoneId: String): ZoneDefinition? = definitions.firstOrNull { it.zoneId == zoneId }
}

/**
 * Pure, overflow-safe mathematical engine for L1..L12 structured upgrades and infinite
 * L13+ Expansion & Prestige Star (★) progression.
 *
 * Ensures players never run out of goals and costs/rewards never overflow [Long.MAX_VALUE]
 * even at extreme late-game expansion counts.
 */
object InfiniteProgressionEngine {
    // Keep 3D rendered animal instances strictly capped so mid-range phones stay smooth.
    const val VISUAL_MAX_POULTRY = 8
    const val VISUAL_MAX_COWS = 4

    const val EXPANSION_LEVELS_PER_STAR = 5
    const val MAX_SAFE_LONG_COST = 9_000_000_000_000_000L // 9 quadrillion, safe margin under Long.MAX_VALUE
    const val MAX_YIELD_MULTIPLIER = 25.0f

    fun saturatingAdd(a: Long, b: Long): Long {
        if (b > 0L && a > MAX_SAFE_LONG_COST - b) return MAX_SAFE_LONG_COST
        if (b < 0L && a < -b) return 0L
        return (a + b).coerceIn(0L, MAX_SAFE_LONG_COST)
    }

    fun saturatingMultiply(base: Long, factor: Double): Long {
        if (base <= 0L || !factor.isFinite() || factor <= 0.0) return 0L
        val prod = base.toDouble() * factor
        if (!prod.isFinite() || prod >= MAX_SAFE_LONG_COST.toDouble()) return MAX_SAFE_LONG_COST
        return prod.toLong().coerceIn(0L, MAX_SAFE_LONG_COST)
    }

    fun baseExpansionCostFor(buildingId: String): Long = when (buildingId) {
        BuildingIds.MAIN_HOUSE -> 32_000L
        BuildingIds.COW_SHED -> 24_000L
        BuildingIds.CHICKEN_SHELTER -> 18_000L
        BuildingIds.BIKE_SHED -> 14_000L
        else -> 20_000L
    }

    /**
     * Smooth capped exponential cost for infinite Expansion levels beyond L10-L12.
     */
    fun nextExpansionCostTaka(
        buildingId: String,
        currentExpansionLevel: Int,
        prestigeStars: Int,
    ): Long {
        val safeExp = currentExpansionLevel.coerceAtLeast(0)
        val safeStars = prestigeStars.coerceAtLeast(0)
        val base = baseExpansionCostFor(buildingId)
        val expFactor = 1.24.pow(safeExp.coerceAtMost(140))
        val starFactor = 1.38.pow(safeStars.coerceAtMost(60))
        val raw = saturatingMultiply(saturatingMultiply(base, expFactor), starFactor)
        // Round to clean 500-Taka increments for readable UI numbers.
        return ((raw + 250L) / 500L) * 500L
    }

    /**
     * Expansion level required before ascending to the next Prestige Star (★).
     */
    fun requiredExpansionForNextStar(currentPrestigeStars: Int): Int =
        ((currentPrestigeStars.coerceAtLeast(0)) + 1) * EXPANSION_LEVELS_PER_STAR

    /**
     * Cash bonus granted upon ascending a Prestige Star (★) to celebrate the milestone.
     */
    fun prestigeAscensionBonusTaka(buildingId: String, newStars: Int): Long {
        val base = baseExpansionCostFor(buildingId) / 2L
        val mult = 1.0 + (newStars.coerceAtLeast(1) - 1) * 0.45
        return saturatingMultiply(base, mult)
    }

    /**
     * Permanent yield multiplier combining structured level bonus, infinite Expansion level,
     * and permanent Prestige Stars (★).
     */
    fun yieldMultiplierFor(
        upgradeLevel: Int,
        expansionLevel: Int,
        prestigeStars: Int,
    ): Float {
        val safeLevel = upgradeLevel.coerceAtLeast(1)
        val safeExp = expansionLevel.coerceAtLeast(0)
        val safeStars = prestigeStars.coerceAtLeast(0)
        val levelBonus = ((safeLevel - 1) * 0.05f).coerceAtMost(0.60f)
        val expansionBonus = safeExp * 0.12f
        val starBonus = safeStars * 0.40f
        return (1.0f + levelBonus + expansionBonus + starBonus).coerceIn(1.0f, MAX_YIELD_MULTIPLIER)
    }

    /**
     * Applies [multiplier] cleanly to an item yield quantity without ever reducing below 1.
     */
    fun applyYieldMultiplier(baseYield: Int, multiplier: Float): Int {
        if (baseYield <= 0) return 0
        val safeMult = if (multiplier.isFinite() && multiplier >= 1.0f) multiplier else 1.0f
        return (baseYield * safeMult).roundToInt().coerceAtLeast(baseYield)
    }

    /**
     * Production speed bonus percentage earned from Prestige Stars (capped at 60% faster).
     */
    fun speedBonusPercent(prestigeStars: Int): Int =
        (prestigeStars.coerceAtLeast(0) * 6).coerceAtMost(60)

    /**
     * Formats large Taka amounts concisely (e.g. `12.5K`, `1.2L`, `2.5Cr`, `1.0B`)
     * while honoring Bengali digit localization.
     */
    fun compactAmountLabel(amount: Long, isBengali: Boolean): String {
        val abs = amount.coerceAtLeast(0L)
        val formatted = when {
            abs >= 1_000_000_000L -> {
                val v = floor((abs / 1_000_000_000.0) * 10.0) / 10.0
                if (isBengali) "${String.format(Locale.US, "%.1f", v)} বি." else "${String.format(Locale.US, "%.1f", v)}B"
            }
            abs >= 10_000_000L -> {
                val v = floor((abs / 10_000_000.0) * 10.0) / 10.0
                if (isBengali) "${String.format(Locale.US, "%.1f", v)} কোটি" else "${String.format(Locale.US, "%.1f", v)}Cr"
            }
            abs >= 100_000L -> {
                val v = floor((abs / 100_000.0) * 10.0) / 10.0
                if (isBengali) "${String.format(Locale.US, "%.1f", v)} লক্ষ" else "${String.format(Locale.US, "%.1f", v)}L"
            }
            abs >= 10_000L -> {
                val v = floor((abs / 1_000.0) * 10.0) / 10.0
                if (isBengali) "${String.format(Locale.US, "%.1f", v)} হা." else "${String.format(Locale.US, "%.1f", v)}K"
            }
            else -> abs.toString()
        }
        return if (isBengali) toBengaliDigits(formatted) else formatted
    }
}
