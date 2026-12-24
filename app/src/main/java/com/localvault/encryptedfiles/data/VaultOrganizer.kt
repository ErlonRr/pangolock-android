package com.localvault.encryptedfiles.data

enum class VaultSortOrder(val label: String) {
    DATE_DESC("Più recenti"),
    NAME_ASC("Nome A-Z"),
    SIZE_DESC("Dimensione"),
    TYPE("Tipo")
}

/**
 * Pure JVM sorting, moving, and bulk deletion helpers for [VaultIndex].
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
}
