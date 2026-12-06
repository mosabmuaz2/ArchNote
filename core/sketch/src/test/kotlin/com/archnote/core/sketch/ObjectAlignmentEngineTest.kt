package com.archnote.core.sketch

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ObjectAlignmentEngineTest {

    @Test
    fun snapsToPageCenter_whenAlignObjectsEnabled() {
        // Page is 2100 x 2970 -> center is (1050, 1485)
        // Dragged box is 200 x 100, placed with center at (1058, 1479) -> within 18u threshold
        val dragged = AlignmentRect(left = 958f, top = 1429f, right = 1158f, bottom = 1529f)
        val result = ObjectAlignmentEngine.computeSnap(
            draggedRect = dragged,
            neighborRects = emptyList(),
            pageWidth = 2100f,
            pageHeight = 2970f,
            enabled = true,
        )
        assertThat(result.snappedDx).isWithin(0.01f).of(-8f)
        assertThat(result.snappedDy).isWithin(0.01f).of(6f)
        assertThat(result.guides).hasSize(2)
        assertThat(result.guides.any { it.isVertical && it.position == 1050f }).isTrue()
        assertThat(result.guides.any { !it.isVertical && it.position == 1485f }).isTrue()
    }

    @Test
    fun snapsToNeighborEdges_whenAlignObjectsEnabled() {
        val neighbor = AlignmentRect(left = 200f, top = 300f, right = 600f, bottom = 500f)
        // Dragged box left edge at 210 (within 18u of neighbor.left = 200), top at 512 (within 18u of neighbor.bottom = 500)
        val dragged = AlignmentRect(left = 210f, top = 512f, right = 450f, bottom = 712f)
        val result = ObjectAlignmentEngine.computeSnap(
            draggedRect = dragged,
            neighborRects = listOf(neighbor),
            pageWidth = 2100f,
            pageHeight = 2970f,
            enabled = true,
        )
        assertThat(result.snappedDx).isWithin(0.01f).of(-10f)
        assertThat(result.snappedDy).isWithin(0.01f).of(-12f)
        assertThat(result.guides).hasSize(2)
        assertThat(result.guides.any { it.isVertical && it.position == 200f }).isTrue()
        assertThat(result.guides.any { !it.isVertical && it.position == 500f }).isTrue()
    }

    @Test
    fun doesNotSnap_whenAlignObjectsDisabled() {
        val neighbor = AlignmentRect(left = 200f, top = 300f, right = 600f, bottom = 500f)
        val dragged = AlignmentRect(left = 202f, top = 303f, right = 450f, bottom = 503f)
        val result = ObjectAlignmentEngine.computeSnap(
            draggedRect = dragged,
            neighborRects = listOf(neighbor),
            pageWidth = 2100f,
            pageHeight = 2970f,
            enabled = false,
        )
        assertThat(result.snappedDx).isEqualTo(0f)
        assertThat(result.snappedDy).isEqualTo(0f)
        assertThat(result.guides).isEmpty()
    }

    @Test
    fun doesNotSnap_whenOutsideThreshold() {
        val neighbor = AlignmentRect(left = 200f, top = 300f, right = 600f, bottom = 500f)
        val dragged = AlignmentRect(left = 100f, top = 800f, right = 150f, bottom = 900f)
        val result = ObjectAlignmentEngine.computeSnap(
            draggedRect = dragged,
            neighborRects = listOf(neighbor),
            pageWidth = 2100f,
            pageHeight = 2970f,
            enabled = true,
            thresholdUnits = 15f,
        )
        assertThat(result.snappedDx).isEqualTo(0f)
        assertThat(result.snappedDy).isEqualTo(0f)
        assertThat(result.guides).isEmpty()
    }
}
