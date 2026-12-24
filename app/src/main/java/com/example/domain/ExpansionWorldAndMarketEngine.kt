package com.example.domain

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure domain models & formulas for Phase 2 (new crops, orchards, dynamic market board),
 * Phase 3 (sector streaming & LOD for Union Ganj -> River Port -> District Town),
 * and Phase 6 (commercial fish hatchery).
 */

object ExpansionCropIds {
    const val CORN = "corn"
    const val MUSTARD = "mustard"
    const val SUGARCANE = "sugarcane"
    const val ONION = "onion"
    const val CHILI = "chili"
    val all = listOf(CORN, MUSTARD, SUGARCANE, ONION, CHILI)
}

data class ExpansionCropSpec(
    val cropId: String,
    val titleKey: String,
    val preferredSeason: BangladeshSeason,
    val seedCostTaka: Long,
    val baseSellTaka: Long,
    val growthMinutes: Float,
    val unlockLevel: Int,
)

data class OrchardTreeSpec(
    val fruitId: String,
    val titleKey: String,
    val plantCostTaka: Long,
    val harvestSellTaka: Long,
    val yieldQty: Int,
    val regrowDays: Int,
    val unlockLevel: Int,
    val sectorId: String,
)

object ExpansionCropCatalog {
    val crops: List<ExpansionCropSpec> = listOf(
        ExpansionCropSpec(ExpansionCropIds.CORN, "exp_crop_corn", BangladeshSeason.GRISHMO, 35L, 85L, 70f, 2),
        ExpansionCropSpec(ExpansionCropIds.MUSTARD, "exp_crop_mustard", BangladeshSeason.SHEET, 40L, 105L, 75f, 4),
        ExpansionCropSpec(ExpansionCropIds.ONION, "exp_crop_onion", BangladeshSeason.SHEET, 30L, 80L, 65f, 6),
        ExpansionCropSpec(ExpansionCropIds.CHILI, "exp_crop_chili", BangladeshSeason.BORSHA, 45L, 120L, 80f, 8),
        ExpansionCropSpec(ExpansionCropIds.SUGARCANE, "exp_crop_sugarcane", BangladeshSeason.HEMONTO, 65L, 185L, 110f, 11),
    )

    val orchards: List<OrchardTreeSpec> = listOf(
        OrchardTreeSpec("MANGO", "orchard_mango", 1_200L, 160L, 4, 2, 3, DistrictSectorIds.CORE_VILLAGE),
        OrchardTreeSpec("BANANA", "orchard_banana", 850L, 95L, 5, 1, 5, DistrictSectorIds.CORE_VILLAGE),
        OrchardTreeSpec("LITCHI", "orchard_litchi", 2_600L, 280L, 5, 2, 22, DistrictSectorIds.RIVER_PORT_CHAR),
        OrchardTreeSpec("JACKFRUIT", "orchard_jackfruit", 3_400L, 380L, 3, 3, 25, DistrictSectorIds.RIVER_PORT_CHAR),
    )

    fun crop(id: String): ExpansionCropSpec? = crops.firstOrNull { it.cropId == id }
    fun orchard(fruitId: String): OrchardTreeSpec? = orchards.firstOrNull { it.fruitId == fruitId }

    fun effectiveGrowthMinutes(spec: ExpansionCropSpec, season: BangladeshSeason): Float =
        if (spec.preferredSeason == season) spec.growthMinutes * 0.78f else spec.growthMinutes

    fun isOrchardReady(plantedDay: Int, lastHarvestDay: Int, currentDay: Int, regrowDays: Int): Boolean {
        val anchor = maxOf(plantedDay, lastHarvestDay)
        return currentDay >= anchor + regrowDays.coerceAtLeast(1)
    }
}

/**
 * Deterministic daily cooperative market board fluctuating smoothly within [0.75x, 1.35x].
 */
object MarketPriceBoardEngine {
    const val MIN_MULT = 0.75f
    const val MAX_MULT = 1.35f

