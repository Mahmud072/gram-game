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
- **Status:** **PASSED** (`Build succeeded - the applet is compiled`, passed on attempt 2 after resolving the two API-signature mismatches listed below)
- **Verified artifacts & packaging:**
  - Debug APK (`versionCode = 5`, `versionName = "0.4.0-m4"`) compiled cleanly with all 63 `.glb` models, bundled textures, and 17 `.ogg` audio clips.
  - Room schema v3 (`1.json`, `2.json`, `3.json`) remained untouched with no schema bump required.
  - `applicationId` (`com.aistudio.amargram.bdvrkq`), `namespace` (`com.example`), `signingConfigs`, and `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` preserved untouched.
- **Milestone 4 compile-time issues resolved during verification:**
  1. `LightManager.setShadowOptions(...)` is not exposed in Filament `1.68.5` Java bindings: removed the calls from `GraphicsProfileApplier.kt` and added `sunHighShadows` + `buildSunLight(eng, scn, quality)` in `FilamentVillageEngine.kt` using `LightManager.Builder.shadowOptions(...)`, destroying and recreating `sunEntity` only when switching between `MEDIUM` (`1024px`) and `HIGH` (`1536px`) shadow tiers.
  2. `FlowRow` in the project's Compose BOM does not expose `itemVerticalAlignment`: removed the parameter from `AboutAndInteractOverlays.kt` and `NpcDialogueOverlay.kt`, and added `Modifier.align(Alignment.CenterVertically)` on the pagination counter `Text` inside `FlowRowScope` in `NpcDialogueOverlay.kt`.
  3. Updated `BuildingEntity` constructor calls in `Milestone4VillageLifeTest.kt` to pass `Float` `worldX` and `worldZ` arguments matching `GameEntities.kt`.
  4. *(Prior Milestone 4.0 draft check: removed a duplicate `about_description` entry in `values/strings.xml` before final parity verification.)*

### 1.2 Local JVM & Robolectric Unit Tests (`:app:testDebugUnitTest`)
- **Status:** **PASSED** — **35 / 35 tests passed** (0 failed, 0 errors, 0 skipped, `BUILD SUCCESSFUL in 24s`)
- **Command used** (using Google's Maven Central mirror to avoid `repo1.maven.org` HTTP `429` rate limits while resolving Robolectric's SDK 36 runtime jar):
  ```bash
  ./gradlew :app:testDebugUnitTest \
    -ProbolectricRepoUrl=https://maven-central.storage-download.googleapis.com/maven2 \
    -ProbolectricRepoId=mavenCentral
  ```
- **Test suite breakdown (verified from `app/build/test-results/testDebugUnitTest/*.xml`):**
  - `com.example.Milestone4VillageLifeTest` (Robolectric SDK 36) — **6 / 6 passed** (`1.096s`)
    - `allThirteenMilestone4GlbsExistWithValidBinaryHeaders` (loads all 13 new Milestone 4 `.glb` assets and verifies `glTF` magic, v2 header, and exact byte length, plus PNG signatures for `tex_straw_albedo.png` and `tex_terracotta_albedo.png`)
    - `npcSimulationKeepsShopkeepersStationaryAndWalkersClearOfObstacles` (simulates 180s at `dt = 0.05s` across dry and rainy ticks with fully upgraded buildings; confirms 2 stationary shopkeepers never drift, 3 walking villagers stay finite/in-bounds/out of deep water/clear of colliders and cover `> 10m`, `findNearestWalkingNpcId` resolves properly, and active conversation freezes stride while turning smoothly toward the player)
    - `npcDialogueCoversAllPeriodsWeatherStoriesAndContextTips` (verifies EN/BN non-blank names, roles, greetings across all `DayPeriod`s and `SUNNY`/`RAINY` weather, 3 wrapping micro-stories per NPC, priority ordering of live progress-aware context tips over the 2 evergreen tips per NPC, and stall-linked NPC lookups for `tea_stall` and `market_stall`)
    - `lodPolicyIsMonotonicAndHysteresisPreventsBoundaryFlicker` (verifies monotonic `LOW < MEDIUM < HIGH` cutoffs, point-light budgets `0 / 3 / 5`, `HIGH`-only bloom, far clip, shadow-caster cutoff, animation-throttle distance, `±3m` visibility hysteresis band, and alternate-frame distant animation throttling)
    - `nightLightingPlannerRampsSmoothlyAndRespectsWeather` (verifies midday zero glow, midnight full glow, monotonic dusk ramp and dawn fade, cloudy/rainy twilight warmth boost, and gently bounded candle flicker)
    - `dressingPropCollidersStayClearOfSpawnPlotsBridgeAndBoatsFloatOverWater` (verifies all prop colliders have `blocksCamera = false`, stay clear of player spawn, all 8 crop plots, and the bamboo bridge; confirms both dingi boats float over water with the pond boat outside the `0.56` fish swim radius; confirms 8 uniquely prioritized lantern posts, 11 fixed glowing windows, and 2 Main House windows per level `1..3`)
  - `com.example.AudioSystemTest` (Robolectric SDK 36) — **5 / 5 passed** (`0.474s`)
  - `com.example.Milestone3HomesteadTest` (Robolectric SDK 36) — **7 / 7 passed** (`0.935s`)
  - `com.example.Milestone2FarmingAndMarketTest` (Robolectric SDK 36) — **6 / 6 passed** (`0.714s`) *(including non-destructive v1 → v2 → v3 migration chain)*
  - `com.example.VillageMathAndCameraTest` (JVM) — **5 / 5 passed** (`0.028s`)
  - `com.example.AmarGramDatabaseTest` (Robolectric SDK 36) — **4 / 4 passed** (`11.562s`)
  - `com.example.ExampleRobolectricTest` (Robolectric SDK 36) — **1 / 1 passed** (`0.051s`)
  - `com.example.ExampleUnitTest` (JVM) — **1 / 1 passed** (`0.001s`)

