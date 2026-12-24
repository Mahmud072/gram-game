package com.example.ui.screens

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.Construction
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Egg
import androidx.compose.material.icons.filled.Grass
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Phishing
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Roofing
import androidx.compose.material.icons.filled.SetMeal
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.data.db.AnimalType
import com.example.data.db.BikeColors
import com.example.data.db.CropType
import com.example.data.db.ItemCategory
import com.example.domain.AchievementIds
import com.example.domain.BangladeshSeason
import com.example.domain.BuildingIds
import com.example.domain.BulkStopReason
import com.example.domain.CharacterSlotCatalog
import com.example.domain.FriendshipTier
import com.example.domain.GlbErrorReason
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.ItemIds
import com.example.domain.MissionIds
import com.example.domain.NpcDialogueCatalog
import com.example.domain.PhotoFilter
import com.example.domain.SubCellAction
import com.example.domain.UiToast
import com.example.domain.WaypointIds
import com.example.domain.ZoneIds
import com.example.domain.formatNumberLocalized

@StringRes
fun itemNameRes(itemId: String): Int = when (itemId) {
    ItemIds.TOOL_HAND -> R.string.item_tool_hand
    ItemIds.TOOL_HOE -> R.string.item_tool_hoe
    ItemIds.TOOL_WATERING_CAN -> R.string.item_tool_watering_can
    ItemIds.TOOL_STEEL_HOE -> R.string.item_tool_steel_hoe
    ItemIds.TOOL_LARGE_WATERING_CAN -> R.string.item_tool_large_watering_can
    ItemIds.TOOL_SICKLE -> R.string.item_tool_sickle
    ItemIds.TOOL_FISHING_ROD -> R.string.item_tool_fishing_rod
    ItemIds.SEED_RICE -> R.string.item_seed_rice
    ItemIds.SEED_POTATO -> R.string.item_seed_potato
    ItemIds.SEED_TOMATO -> R.string.item_seed_tomato
    ItemIds.CROP_RICE -> R.string.item_crop_rice
    ItemIds.CROP_POTATO -> R.string.item_crop_potato
    ItemIds.CROP_TOMATO -> R.string.item_crop_tomato
    ItemIds.FERTILIZER_COMPOST -> R.string.item_fertilizer_compost
    ItemIds.FEED_POULTRY -> R.string.item_feed_poultry
    ItemIds.FEED_COW -> R.string.item_feed_cow
    ItemIds.FEED_FISH -> R.string.item_feed_fish
    ItemIds.EGG_CHICKEN -> R.string.item_egg_chicken
    ItemIds.EGG_DUCK -> R.string.item_egg_duck
    ItemIds.MILK_FRESH -> R.string.item_milk_fresh
    ItemIds.FISH_POND -> R.string.item_fish_pond
    ItemIds.FOOD_KHICHURI -> R.string.item_food_khichuri
    ItemIds.FOOD_EGG_CURRY_RICE -> R.string.item_food_egg_curry_rice
    ItemIds.FOOD_MACHH_BHAT -> R.string.item_food_machh_bhat
    ItemIds.FOOD_PAYESH -> R.string.item_food_payesh
    ItemIds.FOOD_BHORTA_PLATTER -> R.string.item_food_bhorta_platter
    ItemIds.MAT_BAMBOO -> R.string.item_mat_bamboo
    ItemIds.MAT_BRICK -> R.string.item_mat_brick
    ItemIds.MAT_TIN -> R.string.item_mat_tin
    ItemIds.SERVICE_TEA_CUP -> R.string.item_service_tea_cup
    ItemIds.SERVICE_FUEL_REFILL -> R.string.item_service_fuel_refill
    ItemIds.SERVICE_CHICKEN -> R.string.item_service_chicken
    ItemIds.SERVICE_DUCK -> R.string.item_service_duck
    ItemIds.SERVICE_COW -> R.string.item_service_cow
    ItemIds.SERVICE_FISH_FINGERLINGS -> R.string.item_service_fish_fingerlings
    ItemIds.UPGRADE_CHICKEN_SHELTER -> R.string.item_upgrade_chicken_shelter
    ItemIds.UPGRADE_COW_SHED -> R.string.item_upgrade_cow_shed
    ItemIds.UPGRADE_MAIN_HOUSE -> R.string.item_upgrade_main_house
    ItemIds.UPGRADE_BIKE_SHED -> R.string.item_upgrade_bike_shed
    MissionIds.FIRST_HARVEST -> R.string.mission_first_harvest_title
    MissionIds.BAZAR_TRADER -> R.string.mission_bazar_trader_title
    MissionIds.STOCK_POND -> R.string.mission_stock_pond_title
    MissionIds.CATCH_FISH -> R.string.mission_catch_fish_title
    MissionIds.BUILD_COOP -> R.string.mission_build_coop_title
    MissionIds.FIRST_FLOCK -> R.string.mission_first_flock_title
    MissionIds.MORNING_EGGS -> R.string.mission_morning_eggs_title
    MissionIds.BUILD_COW_SHED -> R.string.mission_build_cow_shed_title
    MissionIds.VILLAGE_DAIRY -> R.string.mission_village_dairy_title
    MissionIds.UPGRADE_HOUSE -> R.string.mission_upgrade_house_title
    MissionIds.COOK_FIRST_MEAL -> R.string.mission_cook_first_meal_title
    MissionIds.SHARE_A_GIFT -> R.string.mission_share_a_gift_title
    MissionIds.WARM_NEIGHBOR -> R.string.mission_warm_neighbor_title
    MissionIds.ROD_ANGLER -> R.string.mission_rod_angler_title
    MissionIds.HAAT_DAY_TRADER -> R.string.mission_haat_day_trader_title
    else -> R.string.item_unknown
}

