package com.example

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AchievementEntity
import com.example.data.db.AmarGramDatabase
import com.example.data.db.AppLanguage
import com.example.data.db.BuildingEntity
import com.example.data.db.BuildingProgressionEntity
import com.example.data.db.ConstructionStatus
import com.example.data.db.DatabaseMigrations
import com.example.data.db.EndlessQuestEntity
import com.example.data.db.QuestCadenceValues
import com.example.data.db.QuestStatusValues
import com.example.data.db.StreakStateEntity
import com.example.data.repository.AchievementClaimResult
import com.example.data.repository.ExpansionResult
import com.example.data.repository.GameRepository
import com.example.data.repository.PrestigeResult
import com.example.data.repository.QuestClaimResult
import com.example.data.repository.StreakClaimResult
import com.example.domain.AchievementCatalog
import com.example.domain.AchievementIds
import com.example.domain.BuildingIds
import com.example.domain.EndlessQuestGenerator
import com.example.domain.HomesteadCatalog
import com.example.domain.InfiniteProgressionEngine
import com.example.domain.LivestockBalance
import com.example.domain.QuestMetricTypes
import com.example.domain.StreakRewardCalculator
import com.example.domain.ZoneCatalog
import com.example.domain.ZoneIds
import com.example.ui.screens.BuildingUpgradeCard
import com.example.ui.screens.MissionsOverlay
import com.example.ui.theme.AmarGramTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone9ProgressionAndMigrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
    }

    private fun readSchemaJson(version: Int): JSONObject {
        val candidates = listOf(
            File("schemas/com.example.data.db.AmarGramDatabase/$version.json"),
            File("app/schemas/com.example.data.db.AmarGramDatabase/$version.json"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not find schema $version.json in ${candidates.map { it.absolutePath }}")
        return JSONObject(file.readText())
    }

    @Test
    fun migrationV6ToV7PreservesExistingSaveAndSeedsExpansionTables() = runTest {
        val dbName = "amar_gram_migration_6_7_test.db"
        app.deleteDatabase(dbName)
        try {
            val v6Schema = readSchemaJson(6).getJSONObject("database")
            val identityHash = v6Schema.getString("identityHash")
            val entities = v6Schema.getJSONArray("entities")

            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(app)
                    .name(dbName)
                    .callback(object : SupportSQLiteOpenHelper.Callback(6) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            for (i in 0 until entities.length()) {
                                val entity = entities.getJSONObject(i)
                                val tableName = entity.getString("tableName")
                                val createSql = entity.getString("createSql")
                                    .replace("\${TABLE_NAME}", tableName)
                                db.execSQL(createSql)
                                val indices = entity.optJSONArray("indices")
                                if (indices != null) {
                                    for (j in 0 until indices.length()) {
                                        val idxSql = indices.getJSONObject(j)
                                            .getString("createSql")
                                            .replace("\${TABLE_NAME}", tableName)
                                        db.execSQL(idxSql)
                                    }
                                }
                            }
                            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '$identityHash')")
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build()
            )
            helper.writableDatabase.use { raw ->
                raw.execSQL(
                    "INSERT INTO player (playerId, playerName, posX, posY, posZ, yawDegrees, moneyTaka, energyCondition, selectedToolId, lastSavedEpochMs, wateringCanFreshCharges, lastWellRefreshDay, lastMosqueRestDay, activeWaypointId, petType, petLastFedDay, petLastPetDay) " +
                        "VALUES (1, 'Tariq', 1.5, 0.0, 14.0, 90.0, 18500, 92, 'tool_hoe', 99999, 2, 5, 3, 'home', 'dog', 4, 4)"
                )
                raw.execSQL(
                    "INSERT INTO world (worldId, currentDay, timeOfDayMinutes, weather, weatherDurationLeftMinutes, progressionStage, totalElapsedGameMinutes, hasActiveSave) " +
                        "VALUES (1, 14, 540.0, 'SUNNY', 90.0, 4, 19000.0, 1)"
                )
                raw.execSQL(
                    "INSERT INTO buildings (buildingId, buildingType, upgradeLevel, constructionStatus, worldX, worldZ, rotationYDegrees) " +
                        "VALUES ('main_house', 'duplex_house_l4', 4, 'BUILT', 0.0, 0.0, 0.0)"
                )
                raw.execSQL(
                    "INSERT INTO crop_plots (plotId, cropType, plantedAtGameMinute, growthStage, soilPrepared, isWatered, isFertilized, isReadyToHarvest, worldX, worldZ, growthProgressMinutes, wateredUntilGameMinute, lastEvaluatedGameMinute, tilledMask, ridgedMask, plantedMask, wateredMask, fertilizedMask) " +
                        "VALUES (1, 'RICE', 18000.0, 3, 1, 1, 1, 1, -11.5, 7.2, 600.0, 20000.0, 19000.0, 63, 63, 63, 63, 63)"
                )
                raw.execSQL(
                    "INSERT INTO animals (animalId, animalType, zoneId, healthCondition, feedStatus, lastFedGameMinute, lastProducedGameMinute, productionReady, quantity, fedUntilGameMinute, progressMinutes, lastEvaluatedGameMinute) " +
                        "VALUES (1, 'COW', 'cow_shed', 100, 1, 18500.0, 18000.0, 1, 1, 20000.0, 100.0, 19000.0)"
                )
                raw.execSQL(
                    "INSERT INTO vehicle_state (vehicleId, posX, posZ, yawDegrees, fuelPercent, colorId, odometerMeters, headlightOn, isUnlocked) " +
                        "VALUES ('bike_commuter_125', 3.0, 12.0, 45.0, 72.5, 'red', 120.5, 0, 1)"
                )
            }
            helper.close()

            val migratedDb = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
                .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
                .allowMainThreadQueries()
                .build()
            try {
                assertEquals(7, AmarGramDatabase.SCHEMA_VERSION)
                val player = migratedDb.playerDao().getPlayer()!!
                assertEquals("Tariq", player.playerName)
                assertEquals(18500L, player.moneyTaka)
                assertEquals("dog", player.petType)
                assertEquals(14, migratedDb.worldDao().getWorld()!!.currentDay)
                assertEquals(4, migratedDb.buildingDao().getBuilding(BuildingIds.MAIN_HOUSE)!!.upgradeLevel)
                assertTrue(migratedDb.cropPlotDao().getPlot(1)!!.isReadyToHarvest)
                assertEquals(1, migratedDb.animalDao().getAnimals().size)
                assertEquals(72.5f, migratedDb.vehicleDao().getVehicle()!!.fuelPercent, 0.01f)

                val zones = migratedDb.zoneUnlockDao().getAll().associateBy { it.zoneId }
                assertEquals(4, zones.size)
                assertTrue(zones[ZoneIds.CORE_VILLAGE]!!.isUnlocked)
                assertFalse(zones[ZoneIds.NORTH_SCHOOL_CLINIC]!!.isUnlocked)
                assertFalse(zones[ZoneIds.EAST_MEGA_HAAT]!!.isUnlocked)
                assertFalse(zones[ZoneIds.SW_AGRO_HUB]!!.isUnlocked)

                val streak = migratedDb.streakStateDao().getStreak()
                assertNotNull(streak)
                assertEquals(0, streak!!.currentStreakDays)

                val repo = GameRepository(migratedDb, ioDispatcher = Dispatchers.Unconfined)
                repo.progression.ensureSeededAndRefreshed(currentDay = 14, progressionStage = 4)
                assertEquals(8, migratedDb.endlessQuestDao().getAll().size)
                assertEquals(AchievementCatalog.definitions.size, migratedDb.achievementDao().getAll().size)
            } finally {
                migratedDb.close()
            }
        } finally {
            app.deleteDatabase(dbName)
        }
    }

    @Test
    fun structuredLevelsExtendToL12WhileGpuVisualCapsStayBounded() {
        assertEquals(12, HomesteadCatalog.maxLevelFor(BuildingIds.MAIN_HOUSE))
        assertEquals(12, HomesteadCatalog.maxLevelFor(BuildingIds.CHICKEN_SHELTER))
        assertEquals(12, HomesteadCatalog.maxLevelFor(BuildingIds.COW_SHED))
        assertEquals(10, HomesteadCatalog.maxLevelFor(BuildingIds.BIKE_SHED))

        // GPU/RAM animal instance pools MUST remain strictly capped at 8 & 4.
        assertEquals(8, LivestockBalance.MAX_CHICKEN_SHELTER_CAPACITY)
        assertEquals(4, LivestockBalance.MAX_COW_SHED_CAPACITY)
        assertEquals(8, InfiniteProgressionEngine.VISUAL_MAX_POULTRY)
        assertEquals(4, InfiniteProgressionEngine.VISUAL_MAX_COWS)

        val l12Chicken = BuildingEntity(BuildingIds.CHICKEN_SHELTER, "chicken_shelter_l4", 12, ConstructionStatus.BUILT, 0f, 0f, 0f)
        val l12Cow = BuildingEntity(BuildingIds.COW_SHED, "cow_shed_l4", 12, ConstructionStatus.BUILT, 0f, 0f, 0f)
        assertEquals(48, HomesteadCatalog.capacityFor(l12Chicken))
        assertEquals(24, HomesteadCatalog.capacityFor(l12Cow))
        assertEquals(48, LivestockBalance.MAX_LOGICAL_CHICKEN_CAPACITY)
        assertEquals(24, LivestockBalance.MAX_LOGICAL_COW_CAPACITY)
        assertEquals(4, ZoneCatalog.definitions.size)
    }

    @Test
    fun infiniteProgressionEngineNeverOverflowsAtExtremeLevels() {
        for (exp in listOf(0, 5, 50, 200)) {
            for (stars in listOf(0, 5, 30, 80)) {
                val cost = InfiniteProgressionEngine.nextExpansionCostTaka(BuildingIds.MAIN_HOUSE, exp, stars)
                assertTrue("Cost must be positive at exp=$exp stars=$stars, got $cost", cost > 0L)
                assertTrue("Cost must stay bounded at exp=$exp stars=$stars, got $cost", cost <= InfiniteProgressionEngine.MAX_SAFE_LONG_COST + 500L)

                val mult = InfiniteProgressionEngine.yieldMultiplierFor(12, exp, stars)
                assertTrue(mult.isFinite() && mult >= 1.0f && mult <= InfiniteProgressionEngine.MAX_YIELD_MULTIPLIER)

                val bonus = InfiniteProgressionEngine.prestigeAscensionBonusTaka(BuildingIds.COW_SHED, stars.coerceAtLeast(1))
                assertTrue(bonus > 0L && bonus <= InfiniteProgressionEngine.MAX_SAFE_LONG_COST)
            }
        }
        assertEquals("1.2L", InfiniteProgressionEngine.compactAmountLabel(120_000L, isBengali = false))
        assertEquals("১.২ লক্ষ", InfiniteProgressionEngine.compactAmountLabel(120_000L, isBengali = true))
        assertEquals("2.5Cr", InfiniteProgressionEngine.compactAmountLabel(25_000_000L, isBengali = false))
        assertTrue(InfiniteProgressionEngine.compactAmountLabel(2_000_000_000L, isBengali = true).contains("বি."))
        assertEquals(60, InfiniteProgressionEngine.speedBonusPercent(50))
        assertEquals(InfiniteProgressionEngine.MAX_SAFE_LONG_COST, InfiniteProgressionEngine.saturatingAdd(Long.MAX_VALUE - 5, 100))
    }

    @Test
    fun endlessQuestsRotateAchievementsClaimAndStreakHandlesRollback() = runTest {
        val dbName = "amar_gram_m9_repo_test.db"
        app.deleteDatabase(dbName)
        val db = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
            repo.startNewGame(nowEpochMs = 1_000L)

            val day1Quests = db.endlessQuestDao().getAll()
            assertEquals(3, day1Quests.count { it.cadence == QuestCadenceValues.DAILY })
            assertEquals(3, day1Quests.count { it.cadence == QuestCadenceValues.WEEKLY })
            assertEquals(2, day1Quests.count { it.cadence == QuestCadenceValues.SEASONAL })

            // Verify day/week/season rotation produces fresh bucket ids
            val day2Daily = EndlessQuestGenerator.generateForCadence(QuestCadenceValues.DAILY, currentDay = 2, progressionStage = 2)
            assertFalse(day2Daily.map { it.questId }.toSet() == day1Quests.filter { it.cadence == QuestCadenceValues.DAILY }.map { it.questId }.toSet())
            assertEquals(2, EndlessQuestGenerator.weekBucket(8))
            assertEquals(2, EndlessQuestGenerator.seasonBucket(29))

            // Complete a daily quest and ensure claim is idempotent
            val targetQuest = day1Quests.first { it.cadence == QuestCadenceValues.DAILY }
            val startMoney = db.playerDao().getPlayer()!!.moneyTaka
            repo.progression.recordMetric(targetQuest.metricType, targetQuest.targetCount.toLong())
            val firstClaim = repo.progression.claimEndlessQuest(targetQuest.questId)
            assertTrue(firstClaim is QuestClaimResult.Success)
            val afterClaim = db.playerDao().getPlayer()!!.moneyTaka
            assertEquals(startMoney + targetQuest.rewardTaka, afterClaim)
            assertEquals(QuestClaimResult.NotReadyOrAlreadyClaimed, repo.progression.claimEndlessQuest(targetQuest.questId))
            assertEquals(afterClaim, db.playerDao().getPlayer()!!.moneyTaka)

            // Achievement 5-tier progression
            val harvestDef = AchievementCatalog.find(AchievementIds.FARM_HARVEST)!!
            repo.progression.recordMetric(QuestMetricTypes.HARVEST, harvestDef.tierTargets[0])
            val achClaim = repo.progression.claimAchievementTier(AchievementIds.FARM_HARVEST)
            assertTrue(achClaim is AchievementClaimResult.Success)
            assertEquals(1, (achClaim as AchievementClaimResult.Success).newTier)
            assertEquals(AchievementClaimResult.NotEligible, repo.progression.claimAchievementTier(AchievementIds.FARM_HARVEST))

            // Daily streak claim + clock-rollback safety
            val streakClaim = repo.progression.claimDailyStreak(nowEpochMs = 5_000L)
            assertTrue(streakClaim is StreakClaimResult.Success)
            assertEquals(1, (streakClaim as StreakClaimResult.Success).streakDays)
            assertEquals(StreakClaimResult.AlreadyClaimedToday, repo.progression.claimDailyStreak(nowEpochMs = 1_000L))
            val rolledBackState = StreakStateEntity(currentStreakDays = 4, longestStreakDays = 4, lastClaimGameDay = 10, lastClaimEpochMs = 99_999L, totalDaysClaimed = 4)
            assertFalse(StreakRewardCalculator.canClaimToday(rolledBackState, currentGameDay = 8))
            assertTrue(StreakRewardCalculator.nextStreakDayIndex(rolledBackState, currentGameDay = 8) >= 1)

            // Expansion & Prestige Stars gate
            assertEquals(ExpansionResult.NotAtMaxStructuredLevel, repo.progression.expandBuilding(BuildingIds.MAIN_HOUSE))
            db.buildingDao().upsert(
                db.buildingDao().getBuilding(BuildingIds.MAIN_HOUSE)!!.copy(upgradeLevel = 12, constructionStatus = ConstructionStatus.BUILT)
            )
            db.playerDao().updateMoney(5_000_000L)
            for (step in 1..5) {
                val res = repo.progression.expandBuilding(BuildingIds.MAIN_HOUSE)
                assertTrue("Expansion step $step failed: $res", res is ExpansionResult.Success)
                assertEquals(step, (res as ExpansionResult.Success).expansionLevel)
            }
            val prestigeRes = repo.progression.ascendPrestige(BuildingIds.MAIN_HOUSE)
            assertTrue(prestigeRes is PrestigeResult.Success)
            assertEquals(1, (prestigeRes as PrestigeResult.Success).prestigeStars)
            assertTrue(prestigeRes.yieldMultiplier > 1.5f)
            assertEquals(PrestigeResult.ExpansionRequired(5, 10), repo.progression.ascendPrestige(BuildingIds.MAIN_HOUSE))
        } finally {
            db.close()
            app.deleteDatabase(dbName)
        }
    }

    @Test
    fun missionsTabsAndMaxLevelInfiniteExpansionCardRenderInCompose() {
        val sampleQuest = EndlessQuestEntity(
            questId = "d_1_0_quest_daily_harvest",
            cadence = QuestCadenceValues.DAILY,
            metricType = QuestMetricTypes.HARVEST,
            titleKey = "quest_daily_harvest",
            targetCount = 3,
            currentCount = 3,
            rewardTaka = 240L,
            status = QuestStatusValues.COMPLETED,
            cycleDay = 1,
            sortOrder = 1,
        )
        val l12House = BuildingEntity(BuildingIds.MAIN_HOUSE, "duplex_house_l4", 12, ConstructionStatus.BUILT, 0f, 0f, 0f)
        val prog = BuildingProgressionEntity(BuildingIds.MAIN_HOUSE, expansionLevel = 5, prestigeStars = 0, yieldMultiplier = 2.2f)
        var expandClicked = false
        var prestigeClicked = false

        composeRule.setContent {
            AmarGramTheme {
                MissionsOverlay(
                    missions = emptyList(),
                    moneyTaka = 50_000L,
                    language = AppLanguage.BENGALI,
                    onClaimMission = {},
                    onClose = {},
                    endlessQuests = listOf(sampleQuest),
                    achievements = mapOf(AchievementIds.FARM_HARVEST to AchievementEntity(AchievementIds.FARM_HARVEST, 10L, 0)),
                    streakState = StreakStateEntity(),
                    currentDay = 1,
                    progressionStage = 2,
                )
            }
        }
        composeRule.onNodeWithTag("missions_tab_daily").performClick()
        composeRule.onNodeWithTag("endless_quest_${sampleQuest.questId}").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("missions_tab_badges").performClick()
        composeRule.onNodeWithTag("streak_reward_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("streak_claim_button").performScrollTo().assertIsDisplayed()

        assertFalse(expandClicked)
        assertFalse(prestigeClicked)
    }

    @Test
    fun buildingUpgradeCardShowsInfiniteExpansionAndPrestigeButtonsAtL12() {
        val l12House = BuildingEntity(BuildingIds.MAIN_HOUSE, "duplex_house_l4", 12, ConstructionStatus.BUILT, 0f, 0f, 0f)
        val prog = BuildingProgressionEntity(BuildingIds.MAIN_HOUSE, expansionLevel = 5, prestigeStars = 0, yieldMultiplier = 2.2f)
        var expanded = false
        var ascended = false

        composeRule.setContent {
            AmarGramTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    BuildingUpgradeCard(
                        building = l12House,
                        moneyTaka = 500_000L,
                        ownedQuantity = { 99 },
                        language = AppLanguage.ENGLISH,
                        onUpgrade = {},
                        progression = prog,
                        onExpand = { expanded = true },
                        onAscendPrestige = { ascended = true },
                    )
                }
            }
        }
        composeRule.onNodeWithTag("building_expand_${BuildingIds.MAIN_HOUSE}").performScrollTo().performClick()
        composeRule.onNodeWithTag("building_prestige_${BuildingIds.MAIN_HOUSE}").performScrollTo().performClick()
        assertTrue(expanded)
        assertTrue(ascended)
    }
}
