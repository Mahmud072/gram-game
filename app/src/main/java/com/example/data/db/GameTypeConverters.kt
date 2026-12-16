package com.example.data.db

import androidx.room.TypeConverter

class GameTypeConverters {
    @TypeConverter
    fun fromWeather(value: WeatherType): String = value.name

    @TypeConverter
    fun toWeather(value: String): WeatherType =
        runCatching { WeatherType.valueOf(value) }.getOrDefault(WeatherType.SUNNY)

    @TypeConverter
    fun fromItemCategory(value: ItemCategory): String = value.name

    @TypeConverter
    fun toItemCategory(value: String): ItemCategory =
        runCatching { ItemCategory.valueOf(value) }.getOrDefault(ItemCategory.COLLECTIBLE)

    @TypeConverter
    fun fromCropType(value: CropType?): String? = value?.name

    @TypeConverter
    fun toCropType(value: String?): CropType? =
        value?.let { runCatching { CropType.valueOf(it) }.getOrNull() }

    @TypeConverter
    fun fromAnimalType(value: AnimalType): String = value.name

    @TypeConverter
    fun toAnimalType(value: String): AnimalType =
        runCatching { AnimalType.valueOf(value) }.getOrDefault(AnimalType.CHICKEN)

    @TypeConverter
    fun fromConstructionStatus(value: ConstructionStatus): String = value.name

    @TypeConverter
    fun toConstructionStatus(value: String): ConstructionStatus =
        runCatching { ConstructionStatus.valueOf(value) }.getOrDefault(ConstructionStatus.SITE)

    @TypeConverter
    fun fromTransactionType(value: TransactionType): String = value.name

    @TypeConverter
    fun toTransactionType(value: String): TransactionType =
        runCatching { TransactionType.valueOf(value) }.getOrDefault(TransactionType.BUY)

    @TypeConverter
    fun fromMissionStatus(value: MissionStatus): String = value.name

    @TypeConverter
    fun toMissionStatus(value: String): MissionStatus =
        runCatching { MissionStatus.valueOf(value) }.getOrDefault(MissionStatus.ACTIVE)

    @TypeConverter
    fun fromGraphicsQuality(value: GraphicsQuality): String = value.name

    @TypeConverter
    fun toGraphicsQuality(value: String): GraphicsQuality =
        runCatching { GraphicsQuality.valueOf(value) }.getOrDefault(GraphicsQuality.MEDIUM)

    @TypeConverter
    fun fromCameraMode(value: CameraMode): String = value.name

    @TypeConverter
    fun toCameraMode(value: String): CameraMode =
        runCatching { CameraMode.valueOf(value) }.getOrDefault(CameraMode.THIRD_PERSON)
}
