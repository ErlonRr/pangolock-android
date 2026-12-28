package com.localvault.pangolock.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.localvault.pangolock.crypto.ChunkedVaultCrypto
import com.localvault.pangolock.crypto.VaultKeyManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Arrays
import java.util.UUID
import java.util.concurrent.CancellationException

data class BulkImportResult(
    val index: VaultIndex,
    val importedFiles: Int,
    val createdFolders: Int,
    val failedFiles: Int,
    val lastError: String?
)

data class BackupSummary(
    val copiedBlobs: Int,
    val skippedBlobs: Int,
    val removedOrphans: Int,
    val bytesCopied: Long,
    val cancelled: Boolean
)

data class BackupBlobNode(
    val docId: String,
    val name: String,
    val sizeBytes: Long
)

data class BackupInspection(
    val treeUri: Uri,
    val headerJson: String,
    val indexDocId: String?,
    val blobNodes: List<BackupBlobNode>,
    val totalBytes: Long,
    val availableLocalBytes: Long
)

data class ExportSummary(
    val exportedFiles: Int,
    val createdFolders: Int,
    val failedFiles: Int,
    val cancelled: Boolean,
    val lastError: String?
)

private data class SafChild(
    val docId: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long
) {
    val isDirectory: Boolean get() = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
}

/**
 * Manages the encrypted vault index (index.enc) and encrypted blob payloads (blobs/<uuid>.fcv)
 * strictly inside the app's private filesDir/vault directory.
 */
class VaultRepository(private val context: Context) {
    private val vaultDir = File(context.filesDir, "vault")
    private val indexFile = File(vaultDir, "index.enc")
    private val slotsDir = File(vaultDir, "slots")
    val blobsDir = File(vaultDir, "blobs")
    val thumbnailStore = ThumbnailStore(context)

    init {
        vaultDir.mkdirs()
        blobsDir.mkdirs()
    }

    private fun indexFileFor(vaultId: String): File {
        require(VaultKeyManager.isValidVaultId(vaultId)) { "Invalid vault identifier." }
        if (vaultId == VaultKeyManager.PRIMARY_VAULT_ID) return indexFile
        slotsDir.mkdirs()
        val canonicalSlotsDir = slotsDir.canonicalFile
        val target = File(canonicalSlotsDir, "$vaultId.idx").canonicalFile
        require(target.parentFile == canonicalSlotsDir) { "Disallowed vault index path." }
        return target
    }

    fun loadIndex(
        masterKey: ByteArray,
        vaultId: String = VaultKeyManager.PRIMARY_VAULT_ID
    ): VaultIndex {
        val targetIndex = indexFileFor(vaultId)
        if (!targetIndex.exists()) {
            return VaultIndex()
        }
        val bytes = ChunkedVaultCrypto.decryptToBytes(targetIndex, masterKey)
        return try {
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            parseIndex(json)
        } finally {
            Arrays.fill(bytes, 0.toByte())
        }
    }

    fun createFolder(
        masterKey: ByteArray,
        parentId: String?,
        name: String,
        vaultId: String = VaultKeyManager.PRIMARY_VAULT_ID
    ): VaultIndex {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Folder name cannot be empty." }
        val current = loadIndex(masterKey, vaultId)
        val newFolder = VaultFolder(
            id = UUID.randomUUID().toString(),
            parentId = parentId,
            name = trimmed,
            createdAt = System.currentTimeMillis()
        )
        val updated = current.copy(folders = current.folders + newFolder)
        saveIndex(masterKey, updated, vaultId)
        return updated
    }

    fun renameFolder(
        masterKey: ByteArray,
        folderId: String,
        newName: String,
        vaultId: String = VaultKeyManager.PRIMARY_VAULT_ID
    ): VaultIndex {
        val trimmed = newName.trim()
        require(trimmed.isNotEmpty()) { "Folder name cannot be empty." }
        val current = loadIndex(masterKey, vaultId)
        val updated = current.copy(
            folders = current.folders.map { folder ->
                if (folder.id == folderId) folder.copy(name = trimmed) else folder
            }
        )
        saveIndex(masterKey, updated, vaultId)
        return updated
    }

    fun deleteFolderRecursive(
        masterKey: ByteArray,
        folderId: String,
        vaultId: String = VaultKeyManager.PRIMARY_VAULT_ID
    ): VaultIndex {
        val current = loadIndex(masterKey, vaultId)
        val toRemoveFolderIds = mutableSetOf(folderId)
        var added = true
        while (added) {
            added = false
            for (folder in current.folders) {
                if (folder.parentId in toRemoveFolderIds && folder.id !in toRemoveFolderIds) {
                    toRemoveFolderIds += folder.id
                    added = true
                }
            }
        }

        val removedItems = current.items.filter { it.folderId in toRemoveFolderIds }
        for (item in removedItems) {
            runCatching { getBlobFile(item).delete() }
            thumbnailStore.deleteThumbnail(item.id)
        }

        val updated = current.copy(
            folders = current.folders.filterNot { it.id in toRemoveFolderIds },
            items = current.items.filterNot { it.folderId in toRemoveFolderIds }
        )
        saveIndex(masterKey, updated, vaultId)
        return updated
    }

