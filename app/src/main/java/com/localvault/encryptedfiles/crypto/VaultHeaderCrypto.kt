package com.localvault.encryptedfiles.crypto

import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class WrappedPasswordKey(
    val iterations: Int,
    val salt: ByteArray,
    val iv: ByteArray,
    val wrappedMvk: ByteArray
)

/**
 * Pure JVM password-based key wrapping helpers (PBKDF2-HMAC-SHA256 + AES-256-GCM).
 * Matches the existing vault_header.json format (AAD "FCV1_MVK_PWD") so password
 * changes re-wrap only the 32-byte Master Vault Key without re-encrypting vault files.
 */
object VaultHeaderCrypto {
    const val DEFAULT_PBKDF2_ITERATIONS = 600_000
    const val MIN_ALLOWED_ITERATIONS = 210_000
    const val MAX_ALLOWED_ITERATIONS = 2_000_000
    private const val SALT_SIZE_BYTES = 32
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private val PWD_AAD = "FCV1_MVK_PWD".toByteArray(Charsets.US_ASCII)
    private val secureRandom = SecureRandom()

    fun wrapMasterKeyWithPassword(
        mvk: ByteArray,
        password: CharArray,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS
    ): WrappedPasswordKey {
        require(mvk.size == VaultSession.KEY_SIZE_BYTES) {
            "Master key must be ${VaultSession.KEY_SIZE_BYTES} bytes."
        }
        require(iterations in MIN_ALLOWED_ITERATIONS..MAX_ALLOWED_ITERATIONS) {
            "Numero di iterazioni KDF non valido: $iterations"
        }
        val salt = ByteArray(SALT_SIZE_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val kek = deriveKek(password, salt, iterations)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(PWD_AAD)
            val wrapped = cipher.doFinal(mvk)
            WrappedPasswordKey(iterations = iterations, salt = salt, iv = iv, wrappedMvk = wrapped)
        } finally {
            Arrays.fill(kek, 0.toByte())
            Arrays.fill(password, '\u0000')
        }
    }

    fun unwrapMasterKeyWithPassword(
        wrapped: WrappedPasswordKey,
        password: CharArray
    ): ByteArray? {
        if (wrapped.iterations !in MIN_ALLOWED_ITERATIONS..MAX_ALLOWED_ITERATIONS) {
            Arrays.fill(password, '\u0000')
            return null
        }
        val kek = deriveKek(password, wrapped.salt, wrapped.iterations)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(GCM_TAG_BITS, wrapped.iv))
            cipher.updateAAD(PWD_AAD)
            cipher.doFinal(wrapped.wrappedMvk)
        } catch (_: Exception) {
            null
        } finally {
            Arrays.fill(kek, 0.toByte())
            Arrays.fill(password, '\u0000')
        }
    }

    /**
     * Unwraps the existing MVK with [currentPassword] and re-wraps the EXACT same MVK
     * under a fresh salt, IV, and [newPassword]. Returns null if [currentPassword] is wrong.
     */
    fun rewrapMasterKeyWithNewPassword(
        currentWrapped: WrappedPasswordKey,
        currentPassword: CharArray,
        newPassword: CharArray,
        newIterations: Int = DEFAULT_PBKDF2_ITERATIONS
    ): WrappedPasswordKey? {
        val mvk = unwrapMasterKeyWithPassword(currentWrapped, currentPassword)
        if (mvk == null) {
            Arrays.fill(newPassword, '\u0000')
            return null
        }
        return try {
            wrapMasterKeyWithPassword(mvk, newPassword, newIterations)
        } finally {
            Arrays.fill(mvk, 0.toByte())
        }
    }

    private fun deriveKek(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, VaultSession.KEY_SIZE_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
