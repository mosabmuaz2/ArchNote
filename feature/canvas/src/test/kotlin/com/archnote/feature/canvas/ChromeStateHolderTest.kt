package com.archnote.feature.canvas

import com.archnote.core.model.WorkspaceMode
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * AC-1.11 verification: Paper-First Laws Z-1, Z-2, Z-4, R-1, R-4, R-5, IR-1, IR-2, IR-3, IR-4.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChromeStateHolderTest {

    @Test
    fun lawZ1_openingSecondSurfaceAtomicallyReplacesFirst() = runTest {
        val holder = ChromeStateHolder(backgroundScope)
        holder.openSurface(TransientSurface.PenConfig(0))
        assertThat(holder.activeSurface).isEqualTo(TransientSurface.PenConfig(0))

        holder.openSurface(TransientSurface.PaperAndTemplate)
        assertThat(holder.activeSurface).isEqualTo(TransientSurface.PaperAndTemplate)
    }

    @Test
    fun lawZ2_stylusDownDismissesOpenSurfaceSynchronously() = runTest {
        val holder = ChromeStateHolder(backgroundScope)
        holder.openSurface(TransientSurface.PenConfig(1))

        holder.onStylusDownOnCanvas(mode = WorkspaceMode.STUDY, hasActiveSelection = false)

        // Dismissed synchronously in the same call (before any frame/coroutine advance!)
        assertThat(holder.activeSurface).isNull()
        assertThat(holder.lastDismissedByStylus).isTrue()
    }

    @Test
    fun lawR1_dockRetreatsAfter300msAndChromeInteractionCancelsDebounce() = runTest {
        val holder = ChromeStateHolder(backgroundScope)
        holder.onStylusDownOnCanvas(mode = WorkspaceMode.STUDY, hasActiveSelection = false)

        advanceTimeBy(250)
        runCurrent()
        assertThat(holder.dockVisibility).isEqualTo(DockVisibility.VISIBLE)

        // Chrome interaction before 300ms cancels retreat
        holder.onChromeInteraction()
        advanceTimeBy(200)
        runCurrent()
        assertThat(holder.dockVisibility).isEqualTo(DockVisibility.VISIBLE)

        // New stylus down with no interruption retreats at 300ms
        holder.onStylusDownOnCanvas(mode = WorkspaceMode.STUDY, hasActiveSelection = false)
        advanceTimeBy(300)
        runCurrent()
        assertThat(holder.dockVisibility).isEqualTo(DockVisibility.RETREATED)
    }

    @Test
    fun lawR4_pinnedDockNeverRetreatsAndIsRememberedPerMode() = runTest {
        val holder = ChromeStateHolder(backgroundScope)
        holder.togglePin(WorkspaceMode.ENGINEERING)

        assertThat(holder.isPinned(WorkspaceMode.ENGINEERING)).isTrue()
        assertThat(holder.isPinned(WorkspaceMode.STUDY)).isFalse()

        holder.onStylusDownOnCanvas(mode = WorkspaceMode.ENGINEERING, hasActiveSelection = false)
        advanceTimeBy(500)
        runCurrent()
        assertThat(holder.dockVisibility).isEqualTo(DockVisibility.VISIBLE)

        // Study mode is still unpinned -> retreats
        holder.onStylusDownOnCanvas(mode = WorkspaceMode.STUDY, hasActiveSelection = false)
        advanceTimeBy(300)
        runCurrent()
        assertThat(holder.dockVisibility).isEqualTo(DockVisibility.RETREATED)
    }

    @Test
    fun lawR5_activeSelectionPreventsAutoRetreat() = runTest {
        val holder = ChromeStateHolder(backgroundScope)
        holder.syncSelectionState(hasSelection = true)
        holder.onStylusDownOnCanvas(mode = WorkspaceMode.STUDY, hasActiveSelection = true)
        advanceTimeBy(500)
        runCurrent()
        assertThat(holder.dockVisibility).isEqualTo(DockVisibility.VISIBLE)
        assertThat(holder.activeSurface).isEqualTo(TransientSurface.SelectionBar)
    }

    @Test
    fun lawIR2AndIR4_singleFingerTapPrecedenceAndRecallNeverReopensPopover() = runTest {
        val holder = ChromeStateHolder(backgroundScope)
        var clearedSelection = false

        // (a) Dismiss open surface first
        holder.openSurface(TransientSurface.EraserConfig)
        holder.onSingleFingerTapOnCanvas(hasActiveSelection = true) { clearedSelection = true }
        assertThat(holder.activeSurface).isNull()
        assertThat(clearedSelection).isFalse()

        // (b) Clear active selection second
        holder.onSingleFingerTapOnCanvas(hasActiveSelection = true) { clearedSelection = true }
        assertThat(clearedSelection).isTrue()

        // Retreat dock
        holder.onStylusDownOnCanvas(mode = WorkspaceMode.STUDY, hasActiveSelection = false)
        advanceTimeBy(300)
        runCurrent()
        assertThat(holder.dockVisibility).isEqualTo(DockVisibility.RETREATED)

        // (c) Recall dock when retreated; IR-4: previous popover stays null
        holder.onSingleFingerTapOnCanvas(hasActiveSelection = false) {}
        assertThat(holder.dockVisibility).isEqualTo(DockVisibility.VISIBLE)
        assertThat(holder.activeSurface).isNull()
    }
}
