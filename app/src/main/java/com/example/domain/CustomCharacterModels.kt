package com.example.domain

import androidx.annotation.StringRes
import com.example.R
import org.json.JSONObject

/**
 * Stable identifiers for the 6 replaceable character slots (the playable hero + 5 villagers).
 * Slot IDs for NPCs match [NpcIds] verbatim so UI, repository, and renderer share one source of truth.
 */
object CharacterSlotId {
    const val PLAYER = "player"
    const val KARIM_TEA = NpcIds.KARIM_TEA
    const val RAHIM_BAZAR = NpcIds.RAHIM_BAZAR
    const val MALEK_FARMER = NpcIds.MALEK_FARMER
    const val SHAMSUL_ELDER = NpcIds.SHAMSUL_ELDER
    const val AMINA_NEIGHBOR = NpcIds.AMINA_NEIGHBOR
}

data class CharacterSlotSpec(
    val slotId: String,
    val isPlayer: Boolean,
    val bundledAssetPath: String,
    val bundledFileName: String,
    val targetHeightMeters: Float,
    val strideSwingScale: Float,
    @StringRes val labelRes: Int,
    val npcId: String? = null,
)

object CharacterSlotCatalog {
    val allSlots: List<CharacterSlotSpec> = listOf(
        CharacterSlotSpec(
            slotId = CharacterSlotId.PLAYER,
            isPlayer = true,
            bundledAssetPath = "models/characters/player_villager.glb",
            bundledFileName = "player_villager.glb",
            targetHeightMeters = 1.72f,
            strideSwingScale = 1.0f,
            labelRes = R.string.slot_player_name,
        ),
        CharacterSlotSpec(
            slotId = CharacterSlotId.KARIM_TEA,
            isPlayer = false,
            bundledAssetPath = "models/characters/npc_tea_keeper.glb",
            bundledFileName = "npc_tea_keeper.glb",
            targetHeightMeters = 1.70f,
            strideSwingScale = 1.0f,
            labelRes = R.string.npc_karim_name,
            npcId = NpcIds.KARIM_TEA,
        ),
        CharacterSlotSpec(
            slotId = CharacterSlotId.RAHIM_BAZAR,
            isPlayer = false,
            bundledAssetPath = "models/characters/npc_shopkeeper.glb",
            bundledFileName = "npc_shopkeeper.glb",
            targetHeightMeters = 1.71f,
            strideSwingScale = 1.0f,
            labelRes = R.string.npc_rahim_name,
            npcId = NpcIds.RAHIM_BAZAR,
        ),
        CharacterSlotSpec(
            slotId = CharacterSlotId.MALEK_FARMER,
            isPlayer = false,
            bundledAssetPath = "models/characters/npc_farmer.glb",
            bundledFileName = "npc_farmer.glb",
            targetHeightMeters = 1.72f,
            strideSwingScale = 1.0f,
            labelRes = R.string.npc_malek_name,
            npcId = NpcIds.MALEK_FARMER,
        ),
        CharacterSlotSpec(
            slotId = CharacterSlotId.SHAMSUL_ELDER,
            isPlayer = false,
            bundledAssetPath = "models/characters/npc_villager_elder.glb",
            bundledFileName = "npc_villager_elder.glb",
            targetHeightMeters = 1.67f,
            strideSwingScale = 0.82f,
            labelRes = R.string.npc_shamsul_name,
            npcId = NpcIds.SHAMSUL_ELDER,
        ),
        CharacterSlotSpec(
            slotId = CharacterSlotId.AMINA_NEIGHBOR,
            isPlayer = false,
            bundledAssetPath = "models/characters/npc_villager_woman.glb",
            bundledFileName = "npc_villager_woman.glb",
            targetHeightMeters = 1.61f,
            strideSwingScale = 0.42f,
            labelRes = R.string.npc_amina_name,
            npcId = NpcIds.AMINA_NEIGHBOR,
        ),
    )

    private val byIdMap: Map<String, CharacterSlotSpec> = allSlots.associateBy { it.slotId }

