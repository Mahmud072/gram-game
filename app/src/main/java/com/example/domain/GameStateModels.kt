package com.example.domain

import com.example.data.db.AnimalEntity
import com.example.data.db.AnimalType
import com.example.data.db.AppLanguage
import com.example.data.db.BuildingEntity
import com.example.data.db.CameraMode
import com.example.data.db.CropPlotEntity
import com.example.data.db.CropType
import com.example.data.db.GameSettingsEntity
import com.example.data.db.InventoryEntity
import androidx.annotation.StringRes
import com.example.data.db.MissionEntity
import com.example.data.db.MissionStatus
import com.example.data.db.NpcRelationshipEntity
import com.example.data.db.PlayerEntity
import com.example.data.db.AchievementEntity
import com.example.data.db.BuildingProgressionEntity
import com.example.data.db.EndlessQuestEntity
import com.example.data.db.QuestStatusValues
import com.example.data.db.StreakStateEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.VehicleStateEntity
import com.example.data.db.WeatherType
import com.example.data.db.WorldEntity
import com.example.data.db.ZoneUnlockEntity
import com.example.data.repository.ExpansionUiSnapshot
import kotlin.math.ceil

object VillageConstants {
    const val DEFAULT_PLAYER_NAME = "Krishok"
    const val STARTING_MONEY_TAKA = 1500L
    const val STARTING_TIME_MINUTES = 450f // 07:30 AM
    const val SPAWN_X = -3.0f
    const val SPAWN_Y = 0.05f
    const val SPAWN_Z = 17.5f
    const val SPAWN_YAW_DEGREES = 180.0f // Facing north across courtyard toward pond, farmland & canal

    const val PLAYABLE_HALF_BOUND = 78.5f
    const val PLAYER_RADIUS = 0.36f
    const val PLAYER_HEIGHT = 1.72f
    const val PLAYER_EYE_HEIGHT = 1.56f

    const val WALK_SPEED_MPS = 3.2f
    const val RUN_SPEED_MPS = 5.8f
    const val JUMP_VELOCITY_MPS = 5.4f
    const val GRAVITY_MPS2 = -15.5f

    const val MIN_TPS_DISTANCE = 2.6f
    const val MAX_TPS_DISTANCE = 7.2f
    const val DEFAULT_TPS_DISTANCE = 4.6f

    const val GAME_MINUTES_PER_REAL_SECOND = 1.0f // Calm village pace: 24 min = 1 full day
    const val AUTOSAVE_INTERVAL_MS = 15_000L
    const val GROWTH_SYNC_INTERVAL_MS = 10_000L
    const val INTERACT_RANGE_METERS = 3.4f
}

enum class DayPeriod {
    MORNING,
    NOON,
    AFTERNOON,
    EVENING,
    NIGHT;

    companion object {
        fun fromMinutes(minutes: Float): DayPeriod {
            val m = ((minutes % 1440f) + 1440f) % 1440f
            return when {
                m >= 330f && m < 690f -> MORNING     // 05:30 – 11:29
                m >= 690f && m < 900f -> NOON        // 11:30 – 14:59
                m >= 900f && m < 1065f -> AFTERNOON  // 15:00 – 17:44
                m >= 1065f && m < 1185f -> EVENING   // 17:45 – 19:44
                else -> NIGHT                        // 19:45 – 05:29
            }
        }
    }
}

enum class InteractableType {
    HOME_DOOR,
    FARMLAND,
    CROP_PLOT,
    POND_GHAT,
    TEA_STALL,
    MARKET_STALL,
    CHICKEN_SITE,
    COW_SITE,
    MOSQUE,
    SCHOOL,
    VILLAGER_NPC,
    KITCHEN,
    FUEL_PUMP,
    TUBE_WELL,
    BENCH,
    MELA_GROUND,
    PET_COMPANION,
    HEALTH_CLINIC,
}

data class InteractableZone(
    val id: String,
    val type: InteractableType,
    val x: Float,
    val z: Float,
    val radius: Float = VillageConstants.INTERACT_RANGE_METERS,
    val plotId: Int? = null,
    val npcId: String? = null,
)

