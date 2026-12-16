package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.BuildingEntity
import com.example.data.db.ConstructionStatus
import com.example.data.db.GraphicsQuality
import com.example.data.db.WeatherType
import com.example.domain.BuildingIds
import com.example.domain.DayPeriod
import com.example.domain.NpcCatalog
import com.example.domain.NpcDialogueCatalog
import com.example.domain.NpcDialogueContext
import com.example.domain.NpcIds
import com.example.domain.VillageConstants
import com.example.engine.atmosphere.NightLightingPlanner
import com.example.engine.character.NpcSimulationController
import com.example.engine.render.LodTier
import com.example.engine.render.VillageLodPolicy
import com.example.engine.world.VillageDressingLayout
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone4VillageLifeTest {

    private fun localizedContext(base: Context, langTag: String): Context {
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(Locale.forLanguageTag(langTag))
        return base.createConfigurationContext(cfg)
    }

    @Test
    fun allThirteenMilestone4GlbsExistWithValidBinaryHeaders() {
        val assets = ApplicationProvider.getApplicationContext<Context>().assets
        val glbs = listOf(
            "models/characters/npc_tea_keeper.glb",
            "models/characters/npc_shopkeeper.glb",
            "models/characters/npc_farmer.glb",
            "models/characters/npc_villager_elder.glb",
            "models/characters/npc_villager_woman.glb",
            "models/environment/dingi_boat.glb",
            "models/environment/haystack.glb",
            "models/environment/clay_pots.glb",
            "models/environment/tube_well.glb",
            "models/environment/wooden_bench.glb",
            "models/environment/market_baskets.glb",
            "models/environment/lantern_post.glb",
            "models/environment/window_glow.glb",
        )
        assertEquals(13, glbs.size)
        for (path in glbs) {
            val bytes = assets.open(path).use { it.readBytes() }
            assertTrue("GLB too small: $path", bytes.size > 120)
            val buf = ByteBuffer.wrap(bytes, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals("Invalid glTF magic in $path", 0x46546C67, buf.int)
            assertEquals("Expected glTF v2 in $path", 2, buf.int)
            assertEquals("Declared GLB byte length mismatch in $path", bytes.size, buf.int)
        }
        val textures = listOf(
            "textures/tex_straw_albedo.png",
            "textures/tex_terracotta_albedo.png",
        )
        for (path in textures) {
            val bytes = assets.open(path).use { it.readBytes() }
            assertTrue("Texture too small: $path", bytes.size > 64)
            // PNG signature: 89 50 4E 47
            assertEquals(0x89.toByte(), bytes[0])
            assertEquals(0x50.toByte(), bytes[1])
            assertEquals(0x4E.toByte(), bytes[2])
            assertEquals(0x47.toByte(), bytes[3])
        }
    }

    @Test
    fun npcSimulationKeepsShopkeepersStationaryAndWalkersClearOfObstacles() {
        val controller = NpcSimulationController()
        assertEquals(5, controller.count)
        assertEquals(2, NpcCatalog.allNpcs.count { it.isStationary })
        assertEquals(3, NpcCatalog.allNpcs.count { !it.isStationary })

        val builtBuildings = listOf(
            BuildingEntity(BuildingIds.MAIN_HOUSE, "tin_house", 3, ConstructionStatus.BUILT, worldX = 0f, worldZ = 0f),
            BuildingEntity(BuildingIds.CHICKEN_SHELTER, "chicken_shelter", 2, ConstructionStatus.BUILT, worldX = 0f, worldZ = 0f),
            BuildingEntity(BuildingIds.COW_SHED, "cow_shed", 2, ConstructionStatus.BUILT, worldX = 0f, worldZ = 0f),
        )
        val colliders = VillageLayout.activeCollidersFor(builtBuildings)

        val traveled = FloatArray(controller.count)
        val prevX = controller.posX.copyOf()
        val prevZ = controller.posZ.copyOf()
        val bound = VillageConstants.PLAYABLE_HALF_BOUND + 0.01f

        // Simulate 180 seconds at dt = 0.05s with player standing far away
        val steps = 3600
        for (step in 0 until steps) {
            controller.step(
                dt = 0.05f,
                playerX = -30f,
                playerZ = 30f,
                activeTalkNpcId = null,
                isPaused = false,
                isRaining = step in 1200..1600,
                colliders = colliders,
            )
            for (i in 0 until controller.count) {
                val def = controller.npcs[i]
                val x = controller.posX[i]
                val z = controller.posZ[i]
                val y = controller.posY[i]
                assertTrue("Non-finite pose for ${def.id}", x.isFinite() && y.isFinite() && z.isFinite())
                assertTrue("Out of bounds for ${def.id}: ($x, $z)", abs(x) <= bound && abs(z) <= bound)

                val moved = hypot(x - prevX[i], z - prevZ[i])
                traveled[i] += moved
                prevX[i] = x
                prevZ[i] = z

                if (def.isStationary) {
                    assertEquals("Shopkeeper ${def.id} drifted X", def.homeX, x, 1e-4f)
                    assertEquals("Shopkeeper ${def.id} drifted Z", def.homeZ, z, 1e-4f)
                } else {
                    assertTrue("Walker ${def.id} moved too far in one tick: $moved", moved <= 0.15f)
                    assertFalse(
                        "Walker ${def.id} entered deep water at ($x, $z) step $step",
                        VillageTerrainMath.isBlockedByDeepWater(x, z),
                    )
                    for (box in colliders) {
                        val inside = x in (box.minX + 0.08f)..(box.maxX - 0.08f) &&
                            z in (box.minZ + 0.08f)..(box.maxZ - 0.08f)
                        assertFalse(
                            "Walker ${def.id} overlapped collider $box at ($x, $z)",
                            inside,
                        )
                    }
                }
            }
        }

        for (i in 0 until controller.count) {
            val def = controller.npcs[i]
            if (def.isStationary) {
                assertEquals(0f, traveled[i], 1e-4f)
            } else {
                assertTrue("Walker ${def.id} barely moved: ${traveled[i]}m", traveled[i] > 10f)
            }
        }

        // Verify talking pauses stride and turns walking NPC smoothly toward the player
        val malekIdx = NpcCatalog.indexOf(NpcIds.MALEK_FARMER)
        val startX = controller.posX[malekIdx]
        val startZ = controller.posZ[malekIdx]
        val listenerX = startX + 2.0f
        val listenerZ = startZ + 1.0f
        assertEquals(
            NpcIds.MALEK_FARMER,
            controller.findNearestWalkingNpcId(listenerX, listenerZ, -110f),
        )
        repeat(60) {
            controller.step(
                dt = 0.05f,
                playerX = listenerX,
                playerZ = listenerZ,
                activeTalkNpcId = NpcIds.MALEK_FARMER,
                isPaused = true,
                colliders = colliders,
            )
        }
        assertEquals(startX, controller.posX[malekIdx], 1e-4f)
        assertEquals(startZ, controller.posZ[malekIdx], 1e-4f)
        assertTrue(controller.speedRatio[malekIdx] < 0.05f)
        val expectedYaw = (((atan2(listenerX - startX, listenerZ - startZ) * 180.0 / Math.PI) % 360.0) + 360.0) % 360.0
        var yawDiff = ((expectedYaw - controller.yawDeg[malekIdx] + 540.0) % 360.0) - 180.0
        if (yawDiff < -180.0) yawDiff += 360.0
        assertTrue("NPC did not turn toward player (diff=$yawDiff)", abs(yawDiff) < 3.0)
    }

    @Test
    fun npcDialogueCoversAllPeriodsWeatherStoriesAndContextTips() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val en = localizedContext(base, "en")
        val bn = localizedContext(base, "bn")

        for (npc in NpcCatalog.allNpcs) {
            for (ctx in listOf(en, bn)) {
                assertTrue(ctx.getString(NpcDialogueCatalog.nameRes(npc.id)).isNotBlank())
                assertTrue(ctx.getString(NpcDialogueCatalog.roleRes(npc.role)).isNotBlank())
                for (period in DayPeriod.entries) {
                    val sunny = ctx.getString(NpcDialogueCatalog.resolveGreetingRes(npc.id, period, WeatherType.SUNNY))
                    val rainy = ctx.getString(NpcDialogueCatalog.resolveGreetingRes(npc.id, period, WeatherType.RAINY))
                    assertTrue(sunny.isNotBlank())
                    assertTrue(rainy.isNotBlank())
                }
            }
            val morningRes = NpcDialogueCatalog.resolveGreetingRes(npc.id, DayPeriod.MORNING, WeatherType.SUNNY)
            val nightRes = NpcDialogueCatalog.resolveGreetingRes(npc.id, DayPeriod.NIGHT, WeatherType.SUNNY)
            val rainRes = NpcDialogueCatalog.resolveGreetingRes(npc.id, DayPeriod.MORNING, WeatherType.RAINY)
            assertNotEquals(morningRes, nightRes)
            assertNotEquals(morningRes, rainRes)

            val stories = NpcDialogueCatalog.storiesFor(npc.id)
            assertEquals(3, stories.size)
            assertEquals(stories[0], NpcDialogueCatalog.resolveStoryRes(npc.id, 3))
            assertEquals(stories[2], NpcDialogueCatalog.resolveStoryRes(npc.id, -1))
            for (res in stories) {
                assertTrue(en.getString(res).isNotBlank())
                assertTrue(bn.getString(res).isNotBlank())
            }
        }

        // Priority checks for live context tips
        val calmCtx = NpcDialogueContext(
            dayPeriod = DayPeriod.MORNING,
            weather = WeatherType.SUNNY,
            currentDay = 4,
            energyCondition = 90,
            emptyPlotCount = 0,
            dryPlotCount = 0,
            readyPlotCount = 0,
            hasPondFish = true,
            pondFishReady = false,
            chickenShelterBuilt = true,
            cowShedBuilt = true,
            hungryAnimalCount = 0,
            readyAnimalCount = 0,
            claimableMissionCount = 0,
            mainHouseLevel = 3,
        )
        assertEquals(R.string.npc_tip_ctx_claim_mission, NpcDialogueCatalog.tipsFor(NpcIds.KARIM_TEA, calmCtx.copy(claimableMissionCount = 1, energyCondition = 10)).first())
        assertEquals(R.string.npc_tip_ctx_low_energy, NpcDialogueCatalog.tipsFor(NpcIds.KARIM_TEA, calmCtx.copy(energyCondition = 25, readyPlotCount = 2)).first())
        assertEquals(R.string.npc_tip_ctx_harvest_ready, NpcDialogueCatalog.tipsFor(NpcIds.MALEK_FARMER, calmCtx.copy(readyPlotCount = 1, pondFishReady = true)).first())
        assertEquals(R.string.npc_tip_ctx_fish_ready, NpcDialogueCatalog.tipsFor(NpcIds.AMINA_NEIGHBOR, calmCtx.copy(pondFishReady = true, dryPlotCount = 2)).first())
        assertEquals(R.string.npc_tip_ctx_build_coop, NpcDialogueCatalog.tipsFor(NpcIds.SHAMSUL_ELDER, calmCtx.copy(chickenShelterBuilt = false, cowShedBuilt = false)).first())
        assertEquals(2, NpcDialogueCatalog.tipsFor(NpcIds.RAHIM_BAZAR, calmCtx).size)

        // Ensure all 12 context tips resolve non-blank in both EN and BN
        val allTipCtx = calmCtx.copy(
            claimableMissionCount = 1,
            energyCondition = 10,
            readyPlotCount = 1,
            pondFishReady = true,
            readyAnimalCount = 1,
            dryPlotCount = 1,
            hungryAnimalCount = 1,
            emptyPlotCount = 8,
            hasPondFish = false,
            chickenShelterBuilt = false,
            cowShedBuilt = false,
            mainHouseLevel = 1,
        )
        for (res in NpcDialogueCatalog.tipsFor(NpcIds.KARIM_TEA, allTipCtx)) {
            assertTrue(en.getString(res).isNotBlank())
            assertTrue(bn.getString(res).isNotBlank())
        }
        assertNotNull(NpcCatalog.byLinkedInteractableId("tea_stall"))
        assertNotNull(NpcCatalog.byLinkedInteractableId("market_stall"))
    }

    @Test
    fun lodPolicyIsMonotonicAndHysteresisPreventsBoundaryFlicker() {
        val low = VillageLodPolicy.profileFor(GraphicsQuality.LOW)
        val med = VillageLodPolicy.profileFor(GraphicsQuality.MEDIUM)
        val high = VillageLodPolicy.profileFor(GraphicsQuality.HIGH)

        for (tier in LodTier.entries) {
            assertTrue(VillageLodPolicy.cutoffFor(low, tier) < VillageLodPolicy.cutoffFor(med, tier))
            assertTrue(VillageLodPolicy.cutoffFor(med, tier) < VillageLodPolicy.cutoffFor(high, tier))
        }
        assertEquals(0, low.maxNightPointLights)
        assertEquals(3, med.maxNightPointLights)
        assertEquals(5, high.maxNightPointLights)
        assertFalse(low.enableNightBloom)
        assertFalse(med.enableNightBloom)
        assertTrue(high.enableNightBloom)
        assertTrue(low.cameraFarClip < med.cameraFarClip && med.cameraFarClip < high.cameraFarClip)
        assertTrue(low.shadowCasterCutoffDist < med.shadowCasterCutoffDist && med.shadowCasterCutoffDist < high.shadowCasterCutoffDist)
        assertTrue(low.animThrottleDist < med.animThrottleDist && med.animThrottleDist < high.animThrottleDist)

        // Hysteresis keeps current visibility state inside [cutoff - 3, cutoff + 3]
        val cutoff = 44f
        val insideBandDistSq = 45.5f * 45.5f
        assertTrue(VillageLodPolicy.shouldBeVisible(insideBandDistSq, currentlyVisible = true, cutoffMeters = cutoff))
        assertFalse(VillageLodPolicy.shouldBeVisible(insideBandDistSq, currentlyVisible = false, cutoffMeters = cutoff))
        assertFalse(VillageLodPolicy.shouldBeVisible(47.2f * 47.2f, currentlyVisible = true, cutoffMeters = cutoff))
        assertTrue(VillageLodPolicy.shouldBeVisible(40.8f * 40.8f, currentlyVisible = false, cutoffMeters = cutoff))

        // Alternate-frame animation throttling applies only beyond animThrottleDist
        val nearSq = (med.animThrottleDist - 2f).let { it * it }
        val farSq = (med.animThrottleDist + 2f).let { it * it }
        assertFalse(VillageLodPolicy.shouldSkipAnimationFrame(nearSq, frameTick = 0, med))
        assertFalse(VillageLodPolicy.shouldSkipAnimationFrame(nearSq, frameTick = 1, med))
        assertFalse(VillageLodPolicy.shouldSkipAnimationFrame(farSq, frameTick = 0, med))
        assertTrue(VillageLodPolicy.shouldSkipAnimationFrame(farSq, frameTick = 1, med))
    }

    @Test
    fun nightLightingPlannerRampsSmoothlyAndRespectsWeather() {
        assertEquals(0f, NightLightingPlanner.computeNightGlowFactor(720f, WeatherType.SUNNY), 1e-4f)
        assertEquals(0f, NightLightingPlanner.computeNightGlowFactor(720f, WeatherType.RAINY), 1e-4f)
        assertEquals(1f, NightLightingPlanner.computeNightGlowFactor(0f, WeatherType.SUNNY), 1e-4f)
        assertEquals(1f, NightLightingPlanner.computeNightGlowFactor(1320f, WeatherType.SUNNY), 1e-4f)

        // Monotonic dusk ramp (17:30 = 1050 .. 19:30 = 1170)
        var prev = -1f
        for (m in 1050..1170 step 10) {
            val g = NightLightingPlanner.computeNightGlowFactor(m.toFloat(), WeatherType.SUNNY)
            assertTrue("Dusk glow not monotonic at $m: $prev -> $g", g >= prev - 1e-5f)
            prev = g
        }
        assertTrue(prev > 0.99f)

        // Monotonic dawn fade (05:00 = 300 .. 06:30 = 390)
        prev = 2f
        for (m in 300..390 step 10) {
            val g = NightLightingPlanner.computeNightGlowFactor(m.toFloat(), WeatherType.SUNNY)
            assertTrue("Dawn glow not monotonic at $m: $prev -> $g", g <= prev + 1e-5f)
            prev = g
        }
        assertTrue(prev < 0.01f)

        // Rainy twilight boosts warmth above sunny twilight
        val sunnyDusk = NightLightingPlanner.computeNightGlowFactor(1020f, WeatherType.SUNNY)
        val cloudyDusk = NightLightingPlanner.computeNightGlowFactor(1020f, WeatherType.CLOUDY)
        val rainyDusk = NightLightingPlanner.computeNightGlowFactor(1020f, WeatherType.RAINY)
        assertTrue(sunnyDusk < cloudyDusk && cloudyDusk < rainyDusk)

        // Flicker remains gently bounded around base glow
        val base = 0.8f
        for (t in 0..200) {
            val flickered = NightLightingPlanner.applyCandleFlicker(base, t * 0.13f, 1.1f)
            assertTrue("Flicker out of range: $flickered", flickered in (base * 0.92f)..(base * 1.05f))
        }
        assertEquals(0f, NightLightingPlanner.applyCandleFlicker(0f, 3.0f), 1e-5f)
    }

    @Test
    fun dressingPropCollidersStayClearOfSpawnPlotsBridgeAndBoatsFloatOverWater() {
        val props = VillageDressingLayout.propColliders
        assertTrue(props.isNotEmpty())
        assertTrue(props.all { !it.blocksCamera })

        fun assertPointClearOfProps(label: String, x: Float, z: Float, margin: Float) {
            for (box in props) {
                val overlap = x in (box.minX - margin)..(box.maxX + margin) &&
                    z in (box.minZ - margin)..(box.maxZ + margin)
                assertFalse("$label ($x, $z) overlaps prop collider $box", overlap)
            }
        }

        // Player spawn must be completely unobstructed
        assertPointClearOfProps("spawn", VillageConstants.SPAWN_X, VillageConstants.SPAWN_Z, 1.2f)

        // All 8 crop plot beds (3.96m x 2.8m)
        VillageLayout.cropPlotPositions.forEachIndexed { idx, (px, pz) ->
            for (box in props) {
                val overlapX = (px - 2.0f) < box.maxX && (px + 2.0f) > box.minX
                val overlapZ = (pz - 1.4f) < box.maxZ && (pz + 1.4f) > box.minZ
                assertFalse("Crop plot ${idx + 1} overlaps prop collider $box", overlapX && overlapZ)
            }
        }

        // Bamboo bridge span and approaches
        for (box in props) {
            val overlapX = (VillageTerrainMath.BRIDGE_CENTER_X - 1.4f) < box.maxX &&
                (VillageTerrainMath.BRIDGE_CENTER_X + 1.4f) > box.minX
            val overlapZ = (VillageTerrainMath.BRIDGE_CENTER_Z - 4.4f) < box.maxZ &&
                (VillageTerrainMath.BRIDGE_CENTER_Z + 4.4f) > box.minZ
            assertFalse("Bamboo bridge overlaps prop collider $box", overlapX && overlapZ)
        }

        // Both dingi boats sit over water and pond boat stays outside the fish swim zone (0.56 radius)
        assertEquals(2, VillageDressingLayout.dingiBoats.size)
        for ((idx, boat) in VillageDressingLayout.dingiBoats.withIndex()) {
            val groundY = VillageTerrainMath.terrainHeight(boat.x, boat.z)
            assertTrue(
                "Boat $idx at (${boat.x}, ${boat.z}) is not over water (ground=$groundY, water=${boat.waterY})",
                groundY < boat.waterY - 0.25f,
            )
        }
        val pondBoat = VillageDressingLayout.dingiBoats[0]
        val normR = sqrt(
            ((pondBoat.x - VillageTerrainMath.POND_CENTER_X) / VillageTerrainMath.POND_RX).let { it * it } +
                ((pondBoat.z - VillageTerrainMath.POND_CENTER_Z) / VillageTerrainMath.POND_RZ).let { it * it },
        )
        assertTrue("Pond boat inside fish swim radius: $normR", normR > 0.56f)

        // Verify 8 lantern posts with unique priorities and 11 fixed + 2 main house windows per level
        assertEquals(8, VillageDressingLayout.lanternPosts.size)
        assertEquals(8, VillageDressingLayout.lanternPosts.map { it.pointLightPriority }.toSet().size)
        assertEquals(11, VillageDressingLayout.fixedWindowGlows.size)
        for (level in 1..3) {
            assertEquals(2, VillageDressingLayout.mainHouseWindowGlows(level).size)
        }
    }
}