@StringRes
fun itemHintRes(itemId: String): Int? = when (itemId) {
    ItemIds.TOOL_HAND -> R.string.hint_tool_hand
    ItemIds.TOOL_HOE -> R.string.hint_tool_hoe
    ItemIds.TOOL_WATERING_CAN -> R.string.hint_tool_watering_can
    ItemIds.TOOL_STEEL_HOE -> R.string.hint_tool_steel_hoe
    ItemIds.TOOL_LARGE_WATERING_CAN -> R.string.hint_tool_large_watering_can
    ItemIds.TOOL_SICKLE -> R.string.hint_tool_sickle
    ItemIds.TOOL_FISHING_ROD -> R.string.hint_tool_fishing_rod
    ItemIds.SEED_RICE -> R.string.hint_seed_rice
    ItemIds.SEED_POTATO -> R.string.hint_seed_potato
    ItemIds.SEED_TOMATO -> R.string.hint_seed_tomato
    ItemIds.CROP_RICE, ItemIds.CROP_POTATO, ItemIds.CROP_TOMATO -> R.string.hint_crop_harvested
    ItemIds.FERTILIZER_COMPOST -> R.string.hint_fertilizer_compost
    ItemIds.FEED_POULTRY -> R.string.hint_feed_poultry
    ItemIds.FEED_COW -> R.string.hint_feed_cow
    ItemIds.FEED_FISH -> R.string.hint_feed_fish
    ItemIds.EGG_CHICKEN, ItemIds.EGG_DUCK -> R.string.hint_produce_egg
    ItemIds.MILK_FRESH -> R.string.hint_produce_milk
    ItemIds.FISH_POND -> R.string.hint_produce_fish
    ItemIds.FOOD_KHICHURI,
    ItemIds.FOOD_EGG_CURRY_RICE,
    ItemIds.FOOD_MACHH_BHAT,
    ItemIds.FOOD_PAYESH,
    ItemIds.FOOD_BHORTA_PLATTER -> R.string.hint_food_meal
    ItemIds.MAT_BAMBOO, ItemIds.MAT_BRICK, ItemIds.MAT_TIN -> R.string.hint_building_material
    else -> null
}

fun itemIcon(itemId: String, category: ItemCategory): ImageVector = when (itemId) {
    ItemIds.TOOL_HOE, ItemIds.TOOL_STEEL_HOE -> Icons.Default.Agriculture
    ItemIds.TOOL_WATERING_CAN, ItemIds.TOOL_LARGE_WATERING_CAN -> Icons.Default.WaterDrop
    ItemIds.TOOL_SICKLE -> Icons.Default.ContentCut
    ItemIds.TOOL_FISHING_ROD -> Icons.Default.Phishing
    ItemIds.SEED_RICE, ItemIds.CROP_RICE -> Icons.Default.Grass
    ItemIds.SEED_POTATO, ItemIds.CROP_POTATO -> Icons.Default.Spa
    ItemIds.SEED_TOMATO, ItemIds.CROP_TOMATO -> Icons.Default.LocalFlorist
    ItemIds.FERTILIZER_COMPOST -> Icons.Default.Eco
    ItemIds.FEED_FISH, ItemIds.SERVICE_FISH_FINGERLINGS -> Icons.Default.SetMeal
    ItemIds.SERVICE_CHICKEN, ItemIds.SERVICE_DUCK, ItemIds.SERVICE_COW -> Icons.Default.Pets
    ItemIds.UPGRADE_MAIN_HOUSE -> Icons.Default.Home
    ItemIds.UPGRADE_CHICKEN_SHELTER, ItemIds.UPGRADE_COW_SHED, ItemIds.UPGRADE_BIKE_SHED -> Icons.Default.Roofing
    ItemIds.MAT_BAMBOO -> Icons.Default.Park
    ItemIds.MAT_BRICK -> Icons.Default.GridView
    ItemIds.MAT_TIN -> Icons.Default.Roofing
    ItemIds.SERVICE_TEA_CUP -> Icons.Default.LocalCafe
    ItemIds.SERVICE_FUEL_REFILL -> Icons.Default.LocalGasStation
    else -> when (category) {
        ItemCategory.TOOL -> Icons.Default.Construction
        ItemCategory.SEED -> Icons.Default.Spa
        ItemCategory.CROP -> Icons.Default.Grass
        ItemCategory.FERTILIZER -> Icons.Default.Eco
        ItemCategory.ANIMAL_FEED -> Icons.Default.Pets
        ItemCategory.BUILDING_MATERIAL -> Icons.Default.Construction
        ItemCategory.FISH -> Icons.Default.SetMeal
        ItemCategory.EGG -> Icons.Default.Egg
        ItemCategory.MILK -> Icons.Default.LocalDrink
        ItemCategory.FOOD -> Icons.Default.Restaurant
        ItemCategory.COLLECTIBLE -> Icons.Default.Inventory2
    }
}

@StringRes
fun animalNameRes(type: AnimalType): Int = when (type) {
    AnimalType.CHICKEN -> R.string.animal_chicken
    AnimalType.DUCK -> R.string.animal_duck
    AnimalType.COW -> R.string.animal_cow
    AnimalType.POND_FISH_BATCH -> R.string.animal_pond_fish
}

fun animalIcon(type: AnimalType): ImageVector = when (type) {
    AnimalType.CHICKEN -> Icons.Default.Egg
    AnimalType.DUCK -> Icons.Default.Pets
    AnimalType.COW -> Icons.Default.LocalDrink
    AnimalType.POND_FISH_BATCH -> Icons.Default.SetMeal
}

