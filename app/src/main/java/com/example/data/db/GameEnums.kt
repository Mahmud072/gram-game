package com.example.data.db

enum class WeatherType {
    SUNNY,
    CLOUDY,
    RAINY,
}

enum class ItemCategory {
    SEED,
    CROP,
    FISH,
    EGG,
    MILK,
    FOOD,
    ANIMAL_FEED,
    FERTILIZER,
    TOOL,
    BUILDING_MATERIAL,
    COLLECTIBLE,
}

enum class CropType {
    RICE,
    POTATO,
    TOMATO,
}

enum class AnimalType {
    CHICKEN,
    DUCK,
    COW,
    POND_FISH_BATCH,
}

enum class ConstructionStatus {
    LOCKED,
    SITE,
    BUILT,
}

enum class TransactionType {
    BUY,
    SELL,
    UPGRADE,
    REWARD,
}

enum class MissionStatus {
    ACTIVE,
    COMPLETED,
    CLAIMED,
}

enum class GraphicsQuality {
    LOW,
    MEDIUM,
    HIGH,
}

enum class CameraMode {
    FIRST_PERSON,
    THIRD_PERSON,
}

enum class AppLanguage(val code: String) {
    BENGALI("bn"),
    ENGLISH("en");

    companion object {
        fun fromCode(code: String): AppLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: BENGALI
    }
}
