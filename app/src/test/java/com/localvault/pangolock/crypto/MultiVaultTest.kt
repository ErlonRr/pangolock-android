package com.localvault.pangolock.crypto

import com.localvault.pangolock.data.BackupSyncPlanner
import com.localvault.pangolock.data.BlobEntry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import java.util.UUID

class MultiVaultTest {

    @Test
    fun isValidVaultId_acceptsPrimaryAndUuidsOnly() {
        assertTrue(VaultKeyManager.isValidVaultId(VaultKeyManager.PRIMARY_VAULT_ID))
        assertTrue(VaultKeyManager.isValidVaultId(UUID.randomUUID().toString()))
        assertFalse(VaultKeyManager.isValidVaultId("../primary"))
        assertFalse(VaultKeyManager.isValidVaultId("secondary"))
        assertFalse(VaultKeyManager.isValidVaultId("slots/1234"))
        assertFalse(VaultKeyManager.isValidVaultId(""))
    }

    @Test
    fun multipleSlots_haveDistinctKeysAndUnwrapOnlyWithMatchingPassword() {
        val rng = SecureRandom()
        val mvkPrimary = ByteArray(32).also(rng::nextBytes)
        val mvkHidden1 = ByteArray(32).also(rng::nextBytes)
        val mvkHidden2 = ByteArray(32).also(rng::nextBytes)

        val iters = VaultHeaderCrypto.MIN_ALLOWED_ITERATIONS
        val slots = listOf(
            "primary" to VaultHeaderCrypto.wrapMasterKeyWithPassword(mvkPrimary, "AlphaVault#1".toCharArray(), iters),
            "hidden1" to VaultHeaderCrypto.wrapMasterKeyWithPassword(mvkHidden1, "BravoVault#2".toCharArray(), iters),
            "hidden2" to VaultHeaderCrypto.wrapMasterKeyWithPassword(mvkHidden2, "CharlieVault#3".toCharArray(), iters)
        )

        val unlocked1 = slots.firstNotNullOfOrNull { (id, wrapped) ->
            VaultHeaderCrypto.unwrapMasterKeyWithPassword(wrapped, "BravoVault#2".toCharArray())?.let { id to it }
        }
        assertNotNull(unlocked1)
        assertEquals("hidden1", unlocked1!!.first)
        assertArrayEquals(mvkHidden1, unlocked1.second)

        val unlockedPrimary = slots.firstNotNullOfOrNull { (id, wrapped) ->
            VaultHeaderCrypto.unwrapMasterKeyWithPassword(wrapped, "AlphaVault#1".toCharArray())?.let { id to it }
        }
        assertNotNull(unlockedPrimary)
        assertEquals("primary", unlockedPrimary!!.first)
        assertArrayEquals(mvkPrimary, unlockedPrimary.second)

        val wrong = slots.firstNotNullOfOrNull { (_, wrapped) ->
            VaultHeaderCrypto.unwrapMasterKeyWithPassword(wrapped, "WrongPass#9".toCharArray())
        }
        assertNull(wrong)
    }

    @Test
    fun backupSyncPlanner_isolatesPerVaultBlobs() {
        val vaultABlob = BlobEntry("11111111-1111-1111-1111-111111111111.fcv", 1024L)
        val vaultBBlob = BlobEntry("22222222-2222-2222-2222-222222222222.fcv", 2048L)

        // When backing up only vault A's filtered blob set, vault B's blob is never copied.
        val plan = BackupSyncPlanner.plan(
            localBlobs = listOf(vaultABlob),
            existingBackupBlobs = emptyList()
        )
        assertEquals(listOf(vaultABlob), plan.blobsToCopy)
        assertFalse(plan.blobsToCopy.contains(vaultBBlob))
    }
}