@StringRes
fun buildingNameRes(buildingId: String): Int = when (buildingId) {
    BuildingIds.MAIN_HOUSE -> R.string.building_main_house
    BuildingIds.CHICKEN_SHELTER -> R.string.building_chicken_shelter
    BuildingIds.COW_SHED -> R.string.building_cow_shed
    BuildingIds.BIKE_SHED -> R.string.building_bike_shed
    else -> R.string.item_unknown
}

@StringRes
fun buildingTierTitleRes(buildingId: String, level: Int): Int = when (buildingId) {
    BuildingIds.MAIN_HOUSE -> when (level) {
        1 -> R.string.tier_house_l1
        2 -> R.string.tier_house_l2
        3 -> R.string.tier_house_l3
        else -> R.string.tier_house_l4
    }
    BuildingIds.CHICKEN_SHELTER -> when (level) {
        0 -> R.string.tier_coop_l0
        1 -> R.string.tier_coop_l1
        else -> R.string.tier_coop_l2
    }
    BuildingIds.COW_SHED -> when (level) {
        0 -> R.string.tier_cowshed_l0
        1 -> R.string.tier_cowshed_l1
        else -> R.string.tier_cowshed_l2
    }
    BuildingIds.BIKE_SHED -> when (level) {
        0 -> R.string.tier_bike_shed_l0
        else -> R.string.tier_bike_shed_l1
    }
    else -> R.string.item_unknown
}

@StringRes
fun missionTitleRes(missionId: String): Int = when (missionId) {
    MissionIds.FIRST_HARVEST -> R.string.mission_first_harvest_title
    MissionIds.BAZAR_TRADER -> R.string.mission_bazar_trader_title
    MissionIds.STOCK_POND -> R.string.mission_stock_pond_title
    MissionIds.CATCH_FISH -> R.string.mission_catch_fish_title
    MissionIds.BUILD_COOP -> R.string.mission_build_coop_title
    MissionIds.FIRST_FLOCK -> R.string.mission_first_flock_title
    MissionIds.MORNING_EGGS -> R.string.mission_morning_eggs_title
    MissionIds.BUILD_COW_SHED -> R.string.mission_build_cow_shed_title
    MissionIds.VILLAGE_DAIRY -> R.string.mission_village_dairy_title
    MissionIds.UPGRADE_HOUSE -> R.string.mission_upgrade_house_title
    MissionIds.COOK_FIRST_MEAL -> R.string.mission_cook_first_meal_title
    MissionIds.SHARE_A_GIFT -> R.string.mission_share_a_gift_title
    MissionIds.WARM_NEIGHBOR -> R.string.mission_warm_neighbor_title
    MissionIds.ROD_ANGLER -> R.string.mission_rod_angler_title
    MissionIds.HAAT_DAY_TRADER -> R.string.mission_haat_day_trader_title
    else -> R.string.item_unknown
}

@StringRes
fun missionDescRes(missionId: String): Int = when (missionId) {
    MissionIds.FIRST_HARVEST -> R.string.mission_first_harvest_desc
    MissionIds.BAZAR_TRADER -> R.string.mission_bazar_trader_desc
    MissionIds.STOCK_POND -> R.string.mission_stock_pond_desc
    MissionIds.CATCH_FISH -> R.string.mission_catch_fish_desc
    MissionIds.BUILD_COOP -> R.string.mission_build_coop_desc
    MissionIds.FIRST_FLOCK -> R.string.mission_first_flock_desc
    MissionIds.MORNING_EGGS -> R.string.mission_morning_eggs_desc
    MissionIds.BUILD_COW_SHED -> R.string.mission_build_cow_shed_desc
    MissionIds.VILLAGE_DAIRY -> R.string.mission_village_dairy_desc
    MissionIds.UPGRADE_HOUSE -> R.string.mission_upgrade_house_desc
    MissionIds.COOK_FIRST_MEAL -> R.string.mission_cook_first_meal_desc
    MissionIds.SHARE_A_GIFT -> R.string.mission_share_a_gift_desc
    MissionIds.WARM_NEIGHBOR -> R.string.mission_warm_neighbor_desc
    MissionIds.ROD_ANGLER -> R.string.mission_rod_angler_desc
    MissionIds.HAAT_DAY_TRADER -> R.string.mission_haat_day_trader_desc
    else -> R.string.item_unknown
}

@StringRes
fun cropNameRes(cropType: CropType): Int = when (cropType) {
    CropType.RICE -> R.string.crop_rice
    CropType.POTATO -> R.string.crop_potato
    CropType.TOMATO -> R.string.crop_tomato
}

fun cropIcon(cropType: CropType): ImageVector = when (cropType) {
    CropType.RICE -> Icons.Default.Grass
    CropType.POTATO -> Icons.Default.Spa
    CropType.TOMATO -> Icons.Default.LocalFlorist
}

@StringRes
fun categoryLabelRes(category: ItemCategory): Int = when (category) {
    ItemCategory.SEED -> R.string.cat_seed
    ItemCategory.CROP -> R.string.cat_crop
    ItemCategory.FERTILIZER -> R.string.cat_fertilizer
    ItemCategory.TOOL -> R.string.cat_tool
    ItemCategory.ANIMAL_FEED -> R.string.cat_animal_feed
    ItemCategory.BUILDING_MATERIAL -> R.string.cat_building_material
    ItemCategory.FISH -> R.string.cat_fish
    ItemCategory.EGG -> R.string.cat_egg
    ItemCategory.MILK -> R.string.cat_milk
    ItemCategory.FOOD -> R.string.cat_food
    ItemCategory.COLLECTIBLE -> R.string.cat_collectible
}

