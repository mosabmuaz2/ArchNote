package com.archnote.core.domain

/**
 * Linear undo/redo snapshot history stack (PROJECT_SPEC §4.9, Ink skill pattern).
 * Stores lightweight immutable PageContent references — zero bitmap allocations.
 */
class PageHistory(
    private val maxHistorySize: Int = 100,
) {
    private val snapshots = ArrayList<PageContent>()
    private var index = -1

    val current: PageContent
        get() = snapshots.getOrElse(index) { PageContent() }

    val canUndo: Boolean get() = index > 0
    val canRedo: Boolean get() = index in 0 until snapshots.lastIndex
    val size: Int get() = snapshots.size

    fun seed(initial: PageContent) {
        snapshots.clear()
        snapshots.add(initial)
        index = 0
    }

    fun push(next: PageContent): PageContent {
        if (index < 0) {
            seed(next)
            return next
        }
        if (index < snapshots.lastIndex) {
            snapshots.subList(index + 1, snapshots.size).clear()
        }
        snapshots.add(next)
        index++
        while (snapshots.size > maxHistorySize) {
            snapshots.removeAt(0)
            index--
        }
        return next
    }

    fun undo(): PageContent? {
        if (!canUndo) return null
        index--
        return snapshots[index]
    }

    fun redo(): PageContent? {
        if (!canRedo) return null
        index++
        return snapshots[index]
    }
}