    fun dailyMultiplier(itemId: String, gameDay: Int, festivalBonusMult: Float = 1.0f): Float {
        val seed = (itemId.hashCode() * 31) + (gameDay.coerceAtLeast(1) * 17)
        val wave = sin(seed * 0.37).toFloat() // [-1, 1]
        val base = (1.0f + wave * 0.25f).coerceIn(MIN_MULT, MAX_MULT)
        val safeFestival = festivalBonusMult.coerceIn(1.0f, 1.65f)
        return (base * safeFestival).coerceIn(MIN_MULT, 1.95f)
    }

    fun quotedPriceTaka(basePrice: Long, itemId: String, gameDay: Int, festivalBonusMult: Float = 1.0f): Long {
        if (basePrice <= 0L) return 0L
        val mult = dailyMultiplier(itemId, gameDay, festivalBonusMult)
        return InfiniteProgressionEngine.saturatingMultiply(basePrice, mult.toDouble()).coerceAtLeast(1L)
    }

    fun trendDeltaPercent(itemId: String, gameDay: Int): Int {
        val today = dailyMultiplier(itemId, gameDay)
        return ((today - 1.0f) * 100f).roundToInt()
    }
}

/**
 * Progressive Gram -> Union Ganj -> River Port & Char -> District Town sectors.
 */
object DistrictSectorIds {
    const val CORE_VILLAGE = "core_village"
    const val UNION_GANJ = "union_ganj"
    const val RIVER_PORT_CHAR = "river_port_char"
    const val DISTRICT_TOWN = "district_town"

    val allExpansion: List<String> = listOf(UNION_GANJ, RIVER_PORT_CHAR, DISTRICT_TOWN)
}

enum class SectorLodTier {
    UNLOADED,
    LOW_IMPOSTOR,
    MEDIUM_DETAIL,
    HIGH_DETAIL,
}

data class DistrictSectorSpec(
    val sectorId: String,
    val titleKey: String,
    val requiredPlayerLevel: Int,
    val costTaka: Long,
    val centerX: Float,
    val centerZ: Float,
    val halfExtent: Float,
    val prerequisiteSectorId: String? = null,
    val waypointId: String = sectorId,
)

object DistrictSectorCatalog {
    val specs: List<DistrictSectorSpec> = listOf(
        DistrictSectorSpec(
            sectorId = DistrictSectorIds.CORE_VILLAGE,
            titleKey = "sector_core_village",
            requiredPlayerLevel = 1,
            costTaka = 0L,
            centerX = 0f,
            centerZ = 0f,
            halfExtent = 78.5f,
            prerequisiteSectorId = null,
            waypointId = WaypointIds.HOME,
        ),
        DistrictSectorSpec(
            sectorId = DistrictSectorIds.UNION_GANJ,
            titleKey = "sector_union_ganj",
            requiredPlayerLevel = 11,
            costTaka = 25_000L,
            centerX = 98f,
            centerZ = -25f,
            halfExtent = 34f,
            prerequisiteSectorId = DistrictSectorIds.CORE_VILLAGE,
            waypointId = DistrictSectorIds.UNION_GANJ,
        ),
        DistrictSectorSpec(
            sectorId = DistrictSectorIds.RIVER_PORT_CHAR,
            titleKey = "sector_river_port",
            requiredPlayerLevel = 22,
            costTaka = 65_000L,
            centerX = -96f,
            centerZ = 88f,
            halfExtent = 38f,
            prerequisiteSectorId = DistrictSectorIds.UNION_GANJ,
            waypointId = DistrictSectorIds.RIVER_PORT_CHAR,
        ),
        DistrictSectorSpec(
            sectorId = DistrictSectorIds.DISTRICT_TOWN,
            titleKey = "sector_district_town",
            requiredPlayerLevel = 35,
            costTaka = 160_000L,
            centerX = 0f,
            centerZ = -112f,
            halfExtent = 38f,
            prerequisiteSectorId = DistrictSectorIds.RIVER_PORT_CHAR,
            waypointId = DistrictSectorIds.DISTRICT_TOWN,
        ),
    )

