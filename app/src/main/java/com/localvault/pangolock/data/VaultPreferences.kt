package com.localvault.pangolock.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class DeleteAfterImportPolicy {
    KEEP,
    ASK,
    AUTO
}

data class FailedUnlockEvent(
    val timestampMs: Long,
    val method: String // "PASSWORD" or "BIOMETRIC" — NEVER stores password text.
)

data class VaultPrefs(
    val autoPromptBiometric: Boolean = true,
    val autoLockDelaySeconds: Int = 0,
    val failedUnlockAttempts: Int = 0,
    val unlockLockoutUntilMs: Long = 0L,
    val unlockLockoutUntilElapsedMs: Long = 0L,
    val unlockLockoutBootCount: Int = -1,
    val unreadFailedAttempts: Int = 0,
    val failedUnlockLog: List<FailedUnlockEvent> = emptyList(),
    val showThumbnails: Boolean = true,
    val isGridView: Boolean = false,
    val viewMode: Int = 0, // 0 = List, 1 = 2-col Grid, 2 = 3-col Compact Grid
    val fastScrollOnLeft: Boolean = false,
    val readingKeepScreenSeconds: Int = 0, // 0 = System default, 120 = 2 min, 180 = 3 min
    val panicShakeLock: Boolean = false,
    val deleteAfterImportPolicyName: String = DeleteAfterImportPolicy.ASK.name,
    val sortOrderName: String = VaultSortOrder.DATE_DESC.name
)

/**
 * Stores non-secret UI preferences, monotonic unlock rate-limiting counters, and the local
 * zero-camera failed unlock audit ring buffer (never stores passwords, filenames, or paths).
 */
class VaultPreferences(context: Context) {
    private val vaultDir = File(context.filesDir, "vault")
    private val prefsFile = File(vaultDir, "vault_prefs.json")

    fun load(): VaultPrefs {
        if (!prefsFile.exists()) return VaultPrefs()
        return runCatching {
            val json = JSONObject(prefsFile.readText(Charsets.UTF_8))
            val legacyGrid = json.optBoolean(KEY_IS_GRID_VIEW, false)
            val resolvedViewMode = if (json.has(KEY_VIEW_MODE)) {
                json.optInt(KEY_VIEW_MODE, 0).coerceIn(0, 2)
            } else {
                if (legacyGrid) 1 else 0
            }
            val rawPolicy = json.optString(KEY_DELETE_AFTER_IMPORT, DeleteAfterImportPolicy.ASK.name)
            val validPolicy = runCatching { DeleteAfterImportPolicy.valueOf(rawPolicy) }
                .getOrDefault(DeleteAfterImportPolicy.ASK)

            val logArray = json.optJSONArray(KEY_FAILED_LOG) ?: JSONArray()
            val logEntries = mutableListOf<FailedUnlockEvent>()
            for (i in 0 until logArray.length()) {
                val obj = logArray.optJSONObject(i) ?: continue
                val ts = obj.optLong("ts", 0L)
                val method = obj.optString("m", "PASSWORD")
                if (ts > 0L) {
                    logEntries += FailedUnlockEvent(ts, method)
                }
            }

            VaultPrefs(
                autoPromptBiometric = json.optBoolean(KEY_AUTO_PROMPT_BIO, true),
                autoLockDelaySeconds = json.optInt(KEY_AUTO_LOCK_SECONDS, 0),
                failedUnlockAttempts = json.optInt(KEY_FAILED_ATTEMPTS, 0),
                unlockLockoutUntilMs = json.optLong(KEY_LOCKOUT_UNTIL, 0L),
                unlockLockoutUntilElapsedMs = json.optLong(KEY_LOCKOUT_ELAPSED, 0L),
                unlockLockoutBootCount = json.optInt(KEY_LOCKOUT_BOOT_COUNT, -1),
                unreadFailedAttempts = json.optInt(KEY_UNREAD_FAILED, 0),
                failedUnlockLog = logEntries.takeLast(MAX_FAILED_LOG_ENTRIES),
                showThumbnails = json.optBoolean(KEY_SHOW_THUMBNAILS, true),
                isGridView = resolvedViewMode != 0,
                viewMode = resolvedViewMode,
                fastScrollOnLeft = json.optBoolean(KEY_FAST_SCROLL_LEFT, false),
                readingKeepScreenSeconds = json.optInt(KEY_READING_KEEP_SCREEN_SEC, 0)
                    .takeIf { it == 0 || it == 120 || it == 180 } ?: 0,
                panicShakeLock = json.optBoolean(KEY_PANIC_SHAKE_LOCK, false),
                deleteAfterImportPolicyName = validPolicy.name,
                sortOrderName = json.optString(KEY_SORT_ORDER, VaultSortOrder.DATE_DESC.name)
            )
        }.getOrDefault(VaultPrefs())
    }

