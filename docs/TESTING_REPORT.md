# Amar Gram (আমার গ্রাম) — Milestone 3.1 Testing & Verification Report

- **Version:** `0.3.1-m3` (`versionCode = 4`, Milestone 3.1 — Offline Starter Audio & Playback)
- **Date:** 2026-12-16
- **Toolchain:** AGP `9.1.1`, Kotlin `2.4.21`, `compileSdk 36` (minor 1), `minSdk 24`, `targetSdk 36`, Java `11`
- **3D Engine:** Google Filament + gltfio + filament-utils `1.68.5` (Maven Central, Apache 2.0, 16 KB page aligned)
- **Audio Engine:** Native Android `MediaPlayer` (5 async looping ambience layers) + `SoundPool` (8-stream one-shot SFX, `USAGE_GAME` / `CONTENT_TYPE_SONIFICATION`) + `AudioManager` focus handling — zero third-party audio dependencies
- **Database:** Android Room `2.7.0` with KSP `2.3.14` (SQLite, WAL mode, Schema v3 unchanged from `0.3.0-m3`, with `MIGRATION_1_2` and `MIGRATION_2_3`, exported JSON schemas `1.json`, `2.json`, and `3.json`)

---

## 1. Automated Build & Verification Results

### 1.1 Android Build (`compile_applet`)
- **Status:** **PASSED** (`Build succeeded - the applet is compiled`)
- **Verified artifacts & packaging:**
  - Debug APK (`versionCode = 4`, `versionName = "0.3.1-m3"`) compiled cleanly on the first run.
  - All 17 `.ogg` clips are packaged uncompressed under `app/src/main/assets/audio/` (`noCompress` already includes `"ogg"`).
  - Room schema v3 (`1.json`, `2.json`, `3.json`) remained untouched with no schema bump required.
  - `applicationId` (`com.aistudio.amargram.bdvrkq`), `namespace` (`com.example`), `signingConfigs`, and `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` preserved untouched.
- **Milestone 3.1 issue resolved during pre-compile review:**
  1. Removed `inline` from `AmbientAnimalScheduler.step` (which referenced private timer/count fields), restored `@PublishedApi internal fun nextInterval` back to `private fun nextInterval`, and wired a single pre-allocated `onAmbientAnimalCue` lambda field in `FilamentVillageEngine.kt` to preserve zero per-frame allocations.
  2. *(Prior Milestone 3 note: missing `import com.example.data.db.MissionEntity` in `GameRepository.kt` was resolved in `0.3.0-m3`. Pre-existing harmless Kotlin compiler warning for unnecessary `!!` on `steelHoe.buyPrice` in `Milestone2FarmingAndMarketTest.kt:215` remains untouched.)*

### 1.2 Local JVM & Robolectric Unit Tests (`:app:testDebugUnitTest`)
- **Status:** **PASSED** — **29 / 29 tests passed** (0 failed, 0 errors, 0 skipped, `BUILD SUCCESSFUL in 35s`)
- **Command used** (using Google's Maven Central mirror to avoid `repo1.maven.org` HTTP `429` rate limits while fetching Robolectric's SDK 36 runtime jar):
  ```bash
  ./gradlew :app:testDebugUnitTest \
    -ProbolectricRepoUrl=https://maven-central.storage-download.googleapis.com/maven2 \
    -ProbolectricRepoId=mavenCentral
  ```
