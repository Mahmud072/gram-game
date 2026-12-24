package com.example.domain

/**
 * Pure domain engine for Mela mini-games and seasonal village festivals.
 * Zero Room schema changes: daily play counts persist inside `expansion_meta`.
 */
enum class MelaMiniGameId(
    val id: String,
    val titleResKey: String,
    val descResKey: String,
    val baseTaka: Long,
    val maxScoreBonusTaka: Long,
) {
    RING_TOSS(
        id = "ring_toss",
        titleResKey = "v2_mela_game_ring_title",
        descResKey = "v2_mela_game_ring_desc",
        baseTaka = 180L,
        maxScoreBonusTaka = 420L,
    ),
    CROP_SORT(
        id = "crop_sort",
        titleResKey = "v2_mela_game_sort_title",
        descResKey = "v2_mela_game_sort_desc",
        baseTaka = 210L,
        maxScoreBonusTaka = 490L,
    ),
    PITHA_RACE(
        id = "pitha_race",
        titleResKey = "v2_mela_game_pitha_title",
        descResKey = "v2_mela_game_pitha_desc",
        baseTaka = 240L,
        maxScoreBonusTaka = 560L,
    ),
    ;

    companion object {
        fun fromId(id: String): MelaMiniGameId? = entries.firstOrNull { it.id == id }
    }
}

enum class MelaMedalTier {
    BRONZE,
    SILVER,
    GOLD,
}

data class MelaGameReward(
    val gameId: MelaMiniGameId,
    val clampedScore: Int,
    val medal: MelaMedalTier,
    val rewardTaka: Long,
    val rewardXp: Long,
    val festivalBoostApplied: Boolean,
    val doubleBonusApplied: Boolean,
)

object FestivalMiniGameEngine {
    const val MIN_UNLOCK_LEVEL = 5
    const val DOUBLE_REWARD_LEVEL = 75
    const val MAX_DAILY_PLAYS = 3
    const val META_PLAYS_PREFIX = "v2_mela_plays_day_"

    fun playsMetaKey(currentDay: Int): String = "$META_PLAYS_PREFIX${currentDay.coerceAtLeast(1)}"

    fun parsePlaysUsed(raw: String?): Int = raw?.toIntOrNull()?.coerceIn(0, MAX_DAILY_PLAYS) ?: 0

    fun remainingPlays(playsUsed: Int): Int = (MAX_DAILY_PLAYS - playsUsed.coerceAtLeast(0)).coerceAtLeast(0)

    /**
     * Festival day every 3rd in-game day so seasonal celebrations recur naturally.
     */
    fun isFestivalDay(currentDay: Int): Boolean = currentDay >= 1 && (currentDay % 3 == 0)

    fun festivalTitleResKeyForSeason(seasonKey: String): String = when (seasonKey.uppercase()) {
        "GRISHMA", "SUMMER" -> "v2_festival_boishakh"
        "BORSHA", "MONSOON" -> "v2_festival_borsha"
        "SHARAT", "AUTUMN" -> "v2_festival_sharat"
        "HEMANTA", "LATE_AUTUMN" -> "v2_festival_nabanna"
        "SHIT", "WINTER" -> "v2_festival_poush"
        else -> "v2_festival_bosonto"
    }

    fun calculateReward(
        gameId: MelaMiniGameId,
        rawScore: Int,
        playerLevel: Int,
        isFestivalDay: Boolean,
        prestigeBonusPct: Int = 0,
    ): MelaGameReward {
        val clampedScore = rawScore.coerceIn(0, 100)
        val medal = when {
            clampedScore >= 80 -> MelaMedalTier.GOLD
            clampedScore >= 45 -> MelaMedalTier.SILVER
            else -> MelaMedalTier.BRONZE
        }
        val scoreRatio = clampedScore / 100.0
        val rawTaka = gameId.baseTaka + (gameId.maxScoreBonusTaka * scoreRatio).toLong()
        val levelMultiplier = 1.0 + (playerLevel.coerceIn(1, 100) - 1) * 0.02
        val festivalMultiplier = if (isFestivalDay) 1.5 else 1.0
        val lv75Double = playerLevel >= DOUBLE_REWARD_LEVEL
        val doubleMultiplier = if (lv75Double) 2.0 else 1.0
        val prestigeMultiplier = 1.0 + prestigeBonusPct.coerceIn(0, PlayerXpEngine.MAX_PRESTIGE_BONUS_PCT) / 100.0

        val totalTaka = InfiniteProgressionEngine.saturatingMultiply(
            rawTaka,
            levelMultiplier * festivalMultiplier * doubleMultiplier * prestigeMultiplier,
        )
        val baseXp = XpRewards.MELA_MINIGAME + (clampedScore.toLong() * 2L)
        val totalXp = InfiniteProgressionEngine.saturatingMultiply(
            baseXp,
            (if (isFestivalDay) 1.25 else 1.0) * (if (lv75Double) 1.5 else 1.0),
        )
        return MelaGameReward(
            gameId = gameId,
            clampedScore = clampedScore,
            medal = medal,
            rewardTaka = totalTaka,
            rewardXp = totalXp,
            festivalBoostApplied = isFestivalDay,
            doubleBonusApplied = lv75Double,
        )
    }
}
