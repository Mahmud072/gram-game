package com.example.domain

/**
 * Pure offline generator for Daily Orders & District Export Contracts.
 * Always derived deterministically from `(currentDay, playerLevel)` so orders
 * never get stuck offline and respect sequential sector progression.
 */
data class ExportOrderSpec(
    val orderId: String,
    val itemId: String,
    val requiredQty: Int,
    val rewardTaka: Long,
    val rewardXp: Long,
    val requiredLevel: Int,
    val requiredSectorId: String,
    val isExportTier: Boolean,
)

object ExportContractEngine {
    const val META_DONE_PREFIX = "v2_orders_done_day_"
    const val META_STREAK_KEY = "v2_orders_streak"
    const val META_LAST_STREAK_DAY_KEY = "v2_orders_last_day"
    const val MAX_STREAK_BONUS_PCT = 50

    private data class OrderTemplate(
        val key: String,
        val itemId: String,
        val baseQty: Int,
        val baseRewardTaka: Long,
        val rewardXp: Long,
        val requiredLevel: Int,
        val requiredSectorId: String,
        val isExportTier: Boolean,
    )

    private val localTemplates = listOf(
        OrderTemplate("rice_local", ItemIds.CROP_RICE, 3, 240L, 45L, 1, DistrictSectorIds.CORE_VILLAGE, false),
        OrderTemplate("egg_local", ItemIds.EGG_CHICKEN, 2, 220L, 40L, 1, DistrictSectorIds.CORE_VILLAGE, false),
        OrderTemplate("milk_local", ItemIds.MILK_FRESH, 2, 280L, 50L, 1, DistrictSectorIds.CORE_VILLAGE, false),
        OrderTemplate("muri_local", "prod_muri_pitha", 2, 520L, 75L, 11, DistrictSectorIds.UNION_GANJ, false),
        OrderTemplate("oil_local", "prod_mustard_oil", 2, 680L, 85L, 13, DistrictSectorIds.UNION_GANJ, false),
    )

    private val exportTemplates = listOf(
        OrderTemplate("gur_export", "prod_sugarcane_gur", 2, 1_150L, 120L, 22, DistrictSectorIds.RIVER_PORT_CHAR, true),
        OrderTemplate("cake_export", "prod_village_cake", 2, 1_480L, 140L, 28, DistrictSectorIds.RIVER_PORT_CHAR, true),
        OrderTemplate("ghee_export", "prod_dairy_ghee", 2, 2_100L, 180L, 35, DistrictSectorIds.DISTRICT_TOWN, true),
    )

    fun ordersForDay(
        currentDay: Int,
        playerLevel: Int,
        unlockedSectorIds: Set<String>,
        prestigeBonusPct: Int = 0,
    ): List<ExportOrderSpec> {
        val safeDay = currentDay.coerceAtLeast(1)
        val availableLocal = localTemplates.filter {
            playerLevel >= it.requiredLevel && ProgressionGraph.isSectorUnlocked(it.requiredSectorId, unlockedSectorIds)
        }.ifEmpty { listOf(localTemplates.first()) }

        val pick1 = availableLocal[(safeDay - 1) % availableLocal.size]
        val pick2 = availableLocal[(safeDay) % availableLocal.size]
        val picks = mutableListOf(pick1)
        if (pick2.key != pick1.key) picks.add(pick2) else if (localTemplates.size > 1) {
            val fallback = localTemplates.firstOrNull { it.key != pick1.key && it.requiredLevel <= playerLevel }
            if (fallback != null) picks.add(fallback)
        }

        val availableExport = exportTemplates.filter {
            playerLevel >= it.requiredLevel && ProgressionGraph.isSectorUnlocked(it.requiredSectorId, unlockedSectorIds)
        }
        val exportPick = if (availableExport.isNotEmpty()) {
            availableExport[(safeDay - 1) % availableExport.size]
        } else {
            exportTemplates.first()
        }
        picks.add(exportPick)

        // Lv 90 unlocks a bonus 4th Imperial Export Contract slot
        if (playerLevel >= 90 && availableExport.size > 1) {
            val secondExport = availableExport[safeDay % availableExport.size]
            if (secondExport.key != exportPick.key) picks.add(secondExport)
        }

        val bonusMult = 1.0 + prestigeBonusPct.coerceIn(0, PlayerXpEngine.MAX_PRESTIGE_BONUS_PCT) / 100.0
        val exportLevelMult = if (playerLevel >= 65) 1.20 else 1.0

        return picks.map { tpl ->
            val mult = bonusMult * if (tpl.isExportTier) exportLevelMult else 1.0
            val reward = InfiniteProgressionEngine.saturatingMultiply(tpl.baseRewardTaka, mult)
            val qtyBump = if (tpl.isExportTier && playerLevel >= 55) 1 else 0
            ExportOrderSpec(
                orderId = "d${safeDay}_${tpl.key}",
                itemId = tpl.itemId,
                requiredQty = tpl.baseQty + qtyBump,
                rewardTaka = reward,
                rewardXp = if (tpl.isExportTier) XpRewards.EXPORT_ORDER else tpl.rewardXp,
                requiredLevel = tpl.requiredLevel,
                requiredSectorId = tpl.requiredSectorId,
                isExportTier = tpl.isExportTier,
            )
        }
    }

    fun doneMetaKey(day: Int): String = "$META_DONE_PREFIX${day.coerceAtLeast(1)}"

    fun parseDoneIds(csv: String?): Set<String> {
        if (csv.isNullOrBlank()) return emptySet()
        return csv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun formatDoneIds(ids: Set<String>): String = ids.sorted().joinToString(",")

    fun streakBonusPercent(streakDays: Int): Int =
        (streakDays.coerceAtLeast(0) * 5).coerceAtMost(MAX_STREAK_BONUS_PCT)
}