enum class SceneLoadStage {
    PREPARING,
    TERRAIN,
    HOMESTEAD,
    BUILDINGS,
    FARMLAND,
    FOLIAGE,
    TREES,
    ANIMALS,
    DRESSING,
    CHARACTERS,
    FINALIZING,
}

enum class OverlayScreen {
    MAIN_MENU,
    PLAYING,
    PAUSED,
    SETTINGS,
    ABOUT,
    INTERACT,
    FARM_PLOT,
    INVENTORY,
    MARKET,
    POND_GHAT,
    ANIMAL_SHELTER,
    MISSIONS,
    NPC_DIALOGUE,
    KITCHEN,
    FISHING_MINIGAME,
    PHOTO_MODE;

    /**
     * True for the 7 right-docked translucent drawers that leave the 3D village unpaused
     * and visible on the left side of the screen.
     */
    val isGameplayDrawer: Boolean
        get() = when (this) {
            MARKET, INVENTORY, MISSIONS, FARM_PLOT, POND_GHAT, ANIMAL_SHELTER, KITCHEN -> true
            else -> false
        }
}

data class LoadedSaveSnapshot(
    val player: PlayerEntity,
    val world: WorldEntity,
    val settings: GameSettingsEntity,
    val bike: VehicleStateEntity = VehicleStateEntity(),
)

data class SaveStatePayload(
    val posX: Float,
    val posY: Float,
    val posZ: Float,
    val yawDegrees: Float,
    val currentDay: Int,
    val timeOfDayMinutes: Float,
    val weather: WeatherType,
    val weatherDurationLeftMinutes: Float,
    val totalElapsedGameMinutes: Double,
)

enum class CharacterActionAnim {
    NONE,
    HOE_CHOP,
    RIDGE_PULL,
    SEED_SOW,
    WATER_POUR,
    FERTILIZE,
    SICKLE_SWEEP,
    ROD_AIM,
    ROD_CHARGE,
    ROD_CAST,
    ROD_WAIT,
    ROD_REEL,
    CROUCH,
    WAVE,
}

enum class ReticleStatus {
    HIDDEN,
    VALID,
    HARVEST,
    MUTED,
}

data class TargetedSubCell(
    val plotId: Int,
    val cellIndex: Int,
    val worldX: Float,
    val worldY: Float,
    val worldZ: Float,
)

data class LiveFishingHudState(
    val phase: LiveFishingPhase,
    val chargePower: Float = 0f,
    val catchProgress: Float = 0f,
    val lineTension: Float = 0f,
    val isFishSurging: Boolean = false,
    val hasValidTarget: Boolean = true,
)

data class SimulationHudSnapshot(
    val posX: Float = VillageConstants.SPAWN_X,
    val posY: Float = VillageConstants.SPAWN_Y,
    val posZ: Float = VillageConstants.SPAWN_Z,
    val yawDegrees: Float = VillageConstants.SPAWN_YAW_DEGREES,
    val currentDay: Int = 1,
    val timeOfDayMinutes: Float = VillageConstants.STARTING_TIME_MINUTES,
    val weather: WeatherType = WeatherType.SUNNY,
    val weatherDurationLeftMinutes: Float = 240f,
    val totalElapsedGameMinutes: Double = VillageConstants.STARTING_TIME_MINUTES.toDouble(),
    val nearbyInteractable: InteractableZone? = null,
    val nearbyNpcId: String? = null,
    val isRunning: Boolean = false,
    val isGrounded: Boolean = true,
    val isBoating: Boolean = false,
    val activeCameraMode: CameraMode = CameraMode.THIRD_PERSON,
    val fpsEstimate: Int = 0,
    val targetedSubCell: TargetedSubCell? = null,
    val canCastFishingRod: Boolean = false,
    val isRidingBike: Boolean = false,
    val isNearBike: Boolean = false,
    val bikeSpeedKmh: Int = 0,
    val bikeGear: Int = 0,
    val bikeHeadlightOn: Boolean = false,
    val bikeOdometerMeters: Double = 0.0,
    val bikeX: Float = VehicleStateEntity.DEFAULT_BIKE_X,
    val bikeZ: Float = VehicleStateEntity.DEFAULT_BIKE_Z,
    val npcDots: List<MinimapNpcDot> = emptyList(),
    val isNearPondBoat: Boolean = false,
    val isNearCanalBoat: Boolean = false,
    val isBoatingCanal: Boolean = false,
    val isSittingOnBench: Boolean = false,
    val fuelPercent: Float = 100f,
    val nearbyLockedGateZoneId: String? = null,
) {
    val dayPeriod: DayPeriod get() = DayPeriod.fromMinutes(timeOfDayMinutes)
}

