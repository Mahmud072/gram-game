# Amar Gram (আমার গ্রাম) — Milestone 4 Testing & Verification Report

- **Version:** `0.4.0-m4` (`versionCode = 5`, Milestone 4 — Living Village & Release Polish)
- **Date:** 2026-12-16
- **Toolchain:** AGP `9.1.1`, Kotlin `2.4.21`, `compileSdk 36` (minor 1), `minSdk 24`, `targetSdk 36`, Java `11`
- **3D Engine:** Google Filament + gltfio + filament-utils `1.68.5` (Maven Central, Apache 2.0, 16 KB page aligned)
- **Audio Engine:** Native Android `MediaPlayer` (5 async looping ambience layers) + `SoundPool` (8-stream one-shot SFX, `USAGE_GAME` / `CONTENT_TYPE_SONIFICATION`) + `AudioManager` focus handling — zero third-party audio dependencies
- **Database:** Android Room `2.7.0` with KSP `2.3.14` (SQLite, WAL mode, Schema v3 unchanged from `0.3.0-m3` / `0.3.1-m3`, with `MIGRATION_1_2` and `MIGRATION_2_3`, exported JSON schemas `1.json`, `2.json`, and `3.json`)

---

## 1. Automated Build & Verification Results

### 1.1 Android Build (`compile_applet`)
- **Status:** **PASSED** (`Build succeeded - the applet is compiled` — passed on attempt 1 after the startup crash fix, staged loading, and retry overlay update)
- **Verified artifacts & packaging:**
  - Debug APK (`versionCode = 5`, `versionName = "0.4.0-m4"`) compiled cleanly with all 63 `.glb` models, bundled textures, and 17 `.ogg` audio clips.
  - Room schema v3 (`1.json`, `2.json`, `3.json`) remained untouched with no schema bump required.
  - `applicationId` (`com.aistudio.amargram.bdvrkq`), `namespace` (`com.example`), `signingConfigs`, and `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` preserved untouched.
- **Milestone 4 compile-time issues resolved during verification:**
  1. `LightManager.setShadowOptions(...)` is not exposed in Filament `1.68.5` Java bindings: removed the calls from `GraphicsProfileApplier.kt` and added `sunHighShadows` + `buildSunLight(eng, scn, quality)` in `FilamentVillageEngine.kt` using `LightManager.Builder.shadowOptions(...)`, destroying and recreating `sunEntity` only when switching between `MEDIUM` (`1024px`) and `HIGH` (`1536px`) shadow tiers.
  2. `FlowRow` in the project's Compose BOM does not expose `itemVerticalAlignment`: removed the parameter from `AboutAndInteractOverlays.kt` and `NpcDialogueOverlay.kt`, and added `Modifier.align(Alignment.CenterVertically)` on the pagination counter `Text` inside `FlowRowScope` in `NpcDialogueOverlay.kt`.
  3. Updated `BuildingEntity` constructor calls in `Milestone4VillageLifeTest.kt` to pass `Float` `worldX` and `worldZ` arguments matching `GameEntities.kt`.
  4. *(Prior Milestone 4.0 draft check: removed a duplicate `about_description` entry in `values/strings.xml` before final parity verification.)*

