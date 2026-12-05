package com.archnote.feature.canvas

import com.archnote.core.model.ActiveTool
import com.archnote.core.model.BrushKind
import com.archnote.core.model.DinFinelinerWidths
import com.archnote.core.model.GraphiteHardness
import com.archnote.core.model.LineStyle
import com.archnote.core.model.PenSlot
import com.archnote.core.model.WorkspaceMode
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/**
 * Pure, deterministic state reducer for the 3 favorite pen slots in each [WorkspaceMode].
 *
 * Guarantees:
 * - There are ALWAYS exactly 3 slots indexed `[0, 1, 2]` — never dropped, never deduplicated.
 * - Mutating a slot updates ONLY that `slotIndex` in-place while preserving `id`, `mode`, `slotIndex`,
 *   and leaving the other 2 slots untouched.
 * - Editing a slot keeps `activeTool` locked to that slot and never resets to Slot 0.
 */
object PenSlotStateReducer {
    const val SLOT_COUNT: Int = 3

    fun activeToolForSlot(slotIndex: Int): ActiveTool = when (slotIndex) {
        0 -> ActiveTool.PEN_SLOT_0
        1 -> ActiveTool.PEN_SLOT_1
        else -> ActiveTool.PEN_SLOT_2
    }

    fun slotIndexForTool(tool: ActiveTool): Int? = when (tool) {
        ActiveTool.PEN_SLOT_0 -> 0
        ActiveTool.PEN_SLOT_1 -> 1
        ActiveTool.PEN_SLOT_2 -> 2
        else -> null
    }

    fun defaultSizeFor(kind: BrushKind): Float = when (kind) {
        BrushKind.FOUNTAIN -> 6.0f
        BrushKind.BALLPOINT -> 5.0f
        BrushKind.FINELINER -> DinFinelinerWidths.DEFAULT_UNITS
        BrushKind.GRAPHITE -> 5.0f
        BrushKind.HIGHLIGHTER -> 60.0f
    }

    fun defaultSlotsFor(mode: WorkspaceMode): ImmutableList<PenSlot> = when (mode) {
        WorkspaceMode.STUDY -> listOf(
            PenSlot(
                id = "slot_study_0",
                mode = WorkspaceMode.STUDY,
                slotIndex = 0,
                brushKind = BrushKind.FOUNTAIN,
                colorArgb = 0xFF1C1C1E.toInt(),
                sizeUnits = 6.0f,
                lineStyle = LineStyle.SOLID,
                graphiteHardness = null,
            ),
            PenSlot(
                id = "slot_study_1",
                mode = WorkspaceMode.STUDY,
                slotIndex = 1,
                brushKind = BrushKind.BALLPOINT,
                colorArgb = 0xFF2449A8.toInt(),
                sizeUnits = 5.0f,
                lineStyle = LineStyle.SOLID,
                graphiteHardness = null,
            ),
            PenSlot(
                id = "slot_study_2",
                mode = WorkspaceMode.STUDY,
                slotIndex = 2,
                brushKind = BrushKind.FOUNTAIN,
                colorArgb = 0xFFC62828.toInt(),
                sizeUnits = 5.0f,
                lineStyle = LineStyle.SOLID,
                graphiteHardness = null,
            ),
        )
        WorkspaceMode.ENGINEERING -> listOf(
            PenSlot(
                id = "slot_eng_0",
                mode = WorkspaceMode.ENGINEERING,
                slotIndex = 0,
                brushKind = BrushKind.FINELINER,
                colorArgb = 0xFF1C1C1E.toInt(),
                sizeUnits = 2.5f,
                lineStyle = LineStyle.SOLID,
                graphiteHardness = null,
            ),
            PenSlot(
                id = "slot_eng_1",
                mode = WorkspaceMode.ENGINEERING,
                slotIndex = 1,
                brushKind = BrushKind.FINELINER,
                colorArgb = 0xFF1C1C1E.toInt(),
                sizeUnits = 5.0f,
                lineStyle = LineStyle.SOLID,
                graphiteHardness = null,
            ),
            PenSlot(
                id = "slot_eng_2",
                mode = WorkspaceMode.ENGINEERING,
                slotIndex = 2,
                brushKind = BrushKind.GRAPHITE,
                colorArgb = GraphiteHardness.HB.defaultColorArgb,
                sizeUnits = 5.0f,
                lineStyle = LineStyle.SOLID,
                graphiteHardness = GraphiteHardness.HB,
            ),
        )
    }.toImmutableList()

    /**
     * Merges persisted [slots] onto the 3 canonical default slots for [mode] by `slotIndex`,
     * guaranteeing an immutable 3-slot list `[0, 1, 2]` with zero dropped or duplicated slots.
     */
    fun normalize(mode: WorkspaceMode, slots: List<PenSlot>): ImmutableList<PenSlot> {
        val defaults = defaultSlotsFor(mode)
        val byIndex = HashMap<Int, PenSlot>(SLOT_COUNT)
        for (slot in slots) {
            if (slot.slotIndex in 0 until SLOT_COUNT) {
                byIndex[slot.slotIndex] = slot
            }
        }
        return List(SLOT_COUNT) { idx ->
            byIndex[idx]?.copy(slotIndex = idx, mode = mode) ?: defaults[idx]
        }.toImmutableList()
    }

    /**
     * Mutates ONLY the slot at [slotIndex] in-place, returning the updated 3-slot list and the
     * modified [PenSlot] for persistence.
     */
    fun updateSlotInPlace(
        mode: WorkspaceMode,
        currentSlots: List<PenSlot>,
        slotIndex: Int,
        brushKind: BrushKind? = null,
        colorArgb: Int? = null,
        sizeUnits: Float? = null,
        lineStyle: LineStyle? = null,
        graphiteHardness: GraphiteHardness? = null,
    ): Pair<ImmutableList<PenSlot>, PenSlot> {
        val normalized = normalize(mode, currentSlots)
        val safeIndex = slotIndex.coerceIn(0, SLOT_COUNT - 1)
        val existing = normalized[safeIndex]

        val nextKind = brushKind ?: existing.brushKind
        val nextSize = when {
            sizeUnits != null -> sizeUnits
            brushKind != null && brushKind != existing.brushKind -> defaultSizeFor(brushKind)
            else -> existing.sizeUnits
        }
        val nextHardness = when {
            nextKind != BrushKind.GRAPHITE -> null
            graphiteHardness != null -> graphiteHardness
            existing.graphiteHardness != null -> existing.graphiteHardness
            else -> GraphiteHardness.HB
        }
        val nextColor = when {
            colorArgb != null -> colorArgb
            graphiteHardness != null -> graphiteHardness.defaultColorArgb
            brushKind == BrushKind.GRAPHITE && existing.brushKind != BrushKind.GRAPHITE ->
                GraphiteHardness.HB.defaultColorArgb
            else -> existing.colorArgb
        }
        val nextLineStyle = if (nextKind == BrushKind.BALLPOINT || nextKind == BrushKind.FINELINER) {
            lineStyle ?: existing.lineStyle
        } else {
            LineStyle.SOLID
        }

        val updated = existing.copy(
            slotIndex = safeIndex,
            mode = mode,
            brushKind = nextKind,
            colorArgb = nextColor,
            sizeUnits = nextSize,
            lineStyle = nextLineStyle,
            graphiteHardness = nextHardness,
        )

        val nextList = normalized.mapIndexed { idx, slot ->
            if (idx == safeIndex) updated else slot
        }.toImmutableList()

        return nextList to updated
    }
}
