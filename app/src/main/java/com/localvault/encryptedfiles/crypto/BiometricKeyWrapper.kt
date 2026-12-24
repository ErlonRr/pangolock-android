package com.localvault.encryptedfiles.crypto

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Wraps/unwraps the Master Vault Key using hardware-enforced, authentication-required
 * AES-256-GCM keys in AndroidKeyStore. Every key strictly requires OS user authentication.
 */
object BiometricKeyWrapper {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val STRONG_KEY_ALIAS = "encryptedfiles_bio_wrap_key"
    private const val DEVICE_CRED_KEY_ALIAS = "encryptedfiles_devcred_wrap_key"
    private const val LEGACY_GATED_KEY_ALIAS = "encryptedfiles_bio_gated_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    val BIO_AAD: ByteArray = "FCV1_MVK_BIO".toByteArray(Charsets.US_ASCII)

    /**
     * Deletes all prior keys and generates a fresh Class 3 (BIOMETRIC_STRONG) key.
     * Attempts StrongBox first (API 28+) and gracefully falls back to TEE if unavailable.
     */
    fun createFreshStrongEncryptCipher(): Cipher {
        deleteAllKeys()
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
     * Wraps [masterKey] using an API 30+ hardware-enforced key gated by
     * AUTH_BIOMETRIC_STRONG or AUTH_DEVICE_CREDENTIAL (15s auth window).
     */
    fun wrapWithDeviceCredentialKey(masterKey: ByteArray): Pair<ByteArray, ByteArray> {
        require(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "Richiede Android 11+ per chiavi Keystore autenticate con credenziali dispositivo."
        }
        deleteAllKeys()
        val secretKey = generateDeviceCredentialKey()
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, secretKey)
            updateAAD(BIO_AAD)
        }
        val wrapped = cipher.doFinal(masterKey)
        return wrapped to cipher.iv
    }

    fun unwrapWithDeviceCredentialKey(wrapped: ByteArray, iv: ByteArray): ByteArray {
        val secretKey = getExistingKey(DEVICE_CRED_KEY_ALIAS)
            ?: throw IllegalStateException("Chiave credenziali dispositivo non presente nel Keystore.")
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            updateAAD(BIO_AAD)
        }
        return cipher.doFinal(wrapped)
    }

    fun deleteAllKeys() {
        deleteKey(STRONG_KEY_ALIAS)
        deleteKey(DEVICE_CRED_KEY_ALIAS)
        deleteKey(LEGACY_GATED_KEY_ALIAS)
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                return buildAndGenerateStrongKey(useStrongBox = true)
            } catch (_: StrongBoxUnavailableException) {
                // Fall back to standard TEE-backed AndroidKeyStore.
            } catch (_: Exception) {
                // Some OEMs throw ProviderException instead of StrongBoxUnavailableException.
            }
        }
        return buildAndGenerateStrongKey(useStrongBox = false)
    }

    private fun buildAndGenerateStrongKey(useStrongBox: Boolean): SecretKey {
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

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setUnlockedDeviceRequired(true)
            if (useStrongBox) {
                builder.setIsStrongBoxBacked(true)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }

        keyGenerator.init(builder.build())
        return keyGenerator.generateKey()
    }

    private fun generateDeviceCredentialKey(): SecretKey {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val builder = KeyGenParameterSpec.Builder(
            DEVICE_CRED_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setUnlockedDeviceRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .setUserAuthenticationParameters(
                15,
                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
            )

        keyGenerator.init(builder.build())
        return keyGenerator.generateKey()
    }
}
