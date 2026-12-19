package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Build
import android.os.SystemClock
import com.example.data.db.WeatherType
import com.example.domain.VillageConstants
import java.util.EnumMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

enum class AudioChannel {
    MUSIC_AMBIENCE,
    SFX,
}

enum class AudioCue(
    val assetFileName: String,
    val channel: AudioChannel,
    val looping: Boolean,
) {
    AMBIENCE_VILLAGE_DAY("ambience_village_day.ogg", AudioChannel.MUSIC_AMBIENCE, true),
    AMBIENCE_VILLAGE_NIGHT("ambience_village_night.ogg", AudioChannel.MUSIC_AMBIENCE, true),
    AMBIENCE_BIRDS("ambience_birds.ogg", AudioChannel.MUSIC_AMBIENCE, true),
    AMBIENCE_WIND("ambience_wind.ogg", AudioChannel.MUSIC_AMBIENCE, true),
    AMBIENCE_RAIN("ambience_rain.ogg", AudioChannel.MUSIC_AMBIENCE, true),
    SFX_FOOTSTEP_GRASS("sfx_footstep_grass.ogg", AudioChannel.SFX, false),
    SFX_FOOTSTEP_MUD("sfx_footstep_mud.ogg", AudioChannel.SFX, false),
    SFX_FOOTSTEP_BRICK("sfx_footstep_brick.ogg", AudioChannel.SFX, false),
    SFX_FOOTSTEP_WOOD("sfx_footstep_wood.ogg", AudioChannel.SFX, false),
    SFX_WATER_SPLASH("sfx_water_splash.ogg", AudioChannel.SFX, false),
    SFX_FARM_DIG("sfx_farm_dig.ogg", AudioChannel.SFX, false),
    SFX_FARM_WATER("sfx_farm_water.ogg", AudioChannel.SFX, false),
    SFX_FARM_HARVEST("sfx_farm_harvest.ogg", AudioChannel.SFX, false),
    SFX_ANIMAL_CHICKEN("sfx_animal_chicken.ogg", AudioChannel.SFX, false),
    SFX_ANIMAL_DUCK("sfx_animal_duck.ogg", AudioChannel.SFX, false),
    SFX_ANIMAL_COW("sfx_animal_cow.ogg", AudioChannel.SFX, false),
    SFX_UI_CLICK("sfx_ui_click.ogg", AudioChannel.SFX, false),
    SFX_BIKE_ENGINE("sfx_bike_engine.ogg", AudioChannel.SFX, true),
    SFX_BIKE_HORN("sfx_bike_horn.ogg", AudioChannel.SFX, false),
    SFX_BIKE_START("sfx_bike_start.ogg", AudioChannel.SFX, false),
    SFX_PADDLE_STROKE("sfx_paddle_stroke.ogg", AudioChannel.SFX, false),
    SFX_FEED_SCATTER("sfx_feed_scatter.ogg", AudioChannel.SFX, false),
    SFX_MILK_POUR("sfx_milk_pour.ogg", AudioChannel.SFX, false),
    SFX_FUEL_REFILL("sfx_fuel_refill.ogg", AudioChannel.SFX, false),
    SFX_RICKSHAW_BELL("sfx_rickshaw_bell.ogg", AudioChannel.SFX, false),
    SFX_WELL_PUMP("sfx_well_pump.ogg", AudioChannel.SFX, false),
    SFX_PET_DOG("sfx_pet_dog.ogg", AudioChannel.SFX, false),
    SFX_PET_CAT("sfx_pet_cat.ogg", AudioChannel.SFX, false),
}

/**
 * Offline native Android audio manager for Amar Gram.
 * Uses [MediaPlayer] (async lazy preparation, looping) for the 5 dynamic ambience layers and
 * [SoundPool] (low-latency 8-stream pool with subtle pitch jitter) for the 12 one-shot SFX cues.
 * Respects lifecycle pause/resume, audio focus, overlay ducking, and fails safely if any asset is
 * missing, replaced with an unreadable file, or executed inside a headless JVM unit test.
 */