    fun find(sectorId: String): DistrictSectorSpec? = specs.firstOrNull { it.sectorId == sectorId }
}

/**
 * Memory-safe 3D Sector Streaming & LOD selector.
 * Keeps at most [MAX_ACTIVE_HIGH_MEDIUM_SECTORS] nearby sectors resident to prevent mid-range OOM.
 */
object SectorStreamingManager {
    const val MAX_ACTIVE_HIGH_MEDIUM_SECTORS = 2
    const val HIGH_DETAIL_DIST = 140f
    const val MEDIUM_DETAIL_DIST = 260f
    const val IMPOSTOR_DIST = 420f

    fun evaluateLodMap(playerX: Float, playerZ: Float, unlockedSectorIds: Set<String>): Map<String, SectorLodTier> {
        val distances = DistrictSectorCatalog.specs.map { spec ->
            val dx = abs(playerX - spec.centerX)
            val dz = abs(playerZ - spec.centerZ)
            val dist = kotlin.math.hypot(dx, dz)
            spec to dist
        }.sortedBy { it.second }

        var detailedCount = 0
        val result = linkedMapOf<String, SectorLodTier>()
        for ((spec, dist) in distances) {
            val isUnlocked = spec.sectorId == DistrictSectorIds.CORE_VILLAGE || spec.sectorId in unlockedSectorIds
            val tier = when {
                !isUnlocked && dist <= IMPOSTOR_DIST -> SectorLodTier.LOW_IMPOSTOR
                !isUnlocked -> SectorLodTier.UNLOADED
                dist <= HIGH_DETAIL_DIST && detailedCount < MAX_ACTIVE_HIGH_MEDIUM_SECTORS -> {
                    detailedCount += 1
                    SectorLodTier.HIGH_DETAIL
                }
                dist <= MEDIUM_DETAIL_DIST && detailedCount < MAX_ACTIVE_HIGH_MEDIUM_SECTORS -> {
                    detailedCount += 1
                    SectorLodTier.MEDIUM_DETAIL
                }
                dist <= IMPOSTOR_DIST -> SectorLodTier.LOW_IMPOSTOR
                else -> SectorLodTier.UNLOADED
            }
            result[spec.sectorId] = tier
        }
        return result
    }
}

/**
 * Commercial fish hatchery specs for Phase 6.
 */
data class HatcherySpeciesSpec(
    val speciesId: String,
    val titleKey: String,
    val stockCostTaka: Long,
    val harvestSellTaka: Long,
    val growMinutes: Float,
    val unlockLevel: Int,
    val requiredSectorId: String = DistrictSectorIds.UNION_GANJ,
)

object HatcheryCatalog {
    val species: List<HatcherySpeciesSpec> = listOf(
        HatcherySpeciesSpec("ROHU", "hatchery_rohu", 450L, 1_150L, 90f, 12, DistrictSectorIds.UNION_GANJ),
        HatcherySpeciesSpec("PANGAS", "hatchery_pangas", 380L, 980L, 80f, 15, DistrictSectorIds.UNION_GANJ),
        HatcherySpeciesSpec("KATLA", "hatchery_katla", 600L, 1_550L, 105f, 18, DistrictSectorIds.UNION_GANJ),
        HatcherySpeciesSpec("HILSA", "hatchery_hilsa", 1_400L, 4_200L, 140f, 24, DistrictSectorIds.RIVER_PORT_CHAR),
    )

    fun find(id: String): HatcherySpeciesSpec? = species.firstOrNull { it.speciesId == id }

    fun effectiveGrowMinutes(spec: HatcherySpeciesSpec, isMonsoonOrRain: Boolean): Float =
        if (isMonsoonOrRain) spec.growMinutes * 0.72f else spec.growMinutes
}
