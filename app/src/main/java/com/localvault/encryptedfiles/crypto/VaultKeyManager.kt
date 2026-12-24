package com.localvault.encryptedfiles.crypto

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher

/**
 * Manages vault_header.json inside private app storage (filesDir/vault/).
 * Stores the 256-bit Master Vault Key (MVK) wrapped with:
 * 1) A KEK derived from the user's Master Password via PBKDF2-HMAC-SHA256 (600,000 iterations) + AES-256-GCM.
 * 2) Optionally, an authentication-required AndroidKeyStore AES-256-GCM key gated by BiometricPrompt.
 *
 * The plaintext password and MVK are never persisted to disk.
 */
class VaultKeyManager(context: Context) {
    private val vaultDir = File(context.filesDir, "vault")
    private val headerFile = File(vaultDir, "vault_header.json")
    private val secureRandom = SecureRandom()

    fun hasVault(): Boolean = headerFile.exists()

    fun isBiometricEnabled(): Boolean {
        if (!headerFile.exists()) return false
        val json = readHeader()
        if (!json.has(KEY_BIO_WRAPPED_MVK) || !json.has(KEY_BIO_IV)) return false
        // Legacy unauthenticated modes (BIOMETRIC_WEAK_GATED / DEVICE_CREDENTIAL_GATED) are no longer accepted.
        val rawMode = json.optString(KEY_BIO_MODE, BiometricMode.STRONG_CRYPTO.name)
        return rawMode == BiometricMode.STRONG_CRYPTO.name ||
            rawMode == BiometricMode.DEVICE_CREDENTIAL_HARDWARE.name
    }

    fun getBiometricMode(): BiometricMode? {
        if (!isBiometricEnabled()) return null
        val raw = readHeader().optString(KEY_BIO_MODE, BiometricMode.STRONG_CRYPTO.name)
        return runCatching { BiometricMode.valueOf(raw) }.getOrNull()
    }

    fun getBiometricIv(): ByteArray? {
        if (!headerFile.exists()) return null
        val encoded = readHeader().optString(KEY_BIO_IV, "")
        return if (encoded.isEmpty()) null else decodeBase64(encoded)
    }

    fun createVault(password: CharArray): ByteArray {
        require(password.size >= MIN_PASSWORD_LENGTH) {
            "La Master Password deve avere almeno $MIN_PASSWORD_LENGTH caratteri."
        }
        vaultDir.mkdirs()

        val mvk = ByteArray(VaultSession.KEY_SIZE_BYTES).also { secureRandom.nextBytes(it) }
        val wrapped = VaultHeaderCrypto.wrapMasterKeyWithPassword(mvk, password)

        val json = JSONObject().apply {
            put(KEY_VERSION, 1)
            put(KEY_KDF_ITERATIONS, wrapped.iterations)
            put(KEY_SALT, encodeBase64(wrapped.salt))
            put(KEY_PWD_IV, encodeBase64(wrapped.iv))
            put(KEY_PWD_WRAPPED_MVK, encodeBase64(wrapped.wrappedMvk))
            put(KEY_CREATED_AT, System.currentTimeMillis())
        }
        writeHeaderAtomic(json)
        return mvk
    }

    fun unlockWithPassword(password: CharArray): ByteArray? {
        if (!headerFile.exists()) {
            password.fill('\u0000')
            return null
        }
        return try {
            val wrapped = readWrappedPasswordKey(readHeader())
            VaultHeaderCrypto.unwrapMasterKeyWithPassword(wrapped, password)
        } catch (_: Exception) {
            password.fill('\u0000')
            null
        }
    }

