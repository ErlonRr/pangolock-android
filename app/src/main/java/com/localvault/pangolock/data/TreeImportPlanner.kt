package com.localvault.pangolock.data

data class ExternalTreeNode(
    val docId: String,
    val name: String,
    val mimeType: String,
    val isDirectory: Boolean
)

data class PlannedFolder(
    val tempKey: String,
    val parentTempKey: String?,
    val name: String
)

data class PlannedFile(
    val docId: String,
    val folderTempKey: String,
    val name: String,
    val mimeType: String
)

data class BulkImportPlan(
    val folders: List<PlannedFolder>,
    val files: List<PlannedFile>
)

enum class TransferKind(val title: String) {
    IMPORT("Cifratura in corso"),
    BACKUP("Backup cifrato"),
    RESTORE("Ripristino caveau"),
    EXPORT("Esportazione in chiaro")
}

data class TransferProgress(
    val kind: TransferKind,
    val processedFiles: Int,
    val totalFiles: Int,
    val bytesTransferred: Long = 0L,
    val totalBytes: Long = 0L,
    val extraLabel: String = "",
    val currentFileName: String = ""
)

data class ImportProgress(
    val processedFiles: Int,
    val totalFiles: Int,
    val createdFolders: Int,
    val currentFileName: String,
    val bytesTransferred: Long = 0L,
    val totalBytes: Long = 0L
)

/**
 * Pure JVM planner that traverses an external directory tree (such as Android SAF
 * DocumentsContract) and produces a flat, parent-first list of folders and files
 * safe against cycles and excessively deep nesting.
 */
object TreeImportPlanner {
    private const val DEFAULT_MAX_DEPTH = 32
    private const val IGNORED_NOMEDIA = ".nomedia"

    fun buildPlan(
        rootDocId: String,
        rootName: String,
        listChildren: (String) -> List<ExternalTreeNode>,
        maxDepth: Int = DEFAULT_MAX_DEPTH
    ): BulkImportPlan {
        val folders = mutableListOf<PlannedFolder>()
        val files = mutableListOf<PlannedFile>()
        val visitedDirIds = mutableSetOf<String>()

        data class QueueEntry(val docId: String, val depth: Int)
        val queue = ArrayDeque<QueueEntry>()

        val safeRootName = rootName.trim().ifEmpty { "Cartella importata" }
        folders += PlannedFolder(tempKey = rootDocId, parentTempKey = null, name = safeRootName)
        visitedDirIds += rootDocId
        queue.addLast(QueueEntry(rootDocId, 0))

        while (queue.isNotEmpty()) {
            val (currentDocId, depth) = queue.removeFirst()
            if (depth >= maxDepth) continue

            val children = listChildren(currentDocId)
            for (child in children) {
                val cleanName = child.name.trim()
                if (cleanName.isEmpty()) continue

                if (child.isDirectory) {
                    if (visitedDirIds.add(child.docId)) {
                        folders += PlannedFolder(
                            tempKey = child.docId,
                            parentTempKey = currentDocId,
                            name = cleanName
                        )
                        queue.addLast(QueueEntry(child.docId, depth + 1))
                    }
                } else {
                    if (cleanName.equals(IGNORED_NOMEDIA, ignoreCase = true)) continue
                    files += PlannedFile(
                        docId = child.docId,
                        folderTempKey = currentDocId,
                        name = cleanName,
                        mimeType = child.mimeType
                    )
                }
            }
        }

        return BulkImportPlan(folders = folders, files = files)
    }

    /**
     * Deletes genuinely empty folders deepest-first after source files have been deleted.
     * Any folder that still contains files, subfolders, .nomedia, or failed items is left intact,
     * along with all of its ancestors.
     */
    fun pruneEmptyFoldersBottomUp(
        foldersParentFirst: List<PlannedFolder>,
        listChildren: (String) -> List<ExternalTreeNode>,
        deleteFolder: (String) -> Boolean
    ): Int {
        var deletedCount = 0
        for (folder in foldersParentFirst.asReversed()) {
            val remaining = listChildren(folder.tempKey)
            if (remaining.isEmpty()) {
                if (deleteFolder(folder.tempKey)) {
                    deletedCount += 1
                }
            }
        }
        return deletedCount
    }
}
