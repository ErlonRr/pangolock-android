package com.localvault.encryptedfiles.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class BlobPathValidationTest {

    @Test
    fun isValidBlobFileName_acceptsUuidFcv_rejectsTraversalAndSpecialNames() {
        val valid = "${UUID.randomUUID()}.fcv"
        assertTrue(VaultRepository.isValidBlobFileName(valid))

        val invalid = listOf(
            "../vault_header.json",
            "../../index.enc",
            "../${UUID.randomUUID()}.fcv",
            "sub/${UUID.randomUUID()}.fcv",
            "sub\\${UUID.randomUUID()}.fcv",
            "index.enc",
            "vault_header.json",
            ".nomedia",
            "arbitrary.fcv",
            ""
        )
        for (name in invalid) {
            assertFalse("Expected rejection for: $name", VaultRepository.isValidBlobFileName(name))
        }
    }
}
