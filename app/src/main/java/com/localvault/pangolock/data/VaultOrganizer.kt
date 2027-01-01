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
 * Pure JVM sorting, moving, subtree traversal, duplicate pre-grouping, and bulk deletion helpers.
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

    fun moveFolder(
        index: VaultIndex,
        folderId: String,
        targetParentId: String?
    ): VaultIndex {
        require(index.folders.any { it.id == folderId }) { "Cartella non trovata." }
        require(targetParentId == null || index.folders.any { it.id == targetParentId }) {
            "Cartella di destinazione non valida."
        }
        val subtree = collectSubtreeFolderIds(index.folders, folderId)
        require(targetParentId == null || targetParentId !in subtree) {
            "Impossibile spostare una cartella dentro se stessa o una sottocartella."
        }
        return index.copy(
            folders = index.folders.map { folder ->
                if (folder.id == folderId) folder.copy(parentId = targetParentId) else folder
            }
        )
    }

    fun setFavoriteForItems(
        index: VaultIndex,
        itemIds: Set<String>,
        favorite: Boolean
    ): VaultIndex {
        if (itemIds.isEmpty()) return index
        return index.copy(
            items = index.items.map { item ->
                if (item.id in itemIds) item.copy(isFavorite = favorite) else item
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

    fun findSizeDuplicateGroups(items: List<VaultItem>): List<List<VaultItem>> {
        return items
            .filter { it.sizeBytes > 0L }
            .groupBy { it.sizeBytes }
            .values
            .filter { it.size >= 2 }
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

    /**
     * Single-pass O(F + N) bottom-up folder stats computation with cycle guard.
     */
    fun computeRecursiveFolderStats(
        folders: List<VaultFolder>,
        items: List<VaultItem>
    ): Map<String, FolderStats> {
        val childrenByParent = folders.groupBy { it.parentId }
        val directItemsByFolder = items.groupBy { it.folderId }
        val memo = HashMap<String, FolderStats>(folders.size * 2 + 1)
        val inProgress = mutableSetOf<String>()

        fun dfs(folderId: String): FolderStats {
            memo[folderId]?.let { return it }
            if (!inProgress.add(folderId)) {
                return FolderStats(0, 0, 0L)
            }
            val children = childrenByParent[folderId].orEmpty()
            val directItems = directItemsByFolder[folderId].orEmpty()
            var recCount = directItems.size
            var recBytes = 0L
            for (it in directItems) {
                recBytes += it.sizeBytes.coerceAtLeast(0L)
            }
            for (child in children) {
                if (child.id in inProgress) continue
                val childStats = dfs(child.id)
                recCount += childStats.recursiveItemCount
                recBytes += childStats.recursiveBytes
            }
            inProgress.remove(folderId)
            val computed = FolderStats(
                directChildCount = children.size + directItems.size,
                recursiveItemCount = recCount,
                recursiveBytes = recBytes
            )
            memo[folderId] = computed
            return computed
        }

        for (folder in folders) {
            if (folder.id !in memo) {
                dfs(folder.id)
            }
        }
        return memo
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