    /**
     * Re-wraps the existing Master Vault Key with [newPassword] without re-encrypting
     * vault blobs. Revokes existing biometric bindings so the user re-enrolls explicitly.
     */
    fun changeMasterPassword(currentPassword: CharArray, newPassword: CharArray): Boolean {
        if (!headerFile.exists()) {
            currentPassword.fill('\u0000')
            newPassword.fill('\u0000')
            return false
        }
        require(newPassword.size >= MIN_PASSWORD_LENGTH) {
            "La nuova password deve avere almeno $MIN_PASSWORD_LENGTH caratteri."
        }
        val json = readHeader()
        val currentWrapped = readWrappedPasswordKey(json)
        val newWrapped = VaultHeaderCrypto.rewrapMasterKeyWithNewPassword(
            currentWrapped = currentWrapped,
            currentPassword = currentPassword,
            newPassword = newPassword
        ) ?: return false

        json.put(KEY_KDF_ITERATIONS, newWrapped.iterations)
        json.put(KEY_SALT, encodeBase64(newWrapped.salt))
        json.put(KEY_PWD_IV, encodeBase64(newWrapped.iv))
        json.put(KEY_PWD_WRAPPED_MVK, encodeBase64(newWrapped.wrappedMvk))
        // Revoke old biometric bindings on password change.
        stripBiometricFields(json)
        writeHeaderAtomic(json)
        BiometricKeyWrapper.deleteAllKeys()
        return true
    }

    fun enableBiometricStrong(masterKey: ByteArray, encryptCipher: Cipher) {
        require(masterKey.size == VaultSession.KEY_SIZE_BYTES) { "Chiave master non valida." }
        encryptCipher.updateAAD(BiometricKeyWrapper.BIO_AAD)
        val wrapped = encryptCipher.doFinal(masterKey)
        val iv = encryptCipher.iv
        val json = readHeader().apply {
            put(KEY_BIO_VERSION, CURRENT_BIO_VERSION)
            put(KEY_BIO_MODE, BiometricMode.STRONG_CRYPTO.name)
            put(KEY_BIO_WRAPPED_MVK, encodeBase64(wrapped))
            put(KEY_BIO_IV, encodeBase64(iv))
        }
        writeHeaderAtomic(json)
    }

    fun enableDeviceCredentialHardware(masterKey: ByteArray) {
        require(masterKey.size == VaultSession.KEY_SIZE_BYTES) { "Chiave master non valida." }
        val (wrapped, iv) = BiometricKeyWrapper.wrapWithDeviceCredentialKey(masterKey)
        val json = readHeader().apply {
            put(KEY_BIO_VERSION, CURRENT_BIO_VERSION)
            put(KEY_BIO_MODE, BiometricMode.DEVICE_CREDENTIAL_HARDWARE.name)
            put(KEY_BIO_WRAPPED_MVK, encodeBase64(wrapped))
            put(KEY_BIO_IV, encodeBase64(iv))
        }
        writeHeaderAtomic(json)
    }

    fun unlockWithBiometricCipher(decryptCipher: Cipher): ByteArray? {
        if (!headerFile.exists()) return null
        val json = readHeader()
        val wrappedEncoded = json.optString(KEY_BIO_WRAPPED_MVK, "")
        if (wrappedEncoded.isEmpty()) return null
        return try {
            if (json.optInt(KEY_BIO_VERSION, 1) >= CURRENT_BIO_VERSION) {
                decryptCipher.updateAAD(BiometricKeyWrapper.BIO_AAD)
            }
            decryptCipher.doFinal(decodeBase64(wrappedEncoded))
        } catch (_: Exception) {
            null
        }
    }

