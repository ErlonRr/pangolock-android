package com.localvault.encryptedfiles.data

import org.junit.Assert.assertEquals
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
}
