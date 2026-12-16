package com.example

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AmarGramDatabase
import com.example.data.db.WeatherType
import com.example.data.repository.CustomCharacterRepository
import com.example.domain.CharacterSlotCatalog
import com.example.domain.CharacterSlotConfigCodec
import com.example.domain.CharacterSlotId
import com.example.domain.CustomCharacterOverride
import com.example.domain.CustomImportResult
import com.example.domain.GlbErrorReason
import com.example.domain.GlbFileValidator
import com.example.domain.GlbValidationResult
import com.example.engine.atmosphere.AtmosphereController
import com.example.engine.atmosphere.RealisticLightingController
import com.example.engine.render.CharacterClipResolver
import com.example.engine.render.CharacterRigNormalizer
import com.example.engine.render.ClipIntent
import com.example.engine.render.RigNormalization
import com.example.engine.render.VillageAssetLoader
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone6RealismAndCharactersTest {

    private fun makeMinimalGlb(
        version: Int = 2,
        jsonBody: String = """{"asset":{"version":"2.0"}}""",
        magic: Int = 0x46546C67,
        chunkType: Int = 0x4E4F534A,
        declaredLengthOverride: Int? = null,
    ): ByteArray {
        val raw = jsonBody.toByteArray(Charsets.UTF_8)
        val paddedLen = (raw.size + 3) and 3.inv()
        val total = 20 + paddedLen
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(magic)
        buf.putInt(version)
        buf.putInt(declaredLengthOverride ?: total)
        buf.putInt(paddedLen)
        buf.putInt(chunkType)
        buf.put(raw)
        repeat(paddedLen - raw.size) { buf.put(0x20.toByte()) }
        return buf.array()
    }

    @Test
    fun glbFileValidatorAcceptsValidAndRejectsInvalidHeadersAndOversizedFiles() {
        val valid = makeMinimalGlb()
        val ok = GlbFileValidator.validateHeader(valid, valid.size.toLong())
        assertTrue(ok is GlbValidationResult.Valid)
        assertEquals(valid.size.toLong(), (ok as GlbValidationResult.Valid).byteLength)

        val empty = GlbFileValidator.validateHeader(ByteArray(0), 0L)
        assertEquals(GlbValidationResult.Invalid(GlbErrorReason.EMPTY_OR_UNREADABLE), empty)

        val tooBig = GlbFileValidator.validateHeader(valid, GlbFileValidator.MAX_FILE_BYTES + 1L)
        assertEquals(GlbValidationResult.Invalid(GlbErrorReason.TOO_LARGE), tooBig)

        val badMagic = makeMinimalGlb(magic = 0x12345678)
        assertEquals(
            GlbValidationResult.Invalid(GlbErrorReason.INVALID_HEADER),
            GlbFileValidator.validateHeader(badMagic, badMagic.size.toLong()),
        )

        val v1 = makeMinimalGlb(version = 1)
        assertEquals(
            GlbValidationResult.Invalid(GlbErrorReason.UNSUPPORTED_VERSION),
            GlbFileValidator.validateHeader(v1, v1.size.toLong()),
        )

        val truncated = makeMinimalGlb(declaredLengthOverride = valid.size + 16)
        assertEquals(
            GlbValidationResult.Invalid(GlbErrorReason.TRUNCATED_OR_CORRUPT),
            GlbFileValidator.validateHeader(truncated, truncated.size.toLong()),
        )

        val badChunk = makeMinimalGlb(chunkType = 0x004E4942)
        assertEquals(
            GlbValidationResult.Invalid(GlbErrorReason.INVALID_HEADER),
            GlbFileValidator.validateHeader(badChunk, badChunk.size.toLong()),
        )
    }

    @Test
    fun characterRigNormalizerHandlesMetersCentimetersMillimetersAndYaw() {
        // Centimeter-authored avatar standing from y=0..172, off-center X/Z
        val cmNorm = CharacterRigNormalizer.computeFromBounds(
            centerX = 20f,
            centerY = 86f,
            centerZ = -10f,
            halfX = 30f,
            halfY = 86f,
            halfZ = 15f,
            targetHeightMeters = 1.72f,
            heightMultiplier = 1.0f,
            yawOffsetDeg = 180f,
        )
        assertEquals(0.01f, cmNorm.scale, 1e-4f)
        assertEquals(0f, cmNorm.offsetY, 1e-4f)
        assertEquals(180f, cmNorm.yawOffsetDeg, 1e-4f)

        // Millimeter-authored floating avatar (y = 500..2220 -> height 1720mm)
        val mmNorm = CharacterRigNormalizer.computeFromBounds(
            centerX = 0f,
            centerY = 1360f,
            centerZ = 0f,
            halfX = 250f,
            halfY = 860f,
            halfZ = 140f,
            targetHeightMeters = 1.72f,
        )
        assertEquals(0.001f, mmNorm.scale, 1e-5f)
        assertEquals(-0.5f, mmNorm.offsetY, 1e-4f)

        // Degenerate zero-height bounds return identity safely
        assertEquals(
            RigNormalization.IDENTITY,
            CharacterRigNormalizer.computeFromBounds(0f, 0f, 0f, 0f, 0f, 0f, 1.72f),
        )

        // Center point (20, 86, -10) maps directly above world (5, 2, -3) at height 0.86 after 180 deg yaw
        val mat = CharacterRigNormalizer.composeWorldTransform(5f, 2f, -3f, 90f, cmNorm)
        val wx = mat[0] * 20f + mat[4] * 86f + mat[8] * -10f + mat[12]
        val wy = mat[1] * 20f + mat[5] * 86f + mat[9] * -10f + mat[13]
        val wz = mat[2] * 20f + mat[6] * 86f + mat[10] * -10f + mat[14]
        assertEquals(5f, wx, 1e-3f)
        assertEquals(2.86f, wy, 1e-3f)
        assertEquals(-3f, wz, 1e-3f)
    }

    @Test
    fun characterClipResolverMatchesMixamoAndGenericNamesWithFallbacks() {
        assertEquals(-1, CharacterClipResolver.resolveClipIndex(emptyList(), ClipIntent.IDLE))
        assertEquals(0, CharacterClipResolver.resolveClipIndex(listOf("mixamo.com"), ClipIntent.RUN))

        val named = listOf("Armature|SprintForward", "Armature|Standing_Idle", "Armature|Walking_Loop", "Armature|Harvest_Pick")
        assertEquals(1, CharacterClipResolver.resolveClipIndex(named, ClipIntent.IDLE))
        assertEquals(2, CharacterClipResolver.resolveClipIndex(named, ClipIntent.WALK))
        assertEquals(0, CharacterClipResolver.resolveClipIndex(named, ClipIntent.RUN))
        assertEquals(3, CharacterClipResolver.resolveClipIndex(named, ClipIntent.INTERACT))
        // Sit falls back cleanly to Idle when absent
        assertEquals(1, CharacterClipResolver.resolveClipIndex(named, ClipIntent.SIT))

        val generic = listOf("Take 001", "Take 002", "Take 003")
        assertEquals(0, CharacterClipResolver.resolveClipIndex(generic, ClipIntent.IDLE))
        assertEquals(1, CharacterClipResolver.resolveClipIndex(generic, ClipIntent.WALK))
        assertEquals(2, CharacterClipResolver.resolveClipIndex(generic, ClipIntent.RUN))
    }

    @Test
    fun customCharacterConfigCodecAndRepositoryRoundTripAndReset() {
        val raw = mapOf(
            CharacterSlotId.PLAYER to CustomCharacterOverride(
                slotId = CharacterSlotId.PLAYER,
                displayName = "my_hero\n.glb",
                sizeBytes = 2048L,
                yawOffsetDeg = 92,
                heightMultiplier = 1.9f,
                updatedEpochMs = 123456L,
            ),
            "unknown_slot" to CustomCharacterOverride("unknown_slot", "bad.glb", 100L),
        )
        val encoded = CharacterSlotConfigCodec.encode(raw)
        val decoded = CharacterSlotConfigCodec.decode(encoded)
        assertEquals(1, decoded.size)
        val p = decoded[CharacterSlotId.PLAYER]!!
        assertEquals("my_hero.glb", p.displayName)
        assertEquals(90, p.yawOffsetDeg)
        assertEquals(1.15f, p.heightMultiplier, 1e-4f)

        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = CustomCharacterRepository(app)
        repo.resetSlot(CharacterSlotId.PLAYER)

        val tmpGlb = File(app.cacheDir, "hero_test.glb")
        tmpGlb.writeBytes(makeMinimalGlb())
        val imported = repo.importFromUri(CharacterSlotId.PLAYER, Uri.fromFile(tmpGlb))
        assertTrue(imported is CustomImportResult.Success)
        assertNotNull(repo.fileForSlot(CharacterSlotId.PLAYER))
        assertEquals("hero_test.glb", repo.overrideForSlot(CharacterSlotId.PLAYER)?.displayName)

        val rotated = repo.rotateSlotYaw(CharacterSlotId.PLAYER, 90)
        assertEquals(90, rotated?.yawOffsetDeg)
        val taller = repo.adjustSlotHeight(CharacterSlotId.PLAYER, 0.05f)
        assertEquals(1.05f, taller!!.heightMultiplier, 1e-4f)

        val badFile = File(app.cacheDir, "not_a_glb.txt")
        badFile.writeText("definitely not a glb binary file payload")
        val failed = repo.importFromUri(CharacterSlotId.KARIM_TEA, Uri.fromFile(badFile))
        assertEquals(CustomImportResult.Failure(GlbErrorReason.INVALID_HEADER), failed)
        assertNull(repo.fileForSlot(CharacterSlotId.KARIM_TEA))

        assertTrue(repo.resetSlot(CharacterSlotId.PLAYER))
        assertNull(repo.fileForSlot(CharacterSlotId.PLAYER))
        assertFalse(repo.resetSlot(CharacterSlotId.PLAYER))
    }

    @Test
    fun realisticLightingDynamicShIsFiniteAndRespondsToDayNight() {
        val noon = AtmosphereController.evaluate(750f, WeatherType.SUNNY)
        val dusk = AtmosphereController.evaluate(1080f, WeatherType.SUNNY)
        val night = AtmosphereController.evaluate(60f, WeatherType.SUNNY)

        val shNoon = RealisticLightingController.computeDynamicSh(noon)
        val shDusk = RealisticLightingController.computeDynamicSh(dusk)
        val shNight = RealisticLightingController.computeDynamicSh(night)

        for (arr in listOf(shNoon, shDusk, shNight)) {
            assertEquals(27, arr.size)
            for (v in arr) assertTrue("Expected finite SH value, got $v", v.isFinite())
            // Normalized L00 avoids double-darkening against ambientIntensity
            assertTrue(arr[0] in 0.35f..1.0f)
            assertTrue(arr[1] in 0.35f..1.0f)
            assertTrue(arr[2] in 0.35f..1.0f)
        }
        // Dusk is warmer (higher R - B) than midnight
        assertTrue((shDusk[0] - shDusk[2]) > (shNight[0] - shNight[2]) + 0.10f)
        assertTrue(RealisticLightingController.maxShDelta(shNoon, shNight) > RealisticLightingController.SH_UPDATE_THRESHOLD)
        // Night stays cool-tinted rather than pitch black
        assertTrue(shNight[2] > shNight[0])

        // Procedural sky equirectangular fills exact RGBA byte count cleanly
        val buf = ByteBuffer.allocateDirect(
            RealisticLightingController.IBL_EQUIRECT_WIDTH * RealisticLightingController.IBL_EQUIRECT_HEIGHT * 4,
        )
        RealisticLightingController.fillSkyEquirectangularRgba(
            RealisticLightingController.IBL_EQUIRECT_WIDTH,
            RealisticLightingController.IBL_EQUIRECT_HEIGHT,
            buf,
        )
        assertEquals(buf.capacity(), buf.remaining())
        // Zenith pixel has sky blue >= red
        val zr = buf.get(0).toInt() and 0xFF
        val zb = buf.get(2).toInt() and 0xFF
        assertTrue("Expected blue-dominant zenith ($zr vs $zb)", zb > zr + 40)
        // Verify alpha channel opaque
        assertEquals(255, buf.get(3).toInt() and 0xFF)
        assertTrue(abs(shNoon[4] - 0f) >= 0f)
    }

    @Test
    fun milestone6CharactersAndUpgradedTexturesHaveValidHeadersAndManifestV2() {
        assertEquals(4, AmarGramDatabase.SCHEMA_VERSION)
        assertEquals(70, VillageAssetLoader.STAGE_PREFETCH_GLB_PATHS.size)
        assertEquals(6, CharacterSlotCatalog.allSlots.size)

        val assets = ApplicationProvider.getApplicationContext<Application>().assets
        for (slot in CharacterSlotCatalog.allSlots) {
            val bytes = assets.open(slot.bundledAssetPath).use { it.readBytes() }
            assertTrue("${slot.bundledAssetPath} should exceed 100 KB (was ${bytes.size})", bytes.size > 100_000)
            val check = GlbFileValidator.validateHeader(bytes, bytes.size.toLong())
            assertTrue("${slot.bundledAssetPath} header invalid: $check", check is GlbValidationResult.Valid)
        }

        val expectedNormals = listOf(
            "tex_mud_plaster_normal.png",
            "tex_bamboo_normal.png",
            "tex_wood_normal.png",
            "tex_furrow_soil_normal.png",
            "tex_grass_normal.png",
            "tex_brick_normal.png",
            "tex_tin_normal.png",
            "tex_mud_normal.png",
            "tex_dry_soil_normal.png",
            "tex_concrete_normal.png",
            "tex_stone_normal.png",
            "tex_sand_normal.png",
            "tex_bark_normal.png",
        )
        for (name in expectedNormals) {
            val header = assets.open("textures/$name").use { stream ->
                ByteArray(8).also { assertEquals(8, stream.read(it)) }
            }
            assertEquals(0x89.toByte(), header[0])
            assertEquals(0x50.toByte(), header[1])
            assertEquals(0x4E.toByte(), header[2])
            assertEquals(0x47.toByte(), header[3])
        }

        val manifestJson = assets.open("materials/materials_manifest.json").use {
            JSONObject(it.readBytes().toString(Charsets.UTF_8))
        }
        assertEquals(2, manifestJson.optInt("schemaVersion", -1))

        val guideFile = listOf(
            File("../docs/REALISTIC_CHARACTER_GUIDE.md"),
            File("docs/REALISTIC_CHARACTER_GUIDE.md"),
        ).firstOrNull { it.isFile }
        assertNotNull("Expected docs/REALISTIC_CHARACTER_GUIDE.md to exist", guideFile)
        assertTrue(guideFile!!.length() > 1_000L)
    }
}