enum class FxBurstType {
    DIRT,
    SPLASH,
    SPARKLE,
    HEART,
    SMOKE,
}

enum class HapticKind {
    LIGHT,
    CONFIRM,
    REWARD,
}

data class HapticSignal(
    val id: Long,
    val kind: HapticKind,
)

data class FloatingPopup(
    val id: Long,
    @StringRes val labelRes: Int,
    val arg1: String = "",
    val arg2: String = "",
    val isPositive: Boolean = true,
    val isGold: Boolean = false,
)

data class MorningSummaryState(
    val newDay: Int,
    val season: BangladeshSeason,
    val isHaatDay: Boolean,
    val readyCrops: Int,
    val readyEggs: Int,
    val readyMilk: Int,
    val readyFish: Int,
    val workerReport: MorningWorkerReport? = null,
)

enum class PhotoFilter {
    NATURAL,
    GOLDEN,
    MONSOON,
}

data class PhotoModeState(
    val filter: PhotoFilter = PhotoFilter.NATURAL,
    val showGrid: Boolean = true,
    val isFrozen: Boolean = false,
    val showWatermark: Boolean = true,
    val isSaving: Boolean = false,
)

data class GiftFeedbackState(
    val npcId: String,
    val itemId: String,
    val isFavorite: Boolean,
    val pointsGained: Int,
)

