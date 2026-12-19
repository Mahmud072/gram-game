package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.db.AmarGramDatabase
import com.example.data.db.InventoryEntity
import com.example.data.db.NpcRelationshipEntity
import com.example.domain.BangladeshSeason
import com.example.domain.CookingCatalog
import com.example.domain.FarmingBalance
import com.example.domain.FishingMiniGameEngine
import com.example.domain.GameCatalog
import com.example.domain.ItemIds
import com.example.domain.MissionIds
import com.example.domain.NpcFriendshipCatalog
import com.example.domain.PetCatalog
import com.example.domain.PetSpecies
import com.example.domain.SeasonCalendar
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

sealed interface CookingResult {
    data class Success(
        val recipeId: String,
        val outputItemId: String,
        val remainingEnergy: Int,
        val completedMissionIds: List<String> = emptyList(),
    ) : CookingResult

    data class InsufficientEnergy(val available: Int, val required: Int) : CookingResult
    data class MissingIngredient(val itemId: String, val available: Int, val required: Int) : CookingResult
    data object InvalidRecipe : CookingResult
    data object NoActiveSave : CookingResult
}

sealed interface EatFoodResult {
    data class Success(
        val itemId: String,
        val energyRestored: Int,
        val newEnergy: Int,
    ) : EatFoodResult

    data object EnergyFull : EatFoodResult
    data object NotOwned : EatFoodResult
    data object InvalidFood : EatFoodResult
    data object NoActiveSave : EatFoodResult
}

sealed interface NpcTalkResult {
    data class Success(
        val pointsGained: Int,
        val totalPoints: Int,
        val hearts: Int,
        val completedMissionIds: List<String> = emptyList(),
    ) : NpcTalkResult

    data class AlreadyTalkedToday(val totalPoints: Int, val hearts: Int) : NpcTalkResult
    data object NoActiveSave : NpcTalkResult
}

sealed interface NpcGiftResult {
    data class Success(
        val npcId: String,
        val itemId: String,
        val pointsGained: Int,
        val isFavorite: Boolean,
        val totalPoints: Int,
        val hearts: Int,
        val completedMissionIds: List<String> = emptyList(),
    ) : NpcGiftResult

    data object AlreadyGiftedToday : NpcGiftResult
    data object NotGiftable : NpcGiftResult
    data object NotOwned : NpcGiftResult
    data object NoActiveSave : NpcGiftResult
}

sealed interface RodFishStartResult {
    data class Success(val remainingEnergy: Int) : RodFishStartResult
    data class InsufficientEnergy(val available: Int, val required: Int) : RodFishStartResult
    data object NoActiveSave : RodFishStartResult
}

sealed interface RodFishCatchResult {
    data class Success(
        val quantity: Int,
        val isBonus: Boolean,
        val completedMissionIds: List<String> = emptyList(),
    ) : RodFishCatchResult

    data object NoActiveSave : RodFishCatchResult
}

sealed interface WellRefreshResult {
    data class Success(
        val energyRestored: Int,
        val newEnergy: Int,
        val freshCharges: Int,
    ) : WellRefreshResult

    data object AlreadyRefreshedToday : WellRefreshResult
    data object NoActiveSave : WellRefreshResult
}

sealed interface MosqueRestResult {
    data class Success(
        val energyRestored: Int,
        val newEnergy: Int,
    ) : MosqueRestResult

    data object AlreadyRestedToday : MosqueRestResult
    data object NoActiveSave : MosqueRestResult
}

sealed interface PetAdoptResult {
    data class Success(val petType: String, val costTaka: Long, val newBalance: Long) : PetAdoptResult
    data class InsufficientFunds(val available: Long, val required: Long) : PetAdoptResult
    data object InvalidPet : PetAdoptResult
    data object AlreadyAdopted : PetAdoptResult
    data object NoActiveSave : PetAdoptResult
}

sealed interface PetCareResult {
    data class Success(val petType: String, val energyRestored: Int, val newEnergy: Int) : PetCareResult
    data object AlreadyDoneToday : PetCareResult
    data object NoPetAdopted : PetCareResult
    data object NoActiveSave : PetCareResult
}

