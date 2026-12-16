package com.example.engine.render

import android.app.ActivityManager
import android.content.Context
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
import com.example.data.db.BuildingEntity
import com.example.data.db.CameraMode
import com.example.data.db.CropPlotEntity
import com.example.data.db.GraphicsQuality
import com.example.data.db.WeatherType
import com.example.domain.BuildingIds
import com.example.domain.InteractableType
import com.example.domain.InteractableZone
import com.example.domain.LoadedSaveSnapshot
import com.example.domain.NpcCatalog
import com.example.domain.SaveStatePayload
import com.example.domain.SceneLoadStage
import com.example.domain.SimulationHudSnapshot
import com.example.domain.VillageConstants
import com.example.engine.atmosphere.AtmosphereController
import com.example.engine.atmosphere.AtmosphereLighting
import com.example.engine.camera.CameraController
import com.example.engine.character.CharacterController
import com.example.engine.character.NpcSimulationController
import com.example.engine.input.TouchInputState
import com.example.engine.world.AabbCollider
import com.example.engine.world.GroundSurface
import com.example.engine.world.ModelPlacement
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import com.google.android.filament.Camera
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
import com.google.android.filament.utils.Utils
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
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
) : Choreographer.FrameCallback {

    private val appContext = context.applicationContext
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
    private var sunHighShadows: Boolean = false
    private var indirectLight: IndirectLight? = null
    private var skybox: Skybox? = null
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
    private var dressingRenderer: VillageDressingRenderer? = null
    private var activeColliders: List<AabbCollider> = VillageLayout.staticColliders

    private val wettableMaterials = mutableListOf<MaterialInstance>()
    private var lastAppliedWetness = -1f

    private val characterController = CharacterController()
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
    private var isResumed: Boolean = false
    private val destroyed = AtomicBoolean(false)
    private val errorReported = AtomicBoolean(false)
    private var prefetchComplete: Boolean = false
    private var isSceneLoaded: Boolean = false
    private var nextLoadStageIndex: Int = 0
    private var hasAppliedSave: Boolean = false
    private var graphicsQuality: GraphicsQuality = GraphicsQuality.MEDIUM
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

    private val lookScratch = FloatArray(2)
    private val matScratch = FloatArray(16)
    private val fogScratch = View.FogOptions()
    private val fogColorScratch = FloatArray(3)
    private val clearScratch = Renderer.ClearOptions()

    fun attach(surfaceView: SurfaceView) {
        if (engine != null || destroyed.get()) return
        if (!hasOpenGlEs3(appContext)) {
            Log.e(TAG, "Device does not report OpenGL ES 3.0 support")
            val shouldReport = errorReported.compareAndSet(false, true)
            destroy()
            if (shouldReport) {
                onError("OpenGL ES 3.0 is required", true)
            }
            return
        }
        try {
            onLoadProgress(0.05f, SceneLoadStage.PREPARING)
            ensureNativeInit()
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

            displayHelper = DisplayHelper(appContext)

            setupLighting(eng, scn)
            assetLoader = VillageAssetLoader(eng, appContext.assets)
            lodManager = SceneLodManager(eng, scn)
            GraphicsProfileApplier.apply(graphicsQuality, eng, vw, sunEntity)
            applyAtmosphere(AtmosphereController.evaluate(timeOfDayMinutes, weather), force = true)

            uiHelper.renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    if (destroyed.get() || engine !== eng) return
                    try {
                        swapChain?.let { eng.destroySwapChain(it) }
                        swapChain = eng.createSwapChain(surface)
                        surfaceView.display?.let { display ->
                            displayHelper?.attach(ren, display)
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
        audioManager.onResume()
        if (engine != null && (prefetchComplete || isSceneLoaded)) {
            startLoop()
        }
    }

    fun onPause() {
        isResumed = false
        choreographer.removeFrameCallback(this)
        input.clearTransient()
        audioManager.pauseAll()
    }

    fun setMenuMode() {
        isGameplayActive = false
        isPaused = false
        activeTalkNpcId = null
        currentInteractable = null
        currentNearbyNpcId = null
        input.clearTransient()
        cameraController.setMenuOrbit(true)
        farmPlotRenderer?.setHighlightedPlot(null)
        emitHudSnapshot()
    }

    fun setActiveTalkNpc(npcId: String?) {
        activeTalkNpcId = npcId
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
        if (characterController.resolveAgainstColliders(activeColliders) && isGameplayActive) {
            emitHudSnapshot()
        }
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

    fun playInteractAnimation() {
        characterController.triggerInteractAnimation()
    }

    fun setPaused(paused: Boolean) {
        isPaused = paused
        if (paused) input.clearTransient()
    }

    fun applyLoadedSave(snapshot: LoadedSaveSnapshot, enterGameplay: Boolean) {
        currentDay = snapshot.world.currentDay.coerceAtLeast(1)
        timeOfDayMinutes = ((snapshot.world.timeOfDayMinutes % 1440f) + 1440f) % 1440f
        weather = snapshot.world.weather
        weatherDurationLeft = snapshot.world.weatherDurationLeftMinutes.coerceAtLeast(15f)
        totalElapsedGameMinutes = snapshot.world.totalElapsedGameMinutes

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
        dressingRenderer?.step(0f, timeOfDayMinutes, weather, isPaused = false, forceLighting = true)

        if (enterGameplay) {
            isGameplayActive = true
            isPaused = false
            cameraController.setMenuOrbit(false)
        }
        applyAtmosphere(AtmosphereController.evaluate(timeOfDayMinutes, weather), force = true)
        emitHudSnapshot()
    }

    fun applyGraphicsQuality(quality: GraphicsQuality) {
        graphicsQuality = quality
        val eng = engine ?: return
        val scn = scene ?: return
        val vw = view ?: return
        val lod = VillageLodPolicy.profileFor(quality)
        val wantHighShadows = quality == GraphicsQuality.HIGH
        if (quality != GraphicsQuality.LOW && wantHighShadows != sunHighShadows) {
            buildSunLight(eng, scn, quality)
        }
        if (sunEntity != 0) {
            GraphicsProfileApplier.apply(quality, eng, vw, sunEntity)
        }
        updateCameraProjection()
        dressingRenderer?.applyLodProfile(lod)
        dressingRenderer?.step(0f, timeOfDayMinutes, weather, isPaused, forceLighting = true)
        lodManager?.update(0f, characterController.posX, characterController.posZ, quality, force = true)
        applyAtmosphere(AtmosphereController.evaluate(timeOfDayMinutes, weather), force = true)
    }

    private fun updateCameraProjection() {
        val cam = camera ?: return
        if (lastViewportAspect <= 0.0) return
        val farClip = VillageLodPolicy.profileFor(graphicsQuality).cameraFarClip.toDouble()
        cam.setProjection(58.0, lastViewportAspect, 0.15, farClip, Camera.Fov.VERTICAL)
    }

    fun setCameraMode(mode: CameraMode, animate: Boolean = true) {
        cameraController.setCameraMode(mode, animate)
        emitHudSnapshot()
    }

    fun setThirdPersonDistance(distance: Float) {
        cameraController.setDistance(distance)
    }

    fun cycleWeather(): WeatherType {
        weather = when (weather) {
            WeatherType.SUNNY -> WeatherType.CLOUDY
            WeatherType.CLOUDY -> WeatherType.RAINY
            WeatherType.RAINY -> WeatherType.SUNNY
        }
        weatherDurationLeft = 210f
        worldDirty = true
        applyAtmosphere(AtmosphereController.evaluate(timeOfDayMinutes, weather), force = true)
        dressingRenderer?.step(0f, timeOfDayMinutes, weather, isPaused, forceLighting = true)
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
        applyAtmosphere(AtmosphereController.evaluate(timeOfDayMinutes, weather), force = true)
        dressingRenderer?.step(0f, timeOfDayMinutes, weather, isPaused, forceLighting = true)
        emitHudSnapshot()
    }

    fun hasDirtyState(): Boolean = characterController.isDirty || worldDirty

    fun captureSavePayload(): SaveStatePayload = SaveStatePayload(
        posX = characterController.posX,
        posY = characterController.posY,
        posZ = characterController.posZ,
        yawDegrees = characterController.yawDegrees,
        currentDay = currentDay,
        timeOfDayMinutes = timeOfDayMinutes,
        weather = weather,
        weatherDurationLeftMinutes = weatherDurationLeft,
        totalElapsedGameMinutes = totalElapsedGameMinutes,
    )

    fun markSaved() {
        characterController.clearDirty()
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

        val canSimulate = isGameplayActive && !isPaused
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
            if (lookScratch[0] != 0f || lookScratch[1] != 0f) {
                cameraController.applyLookDelta(lookScratch[0], lookScratch[1])
            }
        } else {
            input.consumeLookDelta(lookScratch)
        }

        val animState = characterController.update(
            dt = dt,
            input = input,
            cameraYawDegrees = cameraController.yawDegrees,
            cameraMode = cameraController.mode,
            canMove = canSimulate,
            colliders = activeColliders,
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

        val pose = cameraController.update(
            dt = dt,
            playerX = characterController.posX,
            playerY = characterController.posY,
            playerZ = characterController.posZ,
            colliders = activeColliders,
        )
        cam.lookAt(
            pose.eyeX.toDouble(),
            pose.eyeY.toDouble(),
            pose.eyeZ.toDouble(),
            pose.targetX.toDouble(),
            pose.targetY.toDouble(),
            pose.targetZ.toDouble(),
            0.0,
            1.0,
            0.0,
        )

        characterAnimator?.let { anim ->
            anim.setVisible(scn, !pose.hideFullCharacter)
            if (!pose.hideFullCharacter) {
                anim.update(
                    characterController.posX,
                    characterController.posY,
                    characterController.posZ,
                    characterController.yawDegrees,
                    animState,
                )
            }
        }

        frameTick += 1
        val lodProfile = VillageLodPolicy.profileFor(graphicsQuality)
        npcController.step(
            dt = dt,
            playerX = characterController.posX,
            playerZ = characterController.posZ,
            activeTalkNpcId = activeTalkNpcId,
            isPaused = isPaused,
            isRaining = weather == WeatherType.RAINY,
            colliders = activeColliders,
        )
        if (!isPaused || activeTalkNpcId != null) {
            npcRenderer?.syncFromController(
                controller = npcController,
                cameraX = pose.eyeX,
                cameraZ = pose.eyeZ,
                frameTick = frameTick,
                lodProfile = lodProfile,
                forceAll = activeTalkNpcId != null,
            )
        }
        if (!isPaused) {
            animalAndFishRenderer?.stepAnimation(dt, pose.eyeX, pose.eyeZ, frameTick, lodProfile)
        }
        dressingRenderer?.step(dt, timeOfDayMinutes, weather, isPaused)
        lodManager?.update(dt, pose.eyeX, pose.eyeZ, graphicsQuality)

        val lighting = AtmosphereController.evaluate(timeOfDayMinutes, weather)
        applyAtmosphere(lighting, force = false)
        updateRain(eng, scn, dt, lighting.isRaining, pose.eyeX, pose.eyeY, pose.eyeZ)
        audioManager.updateAmbience(dt, timeOfDayMinutes, weather)
        if (!isPaused) {
            ambientAnimalScheduler.step(
                dtSeconds = dt,
                timeOfDayMinutes = timeOfDayMinutes,
                weather = weather,
                listenerX = pose.eyeX,
                listenerZ = pose.eyeZ,
                onEmit = onAmbientAnimalCue,
            )
        }

        if (canSimulate) {
            val zone = characterController.findNearestInteractable()
            val walkNpcId = npcController.findNearestWalkingNpcId(
                characterController.posX,
                characterController.posZ,
                characterController.yawDegrees,
            )
            currentNearbyNpcId = walkNpcId ?: NpcCatalog.byLinkedInteractableId(zone?.id)?.id
            currentInteractable = when {
                zone != null -> zone
                walkNpcId != null -> npcInteractZones[walkNpcId]
                else -> null
            }
            farmPlotRenderer?.setHighlightedPlot(currentInteractable?.plotId)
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
            if (!isGameplayActive) {
                currentInteractable = null
                currentNearbyNpcId = null
                farmPlotRenderer?.setHighlightedPlot(null)
            }
        }

        fpsFrames += 1
        fpsTimer += dt
        if (fpsTimer >= 1.0f) {
            lastFps = (fpsFrames / fpsTimer).toInt()
            fpsFrames = 0
            fpsTimer = 0f
        }

        hudEmitAccumulator += dt
        if (hudEmitAccumulator >= 0.16f) {
            hudEmitAccumulator = 0f
            emitHudSnapshot()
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
            }
        } catch (t: Throwable) {
            failAndCleanup("renderFrame", t)
        }
    }

    private fun buildSunLight(eng: Engine, scn: Scene, quality: GraphicsQuality) {
        if (sunEntity != 0) {
            runCatching { scn.removeEntity(sunEntity) }
            runCatching { eng.destroyEntity(sunEntity) }
            runCatching { EntityManager.get().destroy(sunEntity) }
            sunEntity = 0
        }
        sunHighShadows = quality == GraphicsQuality.HIGH
        sunEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.94f, 0.84f)
            .intensity(96_000f)
            .direction(-0.45f, -0.78f, -0.35f)
            .castShadows(quality != GraphicsQuality.LOW)
            .shadowOptions(GraphicsProfileApplier.shadowOptionsFor(quality))
            .build(eng, sunEntity)
        scn.addEntity(sunEntity)
    }

    private fun setupLighting(eng: Engine, scn: Scene) {
        buildSunLight(eng, scn, graphicsQuality)

        // 3-band spherical harmonics ambient irradiance (warm sky top, lush neutral-olive ground bounce)
        val sh = floatArrayOf(
            0.78f, 0.80f, 0.82f,
            0.00f, 0.00f, 0.00f,
            0.22f, 0.25f, 0.30f,
            0.00f, 0.00f, 0.00f,
            0.00f, 0.00f, 0.00f,
            0.00f, 0.00f, 0.00f,
            0.04f, 0.04f, 0.05f,
            0.00f, 0.00f, 0.00f,
            0.00f, 0.00f, 0.00f,
        )
        indirectLight = IndirectLight.Builder()
            .irradiance(3, sh)
            .intensity(34_000f)
            .build(eng)
        scn.indirectLight = indirectLight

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
        indirectLight?.intensity = lighting.ambientIntensity

        // Gentle eye-adaptation at dusk/night so the rural village stays readable
        val iso = if (lighting.sunIntensityLux < 20_000f) 240f else if (lighting.isRaining) 135f else 100f
        cam.setExposure(16f, 1f / 125f, iso)

        // Update skybox clear color when noticeably changed
        if (force || isGameplayActive) {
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

        // Rain visibly lowers roughness & slightly darkens wettable roads/soil
        if (abs(lighting.wetnessFactor - lastAppliedWetness) > 0.08f) {
            lastAppliedWetness = lighting.wetnessFactor
            val rough = 0.92f - lighting.wetnessFactor * 0.56f
            val tint = 1.0f - lighting.wetnessFactor * 0.24f
            for (mi in wettableMaterials) {
                runCatching {
                    mi.setParameter("roughnessFactor", rough)
                    mi.setParameter("baseColorFactor", tint, tint * 0.99f, tint * 0.97f, 1.0f)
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
                    // Weathered matte oxidized zinc roof: avoids dark metallic look without cmgen KTX cubemap
                    runCatching {
                        mi.setParameter("metallicFactor", 0.24f)
                        mi.setParameter("roughnessFactor", 0.50f)
                    }
                }
                if (matName.contains("mud_path") || matName.contains("courtyard") ||
                    matName.contains("brick_road") || matName.contains("furrow_soil")
                ) {
                    wettableMaterials.add(mi)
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

        when (stage) {
            SceneLoadStage.PREPARING -> Unit
            SceneLoadStage.TERRAIN -> {
                // Core terrain, roads, water, bridge, ghat (5 GLBs)
                placeSingle(eng, scn, loader, "models/environment/village_terrain.glb", 0f, 0f, y = 0f, cast = false, receive = true)
                placeSingle(eng, scn, loader, "models/environment/village_roads.glb", 0f, 0f, y = 0f, cast = false, receive = true)
                placeSingle(eng, scn, loader, "models/environment/village_water.glb", 0f, 0f, y = 0f, cast = false, receive = false)
                placeSingle(eng, scn, loader, "models/environment/pond_ghat.glb", VillageTerrainMath.GHAT_X, VillageTerrainMath.GHAT_Z, y = 0.0f)
                placeSingle(eng, scn, loader, "models/environment/bamboo_bridge.glb", VillageTerrainMath.BRIDGE_CENTER_X, VillageTerrainMath.BRIDGE_CENTER_Z, y = 0.04f)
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
                placeInstanced(eng, scn, loader, lod, "models/environment/paddy_field.glb", VillageLayout.paddyFieldPlacements, cast = false, receive = true)
                placeInstanced(eng, scn, loader, lod, "models/environment/bamboo_fence.glb", VillageLayout.fencePlacements, cast = true, receive = true, lodTier = LodTier.MEDIUM_PROP, shadowLod = true)
                placeInstanced(eng, scn, loader, lod, "models/environment/signpost.glb", VillageLayout.signpostPlacements, cast = true, receive = true, lodTier = LodTier.FINE_PROP)
                placeInstanced(eng, scn, loader, lod, "models/vegetation/bush.glb", VillageLayout.bushes, cast = false, receive = true, lodTier = LodTier.BUSH)
                placeInstanced(eng, scn, loader, lod, "models/trees/bamboo_grove.glb", VillageLayout.bambooGroves, shadowLod = true)
            }
            SceneLoadStage.TREES -> {
                // Native Bangladeshi instanced canopy trees (4 GLBs)
                placeInstanced(eng, scn, loader, lod, "models/trees/coconut_tree.glb", VillageLayout.coconutTrees, shadowLod = true)
                placeInstanced(eng, scn, loader, lod, "models/trees/betel_nut_tree.glb", VillageLayout.betelNutTrees, shadowLod = true)
                placeInstanced(eng, scn, loader, lod, "models/trees/banana_tree.glb", VillageLayout.bananaTrees, shadowLod = true)
                placeInstanced(eng, scn, loader, lod, "models/trees/shade_tree.glb", VillageLayout.shadeTrees, shadowLod = true)
            }
            SceneLoadStage.ANIMALS -> {
                // Pooled roaming poultry, cows, and swimming pond fish (4 GLBs)
                animalAndFishRenderer = AnimalAndFishRenderer(eng, scn, loader).also { afr ->
                    pendingAnimals?.let { afr.syncAnimals(it) }
                }
            }
            SceneLoadStage.DRESSING -> {
                // Rural dressing props, bobbing dingi boats, hanging lantern posts, and dusk-to-dawn window glow (8 GLBs)
                val initialLodProfile = VillageLodPolicy.profileFor(graphicsQuality)
                val initialMainHouseLevel = pendingBuildings
                    ?.firstOrNull { it.buildingId == BuildingIds.MAIN_HOUSE }
                    ?.upgradeLevel
                    ?: 1
                dressingRenderer = VillageDressingRenderer(eng, scn, loader, lod).also { dr ->
                    dr.applyLodProfile(initialLodProfile)
                    dr.setMainHouseLevel(initialMainHouseLevel)
                    dr.step(0f, timeOfDayMinutes, weather, isPaused = false, forceLighting = true)
                }
            }
            SceneLoadStage.CHARACTERS -> {
                // Rain streak overlay, playable villager, and 5 villager NPCs (7 GLBs)
                rainAsset = loader.loadSingle("models/environment/rain_sheet.glb", scn)?.also {
                    configureAssetShadows(eng, it, cast = false, receive = false)
                    scn.removeEntities(it.entities)
                    rainVisible = false
                }
                loader.loadSingle("models/characters/player_villager.glb", scn)?.let { playerAsset ->
                    configureAssetShadows(eng, playerAsset, cast = true, receive = true)
                    characterAnimator = CharacterAnimator(eng, playerAsset).also { anim ->
                        if (!hasAppliedSave) {
                            characterController.teleport(
                                VillageConstants.SPAWN_X,
                                VillageConstants.SPAWN_Y,
                                VillageConstants.SPAWN_Z,
                                VillageConstants.SPAWN_YAW_DEGREES,
                            )
                        }
                        characterController.resolveAgainstColliders(activeColliders)
                        anim.update(
                            characterController.posX,
                            characterController.posY,
                            characterController.posZ,
                            characterController.yawDegrees,
                            com.example.engine.character.CharacterAnimState(0f, 0f, true, 0f, 0f),
                        )
                    }
                }
                npcController.resetToHome()
                val lodProfile = VillageLodPolicy.profileFor(graphicsQuality)
                npcRenderer = NpcRenderer(eng, scn, loader).also { nr ->
                    nr.syncFromController(
                        controller = npcController,
                        cameraX = characterController.posX,
                        cameraZ = characterController.posZ,
                        frameTick = frameTick,
                        lodProfile = lodProfile,
                        forceAll = true,
                    )
                }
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
                lastAppliedWetness = -1f
                applyGraphicsQuality(graphicsQuality)
                loader.releaseStagingMemory()
                isSceneLoaded = true
                lastFrameNanos = 0L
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

    private fun pickNextWeather(): WeatherType {
        val roll = Random.nextInt(100)
        return when {
            roll < 58 -> WeatherType.SUNNY
            roll < 84 -> WeatherType.CLOUDY
            else -> WeatherType.RAINY
        }
    }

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
                isGrounded = characterController.isGrounded,
                activeCameraMode = cameraController.mode,
                fpsEstimate = lastFps,
            )
        )
    }

    fun destroy() {
        if (!destroyed.compareAndSet(false, true)) return
        isResumed = false
        ioScope.cancel()
        choreographer.removeFrameCallback(this)
        mainHandler.removeCallbacksAndMessages(null)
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
        wettableMaterials.clear()
        if (scn != null) {
            runCatching { dressingRenderer?.destroy() }
            runCatching { lodManager?.clear() }
            assetLoader?.destroy(scn)
            if (sunEntity != 0) runCatching { scn.removeEntity(sunEntity) }
            runCatching { scn.indirectLight = null }
            runCatching { scn.skybox = null }
        }
        dressingRenderer = null
        npcRenderer = null
        lodManager = null
        assetLoader = null
        farmPlotRenderer = null
        buildingRenderer = null
        animalAndFishRenderer = null
        characterAnimator = null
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
                Utils.init()
                nativeInitialized = true
            }
        }
    }
}
