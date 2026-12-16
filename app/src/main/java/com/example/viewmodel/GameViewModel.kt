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
import com.example.data.db.BuildingEntity
import com.example.data.db.CameraMode
import com.example.data.db.ConstructionStatus
import com.example.data.db.CropPlotEntity
import com.example.data.db.CropType
import com.example.data.db.GraphicsQuality
import com.example.data.db.WeatherType
import com.example.data.repository.CookingResult
import com.example.data.repository.CustomCharacterRepository
import com.example.data.repository.EatFoodResult
import com.example.data.repository.GameRepository
import com.example.data.repository.NpcGiftResult
import com.example.data.repository.NpcTalkResult
import com.example.data.repository.RodFishCatchResult
import com.example.data.repository.RodFishStartResult
import com.example.domain.AnimalZones
import com.example.domain.BuildingActionResult
import com.example.domain.BuildingIds
import com.example.domain.CropGrowthEngine
import com.example.domain.CustomImportResult
import com.example.domain.DialogueTopic
import com.example.domain.EconomyResult
import com.example.domain.FarmActionResult
import com.example.domain.FarmingBalance
import com.example.domain.FishingMiniGameEngine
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
import com.example.domain.ItemIds
import com.example.domain.LivestockActionResult
import com.example.domain.LoadedSaveSnapshot
import com.example.domain.MissionClaimResult
import com.example.domain.MorningSummaryState
import com.example.domain.NpcCatalog
import com.example.domain.OverlayScreen
import com.example.domain.PhotoFilter
import com.example.domain.PhotoModeState
import com.example.domain.PlotQuickAction
import com.example.domain.SaveStatePayload
import com.example.domain.SceneLoadStage
import com.example.domain.SeasonCalendar
import com.example.domain.SimulationHudSnapshot
import com.example.domain.UiToast
import com.example.domain.VillageConstants
import com.example.domain.formatNumberLocalized
import com.example.engine.input.TouchInputState
import com.example.engine.render.PhotoCaptureHelper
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
    data class SetCameraMode(val mode: CameraMode, val animate: Boolean) : EngineCommand
    data class SetThirdPersonDistance(val distance: Float) : EngineCommand
    data object RestUntilMorning : EngineCommand
    data object CycleWeather : EngineCommand
    data class SyncCropPlots(val plots: List<CropPlotEntity>) : EngineCommand
    data class SyncBuildings(val buildings: List<BuildingEntity>) : EngineCommand
    data class SyncAnimals(val animals: List<AnimalEntity>) : EngineCommand
    data object PlayInteractAnim : EngineCommand
    data class SetActiveTalkNpc(val npcId: String?) : EngineCommand
    data class SpawnFxBurst(val type: FxBurstType, val x: Float? = null, val y: Float? = null, val z: Float? = null) : EngineCommand
    data class SetBoating(val boating: Boolean) : EngineCommand
    data class SetPhotoMode(val active: Boolean, val frozen: Boolean) : EngineCommand
    data class AdjustPhotoZoom(val deltaMeters: Float) : EngineCommand
    data class ReloadCharacterSlot(val slotId: String) : EngineCommand
    data class UpdateCharacterAlignment(
        val slotId: String,
        val yawOffsetDeg: Int,
        val heightMultiplier: Float,
    ) : EngineCommand
}

