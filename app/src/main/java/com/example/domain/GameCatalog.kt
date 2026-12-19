package com.example.domain

import com.example.data.db.CropType
import com.example.data.db.ItemCategory

/**
 * Canonical string identifiers shared across Room inventory rows, transaction history, and catalog lookups.
 */
object ItemIds {
    const val TOOL_HAND = "tool_hand"
    const val TOOL_HOE = "tool_hoe"
    const val TOOL_WATERING_CAN = "tool_watering_can"
    const val TOOL_STEEL_HOE = "tool_steel_hoe"
    const val TOOL_LARGE_WATERING_CAN = "tool_large_watering_can"
    const val TOOL_SICKLE = "tool_sickle"
    const val TOOL_FISHING_ROD = "tool_fishing_rod"

    const val SEED_RICE = "seed_rice"
    const val SEED_POTATO = "seed_potato"
    const val SEED_TOMATO = "seed_tomato"

    const val CROP_RICE = "crop_rice"
    const val CROP_POTATO = "crop_potato"
    const val CROP_TOMATO = "crop_tomato"

    const val FERTILIZER_COMPOST = "fertilizer_compost"

    const val FEED_POULTRY = "feed_poultry"
    const val FEED_COW = "feed_cow"
    const val FEED_FISH = "feed_fish"

    const val EGG_CHICKEN = "egg_chicken"
    const val EGG_DUCK = "egg_duck"
    const val MILK_FRESH = "milk_fresh"
    const val FISH_POND = "fish_pond"

    const val FOOD_KHICHURI = "food_khichuri"
    const val FOOD_EGG_CURRY_RICE = "food_egg_curry_rice"
    const val FOOD_MACHH_BHAT = "food_machh_bhat"
    const val FOOD_PAYESH = "food_payesh"
    const val FOOD_BHORTA_PLATTER = "food_bhorta_platter"

    const val MAT_BAMBOO = "mat_bamboo"
    const val MAT_BRICK = "mat_brick"
    const val MAT_TIN = "mat_tin"

    const val SERVICE_TEA_CUP = "service_tea_cup"
    const val SERVICE_FUEL_REFILL = "service_fuel_refill"
    const val SERVICE_CHICKEN = "service_chicken"
    const val SERVICE_DUCK = "service_duck"
    const val SERVICE_COW = "service_cow"
    const val SERVICE_FISH_FINGERLINGS = "service_fish_fingerlings"
    const val UPGRADE_CHICKEN_SHELTER = "upgrade_chicken_shelter"
    const val UPGRADE_COW_SHED = "upgrade_cow_shed"
    const val UPGRADE_MAIN_HOUSE = "upgrade_main_house"
    const val UPGRADE_BIKE_SHED = "upgrade_bike_shed"
}

/**
 * Single source of truth for Milestone 2 farming pacing, moisture, and light energy balance.
 * At 1 real second = 1 in-game minute (1,440 min = 1 full day), crops mature over 1 to 2 in-game days.
 */
object FarmingBalance {
    const val MINUTES_PER_DAY = 1440.0
    const val WATER_DURATION_MINUTES = 1500.0 // 25 in-game hours (full day + 1h grace)
    const val FERTILIZER_SPEED_MULTIPLIER = 1.35

    const val ENERGY_MAX = 100
    const val ENERGY_TILL_BASE = 8
    const val ENERGY_TILL_UPGRADED = 5
    const val ENERGY_PLANT = 3
    const val ENERGY_WATER_BASE = 5
    const val ENERGY_WATER_UPGRADED = 3
    const val ENERGY_FERTILIZE = 2
    const val ENERGY_HARVEST = 4
    const val ENERGY_UPROOT = 2
    const val ENERGY_RIDGE_BASE = 4
    const val ENERGY_RIDGE_UPGRADED = 2
    const val POTATO_RIDGE_BONUS_YIELD = 1
    const val SUB_CELL_COUNT = 6

    const val TEA_PRICE_TAKA = 10L
    const val TEA_ENERGY_RESTORE = 35

    fun tillEnergyCost(hasSteelHoe: Boolean): Int =
        if (hasSteelHoe) ENERGY_TILL_UPGRADED else ENERGY_TILL_BASE

    fun ridgeEnergyCost(hasSteelHoe: Boolean): Int =
        if (hasSteelHoe) ENERGY_RIDGE_UPGRADED else ENERGY_RIDGE_BASE

    fun waterEnergyCost(hasLargeCan: Boolean): Int =
        if (hasLargeCan) ENERGY_WATER_UPGRADED else ENERGY_WATER_BASE