    fun importMultipleUris(
        masterKey: ByteArray,
        folderId: String?,
        uris: List<Uri>,
        vaultId: String = VaultKeyManager.PRIMARY_VAULT_ID,
        onProgress: (ImportProgress) -> Unit = {},
        isCancelled: () -> Boolean = { false }
    ): BulkImportResult {
        blobsDir.mkdirs()
        val initialIndex = loadIndex(masterKey, vaultId)
        val workingFolders = initialIndex.folders.toMutableList()
        val workingItems = initialIndex.items.toMutableList()
        var imported = 0
        var failed = 0
        var lastError: String? = null

        for ((idx, uri) in uris.withIndex()) {
            if (isCancelled()) break
            val displayName = queryDisplayName(uri) ?: "file_${System.currentTimeMillis()}"
            onProgress(
                ImportProgress(
                    processedFiles = idx,
                    totalFiles = uris.size,
                    createdFolders = 0,
                    currentFileName = displayName
                )
            )
            val blobFileName = "${UUID.randomUUID()}.fcv"
            val destFile = File(blobsDir, blobFileName)
            try {
                val item = encryptUriToVaultItem(
                    masterKey = masterKey,
                    folderId = folderId,
                    uri = uri,
                    displayName = displayName,
                    rawMimeType = context.contentResolver.getType(uri),
                    blobFileName = blobFileName,
                    destFile = destFile
                )
                workingItems += item
                imported += 1
                if (imported % INDEX_FLUSH_INTERVAL == 0) {
                    saveIndex(masterKey, VaultIndex(workingFolders, workingItems), vaultId)
                }
            } catch (err: Exception) {
                destFile.delete()
                failed += 1
                lastError = err.message
            }
        }

        val finalIndex = VaultIndex(workingFolders, workingItems)
        saveIndex(masterKey, finalIndex, vaultId)
        return BulkImportResult(
            index = finalIndex,
            importedFiles = imported,
            createdFolders = 0,
            failedFiles = failed,
            lastError = lastError
        )
    }

    fun importFolderTree(
        masterKey: ByteArray,
        targetParentFolderId: String?,
        treeUri: Uri,
        vaultId: String = VaultKeyManager.PRIMARY_VAULT_ID,
        onProgress: (ImportProgress) -> Unit = {},
        isCancelled: () -> Boolean = { false }
    ): BulkImportResult {
        blobsDir.mkdirs()
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootName = queryTreeDocumentName(treeUri, rootDocId)
            ?: rootDocId.substringAfterLast('/').substringAfterLast(':').ifBlank { "Imported folder" }

        val plan = TreeImportPlanner.buildPlan(
            rootDocId = rootDocId,
            rootName = rootName,
            listChildren = { dirId -> queryTreeChildren(treeUri, dirId) }
        )

        val current = loadIndex(masterKey, vaultId)
        val workingFolders = current.folders.toMutableList()
        val workingItems = current.items.toMutableList()
        val tempToVaultId = mutableMapOf<String, String>()
        val nowBase = System.currentTimeMillis()

        plan.folders.forEachIndexed { idx, planned ->
            val vaultFolderId = UUID.randomUUID().toString()
            val parentId = planned.parentTempKey?.let { tempToVaultId[it] } ?: targetParentFolderId
            workingFolders += VaultFolder(
                id = vaultFolderId,
                parentId = parentId,
                name = planned.name,
                createdAt = nowBase + idx
            )
            tempToVaultId[planned.tempKey] = vaultFolderId
        }

        val createdFolders = plan.folders.size
        // Flush folders immediately so empty nested folders are always preserved.
        saveIndex(masterKey, VaultIndex(workingFolders, workingItems), vaultId)

        var imported = 0
        var failed = 0
        var lastError: String? = null

        for ((idx, plannedFile) in plan.files.withIndex()) {
            if (isCancelled()) break
            onProgress(
                ImportProgress(
                    processedFiles = idx,
                    totalFiles = plan.files.size,
                    createdFolders = createdFolders,
                    currentFileName = plannedFile.name
                )
            )
            val targetFolderId = tempToVaultId[plannedFile.folderTempKey] ?: targetParentFolderId
            val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, plannedFile.docId)
            val blobFileName = "${UUID.randomUUID()}.fcv"
            val destFile = File(blobsDir, blobFileName)
            try {
                val item = encryptUriToVaultItem(
                    masterKey = masterKey,
                    folderId = targetFolderId,
                    uri = childUri,
                    displayName = plannedFile.name,
                    rawMimeType = plannedFile.mimeType.takeIf {
                        it.isNotBlank() && it != DocumentsContract.Document.MIME_TYPE_DIR
                    } ?: context.contentResolver.getType(childUri),
                    blobFileName = blobFileName,
                    destFile = destFile
                )
                workingItems += item
                imported += 1
                if (imported % INDEX_FLUSH_INTERVAL == 0) {
                    saveIndex(masterKey, VaultIndex(workingFolders, workingItems), vaultId)
                }
            } catch (err: Exception) {
                destFile.delete()
                failed += 1
                lastError = err.message
            }
        }

