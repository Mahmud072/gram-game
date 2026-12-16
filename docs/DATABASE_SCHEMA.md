# Amar Gram (আমার গ্রাম) — Room Database Schema

**Database Name:** `amar_gram_offline.db`  
**Schema Version:** `3` (exported via KSP to `app/schemas/`)  
**Journal Mode:** `WRITE_AHEAD_LOGGING` (crash-safe local persistence)  
**Migration Policy:** Explicit `Migration(from, to)` objects in `DatabaseMigrations.ALL_MIGRATIONS`. `fallbackToDestructiveMigration()` is strictly forbidden so user saves are never silently wiped.

> No 3D models, textures, animations, or audio files are stored in Room. Only structured game state lives here.

## Entities (9 Tables)

1. **`player`** (singleton `playerId = 1`) — `playerName`, `posX`, `posY`, `posZ`, `yawDegrees`, `moneyTaka` (`Long`, non-negative), `energyCondition`, `selectedToolId`, `lastSavedEpochMs`.
2. **`world`** (singleton `worldId = 1`) — `currentDay`, `timeOfDayMinutes` (`0..1440`), `weather` (`SUNNY|CLOUDY|RAINY`), `weatherDurationLeftMinutes`, `progressionStage`, `totalElapsedGameMinutes`, `hasActiveSave`.
3. **`inventory`** (`@PrimaryKey itemId`, indexed on `category`) — `itemNameKey`, `quantity`, `category` (10 enum categories), `unitSellPrice`. Unique `itemId` prevents duplicate item rows.
4. **`crop_plots`** (`@PrimaryKey plotId`) — `cropType` (nullable), `plantedAtGameMinute`, `growthStage` (`0..3`), `soilPrepared`, `isWatered`, `isFertilized`, `isReadyToHarvest`, `worldX`, `worldZ`, plus v2 columns (`REAL NOT NULL DEFAULT 0.0`): `growthProgressMinutes`, `wateredUntilGameMinute`, `lastEvaluatedGameMinute`.
5. **`animals`** (`@PrimaryKey autoGenerate animalId`, indexed on `zoneId`) — `animalType` (`CHICKEN|DUCK|COW|POND_FISH_BATCH`), `zoneId`, `healthCondition`, `feedStatus`, `lastFedGameMinute`, `lastProducedGameMinute`, `productionReady`, `quantity`, plus v3 columns (`REAL NOT NULL DEFAULT 0.0`): `fedUntilGameMinute`, `progressMinutes`, `lastEvaluatedGameMinute`.
6. **`buildings`** (`@PrimaryKey buildingId`) — `buildingType`, `upgradeLevel`, `constructionStatus` (`LOCKED|SITE|BUILT`), `worldX`, `worldZ`, `rotationYDegrees`.
7. **`transactions`** (`@PrimaryKey autoGenerate transactionId`, indexed on `createdEpochMs`) — `transactionType` (`BUY|SELL|UPGRADE|REWARD`), `itemId`, `quantity`, `totalAmount`, `gameDay`, `gameTimeMinutes`, `createdEpochMs`.
8. **`missions`** (`@PrimaryKey missionId`) — `titleKey`, `descriptionKey`, `targetCount`, `currentCount`, `rewardTaka`, `status` (`ACTIVE|COMPLETED|CLAIMED`), `sortOrder`.
9. **`game_settings`** (singleton `settingsId = 1`) — `languageCode` (`bn|en`), `graphicsQuality` (`LOW|MEDIUM|HIGH`), `cameraMode` (`FIRST_PERSON|THIRD_PERSON`), `thirdPersonDistance`, `musicVolume`, `sfxVolume`, `controlSensitivity`. Preserved across New Game resets.