    /**
     * Exact telescoping split of a whole-plot energy cost across 6 sub-cells (0..5).
     * Summing over alreadyDoneCount = 0..5 always equals totalCost precisely.
     */
    fun subCellEnergyDelta(totalCost: Int, alreadyDoneCount: Int): Int {
        if (totalCost <= 0 || alreadyDoneCount !in 0 until SUB_CELL_COUNT) return 0
        val prev = (alreadyDoneCount * totalCost + (SUB_CELL_COUNT - 1)) / SUB_CELL_COUNT
        val next = ((alreadyDoneCount + 1) * totalCost + (SUB_CELL_COUNT - 1)) / SUB_CELL_COUNT
        return (next - prev).coerceAtLeast(0)
    }
}

data class ItemDefinition(
    val itemId: String,
    val nameKey: String,
    val category: ItemCategory,
    val buyPrice: Long?,
    val sellPrice: Long,
    val maxOwned: Int? = null,
    val upcomingMilestone: Int? = null,
) {
    val isSellable: Boolean get() = sellPrice > 0L
    val isUniqueTool: Boolean get() = maxOwned == 1 && category == ItemCategory.TOOL
}

data class CropDefinition(
    val cropType: CropType,
    val seedItemId: String,
    val cropItemId: String,
    val growthMinutesBase: Double,
    val baseYield: Int,
    val fertilizedBonusYield: Int = 1,
)

object GameCatalog {
    val allItems: List<ItemDefinition> = listOf(
        // Starter & upgraded tools (non-sellable, unique)
        ItemDefinition(ItemIds.TOOL_HAND, "item_tool_hand", ItemCategory.TOOL, buyPrice = null, sellPrice = 0L, maxOwned = 1),
        ItemDefinition(ItemIds.TOOL_HOE, "item_tool_hoe", ItemCategory.TOOL, buyPrice = null, sellPrice = 0L, maxOwned = 1),
        ItemDefinition(ItemIds.TOOL_WATERING_CAN, "item_tool_watering_can", ItemCategory.TOOL, buyPrice = null, sellPrice = 0L, maxOwned = 1),
        ItemDefinition(ItemIds.TOOL_STEEL_HOE, "item_tool_steel_hoe", ItemCategory.TOOL, buyPrice = 320L, sellPrice = 0L, maxOwned = 1),
        ItemDefinition(ItemIds.TOOL_LARGE_WATERING_CAN, "item_tool_large_watering_can", ItemCategory.TOOL, buyPrice = 280L, sellPrice = 0L, maxOwned = 1),
        ItemDefinition(ItemIds.TOOL_SICKLE, "item_tool_sickle", ItemCategory.TOOL, buyPrice = null, sellPrice = 0L, maxOwned = 1),
        ItemDefinition(ItemIds.TOOL_FISHING_ROD, "item_tool_fishing_rod", ItemCategory.TOOL, buyPrice = null, sellPrice = 0L, maxOwned = 1),

        // Seeds
        ItemDefinition(ItemIds.SEED_POTATO, "item_seed_potato", ItemCategory.SEED, buyPrice = 30L, sellPrice = 15L),
        ItemDefinition(ItemIds.SEED_RICE, "item_seed_rice", ItemCategory.SEED, buyPrice = 25L, sellPrice = 12L),
        ItemDefinition(ItemIds.SEED_TOMATO, "item_seed_tomato", ItemCategory.SEED, buyPrice = 45L, sellPrice = 22L),

        // Fertilizer
        ItemDefinition(ItemIds.FERTILIZER_COMPOST, "item_fertilizer_compost", ItemCategory.FERTILIZER, buyPrice = 25L, sellPrice = 12L),

        // Harvested crops (sell-only at market)
        ItemDefinition(ItemIds.CROP_POTATO, "item_crop_potato", ItemCategory.CROP, buyPrice = null, sellPrice = 40L),
        ItemDefinition(ItemIds.CROP_RICE, "item_crop_rice", ItemCategory.CROP, buyPrice = null, sellPrice = 35L),
        ItemDefinition(ItemIds.CROP_TOMATO, "item_crop_tomato", ItemCategory.CROP, buyPrice = null, sellPrice = 65L),

        // Animal & fish feed (active in Milestone 3)
        ItemDefinition(ItemIds.FEED_POULTRY, "item_feed_poultry", ItemCategory.ANIMAL_FEED, buyPrice = 20L, sellPrice = 10L),
        ItemDefinition(ItemIds.FEED_COW, "item_feed_cow", ItemCategory.ANIMAL_FEED, buyPrice = 40L, sellPrice = 20L),
        ItemDefinition(ItemIds.FEED_FISH, "item_feed_fish", ItemCategory.ANIMAL_FEED, buyPrice = 15L, sellPrice = 7L),

        // Harvested animal & pond produce (sell-only at market)
        ItemDefinition(ItemIds.EGG_CHICKEN, "item_egg_chicken", ItemCategory.EGG, buyPrice = null, sellPrice = 35L),
        ItemDefinition(ItemIds.EGG_DUCK, "item_egg_duck", ItemCategory.EGG, buyPrice = null, sellPrice = 45L),
        ItemDefinition(ItemIds.MILK_FRESH, "item_milk_fresh", ItemCategory.MILK, buyPrice = null, sellPrice = 120L),
        ItemDefinition(ItemIds.FISH_POND, "item_fish_pond", ItemCategory.FISH, buyPrice = null, sellPrice = 55L),

        // Cooked Bengali village meals (eat for energy or sell at market)
        ItemDefinition(ItemIds.FOOD_KHICHURI, "item_food_khichuri", ItemCategory.FOOD, buyPrice = null, sellPrice = 145L),
        ItemDefinition(ItemIds.FOOD_EGG_CURRY_RICE, "item_food_egg_curry_rice", ItemCategory.FOOD, buyPrice = null, sellPrice = 175L),
        ItemDefinition(ItemIds.FOOD_MACHH_BHAT, "item_food_machh_bhat", ItemCategory.FOOD, buyPrice = null, sellPrice = 235L),
        ItemDefinition(ItemIds.FOOD_PAYESH, "item_food_payesh", ItemCategory.FOOD, buyPrice = null, sellPrice = 215L),
        ItemDefinition(ItemIds.FOOD_BHORTA_PLATTER, "item_food_bhorta_platter", ItemCategory.FOOD, buyPrice = null, sellPrice = 165L),

        // Building materials (active in Milestone 3)
        ItemDefinition(ItemIds.MAT_BAMBOO, "item_mat_bamboo", ItemCategory.BUILDING_MATERIAL, buyPrice = 35L, sellPrice = 17L),
        ItemDefinition(ItemIds.MAT_BRICK, "item_mat_brick", ItemCategory.BUILDING_MATERIAL, buyPrice = 60L, sellPrice = 30L),
        ItemDefinition(ItemIds.MAT_TIN, "item_mat_tin", ItemCategory.BUILDING_MATERIAL, buyPrice = 140L, sellPrice = 70L),
    )

