package com.example

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioCue
import com.example.audio.VillageAudioManager
import com.example.data.db.AmarGramDatabase
import com.example.data.db.CropPlotEntity
import com.example.data.db.CropType
import com.example.data.db.DatabaseMigrations
import com.example.data.db.InventoryEntity
import com.example.data.repository.GameRepository
import com.example.domain.FarmActionResult
import com.example.domain.FarmingBalance
import com.example.domain.GameCatalog
import com.example.domain.ItemIds
import com.example.domain.LiveFishingEngine
import com.example.domain.LiveFishingEscapeReason
import com.example.domain.LiveFishingEvent
import com.example.domain.LiveFishingPhase
import com.example.domain.SubCellAction
import com.example.domain.SubCellFarmingEngine
import com.example.domain.VillageConstants
import com.example.engine.camera.CameraPose
import com.example.engine.render.HeldToolRenderer
import com.example.engine.render.Matrix4Util
import com.example.engine.render.VillageAssetLoader
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone7DirectGameplayTest {

    private lateinit var context: Context
    private lateinit var db: AmarGramDatabase
    private lateinit var repo: GameRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Application>()
        db = Room.inMemoryDatabaseBuilder(context, AmarGramDatabase::class.java)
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
    fun migrationFromV4ToV5PreservesSaveBackfillsMasksAndSeedsStarterTools() = runTest {
        val dbName = "amar_gram_migration_4_5_test.db"
        context.deleteDatabase(dbName)
        try {
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbName)
                    .callback(object : SupportSQLiteOpenHelper.Callback(4) {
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
                            db.execSQL("CREATE TABLE IF NOT EXISTS `game_settings` (`settingsId` INTEGER NOT NULL, `languageCode` TEXT NOT NULL, `graphicsQuality` TEXT NOT NULL, `cameraMode` TEXT NOT NULL, `thirdPersonDistance` REAL NOT NULL, `musicVolume` REAL NOT NULL, `sfxVolume` REAL NOT NULL, `controlSensitivity` REAL NOT NULL, `hapticsEnabled` INTEGER NOT NULL DEFAULT 1, PRIMARY KEY(`settingsId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `npc_relationships` (`npcId` TEXT NOT NULL, `friendshipPoints` INTEGER NOT NULL, `lastTalkDay` INTEGER NOT NULL, `lastGiftDay` INTEGER NOT NULL, `totalGiftsGiven` INTEGER NOT NULL, PRIMARY KEY(`npcId`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '1ae188c577556594ce8a8f1ecb2b38f4')")
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build()
            )
            helper.writableDatabase.use { raw ->
                raw.execSQL("INSERT INTO player VALUES(1, 'Karim', -4.0, 0.1, 8.0, 45.0, 5100, 82, 'tool_watering_can', 55555)")
                raw.execSQL("INSERT INTO world VALUES(1, 7, 540.0, 'SUNNY', 120.0, 2, 10000.0, 1)")
                raw.execSQL("INSERT INTO crop_plots VALUES(1, 'POTATO', 9000.0, 2, 1, 1, 1, 0, -18.0, 7.2, 800.0, 10500.0, 10000.0)")
                raw.execSQL("INSERT INTO crop_plots VALUES(2, 'RICE', 9200.0, 1, 1, 0, 0, 0, -14.0, 7.2, 400.0, 0.0, 10000.0)")
                raw.execSQL("INSERT INTO crop_plots VALUES(3, NULL, 0.0, 0, 0, 0, 0, 0, -10.0, 7.2, 0.0, 0.0, 10000.0)")
                raw.execSQL("INSERT INTO game_settings VALUES(1, 'bn', 'MEDIUM', 'THIRD_PERSON', 4.6, 0.7, 0.85, 1.0, 1)")
            }
            helper.close()

            val migratedDb = Room.databaseBuilder(context, AmarGramDatabase::class.java, dbName)
                .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
                .allowMainThreadQueries()
                .build()
            try {
                assertEquals(5, AmarGramDatabase.SCHEMA_VERSION)
                val player = migratedDb.playerDao().getPlayer()!!
                assertEquals("Karim", player.playerName)
                assertEquals(5100L, player.moneyTaka)
                assertEquals(82, player.energyCondition)
                assertEquals("tool_watering_can", player.selectedToolId)
                assertEquals(0, player.wateringCanFreshCharges)
                assertEquals(0, player.lastWellRefreshDay)
                assertEquals(0, player.lastMosqueRestDay)

                val potato = migratedDb.cropPlotDao().getPlot(1)!!
                assertEquals(63, potato.tilledMask)
                assertEquals(63, potato.plantedMask)
                assertEquals(63, potato.wateredMask)
                assertEquals(63, potato.fertilizedMask)
                assertEquals(63, potato.ridgedMask)

                val rice = migratedDb.cropPlotDao().getPlot(2)!!
                assertEquals(63, rice.tilledMask)
                assertEquals(63, rice.plantedMask)
                assertEquals(0, rice.wateredMask)
                assertEquals(0, rice.fertilizedMask)
                assertEquals(0, rice.ridgedMask)

                val fallow = migratedDb.cropPlotDao().getPlot(3)!!
                assertEquals(0, fallow.tilledMask)
                assertEquals(0, fallow.ridgedMask)
                assertEquals(0, fallow.plantedMask)

                assertEquals(1, migratedDb.inventoryDao().getItem(ItemIds.TOOL_SICKLE)?.quantity)
                assertEquals(1, migratedDb.inventoryDao().getItem(ItemIds.TOOL_FISHING_ROD)?.quantity)
            } finally {
                migratedDb.close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun subCellEnergyAndHarvestSplitsSumExactlyAndTargetingCoversAllSixCells() {
        for (totalCost in 2..12) {
            val sum = (0 until SubCellFarmingEngine.CELL_COUNT).sumOf { done ->
                FarmingBalance.subCellEnergyDelta(totalCost, done)
            }
            assertEquals("Energy split mismatch for total=$totalCost", totalCost, sum)
        }
        for (totalYield in 1..10) {
            val deltas = (SubCellFarmingEngine.CELL_COUNT downTo 1).map { rem ->
                SubCellFarmingEngine.harvestYieldDelta(totalYield, rem)
            }
            assertEquals("Harvest split mismatch for yield=$totalYield", totalYield, deltas.sum())
            assertTrue("Final cell must drop >= 1 for yield=$totalYield", deltas.last() >= 1)
        }

        val (px, pz) = VillageLayout.cropPlotPositions[0]
        val hitCells = mutableSetOf<Int>()
        for (cell in 0 until SubCellFarmingEngine.CELL_COUNT) {
            val wx = SubCellFarmingEngine.cellWorldX(px, cell)
            val wz = SubCellFarmingEngine.cellWorldZ(pz, cell)
            val target = SubCellFarmingEngine.findTargetCell(
                playerX = wx,
                playerZ = wz - SubCellFarmingEngine.LOOK_AHEAD_METERS,
                yawDegrees = 0f,
            )
            assertNotNull("Expected target for cell $cell", target)
            assertEquals(1, target!!.plotId)
            assertEquals(cell, target.cellIndex)
            hitCells.add(target.cellIndex)
        }
        assertEquals(6, hitCells.size)
        assertNull(SubCellFarmingEngine.findTargetCell(Float.NaN, 0f, 0f))
    }

    @Test
    fun potatoRidgeWorksBeforeAndAfterPlantingAndGrantsBonusYieldViaSubCellRepo() = runTest {
        repo.ensureInitialized()
        repo.startNewGame()
        // New game grants starter sickle and fishing rod
        assertEquals(1, db.inventoryDao().getItem(ItemIds.TOOL_SICKLE)?.quantity)
        assertEquals(1, db.inventoryDao().getItem(ItemIds.TOOL_FISHING_ROD)?.quantity)

        grantItem(ItemIds.SEED_POTATO, 1)
        grantItem(ItemIds.FERTILIZER_COMPOST, 1)
        val startSeeds = db.inventoryDao().getItem(ItemIds.SEED_POTATO)!!.quantity
        val startFert = db.inventoryDao().getItem(ItemIds.FERTILIZER_COMPOST)!!.quantity
        val startEnergy = db.playerDao().getPlayer()!!.energyCondition
        val now = VillageConstants.STARTING_TIME_MINUTES.toDouble()

        // 1. Till all 6 cells of plot 1 — exact energy sum = 8
        for (c in 0 until 6) {
            val res = repo.farming.performSubCellAction(1, c, SubCellAction.TILL, null, now, false) as FarmActionResult.Success
            assertEquals(c == 5, res.isPlotCompleted)
        }
        assertEquals(startEnergy - FarmingBalance.ENERGY_TILL_BASE, db.playerDao().getPlayer()!!.energyCondition)

        // 2. Ridge first 3 cells BEFORE planting
        for (c in 0 until 3) {
            val res = repo.farming.performSubCellAction(1, c, SubCellAction.RIDGE, null, now, false) as FarmActionResult.Success
            assertFalse(res.isPlotCompleted)
        }

        // 3. Plant potato across all 6 cells — only 1 seed packet consumed total
        for (c in 0 until 6) {
            val res = repo.farming.performSubCellAction(1, c, SubCellAction.PLANT, CropType.POTATO, now, false) as FarmActionResult.Success
            assertEquals(c == 5, res.isPlotCompleted)
        }
        assertEquals(startSeeds - 1, db.inventoryDao().getItem(ItemIds.SEED_POTATO)?.quantity ?: 0)

        // 4. Ridge remaining 3 cells AFTER planting
        for (c in 3 until 6) {
            val res = repo.farming.performSubCellAction(1, c, SubCellAction.RIDGE, null, now, false) as FarmActionResult.Success
            assertEquals(c == 5, res.isPlotCompleted)
        }
        assertEquals(63, db.cropPlotDao().getPlot(1)!!.ridgedMask)

        // 5. Fertilize all 6 cells — only 1 compost bag consumed total
        for (c in 0 until 6) {
            repo.farming.performSubCellAction(1, c, SubCellAction.FERTILIZE, null, now, false) as FarmActionResult.Success
        }
        assertEquals(startFert - 1, db.inventoryDao().getItem(ItemIds.FERTILIZER_COMPOST)?.quantity ?: 0)

        // 6. Fast-forward to mature and harvest all 6 cells: base 3 + fert 1 + ridge bonus 1 = 5
        val ready = db.cropPlotDao().getPlot(1)!!.copy(growthStage = 3, isReadyToHarvest = true)
        db.cropPlotDao().upsert(ready)
        db.playerDao().updateEnergy(100)
        var totalHarvested = 0
        var sawBonus = false
        for (c in 0 until 6) {
            val res = repo.farming.performSubCellAction(1, c, SubCellAction.HARVEST, null, now, false) as FarmActionResult.Success
            totalHarvested += res.harvestedQuantity
            if (res.ridgeBonusApplied) sawBonus = true
        }
        assertEquals(5, totalHarvested)
        assertTrue(sawBonus)
        assertEquals(5, db.inventoryDao().getItem(ItemIds.CROP_POTATO)?.quantity)
        val cleared = db.cropPlotDao().getPlot(1)!!
        assertEquals(0, cleared.tilledMask)
        assertEquals(0, cleared.ridgedMask)
        assertEquals(0, cleared.plantedMask)
    }

    @Test
    fun canRidgeCellRejectsUntilledAlreadyRidgedAndReadyPlots() {
        val base = CropPlotEntity(plotId = 1, worldX = 0f, worldZ = 0f)
        assertFalse(SubCellFarmingEngine.canRidgeCell(base, 0))
        val tilled = base.copy(tilledMask = 1)
        assertTrue(SubCellFarmingEngine.canRidgeCell(tilled, 0))
        assertFalse(SubCellFarmingEngine.canRidgeCell(tilled.copy(ridgedMask = 1), 0))
        assertFalse(SubCellFarmingEngine.canRidgeCell(tilled.copy(isReadyToHarvest = true), 0))
    }

    @Test
    fun liveFishingEngineCoversWaterClampingBridgeAvoidanceCatchAndEscapes() {
        // Near pond edge can fish; far center of main house cannot
        val bankX = VillageTerrainMath.POND_CENTER_X + VillageTerrainMath.POND_RX * 1.10f
        val bankZ = VillageTerrainMath.POND_CENTER_Z
        assertTrue(LiveFishingEngine.canStartFishing(bankX, bankZ, isBoating = false))
        assertTrue(LiveFishingEngine.canStartFishing(0f, 0f, isBoating = true))
        assertFalse(LiveFishingEngine.canStartFishing(-3f, 23f, isBoating = false))

        // Pond clamp stays strictly inside open pond ellipse
        val pondAim = LiveFishingEngine.resolveWaterTarget(bankX, bankZ, -PI.toFloat() / 2f, 20f, isBoating = false)
        assertNotNull(pondAim)
        assertTrue(LiveFishingEngine.pondEllipseRatio(pondAim!!.x, pondAim.z) <= 0.85f)

        // Canal target avoids the bamboo bridge center X
        val canalBankZ = VillageTerrainMath.canalCenterZ(0f) + 3.8f
        val canalAim = LiveFishingEngine.resolveWaterTarget(0.2f, canalBankZ, PI.toFloat(), 4.2f, isBoating = false)
        assertNotNull(canalAim)
        assertTrue(abs(canalAim!!.x - VillageTerrainMath.BRIDGE_CENTER_X) >= 1.44f)
        assertFalse(canalAim.isPond)

        // Full cycle: AIMING -> CHARGING -> REQUEST_CAST -> approve -> CASTING -> WAITING -> BITING -> FIGHTING -> CAUGHT
        val engine = LiveFishingEngine(initialSeed = 42L)
        assertTrue(engine.startAiming(bankX, bankZ, 270f, isBoating = false))
        assertEquals(LiveFishingPhase.AIMING, engine.phase)
        engine.setButtonHeld(true)
        engine.step(0.05f, bankX, bankZ, 0f, 0f, false)
        assertEquals(LiveFishingPhase.CHARGING, engine.phase)
        repeat(6) { engine.step(0.05f, bankX, bankZ, 0f, 0f, false) }
        engine.setButtonHeld(false)
        val castReq = engine.step(0.05f, bankX, bankZ, 0f, 0f, false)
        assertEquals(LiveFishingEvent.REQUEST_CAST, castReq)
        engine.approveCast(bankX, 2.1f, bankZ)
        assertEquals(LiveFishingPhase.CASTING, engine.phase)

        var sawBite = false
        for (i in 0 until 250) {
            val ev = engine.step(0.05f, bankX, bankZ, 0f, 0f, false)
            if (ev == LiveFishingEvent.BITE) {
                sawBite = true
                break
            }
        }
        assertTrue("Expected a bite while waiting", sawBite)
        assertEquals(LiveFishingPhase.BITING, engine.phase)

        // Set hook and carefully reel without snapping
        engine.setButtonHeld(true)
        engine.step(0.05f, bankX, bankZ, 0f, 0f, false)
        assertEquals(LiveFishingPhase.FIGHTING, engine.phase)
        var caught = false
        for (i in 0 until 400) {
            val shouldReel = !engine.isFishSurging && engine.lineTension < 0.72f
            engine.setButtonHeld(shouldReel)
            val ev = engine.step(0.05f, bankX, bankZ, 0f, 0f, false)
            if (ev == LiveFishingEvent.CAUGHT) {
                caught = true
                break
            }
        }
        assertTrue("Expected controlled reeling to catch the fish", caught)

        // Tension snap escape
        engine.reset()
        assertEquals(LiveFishingPhase.IDLE, engine.phase)
        assertTrue(engine.startAiming(bankX, bankZ, 270f, isBoating = false))
        engine.setButtonHeld(true); engine.step(0.05f, bankX, bankZ, 0f, 0f, false)
        engine.setButtonHeld(false); engine.step(0.05f, bankX, bankZ, 0f, 0f, false)
        engine.approveCast(bankX, 2.1f, bankZ)
        while (engine.phase != LiveFishingPhase.BITING) {
            engine.step(0.05f, bankX, bankZ, 0f, 0f, false)
        }
        engine.setButtonHeld(true)
        var snapped = false
        for (i in 0 until 300) {
            if (engine.step(0.05f, bankX, bankZ, 0f, 0f, false) == LiveFishingEvent.ESCAPED_SNAP) {
                snapped = true
                break
            }
        }
        assertTrue("Expected nonstop reeling to snap line", snapped)
        assertEquals(LiveFishingEscapeReason.LINE_SNAPPED, engine.lastEscapeReason)

        // Missed bite escape
        engine.reset()
        assertTrue(engine.startAiming(bankX, bankZ, 270f, isBoating = false))
        engine.setButtonHeld(true); engine.step(0.05f, bankX, bankZ, 0f, 0f, false)
        engine.setButtonHeld(false); engine.step(0.05f, bankX, bankZ, 0f, 0f, false)
        engine.approveCast(bankX, 2.1f, bankZ)
        var missed = false
        for (i in 0 until 350) {
            if (engine.step(0.05f, bankX, bankZ, 0f, 0f, false) == LiveFishingEvent.ESCAPED_MISS) {
                missed = true
                break
            }
        }
        assertTrue("Expected ignoring bite to miss", missed)
        assertEquals(LiveFishingEscapeReason.MISSED_BITE, engine.lastEscapeReason)

        engine.reset()
        assertNull(engine.toHudSnapshot())
    }

    @Test
    fun matrixHelpersCameraBasisAndAudioCuesRemainValid() {
        val m = FloatArray(16)
        assertTrue(Matrix4Util.trsSegment(1f, 2f, 3f, 1f, 5f, 7f, 0.5f, m))
        assertTrue(Matrix4Util.isFiniteMatrix(m))
        // Segment +Y column equals (B - A) = (0, 3, 4), length = 5
        assertEquals(0f, m[4], 1e-4f)
        assertEquals(3f, m[5], 1e-4f)
        assertEquals(4f, m[6], 1e-4f)
        assertEquals(5f, hypot(m[5], m[6]), 1e-4f)
        // Right-handed determinant = r^2 * len > 0
        val detSeg = det3(m)
        assertTrue("Expected positive segment det, got $detSeg", detSeg > 0f)
        // Degenerate zero-length segment returns false with finite zero-scale matrix
        assertFalse(Matrix4Util.trsSegment(0f, 0f, 0f, 0f, 0f, 0f, 1f, m))
        assertTrue(Matrix4Util.isFiniteMatrix(m))
        assertFalse(Matrix4Util.isFiniteMatrix(FloatArray(16) { Float.NaN }))

        // Camera basis: looking along -Z gives screen-right = +X and det = +1
        val pose = CameraPose(0f, 1.6f, 0f, 0f, 1.6f, -5f, hideCharacterHead = true, hideFullCharacter = false)
        assertTrue(HeldToolRenderer.buildCameraBasis(pose, m))
        assertEquals(1f, m[0], 1e-4f)
        assertEquals(0f, m[1], 1e-4f)
        assertEquals(0f, m[2], 1e-4f)
        assertEquals(1f, det3(m), 1e-4f)

        // Audio manager keeps all 17 starter cues and accepts pitchMultiplier safely
        assertEquals(17, AudioCue.entries.size)
        val audio = VillageAudioManager(context, enableNativePlayback = false)
        audio.triggerCue(AudioCue.SFX_FARM_DIG, pitchMultiplier = 1.12f)
        assertEquals(1, audio.triggeredCount(AudioCue.SFX_FARM_DIG))
        audio.release()

        // All 26 newly generated Milestone 7 GLBs exist in assets & prefetch list with valid glTF 2.0 headers
        assertEquals(96, VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS.size)
        val sampleM7 = listOf(
            "models/farming/subcell_tilled.glb",
            "models/farming/subcell_ridge.glb",
            "models/farming/subcell_reticle.glb",
            "models/farming/crop_cell_potato_s2.glb",
            "models/tools/tool_sickle.glb",
            "models/tools/fishing_rod_seg.glb",
            "models/tools/fishing_bobber.glb",
            "models/tools/fishing_line_seg.glb",
            "models/tools/fishing_aim_ring.glb",
        )
        for (path in sampleM7) {
            assertTrue("Missing from prefetch: $path", path in VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS)
            val bytes = context.assets.open(path).use { it.readBytes() }
            val bb = ByteBuffer.wrap(bytes, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(0x46546C67, bb.int)
            assertEquals(2, bb.int)
            assertEquals(bytes.size, bb.int)
        }
    }

    private fun det3(m: FloatArray): Float {
        val a = m[0]; val b = m[4]; val c = m[8]
        val d = m[1]; val e = m[5]; val f = m[9]
        val g = m[2]; val h = m[6]; val i = m[10]
        return a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g)
    }
}
