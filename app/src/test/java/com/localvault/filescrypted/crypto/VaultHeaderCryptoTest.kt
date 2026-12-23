package com.localvault.filescrypted.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.security.SecureRandom

class VaultHeaderCryptoTest {

    private val random = SecureRandom()

    private fun randomKey(): ByteArray = ByteArray(VaultSession.KEY_SIZE_BYTES).also { random.nextBytes(it) }

    @Test
    fun wrapAndUnwrap_roundTrip_returnsExactMasterKey() {
        val mvk = randomKey()
        val wrapped = VaultHeaderCrypto.wrapMasterKeyWithPassword(
            mvk = mvk,
            password = "vecchiaPassword!".toCharArray(),
            iterations = 10_000
        )

        val unwrapped = VaultHeaderCrypto.unwrapMasterKeyWithPassword(
            wrapped = wrapped,
            password = "vecchiaPassword!".toCharArray()
        )
        assertNotNull(unwrapped)
        assertArrayEquals(mvk, unwrapped)

        val wrong = VaultHeaderCrypto.unwrapMasterKeyWithPassword(
            wrapped = wrapped,
            password = "passwordSbagliata".toCharArray()
        )
        assertNull(wrong)
    }

    @Test
    fun rewrapMasterKeyWithNewPassword_preservesMvk_rejectsOld_andRotatesSaltIv() {
        val mvk = randomKey()
        val initialWrapped = VaultHeaderCrypto.wrapMasterKeyWithPassword(
            mvk = mvk,
            password = "vecchiaPassword!".toCharArray(),
            iterations = 10_000
        )

        // Wrong current password must fail without producing a wrapped key.
        val rejected = VaultHeaderCrypto.rewrapMasterKeyWithNewPassword(
            currentWrapped = initialWrapped,
            currentPassword = "sbagliata".toCharArray(),
            newPassword = "nuovaPassword2026!".toCharArray(),
            newIterations = 10_000
        )
        assertNull(rejected)

        val rotated = VaultHeaderCrypto.rewrapMasterKeyWithNewPassword(
            currentWrapped = initialWrapped,
            currentPassword = "vecchiaPassword!".toCharArray(),
            newPassword = "nuovaPassword2026!".toCharArray(),
            newIterations = 10_000
        )
        assertNotNull(rotated)
        rotated!!

        // Salt, IV, and ciphertext must all rotate.
        assertFalse(initialWrapped.salt.contentEquals(rotated.salt))
        assertFalse(initialWrapped.iv.contentEquals(rotated.iv))
        assertFalse(initialWrapped.wrappedMvk.contentEquals(rotated.wrappedMvk))

        // Old password must no longer unlock the rotated header.
        assertNull(
            VaultHeaderCrypto.unwrapMasterKeyWithPassword(rotated, "vecchiaPassword!".toCharArray())
        )

        // New password must unlock the exact same 32-byte MVK (so 50 GB blobs stay readable).
        val unlockedMvk = VaultHeaderCrypto.unwrapMasterKeyWithPassword(
            rotated,
            "nuovaPassword2026!".toCharArray()
        )
        assertNotNull(unlockedMvk)
        assertArrayEquals(mvk, unlockedMvk)
    }
}