@StringRes
fun seasonNameRes(season: BangladeshSeason): Int = when (season) {
    BangladeshSeason.GRISHMO -> R.string.season_grishmo
    BangladeshSeason.BORSHA -> R.string.season_borsha
    BangladeshSeason.SHOROT -> R.string.season_shorot
    BangladeshSeason.HEMONTO -> R.string.season_hemonto
    BangladeshSeason.SHEET -> R.string.season_sheet
    BangladeshSeason.BOSHONTO -> R.string.season_boshonto
}

@StringRes
fun friendshipTierRes(tier: FriendshipTier): Int = when (tier) {
    FriendshipTier.ACQUAINTANCE -> R.string.friendship_acquaintance
    FriendshipTier.NEIGHBOR -> R.string.friendship_neighbor
    FriendshipTier.FRIEND -> R.string.friendship_friend
    FriendshipTier.CLOSE_FRIEND -> R.string.friendship_close_friend
    FriendshipTier.DEAR_COMPANION -> R.string.friendship_dear_companion
}

@StringRes
fun photoFilterRes(filter: PhotoFilter): Int = when (filter) {
    PhotoFilter.NATURAL -> R.string.photo_filter_natural
    PhotoFilter.GOLDEN -> R.string.photo_filter_golden
    PhotoFilter.MONSOON -> R.string.photo_filter_monsoon
}

