# Amar Gram (আমার গ্রাম) — Asset Requirements & Inventory

All **71** 3D models currently shipped under `app/src/main/assets/models/` (including the 6 rebuilt Milestone 6 semi-realistic procedural rural villagers and Milestone 5 sky/weather/FX models) are **real, spec-compliant binary glTF 2.0 (`.glb`) starter assets** paired with seamless PBR albedo and tangent-space normal textures. They are **not** final hand-sculpted studio character scans. For a step-by-step Android-phone-only guide on importing external realistic human `.glb` characters (without copying any third-party game), see `docs/REALISTIC_CHARACTER_GUIDE.md`.

## Drop-In Replacement Contract (Zero Code Changes)
- **Format:** Binary glTF 2.0 (`.glb`), right-handed **Y-up**, **1 unit = 1 meter** (custom `.glb` imports selected in **Settings → Custom Character Models** are also auto-scaled, centered, and grounded from their bounding box, with live 90° rotate and 85%–115% height controls).
- **Pivot:** Bottom-center at `y = 0.0` (ground contact), facing `-Z` or `+Z` matching the notes below.
- **Textures:** Either embed PBR textures inside the `.glb` (recommended for phone exports and self-contained custom imports) or reference files in `app/src/main/assets/textures/`. Calibrate matte natural surfaces to high roughness (`0.78–0.95`) to avoid plastic sheen.

## 1. 3D Models (`app/src/main/assets/models/`)

