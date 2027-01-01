package com.localvault.pangolock.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TreeImportPlannerTest {

    @Test
    fun buildPlan_nestedFoldersAndMedia_preservesHierarchyAndOrder() {
        val tree = mapOf(
            "root" to listOf(
                ExternalTreeNode("sub_video", "Video", "vnd.android.document/directory", true),
                ExternalTreeNode("sub_audio", "Audio", "vnd.android.document/directory", true),
                ExternalTreeNode("root_photo", "copertina.jpg", "image/jpeg", false)
            ),
            "sub_video" to listOf(
                ExternalTreeNode("sub_deep", "2026", "vnd.android.document/directory", true),
                ExternalTreeNode("vid1", "mare.mp4", "video/mp4", false)
            ),
            "sub_deep" to listOf(
                ExternalTreeNode("vid2", "montagna.mkv", "video/x-matroska", false),
                ExternalTreeNode("empty_sub", "Vuota", "vnd.android.document/directory", true)
            ),
            "sub_audio" to listOf(
                ExternalTreeNode("aud1", "traccia1.mp3", "audio/mpeg", false),
                ExternalTreeNode("aud2", "nota.m4a", "audio/mp4", false)
            ),
            "empty_sub" to emptyList()
        )

        val plan = TreeImportPlanner.buildPlan(
            rootDocId = "root",
            rootName = "Vacanze",
            listChildren = { docId -> tree[docId].orEmpty() }
        )

        assertEquals(5, plan.folders.size)
        val byKey = plan.folders.associateBy { it.tempKey }
        assertNull(byKey["root"]?.parentTempKey)
        assertEquals("Vacanze", byKey["root"]?.name)
        assertEquals("root", byKey["sub_video"]?.parentTempKey)
        assertEquals("root", byKey["sub_audio"]?.parentTempKey)
        assertEquals("sub_video", byKey["sub_deep"]?.parentTempKey)
        assertEquals("sub_deep", byKey["empty_sub"]?.parentTempKey)

        // Parent folders always appear before their children so vault IDs resolve in one pass.
        val order = plan.folders.map { it.tempKey }
        assert(order.indexOf("root") < order.indexOf("sub_video"))
        assert(order.indexOf("sub_video") < order.indexOf("sub_deep"))
        assert(order.indexOf("sub_deep") < order.indexOf("empty_sub"))

        assertEquals(5, plan.files.size)
        assertEquals(
            setOf("copertina.jpg", "mare.mp4", "montagna.mkv", "traccia1.mp3", "nota.m4a"),
            plan.files.map { it.name }.toSet()
        )
        val vid2 = plan.files.first { it.name == "montagna.mkv" }
        assertEquals("sub_deep", vid2.folderTempKey)
    }

    @Test
    fun buildPlan_skipsNomediaAndBlankNames() {
        val tree = mapOf(
            "root" to listOf(
                ExternalTreeNode("nm", ".nomedia", "application/octet-stream", false),
                ExternalTreeNode("nm_upper", ".NOMEDIA", "application/octet-stream", false),
                ExternalTreeNode("blank", "   ", "text/plain", false),
                ExternalTreeNode("ok", "clip.mp4", "video/mp4", false)
            )
        )

        val plan = TreeImportPlanner.buildPlan(
            rootDocId = "root",
            rootName = "Test",
            listChildren = { tree[it].orEmpty() }
        )

        assertEquals(1, plan.files.size)
        assertEquals("clip.mp4", plan.files.first().name)
    }

    @Test
    fun buildPlan_handlesCyclicDirectoryLinksSafely() {
        val tree = mapOf(
            "root" to listOf(
                ExternalTreeNode("a", "A", "vnd.android.document/directory", true),
                ExternalTreeNode("f1", "file1.mp3", "audio/mpeg", false)
            ),
            "a" to listOf(
                ExternalTreeNode("root", "BackToRoot", "vnd.android.document/directory", true),
                ExternalTreeNode("a", "Self", "vnd.android.document/directory", true),
                ExternalTreeNode("f2", "file2.mp4", "video/mp4", false)
            )
        )

        val plan = TreeImportPlanner.buildPlan(
            rootDocId = "root",
            rootName = "Root",
            listChildren = { tree[it].orEmpty() }
        )

        assertEquals(2, plan.folders.size)
        assertEquals(2, plan.files.size)
    }

    @Test
    fun pruneEmptyFoldersBottomUp_deletesAllWhenEmpty() {
        val folders = listOf(
            PlannedFolder("root", null, "Root"),
            PlannedFolder("sub", "root", "Sub"),
            PlannedFolder("deep", "sub", "Deep")
        )
        val remaining = mutableMapOf(
            "root" to mutableListOf("sub"),
            "sub" to mutableListOf("deep"),
            "deep" to mutableListOf<String>()
        )
        val deletedOrder = mutableListOf<String>()

        val count = TreeImportPlanner.pruneEmptyFoldersBottomUp(
            foldersParentFirst = folders,
            listChildren = { id ->
                remaining[id].orEmpty().map { childId ->
                    ExternalTreeNode(childId, childId, "vnd.android.document/directory", true)
                }
            },
            deleteFolder = { id ->
                deletedOrder += id
                remaining.values.forEach { it.remove(id) }
                true
            }
        )

        assertEquals(3, count)
        assertEquals(listOf("deep", "sub", "root"), deletedOrder)
    }

    @Test
    fun pruneEmptyFoldersBottomUp_keepsFolderAndAncestorsWithRemainingFiles() {
        val folders = listOf(
            PlannedFolder("root", null, "Root"),
            PlannedFolder("empty_sibling", "root", "Empty"),
            PlannedFolder("busy_sub", "root", "Busy")
        )
        val remaining = mutableMapOf(
            "root" to mutableListOf("empty_sibling", "busy_sub"),
            "empty_sibling" to mutableListOf<String>(),
            "busy_sub" to mutableListOf("failed_file.mp4")
        )
        val deleted = mutableListOf<String>()

        val count = TreeImportPlanner.pruneEmptyFoldersBottomUp(
            foldersParentFirst = folders,
            listChildren = { id ->
                remaining[id].orEmpty().map { childId ->
                    ExternalTreeNode(childId, childId, "video/mp4", false)
                }
            },
            deleteFolder = { id ->
                deleted += id
                remaining.values.forEach { it.remove(id) }
                true
            }
        )

        assertEquals(1, count)
        assertEquals(listOf("empty_sibling"), deleted)
    }
}
