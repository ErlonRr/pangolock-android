package com.localvault.pangolock.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class VaultOrganizerTest {

    private val folderA = VaultFolder("fA", null, "Alpha", 100L)
    private val folderB = VaultFolder("fB", "fA", "Beta", 200L)

    private val item1 = VaultItem("i1", null, "zebra.mp4", "video/mp4", VaultMediaType.VIDEO, 500L, 1000L, "11111111-1111-1111-1111-111111111111.fcv", 300L)
    private val item2 = VaultItem("i2", "fA", "apple.jpg", "image/jpeg", VaultMediaType.IMAGE, 2000L, null, "22222222-2222-2222-2222-222222222222.fcv", 100L)
    private val item3 = VaultItem("i3", "fA", "beta.mp3", "audio/mpeg", VaultMediaType.AUDIO, 1200L, 3000L, "33333333-3333-3333-3333-333333333333.fcv", 200L)
    private val item4 = VaultItem("i4", null, "doc.pdf", "application/pdf", VaultMediaType.DOCUMENT, 300L, null, "44444444-4444-4444-4444-444444444444.fcv", 400L)

    private val sampleIndex = VaultIndex(
        folders = listOf(folderA, folderB),
        items = listOf(item1, item2, item3, item4)
    )

    @Test
    fun sortItems_allFourOrders_workCorrectly() {
        assertEquals(
            listOf("i4", "i1", "i3", "i2"),
            VaultOrganizer.sortItems(sampleIndex.items, VaultSortOrder.DATE_DESC).map { it.id }
        )
        assertEquals(
            listOf("i2", "i3", "i4", "i1"),
            VaultOrganizer.sortItems(sampleIndex.items, VaultSortOrder.NAME_ASC).map { it.id }
        )
        assertEquals(
            listOf("i2", "i3", "i1", "i4"),
            VaultOrganizer.sortItems(sampleIndex.items, VaultSortOrder.SIZE_DESC).map { it.id }
        )
        assertEquals(
            listOf("i1", "i3", "i2", "i4"),
            VaultOrganizer.sortItems(sampleIndex.items, VaultSortOrder.TYPE).map { it.id }
        )
    }

    @Test
    fun moveItems_toSubfolderAndRoot_andRejectInvalidTarget() {
        val movedToB = VaultOrganizer.moveItems(sampleIndex, setOf("i1", "i2"), "fB")
        val byId = movedToB.items.associateBy { it.id }
        assertEquals("fB", byId["i1"]?.folderId)
        assertEquals("fB", byId["i2"]?.folderId)
        assertEquals("fA", byId["i3"]?.folderId)

        val movedToRoot = VaultOrganizer.moveItems(movedToB, setOf("i1"), null)
        assertEquals(null, movedToRoot.items.first { it.id == "i1" }.folderId)

        assertThrows(IllegalArgumentException::class.java) {
            VaultOrganizer.moveItems(sampleIndex, setOf("i1"), "non_existent")
        }
    }

    @Test
    fun deleteItems_removesSelectedAndReturnsThem() {
        val (updated, removed) = VaultOrganizer.deleteItems(sampleIndex, setOf("i2", "i4"))
        assertEquals(setOf("i2", "i4"), removed.map { it.id }.toSet())
        assertEquals(setOf("i1", "i3"), updated.items.map { it.id }.toSet())
    }

    @Test
    fun collectSubtreeFolderIds_nestedAndCycleSafe() {
        val f1 = VaultFolder("f1", "f3", "One", 1L)
        val f2 = VaultFolder("f2", "f1", "Two", 2L)
        val f3 = VaultFolder("f3", "f2", "Three", 3L)
        val other = VaultFolder("other", null, "Other", 4L)
        assertEquals(
            setOf("f1", "f2", "f3"),
            VaultOrganizer.collectSubtreeFolderIds(listOf(f1, f2, f3, other), "f1")
        )
    }

    @Test
    fun computeRecursiveFolderStats_aggregatesNestedSizesAndCounts() {
        val fRoot = VaultFolder("r", null, "Trips", 1L)
        val fSub = VaultFolder("s", "r", "Day 1", 2L)
        val nestedItem = item1.copy(id = "ni", folderId = "s", sizeBytes = 700L)
        val stats = VaultOrganizer.computeRecursiveFolderStats(
            folders = listOf(fRoot, fSub),
            items = listOf(item2.copy(folderId = "r", sizeBytes = 2000L), nestedItem)
        )
        assertEquals(FolderStats(directChildCount = 2, recursiveItemCount = 2, recursiveBytes = 2700L), stats["r"])
        assertEquals(FolderStats(directChildCount = 1, recursiveItemCount = 1, recursiveBytes = 700L), stats["s"])
    }

    @Test
    fun buildHierarchicalFolderTree_distinguishesDuplicateNames() {
        val work = VaultFolder("w", null, "Work", 1L)
        val personal = VaultFolder("p", null, "Personal", 2L)
        val work2025 = VaultFolder("w25", "w", "2025", 3L)
        val personal2025 = VaultFolder("p25", "p", "2025", 4L)
        val tree = VaultOrganizer.buildHierarchicalFolderTree(listOf(work, personal, work2025, personal2025))
        assertEquals(
            listOf("Personal", "Personal / 2025", "Work", "Work / 2025"),
            tree.map { it.fullPath }
        )
        assertEquals(listOf(0, 1, 0, 1), tree.map { it.depth })
    }

    @Test
    fun buildRelativeFolderPath_computesSubfolderSegments() {
        val root = VaultFolder("r", null, "Trips", 1L)
        val day1 = VaultFolder("d1", "r", "Italy", 2L)
        val beach = VaultFolder("b", "d1", "Beach", 3L)
        val folders = listOf(root, day1, beach)
        assertNull(VaultOrganizer.buildRelativeFolderPath(folders, "r", "r"))
        assertEquals("Italy / Beach", VaultOrganizer.buildRelativeFolderPath(folders, "b", "r"))
        assertEquals("Trips / Italy / Beach", VaultOrganizer.buildRelativeFolderPath(folders, "b", null))
    }
}