        val finalIndex = VaultIndex(workingFolders, workingItems)
        saveIndex(masterKey, finalIndex, vaultId)
        return BulkImportResult(
            index = finalIndex,
            importedFiles = imported,
            createdFolders = createdFolders,
            failedFiles = failed,
            lastError = lastError
        )
    }

    private fun encryptUriToVaultItem(
        masterKey: ByteArray,
        folderId: String?,
        uri: Uri,
        displayName: String,
        rawMimeType: String?,
        blobFileName: String,
        destFile: File
    ): VaultItem {
        val mimeType = rawMimeType?.takeIf { it.isNotBlank() } ?: guessMimeFromName(displayName)
        val mediaType = VaultMediaType.fromMimeAndName(mimeType, displayName)
        val durationMs = if (mediaType == VaultMediaType.AUDIO || mediaType == VaultMediaType.VIDEO) {
            extractDurationMs(uri)
        } else {
            null
        }
        val plaintextSize = context.contentResolver.openInputStream(uri)?.use { input ->
            ChunkedVaultCrypto.encryptStream(input, destFile, masterKey)
        } ?: throw IllegalStateException("Unable to read \"$displayName\".")

        val itemId = UUID.randomUUID().toString()
        thumbnailStore.generateAndEncryptForUri(
            context = context,
            uri = uri,
            mediaType = mediaType,
            itemId = itemId,
            masterKey = masterKey,
            fileName = displayName,
            mimeType = mimeType
        )

        return VaultItem(
            id = itemId,
            folderId = folderId,
            name = displayName,
            mimeType = mimeType,
            mediaType = mediaType,
            sizeBytes = plaintextSize,
            durationMs = durationMs,
            blobFileName = blobFileName,
            createdAt = System.currentTimeMillis()
        )
    }

    private fun queryTreeDocumentName(treeUri: Uri, docId: String): String? {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        return runCatching {
            context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
            }
        }.getOrNull()
    }

    private fun queryTreeChildren(treeUri: Uri, dirDocId: String): List<ExternalTreeNode> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val results = mutableListOf<ExternalTreeNode>()
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    if (docId.isNullOrBlank() || name.isNullOrBlank()) continue
                    val safeMime = mime ?: "application/octet-stream"
                    results += ExternalTreeNode(
                        docId = docId,
                        name = name,
                        mimeType = safeMime,
                        isDirectory = (safeMime == DocumentsContract.Document.MIME_TYPE_DIR)
                    )
                }
            }
        }
        return results
    }

    fun renameItem(
        masterKey: ByteArray,
        itemId: String,
        newName: String,
        vaultId: String = VaultKeyManager.PRIMARY_VAULT_ID
    ): VaultIndex {
        val trimmed = newName.trim()
        require(trimmed.isNotEmpty()) { "File name cannot be empty." }
        val current = loadIndex(masterKey, vaultId)
        val updated = current.copy(
            items = current.items.map { item ->
                if (item.id == itemId) item.copy(name = trimmed) else item
            }
        )
        saveIndex(masterKey, updated, vaultId)
        return updated
    }

    fun toggleFavorite(
        masterKey: ByteArray,
        itemId: String,
        vaultId: String = VaultKeyManager.PRIMARY_VAULT_ID
    ): VaultIndex {
        val current = loadIndex(masterKey, vaultId)
        val updated = current.copy(
            items = current.items.map { item ->
                if (item.id == itemId) item.copy(isFavorite = !item.isFavorite) else item
            }
        )
        saveIndex(masterKey, updated, vaultId)
        return updated
    }

    fun deleteItem(
        masterKey: ByteArray,
        itemId: String,
        vaultId: String = VaultKeyManager.PRIMARY_VAULT_ID
    ): VaultIndex {
        val current = loadIndex(masterKey, vaultId)
        val item = current.items.firstOrNull { it.id == itemId } ?: return current
        runCatching { getBlobFile(item).delete() }
        thumbnailStore.deleteThumbnail(item.id)
        val updated = current.copy(items = current.items.filterNot { it.id == itemId })
        saveIndex(masterKey, updated, vaultId)
        return updated
    }

    fun moveItems(
        masterKey: ByteArray,
        itemIds: Set<String>,
        targetFolderId: String?,
        vaultId: String = VaultKeyManager.PRIMARY_VAULT_ID
    ): VaultIndex {
        val current = loadIndex(masterKey, vaultId)
        val updated = VaultOrganizer.moveItems(current, itemIds, targetFolderId)
        saveIndex(masterKey, updated, vaultId)
        return updated
    }

    fun deleteItems(
        masterKey: ByteArray,
        itemIds: Set<String>,
        vaultId: String = VaultKeyManager.PRIMARY_VAULT_ID
    ): VaultIndex {
        val current = loadIndex(masterKey, vaultId)
        val (updated, removed) = VaultOrganizer.deleteItems(current, itemIds)
        for (item in removed) {
            runCatching { getBlobFile(item).delete() }
            thumbnailStore.deleteThumbnail(item.id)
        }
        saveIndex(masterKey, updated, vaultId)
        return updated
    }

    fun deleteSecondaryVaultData(vaultId: String, index: VaultIndex) {
        require(vaultId != VaultKeyManager.PRIMARY_VAULT_ID && VaultKeyManager.isValidVaultId(vaultId)) {
            "Cannot delete primary vault data."
        }
        for (item in index.items) {
            runCatching { getBlobFile(item).delete() }
            thumbnailStore.deleteThumbnail(item.id)
        }
        val targetIndex = indexFileFor(vaultId)
        runCatching { targetIndex.delete() }
        runCatching { File(targetIndex.parentFile, "${targetIndex.name}.tmp").delete() }
        runCatching { File(targetIndex.parentFile, "${targetIndex.name}.bak").delete() }
    }

    fun resolveBlobFile(blobFileName: String): File {
        require(isValidBlobFileName(blobFileName)) { "Nome blob cifrato non valido." }
        val canonicalBlobsDir = blobsDir.canonicalFile
        val target = File(canonicalBlobsDir, blobFileName).canonicalFile
        require(target.parentFile == canonicalBlobsDir) { "Percorso blob non consentito." }
        return target
    }

    fun getBlobFile(item: VaultItem): File = resolveBlobFile(item.blobFileName)

    fun decryptItemToMemory(masterKey: ByteArray, item: VaultItem): ByteArray =
        ChunkedVaultCrypto.decryptToBytes(getBlobFile(item), masterKey)

    /**
     * Computes storage used strictly by [index] so the primary vault never reveals
     * disk consumption belonging to hidden secondary vaults.
     */
    fun calculateVaultStorageBytes(index: VaultIndex): Long {
        if (!blobsDir.exists()) return 0L
        return index.items.sumOf { item ->
            runCatching {
                val f = resolveBlobFile(item.blobFileName)
                if (f.isFile) f.length() else 0L
            }.getOrDefault(0L)
        }
    }

    fun backupEncryptedVaultToTree(
        destinationTreeUri: Uri,
        portableHeaderJson: String,
        vaultId: String = VaultKeyManager.PRIMARY_VAULT_ID,
        activeVaultBlobNames: Set<String>? = null,
        onProgress: (TransferProgress) -> Unit,
        isCancelled: () -> Boolean
    ): BackupSummary {
        val resolver = context.contentResolver
        val rootDocId = DocumentsContract.getTreeDocumentId(destinationTreeUri)
        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(destinationTreeUri, rootDocId)

        val rootChildren = querySafChildren(destinationTreeUri, rootDocId)
        val rootByName = rootChildren.associateBy { it.name }

        // Ensure .nomedia marker exists so Android Gallery ignores backup folders.
        if (!rootByName.containsKey(NOMEDIA_NAME)) {
            runCatching {
                DocumentsContract.createDocument(resolver, rootDocUri, "application/octet-stream", NOMEDIA_NAME)
            }
        }

        // Find or create blobs/ directory inside backup root.
        val existingBlobsDir = rootChildren.firstOrNull { it.isDirectory && it.name == BLOBS_DIR_NAME }
        val blobsDirUri = if (existingBlobsDir != null) {
            DocumentsContract.buildDocumentUriUsingTree(destinationTreeUri, existingBlobsDir.docId)
        } else {
            DocumentsContract.createDocument(
                resolver,
                rootDocUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                BLOBS_DIR_NAME
            ) ?: throw IllegalStateException("Unable to create \"$BLOBS_DIR_NAME\" folder in backup.")
        }
        val blobsDirDocId = DocumentsContract.getDocumentId(blobsDirUri)
        val existingBackupChildren = querySafChildren(destinationTreeUri, blobsDirDocId)
            .filterNot { it.isDirectory }
        val existingBackupByName = existingBackupChildren.associateBy { it.name }

        val localBlobFiles = blobsDir.listFiles { f ->
            f.isFile &&
                f.name.endsWith(".fcv") &&
                (activeVaultBlobNames == null || f.name in activeVaultBlobNames)
        }?.toList().orEmpty()
        val localBlobByName = localBlobFiles.associateBy { it.name }

        val syncPlan = BackupSyncPlanner.plan(
            localBlobs = localBlobFiles.map { BlobEntry(it.name, it.length()) },
            existingBackupBlobs = existingBackupChildren.map { BlobEntry(it.name, it.sizeBytes) }
        )

        var bytesCopied = 0L
        var copiedCount = 0
        val totalToCopyCount = syncPlan.blobsToCopy.size
        val copyBuffer = ByteArray(STREAM_COPY_BUFFER_BYTES)

        for (blobEntry in syncPlan.blobsToCopy) {
            if (isCancelled()) {
                return BackupSummary(
                    copiedBlobs = copiedCount,
                    skippedBlobs = syncPlan.skippedBlobs.size,
                    removedOrphans = 0,
                    bytesCopied = bytesCopied,
                    cancelled = true
                )
            }
            val localFile = localBlobByName[blobEntry.name] ?: continue

            // Remove stale/mismatched blob before recreating it cleanly.
            existingBackupByName[blobEntry.name]?.let { stale ->
                val staleUri = DocumentsContract.buildDocumentUriUsingTree(destinationTreeUri, stale.docId)
                runCatching { DocumentsContract.deleteDocument(resolver, staleUri) }
            }

            onProgress(
                TransferProgress(
                    kind = TransferKind.BACKUP,
                    processedFiles = copiedCount,
                    totalFiles = totalToCopyCount,
                    bytesTransferred = bytesCopied,
                    totalBytes = syncPlan.bytesToCopy,
                    extraLabel = if (syncPlan.skippedBlobs.isNotEmpty()) "${syncPlan.skippedBlobs.size} già salvati" else "",
                    currentFileName = blobEntry.name
                )
            )

            val createdUri = DocumentsContract.createDocument(
                resolver,
                blobsDirUri,
                "application/octet-stream",
                blobEntry.name
            ) ?: throw IllegalStateException("Unable to create ${blobEntry.name} in backup.")

            try {
                FileInputStream(localFile).use { input ->
                    resolver.openOutputStream(createdUri, "w")?.use { output ->
                        var lastReport = 0L
                        var fileBytes = 0L
                        while (true) {
                            if (isCancelled()) {
                                throw CancellationException("Backup cancelled.")
                            }
                            val read = input.read(copyBuffer)
                            if (read <= 0) break
                            output.write(copyBuffer, 0, read)
                            fileBytes += read.toLong()
                            bytesCopied += read.toLong()
                            if (fileBytes - lastReport >= PROGRESS_REPORT_STEP_BYTES) {
                                lastReport = fileBytes
                                onProgress(
                                    TransferProgress(
                                        kind = TransferKind.BACKUP,
                                        processedFiles = copiedCount,
                                        totalFiles = totalToCopyCount,
                                        bytesTransferred = bytesCopied,
                                        totalBytes = syncPlan.bytesToCopy,
                                        extraLabel = if (syncPlan.skippedBlobs.isNotEmpty()) "${syncPlan.skippedBlobs.size} già salvati" else "",
                                        currentFileName = blobEntry.name
                                    )
                                )
                            }
                        }
                        output.flush()
                    } ?: throw IllegalStateException("Unable to write ${blobEntry.name} to backup.")
                }
                copiedCount += 1
            } catch (ce: CancellationException) {
                runCatching { DocumentsContract.deleteDocument(resolver, createdUri) }
                return BackupSummary(
                    copiedBlobs = copiedCount,
                    skippedBlobs = syncPlan.skippedBlobs.size,
                    removedOrphans = 0,
                    bytesCopied = bytesCopied,
                    cancelled = true
                )
            } catch (t: Throwable) {
                runCatching { DocumentsContract.deleteDocument(resolver, createdUri) }
                throw t
            }
        }

        // Only remove orphans and commit index/header once all blobs are synced cleanly.
        var removedOrphans = 0
        for (orphanName in syncPlan.orphanBackupBlobNames) {
            val orphan = existingBackupByName[orphanName] ?: continue
            val orphanUri = DocumentsContract.buildDocumentUriUsingTree(destinationTreeUri, orphan.docId)
            if (runCatching { DocumentsContract.deleteDocument(resolver, orphanUri) }.getOrDefault(false)) {
                removedOrphans += 1
            }
        }

        val activeIndexFile = indexFileFor(vaultId)
        if (activeIndexFile.exists()) {
            replaceSafFileFromBytes(
                treeUri = destinationTreeUri,
                parentDirUri = rootDocUri,
                existingChild = rootByName[INDEX_FILE_NAME],
                fileName = INDEX_FILE_NAME,
                mimeType = "application/octet-stream",
                bytes = activeIndexFile.readBytes()
            )
        }

        replaceSafFileFromBytes(
            treeUri = destinationTreeUri,
            parentDirUri = rootDocUri,
            existingChild = rootByName[HEADER_FILE_NAME],
            fileName = HEADER_FILE_NAME,
            mimeType = "application/json",
            bytes = portableHeaderJson.toByteArray(Charsets.UTF_8)
        )

        return BackupSummary(
            copiedBlobs = copiedCount,
            skippedBlobs = syncPlan.skippedBlobs.size,
            removedOrphans = removedOrphans,
            bytesCopied = bytesCopied,
            cancelled = false
        )
    }

    fun inspectBackupTree(treeUri: Uri): BackupInspection {
        val resolver = context.contentResolver
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootChildren = querySafChildren(treeUri, rootDocId)
        val headerChild = rootChildren.firstOrNull { !it.isDirectory && it.name == HEADER_FILE_NAME }
            ?: throw IllegalStateException("File \"$HEADER_FILE_NAME\" not found in selected folder.")
        val blobsDirChild = rootChildren.firstOrNull { it.isDirectory && it.name == BLOBS_DIR_NAME }
            ?: throw IllegalStateException("Folder \"$BLOBS_DIR_NAME\" not found in backup.")
        val indexChild = rootChildren.firstOrNull { !it.isDirectory && it.name == INDEX_FILE_NAME }

        val headerUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, headerChild.docId)
        val headerBytes = resolver.openInputStream(headerUri)?.use { readBoundedBytes(it, MAX_HEADER_BYTES) }
            ?: throw IllegalStateException("Unable to read $HEADER_FILE_NAME.")
        val headerJson = headerBytes.toString(Charsets.UTF_8)

        val blobNodes = querySafChildren(treeUri, blobsDirChild.docId)
            .filter { !it.isDirectory && isValidBlobFileName(it.name) && it.sizeBytes >= 0L }
            .map { BackupBlobNode(docId = it.docId, name = it.name, sizeBytes = it.sizeBytes) }

        val totalBytes = blobNodes.sumOf { it.sizeBytes } + (indexChild?.sizeBytes ?: 0L)
        vaultDir.mkdirs()
        return BackupInspection(
            treeUri = treeUri,
            headerJson = headerJson,
            indexDocId = indexChild?.docId,
            blobNodes = blobNodes,
            totalBytes = totalBytes,
            availableLocalBytes = vaultDir.usableSpace
        )
    }

    fun restoreEncryptedVaultFromTree(
        inspection: BackupInspection,
        vaultId: String = VaultKeyManager.PRIMARY_VAULT_ID,
        onProgress: (TransferProgress) -> Unit,
        isCancelled: () -> Boolean
    ): Boolean {
        val requiredWithHeadroom = inspection.totalBytes + RESTORE_HEADROOM_BYTES
        if (inspection.availableLocalBytes < requiredWithHeadroom) {
            val reqGb = String.format("%.1f GB", requiredWithHeadroom / (1024.0 * 1024.0 * 1024.0))
            val availGb = String.format("%.1f GB", inspection.availableLocalBytes / (1024.0 * 1024.0 * 1024.0))
            throw IllegalStateException("Insufficient storage: need at least $reqGb, available $availGb.")
        }

        val resolver = context.contentResolver
        vaultDir.mkdirs()
        blobsDir.mkdirs()

        val buffer = ByteArray(STREAM_COPY_BUFFER_BYTES)
        var bytesDone = 0L

        inspection.blobNodes.forEachIndexed { idx, node ->
            if (isCancelled()) return false
            val targetFile = resolveBlobFile(node.name)
            // Skip already-restored identical blobs so interrupted restores resume cleanly.
            if (targetFile.exists() && targetFile.length() == node.sizeBytes) {
                bytesDone += node.sizeBytes
                return@forEachIndexed
            }

            onProgress(
                TransferProgress(
                    kind = TransferKind.RESTORE,
                    processedFiles = idx,
                    totalFiles = inspection.blobNodes.size,
                    bytesTransferred = bytesDone,
                    totalBytes = inspection.totalBytes,
                    currentFileName = node.name
                )
            )

            val sourceUri = DocumentsContract.buildDocumentUriUsingTree(inspection.treeUri, node.docId)
            val tmpFile = File(blobsDir, "${node.name}.tmp")
            try {
                resolver.openInputStream(sourceUri)?.use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        var lastReport = 0L
                        var fileBytes = 0L
                        while (true) {
                            if (isCancelled()) {
                                throw CancellationException("Restore cancelled.")
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            fileBytes += read.toLong()
                            bytesDone += read.toLong()
                            if (fileBytes - lastReport >= PROGRESS_REPORT_STEP_BYTES) {
                                lastReport = fileBytes
                                onProgress(
                                    TransferProgress(
                                        kind = TransferKind.RESTORE,
                                        processedFiles = idx,
                                        totalFiles = inspection.blobNodes.size,
                                        bytesTransferred = bytesDone,
                                        totalBytes = inspection.totalBytes,
                                        currentFileName = node.name
                                    )
                                )
                            }
                        }
                        output.fd.sync()
                    }
                } ?: throw IllegalStateException("Unable to read ${node.name} from backup.")

                replaceLocalFileAtomic(tmpFile, targetFile)
            } catch (ce: CancellationException) {
                tmpFile.delete()
                return false
            } catch (t: Throwable) {
                tmpFile.delete()
                throw t
            }
        }

        val indexDocId = inspection.indexDocId
        if (indexDocId != null) {
            val targetIndex = indexFileFor(vaultId)
            val parent = targetIndex.parentFile ?: vaultDir
            parent.mkdirs()
            val sourceIndexUri = DocumentsContract.buildDocumentUriUsingTree(inspection.treeUri, indexDocId)
            val tmpIndex = File(parent, "${targetIndex.name}.tmp")
            try {
                resolver.openInputStream(sourceIndexUri)?.use { input ->
                    FileOutputStream(tmpIndex).use { output ->
                        input.copyTo(output, buffer.size)
                        output.fd.sync()
                    }
                } ?: throw IllegalStateException("Unable to read $INDEX_FILE_NAME from backup.")
                replaceLocalFileAtomic(tmpIndex, targetIndex)
            } catch (t: Throwable) {
                tmpIndex.delete()
                throw t
            }
        }

        return true
    }

    fun exportItemDecrypted(
        masterKey: ByteArray,
        item: VaultItem,
        destinationUri: Uri,
        onProgress: (TransferProgress) -> Unit,
        isCancelled: () -> Boolean
    ): Long {
        val resolver = context.contentResolver
        onProgress(
            TransferProgress(
                kind = TransferKind.EXPORT,
                processedFiles = 0,
                totalFiles = 1,
                bytesTransferred = 0L,
                totalBytes = item.sizeBytes,
                currentFileName = item.name
            )
        )
        return try {
            resolver.openOutputStream(destinationUri, "w")?.use { output ->
                ChunkedVaultCrypto.decryptStream(
                    inputFile = getBlobFile(item),
                    output = output,
                    masterKey = masterKey,
                    isCancelled = isCancelled,
                    onBytesWritten = { written ->
                        onProgress(
                            TransferProgress(
                                kind = TransferKind.EXPORT,
                                processedFiles = 0,
                                totalFiles = 1,
                                bytesTransferred = written,
                                totalBytes = item.sizeBytes,
                                currentFileName = item.name
                            )
                        )
                    }
                )
            } ?: throw IllegalStateException("Unable to open export destination.")
        } catch (ce: CancellationException) {
            runCatching { DocumentsContract.deleteDocument(resolver, destinationUri) }
            throw ce
        }
    }

    fun exportFolderDecryptedToTree(
        masterKey: ByteArray,
        folderId: String,
        destinationTreeUri: Uri,
        vaultId: String = VaultKeyManager.PRIMARY_VAULT_ID,
        onProgress: (TransferProgress) -> Unit,
        isCancelled: () -> Boolean
    ): ExportSummary {
        val resolver = context.contentResolver
        val index = loadIndex(masterKey, vaultId)
        val rootFolder = index.folders.firstOrNull { it.id == folderId }
            ?: throw IllegalStateException("Folder not found.")

        // Collect folder + all descendants in parent-first BFS order.
        val orderedFolders = mutableListOf<VaultFolder>()
        val includedIds = mutableSetOf<String>()
        val queue = ArrayDeque<VaultFolder>()
        queue.addLast(rootFolder)
        includedIds += rootFolder.id
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            orderedFolders += current
            index.folders
                .filter { it.parentId == current.id && includedIds.add(it.id) }
                .forEach { queue.addLast(it) }
        }

        val itemsToExport = index.items.filter { it.folderId in includedIds }
        val totalBytes = itemsToExport.sumOf { it.sizeBytes }

        val destRootDocId = DocumentsContract.getTreeDocumentId(destinationTreeUri)
        val destRootUri = DocumentsContract.buildDocumentUriUsingTree(destinationTreeUri, destRootDocId)
        val vaultToDestDirUri = mutableMapOf<String, Uri>()

        for (folder in orderedFolders) {
            val parentDestUri = if (folder.id == rootFolder.id) {
                destRootUri
            } else {
                vaultToDestDirUri[folder.parentId] ?: destRootUri
            }
            val createdDirUri = DocumentsContract.createDocument(
                resolver,
                parentDestUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                folder.name
            ) ?: throw IllegalStateException("Unable to create folder \"${folder.name}\".")
            vaultToDestDirUri[folder.id] = createdDirUri
        }

        var exportedCount = 0
        var failedCount = 0
        var bytesDoneBeforeCurrent = 0L
        var lastError: String? = null

        for (item in itemsToExport) {
            if (isCancelled()) {
                return ExportSummary(
                    exportedFiles = exportedCount,
                    createdFolders = orderedFolders.size,
                    failedFiles = failedCount,
                    cancelled = true,
                    lastError = lastError
                )
            }
            val parentUri = vaultToDestDirUri[item.folderId] ?: destRootUri
            onProgress(
                TransferProgress(
                    kind = TransferKind.EXPORT,
                    processedFiles = exportedCount,
                    totalFiles = itemsToExport.size,
                    bytesTransferred = bytesDoneBeforeCurrent,
                    totalBytes = totalBytes,
                    extraLabel = "${orderedFolders.size} cartelle",
                    currentFileName = item.name
                )
            )
            val destFileUri = DocumentsContract.createDocument(
                resolver,
                parentUri,
                item.mimeType.ifBlank { "application/octet-stream" },
                item.name
            )
            if (destFileUri == null) {
                failedCount += 1
                lastError = "Impossibile creare \"${item.name}\""
                continue
            }
            try {
                val written = resolver.openOutputStream(destFileUri, "w")?.use { output ->
                    ChunkedVaultCrypto.decryptStream(
                        inputFile = getBlobFile(item),
                        output = output,
                        masterKey = masterKey,
                        isCancelled = isCancelled,
                        onBytesWritten = { fileWritten ->
                            onProgress(
                                TransferProgress(
                                    kind = TransferKind.EXPORT,
                                    processedFiles = exportedCount,
                                    totalFiles = itemsToExport.size,
                                    bytesTransferred = bytesDoneBeforeCurrent + fileWritten,
                                    totalBytes = totalBytes,
                                    extraLabel = "${orderedFolders.size} cartelle",
                                    currentFileName = item.name
                                )
                            )
                        }
                    )
                } ?: throw IllegalStateException("Unable to write \"${item.name}\".")
                bytesDoneBeforeCurrent += written
                exportedCount += 1
            } catch (ce: CancellationException) {
                runCatching { DocumentsContract.deleteDocument(resolver, destFileUri) }
                return ExportSummary(
                    exportedFiles = exportedCount,
                    createdFolders = orderedFolders.size,
                    failedFiles = failedCount,
                    cancelled = true,
                    lastError = lastError
                )
            } catch (t: Throwable) {
                runCatching { DocumentsContract.deleteDocument(resolver, destFileUri) }
                failedCount += 1
                lastError = t.message
            }
        }

        return ExportSummary(
            exportedFiles = exportedCount,
            createdFolders = orderedFolders.size,
            failedFiles = failedCount,
            cancelled = false,
            lastError = lastError
        )
    }

    private fun querySafChildren(treeUri: Uri, dirDocId: String): List<SafChild> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        val results = mutableListOf<SafChild>()
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else -1L
                    if (docId.isNullOrBlank() || name.isNullOrBlank()) continue
                    results += SafChild(
                        docId = docId,
                        name = name,
                        mimeType = mime ?: "application/octet-stream",
                        sizeBytes = size
                    )
                }
            }
        }
        return results
    }

    private fun replaceSafFileFromBytes(
        treeUri: Uri,
        parentDirUri: Uri,
        existingChild: SafChild?,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ) {
        val resolver = context.contentResolver
        // Stage a complete safety copy first so a mid-write disconnect never leaves the backup without its header/index.
        val stagingUri = DocumentsContract.createDocument(resolver, parentDirUri, "application/octet-stream", "$fileName.tmp")
            ?: throw IllegalStateException("Unable to prepare $fileName in backup.")
        try {
            resolver.openOutputStream(stagingUri, "w")?.use { output ->
                output.write(bytes)
                output.flush()
            } ?: throw IllegalStateException("Unable to write $fileName.tmp to backup.")

            if (existingChild != null) {
                val existingUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, existingChild.docId)
                val overwritten = runCatching {
                    resolver.openOutputStream(existingUri, "wt")?.use { output ->
                        output.write(bytes)
                        output.flush()
                    } != null
                }.getOrDefault(false)
                if (!overwritten) {
                    DocumentsContract.deleteDocument(resolver, existingUri)
                    val recreated = DocumentsContract.createDocument(resolver, parentDirUri, mimeType, fileName)
                        ?: throw IllegalStateException("Unable to recreate $fileName in backup.")
                    resolver.openOutputStream(recreated, "w")?.use { output ->
                        output.write(bytes)
                        output.flush()
                    } ?: throw IllegalStateException("Unable to write $fileName to backup.")
                }
            } else {
                val created = DocumentsContract.createDocument(resolver, parentDirUri, mimeType, fileName)
                    ?: throw IllegalStateException("Unable to write $fileName to backup.")
                resolver.openOutputStream(created, "w")?.use { output ->
                    output.write(bytes)
                    output.flush()
                } ?: throw IllegalStateException("Unable to open $fileName in backup.")
            }
        } finally {
            runCatching { DocumentsContract.deleteDocument(resolver, stagingUri) }
        }
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalStateException("File $HEADER_FILE_NAME is too large or invalid.")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun replaceLocalFileAtomic(tmpFile: File, targetFile: File) {
        if (!tmpFile.renameTo(targetFile)) {
            if (!targetFile.exists()) {
                throw IllegalStateException("Unable to create ${targetFile.name}")
            }
            val backup = File(targetFile.parentFile, "${targetFile.name}.bak")
            if (backup.exists()) backup.delete()
            if (!targetFile.renameTo(backup)) {
                throw IllegalStateException("Unable to update ${targetFile.name}")
            }
            if (!tmpFile.renameTo(targetFile)) {
                backup.renameTo(targetFile)
                throw IllegalStateException("Unable to finalize ${targetFile.name}")
            }
            backup.delete()
        }
    }

    companion object {
        private const val INDEX_FLUSH_INTERVAL = 10
        private const val STREAM_COPY_BUFFER_BYTES = 256 * 1024
        private const val PROGRESS_REPORT_STEP_BYTES = 512L * 1024L
        private const val RESTORE_HEADROOM_BYTES = 64L * 1024L * 1024L
        private const val MAX_HEADER_BYTES = 64 * 1024
        private const val BLOBS_DIR_NAME = "blobs"
        private const val INDEX_FILE_NAME = "index.enc"
        private const val HEADER_FILE_NAME = "vault_header.json"
        private const val NOMEDIA_NAME = ".nomedia"
        private val BLOB_NAME_REGEX =
            Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\.fcv$")

        fun isValidBlobFileName(name: String): Boolean = BLOB_NAME_REGEX.matches(name)
    }

    private fun saveIndex(
        masterKey: ByteArray,
        index: VaultIndex,
        vaultId: String = VaultKeyManager.PRIMARY_VAULT_ID
    ) {
        val jsonBytes = serializeIndex(index).toString().toByteArray(Charsets.UTF_8)
        try {
            ChunkedVaultCrypto.encryptBytes(jsonBytes, indexFileFor(vaultId), masterKey)
        } finally {
            Arrays.fill(jsonBytes, 0.toByte())
        }
    }

    private fun serializeIndex(index: VaultIndex): JSONObject {
        val foldersArray = JSONArray()
        for (folder in index.folders) {
            foldersArray.put(
                JSONObject().apply {
                    put("id", folder.id)
                    if (folder.parentId != null) put("parentId", folder.parentId)
                    put("name", folder.name)
                    put("createdAt", folder.createdAt)
                }
            )
        }

        val itemsArray = JSONArray()
        for (item in index.items) {
            itemsArray.put(
                JSONObject().apply {
                    put("id", item.id)
                    if (item.folderId != null) put("folderId", item.folderId)
                    put("name", item.name)
                    put("mimeType", item.mimeType)
                    put("mediaType", item.mediaType.name)
                    put("sizeBytes", item.sizeBytes)
                    if (item.durationMs != null) put("durationMs", item.durationMs)
                    put("blobFileName", item.blobFileName)
                    put("createdAt", item.createdAt)
                    if (item.isFavorite) put("isFavorite", true)
                }
            )
        }

        return JSONObject().apply {
            put("version", 1)
            put("folders", foldersArray)
            put("items", itemsArray)
        }
    }

    private fun parseIndex(json: JSONObject): VaultIndex {
        val folders = mutableListOf<VaultFolder>()
        val foldersArray = json.optJSONArray("folders") ?: JSONArray()
        for (i in 0 until foldersArray.length()) {
            val obj = foldersArray.getJSONObject(i)
            folders += VaultFolder(
                id = obj.getString("id"),
                parentId = obj.optString("parentId").takeIf { it.isNotEmpty() },
                name = obj.getString("name"),
                createdAt = obj.optLong("createdAt", 0L)
            )
        }

        val items = mutableListOf<VaultItem>()
        val itemsArray = json.optJSONArray("items") ?: JSONArray()
        for (i in 0 until itemsArray.length()) {
            val obj = itemsArray.getJSONObject(i)
            val mediaTypeName = obj.optString("mediaType", VaultMediaType.OTHER.name)
            val mediaType = runCatching { VaultMediaType.valueOf(mediaTypeName) }
                .getOrDefault(VaultMediaType.OTHER)
            val blobFileName = obj.getString("blobFileName")
            require(isValidBlobFileName(blobFileName)) { "Indice cifrato non valido: blob non consentito." }
            items += VaultItem(
                id = obj.getString("id"),
                folderId = obj.optString("folderId").takeIf { it.isNotEmpty() },
                name = obj.getString("name"),
                mimeType = obj.optString("mimeType", "application/octet-stream"),
                mediaType = mediaType,
                sizeBytes = obj.optLong("sizeBytes", 0L),
                durationMs = if (obj.has("durationMs")) obj.optLong("durationMs") else null,
                blobFileName = blobFileName,
                createdAt = obj.optLong("createdAt", 0L),
                isFavorite = obj.optBoolean("isFavorite", false)
            )
        }

        return VaultIndex(folders = folders, items = items)
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()
    }

    private fun extractDurationMs(uri: Uri): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun guessMimeFromName(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase()) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "ogg", "opus" -> "audio/ogg"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "pdf" -> "application/pdf"
            "txt", "md" -> "text/plain"
            else -> "application/octet-stream"
        }
    }
}
