package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.domain.CharacterSlotCatalog
import com.example.domain.CharacterSlotConfigCodec
import com.example.domain.CustomCharacterOverride
import com.example.domain.CustomImportResult
import com.example.domain.GlbErrorReason
import com.example.domain.GlbFileValidator
import com.example.domain.GlbValidationResult
import java.io.File
import java.io.FileOutputStream

/**
 * Stores user-imported `.glb` character replacements and alignment metadata inside app-private
 * storage (`filesDir/custom_characters/`). Requires zero runtime/storage permissions and keeps
 * Room Schema v4 completely untouched.
 */
class CustomCharacterRepository(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val storageDir: File = File(appContext.filesDir, DIR_NAME)
    private val configFile: File = File(storageDir, CONFIG_FILE_NAME)
    private val lock = Any()

    fun loadOverrides(): Map<String, CustomCharacterOverride> = synchronized(lock) {
        if (!configFile.isFile) return emptyMap()
        val raw = runCatching { configFile.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyMap()
        val decoded = CharacterSlotConfigCodec.decode(raw)
        val existing = LinkedHashMap<String, CustomCharacterOverride>(decoded.size)
        var pruned = false
        for ((slotId, override) in decoded) {
            val file = rawSlotFile(slotId)
            if (file != null && file.isFile && file.length() in GlbFileValidator.MIN_FILE_BYTES..GlbFileValidator.MAX_FILE_BYTES) {
                existing[slotId] = override.copy(sizeBytes = file.length())
            } else {
                pruned = true
            }
        }
        if (pruned) {
            writeConfigLocked(existing)
        }
        existing
    }

    fun overrideForSlot(slotId: String): CustomCharacterOverride? = loadOverrides()[slotId]

    fun fileForSlot(slotId: String): File? = synchronized(lock) {
        val file = rawSlotFile(slotId) ?: return null
        if (!file.isFile) return null
        val len = file.length()
        if (len !in GlbFileValidator.MIN_FILE_BYTES..GlbFileValidator.MAX_FILE_BYTES) return null
        file
    }

    /**
     * Streams a user-selected document into a temporary file, validates its `.glb` 2.0 header and
     * 25 MB size cap, and atomically installs it for [slotId]. Call from a background I/O thread.
     */
    fun importFromUri(slotId: String, uri: Uri): CustomImportResult {
        if (!CharacterSlotCatalog.isValidSlot(slotId)) {
            return CustomImportResult.Failure(GlbErrorReason.EMPTY_OR_UNREADABLE)
        }
        val targetFile = rawSlotFile(slotId)
            ?: return CustomImportResult.Failure(GlbErrorReason.EMPTY_OR_UNREADABLE)
        synchronized(lock) {
            if (!storageDir.exists() && !storageDir.mkdirs()) {
                return CustomImportResult.Failure(GlbErrorReason.EMPTY_OR_UNREADABLE)
            }
        }
        val tmpFile = File(storageDir, "$slotId.glb.tmp")
        return try {
            val stream = runCatching { appContext.contentResolver.openInputStream(uri) }.getOrNull()
                ?: return CustomImportResult.Failure(GlbErrorReason.EMPTY_OR_UNREADABLE)
            val header = ByteArray(GlbFileValidator.HEADER_BYTES)
            var headerFilled = 0
            var totalBytes = 0L
            val scratch = ByteArray(COPY_BUFFER_BYTES)

            stream.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    while (true) {
                        val read = input.read(scratch)
                        if (read <= 0) break
                        if (totalBytes + read > GlbFileValidator.MAX_FILE_BYTES) {
                            return CustomImportResult.Failure(GlbErrorReason.TOO_LARGE)
                        }
                        if (headerFilled < header.size) {
                            val toCopy = minOf(read, header.size - headerFilled)
                            System.arraycopy(scratch, 0, header, headerFilled, toCopy)
                            headerFilled += toCopy
                        }
                        output.write(scratch, 0, read)
                        totalBytes += read
                    }
                    output.fd.sync()
                }
            }

            if (headerFilled < GlbFileValidator.HEADER_BYTES) {
                return CustomImportResult.Failure(GlbErrorReason.EMPTY_OR_UNREADABLE)
            }
            when (val check = GlbFileValidator.validateHeader(header, totalBytes)) {
                is GlbValidationResult.Invalid -> return CustomImportResult.Failure(check.reason)
                is GlbValidationResult.Valid -> Unit
            }

            val displayName = CharacterSlotConfigCodec.sanitizeDisplayName(
                raw = queryDisplayName(uri),
                fallback = "$slotId.glb",
            )
            val installed = CustomCharacterOverride(
                slotId = slotId,
                displayName = displayName,
                sizeBytes = totalBytes,
                yawOffsetDeg = 0,
                heightMultiplier = 1.0f,
                updatedEpochMs = System.currentTimeMillis(),
            )
            synchronized(lock) {
                if (targetFile.exists() && !targetFile.delete()) {
                    // Rename on POSIX still replaces existing file if same filesystem.
                }
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
                val current = loadOverrides().toMutableMap()
                current[slotId] = installed
                writeConfigLocked(current)
            }
            CustomImportResult.Success(installed)
        } catch (_: Throwable) {
            CustomImportResult.Failure(GlbErrorReason.EMPTY_OR_UNREADABLE)
        } finally {
            if (tmpFile.exists()) {
                runCatching { tmpFile.delete() }
            }
        }
    }

    fun rotateSlotYaw(slotId: String, deltaDeg: Int = 90): CustomCharacterOverride? = synchronized(lock) {
        val current = loadOverrides().toMutableMap()
        val existing = current[slotId] ?: return null
        val updated = existing.copy(
            yawOffsetDeg = CharacterSlotConfigCodec.sanitizeYaw(existing.yawOffsetDeg + deltaDeg),
            updatedEpochMs = System.currentTimeMillis(),
        )
        current[slotId] = updated
        writeConfigLocked(current)
        updated
    }

    fun adjustSlotHeight(slotId: String, delta: Float): CustomCharacterOverride? = synchronized(lock) {
        val current = loadOverrides().toMutableMap()
        val existing = current[slotId] ?: return null
        val updated = existing.copy(
            heightMultiplier = CharacterSlotConfigCodec.sanitizeHeightMultiplier(existing.heightMultiplier + delta),
            updatedEpochMs = System.currentTimeMillis(),
        )
        current[slotId] = updated
        writeConfigLocked(current)
        updated
    }

    fun resetSlot(slotId: String): Boolean = synchronized(lock) {
        val file = rawSlotFile(slotId) ?: return false
        val current = loadOverrides().toMutableMap()
        val removedMeta = current.remove(slotId) != null
        val removedFile = if (file.exists()) file.delete() else false
        if (removedMeta || removedFile) {
            writeConfigLocked(current)
            true
        } else {
            false
        }
    }

    private fun rawSlotFile(slotId: String): File? {
        if (!CharacterSlotCatalog.isValidSlot(slotId)) return null
        return File(storageDir, "$slotId.glb")
    }

    private fun writeConfigLocked(overrides: Map<String, CustomCharacterOverride>) {
        runCatching {
            if (!storageDir.exists()) storageDir.mkdirs()
            val tmp = File(storageDir, "$CONFIG_FILE_NAME.tmp")
            tmp.writeText(CharacterSlotConfigCodec.encode(overrides), Charsets.UTF_8)
            if (!tmp.renameTo(configFile)) {
                tmp.copyTo(configFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        appContext.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }.getOrNull() ?: uri.lastPathSegment

    companion object {
        private const val DIR_NAME = "custom_characters"
        private const val CONFIG_FILE_NAME = "slot_config.json"
        private const val COPY_BUFFER_BYTES = 16 * 1024
    }
}