sealed interface UiToast {
    data object Saved : UiToast
    data object RestedMorning : UiToast
    data object NewGameStarted : UiToast
    data object WeatherChanged : UiToast
    data object PlotTilled : UiToast
    data class PlotPlanted(val cropType: CropType) : UiToast
    data object PlotWatered : UiToast
    data object PlotFertilized : UiToast
    data class PlotHarvested(val cropType: CropType, val quantity: Int) : UiToast
    data class BulkPlotDone(val action: SubCellAction, val completedCount: Int) : UiToast
    data class BulkPlotPlanted(val cropType: CropType, val completedCount: Int) : UiToast
    data class BulkPlotPartial(val completedCount: Int, val stopReason: BulkStopReason) : UiToast
    data class BulkPlotHarvested(
        val cropType: CropType,
        val quantity: Int,
        val completedCount: Int,
        val ridgeBonus: Boolean,
        val stopReason: BulkStopReason,
    ) : UiToast
    data object PlotCleared : UiToast
    data object RainWateredPlots : UiToast
    data class CropsReady(val count: Int) : UiToast
    data class LowEnergy(val required: Int) : UiToast
    data class MissingItem(val itemId: String) : UiToast
    data class Bought(val itemId: String, val quantity: Int, val totalTaka: Long) : UiToast
    data class Sold(val itemId: String, val quantity: Int, val totalTaka: Long) : UiToast
    data class InsufficientFunds(val required: Long) : UiToast
    data object AlreadyOwned : UiToast
    data object NotSellable : UiToast
    data object TeaPurchased : UiToast
    data object EnergyFull : UiToast
    data class FishStocked(val count: Int) : UiToast
    data object FishFed : UiToast
    data class FishCaught(val count: Int) : UiToast
    data class BuildingConstructed(val buildingId: String) : UiToast
    data class BuildingUpgraded(val buildingId: String, val level: Int) : UiToast
    data class AnimalBought(val animalType: AnimalType) : UiToast
    data class AnimalsFed(val count: Int) : UiToast
    data class EggsCollected(val count: Int) : UiToast
    data class MilkCollected(val count: Int) : UiToast
    data object AlreadyWellFed : UiToast
    data object ShelterFull : UiToast
    data object NothingReady : UiToast
    data object MissingMaterials : UiToast
    data class MissionCompleted(val missionId: String) : UiToast
    data class MissionClaimed(val rewardTaka: Long) : UiToast
    data class LivestockReady(val count: Int) : UiToast
    data class CookedMeal(val itemId: String) : UiToast
    data class AteMeal(val itemId: String, val energyRestored: Int) : UiToast
    data class GiftGiven(val npcId: String, val pointsGained: Int, val isFavorite: Boolean) : UiToast
    data object AlreadyGiftedToday : UiToast
    data class RodFishCaught(val count: Int, val isBonus: Boolean) : UiToast
    data object FishEscaped : UiToast
    data object PhotoSaved : UiToast
    data object PhotoSaveFailed : UiToast
    data object PhotoSaveCancelled : UiToast
    data object BoardedBoat : UiToast
    data object SteppedAshore : UiToast
    data class CustomCharacterLoaded(val slotId: String) : UiToast
    data class CustomCharacterReset(val slotId: String) : UiToast
    data class CustomCharacterError(val reason: GlbErrorReason) : UiToast
    data class CustomCharacterRenderFallback(val slotId: String) : UiToast
    data object CrashReportCopied : UiToast
    data object CrashReportCleared : UiToast
    data object SafeModeExited : UiToast
    data object PlotRidged : UiToast
    data object PotatoRidgeBonus : UiToast
    data object NeedWaterToFish : UiToast
    data object LineSnapped : UiToast
    data object BiteMissed : UiToast
    data object MountedBike : UiToast
    data object DismountedBike : UiToast
    data object SlowDownToDismount : UiToast
    data object BikeHeadlightOn : UiToast
    data object BikeHeadlightOff : UiToast
    data class WaypointSet(val waypointId: String) : UiToast
    data object WaypointCleared : UiToast
    data class WaypointArrived(val waypointId: String) : UiToast
    data object BikeRecalledNearby : UiToast
    data object BikeRecalledCourtyard : UiToast
    data object BikeAlreadyNearby : UiToast
    data object BikeCallOnBoat : UiToast
    data object BikeCallAlreadyRiding : UiToast
    data class BikeColorChanged(val colorId: String) : UiToast
    data class BikeRefueled(val costTaka: Long) : UiToast
    data object BikeTankFull : UiToast
    data object BikeLowFuelReserve : UiToast
    data class WellRefreshed(val energyRestored: Int) : UiToast
    data object WellAlreadyRefreshedToday : UiToast
    data class MosqueRested(val energyRestored: Int) : UiToast
    data object MosqueAlreadyRestedToday : UiToast
    data object SatOnBench : UiToast
    data object StoodFromBench : UiToast
    data class PetAdopted(val petType: String) : UiToast
    data class PetFed(val petType: String, val energyRestored: Int) : UiToast
    data class PetPetted(val petType: String, val energyRestored: Int) : UiToast
    data object PetAlreadyFedToday : UiToast
    data object PetAlreadyPettedToday : UiToast
    data class BuildingExpanded(val buildingId: String, val expansionLevel: Int) : UiToast
    data class BuildingPrestiged(val buildingId: String, val stars: Int, val bonusTaka: Long) : UiToast
    data class EndlessQuestClaimed(val rewardTaka: Long) : UiToast
    data class AchievementClaimed(val achievementId: String, val tier: Int, val rewardTaka: Long) : UiToast
    data class StreakClaimed(val streakDays: Int, val rewardTaka: Long) : UiToast
    data object StreakAlreadyClaimed : UiToast
    data class ZoneUnlocked(val zoneId: String) : UiToast
    data class ZoneRequiresHouseLevel(val zoneId: String, val requiredLevel: Int) : UiToast
    data object ZoneAlreadyUnlocked : UiToast
    data object ClinicRestored : UiToast
    data class ExpansionFeedback(val key: String) : UiToast
    data object InvalidAction : UiToast
}

