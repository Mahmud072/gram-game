package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.db.AmarGramDatabase
import com.example.data.db.ExpansionMetaEntity
import com.example.data.db.PlayerXpEntity
import com.example.data.db.StorageItemEntity
import com.example.domain.BoatTripFishingEngine
import com.example.domain.DailyBonusAndSeasonPassEngine
import com.example.domain.DistrictSectorIds
import com.example.domain.ExportContractEngine
import com.example.domain.FestivalMiniGameEngine
import com.example.domain.FurnitureGridValidator
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.MelaMiniGameId
import com.example.domain.PlayerXpEngine
import com.example.domain.ProgressionGraph
import com.example.domain.RiverFishRarity
import com.example.domain.UtilityEnergyEngine
import com.example.domain.XpRewards

/**
 * Modular repository owning Amar Gram v2.0 systems persisted cleanly inside
 * existing Room v8 tables + `expansion_meta` key-value store (zero schema bump).
 */
class ExpansionV2Repository(
    private val database: AmarGramDatabase,
) {
    private val xpDao = database.playerXpDao()
    private val sectorDao = database.districtSectorDao()
    private val storageDao = database.storageItemDao()
    private val inventoryDao = database.inventoryDao()
    private val metaDao = database.expansionMetaDao()
    private val furnitureDao = database.furnitureItemDao()
    private val playerDao = database.playerDao()
    private val cropPlotDao = database.cropPlotDao()

    suspend fun fulfillExportOrder(
        orderId: String,
        currentDay: Int,
    ): ExpansionOpResult = database.withTransaction {
        val player = playerDao.getPlayer()
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val xpRow = xpDao.getXp() ?: PlayerXpEntity()
        val xpSnap = PlayerXpEngine.evaluate(xpRow.totalXp)
        val unlockedSectors = sectorDao.getSectors()
            .filter { it.isUnlocked }
            .map { it.sectorId }
            .toSet()

        val order = ExportContractEngine.ordersForDay(
            currentDay = currentDay,
            playerLevel = xpSnap.level,
            unlockedSectorIds = unlockedSectors,
            prestigeBonusPct = xpSnap.prestigeBonusPercent,
        ).firstOrNull { it.orderId == orderId }
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")

        if (xpSnap.level < order.requiredLevel) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_level_locked")
        }
        if (!ProgressionGraph.isSectorUnlocked(order.requiredSectorId, unlockedSectors)) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_sector_locked")
        }

        val doneKey = ExportContractEngine.doneMetaKey(currentDay)
        val alreadyDone = ExportContractEngine.parseDoneIds(metaDao.getValue(doneKey))
        if (orderId in alreadyDone) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_order_done")
        }

        val invRow = inventoryDao.getItem(order.itemId)
        val invQty = invRow?.quantity ?: 0
        val storedRow = storageDao.getItem(order.itemId)
        val storedQty = storedRow?.quantity ?: 0
        if (invQty + storedQty < order.requiredQty) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_missing_ingredients")
        }

        // Consume atomically from inventory first, then cold storage
        var remainingToConsume = order.requiredQty
        if (invRow != null && invQty > 0) {
            val takeInv = minOf(invQty, remainingToConsume)
            inventoryDao.upsert(invRow.copy(quantity = invQty - takeInv))
            remainingToConsume -= takeInv
        }
        if (remainingToConsume > 0 && storedRow != null && storedQty > 0) {
            val takeStored = minOf(storedQty, remainingToConsume)
            val left = storedQty - takeStored
            storageDao.upsert(storedRow.copy(quantity = left.coerceAtLeast(0)))
        }

        // Streak tracking (idempotent per day)
        val lastDay = metaDao.getValue(ExportContractEngine.META_LAST_STREAK_DAY_KEY)?.toIntOrNull() ?: 0
        val oldStreak = metaDao.getValue(ExportContractEngine.META_STREAK_KEY)?.toIntOrNull() ?: 0
        val newStreak = when {
            lastDay == currentDay -> oldStreak.coerceAtLeast(1)
            lastDay == currentDay - 1 -> oldStreak + 1
            else -> 1
        }
        metaDao.upsert(ExpansionMetaEntity(ExportContractEngine.META_LAST_STREAK_DAY_KEY, currentDay.toString()))
        metaDao.upsert(ExpansionMetaEntity(ExportContractEngine.META_STREAK_KEY, newStreak.toString()))
        metaDao.upsert(ExpansionMetaEntity(doneKey, ExportContractEngine.formatDoneIds(alreadyDone + orderId)))

        val streakPct = ExportContractEngine.streakBonusPercent(newStreak)
        val totalReward = InfiniteProgressionEngine.saturatingMultiply(
            order.rewardTaka,
            1.0 + streakPct / 100.0,
        )
        playerDao.updateMoney(InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, totalReward))
        grantXpInternal(order.rewardXp)
        ExpansionOpResult.Success("exp_toast_order_fulfilled", totalReward, order.rewardXp)
    }

    suspend fun upgradeSprinkler(): ExpansionOpResult = database.withTransaction {
        val player = playerDao.getPlayer()
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val currentTier = metaDao.getValue(UtilityEnergyEngine.META_SPRINKLER_TIER)?.toIntOrNull() ?: 0
        val next = UtilityEnergyEngine.nextSprinklerTier(currentTier)
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_already_max")
        val xpSnap = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)
        val unlockedSectors = sectorDao.getSectors().filter { it.isUnlocked }.map { it.sectorId }.toSet()
        if (!ProgressionGraph.isSectorUnlocked(next.requiredSectorId, unlockedSectors)) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_sector_locked")
        }
        if (xpSnap.level < next.requiredLevel) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_level_locked")
        }
        if (player.moneyTaka < next.costTaka) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_insufficient_taka")
        }
        playerDao.updateMoney(player.moneyTaka - next.costTaka)
        metaDao.upsert(ExpansionMetaEntity(UtilityEnergyEngine.META_SPRINKLER_TIER, next.tier.toString()))
        grantXpInternal(XpRewards.SOLAR_UPGRADE)
        ExpansionOpResult.Success("exp_toast_sprinkler_upgraded", -next.costTaka, XpRewards.SOLAR_UPGRADE)
    }

    suspend fun upgradeSolarPanel(): ExpansionOpResult = database.withTransaction {
        val player = playerDao.getPlayer()
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val currentTier = metaDao.getValue(UtilityEnergyEngine.META_SOLAR_TIER)?.toIntOrNull() ?: 0
        val next = UtilityEnergyEngine.nextSolarTier(currentTier)
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_already_max")
        val xpSnap = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)
        val unlockedSectors = sectorDao.getSectors().filter { it.isUnlocked }.map { it.sectorId }.toSet()
        if (!ProgressionGraph.isSectorUnlocked(next.requiredSectorId, unlockedSectors)) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_sector_locked")
        }
        if (xpSnap.level < next.requiredLevel) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_level_locked")
        }
        if (player.moneyTaka < next.costTaka) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_insufficient_taka")
        }
        playerDao.updateMoney(player.moneyTaka - next.costTaka)
        metaDao.upsert(ExpansionMetaEntity(UtilityEnergyEngine.META_SOLAR_TIER, next.tier.toString()))
        grantXpInternal(XpRewards.SOLAR_UPGRADE)
        ExpansionOpResult.Success("exp_toast_solar_upgraded", -next.costTaka, XpRewards.SOLAR_UPGRADE)
    }

    /**
     * Idempotent daily auto-irrigation: waters up to `maxPlots` unwatered planted plots once per game day.
     */
    suspend fun runDailySprinklerAutoWater(
        currentDay: Int,
        nowGameMinute: Double,
    ): Int = database.withTransaction {
        val tier = metaDao.getValue(UtilityEnergyEngine.META_SPRINKLER_TIER)?.toIntOrNull() ?: 0
        val maxPlots = UtilityEnergyEngine.maxPlotsWateredForTier(tier)
        if (maxPlots <= 0) return@withTransaction 0
        val lastDay = metaDao.getValue(UtilityEnergyEngine.META_SPRINKLER_LAST_DAY)?.toIntOrNull() ?: 0
        if (lastDay >= currentDay) return@withTransaction 0

        val dryPlanted = cropPlotDao.getPlots()
            .filter { it.cropType != null && !it.isReadyToHarvest && !it.isWatered }
            .take(maxPlots)
        if (dryPlanted.isEmpty()) {
            metaDao.upsert(ExpansionMetaEntity(UtilityEnergyEngine.META_SPRINKLER_LAST_DAY, currentDay.toString()))
            return@withTransaction 0
        }
        val until = nowGameMinute + UtilityEnergyEngine.WATER_DURATION_GAME_MINUTES
        cropPlotDao.upsertAll(dryPlanted.map { it.copy(isWatered = true, wateredUntilGameMinute = until) })
        metaDao.upsert(ExpansionMetaEntity(UtilityEnergyEngine.META_SPRINKLER_LAST_DAY, currentDay.toString()))
        dryPlanted.size
    }

    suspend fun recordMelaMiniGameResult(
        gameId: MelaMiniGameId,
        score: Int,
        currentDay: Int,
        isFestivalDay: Boolean = FestivalMiniGameEngine.isFestivalDay(currentDay),
    ): ExpansionOpResult = database.withTransaction {
        val player = playerDao.getPlayer()
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val xpSnap = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)
        if (xpSnap.level < FestivalMiniGameEngine.MIN_UNLOCK_LEVEL) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_level_locked")
        }
        val playsKey = FestivalMiniGameEngine.playsMetaKey(currentDay)
        val used = FestivalMiniGameEngine.parsePlaysUsed(metaDao.getValue(playsKey))
        if (used >= FestivalMiniGameEngine.MAX_DAILY_PLAYS) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_mela_limit")
        }
        val reward = FestivalMiniGameEngine.calculateReward(
            gameId = gameId,
            rawScore = score,
            playerLevel = xpSnap.level,
            isFestivalDay = isFestivalDay,
            prestigeBonusPct = xpSnap.prestigeBonusPercent,
        )
        metaDao.upsert(ExpansionMetaEntity(playsKey, (used + 1).toString()))
        playerDao.updateMoney(InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, reward.rewardTaka))
        grantXpInternal(reward.rewardXp)
        ExpansionOpResult.Success("exp_toast_mela_reward", reward.rewardTaka, reward.rewardXp)
    }

    suspend fun runBoatFishingTrip(
        currentDay: Int,
        seasonKey: String,
        isRainOrStorm: Boolean,
        seedOffset: Int = 0,
    ): ExpansionOpResult = database.withTransaction {
        val player = playerDao.getPlayer()
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val xpSnap = PlayerXpEngine.evaluate((xpDao.getXp() ?: PlayerXpEntity()).totalXp)
        val unlockedSectors = sectorDao.getSectors().filter { it.isUnlocked }.map { it.sectorId }.toSet()
        if (!ProgressionGraph.isSectorUnlocked(DistrictSectorIds.RIVER_PORT_CHAR, unlockedSectors)) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_sector_locked")
        }
        if (xpSnap.level < BoatTripFishingEngine.MIN_UNLOCK_LEVEL) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_level_locked")
        }
        val tripsKey = BoatTripFishingEngine.tripsMetaKey(currentDay)
        val used = BoatTripFishingEngine.parseTripsUsed(metaDao.getValue(tripsKey))
        if (used >= BoatTripFishingEngine.MAX_DAILY_TRIPS) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_boat_limit")
        }
        val solarTier = metaDao.getValue(UtilityEnergyEngine.META_SOLAR_TIER)?.toIntOrNull() ?: 0
        val fuelCost = BoatTripFishingEngine.tripFuelCost(solarTier)
        if (player.moneyTaka < fuelCost) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_insufficient_taka")
        }

        val caught = BoatTripFishingEngine.selectCatch(
            currentDay = currentDay,
            seedOffset = seedOffset + used,
            playerLevel = xpSnap.level,
            seasonKey = seasonKey,
            isRainOrStorm = isRainOrStorm,
        )
        playerDao.updateMoney(player.moneyTaka - fuelCost)
        val existingFish = storageDao.getItem(caught.id)
        storageDao.upsert(
            StorageItemEntity(
                itemId = caught.id,
                quantity = (existingFish?.quantity ?: 0) + 1,
                preserved = true,
            )
        )
        val totalCatches = (metaDao.getValue(BoatTripFishingEngine.META_TOTAL_CATCHES)?.toIntOrNull() ?: 0) + 1
        metaDao.upsert(ExpansionMetaEntity(tripsKey, (used + 1).toString()))
        metaDao.upsert(ExpansionMetaEntity(BoatTripFishingEngine.META_TOTAL_CATCHES, totalCatches.toString()))
        metaDao.upsert(ExpansionMetaEntity(BoatTripFishingEngine.META_LAST_CATCH_ID, caught.id))
        if (caught.rarity == RiverFishRarity.RARE) {
            val rareCount = (metaDao.getValue(BoatTripFishingEngine.META_RARE_CATCHES)?.toIntOrNull() ?: 0) + 1
            metaDao.upsert(ExpansionMetaEntity(BoatTripFishingEngine.META_RARE_CATCHES, rareCount.toString()))
        }

        val totalXp = XpRewards.BOAT_TRIP_CATCH + caught.bonusXp
        grantXpInternal(totalXp)
        ExpansionOpResult.Success("exp_toast_boat_catch", -fuelCost, totalXp)
    }

    suspend fun claimDailyCalendarBonus(
        currentDay: Int,
        seasonKey: String,
    ): ExpansionOpResult = database.withTransaction {
        val player = playerDao.getPlayer()
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val metaMap = metaDao.getAllEntries().associate { it.metaKey to it.metaValue }
        val snap = DailyBonusAndSeasonPassEngine.evaluateDailyState(currentDay, metaMap)
        if (snap.clockRollbackBlocked) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_daily_clock")
        }
        if (snap.alreadyClaimedToday || !snap.canClaimToday) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_daily_claimed")
        }

        val chest = snap.milestoneChest
        val totalTaka = InfiniteProgressionEngine.saturatingAdd(
            snap.todayReward.rewardTaka,
            chest?.rewardTaka ?: 0L,
        )
        val totalXp = InfiniteProgressionEngine.saturatingAdd(
            snap.todayReward.rewardXp,
            chest?.rewardXp ?: 0L,
        )
        val updatedShields = (snap.shieldsOwned - snap.shieldsToConsume + (chest?.bonusShields ?: 0))
            .coerceIn(0, DailyBonusAndSeasonPassEngine.MAX_STREAK_SHIELDS)

        metaDao.upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_DAILY_LAST_CLAIM_DAY, snap.currentDay.toString()))
        metaDao.upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_DAILY_STREAK, snap.nextStreakIfClaimed.toString()))
        metaDao.upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_DAILY_TOTAL_CLAIMS, (snap.totalClaims + 1).toString()))
        metaDao.upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_STREAK_SHIELDS, updatedShields.toString()))

        addItemToStorageInternal(snap.todayReward.itemId, snap.todayReward.itemQty)
        if (chest != null) {
            addItemToStorageInternal(chest.itemId, chest.itemQty)
        }
        playerDao.updateMoney(InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, totalTaka))
        grantXpInternal(totalXp)
        addSeasonalPassPointsInternal(seasonKey, DailyBonusAndSeasonPassEngine.PASS_PTS_DAILY_CLAIM)

        val messageKey = when {
            chest != null -> "exp_toast_daily_milestone"
            snap.shieldWouldProtect -> "exp_toast_daily_shield_saved"
            else -> "exp_toast_daily_claimed"
        }
        ExpansionOpResult.Success(messageKey, totalTaka, totalXp)
    }

    suspend fun addSeasonalPassPoints(
        seasonKey: String,
        points: Int,
    ): Unit = database.withTransaction {
        addSeasonalPassPointsInternal(seasonKey, points)
    }

    suspend fun claimSeasonalPassTier(
        tier: Int,
        seasonKey: String,
    ): ExpansionOpResult = database.withTransaction {
        val player = playerDao.getPlayer()
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_no_player")
        val spec = DailyBonusAndSeasonPassEngine.seasonPassTiers.firstOrNull { it.tier == tier }
            ?: return@withTransaction ExpansionOpResult.Failure("exp_err_not_found")
        val metaMap = metaDao.getAllEntries().associate { it.metaKey to it.metaValue }
        val snap = DailyBonusAndSeasonPassEngine.evaluateSeasonPass(seasonKey, metaMap)

        if (tier in snap.claimedTiers) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_pass_claimed")
        }
        if (tier > 1 && (tier - 1) !in snap.claimedTiers) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_pass_prev_locked")
        }
        if (snap.points < spec.requiredPoints) {
            return@withTransaction ExpansionOpResult.Failure("exp_err_pass_points_low")
        }

        val updatedClaimed = snap.claimedTiers + tier
        metaDao.upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_PASS_SEASON_KEY, snap.seasonKey))
        metaDao.upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_PASS_POINTS, snap.points.toString()))
        metaDao.upsert(
            ExpansionMetaEntity(
                DailyBonusAndSeasonPassEngine.META_PASS_CLAIMED_TIERS,
                DailyBonusAndSeasonPassEngine.formatClaimedTiers(updatedClaimed),
            ),
        )
        if (spec.bonusShields > 0) {
            val shields = (metaDao.getValue(DailyBonusAndSeasonPassEngine.META_STREAK_SHIELDS)?.toIntOrNull()
                ?: DailyBonusAndSeasonPassEngine.DEFAULT_STARTING_SHIELDS)
                .coerceIn(0, DailyBonusAndSeasonPassEngine.MAX_STREAK_SHIELDS)
            val nextShields = (shields + spec.bonusShields).coerceAtMost(DailyBonusAndSeasonPassEngine.MAX_STREAK_SHIELDS)
            metaDao.upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_STREAK_SHIELDS, nextShields.toString()))
        }
        if (spec.itemId != null && spec.itemQty > 0) {
            addItemToStorageInternal(spec.itemId, spec.itemQty)
        }
        playerDao.updateMoney(InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, spec.rewardTaka))
        grantXpInternal(spec.rewardXp)
        ExpansionOpResult.Success("exp_toast_pass_claimed", spec.rewardTaka, spec.rewardXp)
    }

    private suspend fun addSeasonalPassPointsInternal(seasonKey: String, points: Int) {
        if (points <= 0) return
        val normalized = seasonKey.trim().uppercase().ifBlank { "SPRING" }
        val storedSeason = metaDao.getValue(DailyBonusAndSeasonPassEngine.META_PASS_SEASON_KEY)?.trim()?.uppercase()
        val existingPoints = if (storedSeason == normalized) {
            metaDao.getValue(DailyBonusAndSeasonPassEngine.META_PASS_POINTS)?.toIntOrNull() ?: 0
        } else {
            // Cleanly reset track on season transition
            metaDao.upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_PASS_CLAIMED_TIERS, ""))
            0
        }
        val nextPoints = (existingPoints + points).coerceIn(0, DailyBonusAndSeasonPassEngine.MAX_PASS_POINTS)
        metaDao.upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_PASS_SEASON_KEY, normalized))
        metaDao.upsert(ExpansionMetaEntity(DailyBonusAndSeasonPassEngine.META_PASS_POINTS, nextPoints.toString()))
    }

    private suspend fun addItemToStorageInternal(itemId: String, qty: Int) {
        if (qty <= 0) return
        val existing = storageDao.getItem(itemId)
        storageDao.upsert(
            StorageItemEntity(
                itemId = itemId,
                quantity = (existing?.quantity ?: 0) + qty,
                preserved = true,
            ),
        )
    }

    private suspend fun grantXpInternal(baseAmount: Long) {
        if (baseAmount <= 0L) return
        val placed = furnitureDao.getPlacedFurniture()
        val comfortPct = FurnitureGridValidator.dailyXpBonusPercent(
            FurnitureGridValidator.totalComfortScore(placed),
        )
        val boosted = InfiniteProgressionEngine.saturatingMultiply(baseAmount, 1.0 + comfortPct / 100.0)
        val current = xpDao.getXp() ?: PlayerXpEntity()
        val eval = PlayerXpEngine.evaluate(InfiniteProgressionEngine.saturatingAdd(current.totalXp, boosted))
        xpDao.upsert(current.copy(totalXp = eval.totalXp, level = eval.level))
    }
}