    fun save(prefs: VaultPrefs) {
        vaultDir.mkdirs()
        val safeViewMode = prefs.viewMode.coerceIn(0, 2)
        val logArray = JSONArray()
        for (entry in prefs.failedUnlockLog.takeLast(MAX_FAILED_LOG_ENTRIES)) {
            logArray.put(
                JSONObject().apply {
                    put("ts", entry.timestampMs)
                    put("m", entry.method)
                }
            )
        }
        val json = JSONObject().apply {
            put(KEY_AUTO_PROMPT_BIO, prefs.autoPromptBiometric)
            put(KEY_AUTO_LOCK_SECONDS, prefs.autoLockDelaySeconds)
            put(KEY_FAILED_ATTEMPTS, prefs.failedUnlockAttempts)
            put(KEY_LOCKOUT_UNTIL, prefs.unlockLockoutUntilMs)
            put(KEY_LOCKOUT_ELAPSED, prefs.unlockLockoutUntilElapsedMs)
            put(KEY_LOCKOUT_BOOT_COUNT, prefs.unlockLockoutBootCount)
            put(KEY_UNREAD_FAILED, prefs.unreadFailedAttempts)
            put(KEY_FAILED_LOG, logArray)
            put(KEY_SHOW_THUMBNAILS, prefs.showThumbnails)
            put(KEY_IS_GRID_VIEW, safeViewMode != 0)
            put(KEY_VIEW_MODE, safeViewMode)
            put(KEY_FAST_SCROLL_LEFT, prefs.fastScrollOnLeft)
            put(KEY_READING_KEEP_SCREEN_SEC, prefs.readingKeepScreenSeconds)
            put(KEY_PANIC_SHAKE_LOCK, prefs.panicShakeLock)
            put(KEY_DELETE_AFTER_IMPORT, prefs.deleteAfterImportPolicyName)
            put(KEY_SORT_ORDER, prefs.sortOrderName)
        }
        val tmp = File(vaultDir, "${prefsFile.name}.tmp")
        tmp.writeText(json.toString(2), Charsets.UTF_8)
        if (!tmp.renameTo(prefsFile)) {
            if (prefsFile.exists()) prefsFile.delete()
            tmp.renameTo(prefsFile)
        }
    }

    companion object {
        const val MAX_FAILED_LOG_ENTRIES = 20

        private const val KEY_AUTO_PROMPT_BIO = "autoPromptBiometric"
        private const val KEY_AUTO_LOCK_SECONDS = "autoLockDelaySeconds"
        private const val KEY_FAILED_ATTEMPTS = "failedUnlockAttempts"
        private const val KEY_LOCKOUT_UNTIL = "unlockLockoutUntilMs"
        private const val KEY_LOCKOUT_ELAPSED = "unlockLockoutUntilElapsedMs"
        private const val KEY_LOCKOUT_BOOT_COUNT = "unlockLockoutBootCount"
        private const val KEY_UNREAD_FAILED = "unreadFailedAttempts"
        private const val KEY_FAILED_LOG = "failedUnlockLog"
        private const val KEY_SHOW_THUMBNAILS = "showThumbnails"
        private const val KEY_IS_GRID_VIEW = "isGridView"
        private const val KEY_VIEW_MODE = "viewMode"
        private const val KEY_FAST_SCROLL_LEFT = "fastScrollOnLeft"
        private const val KEY_READING_KEEP_SCREEN_SEC = "readingKeepScreenSeconds"
        private const val KEY_PANIC_SHAKE_LOCK = "panicShakeLock"
        private const val KEY_DELETE_AFTER_IMPORT = "deleteAfterImportPolicy"
        private const val KEY_SORT_ORDER = "sortOrderName"

        /**
         * Returns remaining brute-force lockout seconds, immune to wall-clock rollback within the same boot.
         */
        fun computeRemainingLockoutSec(
            prefs: VaultPrefs,
            nowElapsedMs: Long,
            currentBootCount: Int,
            nowWallMs: Long
        ): Long {
            val sameBoot = currentBootCount >= 0 &&
                prefs.unlockLockoutBootCount == currentBootCount &&
                prefs.unlockLockoutUntilElapsedMs > 0L
            val remainingMs = if (sameBoot) {
                prefs.unlockLockoutUntilElapsedMs - nowElapsedMs
            } else {
                prefs.unlockLockoutUntilMs - nowWallMs
            }
            return if (remainingMs > 0L) (remainingMs + 999L) / 1000L else 0L
        }
    }
}