data class GameUiState(
    val isInitialized: Boolean = false,
    val startupError: String? = null,
    val isRendererReady: Boolean = false,
    val rendererLoadProgress: Float = 0f,
    val rendererLoadStage: SceneLoadStage = SceneLoadStage.PREPARING,
    val rendererError: String? = null,
    val rendererUnsupportedGles: Boolean = false,
    val rendererRetryNonce: Int = 0,
    val isSafeMode: Boolean = false,
    val requiresRecoveryGate: Boolean = false,
    val consecutiveStartupFailures: Int = 0,
    val lastCrashReport: String? = null,
    val showCrashBannerOnMenu: Boolean = false,
    val overlay: OverlayScreen = OverlayScreen.MAIN_MENU,
    val previousOverlay: OverlayScreen = OverlayScreen.MAIN_MENU,
    val hasActiveSave: Boolean = false,
    val hasEverPlayed: Boolean = false,
    val isInitialSaveCheckComplete: Boolean = false,
    val showNewGameConfirm: Boolean = false,
    val activeInteractable: InteractableZone? = null,
    val selectedPlotId: Int? = null,
    val selectedShelterBuildingId: String? = null,
    val activeNpcId: String? = null,
    val npcDialogueTopic: DialogueTopic = DialogueTopic.GREETING,
    val npcDialogueIndex: Int = 0,
    val moneyTaka: Long = VillageConstants.STARTING_MONEY_TAKA,
    val energyCondition: Int = FarmingBalance.ENERGY_MAX,
    val inventory: List<InventoryEntity> = emptyList(),
    val cropPlots: List<CropPlotEntity> = emptyList(),
    val animals: List<AnimalEntity> = emptyList(),
    val buildings: List<BuildingEntity> = emptyList(),
    val missions: List<MissionEntity> = emptyList(),
    val recentTransactions: List<TransactionEntity> = emptyList(),
    val npcRelationships: Map<String, NpcRelationshipEntity> = emptyMap(),
    val zoneUnlocks: Map<String, ZoneUnlockEntity> = emptyMap(),
    val buildingProgressions: Map<String, BuildingProgressionEntity> = emptyMap(),
    val endlessQuests: List<EndlessQuestEntity> = emptyList(),
    val achievements: Map<String, AchievementEntity> = emptyMap(),
    val streakState: StreakStateEntity = StreakStateEntity(),
    val settings: GameSettingsEntity = GameSettingsEntity(),
    val smartCleanHud: Boolean = true,
    val bike: VehicleStateEntity = VehicleStateEntity(),
    val hud: SimulationHudSnapshot = SimulationHudSnapshot(),
    val floatingPopups: List<FloatingPopup> = emptyList(),
    val hapticSignal: HapticSignal? = null,
    val morningSummary: MorningSummaryState? = null,
    val photoMode: PhotoModeState = PhotoModeState(),
    val fishingState: FishingMiniGameState? = null,
    val liveFishing: LiveFishingHudState? = null,
    val selectedToolId: String = ItemIds.TOOL_HAND,
    val selectedSeedCrop: CropType = CropType.RICE,
    val activeWaypointId: String = "",
    val lastWellRefreshDay: Int = 0,
    val wateringCanFreshCharges: Int = 0,
    val lastMosqueRestDay: Int = 0,
    val petType: String = "",
    val petLastFedDay: Int = 0,
    val petLastPetDay: Int = 0,
    val isExpandedMapOpen: Boolean = false,
    val isSmartphoneOpen: Boolean = false,
    val smartphoneApp: SmartphoneApp = SmartphoneApp.HOME,
    val lastGiftFeedback: GiftFeedbackState? = null,
    val customCharacters: Map<String, CustomCharacterOverride> = emptyMap(),
    val importingCharacterSlotId: String? = null,
    val expansion: ExpansionUiSnapshot = ExpansionUiSnapshot(),
    val workerLiveStatuses: Map<String, WorkerLiveStatus> = emptyMap(),
    val isExpansionHubOpen: Boolean = false,
    val isBonusHubOpen: Boolean = false,
    val activeShowcase: CameraShowcaseSnapshot? = null,
    val interiorRoom: InteriorRoomState = InteriorRoomState(),
    val npcVoiceEnabled: Boolean = true,
    val isNpcSpeaking: Boolean = false,
    val invertCameraY: Boolean = false,
    val cameraSmoothing: Float = 0.65f,
    val toast: UiToast? = null,
    val toastCounter: Int = 0,
) {
    val language: AppLanguage get() = AppLanguage.fromCode(settings.languageCode)

    fun ownedQuantity(itemId: String): Int =
        inventory.firstOrNull { it.itemId == itemId }?.quantity ?: 0

    fun buildingById(buildingId: String): BuildingEntity? =
        buildings.firstOrNull { it.buildingId == buildingId }

    fun progressionFor(buildingId: String): BuildingProgressionEntity =
        buildingProgressions[buildingId] ?: BuildingProgressionEntity(buildingId = buildingId)

    val unlockedZoneIds: Set<String>
        get() = buildSet {
            add(ZoneIds.CORE_VILLAGE)
            zoneUnlocks.values.forEach { if (it.isUnlocked) add(it.zoneId) }
        }

    fun isZoneUnlocked(zoneId: String): Boolean =
        zoneId == ZoneIds.CORE_VILLAGE || (zoneUnlocks[zoneId]?.isUnlocked == true)

    fun animalsInZone(zoneId: String): List<AnimalEntity> =
        animals.filter { it.zoneId == zoneId }

    val pondFishBatch: AnimalEntity?
        get() = animals.firstOrNull { it.animalType == AnimalType.POND_FISH_BATCH }

    val claimableEndlessQuestCount: Int
        get() = endlessQuests.count { it.status == QuestStatusValues.COMPLETED }

    val claimableAchievementCount: Int
        get() = AchievementCatalog.definitions.count { def ->
            val entity = achievements[def.achievementId] ?: return@count false
            AchievementCatalog.canClaimNextTier(entity, def)
        }

    val canClaimDailyStreak: Boolean
        get() = StreakRewardCalculator.canClaimToday(streakState, hud.currentDay)

    val claimableMissionCount: Int
        get() = missions.count { it.status == MissionStatus.COMPLETED } +
            claimableEndlessQuestCount +
            claimableAchievementCount +
            if (canClaimDailyStreak && hasActiveSave) 1 else 0

    val hasSteelHoe: Boolean get() = ownedQuantity(ItemIds.TOOL_STEEL_HOE) > 0
    val hasLargeWateringCan: Boolean get() = ownedQuantity(ItemIds.TOOL_LARGE_WATERING_CAN) > 0
}