/**
 * Atomic Room transactions for Milestone 5 village-life loops:
 * outdoor kitchen cooking, eating meals, NPC friendship/gifting, and rod fishing rewards.
 */
class VillageLifeRepository(
    private val database: AmarGramDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val playerDao = database.playerDao()
    private val worldDao = database.worldDao()
    private val inventoryDao = database.inventoryDao()
    private val missionDao = database.missionDao()
    private val relationshipDao = database.npcRelationshipDao()

    fun observeRelationshipsMap(): Flow<Map<String, NpcRelationshipEntity>> =
        relationshipDao.observeAll().map { list -> list.associateBy { it.npcId } }

    suspend fun cookRecipe(recipeId: String): CookingResult = withContext(ioDispatcher) {
        val recipe = CookingCatalog.findByRecipeId(recipeId) ?: return@withContext CookingResult.InvalidRecipe
        val outputDef = GameCatalog.findItem(recipe.outputItemId) ?: return@withContext CookingResult.InvalidRecipe

        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction CookingResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction CookingResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction CookingResult.NoActiveSave

            if (player.energyCondition < recipe.energyCost) {
                return@withTransaction CookingResult.InsufficientEnergy(player.energyCondition, recipe.energyCost)
            }

            val rowsToConsume = mutableListOf<Pair<InventoryEntity, Int>>()
            for (ing in recipe.ingredients) {
                val existing = inventoryDao.getItem(ing.itemId)
                val have = existing?.quantity ?: 0
                if (existing == null || have < ing.quantity) {
                    return@withTransaction CookingResult.MissingIngredient(ing.itemId, have, ing.quantity)
                }
                rowsToConsume.add(existing to ing.quantity)
            }

            for ((row, qty) in rowsToConsume) {
                val remaining = row.quantity - qty
                if (remaining <= 0) {
                    inventoryDao.deleteItem(row.itemId)
                } else {
                    inventoryDao.upsert(row.copy(quantity = remaining))
                }
            }

            val existingOut = inventoryDao.getItem(outputDef.itemId)
            inventoryDao.upsert(
                InventoryEntity(
                    itemId = outputDef.itemId,
                    itemNameKey = outputDef.nameKey,
                    quantity = (existingOut?.quantity ?: 0) + 1,
                    category = outputDef.category,
                    unitSellPrice = outputDef.sellPrice,
                )
            )

            val newEnergy = (player.energyCondition - recipe.energyCost).coerceAtLeast(0)
            playerDao.updateEnergy(newEnergy)
            val completed = listOfNotNull(
                MissionTracker.incrementMissionLocked(missionDao, MissionIds.COOK_FIRST_MEAL, 1)
            )
            CookingResult.Success(
                recipeId = recipe.recipeId,
                outputItemId = outputDef.itemId,
                remainingEnergy = newEnergy,
                completedMissionIds = completed,
            )
        }
    }

    suspend fun eatFood(itemId: String): EatFoodResult = withContext(ioDispatcher) {
        val restore = CookingCatalog.energyRestoreFor(itemId)
        if (restore <= 0) return@withContext EatFoodResult.InvalidFood

        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction EatFoodResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction EatFoodResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction EatFoodResult.NoActiveSave

            if (player.energyCondition >= FarmingBalance.ENERGY_MAX) {
                return@withTransaction EatFoodResult.EnergyFull
            }
            val existing = inventoryDao.getItem(itemId)
            if (existing == null || existing.quantity < 1) {
                return@withTransaction EatFoodResult.NotOwned
            }

            val remaining = existing.quantity - 1
            if (remaining <= 0) {
                inventoryDao.deleteItem(itemId)
            } else {
                inventoryDao.upsert(existing.copy(quantity = remaining))
            }

            val newEnergy = (player.energyCondition + restore).coerceAtMost(FarmingBalance.ENERGY_MAX)
            val actualGain = newEnergy - player.energyCondition
            playerDao.updateEnergy(newEnergy)
            EatFoodResult.Success(itemId = itemId, energyRestored = actualGain, newEnergy = newEnergy)
        }
    }

    suspend fun recordNpcTalk(npcId: String, currentDay: Int): NpcTalkResult = withContext(ioDispatcher) {
        val safeDay = currentDay.coerceAtLeast(1)
        database.withTransaction {
            val world = worldDao.getWorld() ?: return@withTransaction NpcTalkResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction NpcTalkResult.NoActiveSave

            val existing = relationshipDao.getByNpcId(npcId) ?: NpcRelationshipEntity(npcId = npcId)
            if (existing.lastTalkDay >= safeDay) {
                return@withTransaction NpcTalkResult.AlreadyTalkedToday(
                    totalPoints = existing.friendshipPoints,
                    hearts = NpcFriendshipCatalog.heartsFor(existing.friendshipPoints),
                )
            }
            val nextPoints = NpcFriendshipCatalog.clampPoints(
                existing.friendshipPoints + NpcFriendshipCatalog.DAILY_TALK_BONUS
            )
            val gained = nextPoints - existing.friendshipPoints
            val updated = existing.copy(friendshipPoints = nextPoints, lastTalkDay = safeDay)
            relationshipDao.upsert(updated)
            val hearts = NpcFriendshipCatalog.heartsFor(nextPoints)
            val completed = listOfNotNull(
                if (hearts > 0) MissionTracker.setMissionAtLeastLocked(missionDao, MissionIds.WARM_NEIGHBOR, hearts) else null
            )
            NpcTalkResult.Success(
                pointsGained = gained,
                totalPoints = nextPoints,
                hearts = hearts,
                completedMissionIds = completed,
            )
        }
    }

    suspend fun giveNpcGift(npcId: String, itemId: String, currentDay: Int): NpcGiftResult =
        withContext(ioDispatcher) {
            val def = GameCatalog.findItem(itemId) ?: return@withContext NpcGiftResult.NotGiftable
            if (!NpcFriendshipCatalog.isGiftable(def.category)) {
                return@withContext NpcGiftResult.NotGiftable
            }
            val safeDay = currentDay.coerceAtLeast(1)

            database.withTransaction {
                val world = worldDao.getWorld() ?: return@withTransaction NpcGiftResult.NoActiveSave
                if (!world.hasActiveSave) return@withTransaction NpcGiftResult.NoActiveSave

                val existingRel = relationshipDao.getByNpcId(npcId) ?: NpcRelationshipEntity(npcId = npcId)
                if (existingRel.lastGiftDay >= safeDay) {
                    return@withTransaction NpcGiftResult.AlreadyGiftedToday
                }
                val itemRow = inventoryDao.getItem(itemId)
                if (itemRow == null || itemRow.quantity < 1) {
                    return@withTransaction NpcGiftResult.NotOwned
                }

                val remaining = itemRow.quantity - 1
                if (remaining <= 0) {
                    inventoryDao.deleteItem(itemId)
                } else {
                    inventoryDao.upsert(itemRow.copy(quantity = remaining))
                }

                val isFav = NpcFriendshipCatalog.isFavorite(npcId, itemId)
                val bonus = NpcFriendshipCatalog.giftPoints(npcId, itemId)
                val nextPoints = NpcFriendshipCatalog.clampPoints(existingRel.friendshipPoints + bonus)
                val updatedRel = existingRel.copy(
                    friendshipPoints = nextPoints,
                    lastGiftDay = safeDay,
                    totalGiftsGiven = existingRel.totalGiftsGiven + 1,
                )
                relationshipDao.upsert(updatedRel)
                val hearts = NpcFriendshipCatalog.heartsFor(nextPoints)

                val completed = buildList {
                    MissionTracker.incrementMissionLocked(missionDao, MissionIds.SHARE_A_GIFT, 1)?.let { add(it) }
                    if (hearts > 0) {
                        MissionTracker.setMissionAtLeastLocked(missionDao, MissionIds.WARM_NEIGHBOR, hearts)?.let { add(it) }
                    }
                }
                NpcGiftResult.Success(
                    npcId = npcId,
                    itemId = itemId,
                    pointsGained = bonus,
                    isFavorite = isFav,
                    totalPoints = nextPoints,
                    hearts = hearts,
                    completedMissionIds = completed,
                )
            }
        }

    suspend fun consumeRodFishingEnergy(): RodFishStartResult = withContext(ioDispatcher) {
        val cost = FishingMiniGameEngine.ENERGY_COST
        database.withTransaction {
            val player = playerDao.getPlayer() ?: return@withTransaction RodFishStartResult.NoActiveSave
            val world = worldDao.getWorld() ?: return@withTransaction RodFishStartResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction RodFishStartResult.NoActiveSave

            if (player.energyCondition < cost) {
                return@withTransaction RodFishStartResult.InsufficientEnergy(player.energyCondition, cost)
            }
            val newEnergy = (player.energyCondition - cost).coerceAtLeast(0)
            playerDao.updateEnergy(newEnergy)
            RodFishStartResult.Success(newEnergy)
        }
    }

    suspend fun awardRodFish(isPerfect: Boolean, currentDay: Int): RodFishCatchResult =
        withContext(ioDispatcher) {
            val fishDef = GameCatalog.findItem(ItemIds.FISH_POND) ?: return@withContext RodFishCatchResult.NoActiveSave
            database.withTransaction {
                val world = worldDao.getWorld() ?: return@withTransaction RodFishCatchResult.NoActiveSave
                if (!world.hasActiveSave) return@withTransaction RodFishCatchResult.NoActiveSave

                val safeDay = currentDay.coerceAtLeast(1)
                val isBonus = isPerfect ||
                    SeasonCalendar.seasonForDay(safeDay) == BangladeshSeason.BORSHA ||
                    SeasonCalendar.isHaatDay(safeDay)
                val qty = if (isBonus) 2 else 1

                val existing = inventoryDao.getItem(fishDef.itemId)
                inventoryDao.upsert(
                    InventoryEntity(
                        itemId = fishDef.itemId,
                        itemNameKey = fishDef.nameKey,
                        quantity = (existing?.quantity ?: 0) + qty,
                        category = fishDef.category,
                        unitSellPrice = fishDef.sellPrice,
                    )
                )
                val completed = listOfNotNull(
                    MissionTracker.incrementMissionLocked(missionDao, MissionIds.ROD_ANGLER, qty)
                )
                RodFishCatchResult.Success(quantity = qty, isBonus = isBonus, completedMissionIds = completed)
            }
        }

    suspend fun refreshAtTubeWell(currentDay: Int): WellRefreshResult = withContext(ioDispatcher) {
        val safeDay = currentDay.coerceAtLeast(1)
        database.withTransaction {
            val world = worldDao.getWorld() ?: return@withTransaction WellRefreshResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction WellRefreshResult.NoActiveSave
            val player = playerDao.getPlayer() ?: return@withTransaction WellRefreshResult.NoActiveSave
            if (player.lastWellRefreshDay >= safeDay) {
                return@withTransaction WellRefreshResult.AlreadyRefreshedToday
            }
            val prev = player.energyCondition.coerceIn(0, FarmingBalance.ENERGY_MAX)
            val next = (prev + WELL_REFRESH_ENERGY).coerceAtMost(FarmingBalance.ENERGY_MAX)
            playerDao.updateWellRefresh(next, WELL_FRESH_WATER_CHARGES, safeDay)
            WellRefreshResult.Success(
                energyRestored = next - prev,
                newEnergy = next,
                freshCharges = WELL_FRESH_WATER_CHARGES,
            )
        }
    }

    suspend fun restAtMosque(currentDay: Int): MosqueRestResult = withContext(ioDispatcher) {
        val safeDay = currentDay.coerceAtLeast(1)
        database.withTransaction {
            val world = worldDao.getWorld() ?: return@withTransaction MosqueRestResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction MosqueRestResult.NoActiveSave
            val player = playerDao.getPlayer() ?: return@withTransaction MosqueRestResult.NoActiveSave
            if (player.lastMosqueRestDay >= safeDay) {
                return@withTransaction MosqueRestResult.AlreadyRestedToday
            }
            val prev = player.energyCondition.coerceIn(0, FarmingBalance.ENERGY_MAX)
            val next = (prev + MOSQUE_REST_ENERGY).coerceAtMost(FarmingBalance.ENERGY_MAX)
            playerDao.updateMosqueRest(next, safeDay)
            MosqueRestResult.Success(
                energyRestored = next - prev,
                newEnergy = next,
            )
        }
    }

    suspend fun adoptPet(petType: String): PetAdoptResult = withContext(ioDispatcher) {
        val species = PetSpecies.fromId(petType) ?: return@withContext PetAdoptResult.InvalidPet
        database.withTransaction {
            val world = worldDao.getWorld() ?: return@withTransaction PetAdoptResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction PetAdoptResult.NoActiveSave
            val player = playerDao.getPlayer() ?: return@withTransaction PetAdoptResult.NoActiveSave
            if (player.petType.isNotBlank()) {
                return@withTransaction PetAdoptResult.AlreadyAdopted
            }
            val cost = species.adoptionCostTaka
            if (player.moneyTaka < cost) {
                return@withTransaction PetAdoptResult.InsufficientFunds(player.moneyTaka, cost)
            }
            val newBalance = player.moneyTaka - cost
            playerDao.updatePetAdoption(species.id, newBalance)
            PetAdoptResult.Success(petType = species.id, costTaka = cost, newBalance = newBalance)
        }
    }

    suspend fun feedPet(currentDay: Int): PetCareResult = withContext(ioDispatcher) {
        val safeDay = currentDay.coerceAtLeast(1)
        database.withTransaction {
            val world = worldDao.getWorld() ?: return@withTransaction PetCareResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction PetCareResult.NoActiveSave
            val player = playerDao.getPlayer() ?: return@withTransaction PetCareResult.NoActiveSave
            val normalized = PetCatalog.normalizeId(player.petType)
            if (normalized.isEmpty()) return@withTransaction PetCareResult.NoPetAdopted
            if (player.petLastFedDay >= safeDay) return@withTransaction PetCareResult.AlreadyDoneToday
            val prev = player.energyCondition.coerceIn(0, FarmingBalance.ENERGY_MAX)
            val next = (prev + PetCatalog.PET_FEED_ENERGY_BONUS).coerceAtMost(FarmingBalance.ENERGY_MAX)
            playerDao.updatePetFed(safeDay, next)
            PetCareResult.Success(petType = normalized, energyRestored = next - prev, newEnergy = next)
        }
    }

    suspend fun petCompanion(currentDay: Int): PetCareResult = withContext(ioDispatcher) {
        val safeDay = currentDay.coerceAtLeast(1)
        database.withTransaction {
            val world = worldDao.getWorld() ?: return@withTransaction PetCareResult.NoActiveSave
            if (!world.hasActiveSave) return@withTransaction PetCareResult.NoActiveSave
            val player = playerDao.getPlayer() ?: return@withTransaction PetCareResult.NoActiveSave
            val normalized = PetCatalog.normalizeId(player.petType)
            if (normalized.isEmpty()) return@withTransaction PetCareResult.NoPetAdopted
            if (player.petLastPetDay >= safeDay) return@withTransaction PetCareResult.AlreadyDoneToday
            val prev = player.energyCondition.coerceIn(0, FarmingBalance.ENERGY_MAX)
            val next = (prev + PetCatalog.PET_CUDDLE_ENERGY_BONUS).coerceAtMost(FarmingBalance.ENERGY_MAX)
            playerDao.updatePetPetted(safeDay, next)
            PetCareResult.Success(petType = normalized, energyRestored = next - prev, newEnergy = next)
        }
    }

    companion object {
        const val WELL_REFRESH_ENERGY = 10
        const val WELL_FRESH_WATER_CHARGES = 6
        const val MOSQUE_REST_ENERGY = 25
    }
}
