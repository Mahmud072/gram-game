package com.example.domain

data class CookingIngredient(
    val itemId: String,
    val quantity: Int,
)

data class CookingRecipe(
    val recipeId: String,
    val outputItemId: String,
    val ingredients: List<CookingIngredient>,
    val energyRestore: Int,
    val energyCost: Int,
    val sellPriceTaka: Long,
)

/**
 * 5 traditional rural Bangladeshi dishes cooked at the outdoor clay kitchen (Ranna-ghor).
 */
object CookingCatalog {
    val recipes: List<CookingRecipe> = listOf(
        CookingRecipe(
            recipeId = "recipe_khichuri",
            outputItemId = ItemIds.FOOD_KHICHURI,
            ingredients = listOf(
                CookingIngredient(ItemIds.CROP_RICE, 1),
                CookingIngredient(ItemIds.CROP_POTATO, 1),
            ),
            energyRestore = 45,
            energyCost = 4,
            sellPriceTaka = 145L,
        ),
        CookingRecipe(
            recipeId = "recipe_egg_curry_rice",
            outputItemId = ItemIds.FOOD_EGG_CURRY_RICE,
            ingredients = listOf(
                CookingIngredient(ItemIds.CROP_RICE, 1),
                CookingIngredient(ItemIds.EGG_CHICKEN, 1),
                CookingIngredient(ItemIds.CROP_TOMATO, 1),
            ),
            energyRestore = 55,
            energyCost = 5,
            sellPriceTaka = 175L,
        ),
        CookingRecipe(
            recipeId = "recipe_machh_bhat",
            outputItemId = ItemIds.FOOD_MACHH_BHAT,
            ingredients = listOf(
                CookingIngredient(ItemIds.CROP_RICE, 1),
                CookingIngredient(ItemIds.FISH_POND, 1),
                CookingIngredient(ItemIds.CROP_TOMATO, 1),
            ),
            energyRestore = 70,
            energyCost = 5,
            sellPriceTaka = 235L,
        ),
        CookingRecipe(
            recipeId = "recipe_payesh",
            outputItemId = ItemIds.FOOD_PAYESH,
            ingredients = listOf(
                CookingIngredient(ItemIds.CROP_RICE, 1),
                CookingIngredient(ItemIds.MILK_FRESH, 1),
            ),
            energyRestore = 65,
            energyCost = 4,
            sellPriceTaka = 215L,
        ),
        CookingRecipe(
            recipeId = "recipe_bhorta_platter",
            outputItemId = ItemIds.FOOD_BHORTA_PLATTER,
            ingredients = listOf(
                CookingIngredient(ItemIds.CROP_POTATO, 1),
                CookingIngredient(ItemIds.EGG_DUCK, 1),
            ),
            energyRestore = 50,
            energyCost = 4,
            sellPriceTaka = 165L,
        ),
    )

    private val byRecipeId: Map<String, CookingRecipe> = recipes.associateBy { it.recipeId }
    private val byOutputItemId: Map<String, CookingRecipe> = recipes.associateBy { it.outputItemId }

    fun findByRecipeId(recipeId: String): CookingRecipe? = byRecipeId[recipeId]

    fun findByOutputItemId(itemId: String): CookingRecipe? = byOutputItemId[itemId]

    fun energyRestoreFor(itemId: String): Int = byOutputItemId[itemId]?.energyRestore ?: 0
}
