package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.R
import com.example.audio.AudioCue
import com.example.audio.AudioDuckMode
import com.example.audio.VillageAudioManager
import com.example.data.db.AmarGramDatabase
import com.example.data.db.AnimalEntity
import com.example.data.db.AnimalType
import com.example.data.db.AppLanguage
import com.example.data.db.BikeColors
import com.example.data.db.BikeSteeringMode
import com.example.data.db.BuildingEntity
import com.example.data.db.CameraMode
import com.example.data.db.ConstructionStatus
import com.example.data.db.CropPlotEntity
import com.example.data.db.CropType
import com.example.data.db.GraphicsQuality
import com.example.data.db.VehicleStateEntity
import com.example.data.db.WeatherType
import com.example.data.db.ZoneUnlockEntity
import com.example.data.repository.AchievementClaimResult
import com.example.data.repository.CookingResult
import com.example.data.repository.CustomCharacterRepository
import com.example.data.repository.EatFoodResult
import com.example.data.repository.ExpansionOpResult
import com.example.data.repository.ExpansionRepository
import com.example.data.repository.ExpansionV2Repository
import com.example.data.repository.ExpansionResult
import com.example.data.repository.GameRepository
import com.example.data.repository.HudPreferenceStore
import com.example.data.repository.PreMigrationBackupHelper
import com.example.data.repository.MosqueRestResult
import com.example.data.repository.NpcGiftResult
import com.example.data.repository.NpcTalkResult
import com.example.data.repository.PrestigeResult
import com.example.data.repository.QuestClaimResult
import com.example.data.repository.RodFishCatchResult
import com.example.data.repository.RodFishStartResult
import com.example.data.repository.StartupSafetyGuard
import com.example.data.repository.StreakClaimResult
import com.example.data.repository.ZoneUnlockResult
import com.example.data.repository.WellRefreshResult
import com.example.domain.QuestMetricTypes
import com.example.domain.AnimalZones
import com.example.domain.BikeRecallOutcome
import com.example.domain.BuildingActionResult
import com.example.domain.BuildingIds
import com.example.domain.BulkPlotActionResult
import com.example.domain.BulkStopReason
import com.example.domain.ZoneIds
import com.example.domain.CharacterActionAnim
import com.example.domain.CropGrowthEngine
import com.example.domain.CustomImportResult
import com.example.domain.DialogueTopic
import com.example.domain.EconomyResult
import com.example.domain.FarmActionResult
import com.example.domain.FarmingBalance
import com.example.domain.FishingMiniGameEngine
import com.example.domain.MelaMiniGameId
import com.example.domain.FloatingPopup
import com.example.domain.FxBurstType
import com.example.domain.GameCatalog
import com.example.domain.GameUiState
import com.example.domain.GiftFeedbackState
import com.example.domain.GrowthSyncResult
import com.example.domain.HapticKind
import com.example.domain.HapticSignal
import com.example.domain.InteractableType
import com.example.domain.InteractableZone
import com.example.domain.InteriorRoomEngine
import com.example.domain.ItemIds
import com.example.domain.LiveFishingEvent
import com.example.domain.LiveFishingHudState
import com.example.domain.LivestockActionResult
import com.example.domain.LoadedSaveSnapshot
import com.example.domain.MissionClaimResult
import com.example.domain.MorningSummaryState
import com.example.domain.NpcCatalog
import com.example.domain.OverlayScreen
import com.example.domain.PhotoFilter
import com.example.domain.PhotoModeState
import com.example.domain.PlotQuickAction
import com.example.domain.ProgressionGraph
import com.example.domain.RefuelResult
import com.example.domain.ReticleStatus
import com.example.domain.RoomId
import com.example.domain.SaveStatePayload
import com.example.domain.SceneLoadStage
import com.example.domain.SeasonCalendar
import com.example.domain.SimulationHudSnapshot
import com.example.domain.SmartphoneApp
import com.example.domain.SubCellAction
import com.example.domain.SubCellFarmingEngine
import com.example.domain.TargetedSubCell
import com.example.domain.UiToast
import com.example.domain.VillageConstants
import com.example.domain.FestivalWeatherCalendarEngine
import com.example.domain.WaypointCatalog
import com.example.domain.WaypointIds
import com.example.domain.WorkerLiveStatus
import com.example.domain.WorkerSyncEntry
import com.example.domain.WorkerTaskTarget
import com.example.domain.WorkerTasks
import com.example.domain.ExpansionCropCatalog
import com.example.domain.FactoryCatalog
import com.example.domain.XpRewards
import com.example.domain.formatNumberLocalized
import com.example.engine.audio.OfflineVoiceManager
import com.example.engine.audio.SnoreAudioPlayer
import com.example.engine.character.MotorbikeController
import com.example.engine.character.WorkerTaskCompletionEvent
import com.example.engine.input.TouchInputState
import com.example.engine.render.AnimalAndFishRenderer
import com.example.engine.render.HeldToolRenderer
import com.example.engine.render.PhotoCaptureHelper
import com.example.engine.world.VillageTerrainMath
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Bridge commands emitted by [GameViewModel] to the active [com.example.engine.render.FilamentVillageEngine].
 */
sealed interface EngineCommand {
    data class LoadSnapshot(val snapshot: LoadedSaveSnapshot, val enterGameplay: Boolean) : EngineCommand
    data object EnterMenuOrbit : EngineCommand
    data class SetPaused(val paused: Boolean) : EngineCommand
    data class ApplyGraphics(val quality: GraphicsQuality) : EngineCommand
    data class SetSafeMode(val enabled: Boolean) : EngineCommand
    data class SetCameraMode(val mode: CameraMode, val animate: Boolean) : EngineCommand
    data class SetThirdPersonDistance(val distance: Float) : EngineCommand
    data object RestUntilMorning : EngineCommand
    data object CycleWeather : EngineCommand
    data class SyncCropPlots(val plots: List<CropPlotEntity>) : EngineCommand
    data class SyncBuildings(val buildings: List<BuildingEntity>) : EngineCommand
    data class SyncUnlockedZones(val unlockedZoneIds: Set<String>) : EngineCommand
    data class SyncAnimals(val animals: List<AnimalEntity>) : EngineCommand
    data object PlayInteractAnim : EngineCommand
    data class SetActiveTalkNpc(val npcId: String?) : EngineCommand
    data class SpawnFxBurst(val type: FxBurstType, val x: Float? = null, val y: Float? = null, val z: Float? = null) : EngineCommand
    data class SetBoating(val boating: Boolean, val canal: Boolean = false) : EngineCommand
    data class SitOnBench(val benchId: String) : EngineCommand
    data object StandFromBench : EngineCommand
    data class SetPhotoMode(val active: Boolean, val frozen: Boolean) : EngineCommand
    data class AdjustPhotoZoom(val deltaMeters: Float) : EngineCommand
    data class ReloadCharacterSlot(val slotId: String) : EngineCommand
    data class UpdateCharacterAlignment(
        val slotId: String,
        val yawOffsetDeg: Int,
        val heightMultiplier: Float,
    ) : EngineCommand
    data class SelectTool(val toolId: String) : EngineCommand
    data class PlayActionAnim(
        val anim: CharacterActionAnim,
        val durationSec: Float = 0.36f,
        val targetX: Float? = null,
        val targetZ: Float? = null,
    ) : EngineCommand
    data class UpdateSubCellReticle(val target: TargetedSubCell?, val status: ReticleStatus) : EngineCommand
    data object StartLiveFishing : EngineCommand
    data class SetFishingButtonHeld(val held: Boolean) : EngineCommand
    data object ApproveFishingCast : EngineCommand
    data object RejectFishingCast : EngineCommand
    data object CancelLiveFishing : EngineCommand
    data class SyncBikeState(val bike: VehicleStateEntity) : EngineCommand
    data class SetBikeSteeringMode(val mode: String) : EngineCommand
    data object MountBike : EngineCommand
    data object DismountBike : EngineCommand
    data object HonkBikeHorn : EngineCommand
    data object ToggleBikeHeadlight : EngineCommand
    data class SetBikeColor(val colorId: String) : EngineCommand
    data class SetBikeFuel(val fuelPercent: Float) : EngineCommand
    data object RecallBike : EngineCommand
    data class TriggerFlockFeed(val zoneId: String, val x: Float, val z: Float) : EngineCommand
    data class TriggerFishFeed(val x: Float, val z: Float) : EngineCommand
    data class ShowHeldProp(val propKey: String, val durationSec: Float = 1.6f) : EngineCommand
    data class SyncPetType(val petType: String) : EngineCommand
    data object TriggerPetExcited : EngineCommand
    data class SyncWorkers(
        val entries: List<WorkerSyncEntry>,
        val targets: List<WorkerTaskTarget>,
    ) : EngineCommand
    data class LocateWorker(val workerId: String) : EngineCommand
    data class StartCameraShowcase(val request: com.example.domain.CameraShowcaseRequest) : EngineCommand
    data object SkipCameraShowcase : EngineCommand
    data class SyncWorldManifestation(
        val sprinklerTier: Int,
        val solarTier: Int,
        val placedFurnitureIds: Set<String>,
    ) : EngineCommand
}