| Asset Path | Status | Target Triangle Budget | Approx. Scale (m) | Notes / Orientation |
| :--- | :--- | :---: | :---: | :--- |
| `characters/player_villager.glb` | Rebuilt Procedural Starter (M6, 5,580 tris, 328 KB) | 8,000–18,000 | H `1.74` | Modern-rural hero (*panjabi*, *gamcha*, tapered trousers). Faces `+Z`. Embedded clips (`Idle`/`Walk`/`Run`/`Interact`) auto-play with smooth cross-fades; else 12-node hierarchy (`pelvis`, `torso`, `neck`, `head`, `arm_left/right`, `forearm_left/right`, `leg_left/right`, `shin_left/right`) or Mixamo/Humanoid fallback animates procedurally. |
| `characters/npc_tea_keeper.glb` | Rebuilt Procedural Starter (M6, 5,348 tris, 327 KB) | 6,000–14,000 | H `1.71` | Karim Chacha (Tea Stall keeper, stationary; teal shirt, green-check *lungi*, *gamcha*, mustache). Embedded 256×256 face & fabric/normal PNGs. |
| `characters/npc_shopkeeper.glb` | Rebuilt Procedural Starter (M6, 5,136 tris, 342 KB) | 6,000–14,000 | H `1.75` (incl. *tupi*) | Rahim Mia (Rural Bazar keeper, stationary; off-white *panjabi*, white *tupi*, navy-check *lungi*). Embedded 256×256 face & fabric/normal PNGs. |
| `characters/npc_farmer.glb` | Rebuilt Procedural Starter (M6, 5,556 tris, 329 KB) | 6,000–14,000 | H `1.87` (incl. *mathal* tip; crown `1.72`) | Malek Bhai (walking farmer; olive shirt, red *gamcha*, brown-check *lungi*, conical *mathal* hat). Embedded 256×256 face & fabric/normal PNGs. |
| `characters/npc_villager_elder.glb` | Rebuilt Procedural Starter (M6, 5,136 tris, 330 KB) | 6,000–14,000 | H `1.68` | Shamsul Kaku (walking elder; cream *panjabi*, olive-check *lungi*, silver-grey hair/beard). Embedded 256×256 face & fabric/normal PNGs. |
| `characters/npc_villager_woman.glb` | Rebuilt Procedural Starter (M6, 4,744 tris, 264 KB) | 6,000–14,000 | H `1.60` | Amina Khala (walking neighbor; pleated terracotta *tant saree* with gold *paar*, diagonal *achol*, *khopa* bun, crimson *tip*). Reduced stride swing keeps feet inside saree. |
| `buildings/tin_house.glb` | Starter Placeholder | 4,000–12,000 | `8.4 × 5.8 × 4.8` | Hero homestead Level 1; front veranda faces `-Z`. |
| `buildings/tin_house_l2.glb` | Starter Placeholder (M3, 726 tris) | 4,000–14,000 | `8.4 × 5.8` footprint | Hero homestead Level 2 (improved tin-brick); door/veranda faces `-Z`. |
| `buildings/chicken_shelter_l1.glb` | Starter Placeholder (M3, 210 tris) | 1,000–3,500 | `~3.9 × 2.7 × 2.5` | Bamboo & corrugated-tin poultry coop (cap 4); front faces `-Z` (`yaw = 0°`). |
| `buildings/chicken_shelter_l2.glb` | Starter Placeholder (M3, 270 tris) | 1,500–4,500 | `~3.9 × 2.7 × 2.5` | Brick-plinth expanded poultry coop (cap 8); front faces `-Z` (`yaw = 0°`). |
| `buildings/cow_shed_l1.glb` | Starter Placeholder (M3, 238 tris) | 1,200–4,000 | `~4.0 × 2.9 × 3.0` | Open bamboo & tin *goalghor* (cap 2); front faces `-Z` (placed at `yaw = 90°`). |
| `buildings/cow_shed_l2.glb` | Starter Placeholder (M3, 296 tris) | 1,800–5,000 | `~4.0 × 2.9 × 3.0` | Brick-pillar expanded *goalghor* (cap 4); front faces `-Z` (placed at `yaw = 90°`). |
| `buildings/outdoor_kitchen.glb` | Starter Placeholder | 1,500–4,000 | `3.6 × 2.7 × 2.6` | Door faces `-Z`. |
| `buildings/mud_house.glb` | Starter Placeholder | 2,500–8,000 | `6.4 × 4.6 × 4.1` | Veranda faces `-Z`. |
| `buildings/brick_house.glb` | Starter Placeholder | 3,000–9,000 | `7.6 × 5.4 × 4.0` | Front faces `+Z`. Also reused for Hero Main House Level 3 rotated `yaw = 180°` so the door faces the courtyard (`-Z`). |
| `buildings/tea_stall.glb` | Starter Placeholder | 1,500–4,500 | `4.4 × 2.8 × 2.7` | Open counter faces `+Z`. |
| `buildings/market_stall.glb` | Starter Placeholder | 1,500–4,500 | `5.4 × 3.2 × 3.3` | Open-sided shed. |
| `buildings/mosque.glb` | Starter Placeholder | 4,000–12,000 | `10.2 × 8.6 × 10.5` | Front entrance faces `+Z`. |
| `buildings/school.glb` | Starter Placeholder | 3,000–8,000 | `13.8 × 5.8 × 4.7` | Veranda faces `+Z`. |
| `trees/coconut_tree.glb` | Starter Placeholder (Instanced) | 1,200–3,500 | H `10.4` | Double-sided arched fronds. |
| `trees/betel_nut_tree.glb` | Starter Placeholder (Instanced) | 800–2,000 | H `11.3` | Slender palm. |
| `trees/banana_tree.glb` | Starter Placeholder (Instanced) | 800–2,200 | H `3.4` | Double-sided broad leaves. |
| `trees/shade_tree.glb` | Starter Placeholder (Instanced) | 2,000–6,000 | H `8.5` | Mango/jackfruit/banyan canopy. |
| `trees/bamboo_grove.glb` | Starter Placeholder (Instanced) | 1,500–4,000 | H `9.5` | Clustered culms. |
| `vegetation/bush.glb` | Starter Placeholder (Instanced) | 300–1,000 | H `1.0` | Low tropical shrub. |
| `vegetation/rice_clump.glb` | Starter Placeholder | 120–400 | H `0.7` | Decorative paddy tuft (individual crop plots use `farming/crop_*.glb`). |
| `farming/crop_plot_dry.glb` | Starter Placeholder (Instanced ×8) | 150–600 | `3.96 × 2.8 × 0.16` | Flat fallow dry soil + outer bunds (`plot_soil_dry`). |
| `farming/crop_plot_tilled.glb` | Starter Placeholder (Instanced ×8) | 300–900 | `3.96 × 2.8 × 0.22` | 6 sculpted soil ridges (`plot_soil_tilled`); per-plot roughness & tint driven by moisture/fertilizer. |
| `farming/crop_plot_highlight.glb` | Starter Placeholder | 80–200 | `4.1 × 2.9` | Sunlit-gold translucent L-corner selection frame (`BLEND`). |
| `farming/crop_rice_s0.glb` .. `crop_rice_s3.glb` | Starter Placeholder (Instanced ×8 each) | 200–1,200 | `3.6 × 2.4`, H `0.15–0.95` | 4-stage rice (seedlings → young shoots → leafy green → golden harvest heads). |
| `farming/crop_potato_s0.glb` .. `crop_potato_s3.glb` | Starter Placeholder (Instanced ×8 each) | 200–1,200 | `3.6 × 2.4`, H `0.10–0.55` | 4-stage potato foliage & mature yellowing haulms/tubers. |
| `farming/crop_tomato_s0.glb` .. `crop_tomato_s3.glb` | Starter Placeholder (Instanced ×8 each) | 250–1,400 | `3.6 × 2.4`, H `0.14–1.05` | 4-stage staked tomato plants with red fruit clusters at stage 3. |
| `environment/village_terrain.glb` | Starter Placeholder | 15,000–30,000 | `136 × 136` | Must match `VillageTerrainMath.terrainHeight`. |
| `environment/village_roads.glb` | Starter Placeholder | 1,000–3,000 | Map-aligned | Brick road, mud lanes, courtyard. |
| `environment/village_water.glb` | Starter Placeholder | 300–1,000 | Map-aligned | Pond + canal alpha-blend planes. |
| `environment/pond_ghat.glb` | Starter Placeholder | 400–1,500 | `2.6 × 3.0 × 1.1` | Steps descend into `+X`. |
| `environment/bamboo_bridge.glb` | Starter Placeholder | 800–2,500 | `2.2 × 7.6 × 1.5` | Spans `Z` across canal. |
| `environment/bamboo_fence.glb` | Starter Placeholder (Instanced) | 150–600 | `3.0 × 0.1 × 1.2` | Modular along `X`. |
| `environment/signpost.glb` | Starter Placeholder (Instanced) | 100–350 | H `1.5` | Landmark marker. |
| `environment/build_site.glb` | Starter Placeholder | 150–400 | `4.0 × 3.0` | Staked Level 0 slot shown by `BuildingRenderer` until Chicken Shelter / Cow Shed is built. |
| `environment/paddy_field.glb` | Starter Placeholder (Instanced) | 400–1,200 | `11.2 × 9.0` | Decorative flooded paddy bed. |
| `environment/rain_sheet.glb` | Starter Placeholder | 260–500 | Radius `11` | Camera-following falling streaks. |
| `environment/dingi_boat.glb` | Starter Placeholder (Instanced ×2, M4, 120 tris) | 600–2,000 | L `~3.8` | Curved wooden rural *dingi* boat; gently bobs on the pond and canal. |
| `environment/haystack.glb` | Starter Placeholder (Instanced ×4, M4, 162 tris) | 400–1,200 | `~1.8 × 1.8 × 2.2` | Stacked paddy-straw *kherer gada* (`tex_straw_albedo.png`). |
| `environment/clay_pots.glb` | Starter Placeholder (Instanced ×6, M4, 320 tris) | 300–1,000 | Cluster `~0.8` | Terracotta *kalshi* & water-pot cluster (`tex_terracotta_albedo.png`). |
| `environment/tube_well.glb` | Starter Placeholder (Instanced ×2, M4, 162 tris) | 350–1,200 | `~1.1 × 1.1 × 1.25` | Cast-iron village hand-pump on a concrete pad. |
| `environment/wooden_bench.glb` | Starter Placeholder (Instanced ×4, M4, 120 tris) | 200–800 | `~1.5 × 0.55 × 0.85` | Slatted rustic rural timber bench. |
| `environment/market_baskets.glb` | Starter Placeholder (Instanced ×5, M4, 381 tris) | 400–1,400 | Cluster `~1.1` | Woven bamboo baskets and grain sacks for bazar & courtyard dressing. |
| `environment/lantern_post.glb` | Starter Placeholder (Instanced ×8, M4, 257 tris) | 300–1,000 | H `~2.6` | Bamboo post with hanging *hariken* globe (`lantern_glass` material tinted/emissive at dusk/night). |
| `environment/window_glow.glb` | Starter Placeholder (Instanced ×13, M4, 2 tris) | 2–24 | `1.0 × 1.0` quad | Flush `BLEND` emissive window accent (`window_glow` material, shown dusk-to-dawn). |
| `animals/chicken.glb` | Starter Placeholder (Instanced ×8, M3, 312 tris) | 800–2,500 | H `~0.46` | Starter rural Bangladeshi hen; faces `+Z`. Zero-alloc wandering pool in `AnimalAndFishRenderer`. |
| `animals/duck.glb` | Starter Placeholder (Instanced ×8, M3, 280 tris) | 800–2,500 | H `~0.48` | Starter village duck; faces `+Z`. Zero-alloc wandering pool in `AnimalAndFishRenderer`. |
| `animals/cow.glb` | Starter Placeholder (Instanced ×4, M3, 472 tris) | 1,800–4,500 | L `~1.95`, H `~1.22` | Starter Bangladeshi *deshi* cow; faces `+Z`. Zero-alloc wandering pool in `AnimalAndFishRenderer`. |
| `animals/pond_fish.glb` | Starter Placeholder (Instanced ×6, M3, 69 tris) | 150–600 | Real-world (scaled `0.62–1.18×`) | Starter *rui*-style pond fish; faces `+Z`. Swims inside pond and rises near surface when ready to catch. |

