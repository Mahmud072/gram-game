package com.example.data.repository

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Writes an atomic local JSON safety snapshot before applying major schema upgrades or
 * resetting expansion zones, ensuring zero silent player-save loss.
 */
class PreMigrationBackupHelper(
    private val backupDir: File,
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, BACKUP_DIR_NAME))

    private val lock = Any()

    fun saveBackupSnapshot(
        tag: String,
        schemaVersion: Int,
        moneyTaka: Long,
        currentDay: Int,
        playerXp: Long,
        playerLevel: Int,
        extraJson: Map<String, String> = emptyMap(),
    ): File? = synchronized(lock) {
        return runCatching {
            backupDir.mkdirs()
            val payload = JSONObject().apply {
                put("tag", tag)
                put("schemaVersion", schemaVersion)
                put("createdEpochMs", System.currentTimeMillis())
                put("moneyTaka", moneyTaka)
                put("currentDay", currentDay)
                put("playerXp", playerXp)
                put("playerLevel", playerLevel)
                val extras = JSONObject()
                extraJson.forEach { (k, v) -> extras.put(k, v) }
                put("extras", extras)
            }
            val target = File(backupDir, "${tag}_backup.json")
            val tmp = File(backupDir, "${tag}_backup.json.tmp")
            val bytes = payload.toString(2).toByteArray(Charsets.UTF_8)
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            if (!tmp.renameTo(target)) {
                target.writeBytes(bytes)
                tmp.delete()
            }
            target
        }.getOrNull()
    }

    fun readBackupSnapshot(tag: String): JSONObject? = synchronized(lock) {
        val target = File(backupDir, "${tag}_backup.json")
        if (!target.exists()) return null
        return runCatching { JSONObject(target.readText(Charsets.UTF_8)) }.getOrNull()
    }

    fun hasBackup(tag: String): Boolean = File(backupDir, "${tag}_backup.json").exists()

    companion object {
        private const val BACKUP_DIR_NAME = "save_backups"
        const val TAG_PRE_V8 = "pre_v8"
    }
}
