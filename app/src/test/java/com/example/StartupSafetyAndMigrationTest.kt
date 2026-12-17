package com.example

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.AppLanguage
import com.example.data.db.DatabaseMigrations
import com.example.data.db.GraphicsQuality
import com.example.data.repository.GameRepository
import com.example.data.repository.StartupSafetyGuard
import com.example.domain.ItemIds
import com.example.domain.MissionIds
import com.example.domain.NpcIds
import com.example.domain.UiToast
import com.example.viewmodel.EngineCommand
import com.example.viewmodel.GameViewModel
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StartupSafetyAndMigrationTest {

    private fun freshGuardDir(context: Context): File =
        File(context.cacheDir, "startup_guard_test_${UUID.randomUUID()}").apply { mkdirs() }

    @Test
    fun bootSentinelEscalatesZeroOneTwoAndClearsAfterHealthyFrames() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = freshGuardDir(context)
        try {
            // Launch 0: clean start
            val g0 = StartupSafetyGuard(
                storageDir = dir,
                currentVersionCode = 8,
                currentVersionName = "0.6.1-m6",
                nowProvider = { 1_700_000_000_000L },
                pidProvider = { 4101 },
                deviceSummaryProvider = { "TestPhone | Android 15 (SDK 35) | ABI: arm64-v8a" },
            )
            val s0 = g0.evaluateOnLaunch()
            assertFalse(s0.isSafeMode)
            assertEquals(0, s0.consecutiveFailures)
            assertFalse(s0.requiresRecoveryGate)
            assertNull(s0.lastCrashReport)
            assertFalse(s0.showCrashBannerOnMenu)

            // Idempotent within same guard instance
            assertEquals(s0, g0.evaluateOnLaunch())

            // Simulate native crash mid-boot (marker never cleared)
            g0.recordBootStage("STAGE_TERRAIN")
            assertTrue(File(dir, StartupSafetyGuard.BOOT_MARKER_FILE_NAME).isFile)

            // Launch 1: auto Safe Mode + crash banner on menu (no recovery gate yet)
            val g1 = StartupSafetyGuard(
                storageDir = dir,
                currentVersionCode = 8,
                currentVersionName = "0.6.1-m6",
                nowProvider = { 1_700_000_010_000L },
                pidProvider = { 4202 },
                deviceSummaryProvider = { "TestPhone | Android 15 (SDK 35) | ABI: arm64-v8a" },
                systemExitSummaryProvider = { prevPid ->
                    "Reason: CRASH_NATIVE (code=5, status=6)\nPID: $prevPid"
                },
            )
            val s1 = g1.evaluateOnLaunch()
            assertTrue(s1.isSafeMode)
            assertEquals(1, s1.consecutiveFailures)
            assertFalse(s1.requiresRecoveryGate)
            assertTrue(s1.showCrashBannerOnMenu)
            val report1 = s1.lastCrashReport
            assertNotNull(report1)
            assertTrue(report1!!.contains("STAGE_TERRAIN"))
            assertTrue(report1.contains("CRASH_NATIVE"))
            assertTrue(report1.contains("PID: 4101"))

            // Simulate a 2nd crash mid-boot
            g1.recordBootStage("FIRST_FRAME")

            // Launch 2: pre-3D recovery gate triggers
            val g2 = StartupSafetyGuard(
                storageDir = dir,
                currentVersionCode = 8,
                currentVersionName = "0.6.1-m6",
                nowProvider = { 1_700_000_020_000L },
                pidProvider = { 4303 },
                deviceSummaryProvider = { "TestPhone | Android 15 (SDK 35) | ABI: arm64-v8a" },
            )
            val s2 = g2.evaluateOnLaunch()
            assertTrue(s2.isSafeMode)
            assertEquals(2, s2.consecutiveFailures)
            assertTrue(s2.requiresRecoveryGate)
            assertFalse(s2.showCrashBannerOnMenu)
            assertTrue(s2.lastCrashReport!!.contains("FIRST_FRAME"))

            // Healthy startup clears consecutive failures while preserving Safe Mode until user exits
            g2.recordBootStage("STAGE_FINALIZING")
            val healthy = g2.markStartupHealthy()
            assertFalse(File(dir, StartupSafetyGuard.BOOT_MARKER_FILE_NAME).exists())
            assertEquals(0, healthy.consecutiveFailures)
            assertTrue(healthy.isSafeMode)
            assertFalse(healthy.requiresRecoveryGate)

            // Next launch remains in Safe Mode with 0 failures until user opts out
            val g3 = StartupSafetyGuard(storageDir = dir, currentVersionCode = 8, currentVersionName = "0.6.1-m6")
            val s3 = g3.evaluateOnLaunch()
            assertTrue(s3.isSafeMode)
            assertEquals(0, s3.consecutiveFailures)
            assertFalse(s3.requiresRecoveryGate)
            assertFalse(s3.showCrashBannerOnMenu)

            val exited = g3.exitSafeMode()
            assertFalse(exited.isSafeMode)
            assertEquals(0, exited.consecutiveFailures)

            // Clear crash report removes persisted file
            val cleared = g3.clearCrashReport()
            assertNull(cleared.lastCrashReport)
            assertFalse(File(dir, StartupSafetyGuard.LAST_CRASH_FILE_NAME).exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun cleanPausePreventsFalsePositiveAndVersionUpgradeResetsStaleSafeMode() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = freshGuardDir(context)
        try {
            val g0 = StartupSafetyGuard(storageDir = dir, currentVersionCode = 8, currentVersionName = "0.6.1-m6")
            g0.evaluateOnLaunch()
            g0.recordBootStage("STAGE_TREES")
            g0.markCleanPause()
            assertFalse(File(dir, StartupSafetyGuard.BOOT_MARKER_FILE_NAME).exists())

            val g1 = StartupSafetyGuard(storageDir = dir, currentVersionCode = 8, currentVersionName = "0.6.1-m6")
            val s1 = g1.evaluateOnLaunch()
            assertFalse(s1.isSafeMode)
            assertEquals(0, s1.consecutiveFailures)
            assertNull(s1.lastCrashReport)

            // Force Safe Mode from a previous version and mark healthy with no leftover marker
            g1.recordBootStage("APPLY_QUALITY_HIGH")
            val g1After = StartupSafetyGuard(storageDir = dir, currentVersionCode = 8, currentVersionName = "0.6.1-m6")
            assertTrue(g1After.evaluateOnLaunch().isSafeMode)
            g1After.markStartupHealthy()

            // Fresh version update (9) with no leftover crash marker resets Safe Mode so fix runs normally,
            // while keeping the old diagnostic report inspectable in Settings.
            val gUpgrade = StartupSafetyGuard(storageDir = dir, currentVersionCode = 9, currentVersionName = "0.6.2-m6")
            val sUpgrade = gUpgrade.evaluateOnLaunch()
            assertFalse(sUpgrade.isSafeMode)
            assertEquals(0, sUpgrade.consecutiveFailures)
            assertFalse(sUpgrade.requiresRecoveryGate)
            assertFalse(sUpgrade.showCrashBannerOnMenu)
            assertNotNull(sUpgrade.lastCrashReport)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun uncaughtExceptionHandlerCombinesWithBootMarkerAndTruncatesToCap() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = freshGuardDir(context)
        try {
            val g0 = StartupSafetyGuard(storageDir = dir, currentVersionCode = 8, currentVersionName = "0.6.1-m6")
            g0.evaluateOnLaunch()
            g0.recordBootStage("STAGE_CHARACTERS")

            val hugeMessage = "X".repeat(StartupSafetyGuard.MAX_REPORT_CHARS * 3)
            StartupSafetyGuard.recordPendingUncaughtException(
                storageDir = dir,
                threadName = "main",
                throwable = IllegalStateException(hugeMessage),
                versionCode = 8,
            )
            assertTrue(File(dir, StartupSafetyGuard.PENDING_CRASH_FILE_NAME).isFile)

            // Both boot_active.txt and pending_crash.txt count as ONE crash (not two)
            val g1 = StartupSafetyGuard(storageDir = dir, currentVersionCode = 8, currentVersionName = "0.6.1-m6")
            val s1 = g1.evaluateOnLaunch()
            assertEquals(1, s1.consecutiveFailures)
            assertTrue(s1.isSafeMode)
            assertFalse(s1.requiresRecoveryGate)
            val report = s1.lastCrashReport!!
            assertTrue(report.contains("UNCAUGHT_EXCEPTION"))
            assertTrue(report.contains("STAGE_CHARACTERS"))
            assertTrue(
                "Report length ${report.length} exceeded MAX_REPORT_CHARS=${StartupSafetyGuard.MAX_REPORT_CHARS}",
                report.length <= StartupSafetyGuard.MAX_REPORT_CHARS,
            )
            assertFalse(File(dir, StartupSafetyGuard.PENDING_CRASH_FILE_NAME).exists())

            // Installing the default handler twice does not double-wrap
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            try {
                StartupSafetyGuard.installUncaughtExceptionHandler(dir)
                val first = Thread.getDefaultUncaughtExceptionHandler()
                StartupSafetyGuard.installUncaughtExceptionHandler(dir)
                val second = Thread.getDefaultUncaughtExceptionHandler()
                assertTrue(first === second)
            } finally {
                Thread.setDefaultUncaughtExceptionHandler(previous)
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun viewModelSurfacesRecoveryGateAndSafeModeTransitionsCleanly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dir = freshGuardDir(app)
        val db = Room.inMemoryDatabaseBuilder(app, AmarGramDatabase::class.java)
            .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            // Seed 2 consecutive un-cleared boots
            repeat(2) { idx ->
                val g = StartupSafetyGuard(storageDir = dir, currentVersionCode = 8, currentVersionName = "0.6.1-m6")
                g.evaluateOnLaunch()
                g.recordBootStage("CRASH_$idx")
            }

            val guard = StartupSafetyGuard(storageDir = dir, currentVersionCode = 8, currentVersionName = "0.6.1-m6")
            val vm = GameViewModel(app, GameRepository(db, ioDispatcher = Dispatchers.Unconfined), guard)
            assertTrue(vm.uiState.value.requiresRecoveryGate)
            assertTrue(vm.uiState.value.isSafeMode)
            assertEquals(2, vm.uiState.value.consecutiveStartupFailures)
            assertNotNull(vm.uiState.value.lastCrashReport)

            vm.launchFromRecoveryGate(safeMode = true)
            assertFalse(vm.uiState.value.requiresRecoveryGate)
            assertTrue(vm.uiState.value.isSafeMode)
            assertEquals(1, vm.uiState.value.rendererRetryNonce)

            val receivedCommands = mutableListOf<EngineCommand>()
            vm.bindEngine(
                onCommand = { receivedCommands.add(it) },
                capturePayload = { null },
                hasDirty = { false },
                markSaved = {},
            )
            assertTrue(receivedCommands.any { it == EngineCommand.SetSafeMode(true) })

            vm.exitSafeMode()
            assertFalse(vm.uiState.value.isSafeMode)
            assertEquals(UiToast.SafeModeExited, vm.uiState.value.toast)
            assertTrue(receivedCommands.any { it == EngineCommand.SetSafeMode(false) })

            vm.clearCrashReport()
            assertNull(vm.uiState.value.lastCrashReport)
            assertEquals(UiToast.CrashReportCleared, vm.uiState.value.toast)
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun directMigrationFromV3ToV4PreservesActiveSaveAndAddsM5Schema() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "amar_gram_migration_3_4_direct_test.db"
        context.deleteDatabase(dbName)
        try {
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbName)
                    .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL("CREATE TABLE IF NOT EXISTS `player` (`playerId` INTEGER NOT NULL, `playerName` TEXT NOT NULL, `posX` REAL NOT NULL, `posY` REAL NOT NULL, `posZ` REAL NOT NULL, `yawDegrees` REAL NOT NULL, `moneyTaka` INTEGER NOT NULL, `energyCondition` INTEGER NOT NULL, `selectedToolId` TEXT NOT NULL, `lastSavedEpochMs` INTEGER NOT NULL, PRIMARY KEY(`playerId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `world` (`worldId` INTEGER NOT NULL, `currentDay` INTEGER NOT NULL, `timeOfDayMinutes` REAL NOT NULL, `weather` TEXT NOT NULL, `weatherDurationLeftMinutes` REAL NOT NULL, `progressionStage` INTEGER NOT NULL, `totalElapsedGameMinutes` REAL NOT NULL, `hasActiveSave` INTEGER NOT NULL, PRIMARY KEY(`worldId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `inventory` (`itemId` TEXT NOT NULL, `itemNameKey` TEXT NOT NULL, `quantity` INTEGER NOT NULL, `category` TEXT NOT NULL, `unitSellPrice` INTEGER NOT NULL, PRIMARY KEY(`itemId`))")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_inventory_category` ON `inventory` (`category`)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `crop_plots` (`plotId` INTEGER NOT NULL, `cropType` TEXT, `plantedAtGameMinute` REAL NOT NULL, `growthStage` INTEGER NOT NULL, `soilPrepared` INTEGER NOT NULL, `isWatered` INTEGER NOT NULL, `isFertilized` INTEGER NOT NULL, `isReadyToHarvest` INTEGER NOT NULL, `worldX` REAL NOT NULL, `worldZ` REAL NOT NULL, `growthProgressMinutes` REAL NOT NULL DEFAULT 0.0, `wateredUntilGameMinute` REAL NOT NULL DEFAULT 0.0, `lastEvaluatedGameMinute` REAL NOT NULL DEFAULT 0.0, PRIMARY KEY(`plotId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `animals` (`animalId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `animalType` TEXT NOT NULL, `zoneId` TEXT NOT NULL, `healthCondition` INTEGER NOT NULL, `feedStatus` INTEGER NOT NULL, `lastFedGameMinute` REAL NOT NULL, `lastProducedGameMinute` REAL NOT NULL, `productionReady` INTEGER NOT NULL, `quantity` INTEGER NOT NULL, `fedUntilGameMinute` REAL NOT NULL DEFAULT 0.0, `progressMinutes` REAL NOT NULL DEFAULT 0.0, `lastEvaluatedGameMinute` REAL NOT NULL DEFAULT 0.0)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_animals_zoneId` ON `animals` (`zoneId`)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `buildings` (`buildingId` TEXT NOT NULL, `buildingType` TEXT NOT NULL, `upgradeLevel` INTEGER NOT NULL, `constructionStatus` TEXT NOT NULL, `worldX` REAL NOT NULL, `worldZ` REAL NOT NULL, `rotationYDegrees` REAL NOT NULL, PRIMARY KEY(`buildingId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`transactionId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `transactionType` TEXT NOT NULL, `itemId` TEXT NOT NULL, `quantity` INTEGER NOT NULL, `totalAmount` INTEGER NOT NULL, `gameDay` INTEGER NOT NULL, `gameTimeMinutes` REAL NOT NULL, `createdEpochMs` INTEGER NOT NULL)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_createdEpochMs` ON `transactions` (`createdEpochMs`)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `missions` (`missionId` TEXT NOT NULL, `titleKey` TEXT NOT NULL, `descriptionKey` TEXT NOT NULL, `targetCount` INTEGER NOT NULL, `currentCount` INTEGER NOT NULL, `rewardTaka` INTEGER NOT NULL, `status` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`missionId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `game_settings` (`settingsId` INTEGER NOT NULL, `languageCode` TEXT NOT NULL, `graphicsQuality` TEXT NOT NULL, `cameraMode` TEXT NOT NULL, `thirdPersonDistance` REAL NOT NULL, `musicVolume` REAL NOT NULL, `sfxVolume` REAL NOT NULL, `controlSensitivity` REAL NOT NULL, PRIMARY KEY(`settingsId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'ab262989e6330601abec5b72b5203b1c')")
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build()
            )
            helper.writableDatabase.use { raw ->
                raw.execSQL("INSERT INTO player VALUES(1, 'Raju', -2.5, 0.05, 16.0, 180.0, 6350, 88, 'tool_steel_hoe', 123456)")
                raw.execSQL("INSERT INTO world VALUES(1, 14, 780.0, 'SUNNY', 120.0, 2, 19500.0, 1)")
                raw.execSQL("INSERT INTO inventory VALUES('crop_tomato', 'item_crop_tomato', 6, 'CROP', 55)")
                raw.execSQL("INSERT INTO crop_plots VALUES(2, 'TOMATO', 18000.0, 3, 1, 1, 1, 0, -14.0, 7.2, 2200.0, 20000.0, 19500.0)")
                raw.execSQL("INSERT INTO animals VALUES(5, 'COW', 'cow_shed', 100, 1, 19000.0, 18000.0, 1, 1, 20500.0, 1440.0, 19500.0)")
                raw.execSQL("INSERT INTO buildings VALUES('main_house', 'main_house_l3', 3, 'BUILT', -3.0, 23.0, 0.0)")
                raw.execSQL("INSERT INTO missions VALUES('${MissionIds.FIRST_HARVEST}', 'mission_first_harvest_title', 'mission_first_harvest_desc', 2, 2, 150, 'CLAIMED', 1)")
                raw.execSQL("INSERT INTO game_settings VALUES(1, 'bn', 'MEDIUM', 'THIRD_PERSON', 4.6, 0.7, 0.85, 1.0)")
            }
            helper.close()

            val migratedDb = Room.databaseBuilder(context, AmarGramDatabase::class.java, dbName)
                .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
                .allowMainThreadQueries()
                .build()
            try {
                val repo = GameRepository(migratedDb, ioDispatcher = Dispatchers.Unconfined)
                val settings = repo.ensureInitialized()
                assertEquals(AppLanguage.BENGALI.code, settings.languageCode)
                assertEquals(GraphicsQuality.MEDIUM, settings.graphicsQuality)
                assertTrue(settings.hapticsEnabled)

                val loaded = repo.loadActiveSave()
                assertNotNull(loaded)
                assertEquals("Raju", loaded!!.player.playerName)
                assertEquals(6350L, loaded.player.moneyTaka)
                assertEquals(14, loaded.world.currentDay)
                assertEquals(6, migratedDb.inventoryDao().getItem(ItemIds.CROP_TOMATO)?.quantity)

                val cow = migratedDb.animalDao().getAnimal(5L)
                assertNotNull(cow)
                assertTrue(cow!!.productionReady)
                assertEquals(20500.0, cow.fedUntilGameMinute, 0.001)
                assertEquals(1440.0, cow.progressMinutes, 0.001)

                assertEquals(3, migratedDb.buildingDao().getBuilding("main_house")?.upgradeLevel)
                assertNull(migratedDb.npcRelationshipDao().getByNpcId(NpcIds.KARIM_TEA))

                val missions = migratedDb.missionDao().getMissions()
                assertEquals(15, missions.size)
                assertEquals("CLAIMED", missions.first { it.missionId == MissionIds.FIRST_HARVEST }.status.name)
                assertTrue(missions.any { it.missionId == MissionIds.HAAT_DAY_TRADER })
            } finally {
                migratedDb.close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun versionUpgradeArchivesLeftoverCrashAndStartsInNormalMode() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Leftover boot_active.txt from version 8 -> upgrade to 9 archives & launches in Normal Mode
        val dir1 = freshGuardDir(context)
        try {
            val oldGuard = StartupSafetyGuard(storageDir = dir1, currentVersionCode = 8, currentVersionName = "0.6.1-m6")
            oldGuard.evaluateOnLaunch()
            oldGuard.recordBootStage("STAGE_CHARACTERS")
            assertTrue(File(dir1, StartupSafetyGuard.BOOT_MARKER_FILE_NAME).isFile)

            val newGuard = StartupSafetyGuard(storageDir = dir1, currentVersionCode = 9, currentVersionName = "0.6.2-m6")
            val state = newGuard.evaluateOnLaunch()
            assertFalse(state.isSafeMode)
            assertEquals(0, state.consecutiveFailures)
            assertFalse(state.requiresRecoveryGate)
            assertFalse(state.showCrashBannerOnMenu)
            assertFalse(File(dir1, StartupSafetyGuard.BOOT_MARKER_FILE_NAME).exists())
            val archived = state.lastCrashReport
            assertNotNull(archived)
            assertTrue(archived!!.contains("STAGE_CHARACTERS"))
            assertTrue(archived.contains("code 8"))
        } finally {
            dir1.deleteRecursively()
        }

        // 2. Leftover pending_crash.txt with versionCode 8 (even without safety_state.json) -> Normal Mode
        val dir2 = freshGuardDir(context)
        try {
            StartupSafetyGuard.recordPendingUncaughtException(
                storageDir = dir2,
                threadName = "main",
                throwable = NullPointerException("legacy crash"),
                versionCode = 8,
            )
            assertTrue(File(dir2, StartupSafetyGuard.PENDING_CRASH_FILE_NAME).isFile)

            val newGuard = StartupSafetyGuard(storageDir = dir2, currentVersionCode = 9, currentVersionName = "0.6.2-m6")
            val state = newGuard.evaluateOnLaunch()
            assertFalse(state.isSafeMode)
            assertEquals(0, state.consecutiveFailures)
            assertFalse(state.requiresRecoveryGate)
            assertFalse(state.showCrashBannerOnMenu)
            assertFalse(File(dir2, StartupSafetyGuard.PENDING_CRASH_FILE_NAME).exists())
            val archived = state.lastCrashReport
            assertNotNull(archived)
            assertTrue(archived!!.contains("UNCAUGHT_EXCEPTION"))
            assertTrue(archived.contains("code 8"))
        } finally {
            dir2.deleteRecursively()
        }

        // 3. Exact 0.6.1-m6 Infinix scenario: Safe Mode active, caught error recorded, clean pause, 0 failures
        val dir3 = freshGuardDir(context)
        try {
            val oldGuard = StartupSafetyGuard(storageDir = dir3, currentVersionCode = 8, currentVersionName = "0.6.1-m6")
            oldGuard.evaluateOnLaunch()
            oldGuard.enableSafeMode()
            oldGuard.recordBootStage("renderer:scene stage #9")
            oldGuard.recordCaughtError("renderer:scene stage #9", NullPointerException("Attempt to read from null array"))
            oldGuard.markCleanPause()

            val newGuard = StartupSafetyGuard(storageDir = dir3, currentVersionCode = 9, currentVersionName = "0.6.2-m6")
            val state = newGuard.evaluateOnLaunch()
            assertFalse(state.isSafeMode)
            assertEquals(0, state.consecutiveFailures)
            assertFalse(state.requiresRecoveryGate)
            assertFalse(state.showCrashBannerOnMenu)
            assertNotNull(state.lastCrashReport)
        } finally {
            dir3.deleteRecursively()
        }

        // 4. Legacy 0.6.1-m6 pending_crash.txt without VersionCode header + stored state v8 -> Normal Mode
        val dir4 = freshGuardDir(context)
        try {
            val oldGuard = StartupSafetyGuard(storageDir = dir4, currentVersionCode = 8, currentVersionName = "0.6.1-m6")
            oldGuard.evaluateOnLaunch()
            oldGuard.markStartupHealthy()
            File(dir4, StartupSafetyGuard.PENDING_CRASH_FILE_NAME).writeText("Thread: main\njava.lang.RuntimeException: old")

            val newGuard = StartupSafetyGuard(storageDir = dir4, currentVersionCode = 9, currentVersionName = "0.6.2-m6")
            val state = newGuard.evaluateOnLaunch()
            assertFalse(state.isSafeMode)
            assertEquals(0, state.consecutiveFailures)
            assertFalse(state.showCrashBannerOnMenu)
            assertFalse(File(dir4, StartupSafetyGuard.PENDING_CRASH_FILE_NAME).exists())
            assertTrue(state.lastCrashReport!!.contains("code 8"))
        } finally {
            dir4.deleteRecursively()
        }

        // 5. Same-version pending_crash.txt (versionCode 9, no boot marker) DOES escalate to Safe Mode
        val dir5 = freshGuardDir(context)
        try {
            StartupSafetyGuard.recordPendingUncaughtException(
                storageDir = dir5,
                threadName = "main",
                throwable = IllegalStateException("same version crash"),
                versionCode = 9,
            )
            val guard = StartupSafetyGuard(storageDir = dir5, currentVersionCode = 9, currentVersionName = "0.6.2-m6")
            val state = guard.evaluateOnLaunch()
            assertTrue(state.isSafeMode)
            assertEquals(1, state.consecutiveFailures)
            assertFalse(state.requiresRecoveryGate)
            assertTrue(state.showCrashBannerOnMenu)
            assertTrue(state.lastCrashReport!!.contains("same version crash"))
        } finally {
            dir5.deleteRecursively()
        }
    }
}
