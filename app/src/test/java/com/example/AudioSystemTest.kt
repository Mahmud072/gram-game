package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AmbientAnimalScheduler
import com.example.audio.AudioAmbiencePlanner
import com.example.audio.AudioCue
import com.example.audio.AudioDuckMode
import com.example.audio.VillageAudioManager
import com.example.data.db.WeatherType
import com.example.engine.world.GroundSurface
import com.example.engine.world.VillageTerrainMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AudioSystemTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun allSeventeenAudioAssetsAreDiscoveredAndValidOgg() {
        val manager = VillageAudioManager(context, enableNativePlayback = false)
        try {
            assertEquals(24, AudioCue.entries.size)
            assertEquals(24, manager.presentCueCount())
            val header = ByteArray(4)
            for (cue in AudioCue.entries) {
                assertTrue("Missing asset for $cue (${cue.assetFileName})", manager.isCueAssetPresent(cue))
                context.assets.open("audio/${cue.assetFileName}").use { stream ->
                    val read = stream.read(header)
                    assertEquals("Short read for ${cue.assetFileName}", 4, read)
                    assertEquals("Expected OggS magic for ${cue.assetFileName}", "OggS", String(header, Charsets.US_ASCII))
                }
            }
        } finally {
            manager.release()
        }
    }

    @Test
    fun ambiencePlannerRespondsToDayNightWeatherAndDucking() {
        val morningSunny = AudioAmbiencePlanner.computeTargetMix(450f, WeatherType.SUNNY, 1.0f)
        val noonSunny = AudioAmbiencePlanner.computeTargetMix(800f, WeatherType.SUNNY, 1.0f)
        val nightSunny = AudioAmbiencePlanner.computeTargetMix(1320f, WeatherType.SUNNY, 1.0f)
        val morningCloudy = AudioAmbiencePlanner.computeTargetMix(450f, WeatherType.CLOUDY, 1.0f)
        val morningRainy = AudioAmbiencePlanner.computeTargetMix(450f, WeatherType.RAINY, 1.0f)

        assertTrue(morningSunny.day > 0.4f)
        assertEquals(0f, morningSunny.night, 1e-4f)
        assertTrue(morningSunny.birds > 0.4f)
        assertEquals(0f, morningSunny.rain, 1e-4f)
        assertTrue(morningSunny.wind > 0.1f)

        // Birds dip gently at midday and go silent at night
        assertTrue(morningSunny.birds > noonSunny.birds && noonSunny.birds > 0.1f)
        assertTrue(nightSunny.night > 0.4f)
        assertEquals(0f, nightSunny.day, 1e-4f)
        assertEquals(0f, nightSunny.birds, 1e-4f)

        // Weather increases wind and rain while silencing birds
        assertTrue(morningCloudy.wind > morningSunny.wind)
        assertTrue(morningRainy.wind > morningCloudy.wind)
        assertTrue(morningRainy.rain > 0.6f)
        assertEquals(0f, morningRainy.birds, 1e-4f)
        assertTrue(morningRainy.day < morningSunny.day)

        // Duck modes & zero volume
        val paused = AudioAmbiencePlanner.computeTargetMix(450f, WeatherType.SUNNY, 1.0f, AudioDuckMode.PAUSED)
        val overlay = AudioAmbiencePlanner.computeTargetMix(450f, WeatherType.SUNNY, 1.0f, AudioDuckMode.OVERLAY)
        val settings = AudioAmbiencePlanner.computeTargetMix(450f, WeatherType.SUNNY, 1.0f, AudioDuckMode.SETTINGS_PREVIEW)
        assertTrue(paused.day < overlay.day && overlay.day < morningSunny.day)
        assertEquals(morningSunny.day, settings.day, 1e-5f)

        val muted = AudioAmbiencePlanner.computeTargetMix(450f, WeatherType.RAINY, 0.0f)
        assertEquals(0f, muted.day + muted.night + muted.birds + muted.wind + muted.rain, 1e-5f)

        // Smooth fade convergence
        var level = 0f
        repeat(60) {
            level = AudioAmbiencePlanner.stepToward(level, 0.6f, 0.05f)
        }
        assertTrue("Expected level near 0.6, got $level", level in 0.56f..0.6f)
    }

    @Test
    fun terrainSurfaceClassifierMatchesAllFourFootstepSurfaces() {
        assertEquals(GroundSurface.WOOD, VillageTerrainMath.surfaceAt(0f, -16.5f))

        assertEquals(GroundSurface.BRICK, VillageTerrainMath.surfaceAt(10f, -25.0f))
        assertEquals(GroundSurface.BRICK, VillageTerrainMath.surfaceAt(0f, -22.0f))
        assertEquals(GroundSurface.BRICK, VillageTerrainMath.surfaceAt(8.0f, 8.8f))

        assertEquals(GroundSurface.MUD, VillageTerrainMath.surfaceAt(-3.0f, 18.0f))
        assertEquals(GroundSurface.MUD, VillageTerrainMath.surfaceAt(0f, 0f))
        assertEquals(GroundSurface.MUD, VillageTerrainMath.surfaceAt(4.0f, 8.8f))
        assertEquals(GroundSurface.MUD, VillageTerrainMath.surfaceAt(-11.5f, 3.8f))
        assertEquals(GroundSurface.MUD, VillageTerrainMath.surfaceAt(5.75f, 20.0f))

        assertEquals(GroundSurface.GRASS, VillageTerrainMath.surfaceAt(-25.0f, 18.0f))
        assertEquals(GroundSurface.GRASS, VillageTerrainMath.surfaceAt(30.0f, -35.0f))
    }

    @Test
    fun ambientAnimalSchedulerRespectsOwnershipNightSilenceAndDistance() {
        assertEquals(1f, AmbientAnimalScheduler.distanceAttenuation(0f, 0f, 0f, 0f), 1e-4f)
        assertEquals(1f, AmbientAnimalScheduler.distanceAttenuation(0f, 0f, 6f, 0f), 1e-4f)
        assertEquals(0.25f, AmbientAnimalScheduler.distanceAttenuation(0f, 0f, 18f, 0f), 1e-4f)
        assertEquals(0f, AmbientAnimalScheduler.distanceAttenuation(0f, 0f, 30f, 0f), 1e-4f)
        assertEquals(0f, AmbientAnimalScheduler.distanceAttenuation(0f, 0f, 45f, 0f), 1e-4f)

        val scheduler = AmbientAnimalScheduler(initialSeed = 42)
        val emitted = mutableListOf<Pair<AudioCue, Float>>()

        // No animals owned -> completely silent
        repeat(400) {
            scheduler.step(0.25f, 480f, WeatherType.SUNNY, 10.5f, 20.5f) { c, g -> emitted.add(c to g) }
        }
        assertTrue("Expected zero calls with no owned animals", emitted.isEmpty())

        // Owned chickens, ducks, and cow emit during sunny morning near coop
        scheduler.updateCounts(chickens = 2, ducks = 1, cows = 1)
        repeat(480) {
            scheduler.step(0.25f, 480f, WeatherType.SUNNY, 10.5f, 20.5f) { c, g -> emitted.add(c to g) }
        }
        assertTrue(emitted.any { it.first == AudioCue.SFX_ANIMAL_CHICKEN })
        assertTrue(emitted.any { it.first == AudioCue.SFX_ANIMAL_DUCK })
        assertTrue(emitted.any { it.first == AudioCue.SFX_ANIMAL_COW })

        // Poultry stay silent at night; cows are softly attenuated
        emitted.clear()
        repeat(480) {
            scheduler.step(0.25f, 1320f, WeatherType.SUNNY, 16.8f, 22.6f) { c, g -> emitted.add(c to g) }
        }
        assertTrue(emitted.none { it.first == AudioCue.SFX_ANIMAL_CHICKEN || it.first == AudioCue.SFX_ANIMAL_DUCK })
        assertTrue(emitted.all { it.first == AudioCue.SFX_ANIMAL_COW && it.second <= AmbientAnimalScheduler.AMBIENT_ANIMAL_GAIN * 0.46f })

        // Far away from all shelters -> zero emissions
        emitted.clear()
        repeat(480) {
            scheduler.step(0.25f, 480f, WeatherType.SUNNY, -35f, -35f) { c, g -> emitted.add(c to g) }
        }
        assertTrue("Expected silence beyond 30m attenuation radius", emitted.isEmpty())
    }

    @Test
    fun audioManagerClampsVolumesAndHandlesLifecycleSafely() {
        val dryRun = VillageAudioManager(context, enableNativePlayback = false)
        dryRun.updateVolumes(music = 1.8f, sfx = -0.3f)
        assertEquals(1.0f, dryRun.musicVolume, 1e-4f)
        assertEquals(0.0f, dryRun.sfxVolume, 1e-4f)

        // Muted SFX does not record trigger
        dryRun.triggerCue(AudioCue.SFX_FARM_DIG)
        assertEquals(0, dryRun.triggeredCount(AudioCue.SFX_FARM_DIG))

        dryRun.updateVolumes(music = 0.6f, sfx = 0.9f)
        dryRun.setDuckMode(AudioDuckMode.OVERLAY)
        assertEquals(AudioDuckMode.OVERLAY, dryRun.duckMode)
        dryRun.triggerCue(AudioCue.SFX_FARM_DIG)
        assertEquals(1, dryRun.triggeredCount(AudioCue.SFX_FARM_DIG))
        dryRun.onResume()
        dryRun.updateAmbience(0.05f, 480f, WeatherType.RAINY)
        dryRun.pauseAll()
        dryRun.release()
        // Post-release trigger is ignored safely
        dryRun.triggerCue(AudioCue.SFX_FARM_HARVEST)
        assertEquals(0, dryRun.triggeredCount(AudioCue.SFX_FARM_HARVEST))

        // Native-enabled manager survives full lifecycle cleanly under Robolectric shadows
        val native = VillageAudioManager(context, enableNativePlayback = true)
        native.updateVolumes(0.7f, 0.8f)
        native.onResume()
        native.updateAmbience(0.1f, 480f, WeatherType.SUNNY)
        native.updateAmbience(0.1f, 1320f, WeatherType.RAINY)
        for (cue in AudioCue.entries) {
            native.triggerCue(cue)
        }
        native.pauseAll()
        native.release()
    }
}
