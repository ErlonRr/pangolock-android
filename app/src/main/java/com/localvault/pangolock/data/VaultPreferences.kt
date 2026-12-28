package com.localvault.pangolock.data

import android.content.Context
import org.json.JSONObject
import java.io.File

data class VaultPrefs(
    val autoPromptBiometric: Boolean = true,
    val autoLockDelaySeconds: Int = 0,
    val failedUnlockAttempts: Int = 0,
    val unlockLockoutUntilMs: Long = 0L,
    val showThumbnails: Boolean = true,
    val isGridView: Boolean = false,
    val viewMode: Int = 0, // 0 = List, 1 = 2-col Grid, 2 = 3-col Compact Grid
    val fastScrollOnLeft: Boolean = false,
    val readingKeepScreenSeconds: Int = 0, // 0 = System default, 120 = 2 min, 180 = 3 min
    val panicShakeLock: Boolean = false,
    val sortOrderName: String = VaultSortOrder.DATE_DESC.name
)

/**
 * Stores non-secret UI preferences and unlock rate-limiting counters in filesDir/vault/vault_prefs.json.
 * Never stores folder paths, filenames, search queries, filters, or viewing history.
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
            VaultPrefs(
                autoPromptBiometric = json.optBoolean(KEY_AUTO_PROMPT_BIO, true),
                autoLockDelaySeconds = json.optInt(KEY_AUTO_LOCK_SECONDS, 0),
                failedUnlockAttempts = json.optInt(KEY_FAILED_ATTEMPTS, 0),
                unlockLockoutUntilMs = json.optLong(KEY_LOCKOUT_UNTIL, 0L),
                showThumbnails = json.optBoolean(KEY_SHOW_THUMBNAILS, true),
                isGridView = resolvedViewMode != 0,
                viewMode = resolvedViewMode,
                fastScrollOnLeft = json.optBoolean(KEY_FAST_SCROLL_LEFT, false),
                readingKeepScreenSeconds = json.optInt(KEY_READING_KEEP_SCREEN_SEC, 0)
                    .takeIf { it == 0 || it == 120 || it == 180 } ?: 0,
                panicShakeLock = json.optBoolean(KEY_PANIC_SHAKE_LOCK, false),
                sortOrderName = json.optString(KEY_SORT_ORDER, VaultSortOrder.DATE_DESC.name)
            )
        }.getOrDefault(VaultPrefs())
    }

    fun save(prefs: VaultPrefs) {
        vaultDir.mkdirs()
        val safeViewMode = prefs.viewMode.coerceIn(0, 2)
        val json = JSONObject().apply {
            put(KEY_AUTO_PROMPT_BIO, prefs.autoPromptBiometric)
            put(KEY_AUTO_LOCK_SECONDS, prefs.autoLockDelaySeconds)
            put(KEY_FAILED_ATTEMPTS, prefs.failedUnlockAttempts)
            put(KEY_LOCKOUT_UNTIL, prefs.unlockLockoutUntilMs)
            put(KEY_SHOW_THUMBNAILS, prefs.showThumbnails)
            put(KEY_IS_GRID_VIEW, safeViewMode != 0)
            put(KEY_VIEW_MODE, safeViewMode)
            put(KEY_FAST_SCROLL_LEFT, prefs.fastScrollOnLeft)
            put(KEY_READING_KEEP_SCREEN_SEC, prefs.readingKeepScreenSeconds)
            put(KEY_PANIC_SHAKE_LOCK, prefs.panicShakeLock)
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
        private const val KEY_AUTO_PROMPT_BIO = "autoPromptBiometric"
        private const val KEY_AUTO_LOCK_SECONDS = "autoLockDelaySeconds"
        private const val KEY_FAILED_ATTEMPTS = "failedUnlockAttempts"
        private const val KEY_LOCKOUT_UNTIL = "unlockLockoutUntilMs"
        private const val KEY_SHOW_THUMBNAILS = "showThumbnails"
        private const val KEY_IS_GRID_VIEW = "isGridView"
        private const val KEY_VIEW_MODE = "viewMode"
        private const val KEY_FAST_SCROLL_LEFT = "fastScrollOnLeft"
        private const val KEY_READING_KEEP_SCREEN_SEC = "readingKeepScreenSeconds"
        private const val KEY_PANIC_SHAKE_LOCK = "panicShakeLock"
        private const val KEY_SORT_ORDER = "sortOrderName"
    }
}