    fun byId(slotId: String): CharacterSlotSpec? = byIdMap[slotId]

    fun isValidSlot(slotId: String): Boolean = byIdMap.containsKey(slotId)
}

data class CustomCharacterOverride(
    val slotId: String,
    val displayName: String,
    val sizeBytes: Long,
    val yawOffsetDeg: Int = 0,
    val heightMultiplier: Float = 1.0f,
    val updatedEpochMs: Long = 0L,
)

enum class GlbErrorReason {
    EMPTY_OR_UNREADABLE,
    TOO_LARGE,
    INVALID_HEADER,
    UNSUPPORTED_VERSION,
    TRUNCATED_OR_CORRUPT,
}

sealed interface GlbValidationResult {
    data class Valid(val byteLength: Long, val jsonChunkLength: Long) : GlbValidationResult
    data class Invalid(val reason: GlbErrorReason) : GlbValidationResult
}

sealed interface CustomImportResult {
    data class Success(val override: CustomCharacterOverride) : CustomImportResult
    data class Failure(val reason: GlbErrorReason) : CustomImportResult
}

/**
 * Pure binary glTF 2.0 (.glb) header validator.
 * Rejects empty, oversized, wrong-magic, glTF 1.x, or truncated files before Filament parses them.
 */
object GlbFileValidator {
    const val MAX_FILE_BYTES: Long = 25L * 1024L * 1024L
    const val MIN_FILE_BYTES: Long = 28L
    const val HEADER_BYTES: Int = 20

    private const val GLB_MAGIC_LE: Int = 0x46546C67 // "glTF"
    private const val GLB_VERSION_2: Int = 2
    private const val CHUNK_TYPE_JSON_LE: Int = 0x4E4F534A // "JSON"

    fun validateHeader(header: ByteArray, actualFileBytes: Long): GlbValidationResult {
        if (actualFileBytes > MAX_FILE_BYTES) {
            return GlbValidationResult.Invalid(GlbErrorReason.TOO_LARGE)
        }
        if (actualFileBytes <= 0L || header.size < HEADER_BYTES) {
            return GlbValidationResult.Invalid(GlbErrorReason.EMPTY_OR_UNREADABLE)
        }
        if (actualFileBytes < MIN_FILE_BYTES) {
            return GlbValidationResult.Invalid(GlbErrorReason.TRUNCATED_OR_CORRUPT)
        }
        val magic = readIntLe(header, 0)
        if (magic != GLB_MAGIC_LE) {
            return GlbValidationResult.Invalid(GlbErrorReason.INVALID_HEADER)
        }
        val version = readIntLe(header, 4)
        if (version != GLB_VERSION_2) {
            return GlbValidationResult.Invalid(GlbErrorReason.UNSUPPORTED_VERSION)
        }
        val declaredLength = readIntLe(header, 8).toLong() and 0xFFFFFFFFL
        if (declaredLength < MIN_FILE_BYTES || declaredLength != actualFileBytes) {
            return GlbValidationResult.Invalid(GlbErrorReason.TRUNCATED_OR_CORRUPT)
        }
        val chunk0Length = readIntLe(header, 12).toLong() and 0xFFFFFFFFL
        val chunk0Type = readIntLe(header, 16)
        if (chunk0Type != CHUNK_TYPE_JSON_LE) {
            return GlbValidationResult.Invalid(GlbErrorReason.INVALID_HEADER)
        }
        if (chunk0Length <= 0L || HEADER_BYTES.toLong() + chunk0Length > actualFileBytes) {
            return GlbValidationResult.Invalid(GlbErrorReason.TRUNCATED_OR_CORRUPT)
        }
        return GlbValidationResult.Valid(byteLength = declaredLength, jsonChunkLength = chunk0Length)
    }

    private fun readIntLe(buf: ByteArray, offset: Int): Int {
        return (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8) or
            ((buf[offset + 2].toInt() and 0xFF) shl 16) or
            ((buf[offset + 3].toInt() and 0xFF) shl 24)
    }
}