    fun unlockWithDeviceCredentialHardware(): ByteArray? {
        if (!headerFile.exists()) return null
        val json = readHeader()
        val wrappedEncoded = json.optString(KEY_BIO_WRAPPED_MVK, "")
        val ivEncoded = json.optString(KEY_BIO_IV, "")
        if (wrappedEncoded.isEmpty() || ivEncoded.isEmpty()) return null
        return try {
            BiometricKeyWrapper.unwrapWithDeviceCredentialKey(
                wrapped = decodeBase64(wrappedEncoded),
                iv = decodeBase64(ivEncoded)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun disableBiometric() {
        if (headerFile.exists()) {
            val json = readHeader()
            stripBiometricFields(json)
            writeHeaderAtomic(json)
        }
        BiometricKeyWrapper.deleteAllKeys()
    }

    fun exportPortableHeaderJson(): String {
        val json = readHeader()
        stripBiometricFields(json)
        return json.toString(2)
    }

    fun verifyPasswordAgainstHeaderJson(headerJsonText: String, password: CharArray): ByteArray? {
        return try {
            val wrapped = readWrappedPasswordKey(JSONObject(headerJsonText))
            VaultHeaderCrypto.unwrapMasterKeyWithPassword(wrapped, password)
        } catch (_: Exception) {
            password.fill('\u0000')
            null
        }
    }

    fun installPortableHeaderJson(headerJsonText: String) {
        val json = JSONObject(headerJsonText)
        // Validate KDF parameters before persisting any backup header locally.
        readWrappedPasswordKey(json)
        stripBiometricFields(json)
        writeHeaderAtomic(json)
    }

    private fun stripBiometricFields(json: JSONObject) {
        json.remove(KEY_BIO_VERSION)
        json.remove(KEY_BIO_MODE)
        json.remove(KEY_BIO_WRAPPED_MVK)
        json.remove(KEY_BIO_IV)
    }

    private fun readWrappedPasswordKey(json: JSONObject): WrappedPasswordKey {
        val iterations = json.getInt(KEY_KDF_ITERATIONS)
        require(iterations in VaultHeaderCrypto.MIN_ALLOWED_ITERATIONS..VaultHeaderCrypto.MAX_ALLOWED_ITERATIONS) {
            "Parametro kdfIterations fuori intervallo di sicurezza: $iterations"
        }
        return WrappedPasswordKey(
            iterations = iterations,
            salt = decodeBase64(json.getString(KEY_SALT)),
            iv = decodeBase64(json.getString(KEY_PWD_IV)),
            wrappedMvk = decodeBase64(json.getString(KEY_PWD_WRAPPED_MVK))
        )
    }

    private fun readHeader(): JSONObject = JSONObject(headerFile.readText(Charsets.UTF_8))

    private fun writeHeaderAtomic(json: JSONObject) {
        vaultDir.mkdirs()
        val tmp = File(vaultDir, "${headerFile.name}.tmp")
        tmp.writeText(json.toString(2), Charsets.UTF_8)
        if (!tmp.renameTo(headerFile)) {
            if (!headerFile.exists()) {
                throw IllegalStateException("Impossibile creare vault_header.json")
            }
            val backup = File(vaultDir, "${headerFile.name}.bak")
            if (backup.exists()) backup.delete()
            if (!headerFile.renameTo(backup)) {
                throw IllegalStateException("Impossibile aggiornare vault_header.json")
            }
            if (!tmp.renameTo(headerFile)) {
                backup.renameTo(headerFile)
                throw IllegalStateException("Impossibile finalizzare vault_header.json")
            }
            backup.delete()
        }
    }

    private fun encodeBase64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decodeBase64(encoded: String): ByteArray = Base64.decode(encoded, Base64.NO_WRAP)

    companion object {
        const val MIN_PASSWORD_LENGTH = 8
        private const val CURRENT_BIO_VERSION = 2

        private const val KEY_VERSION = "version"
        private const val KEY_KDF_ITERATIONS = "kdfIterations"
        private const val KEY_SALT = "salt"
        private const val KEY_PWD_IV = "pwdIv"
        private const val KEY_PWD_WRAPPED_MVK = "pwdWrappedMvk"
        private const val KEY_BIO_VERSION = "bioVersion"
        private const val KEY_BIO_MODE = "bioMode"
        private const val KEY_BIO_WRAPPED_MVK = "bioWrappedMvk"
        private const val KEY_BIO_IV = "bioIv"
        private const val KEY_CREATED_AT = "createdAt"
    }
}
