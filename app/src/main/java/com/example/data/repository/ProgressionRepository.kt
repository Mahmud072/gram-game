package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.db.AchievementEntity
import com.example.data.db.AmarGramDatabase
import com.example.data.db.BuildingProgressionEntity
import com.example.data.db.EndlessQuestEntity
import com.example.data.db.QuestCadenceValues
import com.example.data.db.QuestStatusValues
import com.example.data.db.StreakStateEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionType
import com.example.data.db.ZoneUnlockEntity
import com.example.domain.AchievementCatalog
import com.example.domain.AchievementIds
import com.example.domain.EndlessQuestGenerator
import com.example.domain.HomesteadCatalog
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.QuestMetricTypes
import com.example.domain.StreakRewardCalculator
import com.example.domain.ZoneCatalog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

sealed interface ExpansionResult {
    data class Success(
        val buildingId: String,
        val expansionLevel: Int,
        val yieldMultiplier: Float,
        val newBalance: Long,
    ) : ExpansionResult

    data object NoActiveSave : ExpansionResult
    data object NotAtMaxStructuredLevel : ExpansionResult
    data class InsufficientFunds(val available: Long, val required: Long) : ExpansionResult
}

sealed interface PrestigeResult {
    data class Success(
        val buildingId: String,
        val prestigeStars: Int,
        val bonusTaka: Long,
        val yieldMultiplier: Float,
        val newBalance: Long,
    ) : PrestigeResult

    data object NoActiveSave : PrestigeResult
    data class ExpansionRequired(val current: Int, val required: Int) : PrestigeResult
}

sealed interface QuestClaimResult {
    data class Success(val questId: String, val rewardTaka: Long, val newBalance: Long) : QuestClaimResult
    data object NotReadyOrAlreadyClaimed : QuestClaimResult
    data object NoActiveSave : QuestClaimResult
}

sealed interface AchievementClaimResult {
    data class Success(val achievementId: String, val newTier: Int, val rewardTaka: Long, val newBalance: Long) : AchievementClaimResult
    data object NotEligible : AchievementClaimResult
    data object NoActiveSave : AchievementClaimResult
}

sealed interface StreakClaimResult {
    data class Success(val streakDays: Int, val rewardTaka: Long, val newBalance: Long) : StreakClaimResult
    data object AlreadyClaimedToday : StreakClaimResult
    data object NoActiveSave : StreakClaimResult
}

sealed interface ZoneUnlockResult {
    data class Success(val zoneId: String, val costTaka: Long, val newBalance: Long) : ZoneUnlockResult
    data object NoActiveSave : ZoneUnlockResult
    data object UnknownZone : ZoneUnlockResult
    data object AlreadyUnlocked : ZoneUnlockResult
    data class HouseLevelRequired(val requiredLevel: Int, val currentLevel: Int) : ZoneUnlockResult
    data class InsufficientFunds(val available: Long, val required: Long) : ZoneUnlockResult
}