- **Test suite breakdown (verified from `app/build/test-results/testDebugUnitTest/*.xml`):**
  - `com.example.AudioSystemTest` (Robolectric SDK 36) — **5 / 5 passed** (`0.753s`)
    - `allSeventeenAudioAssetsAreDiscoveredAndValidOgg` (discovers all 17 `.ogg` cues under `assets/audio/` and validates `OggS` container headers)
    - `ambiencePlannerRespondsToDayNightWeatherAndDucking` (dawn/day/dusk/night smoothstep crossfades, birds dipping at noon and silenced at night/rain, rain/wind weather scaling, `AudioDuckMode` attenuation, and `stepToward` fade behavior)
    - `terrainSurfaceClassifierMatchesAllFourFootstepSurfaces` (`VillageTerrainMath.surfaceAt` classification across `GRASS`, `MUD`, `BRICK`, and `WOOD` matching village geometry)
    - `ambientAnimalSchedulerRespectsOwnershipNightSilenceAndDistance` (only calls for owned chicken/duck/cow counts, silences poultry at night, attenuates cows at night and all species in rain, quadratic distance rolloff `6m` → `30m`)
    - `audioManagerClampsVolumesAndHandlesLifecycleSafely` (volume clamping, safe lifecycle calls including resume/pause/release without crashing in Robolectric)
  - `com.example.Milestone3HomesteadTest` (Robolectric SDK 36) — **7 / 7 passed** (`1.592s`)
    - `livestockGrowthEnginePausesWhenHungryAndNeverKills`
    - `pondFarmingLifecycleStockFeedAndOneTapCatch`
    - `instantBuildingConstructionAndUpgradesWithValidation`
    - `livestockCareCapacityCapsPartialFeedAndOvernightRest`
    - `missionsAutoTrackAndClaimRewardsAcrossAllTenGoals`
    - `migrationFromV2ToV3PreservesRowsAndBackfillsLegacyExploreMission`
    - `dynamicShelterCollidersBlockAndEjectPlayerWhileKeepingInteractReachable`
  - `com.example.Milestone2FarmingAndMarketTest` (Robolectric SDK 36) — **6 / 6 passed** (`1.098s`) *(including non-destructive v1 → v2 → v3 migration chain)*
  - `com.example.VillageMathAndCameraTest` (JVM) — **5 / 5 passed** (`0.030s`)
  - `com.example.AmarGramDatabaseTest` (Robolectric SDK 36) — **4 / 4 passed** (`13.857s`)
  - `com.example.ExampleRobolectricTest` (Robolectric SDK 36) — **1 / 1 passed** (`0.092s`)
  - `com.example.ExampleUnitTest` (JVM) — **1 / 1 passed** (`0.001s`)

### 1.3 Static, Localization & Asset Checks
- **Audio asset check (`python3 tools/generate_audio_assets.py` + `app/src/main/assets/audio/`):** Validated **17 / 17** Ogg Vorbis `.ogg` files (**516.6 KB** total, `44.1 kHz`, `OggS` header + `ffprobe` codec/sample-rate/channels/duration verified), plus `README.txt` (18 files total in `app/src/main/assets/audio/`):
  - **5 stereo looping ambience tracks:** `ambience_village_day.ogg` (`9.00s`, `107.3 KB`), `ambience_village_night.ogg` (`9.00s`, `94.8 KB`), `ambience_birds.ogg` (`10.00s`, `30.5 KB`), `ambience_wind.ogg` (`8.00s`, `103.9 KB`), `ambience_rain.ogg` (`8.00s`, `107.4 KB`).
  - **12 mono one-shot SFX tracks:** `sfx_footstep_grass.ogg` (`0.24s`, `5.9 KB`), `sfx_footstep_mud.ogg` (`0.26s`, `5.8 KB`), `sfx_footstep_brick.ogg` (`0.17s`, `5.1 KB`), `sfx_footstep_wood.ogg` (`0.22s`, `5.3 KB`), `sfx_water_splash.ogg` (`0.56s`, `8.7 KB`), `sfx_farm_dig.ogg` (`0.34s`, `6.5 KB`), `sfx_farm_water.ogg` (`0.62s`, `9.4 KB`), `sfx_farm_harvest.ogg` (`0.48s`, `6.2 KB`), `sfx_animal_chicken.ogg` (`0.44s`, `5.0 KB`), `sfx_animal_duck.ogg` (`0.46s`, `5.1 KB`), `sfx_animal_cow.ogg` (`0.78s`, `5.7 KB`), `sfx_ui_click.ogg` (`0.08s`, `4.1 KB`).
- **GLB integrity (unchanged from Milestone 3):** **50** starter binary glTF 2.0 `.glb` files (**3312.0 KB** total) + procedural/starter PBR textures.
- **Localization parity (`grep` + sorted key `diff`):** **361** `<string>` entries in `values/strings.xml` and **361** matching entries in `values-bn/strings.xml` with **0** key mismatches (`KEYS_MATCH`). **0** stale `0.3.0` / `০.৩.০` version strings remaining across `app/src`.
- **Offline & storage constraint grep (`app/src/main/java`):** Confirmed **0** occurrences of `SharedPreferences`, `DataStore`, `com.google.firebase`, `Firebase`, `supabase`, `GEMINI_API_KEY`, or `fallbackToDestructiveMigration`.
- **Theming grep (`app/src/main/java`):** Confirmed **0** hardcoded `Color(0x...)` literals outside `app/src/main/java/com/example/ui/theme/Color.kt`.
- **Permissions:** `AndroidManifest.xml` declares zero `<uses-permission>` tags and keeps `android:allowBackup="false"`.