@Composable
fun formatToastMessage(toast: UiToast, isBengali: Boolean): String = when (toast) {
    UiToast.Saved -> stringResource(R.string.toast_saved)
    UiToast.RestedMorning -> stringResource(R.string.toast_rested)
    UiToast.NewGameStarted -> stringResource(R.string.toast_new_game)
    UiToast.WeatherChanged -> stringResource(R.string.toast_weather_changed)
    UiToast.PlotTilled -> stringResource(R.string.toast_plot_tilled)
    is UiToast.PlotPlanted -> stringResource(
        R.string.toast_plot_planted,
        stringResource(cropNameRes(toast.cropType)),
    )
    UiToast.PlotWatered -> stringResource(R.string.toast_plot_watered)
    UiToast.PlotFertilized -> stringResource(R.string.toast_plot_fertilized)
    is UiToast.PlotHarvested -> stringResource(
        R.string.toast_plot_harvested,
        formatNumberLocalized(toast.quantity, isBengali),
        stringResource(cropNameRes(toast.cropType)),
    )
    is UiToast.BulkPlotDone -> {
        val res = when (toast.action) {
            SubCellAction.TILL -> R.string.toast_bulk_tilled
            SubCellAction.RIDGE -> R.string.toast_bulk_ridged
            SubCellAction.WATER -> R.string.toast_bulk_watered
            SubCellAction.FERTILIZE -> R.string.toast_bulk_fertilized
            SubCellAction.PLANT,
            SubCellAction.HARVEST -> R.string.toast_bulk_tilled
        }
        stringResource(res, formatNumberLocalized(toast.completedCount, isBengali))
    }
    is UiToast.BulkPlotPlanted -> stringResource(
        R.string.toast_bulk_planted,
        stringResource(cropNameRes(toast.cropType)),
        formatNumberLocalized(toast.completedCount, isBengali),
    )
    is UiToast.BulkPlotPartial -> {
        val res = when (toast.stopReason) {
            BulkStopReason.MISSING_SEED -> R.string.toast_bulk_partial_seed
            BulkStopReason.MISSING_FERTILIZER -> R.string.toast_bulk_partial_fert
            BulkStopReason.LOW_ENERGY,
            BulkStopReason.NONE -> R.string.toast_bulk_partial_energy
        }
        stringResource(res, formatNumberLocalized(toast.completedCount, isBengali))
    }
    is UiToast.BulkPlotHarvested -> {
        val qtyStr = formatNumberLocalized(toast.quantity, isBengali)
        val cropStr = stringResource(cropNameRes(toast.cropType))
        val doneStr = formatNumberLocalized(toast.completedCount, isBengali)
        when {
            toast.stopReason == BulkStopReason.LOW_ENERGY ->
                stringResource(R.string.toast_bulk_harvest_partial_energy, qtyStr, cropStr, doneStr)
            toast.ridgeBonus ->
                stringResource(R.string.toast_bulk_harvested_bonus, qtyStr, cropStr, doneStr)
            else ->
                stringResource(R.string.toast_bulk_harvested, qtyStr, cropStr, doneStr)
        }
    }
    UiToast.PlotCleared -> stringResource(R.string.toast_plot_cleared)
    UiToast.RainWateredPlots -> stringResource(R.string.toast_rain_watered)
    is UiToast.CropsReady -> stringResource(
        R.string.toast_crops_ready,
        formatNumberLocalized(toast.count, isBengali),
    )
    is UiToast.LowEnergy -> stringResource(
        R.string.toast_low_energy,
        formatNumberLocalized(toast.required, isBengali),
    )
    is UiToast.MissingItem -> stringResource(
        R.string.toast_missing_item,
        stringResource(itemNameRes(toast.itemId)),
    )
    is UiToast.Bought -> stringResource(
        R.string.toast_bought,
        formatNumberLocalized(toast.quantity, isBengali),
        stringResource(itemNameRes(toast.itemId)),
        formatNumberLocalized(toast.totalTaka, isBengali),
    )
    is UiToast.Sold -> stringResource(
        R.string.toast_sold,
        formatNumberLocalized(toast.quantity, isBengali),
        stringResource(itemNameRes(toast.itemId)),
        formatNumberLocalized(toast.totalTaka, isBengali),
    )
    is UiToast.InsufficientFunds -> stringResource(
        R.string.toast_insufficient_funds,
        formatNumberLocalized(toast.required, isBengali),
    )
    UiToast.AlreadyOwned -> stringResource(R.string.toast_already_owned)
    UiToast.NotSellable -> stringResource(R.string.toast_not_sellable)
    UiToast.TeaPurchased -> stringResource(R.string.toast_tea_purchased)
    UiToast.EnergyFull -> stringResource(R.string.toast_energy_full)
    is UiToast.FishStocked -> stringResource(
        R.string.toast_fish_stocked,
        formatNumberLocalized(toast.count, isBengali),
    )
    UiToast.FishFed -> stringResource(R.string.toast_fish_fed)
    is UiToast.FishCaught -> stringResource(
        R.string.toast_fish_caught,
        formatNumberLocalized(toast.count, isBengali),
    )
    is UiToast.BuildingConstructed -> stringResource(
        R.string.toast_building_constructed,
        stringResource(buildingNameRes(toast.buildingId)),
    )
    is UiToast.BuildingUpgraded -> stringResource(
        R.string.toast_building_upgraded,
        stringResource(buildingNameRes(toast.buildingId)),
        formatNumberLocalized(toast.level, isBengali),
    )
    is UiToast.AnimalBought -> stringResource(
        R.string.toast_animal_bought,
        stringResource(animalNameRes(toast.animalType)),
    )
    is UiToast.AnimalsFed -> stringResource(
        R.string.toast_animals_fed,
        formatNumberLocalized(toast.count, isBengali),
    )
    is UiToast.EggsCollected -> stringResource(
        R.string.toast_eggs_collected,
        formatNumberLocalized(toast.count, isBengali),
    )
    is UiToast.MilkCollected -> stringResource(
        R.string.toast_milk_collected,
        formatNumberLocalized(toast.count, isBengali),
    )
    UiToast.AlreadyWellFed -> stringResource(R.string.toast_already_well_fed)
    UiToast.ShelterFull -> stringResource(R.string.toast_shelter_full)
    UiToast.NothingReady -> stringResource(R.string.toast_nothing_ready)
    UiToast.MissingMaterials -> stringResource(R.string.toast_missing_materials)
    is UiToast.MissionCompleted -> stringResource(
        R.string.toast_mission_completed,
        stringResource(missionTitleRes(toast.missionId)),
    )
    is UiToast.MissionClaimed -> stringResource(
        R.string.toast_mission_claimed,
        formatNumberLocalized(toast.rewardTaka, isBengali),
    )
    is UiToast.LivestockReady -> stringResource(
        R.string.toast_livestock_ready,
        formatNumberLocalized(toast.count, isBengali),
    )
    is UiToast.CookedMeal -> stringResource(
        R.string.toast_cooked_meal,
        stringResource(itemNameRes(toast.itemId)),
    )
    is UiToast.AteMeal -> stringResource(
        R.string.toast_ate_meal,
        stringResource(itemNameRes(toast.itemId)),
        formatNumberLocalized(toast.energyRestored, isBengali),
    )
    is UiToast.GiftGiven -> stringResource(
        if (toast.isFavorite) R.string.toast_gift_given_favorite else R.string.toast_gift_given,
        stringResource(NpcDialogueCatalog.nameRes(toast.npcId)),
        formatNumberLocalized(toast.pointsGained, isBengali),
    )
    UiToast.AlreadyGiftedToday -> stringResource(R.string.toast_already_gifted_today)
    is UiToast.RodFishCaught -> stringResource(
        if (toast.isBonus) R.string.toast_rod_fish_bonus else R.string.toast_rod_fish_caught,
        formatNumberLocalized(toast.count, isBengali),
    )
    UiToast.FishEscaped -> stringResource(R.string.toast_fish_escaped)
    UiToast.PhotoSaved -> stringResource(R.string.toast_photo_saved)
    UiToast.PhotoSaveFailed -> stringResource(R.string.toast_photo_save_failed)
    UiToast.PhotoSaveCancelled -> stringResource(R.string.toast_photo_save_cancelled)
    UiToast.BoardedBoat -> stringResource(R.string.toast_boarded_boat)
    UiToast.SteppedAshore -> stringResource(R.string.toast_stepped_ashore)
    is UiToast.CustomCharacterLoaded -> stringResource(
        R.string.toast_custom_char_loaded,
        stringResource(CharacterSlotCatalog.byId(toast.slotId)?.labelRes ?: R.string.slot_player_name),
    )
    is UiToast.CustomCharacterReset -> stringResource(
        R.string.toast_custom_char_reset,
        stringResource(CharacterSlotCatalog.byId(toast.slotId)?.labelRes ?: R.string.slot_player_name),
    )
    is UiToast.CustomCharacterError -> stringResource(
        when (toast.reason) {
            GlbErrorReason.EMPTY_OR_UNREADABLE -> R.string.glb_err_empty
            GlbErrorReason.TOO_LARGE -> R.string.glb_err_too_large
            GlbErrorReason.INVALID_HEADER -> R.string.glb_err_invalid_header
            GlbErrorReason.UNSUPPORTED_VERSION -> R.string.glb_err_unsupported_version
            GlbErrorReason.TRUNCATED_OR_CORRUPT -> R.string.glb_err_corrupt
        },
    )
    is UiToast.CustomCharacterRenderFallback -> stringResource(
        R.string.toast_custom_char_fallback,
        stringResource(CharacterSlotCatalog.byId(toast.slotId)?.labelRes ?: R.string.slot_player_name),
    )
    UiToast.CrashReportCopied -> stringResource(R.string.toast_crash_report_copied)
    UiToast.CrashReportCleared -> stringResource(R.string.toast_crash_report_cleared)
    UiToast.SafeModeExited -> stringResource(R.string.toast_safe_mode_exited)
    UiToast.PlotRidged -> stringResource(R.string.toast_plot_ridged)
    UiToast.PotatoRidgeBonus -> stringResource(R.string.toast_potato_ridge_bonus)
    UiToast.NeedWaterToFish -> stringResource(R.string.toast_need_water_to_fish)
    UiToast.LineSnapped -> stringResource(R.string.toast_line_snapped)
    UiToast.BiteMissed -> stringResource(R.string.toast_bite_missed)
    UiToast.MountedBike -> stringResource(R.string.toast_mounted_bike)
    UiToast.DismountedBike -> stringResource(R.string.toast_dismounted_bike)
    UiToast.SlowDownToDismount -> stringResource(R.string.toast_slow_down_dismount)
    UiToast.BikeHeadlightOn -> stringResource(R.string.toast_bike_headlight_on)
    UiToast.BikeHeadlightOff -> stringResource(R.string.toast_bike_headlight_off)
    is UiToast.WaypointSet -> stringResource(
        R.string.toast_waypoint_set,
        stringResource(waypointNameRes(toast.waypointId)),
    )
    UiToast.WaypointCleared -> stringResource(R.string.toast_waypoint_cleared)
    is UiToast.WaypointArrived -> stringResource(
        R.string.toast_waypoint_arrived,
        stringResource(waypointNameRes(toast.waypointId)),
    )
    UiToast.BikeRecalledNearby -> stringResource(R.string.toast_bike_recalled_nearby)
    UiToast.BikeRecalledCourtyard -> stringResource(R.string.toast_bike_recalled_courtyard)
    UiToast.BikeAlreadyNearby -> stringResource(R.string.toast_bike_already_nearby)
    UiToast.BikeCallOnBoat -> stringResource(R.string.toast_bike_call_on_boat)
    UiToast.BikeCallAlreadyRiding -> stringResource(R.string.toast_bike_call_already_riding)
    is UiToast.BikeColorChanged -> stringResource(
        R.string.toast_bike_color_changed,
        stringResource(bikeColorNameRes(toast.colorId)),
    )
    is UiToast.BikeRefueled -> stringResource(
        R.string.toast_bike_refueled,
        formatNumberLocalized(toast.costTaka, isBengali),
    )
    UiToast.BikeTankFull -> stringResource(R.string.toast_bike_tank_full)
    UiToast.BikeLowFuelReserve -> stringResource(R.string.toast_bike_low_fuel_reserve)
    is UiToast.WellRefreshed -> stringResource(
        R.string.toast_well_refreshed,
        formatNumberLocalized(toast.energyRestored, isBengali),
    )
    UiToast.WellAlreadyRefreshedToday -> stringResource(R.string.toast_well_already_today)
    is UiToast.MosqueRested -> stringResource(
        R.string.toast_mosque_rested,
        formatNumberLocalized(toast.energyRestored, isBengali),
    )
    UiToast.MosqueAlreadyRestedToday -> stringResource(R.string.toast_mosque_already_today)
    UiToast.SatOnBench -> stringResource(R.string.toast_sat_on_bench)
    UiToast.StoodFromBench -> stringResource(R.string.toast_stood_from_bench)
    is UiToast.PetAdopted -> stringResource(
        R.string.toast_pet_adopted,
        stringResource(if (toast.petType == com.example.domain.PetCatalog.PET_CAT_ID) R.string.pet_name_cat else R.string.pet_name_dog),
    )
    is UiToast.PetFed -> stringResource(
        R.string.toast_pet_fed,
        formatNumberLocalized(toast.energyRestored, isBengali),
    )
    is UiToast.PetPetted -> stringResource(
        R.string.toast_pet_petted,
        formatNumberLocalized(toast.energyRestored, isBengali),
    )
    UiToast.PetAlreadyFedToday -> stringResource(R.string.toast_pet_already_fed_today)
    UiToast.PetAlreadyPettedToday -> stringResource(R.string.toast_pet_already_petted_today)
    is UiToast.BuildingExpanded -> stringResource(
        R.string.toast_building_expanded,
        stringResource(buildingNameRes(toast.buildingId)),
        formatNumberLocalized(toast.expansionLevel, isBengali),
    )
    is UiToast.BuildingPrestiged -> stringResource(
        R.string.toast_building_prestiged,
        stringResource(buildingNameRes(toast.buildingId)),
        formatNumberLocalized(toast.stars, isBengali),
        InfiniteProgressionEngine.compactAmountLabel(toast.bonusTaka, isBengali),
    )
    is UiToast.EndlessQuestClaimed -> stringResource(
        R.string.toast_endless_quest_claimed,
        InfiniteProgressionEngine.compactAmountLabel(toast.rewardTaka, isBengali),
    )
    is UiToast.AchievementClaimed -> stringResource(
        R.string.toast_achievement_claimed,
        formatNumberLocalized(toast.tier, isBengali),
        InfiniteProgressionEngine.compactAmountLabel(toast.rewardTaka, isBengali),
    )
    is UiToast.StreakClaimed -> stringResource(
        R.string.toast_streak_claimed,
        formatNumberLocalized(toast.streakDays, isBengali),
        InfiniteProgressionEngine.compactAmountLabel(toast.rewardTaka, isBengali),
    )
    UiToast.StreakAlreadyClaimed -> stringResource(R.string.toast_streak_already_claimed)
    is UiToast.ZoneUnlocked -> stringResource(
        R.string.toast_zone_unlocked,
        stringResource(zoneTitleRes(toast.zoneId)),
    )
    is UiToast.ZoneRequiresHouseLevel -> stringResource(
        R.string.toast_zone_requires_house,
        stringResource(zoneTitleRes(toast.zoneId)),
        formatNumberLocalized(toast.requiredLevel, isBengali),
    )
    UiToast.ZoneAlreadyUnlocked -> stringResource(R.string.toast_zone_already_unlocked)
    UiToast.ClinicRestored -> stringResource(R.string.toast_clinic_restored)
    is UiToast.ExpansionFeedback -> stringResource(expansionFeedbackRes(toast.key))
    UiToast.InvalidAction -> stringResource(R.string.toast_invalid_action)
}