    private val itemsById: Map<String, ItemDefinition> = allItems.associateBy { it.itemId }

    val marketBuyCatalog: List<ItemDefinition> = listOf(
        ItemIds.SEED_RICE,
        ItemIds.SEED_POTATO,
        ItemIds.SEED_TOMATO,
        ItemIds.FERTILIZER_COMPOST,
        ItemIds.TOOL_STEEL_HOE,
        ItemIds.TOOL_LARGE_WATERING_CAN,
        ItemIds.FEED_POULTRY,
        ItemIds.FEED_COW,
        ItemIds.FEED_FISH,
        ItemIds.MAT_BAMBOO,
        ItemIds.MAT_BRICK,
        ItemIds.MAT_TIN,
    ).mapNotNull { itemsById[it] }

    val crops: Map<CropType, CropDefinition> = mapOf(
        CropType.POTATO to CropDefinition(
            cropType = CropType.POTATO,
            seedItemId = ItemIds.SEED_POTATO,
            cropItemId = ItemIds.CROP_POTATO,
            growthMinutesBase = 1440.0, // 1.0 in-game day
            baseYield = 3,
        ),
        CropType.RICE to CropDefinition(
            cropType = CropType.RICE,
            seedItemId = ItemIds.SEED_RICE,
            cropItemId = ItemIds.CROP_RICE,
            growthMinutesBase = 2160.0, // 1.5 in-game days
            baseYield = 4,
        ),
        CropType.TOMATO to CropDefinition(
            cropType = CropType.TOMATO,
            seedItemId = ItemIds.SEED_TOMATO,
            cropItemId = ItemIds.CROP_TOMATO,
            growthMinutesBase = 2880.0, // 2.0 in-game days
            baseYield = 4,
        ),
    )

    val orderedCropTypes: List<CropType> = listOf(CropType.RICE, CropType.POTATO, CropType.TOMATO)

    fun findItem(itemId: String): ItemDefinition? = itemsById[itemId]

    fun cropFor(type: CropType): CropDefinition = crops.getValue(type)
}
