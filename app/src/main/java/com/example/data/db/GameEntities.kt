package com.example.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "player")
data class PlayerEntity(
    @PrimaryKey val playerId: Int = SINGLETON_ID,
    val playerName: String = "Krishok",
    val posX: Float = -3.0f,
    val posY: Float = 0.0f,
    val posZ: Float = 17.5f,
    val yawDegrees: Float = 180.0f,
    val moneyTaka: Long = 1500L,
    val energyCondition: Int = 100,
    val selectedToolId: String = "tool_hand",
    val lastSavedEpochMs: Long = 0L,
    @ColumnInfo(defaultValue = "0")
    val wateringCanFreshCharges: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val lastWellRefreshDay: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val lastMosqueRestDay: Int = 0,
    @ColumnInfo(defaultValue = "")
    val activeWaypointId: String = "",
    @ColumnInfo(defaultValue = "")
    val petType: String = "",
    @ColumnInfo(defaultValue = "0")
    val petLastFedDay: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val petLastPetDay: Int = 0,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

@Entity(tableName = "world")
data class WorldEntity(
    @PrimaryKey val worldId: Int = SINGLETON_ID,
    val currentDay: Int = 1,
    val timeOfDayMinutes: Float = 450f, // 07:30 AM warm rural morning
    val weather: WeatherType = WeatherType.SUNNY,
    val weatherDurationLeftMinutes: Float = 240f,
    val progressionStage: Int = 1,
    val totalElapsedGameMinutes: Double = 450.0,
    val hasActiveSave: Boolean = false,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

@Entity(
    tableName = "inventory",
    indices = [Index(value = ["category"])],
)
data class InventoryEntity(
    @PrimaryKey val itemId: String,
    val itemNameKey: String,
    val quantity: Int,
    val category: ItemCategory,
    val unitSellPrice: Long,
)

@Entity(tableName = "crop_plots")
data class CropPlotEntity(
    @PrimaryKey val plotId: Int,
    val cropType: CropType? = null,
    val plantedAtGameMinute: Double = 0.0,
    val growthStage: Int = 0, // 0 = empty/seed, 1..2 = growing, 3 = mature
    val soilPrepared: Boolean = false,
    val isWatered: Boolean = false,
    val isFertilized: Boolean = false,
    val isReadyToHarvest: Boolean = false,
    val worldX: Float,
    val worldZ: Float,
    @ColumnInfo(defaultValue = "0.0")
    val growthProgressMinutes: Double = 0.0,
    @ColumnInfo(defaultValue = "0.0")
    val wateredUntilGameMinute: Double = 0.0,
    @ColumnInfo(defaultValue = "0.0")
    val lastEvaluatedGameMinute: Double = 0.0,
    @ColumnInfo(defaultValue = "0")
    val tilledMask: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val ridgedMask: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val plantedMask: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val wateredMask: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val fertilizedMask: Int = 0,
)

@Entity(
    tableName = "animals",
    indices = [Index(value = ["zoneId"])],
)
data class AnimalEntity(
    @PrimaryKey(autoGenerate = true) val animalId: Long = 0L,
    val animalType: AnimalType,
    val zoneId: String,
    val healthCondition: Int = 100,
    val feedStatus: Int = 100,
    val lastFedGameMinute: Double = 0.0,
    val lastProducedGameMinute: Double = 0.0,
    val productionReady: Boolean = false,
    val quantity: Int = 1,
    @ColumnInfo(defaultValue = "0.0")
    val fedUntilGameMinute: Double = 0.0,
    @ColumnInfo(defaultValue = "0.0")
    val progressMinutes: Double = 0.0,
    @ColumnInfo(defaultValue = "0.0")
    val lastEvaluatedGameMinute: Double = 0.0,
)

@Entity(tableName = "buildings")
data class BuildingEntity(
    @PrimaryKey val buildingId: String,
    val buildingType: String,
    val upgradeLevel: Int = 0,
    val constructionStatus: ConstructionStatus = ConstructionStatus.SITE,
    val worldX: Float,
    val worldZ: Float,
    val rotationYDegrees: Float = 0f,
)

@Entity(
    tableName = "transactions",
    indices = [Index(value = ["createdEpochMs"])],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val transactionId: Long = 0L,
    val transactionType: TransactionType,
    val itemId: String,
    val quantity: Int,
    val totalAmount: Long,
    val gameDay: Int,
    val gameTimeMinutes: Float,
    val createdEpochMs: Long,
)

@Entity(tableName = "missions")
data class MissionEntity(
    @PrimaryKey val missionId: String,
    val titleKey: String,
    val descriptionKey: String,
    val targetCount: Int,
    val currentCount: Int = 0,
    val rewardTaka: Long,
    val status: MissionStatus = MissionStatus.ACTIVE,
    val sortOrder: Int = 0,
)

@Entity(tableName = "game_settings")
data class GameSettingsEntity(
    @PrimaryKey val settingsId: Int = SINGLETON_ID,
    val languageCode: String = AppLanguage.BENGALI.code,
    val graphicsQuality: GraphicsQuality = GraphicsQuality.MEDIUM,
    val cameraMode: CameraMode = CameraMode.THIRD_PERSON,
    val thirdPersonDistance: Float = 4.6f,
    val musicVolume: Float = 0.7f,
    val sfxVolume: Float = 0.85f,
    val controlSensitivity: Float = 1.0f,
    @ColumnInfo(defaultValue = "1")
    val hapticsEnabled: Boolean = true,
    @ColumnInfo(defaultValue = "JOYSTICK")
    val bikeSteeringMode: String = BikeSteeringMode.JOYSTICK,
    @ColumnInfo(defaultValue = "1")
    val showMinimap: Boolean = true,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

@Entity(tableName = "npc_relationships")
data class NpcRelationshipEntity(
    @PrimaryKey val npcId: String,
    val friendshipPoints: Int = 0,
    val lastTalkDay: Int = 0,
    val lastGiftDay: Int = 0,
    val totalGiftsGiven: Int = 0,
)

object VehicleIds {
    const val BIKE_COMMUTER_125 = "bike_commuter_125"
}

object BikeColors {
    const val CRIMSON = "crimson"
    const val COBALT = "cobalt"
    const val OBSIDIAN = "obsidian"
    const val EMERALD = "emerald"

    val ALL: List<String> = listOf(CRIMSON, COBALT, OBSIDIAN, EMERALD)

    fun normalize(raw: String?): String = if (raw in ALL) raw!! else CRIMSON
}

object BikeSteeringMode {
    const val JOYSTICK = "JOYSTICK"
    const val BUTTONS = "BUTTONS"

    fun normalize(raw: String?): String = if (raw == BUTTONS) BUTTONS else JOYSTICK
}

@Entity(tableName = "vehicle_state")
data class VehicleStateEntity(
    @PrimaryKey val vehicleId: String = VehicleIds.BIKE_COMMUTER_125,
    val posX: Float = DEFAULT_BIKE_X,
    val posZ: Float = DEFAULT_BIKE_Z,
    val yawDegrees: Float = DEFAULT_BIKE_YAW_DEGREES,
    val fuelPercent: Float = 100.0f,
    val colorId: String = BikeColors.CRIMSON,
    val odometerMeters: Double = 0.0,
    val headlightOn: Boolean = false,
    val isUnlocked: Boolean = true,
) {
    companion object {
        const val DEFAULT_BIKE_X = 1.2f
        const val DEFAULT_BIKE_Z = 20.0f
        const val DEFAULT_BIKE_YAW_DEGREES = 180.0f
    }
}