### 1.2 Startup Crash Fix & Staged 3D Loading Summary (2026-12-16)
- **Confirmed P0 root cause (`javap` bytecode audit):** `GameViewModel`'s primary constructor used a Kotlin default parameter `(Application, GameRepository = ...)` without a generated `GameViewModel(Application)` bytecode overload, so `MainActivity`'s `by viewModels()` fell through `SavedStateViewModelFactory` → `AndroidViewModelFactory.create(Class, Application)` and threw `NoSuchMethodException` / `RuntimeException("Cannot create an instance of class com.example.viewmodel.GameViewModel")` on cold launch.
- **Applied fixes (preserving Room Schema v3, existing saves, signing config, manifest, and all gameplay systems):**
  - Added a reflection-free `GameViewModel.Factory` (reading `AndroidViewModelFactory.APPLICATION_KEY` from `CreationExtras` and sharing `AmarGramDatabase.getInstance(application)`) and wired `by viewModels { GameViewModel.Factory }` in `MainActivity`.
  - Wrapped `GameViewModel` initial DB load and all 9 Room `Flow` observers with non-destructive `try/catch` / `.catch` routing to `startupError` (never deleting or resetting local saves) plus `retryStartupInitialization()`; cached `lastLoadedSnapshot` and replayed full engine state on `bindEngine()` after retry or Activity recreation.
  - Hardened `FilamentVillageEngine` with an OpenGL ES 3.0 pre-check (`hasOpenGlEs3`), `synchronized` `ensureNativeInit()`, immediate reverse-order cleanup on partial init/callback/frame failures, null-safe `surfaceView.display` and `DisplayHelper(appContext)`, guarded `UiHelper.RendererCallback` and `renderFrame`, reusable `fogColorScratch`, and `hasAppliedSave` guard so saved player positions are never overwritten by default spawn.
  - Replaced synchronous `AndroidView.factory` loading with cancellable `Dispatchers.IO` direct-`ByteBuffer` prefetch (`VillageAssetLoader.prefetchOnIo`, 62 unique `.glb` + textures, zero Filament JNI calls off Main Thread) followed by a 10-stage per-frame `Choreographer` Main-Thread upload (`0.33f → 1.00f`) covering all 65 GLB load calls.
  - Removed the duplicate manual `onResume()` after `lifecycle.addObserver(observer)` in `VillageSurfaceView`, added `retryNonce` engine/surface recreation, moved `VillageSurfaceView` outside `ProvideAppLocale` in `AmarGramApp` so it receives the genuine Activity context, and added localized full-screen `startupError` + Retry, `rendererError` + Retry (hiding `MainMenuOverlay` and gameplay overlays), and staged loading progress overlays.

### 1.3 Local JVM & Robolectric Unit Tests (`:app:testDebugUnitTest`)
- **Status:** **PASSED** — **40 / 40 tests passed** (0 failed, 0 errors, 0 skipped, `BUILD SUCCESSFUL in 36s`)
- **Command used** (using Google's Maven Central mirror to avoid `repo1.maven.org` HTTP `429` rate limits while resolving Robolectric's SDK 36 runtime jar):
  ```bash
  ./gradlew :app:testDebugUnitTest \
    -ProbolectricRepoUrl=https://maven-central.storage-download.googleapis.com/maven2 \
    -ProbolectricRepoId=mavenCentral
  ```
