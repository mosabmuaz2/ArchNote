package com.archnote.feature.canvas

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NotebookTabManagerTest {

    @Test
    fun preservesPerTabPageIndexAndCameraStateAcrossSwitches() {
        val manager = NotebookTabManager()

        manager.openOrSelectTab("nb-1", "Statik")
        manager.saveViewportState(
            notebookId = "nb-1",
            pageIndex = 3,
            pageId = "page-1-3",
            cameraZoom = 1.85f,
            cameraPanX = -120f,
            cameraPanY = -340f,
        )

        manager.openOrSelectTab("nb-2", "Baustoffkunde")
        manager.saveViewportState(
            notebookId = "nb-2",
            pageIndex = 1,
            pageId = "page-2-1",
            cameraZoom = 1.15f,
            cameraPanX = 24f,
            cameraPanY = -40f,
        )

        // Switch back to nb-1 and verify exact page + camera pose survived
        manager.openOrSelectTab("nb-1", "Statik")
        val nb1 = manager.getTab("nb-1")!!
        val nb2 = manager.getTab("nb-2")!!
        assertThat(manager.state.activeNotebookId).isEqualTo("nb-1")
        assertThat(nb1.activePageIndex).isEqualTo(3)
        assertThat(nb1.activePageId).isEqualTo("page-1-3")
        assertThat(nb1.cameraZoom).isWithin(1e-4f).of(1.85f)
        assertThat(nb1.cameraPanX).isWithin(1e-4f).of(-120f)
        assertThat(nb1.cameraPanY).isWithin(1e-4f).of(-340f)

        assertThat(nb2.activePageIndex).isEqualTo(1)
        assertThat(nb2.cameraZoom).isWithin(1e-4f).of(1.15f)
    }

    @Test
    fun closingActiveTabActivatesNeighbor_closingLastTabReturnsToLibrary() {
        val manager = NotebookTabManager()
        manager.openOrSelectTab("nb-1", "Note 1")
        manager.openOrSelectTab("nb-2", "Note 2")
        manager.openOrSelectTab("nb-3", "Note 3")

        // Active is nb-3 (last); closing it activates left neighbor nb-2
        val res1 = manager.closeTab("nb-3")
        assertThat(res1.shouldReturnToLibrary).isFalse()
        assertThat(res1.nextActiveNotebookId).isEqualTo("nb-2")
        assertThat(res1.state.tabs.map { it.notebookId }).containsExactly("nb-1", "nb-2").inOrder()

        // Switch to nb-1 (first) and close it -> activates right neighbor nb-2
        manager.openOrSelectTab("nb-1", "Note 1")
        val res2 = manager.closeTab("nb-1")
        assertThat(res2.shouldReturnToLibrary).isFalse()
        assertThat(res2.nextActiveNotebookId).isEqualTo("nb-2")

        // Close the final tab nb-2 -> signals return to Library safely
        val res3 = manager.closeTab("nb-2")
        assertThat(res3.shouldReturnToLibrary).isTrue()
        assertThat(res3.nextActiveNotebookId).isNull()
        assertThat(res3.state.tabs).isEmpty()
    }

    @Test
    fun openingNinthTabEvictsLeastRecentlyUsedTab() {
        val manager = NotebookTabManager(maxOpenTabs = 8)
        for (i in 1..8) {
            manager.openOrSelectTab("nb-$i", "Note $i")
        }
        // Touch nb-1 so nb-2 becomes the LRU tab
        manager.openOrSelectTab("nb-1", "Note 1")

        // Open 9th tab -> nb-2 should be evicted
        val after9th = manager.openOrSelectTab("nb-9", "Note 9")
        assertThat(after9th.tabs).hasSize(8)
        assertThat(after9th.activeNotebookId).isEqualTo("nb-9")
        assertThat(after9th.tabs.map { it.notebookId }).doesNotContain("nb-2")
        assertThat(after9th.tabs.map { it.notebookId }).contains("nb-1")
        assertThat(after9th.tabs.map { it.notebookId }).contains("nb-9")
    }
}
