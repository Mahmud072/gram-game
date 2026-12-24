package com.example.domain

import com.example.data.db.FurnitureItemEntity
import kotlin.math.abs

/**
 * Pure domain engines for Phase 7 (calendar-derived festivals & dynamic weather events)
 * and Phase 8 (furniture grid decorator with reserved corridor check + rural bank math).
 */

enum class VillageFestivalType(
    val titleKey: String,
    val priceBonusMult: Float,
    val maxLightsBudget: Int,
) {
    NONE("festival_none", 1.0f, 0),
    POHELA_BOISHAKH("festival_boishakh", 1.45f, 16),
    NABANNO("festival_nabanno", 1.35f, 14),
    PITHA_UTSAB("festival_pitha", 1.30f, 12),
    GRAND_DISTRICT_FAIR("festival_district_fair", 1.60f, 20),
}

enum class DynamicWeatherEvent(
    val titleKey: String,
    val particleBudget: Int,
    val autoIrrigatesPlots: Boolean,
    val fishGrowthBoost: Boolean,
) {
    CLEAR_GOLDEN("event_clear_golden", 0, false, false),
    KALBOISHAKHI_STORM("event_kalboishakhi", 28, true, true),
    WINTER_FOG("event_winter_fog", 18, false, false),
    MONSOON_HILSA("event_monsoon_hilsa", 26, true, true),
}

data class FestivalWeatherSnapshot(
    val festival: VillageFestivalType,
    val weatherEvent: DynamicWeatherEvent,
    val daysUntilNextFestival: Int,
)

/**
 * Always derived strictly from `(gameDay, season)` so weather/festival states can NEVER get stuck.
 */
object FestivalWeatherCalendarEngine {
    const val MAX_PARTICLE_BUDGET = 30
    const val MAX_LIGHT_BUDGET = 20

    fun evaluate(gameDay: Int, season: BangladeshSeason): FestivalWeatherSnapshot {
        val safeDay = gameDay.coerceAtLeast(1)
        val cycleDay = (safeDay - 1) % 28 // 0..27
        val festival = when (cycleDay) {
            0 -> VillageFestivalType.POHELA_BOISHAKH
            9 -> VillageFestivalType.NABANNO
            17 -> VillageFestivalType.PITHA_UTSAB
            27 -> VillageFestivalType.GRAND_DISTRICT_FAIR
            else -> VillageFestivalType.NONE
        }
        val festivalDays = listOf(0, 9, 17, 27)
        val nextOffset = festivalDays.firstOrNull { it > cycleDay }?.minus(cycleDay)
            ?: (28 - cycleDay)
        val weatherEvent = when {
            season == BangladeshSeason.GRISHMO && cycleDay % 6 == 3 -> DynamicWeatherEvent.KALBOISHAKHI_STORM
            season == BangladeshSeason.SHEET && cycleDay % 3 == 0 -> DynamicWeatherEvent.WINTER_FOG
            season == BangladeshSeason.BORSHA && cycleDay % 2 == 0 -> DynamicWeatherEvent.MONSOON_HILSA
            else -> DynamicWeatherEvent.CLEAR_GOLDEN
        }
        return FestivalWeatherSnapshot(
            festival = festival,
            weatherEvent = weatherEvent,
            daysUntilNextFestival = nextOffset,
        )
    }
}

/**
 * Furniture catalog and grid validator preventing overlap and doorway soft-locks.
 */
data class FurnitureSpec(
    val furnitureId: String,
    val titleKey: String,
    val zone: String,
    val costTaka: Long,
    val comfortPoints: Int,
    val unlockLevel: Int,
    val requiredSectorId: String = DistrictSectorIds.CORE_VILLAGE,
)

object FurnitureCatalog {
    const val ZONE_INTERIOR = "INTERIOR"
    const val ZONE_COURTYARD = "COURTYARD"
    const val GRID_COLS = 6
    const val GRID_ROWS = 5
    // Reserved doorway corridor cells (player can never place furniture here and get trapped)
    val RESERVED_DOORWAY_CELLS: Set<Pair<Int, Int>> = setOf(2 to 4, 3 to 4, 2 to 3, 3 to 3)

