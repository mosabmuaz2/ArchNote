package com.archnote.feature.canvas

import androidx.compose.runtime.Immutable
import com.archnote.core.model.PersistedOpenTab
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

@Immutable
data class OpenNotebookTab(
    val notebookId: String,
    val title: String,
    val subjectColorArgb: Int = 0xFF33598C.toInt(),
    val activePageIndex: Int = 0,
    val activePageId: String? = null,
    val cameraZoom: Float = 1.0f,
    val cameraPanX: Float = 0f,
    val cameraPanY: Float = 0f,
    val hasSavedCameraPose: Boolean = false,
    val lastAccessedSeq: Long = 0L,
)

@Immutable
data class NotebookTabsState(
    val tabs: ImmutableList<OpenNotebookTab> = persistentListOf(),
    val activeNotebookId: String? = null,
) {
    val activeTab: OpenNotebookTab?
        get() = tabs.firstOrNull { it.notebookId == activeNotebookId }
}

data class CloseTabResult(
    val state: NotebookTabsState,
    val nextActiveNotebookId: String?,
    val shouldReturnToLibrary: Boolean,
)

/**
 * Pure, JVM-testable GoodNotes-style Multi-Tab Notebook state manager (PROJECT_SPEC Phase 5 §1).
 *
 * - Supports up to [MAX_OPEN_TABS] (8) simultaneously open notebooks.
 * - Preserves each tab's active page index, page ID, and [CameraState] (zoom, panX, panY) across switches.
 * - Evicts the least-recently-used non-active tab prompt-free when opening a 9th notebook.
 * - Closing the active tab smoothly activates a neighbor tab, or signals return to Library if it was the last tab.
 */
class NotebookTabManager(
    private val maxOpenTabs: Int = MAX_OPEN_TABS,
) {
    private var accessCounter: Long = 0L
    var state: NotebookTabsState = NotebookTabsState()
        private set

    fun restore(
        restoredTabs: List<OpenNotebookTab>,
        activeNotebookId: String?,
    ): NotebookTabsState {
        val unique = restoredTabs
            .distinctBy { it.notebookId }
            .take(maxOpenTabs)
            .map { tab ->
                accessCounter++
                tab.copy(lastAccessedSeq = accessCounter)
            }
        val resolvedActive = when {
            activeNotebookId != null && unique.any { it.notebookId == activeNotebookId } -> activeNotebookId
            unique.isNotEmpty() -> unique.first().notebookId
            else -> null
        }
        state = NotebookTabsState(
            tabs = unique.toImmutableList(),
            activeNotebookId = resolvedActive,
        )
        return state
    }

    fun openOrSelectTab(
        notebookId: String,
        title: String,
        subjectColorArgb: Int = 0xFF33598C.toInt(),
        initialPageIndex: Int = 0,
        initialPageId: String? = null,
    ): NotebookTabsState {
        accessCounter++
        val existingIdx = state.tabs.indexOfFirst { it.notebookId == notebookId }
        val updatedTabs = if (existingIdx >= 0) {
            state.tabs.mapIndexed { idx, tab ->
                if (idx == existingIdx) {
                    tab.copy(
                        title = title,
                        subjectColorArgb = subjectColorArgb,
                        lastAccessedSeq = accessCounter,
                    )
                } else {
                    tab
                }
            }
        } else {
            val baseList = state.tabs.toMutableList()
            if (baseList.size >= maxOpenTabs) {
                // Evict least-recently-used tab (preferring non-active)
                val evictCandidate = baseList
                    .filter { it.notebookId != state.activeNotebookId }
                    .minByOrNull { it.lastAccessedSeq }
                    ?: baseList.minByOrNull { it.lastAccessedSeq }
                if (evictCandidate != null) {
                    baseList.remove(evictCandidate)
                }
            }
            baseList.add(
                OpenNotebookTab(
                    notebookId = notebookId,
                    title = title,
                    subjectColorArgb = subjectColorArgb,
                    activePageIndex = initialPageIndex,
                    activePageId = initialPageId,
                    lastAccessedSeq = accessCounter,
                ),
            )
            baseList
        }

        state = NotebookTabsState(
            tabs = updatedTabs.toImmutableList(),
            activeNotebookId = notebookId,
        )
        return state
    }

    fun saveViewportState(
        notebookId: String,
        pageIndex: Int,
        pageId: String?,
        cameraZoom: Float,
        cameraPanX: Float,
        cameraPanY: Float,
    ): NotebookTabsState {
        val idx = state.tabs.indexOfFirst { it.notebookId == notebookId }
        if (idx < 0) return state
        val updated = state.tabs.mapIndexed { i, tab ->
            if (i == idx) {
                tab.copy(
                    activePageIndex = pageIndex.coerceAtLeast(0),
                    activePageId = pageId ?: tab.activePageId,
                    cameraZoom = cameraZoom,
                    cameraPanX = cameraPanX,
                    cameraPanY = cameraPanY,
                    hasSavedCameraPose = true,
                )
            } else {
                tab
            }
        }
        state = state.copy(tabs = updated.toImmutableList())
        return state
    }

    fun updateTabTitle(notebookId: String, title: String): NotebookTabsState {
        val updated = state.tabs.map { tab ->
            if (tab.notebookId == notebookId) tab.copy(title = title) else tab
        }
        state = state.copy(tabs = updated.toImmutableList())
        return state
    }

    fun closeTab(notebookId: String): CloseTabResult {
        val idx = state.tabs.indexOfFirst { it.notebookId == notebookId }
        if (idx < 0) {
            return CloseTabResult(
                state = state,
                nextActiveNotebookId = state.activeNotebookId,
                shouldReturnToLibrary = state.tabs.isEmpty(),
            )
        }

        val remaining = state.tabs.filterNot { it.notebookId == notebookId }
        if (remaining.isEmpty()) {
            state = NotebookTabsState(
                tabs = persistentListOf(),
                activeNotebookId = null,
            )
            return CloseTabResult(
                state = state,
                nextActiveNotebookId = null,
                shouldReturnToLibrary = true,
            )
        }

        val wasActive = state.activeNotebookId == notebookId
        val nextActive = if (wasActive) {
            // Smoothly activate right neighbor if available, otherwise left neighbor
            val neighborIdx = idx.coerceAtMost(remaining.lastIndex)
            remaining[neighborIdx].notebookId
        } else {
            state.activeNotebookId
        }

        accessCounter++
        val updatedRemaining = remaining.map { tab ->
            if (tab.notebookId == nextActive) tab.copy(lastAccessedSeq = accessCounter) else tab
        }

        state = NotebookTabsState(
            tabs = updatedRemaining.toImmutableList(),
            activeNotebookId = nextActive,
        )
        return CloseTabResult(
            state = state,
            nextActiveNotebookId = nextActive,
            shouldReturnToLibrary = false,
        )
    }

    fun getTab(notebookId: String): OpenNotebookTab? =
        state.tabs.firstOrNull { it.notebookId == notebookId }

    fun toPersistedTabs(): List<PersistedOpenTab> = state.tabs.mapIndexed { idx, tab ->
        PersistedOpenTab(
            notebookId = tab.notebookId,
            position = idx,
            lastPageId = tab.activePageId,
            lastScrollY = tab.cameraPanY,
            lastZoom = tab.cameraZoom,
        )
    }

    companion object {
        const val MAX_OPEN_TABS = 8
    }
}