### 1.3 Static, Localization & Asset Checks
- **3D model & texture check (`python3 tools/generate_milestone4_assets.py` + `app/src/main/assets/`):**
  - Validated **63** starter binary glTF 2.0 `.glb` files (**3681.7 KB** generator total; **3698 KB** on disk via `du -sk`, **0** missing textures) — 50 existing Milestone 1–3 `.glb`s untouched plus **13** new Milestone 4 `.glb`s:
    - **5 villager NPCs:** `npc_tea_keeper.glb` (`474` tris, `45.6 KB`), `npc_shopkeeper.glb` (`492` tris, `46.8 KB`), `npc_farmer.glb` (`552` tris, `53.3 KB`), `npc_villager_elder.glb` (`474` tris, `44.8 KB`), `npc_villager_woman.glb` (`556` tris, `49.3 KB`).
    - **8 props, boats & night-lighting meshes:** `dingi_boat.glb` (`120` tris, `16.3 KB`), `haystack.glb` (`162` tris, `15.1 KB`), `clay_pots.glb` (`320` tris, `18.9 KB`), `tube_well.glb` (`162` tris, `17.7 KB`), `wooden_bench.glb` (`120` tris, `14.3 KB`), `market_baskets.glb` (`381` tris, `25.4 KB`), `lantern_post.glb` (`257` tris, `20.6 KB`), `window_glow.glb` (`2` tris, `1.4 KB`).
  - **2 new starter PBR textures:** `tex_straw_albedo.png` and `tex_terracotta_albedo.png` (PNG signatures validated in unit tests).
- **Audio asset check (unchanged from Milestone 3.1):** **17 / 17** Ogg Vorbis `.ogg` files (**516.6 KB** payload total; **523 KB** on disk via `du -sk`, `44.1 kHz`, 5 stereo looping ambience tracks + 12 mono one-shot SFX) plus `README.txt`.
- **Localization parity (`grep` + sorted key `diff`):** **449** unique `<string>` entries in `values/strings.xml` and **449** matching unique entries in `values-bn/strings.xml` (`KEYS_MATCH`, **0** duplicates, **0** key mismatches; 88 new Milestone 4 strings added plus 4 updated).
- **Stale string grep (`0.3.1|০.৩.১|Milestone 3 ·|মাইলস্টোন ৩ ·|arrive in Milestone 4|মাইলস্টোন ৪-এ যুক্ত হবে`):** **0** matches remaining.
- **Offline & storage constraint grep (`app/src/main/java`):** Confirmed **0** occurrences of `SharedPreferences`, `DataStore`, `com.google.firebase`, `Firebase`, `supabase`, `GEMINI_API_KEY`, or `fallbackToDestructiveMigration`.
- **Theming grep (`app/src/main/java`):** Confirmed **0** hardcoded `Color(0x...)` literals outside `app/src/main/java/com/example/ui/theme/Color.kt`.
- **Permissions:** `AndroidManifest.xml` declares **0** `<uses-permission>` tags and keeps `android:allowBackup="false"`.

---

## 2. Not Tested in This Environment (Emulator / Device Required)

Because this build environment has **no Android emulator, GPU, speaker/audio hardware, or ADB access**, the following items have **not** been executed, heard, or visually inspected and **must** be verified manually on the streaming emulator or a physical Android phone:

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