/**
 * Pure JSON codec for app-private `custom_characters/slot_config.json`.
 * Sanitizes unknown slots, invalid yaw angles, out-of-range height multipliers, and control chars.
 */
object CharacterSlotConfigCodec {
    const val MIN_HEIGHT_MULT: Float = 0.85f
    const val MAX_HEIGHT_MULT: Float = 1.15f
    const val HEIGHT_STEP: Float = 0.05f
    private const val MAX_DISPLAY_NAME_LEN: Int = 48

    fun sanitizeYaw(deg: Int): Int {
        val norm = ((deg % 360) + 360) % 360
        return when {
            norm < 45 || norm >= 315 -> 0
            norm < 135 -> 90
            norm < 225 -> 180
            else -> 270
        }
    }

    fun sanitizeHeightMultiplier(value: Float): Float {
        if (!value.isFinite()) return 1.0f
        val clamped = value.coerceIn(MIN_HEIGHT_MULT, MAX_HEIGHT_MULT)
        val steps = kotlin.math.round(clamped / HEIGHT_STEP)
        return (steps * HEIGHT_STEP).coerceIn(MIN_HEIGHT_MULT, MAX_HEIGHT_MULT)
    }

    fun sanitizeDisplayName(raw: String?, fallback: String): String {
        val cleaned = raw.orEmpty()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .filter { ch -> ch >= ' ' && ch != '\u007F' }
            .trim()
        val chosen = if (cleaned.isNotEmpty()) cleaned else fallback
        return if (chosen.length > MAX_DISPLAY_NAME_LEN) {
            chosen.take(MAX_DISPLAY_NAME_LEN)
        } else {
            chosen
        }
    }

    fun encode(overrides: Map<String, CustomCharacterOverride>): String {
        val root = JSONObject()
        val slots = JSONObject()
        for ((slotId, item) in overrides) {
            if (!CharacterSlotCatalog.isValidSlot(slotId)) continue
            val obj = JSONObject()
            obj.put("displayName", sanitizeDisplayName(item.displayName, "$slotId.glb"))
            obj.put("sizeBytes", item.sizeBytes.coerceIn(0L, GlbFileValidator.MAX_FILE_BYTES))
            obj.put("yawOffsetDeg", sanitizeYaw(item.yawOffsetDeg))
            obj.put("heightMultiplier", sanitizeHeightMultiplier(item.heightMultiplier).toDouble())
            obj.put("updatedEpochMs", item.updatedEpochMs.coerceAtLeast(0L))
            slots.put(slotId, obj)
        }
        root.put("version", 1)
        root.put("slots", slots)
        return root.toString(2)
    }

    fun decode(rawJson: String): Map<String, CustomCharacterOverride> {
        if (rawJson.isBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(rawJson)
            val slots = root.optJSONObject("slots") ?: return@runCatching emptyMap()
            val result = LinkedHashMap<String, CustomCharacterOverride>()
            val keys = slots.keys()
            while (keys.hasNext()) {
                val slotId = keys.next()
                if (!CharacterSlotCatalog.isValidSlot(slotId)) continue
                val obj = slots.optJSONObject(slotId) ?: continue
                val sizeBytes = obj.optLong("sizeBytes", 0L)
                if (sizeBytes !in GlbFileValidator.MIN_FILE_BYTES..GlbFileValidator.MAX_FILE_BYTES) {
                    continue
                }
                result[slotId] = CustomCharacterOverride(
                    slotId = slotId,
                    displayName = sanitizeDisplayName(obj.optString("displayName", ""), "$slotId.glb"),
                    sizeBytes = sizeBytes,
                    yawOffsetDeg = sanitizeYaw(obj.optInt("yawOffsetDeg", 0)),
                    heightMultiplier = sanitizeHeightMultiplier(obj.optDouble("heightMultiplier", 1.0).toFloat()),
                    updatedEpochMs = obj.optLong("updatedEpochMs", 0L).coerceAtLeast(0L),
                )
            }
            result
        }.getOrDefault(emptyMap())
    }
}
