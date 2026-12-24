package com.localvault.encryptedfiles.crypto

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import com.localvault.encryptedfiles.R

enum class BiometricMode {
    /** Class 3 (Strong) biometric bound directly to an auth-required AndroidKeyStore key via CryptoObject. */
    STRONG_CRYPTO,

    /**
     * API 30+ hardware-enforced AndroidKeyStore key gated by BIOMETRIC_STRONG or DEVICE_CREDENTIAL.
     * Never uses setUserAuthenticationRequired(false).
     */
    DEVICE_CREDENTIAL_HARDWARE
}

sealed class BiometricAvailability {
    data class Available(
        val preferredMode: BiometricMode,
        val description: String
    ) : BiometricAvailability()

    data object NotEnrolled : BiometricAvailability()

    data class Unavailable(val reason: String) : BiometricAvailability()
}

object BiometricHelper {

    fun checkAvailability(context: Context): BiometricAvailability {
        val manager = BiometricManager.from(context)
        val strongStatus = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        if (strongStatus == BiometricManager.BIOMETRIC_SUCCESS) {
            return BiometricAvailability.Available(
                preferredMode = BiometricMode.STRONG_CRYPTO,
                description = context.getString(R.string.bio_desc_strong)
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val combined = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            if (manager.canAuthenticate(combined) == BiometricManager.BIOMETRIC_SUCCESS) {
                return BiometricAvailability.Available(
                    preferredMode = BiometricMode.DEVICE_CREDENTIAL_HARDWARE,
                    description = context.getString(R.string.bio_desc_devcred)
                )
            }
        }

        if (strongStatus == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
            return BiometricAvailability.NotEnrolled
        }

        return BiometricAvailability.Unavailable(
            context.getString(R.string.bio_unavailable_reason)
        )
    }

    fun buildPromptInfo(
        mode: BiometricMode,
        title: String,
        subtitle: String,
        negativeText: String
    ): BiometricPrompt.PromptInfo {
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)

        when (mode) {
            BiometricMode.STRONG_CRYPTO -> {
                builder
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    .setNegativeButtonText(negativeText)
            }
            BiometricMode.DEVICE_CREDENTIAL_HARDWARE -> {
                // Never set negativeButtonText when DEVICE_CREDENTIAL is allowed.
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            }
        }

        return builder.build()
    }
}
