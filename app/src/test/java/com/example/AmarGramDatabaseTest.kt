package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.AppLanguage
import com.example.data.db.CameraMode
import com.example.data.db.GraphicsQuality
import com.example.data.db.ItemCategory
import com.example.data.db.WeatherType
import com.example.data.repository.GameRepository
import com.example.domain.EconomyResult
import com.example.domain.SaveStatePayload
import com.example.domain.VillageConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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
class AmarGramDatabaseTest {
    private lateinit var db: AmarGramDatabase
    private lateinit var repo: GameRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AmarGramDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = GameRepository(db, ioDispatcher = Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun initialStateHasDefaultSettingsAndNoActiveSave() = runTest {
        val settings = repo.ensureInitialized()
        assertEquals(AppLanguage.BENGALI.code, settings.languageCode)
        assertEquals(GraphicsQuality.MEDIUM, settings.graphicsQuality)
        assertEquals(CameraMode.THIRD_PERSON, settings.cameraMode)
        assertNull(repo.loadActiveSave())
        assertFalse(repo.hasActiveSaveFlow.first())
    }

    @Test
    fun saveAndLoadRestoresPlayerPositionAndWorldState() = runTest {
        val started = repo.startNewGame(nowEpochMs = 1_000L)
        assertEquals(VillageConstants.STARTING_MONEY_TAKA, started.player.moneyTaka)
        assertTrue(started.world.hasActiveSave)
        assertEquals(8, db.cropPlotDao().getPlots().size)
        assertEquals(5, db.buildingDao().getBuildings().size)

        val saved = repo.saveProgress(
            SaveStatePayload(
                posX = 4.25f,
                posY = 0.08f,
                posZ = -10.5f,
                yawDegrees = 245.5f,
                currentDay = 3,
                timeOfDayMinutes = 1095f,
                weather = WeatherType.RAINY,
                weatherDurationLeftMinutes = 120f,
                totalElapsedGameMinutes = 3975.0,
            ),
            nowEpochMs = 2_000L,
        )
        assertTrue(saved)

        val loaded = repo.loadActiveSave()
        assertNotNull(loaded)
        assertEquals(4.25f, loaded!!.player.posX, 0.001f)
        assertEquals(-10.5f, loaded.player.posZ, 0.001f)
        assertEquals(245.5f, loaded.player.yawDegrees, 0.01f)
        assertEquals(3, loaded.world.currentDay)
        assertEquals(WeatherType.RAINY, loaded.world.weather)
    }

    @Test
    fun newGameResetsVillageWhilePreservingUserSettings() = runTest {
        repo.updateSettings {
            it.copy(
                languageCode = AppLanguage.ENGLISH.code,
                graphicsQuality = GraphicsQuality.HIGH,
                cameraMode = CameraMode.FIRST_PERSON,
                controlSensitivity = 1.6f,
            )
        }
        repo.startNewGame()
        repo.saveProgress(
            SaveStatePayload(12f, 0f, 5f, 90f, 5, 800f, WeatherType.CLOUDY, 90f, 7000.0)
        )

        val restarted = repo.startNewGame()
        assertEquals(1, restarted.world.currentDay)
        assertEquals(VillageConstants.SPAWN_X, restarted.player.posX, 0.001f)
        assertEquals(AppLanguage.ENGLISH.code, restarted.settings.languageCode)
        assertEquals(GraphicsQuality.HIGH, restarted.settings.graphicsQuality)
        assertEquals(CameraMode.FIRST_PERSON, restarted.settings.cameraMode)
    }

    @Test
    fun economyTransactionsPreventNegativeBalanceAndDuplicateItems() = runTest {
        repo.startNewGame()
        // Reject invalid quantities
        assertEquals(
            EconomyResult.InvalidInput,
            repo.buyItem("seed_tomato", "item_seed_tomato", ItemCategory.SEED, 0, 20L, 10L),
        )
        assertEquals(
            EconomyResult.InvalidInput,
            repo.buyItem("seed_tomato", "item_seed_tomato", ItemCategory.SEED, -5, 20L, 10L),
        )
        // Reject purchase exceeding 1500 Taka
        val tooExpensive = repo.buyItem("cow_feed", "item_cow_feed", ItemCategory.ANIMAL_FEED, 100, 50L, 25L)
        assertTrue(tooExpensive is EconomyResult.InsufficientFunds)
        assertEquals(1500L, repo.loadActiveSave()!!.player.moneyTaka)
        assertEquals(0, db.transactionDao().count())

        // Valid repeated buy merges quantity without duplicating itemId row
        val b1 = repo.buyItem("seed_rice", "item_seed_rice", ItemCategory.SEED, 4, 25L, 12L)
        assertTrue(b1 is EconomyResult.Success)
        val b2 = repo.buyItem("seed_rice", "item_seed_rice", ItemCategory.SEED, 5, 25L, 12L)
        assertTrue(b2 is EconomyResult.Success)
        // Starter 6 + 4 + 5 = 15
        assertEquals(15, db.inventoryDao().getItem("seed_rice")!!.quantity)
        assertEquals(1500L - 225L, repo.loadActiveSave()!!.player.moneyTaka)
        assertEquals(2, db.transactionDao().count())

        // Sell rejects exceeding stock, succeeds within stock
        assertTrue(repo.sellItem("seed_rice", 20) is EconomyResult.InsufficientStock)
        val sold = repo.sellItem("seed_rice", 5)
        assertTrue(sold is EconomyResult.Success)
        assertEquals(10, db.inventoryDao().getItem("seed_rice")!!.quantity)
        assertEquals(1275L + 60L, repo.loadActiveSave()!!.player.moneyTaka)
    }
}
