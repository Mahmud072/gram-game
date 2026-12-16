# Amar Gram (আমার গ্রাম) — Project Overview

**Version:** `0.4.0-m4` (Milestone 4 · Living Village & Release Polish)  
**Platform:** Native Android (`minSdk 24`, `compileSdk 36.1`, `targetSdk 36`, OpenGL ES 3.0)  
**Orientation:** Locked `sensorLandscape` (edge-to-edge full screen)  
**Languages:** Bengali (`bn`, default) and English (`en`)  
**Connectivity:** 100% offline single-player — zero Firebase, Firestore, Supabase, DataStore, SharedPreferences, accounts, or internet permissions.

## Verified Technology Stack
- **Language:** Kotlin + Coroutines & Flow
- **UI & HUD:** Jetpack Compose + Material 3 (bundled offline fonts: `Tiro Bangla` + `Hind Siliguri`)
- **3D Engine:** Direct Google Filament `1.68.5` (`filament-android`, `gltfio-android`, `filament-utils-android`, Apache 2.0, 16 KB memory page aligned)
  - *Why not SceneView?* SceneView `4.79.0` requires `compileSdk 37`, AGP `9.4+`, and JVM `21` (newer than this project's `compileSdk 36` / AGP `9.1.1` / JVM `11`), while legacy SceneView `2.x`/`3.x` ships Filament binaries without 16 KB page alignment.
- **Database:** Android Room `2.7.0` with KSP (Schema v3, `MIGRATION_1_2`, `MIGRATION_2_3`, WAL journaling, exported JSON schema, explicit non-destructive migrations)

## Milestone Status
- **Milestone 1 (Implemented):** Compact ~90m × 90m Bangladeshi village (`tin_house`, `outdoor_kitchen`, neighbor `mud_house` & `brick_house`, `tea_stall`, `market_stall`, `mosque`, `school`, `pond_ghat`, `bamboo_bridge`, mud & red-brick roads, 8 farmland plots, decorative flooded rice paddies, 2 build sites, instanced coconut/betel-nut/banana/shade trees, bamboo groves, bushes, bamboo fences), articulated starter villager character, First Person & Third Person cameras with smooth transitions & collision pullback, landscape multi-touch controls (joystick, look pad, jump, run toggle, camera switch, TPS zoom, contextual interact), transparent Main Menu over live orbiting 3D village, complete 9-entity Room database, save/load + 15s throttled autosave + New Game confirmation, day/night cycle & Sunny/Cloudy/Rainy weather with dynamic wet-ground roughness, Low/Medium/High graphics profiles, Bengali/English runtime switching, and placeholder audio registry.
- **Milestone 2 (Implemented):** Full offline farming loop across 8 individual 3D beds with facing-biased proximity targeting and a translucent golden selection frame; one-tap primary quick action (*Till*, *Water*, *Harvest*, *Plant*) plus full **Farm Plot Inspector Sheet** (with uproot confirmation); 4-stage instanced starter `.glb` crops (`Potato` 1.0d, `Rice` 1.5d, `Tomato` 2.0d) with per-plot dry/wet/fertilized PBR soil tinting & roughness; deterministic `CropGrowthEngine` (pauses when dry without rotting, auto-waters on rain for 25 in-game hours, `1.35×` fertilizer speed & `+1` bonus yield, immediate overnight evaluation on sleep); light farmer energy (`0..100`) restored free by resting at home or via `৳ 10` hot tea (`+35` energy) at the Roadside Tea Stall; upgraded unique tools (*Steel Hoe*, *Large Watering Can*); HUD-accessible categorized **Inventory**; in-world **Rural Bazar** (*Buy*, *Sell*, *History* transaction ledger, with `M3` badges on upcoming feed & materials); and Room Schema v2 with non-destructive `MIGRATION_1_2`.
- **Milestone 3 (Implemented):** Pond fish farming at the Pond Ghat (release 6 fingerlings for `৳ 120`, feed with Fish Feed, one-tap catch of mature fish — calm sheet with no timing-bar mini-game); animal farming (`Chicken`, `Duck` in the Chicken Shelter; `Cow` in the Cow Shed) bought directly from built shelters, with individual and bulk feed/collect actions, eggs/milk/fish sold at the Rural Bazar, and deterministic `LivestockGrowthEngine` (pauses production/growth when hungry; animals and fish never die); instant construction & upgrades with Taka plus bazaar materials (`Bamboo`, `Brick`, `Tin`) for Chicken Shelter (L0→L1→L2, cap 4/8), Cow Shed (L0→L1→L2, cap 2/4), and Main House (L1→L2→L3 with `brick_house.glb` rotated `180°` and `world.progressionStage` updated); dynamic shelter colliders with automatic player ejection if built underfoot; 9 new starter `.glb` models (50 total) rendered via `BuildingRenderer` and zero-allocation instanced `AnimalAndFishRenderer` pools (wandering poultry/cattle + swimming pond fish); 10 auto-tracked village missions (`MissionsOverlay` with HUD claimable badge and `৳` reward claiming); and Room Schema v3 with non-destructive `MIGRATION_2_3` and legacy save backfill.
- **Milestone 3.1 — Offline Audio (`0.3.1-m3`, Implemented):** 17 original, royalty-free procedural starter Ogg Vorbis (`.ogg`, 44.1 kHz, 516.6 KB total) clips (5 stereo looping ambience beds + 12 mono one-shot SFX) and active native `MediaPlayer` + `SoundPool` playback in `VillageAudioManager`. Includes 5-layer smooth day/night/weather ambience mixing (also active on the transparent Main Menu), overlay/pause ducking (with un-ducked Settings preview), 4-surface footsteps (`WOOD`, `BRICK`, `MUD`, `GRASS`), occasional distance-attenuated ambient animal calls for owned species, `AudioManager` audio focus & hardware volume rocker binding, and lifecycle pause/resume.
- **Milestone 4 (`0.4.0-m4`, Implemented):** Offline cast of 5 villager NPCs with distinct starter `.glb` outfits (2 stationary shopkeepers anchored behind their counters: *Karim Chacha* at the Tea Stall and *Rahim Mia* at the Rural Bazar; 3 strolling neighbors following waypoint loops with collision resolution and soft player yielding: *Malek Bhai*, *Shamsul Kaku*, and *Amina Khala*). Includes a bottom-anchored `NpcDialogueOverlay` with 3 tabs (*Greeting* varying by time-of-day and rain, 3 rotating rural *Stories* per villager, and live progress-aware + evergreen *Tips*), smooth turn-to-face behavior, secondary HUD *Talk* chip, and direct *Buy Tea* / *Open Bazar* shortcuts. Expands village life with 8 new dressing/boat/lighting `.glb` assets (63 total): haystacks, clay pots, tube wells, wooden benches, market baskets/sacks, 2 gently bobbing wooden *dingi* boats (pond & canal), 8 bamboo hanging *hariken* lantern posts, 13 flush dusk-to-dawn glowing window accents (including Main House L1/L2/L3 alignment), and quality-tiered warm Filament point lights (`LOW=0`, `MEDIUM=3`, `HIGH=5` + subtle bloom). Adds `VillageLodPolicy` + `SceneLodManager` for throttled, hysteresis-buffered (`±3m`) prop/bush culling, distant shadow-caster cutoffs, alternate-frame distant NPC/animal animation throttling, per-quality camera far-clip & fog scaling, and descriptive Settings graphics notes.

## Local Offline Storage Notice
All progress is saved strictly on-device in Android Room (`amar_gram_offline.db`). There is no cloud backup or sync. Uninstalling the app or clearing app data permanently deletes locally saved progress.

## Exporting & Regenerating Starter Assets
1. Open this project directly in Android Studio (no NDK or C/C++ toolchain required).
2. To regenerate the 63 starter binary `.glb` files (27 base + 14 M2 farming + 9 M3 buildings & animals + 13 M4 NPCs, props, boats & lighting) and procedural PBR textures/normal maps:
   ```bash
   python3 tools/generate_starter_assets.py
   python3 tools/generate_farming_assets.py
   python3 tools/generate_milestone3_assets.py
   python3 tools/generate_milestone4_assets.py
   ```
3. To regenerate the 17 procedural starter Ogg Vorbis `.ogg` audio clips (requires `ffmpeg` with `libvorbis`):
   ```bash
   python3 tools/generate_audio_assets.py
   ```
4. To upgrade visuals or sound with your own photorealistic Blender/CC0 models or licensed `.ogg` recordings, replace the matching files listed in `docs/ASSET_REQUIREMENTS.md`.