    val specs: List<FurnitureSpec> = listOf(
        FurnitureSpec("furn_wooden_bed", "furn_wooden_bed", ZONE_INTERIOR, 1_500L, 18, 1, DistrictSectorIds.CORE_VILLAGE),
        FurnitureSpec("furn_flower_pot", "furn_flower_pot", ZONE_COURTYARD, 650L, 12, 1, DistrictSectorIds.CORE_VILLAGE),
        FurnitureSpec("furn_wall_clock", "furn_wall_clock", ZONE_INTERIOR, 900L, 10, 2, DistrictSectorIds.CORE_VILLAGE),
        FurnitureSpec("furn_almira", "furn_almira", ZONE_INTERIOR, 2_200L, 20, 4, DistrictSectorIds.CORE_VILLAGE),
        FurnitureSpec("furn_carpet", "furn_carpet", ZONE_INTERIOR, 1_800L, 16, 6, DistrictSectorIds.CORE_VILLAGE),
        FurnitureSpec("furn_sofa_set", "furn_sofa_set", ZONE_INTERIOR, 4_500L, 35, 11, DistrictSectorIds.UNION_GANJ),
        FurnitureSpec("furn_gazebo_bench", "furn_gazebo_bench", ZONE_COURTYARD, 6_200L, 42, 22, DistrictSectorIds.RIVER_PORT_CHAR),
        FurnitureSpec("furn_chandelier", "furn_chandelier", ZONE_INTERIOR, 8_500L, 50, 35, DistrictSectorIds.DISTRICT_TOWN),
    )

    fun find(id: String): FurnitureSpec? = specs.firstOrNull { it.furnitureId == id }
}

sealed interface FurniturePlaceResult {
    data object Valid : FurniturePlaceResult
    data object OutOfBounds : FurniturePlaceResult
    data object BlockedDoorway : FurniturePlaceResult
    data object OccupiedCell : FurniturePlaceResult
}

object FurnitureGridValidator {
    fun validatePlacement(
        zone: String,
        gridX: Int,
        gridY: Int,
        existingPlaced: List<FurnitureItemEntity>,
    ): FurniturePlaceResult {
        if (gridX !in 0 until FurnitureCatalog.GRID_COLS || gridY !in 0 until FurnitureCatalog.GRID_ROWS) {
            return FurniturePlaceResult.OutOfBounds
        }
        if (zone == FurnitureCatalog.ZONE_INTERIOR && (gridX to gridY) in FurnitureCatalog.RESERVED_DOORWAY_CELLS) {
            return FurniturePlaceResult.BlockedDoorway
        }
        val collision = existingPlaced.any { it.isPlaced && it.zone == zone && it.gridX == gridX && it.gridY == gridY }
        if (collision) return FurniturePlaceResult.OccupiedCell
        return FurniturePlaceResult.Valid
    }

    fun totalComfortScore(placed: List<FurnitureItemEntity>): Int =
        placed.filter { it.isPlaced }.sumOf { item -> FurnitureCatalog.find(item.furnitureId)?.comfortPoints ?: 0 }

    fun restEnergyBonus(comfortScore: Int): Int =
        (comfortScore / 5).coerceIn(0, 40)

    fun dailyXpBonusPercent(comfortScore: Int): Int =
        (comfortScore / 6).coerceIn(0, 35)
}

/**
 * Overflow-safe rural bank savings & installment loan math engine.
 */
object RuralBankEngine {
    const val MAX_SAVINGS = 1_000_000_000_000L
    const val MAX_ACTIVE_LOAN = 500_000L
    const val DEFAULT_LOAN_TERM_DAYS = 14
    const val SAVINGS_DAILY_BPS = 150 // 1.5% daily capped
    const val LOAN_INTEREST_BPS = 800 // 8% flat term interest

    fun accruedSavingsInterest(savingsBalance: Long, elapsedDays: Int): Long {
        if (savingsBalance <= 0L || elapsedDays <= 0) return 0L
        val safeDays = elapsedDays.coerceIn(1, 14)
        val rate = (SAVINGS_DAILY_BPS * safeDays) / 10_000.0
        return InfiniteProgressionEngine.saturatingMultiply(savingsBalance, rate)
            .coerceAtMost(MAX_SAVINGS - savingsBalance.coerceAtMost(MAX_SAVINGS))
    }

    fun loanRepaymentTotal(principal: Long): Long {
        if (principal <= 0L) return 0L
        val interest = InfiniteProgressionEngine.saturatingMultiply(principal, LOAN_INTEREST_BPS / 10_000.0)
        return InfiniteProgressionEngine.saturatingAdd(principal, interest)
    }

    fun maxLoanForLevel(playerLevel: Int): Long =
        ((playerLevel.coerceAtLeast(1) * 8_000L)).coerceAtMost(MAX_ACTIVE_LOAN)

    fun canBorrow(currentLoan: Long, requested: Long, playerLevel: Int): Boolean =
        currentLoan == 0L && requested > 0L && requested <= maxLoanForLevel(playerLevel)

    fun applyRepayment(currentLoan: Long, payment: Long): Pair<Long, Long> {
        val safeLoan = currentLoan.coerceAtLeast(0L)
        val safePay = payment.coerceAtLeast(0L)
        val paid = minOf(safeLoan, safePay)
        return Pair(paid, safeLoan - paid)
    }

    fun distanceToBankReady(amount: Long): Long = abs(amount)
}
