package com.localvault.encryptedfiles.crypto

import java.util.Arrays

/**
 * Holds the active 256-bit Master Vault Key (MVK) strictly in RAM for the current
 * unlocked session. Call [wipe] whenever the vault locks or the app goes to background.
 */
class VaultSession {
    private val lock = Any()
    private var masterKey: ByteArray? = null

    val isUnlocked: Boolean
        get() = synchronized(lock) { masterKey != null }

    fun unlock(key: ByteArray) {
        require(key.size == KEY_SIZE_BYTES) { "Master key must be $KEY_SIZE_BYTES bytes." }
        synchronized(lock) {
            masterKey?.let { Arrays.fill(it, 0.toByte()) }
            masterKey = key.copyOf()
        }
    }

    fun keyCopy(): ByteArray? = synchronized(lock) {
        masterKey?.copyOf()
    }

    fun wipe() {
        synchronized(lock) {
            masterKey?.let { Arrays.fill(it, 0.toByte()) }
            masterKey = null
        }
    }

    companion object {
        const val KEY_SIZE_BYTES = 32
    }
}