sealed interface EconomyResult {
    data class Success(
        val newBalance: Long,
        val totalAmount: Long,
        val completedMissionIds: List<String> = emptyList(),
    ) : EconomyResult
    data class InsufficientFunds(val available: Long, val required: Long) : EconomyResult
    data class InsufficientStock(val available: Int, val requested: Int) : EconomyResult
    data object AlreadyOwned : EconomyResult
    data object NotSellable : EconomyResult
    data object EnergyFull : EconomyResult
    data object InvalidInput : EconomyResult
    data object NoActiveSave : EconomyResult
}

sealed interface RefuelResult {
    data class Success(val costTaka: Long, val newBalance: Long) : RefuelResult
    data object AlreadyFull : RefuelResult
    data class InsufficientFunds(val available: Long, val required: Long) : RefuelResult
    data object NoActiveSave : RefuelResult
}

sealed interface FarmActionResult {
    data class Success(
        val plot: CropPlotEntity,
        val remainingEnergy: Int,
        val harvestedCrop: CropType? = null,
        val harvestedQuantity: Int = 0,
        val completedMissionIds: List<String> = emptyList(),
        val isPlotCompleted: Boolean = true,
        val ridgeBonusApplied: Boolean = false,
        val completedCellCount: Int = SubCellFarmingEngine.CELL_COUNT,
    ) : FarmActionResult