---

## 2. Not Tested in This Environment (Emulator / Device Required)

Because this build environment has **no Android emulator, GPU, speaker/audio hardware, or ADB access**, the following items have **not** been executed, heard, or visually inspected and **must** be verified manually on the streaming emulator or a physical Android phone:

1. **Audio playback quality, balance & loop seams (Milestone 3.1):**
   - Listen to all 5 looping ambience beds (`day`, `night`, `birds`, `wind`, `rain`) for smooth, click-free looping and pleasant volume balance against the 12 SFX cues.
   - Verify automatic ambience starts cleanly on the transparent **Main Menu** and crossfades smoothly across dawn, noon (softer birds), dusk, night, and clear/rainy weather.
2. **Settings sliders, preview & hardware volume buttons (Milestone 3.1):**
   - Confirm Settings shows the `17/17` bundled starter audio note in both Bengali and English (and updates `about_version` to `0.3.1-m3`).
   - Adjust the **Music/Ambience** slider for live un-ducked (`SETTINGS_PREVIEW`) feedback and drag/release the **SFX** slider to verify the click preview (`onSfxVolumeChangeFinished`) plays at the updated level; confirm slider values persist across app restarts in Room.
   - Press hardware volume up/down buttons anywhere in the app to verify they control the media stream (`STREAM_MUSIC`).
3. **Ducking, lifecycle & audio focus (Milestone 3.1):**
   - Open regular overlays (e.g., Inventory, Bazar, Pond, Shelter, Missions) and Pause menu to verify gentle ambience ducking (`OVERLAY` / `PAUSED`), and resume gameplay to confirm full volume returns smoothly.
   - Send the app to the background / lock the screen and return to confirm ambience pauses promptly and resumes without leaks, overlapping loops, or crashes.
   - Trigger another app's media playback or a notification/call to check transient/permanent `AudioManager` focus handling.
4. **4-surface footsteps & action SFX (Milestone 3.1):**
   - Walk across grass, farmland mud, courtyard/road/ghat brick, and wooden bridge planks to confirm distinct footstep sounds matching visual surfaces with subtle pitch variation.
   - Test digging/tilling, watering, harvesting, pond stocking/feeding/catching splash, animal buy/feed/collect (including duck-only vs. mixed chicken/duck shelter bulk feed), and UI button clicks.
5. **Occasional ambient animal calls (Milestone 3.1):**
   - Confirm no animal calls fire before owning that species.
   - After buying chickens, ducks, and cows, listen near and far (`6m` to `30m+`) from the shelters to confirm subtle distance attenuation, rain attenuation, and silence for chickens/ducks at night while cows stay softly audible.
6. **3D rendering, gameplay & upgrades (carried forward from Milestones 1–3):**
   - Pond Ghat fishing visuals, instant shelter construction/upgrades (`L0→L1→L2`), build-underfoot collider ejection, Main House upgrades (`L1→L2→L3`, checking `brick_house.glb` door facing `-Z`), Missions HUD badge/overlay, overnight sleep with pause-when-hungry livestock, v1/v2 → v3 upgrade migrations, Bengali/English narrow-landscape layout, `BackHandler` dismissal, and real FPS/memory/thermals on Low/Medium/High quality.

---

## 3. Known Scope & Limitations

- **Synthesized starter audio (17 / 17):** All 17 `.ogg` files were generated procedurally with Python and `ffmpeg`/`libvorbis` as original, royalty-free starter sounds — **not** real studio or field recordings. Any clip can be replaced drop-in with a real CC0/licensed Ogg Vorbis recording using the exact same filename (see `app/src/main/assets/audio/README.txt` and `docs/ASSET_REQUIREMENTS.md`).
- **Starter 3D models (50 `.glb`):** All 50 `.glb` files are procedural starter/placeholder meshes wrapped in photorealistic and procedural PBR textures — not final sculpted studio artwork.
- **Remaining unbuilt milestone (planned next):**
  - **Milestone 4:** Villager NPCs (Farmer, Shopkeeper, Villager), expanded village dressing, LOD tuning, and final release polish.
- **Local-only save warning:** All game state is stored strictly offline in Android Room (`android:allowBackup="false"`). Uninstalling the app or clearing app storage permanently deletes local progress.
