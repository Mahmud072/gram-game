package com.example

import android.app.Application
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
import com.example.data.db.AmarGramDatabase
import com.example.data.db.DatabaseMigrations
import com.example.data.db.DistrictSectorEntity
import com.example.data.db.FurnitureItemEntity
import com.example.data.db.PlayerXpEntity
import com.example.data.db.StorageItemEntity
import com.example.data.db.WorkerEntity
import com.example.data.repository.ExpansionOpResult
import com.example.data.repository.ExpansionRepository
import com.example.data.repository.ExpansionUiSnapshot
import com.example.data.repository.PreMigrationBackupHelper
import com.example.domain.BangladeshSeason
import com.example.domain.DistrictSectorCatalog
import com.example.domain.DistrictSectorIds
import com.example.domain.DynamicWeatherEvent
import com.example.domain.ExpansionCropCatalog
import com.example.domain.ExpansionCropIds
import com.example.domain.FactoryCatalog
import com.example.domain.FestivalWeatherCalendarEngine
import com.example.domain.FleetVehicleCatalog
import com.example.domain.FleetVehicleIds
import com.example.domain.FurnitureCatalog
import com.example.domain.FurnitureGridValidator
import com.example.domain.FurniturePlaceResult
import com.example.domain.HatcheryCatalog
import com.example.domain.ItemIds
import com.example.domain.MarketPriceBoardEngine
import com.example.domain.PlayerRankTier
import com.example.domain.PlayerXpEngine
import com.example.domain.RuralBankEngine
import com.example.domain.SectorLodTier
import com.example.domain.SectorStreamingManager
import com.example.domain.SimulationHudSnapshot
import com.example.domain.VillageFestivalType
import com.example.domain.WorkerAutomationEngine
import com.example.ui.screens.ExpansionHubOverlay
import com.example.ui.screens.HudExpandableMenuTray
import com.example.ui.theme.AmarGramTheme
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.math.abs
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h380dp-land")
class MegaExpansionV131GateTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    // --- Phase 1: Player XP, Ranks, Roadmap & Pre-Migration Atomic Backup ---

    @Test
    fun phase1_xpCurveRanksMilestonesAndOverflowSafety() {
        val snapLv1 = PlayerXpEngine.evaluate(0L)
        assertEquals(1, snapLv1.level)
        assertEquals(PlayerRankTier.NOVICE_FARMER, snapLv1.rank)

        val lv11Xp = PlayerXpEngine.cumulativeXpForLevel(11)
        val snapLv11 = PlayerXpEngine.evaluate(lv11Xp)
        assertEquals(11, snapLv11.level)
        assertEquals(PlayerRankTier.IDEAL_HOMESTEADER, snapLv11.rank)

        val lv22Xp = PlayerXpEngine.cumulativeXpForLevel(22)
        assertEquals(PlayerRankTier.AGRO_MAHAJAN, PlayerXpEngine.evaluate(lv22Xp).rank)

        val lv35Xp = PlayerXpEngine.cumulativeXpForLevel(35)
        assertEquals(PlayerRankTier.DISTRICT_LEADER, PlayerXpEngine.evaluate(lv35Xp).rank)

        val lv50Xp = PlayerXpEngine.cumulativeXpForLevel(50)
        assertEquals(PlayerRankTier.MYTHIC_VISIONARY, PlayerXpEngine.evaluate(lv50Xp).rank)

        // Overflow and negative safety
        assertEquals(1, PlayerXpEngine.evaluate(-500L).level)
        val overflowSnap = PlayerXpEngine.evaluate(Long.MAX_VALUE)
        assertTrue(overflowSnap.totalXp <= PlayerXpEngine.MAX_SAFE_XP)
        assertEquals(PlayerRankTier.LEGENDARY_VISIONARY, overflowSnap.rank)

        // CSV claimed levels round-trip
        val csv = PlayerXpEngine.formatClaimedLevels(setOf(5, 2, 11))
        assertEquals("2,5,11", csv)
        assertEquals(setOf(2, 5, 11), PlayerXpEngine.parseClaimedLevels(csv))
        assertTrue(PlayerXpEngine.claimableMilestones(8, setOf(2, 5)).map { it.level } == listOf(8))
    }

    @Test
    fun phase1_preMigrationAtomicBackupRoundTrip() {
        val tempDir = createTempDirectory("amar_gram_backup_test").toFile()
        try {
            val helper = PreMigrationBackupHelper(tempDir)
            assertFalse(helper.hasBackup(PreMigrationBackupHelper.TAG_PRE_V8))
            val savedFile = helper.saveBackupSnapshot(
                tag = PreMigrationBackupHelper.TAG_PRE_V8,
                schemaVersion = 7,
                moneyTaka = 42_500L,
                currentDay = 19,
                playerXp = 3_120L,
                playerLevel = 7,
            )
            assertNotNull(savedFile)
            assertTrue(helper.hasBackup(PreMigrationBackupHelper.TAG_PRE_V8))
            val read = helper.readBackupSnapshot(PreMigrationBackupHelper.TAG_PRE_V8)
            assertNotNull(read)
            assertEquals(7, read!!.getInt("schemaVersion"))
            assertEquals(42_500L, read.getLong("moneyTaka"))
            assertEquals(19, read.getInt("currentDay"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun phase1_realRoomMigrationV7ToV8PreservesSaveAndSeedsAll11ExpansionTables() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dbName = "test_migration_v7_to_v8_${System.nanoTime()}.db"
        val schemaFile = File("schemas/com.example.data.db.AmarGramDatabase/7.json")
        assertTrue("Expected real Room v7 schema at ${schemaFile.absolutePath}", schemaFile.exists())

        val schemaJson = JSONObject(schemaFile.readText())
        val dbObj = schemaJson.getJSONObject("database")
        val identityHash = dbObj.getString("identityHash")
        val entities = dbObj.getJSONArray("entities")

        try {
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(app)
                    .name(dbName)
                    .callback(object : SupportSQLiteOpenHelper.Callback(7) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            for (i in 0 until entities.length()) {
                                val entity = entities.getJSONObject(i)
                                val tableName = entity.getString("tableName")
                                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", tableName))
                                val indices = entity.optJSONArray("indices")
                                if (indices != null) {
                                    for (j in 0 until indices.length()) {
                                        db.execSQL(
                                            indices.getJSONObject(j).getString("createSql")
                                                .replace("\${TABLE_NAME}", tableName)
                                        )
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
                        "VALUES (1, 'Nadia', -2.0, 0.0, 15.0, 180.0, 95000, 88, 'tool_steel_hoe', 123456, 4, 7, 6, 'market', 'cat', 7, 7)"
                )
                raw.execSQL(
                    "INSERT INTO world (worldId, currentDay, timeOfDayMinutes, weather, weatherDurationLeftMinutes, progressionStage, totalElapsedGameMinutes, hasActiveSave) " +
                        "VALUES (1, 23, 600.0, 'SUNNY', 120.0, 6, 33000.0, 1)"
                )
            }
            helper.close()

            val migratedDb = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
                .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
                .allowMainThreadQueries()
                .build()
            val backupDir = createTempDirectory("amar_gram_repo_backup").toFile()
            try {
                assertEquals(8, AmarGramDatabase.SCHEMA_VERSION)
                // Existing v7 data preserved byte-for-byte
                val player = migratedDb.playerDao().getPlayer()!!
                assertEquals("Nadia", player.playerName)
                assertEquals(95_000L, player.moneyTaka)
                assertEquals("cat", player.petType)
                assertEquals(23, migratedDb.worldDao().getWorld()!!.currentDay)

                // All seeded v8 tables present & populated
                assertNotNull(migratedDb.playerXpDao().getXp())
                assertEquals(4, migratedDb.orchardTreeDao().getTrees().size)
                assertEquals(5, migratedDb.workerDao().getWorkers().size)
                assertEquals(3, migratedDb.fleetVehicleDao().getVehicles().size)
                assertEquals(2, migratedDb.hatcheryPondDao().getPonds().size)
                assertNotNull(migratedDb.bankAccountDao().getAccount())
                assertEquals(3, migratedDb.districtSectorDao().getSectors().size)

                // Repository transactions: factory, cold storage, bank, decor, XP, roadmap claim
                val repo = ExpansionRepository(migratedDb, PreMigrationBackupHelper(backupDir))
                repo.ensureSeededAndBackedUp(currentDay = 23)
                assertTrue(PreMigrationBackupHelper(backupDir).hasBackup(PreMigrationBackupHelper.TAG_PRE_V8))

                // Grant XP to Lv 2+ and claim milestone
                repo.grantXp(PlayerXpEngine.cumulativeXpForLevel(12))
                val claimRes = repo.claimRoadmapMilestone(2)
                assertTrue(claimRes is ExpansionOpResult.Success)
                assertTrue(repo.claimRoadmapMilestone(2) is ExpansionOpResult.Failure) // no double claim

                // Unlock Union Ganj sector
                assertTrue(repo.unlockDistrictSector(DistrictSectorIds.UNION_GANJ, 23) is ExpansionOpResult.Success)

                // Factory -> Cold Storage -> Sell round-trip (requires real raw rice input)
                assertTrue(repo.startFactoryBatch("mill_rice", currentGameMinute = 100.0) is ExpansionOpResult.Failure)
                migratedDb.storageItemDao().upsert(StorageItemEntity(ItemIds.CROP_RICE, quantity = 2))
                val startRes = repo.startFactoryBatch("mill_rice", currentGameMinute = 100.0)
                assertTrue(startRes is ExpansionOpResult.Success)
                val jobId = migratedDb.factoryJobDao().getActiveJobs().first().jobId
                assertTrue(
                    repo.collectFactoryJob(jobId, 200.0, 23, 1.0f, storeInColdStorage = true)
                        is ExpansionOpResult.Success
                )
                assertTrue(migratedDb.storageItemDao().getAllItems().isNotEmpty())
                val storedId = migratedDb.storageItemDao().getAllItems().first().itemId
                assertTrue(repo.sellStorageItem(storedId, 23, 1.15f) is ExpansionOpResult.Success)

                // Doorway protection & reset
                assertTrue(repo.placeFurniture("furn_wooden_bed", 2, 4) is ExpansionOpResult.Failure)
                assertTrue(repo.placeFurniture("furn_wooden_bed", 0, 0) is ExpansionOpResult.Success)
                assertTrue(repo.placeFurniture("furn_almira", 0, 0) is ExpansionOpResult.Failure)
                assertTrue(repo.resetFurnitureZone(FurnitureCatalog.ZONE_INTERIOR) is ExpansionOpResult.Success)
                assertTrue(migratedDb.furnitureItemDao().getPlacedFurniture().isEmpty())

                // Rural Bank savings & loan
                assertTrue(repo.bankDeposit(5_000L, 23) is ExpansionOpResult.Success)
                assertTrue(repo.bankWithdraw(2_000L, 24) is ExpansionOpResult.Success)
                assertTrue(repo.bankBorrow(10_000L, 24) is ExpansionOpResult.Success)
                assertTrue(repo.bankRepay(20_000L) is ExpansionOpResult.Success)
                assertEquals(0L, migratedDb.bankAccountDao().getAccount()!!.loanPrincipal)
            } finally {
                migratedDb.close()
                backupDir.deleteRecursively()
            }
        } finally {
            app.deleteDatabase(dbName)
        }
    }

    // --- Phase 2: Crops, Orchards & Dynamic Market Board ---

    @Test
    fun phase2_cropsOrchardsAndMarketBoardBounds() {
        val corn = ExpansionCropCatalog.crop(ExpansionCropIds.CORN)!!
        assertTrue(
            ExpansionCropCatalog.effectiveGrowthMinutes(corn, BangladeshSeason.GRISHMO) <
                ExpansionCropCatalog.effectiveGrowthMinutes(corn, BangladeshSeason.SHEET)
        )
        assertFalse(ExpansionCropCatalog.isOrchardReady(plantedDay = 5, lastHarvestDay = 5, currentDay = 6, regrowDays = 2))
        assertTrue(ExpansionCropCatalog.isOrchardReady(plantedDay = 5, lastHarvestDay = 5, currentDay = 7, regrowDays = 2))

        for (day in 1..60) {
            val m = MarketPriceBoardEngine.dailyMultiplier("corn", day, festivalBonusMult = 1.0f)
            assertTrue("Expected $m in [0.75, 1.35]", m in MarketPriceBoardEngine.MIN_MULT..MarketPriceBoardEngine.MAX_MULT)
        }
        val normal = MarketPriceBoardEngine.quotedPriceTaka(100L, "corn", 1, 1.0f)
        val festival = MarketPriceBoardEngine.quotedPriceTaka(100L, "corn", 1, 1.30f)
        assertTrue(festival >= normal)
    }

    // --- Phase 3: Memory-Safe Sector Streaming & LOD ---

    @Test
    fun phase3_sectorStreamingRespectsTwoActiveSectorCap() {
        val allUnlocked = DistrictSectorCatalog.specs.map { it.sectorId }.toSet()
        val lods = SectorStreamingManager.evaluateLodMap(playerX = 0f, playerZ = 0f, unlockedSectorIds = allUnlocked)
        val highOrMedium = lods.values.count {
            it == SectorLodTier.HIGH_DETAIL || it == SectorLodTier.MEDIUM_DETAIL
        }
        assertTrue("Expected <= 2 detailed sectors, got $highOrMedium", highOrMedium <= SectorStreamingManager.MAX_ACTIVE_HIGH_MEDIUM_SECTORS)
        assertEquals(SectorLodTier.HIGH_DETAIL, lods[DistrictSectorIds.CORE_VILLAGE])

        // Locked distant sector never loads high detail
        val lockedLods = SectorStreamingManager.evaluateLodMap(playerX = 210f, playerZ = 0f, unlockedSectorIds = emptySet())
        assertTrue(lockedLods[DistrictSectorIds.UNION_GANJ] != SectorLodTier.HIGH_DETAIL)
    }

    // --- Phase 4: Factory Chains Value Multiplier ---

    @Test
    fun phase4_factoriesDeliverHigherValueAndReadinessChecks() {
        assertEquals(5, FactoryCatalog.recipes.size)
        FactoryCatalog.recipes.forEach { recipe ->
            assertTrue(
                "Recipe ${recipe.recipeId} should multiply raw value >= 2x",
                recipe.processedValueTaka >= recipe.rawValueTaka * 2L
            )
        }
        assertFalse(FactoryCatalog.isJobReady(startedGameMinute = 100.0, durationMinutes = 40.0, currentGameMinute = 139.0))
        assertTrue(FactoryCatalog.isJobReady(startedGameMinute = 100.0, durationMinutes = 40.0, currentGameMinute = 140.0))
    }

    // --- Phase 5: Fleet Vehicles Right-Handed Joystick & O(1) Workers ---

    @Test
    fun phase5_fleetRightHandedVectorsAndWorkerAutomationCaps() {
        // Yaw 0 -> forward +Z, screen-right -X (matches golden right-handed fix)
        val (rx0, rz0) = FleetVehicleCatalog.movementVectorForJoystick(moveX = 1f, moveY = 0f, yawDegrees = 0f)
        assertTrue(rx0 < -0.99f && abs(rz0) < 0.01f)
        val (fx180, fz180) = FleetVehicleCatalog.movementVectorForJoystick(moveX = 0f, moveY = 1f, yawDegrees = 180f)
        assertTrue(abs(fx180) < 0.01f && fz180 < -0.99f)

        val van = FleetVehicleCatalog.find(FleetVehicleIds.CARGO_VAN)!!
        assertTrue(FleetVehicleCatalog.capacityForLevel(van, 3) > FleetVehicleCatalog.capacityForLevel(van, 1))

        val hired = listOf(WorkerEntity("w1", "FARMER", "worker_rahim", 2, 200L, true, "WATER_CROPS", 0))
        val cappedReport = WorkerAutomationEngine.computeReport(hired, elapsedGameHours = 9999, availableBalanceTaka = 0L)
        assertEquals(WorkerAutomationEngine.MAX_OFFLINE_SIM_HOURS, cappedReport.elapsedHoursCapped)
        assertTrue(cappedReport.wagesPaidTaka >= 0L)
        assertTrue(cappedReport.grossEarningsTaka >= cappedReport.wagesPaidTaka)
    }

    // --- Phase 6: Hatchery & Mini Tractor ---

    @Test
    fun phase6_hatcheryMonsoonBoostAndMiniTractorBatchScaling() {
        val hilsa = HatcheryCatalog.find("HILSA")!!
        assertTrue(
            HatcheryCatalog.effectiveGrowMinutes(hilsa, isMonsoonOrRain = true) <
                HatcheryCatalog.effectiveGrowMinutes(hilsa, isMonsoonOrRain = false)
        )
        assertEquals(3, FleetVehicleCatalog.tractorBatchCells(1))
        assertEquals(6, FleetVehicleCatalog.tractorBatchCells(9))
    }

    // --- Phase 7: Deterministic Festivals & Weather Events ---

    @Test
    fun phase7_festivalsAndWeatherEventsDeterministicWithoutStuckStates() {
        assertEquals(VillageFestivalType.POHELA_BOISHAKH, FestivalWeatherCalendarEngine.evaluate(1, BangladeshSeason.GRISHMO).festival)
        assertEquals(VillageFestivalType.NABANNO, FestivalWeatherCalendarEngine.evaluate(10, BangladeshSeason.HEMONTO).festival)
        assertEquals(VillageFestivalType.PITHA_UTSAB, FestivalWeatherCalendarEngine.evaluate(18, BangladeshSeason.SHEET).festival)
        assertEquals(VillageFestivalType.GRAND_DISTRICT_FAIR, FestivalWeatherCalendarEngine.evaluate(28, BangladeshSeason.BOSHONTO).festival)
        assertEquals(DynamicWeatherEvent.KALBOISHAKHI_STORM, FestivalWeatherCalendarEngine.evaluate(4, BangladeshSeason.GRISHMO).weatherEvent)
        assertEquals(DynamicWeatherEvent.WINTER_FOG, FestivalWeatherCalendarEngine.evaluate(1, BangladeshSeason.SHEET).weatherEvent)
        assertEquals(DynamicWeatherEvent.MONSOON_HILSA, FestivalWeatherCalendarEngine.evaluate(1, BangladeshSeason.BORSHA).weatherEvent)
        assertTrue(FestivalWeatherCalendarEngine.MAX_PARTICLE_BUDGET <= 30)
        assertTrue(FestivalWeatherCalendarEngine.MAX_LIGHT_BUDGET <= 20)
    }

    // --- Phase 8: Furniture Grid Safety & Rural Bank ---

    @Test
    fun phase8_furnitureDoorwaySafetyAndBankMath() {
        assertEquals(
            FurniturePlaceResult.OutOfBounds,
            FurnitureGridValidator.validatePlacement(FurnitureCatalog.ZONE_INTERIOR, -1, 0, emptyList())
        )
        assertEquals(
            FurniturePlaceResult.BlockedDoorway,
            FurnitureGridValidator.validatePlacement(FurnitureCatalog.ZONE_INTERIOR, 2, 4, emptyList())
        )
        val placed = listOf(FurnitureItemEntity(1L, "furn_wooden_bed", FurnitureCatalog.ZONE_INTERIOR, 0, 0, 0, true))
        assertEquals(
            FurniturePlaceResult.OccupiedCell,
            FurnitureGridValidator.validatePlacement(FurnitureCatalog.ZONE_INTERIOR, 0, 0, placed)
        )
        assertEquals(
            FurniturePlaceResult.Valid,
            FurnitureGridValidator.validatePlacement(FurnitureCatalog.ZONE_INTERIOR, 1, 0, placed)
        )
        val comfort = FurnitureGridValidator.totalComfortScore(placed)
        assertTrue(comfort > 0 && FurnitureGridValidator.restEnergyBonus(comfort) > 0)

        assertTrue(RuralBankEngine.accruedSavingsInterest(10_000L, 5) > 0L)
        assertTrue(RuralBankEngine.canBorrow(0L, 5_000L, playerLevel = 10))
        assertFalse(RuralBankEngine.canBorrow(1_000L, 5_000L, playerLevel = 10))
        val (paid, remaining) = RuralBankEngine.applyRepayment(5_400L, 10_000L)
        assertEquals(5_400L, paid)
        assertEquals(0L, remaining)
    }

    // --- Compose UI Gates ---

    @Test
    fun uiGate_expansionHubOverlayNavigatesTabsAndCloses() {
        var closed = false
        val snap = ExpansionUiSnapshot(
            playerXp = PlayerXpEntity(totalXp = PlayerXpEngine.cumulativeXpForLevel(12), level = 12),
            districtSectors = listOf(
                DistrictSectorEntity(DistrictSectorIds.UNION_GANJ, false, 0, 11, 25_000L),
            ),
        )
        composeTestRule.setContent {
            AmarGramTheme {
                ExpansionHubOverlay(
                    snapshot = snap,
                    moneyTaka = 80_000L,
                    currentDay = 10,
                    currentGameMinute = 500.0,
                    playerX = 0f,
                    playerZ = 0f,
                    isBengali = false,
                    onClaimMilestone = {},
                    onUnlockSector = {},
                    onOrchardAction = {},
                    onHatcheryAction = {},
                    onStartFactory = {},
                    onCollectFactory = { _, _ -> },
                    onSellStorage = {},
                    onToggleWorker = {},
                    onRunWorkerShift = {},
                    onVehicleBuyUpgrade = {},
                    onVehicleRecall = {},
                    onPlaceFurniture = { _, _, _ -> },
                    onResetFurniture = {},
                    onBankDeposit = {},
                    onBankWithdraw = {},
                    onBankBorrow = {},
                    onBankRepay = {},
                    onClose = { closed = true },
                )
            }
        }
        composeTestRule.onNodeWithTag("expansion_hub_overlay").assertIsDisplayed()
        composeTestRule.onNodeWithTag("exp_roadmap_xp_bar").assertIsDisplayed()

        composeTestRule.onNodeWithTag("exp_tab_sectors").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("exp_festival_card").assertIsDisplayed()

        composeTestRule.onNodeWithTag("exp_tab_home_bank").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("exp_room_reset_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("exp_bank_card").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("expansion_hub_close_button").performClick()
        assertTrue(closed)
    }

    @Test
    fun uiGate_menuTrayDisplaysLevelChipAndExpansionHubTrigger() {
        var openedHub = false
        composeTestRule.setContent {
            AmarGramTheme {
                HudExpandableMenuTray(
                    visible = true,
                    hud = SimulationHudSnapshot(),
                    claimableMissionCount = 0,
                    hasPhoneAlert = false,
                    isBengali = false,
                    onDismiss = {},
                    onToggleSmartphone = {},
                    onOpenMissions = {},
                    onOpenInventory = {},
                    onOpenPhotoMode = {},
                    onSwitchCamera = {},
                    playerLevel = 14,
                    onOpenExpansionHub = { openedHub = true },
                )
            }
        }
        composeTestRule.onNodeWithTag("hud_level_chip").assertIsDisplayed()
        composeTestRule.onNodeWithTag("hud_expansion_hub_button").performScrollTo().performClick()
        assertTrue(openedHub)
    }
}