class ProgressionRepository(
    private val database: AmarGramDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val playerDao = database.playerDao()
    private val worldDao = database.worldDao()
    private val buildingDao = database.buildingDao()
    private val transactionDao = database.transactionDao()
    private val zoneUnlockDao = database.zoneUnlockDao()
    private val buildingProgressionDao = database.buildingProgressionDao()
    private val endlessQuestDao = database.endlessQuestDao()
    private val achievementDao = database.achievementDao()
    private val streakStateDao = database.streakStateDao()

    val zoneUnlocksFlow: Flow<Map<String, ZoneUnlockEntity>> =
        zoneUnlockDao.observeAll().map { list -> list.associateBy { it.zoneId } }

    val buildingProgressionsFlow: Flow<Map<String, BuildingProgressionEntity>> =
        buildingProgressionDao.observeAll().map { list -> list.associateBy { it.buildingId } }

    val endlessQuestsFlow: Flow<List<EndlessQuestEntity>> = endlessQuestDao.observeAll()

    val achievementsFlow: Flow<Map<String, AchievementEntity>> =
        achievementDao.observeAll().map { list -> list.associateBy { it.achievementId } }

    val streakStateFlow: Flow<StreakStateEntity> =
        streakStateDao.observeStreak().map { it ?: StreakStateEntity() }

    suspend fun seedFreshLocked(): Unit {
        zoneUnlockDao.clearAll()
        buildingProgressionDao.clearAll()
        endlessQuestDao.clearAll()
        achievementDao.clearAll()
        streakStateDao.clearAll()

        zoneUnlockDao.insertIgnoreAll(
            ZoneCatalog.definitions.map { def ->
                ZoneUnlockEntity(
                    zoneId = def.zoneId,
                    isUnlocked = def.costTaka == 0L,
                    unlockedDay = if (def.costTaka == 0L) 1 else 0,
                    costTaka = def.costTaka,
                )
            }
        )
        achievementDao.insertIgnoreAll(
            AchievementCatalog.definitions.map { AchievementEntity(it.achievementId, 0L, 0) }
        )
        streakStateDao.upsert(StreakStateEntity())
        rotateQuestsLocked(currentDay = 1, progressionStage = 1)
    }

    suspend fun ensureSeededAndRefreshed(
        currentDay: Int,
        progressionStage: Int,
    ): Unit = withContext(ioDispatcher) {
        database.withTransaction {
            zoneUnlockDao.insertIgnoreAll(
                ZoneCatalog.definitions.map { def ->
                    ZoneUnlockEntity(
                        zoneId = def.zoneId,
                        isUnlocked = def.costTaka == 0L,
                        unlockedDay = if (def.costTaka == 0L) 1 else 0,
                        costTaka = def.costTaka,
                    )
                }
            )
            achievementDao.insertIgnoreAll(
                AchievementCatalog.definitions.map { AchievementEntity(it.achievementId, 0L, 0) }
            )
            if (streakStateDao.getStreak() == null) {
                streakStateDao.upsert(StreakStateEntity())
            }
            rotateQuestsLocked(currentDay.coerceAtLeast(1), progressionStage.coerceAtLeast(1))
        }
    }

    suspend fun recordMetric(
        metricType: String,
        delta: Long = 1L,
    ): Unit = withContext(ioDispatcher) {
        if (delta <= 0L) return@withContext
        database.withTransaction {
            val world = worldDao.getWorld() ?: return@withTransaction
            if (!world.hasActiveSave) return@withTransaction
            rotateQuestsLocked(world.currentDay, world.progressionStage)

            val allQuests = endlessQuestDao.getAll()
            val updatedQuests = allQuests.mapNotNull { quest ->
                if (quest.metricType == metricType && quest.status == QuestStatusValues.ACTIVE) {
                    val nextCount = (quest.currentCount + delta.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                        .coerceAtMost(quest.targetCount)
                    val nextStatus = if (nextCount >= quest.targetCount) {
                        QuestStatusValues.COMPLETED
                    } else {
                        QuestStatusValues.ACTIVE
                    }
                    quest.copy(currentCount = nextCount, status = nextStatus)
                } else {
                    null
                }
            }
            if (updatedQuests.isNotEmpty()) {
                endlessQuestDao.upsertAll(updatedQuests)
            }

            for (def in AchievementCatalog.definitionsForMetric(metricType)) {
                val existing = achievementDao.getById(def.achievementId)
                    ?: AchievementEntity(def.achievementId, 0L, 0)
                achievementDao.upsert(
                    existing.copy(
                        currentValue = InfiniteProgressionEngine.saturatingAdd(existing.currentValue, delta)
                    )
                )
            }
        }
    }

    suspend fun expandBuilding(
        buildingId: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): ExpansionResult = withContext(ioDispatcher) {
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction ExpansionResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction ExpansionResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction ExpansionResult.NoActiveSave

            val building = buildingDao.getBuilding(buildingId) ?: return@withTransaction ExpansionResult.NoActiveSave
            val maxStructured = HomesteadCatalog.maxLevelFor(buildingId)
            if (building.upgradeLevel < maxStructured) {
                return@withTransaction ExpansionResult.NotAtMaxStructuredLevel
            }

            val currentProg = buildingProgressionDao.getByBuildingId(buildingId)
                ?: BuildingProgressionEntity(buildingId = buildingId)
            val cost = InfiniteProgressionEngine.nextExpansionCostTaka(
                buildingId = buildingId,
                currentExpansionLevel = currentProg.expansionLevel,
                prestigeStars = currentProg.prestigeStars,
            )
            if (player.moneyTaka < cost) {
                return@withTransaction ExpansionResult.InsufficientFunds(player.moneyTaka, cost)
            }

            val newBalance = player.moneyTaka - cost
            val nextExp = currentProg.expansionLevel + 1
            val nextMult = InfiniteProgressionEngine.yieldMultiplierFor(
                upgradeLevel = building.upgradeLevel,
                expansionLevel = nextExp,
                prestigeStars = currentProg.prestigeStars,
            )
            playerDao.updateMoney(newBalance)
            buildingProgressionDao.upsert(
                currentProg.copy(
                    expansionLevel = nextExp,
                    yieldMultiplier = nextMult,
                )
            )
            transactionDao.insert(
                TransactionEntity(
                    transactionType = TransactionType.UPGRADE,
                    itemId = "expand_$buildingId",
                    quantity = nextExp,
                    totalAmount = cost,
                    gameDay = world.currentDay,
                    gameTimeMinutes = world.timeOfDayMinutes,
                    createdEpochMs = nowEpochMs,
                )
            )
            recordMetricLocked(QuestMetricTypes.UPGRADE_BUILDING, 1L)
            ExpansionResult.Success(
                buildingId = buildingId,
                expansionLevel = nextExp,
                yieldMultiplier = nextMult,
                newBalance = newBalance,
            )
        }
    }

    suspend fun ascendPrestige(
        buildingId: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): PrestigeResult = withContext(ioDispatcher) {
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction PrestigeResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction PrestigeResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction PrestigeResult.NoActiveSave

            val building = buildingDao.getBuilding(buildingId) ?: return@withTransaction PrestigeResult.NoActiveSave
            val currentProg = buildingProgressionDao.getByBuildingId(buildingId)
                ?: BuildingProgressionEntity(buildingId = buildingId)
            val requiredExp = InfiniteProgressionEngine.requiredExpansionForNextStar(currentProg.prestigeStars)
            if (currentProg.expansionLevel < requiredExp) {
                return@withTransaction PrestigeResult.ExpansionRequired(currentProg.expansionLevel, requiredExp)
            }

            val newStars = currentProg.prestigeStars + 1
            val bonusTaka = InfiniteProgressionEngine.prestigeAscensionBonusTaka(buildingId, newStars)
            val newBalance = InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, bonusTaka)
            val nextMult = InfiniteProgressionEngine.yieldMultiplierFor(
                upgradeLevel = building.upgradeLevel,
                expansionLevel = currentProg.expansionLevel,
                prestigeStars = newStars,
            )
            playerDao.updateMoney(newBalance)
            buildingProgressionDao.upsert(
                currentProg.copy(
                    prestigeStars = newStars,
                    yieldMultiplier = nextMult,
                )
            )
            transactionDao.insert(
                TransactionEntity(
                    transactionType = TransactionType.REWARD,
                    itemId = "prestige_$buildingId",
                    quantity = newStars,
                    totalAmount = bonusTaka,
                    gameDay = world.currentDay,
                    gameTimeMinutes = world.timeOfDayMinutes,
                    createdEpochMs = nowEpochMs,
                )
            )
            recordMetricLocked(QuestMetricTypes.UPGRADE_BUILDING, 1L)
            PrestigeResult.Success(
                buildingId = buildingId,
                prestigeStars = newStars,
                bonusTaka = bonusTaka,
                yieldMultiplier = nextMult,
                newBalance = newBalance,
            )
        }
    }

    suspend fun claimEndlessQuest(
        questId: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): QuestClaimResult = withContext(ioDispatcher) {
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction QuestClaimResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction QuestClaimResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction QuestClaimResult.NoActiveSave

            val quest = endlessQuestDao.getById(questId) ?: return@withTransaction QuestClaimResult.NotReadyOrAlreadyClaimed
            if (quest.status != QuestStatusValues.COMPLETED) {
                return@withTransaction QuestClaimResult.NotReadyOrAlreadyClaimed
            }

            val newBalance = InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, quest.rewardTaka)
            playerDao.updateMoney(newBalance)
            endlessQuestDao.upsert(quest.copy(status = QuestStatusValues.CLAIMED))
            transactionDao.insert(
                TransactionEntity(
                    transactionType = TransactionType.REWARD,
                    itemId = quest.questId,
                    quantity = 1,
                    totalAmount = quest.rewardTaka,
                    gameDay = world.currentDay,
                    gameTimeMinutes = world.timeOfDayMinutes,
                    createdEpochMs = nowEpochMs,
                )
            )
            QuestClaimResult.Success(questId = questId, rewardTaka = quest.rewardTaka, newBalance = newBalance)
        }
    }

    suspend fun claimAchievementTier(
        achievementId: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): AchievementClaimResult = withContext(ioDispatcher) {
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction AchievementClaimResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction AchievementClaimResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction AchievementClaimResult.NoActiveSave

            val def = AchievementCatalog.find(achievementId) ?: return@withTransaction AchievementClaimResult.NotEligible
            val entity = achievementDao.getById(achievementId) ?: AchievementEntity(achievementId, 0L, 0)
            if (!AchievementCatalog.canClaimNextTier(entity, def)) {
                return@withTransaction AchievementClaimResult.NotEligible
            }
            val reward = AchievementCatalog.nextRewardFor(def, entity.claimedTier)
                ?: return@withTransaction AchievementClaimResult.NotEligible
            val newTier = entity.claimedTier + 1
            val newBalance = InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, reward)
            playerDao.updateMoney(newBalance)
            achievementDao.upsert(entity.copy(claimedTier = newTier))
            transactionDao.insert(
                TransactionEntity(
                    transactionType = TransactionType.REWARD,
                    itemId = "${achievementId}_t$newTier",
                    quantity = newTier,
                    totalAmount = reward,
                    gameDay = world.currentDay,
                    gameTimeMinutes = world.timeOfDayMinutes,
                    createdEpochMs = nowEpochMs,
                )
            )
            AchievementClaimResult.Success(achievementId, newTier, reward, newBalance)
        }
    }

    suspend fun claimDailyStreak(
        nowEpochMs: Long = System.currentTimeMillis(),
    ): StreakClaimResult = withContext(ioDispatcher) {
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction StreakClaimResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction StreakClaimResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction StreakClaimResult.NoActiveSave

            val state = streakStateDao.getStreak() ?: StreakStateEntity()
            if (!StreakRewardCalculator.canClaimToday(state, world.currentDay)) {
                return@withTransaction StreakClaimResult.AlreadyClaimedToday
            }
            val nextStreak = StreakRewardCalculator.nextStreakDayIndex(state, world.currentDay)
            val reward = StreakRewardCalculator.rewardForStreakDay(nextStreak, world.progressionStage)
            val newBalance = InfiniteProgressionEngine.saturatingAdd(player.moneyTaka, reward)
            val updatedState = state.copy(
                currentStreakDays = nextStreak,
                longestStreakDays = maxOf(state.longestStreakDays, nextStreak),
                lastClaimGameDay = world.currentDay,
                lastClaimEpochMs = maxOf(state.lastClaimEpochMs, nowEpochMs),
                totalDaysClaimed = state.totalDaysClaimed + 1,
            )
            playerDao.updateMoney(newBalance)
            streakStateDao.upsert(updatedState)

            // Feed Daily Devotion lifetime badge safely
            val devEntity = achievementDao.getById(AchievementIds.DAILY_DEVOTION)
                ?: AchievementEntity(AchievementIds.DAILY_DEVOTION, 0L, 0)
            achievementDao.upsert(devEntity.copy(currentValue = updatedState.longestStreakDays.toLong()))

            transactionDao.insert(
                TransactionEntity(
                    transactionType = TransactionType.REWARD,
                    itemId = "streak_day_$nextStreak",
                    quantity = nextStreak,
                    totalAmount = reward,
                    gameDay = world.currentDay,
                    gameTimeMinutes = world.timeOfDayMinutes,
                    createdEpochMs = nowEpochMs,
                )
            )
            StreakClaimResult.Success(nextStreak, reward, newBalance)
        }
    }

    suspend fun unlockZone(
        zoneId: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): ZoneUnlockResult = withContext(ioDispatcher) {
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction ZoneUnlockResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction ZoneUnlockResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction ZoneUnlockResult.NoActiveSave

            val def = ZoneCatalog.find(zoneId) ?: return@withTransaction ZoneUnlockResult.UnknownZone
            val existing = zoneUnlockDao.getZone(zoneId)
            if (existing?.isUnlocked == true || def.costTaka == 0L) {
                return@withTransaction ZoneUnlockResult.AlreadyUnlocked
            }

            val mainHouse = buildingDao.getBuilding(com.example.domain.BuildingIds.MAIN_HOUSE)
            val houseLevel = mainHouse?.upgradeLevel ?: 1
            if (houseLevel < def.requiredHouseLevel) {
                return@withTransaction ZoneUnlockResult.HouseLevelRequired(def.requiredHouseLevel, houseLevel)
            }

            if (player.moneyTaka < def.costTaka) {
                return@withTransaction ZoneUnlockResult.InsufficientFunds(player.moneyTaka, def.costTaka)
            }

            val newBalance = player.moneyTaka - def.costTaka
            playerDao.updateMoney(newBalance)
            zoneUnlockDao.upsert(
                ZoneUnlockEntity(
                    zoneId = zoneId,
                    isUnlocked = true,
                    unlockedDay = world.currentDay,
                    costTaka = def.costTaka,
                )
            )
            transactionDao.insert(
                TransactionEntity(
                    transactionType = TransactionType.UPGRADE,
                    itemId = "zone_$zoneId",
                    quantity = 1,
                    totalAmount = def.costTaka,
                    gameDay = world.currentDay,
                    gameTimeMinutes = world.timeOfDayMinutes,
                    createdEpochMs = nowEpochMs,
                )
            )
            recordMetricLocked(QuestMetricTypes.UPGRADE_BUILDING, 1L)
            ZoneUnlockResult.Success(zoneId = zoneId, costTaka = def.costTaka, newBalance = newBalance)
        }
    }

    private suspend fun rotateQuestsLocked(currentDay: Int, progressionStage: Int) {
        val buckets = listOf(
            QuestCadenceValues.DAILY to EndlessQuestGenerator.dayBucket(currentDay),
            QuestCadenceValues.WEEKLY to EndlessQuestGenerator.weekBucket(currentDay),
            QuestCadenceValues.SEASONAL to EndlessQuestGenerator.seasonBucket(currentDay),
        )
        for ((cadence, bucket) in buckets) {
            val existing = endlessQuestDao.getByCadence(cadence)
            val hasCurrentBucket = existing.isNotEmpty() && existing.all { it.cycleDay == bucket }
            if (!hasCurrentBucket) {
                endlessQuestDao.deleteStaleForCadence(cadence, bucket)
                endlessQuestDao.insertIgnoreAll(
                    EndlessQuestGenerator.generateForCadence(cadence, currentDay, progressionStage)
                )
            }
        }
    }

    private suspend fun recordMetricLocked(metricType: String, delta: Long) {
        val allQuests = endlessQuestDao.getAll()
        val updated = allQuests.mapNotNull { quest ->
            if (quest.metricType == metricType && quest.status == QuestStatusValues.ACTIVE) {
                val nextCount = (quest.currentCount + delta.toInt()).coerceAtMost(quest.targetCount)
                val nextStatus = if (nextCount >= quest.targetCount) QuestStatusValues.COMPLETED else QuestStatusValues.ACTIVE
                quest.copy(currentCount = nextCount, status = nextStatus)
            } else {
                null
            }
        }
        if (updated.isNotEmpty()) endlessQuestDao.upsertAll(updated)

        for (def in AchievementCatalog.definitionsForMetric(metricType)) {
            val existing = achievementDao.getById(def.achievementId)
                ?: AchievementEntity(def.achievementId, 0L, 0)
            achievementDao.upsert(
                existing.copy(currentValue = InfiniteProgressionEngine.saturatingAdd(existing.currentValue, delta))
            )
        }
    }
}
