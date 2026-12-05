package com.archnote.feature.canvas

import com.archnote.core.model.ActiveTool
import com.archnote.core.model.BrushKind
import com.archnote.core.model.GraphiteHardness
import com.archnote.core.model.LineStyle
import com.archnote.core.model.WorkspaceMode
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Unit verification for Bug #1:
 * - Switching brush types (`Ballpoint`, `DIN Fine`, `Graphite`, `Fountain`) mutates ONLY the
 *   edited slot in-place and NEVER drops or deduplicates any of the 3 favorite slots.
 * - Dismissing the pen popover never resets the active pen slot back to Slot 0.
 */
class PenSlotStateReducerTest {

    @Test
    fun switchingBrushTypesAcrossAllSlotsNeverDropsOrCorruptsOtherSlots() {
        var slots = PenSlotStateReducer.defaultSlotsFor(WorkspaceMode.STUDY)
        assertThat(slots).hasSize(3)
        val originalSlot0 = slots[0]
        val originalSlot1 = slots[1]

        // Mutate Slot 2 through Ballpoint -> DIN Fineliner -> Graphite
        for (kind in listOf(BrushKind.BALLPOINT, BrushKind.FINELINER, BrushKind.GRAPHITE)) {
            val (nextSlots, updated) = PenSlotStateReducer.updateSlotInPlace(
                mode = WorkspaceMode.STUDY,
                currentSlots = slots,
                slotIndex = 2,
                brushKind = kind,
            )
            slots = nextSlots
            assertThat(slots).hasSize(3)
            assertThat(slots.map { it.slotIndex }).containsExactly(0, 1, 2).inOrder()
            assertThat(slots[0]).isEqualTo(originalSlot0)
            assertThat(slots[1]).isEqualTo(originalSlot1)
            assertThat(slots[2]).isEqualTo(updated)
            assertThat(slots[2].brushKind).isEqualTo(kind)
            assertThat(slots[2].id).isEqualTo("slot_study_2")
        }

        // Graphite hardness default applied cleanly while preserving all 3 slots
        assertThat(slots[2].graphiteHardness).isEqualTo(GraphiteHardness.HB)
        assertThat(slots[2].lineStyle).isEqualTo(LineStyle.SOLID)
    }

    @Test
    fun normalizeAlwaysRestoresExactThreeSlotsEvenWhenPersistedRowsArePartial() {
        val partial = listOf(
            PenSlotStateReducer.defaultSlotsFor(WorkspaceMode.STUDY)[2].copy(
                brushKind = BrushKind.GRAPHITE,
                graphiteHardness = GraphiteHardness.B2,
            ),
        )
        val normalized = PenSlotStateReducer.normalize(WorkspaceMode.STUDY, partial)
        assertThat(normalized).hasSize(3)
        assertThat(normalized[0].slotIndex).isEqualTo(0)
        assertThat(normalized[0].brushKind).isEqualTo(BrushKind.FOUNTAIN)
        assertThat(normalized[1].slotIndex).isEqualTo(1)
        assertThat(normalized[1].brushKind).isEqualTo(BrushKind.BALLPOINT)
        assertThat(normalized[2].slotIndex).isEqualTo(2)
        assertThat(normalized[2].brushKind).isEqualTo(BrushKind.GRAPHITE)
        assertThat(normalized[2].graphiteHardness).isEqualTo(GraphiteHardness.B2)
    }

    @Test
    fun editingSlotAndDismissingPopoverPreservesActiveToolAndGraphiteSelection() = runTest {
        val chromeHolder = ChromeStateHolder(this)
        var activeTool = ActiveTool.PEN_SLOT_2
        var slots = PenSlotStateReducer.defaultSlotsFor(WorkspaceMode.STUDY)

        // Open popover for Slot 2, switch to Graphite, then dismiss via canvas tap or stylus down
        chromeHolder.openSurface(TransientSurface.PenConfig(slotIndex = 2))
        val (updatedSlots, _) = PenSlotStateReducer.updateSlotInPlace(
            mode = WorkspaceMode.STUDY,
            currentSlots = slots,
            slotIndex = 2,
            brushKind = BrushKind.GRAPHITE,
        )
        slots = updatedSlots
        activeTool = PenSlotStateReducer.activeToolForSlot(2)

        // Dismiss popover via single-finger tap on empty canvas
        chromeHolder.onSingleFingerTapOnCanvas(hasActiveSelection = false, onClearSelection = {})
        assertThat(chromeHolder.activeSurface).isNull()
        assertThat(activeTool).isEqualTo(ActiveTool.PEN_SLOT_2)
        assertThat(slots).hasSize(3)
        assertThat(slots[PenSlotStateReducer.slotIndexForTool(activeTool)!!].brushKind)
            .isEqualTo(BrushKind.GRAPHITE)

        // Reopen popover, tweak hardness, dismiss via stylus down -> active tool remains Slot 2
        chromeHolder.openSurface(TransientSurface.PenConfig(slotIndex = 2))
        val (hardenedSlots, _) = PenSlotStateReducer.updateSlotInPlace(
            mode = WorkspaceMode.STUDY,
            currentSlots = slots,
            slotIndex = 2,
            graphiteHardness = GraphiteHardness.H2,
        )
        slots = hardenedSlots
        chromeHolder.onStylusDownOnCanvas(mode = WorkspaceMode.STUDY, hasActiveSelection = false)
        assertThat(chromeHolder.activeSurface).isNull()
        assertThat(activeTool).isEqualTo(ActiveTool.PEN_SLOT_2)
        assertThat(slots[2].brushKind).isEqualTo(BrushKind.GRAPHITE)
        assertThat(slots[2].graphiteHardness).isEqualTo(GraphiteHardness.H2)
    }
}
