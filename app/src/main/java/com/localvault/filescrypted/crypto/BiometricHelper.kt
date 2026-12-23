package com.localvault.filescrypted.crypto

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt

enum class BiometricMode {
    /** Class 3 (Strong) biometric bound directly to an auth-required AndroidKeyStore key via CryptoObject. */
    STRONG_CRYPTO,

    /** Class 2 (Weak) biometric gating an app-bound AndroidKeyStore key. */
    BIOMETRIC_WEAK_GATED,

    /** Device biometric or screen-lock credential gating an app-bound AndroidKeyStore key. */
    DEVICE_CREDENTIAL_GATED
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
                description = "Biometria forte hardware (AndroidKeyStore)"
            )
        }

        val weakStatus = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        if (weakStatus == BiometricManager.BIOMETRIC_SUCCESS) {
            return BiometricAvailability.Available(
                preferredMode = BiometricMode.BIOMETRIC_WEAK_GATED,
                description = "Biometria dispositivo (AndroidKeyStore)"
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val combined = BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            if (manager.canAuthenticate(combined) == BiometricManager.BIOMETRIC_SUCCESS) {
                return BiometricAvailability.Available(
                    preferredMode = BiometricMode.DEVICE_CREDENTIAL_GATED,
                    description = "Biometria / PIN dispositivo (AndroidKeyStore)"
                )
            }
        } else {
            val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            if (keyguard?.isDeviceSecure == true) {
                return BiometricAvailability.Available(
                    preferredMode = BiometricMode.DEVICE_CREDENTIAL_GATED,
                    description = "Blocco schermo dispositivo (AndroidKeyStore)"
                )
            }
        }

        if (strongStatus == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ||
            weakStatus == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
        ) {
            return BiometricAvailability.NotEnrolled
        }

        return BiometricAvailability.Unavailable(
            "Hardware biometrico non disponibile su questo dispositivo."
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
            BiometricMode.BIOMETRIC_WEAK_GATED -> {
                builder
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                    .setNegativeButtonText(negativeText)
            }
            BiometricMode.DEVICE_CREDENTIAL_GATED -> {
                // Never set negativeButtonText when DEVICE_CREDENTIAL is allowed (throws IllegalArgumentException).
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    builder.setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                } else {
                    @Suppress("DEPRECATION")
                    builder.setDeviceCredentialAllowed(true)
                }
            }
        }

        return builder.build()
    }
}