@StringRes
private fun expansionFeedbackRes(key: String): Int = when (key) {
    "exp_toast_milestone_claimed" -> R.string.exp_toast_milestone_claimed
    "exp_toast_orchard_planted" -> R.string.exp_toast_orchard_planted
    "exp_toast_orchard_harvested" -> R.string.exp_toast_orchard_harvested
    "exp_toast_factory_started" -> R.string.exp_toast_factory_started
    "exp_toast_stored_cold" -> R.string.exp_toast_stored_cold
    "exp_toast_factory_sold" -> R.string.exp_toast_factory_sold
    "exp_toast_storage_sold" -> R.string.exp_toast_storage_sold
    "exp_toast_worker_hired" -> R.string.exp_toast_worker_hired
    "exp_toast_worker_released" -> R.string.exp_toast_worker_released
    "exp_toast_worker_task_updated" -> R.string.exp_toast_worker_task_updated
    "exp_toast_worker_paused" -> R.string.exp_toast_worker_paused
    "exp_toast_worker_resumed" -> R.string.exp_toast_worker_resumed
    "exp_toast_vehicle_bought" -> R.string.exp_toast_vehicle_bought
    "exp_toast_vehicle_upgraded" -> R.string.exp_toast_vehicle_upgraded
    "exp_toast_vehicle_recalled" -> R.string.exp_toast_vehicle_recalled
    "exp_toast_hatchery_stocked" -> R.string.exp_toast_hatchery_stocked
    "exp_toast_hatchery_sold" -> R.string.exp_toast_hatchery_sold
    "exp_toast_sector_unlocked" -> R.string.exp_toast_sector_unlocked
    "exp_toast_furn_placed" -> R.string.exp_toast_furn_placed
    "exp_toast_room_reset" -> R.string.exp_toast_room_reset
    "exp_toast_bank_deposited" -> R.string.exp_toast_bank_deposited
    "exp_toast_bank_withdrawn" -> R.string.exp_toast_bank_withdrawn
    "exp_toast_loan_taken" -> R.string.exp_toast_loan_taken
    "exp_toast_loan_repaid" -> R.string.exp_toast_loan_repaid
    "exp_toast_worker_shift_done" -> R.string.exp_toast_worker_shift_done
    "exp_toast_supply_bought" -> R.string.exp_toast_supply_bought
    "exp_toast_order_fulfilled" -> R.string.exp_toast_order_fulfilled
    "exp_toast_sprinkler_upgraded" -> R.string.exp_toast_sprinkler_upgraded
    "exp_toast_solar_upgraded" -> R.string.exp_toast_solar_upgraded
    "exp_toast_mela_reward" -> R.string.exp_toast_mela_reward
    "exp_toast_boat_catch" -> R.string.exp_toast_boat_catch
    "exp_err_order_done" -> R.string.exp_err_order_done
    "exp_err_already_max" -> R.string.exp_err_already_max
    "exp_err_mela_limit" -> R.string.exp_err_mela_limit
    "exp_err_boat_limit" -> R.string.exp_err_boat_limit
    "exp_toast_daily_claimed" -> R.string.exp_toast_daily_claimed
    "exp_toast_daily_milestone" -> R.string.exp_toast_daily_milestone
    "exp_toast_daily_shield_saved" -> R.string.exp_toast_daily_shield_saved
    "exp_err_daily_claimed" -> R.string.exp_err_daily_claimed
    "exp_err_daily_clock" -> R.string.exp_err_daily_clock
    "exp_toast_pass_claimed" -> R.string.exp_toast_pass_claimed
    "exp_err_pass_claimed" -> R.string.exp_err_pass_claimed
    "exp_err_pass_prev_locked" -> R.string.exp_err_pass_prev_locked
    "exp_err_pass_points_low" -> R.string.exp_err_pass_points_low
    "exp_err_prereq_worker_locked" -> R.string.exp_err_prereq_worker_locked
    "exp_err_level_locked" -> R.string.exp_err_level_locked
    "exp_err_sector_locked" -> R.string.exp_err_sector_locked
    "exp_err_missing_ingredients" -> R.string.exp_err_missing_ingredients
    "exp_err_already_claimed" -> R.string.exp_err_already_claimed
    "exp_err_already_unlocked" -> R.string.exp_err_already_unlocked
    "exp_err_insufficient_taka" -> R.string.exp_err_insufficient_taka
    "exp_err_insufficient_funds" -> R.string.exp_err_insufficient_funds
    "exp_err_not_ready" -> R.string.exp_err_not_ready
    "exp_err_furn_bounds" -> R.string.exp_err_furn_bounds
    "exp_err_furn_doorway" -> R.string.exp_err_furn_doorway
    "exp_err_furn_occupied" -> R.string.exp_err_furn_occupied
    "exp_err_loan_denied" -> R.string.exp_err_loan_denied
    "exp_err_no_loan" -> R.string.exp_err_no_loan
    else -> R.string.toast_invalid_action
}