class VillageAudioManager(
    context: Context,
    private val enableNativePlayback: Boolean = true,
) {
    private val appContext = context.applicationContext
    private val assetManager = appContext.assets
    private val systemAudioManager: AudioManager? = runCatching {
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }.getOrNull()

    private val availableAssets: Set<String> = runCatching {
        assetManager.list(AUDIO_ASSET_DIR)?.toSet().orEmpty()
    }.getOrDefault(emptySet())

    private val triggeredCounts = ConcurrentHashMap<AudioCue, Int>()
    private val lastPlayedMs = ConcurrentHashMap<AudioCue, Long>()
    private val sfxLock = Any()
    private val ambienceLock = Any()

    private var soundPool: SoundPool? = null
    private val soundIds = EnumMap<AudioCue, Int>(AudioCue::class.java)
    private val loadedSoundIds: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    private val sfxInitialized = AtomicBoolean(false)

    private class AmbienceTrack {
        var player: MediaPlayer? = null
        var isPrepared: Boolean = false
        var isPreparing: Boolean = false
        var failed: Boolean = false
        var currentVolume: Float = 0f
        var appliedVolume: Float = -1f
    }

    private val ambienceTracks = EnumMap<AudioCue, AmbienceTrack>(AudioCue::class.java).apply {
        for (cue in AMBIENCE_CUES) put(cue, AmbienceTrack())
    }

    @Volatile
    var musicVolume: Float = 0.7f
        private set

    @Volatile
    var sfxVolume: Float = 0.85f
        private set

    @Volatile
    var duckMode: AudioDuckMode = AudioDuckMode.NORMAL
        private set

    @Volatile
    private var focusGain: Float = 1.0f

    @Volatile
    private var hasAudioFocus: Boolean = true

    @Volatile
    private var isForeground: Boolean = false

    @Volatile
    private var isReleased: Boolean = false

    @Volatile
    private var lastTimeOfDayMinutes: Float = VillageConstants.STARTING_TIME_MINUTES

    @Volatile
    private var lastWeather: WeatherType = WeatherType.SUNNY

    private var pitchRngState: Int = 0x13579BDF
    private var focusRequest: Any? = null

    private var bikeEngineStreamId: Int = 0
    private var lastEngineRate: Float = -1f
    private var lastEngineVol: Float = -1f
    private var lastEngineUpdateMs: Long = 0L
    private var lastHornMs: Long = 0L

    @Volatile
    var isBikeEnginePlaying: Boolean = false
        private set

    private val gameAudioAttributes: AudioAttributes? by lazy {
        runCatching {
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        }.getOrNull()
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                focusGain = 1.0f
                if (isForeground && !isReleased) {
                    applyAmbienceSnapshot(immediate = false)
                    runCatching { soundPool?.autoResume() }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                hasAudioFocus = true
                focusGain = 0.28f
                applyAmbienceSnapshot(immediate = true)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                focusGain = 0f
                stopBikeEngine()
                pauseAmbiencePlayersOnly()
                runCatching { soundPool?.autoPause() }
            }
        }
    }

    fun updateVolumes(music: Float, sfx: Float) {
        musicVolume = music.coerceIn(0f, 1f)
        sfxVolume = sfx.coerceIn(0f, 1f)
        if (sfxVolume <= SILENCE_THRESHOLD) {
            stopBikeEngine()
        }
        if (isForeground && !isReleased) {
            if (musicVolume > SILENCE_THRESHOLD || sfxVolume > SILENCE_THRESHOLD) {
                requestFocusIfNeeded()
            }
            applyAmbienceSnapshot(immediate = true)
        }
    }

    fun setDuckMode(mode: AudioDuckMode) {
        if (duckMode == mode) return
        duckMode = mode
        if (isForeground && !isReleased) {
            applyAmbienceSnapshot(immediate = false)
        }
    }

    fun isCueAssetPresent(cue: AudioCue): Boolean = availableAssets.contains(cue.assetFileName)

    fun presentCueCount(): Int = AudioCue.entries.count { isCueAssetPresent(it) }

    fun triggeredCount(cue: AudioCue): Int = triggeredCounts[cue] ?: 0

    fun triggerCue(
        cue: AudioCue,
        volumeScale: Float = 1f,
        allowPitchJitter: Boolean = defaultPitchJitterFor(cue),
        pitchMultiplier: Float = 1.0f,
    ) {
        if (isReleased) return
        val baseVol = if (cue.channel == AudioChannel.MUSIC_AMBIENCE) musicVolume else sfxVolume
        val finalVol = (baseVol * volumeScale.coerceIn(0f, 1f)).coerceIn(0f, 1f)
        if (finalVol <= SILENCE_THRESHOLD) return
        if (!isCueAssetPresent(cue)) return

        if (cue == AudioCue.SFX_UI_CLICK) {
            val nowMs = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
            val prevMs = lastPlayedMs[cue] ?: 0L
            if (nowMs > 0L && nowMs - prevMs < UI_CLICK_COOLDOWN_MS) return
            lastPlayedMs[cue] = nowMs
        }

        triggeredCounts.merge(cue, 1, Int::plus)
        if (!enableNativePlayback || cue.channel != AudioChannel.SFX || !hasAudioFocus) return

        ensureSfxPoolInitialized()
        val pool = soundPool ?: return
        val soundId = soundIds[cue] ?: return
        if (!loadedSoundIds.contains(soundId)) return
        val baseRate = if (allowPitchJitter) nextPitchRate() else 1.0f
        val safePitch = if (pitchMultiplier.isFinite() && pitchMultiplier > 0f) pitchMultiplier else 1.0f
        val rate = (baseRate * safePitch).coerceIn(0.5f, 2.0f)
        runCatching {
            pool.play(soundId, finalVol, finalVol, 1, 0, rate)
        }
    }

    fun triggerBikeHorn() {
        if (isReleased) return
        val nowMs = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
        if (lastHornMs > 0L && nowMs > 0L && nowMs - lastHornMs < HORN_COOLDOWN_MS) return
        lastHornMs = nowMs
        triggerCue(
            cue = AudioCue.SFX_BIKE_HORN,
            volumeScale = 0.92f,
            allowPitchJitter = false,
        )
    }

    fun updateBikeEngine(active: Boolean, rpmPitch: Float, volumeScale: Float) {
        val safeScale = if (volumeScale.isFinite()) volumeScale.coerceIn(0f, 1f) else 0f
        val safePitch = if (rpmPitch.isFinite() && rpmPitch > 0f) rpmPitch.coerceIn(0.5f, 2.0f) else 1.0f
        val finalVol = (sfxVolume * safeScale * focusGain).coerceIn(0f, 1f)
        val shouldPlay = active &&
            !isReleased &&
            isForeground &&
            hasAudioFocus &&
            finalVol > SILENCE_THRESHOLD &&
            isCueAssetPresent(AudioCue.SFX_BIKE_ENGINE)

        if (!shouldPlay) {
            stopBikeEngine()
            return
        }

        isBikeEnginePlaying = true
        if (!enableNativePlayback) {
            lastEngineRate = safePitch
            lastEngineVol = finalVol
            return
        }

        ensureSfxPoolInitialized()
        synchronized(sfxLock) {
            val pool = soundPool ?: return
            val soundId = soundIds[AudioCue.SFX_BIKE_ENGINE] ?: return
            if (!loadedSoundIds.contains(soundId)) return
            val nowMs = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
            if (bikeEngineStreamId == 0) {
                val sid = runCatching {
                    pool.play(soundId, finalVol, finalVol, 2, -1, safePitch)
                }.getOrDefault(0)
                if (sid != 0) {
                    bikeEngineStreamId = sid
                    lastEngineRate = safePitch
                    lastEngineVol = finalVol
                    lastEngineUpdateMs = nowMs
                }
            } else {
                val elapsedOk = nowMs <= 0L || nowMs - lastEngineUpdateMs >= ENGINE_UPDATE_INTERVAL_MS
                val deltaOk = abs(safePitch - lastEngineRate) > 0.02f || abs(finalVol - lastEngineVol) > 0.02f
                if (elapsedOk && deltaOk) {
                    runCatching {
                        pool.setRate(bikeEngineStreamId, safePitch)
                        pool.setVolume(bikeEngineStreamId, finalVol, finalVol)
                    }
                    lastEngineRate = safePitch
                    lastEngineVol = finalVol
                    lastEngineUpdateMs = nowMs
                }
            }
        }
    }

    fun stopBikeEngine() {
        isBikeEnginePlaying = false
        synchronized(sfxLock) {
            stopBikeEngineLocked()
        }
    }

    private fun stopBikeEngineLocked() {
        val sid = bikeEngineStreamId
        bikeEngineStreamId = 0
        lastEngineRate = -1f
        lastEngineVol = -1f
        if (sid != 0) {
            runCatching { soundPool?.stop(sid) }
        }
    }

    fun updateAmbience(
        dtSeconds: Float,
        timeOfDayMinutes: Float,
        weather: WeatherType,
    ) {
        if (isReleased) return
        lastTimeOfDayMinutes = timeOfDayMinutes
        lastWeather = weather
        if (!isForeground) return

        val targetMix = AudioAmbiencePlanner.computeTargetMix(
            timeOfDayMinutes = timeOfDayMinutes,
            weather = weather,
            masterMusicVolume = musicVolume,
            duckMode = duckMode,
            focusGain = if (hasAudioFocus) focusGain else 0f,
        )
        synchronized(ambienceLock) {
            for (cue in AMBIENCE_CUES) {
                val track = ambienceTracks[cue] ?: continue
                val target = targetMix.weightFor(cue)
                track.currentVolume = AudioAmbiencePlanner.stepToward(track.currentVolume, target, dtSeconds)
                syncTrackLocked(cue, track, target)
            }
        }
    }

    fun onResume() {
        if (isReleased) return
        isForeground = true
        if (!enableNativePlayback) return
        if (musicVolume > SILENCE_THRESHOLD || sfxVolume > SILENCE_THRESHOLD) {
            requestFocusIfNeeded()
        }
        ensureSfxPoolInitialized()
        runCatching { soundPool?.autoResume() }
        applyAmbienceSnapshot(immediate = false)
    }

    fun pauseAll() {
        isForeground = false
        stopBikeEngine()
        pauseAmbiencePlayersOnly()
        runCatching { soundPool?.autoPause() }
        abandonFocus()
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        isForeground = false
        abandonFocus()
        synchronized(ambienceLock) {
            for (track in ambienceTracks.values) {
                runCatching {
                    if (track.isPrepared && track.player?.isPlaying == true) {
                        track.player?.stop()
                    }
                    track.player?.release()
                }
                track.player = null
                track.isPrepared = false
                track.isPreparing = false
                track.currentVolume = 0f
                track.appliedVolume = -1f
            }
        }
        synchronized(sfxLock) {
            stopBikeEngineLocked()
            runCatching { soundPool?.release() }
            soundPool = null
            soundIds.clear()
            loadedSoundIds.clear()
            sfxInitialized.set(false)
        }
        isBikeEnginePlaying = false
        triggeredCounts.clear()
        lastPlayedMs.clear()
    }

    private fun applyAmbienceSnapshot(immediate: Boolean) {
        val targetMix = AudioAmbiencePlanner.computeTargetMix(
            timeOfDayMinutes = lastTimeOfDayMinutes,
            weather = lastWeather,
            masterMusicVolume = musicVolume,
            duckMode = duckMode,
            focusGain = if (hasAudioFocus) focusGain else 0f,
        )
        synchronized(ambienceLock) {
            for (cue in AMBIENCE_CUES) {
                val track = ambienceTracks[cue] ?: continue
                val target = targetMix.weightFor(cue)
                if (immediate) {
                    track.currentVolume = target
                } else if (track.currentVolume <= SILENCE_THRESHOLD && target > SILENCE_THRESHOLD) {
                    track.currentVolume = (target * 0.15f).coerceAtLeast(SILENCE_THRESHOLD + 0.002f)
                }
                syncTrackLocked(cue, track, target)
            }
        }
    }

    private fun syncTrackLocked(cue: AudioCue, track: AmbienceTrack, target: Float) {
        if (!enableNativePlayback || track.failed || !isCueAssetPresent(cue)) return
        val vol = track.currentVolume.coerceIn(0f, 1f)
        val shouldBeActive = isForeground && hasAudioFocus && (vol > SILENCE_THRESHOLD || target > SILENCE_THRESHOLD)

        val player = track.player
        if (player == null) {
            if (shouldBeActive && !track.isPreparing) {
                prepareAmbiencePlayerLocked(cue, track)
            }
            return
        }
        if (!track.isPrepared) return

        if (shouldBeActive) {
            if (abs(vol - track.appliedVolume) >= VOLUME_APPLY_EPSILON) {
                runCatching {
                    player.setVolume(vol, vol)
                    track.appliedVolume = vol
                }
            }
            runCatching {
                if (!player.isPlaying) {
                    player.start()
                }
            }
        } else {
            runCatching {
                if (player.isPlaying) {
                    player.pause()
                }
                if (track.appliedVolume != 0f) {
                    player.setVolume(0f, 0f)
                    track.appliedVolume = 0f
                }
            }
        }
    }

    private fun prepareAmbiencePlayerLocked(cue: AudioCue, track: AmbienceTrack) {
        track.isPreparing = true
        val created = runCatching {
            val mp = MediaPlayer()
            gameAudioAttributes?.let(mp::setAudioAttributes)
            mp.isLooping = true
            assetManager.openFd("$AUDIO_ASSET_DIR/${cue.assetFileName}").use { afd ->
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            mp.setVolume(0f, 0f)
            mp.setOnPreparedListener { readyPlayer ->
                synchronized(ambienceLock) {
                    track.isPreparing = false
                    if (isReleased || track.player !== readyPlayer) {
                        runCatching { readyPlayer.release() }
                        return@synchronized
                    }
                    track.isPrepared = true
                    val v = track.currentVolume.coerceIn(0f, 1f)
                    if (isForeground && hasAudioFocus && v > SILENCE_THRESHOLD) {
                        runCatching {
                            readyPlayer.setVolume(v, v)
                            track.appliedVolume = v
                            readyPlayer.start()
                        }
                    }
                }
            }
            mp.setOnErrorListener { errored, _, _ ->
                synchronized(ambienceLock) {
                    track.isPreparing = false
                    track.isPrepared = false
                    track.failed = true
                    if (track.player === errored) {
                        track.player = null
                    }
                    runCatching { errored.release() }
                }
                true
            }
            mp.prepareAsync()
            mp
        }.getOrNull()

        if (created != null) {
            track.player = created
        } else {
            track.isPreparing = false
            track.failed = true
        }
    }

    private fun pauseAmbiencePlayersOnly() {
        synchronized(ambienceLock) {
            for (track in ambienceTracks.values) {
                val player = track.player ?: continue
                if (!track.isPrepared) continue
                runCatching {
                    if (player.isPlaying) {
                        player.pause()
                    }
                }
            }
        }
    }

    private fun ensureSfxPoolInitialized() {
        if (!enableNativePlayback || isReleased || !sfxInitialized.compareAndSet(false, true)) return
        synchronized(sfxLock) {
            if (isReleased) return
            val pool = runCatching {
                val builder = SoundPool.Builder().setMaxStreams(MAX_SFX_STREAMS)
                gameAudioAttributes?.let(builder::setAudioAttributes)
                builder.build()
            }.getOrNull()
            if (pool == null) return
            pool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    loadedSoundIds.add(sampleId)
                }
            }
            for (cue in AudioCue.entries) {
                if (cue.channel != AudioChannel.SFX || !isCueAssetPresent(cue)) continue
                runCatching {
                    assetManager.openFd("$AUDIO_ASSET_DIR/${cue.assetFileName}").use { afd ->
                        val id = pool.load(afd, 1)
                        if (id != 0) soundIds[cue] = id
                    }
                }
            }
            soundPool = pool
        }
    }

    @Suppress("DEPRECATION")
    private fun requestFocusIfNeeded() {
        val am = systemAudioManager ?: return
        runCatching {
            val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = (focusRequest as? AudioFocusRequest) ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .apply { gameAudioAttributes?.let(::setAudioAttributes) }
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener(focusChangeListener)
                    .build()
                    .also { focusRequest = it }
                am.requestAudioFocus(req)
            } else {
                am.requestAudioFocus(
                    focusChangeListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN,
                )
            }
            if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                hasAudioFocus = true
                focusGain = 1.0f
            } else if (result == AudioManager.AUDIOFOCUS_REQUEST_FAILED) {
                hasAudioFocus = false
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun abandonFocus() {
        val am = systemAudioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                (focusRequest as? AudioFocusRequest)?.let { am.abandonAudioFocusRequest(it) }
            } else {
                am.abandonAudioFocus(focusChangeListener)
            }
        }
    }

    private fun nextPitchRate(): Float {
        var x = pitchRngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        pitchRngState = x
        val unit = ((x ushr 1) and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat()
        return 0.93f + unit * 0.14f
    }

    companion object {
        private const val AUDIO_ASSET_DIR = "audio"
        private const val MAX_SFX_STREAMS = 8
        private const val SILENCE_THRESHOLD = 0.002f
        private const val VOLUME_APPLY_EPSILON = 0.003f
        private const val UI_CLICK_COOLDOWN_MS = 35L
        private const val ENGINE_UPDATE_INTERVAL_MS = 50L
        private const val HORN_COOLDOWN_MS = 350L

        val AMBIENCE_CUES: List<AudioCue> = listOf(
            AudioCue.AMBIENCE_VILLAGE_DAY,
            AudioCue.AMBIENCE_VILLAGE_NIGHT,
            AudioCue.AMBIENCE_BIRDS,
            AudioCue.AMBIENCE_WIND,
            AudioCue.AMBIENCE_RAIN,
        )

        fun defaultPitchJitterFor(cue: AudioCue): Boolean = when (cue) {
            AudioCue.SFX_FOOTSTEP_GRASS,
            AudioCue.SFX_FOOTSTEP_MUD,
            AudioCue.SFX_FOOTSTEP_BRICK,
            AudioCue.SFX_FOOTSTEP_WOOD,
            AudioCue.SFX_ANIMAL_CHICKEN,
            AudioCue.SFX_ANIMAL_DUCK,
            AudioCue.SFX_ANIMAL_COW,
            AudioCue.SFX_FARM_DIG -> true
            else -> false
        }
    }
}
