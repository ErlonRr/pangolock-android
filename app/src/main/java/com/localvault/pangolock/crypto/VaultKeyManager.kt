package com.localvault.pangolock.crypto

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.util.Arrays
import java.util.UUID
import javax.crypto.Cipher

data class UnlockedVault(
    val vaultId: String,
    val isPrimary: Boolean,
    val masterKey: ByteArray
)

/**
 * Manages vault headers inside private app storage:
 * - Primary vault: filesDir/vault/vault_header.json (supports optional hardware biometrics)
 * - Hidden secondary vaults: filesDir/vault/slots/<uuid>.hdr (password-only, NEVER biometric)
 *
 * The plaintext password and MVK are never persisted to disk.
 */
class VaultKeyManager(context: Context) {
    private val vaultDir = File(context.filesDir, "vault")
    private val headerFile = File(vaultDir, "vault_header.json")
    private val slotsDir = File(vaultDir, "slots")
    private val secureRandom = SecureRandom()

    fun hasVault(): Boolean = headerFile.exists()

    fun listVaultIds(): List<String> {
        val ids = mutableListOf<String>()
        if (headerFile.exists()) {
            ids += PRIMARY_VAULT_ID
        }
        val slotFiles = slotsDir.listFiles { f -> f.isFile && f.name.endsWith(".hdr") }
            ?.sortedBy { it.name }
            .orEmpty()
        for (file in slotFiles) {
            val slotId = file.name.removeSuffix(".hdr")
            if (SLOT_ID_REGEX.matches(slotId)) {
                ids += slotId
            }
        }
        return ids
    }

    fun vaultCount(): Int = listVaultIds().size

    fun canCreateAdditionalVault(): Boolean = vaultCount() < MAX_TOTAL_VAULTS