## Migrations
- **`MIGRATION_1_2` (Non-destructive):** Adds `growthProgressMinutes`, `wateredUntilGameMinute`, and `lastEvaluatedGameMinute` (`REAL NOT NULL DEFAULT 0.0`) to `crop_plots` via `ALTER TABLE`, preserving all existing Milestone 1 player, world, inventory, plot, and settings rows. On `loadActiveSave()`, any legacy v1 save missing `tool_hoe` receives it automatically without disturbing existing items.
- **`MIGRATION_2_3` (Non-destructive):** Adds `fedUntilGameMinute`, `progressMinutes`, and `lastEvaluatedGameMinute` (`REAL NOT NULL DEFAULT 0.0`) to `animals` via `ALTER TABLE`, preserving all existing Milestone 1/2 rows (and chaining cleanly from v1 → v2 → v3). On `loadActiveSave()`, `MissionTracker.backfillAndReconcileLocked()` removes any unclaimed legacy `explore_village` mission row, inserts the 10 Milestone 3 missions via `INSERT OR IGNORE`, and reconciles already-built structures/flock counts against those missions.

## Transaction & Validation Rules
- `startNewGame()` runs inside `database.withTransaction`, clears the 8 world/player tables while preserving `game_settings`, and seeds starter player (`৳ 1,500`, energy `100`), world, starter inventory (`tool_hand`, `tool_hoe`, `tool_watering_can`, `seed_rice = 6`, `seed_potato = 3`, `fertilizer_compost = 2`), 8 crop plots, 5 buildings/sites (using canonical `BuildingIds.*` and `CHICKEN_SITE_YAW`/`COW_SITE_YAW`), and 10 Milestone 3 starter missions via `MissionTracker.seedFreshMissionsLocked()`.
- `saveProgress()` runs inside `database.withTransaction`, rejects `NaN`/`Infinity`, clamps coordinates inside playable bounds, and is invoked only periodically (every 15s when dirty), on manual Save, before opening the Market/buying tea, after resting/weather cycle, or on `ON_STOP`/return to menu — **never** per rendered frame.
- `FarmingRepository` (`tillPlot`, `plantCrop`, `waterPlot`, `fertilizePlot`, `harvestPlot`, `uprootPlot`, `syncCropGrowth`) runs every action inside `database.withTransaction`, validating plot state, energy (`0..100`, with Steel Hoe & Large Watering Can discounts), and seed/compost stock atomically. `harvestPlot` also advances `m_first_harvest`.
- `HomesteadRepository` (`syncLivestock`, `stockPondFingerlings`, `feedPondFish`, `catchPondFish`, `buyAnimal`, `feedAnimal`, `feedAllInZone`, `collectAnimal`, `collectAllInZone`, `upgradeOrBuildBuilding`, `claimMission`) runs every pond, livestock, instant building upgrade, and mission reward claim inside `database.withTransaction`. Hungry animals and fish simply pause growth/production (never dying) via deterministic `LivestockGrowthEngine`. `upgradeOrBuildBuilding` atomically validates and deducts Taka plus required materials (`MAT_BAMBOO`, `MAT_BRICK`, `MAT_TIN`), updates `world.progressionStage` when upgrading `main_house`, and logs an `UPGRADE` ledger row. `claimMission` credits `rewardTaka`, marks the mission `CLAIMED`, and logs a `REWARD` ledger row.
- `restAndAdvanceWorld()` atomically persists the morning world state, restores energy to `100`, and evaluates both overnight crop growth and overnight livestock/pond-fish production (reporting `livestockNewlyReadyCount`).
- `loadActiveSave()` evaluates pending crop/livestock progress, backfills missing starter `tool_hoe` on v1 saves, and runs `MissionTracker.backfillAndReconcileLocked()`.
- `buyItem()`, `sellItem()`, and `buyTeaAtStall()` run inside `database.withTransaction`, reject `quantity <= 0` and integer overflow (`Math.addExact`/`Math.multiplyExact`), enforce `maxOwned` (`AlreadyOwned` for unique upgraded tools), reject `unitSellPrice <= 0` (`NotSellable`), reject full-energy tea (`EnergyFull`), block negative balances, merge quantities on matching `itemId`, and write an immutable `transactions` audit row. `sellItem()` also advances `m_bazar_trader`.
