package com.example.domain

import com.example.data.db.ItemCategory

enum class FriendshipTier {
    ACQUAINTANCE,  // 0–99 pts (0 hearts)
    NEIGHBOR,      // 100–199 pts (1 heart)
    FRIEND,        // 200–299 pts (2 hearts)
    CLOSE_FRIEND,  // 300–399 pts (3 hearts)
    DEAR_COMPANION // 400–500 pts (4–5 hearts)
}

/**
 * Pure friendship rules: 0..500 points (5 hearts), +10 daily talk, +20 gift, +40 favorite gift.
 */
object NpcFriendshipCatalog {
    const val MAX_POINTS = 500
    const val MAX_HEARTS = 5
    const val POINTS_PER_HEART = 100
    const val DAILY_TALK_BONUS = 10
    const val STANDARD_GIFT_BONUS = 20
    const val FAVORITE_GIFT_BONUS = 40

    private val favoritesByNpc: Map<String, Set<String>> = mapOf(
        NpcIds.KARIM_TEA to setOf(ItemIds.FOOD_PAYESH, ItemIds.MILK_FRESH),
        NpcIds.RAHIM_BAZAR to setOf(ItemIds.FOOD_MACHH_BHAT, ItemIds.CROP_TOMATO),
        NpcIds.MALEK_FARMER to setOf(ItemIds.FOOD_KHICHURI, ItemIds.CROP_RICE),
        NpcIds.SHAMSUL_ELDER to setOf(ItemIds.FOOD_BHORTA_PLATTER, ItemIds.EGG_DUCK),
        NpcIds.AMINA_NEIGHBOR to setOf(ItemIds.FOOD_EGG_CURRY_RICE, ItemIds.EGG_CHICKEN),
    )

    private val giftableCategories: Set<ItemCategory> = setOf(
        ItemCategory.FOOD,
        ItemCategory.CROP,
        ItemCategory.EGG,
        ItemCategory.MILK,
        ItemCategory.FISH,
    )

    fun clampPoints(points: Int): Int = points.coerceIn(0, MAX_POINTS)

    fun heartsFor(points: Int): Int = (clampPoints(points) / POINTS_PER_HEART).coerceIn(0, MAX_HEARTS)

    fun tierFor(points: Int): FriendshipTier = when (heartsFor(points)) {
        0 -> FriendshipTier.ACQUAINTANCE
        1 -> FriendshipTier.NEIGHBOR
        2 -> FriendshipTier.FRIEND
        3 -> FriendshipTier.CLOSE_FRIEND
        else -> FriendshipTier.DEAR_COMPANION
    }

    fun favoriteItemIds(npcId: String): Set<String> = favoritesByNpc[npcId].orEmpty()

    fun isFavorite(npcId: String, itemId: String): Boolean = itemId in favoriteItemIds(npcId)

    fun giftPoints(npcId: String, itemId: String): Int =
        if (isFavorite(npcId, itemId)) FAVORITE_GIFT_BONUS else STANDARD_GIFT_BONUS

    fun isGiftable(category: ItemCategory): Boolean = category in giftableCategories
}