    private fun headerFileFor(vaultId: String): File {
        require(isValidVaultId(vaultId)) { "Invalid vault identifier." }
        if (vaultId == PRIMARY_VAULT_ID) return headerFile
        val canonicalSlotsDir = slotsDir.canonicalFile
        val target = File(canonicalSlotsDir, "$vaultId.hdr").canonicalFile
        require(target.parentFile == canonicalSlotsDir) { "Disallowed vault slot path." }
        return target
    }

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
            "Master Password must be at least $MIN_PASSWORD_LENGTH characters."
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
        writeHeaderAtomic(json, headerFile)
        return mvk
    }

    /**
     * Creates a new password-only hidden vault slot (never attaches biometrics).
     */
    fun createHiddenVault(password: CharArray): UnlockedVault {
        require(canCreateAdditionalVault()) { "Maximum vault limit reached." }
        require(password.size >= MIN_PASSWORD_LENGTH) {
            "Master Password must be at least $MIN_PASSWORD_LENGTH characters."
        }
        slotsDir.mkdirs()
        val vaultId = UUID.randomUUID().toString()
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
        writeHeaderAtomic(json, headerFileFor(vaultId))
        return UnlockedVault(vaultId = vaultId, isPrimary = false, masterKey = mvk)
    }

    fun unlockWithPassword(password: CharArray): ByteArray? {
        if (!headerFile.exists()) {
            password.fill('\u0000')
            return null
        }
        return try {
            val wrapped = readWrappedPasswordKey(readHeader(headerFile))
            VaultHeaderCrypto.unwrapMasterKeyWithPassword(wrapped, password)
        } catch (_: Exception) {
            password.fill('\u0000')
            null
        }
    }

    /**
     * Evaluates ALL vault headers in parallel on [Dispatchers.Default] so unlocking any vault
     * takes constant wall-clock time relative to vault count and prevents timing leaks.
     */
    suspend fun unlockAnyVaultWithPassword(password: CharArray): UnlockedVault? {
        val ids = listVaultIds()
        if (ids.isEmpty()) {
            Arrays.fill(password, '\u0000')
            return null
        }
        return try {
            val candidates = coroutineScope {
                ids.map { id ->
                    val pwdCopy = password.copyOf()
                    async(Dispatchers.Default) {
                        val mvk = try {
                            val file = headerFileFor(id)
                            if (!file.exists()) {
                                Arrays.fill(pwdCopy, '\u0000')
                                null
                            } else {
                                val wrapped = readWrappedPasswordKey(readHeader(file))
                                VaultHeaderCrypto.unwrapMasterKeyWithPassword(wrapped, pwdCopy)
                            }
                        } catch (_: Exception) {
                            Arrays.fill(pwdCopy, '\u0000')
                            null
                        }
                        if (mvk != null) {
                            UnlockedVault(
                                vaultId = id,
                                isPrimary = id == PRIMARY_VAULT_ID,
                                masterKey = mvk
                            )
                        } else {
                            null
                        }
                    }
                }.awaitAll()
            }
            val matches = candidates.filterNotNull()
            if (matches.isEmpty()) return null
            // Keep first match; defensively zero any unexpected extra key buffers.
            for (i in 1 until matches.size) {
                Arrays.fill(matches[i].masterKey, 0.toByte())
            }
            matches.first()
        } finally {
            Arrays.fill(password, '\u0000')
        }
    }

    /**
     * Checks whether [password] already unlocks any existing vault (optionally excluding [excludeVaultId]).
     * Evaluates all slots in parallel and zeroes every temporary key buffer in `finally`.
     */
    suspend fun isPasswordUsedByAnyVault(
        password: CharArray,
        excludeVaultId: String? = null
    ): Boolean {
        val ids = listVaultIds().filter { it != excludeVaultId }
        if (ids.isEmpty()) {
            Arrays.fill(password, '\u0000')
            return false
        }
        return try {
            val results = coroutineScope {
                ids.map { id ->
                    val pwdCopy = password.copyOf()
                    async(Dispatchers.Default) {
                        val mvk = try {
                            val file = headerFileFor(id)
                            if (!file.exists()) {
                                Arrays.fill(pwdCopy, '\u0000')
                                null
                            } else {
                                val wrapped = readWrappedPasswordKey(readHeader(file))
                                VaultHeaderCrypto.unwrapMasterKeyWithPassword(wrapped, pwdCopy)
                            }
                        } catch (_: Exception) {
                            Arrays.fill(pwdCopy, '\u0000')
                            null
                        }
                        if (mvk != null) {
                            Arrays.fill(mvk, 0.toByte())
                            true
                        } else {
                            false
                        }
                    }
                }.awaitAll()
            }
            results.any { it }
        } finally {
            Arrays.fill(password, '\u0000')
        }
    }

    fun verifyVaultPassword(vaultId: String, password: CharArray): Boolean {
        val file = runCatching { headerFileFor(vaultId) }.getOrNull() ?: run {
            Arrays.fill(password, '\u0000')
            return false
        }
        if (!file.exists()) {
            Arrays.fill(password, '\u0000')
            return false
        }
        return try {
            val wrapped = readWrappedPasswordKey(readHeader(file))
            val mvk = VaultHeaderCrypto.unwrapMasterKeyWithPassword(wrapped, password)
            if (mvk != null) {
                Arrays.fill(mvk, 0.toByte())
                true
            } else {
                false
            }
        } catch (_: Exception) {
            Arrays.fill(password, '\u0000')
            false
        }
    }

    /**
     * Re-wraps the existing Master Vault Key for [vaultId] with [newPassword] without re-encrypting
     * vault blobs. Revokes hardware biometric bindings only when changing the primary vault password.
     */
    fun changeMasterPassword(
        currentPassword: CharArray,
        newPassword: CharArray,
        vaultId: String = PRIMARY_VAULT_ID
    ): Boolean {
        val targetHeader = headerFileFor(vaultId)
        if (!targetHeader.exists()) {
            currentPassword.fill('\u0000')
            newPassword.fill('\u0000')
            return false
        }
        require(newPassword.size >= MIN_PASSWORD_LENGTH) {
            "New password must be at least $MIN_PASSWORD_LENGTH characters."
        }
        val json = readHeader(targetHeader)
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
        // Always strip biometric fields; only delete global keystore keys for primary vault.
        stripBiometricFields(json)
        writeHeaderAtomic(json, targetHeader)
        if (vaultId == PRIMARY_VAULT_ID) {
            BiometricKeyWrapper.deleteAllKeys()
        }
        return true
    }

    fun deleteSecondaryVaultHeader(vaultId: String) {
        require(vaultId != PRIMARY_VAULT_ID && isValidVaultId(vaultId)) {
            "Cannot delete primary vault header."
        }
        val target = headerFileFor(vaultId)
        runCatching { target.delete() }
        runCatching { File(target.parentFile, "${target.name}.tmp").delete() }
        runCatching { File(target.parentFile, "${target.name}.bak").delete() }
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

    fun exportPortableHeaderJson(vaultId: String = PRIMARY_VAULT_ID): String {
        val json = readHeader(headerFileFor(vaultId))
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

    fun installPortableHeaderJson(headerJsonText: String, vaultId: String = PRIMARY_VAULT_ID) {
        val json = JSONObject(headerJsonText)
        // Validate KDF parameters before persisting any backup header locally.
        readWrappedPasswordKey(json)
        stripBiometricFields(json)
        writeHeaderAtomic(json, headerFileFor(vaultId))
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

    private fun readHeader(targetFile: File = headerFile): JSONObject =
        JSONObject(targetFile.readText(Charsets.UTF_8))

    private fun writeHeaderAtomic(json: JSONObject, targetFile: File = headerFile) {
        val parent = targetFile.parentFile ?: vaultDir
        parent.mkdirs()
        val tmp = File(parent, "${targetFile.name}.tmp")
        tmp.writeText(json.toString(2), Charsets.UTF_8)
        if (!tmp.renameTo(targetFile)) {
            if (!targetFile.exists()) {
                throw IllegalStateException("Unable to create ${targetFile.name}")
            }
            val backup = File(parent, "${targetFile.name}.bak")
            if (backup.exists()) backup.delete()
            if (!targetFile.renameTo(backup)) {
                throw IllegalStateException("Unable to update ${targetFile.name}")
            }
            if (!tmp.renameTo(targetFile)) {
                backup.renameTo(targetFile)
                throw IllegalStateException("Unable to finalize ${targetFile.name}")
            }
            backup.delete()
        }
    }

    private fun encodeBase64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decodeBase64(encoded: String): ByteArray = Base64.decode(encoded, Base64.NO_WRAP)

    companion object {
        const val PRIMARY_VAULT_ID = "primary"
        const val MAX_TOTAL_VAULTS = 10
        const val MIN_PASSWORD_LENGTH = 8
        private const val CURRENT_BIO_VERSION = 2

        private val SLOT_ID_REGEX =
            Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

        fun isValidVaultId(vaultId: String): Boolean =
            vaultId == PRIMARY_VAULT_ID || SLOT_ID_REGEX.matches(vaultId)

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