class GameViewModel(
    application: Application,
    private val repository: GameRepository = GameRepository(AmarGramDatabase.getInstance(application)),
    val startupGuard: StartupSafetyGuard = StartupSafetyGuard(application.applicationContext),
) : AndroidViewModel(application) {

    val inputState = TouchInputState()
    val audioManager = VillageAudioManager(application.applicationContext)
    private val customCharacterRepo = CustomCharacterRepository(application.applicationContext)
    private val hudPreferenceStore = HudPreferenceStore(application.applicationContext)
    private val snoreAudioPlayer = SnoreAudioPlayer()
    private val voiceManager = OfflineVoiceManager(
        context = application.applicationContext,
        onSpeakingChanged = { speaking ->
            _uiState.update { it.copy(isNpcSpeaking = speaking) }
        },
        onFallbackChime = {
            audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 1.08f)
        },
    )
    private val expansionBackupHelper = PreMigrationBackupHelper(application.applicationContext.filesDir)
    private val expansionRepository = ExpansionRepository(
        database = AmarGramDatabase.getInstance(application),
        backupHelper = expansionBackupHelper,
    )
    private val expansionV2Repository = ExpansionV2Repository(
        database = AmarGramDatabase.getInstance(application),
    )

    private val initialSafety = startupGuard.evaluateOnLaunch()
    private val initialInvertCameraY = hudPreferenceStore.readInvertCameraY(defaultValue = false)
    private val initialCameraSmoothing = hudPreferenceStore.readCameraSmoothing()
    private val initialHasEverPlayed = hudPreferenceStore.readHasEverPlayed()
    private val _uiState = MutableStateFlow(
        GameUiState(
            isSafeMode = initialSafety.isSafeMode,
            requiresRecoveryGate = initialSafety.requiresRecoveryGate,
            consecutiveStartupFailures = initialSafety.consecutiveFailures,
            lastCrashReport = initialSafety.lastCrashReport,
            showCrashBannerOnMenu = initialSafety.showCrashBannerOnMenu,
            hasEverPlayed = initialHasEverPlayed,
            smartCleanHud = hudPreferenceStore.readSmartCleanHud(defaultValue = true),
            npcVoiceEnabled = hudPreferenceStore.readNpcVoiceEnabled(defaultValue = true),
            invertCameraY = initialInvertCameraY,
            cameraSmoothing = initialCameraSmoothing,
        )
    )
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    private var commandHandler: ((EngineCommand) -> Unit)? = null
    private val pendingCommands = mutableListOf<EngineCommand>()
    private var capturePayloadProvider: (() -> SaveStatePayload?)? = null
    private var hasDirtyProvider: (() -> Boolean)? = null
    private var markSavedCallback: (() -> Unit)? = null
    private var capturePhotoProvider: ((PhotoFilter, Boolean, String, (Bitmap?) -> Unit) -> Unit)? = null
    private var lastObservedWeather: WeatherType = WeatherType.SUNNY
    private var lastLoadedSnapshot: LoadedSaveSnapshot? = null
    private var initJob: Job? = null
    private var dbObserversJob: Job? = null
    private var popupSeq: Long = 0L
    private var hapticSeq: Long = 0L
    private val fishingResolved = AtomicBoolean(true)
    private val farmActionInFlight = AtomicBoolean(false)
    private val liveFishingCatchGuard = AtomicBoolean(true)
    private val refuelInFlight = AtomicBoolean(false)
    private var lockedRepeatFarmAction: SubCellAction? = null
    private var lastFarmFeedbackMs: Long = 0L
    private var lastObservedDbToolId: String? = null
    private var lastObservedDbWaypointId: String? = null
    private var lastObservedDbBikeColor: String? = null
    private var lastBikeInEcoReserve: Boolean = false
    private var lastReticlePlotId: Int = -1
    private var lastReticleCellIndex: Int = -1
    private var lastReticleStatus: ReticleStatus = ReticleStatus.HIDDEN

    init {
        inputState.invertCameraY = initialInvertCameraY
        inputState.cameraSmoothing = initialCameraSmoothing
        loadInitialState()
        startDatabaseObservers()

        viewModelScope.launch {
            _uiState.map { it.overlay }.distinctUntilChanged().collectLatest { overlay ->
                val cur = _uiState.value
                if (overlay != OverlayScreen.PLAYING && (cur.isExpandedMapOpen || cur.isSmartphoneOpen || cur.isExpansionHubOpen || cur.isBonusHubOpen)) {
                    _uiState.update {
                        it.copy(
                            isExpandedMapOpen = false,
                            isSmartphoneOpen = false,
                            isExpansionHubOpen = false,
                            isBonusHubOpen = false,
                            smartphoneApp = SmartphoneApp.HOME,
                        )
                    }
                }
                val duck = when (overlay) {
                    OverlayScreen.MAIN_MENU, OverlayScreen.PLAYING, OverlayScreen.PHOTO_MODE -> AudioDuckMode.NORMAL
                    OverlayScreen.SETTINGS -> AudioDuckMode.SETTINGS_PREVIEW
                    OverlayScreen.PAUSED, OverlayScreen.ABOUT -> AudioDuckMode.PAUSED
                    OverlayScreen.INTERACT,
                    OverlayScreen.FARM_PLOT,
                    OverlayScreen.INVENTORY,
                    OverlayScreen.MARKET,
                    OverlayScreen.POND_GHAT,
                    OverlayScreen.ANIMAL_SHELTER,
                    OverlayScreen.MISSIONS,
                    OverlayScreen.NPC_DIALOGUE,
                    OverlayScreen.KITCHEN,
                    OverlayScreen.FISHING_MINIGAME -> AudioDuckMode.OVERLAY
                }
                audioManager.setDuckMode(duck)
            }
        }

        // Throttled autosave loop: never writes on every rendered frame
        viewModelScope.launch {
            while (isActive) {
                delay(VillageConstants.AUTOSAVE_INTERVAL_MS)
                val state = _uiState.value
                if (state.overlay == OverlayScreen.PLAYING && (hasDirtyProvider?.invoke() == true)) {
                    persistCurrentState(showToast = false)
                }
            }
        }

        // Throttled crop growth & moisture evaluation loop during active gameplay
        viewModelScope.launch {
            while (isActive) {
                delay(VillageConstants.GROWTH_SYNC_INTERVAL_MS)
                val state = _uiState.value
                if (state.overlay == OverlayScreen.PLAYING && state.hasActiveSave) {
                    syncGrowthFromEngine(notifyRain = true, notifyReady = true)
                }
            }
        }
    }

    private fun loadInitialState() {
        initJob?.cancel()
        initJob = viewModelScope.launch {
            try {
                val initialSettings = repository.ensureInitialized()
                inputState.sensitivity = initialSettings.controlSensitivity
                audioManager.updateVolumes(initialSettings.musicVolume, initialSettings.sfxVolume)
                val existingSave = repository.loadActiveSave()
                val customOverrides = withContext(Dispatchers.IO) {
                    customCharacterRepo.loadOverrides()
                }
                lastLoadedSnapshot = existingSave
                val initialToolId = existingSave?.player?.selectedToolId?.takeIf { it.isNotBlank() } ?: ItemIds.TOOL_HAND
                val initialSeedCrop = seedCropForTool(initialToolId) ?: CropType.RICE
                val initialWaypointId = WaypointCatalog.normalizeId(existingSave?.player?.activeWaypointId)
                val initialBike = existingSave?.bike ?: VehicleStateEntity()
                lastObservedDbToolId = existingSave?.player?.selectedToolId
                lastObservedDbWaypointId = existingSave?.player?.activeWaypointId
                lastObservedDbBikeColor = BikeColors.normalize(initialBike.colorId)
                val initialFuel = initialBike.fuelPercent.takeIf { it.isFinite() }
                    ?.coerceIn(0f, MotorbikeController.MAX_FUEL_PERCENT)
                    ?: MotorbikeController.MAX_FUEL_PERCENT
                lastBikeInEcoReserve = initialFuel <= 0f
                val stickyHasEverPlayed = hudPreferenceStore.readHasEverPlayed()
                val effectiveHasEverPlayed = stickyHasEverPlayed || existingSave != null
                if (existingSave != null && !stickyHasEverPlayed) {
                    withContext(Dispatchers.IO) { hudPreferenceStore.writeHasEverPlayedTrue() }
                }
                _uiState.update {
                    it.copy(
                        isInitialized = true,
                        startupError = null,
                        settings = initialSettings,
                        hasActiveSave = existingSave != null,
                        hasEverPlayed = it.hasEverPlayed || effectiveHasEverPlayed,
                        isInitialSaveCheckComplete = true,
                        moneyTaka = existingSave?.player?.moneyTaka ?: VillageConstants.STARTING_MONEY_TAKA,
                        energyCondition = existingSave?.player?.energyCondition ?: FarmingBalance.ENERGY_MAX,
                        selectedToolId = initialToolId,
                        selectedSeedCrop = initialSeedCrop,
                        activeWaypointId = initialWaypointId,
                        isExpandedMapOpen = false,
                        isSmartphoneOpen = false,
                        smartphoneApp = SmartphoneApp.HOME,
                        customCharacters = customOverrides,
                        bike = initialBike,
                        hud = it.hud.copy(fuelPercent = initialFuel),
                    )
                }
                dispatchEngine(EngineCommand.SetBikeSteeringMode(initialSettings.bikeSteeringMode))
                if (existingSave != null) {
                    lastObservedWeather = existingSave.world.weather
                    repository.progression.ensureSeededAndRefreshed(
                        currentDay = existingSave.world.currentDay,
                        progressionStage = existingSave.world.progressionStage,
                    )
                    expansionRepository.ensureSeededAndBackedUp(existingSave.world.currentDay)
                    dispatchEngine(EngineCommand.LoadSnapshot(existingSave, enterGameplay = false))
                } else {
                    dispatchEngine(EngineCommand.ApplyGraphics(initialSettings.graphicsQuality))
                    dispatchEngine(EngineCommand.SetCameraMode(initialSettings.cameraMode, animate = false))
                    dispatchEngine(EngineCommand.SetThirdPersonDistance(initialSettings.thirdPersonDistance))
                    dispatchEngine(EngineCommand.SyncBikeState(VehicleStateEntity()))
                }
                dispatchEngine(EngineCommand.EnterMenuOrbit)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                reportDatabaseStartupError("initial load", t)
            }
        }
    }

    private fun startDatabaseObservers() {
        dbObserversJob?.cancel()
        dbObserversJob = viewModelScope.launch {
            launch {
                repository.settingsFlow
                    .catch { reportDatabaseStartupError("settingsFlow", it) }
                    .collectLatest { settings ->
                        inputState.sensitivity = settings.controlSensitivity
                        audioManager.updateVolumes(settings.musicVolume, settings.sfxVolume)
                        dispatchEngine(EngineCommand.SetBikeSteeringMode(settings.bikeSteeringMode))
                        _uiState.update { it.copy(settings = settings) }
                    }
            }
            launch {
                repository.bikeFlow
                    .catch { reportDatabaseStartupError("bikeFlow", it) }
                    .collectLatest { bike ->
                        val dbColor = BikeColors.normalize(bike.colorId)
                        val colorChangedInDb = dbColor != lastObservedDbBikeColor
                        if (colorChangedInDb) {
                            lastObservedDbBikeColor = dbColor
                        }
                        var effectiveBike = bike
                        _uiState.update { state ->
                            effectiveBike = if (colorChangedInDb) {
                                bike.copy(colorId = dbColor)
                            } else {
                                bike.copy(colorId = BikeColors.normalize(state.bike.colorId))
                            }
                            state.copy(bike = effectiveBike)
                        }
                        lastLoadedSnapshot = lastLoadedSnapshot?.copy(bike = effectiveBike)
                    }
            }
            launch {
                repository.hasActiveSaveFlow
                    .catch { reportDatabaseStartupError("hasActiveSaveFlow", it) }
                    .collectLatest { hasSave ->
                        if (hasSave) {
                            withContext(Dispatchers.IO) { hudPreferenceStore.writeHasEverPlayedTrue() }
                        }
                        _uiState.update {
                            it.copy(
                                hasActiveSave = hasSave,
                                hasEverPlayed = it.hasEverPlayed || hasSave,
                            )
                        }
                    }
            }
            launch {
                repository.playerFlow
                    .catch { reportDatabaseStartupError("playerFlow", it) }
                    .collectLatest { player ->
                        if (player != null) {
                            val dbTool = player.selectedToolId.takeIf { it.isNotBlank() } ?: ItemIds.TOOL_HAND
                            val toolChangedInDb = dbTool != lastObservedDbToolId
                            if (toolChangedInDb) {
                                lastObservedDbToolId = dbTool
                            }
                            val dbWaypointRaw = player.activeWaypointId
                            val waypointChangedInDb = dbWaypointRaw != lastObservedDbWaypointId
                            if (waypointChangedInDb) {
                                lastObservedDbWaypointId = dbWaypointRaw
                            }
                            _uiState.update { state ->
                                val nextTool = if (toolChangedInDb) dbTool else state.selectedToolId
                                val nextSeed = seedCropForTool(nextTool) ?: state.selectedSeedCrop
                                val nextWaypoint = if (waypointChangedInDb) {
                                    WaypointCatalog.normalizeId(dbWaypointRaw)
                                } else {
                                    state.activeWaypointId
                                }
                                state.copy(
                                    moneyTaka = player.moneyTaka,
                                    energyCondition = player.energyCondition.coerceIn(0, FarmingBalance.ENERGY_MAX),
                                    selectedToolId = nextTool,
                                    selectedSeedCrop = nextSeed,
                                    activeWaypointId = nextWaypoint,
                                    lastWellRefreshDay = player.lastWellRefreshDay,
                                    wateringCanFreshCharges = player.wateringCanFreshCharges,
                                    lastMosqueRestDay = player.lastMosqueRestDay,
                                    petType = player.petType,
                                    petLastFedDay = player.petLastFedDay,
                                    petLastPetDay = player.petLastPetDay,
                                )
                            }
                            dispatchEngine(EngineCommand.SyncPetType(player.petType))
                            if (toolChangedInDb) {
                                dispatchEngine(EngineCommand.SelectTool(dbTool))
                                refreshSubCellReticle(_uiState.value)
                            }
                        }
                    }
            }
            launch {
                repository.inventoryFlow
                    .catch { reportDatabaseStartupError("inventoryFlow", it) }
                    .collectLatest { items ->
                        _uiState.update { it.copy(inventory = items) }
                        refreshSubCellReticle(_uiState.value)
                    }
            }
            launch {
                repository.cropPlotsFlow
                    .catch { reportDatabaseStartupError("cropPlotsFlow", it) }
                    .collectLatest { plots ->
                        _uiState.update { it.copy(cropPlots = plots) }
                        pushWorkersToEngine()
                        dispatchEngine(EngineCommand.SyncCropPlots(plots))
                        refreshSubCellReticle(_uiState.value)
                    }
            }
            launch {
                repository.buildingsFlow
                    .catch { reportDatabaseStartupError("buildingsFlow", it) }
                    .collectLatest { buildings ->
                        _uiState.update { it.copy(buildings = buildings) }
                        dispatchEngine(EngineCommand.SyncBuildings(buildings))
                    }
            }
            launch {
                repository.animalsFlow
                    .catch { reportDatabaseStartupError("animalsFlow", it) }
                    .collectLatest { animals ->
                        _uiState.update { it.copy(animals = animals) }
                        pushWorkersToEngine()
                        dispatchEngine(EngineCommand.SyncAnimals(animals))
                    }
            }
            launch {
                repository.missionsFlow
                    .catch { reportDatabaseStartupError("missionsFlow", it) }
                    .collectLatest { missions ->
                        _uiState.update { it.copy(missions = missions) }
                    }
            }
            launch {
                repository.recentTransactionsFlow
                    .catch { reportDatabaseStartupError("recentTransactionsFlow", it) }
                    .collectLatest { txs ->
                        _uiState.update { it.copy(recentTransactions = txs) }
                    }
            }
            launch {
                repository.npcRelationshipsFlow
                    .catch { reportDatabaseStartupError("npcRelationshipsFlow", it) }
                    .collectLatest { rels ->
                        _uiState.update { it.copy(npcRelationships = rels) }
                    }
            }
            launch {
                repository.zoneUnlocksFlow
                    .catch { reportDatabaseStartupError("zoneUnlocksFlow", it) }
                    .collectLatest { zones ->
                        _uiState.update { it.copy(zoneUnlocks = zones) }
                        syncUnlockedZonesToEngine(zones, _uiState.value.expansion.unlockedSectorIds)
                    }
            }
            launch {
                repository.buildingProgressionsFlow
                    .catch { reportDatabaseStartupError("buildingProgressionsFlow", it) }
                    .collectLatest { progs ->
                        _uiState.update { it.copy(buildingProgressions = progs) }
                    }
            }
            launch {
                repository.endlessQuestsFlow
                    .catch { reportDatabaseStartupError("endlessQuestsFlow", it) }
                    .collectLatest { quests ->
                        _uiState.update { it.copy(endlessQuests = quests) }
                    }
            }
            launch {
                repository.achievementsFlow
                    .catch { reportDatabaseStartupError("achievementsFlow", it) }
                    .collectLatest { achs ->
                        _uiState.update { it.copy(achievements = achs) }
                    }
            }
            launch {
                repository.streakStateFlow
                    .catch { reportDatabaseStartupError("streakStateFlow", it) }
                    .collectLatest { streak ->
                        _uiState.update { it.copy(streakState = streak) }
                    }
            }
            launch {
                expansionRepository.observeSnapshot()
                    .catch { reportDatabaseStartupError("expansionSnapshotFlow", it) }
                    .collectLatest { exp ->
                        _uiState.update { it.copy(expansion = exp) }
                        syncUnlockedZonesToEngine(_uiState.value.zoneUnlocks, exp.unlockedSectorIds)
                        pushWorkersToEngine()
                        dispatchEngine(
                            EngineCommand.SyncWorldManifestation(
                                sprinklerTier = exp.metaMap[com.example.domain.UtilityEnergyEngine.META_SPRINKLER_TIER]?.toIntOrNull() ?: 0,
                                solarTier = exp.metaMap[com.example.domain.UtilityEnergyEngine.META_SOLAR_TIER]?.toIntOrNull() ?: 0,
                                placedFurnitureIds = exp.placedFurniture
                                    .filter { it.isPlaced }
                                    .map { it.furnitureId }
                                    .toSet(),
                            ),
                        )
                    }
            }
        }
    }

    private fun reportDatabaseStartupError(source: String, throwable: Throwable) {
        Log.e(TAG, "Non-destructive database error during $source", throwable)
        val report = startupGuard.recordCaughtError("db:$source", throwable)
        val detail = throwable.message?.takeIf { it.isNotBlank() } ?: throwable.javaClass.simpleName
        _uiState.update { state ->
            if (state.startupError == null) {
                state.copy(startupError = detail, lastCrashReport = report)
            } else {
                state.copy(lastCrashReport = report)
            }
        }
    }

    fun retryStartupInitialization() {
        if (_uiState.value.startupError == null && _uiState.value.isInitialized) return
        _uiState.update { it.copy(startupError = null) }
        startDatabaseObservers()
        loadInitialState()
    }

    fun bindEngine(
        onCommand: (EngineCommand) -> Unit,
        capturePayload: () -> SaveStatePayload?,
        hasDirty: () -> Boolean,
        markSaved: () -> Unit,
        capturePhoto: ((PhotoFilter, Boolean, String, (Bitmap?) -> Unit) -> Unit)? = null,
    ) {
        commandHandler = onCommand
        capturePayloadProvider = capturePayload
        hasDirtyProvider = hasDirty
        markSavedCallback = markSaved
        capturePhotoProvider = capturePhoto
        val snapshot = _uiState.value
        onCommand(EngineCommand.SetSafeMode(snapshot.isSafeMode))
        var replayedSnapshot = false
        if (pendingCommands.isNotEmpty()) {
            val copy = pendingCommands.toList()
            pendingCommands.clear()
            for (cmd in copy) {
                if (cmd is EngineCommand.LoadSnapshot) replayedSnapshot = true
                onCommand(cmd)
            }
        }
        if (snapshot.isInitialized && !replayedSnapshot) {
            onCommand(EngineCommand.ApplyGraphics(snapshot.settings.graphicsQuality))
            onCommand(EngineCommand.SetCameraMode(snapshot.settings.cameraMode, animate = false))
            onCommand(EngineCommand.SetThirdPersonDistance(snapshot.settings.thirdPersonDistance))
            onCommand(EngineCommand.SetBikeSteeringMode(snapshot.settings.bikeSteeringMode))
            val saved = lastLoadedSnapshot
            if (saved != null) {
                onCommand(
                    EngineCommand.LoadSnapshot(
                        snapshot = saved.copy(settings = snapshot.settings, bike = snapshot.bike),
                        enterGameplay = snapshot.overlay != OverlayScreen.MAIN_MENU,
                    )
                )
            } else {
                onCommand(EngineCommand.SyncBikeState(snapshot.bike))
            }
            when {
                snapshot.overlay == OverlayScreen.MAIN_MENU -> onCommand(EngineCommand.EnterMenuOrbit)
                snapshot.overlay == OverlayScreen.PLAYING || snapshot.overlay.isGameplayDrawer ->
                    onCommand(EngineCommand.SetPaused(false))
                snapshot.overlay == OverlayScreen.PHOTO_MODE -> {
                    onCommand(EngineCommand.SetPaused(false))
                    onCommand(EngineCommand.SetPhotoMode(true, snapshot.photoMode.isFrozen))
                }
                else -> onCommand(EngineCommand.SetPaused(true))
            }
            if (snapshot.overlay == OverlayScreen.NPC_DIALOGUE) {
                snapshot.activeNpcId?.let { onCommand(EngineCommand.SetActiveTalkNpc(it)) }
            }
        }
        if (snapshot.cropPlots.isNotEmpty()) {
            onCommand(EngineCommand.SyncCropPlots(snapshot.cropPlots))
        }
        if (snapshot.buildings.isNotEmpty()) {
            onCommand(EngineCommand.SyncBuildings(snapshot.buildings))
        }
        onCommand(EngineCommand.SyncAnimals(snapshot.animals))
        val unlockedOnBind = ProgressionGraph.mappedZoneIdsFor(
            unlockedSectorIds = snapshot.expansion.unlockedSectorIds,
            extraUnlockedZoneIds = snapshot.zoneUnlocks.values.filter { it.isUnlocked }.map { it.zoneId }.toSet(),
        )
        onCommand(EngineCommand.SyncUnlockedZones(unlockedOnBind))
        onCommand(EngineCommand.SelectTool(snapshot.selectedToolId))
        onCommand(EngineCommand.SyncPetType(snapshot.petType))
        resetReticleCache()
        refreshSubCellReticle(snapshot)
    }

    fun unbindEngine() {
        commandHandler = null
        capturePayloadProvider = null
        hasDirtyProvider = null
        markSavedCallback = null
        capturePhotoProvider = null
    }

    fun onRendererLoadProgress(progress: Float, stage: SceneLoadStage) {
        val clamped = progress.coerceIn(0f, 1f)
        _uiState.update { state ->
            if (state.isRendererReady || state.rendererError != null) {
                state
            } else {
                state.copy(rendererLoadProgress = clamped, rendererLoadStage = stage)
            }
        }
    }

    fun onRendererReady() {
        _uiState.update {
            it.copy(
                isRendererReady = true,
                rendererLoadProgress = 1f,
                rendererLoadStage = SceneLoadStage.FINALIZING,
                rendererError = null,
                rendererUnsupportedGles = false,
            )
        }
    }

    fun onRendererError(message: String, unsupportedGles: Boolean = false) {
        val report = startupGuard.currentState().lastCrashReport
            ?: startupGuard.recordCaughtMessage("renderer", message)
        _uiState.update {
            it.copy(
                isRendererReady = false,
                rendererError = message,
                rendererUnsupportedGles = unsupportedGles,
                lastCrashReport = report,
            )
        }
    }

    fun onRendererStartupHealthy() {
        val safety = startupGuard.currentState()
        _uiState.update {
            it.copy(
                consecutiveStartupFailures = safety.consecutiveFailures,
                requiresRecoveryGate = false,
            )
        }
    }

    fun retryRenderer() {
        _uiState.update {
            it.copy(
                isRendererReady = false,
                rendererLoadProgress = 0f,
                rendererLoadStage = SceneLoadStage.PREPARING,
                rendererError = null,
                rendererUnsupportedGles = false,
                rendererRetryNonce = it.rendererRetryNonce + 1,
            )
        }
    }

    fun launchFromRecoveryGate(safeMode: Boolean) {
        val updated = if (safeMode) {
            startupGuard.enableSafeMode(keepRecoveryGateDismissed = true)
        } else {
            startupGuard.exitSafeMode()
        }
        _uiState.update {
            it.copy(
                isSafeMode = updated.isSafeMode,
                requiresRecoveryGate = false,
                consecutiveStartupFailures = updated.consecutiveFailures,
                showCrashBannerOnMenu = false,
                isRendererReady = false,
                rendererLoadProgress = 0f,
                rendererLoadStage = SceneLoadStage.PREPARING,
                rendererError = null,
                rendererUnsupportedGles = false,
                rendererRetryNonce = it.rendererRetryNonce + 1,
            )
        }
    }

    fun retryRendererInSafeMode() {
        val updated = startupGuard.enableSafeMode(keepRecoveryGateDismissed = true)
        _uiState.update {
            it.copy(
                isSafeMode = updated.isSafeMode,
                requiresRecoveryGate = false,
                consecutiveStartupFailures = updated.consecutiveFailures,
                isRendererReady = false,
                rendererLoadProgress = 0f,
                rendererLoadStage = SceneLoadStage.PREPARING,
                rendererError = null,
                rendererUnsupportedGles = false,
                rendererRetryNonce = it.rendererRetryNonce + 1,
            )
        }
    }

    fun exitSafeMode() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        val updated = startupGuard.exitSafeMode()
        _uiState.update {
            it.copy(
                isSafeMode = updated.isSafeMode,
                requiresRecoveryGate = updated.requiresRecoveryGate,
                consecutiveStartupFailures = updated.consecutiveFailures,
                showCrashBannerOnMenu = updated.showCrashBannerOnMenu,
            )
        }
        dispatchEngine(EngineCommand.SetSafeMode(false))
        dispatchEngine(EngineCommand.ApplyGraphics(_uiState.value.settings.graphicsQuality))
        emitToast(UiToast.SafeModeExited)
    }

    fun dismissCrashBanner() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        val updated = startupGuard.dismissCrashBanner()
        _uiState.update { it.copy(showCrashBannerOnMenu = updated.showCrashBannerOnMenu) }
    }

    fun clearCrashReport() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        val updated = startupGuard.clearCrashReport()
        _uiState.update {
            it.copy(
                lastCrashReport = updated.lastCrashReport,
                showCrashBannerOnMenu = updated.showCrashBannerOnMenu,
            )
        }
        emitToast(UiToast.CrashReportCleared)
    }

    fun onCrashReportCopied() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        emitToast(UiToast.CrashReportCopied)
    }

    fun onHudSnapshot(snapshot: SimulationHudSnapshot) {
        val prevWeather = lastObservedWeather
        lastObservedWeather = snapshot.weather
        _uiState.update { it.copy(hud = snapshot) }
        val current = _uiState.value
        val activeWaypoint = current.activeWaypointId
        if (activeWaypoint.isNotEmpty() && current.overlay == OverlayScreen.PLAYING) {
            if (activeWaypoint == WaypointIds.BIKE && snapshot.isRidingBike) {
                clearActiveWaypointInternal(showClearedToast = false, arrivedWaypointId = null)
            } else {
                val resolved = WaypointCatalog.resolve(
                    id = activeWaypoint,
                    playerX = snapshot.posX,
                    playerZ = snapshot.posZ,
                    bikeX = snapshot.bikeX,
                    bikeZ = snapshot.bikeZ,
                    isRidingBike = snapshot.isRidingBike,
                    activeId = activeWaypoint,
                )
                if (resolved != null && WaypointCatalog.hasArrived(resolved.distanceMeters)) {
                    clearActiveWaypointInternal(showClearedToast = false, arrivedWaypointId = activeWaypoint)
                }
            }
        }
        val nowEcoReserve = snapshot.fuelPercent.isFinite() && snapshot.fuelPercent <= 0f
        val enteredEcoReserve = nowEcoReserve &&
            !lastBikeInEcoReserve &&
            snapshot.isRidingBike &&
            current.overlay == OverlayScreen.PLAYING
        if (nowEcoReserve) {
            lastBikeInEcoReserve = true
        } else if (snapshot.fuelPercent > 1f) {
            lastBikeInEcoReserve = false
        }
        if (enteredEcoReserve) {
            emitHaptic(HapticKind.LIGHT)
            emitToast(UiToast.BikeLowFuelReserve)
        }
        refreshSubCellReticle(_uiState.value)
        if (prevWeather != WeatherType.RAINY && snapshot.weather == WeatherType.RAINY && _uiState.value.hasActiveSave) {
            viewModelScope.launch {
                syncGrowthFromEngine(notifyRain = true, notifyReady = true)
            }
        }
    }

    fun onInteractTriggered(zone: InteractableZone) {
        if (_uiState.value.overlay != OverlayScreen.PLAYING) return
        if (_uiState.value.liveFishing != null || _uiState.value.hud.isRidingBike) return
        when (zone.type) {
            InteractableType.MARKET_STALL -> openMarket()
            InteractableType.KITCHEN -> openKitchen()
            InteractableType.FUEL_PUMP -> refuelBike()
            InteractableType.TUBE_WELL -> refreshAtTubeWell(zone.x, zone.z)
            InteractableType.BENCH -> sitOnBench(zone.id)
            InteractableType.PET_COMPANION -> petCompanion()
            InteractableType.HEALTH_CLINIC -> visitHealthClinic()
            InteractableType.VILLAGER_NPC -> zone.npcId?.let { openNpcDialogue(it, playClick = false) }
            InteractableType.CROP_PLOT -> {
                val plotId = zone.plotId ?: return
                val plot = _uiState.value.cropPlots.firstOrNull { it.plotId == plotId } ?: return
                when (CropGrowthEngine.nextQuickAction(plot)) {
                    PlotQuickAction.TILL -> tillPlot(plotId)
                    PlotQuickAction.WATER -> waterPlot(plotId)
                    PlotQuickAction.HARVEST -> harvestPlot(plotId)
                    PlotQuickAction.PLANT -> {
                        // Equip an available seed tool directly instead of popping a blocking modal
                        val state = _uiState.value
                        val preferred = listOf(ItemIds.SEED_RICE, ItemIds.SEED_POTATO, ItemIds.SEED_TOMATO)
                            .firstOrNull { state.ownedQuantity(it) > 0 }
                            ?: GameCatalog.cropFor(state.selectedSeedCrop).seedItemId
                        selectTool(preferred)
                    }
                    PlotQuickAction.INSPECT -> openPlotSheet(plotId)
                }
            }
            InteractableType.POND_GHAT -> {
                if (_uiState.value.pondFishBatch?.productionReady == true) {
                    catchPondFish()
                } else {
                    openPondGhat()
                }
            }
            InteractableType.CHICKEN_SITE -> {
                val state = _uiState.value
                val built = state.buildingById(BuildingIds.CHICKEN_SHELTER)?.constructionStatus == ConstructionStatus.BUILT
                val hasReady = state.animalsInZone(AnimalZones.CHICKEN_SHELTER).any { it.productionReady }
                if (built && hasReady) {
                    collectAllAnimals(AnimalZones.CHICKEN_SHELTER)
                } else {
                    openAnimalShelter(BuildingIds.CHICKEN_SHELTER)
                }
            }
            InteractableType.COW_SITE -> {
                val state = _uiState.value
                val built = state.buildingById(BuildingIds.COW_SHED)?.constructionStatus == ConstructionStatus.BUILT
                val hasReady = state.animalsInZone(AnimalZones.COW_SHED).any { it.productionReady }
                if (built && hasReady) {
                    collectAllAnimals(AnimalZones.COW_SHED)
                } else {
                    openAnimalShelter(BuildingIds.COW_SHED)
                }
            }
            else -> {
                dispatchEngine(EngineCommand.SetPaused(true))
                _uiState.update {
                    it.copy(
                        overlay = OverlayScreen.INTERACT,
                        activeInteractable = zone,
                        isExpandedMapOpen = false,
                        isSmartphoneOpen = false,
                        smartphoneApp = SmartphoneApp.HOME,
                    )
                }
            }
        }
    }

    fun openPlotSheet(plotId: Int) {
        if (_uiState.value.overlay != OverlayScreen.PLAYING || _uiState.value.hud.isRidingBike) return
        cancelLiveFishingIfActive()
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        inputState.clearTransient()
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.FARM_PLOT,
                selectedPlotId = plotId,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
            )
        }
        viewModelScope.launch {
            syncGrowthFromEngine(notifyRain = false, notifyReady = false)
        }
    }

    fun openInventory() {
        if (_uiState.value.overlay != OverlayScreen.PLAYING || _uiState.value.hud.isRidingBike) return
        cancelLiveFishingIfActive()
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        inputState.clearTransient()
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.INVENTORY,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
            )
        }
    }

    fun openMarket() {
        if (_uiState.value.overlay != OverlayScreen.PLAYING || _uiState.value.hud.isRidingBike) return
        cancelLiveFishingIfActive()
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        inputState.clearTransient()
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.MARKET,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
            )
        }
        viewModelScope.launch {
            persistCurrentState(showToast = false)
        }
    }

    fun openPondGhat() {
        if (_uiState.value.overlay != OverlayScreen.PLAYING || _uiState.value.hud.isRidingBike) return
        cancelLiveFishingIfActive()
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        inputState.clearTransient()
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.POND_GHAT,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
            )
        }
        viewModelScope.launch {
            syncGrowthFromEngine(notifyRain = false, notifyReady = false)
        }
    }

    fun openAnimalShelter(buildingId: String) {
        if (_uiState.value.overlay != OverlayScreen.PLAYING || _uiState.value.hud.isRidingBike) return
        cancelLiveFishingIfActive()
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        inputState.clearTransient()
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.ANIMAL_SHELTER,
                selectedShelterBuildingId = buildingId,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
            )
        }
        viewModelScope.launch {
            syncGrowthFromEngine(notifyRain = false, notifyReady = false)
        }
    }

    fun openMissions() {
        if (_uiState.value.overlay != OverlayScreen.PLAYING || _uiState.value.hud.isRidingBike) return
        cancelLiveFishingIfActive()
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        inputState.clearTransient()
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.MISSIONS,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
            )
        }
    }

    fun openKitchen() {
        if (_uiState.value.overlay != OverlayScreen.PLAYING || _uiState.value.hud.isRidingBike) return
        cancelLiveFishingIfActive()
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        inputState.clearTransient()
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.KITCHEN,
                activeInteractable = null,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
            )
        }
    }

    fun openNpcDialogue(npcId: String, playClick: Boolean = true) {
        val current = _uiState.value.overlay
        if (current != OverlayScreen.PLAYING &&
            current != OverlayScreen.INTERACT &&
            current != OverlayScreen.MARKET
        ) return
        if (_uiState.value.hud.isRidingBike) return
        if (NpcCatalog.byId(npcId) == null) return
        if (playClick) audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.SetPaused(true))
        dispatchEngine(EngineCommand.SetActiveTalkNpc(npcId))
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.NPC_DIALOGUE,
                activeInteractable = null,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
                activeNpcId = npcId,
                npcDialogueTopic = DialogueTopic.GREETING,
                npcDialogueIndex = 0,
                lastGiftFeedback = null,
            )
        }
        val day = currentSimDay()
        viewModelScope.launch {
            val res = repository.villageLife.recordNpcTalk(npcId, day)
            if (res is NpcTalkResult.Success && res.pointsGained > 0) {
                emitPopup(
                    labelRes = R.string.popup_plus_hearts,
                    arg1 = formatNumberLocalized(res.pointsGained, isBengali()),
                    isGold = false,
                )
                celebrateCompletedMissions(res.completedMissionIds)
            }
        }
    }

    fun selectNpcDialogueTopic(topic: DialogueTopic) {
        if (_uiState.value.overlay != OverlayScreen.NPC_DIALOGUE) return
        if (_uiState.value.npcDialogueTopic == topic) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        _uiState.update {
            it.copy(
                npcDialogueTopic = topic,
                npcDialogueIndex = 0,
            )
        }
    }

    fun nextNpcDialogueLine() {
        if (_uiState.value.overlay != OverlayScreen.NPC_DIALOGUE) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        _uiState.update { it.copy(npcDialogueIndex = it.npcDialogueIndex + 1) }
    }

    fun openMarketFromDialogue() {
        if (_uiState.value.overlay != OverlayScreen.NPC_DIALOGUE) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        inputState.clearTransient()
        dispatchEngine(EngineCommand.SetActiveTalkNpc(null))
        dispatchEngine(EngineCommand.SetPaused(false))
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.MARKET,
                activeNpcId = null,
            )
        }
        viewModelScope.launch {
            persistCurrentState(showToast = false)
        }
    }

    fun selectTool(toolId: String) {
        val normalized = toolId.ifBlank { ItemIds.TOOL_HAND }
        val nextSeed = seedCropForTool(normalized)
        val current = _uiState.value
        if (current.selectedToolId == normalized && (nextSeed == null || current.selectedSeedCrop == nextSeed)) {
            return
        }
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 1.06f)
        emitHaptic(HapticKind.LIGHT)
        lastObservedDbToolId = normalized
        _uiState.update { state ->
            state.copy(
                selectedToolId = normalized,
                selectedSeedCrop = nextSeed ?: state.selectedSeedCrop,
            )
        }
        dispatchEngine(EngineCommand.SelectTool(normalized))
        refreshSubCellReticle(_uiState.value)
        viewModelScope.launch {
            repository.updateSelectedTool(normalized)
        }
    }

    fun cycleSeedCrop() {
        val nextCrop = when (_uiState.value.selectedSeedCrop) {
            CropType.RICE -> CropType.POTATO
            CropType.POTATO -> CropType.TOMATO
            CropType.TOMATO -> CropType.RICE
        }
        selectTool(GameCatalog.cropFor(nextCrop).seedItemId)
    }

    fun releaseFarmTool() {
        lockedRepeatFarmAction = null
    }

    fun useFarmTool(isRepeat: Boolean = false, ridgeMode: Boolean = false) {
        val state = _uiState.value
        if (state.overlay != OverlayScreen.PLAYING ||
            state.liveFishing != null ||
            state.hud.isBoating ||
            state.hud.isRidingBike
        ) {
            lockedRepeatFarmAction = null
            return
        }
        val target = state.hud.targetedSubCell ?: return
        val plot = state.cropPlots.firstOrNull { it.plotId == target.plotId } ?: return
        val seedId = GameCatalog.cropFor(state.selectedSeedCrop).seedItemId
        val hasSeed = state.ownedQuantity(seedId) > 0
        val hasFert = state.ownedQuantity(ItemIds.FERTILIZER_COMPOST) > 0

        val resolved = SubCellFarmingEngine.resolveToolAction(
            toolId = state.selectedToolId,
            selectedSeed = state.selectedSeedCrop,
            plot = plot,
            cellIndex = target.cellIndex,
            ridgeMode = ridgeMode,
            hasSeedInBag = hasSeed,
            hasFertilizerInBag = hasFert,
        )
        val action = resolved.action
        if (action == null) {
            if (!isRepeat) {
                val tilled = SubCellFarmingEngine.effectiveTilledMask(plot)
                val planted = SubCellFarmingEngine.effectivePlantedMask(plot)
                when {
                    SubCellFarmingEngine.isSeedTool(state.selectedToolId) &&
                        !hasSeed &&
                        plot.cropType == null &&
                        !plot.isReadyToHarvest &&
                        SubCellFarmingEngine.isSet(tilled, target.cellIndex) ->
                        emitThrottledFarmToast(UiToast.MissingItem(seedId))
                    state.selectedToolId == ItemIds.FERTILIZER_COMPOST &&
                        !hasFert &&
                        SubCellFarmingEngine.effectiveFertilizedMask(plot) == 0 &&
                        !plot.isReadyToHarvest &&
                        (SubCellFarmingEngine.isSet(tilled, target.cellIndex) ||
                            SubCellFarmingEngine.isSet(planted, target.cellIndex)) ->
                        emitThrottledFarmToast(UiToast.MissingItem(ItemIds.FERTILIZER_COMPOST))
                }
            }
            return
        }

        // Prevent press-and-hold tilling from immediately ridging the same cell before the player steps forward
        if (isRepeat) {
            val locked = lockedRepeatFarmAction
            if (locked != null && action != locked) return
        } else {
            lockedRepeatFarmAction = action
        }

        if (!farmActionInFlight.compareAndSet(false, true)) return
        val (nowMin, raining) = currentSimClock()
        val chosenCrop = resolved.cropType
        val wasFertilized = plot.isFertilized

        viewModelScope.launch {
            try {
                when (
                    val res = repository.farming.performSubCellAction(
                        plotId = target.plotId,
                        cellIndex = target.cellIndex,
                        action = action,
                        cropType = chosenCrop,
                        nowGameMinute = nowMin,
                        isRaining = raining,
                    )
                ) {
                    is FarmActionResult.Success -> {
                        dispatchEngine(
                            EngineCommand.PlayActionAnim(
                                anim = SubCellFarmingEngine.animationFor(action),
                                durationSec = 0.34f,
                                targetX = target.worldX,
                                targetZ = target.worldZ,
                            )
                        )
                        val fx = when (action) {
                            SubCellAction.WATER -> FxBurstType.SPLASH
                            SubCellAction.HARVEST -> FxBurstType.SPARKLE
                            SubCellAction.TILL,
                            SubCellAction.RIDGE,
                            SubCellAction.PLANT,
                            SubCellAction.FERTILIZE -> FxBurstType.DIRT
                        }
                        dispatchEngine(
                            EngineCommand.SpawnFxBurst(
                                type = fx,
                                x = target.worldX,
                                y = target.worldY + 0.08f,
                                z = target.worldZ,
                            )
                        )
                        val pitch = 0.94f + (res.completedCellCount.coerceIn(1, SubCellFarmingEngine.CELL_COUNT) - 1) * 0.032f
                        val cue = when (action) {
                            SubCellAction.WATER -> AudioCue.SFX_FARM_WATER
                            SubCellAction.HARVEST -> AudioCue.SFX_FARM_HARVEST
                            SubCellAction.TILL,
                            SubCellAction.RIDGE,
                            SubCellAction.PLANT,
                            SubCellAction.FERTILIZE -> AudioCue.SFX_FARM_DIG
                        }
                        audioManager.triggerCue(cue, pitchMultiplier = pitch)

                        val haptic = when {
                            action == SubCellAction.HARVEST && res.isPlotCompleted -> HapticKind.REWARD
                            res.isPlotCompleted -> HapticKind.CONFIRM
                            else -> HapticKind.LIGHT
                        }
                        emitHaptic(haptic)

                        val harvestedCrop = res.harvestedCrop
                        if (action == SubCellAction.HARVEST && harvestedCrop != null && res.harvestedQuantity > 0) {
                            emitPopup(
                                labelRes = R.string.popup_plus_item,
                                arg1 = formatNumberLocalized(res.harvestedQuantity, isBengali()),
                                arg2 = GameCatalog.cropFor(harvestedCrop).cropItemId,
                                isGold = res.isPlotCompleted || res.ridgeBonusApplied,
                            )
                        }

                        if (res.isPlotCompleted) {
                            when (action) {
                                SubCellAction.TILL -> emitToast(UiToast.PlotTilled)
                                SubCellAction.RIDGE -> emitToast(UiToast.PlotRidged)
                                SubCellAction.PLANT -> chosenCrop?.let { emitToast(UiToast.PlotPlanted(it)) }
                                SubCellAction.WATER -> emitToast(UiToast.PlotWatered)
                                SubCellAction.FERTILIZE -> emitToast(UiToast.PlotFertilized)
                                SubCellAction.HARVEST -> {
                                    if (res.ridgeBonusApplied) {
                                        emitToast(UiToast.PotatoRidgeBonus)
                                    } else if (harvestedCrop != null) {
                                        val def = GameCatalog.cropFor(harvestedCrop)
                                        val totalYield = def.baseYield +
                                            if (wasFertilized) def.fertilizedBonusYield else 0
                                        emitToast(UiToast.PlotHarvested(harvestedCrop, totalYield))
                                    }
                                    repository.progression.recordMetric(QuestMetricTypes.HARVEST, 1L)
                                }
                            }
                        }
                        celebrateCompletedMissions(res.completedMissionIds)
                    }
                    is FarmActionResult.InsufficientEnergy -> {
                        if (!isRepeat) emitThrottledFarmToast(UiToast.LowEnergy(res.required))
                    }
                    is FarmActionResult.MissingItem -> {
                        if (!isRepeat) emitThrottledFarmToast(UiToast.MissingItem(res.itemId))
                    }
                    else -> Unit
                }
            } finally {
                farmActionInFlight.set(false)
            }
        }
    }

    /**
     * Hold-to-sweep farming: applies the active tool action across all remaining eligible
     * sub-cells (up to 6) of the targeted plot in one atomic Room transaction.
     */
    fun useFarmToolWholePlot(ridgeMode: Boolean = false) {
        val state = _uiState.value
        if (state.overlay != OverlayScreen.PLAYING ||
            state.liveFishing != null ||
            state.hud.isBoating ||
            state.hud.isRidingBike
        ) {
            lockedRepeatFarmAction = null
            return
        }
        val target = state.hud.targetedSubCell ?: return
        val plot = state.cropPlots.firstOrNull { it.plotId == target.plotId } ?: return
        val seedId = GameCatalog.cropFor(state.selectedSeedCrop).seedItemId
        val hasSeed = state.ownedQuantity(seedId) > 0
        val hasFert = state.ownedQuantity(ItemIds.FERTILIZER_COMPOST) > 0

        val resolved = SubCellFarmingEngine.resolveToolAction(
            toolId = state.selectedToolId,
            selectedSeed = state.selectedSeedCrop,
            plot = plot,
            cellIndex = target.cellIndex,
            ridgeMode = ridgeMode,
            hasSeedInBag = hasSeed,
            hasFertilizerInBag = hasFert,
        )
        val action = resolved.action ?: return
        val chosenCrop = resolved.cropType

        if (!farmActionInFlight.compareAndSet(false, true)) return
        val (nowMin, raining) = currentSimClock()
        lockedRepeatFarmAction = null

        viewModelScope.launch {
            try {
                when (
                    val res = repository.farming.performWholePlotAction(
                        plotId = target.plotId,
                        action = action,
                        cropType = chosenCrop,
                        nowGameMinute = nowMin,
                        isRaining = raining,
                    )
                ) {
                    is BulkPlotActionResult.Success -> {
                        dispatchEngine(
                            EngineCommand.PlayActionAnim(
                                anim = SubCellFarmingEngine.animationFor(action),
                                durationSec = 0.52f,
                                targetX = target.worldX,
                                targetZ = target.worldZ,
                            )
                        )
                        val fx = when (action) {
                            SubCellAction.WATER -> FxBurstType.SPLASH
                            SubCellAction.HARVEST -> FxBurstType.SPARKLE
                            SubCellAction.TILL,
                            SubCellAction.RIDGE,
                            SubCellAction.PLANT,
                            SubCellAction.FERTILIZE -> FxBurstType.DIRT
                        }
                        val offsets = listOf(
                            -0.45f to -0.30f,
                            0.45f to -0.30f,
                            -0.45f to 0.30f,
                            0.45f to 0.30f,
                        )
                        val burstCount = res.cellsAppliedNow.coerceIn(1, offsets.size)
                        for (i in 0 until burstCount) {
                            val (ox, oz) = offsets[i]
                            dispatchEngine(
                                EngineCommand.SpawnFxBurst(
                                    type = fx,
                                    x = target.worldX + ox,
                                    y = target.worldY + 0.08f,
                                    z = target.worldZ + oz,
                                )
                            )
                        }
                        val cue = when (action) {
                            SubCellAction.WATER -> AudioCue.SFX_FARM_WATER
                            SubCellAction.HARVEST -> AudioCue.SFX_FARM_HARVEST
                            SubCellAction.TILL,
                            SubCellAction.RIDGE,
                            SubCellAction.PLANT,
                            SubCellAction.FERTILIZE -> AudioCue.SFX_FARM_DIG
                        }
                        audioManager.triggerCue(cue, pitchMultiplier = 1.08f)
                        emitHaptic(
                            when {
                                action == SubCellAction.HARVEST && res.isPlotCompleted -> HapticKind.REWARD
                                res.isPlotCompleted -> HapticKind.CONFIRM
                                else -> HapticKind.LIGHT
                            }
                        )

                        val harvestedCrop = res.harvestedCrop
                        if (action == SubCellAction.HARVEST && harvestedCrop != null && res.harvestedQuantity > 0) {
                            emitPopup(
                                labelRes = R.string.popup_plus_item,
                                arg1 = formatNumberLocalized(res.harvestedQuantity, isBengali()),
                                arg2 = GameCatalog.cropFor(harvestedCrop).cropItemId,
                                isGold = res.isPlotCompleted || res.ridgeBonusApplied,
                            )
                            emitToast(
                                UiToast.BulkPlotHarvested(
                                    cropType = harvestedCrop,
                                    quantity = res.harvestedQuantity,
                                    completedCount = res.completedCellCount,
                                    ridgeBonus = res.ridgeBonusApplied,
                                    stopReason = res.stoppedReason,
                                )
                            )
                            if (res.isPlotCompleted) {
                                repository.progression.recordMetric(QuestMetricTypes.HARVEST, 1L)
                                expansionRepository.grantXp(XpRewards.HARVEST_CROP)
                            }
                        } else if (res.stoppedReason != BulkStopReason.NONE) {
                            emitToast(UiToast.BulkPlotPartial(res.completedCellCount, res.stoppedReason))
                        } else if (action == SubCellAction.PLANT && chosenCrop != null) {
                            emitToast(UiToast.BulkPlotPlanted(chosenCrop, res.completedCellCount))
                        } else {
                            emitToast(UiToast.BulkPlotDone(action, res.completedCellCount))
                        }
                        celebrateCompletedMissions(res.completedMissionIds)
                    }
                    is BulkPlotActionResult.InsufficientEnergy ->
                        emitThrottledFarmToast(UiToast.LowEnergy(res.required))
                    is BulkPlotActionResult.MissingItem ->
                        emitThrottledFarmToast(UiToast.MissingItem(res.itemId))
                    else -> Unit
                }
            } finally {
                farmActionInFlight.set(false)
            }
        }
    }

    fun tillPlot(plotId: Int) {
        val (nowMin, raining) = currentSimClock()
        viewModelScope.launch {
            when (val res = repository.farming.tillPlot(plotId, nowMin, raining)) {
                is FarmActionResult.Success -> {
                    dispatchEngine(EngineCommand.PlayInteractAnim)
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.DIRT))
                    audioManager.triggerCue(AudioCue.SFX_FARM_DIG)
                    emitHaptic(HapticKind.LIGHT)
                    emitToast(UiToast.PlotTilled)
                }
                is FarmActionResult.InsufficientEnergy -> emitToast(UiToast.LowEnergy(res.required))
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun plantCrop(plotId: Int, cropType: CropType) {
        val (nowMin, raining) = currentSimClock()
        viewModelScope.launch {
            when (val res = repository.farming.plantCrop(plotId, cropType, nowMin, raining)) {
                is FarmActionResult.Success -> {
                    dispatchEngine(EngineCommand.PlayInteractAnim)
                    audioManager.triggerCue(AudioCue.SFX_FARM_DIG)
                    emitToast(UiToast.PlotPlanted(cropType))
                }
                is FarmActionResult.InsufficientEnergy -> emitToast(UiToast.LowEnergy(res.required))
                is FarmActionResult.MissingItem -> emitToast(UiToast.MissingItem(res.itemId))
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun waterPlot(plotId: Int) {
        val (nowMin, _) = currentSimClock()
        viewModelScope.launch {
            when (val res = repository.farming.waterPlot(plotId, nowMin)) {
                is FarmActionResult.Success -> {
                    dispatchEngine(EngineCommand.PlayInteractAnim)
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPLASH))
                    audioManager.triggerCue(AudioCue.SFX_FARM_WATER)
                    emitHaptic(HapticKind.LIGHT)
                    emitToast(UiToast.PlotWatered)
                }
                is FarmActionResult.InsufficientEnergy -> emitToast(UiToast.LowEnergy(res.required))
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun fertilizePlot(plotId: Int) {
        val (nowMin, raining) = currentSimClock()
        viewModelScope.launch {
            when (val res = repository.farming.fertilizePlot(plotId, nowMin, raining)) {
                is FarmActionResult.Success -> {
                    dispatchEngine(EngineCommand.PlayInteractAnim)
                    audioManager.triggerCue(AudioCue.SFX_FARM_DIG)
                    emitToast(UiToast.PlotFertilized)
                }
                is FarmActionResult.InsufficientEnergy -> emitToast(UiToast.LowEnergy(res.required))
                is FarmActionResult.MissingItem -> emitToast(UiToast.MissingItem(res.itemId))
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun harvestPlot(plotId: Int) {
        val (nowMin, raining) = currentSimClock()
        viewModelScope.launch {
            when (val res = repository.farming.harvestPlot(plotId, nowMin, raining)) {
                is FarmActionResult.Success -> {
                    dispatchEngine(EngineCommand.PlayInteractAnim)
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPARKLE))
                    audioManager.triggerCue(AudioCue.SFX_FARM_HARVEST)
                    emitHaptic(HapticKind.REWARD)
                    val crop = res.harvestedCrop
                    if (crop != null && res.harvestedQuantity > 0) {
                        emitPopup(
                            labelRes = R.string.popup_plus_item,
                            arg1 = formatNumberLocalized(res.harvestedQuantity, isBengali()),
                            arg2 = GameCatalog.cropFor(crop).cropItemId,
                            isGold = true,
                        )
                        emitToast(UiToast.PlotHarvested(crop, res.harvestedQuantity))
                    }
                    repository.progression.recordMetric(QuestMetricTypes.HARVEST, 1L)
                    expansionRepository.grantXp(XpRewards.HARVEST_CROP)
                    celebrateCompletedMissions(res.completedMissionIds)
                }
                is FarmActionResult.InsufficientEnergy -> emitToast(UiToast.LowEnergy(res.required))
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun uprootPlot(plotId: Int) {
        val (nowMin, _) = currentSimClock()
        viewModelScope.launch {
            when (val res = repository.farming.uprootPlot(plotId, nowMin)) {
                is FarmActionResult.Success -> {
                    dispatchEngine(EngineCommand.PlayInteractAnim)
                    audioManager.triggerCue(AudioCue.SFX_FARM_DIG)
                    emitToast(UiToast.PlotCleared)
                }
                is FarmActionResult.InsufficientEnergy -> emitToast(UiToast.LowEnergy(res.required))
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun buyMarketItem(itemId: String, quantity: Int) {
        val def = GameCatalog.findItem(itemId) ?: return
        val buyPrice = def.buyPrice ?: return
        val effectiveBuyPrice = SeasonCalendar.effectiveBuyPrice(def.category, buyPrice, currentSimDay())
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            when (
                val res = repository.buyItem(
                    itemId = def.itemId,
                    itemNameKey = def.nameKey,
                    category = def.category,
                    quantity = quantity,
                    unitBuyPrice = effectiveBuyPrice,
                    unitSellPrice = def.sellPrice,
                    maxOwned = def.maxOwned,
                )
            ) {
                is EconomyResult.Success -> emitToast(UiToast.Bought(def.itemId, quantity, res.totalAmount))
                is EconomyResult.InsufficientFunds -> emitToast(UiToast.InsufficientFunds(res.required))
                EconomyResult.AlreadyOwned -> emitToast(UiToast.AlreadyOwned)
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun sellInventoryItem(itemId: String, quantity: Int) {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            when (val res = repository.sellItem(itemId = itemId, quantity = quantity)) {
                is EconomyResult.Success -> {
                    emitPopup(
                        labelRes = R.string.popup_plus_taka,
                        arg1 = formatNumberLocalized(res.totalAmount, isBengali()),
                        isGold = true,
                    )
                    emitHaptic(HapticKind.CONFIRM)
                    emitToast(UiToast.Sold(itemId, quantity, res.totalAmount))
                    repository.progression.recordMetric(QuestMetricTypes.SELL_GOODS, quantity.toLong())
                    expansionRepository.grantXp(XpRewards.SELL_ORDER)
                    celebrateCompletedMissions(res.completedMissionIds)
                }
                EconomyResult.NotSellable -> emitToast(UiToast.NotSellable)
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun buyTeaAtStall() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            persistCurrentState(showToast = false)
            when (val res = repository.buyTeaAtStall()) {
                is EconomyResult.Success -> {
                    dispatchEngine(EngineCommand.PlayActionAnim(CharacterActionAnim.WAVE, 0.45f))
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPARKLE))
                    emitToast(UiToast.TeaPurchased)
                }
                EconomyResult.EnergyFull -> emitToast(UiToast.EnergyFull)
                is EconomyResult.InsufficientFunds -> emitToast(UiToast.InsufficientFunds(res.required))
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun stockPondFingerlings() {
        val (nowMin, _) = currentSimClock()
        viewModelScope.launch {
            when (val res = repository.homestead.stockPondFingerlings(nowMin)) {
                is LivestockActionResult.Success -> {
                    dispatchEngine(EngineCommand.PlayInteractAnim)
                    audioManager.triggerCue(AudioCue.SFX_WATER_SPLASH)
                    emitToast(UiToast.FishStocked(res.produceQuantity))
                    celebrateCompletedMissions(res.completedMissionIds)
                }
                else -> emitLivestockError(res)
            }
        }
    }

    fun feedPondFish() {
        val (nowMin, _) = currentSimClock()
        viewModelScope.launch {
            when (val res = repository.homestead.feedPondFish(nowMin)) {
                is LivestockActionResult.Success -> {
                    val fx = AnimalAndFishRenderer.POND_FEED_X
                    val fz = AnimalAndFishRenderer.POND_FEED_Z
                    dispatchEngine(EngineCommand.PlayActionAnim(CharacterActionAnim.SEED_SOW, 0.55f, fx, fz))
                    dispatchEngine(EngineCommand.TriggerFishFeed(fx, fz))
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPLASH, fx, VillageTerrainMath.POND_WATER_Y + 0.08f, fz))
                    audioManager.triggerCue(AudioCue.SFX_FEED_SCATTER)
                    audioManager.triggerCue(AudioCue.SFX_WATER_SPLASH)
                    emitToast(UiToast.FishFed)
                }
                else -> emitLivestockError(res)
            }
        }
    }

    fun catchPondFish() {
        val (nowMin, _) = currentSimClock()
        viewModelScope.launch {
            when (val res = repository.homestead.catchPondFish(nowMin)) {
                is LivestockActionResult.Success -> {
                    dispatchEngine(EngineCommand.PlayInteractAnim)
                    audioManager.triggerCue(AudioCue.SFX_WATER_SPLASH)
                    audioManager.triggerCue(AudioCue.SFX_FARM_HARVEST)
                    emitToast(UiToast.FishCaught(res.produceQuantity))
                    repository.progression.recordMetric(QuestMetricTypes.CATCH_FISH, 1L)
                    expansionRepository.grantXp(XpRewards.CATCH_FISH)
                    celebrateCompletedMissions(res.completedMissionIds)
                }
                else -> emitLivestockError(res)
            }
        }
    }

    fun buyAnimal(animalType: AnimalType) {
        val (nowMin, _) = currentSimClock()
        viewModelScope.launch {
            when (val res = repository.homestead.buyAnimal(animalType, nowMin)) {
                is LivestockActionResult.Success -> {
                    triggerAnimalCue(animalType)
                    emitToast(UiToast.AnimalBought(animalType))
                    celebrateCompletedMissions(res.completedMissionIds)
                }
                else -> emitLivestockError(res)
            }
        }
    }

    fun feedAnimal(animalId: Long) {
        val (nowMin, _) = currentSimClock()
        val animal = _uiState.value.animals.firstOrNull { it.animalId == animalId }
        val animalType = animal?.animalType
        val zoneId = animal?.zoneId ?: if (animalType == AnimalType.COW) AnimalZones.COW_SHED else AnimalZones.CHICKEN_SHELTER
        viewModelScope.launch {
            when (val res = repository.homestead.feedAnimal(animalId, nowMin)) {
                is LivestockActionResult.Success -> {
                    val isCow = animalType == AnimalType.COW || zoneId == AnimalZones.COW_SHED
                    val fx = if (isCow) AnimalAndFishRenderer.COW_FEED_X else AnimalAndFishRenderer.POULTRY_FEED_X
                    val fz = if (isCow) AnimalAndFishRenderer.COW_FEED_Z else AnimalAndFishRenderer.POULTRY_FEED_Z
                    dispatchEngine(EngineCommand.PlayActionAnim(CharacterActionAnim.SEED_SOW, 0.55f, fx, fz))
                    dispatchEngine(EngineCommand.TriggerFlockFeed(zoneId, fx, fz))
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.HEART, fx, 0.65f, fz))
                    audioManager.triggerCue(AudioCue.SFX_FEED_SCATTER)
                    animalType?.let(::triggerAnimalCue)
                    emitToast(UiToast.AnimalsFed(res.affectedCount))
                    repository.progression.recordMetric(QuestMetricTypes.FEED_ANIMALS, res.affectedCount.toLong())
                }
                else -> emitLivestockError(res)
            }
        }
    }

    fun feedAllAnimals(zoneId: String) {
        val (nowMin, _) = currentSimClock()
        viewModelScope.launch {
            when (val res = repository.homestead.feedAllInZone(zoneId, nowMin)) {
                is LivestockActionResult.Success -> {
                    val isCow = zoneId == AnimalZones.COW_SHED
                    val fx = if (isCow) AnimalAndFishRenderer.COW_FEED_X else AnimalAndFishRenderer.POULTRY_FEED_X
                    val fz = if (isCow) AnimalAndFishRenderer.COW_FEED_Z else AnimalAndFishRenderer.POULTRY_FEED_Z
                    dispatchEngine(EngineCommand.PlayActionAnim(CharacterActionAnim.SEED_SOW, 0.55f, fx, fz))
                    dispatchEngine(EngineCommand.TriggerFlockFeed(zoneId, fx, fz))
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.HEART, fx, 0.65f, fz))
                    audioManager.triggerCue(AudioCue.SFX_FEED_SCATTER)
                    val cue = if (isCow) {
                        AudioCue.SFX_ANIMAL_COW
                    } else {
                        val poultry = _uiState.value.animalsInZone(zoneId)
                        val hasDuck = poultry.any { it.animalType == AnimalType.DUCK }
                        val hasChicken = poultry.any { it.animalType == AnimalType.CHICKEN }
                        when {
                            hasDuck && !hasChicken -> AudioCue.SFX_ANIMAL_DUCK
                            hasDuck && hasChicken && (_uiState.value.toastCounter % 2 == 1) -> AudioCue.SFX_ANIMAL_DUCK
                            else -> AudioCue.SFX_ANIMAL_CHICKEN
                        }
                    }
                    audioManager.triggerCue(cue)
                    emitToast(UiToast.AnimalsFed(res.affectedCount))
                    repository.progression.recordMetric(QuestMetricTypes.FEED_ANIMALS, res.affectedCount.toLong())
                }
                else -> emitLivestockError(res)
            }
        }
    }

    fun collectAnimal(animalId: Long) {
        val (nowMin, _) = currentSimClock()
        val animalType = _uiState.value.animals.firstOrNull { it.animalId == animalId }?.animalType
        viewModelScope.launch {
            when (val res = repository.homestead.collectAnimal(animalId, nowMin)) {
                is LivestockActionResult.Success -> {
                    audioManager.triggerCue(AudioCue.SFX_FARM_HARVEST)
                    if (animalType == AnimalType.COW) {
                        dispatchEngine(EngineCommand.ShowHeldProp(HeldToolRenderer.KEY_MILK_PAIL, 1.8f))
                        dispatchEngine(
                            EngineCommand.PlayActionAnim(
                                CharacterActionAnim.CROUCH,
                                0.6f,
                                AnimalAndFishRenderer.COW_FEED_X,
                                AnimalAndFishRenderer.COW_FEED_Z,
                            ),
                        )
                        dispatchEngine(
                            EngineCommand.SpawnFxBurst(
                                FxBurstType.SPARKLE,
                                AnimalAndFishRenderer.COW_FEED_X,
                                0.75f,
                                AnimalAndFishRenderer.COW_FEED_Z,
                            ),
                        )
                        audioManager.triggerCue(AudioCue.SFX_MILK_POUR)
                        emitToast(UiToast.MilkCollected(res.produceQuantity))
                    } else {
                        dispatchEngine(EngineCommand.ShowHeldProp(HeldToolRenderer.KEY_EGG_BASKET, 1.8f))
                        dispatchEngine(
                            EngineCommand.PlayActionAnim(
                                CharacterActionAnim.CROUCH,
                                0.55f,
                                AnimalAndFishRenderer.POULTRY_FEED_X,
                                AnimalAndFishRenderer.POULTRY_FEED_Z,
                            ),
                        )
                        dispatchEngine(
                            EngineCommand.SpawnFxBurst(
                                FxBurstType.SPARKLE,
                                AnimalAndFishRenderer.POULTRY_FEED_X,
                                0.55f,
                                AnimalAndFishRenderer.POULTRY_FEED_Z,
                            ),
                        )
                        emitToast(UiToast.EggsCollected(res.produceQuantity))
                    }
                    celebrateCompletedMissions(res.completedMissionIds)
                    val collectMetric = if (animalType == AnimalType.COW) QuestMetricTypes.COLLECT_MILK else QuestMetricTypes.COLLECT_EGG
                    repository.progression.recordMetric(collectMetric, res.affectedCount.toLong())
                }
                else -> emitLivestockError(res)
            }
        }
    }

    fun collectAllAnimals(zoneId: String) {
        val (nowMin, _) = currentSimClock()
        viewModelScope.launch {
            when (val res = repository.homestead.collectAllInZone(zoneId, nowMin)) {
                is LivestockActionResult.Success -> {
                    audioManager.triggerCue(AudioCue.SFX_FARM_HARVEST)
                    if (zoneId == AnimalZones.COW_SHED) {
                        dispatchEngine(EngineCommand.ShowHeldProp(HeldToolRenderer.KEY_MILK_PAIL, 1.8f))
                        dispatchEngine(
                            EngineCommand.PlayActionAnim(
                                CharacterActionAnim.CROUCH,
                                0.6f,
                                AnimalAndFishRenderer.COW_FEED_X,
                                AnimalAndFishRenderer.COW_FEED_Z,
                            ),
                        )
                        dispatchEngine(
                            EngineCommand.SpawnFxBurst(
                                FxBurstType.SPARKLE,
                                AnimalAndFishRenderer.COW_FEED_X,
                                0.75f,
                                AnimalAndFishRenderer.COW_FEED_Z,
                            ),
                        )
                        audioManager.triggerCue(AudioCue.SFX_MILK_POUR)
                        emitToast(UiToast.MilkCollected(res.produceQuantity))
                    } else {
                        dispatchEngine(EngineCommand.ShowHeldProp(HeldToolRenderer.KEY_EGG_BASKET, 1.8f))
                        dispatchEngine(
                            EngineCommand.PlayActionAnim(
                                CharacterActionAnim.CROUCH,
                                0.55f,
                                AnimalAndFishRenderer.POULTRY_FEED_X,
                                AnimalAndFishRenderer.POULTRY_FEED_Z,
                            ),
                        )
                        dispatchEngine(
                            EngineCommand.SpawnFxBurst(
                                FxBurstType.SPARKLE,
                                AnimalAndFishRenderer.POULTRY_FEED_X,
                                0.55f,
                                AnimalAndFishRenderer.POULTRY_FEED_Z,
                            ),
                        )
                        emitToast(UiToast.EggsCollected(res.produceQuantity))
                    }
                    celebrateCompletedMissions(res.completedMissionIds)
                    val collectMetric = if (zoneId == AnimalZones.COW_SHED) QuestMetricTypes.COLLECT_MILK else QuestMetricTypes.COLLECT_EGG
                    repository.progression.recordMetric(collectMetric, res.affectedCount.toLong())
                }
                else -> emitLivestockError(res)
            }
        }
    }

    fun upgradeOrBuildBuilding(buildingId: String) {
        viewModelScope.launch {
            when (val res = repository.homestead.upgradeOrBuildBuilding(buildingId)) {
                is BuildingActionResult.Success -> {
                    audioManager.triggerCue(AudioCue.SFX_FARM_HARVEST)
                    dispatchEngine(EngineCommand.PlayActionAnim(CharacterActionAnim.HOE_CHOP, 0.55f))
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPARKLE))
                    if (res.isNewConstruction) {
                        emitToast(UiToast.BuildingConstructed(buildingId))
                    } else {
                        emitToast(UiToast.BuildingUpgraded(buildingId, res.building.upgradeLevel))
                    }
                    celebrateCompletedMissions(res.completedMissionIds)
                    repository.progression.recordMetric(QuestMetricTypes.UPGRADE_BUILDING, 1L)
                    delay(150L)
                    persistCurrentState(showToast = false)
                }
                is BuildingActionResult.InsufficientFunds -> emitToast(UiToast.InsufficientFunds(res.required))
                is BuildingActionResult.MissingMaterials -> emitToast(UiToast.MissingMaterials)
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun expandBuilding(buildingId: String) {
        viewModelScope.launch {
            when (val res = repository.progression.expandBuilding(buildingId)) {
                is ExpansionResult.Success -> {
                    audioManager.triggerCue(AudioCue.SFX_FARM_HARVEST)
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPARKLE))
                    emitHaptic(HapticKind.REWARD)
                    emitToast(UiToast.BuildingExpanded(res.buildingId, res.expansionLevel))
                    persistCurrentState(showToast = false)
                }
                is ExpansionResult.InsufficientFunds -> emitToast(UiToast.InsufficientFunds(res.required))
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun ascendPrestige(buildingId: String) {
        viewModelScope.launch {
            when (val res = repository.progression.ascendPrestige(buildingId)) {
                is PrestigeResult.Success -> {
                    audioManager.triggerCue(AudioCue.SFX_FARM_HARVEST)
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPARKLE))
                    emitPopup(
                        labelRes = R.string.popup_plus_taka,
                        arg1 = formatNumberLocalized(res.bonusTaka, isBengali()),
                        isGold = true,
                    )
                    emitHaptic(HapticKind.REWARD)
                    emitToast(UiToast.BuildingPrestiged(res.buildingId, res.prestigeStars, res.bonusTaka))
                    persistCurrentState(showToast = false)
                }
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun claimEndlessQuest(questId: String) {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            when (val res = repository.progression.claimEndlessQuest(questId)) {
                is QuestClaimResult.Success -> {
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPARKLE))
                    audioManager.triggerCue(AudioCue.SFX_FARM_HARVEST)
                    emitPopup(
                        labelRes = R.string.popup_plus_taka,
                        arg1 = formatNumberLocalized(res.rewardTaka, isBengali()),
                        isGold = true,
                    )
                    emitHaptic(HapticKind.REWARD)
                    emitToast(UiToast.EndlessQuestClaimed(res.rewardTaka))
                }
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun claimAchievementTier(achievementId: String) {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            when (val res = repository.progression.claimAchievementTier(achievementId)) {
                is AchievementClaimResult.Success -> {
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPARKLE))
                    audioManager.triggerCue(AudioCue.SFX_FARM_HARVEST)
                    emitPopup(
                        labelRes = R.string.popup_plus_taka,
                        arg1 = formatNumberLocalized(res.rewardTaka, isBengali()),
                        isGold = true,
                    )
                    emitHaptic(HapticKind.REWARD)
                    emitToast(UiToast.AchievementClaimed(res.achievementId, res.newTier, res.rewardTaka))
                }
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun claimDailyStreak() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            when (val res = repository.progression.claimDailyStreak()) {
                is StreakClaimResult.Success -> {
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPARKLE))
                    audioManager.triggerCue(AudioCue.SFX_FARM_HARVEST)
                    emitPopup(
                        labelRes = R.string.popup_plus_taka,
                        arg1 = formatNumberLocalized(res.rewardTaka, isBengali()),
                        isGold = true,
                    )
                    emitHaptic(HapticKind.REWARD)
                    emitToast(UiToast.StreakClaimed(res.streakDays, res.rewardTaka))
                }
                StreakClaimResult.AlreadyClaimedToday -> emitToast(UiToast.StreakAlreadyClaimed)
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun unlockZone(zoneId: String) {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            when (val res = repository.progression.unlockZone(zoneId)) {
                is ZoneUnlockResult.Success -> {
                    val refreshedZones = _uiState.value.zoneUnlocks.values
                        .filter { it.isUnlocked }
                        .map { it.zoneId }
                        .toSet() + res.zoneId
                    val refreshedUnlocked = ProgressionGraph.mappedZoneIdsFor(
                        unlockedSectorIds = _uiState.value.expansion.unlockedSectorIds,
                        extraUnlockedZoneIds = refreshedZones,
                    )
                    dispatchEngine(EngineCommand.SyncUnlockedZones(refreshedUnlocked))
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPARKLE))
                    audioManager.triggerCue(AudioCue.SFX_FARM_HARVEST)
                    emitHaptic(HapticKind.REWARD)
                    emitToast(UiToast.ZoneUnlocked(res.zoneId))
                    persistCurrentState(showToast = false)
                }
                is ZoneUnlockResult.HouseLevelRequired -> emitToast(UiToast.ZoneRequiresHouseLevel(zoneId, res.requiredLevel))
                is ZoneUnlockResult.InsufficientFunds -> emitToast(UiToast.InsufficientFunds(res.required))
                ZoneUnlockResult.AlreadyUnlocked -> emitToast(UiToast.ZoneAlreadyUnlocked)
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun visitHealthClinic() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            _uiState.update { it.copy(energyCondition = FarmingBalance.ENERGY_MAX) }
            dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPARKLE))
            emitHaptic(HapticKind.REWARD)
            emitToast(UiToast.ClinicRestored)
            persistCurrentState(showToast = false)
        }
    }

    fun claimMission(missionId: String) {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            when (val res = repository.homestead.claimMission(missionId)) {
                is MissionClaimResult.Success -> {
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPARKLE))
                    audioManager.triggerCue(AudioCue.SFX_FARM_HARVEST)
                    emitPopup(
                        labelRes = R.string.popup_plus_taka,
                        arg1 = formatNumberLocalized(res.rewardTaka, isBengali()),
                        isGold = true,
                    )
                    emitHaptic(HapticKind.REWARD)
                    emitToast(UiToast.MissionClaimed(res.rewardTaka))
                }
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun cookRecipe(recipeId: String) {
        viewModelScope.launch {
            when (val res = repository.villageLife.cookRecipe(recipeId)) {
                is CookingResult.Success -> {
                    audioManager.triggerCue(AudioCue.SFX_FARM_HARVEST)
                    dispatchEngine(EngineCommand.PlayActionAnim(CharacterActionAnim.WATER_POUR, 0.55f))
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SMOKE))
                    emitPopup(
                        labelRes = R.string.popup_plus_item,
                        arg1 = formatNumberLocalized(1, isBengali()),
                        arg2 = res.outputItemId,
                        isGold = true,
                    )
                    emitHaptic(HapticKind.CONFIRM)
                    emitToast(UiToast.CookedMeal(res.outputItemId))
                    repository.progression.recordMetric(QuestMetricTypes.COOK_MEAL, 1L)
                    celebrateCompletedMissions(res.completedMissionIds)
                }
                is CookingResult.InsufficientEnergy -> emitToast(UiToast.LowEnergy(res.required))
                is CookingResult.MissingIngredient -> emitToast(UiToast.MissingItem(res.itemId))
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun eatFood(itemId: String) {
        viewModelScope.launch {
            when (val res = repository.villageLife.eatFood(itemId)) {
                is EatFoodResult.Success -> {
                    audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPARKLE))
                    emitPopup(
                        labelRes = R.string.popup_plus_energy,
                        arg1 = formatNumberLocalized(res.energyRestored, isBengali()),
                        isGold = false,
                    )
                    emitHaptic(HapticKind.LIGHT)
                    emitToast(UiToast.AteMeal(res.itemId, res.energyRestored))
                }
                EatFoodResult.EnergyFull -> emitToast(UiToast.EnergyFull)
                EatFoodResult.NotOwned -> emitToast(UiToast.MissingItem(itemId))
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun giveNpcGift(npcId: String, itemId: String) {
        val day = currentSimDay()
        viewModelScope.launch {
            when (val res = repository.villageLife.giveNpcGift(npcId, itemId, day)) {
                is NpcGiftResult.Success -> {
                    audioManager.triggerCue(if (res.isFavorite) AudioCue.SFX_FARM_HARVEST else AudioCue.SFX_UI_CLICK)
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.HEART))
                    _uiState.update {
                        it.copy(
                            lastGiftFeedback = GiftFeedbackState(
                                npcId = res.npcId,
                                itemId = res.itemId,
                                isFavorite = res.isFavorite,
                                pointsGained = res.pointsGained,
                            )
                        )
                    }
                    emitPopup(
                        labelRes = R.string.popup_plus_hearts,
                        arg1 = formatNumberLocalized(res.pointsGained, isBengali()),
                        isGold = res.isFavorite,
                    )
                    emitHaptic(if (res.isFavorite) HapticKind.REWARD else HapticKind.CONFIRM)
                    emitToast(UiToast.GiftGiven(res.npcId, res.pointsGained, res.isFavorite))
                    celebrateCompletedMissions(res.completedMissionIds)
                }
                NpcGiftResult.AlreadyGiftedToday -> emitToast(UiToast.AlreadyGiftedToday)
                NpcGiftResult.NotOwned -> emitToast(UiToast.MissingItem(itemId))
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun boardPondBoat() {
        val ov = _uiState.value.overlay
        if ((ov != OverlayScreen.PLAYING && ov != OverlayScreen.POND_GHAT) || _uiState.value.hud.isRidingBike) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        inputState.clearTransient()
        dispatchEngine(EngineCommand.SetBoating(true))
        dispatchEngine(EngineCommand.SetPaused(false))
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.PLAYING,
                activeInteractable = null,
                morningSummary = null,
                hud = it.hud.copy(isBoating = true, isRunning = false),
            )
        }
        emitHaptic(HapticKind.LIGHT)
        emitToast(UiToast.BoardedBoat)
    }

    fun boardCanalBoat() {
        val ov = _uiState.value.overlay
        if (ov != OverlayScreen.PLAYING || _uiState.value.hud.isRidingBike) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        inputState.clearTransient()
        dispatchEngine(EngineCommand.SetBoating(true, canal = true))
        dispatchEngine(EngineCommand.SetPaused(false))
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.PLAYING,
                activeInteractable = null,
                morningSummary = null,
                hud = it.hud.copy(isBoating = true, isBoatingCanal = true, isRunning = false),
            )
        }
        emitHaptic(HapticKind.LIGHT)
        emitToast(UiToast.BoardedBoat)
    }

    fun disembarkPondBoat() {
        cancelLiveFishingIfActive()
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.SetBoating(false))
        _uiState.update { it.copy(hud = it.hud.copy(isBoating = false, isBoatingCanal = false)) }
        emitHaptic(HapticKind.LIGHT)
        emitToast(UiToast.SteppedAshore)
    }

    fun refreshAtTubeWell(wellX: Float? = null, wellZ: Float? = null) {
        if (_uiState.value.hud.isRidingBike || _uiState.value.hud.isBoating) return
        val day = currentSimDay()
        dispatchEngine(EngineCommand.PlayActionAnim(CharacterActionAnim.WATER_POUR, 0.65f, wellX, wellZ))
        dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPLASH, wellX, null, wellZ))
        audioManager.triggerCue(AudioCue.SFX_WELL_PUMP)
        viewModelScope.launch {
            when (val res = repository.villageLife.refreshAtTubeWell(day)) {
                is WellRefreshResult.Success -> {
                    emitHaptic(HapticKind.CONFIRM)
                    emitPopup(
                        labelRes = R.string.popup_plus_energy,
                        arg1 = formatNumberLocalized(res.energyRestored, isBengali()),
                        isPositive = true,
                    )
                    emitToast(UiToast.WellRefreshed(res.energyRestored))
                }
                WellRefreshResult.AlreadyRefreshedToday -> emitToast(UiToast.WellAlreadyRefreshedToday)
                WellRefreshResult.NoActiveSave -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun restAtMosque() {
        val day = currentSimDay()
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            when (val res = repository.villageLife.restAtMosque(day)) {
                is MosqueRestResult.Success -> {
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPARKLE))
                    emitHaptic(HapticKind.CONFIRM)
                    emitPopup(
                        labelRes = R.string.popup_plus_energy,
                        arg1 = formatNumberLocalized(res.energyRestored, isBengali()),
                        isPositive = true,
                    )
                    emitToast(UiToast.MosqueRested(res.energyRestored))
                    resumeGame()
                }
                MosqueRestResult.AlreadyRestedToday -> emitToast(UiToast.MosqueAlreadyRestedToday)
                MosqueRestResult.NoActiveSave -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun sitOnBench(benchId: String) {
        if (_uiState.value.hud.isRidingBike || _uiState.value.hud.isBoating) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        inputState.clearTransient()
        dispatchEngine(EngineCommand.SitOnBench(benchId))
        emitHaptic(HapticKind.LIGHT)
        emitToast(UiToast.SatOnBench)
    }

    fun standFromBench() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.StandFromBench)
        emitHaptic(HapticKind.LIGHT)
        emitToast(UiToast.StoodFromBench)
    }

    fun adoptPet(petType: String) {
        viewModelScope.launch {
            when (val res = repository.villageLife.adoptPet(petType)) {
                is com.example.data.repository.PetAdoptResult.Success -> {
                    val cue = if (res.petType == com.example.domain.PetCatalog.PET_CAT_ID) {
                        AudioCue.SFX_PET_CAT
                    } else {
                        AudioCue.SFX_PET_DOG
                    }
                    audioManager.triggerCue(cue)
                    dispatchEngine(EngineCommand.SyncPetType(res.petType))
                    dispatchEngine(EngineCommand.TriggerPetExcited)
                    dispatchEngine(
                        EngineCommand.SpawnFxBurst(
                            FxBurstType.HEART,
                            com.example.domain.PetCatalog.HOME_X,
                            0.65f,
                            com.example.domain.PetCatalog.HOME_Z,
                        )
                    )
                    emitHaptic(HapticKind.REWARD)
                    emitToast(UiToast.PetAdopted(res.petType))
                }
                is com.example.data.repository.PetAdoptResult.InsufficientFunds -> {
                    emitToast(UiToast.InsufficientFunds(res.required))
                }
                com.example.data.repository.PetAdoptResult.AlreadyAdopted -> {
                    emitToast(UiToast.AlreadyOwned)
                }
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun feedPet() {
        val day = currentSimDay()
        viewModelScope.launch {
            when (val res = repository.villageLife.feedPet(day)) {
                is com.example.data.repository.PetCareResult.Success -> {
                    val cue = if (res.petType == com.example.domain.PetCatalog.PET_CAT_ID) {
                        AudioCue.SFX_PET_CAT
                    } else {
                        AudioCue.SFX_PET_DOG
                    }
                    audioManager.triggerCue(cue)
                    dispatchEngine(EngineCommand.TriggerPetExcited)
                    dispatchEngine(
                        EngineCommand.SpawnFxBurst(
                            FxBurstType.HEART,
                            com.example.domain.PetCatalog.HOME_X,
                            0.65f,
                            com.example.domain.PetCatalog.HOME_Z,
                        )
                    )
                    emitHaptic(HapticKind.CONFIRM)
                    emitPopup(
                        labelRes = R.string.popup_plus_energy,
                        arg1 = formatNumberLocalized(res.energyRestored, isBengali()),
                        isPositive = true,
                    )
                    emitToast(UiToast.PetFed(res.petType, res.energyRestored))
                }
                com.example.data.repository.PetCareResult.AlreadyDoneToday -> {
                    emitToast(UiToast.PetAlreadyFedToday)
                }
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun petCompanion() {
        val day = currentSimDay()
        viewModelScope.launch {
            when (val res = repository.villageLife.petCompanion(day)) {
                is com.example.data.repository.PetCareResult.Success -> {
                    val cue = if (res.petType == com.example.domain.PetCatalog.PET_CAT_ID) {
                        AudioCue.SFX_PET_CAT
                    } else {
                        AudioCue.SFX_PET_DOG
                    }
                    audioManager.triggerCue(cue)
                    dispatchEngine(EngineCommand.TriggerPetExcited)
                    dispatchEngine(
                        EngineCommand.SpawnFxBurst(
                            FxBurstType.HEART,
                            com.example.domain.PetCatalog.HOME_X,
                            0.65f,
                            com.example.domain.PetCatalog.HOME_Z,
                        )
                    )
                    emitHaptic(HapticKind.CONFIRM)
                    emitPopup(
                        labelRes = R.string.popup_plus_energy,
                        arg1 = formatNumberLocalized(res.energyRestored, isBengali()),
                        isPositive = true,
                    )
                    emitToast(UiToast.PetPetted(res.petType, res.energyRestored))
                }
                com.example.data.repository.PetCareResult.AlreadyDoneToday -> {
                    emitToast(UiToast.PetAlreadyPettedToday)
                }
                else -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun mountBike() {
        val state = _uiState.value
        if (state.overlay != OverlayScreen.PLAYING ||
            state.liveFishing != null ||
            state.hud.isBoating ||
            state.hud.isRidingBike
        ) return
        inputState.clearBikeInputs()
        dispatchEngine(EngineCommand.MountBike)
    }

    fun dismountBike() {
        val state = _uiState.value
        if (state.overlay != OverlayScreen.PLAYING || !state.hud.isRidingBike) return
        dispatchEngine(EngineCommand.DismountBike)
    }

    fun honkBikeHorn() {
        val state = _uiState.value
        if (state.overlay != OverlayScreen.PLAYING || !state.hud.isRidingBike) return
        emitHaptic(HapticKind.LIGHT)
        dispatchEngine(EngineCommand.HonkBikeHorn)
    }

    fun toggleBikeHeadlight() {
        val state = _uiState.value
        if (state.overlay != OverlayScreen.PLAYING || !state.hud.isRidingBike) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 1.1f)
        emitHaptic(HapticKind.LIGHT)
        dispatchEngine(EngineCommand.ToggleBikeHeadlight)
    }

    fun setBikeSteeringMode(mode: String) {
        val normalized = BikeSteeringMode.normalize(mode)
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        inputState.clearBikeInputs()
        dispatchEngine(EngineCommand.SetBikeSteeringMode(normalized))
        viewModelScope.launch {
            repository.updateSettings { it.copy(bikeSteeringMode = normalized) }
        }
    }

    fun onBikePosePersisted(
        x: Float,
        z: Float,
        yawDegrees: Float,
        odometerMeters: Double,
        fuelPercent: Float = _uiState.value.bike.fuelPercent,
    ) {
        if (!_uiState.value.hasActiveSave) return
        if (!x.isFinite() || !z.isFinite() || !yawDegrees.isFinite()) return
        val safeOdo = if (odometerMeters.isFinite() && odometerMeters >= 0.0) {
            odometerMeters
        } else {
            _uiState.value.bike.odometerMeters
        }
        val safeFuel = fuelPercent.takeIf { it.isFinite() }?.coerceIn(0f, MotorbikeController.MAX_FUEL_PERCENT)
        viewModelScope.launch {
            repository.saveBikePose(x, z, yawDegrees, safeOdo, safeFuel)
        }
    }

    fun onBikeHeadlightChanged(headlightOn: Boolean) {
        val prev = _uiState.value
        val changed = prev.bike.headlightOn != headlightOn || prev.hud.bikeHeadlightOn != headlightOn
        _uiState.update { state ->
            state.copy(
                bike = state.bike.copy(headlightOn = headlightOn),
                hud = state.hud.copy(bikeHeadlightOn = headlightOn),
            )
        }
        if (changed && prev.overlay == OverlayScreen.PLAYING) {
            emitToast(if (headlightOn) UiToast.BikeHeadlightOn else UiToast.BikeHeadlightOff)
        }
        if (prev.hasActiveSave) {
            viewModelScope.launch {
                repository.updateBikeHeadlight(headlightOn)
            }
        }
    }

    fun onBikeRideStateChanged(isRiding: Boolean) {
        val prev = _uiState.value
        val changed = prev.hud.isRidingBike != isRiding
        inputState.clearBikeInputs()
        _uiState.update { state ->
            state.copy(
                isSmartphoneOpen = if (isRiding) false else state.isSmartphoneOpen,
                smartphoneApp = if (isRiding) SmartphoneApp.HOME else state.smartphoneApp,
                hud = state.hud.copy(
                    isRidingBike = isRiding,
                    isRunning = if (isRiding) false else state.hud.isRunning,
                    bikeSpeedKmh = if (isRiding) state.hud.bikeSpeedKmh else 0,
                    bikeGear = if (isRiding) state.hud.bikeGear else 0,
                ),
            )
        }
        refreshSubCellReticle(_uiState.value)
        if (isRiding && prev.activeWaypointId == WaypointIds.BIKE) {
            clearActiveWaypointInternal(showClearedToast = false, arrivedWaypointId = null)
        }
        if (changed && prev.overlay == OverlayScreen.PLAYING) {
            emitHaptic(HapticKind.LIGHT)
            emitToast(if (isRiding) UiToast.MountedBike else UiToast.DismountedBike)
        }
    }

    fun onBikeDismountRejected() {
        emitHaptic(HapticKind.LIGHT)
        emitToast(UiToast.SlowDownToDismount)
    }

    fun openExpandedMap() {
        val state = _uiState.value
        if (state.overlay != OverlayScreen.PLAYING || state.liveFishing != null || state.isExpandedMapOpen) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        _uiState.update {
            it.copy(
                isExpandedMapOpen = true,
                isSmartphoneOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
            )
        }
    }

    fun closeExpandedMap() {
        if (!_uiState.value.isExpandedMapOpen) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 0.95f)
        _uiState.update { it.copy(isExpandedMapOpen = false) }
    }

    fun toggleSmartphone() {
        if (_uiState.value.isSmartphoneOpen) closeSmartphone() else openSmartphone()
    }

    fun openSmartphone(initialApp: SmartphoneApp = SmartphoneApp.HOME) {
        val state = _uiState.value
        if (state.overlay != OverlayScreen.PLAYING || state.liveFishing != null || state.hud.isRidingBike) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 1.12f)
        emitHaptic(HapticKind.LIGHT)
        _uiState.update {
            it.copy(
                isSmartphoneOpen = true,
                smartphoneApp = initialApp,
                isExpandedMapOpen = false,
            )
        }
    }

    fun closeSmartphone() {
        if (!_uiState.value.isSmartphoneOpen) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 0.94f)
        _uiState.update { it.copy(isSmartphoneOpen = false, smartphoneApp = SmartphoneApp.HOME) }
    }

    fun openExpansionHub() {
        val state = _uiState.value
        if (state.overlay != OverlayScreen.PLAYING || state.liveFishing != null) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 1.08f)
        emitHaptic(HapticKind.LIGHT)
        _uiState.update {
            it.copy(
                isExpansionHubOpen = true,
                isBonusHubOpen = false,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
            )
        }
        viewModelScope.launch {
            runCatching { expansionRepository.ensureSeededAndBackedUp(currentSimDay()) }
        }
    }

    fun closeExpansionHub() {
        if (!_uiState.value.isExpansionHubOpen) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 0.95f)
        _uiState.update { it.copy(isExpansionHubOpen = false) }
    }

    fun openBonusHub() {
        val state = _uiState.value
        if (state.overlay != OverlayScreen.PLAYING || state.liveFishing != null) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 1.1f)
        emitHaptic(HapticKind.LIGHT)
        _uiState.update {
            it.copy(
                isBonusHubOpen = true,
                isExpansionHubOpen = false,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
            )
        }
    }

    fun closeBonusHub() {
        if (!_uiState.value.isBonusHubOpen) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 0.95f)
        _uiState.update { it.copy(isBonusHubOpen = false) }
    }

    fun claimDailyCalendarBonus() {
        val day = currentSimDay()
        val season = SeasonCalendar.seasonForDay(day).name
        viewModelScope.launch {
            emitExpansionResult(expansionV2Repository.claimDailyCalendarBonus(day, season))
        }
    }

    fun claimSeasonalPassTier(tier: Int) {
        val season = SeasonCalendar.seasonForDay(currentSimDay()).name
        viewModelScope.launch {
            emitExpansionResult(expansionV2Repository.claimSeasonalPassTier(tier, season))
        }
    }

    private fun currentFestivalPriceMult(): Float {
        val day = currentSimDay()
        val season = SeasonCalendar.seasonForDay(day)
        return FestivalWeatherCalendarEngine.evaluate(day, season).festival.priceBonusMult
    }

    private fun emitExpansionResult(result: ExpansionOpResult) {
        when (result) {
            is ExpansionOpResult.Success -> {
                audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 1.12f)
                emitHaptic(if (result.xpGain > 0L || result.takaDelta > 0L) HapticKind.REWARD else HapticKind.CONFIRM)
                emitToast(UiToast.ExpansionFeedback(result.messageKey))
            }
            is ExpansionOpResult.Failure -> {
                emitHaptic(HapticKind.LIGHT)
                emitToast(UiToast.ExpansionFeedback(result.reasonKey))
            }
        }
    }

    fun claimRoadmapMilestone(level: Int) {
        viewModelScope.launch { emitExpansionResult(expansionRepository.claimRoadmapMilestone(level)) }
    }

    private fun syncUnlockedZonesToEngine(
        zoneUnlocks: Map<String, ZoneUnlockEntity>,
        unlockedSectorIds: Set<String>,
    ) {
        val extraZones = zoneUnlocks.values.filter { it.isUnlocked }.map { it.zoneId }.toSet()
        val combined = ProgressionGraph.mappedZoneIdsFor(
            unlockedSectorIds = unlockedSectorIds,
            extraUnlockedZoneIds = extraZones,
        )
        dispatchEngine(EngineCommand.SyncUnlockedZones(combined))
    }

    fun onShowcaseStateChanged(snapshot: com.example.domain.CameraShowcaseSnapshot?) {
        _uiState.update { it.copy(activeShowcase = snapshot) }
    }

    fun skipCameraShowcase() {
        dispatchEngine(EngineCommand.SkipCameraShowcase)
        _uiState.update { it.copy(activeShowcase = null) }
    }

    private fun triggerCameraShowcaseForWaypoint(
        waypointId: String,
        titleResKey: String,
        subtitleResKey: String,
    ) {
        val def = WaypointCatalog.byId(waypointId) ?: return
        _uiState.update { it.copy(isExpansionHubOpen = false) }
        dispatchEngine(EngineCommand.SetPaused(false))
        dispatchEngine(
            EngineCommand.StartCameraShowcase(
                com.example.domain.CameraShowcaseRequest(
                    showcaseId = "${waypointId}_${titleResKey}",
                    targetX = def.x,
                    targetY = 1.4f,
                    targetZ = def.z,
                    titleResKey = titleResKey,
                    subtitleResKey = subtitleResKey,
                )
            )
        )
    }

    fun unlockDistrictSector(sectorId: String) {
        viewModelScope.launch {
            val result = expansionRepository.unlockDistrictSector(sectorId, currentSimDay())
            emitExpansionResult(result)
            if (result is ExpansionOpResult.Success) {
                syncUnlockedZonesToEngine(
                    _uiState.value.zoneUnlocks,
                    _uiState.value.expansion.unlockedSectorIds + sectorId,
                )
                val spec = com.example.domain.DistrictSectorCatalog.find(sectorId)
                if (spec != null) {
                    _uiState.update { it.copy(isExpansionHubOpen = false) }
                    dispatchEngine(EngineCommand.SetPaused(false))
                    dispatchEngine(
                        EngineCommand.StartCameraShowcase(
                            com.example.domain.CameraShowcaseRequest(
                                showcaseId = "sector_$sectorId",
                                targetX = spec.centerX,
                                targetY = 2.0f,
                                targetZ = spec.centerZ,
                                titleResKey = spec.titleKey,
                                subtitleResKey = "showcase_sub_sector",
                                orbitRadius = 15.5f,
                                elevation = 8.5f,
                            )
                        )
                    )
                }
            }
        }
    }

    fun locateExpansionWaypoint(waypointId: String) {
        val normalized = WaypointCatalog.normalizeId(waypointId)
        if (normalized.isEmpty()) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 1.06f)
        emitHaptic(HapticKind.LIGHT)
        lastObservedDbWaypointId = normalized
        _uiState.update {
            it.copy(
                isExpansionHubOpen = false,
                activeWaypointId = normalized,
            )
        }
        dispatchEngine(EngineCommand.SetPaused(false))
        emitToast(UiToast.WaypointSet(normalized))
        triggerCameraShowcaseForWaypoint(normalized, normalized, "showcase_sub_locate")
        if (_uiState.value.hasActiveSave) {
            viewModelScope.launch {
                repository.updateActiveWaypoint(normalized)
            }
        }
    }

    fun orchardAction(treeId: String) {
        viewModelScope.launch {
            emitExpansionResult(expansionRepository.plantOrHarvestOrchard(treeId, currentSimDay(), currentFestivalPriceMult()))
        }
    }

    fun hatcheryAction(pondId: String) {
        val (nowMin, _) = currentSimClock()
        val isRain = _uiState.value.hud.weather == com.example.data.db.WeatherType.RAINY
        viewModelScope.launch {
            emitExpansionResult(
                expansionRepository.stockOrHarvestHatchery(
                    pondId = pondId,
                    currentDay = currentSimDay(),
                    festivalMult = currentFestivalPriceMult(),
                    currentGameMinute = nowMin,
                    isMonsoonOrRain = isRain,
                )
            )
        }
    }

    fun buyFactorySupply(recipeId: String) {
        viewModelScope.launch { emitExpansionResult(expansionRepository.buyFactorySupply(recipeId)) }
    }

    fun startFactory(recipeId: String) {
        val (nowMin, _) = currentSimClock()
        val season = SeasonCalendar.seasonForDay(currentSimDay()).name
        viewModelScope.launch {
            val res = expansionRepository.startFactoryBatch(recipeId, nowMin)
            emitExpansionResult(res)
            if (res is ExpansionOpResult.Success) {
                expansionV2Repository.addSeasonalPassPoints(season, com.example.domain.DailyBonusAndSeasonPassEngine.PASS_PTS_FACTORY)
            }
        }
    }

    fun collectFactory(jobId: Long, storeCold: Boolean) {
        val (nowMin, _) = currentSimClock()
        viewModelScope.launch {
            emitExpansionResult(
                expansionRepository.collectFactoryJob(jobId, nowMin, currentSimDay(), currentFestivalPriceMult(), storeCold)
            )
        }
    }

    fun sellStorageItem(itemId: String) {
        viewModelScope.launch {
            emitExpansionResult(expansionRepository.sellStorageItem(itemId, currentSimDay(), currentFestivalPriceMult()))
        }
    }

    fun toggleWorker(workerId: String) {
        viewModelScope.launch {
            val result = expansionRepository.toggleHireWorker(workerId, currentSimDay())
            emitExpansionResult(result)
            pushWorkersToEngine()
            if (result is ExpansionOpResult.Success && result.messageKey == "exp_toast_worker_hired") {
                val spec = com.example.domain.WorkerCatalog.find(workerId)
                val worker = _uiState.value.expansion.workers.firstOrNull { it.workerId == workerId }
                if (spec != null) {
                    triggerCameraShowcaseForWaypoint(
                        waypointId = spec.waypointId,
                        titleResKey = worker?.displayKey ?: spec.workerId,
                        subtitleResKey = "showcase_sub_worker",
                    )
                }
            }
        }
    }

    fun setWorkerTask(workerId: String, taskKey: String) {
        viewModelScope.launch {
            emitExpansionResult(expansionRepository.setWorkerTask(workerId, taskKey))
            pushWorkersToEngine()
        }
    }

    fun toggleWorkerPaused(workerId: String) {
        viewModelScope.launch {
            val worker = _uiState.value.expansion.workers.firstOrNull { it.workerId == workerId } ?: return@launch
            val pauseNow = !WorkerTasks.isPaused(worker.assignedTask)
            emitExpansionResult(expansionRepository.setWorkerPaused(workerId, pauseNow))
            pushWorkersToEngine()
        }
    }

    fun locateWorker(workerId: String) {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        _uiState.update { it.copy(isExpansionHubOpen = false) }
        dispatchEngine(EngineCommand.SetPaused(false))
        dispatchEngine(EngineCommand.LocateWorker(workerId))
    }

    fun onWorkerStatusesUpdated(statuses: List<WorkerLiveStatus>) {
        if (statuses.isEmpty()) return
        val map = statuses.associateBy { it.workerId }
        _uiState.update { it.copy(workerLiveStatuses = map) }
    }

    fun onWorkerTaskCompleted(event: WorkerTaskCompletionEvent) {
        val state = _uiState.value
        val nowMin = state.hud.totalElapsedGameMinutes
        val day = currentSimDay()
        val isRaining = state.hud.weather == WeatherType.RAINY
        val festMult = currentFestivalPriceMult()
        viewModelScope.launch {
            val outcome = expansionRepository.executeLiveWorkerTask(
                workerId = event.workerId,
                taskKey = event.taskKey,
                targetId = event.targetId,
                nowGameMinute = nowMin,
                currentDay = day,
                isRaining = isRaining,
                festivalMult = festMult,
            )
            if (outcome.executed) {
                if (outcome.plotsChanged) {
                    val freshPlots = repository.cropPlotsFlow.first()
                    dispatchEngine(EngineCommand.SyncCropPlots(freshPlots))
                }
                if (outcome.animalsChanged) {
                    val freshAnimals = repository.animalsFlow.first()
                    dispatchEngine(EngineCommand.SyncAnimals(freshAnimals))
                }
                pushWorkersToEngine()
            }
        }
    }

    private fun pushWorkersToEngine() {
        val state = _uiState.value
        val exp = state.expansion
        val unpaid = exp.unpaidWorkerIds
        val entries = exp.workers.map { w ->
            WorkerSyncEntry(
                workerId = w.workerId,
                role = w.role,
                isHired = w.isHired,
                assignedTask = w.assignedTask,
                isUnpaidPaused = w.workerId in unpaid,
                skillLevel = w.skillLevel,
            )
        }
        val targets = buildWorkerWorldTargets(state)
        dispatchEngine(EngineCommand.SyncWorkers(entries, targets))
    }

    private fun buildWorkerWorldTargets(state: GameUiState): List<WorkerTaskTarget> {
        val targets = mutableListOf<WorkerTaskTarget>()
        val nowMin = state.hud.totalElapsedGameMinutes
        val day = currentSimDay()
        // Real crop plots (water & harvest)
        val plotPositions = com.example.engine.world.VillageLayout.cropPlotPositions
        state.cropPlots.forEach { plot ->
            val pos = plotPositions.getOrNull(plot.plotId - 1) ?: return@forEach
            if ((plot.soilPrepared || plot.cropType != null) && !plot.isWatered) {
                targets.add(
                    WorkerTaskTarget(
                        taskKey = WorkerTasks.WATER_CROPS,
                        targetId = "plot_${plot.plotId}",
                        x = pos.first,
                        z = pos.second,
                        labelArg = plot.plotId.toString(),
                    )
                )
            }
            if (plot.cropType != null && plot.isReadyToHarvest) {
                targets.add(
                    WorkerTaskTarget(
                        taskKey = WorkerTasks.HARVEST_CROPS,
                        targetId = "plot_${plot.plotId}",
                        x = pos.first,
                        z = pos.second,
                        labelArg = plot.plotId.toString(),
                        requiresStorageDelivery = true,
                    )
                )
            }
        }
        // Real orchard trees
        state.expansion.orchards.forEachIndexed { idx, tree ->
            val spec = ExpansionCropCatalog.orchard(tree.fruitType) ?: return@forEachIndexed
            if (tree.isPlanted && ExpansionCropCatalog.isOrchardReady(tree.plantedDay, tree.lastHarvestDay, day, spec.regrowDays)) {
                targets.add(
                    WorkerTaskTarget(
                        taskKey = WorkerTasks.HARVEST_ORCHARD,
                        targetId = "orchard_${tree.treeId}",
                        x = -21.5f + idx * 2.2f,
                        z = 12.2f,
                        labelArg = tree.treeId,
                        requiresStorageDelivery = true,
                    )
                )
            }
        }
        // Real animals (feed & collect)
        state.animals.forEach { a ->
            val (ax, az) = when (a.zoneId) {
                com.example.domain.BuildingIds.CHICKEN_SHELTER ->
                    com.example.engine.world.VillageLayout.CHICKEN_SITE_X to (com.example.engine.world.VillageLayout.CHICKEN_SITE_Z - 1.6f)
                com.example.domain.BuildingIds.COW_SHED ->
                    com.example.engine.world.VillageLayout.COW_SITE_X to (com.example.engine.world.VillageLayout.COW_SITE_Z - 2.0f)
                else -> -2.8f to -14.8f // pond duck/fish bank
            }
            if (com.example.domain.LivestockGrowthEngine.canFeed(a, nowMin)) {
                targets.add(
                    WorkerTaskTarget(
                        taskKey = WorkerTasks.FEED_ANIMALS,
                        targetId = "animal_${a.animalId}",
                        x = ax,
                        z = az,
                        labelArg = a.zoneId,
                    )
                )
            }
            if (a.productionReady) {
                targets.add(
                    WorkerTaskTarget(
                        taskKey = WorkerTasks.COLLECT_PRODUCTS,
                        targetId = "animal_${a.animalId}",
                        x = ax,
                        z = az,
                        labelArg = a.zoneId,
                        requiresStorageDelivery = true,
                    )
                )
            }
        }
        // Real ready factory batches (mill area near market road)
        state.expansion.factoryJobs.forEach { job ->
            if (FactoryCatalog.isJobReady(job.startedGameMinute, job.durationMinutes, nowMin)) {
                targets.add(
                    WorkerTaskTarget(
                        taskKey = WorkerTasks.RUN_MILL,
                        targetId = "job_${job.jobId}",
                        x = 12.8f,
                        z = -18.5f,
                        labelArg = job.recipeId,
                        requiresStorageDelivery = true,
                    )
                )
            }
        }
        // Real cold storage surplus -> market stall
        state.expansion.storageItems.firstOrNull { it.quantity > 0 }?.let { item ->
            targets.add(
                WorkerTaskTarget(
                    taskKey = WorkerTasks.SELL_SURPLUS,
                    targetId = "storage_${item.itemId}",
                    x = 15.2f,
                    z = -25.4f,
                    labelArg = item.itemId,
                )
            )
        }
        return targets
    }

    fun runWorkerShift() {
        viewModelScope.launch {
            val report = expansionRepository.runWorkerAutomationShift(elapsedGameHours = 8)
            if (report.tasksCompleted > 0) {
                emitHaptic(HapticKind.REWARD)
                emitToast(UiToast.ExpansionFeedback("exp_toast_worker_shift_done"))
            }
        }
    }

    fun buyOrUpgradeFleetVehicle(vehicleId: String) {
        viewModelScope.launch { emitExpansionResult(expansionRepository.buyOrUpgradeFleetVehicle(vehicleId)) }
    }

    fun recallFleetVehicle(vehicleId: String) {
        viewModelScope.launch { emitExpansionResult(expansionRepository.recallFleetVehicle(vehicleId)) }
    }

    fun placeFurniture(furnitureId: String, gridX: Int, gridY: Int) {
        viewModelScope.launch { emitExpansionResult(expansionRepository.placeFurniture(furnitureId, gridX, gridY)) }
    }

    fun resetFurnitureZone(zone: String) {
        viewModelScope.launch { emitExpansionResult(expansionRepository.resetFurnitureZone(zone)) }
    }

    fun bankDeposit(amount: Long) {
        viewModelScope.launch { emitExpansionResult(expansionRepository.bankDeposit(amount, currentSimDay())) }
    }

    fun bankWithdraw(amount: Long) {
        viewModelScope.launch { emitExpansionResult(expansionRepository.bankWithdraw(amount, currentSimDay())) }
    }

    fun bankBorrow(amount: Long) {
        viewModelScope.launch { emitExpansionResult(expansionRepository.bankBorrow(amount, currentSimDay())) }
    }

    fun bankRepay(amount: Long) {
        viewModelScope.launch { emitExpansionResult(expansionRepository.bankRepay(amount)) }
    }

    fun fulfillExportOrder(orderId: String) {
        val day = currentSimDay()
        val season = SeasonCalendar.seasonForDay(day).name
        viewModelScope.launch {
            val res = expansionV2Repository.fulfillExportOrder(orderId, day)
            emitExpansionResult(res)
            if (res is ExpansionOpResult.Success) {
                expansionV2Repository.addSeasonalPassPoints(season, com.example.domain.DailyBonusAndSeasonPassEngine.PASS_PTS_ORDER)
            }
        }
    }

    fun upgradeSprinkler() {
        viewModelScope.launch {
            val res = expansionV2Repository.upgradeSprinkler()
            emitExpansionResult(res)
            if (res is ExpansionOpResult.Success) {
                triggerCameraShowcaseForWaypoint(WaypointIds.FARMLAND, "farmland", "showcase_sub_sprinkler")
            }
        }
    }

    fun upgradeSolarPanel() {
        viewModelScope.launch {
            val res = expansionV2Repository.upgradeSolarPanel()
            emitExpansionResult(res)
            if (res is ExpansionOpResult.Success) {
                triggerCameraShowcaseForWaypoint(WaypointIds.HOME, "home", "showcase_sub_solar")
            }
        }
    }

    fun playMelaMiniGame(gameId: MelaMiniGameId, score: Int) {
        val day = currentSimDay()
        val season = SeasonCalendar.seasonForDay(day).name
        viewModelScope.launch {
            val res = expansionV2Repository.recordMelaMiniGameResult(
                gameId = gameId,
                score = score,
                currentDay = day,
            )
            emitExpansionResult(res)
            if (res is ExpansionOpResult.Success) {
                expansionV2Repository.addSeasonalPassPoints(season, com.example.domain.DailyBonusAndSeasonPassEngine.PASS_PTS_MELA)
            }
        }
    }

    fun runBoatFishingTrip() {
        val state = _uiState.value
        val day = currentSimDay()
        val season = SeasonCalendar.seasonForDay(day)
        val isRain = state.hud.weather == WeatherType.RAINY
        viewModelScope.launch {
            val res = expansionV2Repository.runBoatFishingTrip(
                currentDay = day,
                seasonKey = season.name,
                isRainOrStorm = isRain,
            )
            emitExpansionResult(res)
            if (res is ExpansionOpResult.Success) {
                expansionV2Repository.addSeasonalPassPoints(season.name, com.example.domain.DailyBonusAndSeasonPassEngine.PASS_PTS_BOAT)
                triggerCameraShowcaseForWaypoint(WaypointIds.RIVER_PORT_CHAR, "river_port_char", "showcase_sub_boat")
            }
        }
    }

    fun selectSmartphoneApp(app: SmartphoneApp) {
        val state = _uiState.value
        if (!state.isSmartphoneOpen || state.smartphoneApp == app) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 1.06f)
        _uiState.update { it.copy(smartphoneApp = app) }
    }

    fun navigateSmartphoneBack() {
        val state = _uiState.value
        if (!state.isSmartphoneOpen) return
        if (state.smartphoneApp != SmartphoneApp.HOME) {
            selectSmartphoneApp(SmartphoneApp.HOME)
        } else {
            closeSmartphone()
        }
    }

    fun callBike() {
        val state = _uiState.value
        if (state.overlay != OverlayScreen.PLAYING || state.liveFishing != null) return
        if (state.hud.isRidingBike) {
            emitToast(UiToast.BikeCallAlreadyRiding)
            return
        }
        if (state.hud.isBoating) {
            emitToast(UiToast.BikeCallOnBoat)
            return
        }
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 1.08f)
        dispatchEngine(EngineCommand.RecallBike)
    }

    fun onBikeRecallResult(outcome: BikeRecallOutcome, bikeX: Float, bikeZ: Float) {
        val finiteCoords = bikeX.isFinite() && bikeZ.isFinite()
        if ((outcome == BikeRecallOutcome.DELIVERED_NEARBY || outcome == BikeRecallOutcome.RESCUED_TO_COURTYARD) && finiteCoords) {
            _uiState.update { state ->
                state.copy(
                    bike = state.bike.copy(posX = bikeX, posZ = bikeZ),
                    hud = state.hud.copy(bikeX = bikeX, bikeZ = bikeZ),
                )
            }
            if (outcome == BikeRecallOutcome.DELIVERED_NEARBY && _uiState.value.activeWaypointId == WaypointIds.BIKE) {
                clearActiveWaypointInternal(showClearedToast = false, arrivedWaypointId = null)
            }
        }
        when (outcome) {
            BikeRecallOutcome.DELIVERED_NEARBY -> {
                emitHaptic(HapticKind.CONFIRM)
                emitToast(UiToast.BikeRecalledNearby)
            }
            BikeRecallOutcome.RESCUED_TO_COURTYARD -> {
                emitHaptic(HapticKind.LIGHT)
                emitToast(UiToast.BikeRecalledCourtyard)
            }
            BikeRecallOutcome.ALREADY_NEARBY -> emitToast(UiToast.BikeAlreadyNearby)
            BikeRecallOutcome.ON_BOAT -> emitToast(UiToast.BikeCallOnBoat)
            BikeRecallOutcome.ALREADY_RIDING -> emitToast(UiToast.BikeCallAlreadyRiding)
        }
    }

    fun setBikeColor(colorId: String) {
        val normalized = BikeColors.normalize(colorId)
        val state = _uiState.value
        if (BikeColors.normalize(state.bike.colorId) == normalized) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 1.12f)
        emitHaptic(HapticKind.CONFIRM)
        lastObservedDbBikeColor = normalized
        _uiState.update { it.copy(bike = it.bike.copy(colorId = normalized)) }
        lastLoadedSnapshot = lastLoadedSnapshot?.let { snap ->
            snap.copy(bike = snap.bike.copy(colorId = normalized))
        }
        dispatchEngine(EngineCommand.SetBikeColor(normalized))
        emitToast(UiToast.BikeColorChanged(normalized))
        if (state.hasActiveSave) {
            viewModelScope.launch {
                repository.updateBikeColor(normalized)
            }
        }
    }

    fun refuelBike() {
        val state = _uiState.value
        if (!state.hasActiveSave || state.overlay != OverlayScreen.PLAYING) return
        if (!refuelInFlight.compareAndSet(false, true)) return
        val liveFuel = if (state.isRendererReady) state.hud.fuelPercent else state.bike.fuelPercent
        viewModelScope.launch {
            try {
                when (val res = repository.refuelBike(currentFuelPercent = liveFuel)) {
                    is RefuelResult.Success -> {
                        lastBikeInEcoReserve = false
                        val full = MotorbikeController.MAX_FUEL_PERCENT
                        _uiState.update { cur ->
                            cur.copy(
                                bike = cur.bike.copy(fuelPercent = full),
                                hud = cur.hud.copy(fuelPercent = full),
                            )
                        }
                        lastLoadedSnapshot = lastLoadedSnapshot?.let { snap ->
                            snap.copy(bike = snap.bike.copy(fuelPercent = full))
                        }
                        dispatchEngine(EngineCommand.SetBikeFuel(full))
                        audioManager.triggerCue(AudioCue.SFX_FUEL_REFILL)
                        emitHaptic(HapticKind.CONFIRM)
                        emitToast(UiToast.BikeRefueled(res.costTaka))
                    }
                    RefuelResult.AlreadyFull -> emitToast(UiToast.BikeTankFull)
                    is RefuelResult.InsufficientFunds -> emitToast(UiToast.InsufficientFunds(res.required))
                    RefuelResult.NoActiveSave -> emitToast(UiToast.InvalidAction)
                }
            } finally {
                refuelInFlight.set(false)
            }
        }
    }

    fun setActiveWaypoint(waypointId: String?) {
        val state = _uiState.value
        val normalized = WaypointCatalog.normalizeId(waypointId)
        if (normalized.isEmpty()) {
            clearWaypoint()
            return
        }
        if (normalized == WaypointIds.BIKE && state.hud.isRidingBike) return
        if (normalized == state.activeWaypointId) {
            clearWaypoint()
            return
        }
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 1.06f)
        emitHaptic(HapticKind.LIGHT)
        lastObservedDbWaypointId = normalized
        _uiState.update { it.copy(activeWaypointId = normalized) }
        emitToast(UiToast.WaypointSet(normalized))
        if (state.hasActiveSave) {
            viewModelScope.launch {
                repository.updateActiveWaypoint(normalized)
            }
        }
    }

    fun clearWaypoint() {
        if (_uiState.value.activeWaypointId.isEmpty()) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 0.94f)
        clearActiveWaypointInternal(showClearedToast = true, arrivedWaypointId = null)
    }

    private fun clearActiveWaypointInternal(showClearedToast: Boolean, arrivedWaypointId: String?) {
        val state = _uiState.value
        if (state.activeWaypointId.isEmpty()) return
        lastObservedDbWaypointId = ""
        _uiState.update { it.copy(activeWaypointId = "") }
        if (arrivedWaypointId != null) {
            audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 1.18f)
            emitHaptic(HapticKind.CONFIRM)
            emitToast(UiToast.WaypointArrived(arrivedWaypointId))
        } else if (showClearedToast) {
            emitToast(UiToast.WaypointCleared)
        }
        if (state.hasActiveSave) {
            viewModelScope.launch {
                repository.updateActiveWaypoint("")
            }
        }
    }

    fun startRodFishing() {
        startLiveFishing()
    }

    fun startLiveFishing() {
        val state = _uiState.value
        if (state.overlay != OverlayScreen.POND_GHAT && state.overlay != OverlayScreen.PLAYING) return
        if (state.liveFishing != null || state.hud.isRidingBike) return
        if (state.overlay == OverlayScreen.POND_GHAT) {
            dispatchEngine(EngineCommand.SetPaused(false))
            _uiState.update {
                it.copy(
                    overlay = OverlayScreen.PLAYING,
                    activeInteractable = null,
                    isExpandedMapOpen = false,
                    isSmartphoneOpen = false,
                    smartphoneApp = SmartphoneApp.HOME,
                )
            }
        } else if (state.isExpandedMapOpen || state.isSmartphoneOpen) {
            _uiState.update {
                it.copy(
                    isExpandedMapOpen = false,
                    isSmartphoneOpen = false,
                    smartphoneApp = SmartphoneApp.HOME,
                )
            }
        }
        if (state.selectedToolId != ItemIds.TOOL_FISHING_ROD) {
            selectTool(ItemIds.TOOL_FISHING_ROD)
        }
        liveFishingCatchGuard.set(true)
        dispatchEngine(EngineCommand.StartLiveFishing)
    }

    fun setFishingButtonHeld(held: Boolean) {
        if (_uiState.value.liveFishing == null && held) return
        dispatchEngine(EngineCommand.SetFishingButtonHeld(held))
    }

    fun cancelLiveFishing() {
        if (_uiState.value.liveFishing == null) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        cancelLiveFishingIfActive()
    }

    fun onLiveFishingHudChanged(state: LiveFishingHudState?) {
        _uiState.update { current ->
            val closeUnpaused = state != null && (current.isExpandedMapOpen || current.isSmartphoneOpen)
            if (current.liveFishing == state && !closeUnpaused) {
                current
            } else {
                current.copy(
                    liveFishing = state,
                    isExpandedMapOpen = if (state != null) false else current.isExpandedMapOpen,
                    isSmartphoneOpen = if (state != null) false else current.isSmartphoneOpen,
                    smartphoneApp = if (state != null) SmartphoneApp.HOME else current.smartphoneApp,
                )
            }
        }
        if (state == null) {
            refreshSubCellReticle(_uiState.value)
        }
    }

    fun onLiveFishingStartRejected() {
        emitToast(UiToast.NeedWaterToFish)
    }

    fun onLiveFishingEvent(event: LiveFishingEvent, isPerfect: Boolean) {
        when (event) {
            LiveFishingEvent.NONE,
            LiveFishingEvent.SPLASH_LAND -> Unit
            LiveFishingEvent.REQUEST_CAST -> {
                viewModelScope.launch {
                    when (val res = repository.villageLife.consumeRodFishingEnergy()) {
                        is RodFishStartResult.Success -> {
                            liveFishingCatchGuard.set(false)
                            emitHaptic(HapticKind.LIGHT)
                            dispatchEngine(EngineCommand.ApproveFishingCast)
                        }
                        is RodFishStartResult.InsufficientEnergy -> {
                            dispatchEngine(EngineCommand.RejectFishingCast)
                            emitToast(UiToast.LowEnergy(res.required))
                        }
                        RodFishStartResult.NoActiveSave -> {
                            dispatchEngine(EngineCommand.RejectFishingCast)
                            emitToast(UiToast.InvalidAction)
                        }
                    }
                }
            }
            LiveFishingEvent.NIBBLE -> emitHaptic(HapticKind.LIGHT)
            LiveFishingEvent.BITE -> emitHaptic(HapticKind.CONFIRM)
            LiveFishingEvent.CAUGHT -> {
                if (!liveFishingCatchGuard.compareAndSet(false, true)) return
                val day = currentSimDay()
                viewModelScope.launch {
                    when (val res = repository.villageLife.awardRodFish(isPerfect, day)) {
                        is RodFishCatchResult.Success -> {
                            audioManager.triggerCue(
                                AudioCue.SFX_FARM_HARVEST,
                                pitchMultiplier = if (res.isBonus) 1.08f else 1.0f,
                            )
                            emitPopup(
                                labelRes = R.string.popup_plus_item,
                                arg1 = formatNumberLocalized(res.quantity, isBengali()),
                                arg2 = ItemIds.FISH_POND,
                                isGold = res.isBonus,
                            )
                            emitHaptic(HapticKind.REWARD)
                            emitToast(UiToast.RodFishCaught(res.quantity, res.isBonus))
                            celebrateCompletedMissions(res.completedMissionIds)
                        }
                        RodFishCatchResult.NoActiveSave -> emitToast(UiToast.InvalidAction)
                    }
                }
            }
            LiveFishingEvent.ESCAPED_SNAP -> {
                liveFishingCatchGuard.set(true)
                emitToast(UiToast.LineSnapped)
            }
            LiveFishingEvent.ESCAPED_MISS -> {
                liveFishingCatchGuard.set(true)
                emitToast(UiToast.BiteMissed)
            }
            LiveFishingEvent.ESCAPED_TIMEOUT -> {
                liveFishingCatchGuard.set(true)
                emitToast(UiToast.FishEscaped)
            }
        }
    }

    fun finishRodFishing(caught: Boolean, isPerfect: Boolean) {
        if (!fishingResolved.compareAndSet(false, true)) return
        if (_uiState.value.overlay != OverlayScreen.FISHING_MINIGAME) return
        if (!caught) {
            cancelRodFishingInternal()
            return
        }
        val day = currentSimDay()
        dispatchEngine(EngineCommand.SetPaused(false))
        _uiState.update { it.copy(overlay = OverlayScreen.PLAYING, fishingState = null) }
        viewModelScope.launch {
            when (val res = repository.villageLife.awardRodFish(isPerfect, day)) {
                is RodFishCatchResult.Success -> {
                    audioManager.triggerCue(AudioCue.SFX_WATER_SPLASH)
                    audioManager.triggerCue(AudioCue.SFX_FARM_HARVEST)
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPARKLE))
                    emitPopup(
                        labelRes = R.string.popup_plus_item,
                        arg1 = formatNumberLocalized(res.quantity, isBengali()),
                        arg2 = ItemIds.FISH_POND,
                        isGold = res.isBonus,
                    )
                    emitHaptic(HapticKind.REWARD)
                    emitToast(UiToast.RodFishCaught(res.quantity, res.isBonus))
                    celebrateCompletedMissions(res.completedMissionIds)
                }
                RodFishCatchResult.NoActiveSave -> emitToast(UiToast.InvalidAction)
            }
        }
    }

    fun cancelRodFishing() {
        fishingResolved.set(true)
        if (_uiState.value.overlay != OverlayScreen.FISHING_MINIGAME) return
        cancelRodFishingInternal()
    }

    private fun cancelRodFishingInternal() {
        dispatchEngine(EngineCommand.SetPaused(false))
        _uiState.update { it.copy(overlay = OverlayScreen.PLAYING, fishingState = null) }
        emitToast(UiToast.FishEscaped)
    }

    fun openPhotoMode() {
        val ov = _uiState.value.overlay
        if (ov != OverlayScreen.PLAYING && ov != OverlayScreen.PAUSED) return
        cancelLiveFishingIfActive()
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        val fresh = PhotoModeState()
        dispatchEngine(EngineCommand.SetPaused(false))
        dispatchEngine(EngineCommand.SetPhotoMode(active = true, frozen = fresh.isFrozen))
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.PHOTO_MODE,
                photoMode = fresh,
                morningSummary = null,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
            )
        }
    }

    fun closePhotoMode() {
        if (_uiState.value.overlay != OverlayScreen.PHOTO_MODE) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.SetPhotoMode(active = false, frozen = false))
        dispatchEngine(EngineCommand.SetPaused(false))
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.PLAYING,
                photoMode = PhotoModeState(),
            )
        }
    }

    fun selectPhotoFilter(filter: PhotoFilter) {
        _uiState.update { it.copy(photoMode = it.photoMode.copy(filter = filter)) }
    }

    fun togglePhotoGrid() {
        _uiState.update { it.copy(photoMode = it.photoMode.copy(showGrid = !it.photoMode.showGrid)) }
    }

    fun togglePhotoWatermark() {
        _uiState.update { it.copy(photoMode = it.photoMode.copy(showWatermark = !it.photoMode.showWatermark)) }
    }

    fun togglePhotoFreeze() {
        var nextFrozen = false
        _uiState.update {
            nextFrozen = !it.photoMode.isFrozen
            it.copy(photoMode = it.photoMode.copy(isFrozen = nextFrozen))
        }
        dispatchEngine(EngineCommand.SetPhotoMode(active = true, frozen = nextFrozen))
    }

    fun adjustPhotoZoom(deltaMeters: Float) {
        dispatchEngine(EngineCommand.AdjustPhotoZoom(deltaMeters))
    }

    fun capturePhoto(watermarkText: String, onNeedsSafSave: (ByteArray, String) -> Unit) {
        val photoState = _uiState.value.photoMode
        if (photoState.isSaving) return
        val provider = capturePhotoProvider
        if (provider == null) {
            emitToast(UiToast.PhotoSaveFailed)
            return
        }
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        emitHaptic(HapticKind.CONFIRM)
        _uiState.update { it.copy(photoMode = it.photoMode.copy(isSaving = true)) }
        provider(photoState.filter, photoState.showWatermark, watermarkText) { bitmap ->
            if (bitmap == null) {
                _uiState.update { it.copy(photoMode = it.photoMode.copy(isSaving = false)) }
                emitToast(UiToast.PhotoSaveFailed)
                return@provider
            }
            viewModelScope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    try {
                        PhotoCaptureHelper.encodePngBytes(bitmap)
                    } finally {
                        runCatching { bitmap.recycle() }
                    }
                }
                if (bytes == null) {
                    _uiState.update { it.copy(photoMode = it.photoMode.copy(isSaving = false)) }
                    emitToast(UiToast.PhotoSaveFailed)
                    return@launch
                }
                val fileName = PhotoCaptureHelper.buildFileName()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val saved = withContext(Dispatchers.IO) {
                        PhotoCaptureHelper.savePngToMediaStore(getApplication(), bytes, fileName)
                    }
                    _uiState.update { it.copy(photoMode = it.photoMode.copy(isSaving = false)) }
                    emitToast(if (saved) UiToast.PhotoSaved else UiToast.PhotoSaveFailed)
                } else {
                    _uiState.update { it.copy(photoMode = it.photoMode.copy(isSaving = false)) }
                    onNeedsSafSave(bytes, fileName)
                }
            }
        }
    }

    fun savePhotoToSafUri(uri: Uri?, pngBytes: ByteArray) {
        if (uri == null) {
            emitToast(UiToast.PhotoSaveCancelled)
            return
        }
        _uiState.update { it.copy(photoMode = it.photoMode.copy(isSaving = true)) }
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                PhotoCaptureHelper.writePngToUri(getApplication(), uri, pngBytes)
            }
            _uiState.update { it.copy(photoMode = it.photoMode.copy(isSaving = false)) }
            emitToast(if (saved) UiToast.PhotoSaved else UiToast.PhotoSaveFailed)
        }
    }

    fun dismissMorningSummary() {
        _uiState.update { it.copy(morningSummary = null) }
    }

    fun onContinueClicked() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            val snapshot = repository.loadActiveSave() ?: return@launch
            withContext(Dispatchers.IO) { hudPreferenceStore.writeHasEverPlayedTrue() }
            lastLoadedSnapshot = snapshot
            lastObservedWeather = snapshot.world.weather
            val loadedTool = snapshot.player.selectedToolId.takeIf { it.isNotBlank() } ?: ItemIds.TOOL_HAND
            val loadedWaypoint = WaypointCatalog.normalizeId(snapshot.player.activeWaypointId)
            lastObservedDbToolId = snapshot.player.selectedToolId
            lastObservedDbWaypointId = snapshot.player.activeWaypointId
            lastObservedDbBikeColor = BikeColors.normalize(snapshot.bike.colorId)
            cancelLiveFishingIfActive()
            inputState.clearBikeInputs()
            dispatchEngine(EngineCommand.SetActiveTalkNpc(null))
            dispatchEngine(EngineCommand.LoadSnapshot(snapshot, enterGameplay = true))
            dispatchEngine(EngineCommand.SelectTool(loadedTool))
            _uiState.update {
                it.copy(
                    overlay = OverlayScreen.PLAYING,
                    hasEverPlayed = true,
                    moneyTaka = snapshot.player.moneyTaka,
                    energyCondition = snapshot.player.energyCondition.coerceIn(0, FarmingBalance.ENERGY_MAX),
                    selectedToolId = loadedTool,
                    selectedSeedCrop = seedCropForTool(loadedTool) ?: CropType.RICE,
                    activeWaypointId = loadedWaypoint,
                    isExpandedMapOpen = false,
                    isSmartphoneOpen = false,
                    smartphoneApp = SmartphoneApp.HOME,
                    bike = snapshot.bike,
                    hud = it.hud.copy(
                        posX = snapshot.player.posX,
                        posZ = snapshot.player.posZ,
                        yawDegrees = snapshot.player.yawDegrees,
                        bikeX = snapshot.bike.posX,
                        bikeZ = snapshot.bike.posZ,
                        isRidingBike = false,
                        bikeSpeedKmh = 0,
                        bikeGear = 0,
                        bikeHeadlightOn = snapshot.bike.headlightOn,
                    ),
                    showNewGameConfirm = false,
                    activeInteractable = null,
                    selectedPlotId = null,
                    selectedShelterBuildingId = null,
                    activeNpcId = null,
                    lastGiftFeedback = null,
                    morningSummary = null,
                    fishingState = null,
                    liveFishing = null,
                    photoMode = PhotoModeState(),
                )
            }
            resetReticleCache()
            refreshSubCellReticle(_uiState.value)
        }
    }

    fun onNewGameClicked() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        val state = _uiState.value
        // Triple-lock interlock: once a save exists or the player has ever started, never allow reset.
        if (!state.isInitialSaveCheckComplete || state.hasActiveSave || state.hasEverPlayed) {
            _uiState.update { it.copy(showNewGameConfirm = false) }
            if (state.hasActiveSave) {
                onContinueClicked()
            }
            return
        }
        confirmStartNewGame()
    }

    fun dismissNewGameConfirm() {
        _uiState.update { it.copy(showNewGameConfirm = false) }
    }

    fun confirmStartNewGame() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        val state = _uiState.value
        // Synchronous lock check before launching coroutine.
        if (!state.isInitialSaveCheckComplete || state.hasActiveSave || state.hasEverPlayed) {
            _uiState.update { it.copy(showNewGameConfirm = false) }
            if (state.hasActiveSave) {
                onContinueClicked()
            }
            return
        }
        viewModelScope.launch {
            // Re-verify persistent disk locks right before creating a brand-new village.
            val existingSave = repository.loadActiveSave()
            val stickyPlayed = hudPreferenceStore.readHasEverPlayed()
            if (existingSave != null || stickyPlayed) {
                if (existingSave != null && !stickyPlayed) {
                    withContext(Dispatchers.IO) { hudPreferenceStore.writeHasEverPlayedTrue() }
                }
                _uiState.update {
                    it.copy(
                        hasActiveSave = existingSave != null,
                        hasEverPlayed = true,
                        showNewGameConfirm = false,
                    )
                }
                if (existingSave != null) {
                    onContinueClicked()
                }
                return@launch
            }
            val snapshot = repository.startNewGame()
            withContext(Dispatchers.IO) { hudPreferenceStore.writeHasEverPlayedTrue() }
            lastLoadedSnapshot = snapshot
            lastObservedWeather = snapshot.world.weather
            val loadedTool = snapshot.player.selectedToolId.takeIf { it.isNotBlank() } ?: ItemIds.TOOL_HAND
            lastObservedDbToolId = snapshot.player.selectedToolId
            lastObservedDbWaypointId = ""
            lastObservedDbBikeColor = BikeColors.normalize(snapshot.bike.colorId)
            lastBikeInEcoReserve = false
            cancelLiveFishingIfActive()
            inputState.clearBikeInputs()
            dispatchEngine(EngineCommand.SetActiveTalkNpc(null))
            dispatchEngine(EngineCommand.LoadSnapshot(snapshot, enterGameplay = true))
            dispatchEngine(EngineCommand.SelectTool(loadedTool))
            _uiState.update {
                it.copy(
                    overlay = OverlayScreen.PLAYING,
                    hasActiveSave = true,
                    hasEverPlayed = true,
                    moneyTaka = snapshot.player.moneyTaka,
                    energyCondition = snapshot.player.energyCondition,
                    selectedToolId = loadedTool,
                    selectedSeedCrop = seedCropForTool(loadedTool) ?: CropType.RICE,
                    activeWaypointId = "",
                    isExpandedMapOpen = false,
                    isSmartphoneOpen = false,
                    smartphoneApp = SmartphoneApp.HOME,
                    bike = snapshot.bike,
                    hud = it.hud.copy(
                        posX = snapshot.player.posX,
                        posZ = snapshot.player.posZ,
                        yawDegrees = snapshot.player.yawDegrees,
                        bikeX = snapshot.bike.posX,
                        bikeZ = snapshot.bike.posZ,
                        fuelPercent = snapshot.bike.fuelPercent,
                        isRidingBike = false,
                        bikeSpeedKmh = 0,
                        bikeGear = 0,
                        bikeHeadlightOn = snapshot.bike.headlightOn,
                    ),
                    showNewGameConfirm = false,
                    activeInteractable = null,
                    selectedPlotId = null,
                    selectedShelterBuildingId = null,
                    activeNpcId = null,
                    lastGiftFeedback = null,
                    morningSummary = null,
                    fishingState = null,
                    liveFishing = null,
                    photoMode = PhotoModeState(),
                )
            }
            resetReticleCache()
            refreshSubCellReticle(_uiState.value)
            emitToast(UiToast.NewGameStarted)
        }
    }

    fun openPause() {
        if (_uiState.value.overlay != OverlayScreen.PLAYING) return
        cancelLiveFishingIfActive()
        voiceManager.stop()
        snoreAudioPlayer.stop()
        inputState.clearBikeInputs()
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.SetPaused(true))
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.PAUSED,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
                interiorRoom = InteriorRoomEngine.finishBedSleep(it.interiorRoom),
            )
        }
    }

    fun resumeGame() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        voiceManager.stop()
        snoreAudioPlayer.stop()
        fishingResolved.set(true)
        dispatchEngine(EngineCommand.SetActiveTalkNpc(null))
        dispatchEngine(EngineCommand.SetPhotoMode(active = false, frozen = false))
        dispatchEngine(EngineCommand.SetPaused(false))
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.PLAYING,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
                activeInteractable = null,
                selectedPlotId = null,
                selectedShelterBuildingId = null,
                activeNpcId = null,
                lastGiftFeedback = null,
                morningSummary = null,
                fishingState = null,
                photoMode = PhotoModeState(),
                interiorRoom = InteriorRoomEngine.finishBedSleep(it.interiorRoom),
            )
        }
    }

    fun openSettings() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        val prev = _uiState.value.overlay
        _uiState.update {
            it.copy(
                previousOverlay = prev,
                overlay = OverlayScreen.SETTINGS,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
            )
        }
    }

    fun openAbout() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        val prev = _uiState.value.overlay
        _uiState.update {
            it.copy(
                previousOverlay = prev,
                overlay = OverlayScreen.ABOUT,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
            )
        }
    }

    fun closeSecondaryOverlay() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        val target = when (_uiState.value.previousOverlay) {
            OverlayScreen.PAUSED -> OverlayScreen.PAUSED
            OverlayScreen.MAIN_MENU -> OverlayScreen.MAIN_MENU
            else -> OverlayScreen.MAIN_MENU
        }
        _uiState.update { it.copy(overlay = target) }
    }

    fun manualSave() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            persistCurrentState(showToast = true)
            syncGrowthFromEngine(notifyRain = false, notifyReady = true)
        }
    }

    fun returnToMainMenu() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            persistCurrentState(showToast = false)
            syncGrowthFromEngine(notifyRain = false, notifyReady = false)
            fishingResolved.set(true)
            cancelLiveFishingIfActive()
            voiceManager.stop()
            snoreAudioPlayer.stop()
            inputState.clearBikeInputs()
            dispatchEngine(EngineCommand.SetActiveTalkNpc(null))
            dispatchEngine(EngineCommand.EnterMenuOrbit)
            _uiState.update {
                it.copy(
                    overlay = OverlayScreen.MAIN_MENU,
                    isExpandedMapOpen = false,
                    isSmartphoneOpen = false,
                    smartphoneApp = SmartphoneApp.HOME,
                    hud = it.hud.copy(isRidingBike = false, bikeSpeedKmh = 0, bikeGear = 0),
                    activeInteractable = null,
                    selectedPlotId = null,
                    selectedShelterBuildingId = null,
                    activeNpcId = null,
                    lastGiftFeedback = null,
                    morningSummary = null,
                    interiorRoom = InteriorRoomEngine.exitToOutside(it.interiorRoom),
                    fishingState = null,
                    liveFishing = null,
                    photoMode = PhotoModeState(),
                )
            }
        }
    }

    fun toggleCameraMode() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        val next = if (_uiState.value.settings.cameraMode == CameraMode.FIRST_PERSON) {
            CameraMode.THIRD_PERSON
        } else {
            CameraMode.FIRST_PERSON
        }
        setCameraMode(next)
    }

    fun setCameraMode(mode: CameraMode) {
        dispatchEngine(EngineCommand.SetCameraMode(mode, animate = true))
        viewModelScope.launch {
            repository.updateSettings { it.copy(cameraMode = mode) }
        }
    }

    fun cycleThirdPersonDistance() {
        val current = _uiState.value.settings.thirdPersonDistance
        val next = when {
            current < 3.6f -> 4.6f
            current < 5.6f -> 6.4f
            else -> 3.0f
        }
        dispatchEngine(EngineCommand.SetThirdPersonDistance(next))
        viewModelScope.launch {
            repository.updateSettings { it.copy(thirdPersonDistance = next) }
        }
    }

    fun toggleRun() {
        val active = inputState.toggleRun()
        _uiState.update { it.copy(hud = it.hud.copy(isRunning = active)) }
    }

    fun setLanguage(language: AppLanguage) {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            repository.updateSettings { it.copy(languageCode = language.code) }
        }
    }

    fun toggleLanguage() {
        val next = if (_uiState.value.language == AppLanguage.BENGALI) {
            AppLanguage.ENGLISH
        } else {
            AppLanguage.BENGALI
        }
        setLanguage(next)
    }

    fun setGraphicsQuality(quality: GraphicsQuality) {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.ApplyGraphics(quality))
        viewModelScope.launch {
            repository.updateSettings { it.copy(graphicsQuality = quality) }
        }
    }

    fun setControlSensitivity(value: Float) {
        val clamped = value.coerceIn(0.4f, 2.0f)
        inputState.sensitivity = clamped
        viewModelScope.launch {
            repository.updateSettings { it.copy(controlSensitivity = clamped) }
        }
    }

    fun setInvertCameraY(enabled: Boolean) {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        inputState.invertCameraY = enabled
        _uiState.update { it.copy(invertCameraY = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            hudPreferenceStore.writeInvertCameraY(enabled)
        }
    }

    fun setCameraSmoothing(value: Float) {
        val clamped = if (value.isFinite()) value.coerceIn(0f, 1f) else HudPreferenceStore.DEFAULT_CAMERA_SMOOTHING
        inputState.cameraSmoothing = clamped
        _uiState.update { it.copy(cameraSmoothing = clamped) }
        viewModelScope.launch(Dispatchers.IO) {
            hudPreferenceStore.writeCameraSmoothing(clamped)
        }
    }

    fun panZoomInteriorRoom(dxNormalized: Float, dyNormalized: Float, zoomFactor: Float = 1f) {
        _uiState.update { state ->
            state.copy(
                interiorRoom = InteriorRoomEngine.applyPanZoom(
                    state = state.interiorRoom,
                    dxNormalized = dxNormalized,
                    dyNormalized = dyNormalized,
                    zoomFactor = zoomFactor,
                )
            )
        }
    }

    fun setMusicVolume(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        audioManager.updateVolumes(clamped, audioManager.sfxVolume)
        viewModelScope.launch {
            repository.updateSettings { it.copy(musicVolume = clamped) }
        }
    }

    fun setSfxVolume(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        audioManager.updateVolumes(audioManager.musicVolume, clamped)
        viewModelScope.launch {
            repository.updateSettings { it.copy(sfxVolume = clamped) }
        }
    }

    fun previewSfxVolume() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, allowPitchJitter = false)
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(hapticsEnabled = enabled) }
            if (enabled) {
                hapticSeq += 1L
                val id = hapticSeq
                _uiState.update { it.copy(hapticSignal = HapticSignal(id, HapticKind.LIGHT)) }
            }
        }
    }

    fun setShowMinimap(enabled: Boolean) {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            repository.updateSettings { it.copy(showMinimap = enabled) }
        }
    }

    fun setSmartCleanHud(enabled: Boolean) {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        _uiState.update { it.copy(smartCleanHud = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            hudPreferenceStore.writeSmartCleanHud(enabled)
        }
    }

    fun setNpcVoiceEnabled(enabled: Boolean) {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        if (!enabled) voiceManager.stop()
        _uiState.update { it.copy(npcVoiceEnabled = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            hudPreferenceStore.writeNpcVoiceEnabled(enabled)
        }
    }

    fun speakNpcDialogueLine(npcId: String, text: String) {
        val state = _uiState.value
        voiceManager.speakNpcLine(
            npcId = npcId,
            text = text,
            preferBengali = state.language == AppLanguage.BENGALI,
            voiceEnabled = state.npcVoiceEnabled,
        )
    }

    fun stopNpcVoice() {
        voiceManager.stop()
    }

    fun enterInteriorRoom(target: RoomId) {
        if (target == RoomId.OUTSIDE) {
            exitInteriorRoom()
            return
        }
        val state = _uiState.value
        if (state.overlay != OverlayScreen.PLAYING && state.overlay != OverlayScreen.INTERACT) return
        if (state.hud.isRidingBike || state.hud.isBoating) return
        cancelLiveFishingIfActive()
        voiceManager.stop()
        snoreAudioPlayer.stop()
        inputState.clearTransient()
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 0.92f)
        emitHaptic(HapticKind.LIGHT)
        dispatchEngine(EngineCommand.SetPaused(true))
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.PLAYING,
                activeInteractable = null,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
                isExpansionHubOpen = false,
                smartphoneApp = SmartphoneApp.HOME,
                interiorRoom = InteriorRoomEngine.enterRoom(
                    state = it.interiorRoom,
                    target = target,
                    outdoorX = it.hud.posX,
                    outdoorZ = it.hud.posZ,
                    outdoorYawDeg = it.hud.yawDegrees,
                ),
            )
        }
    }

    fun toggleInteriorDoor() {
        val state = _uiState.value
        val room = state.interiorRoom.currentRoom
        if (room == RoomId.OUTSIDE) return
        val next = InteriorRoomEngine.toggleDoor(state.interiorRoom, room)
        val pitch = if (next.doorStateFor(room) == com.example.domain.DoorState.OPEN) 1.06f else 0.86f
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = pitch)
        emitHaptic(HapticKind.LIGHT)
        _uiState.update { it.copy(interiorRoom = next) }
    }

    fun exitInteriorRoom() {
        val state = _uiState.value
        if (state.interiorRoom.currentRoom == RoomId.OUTSIDE) return
        snoreAudioPlayer.stop()
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 0.96f)
        emitHaptic(HapticKind.LIGHT)
        dispatchEngine(EngineCommand.SetPaused(false))
        _uiState.update {
            it.copy(
                interiorRoom = InteriorRoomEngine.exitToOutside(it.interiorRoom),
                overlay = OverlayScreen.PLAYING,
            )
        }
    }

    fun sleepOnBedInRoom() {
        val state = _uiState.value
        if (state.interiorRoom.currentRoom != RoomId.MAIN_HOUSE) return
        if (state.interiorRoom.isSleepingOnBed) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 0.80f)
        emitHaptic(HapticKind.LIGHT)
        snoreAudioPlayer.start(enabled = state.settings.sfxVolume > 0.02f)
        _uiState.update {
            it.copy(interiorRoom = InteriorRoomEngine.startBedSleep(it.interiorRoom))
        }
    }

    fun wakeUpFromBedInRoom() {
        snoreAudioPlayer.stop()
        val state = _uiState.value
        if (!state.interiorRoom.isSleepingOnBed) return
        _uiState.update {
            it.copy(interiorRoom = InteriorRoomEngine.finishBedSleep(it.interiorRoom))
        }
        restAtHomeUntilMorning()
    }

    fun openCookingFromKitchenRoom() {
        val state = _uiState.value
        if (state.interiorRoom.currentRoom != RoomId.KITCHEN) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 1.05f)
        inputState.clearTransient()
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.KITCHEN,
                activeInteractable = null,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
            )
        }
    }

    fun openDecorFromBedroom() {
        snoreAudioPlayer.stop()
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, pitchMultiplier = 1.06f)
        dispatchEngine(EngineCommand.SetPaused(false))
        _uiState.update {
            it.copy(
                interiorRoom = InteriorRoomEngine.exitToOutside(it.interiorRoom),
                overlay = OverlayScreen.PLAYING,
                isExpansionHubOpen = true,
                isExpandedMapOpen = false,
                isSmartphoneOpen = false,
            )
        }
        viewModelScope.launch {
            runCatching { expansionRepository.ensureSeededAndBackedUp(currentSimDay()) }
        }
    }

    fun consumeHaptic() {
        _uiState.update { it.copy(hapticSignal = null) }
    }

    fun importCustomCharacter(slotId: String, uri: Uri) {
        if (_uiState.value.importingCharacterSlotId != null) return
        _uiState.update { it.copy(importingCharacterSlotId = slotId) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                customCharacterRepo.importFromUri(slotId, uri)
            }
            when (result) {
                is CustomImportResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            importingCharacterSlotId = null,
                            customCharacters = state.customCharacters + (slotId to result.override),
                        )
                    }
                    audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
                    emitHaptic(HapticKind.CONFIRM)
                    dispatchEngine(EngineCommand.ReloadCharacterSlot(slotId))
                    emitToast(UiToast.CustomCharacterLoaded(slotId))
                }
                is CustomImportResult.Failure -> {
                    _uiState.update { it.copy(importingCharacterSlotId = null) }
                    emitToast(UiToast.CustomCharacterError(result.reason))
                }
            }
        }
    }

    fun rotateCustomCharacter(slotId: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                customCharacterRepo.rotateSlotYaw(slotId, deltaDeg = 90)
            } ?: return@launch
            _uiState.update { state ->
                state.copy(customCharacters = state.customCharacters + (slotId to updated))
            }
            audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
            emitHaptic(HapticKind.LIGHT)
            dispatchEngine(
                EngineCommand.UpdateCharacterAlignment(
                    slotId = slotId,
                    yawOffsetDeg = updated.yawOffsetDeg,
                    heightMultiplier = updated.heightMultiplier,
                ),
            )
        }
    }

    fun adjustCustomCharacterHeight(slotId: String, delta: Float) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                customCharacterRepo.adjustSlotHeight(slotId, delta)
            } ?: return@launch
            _uiState.update { state ->
                state.copy(customCharacters = state.customCharacters + (slotId to updated))
            }
            audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
            emitHaptic(HapticKind.LIGHT)
            dispatchEngine(
                EngineCommand.UpdateCharacterAlignment(
                    slotId = slotId,
                    yawOffsetDeg = updated.yawOffsetDeg,
                    heightMultiplier = updated.heightMultiplier,
                ),
            )
        }
    }

    fun resetCustomCharacter(slotId: String) {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) {
                customCharacterRepo.resetSlot(slotId)
            }
            _uiState.update { state ->
                state.copy(customCharacters = state.customCharacters - slotId)
            }
            if (removed) {
                audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
                emitHaptic(HapticKind.CONFIRM)
                dispatchEngine(EngineCommand.ReloadCharacterSlot(slotId))
                emitToast(UiToast.CustomCharacterReset(slotId))
            }
        }
    }

    fun onCustomCharacterLoadFailed(slotId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                customCharacterRepo.resetSlot(slotId)
            }
            _uiState.update { state ->
                state.copy(customCharacters = state.customCharacters - slotId)
            }
            emitToast(UiToast.CustomCharacterRenderFallback(slotId))
        }
    }

    fun restAtHomeUntilMorning() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.RestUntilMorning)
        val payload = capturePayloadProvider?.invoke()
        val newDay = (payload?.currentDay ?: (_uiState.value.hud.currentDay + 1)).coerceAtLeast(1)
        viewModelScope.launch {
            if (payload != null) {
                repository.restAndAdvanceWorld(payload)?.also {
                    markSavedCallback?.invoke()
                }
            }
            repository.progression.ensureSeededAndRefreshed(
                currentDay = newDay,
                progressionStage = _uiState.value.buildings.maxOfOrNull { it.upgradeLevel } ?: 1,
            )
            val workerMorningReport = expansionRepository.settleWorkersForNewDay(
                newDay = newDay,
                nowGameMinute = payload?.totalElapsedGameMinutes ?: _uiState.value.hud.totalElapsedGameMinutes,
                isRaining = (payload?.weather ?: _uiState.value.hud.weather) == WeatherType.RAINY,
                festivalMult = currentFestivalPriceMult(),
            )
            runCatching {
                expansionV2Repository.runDailySprinklerAutoWater(
                    currentDay = newDay,
                    nowGameMinute = payload?.totalElapsedGameMinutes ?: _uiState.value.hud.totalElapsedGameMinutes,
                )
            }
            val plots = repository.cropPlotsFlow.first()
            val animals = repository.animalsFlow.first()
            dispatchEngine(EngineCommand.SyncCropPlots(plots))
            dispatchEngine(EngineCommand.SyncAnimals(animals))
            val readyCrops = plots.count { it.isReadyToHarvest }
            val readyEggs = animals.count {
                (it.animalType == AnimalType.CHICKEN || it.animalType == AnimalType.DUCK) && it.productionReady
            }
            val readyMilk = animals.count { it.animalType == AnimalType.COW && it.productionReady }
            val readyFish = animals
                .filter { it.animalType == AnimalType.POND_FISH_BATCH && it.productionReady }
                .sumOf { it.quantity.coerceAtLeast(1) }
            pushWorkersToEngine()
            resumeGame()
            _uiState.update {
                it.copy(
                    morningSummary = MorningSummaryState(
                        newDay = newDay,
                        season = SeasonCalendar.seasonForDay(newDay),
                        isHaatDay = SeasonCalendar.isHaatDay(newDay),
                        readyCrops = readyCrops,
                        readyEggs = readyEggs,
                        readyMilk = readyMilk,
                        readyFish = readyFish,
                        workerReport = workerMorningReport.takeIf { r ->
                            r.activeWorkers > 0 || r.pausedWorkers > 0 || r.unpaidPausedWorkers > 0
                        },
                    )
                )
            }
            emitHaptic(HapticKind.CONFIRM)
            emitToast(UiToast.RestedMorning)
        }
    }

    fun cycleWeatherForPreview() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.CycleWeather)
        viewModelScope.launch {
            persistCurrentState(showToast = false)
            val sync = syncGrowthFromEngine(notifyRain = false, notifyReady = true)
            if (sync != null && sync.newlyRainWateredCount > 0) {
                emitToast(UiToast.RainWateredPlots)
            } else {
                emitToast(UiToast.WeatherChanged)
            }
        }
    }

    fun onAppBackgrounded() {
        audioManager.pauseAll()
        voiceManager.stop()
        snoreAudioPlayer.stop()
        cancelLiveFishingIfActive()
        inputState.clearBikeInputs()
        _uiState.update {
            it.copy(interiorRoom = InteriorRoomEngine.finishBedSleep(it.interiorRoom))
        }
        val state = _uiState.value
        val inWorld = state.overlay in setOf(
            OverlayScreen.PLAYING,
            OverlayScreen.PAUSED,
            OverlayScreen.INTERACT,
            OverlayScreen.FARM_PLOT,
            OverlayScreen.INVENTORY,
            OverlayScreen.MARKET,
            OverlayScreen.POND_GHAT,
            OverlayScreen.ANIMAL_SHELTER,
            OverlayScreen.MISSIONS,
            OverlayScreen.NPC_DIALOGUE,
            OverlayScreen.KITCHEN,
            OverlayScreen.FISHING_MINIGAME,
            OverlayScreen.PHOTO_MODE,
        )
        if (inWorld) {
            viewModelScope.launch {
                persistCurrentState(showToast = false)
                syncGrowthFromEngine(notifyRain = false, notifyReady = false)
            }
        }
    }

    fun clearToast() {
        _uiState.update { it.copy(toast = null) }
    }

    private fun emitLivestockError(res: LivestockActionResult) {
        when (res) {
            is LivestockActionResult.InsufficientFunds -> emitToast(UiToast.InsufficientFunds(res.required))
            is LivestockActionResult.InsufficientEnergy -> emitToast(UiToast.LowEnergy(res.required))
            is LivestockActionResult.MissingFeed -> emitToast(UiToast.MissingItem(res.feedItemId))
            LivestockActionResult.AlreadyWellFed -> emitToast(UiToast.AlreadyWellFed)
            is LivestockActionResult.ShelterFull -> emitToast(UiToast.ShelterFull)
            LivestockActionResult.NothingReady -> emitToast(UiToast.NothingReady)
            else -> emitToast(UiToast.InvalidAction)
        }
    }

    private fun triggerAnimalCue(type: AnimalType) {
        val cue = when (type) {
            AnimalType.CHICKEN -> AudioCue.SFX_ANIMAL_CHICKEN
            AnimalType.DUCK -> AudioCue.SFX_ANIMAL_DUCK
            AnimalType.COW -> AudioCue.SFX_ANIMAL_COW
            AnimalType.POND_FISH_BATCH -> AudioCue.SFX_WATER_SPLASH
        }
        audioManager.triggerCue(cue)
    }

    private fun celebrateCompletedMissions(missionIds: List<String>) {
        if (missionIds.isEmpty()) return
        viewModelScope.launch {
            for (missionId in missionIds) {
                delay(1_500L)
                emitToast(UiToast.MissionCompleted(missionId))
            }
        }
    }

    private fun isBengali(): Boolean = _uiState.value.language == AppLanguage.BENGALI

    private fun currentSimDay(): Int =
        (capturePayloadProvider?.invoke()?.currentDay ?: _uiState.value.hud.currentDay).coerceAtLeast(1)

    private fun currentSimClock(): Pair<Double, Boolean> {
        val payload = capturePayloadProvider?.invoke()
        return if (payload != null) {
            payload.totalElapsedGameMinutes to (payload.weather == WeatherType.RAINY)
        } else {
            val hud = _uiState.value.hud
            hud.totalElapsedGameMinutes to (hud.weather == WeatherType.RAINY)
        }
    }

    private suspend fun syncGrowthFromEngine(notifyRain: Boolean, notifyReady: Boolean): GrowthSyncResult? {
        if (!_uiState.value.hasActiveSave) return null
        val (nowMin, raining) = currentSimClock()
        val cropRes = repository.farming.syncCropGrowth(nowMin, raining)
        val livestockRes = repository.homestead.syncLivestock(nowMin)
        when {
            notifyReady && cropRes.newlyReadyCount > 0 -> emitToast(UiToast.CropsReady(cropRes.newlyReadyCount))
            notifyReady && livestockRes.newlyReadyCount > 0 -> emitToast(UiToast.LivestockReady(livestockRes.newlyReadyCount))
            notifyRain && cropRes.newlyRainWateredCount > 0 -> emitToast(UiToast.RainWateredPlots)
        }
        return cropRes.copy(livestockNewlyReadyCount = livestockRes.newlyReadyCount)
    }

    private suspend fun persistCurrentState(showToast: Boolean) {
        if (!_uiState.value.hasActiveSave) return
        val payload = capturePayloadProvider?.invoke() ?: return
        val saved = repository.saveProgress(payload)
        if (saved) {
            lastLoadedSnapshot = lastLoadedSnapshot?.let { existing ->
                existing.copy(
                    player = existing.player.copy(
                        posX = payload.posX,
                        posY = payload.posY,
                        posZ = payload.posZ,
                        yawDegrees = payload.yawDegrees,
                    ),
                    world = existing.world.copy(
                        currentDay = payload.currentDay,
                        timeOfDayMinutes = payload.timeOfDayMinutes,
                        weather = payload.weather,
                        weatherDurationLeftMinutes = payload.weatherDurationLeftMinutes,
                        totalElapsedGameMinutes = payload.totalElapsedGameMinutes,
                    ),
                    settings = _uiState.value.settings,
                    bike = _uiState.value.bike,
                )
            }
            markSavedCallback?.invoke()
            if (showToast) emitToast(UiToast.Saved)
        }
    }

    private fun emitPopup(
        @StringRes labelRes: Int,
        arg1: String = "",
        arg2: String = "",
        isPositive: Boolean = true,
        isGold: Boolean = false,
    ) {
        popupSeq += 1L
        val id = popupSeq
        val popup = FloatingPopup(
            id = id,
            labelRes = labelRes,
            arg1 = arg1,
            arg2 = arg2,
            isPositive = isPositive,
            isGold = isGold,
        )
        _uiState.update { state ->
            state.copy(floatingPopups = (state.floatingPopups + popup).takeLast(4))
        }
        viewModelScope.launch {
            delay(1_550L)
            _uiState.update { state ->
                state.copy(floatingPopups = state.floatingPopups.filterNot { it.id == id })
            }
        }
    }

    private fun emitHaptic(kind: HapticKind) {
        if (!_uiState.value.settings.hapticsEnabled) return
        hapticSeq += 1L
        val id = hapticSeq
        _uiState.update { it.copy(hapticSignal = HapticSignal(id, kind)) }
    }

    private fun cancelLiveFishingIfActive() {
        liveFishingCatchGuard.set(true)
        if (_uiState.value.liveFishing != null) {
            dispatchEngine(EngineCommand.CancelLiveFishing)
            _uiState.update { it.copy(liveFishing = null) }
        }
    }

    private fun resetReticleCache() {
        lastReticlePlotId = -1
        lastReticleCellIndex = -1
        lastReticleStatus = ReticleStatus.HIDDEN
    }

    private fun refreshSubCellReticle(state: GameUiState) {
        val target = if (
            state.overlay == OverlayScreen.PLAYING &&
            state.liveFishing == null &&
            !state.hud.isBoating &&
            !state.hud.isRidingBike &&
            state.selectedToolId != ItemIds.TOOL_FISHING_ROD
        ) {
            state.hud.targetedSubCell
        } else null

        val status = if (target != null) {
            val plot = state.cropPlots.firstOrNull { it.plotId == target.plotId }
            if (plot == null) {
                ReticleStatus.HIDDEN
            } else if (state.selectedToolId == ItemIds.TOOL_HAND) {
                if (plot.cropType != null &&
                    plot.isReadyToHarvest &&
                    SubCellFarmingEngine.isSet(SubCellFarmingEngine.effectivePlantedMask(plot), target.cellIndex)
                ) {
                    ReticleStatus.HARVEST
                } else {
                    ReticleStatus.HIDDEN
                }
            } else {
                val seedId = GameCatalog.cropFor(state.selectedSeedCrop).seedItemId
                SubCellFarmingEngine.resolveToolAction(
                    toolId = state.selectedToolId,
                    selectedSeed = state.selectedSeedCrop,
                    plot = plot,
                    cellIndex = target.cellIndex,
                    hasSeedInBag = state.ownedQuantity(seedId) > 0,
                    hasFertilizerInBag = state.ownedQuantity(ItemIds.FERTILIZER_COMPOST) > 0,
                ).reticleStatus
            }
        } else {
            ReticleStatus.HIDDEN
        }

        val emitTarget = if (status == ReticleStatus.HIDDEN) null else target
        val plotId = emitTarget?.plotId ?: -1
        val cellIdx = emitTarget?.cellIndex ?: -1
        if (plotId == lastReticlePlotId && cellIdx == lastReticleCellIndex && status == lastReticleStatus) {
            return
        }
        lastReticlePlotId = plotId
        lastReticleCellIndex = cellIdx
        lastReticleStatus = status
        dispatchEngine(EngineCommand.UpdateSubCellReticle(emitTarget, status))
    }

    private fun seedCropForTool(toolId: String): CropType? = when (toolId) {
        ItemIds.SEED_RICE -> CropType.RICE
        ItemIds.SEED_POTATO -> CropType.POTATO
        ItemIds.SEED_TOMATO -> CropType.TOMATO
        else -> null
    }

    private fun emitThrottledFarmToast(toast: UiToast) {
        val now = System.currentTimeMillis()
        if (now - lastFarmFeedbackMs >= 1_400L) {
            lastFarmFeedbackMs = now
            emitToast(toast)
        }
    }

    private fun emitToast(toast: UiToast) {
        _uiState.update { it.copy(toast = toast, toastCounter = it.toastCounter + 1) }
    }

    private fun dispatchEngine(command: EngineCommand) {
        val handler = commandHandler
        if (handler != null) {
            handler(command)
        } else {
            pendingCommands.add(command)
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.shutdown()
        snoreAudioPlayer.stop()
        audioManager.release()
    }

    companion object {
        private const val TAG = "GameViewModel"

        /**
         * Reflection-free factory safe under R8/ProGuard and Activity recreation.
         * Reuses the process-wide [AmarGramDatabase] singleton without creating duplicate instances.
         */
        val Factory: ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                require(modelClass.isAssignableFrom(GameViewModel::class.java)) {
                    "Unsupported ViewModel class: ${modelClass.name}"
                }
                val application = checkNotNull(
                    extras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]
                ) {
                    "AndroidViewModelFactory.APPLICATION_KEY is missing from CreationExtras"
                }
                return GameViewModel(
                    application = application,
                    repository = GameRepository(AmarGramDatabase.getInstance(application)),
                ) as T
            }
        }
    }
}
