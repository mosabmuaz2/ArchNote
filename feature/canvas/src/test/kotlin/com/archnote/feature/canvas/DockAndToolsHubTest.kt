package com.archnote.feature.canvas

import com.archnote.core.model.ActiveTool
import com.archnote.core.model.WorkspaceMode
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Verifies the compact fixed-width "Pens-Only" Floating Dock layout contract and
 * Z-1 single-popover transitions for the unified `Tools` hub.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DockAndToolsHubTest {

    @Test
    fun coreDockToolsStayConstantAndCompactAcrossStudyAndEngineeringModes() {
        val studyTools = DockLayoutSpec.coreToolsFor(WorkspaceMode.STUDY)
        val engineeringTools = DockLayoutSpec.coreToolsFor(WorkspaceMode.ENGINEERING)

        val expected = listOf(
            CoreDockTool.PEN_SLOT_0,
            CoreDockTool.PEN_SLOT_1,
            CoreDockTool.PEN_SLOT_2,
            CoreDockTool.HIGHLIGHTER,
            CoreDockTool.ERASER,
            CoreDockTool.LASSO,
            CoreDockTool.TOOLS_HUB,
        )
        assertThat(studyTools).containsExactlyElementsIn(expected).inOrder()
        assertThat(engineeringTools).containsExactlyElementsIn(expected).inOrder()
        assertThat(studyTools.size).isEqualTo(engineeringTools.size)
        assertThat(studyTools.count { it == CoreDockTool.TOOLS_HUB }).isEqualTo(1)
    }

    @Test
    fun toolsButtonShowsActiveDotBadgeOnlyWhenPersistentSecondaryToolIsActive() {
        val defaultState = EditorChromeUiState(
            activeTool = ActiveTool.PEN_SLOT_0,
            isRulerVisible = false,
        )
        assertThat(DockLayoutSpec.hasActivePersistentToolBadge(defaultState)).isFalse()

        val rulerActiveState = defaultState.copy(isRulerVisible = true)
        assertThat(DockLayoutSpec.hasActivePersistentToolBadge(rulerActiveState)).isTrue()

        val textActiveState = defaultState.copy(activeTool = ActiveTool.TEXT)
        assertThat(DockLayoutSpec.hasActivePersistentToolBadge(textActiveState)).isTrue()

        // ClassWiz calculator opened from inside Tools hub lights up the persistent tool dot badge
        assertThat(DockLayoutSpec.hasActivePersistentToolBadge(defaultState, isClassWizOpen = true)).isTrue()
        assertThat(DockLayoutSpec.hasActivePersistentToolBadge(defaultState, isClassWizOpen = false)).isFalse()
    }

    @Test
    fun selectingSecondaryToolInToolsHubTransitionsAtomicallyUnderLawZ1() = runTest {
        val holder = ChromeStateHolder(backgroundScope)

        // Open Tools Hub
        holder.openSurface(TransientSurface.ToolsHub)
        assertThat(holder.activeSurface).isEqualTo(TransientSurface.ToolsHub)
        assertThat(DockLayoutSpec.isToolsHubOrChildSurface(holder.activeSurface)).isTrue()

        // Selecting Stamps transitions directly into StampPicker without stacking
        holder.openSurface(TransientSurface.StampPicker)
        assertThat(holder.activeSurface).isEqualTo(TransientSurface.StampPicker)
        assertThat(DockLayoutSpec.isToolsHubOrChildSurface(holder.activeSurface)).isTrue()

        // Selecting Triangle Helper replaces StampPicker atomically
        holder.openSurface(TransientSurface.TriangleHelper)
        assertThat(holder.activeSurface).isEqualTo(TransientSurface.TriangleHelper)

        // Selecting Image Insert replaces TriangleHelper atomically
        holder.openSurface(TransientSurface.ImageInsert)
        assertThat(holder.activeSurface).isEqualTo(TransientSurface.ImageInsert)

        // Activating immediate tool (e.g. Text or Magnetic Ruler) dismisses cleanly
        holder.openSurface(TransientSurface.ToolsHub)
        holder.dismissSurface()
        assertThat(holder.activeSurface).isNull()
        assertThat(DockLayoutSpec.isToolsHubOrChildSurface(holder.activeSurface)).isFalse()
    }

    @Test
    fun stylusDownOnCanvasSynchronouslyDismissesToolsHub() = runTest {
        val holder = ChromeStateHolder(backgroundScope)
        holder.openSurface(TransientSurface.ToolsHub)

        holder.onStylusDownOnCanvas(mode = WorkspaceMode.ENGINEERING, hasActiveSelection = false)

        assertThat(holder.activeSurface).isNull()
        assertThat(holder.lastDismissedByStylus).isTrue()
    }
}
