package com.archnote.feature.canvas

import com.archnote.core.model.WorkspaceMode
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Verifies Paper-First Zero-Overlap Law Z-1, Z-2, Z-4 and steady non-flickering Normal Mode
 * chrome (toolbars never auto-hide/retreat when starting or ending strokes).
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
    fun lawZ2_stylusDownDismissesOpenSurfaceSynchronouslyWithoutHidingDock() = runTest {
        val holder = ChromeStateHolder(backgroundScope)
        holder.openSurface(TransientSurface.PenConfig(1))

        holder.onStylusDownOnCanvas(mode = WorkspaceMode.STUDY, hasActiveSelection = false)

        // Popover dismissed synchronously, while dock & top bar remain steady (zero auto-hide flicker!)
        assertThat(holder.activeSurface).isNull()
        assertThat(holder.lastDismissedByStylus).isTrue()
        assertThat(holder.dockVisibility).isEqualTo(DockVisibility.VISIBLE)

        advanceTimeBy(1000)
        runCurrent()
        assertThat(holder.dockVisibility).isEqualTo(DockVisibility.VISIBLE)
    }

    @Test
    fun normalMode_repeatedStylusStrokesNeverFlickerOrRetreatChrome() = runTest {
        val holder = ChromeStateHolder(backgroundScope)

        repeat(5) {
            holder.onStylusDownOnCanvas(mode = WorkspaceMode.STUDY, hasActiveSelection = false)
            advanceTimeBy(500)
            runCurrent()
            assertThat(holder.dockVisibility).isEqualTo(DockVisibility.VISIBLE)
        }
    }

    @Test
    fun lawR5_activeSelectionKeepsSelectionBarAndDockVisible() = runTest {
        val holder = ChromeStateHolder(backgroundScope)
        holder.syncSelectionState(hasSelection = true)
        holder.onStylusDownOnCanvas(mode = WorkspaceMode.STUDY, hasActiveSelection = true)
        advanceTimeBy(500)
        runCurrent()
        assertThat(holder.dockVisibility).isEqualTo(DockVisibility.VISIBLE)
        assertThat(holder.activeSurface).isEqualTo(TransientSurface.SelectionBar)
    }

    @Test
    fun lawIR2_singleFingerTapDismissesSurfaceThenClearsSelectionWithoutFlickeringDock() = runTest {
        val holder = ChromeStateHolder(backgroundScope)
        var clearedSelection = false

        // (a) Dismiss open surface first
        holder.openSurface(TransientSurface.EraserConfig)
        holder.onSingleFingerTapOnCanvas(hasActiveSelection = true) { clearedSelection = true }
        assertThat(holder.activeSurface).isNull()
        assertThat(clearedSelection).isFalse()
        assertThat(holder.dockVisibility).isEqualTo(DockVisibility.VISIBLE)

        // (b) Clear active selection second
        holder.onSingleFingerTapOnCanvas(hasActiveSelection = true) { clearedSelection = true }
        assertThat(clearedSelection).isTrue()
        assertThat(holder.dockVisibility).isEqualTo(DockVisibility.VISIBLE)
    }
}
