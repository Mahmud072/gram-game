package com.example.engine.render

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
import com.example.audio.AmbientAnimalScheduler
import com.example.audio.AudioCue
import com.example.audio.VillageAudioManager
import com.example.data.db.AnimalEntity
import com.example.data.db.AnimalType
import com.example.data.db.BikeSteeringMode
import com.example.data.db.BuildingEntity
import com.example.data.db.CameraMode
import com.example.data.db.CropPlotEntity
import com.example.data.db.GraphicsQuality
import com.example.data.db.VehicleStateEntity
import com.example.data.db.WeatherType
import com.example.data.repository.CustomCharacterRepository
import com.example.data.repository.StartupSafetyGuard
import com.example.domain.BangladeshSeason
import com.example.domain.BikeRecallOutcome
import com.example.domain.BuildingIds
import com.example.domain.CharacterActionAnim
import com.example.domain.CharacterSlotCatalog
import com.example.domain.CharacterSlotId
import com.example.domain.FxBurstType
import com.example.domain.InteractableType
import com.example.domain.InteractableZone
import com.example.domain.ItemIds
import com.example.domain.LiveFishingEngine
import com.example.domain.LiveFishingEvent
import com.example.domain.LiveFishingHudState
import com.example.domain.LiveFishingPhase
import com.example.domain.LoadedSaveSnapshot
import com.example.domain.MelaFestivalPlanner
import com.example.domain.MinimapNpcDot
import com.example.domain.NpcCatalog
import com.example.domain.PetCatalog
import com.example.domain.PetCompanionController
import com.example.domain.PhotoFilter
import com.example.domain.ReticleStatus
import com.example.domain.SaveStatePayload
import com.example.domain.SceneLoadStage
import com.example.domain.SeasonCalendar
import com.example.domain.SimulationHudSnapshot
import com.example.domain.SubCellFarmingEngine
import com.example.domain.TargetedSubCell
import com.example.domain.VillageConstants
import com.example.domain.WorkerLiveStatus
import com.example.domain.WorkerSyncEntry
import com.example.domain.WorkerTaskTarget
import com.example.domain.WorkerTasks
import com.example.engine.atmosphere.AtmosphereController
import com.example.engine.atmosphere.AtmosphereLighting
import com.example.engine.atmosphere.NightLightingPlanner
import com.example.engine.atmosphere.RealisticLightingController
import com.example.engine.traffic.TrafficSimulationController
import com.example.engine.traffic.TrafficVehicleType
import com.example.engine.atmosphere.WindField
import com.example.engine.camera.CameraController
import com.example.engine.character.ActiveBoat
import com.example.engine.character.BenchSeatController
import com.example.engine.character.BoatRideController
import com.example.engine.character.CharacterAnimState
import com.example.engine.character.CharacterController
import com.example.engine.character.MotorbikeController
import com.example.engine.character.NpcSimulationController
import com.example.engine.character.RecallBikeResult
import com.example.engine.character.WorkerSimulationController
import com.example.engine.character.WorkerTaskCompletionEvent
import com.example.engine.input.TouchInputState
import com.example.engine.world.AabbCollider
import com.example.engine.world.GroundSurface
import com.example.engine.world.ModelPlacement
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import com.google.android.filament.gltfio.Gltfio
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Core native 3D engine host wrapping Google Filament + gltfio on a persistent SurfaceView.
 * Runs the simulation & rendering loop via Choreographer, pauses cleanly when backgrounded,
 * and destroys all native handles in strict reverse order to prevent leaks or SIGSEGV.
 */