@StringRes
fun zoneTitleRes(zoneId: String): Int = when (zoneId) {
    ZoneIds.CORE_VILLAGE -> R.string.zone_core_village
    ZoneIds.NORTH_SCHOOL_CLINIC -> R.string.zone_north_school_clinic
    ZoneIds.EAST_MEGA_HAAT -> R.string.zone_east_mega_haat
    ZoneIds.SW_AGRO_HUB -> R.string.zone_sw_agro_hub
    else -> R.string.zone_core_village
}

@StringRes
fun zoneDescRes(zoneId: String): Int = when (zoneId) {
    ZoneIds.NORTH_SCHOOL_CLINIC -> R.string.zone_north_school_clinic_desc
    ZoneIds.EAST_MEGA_HAAT -> R.string.zone_east_mega_haat_desc
    ZoneIds.SW_AGRO_HUB -> R.string.zone_sw_agro_hub_desc
    else -> R.string.zone_core_village
}

@StringRes
fun endlessQuestTitleRes(titleKey: String): Int = when (titleKey) {
    "quest_daily_harvest" -> R.string.quest_daily_harvest
    "quest_daily_eggs" -> R.string.quest_daily_eggs
    "quest_daily_milk" -> R.string.quest_daily_milk
    "quest_daily_fish" -> R.string.quest_daily_fish
    "quest_daily_feed" -> R.string.quest_daily_feed
    "quest_daily_sell" -> R.string.quest_daily_sell
    "quest_daily_cook" -> R.string.quest_daily_cook
    "quest_weekly_harvest" -> R.string.quest_weekly_harvest
    "quest_weekly_livestock" -> R.string.quest_weekly_livestock
    "quest_weekly_dairy" -> R.string.quest_weekly_dairy
    "quest_weekly_fish" -> R.string.quest_weekly_fish
    "quest_weekly_trade" -> R.string.quest_weekly_trade
    "quest_weekly_upgrade" -> R.string.quest_weekly_upgrade
    "quest_season_harvest" -> R.string.quest_season_harvest
    "quest_season_trade" -> R.string.quest_season_trade
    "quest_season_builder" -> R.string.quest_season_builder
    "quest_season_dairy" -> R.string.quest_season_dairy
    else -> R.string.quest_daily_harvest
}

