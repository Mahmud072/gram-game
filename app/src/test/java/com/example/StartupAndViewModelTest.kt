package com.example

import android.app.Application
import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.WeatherType
import com.example.data.repository.GameRepository
import com.example.domain.SaveStatePayload
import com.example.domain.SceneLoadStage
import com.example.engine.render.FilamentVillageEngine
import com.example.engine.render.VillageAssetLoader
import com.example.viewmodel.GameViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StartupAndViewModelTest {

    private class UnrelatedViewModel : ViewModel()

    @Test
    fun gameViewModelFactoryCreatesSingleInstanceAndSharesDatabaseSingleton() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = ViewModelStore()
        try {
            val extras = MutableCreationExtras().apply {
                set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, app)
            }
            val provider = ViewModelProvider.create(store, GameViewModel.Factory, extras)
            val first = provider[GameViewModel::class.java]
            val second = provider[GameViewModel::class.java]
            assertSame(first, second)
            assertSame(AmarGramDatabase.getInstance(app), AmarGramDatabase.getInstance(app))

            try {
                GameViewModel.Factory.create(UnrelatedViewModel::class.java, extras)
                fail("Expected IllegalArgumentException for unrelated ViewModel class")
            } catch (_: IllegalArgumentException) {
                // Expected
            }

            try {
                GameViewModel.Factory.create(GameViewModel::class.java, CreationExtras.Empty)
                fail("Expected IllegalStateException when APPLICATION_KEY is absent")
            } catch (_: IllegalStateException) {
                // Expected
            }
        } finally {
            store.clear()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun mainActivityLaunchesAndRecreatesWithoutCrashKeepingSameViewModel() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val firstActivity = controller.get()
            // Default ViewModelProvider retrieves the already-stored instance without invoking default factory
            val firstVm = ViewModelProvider(firstActivity)[GameViewModel::class.java]

            controller.recreate()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val recreatedActivity = controller.get()
            val recreatedVm = ViewModelProvider(recreatedActivity)[GameViewModel::class.java]

            assertSame(firstVm, recreatedVm)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun mainActivityHandlesMissingNativeFilamentGracefullyAndSupportsRetry() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val vm = ViewModelProvider(controller.get())[GameViewModel::class.java]

            assertFalse(vm.uiState.value.isRendererReady)
            assertNotNull("Expected rendererError when native Filament .so is unavailable on JVM", vm.uiState.value.rendererError)
            assertEquals(0, vm.uiState.value.rendererRetryNonce)

            vm.onRendererError("OpenGL ES 3.0 is required", unsupportedGles = true)
            assertTrue(vm.uiState.value.rendererUnsupportedGles)

            vm.retryRenderer()
            val resetState = vm.uiState.value
            assertEquals(1, resetState.rendererRetryNonce)
            assertNull(resetState.rendererError)
            assertFalse(resetState.rendererUnsupportedGles)
            assertFalse(resetState.isRendererReady)
            assertEquals(0f, resetState.rendererLoadProgress, 0.0001f)
            assertEquals(SceneLoadStage.PREPARING, resetState.rendererLoadStage)

            // Recomposition retries engine attach cleanly without throwing on JVM
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1, vm.uiState.value.rendererRetryNonce)
            assertFalse(vm.uiState.value.isRendererReady)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun startupDatabaseFailureSetsStartupErrorWithoutCrashingOrDeletingData() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dbName = "amar_gram_startup_preservation_test.db"
        app.deleteDatabase(dbName)
        val dbFile = app.getDatabasePath(dbName)
        val store = ViewModelStore()
        var closedDb: AmarGramDatabase? = null
        var reopenedDb: AmarGramDatabase? = null
        try {
            val seedDb = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
                .allowMainThreadQueries()
                .build()
            closedDb = seedDb
            val seedRepo = GameRepository(seedDb, ioDispatcher = Dispatchers.Unconfined)
            seedRepo.startNewGame(nowEpochMs = 2_000L)
            seedRepo.saveProgress(
                SaveStatePayload(
                    posX = 9.5f,
                    posY = 0.05f,
                    posZ = -4.25f,
                    yawDegrees = 90f,
                    currentDay = 7,
                    timeOfDayMinutes = 615f,
                    weather = WeatherType.CLOUDY,
                    weatherDurationLeftMinutes = 180f,
                    totalElapsedGameMinutes = 9_255.0,
                ),
            )
            seedDb.close()
            assertTrue(dbFile.exists())

            val failingRepo = GameRepository(seedDb, ioDispatcher = Dispatchers.Unconfined)
            val failingFactory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
                    GameViewModel(app, failingRepo) as T
            }
            val vm = ViewModelProvider.create(store, failingFactory)[GameViewModel::class.java]

            val deadlineMs = System.currentTimeMillis() + 3_000L
            while (vm.uiState.value.startupError == null && System.currentTimeMillis() < deadlineMs) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(15L)
            }

            assertNotNull("Expected startupError when initial Room query fails", vm.uiState.value.startupError)
            assertTrue(vm.uiState.value.startupError!!.isNotBlank())
            assertFalse(vm.uiState.value.isInitialized)
            assertTrue("Database file must remain intact on startup error", dbFile.exists())

            // Reopening the database confirms existing saved progress was never wiped or reset
            reopenedDb = Room.databaseBuilder(app, AmarGramDatabase::class.java, dbName)
                .allowMainThreadQueries()
                .build()
            val verifyRepo = GameRepository(reopenedDb, ioDispatcher = Dispatchers.Unconfined)
            val restored = verifyRepo.loadActiveSave()
            assertNotNull(restored)
            assertEquals(7, restored!!.world.currentDay)
            assertEquals(9.5f, restored.player.posX, 0.001f)
            assertEquals(-4.25f, restored.player.posZ, 0.001f)
        } finally {
            store.clear()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            reopenedDb?.close()
            closedDb?.close()
            app.deleteDatabase(dbName)
        }
    }

    @Test
    fun stagedLoadingPlanAndPrefetchManifestAreMonotonicAndComplete() {
        val stages = FilamentVillageEngine.LOAD_STAGES
        assertEquals(10, stages.size)
        assertEquals(10, stages.map { it.first }.distinct().size)
        assertFalse(stages.any { it.first == SceneLoadStage.PREPARING })
        assertEquals(SceneLoadStage.FINALIZING, stages.last().first)

        var previous = 0.25f
        for ((stage, progress) in stages) {
            assertTrue("Stage $stage progress $progress must exceed $previous", progress > previous)
            previous = progress
        }
        assertEquals(1.0f, stages.last().second, 0.0001f)

        val app = ApplicationProvider.getApplicationContext<Application>()
        val manifest = VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS
        assertEquals(111, manifest.size)
        assertEquals(111, manifest.distinct().size)
        for (path in manifest) {
            app.assets.open(path).use { stream ->
                assertTrue("Expected non-empty GLB asset at $path", stream.read() >= 0)
            }
        }

        val reported = mutableListOf<Float>()
        val prefetched = VillageAssetLoader.prefetchOnIo(
            assetManager = app.assets,
            isCancelled = { false },
            onProgress = { reported.add(it) },
        )
        assertEquals(111, prefetched.glbBuffers.size)
        assertTrue(prefetched.glbBuffers.values.all { it.isDirect && it.remaining() > 0 })
        assertTrue("Expected at least 31 textures prefetched", prefetched.textureBuffers.size >= 31)
        assertTrue(prefetched.textureBuffers.values.all { it.isDirect && it.remaining() > 0 })
        assertTrue(reported.isNotEmpty())
        assertEquals(1.0f, reported.last(), 0.0001f)
        assertTrue(reported.zipWithNext().all { (a, b) -> b >= a })

        val cancelled = VillageAssetLoader.prefetchOnIo(
            assetManager = app.assets,
            isCancelled = { true },
        )
        assertTrue(cancelled.glbBuffers.isEmpty())
        assertTrue(cancelled.textureBuffers.isEmpty())
    }
}
