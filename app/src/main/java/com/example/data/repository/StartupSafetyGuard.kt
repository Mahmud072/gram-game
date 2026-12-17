package com.example.data.repository

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Process
import com.example.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Snapshot of the app's offline startup safety state and latest crash report (if any).
 */
data class StartupSafetyState(
    val isSafeMode: Boolean = false,
    val consecutiveFailures: Int = 0,
    val requiresRecoveryGate: Boolean = false,
    val lastCrashReport: String? = null,
    val showCrashBannerOnMenu: Boolean = false,
)

/**
 * Lightweight, zero-permission, offline startup sentinel stored strictly inside app-private
 * `filesDir/startup_guard/` (no SharedPreferences, no DataStore, no Room schema changes).
 *
 * - Records compact, fsynced breadcrumbs while the 3D engine boots (`ATTACH_START`,
 *   `STAGE_TERRAIN`, ..., `APPLY_QUALITY_*`).
 * - Clears the active marker once the engine cleanly renders its baseline/enhanced frames or is
 *   paused/destroyed normally (so minimizing the app while loading never triggers Safe Mode).
 * - On the next launch, detects any un-cleared marker or uncaught exception, escalates:
 *   0 failures -> Normal Mode
 *   1 failure  -> Automatic Safe Mode (Low graphics, no AgX/shadows/bloom/MSAA, skip custom GLBs)
 *                 + dismissible Crash Report card on the Main Menu
 *   2+ failures -> Pre-3D Recovery Gate shown *before* mounting the Filament surface
 * - On Android 11+ (API 30+), enriches crash reports with `ApplicationExitInfo` (reason/signal)
 *   so native `SIGABRT`/`SIGSEGV` crashes can be copied directly on a phone with no PC or ADB.
 */
