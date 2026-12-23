package com.localvault.filescrypted.crypto

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Wraps/unwraps the Master Vault Key using AES-256-GCM keys stored in AndroidKeyStore.
 *
 * - [STRONG_KEY_ALIAS]: user-authentication-required key for Class 3 biometrics + CryptoObject.
 * - [GATED_KEY_ALIAS]: non-exportable app-bound key for Class 2 / device credential fallback
 *   (only invoked after BiometricPrompt.onAuthenticationSucceeded).
 */
object BiometricKeyWrapper {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val STRONG_KEY_ALIAS = "filescrypted_bio_wrap_key"
    private const val GATED_KEY_ALIAS = "filescrypted_bio_gated_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    /**
     * Always replaces any stale strong biometric key to avoid KeyPermanentlyInvalidatedException
     * blocking re-enrollment after biometric changes.
     */
    fun createFreshStrongEncryptCipher(): Cipher {
        deleteKey(STRONG_KEY_ALIAS)
        val secretKey = generateStrongKey()
        return Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, secretKey)
        }
    }

    fun createStrongDecryptCipher(iv: ByteArray): Cipher {
        val secretKey = getExistingKey(STRONG_KEY_ALIAS)
            ?: throw IllegalStateException("Chiave biometrica non presente nel Keystore.")
        return Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        }
    }

    /**
     * Wraps [masterKey] using [GATED_KEY_ALIAS], returning (ciphertext, iv).
     */
    fun wrapWithGatedKey(masterKey: ByteArray): Pair<ByteArray, ByteArray> {
        deleteKey(GATED_KEY_ALIAS)
        val secretKey = generateGatedKey()
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, secretKey)
        }
        val wrapped = cipher.doFinal(masterKey)
        return wrapped to cipher.iv
    }

    fun unwrapWithGatedKey(wrapped: ByteArray, iv: ByteArray): ByteArray {
        val secretKey = getExistingKey(GATED_KEY_ALIAS)
            ?: throw IllegalStateException("Chiave biometrica di dispositivo non presente nel Keystore.")
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        }
        return cipher.doFinal(wrapped)
    }

    fun deleteAllKeys() {
        deleteKey(STRONG_KEY_ALIAS)
        deleteKey(GATED_KEY_ALIAS)
    }

    private fun deleteKey(alias: String) {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (keyStore.containsAlias(alias)) {
            keyStore.deleteEntry(alias)
        }
    }

    private fun getExistingKey(alias: String): SecretKey? {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        return keyStore.getKey(alias, null) as? SecretKey
    }

    private fun generateStrongKey(): SecretKey {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val builder = KeyGenParameterSpec.Builder(
            STRONG_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }

        keyGenerator.init(builder.build())
        return keyGenerator.generateKey()
    }

    private fun generateGatedKey(): SecretKey {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val builder = KeyGenParameterSpec.Builder(
            GATED_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(false)

        keyGenerator.init(builder.build())
        return keyGenerator.generateKey()
    }
}
