package com.localvault.encryptedfiles.data

data class BlobEntry(
    val name: String,
    val sizeBytes: Long
)

data class BackupSyncPlan(
    val blobsToCopy: List<BlobEntry>,
    val skippedBlobs: List<BlobEntry>,
    val orphanBackupBlobNames: List<String>,
    val bytesToCopy: Long,
    val totalBytes: Long
)

/**
 * Pure JVM planner that computes an incremental diff between local encrypted blobs
 * and an existing encrypted backup folder. Matching name+size blobs are skipped so
 * multi-GB (50 GB+) backups stay fast and resumable.
 */
object BackupSyncPlanner {
    fun plan(
        localBlobs: List<BlobEntry>,
        existingBackupBlobs: List<BlobEntry>
    ): BackupSyncPlan {
        val existingByName = existingBackupBlobs.associateBy { it.name }
        val toCopy = mutableListOf<BlobEntry>()
        val skipped = mutableListOf<BlobEntry>()
        val localNames = HashSet<String>(localBlobs.size)

        for (local in localBlobs) {
            localNames += local.name
            val existing = existingByName[local.name]
            if (existing != null && existing.sizeBytes == local.sizeBytes) {
                skipped += local
            } else {
                toCopy += local
            }
        }

        val orphans = existingBackupBlobs
            .filter { it.name.endsWith(".fcv") && it.name !in localNames }
            .map { it.name }

        return BackupSyncPlan(
            blobsToCopy = toCopy,
            skippedBlobs = skipped,
            orphanBackupBlobNames = orphans,
            bytesToCopy = toCopy.sumOf { it.sizeBytes },
            totalBytes = localBlobs.sumOf { it.sizeBytes }
        )
    }
}
