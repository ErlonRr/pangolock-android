package com.localvault.encryptedfiles.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.SecureRandom

class VaultHeaderCryptoTest {

    private val random = SecureRandom()

    private fun randomKey(): ByteArray = ByteArray(VaultSession.KEY_SIZE_BYTES).also { random.nextBytes(it) }

    @Test
    fun defaultIterations_meetsOwaspRecommendation() {
        assertEquals(600_000, VaultHeaderCrypto.DEFAULT_PBKDF2_ITERATIONS)
    }

    @Test
    fun wrapAndUnwrap_roundTrip_acceptsLegacy210kIterations() {
        val mvk = randomKey()
        val wrapped = VaultHeaderCrypto.wrapMasterKeyWithPassword(
            mvk = mvk,
            password = "vecchiaPassword!".toCharArray(),
            iterations = VaultHeaderCrypto.MIN_ALLOWED_ITERATIONS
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
    fun kdfIterationBounds_rejectDowngradeAndDos() {
        val mvk = randomKey()
        assertThrows(IllegalArgumentException::class.java) {
            VaultHeaderCrypto.wrapMasterKeyWithPassword(mvk, "password123".toCharArray(), iterations = 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            VaultHeaderCrypto.wrapMasterKeyWithPassword(
                mvk,
                "password123".toCharArray(),
                iterations = Int.MAX_VALUE
            )
        }

        val valid = VaultHeaderCrypto.wrapMasterKeyWithPassword(
            mvk = mvk,
            password = "password123".toCharArray(),
            iterations = VaultHeaderCrypto.MIN_ALLOWED_ITERATIONS
        )
        val downgraded = valid.copy(iterations = 1)
        assertNull(VaultHeaderCrypto.unwrapMasterKeyWithPassword(downgraded, "password123".toCharArray()))

        val dos = valid.copy(iterations = Int.MAX_VALUE)
        assertNull(VaultHeaderCrypto.unwrapMasterKeyWithPassword(dos, "password123".toCharArray()))
    }

    @Test
    fun rewrapMasterKeyWithNewPassword_preservesMvk_rejectsOld_andRotatesSaltIv() {
        val mvk = randomKey()
        val initialWrapped = VaultHeaderCrypto.wrapMasterKeyWithPassword(
            mvk = mvk,
            password = "vecchiaPassword!".toCharArray(),
            iterations = VaultHeaderCrypto.MIN_ALLOWED_ITERATIONS
        )

        val rejected = VaultHeaderCrypto.rewrapMasterKeyWithNewPassword(
            currentWrapped = initialWrapped,
            currentPassword = "sbagliata".toCharArray(),
            newPassword = "nuovaPassword2026!".toCharArray(),
            newIterations = VaultHeaderCrypto.MIN_ALLOWED_ITERATIONS
        )
        assertNull(rejected)

        val rotated = VaultHeaderCrypto.rewrapMasterKeyWithNewPassword(
            currentWrapped = initialWrapped,
            currentPassword = "vecchiaPassword!".toCharArray(),
            newPassword = "nuovaPassword2026!".toCharArray(),
            newIterations = VaultHeaderCrypto.MIN_ALLOWED_ITERATIONS
        )
        assertNotNull(rotated)
        rotated!!

        assertFalse(initialWrapped.salt.contentEquals(rotated.salt))
        assertFalse(initialWrapped.iv.contentEquals(rotated.iv))
        assertFalse(initialWrapped.wrappedMvk.contentEquals(rotated.wrappedMvk))

        assertNull(
            VaultHeaderCrypto.unwrapMasterKeyWithPassword(rotated, "vecchiaPassword!".toCharArray())
        )

        val unlockedMvk = VaultHeaderCrypto.unwrapMasterKeyWithPassword(
            rotated,
            "nuovaPassword2026!".toCharArray()
        )
        assertNotNull(unlockedMvk)
        assertArrayEquals(mvk, unlockedMvk)
    }
}