- **Test suite breakdown (verified from `app/build/test-results/testDebugUnitTest/*.xml`):**
  - `com.example.StartupAndViewModelTest` (Robolectric SDK 36) — **5 / 5 passed** (`7.212s`)
    - `gameViewModelFactoryCreatesSingleInstanceAndSharesDatabaseSingleton` (verifies `GameViewModel.Factory` returns the same instance in one `ViewModelStore`, shares the `AmarGramDatabase.getInstance` singleton, and rejects invalid classes or missing `APPLICATION_KEY`)
    - `mainActivityLaunchesAndRecreatesWithoutCrashKeepingSameViewModel` (runs `Robolectric.buildActivity(MainActivity::class.java).setup()` and `recreate()`, asserting no crash and `assertSame` `GameViewModel` across recreation)
    - `mainActivityHandlesMissingNativeFilamentGracefullyAndSupportsRetry` (confirms missing native Filament libraries on JVM set `rendererError` without crashing, and `retryRenderer()` resets progress/stage/flags, increments `rendererRetryNonce`, and retries safely on recomposition)
    - `startupDatabaseFailureSetsStartupErrorWithoutCrashingOrDeletingData` (seeds a real on-disk Room DB at Day 7 / `(9.5, -4.25)`, closes it to force startup query failure, confirms `startupError` is set without crashing, and reopens the file to confirm all saved progress remains intact)
    - `stagedLoadingPlanAndPrefetchManifestAreMonotonicAndComplete` (verifies 10 distinct strictly increasing `LOAD_STAGES` from `> 0.25f` to `1.0f`, all 62 unique GLB paths exist in `assets/`, `prefetchOnIo` returns 62 direct GLB buffers and textures with monotonic progress, and `isCancelled = { true }` aborts cleanly)
  - `com.example.Milestone4VillageLifeTest` (Robolectric SDK 36) — **6 / 6 passed** (`1.875s`)
    - `allThirteenMilestone4GlbsExistWithValidBinaryHeaders` (loads all 13 new Milestone 4 `.glb` assets and verifies `glTF` magic, v2 header, and exact byte length, plus PNG signatures for `tex_straw_albedo.png` and `tex_terracotta_albedo.png`)
    - `npcSimulationKeepsShopkeepersStationaryAndWalkersClearOfObstacles` (simulates 180s at `dt = 0.05s` across dry and rainy ticks with fully upgraded buildings; confirms 2 stationary shopkeepers never drift, 3 walking villagers stay finite/in-bounds/out of deep water/clear of colliders and cover `> 10m`, `findNearestWalkingNpcId` resolves properly, and active conversation freezes stride while turning smoothly toward the player)
    - `npcDialogueCoversAllPeriodsWeatherStoriesAndContextTips` (verifies EN/BN non-blank names, roles, greetings across all `DayPeriod`s and `SUNNY`/`RAINY` weather, 3 wrapping micro-stories per NPC, priority ordering of live progress-aware context tips over the 2 evergreen tips per NPC, and stall-linked NPC lookups for `tea_stall` and `market_stall`)
    - `lodPolicyIsMonotonicAndHysteresisPreventsBoundaryFlicker` (verifies monotonic `LOW < MEDIUM < HIGH` cutoffs, point-light budgets `0 / 3 / 5`, `HIGH`-only bloom, far clip, shadow-caster cutoff, animation-throttle distance, `±3m` visibility hysteresis band, and alternate-frame distant animation throttling)
    - `nightLightingPlannerRampsSmoothlyAndRespectsWeather` (verifies midday zero glow, midnight full glow, monotonic dusk ramp and dawn fade, cloudy/rainy twilight warmth boost, and gently bounded candle flicker)
    - `dressingPropCollidersStayClearOfSpawnPlotsBridgeAndBoatsFloatOverWater` (verifies all prop colliders have `blocksCamera = false`, stay clear of player spawn, all 8 crop plots, and the bamboo bridge; confirms both dingi boats float over water with the pond boat outside the `0.56` fish swim radius; confirms 8 uniquely prioritized lantern posts, 11 fixed glowing windows, and 2 Main House windows per level `1..3`)
  - `com.example.AudioSystemTest` (Robolectric SDK 36) — **5 / 5 passed** (`1.244s`)
  - `com.example.Milestone3HomesteadTest` (Robolectric SDK 36) — **7 / 7 passed** (`2.222s`)
  - `com.example.Milestone2FarmingAndMarketTest` (Robolectric SDK 36) — **6 / 6 passed** (`1.54s`) *(including non-destructive v1 → v2 → v3 migration chain)*
  - `com.example.VillageMathAndCameraTest` (JVM) — **5 / 5 passed** (`0.036s`)
  - `com.example.AmarGramDatabaseTest` (Robolectric SDK 36) — **4 / 4 passed** (`14.257s`)
  - `com.example.ExampleRobolectricTest` (Robolectric SDK 36) — **1 / 1 passed** (`0.094s`)
  - `com.example.ExampleUnitTest` (JVM) — **1 / 1 passed** (`0.002s`)

