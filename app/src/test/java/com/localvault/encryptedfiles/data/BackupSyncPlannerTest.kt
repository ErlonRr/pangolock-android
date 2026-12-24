package com.localvault.encryptedfiles.data

import org.junit.Assert.assertEquals
import org.junit.Test

class BackupSyncPlannerTest {

    @Test
    fun plan_freshBackup_copiesAllBlobs() {
        val local = listOf(
            BlobEntry("a.fcv", 1000L),
            BlobEntry("b.fcv", 2500L)
        )
        val sync = BackupSyncPlanner.plan(localBlobs = local, existingBackupBlobs = emptyList())

        assertEquals(2, sync.blobsToCopy.size)
        assertEquals(0, sync.skippedBlobs.size)
        assertEquals(0, sync.orphanBackupBlobNames.size)
        assertEquals(3500L, sync.bytesToCopy)
        assertEquals(3500L, sync.totalBytes)
    }

    @Test
    fun plan_incrementalBackup_skipsMatching_recopiesMismatch_flagsOrphans() {
        val local = listOf(
            BlobEntry("same.fcv", 500L),
            BlobEntry("new.fcv", 1200L),
            BlobEntry("changed.fcv", 800L)
        )
        val backup = listOf(
            BlobEntry("same.fcv", 500L),
            BlobEntry("changed.fcv", 400L),
            BlobEntry("deleted.fcv", 900L),
            BlobEntry(".nomedia", 0L)
        )

        val sync = BackupSyncPlanner.plan(localBlobs = local, existingBackupBlobs = backup)

        assertEquals(listOf("same.fcv"), sync.skippedBlobs.map { it.name })
        assertEquals(setOf("new.fcv", "changed.fcv"), sync.blobsToCopy.map { it.name }.toSet())
        // .nomedia must never be treated as an orphan blob.
        assertEquals(listOf("deleted.fcv"), sync.orphanBackupBlobNames)
        assertEquals(2000L, sync.bytesToCopy)
        assertEquals(2500L, sync.totalBytes)
    }
}
