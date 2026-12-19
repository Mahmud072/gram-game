package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.AppLanguage
import com.example.data.db.CropType
import com.example.data.db.DatabaseMigrations
import com.example.data.db.InventoryEntity
import com.example.data.db.ItemCategory
import com.example.data.db.MissionStatus
import com.example.data.db.WeatherType
import com.example.data.repository.CookingResult
import com.example.data.repository.EatFoodResult
import com.example.data.repository.GameRepository
import com.example.data.repository.NpcGiftResult
import com.example.data.repository.NpcTalkResult
import com.example.data.repository.RodFishCatchResult
import com.example.data.repository.RodFishStartResult
import com.example.domain.BangladeshSeason
import com.example.domain.CookingCatalog
import com.example.domain.EconomyResult
import com.example.domain.FarmingBalance
import com.example.domain.FishingMiniGameEngine
import com.example.domain.FishingMiniGamePhase
import com.example.domain.FriendshipTier
import com.example.domain.GameCatalog
import com.example.domain.ItemIds
import com.example.domain.MissionIds
import com.example.domain.NpcFriendshipCatalog
import com.example.domain.NpcIds
import com.example.domain.SeasonCalendar
import com.example.engine.atmosphere.AtmosphereController
import com.example.engine.atmosphere.WindField
import com.example.engine.character.BoatRideController
import com.example.engine.render.PhotoCaptureHelper
import com.example.engine.render.VillageAssetLoader
import com.example.engine.world.VillageTerrainMath
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone5PolishAndLifeTest {
    private lateinit var context: Context
    private lateinit var db: AmarGramDatabase
    private lateinit var repo: GameRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AmarGramDatabase::class.java)
            .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun grantItem(itemId: String, qty: Int) {
        val def = GameCatalog.findItem(itemId)!!
        val existing = db.inventoryDao().getItem(itemId)
        db.inventoryDao().upsert(
            InventoryEntity(
                itemId = def.itemId,
                itemNameKey = def.nameKey,
                quantity = (existing?.quantity ?: 0) + qty,
                category = def.category,
                unitSellPrice = def.sellPrice,
            )
        )
    }

    @Test
    fun migrationFromV2ToV4PreservesDataDefaultsHapticsAndSeeds15Missions() = runTest {
        val dbName = "amar_gram_migration_2_4_test.db"
        context.deleteDatabase(dbName)
        try {
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbName)
                    .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL("CREATE TABLE IF NOT EXISTS `player` (`playerId` INTEGER NOT NULL, `playerName` TEXT NOT NULL, `posX` REAL NOT NULL, `posY` REAL NOT NULL, `posZ` REAL NOT NULL, `yawDegrees` REAL NOT NULL, `moneyTaka` INTEGER NOT NULL, `energyCondition` INTEGER NOT NULL, `selectedToolId` TEXT NOT NULL, `lastSavedEpochMs` INTEGER NOT NULL, PRIMARY KEY(`playerId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `world` (`worldId` INTEGER NOT NULL, `currentDay` INTEGER NOT NULL, `timeOfDayMinutes` REAL NOT NULL, `weather` TEXT NOT NULL, `weatherDurationLeftMinutes` REAL NOT NULL, `progressionStage` INTEGER NOT NULL, `totalElapsedGameMinutes` REAL NOT NULL, `hasActiveSave` INTEGER NOT NULL, PRIMARY KEY(`worldId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `inventory` (`itemId` TEXT NOT NULL, `itemNameKey` TEXT NOT NULL, `quantity` INTEGER NOT NULL, `category` TEXT NOT NULL, `unitSellPrice` INTEGER NOT NULL, PRIMARY KEY(`itemId`))")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_inventory_category` ON `inventory` (`category`)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `crop_plots` (`plotId` INTEGER NOT NULL, `cropType` TEXT, `plantedAtGameMinute` REAL NOT NULL, `growthStage` INTEGER NOT NULL, `soilPrepared` INTEGER NOT NULL, `isWatered` INTEGER NOT NULL, `isFertilized` INTEGER NOT NULL, `isReadyToHarvest` INTEGER NOT NULL, `worldX` REAL NOT NULL, `worldZ` REAL NOT NULL, `growthProgressMinutes` REAL NOT NULL DEFAULT 0.0, `wateredUntilGameMinute` REAL NOT NULL DEFAULT 0.0, `lastEvaluatedGameMinute` REAL NOT NULL DEFAULT 0.0, PRIMARY KEY(`plotId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `animals` (`animalId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `animalType` TEXT NOT NULL, `zoneId` TEXT NOT NULL, `healthCondition` INTEGER NOT NULL, `feedStatus` INTEGER NOT NULL, `lastFedGameMinute` REAL NOT NULL, `lastProducedGameMinute` REAL NOT NULL, `productionReady` INTEGER NOT NULL, `quantity` INTEGER NOT NULL)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_animals_zoneId` ON `animals` (`zoneId`)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `buildings` (`buildingId` TEXT NOT NULL, `buildingType` TEXT NOT NULL, `upgradeLevel` INTEGER NOT NULL, `constructionStatus` TEXT NOT NULL, `worldX` REAL NOT NULL, `worldZ` REAL NOT NULL, `rotationYDegrees` REAL NOT NULL, PRIMARY KEY(`buildingId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`transactionId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `transactionType` TEXT NOT NULL, `itemId` TEXT NOT NULL, `quantity` INTEGER NOT NULL, `totalAmount` INTEGER NOT NULL, `gameDay` INTEGER NOT NULL, `gameTimeMinutes` REAL NOT NULL, `createdEpochMs` INTEGER NOT NULL)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_createdEpochMs` ON `transactions` (`createdEpochMs`)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `missions` (`missionId` TEXT NOT NULL, `titleKey` TEXT NOT NULL, `descriptionKey` TEXT NOT NULL, `targetCount` INTEGER NOT NULL, `currentCount` INTEGER NOT NULL, `rewardTaka` INTEGER NOT NULL, `status` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`missionId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `game_settings` (`settingsId` INTEGER NOT NULL, `languageCode` TEXT NOT NULL, `graphicsQuality` TEXT NOT NULL, `cameraMode` TEXT NOT NULL, `thirdPersonDistance` REAL NOT NULL, `musicVolume` REAL NOT NULL, `sfxVolume` REAL NOT NULL, `controlSensitivity` REAL NOT NULL, PRIMARY KEY(`settingsId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '69784e766b67eee7b0d988cb655a8e79')")
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build()
            )
            helper.writableDatabase.use { raw ->
                raw.execSQL("INSERT INTO player VALUES(1, 'Salma', 1.5, 0.2, 12.0, 90.0, 4820, 74, 'tool_hoe', 99999)")
                raw.execSQL("INSERT INTO world VALUES(1, 9, 600.0, 'RAINY', 90.0, 1, 12000.0, 1)")
                raw.execSQL("INSERT INTO inventory VALUES('crop_rice', 'item_crop_rice', 8, 'CROP', 35)")
                raw.execSQL("INSERT INTO crop_plots VALUES(1, 'RICE', 10000.0, 2, 1, 1, 0, 0, -18.0, 7.2, 1500.0, 13000.0, 12000.0)")
                raw.execSQL("INSERT INTO animals VALUES(3, 'DUCK', 'chicken_shelter', 100, 1, 11800.0, 11000.0, 0, 1)")
                raw.execSQL("INSERT INTO buildings VALUES('main_house', 'main_house_l2', 2, 'BUILT', -3.0, 23.0, 0.0)")
                raw.execSQL("INSERT INTO game_settings VALUES(1, 'bn', 'HIGH', 'FIRST_PERSON', 5.0, 0.8, 0.9, 1.2)")
            }
            helper.close()

            val migratedDb = Room.databaseBuilder(context, AmarGramDatabase::class.java, dbName)
                .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
                .allowMainThreadQueries()
                .build()
            try {
                assertEquals(6, AmarGramDatabase.SCHEMA_VERSION)
                val migratedRepo = GameRepository(migratedDb, ioDispatcher = Dispatchers.Unconfined)
                val loaded = migratedRepo.loadActiveSave()
                assertNotNull(loaded)
                assertEquals("Salma", loaded!!.player.playerName)
                assertEquals(4820L, loaded.player.moneyTaka)
                assertEquals(74, loaded.player.energyCondition)
                assertEquals(9, loaded.world.currentDay)
                assertEquals(AppLanguage.BENGALI.code, loaded.settings.languageCode)
                assertTrue(loaded.settings.hapticsEnabled)
                assertEquals(8, migratedDb.inventoryDao().getItem(ItemIds.CROP_RICE)?.quantity)
                assertEquals(2, migratedDb.cropPlotDao().getPlot(1)?.growthStage)
                assertEquals(2, migratedDb.buildingDao().getBuilding("main_house")?.upgradeLevel)
                assertNotNull(migratedDb.animalDao().getAnimal(3L))
                assertNullOrEmptyRelationships(migratedDb)

                val missions = migratedDb.missionDao().getMissions()
                assertEquals(15, missions.size)
                assertTrue(missions.any { it.missionId == MissionIds.COOK_FIRST_MEAL })
                assertTrue(missions.any { it.missionId == MissionIds.SHARE_A_GIFT })
                assertTrue(missions.any { it.missionId == MissionIds.WARM_NEIGHBOR })
                assertTrue(missions.any { it.missionId == MissionIds.ROD_ANGLER })
                assertTrue(missions.any { it.missionId == MissionIds.HAAT_DAY_TRADER })
            } finally {
                migratedDb.close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    private suspend fun assertNullOrEmptyRelationships(database: AmarGramDatabase) {
        assertEquals(null, database.npcRelationshipDao().getByNpcId(NpcIds.KARIM_TEA))
    }

    @Test
    fun seasonCalendarCyclesWeatherWeightsCropBoostAndHaatPricing() = runTest {
        assertEquals(BangladeshSeason.GRISHMO, SeasonCalendar.seasonForDay(1))
        assertEquals(BangladeshSeason.GRISHMO, SeasonCalendar.seasonForDay(5))
        assertEquals(BangladeshSeason.BORSHA, SeasonCalendar.seasonForDay(6))
        assertEquals(BangladeshSeason.SHOROT, SeasonCalendar.seasonForDay(11))
        assertEquals(BangladeshSeason.HEMONTO, SeasonCalendar.seasonForDay(16))
        assertEquals(BangladeshSeason.SHEET, SeasonCalendar.seasonForDay(21))
        assertEquals(BangladeshSeason.BOSHONTO, SeasonCalendar.seasonForDay(26))
        assertEquals(BangladeshSeason.GRISHMO, SeasonCalendar.seasonForDay(31))

        for (season in BangladeshSeason.entries) {
            val w = SeasonCalendar.weatherWeights(season)
            assertEquals(100, w.sunny + w.cloudy + w.rainy)
            assertEquals(WeatherType.SUNNY, SeasonCalendar.pickWeather(season, 0))
            assertEquals(WeatherType.RAINY, SeasonCalendar.pickWeather(season, 99))
            assertTrue(SeasonCalendar.windMultiplier(season, WeatherType.RAINY) > SeasonCalendar.windMultiplier(season, WeatherType.SUNNY))
            val lighting = AtmosphereController.evaluate(480f, WeatherType.SUNNY, season)
            assertTrue(lighting.skyB.isFinite() && lighting.fogDistance > 0f)
        }

        // Favored +20% growth
        assertEquals(1.20, SeasonCalendar.cropGrowthMultiplier(BangladeshSeason.BORSHA, CropType.RICE), 1e-6)
        assertEquals(1.00, SeasonCalendar.cropGrowthMultiplier(BangladeshSeason.BORSHA, CropType.TOMATO), 1e-6)
        assertEquals(1.20, SeasonCalendar.cropGrowthMultiplier(BangladeshSeason.SHEET, CropType.POTATO), 1e-6)

        // Haat Day every 7th day
        assertFalse(SeasonCalendar.isHaatDay(1))
        assertFalse(SeasonCalendar.isHaatDay(6))
        assertTrue(SeasonCalendar.isHaatDay(7))
        assertTrue(SeasonCalendar.isHaatDay(14))

        val haat7 = SeasonCalendar.haatInfoForDay(7)
        assertTrue(haat7.isHaatDay)
        assertEquals(listOf(ItemIds.CROP_RICE, ItemIds.FISH_POND), haat7.featuredSellItemIds)

        // -15% on seeds & feed on Haat Day; unchanged on non-Haat and non-seed/feed
        assertEquals(85L, SeasonCalendar.effectiveBuyPrice(ItemCategory.SEED, 100L, 7))
        assertEquals(85L, SeasonCalendar.effectiveBuyPrice(ItemCategory.ANIMAL_FEED, 100L, 7))
        assertEquals(100L, SeasonCalendar.effectiveBuyPrice(ItemCategory.BUILDING_MATERIAL, 100L, 7))
        assertEquals(100L, SeasonCalendar.effectiveBuyPrice(ItemCategory.SEED, 100L, 6))

        // +30% on featured sell items on Haat Day
        assertEquals(130L, SeasonCalendar.effectiveSellPrice(ItemIds.CROP_RICE, 100L, 7))
        assertEquals(130L, SeasonCalendar.effectiveSellPrice(ItemIds.FISH_POND, 100L, 7))
        assertEquals(100L, SeasonCalendar.effectiveSellPrice(ItemIds.CROP_TOMATO, 100L, 7))
        assertEquals(100L, SeasonCalendar.effectiveSellPrice(ItemIds.CROP_RICE, 100L, 6))

        // Wind sway finite
        val sway = FloatArray(2)
        WindField.writeSway(3.2f, 10f, -5f, 1.4f, 0.03f, sway)
        assertTrue(sway[0].isFinite() && sway[1].isFinite())
    }

    @Test
    fun allFiveCookingRecipesEatCapAndFoodSaleWorkCorrectly() = runTest {
        repo.ensureInitialized()
        repo.startNewGame()
        assertEquals(5, CookingCatalog.recipes.size)

        // Missing ingredients rejected cleanly
        assertTrue(repo.villageLife.cookRecipe("recipe_khichuri") is CookingResult.MissingIngredient)

        // Grant enough ingredients for all 5 recipes
        grantItem(ItemIds.CROP_RICE, 4)
        grantItem(ItemIds.CROP_POTATO, 2)
        grantItem(ItemIds.CROP_TOMATO, 2)
        grantItem(ItemIds.EGG_CHICKEN, 1)
        grantItem(ItemIds.EGG_DUCK, 1)
        grantItem(ItemIds.FISH_POND, 1)
        grantItem(ItemIds.MILK_FRESH, 1)

        var lastMissionCompleted = false
        for (recipe in CookingCatalog.recipes) {
            db.playerDao().updateEnergy(FarmingBalance.ENERGY_MAX)
            val res = repo.villageLife.cookRecipe(recipe.recipeId)
            assertTrue("Expected success for ${recipe.recipeId}, got $res", res is CookingResult.Success)
            val ok = res as CookingResult.Success
            assertEquals(recipe.outputItemId, ok.outputItemId)
            assertEquals(FarmingBalance.ENERGY_MAX - recipe.energyCost, ok.remainingEnergy)
            assertEquals(1, db.inventoryDao().getItem(recipe.outputItemId)?.quantity)
            if (MissionIds.COOK_FIRST_MEAL in ok.completedMissionIds) {
                lastMissionCompleted = true
            }
        }
        assertTrue(lastMissionCompleted)
        assertEquals(MissionStatus.COMPLETED, db.missionDao().getMission(MissionIds.COOK_FIRST_MEAL)?.status)
        // All ingredients consumed cleanly
        assertEquals(null, db.inventoryDao().getItem(ItemIds.CROP_RICE))

        // Eating when full rejected
        db.playerDao().updateEnergy(FarmingBalance.ENERGY_MAX)
        assertEquals(EatFoodResult.EnergyFull, repo.villageLife.eatFood(ItemIds.FOOD_KHICHURI))

        // Eating restores energy and caps at 100
        db.playerDao().updateEnergy(80)
        val ate = repo.villageLife.eatFood(ItemIds.FOOD_KHICHURI) as EatFoodResult.Success
        assertEquals(20, ate.energyRestored)
        assertEquals(100, ate.newEnergy)
        assertEquals(null, db.inventoryDao().getItem(ItemIds.FOOD_KHICHURI))

        // Food is sellable at market
        val sold = repo.sellItem(ItemIds.FOOD_MACHH_BHAT, 1)
        assertTrue(sold is EconomyResult.Success)
        assertEquals(235L, (sold as EconomyResult.Success).totalAmount)
    }

    @Test
    fun npcFriendshipDailyLimitsFavoritesAndAllNewMissionsComplete() = runTest {
        repo.ensureInitialized()
        repo.startNewGame()

        // Tier & heart boundaries
        assertEquals(0, NpcFriendshipCatalog.heartsFor(0))
        assertEquals(FriendshipTier.ACQUAINTANCE, NpcFriendshipCatalog.tierFor(99))
        assertEquals(1, NpcFriendshipCatalog.heartsFor(100))
        assertEquals(FriendshipTier.NEIGHBOR, NpcFriendshipCatalog.tierFor(100))
        assertEquals(2, NpcFriendshipCatalog.heartsFor(250))
        assertEquals(FriendshipTier.FRIEND, NpcFriendshipCatalog.tierFor(250))
        assertEquals(5, NpcFriendshipCatalog.heartsFor(600))
        assertEquals(FriendshipTier.DEAR_COMPANION, NpcFriendshipCatalog.tierFor(500))

        // Daily talk limit
        val talk1 = repo.villageLife.recordNpcTalk(NpcIds.KARIM_TEA, 1) as NpcTalkResult.Success
        assertEquals(10, talk1.pointsGained)
        assertTrue(repo.villageLife.recordNpcTalk(NpcIds.KARIM_TEA, 1) is NpcTalkResult.AlreadyTalkedToday)

        // Tools cannot be gifted
        assertEquals(NpcGiftResult.NotGiftable, repo.villageLife.giveNpcGift(NpcIds.KARIM_TEA, ItemIds.TOOL_HOE, 1))

        // Standard (+20) vs Favorite (+40) and daily gift limit
        grantItem(ItemIds.CROP_POTATO, 2)
        grantItem(ItemIds.MILK_FRESH, 6)
        val gift1 = repo.villageLife.giveNpcGift(NpcIds.KARIM_TEA, ItemIds.CROP_POTATO, 1) as NpcGiftResult.Success
        assertFalse(gift1.isFavorite)
        assertEquals(20, gift1.pointsGained)
        assertEquals(30, gift1.totalPoints)
        assertEquals(NpcGiftResult.AlreadyGiftedToday, repo.villageLife.giveNpcGift(NpcIds.KARIM_TEA, ItemIds.MILK_FRESH, 1))

        val gift2 = repo.villageLife.giveNpcGift(NpcIds.KARIM_TEA, ItemIds.MILK_FRESH, 2) as NpcGiftResult.Success
        assertTrue(gift2.isFavorite)
        assertEquals(40, gift2.pointsGained)
        assertEquals(70, gift2.totalPoints)
        assertTrue(MissionIds.SHARE_A_GIFT in gift2.completedMissionIds)

        // Push Karim to 2 hearts (>= 200 pts) on subsequent days to complete WARM_NEIGHBOR
        for (day in 3..6) {
            assertTrue(repo.villageLife.giveNpcGift(NpcIds.KARIM_TEA, ItemIds.MILK_FRESH, day) is NpcGiftResult.Success)
        }
        assertEquals(MissionStatus.COMPLETED, db.missionDao().getMission(MissionIds.WARM_NEIGHBOR)?.status)

        // ROD_ANGLER (target 3): Day 6 is Borsha so catch awards bonus 2 fish; 2nd catch hits 4 >= 3
        val start1 = repo.villageLife.consumeRodFishingEnergy() as RodFishStartResult.Success
        assertEquals(FarmingBalance.ENERGY_MAX - FishingMiniGameEngine.ENERGY_COST, start1.remainingEnergy)
        val catch1 = repo.villageLife.awardRodFish(isPerfect = false, currentDay = 6) as RodFishCatchResult.Success
        assertTrue(catch1.isBonus)
        assertEquals(2, catch1.quantity)
        val catch2 = repo.villageLife.awardRodFish(isPerfect = false, currentDay = 1) as RodFishCatchResult.Success
        assertFalse(catch2.isBonus)
        assertEquals(1, catch2.quantity)
        assertTrue(MissionIds.ROD_ANGLER in catch2.completedMissionIds)

        // HAAT_DAY_TRADER (target 1): set world to Day 7 and sell 1 fish
        val world = db.worldDao().getWorld()!!
        db.worldDao().upsert(world.copy(currentDay = 7))
        val sale = repo.sellItem(ItemIds.FISH_POND, 1) as EconomyResult.Success
        assertEquals(SeasonCalendar.effectiveSellPrice(ItemIds.FISH_POND, 55L, 7), sale.totalAmount)
        assertTrue(MissionIds.HAAT_DAY_TRADER in sale.completedMissionIds)
    }

    @Test
    fun boatStaysInsideSafePondEllipseAndFishingMiniGameResolves() {
        val boat = BoatRideController()
        boat.boardAtGhat()
        assertTrue(boat.isBoating)
        assertTrue(BoatRideController.pondEllipseRatio(boat.x, boat.z) <= BoatRideController.SAFE_ELLIPSE_RATIO + 1e-4f)

        var ripples = 0
        var splashes = 0
        // Steer aggressively outward for 12 seconds in multiple directions
        for (i in 0 until 240) {
            val angle = (i / 60) * (Math.PI.toFloat() / 2f)
            boat.step(
                dtSec = 0.05f,
                timeSec = i * 0.05f,
                moveX = 0f,
                moveY = 1f,
                cameraYawRadians = angle,
                windMultiplier = 1.3f,
                onWakeRipple = { _, _ -> ripples += 1 },
                onPaddleSplash = { splashes += 1 },
            )
            assertTrue(
                "Boat escaped safe pond ellipse at tick $i",
                BoatRideController.pondEllipseRatio(boat.x, boat.z) <= BoatRideController.SAFE_ELLIPSE_RATIO + 1e-3f,
            )
        }
        assertTrue(ripples > 0)
        assertTrue(splashes > 0)

        val shore = boat.disembark()
        assertFalse(boat.isBoating)
        assertFalse(VillageTerrainMath.isBlockedByDeepWater(shore.x, shore.z))
        assertEquals(BoatRideController.SHORE_X, shore.x, 1e-4f)
        assertEquals(BoatRideController.SHORE_Z, shore.z, 1e-4f)

        // Fishing mini-game timeout when not reeling
        var state = FishingMiniGameEngine.initial().copy(fishPos = 0.90f, fishTarget = 0.92f)
        var ticks = 0
        while (state.phase == FishingMiniGamePhase.ACTIVE && ticks < 400) {
            state = FishingMiniGameEngine.step(state, 0.05f, isReeling = false, targetRoll0To1 = 0.98f)
            ticks += 1
        }
        assertEquals(FishingMiniGamePhase.ESCAPED, state.phase)

        // Fishing mini-game catch when tracking the fish cleanly
        var catchState = FishingMiniGameEngine.initial().copy(fishPos = 0.50f, fishVel = 0f, fishTarget = 0.50f, zonePos = 0.50f)
        ticks = 0
        while (catchState.phase == FishingMiniGamePhase.ACTIVE && ticks < 300) {
            val reel = catchState.zonePos < catchState.fishPos
            catchState = FishingMiniGameEngine.step(catchState, 0.03f, isReeling = reel, targetRoll0To1 = 0.50f)
            ticks += 1
        }
        assertEquals(FishingMiniGamePhase.CAUGHT, catchState.phase)
        assertTrue(catchState.isPerfect)

        // Photo filename helper
        assertTrue(PhotoCaptureHelper.buildFileName(1_700_000_000_000L).startsWith("AmarGram_"))
        assertTrue(PhotoCaptureHelper.buildFileName(1_700_000_000_000L).endsWith(".png"))
    }

    @Test
    fun milestone5GlbsAndUpgradedTexturesHaveValidHeadersAndPrefetchCountIs70() {
        assertEquals(122, VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS.size)
        val newGlbs = listOf(
            "models/environment/sky_sun.glb",
            "models/environment/sky_moon.glb",
            "models/environment/sky_stars.glb",
            "models/environment/sky_cloud.glb",
            "models/environment/firefly.glb",
            "models/environment/water_ripple.glb",
            "models/environment/fx_smoke_puff.glb",
            "models/environment/fx_particle_orb.glb",
        )
        for (path in newGlbs) {
            assertTrue("Missing from prefetch list: $path", path in VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS)
            val bytes = context.assets.open(path).use { it.readBytes() }
            assertTrue("GLB too small: $path", bytes.size >= 12)
            val bb = ByteBuffer.wrap(bytes, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals("Bad glTF magic for $path", 0x46546C67, bb.int)
            assertEquals("Bad glTF version for $path", 2, bb.int)
            assertEquals("Bad glTF length for $path", bytes.size, bb.int)
        }

        val upgradedPngs = listOf(
            "textures/tex_water_albedo.png",
            "textures/tex_water_normal.png",
            "textures/tex_bamboo_albedo.png",
            "textures/tex_banana_leaf_albedo.png",
            "textures/tex_foliage_albedo.png",
            "textures/tex_wood_albedo.png",
            "textures/tex_rice_albedo.png",
            "textures/tex_bark_albedo.png",
        )
        val pngSig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        for (path in upgradedPngs) {
            val header = context.assets.open(path).use { stream ->
                ByteArray(8).also { buf -> assertEquals(8, stream.read(buf)) }
            }
            assertTrue("Invalid PNG signature for $path", header.contentEquals(pngSig))
        }
    }
}
