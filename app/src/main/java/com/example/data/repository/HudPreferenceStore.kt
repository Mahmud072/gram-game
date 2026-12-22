package com.example.data.repository

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Lightweight, zero-permission offline UI preference store stored inside app-private
 * `filesDir/ui_prefs.json` so HUD style toggles require zero Room schema migrations.
 */
class HudPreferenceStore(
    private val prefsFile: File,
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, FILE_NAME))

    private val lock = Any()

    fun readSmartCleanHud(defaultValue: Boolean = true): Boolean = synchronized(lock) {
        if (!prefsFile.exists()) return defaultValue
        return runCatching {
            val json = JSONObject(prefsFile.readText(Charsets.UTF_8))
            json.optBoolean(KEY_SMART_CLEAN_HUD, defaultValue)
        }.getOrDefault(defaultValue)
    }

    fun writeSmartCleanHud(enabled: Boolean) = synchronized(lock) {
        runCatching {
            prefsFile.parentFile?.mkdirs()
            val json = if (prefsFile.exists()) {
                runCatching { JSONObject(prefsFile.readText(Charsets.UTF_8)) }.getOrElse { JSONObject() }
            } else {
                JSONObject()
            }
            json.put(KEY_SMART_CLEAN_HUD, enabled)
            val bytes = json.toString().toByteArray(Charsets.UTF_8)
            val tmpFile = File(prefsFile.parentFile, "${prefsFile.name}.tmp")
            FileOutputStream(tmpFile).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            if (!tmpFile.renameTo(prefsFile)) {
                prefsFile.writeBytes(bytes)
                tmpFile.delete()
            }
        }
    }

    companion object {
        private const val FILE_NAME = "ui_prefs.json"
        private const val KEY_SMART_CLEAN_HUD = "smart_clean_hud"
    }
}