@StringRes
fun achievementTitleRes(achievementId: String): Int = when (achievementId) {
    AchievementIds.FARM_HARVEST -> R.string.ach_farm_harvest_title
    AchievementIds.LIVESTOCK_PRODUCE -> R.string.ach_livestock_produce_title
    AchievementIds.FISHER_KING -> R.string.ach_fisher_king_title
    AchievementIds.MASTER_TRADER -> R.string.ach_master_trader_title
    AchievementIds.VILLAGE_BUILDER -> R.string.ach_village_builder_title
    AchievementIds.DAILY_DEVOTION -> R.string.ach_daily_devotion_title
    else -> R.string.ach_farm_harvest_title
}

@StringRes
fun achievementTierRes(tier: Int): Int = when (tier) {
    1 -> R.string.ach_tier_bronze
    2 -> R.string.ach_tier_silver
    3 -> R.string.ach_tier_gold
    4 -> R.string.ach_tier_diamond
    5 -> R.string.ach_tier_mythic
    else -> R.string.ach_tier_locked
}

@StringRes
fun waypointNameRes(waypointId: String): Int = when (waypointId) {
    WaypointIds.BIKE -> R.string.waypoint_bike
    WaypointIds.HOME -> R.string.waypoint_home
    WaypointIds.KITCHEN -> R.string.waypoint_kitchen
    WaypointIds.FARMLAND -> R.string.waypoint_farmland
    WaypointIds.POND -> R.string.waypoint_pond
    WaypointIds.CHICKEN_SHELTER -> R.string.waypoint_chicken_shelter
    WaypointIds.COW_SHED -> R.string.waypoint_cow_shed
    WaypointIds.TEA_STALL -> R.string.waypoint_tea_stall
    WaypointIds.MARKET -> R.string.waypoint_market
    WaypointIds.MOSQUE -> R.string.waypoint_mosque
    WaypointIds.SCHOOL -> R.string.waypoint_school
    WaypointIds.FUEL_PUMP -> R.string.waypoint_fuel_pump
    WaypointIds.MELA_GROUND -> R.string.waypoint_mela_ground
    WaypointIds.RIVER_VIEWPOINT -> R.string.waypoint_river_viewpoint
    WaypointIds.UNION_GANJ -> R.string.waypoint_union_ganj
    WaypointIds.RIVER_PORT_CHAR -> R.string.waypoint_river_port_char
    WaypointIds.DISTRICT_TOWN -> R.string.waypoint_district_town
    WaypointIds.RICE_MILL -> R.string.waypoint_rice_mill
    WaypointIds.ORCHARD_STORE -> R.string.waypoint_orchard_store
    WaypointIds.FISHERY_OFFICE -> R.string.waypoint_fishery_office
    else -> R.string.waypoint_home
}

@StringRes
fun bikeColorNameRes(colorId: String): Int = when (BikeColors.normalize(colorId)) {
    BikeColors.COBALT -> R.string.bike_color_cobalt
    BikeColors.OBSIDIAN -> R.string.bike_color_obsidian
    BikeColors.EMERALD -> R.string.bike_color_emerald
    else -> R.string.bike_color_crimson
}