class StartupSafetyGuard(
    private val storageDir: File,
    private val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    private val currentVersionName: String = BuildConfig.VERSION_NAME,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val pidProvider: () -> Int = { Process.myPid() },
    private val deviceSummaryProvider: () -> String = ::defaultDeviceSummary,
    private val systemExitSummaryProvider: (previousPid: Int?) -> String? = { null },
) {
    constructor(context: Context) : this(
        storageDir = guardDirFor(context),
        systemExitSummaryProvider = { prevPid -> querySystemExitInfo(context.applicationContext, prevPid) },
    )

    private val lock = Any()
    private val stateFile = File(storageDir, STATE_FILE_NAME)
    private val bootMarkerFile = File(storageDir, BOOT_MARKER_FILE_NAME)
    private val pendingCrashFile = File(storageDir, PENDING_CRASH_FILE_NAME)
    private val lastCrashFile = File(storageDir, LAST_CRASH_FILE_NAME)

    @Volatile
    private var cachedState: StartupSafetyState? = null

    /**
     * Evaluates whether the previous launch ended unexpectedly. Idempotent within a single
     * [StartupSafetyGuard] instance so Activity recreation never double-counts a crash.
     */
    fun evaluateOnLaunch(): StartupSafetyState = synchronized(lock) {
        cachedState?.let { return it }

        val stored = readPersistedStateLocked()
        var failures = stored.consecutiveFailures
        var safeMode = stored.safeMode

        val markerJson = readJsonLocked(bootMarkerFile)
        val pendingCrash = readTextLocked(pendingCrashFile)?.takeIf { it.isNotBlank() }

        var crashDetected = false
        if (markerJson != null || pendingCrash != null) {
            val lastStage = markerJson?.optString("stage", "UNKNOWN")?.ifBlank { "UNKNOWN" } ?: "RUNTIME"
            val prevPid = markerJson?.optInt("pid", -1)?.takeIf { it > 0 }
            val markerVersionCode = markerJson?.optInt("versionCode", 0)?.coerceAtLeast(0) ?: 0
            val pendingVersionCode = parsePendingVersionCode(pendingCrash)
            val detectedVersionCode = when {
                markerVersionCode > 0 -> markerVersionCode
                pendingVersionCode > 0 -> pendingVersionCode
                else -> stored.versionCode
            }
            val isFromDifferentVersion = detectedVersionCode != 0 && detectedVersionCode != currentVersionCode
            val prevVersionCode = if (detectedVersionCode > 0) detectedVersionCode else currentVersionCode
            val fallbackVersionName = when {
                stored.versionCode == prevVersionCode && stored.versionName.isNotBlank() -> stored.versionName
                isFromDifferentVersion -> "v$prevVersionCode"
                else -> currentVersionName
            }
            val prevVersionName = markerJson?.optString("versionName", fallbackVersionName)
                ?.ifBlank { fallbackVersionName }
                ?: fallbackVersionName
            val prevTimeMs = markerJson?.optLong("timeMs", 0L)?.takeIf { it > 0L }
            val exitSummary = runCatching { systemExitSummaryProvider(prevPid) }.getOrNull()
            val source = if (pendingCrash != null) "UNCAUGHT_EXCEPTION" else "NATIVE_OR_SYSTEM_EXIT"

            if (isFromDifferentVersion) {
                // Archive the older version's leftover crash for Settings inspection,
                // then launch the newly installed version cleanly in Normal Mode.
                val archivedFailures = (failures + 1).coerceAtMost(MAX_CONSECUTIVE_FAILURES)
                val report = formatCrashReport(
                    source = source,
                    capturedAtMs = nowProvider(),
                    previousBootAtMs = prevTimeMs,
                    versionName = prevVersionName,
                    versionCode = prevVersionCode,
                    deviceSummary = deviceSummaryProvider(),
                    lastStage = lastStage,
                    consecutiveFailures = archivedFailures,
                    safeModeEnabled = false,
                    systemExitSummary = exitSummary,
                    detailTrace = pendingCrash,
                )
                writeTextAtomicLocked(lastCrashFile, report, sync = true)
                deleteQuietly(bootMarkerFile)
                deleteQuietly(pendingCrashFile)
                failures = 0
                safeMode = false
                crashDetected = false
                writePersistedStateLocked(PersistedState(0, false, currentVersionCode, currentVersionName))
            } else {
                crashDetected = true
                failures = (failures + 1).coerceAtMost(MAX_CONSECUTIVE_FAILURES)
                safeMode = true
                val report = formatCrashReport(
                    source = source,
                    capturedAtMs = nowProvider(),
                    previousBootAtMs = prevTimeMs,
                    versionName = prevVersionName,
                    versionCode = prevVersionCode,
                    deviceSummary = deviceSummaryProvider(),
                    lastStage = lastStage,
                    consecutiveFailures = failures,
                    safeModeEnabled = safeMode,
                    systemExitSummary = exitSummary,
                    detailTrace = pendingCrash,
                )
                writeTextAtomicLocked(lastCrashFile, report, sync = true)
                deleteQuietly(bootMarkerFile)
                deleteQuietly(pendingCrashFile)
                writePersistedStateLocked(PersistedState(failures, safeMode, currentVersionCode, currentVersionName))
            }
        } else if (stored.versionCode != 0 && stored.versionCode != currentVersionCode) {
            // Fresh app update with no leftover crash marker: reset Safe Mode so the new fix runs normally,
            // while keeping any older last_crash.txt viewable in Settings.
            failures = 0
            safeMode = false
            writePersistedStateLocked(PersistedState(0, false, currentVersionCode, currentVersionName))
        }

        val lastReport = readTextLocked(lastCrashFile)?.takeIf { it.isNotBlank() }
        val result = StartupSafetyState(
            isSafeMode = safeMode,
            consecutiveFailures = failures,
            requiresRecoveryGate = failures >= RECOVERY_GATE_THRESHOLD,
            lastCrashReport = lastReport,
            showCrashBannerOnMenu = crashDetected && lastReport != null && failures < RECOVERY_GATE_THRESHOLD,
        )
        cachedState = result
        result
    }

    fun currentState(): StartupSafetyState = cachedState ?: evaluateOnLaunch()

    /**
     * Writes and fsyncs the current startup breadcrumb stage so a sudden native `SIGABRT`/`SIGSEGV`
     * leaves behind the exact stage reached before process termination.
     */
    fun recordBootStage(stage: String) = synchronized(lock) {
        val cleanStage = stage.trim().replace('\n', ' ').take(80).ifEmpty { "UNKNOWN" }
        val json = JSONObject().apply {
            put("stage", cleanStage)
            put("versionCode", currentVersionCode)
            put("versionName", currentVersionName)
            put("pid", pidProvider())
            put("timeMs", nowProvider())
        }
        writeTextDirectLocked(bootMarkerFile, json.toString(), sync = true)
    }

    /**
     * Removes the active boot marker and resets [StartupSafetyState.consecutiveFailures] to 0 once
     * the 3D engine has rendered stably. Keeps [StartupSafetyState.isSafeMode] intact until the
     * player explicitly chooses to return to Normal Mode.
     */
    fun markStartupHealthy(): StartupSafetyState = synchronized(lock) {
        deleteQuietly(bootMarkerFile)
        val stored = readPersistedStateLocked()
        if (stored.consecutiveFailures != 0 || stored.versionCode != currentVersionCode) {
            writePersistedStateLocked(
                PersistedState(
                    consecutiveFailures = 0,
                    safeMode = stored.safeMode,
                    versionCode = currentVersionCode,
                    versionName = currentVersionName,
                ),
            )
        }
        val base = cachedState ?: StartupSafetyState(
            isSafeMode = stored.safeMode,
            lastCrashReport = readTextLocked(lastCrashFile)?.takeIf { it.isNotBlank() },
        )
        val updated = base.copy(consecutiveFailures = 0, requiresRecoveryGate = false)
        cachedState = updated
        updated
    }

    /**
     * Clears the active boot marker when the Activity/engine is paused, stopped, or destroyed
     * cleanly during startup so minimizing the app never triggers a false Safe Mode alert.
     */
    fun markCleanPause() = synchronized(lock) {
        deleteQuietly(bootMarkerFile)
    }

    /**
     * Persists a caught Kotlin/Java exception (e.g., renderer or Room startup error) to
     * `last_crash.txt` so the player can copy a complete formatted report from any error overlay.
     * Does not escalate [StartupSafetyState.consecutiveFailures] because the error was handled.
     */
    fun recordCaughtError(stage: String, throwable: Throwable): String = synchronized(lock) {
        val state = cachedState ?: StartupSafetyState()
        val report = formatCrashReport(
            source = "CAUGHT_ERROR",
            capturedAtMs = nowProvider(),
            previousBootAtMs = null,
            versionName = currentVersionName,
            versionCode = currentVersionCode,
            deviceSummary = deviceSummaryProvider(),
            lastStage = stage.take(80),
            consecutiveFailures = state.consecutiveFailures,
            safeModeEnabled = state.isSafeMode,
            systemExitSummary = null,
            detailTrace = stackTraceString(throwable),
        )
        writeTextAtomicLocked(lastCrashFile, report, sync = false)
        cachedState = state.copy(lastCrashReport = report)
        report
    }

    /**
     * Records a caught textual renderer error (when only a message is available).
     */
    fun recordCaughtMessage(stage: String, message: String): String = synchronized(lock) {
        val state = cachedState ?: StartupSafetyState()
        val report = formatCrashReport(
            source = "CAUGHT_ERROR",
            capturedAtMs = nowProvider(),
            previousBootAtMs = null,
            versionName = currentVersionName,
            versionCode = currentVersionCode,
            deviceSummary = deviceSummaryProvider(),
            lastStage = stage.take(80),
            consecutiveFailures = state.consecutiveFailures,
            safeModeEnabled = state.isSafeMode,
            systemExitSummary = null,
            detailTrace = message.take(2_000),
        )
        writeTextAtomicLocked(lastCrashFile, report, sync = false)
        cachedState = state.copy(lastCrashReport = report)
        report
    }

    fun enableSafeMode(keepRecoveryGateDismissed: Boolean = true): StartupSafetyState = synchronized(lock) {
        val stored = readPersistedStateLocked()
        writePersistedStateLocked(
            PersistedState(
                consecutiveFailures = stored.consecutiveFailures,
                safeMode = true,
                versionCode = currentVersionCode,
                versionName = currentVersionName,
            ),
        )
        val base = cachedState ?: StartupSafetyState(
            lastCrashReport = readTextLocked(lastCrashFile)?.takeIf { it.isNotBlank() },
        )
        val updated = base.copy(
            isSafeMode = true,
            requiresRecoveryGate = if (keepRecoveryGateDismissed) false else base.requiresRecoveryGate,
        )
        cachedState = updated
        updated
    }

    fun exitSafeMode(): StartupSafetyState = synchronized(lock) {
        deleteQuietly(bootMarkerFile)
        writePersistedStateLocked(
            PersistedState(
                consecutiveFailures = 0,
                safeMode = false,
                versionCode = currentVersionCode,
                versionName = currentVersionName,
            ),
        )
        val base = cachedState ?: StartupSafetyState(
            lastCrashReport = readTextLocked(lastCrashFile)?.takeIf { it.isNotBlank() },
        )
        val updated = base.copy(
            isSafeMode = false,
            consecutiveFailures = 0,
            requiresRecoveryGate = false,
            showCrashBannerOnMenu = false,
        )
        cachedState = updated
        updated
    }

    fun dismissCrashBanner(): StartupSafetyState = synchronized(lock) {
        val base = cachedState ?: return StartupSafetyState()
        val updated = base.copy(showCrashBannerOnMenu = false)
        cachedState = updated
        updated
    }

    fun clearCrashReport(): StartupSafetyState = synchronized(lock) {
        deleteQuietly(lastCrashFile)
        deleteQuietly(pendingCrashFile)
        val base = cachedState ?: StartupSafetyState()
        val updated = base.copy(lastCrashReport = null, showCrashBannerOnMenu = false)
        cachedState = updated
        updated
    }

    private data class PersistedState(
        val consecutiveFailures: Int = 0,
        val safeMode: Boolean = false,
        val versionCode: Int = 0,
        val versionName: String = "",
    )

    private fun readPersistedStateLocked(): PersistedState {
        val json = readJsonLocked(stateFile) ?: return PersistedState()
        return PersistedState(
            consecutiveFailures = json.optInt("consecutiveFailures", 0).coerceIn(0, MAX_CONSECUTIVE_FAILURES),
            safeMode = json.optBoolean("safeMode", false),
            versionCode = json.optInt("versionCode", 0).coerceAtLeast(0),
            versionName = json.optString("versionName", ""),
        )
    }

    private fun writePersistedStateLocked(state: PersistedState) {
        val json = JSONObject().apply {
            put("consecutiveFailures", state.consecutiveFailures)
            put("safeMode", state.safeMode)
            put("versionCode", state.versionCode)
            put("versionName", state.versionName)
        }
        writeTextAtomicLocked(stateFile, json.toString(), sync = true)
    }

    private fun readJsonLocked(file: File): JSONObject? {
        val raw = readTextLocked(file) ?: return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    private fun readTextLocked(file: File): String? {
        if (!file.isFile) return null
        return runCatching {
            val bytes = file.readBytes()
            if (bytes.size > MAX_REPORT_BYTES * 2) {
                String(bytes, 0, MAX_REPORT_BYTES * 2, Charsets.UTF_8)
            } else {
                String(bytes, Charsets.UTF_8)
            }
        }.getOrNull()
    }

    private fun writeTextDirectLocked(file: File, content: String, sync: Boolean) {
        runCatching {
            if (!storageDir.exists()) storageDir.mkdirs()
            val bytes = content.toByteArray(Charsets.UTF_8)
            FileOutputStream(file, false).use { out ->
                out.write(bytes)
                out.flush()
                if (sync) runCatching { out.fd.sync() }
            }
        }
    }

    private fun writeTextAtomicLocked(file: File, content: String, sync: Boolean) {
        runCatching {
            if (!storageDir.exists()) storageDir.mkdirs()
            val tmp = File(storageDir, "${file.name}.tmp")
            val bytes = content.toByteArray(Charsets.UTF_8)
            FileOutputStream(tmp, false).use { out ->
                out.write(bytes)
                out.flush()
                if (sync) runCatching { out.fd.sync() }
            }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun deleteQuietly(file: File) {
        if (file.exists()) {
            runCatching { file.delete() }
        }
    }

    companion object {
        const val DIR_NAME = "startup_guard"
        const val STATE_FILE_NAME = "safety_state.json"
        const val BOOT_MARKER_FILE_NAME = "boot_active.txt"
        const val PENDING_CRASH_FILE_NAME = "pending_crash.txt"
        const val LAST_CRASH_FILE_NAME = "last_crash.txt"
        const val RECOVERY_GATE_THRESHOLD = 2
        const val MAX_CONSECUTIVE_FAILURES = 99
        const val MAX_REPORT_CHARS = 6_000
        private const val MAX_REPORT_BYTES = 8_192

        private val handlerLock = Any()
        @Volatile
        private var activeGuardDir: File? = null
        @Volatile
        private var installedHandler: AmarGramCrashHandler? = null

        fun guardDirFor(context: Context): File = File(context.applicationContext.filesDir, DIR_NAME)

        /**
         * Installs a single process-wide [Thread.UncaughtExceptionHandler] that writes a trimmed
         * stack trace to `filesDir/startup_guard/pending_crash.txt` before delegating to the
         * previous system handler. Safe to call repeatedly across Activity recreations or tests.
         */
        fun installUncaughtExceptionHandler(context: Context) {
            installUncaughtExceptionHandler(guardDirFor(context))
        }

        fun installUncaughtExceptionHandler(storageDir: File) {
            synchronized(handlerLock) {
                activeGuardDir = storageDir
                val existing = Thread.getDefaultUncaughtExceptionHandler()
                if (existing is AmarGramCrashHandler) {
                    installedHandler = existing
                    return
                }
                val handler = AmarGramCrashHandler(delegate = existing)
                installedHandler = handler
                Thread.setDefaultUncaughtExceptionHandler(handler)
            }
        }

        fun recordPendingUncaughtException(
            storageDir: File,
            threadName: String,
            throwable: Throwable,
            versionCode: Int = BuildConfig.VERSION_CODE,
        ) {
            runCatching {
                if (!storageDir.exists()) storageDir.mkdirs()
                val header = "VersionCode: $versionCode\nThread: $threadName\n"
                val trace = stackTraceString(throwable)
                val payload = (header + trace).take(MAX_REPORT_CHARS)
                val file = File(storageDir, PENDING_CRASH_FILE_NAME)
                FileOutputStream(file, false).use { out ->
                    out.write(payload.toByteArray(Charsets.UTF_8))
                    out.flush()
                    runCatching { out.fd.sync() }
                }
            }
        }

        private fun parsePendingVersionCode(pendingCrash: String?): Int {
            if (pendingCrash.isNullOrBlank()) return 0
            val firstLine = pendingCrash.lineSequence().firstOrNull()?.trim().orEmpty()
            val prefix = "VersionCode:"
            if (!firstLine.startsWith(prefix)) return 0
            return firstLine.removePrefix(prefix).trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
        }

        private class AmarGramCrashHandler(
            private val delegate: Thread.UncaughtExceptionHandler?,
        ) : Thread.UncaughtExceptionHandler {
            override fun uncaughtException(thread: Thread, throwable: Throwable) {
                activeGuardDir?.let { dir ->
                    recordPendingUncaughtException(dir, thread.name, throwable)
                }
                delegate?.uncaughtException(thread, throwable)
            }
        }

        fun formatCrashReport(
            source: String,
            capturedAtMs: Long,
            previousBootAtMs: Long?,
            versionName: String,
            versionCode: Int,
            deviceSummary: String,
            lastStage: String,
            consecutiveFailures: Int,
            safeModeEnabled: Boolean,
            systemExitSummary: String?,
            detailTrace: String?,
        ): String {
            val sb = StringBuilder(1_024)
            sb.appendLine("=== Amar Gram Crash Report ===")
            sb.appendLine("Time (UTC): ${formatUtc(capturedAtMs)}")
            if (previousBootAtMs != null && previousBootAtMs > 0L) {
                sb.appendLine("Previous Boot (UTC): ${formatUtc(previousBootAtMs)}")
            }
            sb.appendLine("Version: $versionName (code $versionCode)")
            sb.appendLine("Device: $deviceSummary")
            sb.appendLine("Source: $source")
            sb.appendLine("Last Stage: $lastStage")
            sb.appendLine("Consecutive Failures: $consecutiveFailures")
            sb.appendLine("Safe Mode Active: $safeModeEnabled")
            if (!systemExitSummary.isNullOrBlank()) {
                sb.appendLine("--- System Exit Info ---")
                sb.appendLine(systemExitSummary.trim())
            }
            if (!detailTrace.isNullOrBlank()) {
                sb.appendLine("--- Details ---")
                sb.appendLine(detailTrace.trim())
            }
            val raw = sb.toString().trimEnd()
            return if (raw.length <= MAX_REPORT_CHARS) {
                raw
            } else {
                val suffix = "\n... (truncated)"
                raw.take((MAX_REPORT_CHARS - suffix.length).coerceAtLeast(128)) + suffix
            }
        }

        fun stackTraceString(throwable: Throwable): String {
            val sw = StringWriter()
            val pw = PrintWriter(sw)
            throwable.printStackTrace(pw)
            pw.flush()
            return sw.toString()
        }

        private fun formatUtc(epochMs: Long): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("UTC")
            return fmt.format(Date(epochMs))
        }

        private fun defaultDeviceSummary(): String {
            val mfg = Build.MANUFACTURER?.trim().orEmpty()
            val model = Build.MODEL?.trim().orEmpty()
            val abis = Build.SUPPORTED_ABIS?.joinToString(",").orEmpty()
            return "$mfg $model | Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) | ABI: $abis".trim()
        }

        private fun querySystemExitInfo(context: Context, previousPid: Int?): String? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            return runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return null
                val reasons = am.getHistoricalProcessExitReasons(context.packageName, 0, 5)
                if (reasons.isEmpty()) return null
                val matched = (if (previousPid != null) reasons.firstOrNull { it.pid == previousPid } else null)
                    ?: reasons.firstOrNull {
                        it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                            it.reason == ApplicationExitInfo.REASON_CRASH ||
                            it.reason == ApplicationExitInfo.REASON_ANR ||
                            it.reason == ApplicationExitInfo.REASON_LOW_MEMORY
                    }
                    ?: reasons.first()
                val label = exitReasonLabel(matched.reason)
                val desc = matched.description?.trim()?.take(400).orEmpty()
                buildString {
                    appendLine("Reason: $label (code=${matched.reason}, status=${matched.status})")
                    appendLine("PID: ${matched.pid} | Process: ${matched.processName}")
                    appendLine("Exit Time (UTC): ${formatUtc(matched.timestamp)}")
                    if (desc.isNotEmpty()) {
                        appendLine("Description: $desc")
                    }
                }.trim()
            }.getOrNull()
        }

        private fun exitReasonLabel(reason: Int): String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            when (reason) {
                ApplicationExitInfo.REASON_CRASH -> "CRASH"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
                ApplicationExitInfo.REASON_ANR -> "ANR"
                ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
                ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
                ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
                ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
                else -> "OTHER"
            }
        } else {
            "UNAVAILABLE"
        }
    }
}