class GameViewModel(
    application: Application,
    private val repository: GameRepository = GameRepository(AmarGramDatabase.getInstance(application)),
) : AndroidViewModel(application) {

    val inputState = TouchInputState()
    val audioManager = VillageAudioManager(application.applicationContext)
    private val customCharacterRepo = CustomCharacterRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(GameUiState())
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

    init {
        loadInitialState()
        startDatabaseObservers()

        viewModelScope.launch {
            _uiState.map { it.overlay }.distinctUntilChanged().collectLatest { overlay ->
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
                _uiState.update {
                    it.copy(
                        isInitialized = true,
                        startupError = null,
                        settings = initialSettings,
                        hasActiveSave = existingSave != null,
                        moneyTaka = existingSave?.player?.moneyTaka ?: VillageConstants.STARTING_MONEY_TAKA,
                        energyCondition = existingSave?.player?.energyCondition ?: FarmingBalance.ENERGY_MAX,
                        customCharacters = customOverrides,
                    )
                }
                if (existingSave != null) {
                    lastObservedWeather = existingSave.world.weather
                    dispatchEngine(EngineCommand.LoadSnapshot(existingSave, enterGameplay = false))
                } else {
                    dispatchEngine(EngineCommand.ApplyGraphics(initialSettings.graphicsQuality))
                    dispatchEngine(EngineCommand.SetCameraMode(initialSettings.cameraMode, animate = false))
                    dispatchEngine(EngineCommand.SetThirdPersonDistance(initialSettings.thirdPersonDistance))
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
                        _uiState.update { it.copy(settings = settings) }
                    }
            }
            launch {
                repository.hasActiveSaveFlow
                    .catch { reportDatabaseStartupError("hasActiveSaveFlow", it) }
                    .collectLatest { hasSave ->
                        _uiState.update { it.copy(hasActiveSave = hasSave) }
                    }
            }
            launch {
                repository.playerFlow
                    .catch { reportDatabaseStartupError("playerFlow", it) }
                    .collectLatest { player ->
                        if (player != null) {
                            _uiState.update {
                                it.copy(
                                    moneyTaka = player.moneyTaka,
                                    energyCondition = player.energyCondition.coerceIn(0, FarmingBalance.ENERGY_MAX),
                                )
                            }
                        }
                    }
            }
            launch {
                repository.inventoryFlow
                    .catch { reportDatabaseStartupError("inventoryFlow", it) }
                    .collectLatest { items ->
                        _uiState.update { it.copy(inventory = items) }
                    }
            }
            launch {
                repository.cropPlotsFlow
                    .catch { reportDatabaseStartupError("cropPlotsFlow", it) }
                    .collectLatest { plots ->
                        _uiState.update { it.copy(cropPlots = plots) }
                        dispatchEngine(EngineCommand.SyncCropPlots(plots))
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
        }
    }

    private fun reportDatabaseStartupError(source: String, throwable: Throwable) {
        Log.e(TAG, "Non-destructive database error during $source", throwable)
        val detail = throwable.message?.takeIf { it.isNotBlank() } ?: throwable.javaClass.simpleName
        _uiState.update { state ->
            if (state.startupError == null) {
                state.copy(startupError = detail)
            } else {
                state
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
        var replayedSnapshot = false
        if (pendingCommands.isNotEmpty()) {
            val copy = pendingCommands.toList()
            pendingCommands.clear()
            for (cmd in copy) {
                if (cmd is EngineCommand.LoadSnapshot) replayedSnapshot = true
                onCommand(cmd)
            }
        }
        val snapshot = _uiState.value
        if (snapshot.isInitialized && !replayedSnapshot) {
            onCommand(EngineCommand.ApplyGraphics(snapshot.settings.graphicsQuality))
            onCommand(EngineCommand.SetCameraMode(snapshot.settings.cameraMode, animate = false))
            onCommand(EngineCommand.SetThirdPersonDistance(snapshot.settings.thirdPersonDistance))
            val saved = lastLoadedSnapshot
            if (saved != null) {
                onCommand(
                    EngineCommand.LoadSnapshot(
                        snapshot = saved.copy(settings = snapshot.settings),
                        enterGameplay = snapshot.overlay != OverlayScreen.MAIN_MENU,
                    )
                )
            }
            when (snapshot.overlay) {
                OverlayScreen.MAIN_MENU -> onCommand(EngineCommand.EnterMenuOrbit)
                OverlayScreen.PLAYING -> onCommand(EngineCommand.SetPaused(false))
                OverlayScreen.PHOTO_MODE -> {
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
        _uiState.update {
            it.copy(
                isRendererReady = false,
                rendererError = message,
                rendererUnsupportedGles = unsupportedGles,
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

    fun onHudSnapshot(snapshot: SimulationHudSnapshot) {
        val prevWeather = lastObservedWeather
        lastObservedWeather = snapshot.weather
        _uiState.update { it.copy(hud = snapshot) }
        if (prevWeather != WeatherType.RAINY && snapshot.weather == WeatherType.RAINY && _uiState.value.hasActiveSave) {
            viewModelScope.launch {
                syncGrowthFromEngine(notifyRain = true, notifyReady = true)
            }
        }
    }

    fun onInteractTriggered(zone: InteractableZone) {
        if (_uiState.value.overlay != OverlayScreen.PLAYING) return
        when (zone.type) {
            InteractableType.MARKET_STALL -> openMarket()
            InteractableType.KITCHEN -> openKitchen()
            InteractableType.VILLAGER_NPC -> zone.npcId?.let { openNpcDialogue(it, playClick = false) }
            InteractableType.CROP_PLOT -> {
                val plotId = zone.plotId ?: return
                val plot = _uiState.value.cropPlots.firstOrNull { it.plotId == plotId } ?: return
                when (CropGrowthEngine.nextQuickAction(plot)) {
                    PlotQuickAction.TILL -> tillPlot(plotId)
                    PlotQuickAction.WATER -> waterPlot(plotId)
                    PlotQuickAction.HARVEST -> harvestPlot(plotId)
                    PlotQuickAction.PLANT, PlotQuickAction.INSPECT -> openPlotSheet(plotId)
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
                    )
                }
            }
        }
    }

    fun openPlotSheet(plotId: Int) {
        if (_uiState.value.overlay != OverlayScreen.PLAYING) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.SetPaused(true))
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.FARM_PLOT,
                selectedPlotId = plotId,
            )
        }
        viewModelScope.launch {
            syncGrowthFromEngine(notifyRain = false, notifyReady = false)
        }
    }

    fun openInventory() {
        if (_uiState.value.overlay != OverlayScreen.PLAYING) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.SetPaused(true))
        _uiState.update { it.copy(overlay = OverlayScreen.INVENTORY) }
    }

    fun openMarket() {
        if (_uiState.value.overlay != OverlayScreen.PLAYING) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.SetPaused(true))
        _uiState.update { it.copy(overlay = OverlayScreen.MARKET) }
        viewModelScope.launch {
            persistCurrentState(showToast = false)
        }
    }

    fun openPondGhat() {
        if (_uiState.value.overlay != OverlayScreen.PLAYING) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.SetPaused(true))
        _uiState.update { it.copy(overlay = OverlayScreen.POND_GHAT) }
        viewModelScope.launch {
            syncGrowthFromEngine(notifyRain = false, notifyReady = false)
        }
    }

    fun openAnimalShelter(buildingId: String) {
        if (_uiState.value.overlay != OverlayScreen.PLAYING) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.SetPaused(true))
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.ANIMAL_SHELTER,
                selectedShelterBuildingId = buildingId,
            )
        }
        viewModelScope.launch {
            syncGrowthFromEngine(notifyRain = false, notifyReady = false)
        }
    }

    fun openMissions() {
        if (_uiState.value.overlay != OverlayScreen.PLAYING) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.SetPaused(true))
        _uiState.update { it.copy(overlay = OverlayScreen.MISSIONS) }
    }

    fun openKitchen() {
        if (_uiState.value.overlay != OverlayScreen.PLAYING) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.SetPaused(true))
        _uiState.update { it.copy(overlay = OverlayScreen.KITCHEN, activeInteractable = null) }
    }

    fun openNpcDialogue(npcId: String, playClick: Boolean = true) {
        val current = _uiState.value.overlay
        if (current != OverlayScreen.PLAYING &&
            current != OverlayScreen.INTERACT &&
            current != OverlayScreen.MARKET
        ) return
        if (NpcCatalog.byId(npcId) == null) return
        if (playClick) audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.SetPaused(true))
        dispatchEngine(EngineCommand.SetActiveTalkNpc(npcId))
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.NPC_DIALOGUE,
                activeInteractable = null,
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
        dispatchEngine(EngineCommand.SetActiveTalkNpc(null))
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
                is EconomyResult.Success -> emitToast(UiToast.TeaPurchased)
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
                    dispatchEngine(EngineCommand.PlayInteractAnim)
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
        val animalType = _uiState.value.animals.firstOrNull { it.animalId == animalId }?.animalType
        viewModelScope.launch {
            when (val res = repository.homestead.feedAnimal(animalId, nowMin)) {
                is LivestockActionResult.Success -> {
                    animalType?.let(::triggerAnimalCue)
                    emitToast(UiToast.AnimalsFed(res.affectedCount))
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
                    val cue = if (zoneId == AnimalZones.COW_SHED) {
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
                        emitToast(UiToast.MilkCollected(res.produceQuantity))
                    } else {
                        emitToast(UiToast.EggsCollected(res.produceQuantity))
                    }
                    celebrateCompletedMissions(res.completedMissionIds)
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
                    dispatchEngine(EngineCommand.PlayInteractAnim)
                    audioManager.triggerCue(AudioCue.SFX_FARM_HARVEST)
                    if (zoneId == AnimalZones.COW_SHED) {
                        emitToast(UiToast.MilkCollected(res.produceQuantity))
                    } else {
                        emitToast(UiToast.EggsCollected(res.produceQuantity))
                    }
                    celebrateCompletedMissions(res.completedMissionIds)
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
                    if (res.isNewConstruction) {
                        emitToast(UiToast.BuildingConstructed(buildingId))
                    } else {
                        emitToast(UiToast.BuildingUpgraded(buildingId, res.building.upgradeLevel))
                    }
                    celebrateCompletedMissions(res.completedMissionIds)
                    delay(150L)
                    persistCurrentState(showToast = false)
                }
                is BuildingActionResult.InsufficientFunds -> emitToast(UiToast.InsufficientFunds(res.required))
                is BuildingActionResult.MissingMaterials -> emitToast(UiToast.MissingMaterials)
                else -> emitToast(UiToast.InvalidAction)
            }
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
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SMOKE))
                    emitPopup(
                        labelRes = R.string.popup_plus_item,
                        arg1 = formatNumberLocalized(1, isBengali()),
                        arg2 = res.outputItemId,
                        isGold = true,
                    )
                    emitHaptic(HapticKind.CONFIRM)
                    emitToast(UiToast.CookedMeal(res.outputItemId))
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
        if (ov != OverlayScreen.PLAYING && ov != OverlayScreen.POND_GHAT) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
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

    fun disembarkPondBoat() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.SetBoating(false))
        _uiState.update { it.copy(hud = it.hud.copy(isBoating = false)) }
        emitHaptic(HapticKind.LIGHT)
        emitToast(UiToast.SteppedAshore)
    }

    fun startRodFishing() {
        val ov = _uiState.value.overlay
        if (ov != OverlayScreen.POND_GHAT && ov != OverlayScreen.PLAYING) return
        viewModelScope.launch {
            when (val res = repository.villageLife.consumeRodFishingEnergy()) {
                is RodFishStartResult.Success -> {
                    fishingResolved.set(false)
                    audioManager.triggerCue(AudioCue.SFX_WATER_SPLASH)
                    dispatchEngine(EngineCommand.SpawnFxBurst(FxBurstType.SPLASH))
                    dispatchEngine(EngineCommand.SetPaused(true))
                    emitHaptic(HapticKind.LIGHT)
                    _uiState.update {
                        it.copy(
                            overlay = OverlayScreen.FISHING_MINIGAME,
                            fishingState = FishingMiniGameEngine.initial(),
                            activeInteractable = null,
                        )
                    }
                }
                is RodFishStartResult.InsufficientEnergy -> emitToast(UiToast.LowEnergy(res.required))
                RodFishStartResult.NoActiveSave -> emitToast(UiToast.InvalidAction)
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
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        val fresh = PhotoModeState()
        dispatchEngine(EngineCommand.SetPaused(false))
        dispatchEngine(EngineCommand.SetPhotoMode(active = true, frozen = fresh.isFrozen))
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.PHOTO_MODE,
                photoMode = fresh,
                morningSummary = null,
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
            lastLoadedSnapshot = snapshot
            lastObservedWeather = snapshot.world.weather
            dispatchEngine(EngineCommand.SetActiveTalkNpc(null))
            dispatchEngine(EngineCommand.LoadSnapshot(snapshot, enterGameplay = true))
            _uiState.update {
                it.copy(
                    overlay = OverlayScreen.PLAYING,
                    moneyTaka = snapshot.player.moneyTaka,
                    energyCondition = snapshot.player.energyCondition.coerceIn(0, FarmingBalance.ENERGY_MAX),
                    showNewGameConfirm = false,
                    activeInteractable = null,
                    selectedPlotId = null,
                    selectedShelterBuildingId = null,
                    activeNpcId = null,
                    lastGiftFeedback = null,
                    morningSummary = null,
                    fishingState = null,
                    photoMode = PhotoModeState(),
                )
            }
        }
    }

    fun onNewGameClicked() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        if (_uiState.value.hasActiveSave) {
            _uiState.update { it.copy(showNewGameConfirm = true) }
        } else {
            confirmStartNewGame()
        }
    }

    fun dismissNewGameConfirm() {
        _uiState.update { it.copy(showNewGameConfirm = false) }
    }

    fun confirmStartNewGame() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        viewModelScope.launch {
            val snapshot = repository.startNewGame()
            lastLoadedSnapshot = snapshot
            lastObservedWeather = snapshot.world.weather
            dispatchEngine(EngineCommand.SetActiveTalkNpc(null))
            dispatchEngine(EngineCommand.LoadSnapshot(snapshot, enterGameplay = true))
            _uiState.update {
                it.copy(
                    overlay = OverlayScreen.PLAYING,
                    hasActiveSave = true,
                    moneyTaka = snapshot.player.moneyTaka,
                    energyCondition = snapshot.player.energyCondition,
                    showNewGameConfirm = false,
                    activeInteractable = null,
                    selectedPlotId = null,
                    selectedShelterBuildingId = null,
                    activeNpcId = null,
                    lastGiftFeedback = null,
                    morningSummary = null,
                    fishingState = null,
                    photoMode = PhotoModeState(),
                )
            }
            emitToast(UiToast.NewGameStarted)
        }
    }

    fun openPause() {
        if (_uiState.value.overlay != OverlayScreen.PLAYING) return
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        dispatchEngine(EngineCommand.SetPaused(true))
        _uiState.update { it.copy(overlay = OverlayScreen.PAUSED) }
    }

    fun resumeGame() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        fishingResolved.set(true)
        dispatchEngine(EngineCommand.SetActiveTalkNpc(null))
        dispatchEngine(EngineCommand.SetPhotoMode(active = false, frozen = false))
        dispatchEngine(EngineCommand.SetPaused(false))
        _uiState.update {
            it.copy(
                overlay = OverlayScreen.PLAYING,
                activeInteractable = null,
                selectedPlotId = null,
                selectedShelterBuildingId = null,
                activeNpcId = null,
                lastGiftFeedback = null,
                morningSummary = null,
                fishingState = null,
                photoMode = PhotoModeState(),
            )
        }
    }

    fun openSettings() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        val prev = _uiState.value.overlay
        _uiState.update { it.copy(previousOverlay = prev, overlay = OverlayScreen.SETTINGS) }
    }

    fun openAbout() {
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
        val prev = _uiState.value.overlay
        _uiState.update { it.copy(previousOverlay = prev, overlay = OverlayScreen.ABOUT) }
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
            dispatchEngine(EngineCommand.SetActiveTalkNpc(null))
            dispatchEngine(EngineCommand.EnterMenuOrbit)
            _uiState.update {
                it.copy(
                    overlay = OverlayScreen.MAIN_MENU,
                    activeInteractable = null,
                    selectedPlotId = null,
                    selectedShelterBuildingId = null,
                    activeNpcId = null,
                    lastGiftFeedback = null,
                    morningSummary = null,
                    fishingState = null,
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
            val plots = repository.cropPlotsFlow.first()
            val animals = repository.animalsFlow.first()
            val readyCrops = plots.count { it.isReadyToHarvest }
            val readyEggs = animals.count {
                (it.animalType == AnimalType.CHICKEN || it.animalType == AnimalType.DUCK) && it.productionReady
            }
            val readyMilk = animals.count { it.animalType == AnimalType.COW && it.productionReady }
            val readyFish = animals
                .filter { it.animalType == AnimalType.POND_FISH_BATCH && it.productionReady }
                .sumOf { it.quantity.coerceAtLeast(1) }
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