## 2. PBR Textures (`app/src/main/assets/textures/`) — 40 Files (~9.4 MB, Manifest Schema v2)
See `app/src/main/assets/materials/materials_manifest.json` (`schemaVersion: 2`) for calibrated metallic/roughness and normal-map references. In Milestone 6, **39** non-character `.glb` files were updated to bind matching tangent-space `normalTexture`s wherever `NORMAL` and `TEXCOORD_0` attributes exist.
- **Photorealistic Seamless Albedo (512×512) & 512×512 Sobel Normal Maps:** `tex_mud_plaster_albedo.jpg`, `tex_bamboo_albedo.png`, `tex_wood_albedo.png`, `tex_furrow_soil_albedo.png`, `tex_grass_albedo.jpg`, `tex_brick_albedo.jpg`, `tex_tin_albedo.jpg`, `tex_mud_albedo.jpg` (+ `*_normal.png`).
- **Derived Photographic Variants & 256×256 Normal Maps:** `tex_wet_soil_albedo.jpg`, `tex_dry_soil_albedo.jpg`, `tex_grass_dry_albedo.jpg`, `tex_concrete_albedo.jpg`, `tex_sand_albedo.jpg`, `tex_stone_albedo.jpg`, `tex_bark_albedo.png` (256×256 normals for `dry_soil`, `concrete`, `stone`, `sand`, `bark`).
- **Procedural & Specialized Starter (PNG):** `tex_foliage_albedo.png`, `tex_banana_leaf_albedo.png`, `tex_rice_albedo.png`, `tex_rice_golden_albedo.png` (256×256, M2), `tex_tomato_fruit_albedo.png` (128×128, M2), `tex_feather_warm_albedo.png` (M3), `tex_cow_hide_albedo.png` (M3), `tex_fish_scale_albedo.png` (M3), `tex_straw_albedo.png` (128×128, M4), `tex_terracotta_albedo.png` (128×128, M4), `tex_water_albedo.png` (+ normal).