class FilamentVillageEngine(
    context: Context,
    private val input: TouchInputState,
    private val audioManager: VillageAudioManager,
    private val onLoadProgress: (Float, SceneLoadStage) -> Unit,
    private val onReady: () -> Unit,
    private val onError: (String, Boolean) -> Unit,
    private val onHudUpdated: (SimulationHudSnapshot) -> Unit,
    private val onInteractTriggered: (InteractableZone) -> Unit,
    private val onCustomCharacterLoadFailed: (String) -> Unit = {},
    private val initialSafeMode: Boolean = false,
    private val startupGuard: StartupSafetyGuard? = null,
    private val onStartupHealthy: () -> Unit = {},
    private val onLiveFishingChanged: (LiveFishingHudState?) -> Unit = {},
    private val onLiveFishingEvent: (LiveFishingEvent, Boolean) -> Unit = { _, _ -> },
    private val onBikePoseSaved: (Float, Float, Float, Double, Float) -> Unit = { _, _, _, _, _ -> },
    private val onBikeHeadlightChanged: (Boolean) -> Unit = {},
    private val onBikeDismountRejected: () -> Unit = {},
    private val onBikeRideStateChanged: (Boolean) -> Unit = {},
    private val onBikeRecallResult: (BikeRecallOutcome, Float, Float) -> Unit = { _, _, _ -> },
    private val onWorkerTaskCompleted: (WorkerTaskCompletionEvent) -> Unit = {},
    private val onWorkerStatusesUpdated: (List<WorkerLiveStatus>) -> Unit = {},
    private val onShowcaseStateChanged: (com.example.domain.CameraShowcaseSnapshot?) -> Unit = {},
) : Choreographer.FrameCallback {

    private val appContext = context.applicationContext
    private val customCharacterRepo = CustomCharacterRepository(appContext)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val choreographer = Choreographer.getInstance()
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private var displayHelper: DisplayHelper? = null

    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: View? = null
    private var camera: Camera? = null
    private var swapChain: SwapChain? = null
    private var assetLoader: VillageAssetLoader? = null

    private var sunEntity: Int = 0
    private var sunCastsShadows: Boolean = false
    private var sunHighShadows: Boolean = false
    private var indirectLight: IndirectLight? = null
    private var colorGrading: ColorGrading? = null
    private var colorGradingQuality: GraphicsQuality? = null
    private val shScratch = FloatArray(27)
    private val lastSh = FloatArray(27)
    private var hasAppliedSh: Boolean = false
    private var skybox: Skybox? = null
    private var playerAsset: FilamentAsset? = null
    private var playerAssetVisible: Boolean = true
    private var isPlayerCustomLoaded: Boolean = false
    private var characterAnimator: CharacterAnimator? = null
    private var rainAsset: FilamentAsset? = null
    private var rainVisible: Boolean = false
    private var rainScrollY: Float = 0f
    private var farmPlotRenderer: FarmPlotRenderer? = null
    private var pendingPlots: List<CropPlotEntity>? = null
    private var buildingRenderer: BuildingRenderer? = null
    private var pendingBuildings: List<BuildingEntity>? = null
    private var animalAndFishRenderer: AnimalAndFishRenderer? = null
    private var pendingAnimals: List<AnimalEntity>? = null
    private var lodManager: SceneLodManager? = null
    private var npcRenderer: NpcRenderer? = null
    private val workerController = WorkerSimulationController()
    private var workerRenderer: WorkerRenderer? = null
    private var pendingWorkerSync: Pair<List<WorkerSyncEntry>, List<WorkerTaskTarget>>? = null
    private var lastWorkerStatusEmitMs: Long = 0L
    private var dressingRenderer: VillageDressingRenderer? = null
    private var celestialRenderer: CelestialAndSkyRenderer? = null
    private var particleRenderer: VillageParticleRenderer? = null
    private var heldToolRenderer: HeldToolRenderer? = null
    private var liveFishingRenderer: LiveFishingRenderer? = null
    private var motorbikeRenderer: MotorbikeRenderer? = null
    private val trafficController = TrafficSimulationController()
    private var trafficRenderer: TrafficRenderer? = null
    private var melaRenderer: MelaRenderer? = null
    private val petController = PetCompanionController()
    private var petRenderer: PetRenderer? = null
    private var lastCameraEyeX: Float = 0f
    private var lastCameraEyeZ: Float = 0f
    private val onTrafficBell: (TrafficVehicleType, Float, Float) -> Unit = { type, vx, vz ->
        val dist = kotlin.math.hypot(vx - lastCameraEyeX, vz - lastCameraEyeZ)
        if (dist <= 26.0f) {
            val atten = (1.0f - (dist / 26.0f)).coerceIn(0f, 1f)
            val vol = (0.15f + 0.70f * atten * atten).coerceIn(0.15f, 0.85f)
            val pitch = when (type) {
                TrafficVehicleType.BICYCLE -> 1.12f
                TrafficVehicleType.EASYBIKE -> 0.86f
                TrafficVehicleType.RICKSHAW -> 1.00f
            }
            audioManager.triggerCue(AudioCue.SFX_RICKSHAW_BELL, volumeScale = vol, pitchMultiplier = pitch)
        }
    }
    private var pendingBikeState: VehicleStateEntity? = null
    private var waterAsset: FilamentAsset? = null
    private var expansionWorldRenderer: ProceduralExpansionWorldRenderer? = null
    private var manifestationRenderer: VillageManifestationRenderer? = null
    private var pendingSprinklerTier: Int = 0
    private var pendingSolarTier: Int = 0
    private var pendingPlacedFurnitureIds: Set<String> = emptySet()
    private var unlockedZoneIds: Set<String> = setOf(com.example.domain.ZoneIds.CORE_VILLAGE)
    private var currentNearbyLockedGateZoneId: String? = null
    private var attachedSurfaceRef: WeakReference<SurfaceView>? = null
    private var activeColliders: List<AabbCollider> = VillageLayout.staticColliders

    private class SwayNode(
        val rootEntity: Int,
        val x: Float,
        val y: Float,
        val z: Float,
        val yawRad: Float,
        val scale: Float,
        val amplitudeRad: Float,
    )

    private val swayNodes = mutableListOf<SwayNode>()
    private val swayScratch = FloatArray(2)

    private class WettableMaterial(
        val instance: MaterialInstance,
        val isPaved: Boolean,
    )

    private val wettableMaterials = mutableListOf<WettableMaterial>()
    private var currentRoadWetness = 0f
    private var lastAppliedWetness = -1f

    private val characterController = CharacterController()
    private val benchSeatController = BenchSeatController()
    private val boatController = BoatRideController()
    private val motorbikeController = MotorbikeController()
    private val npcController = NpcSimulationController()
    private val cameraController = CameraController()
    private val ambientAnimalScheduler = AmbientAnimalScheduler()
    private val onAmbientAnimalCue: (AudioCue, Float) -> Unit = { cue, gain ->
        audioManager.triggerCue(cue, volumeScale = gain, allowPitchJitter = true)
    }
    private val npcInteractZones: Map<String, InteractableZone> = NpcCatalog.allNpcs
        .filter { !it.isStationary }
        .associate { npc ->
            npc.id to InteractableZone(
                id = "talk_${npc.id}",
                type = InteractableType.VILLAGER_NPC,
                x = npc.homeX,
                z = npc.homeZ,
                radius = npc.talkRadius,
                npcId = npc.id,
            )
        }

    // World simulation state
    private var currentDay: Int = 1
    private var timeOfDayMinutes: Float = VillageConstants.STARTING_TIME_MINUTES
    private var weather: WeatherType = WeatherType.SUNNY
    private var weatherDurationLeft: Float = 240f
    private var totalElapsedGameMinutes: Double = VillageConstants.STARTING_TIME_MINUTES.toDouble()
    private var worldDirty: Boolean = false

    private var isGameplayActive: Boolean = false
    private var isPaused: Boolean = false
    private var isPhotoModeActive: Boolean = false
    private var isPhotoFrozen: Boolean = false
    private var visualTimeSec: Float = 0f
    private var isResumed: Boolean = false
    private val destroyed = AtomicBoolean(false)

    private fun currentSeason(): BangladeshSeason = SeasonCalendar.seasonForDay(currentDay)
    private val errorReported = AtomicBoolean(false)
    private var prefetchComplete: Boolean = false
    private var isSceneLoaded: Boolean = false
    private var nextLoadStageIndex: Int = 0
    private var hasAppliedSave: Boolean = false
    private var safeModeActive: Boolean = initialSafeMode
    private var requestedQuality: GraphicsQuality = GraphicsQuality.MEDIUM
    private var hasReceivedQualitySetting: Boolean = false
    private var graphicsQuality: GraphicsQuality = GraphicsQuality.LOW
    private var healthyFramesRendered: Int = 0
    private var enhancedQualityPromoted: Boolean = false
    private var enhancedFramesRendered: Int = 0
    private var startupMarkedHealthy: Boolean = false
    private var lastBreadcrumbStage: String = "INIT"
    private var activeTalkNpcId: String? = null
    private var lastViewportAspect: Double = 0.0
    private var frameTick: Int = 0

    private var lastFrameNanos: Long = 0L
    private var hudEmitAccumulator: Float = 0f
    private var fpsFrames: Int = 0
    private var fpsTimer: Float = 0f
    private var lastFps: Int = 0
    private var currentInteractable: InteractableZone? = null
    private var currentNearbyNpcId: String? = null
    private val liveFishingEngine = LiveFishingEngine()
    private var selectedToolId: String = ItemIds.TOOL_HAND
    private var currentTargetedSubCell: TargetedSubCell? = null
    private var currentCanCastFishingRod: Boolean = false
    private var lastEmittedFishingPhase: LiveFishingPhase = LiveFishingPhase.IDLE
    private var fishingHudAccumulator: Float = 0f
    private var fishingRippleAccumulator: Float = 0f
    private var bikeSteeringMode: String = BikeSteeringMode.JOYSTICK
    private var lastAppliedFovDegrees: Float = CameraController.BASE_FOV_DEGREES
    private var lastAutoNightBand: Boolean = false
    private var manualHeadlightOverride: Boolean = false
    private var currentIsNearBike: Boolean = false
    private var currentIsNearPondBoat: Boolean = false
    private var currentIsNearCanalBoat: Boolean = false
    private var heldPropOverrideKey: String? = null
    private var heldPropOverrideTimer: Float = 0f
    private val onFeedRipple: (Float, Float) -> Unit = { rx, rz ->
        particleRenderer?.spawnRipple(rx, rz, maxScale = 1.45f)
    }

    private val lookScratch = FloatArray(2)
    private val matScratch = FloatArray(16)
    private val fogScratch = View.FogOptions()
    private val fogColorScratch = FloatArray(3)
    private val clearScratch = Renderer.ClearOptions()

    private fun recordStage(stage: String) {
        lastBreadcrumbStage = stage
        if (!startupMarkedHealthy) {
            startupGuard?.recordBootStage(stage)
        }
    }

    private fun canApplyEnhancedQuality(): Boolean =
        !safeModeActive &&
            swapChain != null &&
            (startupMarkedHealthy || enhancedQualityPromoted || healthyFramesRendered >= BASELINE_FRAMES_BEFORE_ENHANCE)

    private fun markHealthyLocked() {
        if (startupMarkedHealthy) return
        startupMarkedHealthy = true
        startupGuard?.markStartupHealthy()
        onStartupHealthy()
    }

    fun attach(surfaceView: SurfaceView) {
        if (engine != null || destroyed.get()) return
        if (!hasOpenGlEs3(appContext)) {
            Log.e(TAG, "Device does not report OpenGL ES 3.0 support")
            startupGuard?.recordCaughtMessage("renderer:gles_check", "OpenGL ES 3.0 is required")
            val shouldReport = errorReported.compareAndSet(false, true)
            destroy()
            if (shouldReport) {
                onError("OpenGL ES 3.0 is required", true)
            }
            return
        }
        try {
            recordStage("ATTACH_START")
            onLoadProgress(0.05f, SceneLoadStage.PREPARING)
            ensureNativeInit()
            recordStage("ENGINE_CREATE")
            val eng = Engine.create()
            engine = eng
            val ren = eng.createRenderer()
            renderer = ren
            val scn = eng.createScene()
            scene = scn
            val vw = eng.createView()
            view = vw
            val cam = eng.createCamera(eng.entityManager.create())
            camera = cam

            cam.setExposure(16f, 1f / 125f, 100f)
            vw.camera = cam
            vw.scene = scn
            vw.isPostProcessingEnabled = true
            clearScratch.clear = true
            ren.clearOptions = clearScratch

            attachedSurfaceRef = WeakReference(surfaceView)
            displayHelper = DisplayHelper(appContext)

            // Always start in minimal safe LOW baseline before SwapChain and saved settings arrive.
            graphicsQuality = GraphicsQuality.LOW
            setupLighting(eng, scn)
            assetLoader = VillageAssetLoader(eng, appContext.assets)
            lodManager = SceneLodManager(eng, scn)
            GraphicsProfileApplier.apply(GraphicsQuality.LOW, eng, vw, sunEntity)
            applyAtmosphere(AtmosphereController.evaluate(timeOfDayMinutes, weather, currentSeason()), force = true)

            uiHelper.renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    if (destroyed.get() || engine !== eng) return
                    try {
                        swapChain?.let { eng.destroySwapChain(it) }
                        swapChain = eng.createSwapChain(surface)
                        surfaceView.display?.let { display ->
                            displayHelper?.attach(ren, display)
                        }
                        if (startupMarkedHealthy || enhancedQualityPromoted) {
                            applyEffectiveGraphicsQuality()
                        }
                    } catch (t: Throwable) {
                        failAndCleanup("onNativeWindowChanged", t)
                    }
                }

                override fun onDetachedFromSurface() {
                    if (engine !== eng) return
                    try {
                        displayHelper?.detach()
                        swapChain?.let {
                            eng.destroySwapChain(it)
                            eng.flushAndWait()
                        }
                        swapChain = null
                    } catch (t: Throwable) {
                        if (!destroyed.get()) {
                            failAndCleanup("onDetachedFromSurface", t)
                        }
                    }
                }

                override fun onResized(width: Int, height: Int) {
                    if (destroyed.get() || engine !== eng) return
                    if (width <= 0 || height <= 0) return
                    try {
                        vw.viewport = Viewport(0, 0, width, height)
                        lastViewportAspect = width.toDouble() / height.toDouble()
                        updateCameraProjection()
                    } catch (t: Throwable) {
                        failAndCleanup("onResized", t)
                    }
                }
            }
            uiHelper.attachTo(surfaceView)
            recordStage("PREFETCH_WAIT")
            startBackgroundPrefetch()
            if (isResumed && (prefetchComplete || isSceneLoaded)) {
                startLoop()
            }
        } catch (t: Throwable) {
            failAndCleanup("attach", t)
        }
    }

    private fun startBackgroundPrefetch() {
        ioScope.launch {
            try {
                val prefetched = VillageAssetLoader.prefetchOnIo(
                    assetManager = appContext.assets,
                    isCancelled = { destroyed.get() || !isActive },
                    onProgress = { fraction ->
                        val mapped = (0.05f + fraction * 0.20f).coerceIn(0.05f, 0.25f)
                        mainHandler.post {
                            if (!destroyed.get() && !prefetchComplete) {
                                onLoadProgress(mapped, SceneLoadStage.PREPARING)
                            }
                        }
                    },
                )
                mainHandler.post {
                    if (destroyed.get()) return@post
                    assetLoader?.installPrefetched(prefetched)
                    prefetchComplete = true
                    recordStage("PREFETCH_DONE")
                    onLoadProgress(0.25f, SceneLoadStage.PREPARING)
                    if (isResumed && !isSceneLoaded) {
                        startLoop()
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                mainHandler.post {
                    if (!destroyed.get()) {
                        failAndCleanup("asset prefetch", t)
                    }
                }
            }
        }
    }

    private fun failAndCleanup(stage: String, throwable: Throwable, unsupportedGles: Boolean = false) {
        Log.e(TAG, "Filament 3D engine failure during $stage", throwable)
        startupGuard?.recordCaughtError("renderer:$stage", throwable)
        startupGuard?.markCleanPause()
        val shouldReport = errorReported.compareAndSet(false, true)
        destroy()
        if (shouldReport) {
            val message = throwable.message?.takeIf { it.isNotBlank() }
                ?: throwable.javaClass.simpleName
            onError(message, unsupportedGles)
        }
    }

    fun onResume() {
        if (destroyed.get()) return
        isResumed = true
        lastFrameNanos = 0L
        if (!startupMarkedHealthy && engine != null) {
            startupGuard?.recordBootStage(lastBreadcrumbStage)
        }
        audioManager.onResume()
        if (engine != null && (prefetchComplete || isSceneLoaded)) {
            startLoop()
        }
    }

    fun onPause() {
        isResumed = false
        choreographer.removeFrameCallback(this)
        cancelLiveFishing()
        cancelCameraShowcaseImmediate()
        input.clearTransient()
        audioManager.stopBikeEngine()
        audioManager.pauseAll()
        if (!startupMarkedHealthy) {
            startupGuard?.markCleanPause()
        }
    }

    fun setMenuMode() {
        isGameplayActive = false
        isPaused = false
        isPhotoModeActive = false
        isPhotoFrozen = false
        cancelLiveFishing()
        boatController.reset()
        benchSeatController.reset()
        val wasRiding = motorbikeController.isRiding
        if (wasRiding) {
            motorbikeController.dismount(activeColliders, force = true)
            onBikeRideStateChanged(false)
        }
        if (motorbikeController.isDirty) {
            onBikePoseSaved(
                motorbikeController.x,
                motorbikeController.z,
                motorbikeController.yawDegrees,
                motorbikeController.odometerMeters,
                motorbikeController.fuelPercent,
            )
            motorbikeController.clearDirty()
        }
        motorbikeController.resetForMenu()
        audioManager.stopBikeEngine()
        dressingRenderer?.setPondBoatOverride(active = false)
        dressingRenderer?.setCanalBoatOverride(active = false)
        cameraController.setBoating(false)
        cameraController.setRidingBike(false)
        cameraController.setPhotoMode(false)
        cameraController.clearDialogueFocus()
        activeTalkNpcId = null
        currentInteractable = null
        currentNearbyNpcId = null
        currentTargetedSubCell = null
        currentCanCastFishingRod = false
        currentIsNearBike = false
        currentIsNearPondBoat = false
        currentIsNearCanalBoat = false
        input.clearTransient()
        cameraController.setMenuOrbit(true)
        farmPlotRenderer?.setHighlightedPlot(null)
        farmPlotRenderer?.setSubCellReticle(null, ReticleStatus.HIDDEN)
        heldToolRenderer?.hide()
        liveFishingRenderer?.hideAll()
        emitHudSnapshot()
    }

    fun setActiveTalkNpc(npcId: String?) {
        activeTalkNpcId = npcId
        if (npcId == null) {
            cameraController.clearDialogueFocus()
            return
        }
        val idx = npcController.npcs.indexOfFirst { it.id == npcId }
        if (idx >= 0) {
            val nx = npcController.posX[idx]
            val ny = npcController.posY[idx]
            val nz = npcController.posZ[idx]
            if (nx.isFinite() && nz.isFinite()) {
                characterController.faceToward(nx, nz)
                cameraController.setDialogueFocus(
                    playerX = characterController.posX,
                    playerY = characterController.posY,
                    playerZ = characterController.posZ,
                    npcX = nx,
                    npcY = ny,
                    npcZ = nz,
                )
            }
        }
    }

    fun updateCropPlots(plots: List<CropPlotEntity>) {
        pendingPlots = plots
        farmPlotRenderer?.syncPlots(plots)
    }

    fun updateBuildings(buildings: List<BuildingEntity>) {
        pendingBuildings = buildings
        activeColliders = VillageLayout.activeCollidersFor(buildings)
        buildingRenderer?.syncBuildings(buildings)
        val mainHouseLevel = buildings.firstOrNull { it.buildingId == BuildingIds.MAIN_HOUSE }?.upgradeLevel ?: 1
        dressingRenderer?.setMainHouseLevel(mainHouseLevel)
        if (!motorbikeController.isRiding) {
            motorbikeController.placeSafelyAt(
                motorbikeController.x,
                motorbikeController.z,
                motorbikeController.yawDegrees,
                activeColliders,
            )
        }
        if (characterController.resolveAgainstColliders(activeColliders) && isGameplayActive) {
            emitHudSnapshot()
        }
    }

    fun updateUnlockedZones(zoneIds: Set<String>) {
        val normalized = if (zoneIds.contains(com.example.domain.ZoneIds.CORE_VILLAGE)) {
            zoneIds
        } else {
            zoneIds + com.example.domain.ZoneIds.CORE_VILLAGE
        }
        val newlyUnlocked = normalized - unlockedZoneIds
        unlockedZoneIds = normalized
        expansionWorldRenderer?.syncUnlockedZones(normalized)
        if (isGameplayActive && newlyUnlocked.isNotEmpty()) {
            val gate = com.example.engine.world.ChunkStreamingEngine.zoneGates
                .firstOrNull { it.zoneId in newlyUnlocked }
            if (gate != null) {
                val y = VillageTerrainMath.getWalkableHeight4x(gate.x, gate.z) + 1.8f
                spawnFxBurst(FxBurstType.SPARKLE, gate.x, y, gate.z)
            }
        }
        if (isGameplayActive) {
            emitHudSnapshot()
        }
    }

    fun updateWorldManifestation(
        sprinklerTier: Int,
        solarTier: Int,
        placedFurnitureIds: Set<String>,
    ) {
        pendingSprinklerTier = sprinklerTier
        pendingSolarTier = solarTier
        pendingPlacedFurnitureIds = placedFurnitureIds
        manifestationRenderer?.sync(sprinklerTier, solarTier, placedFurnitureIds)
    }

    fun updateAnimals(animals: List<AnimalEntity>) {
        pendingAnimals = animals
        animalAndFishRenderer?.syncAnimals(animals)
        var chickens = 0
        var ducks = 0
        var cows = 0
        for (animal in animals) {
            when (animal.animalType) {
                AnimalType.CHICKEN -> chickens += 1
                AnimalType.DUCK -> ducks += 1
                AnimalType.COW -> cows += 1
                AnimalType.POND_FISH_BATCH -> Unit
            }
        }
        ambientAnimalScheduler.updateCounts(chickens, ducks, cows)
    }

    fun triggerFlockFeed(zoneId: String, x: Float, z: Float) {
        animalAndFishRenderer?.triggerFeedRush(zoneId, x, z)
    }

    fun triggerFishFeed(x: Float, z: Float) {
        animalAndFishRenderer?.triggerFishFeedSwarm(x, z)
        particleRenderer?.spawnRipple(x, z, maxScale = 1.55f)
    }

    fun showHeldProp(propKey: String, durationSec: Float = 1.6f) {
        heldPropOverrideKey = propKey
        heldPropOverrideTimer = durationSec.coerceIn(0.2f, 4.0f)
    }

    fun playInteractAnimation() {
        characterController.triggerInteractAnimation()
    }

    fun selectTool(toolId: String) {
        if (selectedToolId == toolId) return
        selectedToolId = toolId
        if (toolId != ItemIds.TOOL_FISHING_ROD && liveFishingEngine.isActive) {
            cancelLiveFishing()
        }
    }

    fun playActionAnimation(
        anim: CharacterActionAnim,
        durationSec: Float = 0.36f,
        targetX: Float? = null,
        targetZ: Float? = null,
    ) {
        if (targetX != null && targetZ != null && !boatController.isBoating) {
            characterController.faceToward(targetX, targetZ)
        }
        characterController.triggerActionAnimation(anim, durationSec)
    }

    fun updateSubCellReticle(target: TargetedSubCell?, status: ReticleStatus) {
        farmPlotRenderer?.setSubCellReticle(target, status)
    }

    fun startLiveFishing(): Boolean {
        if (!isGameplayActive || isPaused || isPhotoModeActive || motorbikeController.isRiding) return false
        val px = if (boatController.isBoating) boatController.x else characterController.posX
        val pz = if (boatController.isBoating) boatController.z else characterController.posZ
        val yaw = if (boatController.isBoating) boatController.yawDegrees else characterController.yawDegrees
        val started = liveFishingEngine.startAiming(px, pz, yaw, boatController.isBoating)
        if (!started) return false
        selectedToolId = ItemIds.TOOL_FISHING_ROD
        input.clearTransient()
        input.isRunToggled = false
        farmPlotRenderer?.setSubCellReticle(null, ReticleStatus.HIDDEN)
        lastEmittedFishingPhase = liveFishingEngine.phase
        fishingHudAccumulator = 0f
        onLiveFishingChanged(liveFishingEngine.toHudSnapshot())
        return true
    }

    fun setFishingButtonHeld(held: Boolean) {
        liveFishingEngine.setButtonHeld(held)
    }

    fun approveFishingCast() {
        val lr = liveFishingRenderer
        val tx = lr?.tipX ?: (if (boatController.isBoating) boatController.x else characterController.posX)
        val ty = lr?.tipY ?: ((if (boatController.isBoating) boatController.seatY else characterController.posY) + 2.2f)
        val tz = lr?.tipZ ?: (if (boatController.isBoating) boatController.z else characterController.posZ)
        liveFishingEngine.approveCast(tx, ty, tz)
        audioManager.triggerCue(AudioCue.SFX_UI_CLICK, volumeScale = 0.45f, pitchMultiplier = 0.72f)
        lastEmittedFishingPhase = liveFishingEngine.phase
        onLiveFishingChanged(liveFishingEngine.toHudSnapshot())
    }

    fun rejectFishingCast() {
        liveFishingEngine.rejectCast()
        lastEmittedFishingPhase = liveFishingEngine.phase
        onLiveFishingChanged(liveFishingEngine.toHudSnapshot())
    }

    fun cancelLiveFishing() {
        val wasActive = liveFishingEngine.isActive || lastEmittedFishingPhase != LiveFishingPhase.IDLE
        liveFishingEngine.reset()
        lastEmittedFishingPhase = LiveFishingPhase.IDLE
        if (wasActive) {
            onLiveFishingChanged(null)
        }
    }

    fun setPaused(paused: Boolean) {
        isPaused = paused
        if (paused) {
            cancelLiveFishing()
            input.clearTransient()
            audioManager.stopBikeEngine()
        }
    }

    fun applyLoadedSave(snapshot: LoadedSaveSnapshot, enterGameplay: Boolean) {
        currentDay = snapshot.world.currentDay.coerceAtLeast(1)
        timeOfDayMinutes = ((snapshot.world.timeOfDayMinutes % 1440f) + 1440f) % 1440f
        weather = snapshot.world.weather
        weatherDurationLeft = snapshot.world.weatherDurationLeftMinutes.coerceAtLeast(15f)
        totalElapsedGameMinutes = snapshot.world.totalElapsedGameMinutes
        selectedToolId = snapshot.player.selectedToolId.ifBlank { ItemIds.TOOL_HAND }
        bikeSteeringMode = BikeSteeringMode.normalize(snapshot.settings.bikeSteeringMode)

        isPhotoModeActive = false
        isPhotoFrozen = false
        cancelLiveFishing()
        boatController.reset()
        if (motorbikeController.isRiding) {
            onBikeRideStateChanged(false)
        }
        pendingBikeState = snapshot.bike
        motorbikeController.syncFromEntity(snapshot.bike, activeColliders)
        motorbikeRenderer?.setColor(motorbikeController.colorId)
        manualHeadlightOverride = false
        lastAutoNightBand = NightLightingPlanner.computeNightGlowFactor(timeOfDayMinutes, weather) >= 0.35f
        currentIsNearBike = false
        audioManager.stopBikeEngine()
        dressingRenderer?.setPondBoatOverride(active = false)
        cameraController.setBoating(false)
        cameraController.setRidingBike(false)
        cameraController.setPhotoMode(false)
        hasAppliedSave = true
        characterController.teleport(
            snapshot.player.posX,
            snapshot.player.posY,
            snapshot.player.posZ,
            snapshot.player.yawDegrees,
        )
        characterController.resolveAgainstColliders(activeColliders)
        cameraController.setDistance(snapshot.settings.thirdPersonDistance)
        cameraController.snapToPlayer(
            characterController.posX,
            characterController.posY,
            characterController.posZ,
            characterController.yawDegrees,
            snapshot.settings.cameraMode,
        )
        applyGraphicsQuality(snapshot.settings.graphicsQuality)
        input.sensitivity = snapshot.settings.controlSensitivity
        worldDirty = false
        activeTalkNpcId = null
        npcController.resetToHome()
        val lod = VillageLodPolicy.profileFor(graphicsQuality)
        npcRenderer?.syncFromController(
            controller = npcController,
            cameraX = characterController.posX,
            cameraZ = characterController.posZ,
            frameTick = frameTick,
            lodProfile = lod,
            forceAll = true,
        )
        lodManager?.update(0f, characterController.posX, characterController.posZ, graphicsQuality, force = true)
        dressingRenderer?.step(
            0f,
            timeOfDayMinutes,
            weather,
            isPaused = false,
            forceLighting = true,
            focusX = characterController.posX,
            focusZ = characterController.posZ,
        )

        if (enterGameplay) {
            isGameplayActive = true
            isPaused = false
            cameraController.setMenuOrbit(false)
        }
        currentRoadWetness = if (weather == WeatherType.RAINY) 1f else 0f
        lastAppliedWetness = -1f
        applyAtmosphere(AtmosphereController.evaluate(timeOfDayMinutes, weather, currentSeason()), force = true)
        emitHudSnapshot()
    }

    fun applyGraphicsQuality(quality: GraphicsQuality) {
        requestedQuality = quality
        hasReceivedQualitySetting = true
        val target = if (safeModeActive) GraphicsQuality.LOW else quality
        if (startupMarkedHealthy && !enhancedQualityPromoted && target != GraphicsQuality.LOW && engine != null && !destroyed.get()) {
            // Re-arm sentinel if saved MEDIUM/HIGH arrived after MAX_WAIT_FOR_SETTINGS_FRAMES.
            startupMarkedHealthy = false
            enhancedQualityPromoted = true
            enhancedFramesRendered = 0
            recordStage("APPLY_QUALITY_${target.name}")
        }
        if (startupMarkedHealthy || enhancedQualityPromoted || target == GraphicsQuality.LOW) {
            runCatching { applyEffectiveGraphicsQuality() }
                .onFailure { t ->
                    Log.e(TAG, "Failed to apply graphics quality $target", t)
                    startupGuard?.recordCaughtError("renderer:apply_quality_${target.name}", t)
                }
        }
    }

    fun setSafeMode(enabled: Boolean) {
        if (safeModeActive == enabled) return
        val wasSafe = safeModeActive
        safeModeActive = enabled
        if (wasSafe && !enabled && engine != null && !destroyed.get()) {
            // Re-arm the startup sentinel while promoting back out of Safe Mode.
            startupMarkedHealthy = false
            enhancedQualityPromoted = true
            enhancedFramesRendered = 0
            recordStage("EXIT_SAFE_MODE_${requestedQuality.name}")
        }
        runCatching { applyEffectiveGraphicsQuality() }
            .onFailure { t ->
                Log.e(TAG, "Failed to apply graphics quality after setSafeMode($enabled)", t)
                startupGuard?.recordCaughtError("renderer:set_safe_mode_$enabled", t)
            }
        if (wasSafe && !enabled && isSceneLoaded) {
            reloadCustomCharactersForNormalMode()
        }
    }

    private fun applyEffectiveGraphicsQuality() {
        val target = when {
            safeModeActive -> GraphicsQuality.LOW
            requestedQuality == GraphicsQuality.LOW -> GraphicsQuality.LOW
            canApplyEnhancedQuality() -> requestedQuality
            else -> GraphicsQuality.LOW
        }
        graphicsQuality = target
        val lod = VillageLodPolicy.profileFor(target)
        trafficController.setMaxActiveVehicles(if (safeModeActive) 0 else lod.maxTrafficVehicles)
        val eng = engine ?: return
        val scn = scene ?: return
        val vw = view ?: return
        val wantShadows = target != GraphicsQuality.LOW
        val wantHighShadows = target == GraphicsQuality.HIGH
        if (wantShadows && (wantHighShadows != sunHighShadows || !sunCastsShadows)) {
            buildSunLight(eng, scn, target)
        }
        if (sunEntity != 0) {
            GraphicsProfileApplier.apply(target, eng, vw, sunEntity)
        }
        syncColorGrading(eng, vw, target)
        updateCameraProjection()
        dressingRenderer?.applyLodProfile(lod)
        dressingRenderer?.step(
            0f,
            timeOfDayMinutes,
            weather,
            isPaused || isPhotoFrozen,
            forceLighting = true,
            focusX = characterController.posX,
            focusZ = characterController.posZ,
        )
        particleRenderer?.applyLodProfile(lod)
        trafficRenderer?.sync(
            trafficController,
            NightLightingPlanner.computeNightGlowFactor(timeOfDayMinutes, weather),
        )
        lodManager?.update(0f, characterController.posX, characterController.posZ, target, force = true)
        applyAtmosphere(AtmosphereController.evaluate(timeOfDayMinutes, weather, currentSeason()), force = true)
    }

    private fun syncColorGrading(eng: Engine, vw: View, quality: GraphicsQuality) {
        if (quality == GraphicsQuality.LOW || !canApplyEnhancedQuality()) {
            if (colorGrading != null || colorGradingQuality != GraphicsQuality.LOW) {
                runCatching { vw.colorGrading = null }
                colorGrading?.let { runCatching { eng.destroyColorGrading(it) } }
                colorGrading = null
                colorGradingQuality = GraphicsQuality.LOW
            }
            return
        }
        if (colorGradingQuality != quality) {
            val nextCg = RealisticLightingController.buildColorGrading(eng, quality)
            runCatching { vw.colorGrading = nextCg }
            colorGrading?.let { if (it !== nextCg) runCatching { eng.destroyColorGrading(it) } }
            colorGrading = nextCg
            colorGradingQuality = quality
        }
    }

    private fun updateCameraProjection() {
        val cam = camera ?: return
        if (lastViewportAspect <= 0.0) return
        val farClip = VillageLodPolicy.profileFor(graphicsQuality).cameraFarClip.toDouble()
        val fov = cameraController.currentFovDegrees.coerceIn(50f, 76f)
        lastAppliedFovDegrees = fov
        cam.setProjection(fov.toDouble(), lastViewportAspect, 0.15, farClip, Camera.Fov.VERTICAL)
    }

    fun setCameraMode(mode: CameraMode, animate: Boolean = true) {
        cameraController.setCameraMode(mode, animate)
        emitHudSnapshot()
    }

    fun setThirdPersonDistance(distance: Float) {
        cameraController.setDistance(distance)
    }

    private val cameraShowcaseDirector = com.example.domain.CameraShowcaseDirector()
    private var lastShowcasePose: com.example.domain.ShowcasePose? = null
    private var lastEmittedShowcasePhase: com.example.domain.CameraShowcasePhase = com.example.domain.CameraShowcasePhase.IDLE
    private var lastEmittedShowcaseId: String? = null

    fun startCameraShowcase(request: com.example.domain.CameraShowcaseRequest) {
        val origin = lastShowcasePose ?: com.example.domain.ShowcasePose(
            eyeX = characterController.posX,
            eyeY = characterController.posY + 4.5f,
            eyeZ = characterController.posZ + 8.5f,
            targetX = characterController.posX,
            targetY = characterController.posY + 1.2f,
            targetZ = characterController.posZ,
        )
        cameraShowcaseDirector.start(request, origin)
        input.clearTransient()
        emitShowcaseIfChanged(
            com.example.domain.CameraShowcaseSnapshot(
                phase = cameraShowcaseDirector.phase,
                request = request,
                pose = origin,
                isInputLocked = true,
                progress01 = 0f,
            )
        )
    }

    fun skipCameraShowcase() {
        cameraShowcaseDirector.skip()
    }

    private fun cancelCameraShowcaseImmediate() {
        if (cameraShowcaseDirector.isActive) {
            cameraShowcaseDirector.cancelImmediate()
            emitShowcaseIfChanged(null)
        }
    }

    private fun emitShowcaseIfChanged(snap: com.example.domain.CameraShowcaseSnapshot?) {
        val newPhase = snap?.phase ?: com.example.domain.CameraShowcasePhase.IDLE
        val newId = snap?.request?.showcaseId
        if (newPhase == lastEmittedShowcasePhase && newId == lastEmittedShowcaseId) return
        lastEmittedShowcasePhase = newPhase
        lastEmittedShowcaseId = newId
        mainHandler.post { onShowcaseStateChanged(if (newPhase == com.example.domain.CameraShowcasePhase.IDLE) null else snap) }
    }

    fun cycleWeather(): WeatherType {
        weather = when (weather) {
            WeatherType.SUNNY -> WeatherType.CLOUDY
            WeatherType.CLOUDY -> WeatherType.RAINY
            WeatherType.RAINY -> WeatherType.SUNNY
        }
        weatherDurationLeft = 210f
        worldDirty = true
        applyAtmosphere(AtmosphereController.evaluate(timeOfDayMinutes, weather, currentSeason()), force = true)
        dressingRenderer?.step(
            0f,
            timeOfDayMinutes,
            weather,
            isPaused || isPhotoFrozen,
            forceLighting = true,
            focusX = characterController.posX,
            focusZ = characterController.posZ,
        )
        emitHudSnapshot()
        return weather
    }

    fun restUntilMorning() {
        currentDay += 1
        val deltaMinutes = (1440f - timeOfDayMinutes) + 390f // Next day 06:30 AM
        totalElapsedGameMinutes += deltaMinutes.toDouble()
        timeOfDayMinutes = 390f
        weather = pickNextWeather()
        weatherDurationLeft = 240f
        worldDirty = true
        currentRoadWetness = if (weather == WeatherType.RAINY) 1f else 0f
        lastAppliedWetness = -1f
        applyAtmosphere(AtmosphereController.evaluate(timeOfDayMinutes, weather, currentSeason()), force = true)
        dressingRenderer?.step(
            0f,
            timeOfDayMinutes,
            weather,
            isPaused || isPhotoFrozen,
            forceLighting = true,
            focusX = characterController.posX,
            focusZ = characterController.posZ,
        )
        emitHudSnapshot()
    }

    fun updateWorkers(entries: List<WorkerSyncEntry>, targets: List<WorkerTaskTarget>) {
        workerController.syncRoster(entries)
        workerController.updateAvailableTargets(targets)
        pendingWorkerSync = entries to targets
        val eng = engine
        val scn = scene
        if (eng != null && scn != null) {
            workerRenderer?.syncFromController(
                controller = workerController,
                cameraX = lastCameraEyeX,
                cameraZ = lastCameraEyeZ,
                frameTick = frameTick,
                lodProfile = VillageLodPolicy.profileFor(graphicsQuality),
                forceAll = true,
                dtSec = 0f,
            )
        }
        onWorkerStatusesUpdated(workerController.snapshotStatuses())
        emitHudSnapshot()
    }

    fun locateWorker(workerId: String) {
        val pos = workerController.workerPosition(workerId) ?: return
        val dx = pos.first - characterController.posX
        val dz = pos.second - characterController.posZ
        val yawDeg = ((kotlin.math.atan2(dx.toDouble(), dz.toDouble()) * 180.0 / kotlin.math.PI).toFloat() + 360f) % 360f
        cameraController.yawDegrees = yawDeg
        spawnFxBurst(FxBurstType.SPARKLE, pos.first, VillageTerrainMath.getWalkableHeight(pos.first, pos.second) + 1.1f, pos.second)
    }

    fun setBoating(boating: Boolean, canal: Boolean = false) {
        if (boating && boatController.isBoating) return
        if (!boating && !boatController.isBoating) return
        if (boating && motorbikeController.isRiding) return
        if (boating && benchSeatController.isSitting) {
            standFromBench(emitHud = false)
        }
        if (boating) {
            if (canal) boatController.boardAtCanal() else boatController.boardAtGhat()
            input.clearTransient()
            input.isRunToggled = false
            currentInteractable = null
            currentNearbyNpcId = null
            farmPlotRenderer?.setHighlightedPlot(null)
            cameraController.setBoating(true)
            val boatYawRad = Math.toRadians(boatController.yawDegrees.toDouble()).toFloat()
            val waterY = boatController.waterY
            if (boatController.isBoatingCanal) {
                dressingRenderer?.setCanalBoatOverride(
                    active = true,
                    x = boatController.x,
                    y = waterY + boatController.bobYOffset,
                    z = boatController.z,
                    yawRad = boatYawRad,
                    pitchRad = boatController.pitchRad,
                    rollRad = boatController.rollRad,
                )
            } else {
                dressingRenderer?.setPondBoatOverride(
                    active = true,
                    x = boatController.x,
                    y = waterY + boatController.bobYOffset,
                    z = boatController.z,
                    yawRad = boatYawRad,
                    pitchRad = boatController.pitchRad,
                    rollRad = boatController.rollRad,
                )
            }
            particleRenderer?.spawnRipple(
                boatController.x,
                boatController.z,
                waterY,
                maxScale = 1.9f,
            )
            audioManager.triggerCue(AudioCue.SFX_WATER_SPLASH, volumeScale = 0.65f, allowPitchJitter = true)
        } else {
            cancelLiveFishing()
            val shore = boatController.disembark()
            dressingRenderer?.setPondBoatOverride(active = false)
            dressingRenderer?.setCanalBoatOverride(active = false)
            cameraController.setBoating(false)
            characterController.teleport(shore.x, shore.y, shore.z, shore.yawDegrees)
            characterController.resolveAgainstColliders(activeColliders)
            input.clearTransient()
        }
        worldDirty = true
        emitHudSnapshot()
    }

    fun sitOnBench(benchId: String) {
        if (!isGameplayActive || boatController.isBoating || motorbikeController.isRiding || liveFishingEngine.isActive) return
        if (!benchSeatController.sitOnBench(benchId)) return
        input.clearTransient()
        input.isRunToggled = false
        currentInteractable = null
        currentNearbyNpcId = null
        farmPlotRenderer?.setHighlightedPlot(null)
        characterController.teleport(
            benchSeatController.seatX,
            benchSeatController.seatY,
            benchSeatController.seatZ,
            benchSeatController.seatYawDegrees,
        )
        worldDirty = true
        emitHudSnapshot()
    }

    fun standFromBench(emitHud: Boolean = true) {
        if (!benchSeatController.isSitting) return
        val exit = benchSeatController.standUp(activeColliders)
        characterController.teleport(exit.x, exit.y, exit.z, exit.yawDegrees)
        characterController.resolveAgainstColliders(activeColliders)
        worldDirty = true
        if (emitHud) emitHudSnapshot()
    }

    fun syncBikeState(bike: VehicleStateEntity) {
        pendingBikeState = bike
        if (!motorbikeController.isRiding) {
            motorbikeController.syncFromEntity(bike, activeColliders)
            motorbikeRenderer?.setColor(motorbikeController.colorId)
            emitHudSnapshot()
        }
    }

    fun syncPetType(petType: String) {
        petController.setPetType(petType)
        petRenderer?.sync(petController)
    }

    fun triggerPetExcited() {
        petController.triggerExcited(3.0f)
    }

    fun setBikeSteeringMode(mode: String) {
        bikeSteeringMode = BikeSteeringMode.normalize(mode)
        input.setBikeSteerButtons(0f)
    }

    fun mountBike() {
        if (!isGameplayActive || isPaused || isPhotoModeActive || boatController.isBoating || motorbikeController.isRiding) {
            return
        }
        if (!motorbikeController.canMountFrom(characterController.posX, characterController.posZ)) {
            return
        }
        cancelLiveFishing()
        input.clearTransient()
        input.isRunToggled = false
        currentInteractable = null
        currentNearbyNpcId = null
        currentTargetedSubCell = null
        currentIsNearBike = false
        farmPlotRenderer?.setHighlightedPlot(null)
        farmPlotRenderer?.setSubCellReticle(null, ReticleStatus.HIDDEN)
        if (!motorbikeController.mount()) return
        cameraController.setRidingBike(true, motorbikeController.yawDegrees)
        val isDark = NightLightingPlanner.computeNightGlowFactor(timeOfDayMinutes, weather) >= 0.35f
        lastAutoNightBand = isDark
        if (isDark && !manualHeadlightOverride && !motorbikeController.headlightOn) {
            motorbikeController.setHeadlight(true)
            onBikeHeadlightChanged(true)
        }
        audioManager.triggerCue(AudioCue.SFX_BIKE_START, volumeScale = 0.85f, allowPitchJitter = false)
        onBikeRideStateChanged(true)
        emitHudSnapshot()
    }

    fun dismountBike(force: Boolean = false) {
        if (!motorbikeController.isRiding) return
        val spot = motorbikeController.dismount(activeColliders, force)
        if (spot == null) {
            onBikeDismountRejected()
            return
        }
        audioManager.stopBikeEngine()
        cameraController.setRidingBike(false)
        characterController.teleport(spot.x, spot.y, spot.z, spot.yawDegrees)
        characterController.resolveAgainstColliders(activeColliders)
        input.clearTransient()
        onBikePoseSaved(
            motorbikeController.x,
            motorbikeController.z,
            motorbikeController.yawDegrees,
            motorbikeController.odometerMeters,
            motorbikeController.fuelPercent,
        )
        motorbikeController.clearDirty()
        worldDirty = true
        onBikeRideStateChanged(false)
        emitHudSnapshot()
    }

    fun honkBikeHorn() {
        if (!isGameplayActive || isPaused || !motorbikeController.isRiding) return
        audioManager.triggerBikeHorn()
        npcController.notifyHorn(motorbikeController.x, motorbikeController.z)
    }

    fun toggleBikeHeadlight() {
        if (!isGameplayActive || isPaused || !motorbikeController.isRiding) return
        val next = !motorbikeController.headlightOn
        manualHeadlightOverride = true
        motorbikeController.setHeadlight(next)
        onBikeHeadlightChanged(next)
        emitHudSnapshot()
    }

    fun setBikeColor(colorId: String) {
        motorbikeController.setColor(colorId)
        pendingBikeState = pendingBikeState?.copy(colorId = motorbikeController.colorId)
        motorbikeRenderer?.setColor(motorbikeController.colorId)
    }

    fun setBikeFuel(fuelPercent: Float) {
        motorbikeController.setFuel(fuelPercent)
        pendingBikeState = pendingBikeState?.copy(fuelPercent = motorbikeController.fuelPercent)
        particleRenderer?.spawnBurst(
            FxBurstType.SPARKLE,
            motorbikeController.x,
            motorbikeController.y + 0.65f,
            motorbikeController.z,
        )
        emitHudSnapshot()
    }

    fun recallBikeNearPlayer() {
        if (!isGameplayActive || isPaused || isPhotoModeActive) return
        val result = motorbikeController.recallNearPlayer(
            playerX = characterController.posX,
            playerZ = characterController.posZ,
            playerYawDeg = characterController.yawDegrees,
            colliders = activeColliders,
            isBoating = boatController.isBoating,
        )
        when (result) {
            is RecallBikeResult.Delivered,
            is RecallBikeResult.RescuedToCourtyard -> {
                val bx = motorbikeController.x
                val by = motorbikeController.y
                val bz = motorbikeController.z
                val yaw = motorbikeController.yawDegrees
                pendingBikeState = pendingBikeState?.copy(posX = bx, posZ = bz, yawDegrees = yaw)
                onBikePoseSaved(bx, bz, yaw, motorbikeController.odometerMeters, motorbikeController.fuelPercent)
                motorbikeController.clearDirty()
                worldDirty = true
                currentIsNearBike = motorbikeController.canMountFrom(characterController.posX, characterController.posZ)
                particleRenderer?.spawnBurst(FxBurstType.SPARKLE, bx, by + 0.55f, bz)
                audioManager.triggerCue(AudioCue.SFX_BIKE_START, volumeScale = 0.68f, allowPitchJitter = false)
                emitHudSnapshot()
                val outcome = if (result is RecallBikeResult.Delivered) {
                    BikeRecallOutcome.DELIVERED_NEARBY
                } else {
                    BikeRecallOutcome.RESCUED_TO_COURTYARD
                }
                onBikeRecallResult(outcome, bx, bz)
            }
            RecallBikeResult.AlreadyNearby ->
                onBikeRecallResult(BikeRecallOutcome.ALREADY_NEARBY, motorbikeController.x, motorbikeController.z)
            RecallBikeResult.OnBoat ->
                onBikeRecallResult(BikeRecallOutcome.ON_BOAT, motorbikeController.x, motorbikeController.z)
            RecallBikeResult.AlreadyRiding ->
                onBikeRecallResult(BikeRecallOutcome.ALREADY_RIDING, motorbikeController.x, motorbikeController.z)
        }
    }

    fun setPhotoMode(active: Boolean, frozen: Boolean) {
        isPhotoModeActive = active
        isPhotoFrozen = active && frozen
        if (active) cancelLiveFishing()
        input.clearTransient()
        if (active) {
            val fx = when {
                boatController.isBoating -> boatController.x
                motorbikeController.isRiding -> motorbikeController.x
                else -> characterController.posX
            }
            val fy = when {
                boatController.isBoating -> boatController.seatY + 1.48f
                motorbikeController.isRiding -> motorbikeController.seatY + 1.24f
                else -> characterController.posY + 1.48f
            }
            val fz = when {
                boatController.isBoating -> boatController.z
                motorbikeController.isRiding -> motorbikeController.z
                else -> characterController.posZ
            }
            cameraController.setPhotoMode(true, fx, fy, fz)
        } else {
            cameraController.setPhotoMode(false)
        }
    }

    fun adjustPhotoZoom(deltaMeters: Float) {
        cameraController.adjustPhotoZoom(deltaMeters)
    }

    fun spawnFxBurst(type: FxBurstType, x: Float? = null, y: Float? = null, z: Float? = null) {
        val bx = x ?: when {
            type == FxBurstType.SMOKE -> VillageParticleRenderer.KITCHEN_SMOKE_X
            boatController.isBoating -> boatController.x
            else -> characterController.posX
        }
        val by = y ?: when {
            type == FxBurstType.SMOKE -> VillageParticleRenderer.KITCHEN_SMOKE_Y
            boatController.isBoating -> boatController.seatY + 0.45f
            else -> characterController.posY + 1.05f
        }
        val bz = z ?: when {
            type == FxBurstType.SMOKE -> VillageParticleRenderer.KITCHEN_SMOKE_Z
            boatController.isBoating -> boatController.z
            else -> characterController.posZ
        }
        particleRenderer?.spawnBurst(type, bx, by, bz)
    }

    fun capturePhoto(
        filter: PhotoFilter,
        showWatermark: Boolean,
        watermarkText: String,
        onComplete: (Bitmap?) -> Unit,
    ) {
        val surfaceView = attachedSurfaceRef?.get()
        if (destroyed.get() || surfaceView == null) {
            onComplete(null)
            return
        }
        PhotoCaptureHelper.captureSurface(surfaceView, filter, showWatermark, watermarkText, onComplete)
    }

    fun hasDirtyState(): Boolean = characterController.isDirty || worldDirty || motorbikeController.isDirty

    fun captureSavePayload(): SaveStatePayload {
        if (motorbikeController.isDirty) {
            onBikePoseSaved(
                motorbikeController.x,
                motorbikeController.z,
                motorbikeController.yawDegrees,
                motorbikeController.odometerMeters,
                motorbikeController.fuelPercent,
            )
        }
        // Always persist a verified shore, bench exit, or dismount point so reloads stay safe
        val safePoint = when {
            boatController.activeBoat == ActiveBoat.CANAL -> BoatRideController.safeCanalShorePoint(boatController.x)
            boatController.isBoating -> BoatRideController.safeShorePoint()
            benchSeatController.isSitting -> benchSeatController.peekExitPoint(activeColliders).let {
                com.example.engine.character.ShorePoint(it.x, it.y, it.z, it.yawDegrees)
            }
            motorbikeController.isRiding -> motorbikeController.findSafeDismountPoint(activeColliders)
            else -> null
        }
        return SaveStatePayload(
            posX = safePoint?.x ?: characterController.posX,
            posY = safePoint?.y ?: characterController.posY,
            posZ = safePoint?.z ?: characterController.posZ,
            yawDegrees = safePoint?.yawDegrees ?: characterController.yawDegrees,
            currentDay = currentDay,
            timeOfDayMinutes = timeOfDayMinutes,
            weather = weather,
            weatherDurationLeftMinutes = weatherDurationLeft,
            totalElapsedGameMinutes = totalElapsedGameMinutes,
        )
    }

    fun markSaved() {
        characterController.clearDirty()
        motorbikeController.clearDirty()
        worldDirty = false
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!isResumed || destroyed.get()) return
        choreographer.postFrameCallback(this)

        if (!isSceneLoaded) {
            if (!prefetchComplete) return
            try {
                stepNextLoadStage(frameTimeNanos)
            } catch (t: Throwable) {
                failAndCleanup("scene stage #$nextLoadStageIndex", t)
            }
            return
        }

        val dt = if (lastFrameNanos == 0L) {
            1f / 60f
        } else {
            ((frameTimeNanos - lastFrameNanos) * 1e-9).toFloat().coerceIn(0.001f, 0.05f)
        }
        lastFrameNanos = frameTimeNanos

        try {
            stepSimulation(dt)
            renderFrame(frameTimeNanos)
        } catch (t: Throwable) {
            failAndCleanup("doFrame", t)
        }
    }

    private fun stepSimulation(dt: Float) {
        val eng = engine ?: return
        val scn = scene ?: return
        val cam = camera ?: return

        val frozen = isPaused || isPhotoFrozen
        if (!frozen) {
            visualTimeSec += dt
            if (heldPropOverrideTimer > 0f) {
                heldPropOverrideTimer = (heldPropOverrideTimer - dt).coerceAtLeast(0f)
                if (heldPropOverrideTimer <= 0f) {
                    heldPropOverrideKey = null
                }
            }
        }
        val canSimulate = isGameplayActive && !isPaused && !isPhotoModeActive
        if (canSimulate) {
            val deltaGameMinutes = dt * VillageConstants.GAME_MINUTES_PER_REAL_SECOND
            timeOfDayMinutes += deltaGameMinutes
            totalElapsedGameMinutes += deltaGameMinutes.toDouble()
            if (timeOfDayMinutes >= 1440f) {
                timeOfDayMinutes -= 1440f
                currentDay += 1
            }
            weatherDurationLeft -= deltaGameMinutes
            if (weatherDurationLeft <= 0f) {
                weather = pickNextWeather()
                weatherDurationLeft = Random.nextInt(180, 360).toFloat()
            }
            worldDirty = true

            input.consumeLookDelta(lookScratch)
            val pinchDelta = input.consumePinchZoomDelta()
            if (lookScratch[0] != 0f || lookScratch[1] != 0f) {
                cameraController.applyLookDelta(lookScratch[0], lookScratch[1], input.cameraSmoothing)
            }
            if (pinchDelta != 0f) {
                cameraController.applyPinchZoom(pinchDelta)
            }
        } else if (isPhotoModeActive || cameraController.isMenuOrbit) {
            input.consumeLookDelta(lookScratch)
            val pinchDelta = input.consumePinchZoomDelta()
            if (lookScratch[0] != 0f || lookScratch[1] != 0f) {
                cameraController.applyLookDelta(lookScratch[0], lookScratch[1], input.cameraSmoothing)
            }
            if (pinchDelta != 0f) {
                cameraController.applyPinchZoom(pinchDelta)
            }
        } else {
            input.consumeLookDelta(lookScratch)
            input.consumePinchZoomDelta()
        }

        val season = currentSeason()
        val windMultiplier = SeasonCalendar.windMultiplier(season, weather)

        val nightGlow = NightLightingPlanner.computeNightGlowFactor(timeOfDayMinutes, weather)
        val isDarkBand = nightGlow >= 0.35f
        if (isDarkBand != lastAutoNightBand) {
            lastAutoNightBand = isDarkBand
            manualHeadlightOverride = false
            if (motorbikeController.isRiding && motorbikeController.headlightOn != isDarkBand) {
                motorbikeController.setHeadlight(isDarkBand)
                onBikeHeadlightChanged(isDarkBand)
            }
        }

        val focusX: Float
        val focusY: Float
        val focusZ: Float
        var actorYawDegrees: Float
        var animState: CharacterAnimState
        val fishingActive = liveFishingEngine.isActive
        when {
            boatController.isBoating -> {
                input.consumeJump()
                val waterY = boatController.waterY
                if (canSimulate) {
                    val camYawRad = Math.toRadians(cameraController.yawDegrees.toDouble()).toFloat()
                    boatController.step(
                        dtSec = dt,
                        timeSec = visualTimeSec,
                        moveX = if (fishingActive) 0f else input.moveX,
                        moveY = if (fishingActive) 0f else input.moveY,
                        cameraYawRadians = camYawRad,
                        windMultiplier = windMultiplier,
                        onWakeRipple = { rx, rz ->
                            particleRenderer?.spawnRipple(rx, rz, waterY, maxScale = 1.45f)
                        },
                        onPaddleSplash = {
                            audioManager.triggerCue(AudioCue.SFX_PADDLE_STROKE, volumeScale = 0.55f, allowPitchJitter = true)
                        },
                    )
                    worldDirty = true
                }
                val boatYawRad = Math.toRadians(boatController.yawDegrees.toDouble()).toFloat()
                if (boatController.isBoatingCanal) {
                    dressingRenderer?.setCanalBoatOverride(
                        active = true,
                        x = boatController.x,
                        y = waterY + boatController.bobYOffset,
                        z = boatController.z,
                        yawRad = boatYawRad,
                        pitchRad = boatController.pitchRad,
                        rollRad = boatController.rollRad,
                    )
                } else {
                    dressingRenderer?.setPondBoatOverride(
                        active = true,
                        x = boatController.x,
                        y = waterY + boatController.bobYOffset,
                        z = boatController.z,
                        yawRad = boatYawRad,
                        pitchRad = boatController.pitchRad,
                        rollRad = boatController.rollRad,
                    )
                }
                focusX = boatController.x
                focusY = boatController.seatY
                focusZ = boatController.z
                actorYawDegrees = boatController.yawDegrees
                animState = CharacterAnimState(0f, 0f, true, 0f, visualTimeSec, isSittingInBoat = true)
            }
            benchSeatController.isSitting -> {
                val movedStick = canSimulate &&
                    kotlin.math.hypot(input.moveX, input.moveY) > 0.25f
                val jumped = canSimulate && input.consumeJump()
                if (movedStick || jumped) {
                    standFromBench(emitHud = true)
                    animState = characterController.update(
                        dt = if (frozen) 0f else dt,
                        input = input,
                        cameraYawDegrees = cameraController.yawDegrees,
                        cameraMode = cameraController.mode,
                        canMove = canSimulate && !fishingActive,
                        colliders = activeColliders,
                        unlockedZoneIds = unlockedZoneIds,
                        onFootstep = {},
                    )
                    focusX = characterController.posX
                    focusY = characterController.posY
                    focusZ = characterController.posZ
                    actorYawDegrees = characterController.yawDegrees
                } else {
                    focusX = benchSeatController.seatX
                    focusY = benchSeatController.seatY
                    focusZ = benchSeatController.seatZ
                    actorYawDegrees = benchSeatController.seatYawDegrees
                    animState = CharacterAnimState(0f, 0f, true, 0f, visualTimeSec, isSittingInBoat = true)
                }
            }
            motorbikeController.isRiding -> {
                input.consumeJump()
                if (canSimulate) {
                    val steerInput = if (bikeSteeringMode == BikeSteeringMode.BUTTONS) {
                        input.bikeSteerButtons
                    } else {
                        input.moveX
                    }
                    motorbikeController.step(
                        dtSec = dt,
                        throttle = input.bikeThrottle,
                        brake = input.bikeBrake,
                        steerInput = steerInput,
                        colliders = activeColliders,
                        isRaining = weather == WeatherType.RAINY,
                        onDustBurst = { dx, dy, dz, isSplash ->
                            particleRenderer?.spawnBurst(
                                if (isSplash) FxBurstType.SPLASH else FxBurstType.DIRT,
                                dx,
                                dy,
                                dz,
                            )
                        },
                        onOdometerCheckpoint = {
                            onBikePoseSaved(
                                motorbikeController.x,
                                motorbikeController.z,
                                motorbikeController.yawDegrees,
                                motorbikeController.odometerMeters,
                                motorbikeController.fuelPercent,
                            )
                        },
                        unlockedZoneIds = unlockedZoneIds,
                    )
                    worldDirty = true
                }
                cameraController.updateBikeTelemetry(motorbikeController.speedRatio, motorbikeController.yawDegrees)
                focusX = motorbikeController.seatX
                focusY = motorbikeController.seatY
                focusZ = motorbikeController.seatZ
                actorYawDegrees = motorbikeController.yawDegrees
                animState = CharacterAnimState(
                    stridePhase = 0f,
                    speedRatio = 0f,
                    isGrounded = true,
                    interactProgress = 0f,
                    idleTime = visualTimeSec,
                    isRidingBike = true,
                    bikeSteerRatio = motorbikeController.steerRatio,
                    bikeLeanRad = motorbikeController.leanAngleRad,
                )
            }
            else -> {
                if (!frozen) {
                    motorbikeController.step(dt, 0f, 0f, 0f, activeColliders, weather == WeatherType.RAINY, unlockedZoneIds = unlockedZoneIds)
                }
                animState = characterController.update(
                    dt = if (frozen) 0f else dt,
                    input = input,
                    cameraYawDegrees = cameraController.yawDegrees,
                    cameraMode = cameraController.mode,
                    canMove = canSimulate && !fishingActive,
                    colliders = activeColliders,
                    unlockedZoneIds = unlockedZoneIds,
                    onFootstep = {
                        val cue = when (VillageTerrainMath.surfaceAt(characterController.posX, characterController.posZ)) {
                            GroundSurface.WOOD -> AudioCue.SFX_FOOTSTEP_WOOD
                            GroundSurface.BRICK -> AudioCue.SFX_FOOTSTEP_BRICK
                            GroundSurface.MUD -> AudioCue.SFX_FOOTSTEP_MUD
                            GroundSurface.GRASS -> AudioCue.SFX_FOOTSTEP_GRASS
                        }
                        audioManager.triggerCue(cue)
                    },
                )
                focusX = characterController.posX
                focusY = characterController.posY
                focusZ = characterController.posZ
                actorYawDegrees = characterController.yawDegrees
            }
        }

        if (canSimulate && liveFishingEngine.isActive) {
            stepLiveFishing(dt, focusX, focusZ)
        }
        if (liveFishingEngine.isActive) {
            val aimDeg = Math.toDegrees(liveFishingEngine.aimYawRad.toDouble()).toFloat()
            actorYawDegrees = aimDeg
            if (!boatController.isBoating) {
                characterController.setYawDegrees(aimDeg)
            }
            val (fAnim, fProg) = when (liveFishingEngine.phase) {
                LiveFishingPhase.AIMING -> CharacterActionAnim.ROD_AIM to 0f
                LiveFishingPhase.CHARGING -> CharacterActionAnim.ROD_CHARGE to liveFishingEngine.chargePower
                LiveFishingPhase.CASTING -> CharacterActionAnim.ROD_CAST to liveFishingEngine.castProgress
                LiveFishingPhase.WAITING -> CharacterActionAnim.ROD_WAIT to 0f
                LiveFishingPhase.BITING -> CharacterActionAnim.ROD_REEL to 0.55f
                LiveFishingPhase.FIGHTING -> CharacterActionAnim.ROD_REEL to liveFishingEngine.lineTension
                LiveFishingPhase.CAUGHT -> CharacterActionAnim.ROD_REEL to (1f - liveFishingEngine.caughtArcProgress)
                LiveFishingPhase.ESCAPED -> CharacterActionAnim.ROD_AIM to 0f
                LiveFishingPhase.IDLE -> CharacterActionAnim.NONE to 0f
            }
            animState = animState.copy(actionAnim = fAnim, actionProgress = fProg)
        }

        val pose = cameraController.update(
            dt = dt,
            playerX = focusX,
            playerY = focusY,
            playerZ = focusZ,
            colliders = activeColliders,
        )
        if (abs(cameraController.currentFovDegrees - lastAppliedFovDegrees) > 0.08f) {
            updateCameraProjection()
        }
        lastShowcasePose = com.example.domain.ShowcasePose(
            eyeX = pose.eyeX,
            eyeY = pose.eyeY,
            eyeZ = pose.eyeZ,
            targetX = pose.targetX,
            targetY = pose.targetY,
            targetZ = pose.targetZ,
        )
        val activePose = if (cameraShowcaseDirector.isActive) {
            val sSnap = cameraShowcaseDirector.step(dt)
            emitShowcaseIfChanged(sSnap)
            sSnap.pose ?: pose
        } else {
            pose
        }
        val lookEyeX = if (activePose is com.example.domain.ShowcasePose) activePose.eyeX else pose.eyeX
        val lookEyeY = if (activePose is com.example.domain.ShowcasePose) activePose.eyeY else pose.eyeY
        val lookEyeZ = if (activePose is com.example.domain.ShowcasePose) activePose.eyeZ else pose.eyeZ
        val lookTargetX = if (activePose is com.example.domain.ShowcasePose) activePose.targetX else pose.targetX
        val lookTargetY = if (activePose is com.example.domain.ShowcasePose) activePose.targetY else pose.targetY
        val lookTargetZ = if (activePose is com.example.domain.ShowcasePose) activePose.targetZ else pose.targetZ
        cam.lookAt(
            lookEyeX.toDouble(),
            lookEyeY.toDouble(),
            lookEyeZ.toDouble(),
            lookTargetX.toDouble(),
            lookTargetY.toDouble(),
            lookTargetZ.toDouble(),
            0.0,
            1.0,
            0.0,
        )

        val animDt = if (frozen) 0f else dt
        val playerAnim = characterAnimator
        if (playerAnim != null) {
            val updated = runCatching {
                playerAnim.setVisible(scn, !pose.hideFullCharacter)
                playerAssetVisible = !pose.hideFullCharacter
                if (!pose.hideFullCharacter) {
                    playerAnim.update(focusX, focusY, focusZ, actorYawDegrees, animState, dtSec = animDt)
                }
            }
            if (updated.isFailure) {
                val err = updated.exceptionOrNull()
                if (err != null) {
                    Log.e(TAG, "Player animator update failed; switching to static fallback", err)
                    startupGuard?.recordCaughtError("renderer:player_animator_update", err)
                }
                characterAnimator = null
                syncStaticPlayerTransform(eng, scn, focusX, focusY, focusZ, actorYawDegrees, !pose.hideFullCharacter)
            }
        } else {
            syncStaticPlayerTransform(eng, scn, focusX, focusY, focusZ, actorYawDegrees, !pose.hideFullCharacter)
        }

        val showHeldTool = isGameplayActive && !isPhotoModeActive && !liveFishingEngine.isActive && !motorbikeController.isRiding
        heldToolRenderer?.let { htr ->
            runCatching {
                htr.update(
                    selectedToolId = selectedToolId,
                    visible = showHeldTool,
                    animator = characterAnimator,
                    hideFullCharacter = pose.hideFullCharacter,
                    cameraPose = pose,
                    playerX = focusX,
                    playerY = focusY,
                    playerZ = focusZ,
                    playerYawDeg = actorYawDegrees,
                    isSittingInBoat = animState.isSittingInBoat,
                    actionAnim = animState.actionAnim,
                    actionProgress = animState.actionProgress,
                    idleTime = visualTimeSec,
                    overridePropKey = heldPropOverrideKey,
                    paddlePhase = boatController.paddlePhase,
                    boatSpeedRatio = boatController.speedRatio,
                    nightGlow = nightGlow,
                )
            }
        }
        liveFishingRenderer?.let { lfr ->
            runCatching {
                lfr.update(
                    fishing = liveFishingEngine,
                    selectedToolId = selectedToolId,
                    isGameplayActive = isGameplayActive && !isPhotoModeActive && !motorbikeController.isRiding,
                    animator = characterAnimator,
                    hideFullCharacter = pose.hideFullCharacter,
                    cameraPose = pose,
                    playerX = focusX,
                    playerY = focusY,
                    playerZ = focusZ,
                    playerYawDeg = actorYawDegrees,
                    isSittingInBoat = animState.isSittingInBoat,
                    timeSec = visualTimeSec,
                )
            }
        }

        frameTick += 1
        val lodProfile = VillageLodPolicy.profileFor(graphicsQuality)
        npcController.step(
            dt = dt,
            playerX = focusX,
            playerZ = focusZ,
            activeTalkNpcId = activeTalkNpcId,
            isPaused = frozen,
            isRaining = weather == WeatherType.RAINY,
            colliders = activeColliders,
        )
        if (!frozen || activeTalkNpcId != null) {
            npcRenderer?.syncFromController(
                controller = npcController,
                cameraX = pose.eyeX,
                cameraZ = pose.eyeZ,
                frameTick = frameTick,
                lodProfile = lodProfile,
                forceAll = activeTalkNpcId != null,
                dtSec = animDt,
            )
        }
        val workerEvents = workerController.step(
            dt = dt,
            isPaused = frozen,
            colliders = activeColliders,
        )
        if (!frozen) {
            workerRenderer?.syncFromController(
                controller = workerController,
                cameraX = pose.eyeX,
                cameraZ = pose.eyeZ,
                frameTick = frameTick,
                lodProfile = lodProfile,
                forceAll = false,
                dtSec = animDt,
            )
        }
        if (workerEvents.isNotEmpty()) {
            for (ev in workerEvents) {
                val wy = VillageTerrainMath.getWalkableHeight(ev.x, ev.z) + 0.9f
                val fx = when (ev.taskKey) {
                    WorkerTasks.WATER_CROPS -> FxBurstType.SPLASH
                    WorkerTasks.FEED_ANIMALS -> FxBurstType.HEART
                    else -> FxBurstType.SPARKLE
                }
                spawnFxBurst(fx, ev.x, wy, ev.z)
                onWorkerTaskCompleted(ev)
            }
        }
        val nowMs = System.currentTimeMillis()
        if (!frozen && nowMs - lastWorkerStatusEmitMs >= 500L) {
            lastWorkerStatusEmitMs = nowMs
            onWorkerStatusesUpdated(workerController.snapshotStatuses())
        }
        if (!frozen) {
            animalAndFishRenderer?.stepAnimation(dt, pose.eyeX, pose.eyeZ, frameTick, lodProfile, onFeedRipple)
            waterAsset?.let { water ->
                val ti = eng.transformManager.getInstance(water.root)
                if (ti != 0) {
                    val waterBob = sin(visualTimeSec * 1.15f) * 0.018f
                    eng.transformManager.setTransform(ti, Matrix4Util.trsYaw(0f, waterBob, 0f, 0f, 1f, matScratch))
                }
            }
            val maxSwayDistSq = lodProfile.windSwayDist * lodProfile.windSwayDist
            val tm = eng.transformManager
            for (node in swayNodes) {
                val dx = node.x - pose.eyeX
                val dz = node.z - pose.eyeZ
                if (dx * dx + dz * dz > maxSwayDistSq) continue
                WindField.writeSway(visualTimeSec, node.x, node.z, windMultiplier, node.amplitudeRad, swayScratch)
                val ti = tm.getInstance(node.rootEntity)
                if (ti != 0) {
                    tm.setTransform(
                        ti,
                        Matrix4Util.trsRotX(
                            tx = node.x,
                            ty = node.y,
                            tz = node.z,
                            rotXRad = swayScratch[0],
                            rotYRad = node.yawRad,
                            rotZRad = swayScratch[1],
                            out = matScratch,
                            scale = node.scale,
                        ),
                    )
                }
            }
            farmPlotRenderer?.stepWind(visualTimeSec, windMultiplier, pose.eyeX, pose.eyeZ, lodProfile)
        }
        motorbikeRenderer?.update(motorbikeController, pose.eyeX, pose.eyeZ, graphicsQuality, nightGlow)
        lastCameraEyeX = pose.eyeX
        lastCameraEyeZ = pose.eyeZ
        if (!frozen) {
            trafficController.step(
                dtSec = dt,
                playerX = characterController.posX,
                playerZ = characterController.posZ,
                bikeX = motorbikeController.x,
                bikeZ = motorbikeController.z,
                onRingBell = onTrafficBell,
            )
        }
        trafficRenderer?.sync(trafficController, nightGlow)
        melaRenderer?.step(dt, currentDay, nightGlow, frozen)
        if (!frozen) {
            petController.step(dt, characterController.posX, characterController.posZ)
        }
        petRenderer?.sync(petController)
        dressingRenderer?.setReservedExternalLights(if (motorbikeRenderer?.isSpotLightActive == true) 1 else 0)
        dressingRenderer?.step(dt, timeOfDayMinutes, weather, frozen, focusX = pose.eyeX, focusZ = pose.eyeZ)
        lodManager?.update(dt, pose.eyeX, pose.eyeZ, graphicsQuality)

        if (!frozen) {
            currentRoadWetness = NightLightingPlanner.stepRoadWetness(
                current = currentRoadWetness,
                isRaining = weather == WeatherType.RAINY,
                dtSec = dt,
            )
        }
        val lighting = AtmosphereController.evaluate(timeOfDayMinutes, weather, season)
        applyAtmosphere(lighting, force = false)
        celestialRenderer?.step(
            dt = dt,
            timeSec = visualTimeSec,
            timeOfDayMinutes = timeOfDayMinutes,
            weather = weather,
            season = season,
            lighting = lighting,
            camX = pose.eyeX,
            camY = pose.eyeY,
            camZ = pose.eyeZ,
            windMultiplier = windMultiplier,
            lodProfile = lodProfile,
            isFrozen = frozen,
        )
        particleRenderer?.step(dt, windMultiplier, lighting.isRaining, frozen)
        updateRain(eng, scn, if (frozen) 0f else dt, lighting.isRaining, pose.eyeX, pose.eyeY, pose.eyeZ)
        audioManager.updateAmbience(dt, timeOfDayMinutes, weather)
        audioManager.updateBikeEngine(
            active = motorbikeController.isRiding && canSimulate,
            rpmPitch = motorbikeController.enginePitch,
            volumeScale = motorbikeController.engineVolume,
        )
        if (!frozen) {
            ambientAnimalScheduler.step(
                dtSeconds = dt,
                timeOfDayMinutes = timeOfDayMinutes,
                weather = weather,
                listenerX = pose.eyeX,
                listenerZ = pose.eyeZ,
                onEmit = onAmbientAnimalCue,
            )
        }

        val prevTarget = currentTargetedSubCell
        val prevCanCast = currentCanCastFishingRod
        val prevNearBike = currentIsNearBike
        val prevNearPondBoat = currentIsNearPondBoat
        val prevNearCanalBoat = currentIsNearCanalBoat
        currentCanCastFishingRod = canSimulate && !liveFishingEngine.isActive && !motorbikeController.isRiding && !benchSeatController.isSitting &&
            LiveFishingEngine.canStartFishing(focusX, focusZ, boatController.isBoating)
        currentIsNearBike = canSimulate && !boatController.isBoating && !motorbikeController.isRiding &&
            !benchSeatController.isSitting && !liveFishingEngine.isActive &&
            motorbikeController.canMountFrom(characterController.posX, characterController.posZ)
        currentIsNearPondBoat = canSimulate && !boatController.isBoating && !motorbikeController.isRiding &&
            !benchSeatController.isSitting && !liveFishingEngine.isActive &&
            boatController.canBoardFrom(characterController.posX, characterController.posZ)
        currentIsNearCanalBoat = canSimulate && !boatController.isBoating && !motorbikeController.isRiding &&
            !benchSeatController.isSitting && !liveFishingEngine.isActive &&
            boatController.canBoardCanalFrom(characterController.posX, characterController.posZ)

        if (canSimulate && !boatController.isBoating && !motorbikeController.isRiding && !benchSeatController.isSitting && !liveFishingEngine.isActive) {
            val zone = characterController.findNearestInteractable()
            val walkNpcId = npcController.findNearestWalkingNpcId(
                characterController.posX,
                characterController.posZ,
                characterController.yawDegrees,
            )
            val isNearPet = petController.isAdopted &&
                kotlin.math.hypot(
                    characterController.posX - petController.x,
                    characterController.posZ - petController.z,
                ) <= PetCatalog.PET_INTERACT_RADIUS
            currentNearbyNpcId = walkNpcId ?: NpcCatalog.byLinkedInteractableId(zone?.id)?.id
            currentInteractable = when {
                isNearPet -> InteractableZone(
                    id = "pet_companion",
                    type = InteractableType.PET_COMPANION,
                    x = petController.x,
                    z = petController.z,
                    radius = PetCatalog.PET_INTERACT_RADIUS,
                )
                zone != null -> zone
                walkNpcId != null -> npcInteractZones[walkNpcId]
                else -> null
            }
            currentTargetedSubCell = SubCellFarmingEngine.findTargetCell(
                characterController.posX,
                characterController.posZ,
                characterController.yawDegrees,
            )
            farmPlotRenderer?.setHighlightedPlot(currentInteractable?.plotId)
            if (currentTargetedSubCell == null) {
                farmPlotRenderer?.setSubCellReticle(null, ReticleStatus.HIDDEN)
            }
            if (input.consumeInteract()) {
                val target = currentInteractable
                if (target != null) {
                    characterController.triggerInteractAnimation()
                    audioManager.triggerCue(AudioCue.SFX_UI_CLICK)
                    onInteractTriggered(target)
                }
            }
        } else {
            input.consumeInteract()
            currentTargetedSubCell = null
            farmPlotRenderer?.setSubCellReticle(null, ReticleStatus.HIDDEN)
            if (!isGameplayActive || boatController.isBoating || motorbikeController.isRiding || benchSeatController.isSitting) {
                currentInteractable = null
                currentNearbyNpcId = null
                farmPlotRenderer?.setHighlightedPlot(null)
            }
        }
        val prevNearbyGate = currentNearbyLockedGateZoneId
        currentNearbyLockedGateZoneId = if (isGameplayActive && !boatController.isBoating) {
            val gx = if (motorbikeController.isRiding) motorbikeController.x else characterController.posX
            val gz = if (motorbikeController.isRiding) motorbikeController.z else characterController.posZ
            com.example.engine.world.ChunkStreamingEngine.nearbyLockedGate(gx, gz, unlockedZoneIds)?.zoneId
        } else {
            null
        }
        val targetChanged = prevTarget?.plotId != currentTargetedSubCell?.plotId ||
            prevTarget?.cellIndex != currentTargetedSubCell?.cellIndex ||
            prevCanCast != currentCanCastFishingRod ||
            prevNearBike != currentIsNearBike ||
            prevNearPondBoat != currentIsNearPondBoat ||
            prevNearCanalBoat != currentIsNearCanalBoat ||
            prevNearbyGate != currentNearbyLockedGateZoneId

        fpsFrames += 1
        fpsTimer += dt
        if (fpsTimer >= 1.0f) {
            lastFps = (fpsFrames / fpsTimer).toInt()
            fpsFrames = 0
            fpsTimer = 0f
        }

        hudEmitAccumulator += dt
        val hudInterval = if (motorbikeController.isRiding) 0.10f else 0.16f
        if (targetChanged || hudEmitAccumulator >= hudInterval) {
            hudEmitAccumulator = 0f
            emitHudSnapshot()
        }
    }

    private fun stepLiveFishing(dt: Float, focusX: Float, focusZ: Float) {
        val event = liveFishingEngine.step(
            dtRaw = dt,
            playerX = focusX,
            playerZ = focusZ,
            steerX = input.moveX,
            steerY = input.moveY,
            isBoating = boatController.isBoating,
        )
        when (event) {
            LiveFishingEvent.NONE -> Unit
            LiveFishingEvent.SPLASH_LAND -> {
                particleRenderer?.spawnRipple(liveFishingEngine.bobberX, liveFishingEngine.bobberZ, liveFishingEngine.waterY, maxScale = 1.65f)
                particleRenderer?.spawnBurst(FxBurstType.SPLASH, liveFishingEngine.bobberX, liveFishingEngine.waterY + 0.08f, liveFishingEngine.bobberZ)
                audioManager.triggerCue(AudioCue.SFX_WATER_SPLASH, volumeScale = 0.65f, pitchMultiplier = 1.15f)
            }
            LiveFishingEvent.NIBBLE -> {
                particleRenderer?.spawnRipple(liveFishingEngine.bobberX, liveFishingEngine.bobberZ, liveFishingEngine.waterY, maxScale = 0.85f)
                audioManager.triggerCue(AudioCue.SFX_WATER_SPLASH, volumeScale = 0.28f, pitchMultiplier = 1.44f)
                onLiveFishingEvent(event, false)
            }
            LiveFishingEvent.BITE -> {
                particleRenderer?.spawnRipple(liveFishingEngine.bobberX, liveFishingEngine.bobberZ, liveFishingEngine.waterY, maxScale = 1.95f)
                particleRenderer?.spawnBurst(FxBurstType.SPLASH, liveFishingEngine.bobberX, liveFishingEngine.waterY + 0.10f, liveFishingEngine.bobberZ)
                audioManager.triggerCue(AudioCue.SFX_WATER_SPLASH, volumeScale = 0.88f, pitchMultiplier = 0.88f)
                onLiveFishingEvent(event, false)
            }
            LiveFishingEvent.CAUGHT -> {
                particleRenderer?.spawnRipple(liveFishingEngine.bobberX, liveFishingEngine.bobberZ, liveFishingEngine.waterY, maxScale = 2.15f)
                particleRenderer?.spawnBurst(FxBurstType.SPARKLE, liveFishingEngine.bobberX, liveFishingEngine.waterY + 0.35f, liveFishingEngine.bobberZ)
                audioManager.triggerCue(AudioCue.SFX_WATER_SPLASH, volumeScale = 0.78f, pitchMultiplier = 1.24f)
                onLiveFishingEvent(event, liveFishingEngine.lastCatchPerfect)
            }
            LiveFishingEvent.REQUEST_CAST,
            LiveFishingEvent.ESCAPED_SNAP,
            LiveFishingEvent.ESCAPED_MISS,
            LiveFishingEvent.ESCAPED_TIMEOUT -> {
                onLiveFishingEvent(event, false)
            }
        }
        if (liveFishingEngine.phase == LiveFishingPhase.FIGHTING) {
            fishingRippleAccumulator += dt
            if (fishingRippleAccumulator >= 0.42f) {
                fishingRippleAccumulator = 0f
                particleRenderer?.spawnRipple(liveFishingEngine.bobberX, liveFishingEngine.bobberZ, liveFishingEngine.waterY, maxScale = 1.25f)
            }
        } else {
            fishingRippleAccumulator = 0f
        }
        val phase = liveFishingEngine.phase
        fishingHudAccumulator += dt
        val continuousPhase = phase == LiveFishingPhase.CHARGING || phase == LiveFishingPhase.FIGHTING
        if (phase != lastEmittedFishingPhase || (continuousPhase && fishingHudAccumulator >= 0.06f)) {
            lastEmittedFishingPhase = phase
            fishingHudAccumulator = 0f
            onLiveFishingChanged(liveFishingEngine.toHudSnapshot())
        }
    }

    private fun renderFrame(frameTimeNanos: Long) {
        if (!isSceneLoaded || destroyed.get() || !uiHelper.isReadyToRender) return
        val sc = swapChain ?: return
        val ren = renderer ?: return
        val vw = view ?: return
        try {
            if (ren.beginFrame(sc, frameTimeNanos)) {
                ren.render(vw)
                ren.endFrame()
                onRenderedFrameSucceeded()
            }
        } catch (t: Throwable) {
            failAndCleanup("renderFrame", t)
        }
    }

    private fun onRenderedFrameSucceeded() {
        if (startupMarkedHealthy) return
        healthyFramesRendered += 1
        if (enhancedQualityPromoted) {
            enhancedFramesRendered += 1
            if (enhancedFramesRendered >= ENHANCED_FRAMES_BEFORE_HEALTHY - BASELINE_FRAMES_BEFORE_ENHANCE) {
                markHealthyLocked()
            }
            return
        }
        if (healthyFramesRendered < BASELINE_FRAMES_BEFORE_ENHANCE) return
        if (safeModeActive) {
            markHealthyLocked()
            return
        }
        if (hasReceivedQualitySetting) {
            if (requestedQuality != GraphicsQuality.LOW) {
                enhancedQualityPromoted = true
                enhancedFramesRendered = 0
                recordStage("APPLY_QUALITY_${requestedQuality.name}")
                applyEffectiveGraphicsQuality()
            } else {
                markHealthyLocked()
            }
        } else if (healthyFramesRendered >= MAX_WAIT_FOR_SETTINGS_FRAMES) {
            markHealthyLocked()
        }
    }

    private fun buildSunLight(eng: Engine, scn: Scene, quality: GraphicsQuality) {
        if (sunEntity != 0) {
            runCatching { scn.removeEntity(sunEntity) }
            runCatching { eng.destroyEntity(sunEntity) }
            runCatching { EntityManager.get().destroy(sunEntity) }
            sunEntity = 0
        }
        sunCastsShadows = quality != GraphicsQuality.LOW
        sunHighShadows = quality == GraphicsQuality.HIGH
        sunEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.94f, 0.84f)
            .intensity(96_000f)
            .direction(-0.45f, -0.78f, -0.35f)
            .castShadows(sunCastsShadows)
            .shadowOptions(GraphicsProfileApplier.shadowOptionsFor(quality))
            .build(eng, sunEntity)
        scn.addEntity(sunEntity)
    }

    private fun setupLighting(eng: Engine, scn: Scene) {
        buildSunLight(eng, scn, graphicsQuality)
        skybox = Skybox.Builder()
            .color(0.46f, 0.70f, 0.92f, 1.0f)
            .build(eng)
        scn.skybox = skybox
    }

    private fun applyAtmosphere(lighting: AtmosphereLighting, force: Boolean) {
        val eng = engine ?: return
        val scn = scene ?: return
        val vw = view ?: return
        val cam = camera ?: return

        val lm = eng.lightManager
        val sunInst = lm.getInstance(sunEntity)
        if (sunInst != 0) {
            lm.setDirection(sunInst, lighting.sunDirX, lighting.sunDirY, lighting.sunDirZ)
            lm.setColor(sunInst, lighting.sunColorR, lighting.sunColorG, lighting.sunColorB)
            lm.setIntensity(sunInst, lighting.sunIntensityLux)
        }
        RealisticLightingController.computeDynamicSh(lighting, shScratch)
        val shouldRebuildIbl = force ||
            indirectLight == null ||
            !hasAppliedSh ||
            RealisticLightingController.maxShDelta(shScratch, lastSh) >= RealisticLightingController.SH_UPDATE_THRESHOLD
        if (shouldRebuildIbl) {
            indirectLight = RealisticLightingController.applyIndirectLight(
                engine = eng,
                scene = scn,
                current = indirectLight,
                sh = shScratch,
                intensity = lighting.ambientIntensity,
            )
            shScratch.copyInto(lastSh)
            hasAppliedSh = true
        } else {
            indirectLight?.intensity = lighting.ambientIntensity
        }

        // Gentle eye-adaptation at dusk/night so the rural village stays readable
        val iso = if (lighting.sunIntensityLux < 20_000f) 240f else if (lighting.isRaining) 135f else 100f
        cam.setExposure(16f, 1f / 125f, iso)

        // Update skybox clear color when noticeably changed
        if (force || isGameplayActive || isPhotoModeActive) {
            skybox?.setColor(lighting.skyR, lighting.skyG, lighting.skyB, 1.0f)
            val fogScale = VillageLodPolicy.profileFor(graphicsQuality).fogDistanceScale
            fogScratch.enabled = true
            fogScratch.distance = lighting.fogDistance * fogScale
            fogScratch.density = lighting.fogDensity
            fogScratch.maximumOpacity = 0.88f
            fogScratch.height = 0.0f
            fogScratch.heightFalloff = 0.06f
            fogColorScratch[0] = lighting.fogR
            fogColorScratch[1] = lighting.fogG
            fogColorScratch[2] = lighting.fogB
            fogScratch.color = fogColorScratch
            fogScratch.inScatteringStart = 0f
            fogScratch.inScatteringSize = -1f
            vw.fogOptions = fogScratch
        }

        // Gradual rain soak and slow drying: glossy sheen on paved roads, softer dampness on earth
        if (abs(currentRoadWetness - lastAppliedWetness) > 0.015f || (force && lastAppliedWetness < 0f)) {
            lastAppliedWetness = currentRoadWetness
            for (wm in wettableMaterials) {
                val rough = NightLightingPlanner.roadWetRoughness(currentRoadWetness, wm.isPaved)
                val tint = NightLightingPlanner.roadWetAlbedoMultiplier(currentRoadWetness, wm.isPaved)
                runCatching {
                    wm.instance.setParameter("roughnessFactor", rough)
                    wm.instance.setParameter("baseColorFactor", tint, tint * 0.99f, tint * 0.97f, 1.0f)
                }
                if (wm.isPaved) {
                    runCatching {
                        wm.instance.setParameter("reflectance", 0.50f + currentRoadWetness * 0.28f)
                    }
                }
            }
        }
        farmPlotRenderer?.setRaining(lighting.isRaining)
        scn.indirectLight = indirectLight
    }

    private fun updateRain(
        eng: Engine,
        scn: Scene,
        dt: Float,
        raining: Boolean,
        eyeX: Float,
        eyeY: Float,
        eyeZ: Float,
    ) {
        val rain = rainAsset ?: return
        if (raining != rainVisible) {
            rainVisible = raining
            if (raining) scn.addEntities(rain.entities) else scn.removeEntities(rain.entities)
        }
        if (!raining) return
        rainScrollY = (rainScrollY - dt * 13.5f)
        if (rainScrollY < -6.0f) rainScrollY += 6.0f
        val inst = eng.transformManager.getInstance(rain.root)
        if (inst != 0) {
            eng.transformManager.setTransform(
                inst,
                Matrix4Util.trsYaw(eyeX, (eyeY - 2.0f) + rainScrollY, eyeZ, 0f, 1f, matScratch),
            )
        }
    }

    private fun configureAssetShadows(
        eng: Engine,
        asset: FilamentAsset,
        cast: Boolean,
        receive: Boolean,
        instances: List<FilamentInstance> = listOfNotNull(asset.instance),
    ) {
        val rm = eng.renderableManager
        for (entity in asset.renderableEntities) {
            val ri = rm.getInstance(entity)
            if (ri != 0) {
                rm.setCastShadows(ri, cast)
                rm.setReceiveShadows(ri, receive)
            }
        }
        for (inst in instances) {
            for (mi in inst.materialInstances) {
                val matName = mi.name.orEmpty()
                if (matName.contains("tin", ignoreCase = true)) {
                    // Calibrate oxidized zinc roof gleam for SH-only diffuse ambient lighting (no runtime cubemap IBL).
                    runCatching {
                        mi.setParameter("metallicFactor", RealisticLightingController.TIN_SH_ONLY_METALLIC)
                        mi.setParameter("roughnessFactor", RealisticLightingController.TIN_SH_ONLY_ROUGHNESS)
                    }
                }
                if (matName.contains("mud_path") || matName.contains("courtyard") ||
                    matName.contains("brick_road") || matName.contains("furrow_soil")
                ) {
                    wettableMaterials.add(
                        WettableMaterial(
                            instance = mi,
                            isPaved = matName.contains("brick_road"),
                        )
                    )
                }
            }
        }
    }

    private fun placeSingle(
        eng: Engine,
        scn: Scene,
        loader: VillageAssetLoader,
        path: String,
        x: Float,
        z: Float,
        y: Float? = null,
        yaw: Float = 0f,
        scale: Float = 1f,
        cast: Boolean = true,
        receive: Boolean = true,
    ): FilamentAsset? {
        val asset = loader.loadSingle(path, scn) ?: return null
        val py = y ?: VillageTerrainMath.terrainHeight(x, z)
        val tm = eng.transformManager
        val ti = tm.getInstance(asset.root)
        if (ti != 0) tm.setTransform(ti, Matrix4Util.trsYaw(x, py, z, yaw, scale, matScratch))
        configureAssetShadows(eng, asset, cast, receive)
        return asset
    }

    private fun placeInstanced(
        eng: Engine,
        scn: Scene,
        loader: VillageAssetLoader,
        lod: SceneLodManager,
        path: String,
        placements: List<ModelPlacement>,
        cast: Boolean = true,
        receive: Boolean = true,
        lodTier: LodTier? = null,
        shadowLod: Boolean = false,
        swayAmplitudeRad: Float = 0f,
    ) {
        if (placements.isEmpty()) return
        val (asset, instances) = loader.loadInstanced(path, placements.size, scn) ?: return
        val tm = eng.transformManager
        val rm = eng.renderableManager
        placements.forEachIndexed { idx, p ->
            val inst = instances.getOrNull(idx) ?: return@forEachIndexed
            val py = VillageTerrainMath.terrainHeight(p.x, p.z) + p.yOffset
            val ti = tm.getInstance(inst.root)
            if (ti != 0) tm.setTransform(ti, Matrix4Util.trsYaw(p.x, py, p.z, p.yawDegrees, p.scale, matScratch))
            if (swayAmplitudeRad > 0f) {
                swayNodes.add(
                    SwayNode(
                        rootEntity = inst.root,
                        x = p.x,
                        y = py,
                        z = p.z,
                        yawRad = Math.toRadians(p.yawDegrees.toDouble()).toFloat(),
                        scale = p.scale,
                        amplitudeRad = swayAmplitudeRad,
                    )
                )
            }
            for (entity in inst.entities) {
                val ri = rm.getInstance(entity)
                if (ri != 0) {
                    rm.setCastShadows(ri, cast)
                    rm.setReceiveShadows(ri, receive)
                }
            }
            if (lodTier != null) lod.registerCullable(p.x, p.z, inst.entities, lodTier)
            if (shadowLod && cast) lod.registerShadowCaster(p.x, p.z, inst.entities)
        }
        configureAssetShadows(eng, asset, cast, receive, instances)
    }

    private fun stepNextLoadStage(frameTimeNanos: Long) {
        val eng = engine ?: return
        val scn = scene ?: return
        val loader = assetLoader ?: return
        val lod = lodManager ?: return
        if (nextLoadStageIndex >= LOAD_STAGES.size) {
            isSceneLoaded = true
            return
        }
        val (stage, progress) = LOAD_STAGES[nextLoadStageIndex]
        nextLoadStageIndex += 1
        recordStage("STAGE_${stage.name}")

        when (stage) {
            SceneLoadStage.PREPARING -> Unit
            SceneLoadStage.TERRAIN -> {
                // Core terrain, roads, water, bridge, ghat (5 GLBs)
                placeSingle(eng, scn, loader, "models/environment/village_terrain.glb", 0f, 0f, y = 0f, cast = false, receive = true)
                placeSingle(eng, scn, loader, "models/environment/village_roads.glb", 0f, 0f, y = 0f, cast = false, receive = true)
                waterAsset = placeSingle(eng, scn, loader, "models/environment/village_water.glb", 0f, 0f, y = 0f, cast = false, receive = false)
                placeSingle(eng, scn, loader, "models/environment/pond_ghat.glb", VillageTerrainMath.GHAT_X, VillageTerrainMath.GHAT_Z, y = 0.0f)
                placeSingle(eng, scn, loader, "models/environment/bamboo_bridge.glb", VillageTerrainMath.BRIDGE_CENTER_X, VillageTerrainMath.BRIDGE_CENTER_Z, y = 0.04f)
                runCatching {
                    placeSingle(eng, scn, loader, "models/environment/ring_road.glb", 0f, 0f, y = 0f, cast = false, receive = true)
                }.onFailure { Log.e(TAG, "ring_road.glb load skipped", it) }
                runCatching {
                    placeSingle(eng, scn, loader, "models/structures/culvert_bridge.glb", VillageTerrainMath.EAST_CULVERT_X, VillageTerrainMath.EAST_CULVERT_Z, y = 0f)
                    placeSingle(eng, scn, loader, "models/structures/culvert_bridge.glb", VillageTerrainMath.WEST_CULVERT_X, VillageTerrainMath.WEST_CULVERT_Z, y = 0f)
                }.onFailure { Log.e(TAG, "culvert_bridge.glb load skipped", it) }
                expansionWorldRenderer = ProceduralExpansionWorldRenderer(eng, scn, loader).also { ewr ->
                    ewr.build(unlockedZoneIds)
                }
                manifestationRenderer = VillageManifestationRenderer(eng, scn, loader).also { mr ->
                    mr.sync(pendingSprinklerTier, pendingSolarTier, pendingPlacedFurnitureIds)
                }
            }
            SceneLoadStage.HOMESTEAD -> {
                // Upgradeable hero house & shelter sites (9 GLBs)
                buildingRenderer = BuildingRenderer(eng, scn, loader).also { br ->
                    pendingBuildings?.let { br.syncBuildings(it) }
                }
            }
            SceneLoadStage.BUILDINGS -> {
                // Static village buildings (8 GLBs)
                placeSingle(eng, scn, loader, "models/buildings/outdoor_kitchen.glb", -10.8f, 24.5f, yaw = 14f)
                placeSingle(eng, scn, loader, "models/buildings/mud_house.glb", -20.2f, 26.5f, yaw = 10f)
                placeSingle(eng, scn, loader, "models/buildings/mud_house.glb", 14.5f, 30.2f, yaw = -18f)
                placeSingle(eng, scn, loader, "models/buildings/brick_house.glb", 24.5f, -31.8f, yaw = 0f)
                placeSingle(eng, scn, loader, "models/buildings/tea_stall.glb", 8.2f, -30.2f, yaw = 0f)
                placeSingle(eng, scn, loader, "models/buildings/market_stall.glb", 15.2f, -30.2f, yaw = 0f)
                placeSingle(eng, scn, loader, "models/buildings/mosque.glb", -0.5f, -34.8f, yaw = 0f)
                placeSingle(eng, scn, loader, "models/buildings/school.glb", -17.8f, -32.2f, yaw = 0f)
                runCatching {
                    placeSingle(eng, scn, loader, "models/structures/fuel_pump_station.glb", VillageLayout.FUEL_PUMP_X, VillageLayout.FUEL_PUMP_Z, yaw = 0f)
                }.onFailure { Log.e(TAG, "fuel_pump_station.glb load skipped", it) }
                runCatching {
                    placeSingle(eng, scn, loader, "models/structures/mela_plaza.glb", VillageLayout.MELA_PLAZA_X, VillageLayout.MELA_PLAZA_Z, yaw = 0f)
                }.onFailure { Log.e(TAG, "mela_plaza.glb load skipped", it) }
                runCatching {
                    placeSingle(eng, scn, loader, "models/structures/river_viewpoint.glb", VillageLayout.RIVER_VIEWPOINT_X, VillageLayout.RIVER_VIEWPOINT_Z, yaw = 0f)
                }.onFailure { Log.e(TAG, "river_viewpoint.glb load skipped", it) }

                // Milestone 4: North High School, Community Health Clinic & Banyan Bus Stop (modular GLB reuse + LOD culled)
                runCatching {
                    val school = placeSingle(
                        eng, scn, loader, "models/buildings/school.glb",
                        com.example.engine.world.NorthZoneLayout.SCHOOL_X,
                        com.example.engine.world.NorthZoneLayout.SCHOOL_Z,
                        y = 0f, yaw = 0f, scale = 1.08f,
                    )
                    school?.let { lod.registerCullable(com.example.engine.world.NorthZoneLayout.SCHOOL_X, com.example.engine.world.NorthZoneLayout.SCHOOL_Z, it.entities, LodTier.MEDIUM_PROP) }
                    val clinic = placeSingle(
                        eng, scn, loader, "models/buildings/brick_house.glb",
                        com.example.engine.world.NorthZoneLayout.CLINIC_X,
                        com.example.engine.world.NorthZoneLayout.CLINIC_Z,
                        y = 0f, yaw = 180f, scale = 1.0f,
                    )
                    clinic?.let { lod.registerCullable(com.example.engine.world.NorthZoneLayout.CLINIC_X, com.example.engine.world.NorthZoneLayout.CLINIC_Z, it.entities, LodTier.MEDIUM_PROP) }
                    val busStop = placeSingle(
                        eng, scn, loader, "models/buildings/tea_stall.glb",
                        com.example.engine.world.NorthZoneLayout.BUS_STOP_X,
                        com.example.engine.world.NorthZoneLayout.BUS_STOP_Z,
                        y = 0f, yaw = 180f, scale = 1.05f,
                    )
                    busStop?.let { lod.registerCullable(com.example.engine.world.NorthZoneLayout.BUS_STOP_X, com.example.engine.world.NorthZoneLayout.BUS_STOP_Z, it.entities, LodTier.FINE_PROP) }
                }.onFailure { Log.e(TAG, "North zone landmark reuse skipped", it) }

                // 3 Zone Gate signposts marking progressive pay-to-unlock outer borders
                runCatching {
                    val gatePlacements = com.example.engine.world.ChunkStreamingEngine.zoneGates.map { gate ->
                        ModelPlacement(gate.x, gate.z, yawDegrees = 0f, scale = 1.25f)
                    }
                    placeInstanced(eng, scn, loader, lod, "models/environment/signpost.glb", gatePlacements, cast = true, receive = true, lodTier = LodTier.MEDIUM_PROP)
                }.onFailure { Log.e(TAG, "Zone gate signposts skipped", it) }

                // Milestone 5: East Mega Haat & SW Agro Hub modular landmarks (reused GLBs + LOD culled)
                runCatching {
                    val haatN = placeSingle(eng, scn, loader, "models/buildings/market_stall.glb", com.example.engine.world.EastHaatLayout.HAAT_SHED_NORTH_X, com.example.engine.world.EastHaatLayout.HAAT_SHED_NORTH_Z, y = 0f, yaw = 0f, scale = 1.3f)
                    haatN?.let { lod.registerCullable(com.example.engine.world.EastHaatLayout.HAAT_SHED_NORTH_X, com.example.engine.world.EastHaatLayout.HAAT_SHED_NORTH_Z, it.entities, LodTier.MEDIUM_PROP) }
                    val haatS = placeSingle(eng, scn, loader, "models/buildings/market_stall.glb", com.example.engine.world.EastHaatLayout.HAAT_SHED_SOUTH_X, com.example.engine.world.EastHaatLayout.HAAT_SHED_SOUTH_Z, y = 0f, yaw = 180f, scale = 1.3f)
                    haatS?.let { lod.registerCullable(com.example.engine.world.EastHaatLayout.HAAT_SHED_SOUTH_X, com.example.engine.world.EastHaatLayout.HAAT_SHED_SOUTH_Z, it.entities, LodTier.MEDIUM_PROP) }
                    val cngStand = placeSingle(eng, scn, loader, "models/buildings/tea_stall.glb", com.example.engine.world.EastHaatLayout.CNG_STAND_X, com.example.engine.world.EastHaatLayout.CNG_STAND_Z, y = 0f, yaw = -90f, scale = 1.15f)
                    cngStand?.let { lod.registerCullable(com.example.engine.world.EastHaatLayout.CNG_STAND_X, com.example.engine.world.EastHaatLayout.CNG_STAND_Z, it.entities, LodTier.FINE_PROP) }

                    val riceMill = placeSingle(eng, scn, loader, "models/buildings/brick_house.glb", com.example.engine.world.SwAgroHubLayout.RICE_MILL_X, com.example.engine.world.SwAgroHubLayout.RICE_MILL_Z, y = 0f, yaw = 90f, scale = 1.1f)
                    riceMill?.let { lod.registerCullable(com.example.engine.world.SwAgroHubLayout.RICE_MILL_X, com.example.engine.world.SwAgroHubLayout.RICE_MILL_Z, it.entities, LodTier.MEDIUM_PROP) }
                    val orchard = placeSingle(eng, scn, loader, "models/buildings/mud_house.glb", com.example.engine.world.SwAgroHubLayout.ORCHARD_STORE_X, com.example.engine.world.SwAgroHubLayout.ORCHARD_STORE_Z, y = 0f, yaw = 45f, scale = 1.05f)
                    orchard?.let { lod.registerCullable(com.example.engine.world.SwAgroHubLayout.ORCHARD_STORE_X, com.example.engine.world.SwAgroHubLayout.ORCHARD_STORE_Z, it.entities, LodTier.MEDIUM_PROP) }
                    val fishery = placeSingle(eng, scn, loader, "models/buildings/tin_house_l2.glb", com.example.engine.world.SwAgroHubLayout.FISHERY_OFFICE_X, com.example.engine.world.SwAgroHubLayout.FISHERY_OFFICE_Z, y = 0f, yaw = 0f, scale = 0.9f)
                    fishery?.let { lod.registerCullable(com.example.engine.world.SwAgroHubLayout.FISHERY_OFFICE_X, com.example.engine.world.SwAgroHubLayout.FISHERY_OFFICE_Z, it.entities, LodTier.FINE_PROP) }
                }.onFailure { Log.e(TAG, "East/SW expansion landmark reuse skipped", it) }
            }
            SceneLoadStage.FARMLAND -> {
                // Interactive farmland plot beds, pooled crop growth stages, and selection highlight frame (15 GLBs)
                farmPlotRenderer = FarmPlotRenderer(eng, scn, loader).also { fpr ->
                    fpr.setRaining(weather == WeatherType.RAINY)
                    pendingPlots?.let { fpr.syncPlots(it) }
                }
            }
            SceneLoadStage.FOLIAGE -> {
                // Field & environment props plus bushes and bamboo groves (5 GLBs)
                placeInstanced(eng, scn, loader, lod, "models/environment/paddy_field.glb", VillageLayout.paddyFieldPlacements, cast = false, receive = true, swayAmplitudeRad = 0.018f)
                placeInstanced(eng, scn, loader, lod, "models/environment/bamboo_fence.glb", VillageLayout.fencePlacements, cast = true, receive = true, lodTier = LodTier.MEDIUM_PROP, shadowLod = true)
                placeInstanced(eng, scn, loader, lod, "models/environment/signpost.glb", VillageLayout.signpostPlacements, cast = true, receive = true, lodTier = LodTier.FINE_PROP)
                placeInstanced(eng, scn, loader, lod, "models/vegetation/bush.glb", VillageLayout.bushes, cast = false, receive = true, lodTier = LodTier.BUSH, swayAmplitudeRad = 0.028f)
                placeInstanced(eng, scn, loader, lod, "models/trees/bamboo_grove.glb", VillageLayout.bambooGroves + VillageLayout.outerBambooGroves, shadowLod = true, swayAmplitudeRad = 0.032f)
            }
            SceneLoadStage.TREES -> {
                // Native Bangladeshi instanced canopy trees (4 GLBs)
                placeInstanced(eng, scn, loader, lod, "models/trees/coconut_tree.glb", VillageLayout.coconutTrees + VillageLayout.outerCoconutTrees, shadowLod = true, swayAmplitudeRad = 0.030f)
                placeInstanced(eng, scn, loader, lod, "models/trees/betel_nut_tree.glb", VillageLayout.betelNutTrees, shadowLod = true, swayAmplitudeRad = 0.032f)
                placeInstanced(eng, scn, loader, lod, "models/trees/banana_tree.glb", VillageLayout.bananaTrees, shadowLod = true, swayAmplitudeRad = 0.038f)
                placeInstanced(eng, scn, loader, lod, "models/trees/shade_tree.glb", VillageLayout.shadeTrees + VillageLayout.outerShadeTrees, shadowLod = true, swayAmplitudeRad = 0.014f)
            }
            SceneLoadStage.ANIMALS -> {
                // Pooled roaming poultry, cows, and swimming pond fish (4 GLBs)
                animalAndFishRenderer = AnimalAndFishRenderer(eng, scn, loader).also { afr ->
                    pendingAnimals?.let { afr.syncAnimals(it) }
                }
            }
            SceneLoadStage.DRESSING -> {
                // Rural dressing props, bobbing dingi boats, lanterns, window glow, celestial sky & pooled FX (16 GLBs)
                val initialLodProfile = VillageLodPolicy.profileFor(graphicsQuality)
                val initialMainHouseLevel = pendingBuildings
                    ?.firstOrNull { it.buildingId == BuildingIds.MAIN_HOUSE }
                    ?.upgradeLevel
                    ?: 1
                dressingRenderer = VillageDressingRenderer(eng, scn, loader, lod).also { dr ->
                    dr.applyLodProfile(initialLodProfile)
                    dr.setMainHouseLevel(initialMainHouseLevel)
                    dr.step(
                        0f,
                        timeOfDayMinutes,
                        weather,
                        isPaused = false,
                        forceLighting = true,
                        focusX = characterController.posX,
                        focusZ = characterController.posZ,
                    )
                }
                celestialRenderer = CelestialAndSkyRenderer(eng, scn, loader)
                particleRenderer = VillageParticleRenderer(eng, scn, loader).also { pr ->
                    pr.applyLodProfile(initialLodProfile)
                }
                motorbikeRenderer = runCatching { MotorbikeRenderer(eng, scn, loader) }
                    .onFailure { Log.e(TAG, "MotorbikeRenderer init skipped", it) }
                    .getOrNull()
                trafficController.setMaxActiveVehicles(if (safeModeActive) 0 else initialLodProfile.maxTrafficVehicles)
                trafficRenderer = runCatching { TrafficRenderer(eng, scn, loader) }
                    .onFailure { Log.e(TAG, "TrafficRenderer init skipped", it) }
                    .getOrNull()
                trafficRenderer?.sync(
                    trafficController,
                    NightLightingPlanner.computeNightGlowFactor(timeOfDayMinutes, weather),
                )
                melaRenderer = runCatching { MelaRenderer(eng, scn, loader) }
                    .onFailure { Log.e(TAG, "MelaRenderer init skipped", it) }
                    .getOrNull()
                melaRenderer?.step(
                    0f,
                    currentDay,
                    NightLightingPlanner.computeNightGlowFactor(timeOfDayMinutes, weather),
                    frozen = true,
                )
                petRenderer = runCatching { PetRenderer(eng, scn, loader) }
                    .onFailure { Log.e(TAG, "PetRenderer init skipped", it) }
                    .getOrNull()
                petRenderer?.sync(petController)
            }
            SceneLoadStage.CHARACTERS -> {
                // Rain streak overlay, playable villager, and 5 villager NPCs (7 GLBs)
                rainAsset = loader.loadSingle("models/environment/rain_sheet.glb", scn)?.also {
                    configureAssetShadows(eng, it, cast = false, receive = false)
                    scn.removeEntities(it.entities)
                    rainVisible = false
                }
                loadPlayerModel(eng, scn, loader, applyInitialSpawn = true)
                npcController.resetToHome()
                val lodProfile = VillageLodPolicy.profileFor(graphicsQuality)
                npcRenderer = NpcRenderer(
                    engine = eng,
                    scene = scn,
                    loader = loader,
                    customRepo = customCharacterRepo,
                    allowCustomModels = { !safeModeActive },
                    onCustomLoadFailed = ::notifyCustomCharacterLoadFailed,
                    onAnimatorFallback = { npcId, err ->
                        Log.e(TAG, "NPC animator fallback for $npcId", err)
                        startupGuard?.recordCaughtError("renderer:npc_animator_$npcId", err)
                    },
                ).also { nr ->
                    nr.syncFromController(
                        controller = npcController,
                        cameraX = characterController.posX,
                        cameraZ = characterController.posZ,
                        frameTick = frameTick,
                        lodProfile = lodProfile,
                        forceAll = true,
                        dtSec = 0f,
                    )
                }
                workerRenderer = runCatching {
                    WorkerRenderer(
                        engine = eng,
                        scene = scn,
                        loader = loader,
                        workerIds = workerController.workerIds,
                    ).also { wr ->
                        pendingWorkerSync?.let { (entries, targets) ->
                            workerController.syncRoster(entries)
                            workerController.updateAvailableTargets(targets)
                        }
                        wr.syncFromController(
                            controller = workerController,
                            cameraX = characterController.posX,
                            cameraZ = characterController.posZ,
                            frameTick = frameTick,
                            lodProfile = lodProfile,
                            forceAll = true,
                            dtSec = 0f,
                        )
                    }
                }.onFailure { Log.e(TAG, "WorkerRenderer init skipped", it) }.getOrNull()
                heldToolRenderer = runCatching { HeldToolRenderer(eng, scn, loader) }
                    .onFailure { Log.e(TAG, "HeldToolRenderer init skipped", it) }
                    .getOrNull()
                liveFishingRenderer = runCatching { LiveFishingRenderer(eng, scn, loader) }
                    .onFailure { Log.e(TAG, "LiveFishingRenderer init skipped", it) }
                    .getOrNull()
            }
            SceneLoadStage.FINALIZING -> {
                pendingBuildings?.let { buildings ->
                    activeColliders = VillageLayout.activeCollidersFor(buildings)
                    buildingRenderer?.syncBuildings(buildings)
                    val mainHouseLevel = buildings.firstOrNull { it.buildingId == BuildingIds.MAIN_HOUSE }?.upgradeLevel ?: 1
                    dressingRenderer?.setMainHouseLevel(mainHouseLevel)
                    characterController.resolveAgainstColliders(activeColliders)
                }
                pendingPlots?.let { plots ->
                    farmPlotRenderer?.setRaining(weather == WeatherType.RAINY)
                    farmPlotRenderer?.syncPlots(plots)
                }
                pendingAnimals?.let { animals ->
                    animalAndFishRenderer?.syncAnimals(animals)
                }
                if (!motorbikeController.isRiding) {
                    val savedBike = pendingBikeState
                    if (savedBike != null) {
                        motorbikeController.syncFromEntity(savedBike, activeColliders)
                    } else {
                        motorbikeController.placeSafelyAt(
                            motorbikeController.x,
                            motorbikeController.z,
                            motorbikeController.yawDegrees,
                            activeColliders,
                        )
                    }
                    motorbikeRenderer?.setColor(motorbikeController.colorId)
                }
                currentRoadWetness = if (weather == WeatherType.RAINY) 1f else 0f
                lastAppliedWetness = -1f
                applyEffectiveGraphicsQuality()
                loader.releaseStagingMemory()
                isSceneLoaded = true
                lastFrameNanos = 0L
                recordStage("FIRST_FRAME")
                stepSimulation(1f / 60f)
                renderFrame(frameTimeNanos)
            }
        }

        if (destroyed.get()) return
        onLoadProgress(progress, stage)
        if (stage == SceneLoadStage.FINALIZING) {
            onReady()
            emitHudSnapshot()
        }
    }

    fun reloadCharacterSlot(slotId: String) {
        runOnEngineThread {
            runCatching {
                val eng = engine ?: return@runCatching
                val scn = scene ?: return@runCatching
                val loader = assetLoader ?: return@runCatching
                if (!isSceneLoaded) return@runCatching
                if (slotId == CharacterSlotId.PLAYER) {
                    loadPlayerModel(eng, scn, loader, applyInitialSpawn = false)
                } else {
                    val nr = npcRenderer ?: return@runCatching
                    nr.reloadSlot(slotId)
                    nr.syncFromController(
                        controller = npcController,
                        cameraX = characterController.posX,
                        cameraZ = characterController.posZ,
                        frameTick = frameTick,
                        lodProfile = VillageLodPolicy.profileFor(graphicsQuality),
                        forceAll = true,
                        dtSec = 0f,
                    )
                }
            }.onFailure { t ->
                Log.e(TAG, "Failed to reload character slot $slotId", t)
                startupGuard?.recordCaughtError("renderer:reload_slot_$slotId", t)
            }
        }
    }

    fun updateCharacterAlignment(slotId: String, yawOffsetDeg: Int, heightMultiplier: Float) {
        runOnEngineThread {
            runCatching {
                if (!isSceneLoaded) return@runCatching
                if (slotId == CharacterSlotId.PLAYER) {
                    val asset = playerAsset ?: return@runCatching
                    val anim = characterAnimator ?: return@runCatching
                    if (!isPlayerCustomLoaded) return@runCatching
                    val box = asset.boundingBox
                    val c = box.center
                    val h = box.halfExtent
                    val targetHeight = CharacterSlotCatalog.byId(CharacterSlotId.PLAYER)?.targetHeightMeters
                        ?: VillageConstants.PLAYER_HEIGHT
                    val norm = CharacterRigNormalizer.computeFromBounds(
                        centerX = c[0],
                        centerY = c[1],
                        centerZ = c[2],
                        halfX = h[0],
                        halfY = h[1],
                        halfZ = h[2],
                        targetHeightMeters = targetHeight,
                        heightMultiplier = heightMultiplier,
                        yawOffsetDeg = yawOffsetDeg.toFloat(),
                    )
                    anim.updateNormalization(norm)
                    anim.update(
                        characterController.posX,
                        characterController.posY,
                        characterController.posZ,
                        characterController.yawDegrees,
                        CharacterAnimState(0f, 0f, characterController.isGrounded, 0f, 0f),
                        dtSec = 0f,
                    )
                } else {
                    val nr = npcRenderer ?: return@runCatching
                    nr.updateSlotAlignment(slotId, yawOffsetDeg, heightMultiplier)
                    nr.syncFromController(
                        controller = npcController,
                        cameraX = characterController.posX,
                        cameraZ = characterController.posZ,
                        frameTick = frameTick,
                        lodProfile = VillageLodPolicy.profileFor(graphicsQuality),
                        forceAll = true,
                        dtSec = 0f,
                    )
                }
            }.onFailure { t ->
                Log.w(TAG, "Failed to update character alignment for $slotId", t)
            }
        }
    }

    private fun loadPlayerModel(
        eng: Engine,
        scn: Scene,
        loader: VillageAssetLoader,
        applyInitialSpawn: Boolean,
    ) {
        playerAsset?.let { old ->
            loader.unloadAsset(old, scn)
            playerAsset = null
        }
        playerAssetVisible = true
        characterAnimator = null
        isPlayerCustomLoaded = false

        if (applyInitialSpawn) {
            if (!hasAppliedSave) {
                characterController.teleport(
                    VillageConstants.SPAWN_X,
                    VillageConstants.SPAWN_Y,
                    VillageConstants.SPAWN_Z,
                    VillageConstants.SPAWN_YAW_DEGREES,
                )
            }
            characterController.resolveAgainstColliders(activeColliders)
        }
        val hideFull = isGameplayActive &&
            !isPhotoModeActive &&
            cameraController.mode == CameraMode.FIRST_PERSON

        val customFile = if (safeModeActive) null else customCharacterRepo.fileForSlot(CharacterSlotId.PLAYER)
        if (customFile != null) {
            val customAsset = loader.loadSingleFromFile(customFile, scn)
            if (customAsset != null) {
                val customAnim = runCatching { bindPlayerAsset(eng, scn, customAsset, loadedCustom = true, hideFull = hideFull) }
                if (customAnim.isSuccess) {
                    playerAsset = customAsset
                    playerAssetVisible = !hideFull
                    isPlayerCustomLoaded = true
                    characterAnimator = customAnim.getOrNull()
                    return
                } else {
                    Log.e(TAG, "Custom player rig setup failed; falling back to starter", customAnim.exceptionOrNull())
                    loader.unloadAsset(customAsset, scn)
                    notifyCustomCharacterLoadFailed(CharacterSlotId.PLAYER)
                }
            } else {
                notifyCustomCharacterLoadFailed(CharacterSlotId.PLAYER)
            }
        }

        val starterAsset = runCatching { loader.loadSingle("models/characters/player_villager.glb", scn) }
            .onFailure { t -> Log.e(TAG, "Failed to load bundled player model", t) }
            .getOrNull()
            ?: return

        configurePlayerShadows(eng, starterAsset)
        playerAsset = starterAsset
        playerAssetVisible = true
        isPlayerCustomLoaded = false

        val starterAnim = runCatching { bindPlayerAsset(eng, scn, starterAsset, loadedCustom = false, hideFull = hideFull) }
        if (starterAnim.isSuccess) {
            playerAssetVisible = !hideFull
            characterAnimator = starterAnim.getOrNull()
        } else {
            val err = starterAnim.exceptionOrNull()
            if (err != null) {
                Log.e(TAG, "Starter player animator failed; using static fallback", err)
                startupGuard?.recordCaughtError("renderer:player_animator", err)
            }
            characterAnimator = null
            syncStaticPlayerTransform(
                eng = eng,
                scn = scn,
                posX = characterController.posX,
                posY = characterController.posY,
                posZ = characterController.posZ,
                yawDegrees = characterController.yawDegrees,
                visible = !hideFull,
            )
        }
    }

    private fun configurePlayerShadows(eng: Engine, asset: FilamentAsset) {
        val rm = eng.renderableManager
        for (entity in asset.renderableEntities) {
            val ri = rm.getInstance(entity)
            if (ri != 0) {
                rm.setCastShadows(ri, true)
                rm.setReceiveShadows(ri, true)
            }
        }
    }

    private fun bindPlayerAsset(
        eng: Engine,
        scn: Scene,
        asset: FilamentAsset,
        loadedCustom: Boolean,
        hideFull: Boolean,
    ): CharacterAnimator {
        configurePlayerShadows(eng, asset)
        val norm = if (loadedCustom) {
            val override = customCharacterRepo.overrideForSlot(CharacterSlotId.PLAYER)
            val box = asset.boundingBox
            val c = box.center
            val h = box.halfExtent
            val targetHeight = CharacterSlotCatalog.byId(CharacterSlotId.PLAYER)?.targetHeightMeters
                ?: VillageConstants.PLAYER_HEIGHT
            CharacterRigNormalizer.computeFromBounds(
                centerX = c[0],
                centerY = c[1],
                centerZ = c[2],
                halfX = h[0],
                halfY = h[1],
                halfZ = h[2],
                targetHeightMeters = targetHeight,
                heightMultiplier = override?.heightMultiplier ?: 1.0f,
                yawOffsetDeg = (override?.yawOffsetDeg ?: 0).toFloat(),
            )
        } else {
            RigNormalization.IDENTITY
        }
        val anim = CharacterAnimator(
            engine = eng,
            asset = asset,
            normalization = norm,
            allowHumanoidFallback = loadedCustom,
        )
        anim.setVisible(scn, !hideFull)
        if (!hideFull) {
            anim.update(
                characterController.posX,
                characterController.posY,
                characterController.posZ,
                characterController.yawDegrees,
                CharacterAnimState(0f, 0f, characterController.isGrounded, 0f, 0f),
                dtSec = 0f,
            )
        }
        return anim
    }

    private fun syncStaticPlayerTransform(
        eng: Engine,
        scn: Scene,
        posX: Float,
        posY: Float,
        posZ: Float,
        yawDegrees: Float,
        visible: Boolean,
    ) {
        val asset = playerAsset ?: return
        if (visible != playerAssetVisible) {
            runCatching {
                if (visible) scn.addEntities(asset.entities) else scn.removeEntities(asset.entities)
            }
            playerAssetVisible = visible
        }
        if (visible) {
            val rootInst = eng.transformManager.getInstance(asset.root)
            if (rootInst != 0) {
                eng.transformManager.setTransform(
                    rootInst,
                    Matrix4Util.trsYaw(posX, posY, posZ, yawDegrees, 1f, matScratch),
                )
            }
        }
    }

    private fun reloadCustomCharactersForNormalMode() {
        runOnEngineThread {
            runCatching {
                val eng = engine ?: return@runCatching
                val scn = scene ?: return@runCatching
                val loader = assetLoader ?: return@runCatching
                if (!isSceneLoaded || safeModeActive) return@runCatching
                if (customCharacterRepo.fileForSlot(CharacterSlotId.PLAYER) != null) {
                    loadPlayerModel(eng, scn, loader, applyInitialSpawn = false)
                }
                val nr = npcRenderer ?: return@runCatching
                var anyNpcReloaded = false
                for (npc in NpcCatalog.allNpcs) {
                    if (customCharacterRepo.fileForSlot(npc.id) != null) {
                        nr.reloadSlot(npc.id)
                        anyNpcReloaded = true
                    }
                }
                if (anyNpcReloaded) {
                    nr.syncFromController(
                        controller = npcController,
                        cameraX = characterController.posX,
                        cameraZ = characterController.posZ,
                        frameTick = frameTick,
                        lodProfile = VillageLodPolicy.profileFor(graphicsQuality),
                        forceAll = true,
                        dtSec = 0f,
                    )
                }
            }.onFailure { t ->
                Log.e(TAG, "Failed to reload custom characters for normal mode", t)
                startupGuard?.recordCaughtError("renderer:reload_custom_normal", t)
            }
        }
    }

    private fun notifyCustomCharacterLoadFailed(slotId: String) {
        mainHandler.post {
            if (!destroyed.get()) {
                onCustomCharacterLoadFailed(slotId)
            }
        }
    }

    private fun runOnEngineThread(block: () -> Unit) {
        if (destroyed.get()) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post {
                if (!destroyed.get()) block()
            }
        }
    }

    private fun pickNextWeather(): WeatherType =
        SeasonCalendar.pickWeather(currentSeason(), Random.nextInt(100))

    private fun startLoop() {
        choreographer.removeFrameCallback(this)
        choreographer.postFrameCallback(this)
    }

    private fun emitHudSnapshot() {
        onHudUpdated(
            SimulationHudSnapshot(
                posX = characterController.posX,
                posY = characterController.posY,
                posZ = characterController.posZ,
                yawDegrees = characterController.yawDegrees,
                currentDay = currentDay,
                timeOfDayMinutes = timeOfDayMinutes,
                weather = weather,
                weatherDurationLeftMinutes = weatherDurationLeft,
                totalElapsedGameMinutes = totalElapsedGameMinutes,
                nearbyInteractable = currentInteractable,
                nearbyNpcId = currentNearbyNpcId,
                isRunning = input.isRunToggled,
                isGrounded = characterController.isGrounded || boatController.isBoating || motorbikeController.isRiding,
                isBoating = boatController.isBoating,
                activeCameraMode = cameraController.mode,
                fpsEstimate = lastFps,
                targetedSubCell = currentTargetedSubCell,
                canCastFishingRod = currentCanCastFishingRod,
                isRidingBike = motorbikeController.isRiding,
                isNearBike = currentIsNearBike,
                bikeSpeedKmh = motorbikeController.speedKmh,
                bikeGear = motorbikeController.gear,
                bikeHeadlightOn = motorbikeController.headlightOn,
                bikeOdometerMeters = motorbikeController.odometerMeters,
                bikeX = motorbikeController.x,
                bikeZ = motorbikeController.z,
                fuelPercent = motorbikeController.fuelPercent,
                isNearPondBoat = currentIsNearPondBoat,
                isNearCanalBoat = currentIsNearCanalBoat,
                isBoatingCanal = boatController.isBoatingCanal,
                isSittingOnBench = benchSeatController.isSitting,
                nearbyLockedGateZoneId = currentNearbyLockedGateZoneId,
                npcDots = buildList(npcController.count + workerController.count) {
                    for (i in 0 until npcController.count) {
                        val nx = npcController.posX[i]
                        val nz = npcController.posZ[i]
                        if (nx.isFinite() && nz.isFinite()) {
                            val def = npcController.npcs[i]
                            add(MinimapNpcDot(id = def.id, x = nx, z = nz, isStationary = def.isStationary))
                        }
                    }
                    for (i in 0 until workerController.count) {
                        if (!workerController.isVisible[i]) continue
                        val wx = workerController.posX[i]
                        val wz = workerController.posZ[i]
                        if (wx.isFinite() && wz.isFinite()) {
                            add(
                                MinimapNpcDot(
                                    id = workerController.workerIds[i],
                                    x = wx,
                                    z = wz,
                                    isStationary = false,
                                    isWorker = true,
                                )
                            )
                        }
                    }
                },
            )
        )
    }

    fun destroy() {
        if (!destroyed.compareAndSet(false, true)) return
        isResumed = false
        ioScope.cancel()
        cancelCameraShowcaseImmediate()
        choreographer.removeFrameCallback(this)
        mainHandler.removeCallbacksAndMessages(null)
        if (!startupMarkedHealthy) {
            startupGuard?.markCleanPause()
        }
        val eng = engine ?: run {
            runCatching { displayHelper?.detach() }
            displayHelper = null
            runCatching { uiHelper.detach() }
            return
        }
        val scn = scene
        runCatching { displayHelper?.detach() }
        displayHelper = null
        runCatching { uiHelper.detach() }
        attachedSurfaceRef = null
        swayNodes.clear()
        waterAsset = null
        wettableMaterials.clear()
        playerAsset = null
        playerAssetVisible = true
        isPlayerCustomLoaded = false
        hasAppliedSh = false
        sunCastsShadows = false
        sunHighShadows = false
        colorGradingQuality = null
        if (scn != null) {
            runCatching { motorbikeRenderer?.destroy() }
            runCatching { trafficRenderer?.destroy() }
            runCatching { melaRenderer?.destroy() }
            runCatching { petRenderer?.destroy() }
            runCatching { celestialRenderer?.destroy() }
            runCatching { particleRenderer?.destroy() }
            runCatching { dressingRenderer?.destroy() }
            runCatching { lodManager?.clear() }
            assetLoader?.destroy(scn)
            if (sunEntity != 0) runCatching { scn.removeEntity(sunEntity) }
            runCatching { scn.indirectLight = null }
            runCatching { scn.skybox = null }
        }
        audioManager.stopBikeEngine()
        motorbikeRenderer = null
        trafficRenderer = null
        melaRenderer = null
        petRenderer = null
        celestialRenderer = null
        particleRenderer = null
        dressingRenderer = null
        npcRenderer = null
        workerRenderer = null
        expansionWorldRenderer?.destroy()
        expansionWorldRenderer = null
        runCatching { manifestationRenderer?.destroy() }
        manifestationRenderer = null
        lodManager = null
        assetLoader = null
        farmPlotRenderer = null
        buildingRenderer = null
        animalAndFishRenderer = null
        characterAnimator = null
        heldToolRenderer = null
        liveFishingRenderer = null
        liveFishingEngine.reset()
        rainAsset = null
        if (sunEntity != 0) {
            runCatching { eng.destroyEntity(sunEntity) }
            runCatching { EntityManager.get().destroy(sunEntity) }
            sunEntity = 0
        }
        indirectLight?.let { runCatching { eng.destroyIndirectLight(it) } }
        indirectLight = null
        skybox?.let { runCatching { eng.destroySkybox(it) } }
        skybox = null
        camera?.let { cam ->
            val camEntity = cam.entity
            runCatching { eng.destroyCameraComponent(camEntity) }
            runCatching { EntityManager.get().destroy(camEntity) }
        }
        camera = null
        view?.let { runCatching { it.colorGrading = null } }
        colorGrading?.let { runCatching { eng.destroyColorGrading(it) } }
        colorGrading = null
        view?.let { runCatching { eng.destroyView(it) } }
        view = null
        scn?.let { runCatching { eng.destroyScene(it) } }
        scene = null
        renderer?.let { runCatching { eng.destroyRenderer(it) } }
        renderer = null
        swapChain?.let { runCatching { eng.destroySwapChain(it) } }
        swapChain = null
        runCatching { eng.destroy() }
        engine = null
    }

    companion object {
        private const val TAG = "FilamentVillageEngine"
        private const val GLES_3_0_VERSION = 0x00030000
        const val BASELINE_FRAMES_BEFORE_ENHANCE = 3
        const val ENHANCED_FRAMES_BEFORE_HEALTHY = 5
        private const val MAX_WAIT_FOR_SETTINGS_FRAMES = 30
        private val nativeInitLock = Any()
        @Volatile
        private var nativeInitialized = false

        /**
         * Ordered 10-stage Main-Thread upload schedule executed one stage per Choreographer frame
         * after background I/O prefetch completes at 0.25f.
         */
        val LOAD_STAGES: List<Pair<SceneLoadStage, Float>> = listOf(
            SceneLoadStage.TERRAIN to 0.33f,
            SceneLoadStage.HOMESTEAD to 0.42f,
            SceneLoadStage.BUILDINGS to 0.50f,
            SceneLoadStage.FARMLAND to 0.60f,
            SceneLoadStage.FOLIAGE to 0.68f,
            SceneLoadStage.TREES to 0.76f,
            SceneLoadStage.ANIMALS to 0.84f,
            SceneLoadStage.DRESSING to 0.90f,
            SceneLoadStage.CHARACTERS to 0.96f,
            SceneLoadStage.FINALIZING to 1.00f,
        )

        fun hasOpenGlEs3(context: Context): Boolean {
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return true
            val reqVersion = activityManager.deviceConfigurationInfo?.reqGlEsVersion ?: return true
            return reqVersion == 0 || reqVersion >= GLES_3_0_VERSION
        }

        fun ensureNativeInit() {
            if (nativeInitialized) return
            synchronized(nativeInitLock) {
                if (nativeInitialized) return
                Filament.init()
                Gltfio.init()
                nativeInitialized = true
            }
        }
    }
}
