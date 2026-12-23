package com.example.data.repository

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Lightweight, zero-permission offline UI preference store stored inside app-private
 * `filesDir/ui_prefs.json` so HUD style and camera feel toggles require zero Room migrations.
 */
class HudPreferenceStore(
    private val prefsFile: File,
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, FILE_NAME))

    private val lock = Any()

    fun readSmartCleanHud(defaultValue: Boolean = true): Boolean = readJsonBoolean(KEY_SMART_CLEAN_HUD, defaultValue)

    fun writeSmartCleanHud(enabled: Boolean) = updateJson { put(KEY_SMART_CLEAN_HUD, enabled) }

    fun readNpcVoiceEnabled(defaultValue: Boolean = true): Boolean = readJsonBoolean(KEY_NPC_VOICE_ENABLED, defaultValue)

    fun writeNpcVoiceEnabled(enabled: Boolean) = updateJson { put(KEY_NPC_VOICE_ENABLED, enabled) }

    /**
     * Monotone sticky flag indicating the player has started or continued a game at least once.
     * Deliberately exposes no API to flip back to false so existing saves are never exposed to resets.
     */
    fun readHasEverPlayed(): Boolean = readJsonBoolean(KEY_HAS_EVER_PLAYED, false)

    fun writeHasEverPlayedTrue() = updateJson { put(KEY_HAS_EVER_PLAYED, true) }

    fun readInvertCameraY(defaultValue: Boolean = false): Boolean = readJsonBoolean(KEY_INVERT_CAMERA_Y, defaultValue)

    fun writeInvertCameraY(enabled: Boolean) = updateJson { put(KEY_INVERT_CAMERA_Y, enabled) }

    fun readCameraSmoothing(defaultValue: Float = DEFAULT_CAMERA_SMOOTHING): Float = synchronized(lock) {
        if (!prefsFile.exists()) return defaultValue
        return runCatching {
            val json = JSONObject(prefsFile.readText(Charsets.UTF_8))
            if (json.has(KEY_CAMERA_SMOOTHING)) {
                json.optDouble(KEY_CAMERA_SMOOTHING, defaultValue.toDouble()).toFloat()
                    .takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: defaultValue
            } else {
                defaultValue
            }
        }.getOrDefault(defaultValue)
    }

    fun writeCameraSmoothing(value: Float) {
        val clamped = if (value.isFinite()) value.coerceIn(0f, 1f) else DEFAULT_CAMERA_SMOOTHING
        updateJson { put(KEY_CAMERA_SMOOTHING, clamped.toDouble()) }
    }

    private fun readJsonBoolean(key: String, defaultValue: Boolean): Boolean = synchronized(lock) {
        if (!prefsFile.exists()) return defaultValue
        return runCatching {
            val json = JSONObject(prefsFile.readText(Charsets.UTF_8))
            json.optBoolean(key, defaultValue)
        }.getOrDefault(defaultValue)
    }

    private fun updateJson(mutator: JSONObject.() -> Unit) = synchronized(lock) {
        runCatching {
            prefsFile.parentFile?.mkdirs()
            val json = if (prefsFile.exists()) {
                runCatching { JSONObject(prefsFile.readText(Charsets.UTF_8)) }.getOrElse { JSONObject() }
            } else {
                JSONObject()
            }
            json.mutator()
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
        private const val KEY_NPC_VOICE_ENABLED = "npc_voice_enabled"
        private const val KEY_HAS_EVER_PLAYED = "has_ever_played"
        private const val KEY_INVERT_CAMERA_Y = "invert_camera_y"
        private const val KEY_CAMERA_SMOOTHING = "camera_smoothing"
        const val DEFAULT_CAMERA_SMOOTHING = 0.65f
    }
}