### 1.4 Static, Localization & Asset Checks
- **3D model & texture check (unchanged from Milestone 4):** **63** starter binary glTF 2.0 `.glb` files (**3681.7 KB** generator total; **3698 KB** on disk; 62 loaded at startup via `STAGE_PREFETCH_GLB_PATHS` across 65 load calls; **0** missing textures) plus **32** texture files under `app/src/main/assets/textures/`.
- **Audio asset check (unchanged from Milestone 3.1):** **17 / 17** Ogg Vorbis `.ogg` files (**516.6 KB** payload total; **523 KB** on disk via `du -sk`, `44.1 kHz`, 5 stereo looping ambience tracks + 12 mono one-shot SFX) plus `README.txt`.
- **Localization parity (`grep` + sorted key `diff`):** **465** unique `<string>` entries in `values/strings.xml` and **465** matching unique entries in `values-bn/strings.xml` (`KEYS_MATCH`, **0** duplicates, **0** key mismatches; 16 new staged-loading & startup-recovery strings added on top of Milestone 4's 449).
- **Offline & storage constraint grep (`app/src/main/java`):** Confirmed **0** occurrences of `SharedPreferences`, `preferencesDataStore`, `DataStore`, `com.google.firebase`, `Firebase`, `supabase`, `GEMINI_API_KEY`, or `fallbackToDestructiveMigration`.
- **Theming grep (`app/src/main/java`):** Confirmed **0** hardcoded `Color(0x...)` literals outside `app/src/main/java/com/example/ui/theme/Color.kt`.
- **Permissions:** `AndroidManifest.xml` declares **0** `<uses-permission>` tags and keeps `android:allowBackup="false"`.

---

## 2. Not Tested in This Environment (Emulator / Device Required)

Because this build environment has **no Android emulator, GPU, speaker/audio hardware, or ADB access**, the following items have **not** been executed, heard, or visually inspected and **must** be verified manually on the streaming emulator or a physical Android phone:

0. **Cold launch, staged loading, resume & recovery (2026-12-16 startup fix):**
   - Perform a cold launch on the streaming emulator or a physical Android phone and verify the app opens directly into the localized full-screen loading overlay (with no immediate crash) and smoothly advances through the 10 loading stages (`0% → 100%`) before revealing `MainMenuOverlay` over the orbiting 3D village without a blank first frame.
   - Press Home / switch apps partway through loading and return to verify staged loading pauses cleanly and resumes from the same stage without duplicate audio resume or ANR.
   - Launch with an existing saved game (including rainy weather and upgraded Main House / shelters / crops / animals) and confirm the player spawns at the exact saved position (not reset to default spawn) with correct wet surfaces and synced 3D objects.
   - On an OpenGL ES 2.0-only device (or after simulating renderer failure), verify the full-screen error overlay completely hides `MainMenuOverlay`, displays the localized message, and retries cleanly when tapping **Try Again / আবার চেষ্টা করুন**.
1. **Villager NPCs, outfits & locomotion (Milestone 4):**
   - Inspect all 5 villagers (Karim Chacha, Rahim Mia, Malek Bhai, Shamsul Kaku, Amina Khala) for foot grounding, proportions, distinctive starter outfits, and Amina's reduced saree leg stride (`legStrideScale`).
   - Confirm Karim and Rahim stay cleanly behind the Tea Stall and Rural Bazar counters and glance toward nearby visitors within `±58°` without clipping counters or stealing primary stall interaction focus.
   - Follow Malek, Shamsul, and Amina along their waypoint loops to confirm natural walking/pausing, smooth soft yielding when standing close (`1.25m`), and no clipping against houses, shelters, or new props.
2. **NPC dialogue sheet & entry points (Milestone 4):**
   - Open `NpcDialogueOverlay` via the secondary HUD **Talk** chip (`interact_talk_npc_chip`), walking villager primary prompt, Tea Stall **Talk to Karim** button, and Rural Bazar **Talk** button.
   - Verify the bottom-anchored card leaves the 3D villager visible above, the villager turns smoothly toward the player, background ambience ducks gently (`OVERLAY`), and tapping the upper area or pressing system back (`BackHandler`) closes cleanly.
   - Switch between **Greeting** (time-of-day and rainy variants), **Story** (3 rotating micro-stories with `1 / 3` counter), and **Tips** (context-aware priority tips reflecting live farm/pond/livestock/mission/house state), and test the **Buy Tea** (Karim) and **Open Bazar** (Rahim) shortcuts.
3. **Village dressing & bobbing dingi boats (Milestone 4):**
   - Inspect all 4 haystacks, 6 clay pot clusters, 2 tube wells, 4 wooden benches, and 5 market basket sets for grounding, visual spacing, and non-blocking camera behavior.
   - Observe both dingi boats (pond and canal) during clear and rainy weather for calm bobbing, correct float height, and clearance from swimming pond fish and the bamboo bridge.
4. **Dusk-to-dawn warm lantern & window lights (Milestone 4):**
   - Watch the 8 bamboo lantern posts and 13 flush glowing windows (11 fixed + 2 on Main House across **L1 / L2 / L3** upgrades) transition smoothly from daylight through dusk/night to dawn, including earlier warm glow during cloudy/rainy twilight and subtle lantern flicker.
   - Confirm flush window-glow planes show no z-fighting or floating offset on any building wall or Main House upgrade level.
5. **Quality-tiered point lights, shadows, bloom & LOD (Milestone 4):**
   - Switch Settings between **Low**, **Medium**, and **High** graphics and verify the dynamic per-quality graphics profile note updates in Bengali and English, alongside `0.4.0-m4` version labels and updated About/Menu text.
   - Verify night point-light tiers (`LOW = 0` emissive-only, `MEDIUM = 3`, `HIGH = 5` plus subtle night bloom), dynamic sun shadow map resolution changes (`1024px` on `MEDIUM` vs. `1536px` on `HIGH`) without visual glitches or light leaks, far-clip/fog scaling, `±3m` LOD culling hysteresis (no pop-flicker when stepping back and forth near a cutoff), shadow-caster cutoff, distant NPC/animal animation throttling, and real FPS/memory/thermals on target hardware.
6. **Audio, gameplay & upgrades (carried forward from Milestones 1–3.1):**
   - Seamless looping and volume balance across all 5 ambience beds and 12 SFX cues, Settings slider previews and persistence, hardware volume button control (`STREAM_MUSIC`), background/lock-screen pause/resume, `AudioManager` focus handling, 4-surface footsteps, and occasional distance/weather/night-aware ambient animal calls.
   - Farming cycle, Pond Ghat fishing, instant shelter construction/upgrades (`L0→L1→L2`) and underfoot collider ejection, Main House upgrades (`L1→L2→L3`), 10 missions and reward claims, overnight rest with pause-when-hungry livestock, v1/v2 → v3 Room migrations, and Bengali/English narrow-landscape layout.

---

## 3. Known Scope & Limitations

- **All 4 roadmap milestones implemented:** Core village & movement (M1), farming & market (M2), livestock, pond fishing, instant construction & missions (M3), offline starter audio (M3.1), and living village NPCs, dressing, night lighting, LOD & release polish (M4) are now complete. The existing 10 missions remain unchanged; per approved scope, no additional side missions, minimap/compass, or Pause time-skip control were added.
- **Starter 3D models (63 `.glb`):** All 63 `.glb` files (50 from M1–M3 + 13 from M4) are procedural starter meshes wrapped in generated/starter PBR textures — **not** final sculpted studio artwork. Every model can be replaced drop-in using the exact same filename and scale conventions (see `docs/ASSET_REQUIREMENTS.md`).
- **Synthesized starter audio (17 / 17 `.ogg`):** All 17 `.ogg` files are procedurally synthesized, original royalty-free starter sounds — **not** real studio or field recordings. Any clip can be replaced drop-in with a real CC0/licensed Ogg Vorbis recording using the exact same filename (see `app/src/main/assets/audio/README.txt` and `docs/ASSET_REQUIREMENTS.md`).
- **Local-only save warning:** All game state is stored strictly offline in Android Room (`android:allowBackup="false"`). Uninstalling the app or clearing app storage permanently deletes local progress.

---

## Milestone 5 (0.5.0-m5) Addendum — 2026-12-16

- **Version:** `versionCode = 6`, `versionName = "0.5.0-m5"` (`applicationId = com.aistudio.amargram.bdvrkq`, `namespace = com.example`).
- **Database Schema:** Room Schema `v4` with explicit, non-destructive `MIGRATION_3_4` (adds `npc_relationships`, `game_settings.hapticsEnabled` defaulting to `1`, and 5 new missions via `INSERT OR IGNORE`). Exported schemas present: `1.json`, `2.json`, `3.json`, `4.json`. Zero `fallbackToDestructiveMigration` usages.

### 1. Automated Verification Results (Executed)

- **Debug Build (`compile_applet`):** **PASSED** after fixing 3 Filament gltfio 1.68.5 `FilamentAsset` material-instance accesses in `CelestialAndSkyRenderer.kt` (`a.instance?.materialInstances` instead of `a.materialInstances`). No main-source files were edited afterward.
- **JVM / Robolectric Unit Tests (`./gradlew :app:testDebugUnitTest`):** **46 / 46 PASSED** (`0` failed, `0` errors, `0` skipped) across 10 suites:
  - `AmarGramDatabaseTest`: 4 passed
  - `AudioSystemTest`: 5 passed
  - `ExampleRobolectricTest`: 1 passed
  - `ExampleUnitTest`: 1 passed
  - `Milestone2FarmingAndMarketTest`: 6 passed
  - `Milestone3HomesteadTest`: 7 passed
  - `Milestone4VillageLifeTest`: 6 passed
  - `Milestone5PolishAndLifeTest`: 6 passed (non-destructive `v2 → v4` migration + `hapticsEnabled` default + 15 missions; 6 Bangla seasons/weather weights/crop boost/Haat pricing; all 5 cooking recipes + energy cap + food sale; NPC friendship daily limits/favorites + 5 new missions; pond boat safe ellipse + fishing mini-game + photo filename; 8 new `.glb` headers + 8 upgraded PNG headers + 70 prefetched GLB paths)
  - `StartupAndViewModelTest`: 5 passed
  - `VillageMathAndCameraTest`: 5 passed
  - *Test-only fixes made during verification:* Updated `Milestone5PolishAndLifeTest.kt` to call `VillageTerrainMath.isBlockedByDeepWater` and `targetRoll0To1`, and adjusted the v2 migration rice fixture's `growthProgressMinutes` from `1000.0` to `1500.0` (matching stage 2 of `2160.0` base minutes).
- **Static Audits:**
  - Localization parity: **576** unique keys in `values/strings.xml`, **576** unique keys in `values-bn/strings.xml`, **0** duplicates, **0** mismatches.
  - Hardcoded Compose `Color(0x...)` outside `Color.kt`: **0**.
  - `AndroidManifest.xml`: **0** `<uses-permission>` declarations; `android:allowBackup="false"` preserved.
  - Offline integrity (`SharedPreferences`, `DataStore`, Firebase, Supabase, `GEMINI_API_KEY`): **0** matches in `app/src/main/java`.
  - Stale `0.4.0` version references in `app/src/main`: **0**.
  - `metadata.json`: `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` preserved (`1` match).
  - Bundled 3D & texture assets: **71** `.glb` files (63 prior + 8 new Milestone 5 procedural starter models; **70** in `STAGE_PREFETCH_GLB_PATHS`), **21** `.png` textures in `assets/textures/` (including **8** upgraded 256×256 procedural PBR textures).

### 2. Manual Device / Emulator Verification Checklist (NOT Tested Here)

Because no Android emulator, GPU, ADB, or physical device is available in this environment, the following must be verified directly on hardware or an emulator before release:

1. **Living sky, weather & seasonal visuals:** Sun and moon arcs, upper-hemisphere starfield fade-in, drifting tinted clouds (extra density in Shorot/Borsha), pulsing night fireflies near water/trees, and seasonal sky/fog shifts across all 6 Bangla seasons (Grishmo, Borsha, Shorot, Hemonto, Sheet, Boshonto).
2. **Wind sway, water & particles:** Smooth wind sway on trees, bushes, bamboo, paddy, and growing crops (`stage >= 1`), pond/canal water breathing & ripple rings, outdoor kitchen chimney smoke, action particle bursts (`DIRT`, `SPLASH`, `SPARKLE`, `HEART`, `SMOKE`), floating HUD popups, and FPS/thermal stability across Low/Medium/High graphics tiers.
3. **Pond dingi boat & rod fishing mini-game:** Boarding/disembarking `dingiBoats[0]` from the Pond Ghat, joystick steering responsiveness and safe ellipse clamping, wake ripples and paddle splash audio, saving/backgrounding while boating (verifying reload on the safe shore point), and rod fishing mini-game hold-to-reel feel, timeout, and bonus-fish catch timing.
4. **Outdoor kitchen, friendship & Haat Day UI:** Cooking all 5 Bengali recipes, eating to restore energy (capped at 100), selling cooked dishes, NPC 5-heart friendship progression, daily talk/gift limits, curated favorite bonuses, the `Gift` tab, Haat Day (every 7th day) `-15%` buy discount and `+30%` rotating featured sell bonus, all 15 missions, and the Morning Summary card after resting at home.
5. **Photo Mode & haptics:** Entering/exiting Photo Mode from Playing and Pause, camera zoom/orbit, freeze toggle, filter tinting, rule-of-thirds grid, watermark toggle, zero-permission `PixelCopy` capture (`MediaStore` `Pictures/AmarGram` on API 29+ and SAF `CreateDocument` on API 24–28), haptic feedback pulses, and the Settings haptics toggle across Bengali and English layouts.
6. **Upgrade & audio continuity:** In-place upgrade of an existing `v2`/`v3` (`0.4.0-m4`) save to `v4` (`0.5.0-m5`) with all prior items/buildings/missions intact, plus full audio ducking/pause/resume across Kitchen, Fishing Mini-Game, Photo Mode, and app backgrounding.

### 3. Additional Milestone 5 Notes

- **Procedural starter assets:** The 8 new `.glb` props/effects and 8 upgraded 256×256 PNG textures are procedurally generated starter assets rendered through Filament's `UbershaderProvider` — not hand-sculpted studio art or custom compiled shaders.
- **Previously exported APK unchanged:** `APK_DOWNLOAD/app-debug.apk` was intentionally not overwritten and still holds the earlier `0.4.0-m4` debug APK; regenerate and copy a fresh APK when ready to distribute `0.5.0-m5`.



---

## Milestone 6 (0.6.0-m6) Addendum — 2026-12-16

### 1. Automated Build, Unit Test & Static Audit Results
- **Version:** `versionCode = 7`, `versionName = "0.6.0-m6"` (`applicationId = com.aistudio.amargram.bdvrkq`, `namespace = com.example`). Room database remains at **Schema v4** with zero migrations and zero destructive fallback.
- **Compilation (`compile_applet`):** **PASSED** (fixed 2 setter-only `view.setShadowType(View.ShadowType.PCF)` calls in `GraphicsProfileApplier.kt`).
- **Local JVM / Robolectric Unit Tests (`./gradlew :app:testDebugUnitTest -ProbolectricRepoUrl=https://maven-central.storage-download.googleapis.com/maven2 -ProbolectricRepoId=mavenCentral --console=plain`):** **PASSED — 52 / 52 tests** (`0` failures, `0` errors, `0` skipped) across 11 suites:
  - `AmarGramDatabaseTest`: 4/4
  - `AudioSystemTest`: 5/5
  - `ExampleRobolectricTest`: 1/1
  - `ExampleUnitTest`: 1/1
  - `Milestone2FarmingAndMarketTest`: 6/6
  - `Milestone3HomesteadTest`: 7/7
  - `Milestone4VillageLifeTest`: 6/6
  - `Milestone5PolishAndLifeTest`: 6/6
  - `Milestone6RealismAndCharactersTest`: 6/6 *(new: `GlbFileValidator` header/size/version/chunk checks, `CharacterRigNormalizer` m/cm/mm & rotated world transform centering, `CharacterClipResolver` Mixamo/generic name resolution, `CharacterSlotConfigCodec` & `CustomCharacterRepository` round-trip/rotate/scale/reset/rejection, `RealisticLightingController` dynamic 3-band SH & equirectangular sky buffer, and all 6 rebuilt character `.glb` headers + 13 normal-map PNG headers + `materials_manifest.json` `schemaVersion == 2` + `STAGE_PREFETCH_GLB_PATHS.size == 70` + `docs/REALISTIC_CHARACTER_GUIDE.md`)*
  - `StartupAndViewModelTest`: 5/5
  - `VillageMathAndCameraTest`: 5/5
- **Asset & Static Audits:**
  - 3D models: **71 / 71** valid binary `.glb` files (`0` missing external textures; 6 rebuilt M6 rural villagers ranging `264–342 KB` / `4,744–5,580` tris with embedded 256×256 face, 128×128 woven fabric, and 64×64 fabric normal PNGs; 39 non-character `.glb`s patched to bind matching tangent-space `normalTexture`s).
  - Textures: **40** files under `app/src/main/assets/textures/` (~9.4 MB total; 5 upgraded 512×512 seamless generated albedos for mud plaster, woven bamboo, weathered wood, fertile soil, and grass + derived soil/grass variants + 512×512/256×256 Sobel normal maps + `materials_manifest.json` `schemaVersion = 2`).
  - Drawable hygiene: **3** files in `app/src/main/res/drawable/` (all 5 temporary raw generated JPGs deleted).
  - String parity: **596 / 596** unique keys in both `values/strings.xml` and `values-bn/strings.xml` (`0` duplicates, `0` key diffs).
  - Privacy, offline & policy hygiene: **`0` `<uses-permission>`** tags in `AndroidManifest.xml`, `android:allowBackup="false"`, `0` `Color(0x...)` outside `Color.kt`, `0` `fallbackToDestructiveMigration`, `0` offline/cloud/network/SharedPreferences/DataStore leaks, `0` stale `0.5.0` strings in code/manifests/resources, `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` preserved in `metadata.json`.

### 2. Required Manual Verification on a Real Android Device / Emulator
Because **no Android emulator, GPU, ADB, or physical device is available in this environment**, the following could **not** be executed here and must be verified on real Android hardware before release:
1. **Lighting, `AgX` tone mapping & sky IBL reflections:** Verify dynamic 3-band SH transitions (sunrise, noon, dusk, moonlit night, rain), `AgX` color grading & runtime prefiltered sky reflections on **Medium** and **High** (including oxidized tin roof gleam and water highlights), automatic SH-only fallback on entry-level GLES 3.0 GPUs, 3-cascade PCF shadows & refined SSAO/vignette on **High**, and clean switching down to **Low** and back without leaks or visual glitches.
2. **Upgraded PBR textures & 39 normal-mapped `.glb`s:** Visually inspect mud-plaster walls, bamboo *chatai bera*, weathered wood planks, fertile/wet/dry farmland soil, grass, brick, and tin under grazing sunlight to confirm clean tiling, natural matte roughness, and no inverted normal lighting or dark seams.
3. **6 rebuilt procedural villager models & 12-joint animation:** Inspect the player and all 5 NPCs up close (proportions, sculpted heads, embedded 256×256 faces, woven *panjabi*/*lungi*/*gamcha*/*saree* textures, *mathal* hat, and *tupi*) plus elbow/knee bending, idle weight shift, interact reach, and Amina Khala's reduced stride inside her saree (confirming built-in models are not double-scaled by AABB).
4. **Phone-only custom `.glb` import & hot-reload:** In **Settings → Custom Character Models**, pick real `.glb` files (e.g., from MetaPerson Creator, Meshy, Sketchfab, or Prisma3D) via Android's Document Picker (`OpenDocument`), verify auto-scaling/grounding, live 90° rotation, 85%–115% height adjustments, embedded `Idle`/`Walk`/`Run` clip cross-fading (or gentle Mixamo/Humanoid bone fallback), rejection of invalid/`>25 MB` files, graceful fallback to default on a corrupt-but-valid-header `.glb`, persistence across app restart, and **Reset** back to the starter villager without GPU leaks.
5. **Save continuity, FPS & lifecycle:** Confirm existing `v4` (`0.5.0-m5`) saves load seamlessly on `0.6.0-m6`, verify first-person camera hides custom player models properly, test backgrounding/resuming/destroying cleanly across Settings and gameplay, and measure real FPS/thermals across Low/Medium/High.

### 3. Additional Milestone 6 Notes
- **Procedural starter characters:** The 6 rebuilt built-in villagers (`player_villager.glb` and the 5 NPCs) are still procedurally generated starter models — not hand-sculpted Free Fire–level studio character art. True studio-grade human characters can be added on an Android phone by following `docs/REALISTIC_CHARACTER_GUIDE.md`.
- **Previously exported APK unchanged:** `APK_DOWNLOAD/app-debug.apk` (`49,598,141` bytes) was intentionally left unchanged and still holds the earlier `0.4.0-m4` debug APK. Rebuild and copy a fresh `0.6.0-m6` APK when ready to distribute.