    data class InsufficientEnergy(val available: Int, val required: Int) : FarmActionResult
    data class MissingItem(val itemId: String) : FarmActionResult
    data object InvalidState : FarmActionResult
    data object NoActiveSave : FarmActionResult
}

enum class BulkStopReason {
    NONE,
    LOW_ENERGY,
    MISSING_SEED,
    MISSING_FERTILIZER,
}

sealed interface BulkPlotActionResult {
    data class Success(
        val plot: CropPlotEntity,
        val remainingEnergy: Int,
        val cellsAppliedNow: Int,
        val completedCellCount: Int,
        val isPlotCompleted: Boolean,
        val stoppedReason: BulkStopReason = BulkStopReason.NONE,
        val harvestedCrop: CropType? = null,
        val harvestedQuantity: Int = 0,
        val completedMissionIds: List<String> = emptyList(),
        val ridgeBonusApplied: Boolean = false,
    ) : BulkPlotActionResult

    data class InsufficientEnergy(val available: Int, val required: Int) : BulkPlotActionResult
    data class MissingItem(val itemId: String) : BulkPlotActionResult
    data object InvalidState : BulkPlotActionResult
    data object NoActiveSave : BulkPlotActionResult
}

data class GrowthSyncResult(
    val updatedCount: Int,
    val newlyRainWateredCount: Int,
    val newlyReadyCount: Int,
    val livestockNewlyReadyCount: Int = 0,
)

/**
 * Formats minutes-since-midnight into a clean 12-hour clock label (e.g. "07:30 AM").
 */
fun formatGameClock(timeMinutes: Float, isBengali: Boolean): String {
    val total = (((timeMinutes % 1440f) + 1440f) % 1440f).toInt()
    val hour24 = total / 60
    val min = total % 60
    val hour12 = when {
        hour24 == 0 -> 12
        hour24 > 12 -> hour24 - 12
        else -> hour24
    }
    val raw = String.format(java.util.Locale.US, "%02d:%02d", hour12, min)
    val suffix = if (isBengali) {
        when (DayPeriod.fromMinutes(timeMinutes)) {
            DayPeriod.MORNING -> "সকাল"
            DayPeriod.NOON -> "দুপুর"
            DayPeriod.AFTERNOON -> "বিকেল"
            DayPeriod.EVENING -> "সন্ধ্যা"
            DayPeriod.NIGHT -> "রাত"
        }
    } else {
        if (hour24 < 12) "AM" else "PM"
    }
    return if (isBengali) "$suffix ${toBengaliDigits(raw)}" else "$raw $suffix"
}

/**
 * Formats an in-game duration in minutes into a concise localized day/hour label.
 */
fun formatDurationLocalized(minutes: Double, isBengali: Boolean): String {
    val totalHours = ceil(minutes.coerceAtLeast(0.0) / 60.0).toInt()
    if (totalHours <= 1) {
        return if (isBengali) "প্রায় ১ ঘণ্টা" else "~1h"
    }
    val days = totalHours / 24
    val hours = totalHours % 24
    return when {
        days > 0 && hours > 0 ->
            if (isBengali) "${toBengaliDigits(days.toString())} দিন ${toBengaliDigits(hours.toString())} ঘণ্টা"
            else "${days}d ${hours}h"
        days > 0 ->
            if (isBengali) "${toBengaliDigits(days.toString())} দিন"
            else "${days}d"
        else ->
            if (isBengali) "${toBengaliDigits(hours.toString())} ঘণ্টা"
            else "${hours}h"
    }
}

fun formatNumberLocalized(value: Number, isBengali: Boolean): String {
    val s = value.toString()
    return if (isBengali) toBengaliDigits(s) else s
}

private val BENGALI_DIGITS = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')

fun toBengaliDigits(input: String): String = buildString(input.length) {
    for (ch in input) {
        if (ch in '0'..'9') append(BENGALI_DIGITS[ch - '0']) else append(ch)
    }
}
