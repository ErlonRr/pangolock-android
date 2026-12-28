package com.localvault.pangolock.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class ResumeCheckpointCryptoTest {

    private fun randomKey(): ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }

    private fun samplePayload() = ResumeCheckpointPayload(
        folderId = "folder-abc-123",
        filterName = "VIDEO",
        isGlobalFilterScope = true,
        homeScrollIndex = 14,
        viewerKind = "VIDEO",
        itemId = "item-xyz-999",
        videoPositionMs = 123_456L,
        pdfPageIndex = 7,
        docScrollIndex = 42,
        docSheetIndex = 2
    )

    @Test
    fun sealAndUnseal_roundTripSucceedsWithinTtl() {
        val mvk = randomKey()
        val sealed = ResumeCheckpointCrypto.seal(
            payload = samplePayload(),
            masterKey = mvk,
            vaultId = "primary",
            expiresAtElapsedMs = 10_000L
        )
        val unsealed = ResumeCheckpointCrypto.unseal(
            sealed = sealed,
            masterKey = mvk,
            vaultId = "primary",
            nowElapsedMs = 9_999L
        )
        assertNotNull(unsealed)
        assertEquals(samplePayload(), unsealed)
    }

    @Test
    fun unseal_wrongVaultId_failsSilently() {
        val mvk = randomKey()
        val sealed = ResumeCheckpointCrypto.seal(
            payload = samplePayload(),
            masterKey = mvk,
            vaultId = "hidden-slot-b",
            expiresAtElapsedMs = 10_000L
        )
        val unsealed = ResumeCheckpointCrypto.unseal(
            sealed = sealed,
            masterKey = mvk,
            vaultId = "primary",
            nowElapsedMs = 1_000L
        )
        assertNull(unsealed)
    }

    @Test
    fun unseal_wrongMasterKey_failsSilently() {
        val mvkA = randomKey()
        val mvkB = randomKey()
        val sealed = ResumeCheckpointCrypto.seal(
            payload = samplePayload(),
            masterKey = mvkA,
            vaultId = "primary",
            expiresAtElapsedMs = 10_000L
        )
        assertNull(
            ResumeCheckpointCrypto.unseal(
                sealed = sealed,
                masterKey = mvkB,
                vaultId = "primary",
                nowElapsedMs = 1_000L
            )
        )
    }

    @Test
    fun unseal_expiredTtl_returnsNull() {
        val mvk = randomKey()
        val sealed = ResumeCheckpointCrypto.seal(
            payload = samplePayload(),
            masterKey = mvk,
            vaultId = "primary",
            expiresAtElapsedMs = 5_000L
        )
        assertNull(
            ResumeCheckpointCrypto.unseal(
                sealed = sealed,
                masterKey = mvk,
                vaultId = "primary",
                nowElapsedMs = 5_000L
            )
        )
    }

    @Test
    fun wipe_zeroesCiphertextAndIv() {
        val mvk = randomKey()
        val sealed = ResumeCheckpointCrypto.seal(
            payload = samplePayload(),
            masterKey = mvk,
            vaultId = "primary",
            expiresAtElapsedMs = 5_000L
        )
        ResumeCheckpointCrypto.wipe(sealed)
        assertTrue(sealed.ciphertext.all { it == 0.toByte() })
        assertTrue(sealed.iv.all { it == 0.toByte() })
    }
}