## 3. Audio Assets (`app/src/main/assets/audio/`) — 17 / 17 Starter Clips (516.6 KB total)
All **17** `.ogg` cues are bundled as **original, royalty-free synthesized/procedural starter Ogg Vorbis files** (44.1 kHz, generated via `python3 tools/generate_audio_assets.py` + `ffmpeg`/`libvorbis`, packaged uncompressed via `noCompress`). They are **not** studio or field recordings. Replace any file using the exact same filename to drop in licensed/CC0 recordings with zero code changes.

- **Ambience (5 stereo looping tracks, `MediaPlayer`, overlap-crossfaded):**
  - `ambience_village_day.ogg` (`9.00s`, `107.3 KB`), `ambience_village_night.ogg` (`9.00s`, `94.8 KB`), `ambience_birds.ogg` (`10.00s`, `30.5 KB`), `ambience_wind.ogg` (`8.00s`, `103.9 KB`), `ambience_rain.ogg` (`8.00s`, `107.4 KB`).
- **Sound Effects (12 mono one-shots, `SoundPool`):**
  - `sfx_footstep_grass.ogg` (`0.24s`, `5.9 KB`), `sfx_footstep_mud.ogg` (`0.26s`, `5.8 KB`), `sfx_footstep_brick.ogg` (`0.17s`, `5.1 KB`), `sfx_footstep_wood.ogg` (`0.22s`, `5.3 KB`), `sfx_water_splash.ogg` (`0.56s`, `8.7 KB`), `sfx_farm_dig.ogg` (`0.34s`, `6.5 KB`), `sfx_farm_water.ogg` (`0.62s`, `9.4 KB`), `sfx_farm_harvest.ogg` (`0.48s`, `6.2 KB`), `sfx_animal_chicken.ogg` (`0.44s`, `5.0 KB`), `sfx_animal_duck.ogg` (`0.46s`, `5.1 KB`), `sfx_animal_cow.ogg` (`0.78s`, `5.7 KB`), `sfx_ui_click.ogg` (`0.08s`, `4.1 KB`).
