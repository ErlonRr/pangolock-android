package com.localvault.encryptedfiles.data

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
    val sortOrderName: String = VaultSortOrder.DATE_DESC.name
)

/**
 * Stores non-secret UI preferences and unlock rate-limiting counters in filesDir/vault/vault_prefs.json.
 */
class VaultPreferences(context: Context) {
    private val vaultDir = File(context.filesDir, "vault")
    private val prefsFile = File(vaultDir, "vault_prefs.json")

    fun load(): VaultPrefs {
        if (!prefsFile.exists()) return VaultPrefs()
        return runCatching {
            val json = JSONObject(prefsFile.readText(Charsets.UTF_8))
            VaultPrefs(
                autoPromptBiometric = json.optBoolean(KEY_AUTO_PROMPT_BIO, true),
                autoLockDelaySeconds = json.optInt(KEY_AUTO_LOCK_SECONDS, 0),
                failedUnlockAttempts = json.optInt(KEY_FAILED_ATTEMPTS, 0),
                unlockLockoutUntilMs = json.optLong(KEY_LOCKOUT_UNTIL, 0L),
                showThumbnails = json.optBoolean(KEY_SHOW_THUMBNAILS, true),
                isGridView = json.optBoolean(KEY_IS_GRID_VIEW, false),
                sortOrderName = json.optString(KEY_SORT_ORDER, VaultSortOrder.DATE_DESC.name)
            )
        }.getOrDefault(VaultPrefs())
    }

    fun save(prefs: VaultPrefs) {
        vaultDir.mkdirs()
        val json = JSONObject().apply {
            put(KEY_AUTO_PROMPT_BIO, prefs.autoPromptBiometric)
            put(KEY_AUTO_LOCK_SECONDS, prefs.autoLockDelaySeconds)
            put(KEY_FAILED_ATTEMPTS, prefs.failedUnlockAttempts)
            put(KEY_LOCKOUT_UNTIL, prefs.unlockLockoutUntilMs)
            put(KEY_SHOW_THUMBNAILS, prefs.showThumbnails)
            put(KEY_IS_GRID_VIEW, prefs.isGridView)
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
        private const val KEY_SORT_ORDER = "sortOrderName"
    }
}
