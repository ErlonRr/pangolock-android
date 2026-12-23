package com.localvault.filescrypted.data

import android.content.Context
import org.json.JSONObject
import java.io.File

data class VaultPrefs(
    val autoPromptBiometric: Boolean = true,
    val autoLockDelaySeconds: Int = 0
)

/**
 * Stores strictly non-secret UI preferences in filesDir/vault/vault_prefs.json.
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
                autoLockDelaySeconds = json.optInt(KEY_AUTO_LOCK_SECONDS, 0)
            )
        }.getOrDefault(VaultPrefs())
    }

    fun save(prefs: VaultPrefs) {
        vaultDir.mkdirs()
        val json = JSONObject().apply {
            put(KEY_AUTO_PROMPT_BIO, prefs.autoPromptBiometric)
            put(KEY_AUTO_LOCK_SECONDS, prefs.autoLockDelaySeconds)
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
    }
}
