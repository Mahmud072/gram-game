package com.example.engine.render

import android.content.Context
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
    private val onReady: () -> Unit,
    private val onError: (String) -> Unit,
    private val onHudUpdated: (SimulationHudSnapshot) -> Unit,
    private val onInteractTriggered: (InteractableZone) -> Unit,
) : Choreographer.FrameCallback {

    private val appContext = context.applicationContext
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
    private var isDestroyed: Boolean = false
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
    private val clearScratch = Renderer.ClearOptions()

    fun attach(surfaceView: SurfaceView) {
        if (engine != null || isDestroyed) return
        try {
            ensureNativeInit()
            val eng = Engine.create()
            val ren = eng.createRenderer()
            val scn = eng.createScene()
            val vw = eng.createView()
            val cam = eng.createCamera(eng.entityManager.create())

            cam.setExposure(16f, 1f / 125f, 100f)
            vw.camera = cam
            vw.scene = scn
            vw.isPostProcessingEnabled = true
            clearScratch.clear = true
            ren.clearOptions = clearScratch

            engine = eng
            renderer = ren
            scene = scn
            view = vw
            camera = cam
            displayHelper = DisplayHelper(surfaceView.context)

            setupLighting(eng, scn)
            loadVillageScene(eng, scn)
            GraphicsProfileApplier.apply(graphicsQuality, eng, vw, sunEntity)
            applyAtmosphere(AtmosphereController.evaluate(timeOfDayMinutes, weather), force = true)

            uiHelper.renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    swapChain?.let { eng.destroySwapChain(it) }
                    swapChain = eng.createSwapChain(surface)
                    displayHelper?.attach(ren, surfaceView.display)
                }

                override fun onDetachedFromSurface() {
                    displayHelper?.detach()
                    swapChain?.let {
                        eng.destroySwapChain(it)
                        eng.flushAndWait()
                    }
                    swapChain = null
                }

                override fun onResized(width: Int, height: Int) {
                    if (width <= 0 || height <= 0) return
                    vw.viewport = Viewport(0, 0, width, height)
                    lastViewportAspect = width.toDouble() / height.toDouble()
                    updateCameraProjection()
                }
            }
            uiHelper.attachTo(surfaceView)
            if (isResumed) {
                startLoop()
            }
            onReady()
            emitHudSnapshot()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to initialize Filament 3D engine", t)
            onError(t.message ?: "OpenGL ES 3.0 / Filament initialization failed")
        }
    }

    fun onResume() {
        isResumed = true
        lastFrameNanos = 0L
        audioManager.onResume()
        if (engine != null && !isDestroyed) {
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
        if (!isResumed || isDestroyed) return
        choreographer.postFrameCallback(this)

        val dt = if (lastFrameNanos == 0L) {
            1f / 60f
        } else {
            ((frameTimeNanos - lastFrameNanos) * 1e-9).toFloat().coerceIn(0.001f, 0.05f)
        }
        lastFrameNanos = frameTimeNanos

        stepSimulation(dt)
        renderFrame(frameTimeNanos)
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
        if (!uiHelper.isReadyToRender) return
        val sc = swapChain ?: return
        val ren = renderer ?: return
        val vw = view ?: return
        if (ren.beginFrame(sc, frameTimeNanos)) {
            ren.render(vw)
            ren.endFrame()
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
            fogScratch.color = floatArrayOf(lighting.fogR, lighting.fogG, lighting.fogB)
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

    private fun loadVillageScene(eng: Engine, scn: Scene) {
        val loader = VillageAssetLoader(eng, appContext.assets)
        assetLoader = loader
        val lod = SceneLodManager(eng, scn)
        lodManager = lod
        val tm = eng.transformManager
        val rm = eng.renderableManager

        fun configureAssetShadows(
            asset: FilamentAsset,
            cast: Boolean,
            receive: Boolean,
            instances: List<FilamentInstance> = listOfNotNull(asset.instance),
        ) {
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

        fun placeSingle(path: String, x: Float, z: Float, y: Float? = null, yaw: Float = 0f, scale: Float = 1f, cast: Boolean = true, receive: Boolean = true): FilamentAsset? {
            val asset = loader.loadSingle(path, scn) ?: return null
            val py = y ?: VillageTerrainMath.terrainHeight(x, z)
            val ti = tm.getInstance(asset.root)
            if (ti != 0) tm.setTransform(ti, Matrix4Util.trsYaw(x, py, z, yaw, scale, matScratch))
            configureAssetShadows(asset, cast, receive)
            return asset
        }

        fun placeInstanced(
            path: String,
            placements: List<ModelPlacement>,
            cast: Boolean = true,
            receive: Boolean = true,
            lodTier: LodTier? = null,
            shadowLod: Boolean = false,
        ) {
            if (placements.isEmpty()) return
            val (asset, instances) = loader.loadInstanced(path, placements.size, scn) ?: return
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
            configureAssetShadows(asset, cast, receive, instances)
        }

        // Core terrain, roads, water, bridge, ghat
        placeSingle("models/environment/village_terrain.glb", 0f, 0f, y = 0f, cast = false, receive = true)
        placeSingle("models/environment/village_roads.glb", 0f, 0f, y = 0f, cast = false, receive = true)
        placeSingle("models/environment/village_water.glb", 0f, 0f, y = 0f, cast = false, receive = false)
        placeSingle("models/environment/pond_ghat.glb", VillageTerrainMath.GHAT_X, VillageTerrainMath.GHAT_Z, y = 0.0f)
        placeSingle("models/environment/bamboo_bridge.glb", VillageTerrainMath.BRIDGE_CENTER_X, VillageTerrainMath.BRIDGE_CENTER_Z, y = 0.04f)

        // Upgradeable hero house & shelter sites (Main House, Chicken Shelter, Cow Shed)
        buildingRenderer = BuildingRenderer(eng, scn, loader).also { br ->
            pendingBuildings?.let { br.syncBuildings(it) }
        }
        placeSingle("models/buildings/outdoor_kitchen.glb", -10.8f, 24.5f, yaw = 14f)
        placeSingle("models/buildings/mud_house.glb", -20.2f, 26.5f, yaw = 10f)
        placeSingle("models/buildings/mud_house.glb", 14.5f, 30.2f, yaw = -18f)
        placeSingle("models/buildings/brick_house.glb", 24.5f, -31.8f, yaw = 0f)
        placeSingle("models/buildings/tea_stall.glb", 8.2f, -30.2f, yaw = 0f)
        placeSingle("models/buildings/market_stall.glb", 15.2f, -30.2f, yaw = 0f)
        placeSingle("models/buildings/mosque.glb", -0.5f, -34.8f, yaw = 0f)
        placeSingle("models/buildings/school.glb", -17.8f, -32.2f, yaw = 0f)

        // Interactive farmland plot beds, pooled crop growth stages, and selection highlight frame
        farmPlotRenderer = FarmPlotRenderer(eng, scn, loader).also { fpr ->
            fpr.setRaining(weather == WeatherType.RAINY)
            pendingPlots?.let { fpr.syncPlots(it) }
        }
        // Pooled roaming poultry, cows, and swimming pond fish
        animalAndFishRenderer = AnimalAndFishRenderer(eng, scn, loader).also { afr ->
            pendingAnimals?.let { afr.syncAnimals(it) }
        }
        placeInstanced("models/environment/paddy_field.glb", VillageLayout.paddyFieldPlacements, cast = false, receive = true)
        placeInstanced("models/environment/bamboo_fence.glb", VillageLayout.fencePlacements, cast = true, receive = true, lodTier = LodTier.MEDIUM_PROP, shadowLod = true)
        placeInstanced("models/environment/signpost.glb", VillageLayout.signpostPlacements, cast = true, receive = true, lodTier = LodTier.FINE_PROP)

        // Native Bangladeshi instanced trees & vegetation (silhouettes always stay visible; distant shadows scale with LOD)
        placeInstanced("models/trees/coconut_tree.glb", VillageLayout.coconutTrees, shadowLod = true)
        placeInstanced("models/trees/betel_nut_tree.glb", VillageLayout.betelNutTrees, shadowLod = true)
        placeInstanced("models/trees/banana_tree.glb", VillageLayout.bananaTrees, shadowLod = true)
        placeInstanced("models/trees/shade_tree.glb", VillageLayout.shadeTrees, shadowLod = true)
        placeInstanced("models/trees/bamboo_grove.glb", VillageLayout.bambooGroves, shadowLod = true)
        placeInstanced("models/vegetation/bush.glb", VillageLayout.bushes, cast = false, receive = true, lodTier = LodTier.BUSH)

        // Rural dressing props, bobbing dingi boats, hanging lantern posts, and dusk-to-dawn window glow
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

        // Lightweight rain streak overlay (hidden until WeatherType.RAINY)
        rainAsset = loader.loadSingle("models/environment/rain_sheet.glb", scn)?.also {
            configureAssetShadows(it, cast = false, receive = false)
            scn.removeEntities(it.entities)
            rainVisible = false
        }

        // Playable articulated villager character
        loader.loadSingle("models/characters/player_villager.glb", scn)?.let { playerAsset ->
            configureAssetShadows(playerAsset, cast = true, receive = true)
            characterAnimator = CharacterAnimator(eng, playerAsset).also { anim ->
                characterController.teleport(
                    VillageConstants.SPAWN_X,
                    VillageConstants.SPAWN_Y,
                    VillageConstants.SPAWN_Z,
                    VillageConstants.SPAWN_YAW_DEGREES,
                )
                anim.update(
                    characterController.posX,
                    characterController.posY,
                    characterController.posZ,
                    characterController.yawDegrees,
                    com.example.engine.character.CharacterAnimState(0f, 0f, true, 0f, 0f),
                )
            }
        }

        // 5 distinct villager NPCs (2 stationary shopkeepers + 3 strolling neighbors)
        npcController.resetToHome()
        npcRenderer = NpcRenderer(eng, scn, loader).also { nr ->
            nr.syncFromController(
                controller = npcController,
                cameraX = VillageConstants.SPAWN_X,
                cameraZ = VillageConstants.SPAWN_Z,
                frameTick = 0,
                lodProfile = initialLodProfile,
                forceAll = true,
            )
        }
        lod.update(0f, VillageConstants.SPAWN_X, VillageConstants.SPAWN_Z, graphicsQuality, force = true)

        loader.releaseStagingMemory()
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
        if (isDestroyed) return
        isDestroyed = true
        isResumed = false
        choreographer.removeFrameCallback(this)
        val eng = engine ?: return
        val scn = scene
        runCatching { displayHelper?.detach() }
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
        private val nativeInitialized = AtomicBoolean(false)

        fun ensureNativeInit() {
            if (nativeInitialized.compareAndSet(false, true)) {
                Filament.init()
                Gltfio.init()
                Utils.init()
            }
        }
    }
}
