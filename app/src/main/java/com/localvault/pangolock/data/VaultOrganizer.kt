package com.localvault.pangolock.data

enum class VaultSortOrder(val label: String) {
    DATE_DESC("Più recenti"),
    NAME_ASC("Nome A-Z"),
    SIZE_DESC("Dimensione"),
    TYPE("Tipo")
}

data class FolderTreeNode(
    val folder: VaultFolder,
    val depth: Int,
    val fullPath: String
)

data class FolderStats(
    val directChildCount: Int,
    val recursiveItemCount: Int,
    val recursiveBytes: Long
)

/**
 * Pure JVM sorting, moving, subtree traversal, and bulk deletion helpers for [VaultIndex].
 * All recursive traversals track a visited set to prevent cycles on malformed indices.
 */
object VaultOrganizer {

    fun sortItems(items: List<VaultItem>, order: VaultSortOrder): List<VaultItem> = when (order) {
        VaultSortOrder.DATE_DESC -> items.sortedByDescending { it.createdAt }
        VaultSortOrder.NAME_ASC -> items.sortedBy { it.name.lowercase() }
        VaultSortOrder.SIZE_DESC -> items.sortedByDescending { it.sizeBytes }
        VaultSortOrder.TYPE -> items.sortedWith(
            compareBy<VaultItem> { it.mediaType.ordinal }.thenBy { it.name.lowercase() }
        )
    }

    fun moveItems(
        index: VaultIndex,
        itemIds: Set<String>,
        targetFolderId: String?
    ): VaultIndex {
        require(targetFolderId == null || index.folders.any { it.id == targetFolderId }) {
            "Cartella di destinazione non valida."
        }
        if (itemIds.isEmpty()) return index
        return index.copy(
            items = index.items.map { item ->
                if (item.id in itemIds) item.copy(folderId = targetFolderId) else item
            }
        )
    }

    fun deleteItems(
        index: VaultIndex,
        itemIds: Set<String>
    ): Pair<VaultIndex, List<VaultItem>> {
        if (itemIds.isEmpty()) return index to emptyList()
        val removed = index.items.filter { it.id in itemIds }
        val remaining = index.items.filterNot { it.id in itemIds }
        return index.copy(items = remaining) to removed
    }

    fun collectSubtreeFolderIds(
        folders: List<VaultFolder>,
        rootFolderId: String
    ): Set<String> {
        val childrenByParent = folders.groupBy { it.parentId }
        val result = linkedSetOf<String>()
        val stack = ArrayDeque<String>()
        stack.addLast(rootFolderId)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (!result.add(current)) continue
            childrenByParent[current]?.forEach { child ->
                if (child.id !in result) {
                    stack.addLast(child.id)
                }
            }
        }
        return result
    }

    fun computeRecursiveFolderStats(
        folders: List<VaultFolder>,
        items: List<VaultItem>
    ): Map<String, FolderStats> {
        val childrenByParent = folders.groupBy { it.parentId }
        val directItemsByFolder = items.groupBy { it.folderId }
        val result = mutableMapOf<String, FolderStats>()
        for (folder in folders) {
            val directSubCount = childrenByParent[folder.id]?.size ?: 0
            val directItemCount = directItemsByFolder[folder.id]?.size ?: 0
            val subtreeIds = collectSubtreeFolderIds(folders, folder.id)
            var recCount = 0
            var recBytes = 0L
            for (fid in subtreeIds) {
                val fItems = directItemsByFolder[fid] ?: continue
                recCount += fItems.size
                for (it in fItems) {
                    recBytes += it.sizeBytes.coerceAtLeast(0L)
                }
            }
            result[folder.id] = FolderStats(
                directChildCount = directSubCount + directItemCount,
                recursiveItemCount = recCount,
                recursiveBytes = recBytes
            )
        }
        return result
    }

    fun buildHierarchicalFolderTree(folders: List<VaultFolder>): List<FolderTreeNode> {
        val folderIds = folders.mapTo(mutableSetOf()) { it.id }
        val childrenByParent = folders.groupBy { parent ->
            // Treat orphaned parents cleanly as root nodes so no folder becomes unreachable.
            if (parent.parentId != null && parent.parentId in folderIds) parent.parentId else null
        }
        val visited = mutableSetOf<String>()
        val result = mutableListOf<FolderTreeNode>()

        fun dfs(parentId: String?, depth: Int, parentPath: String) {
            val children = childrenByParent[parentId]
                ?.sortedBy { it.name.lowercase() }
                .orEmpty()
            for (child in children) {
                if (!visited.add(child.id)) continue
                val fullPath = if (parentPath.isEmpty()) child.name else "$parentPath / ${child.name}"
                result += FolderTreeNode(folder = child, depth = depth, fullPath = fullPath)
                dfs(child.id, depth + 1, fullPath)
            }
        }

        dfs(parentId = null, depth = 0, parentPath = "")

        // Append any folders caught in an isolated cycle so they remain visible.
        if (visited.size < folders.size) {
            for (folder in folders.sortedBy { it.name.lowercase() }) {
                if (visited.add(folder.id)) {
                    result += FolderTreeNode(folder = folder, depth = 0, fullPath = folder.name)
                }
            }
        }
        return result
    }

    fun buildRelativeFolderPath(
        folders: List<VaultFolder>,
        itemFolderId: String?,
        baseFolderId: String?
    ): String? {
        if (itemFolderId == null || itemFolderId == baseFolderId) return null
        val folderMap = folders.associateBy { it.id }
        val segments = ArrayDeque<String>()
        val visited = mutableSetOf<String>()
        var cursor: String? = itemFolderId
        while (cursor != null && cursor != baseFolderId && visited.add(cursor)) {
            val folder = folderMap[cursor] ?: break
            segments.addFirst(folder.name)
            cursor = folder.parentId
        }
        return if (segments.isEmpty()) null else segments.joinToString(" / ")
    }
}
