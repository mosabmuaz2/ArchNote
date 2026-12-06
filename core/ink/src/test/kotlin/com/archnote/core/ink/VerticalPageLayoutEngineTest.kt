package com.archnote.core.ink

import com.archnote.core.model.WorldUnits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VerticalPageLayoutEngineTest {

    @Test
    fun `computes exact cumulative page Y offsets and horizontal centering for mixed widths`() {
        val pages = listOf(
            VerticalPageSpec("p0", 0, widthUnits = 2100f, heightUnits = 2970f),
            VerticalPageSpec("p1", 1, widthUnits = 3150f, heightUnits = 2970f), // +50% right margin
            VerticalPageSpec("p2", 2, widthUnits = 2100f, heightUnits = 1500f),
        )
        val layout = VerticalStackLayout.build(pages, pageGapUnits = 80f)

        assertEquals(3150f, layout.maxWidthUnits, 0.01f)
        assertEquals(2970f + 80f + 2970f + 80f + 1500f, layout.totalHeightUnits, 0.01f)

        val f0 = layout.frameAt(0)!!
        val f1 = layout.frameAt(1)!!
        val f2 = layout.frameAt(2)!!

        // Narrower pages centered inside maxWidthUnits (3150 - 2100) / 2 = 525
        assertEquals(525f, f0.leftUnits, 0.01f)
        assertEquals(0f, f0.topUnits, 0.01f)

        assertEquals(0f, f1.leftUnits, 0.01f)
        assertEquals(2970f + 80f, f1.topUnits, 0.01f)

        assertEquals(525f, f2.leftUnits, 0.01f)
        assertEquals(2970f + 80f + 2970f + 80f, f2.topUnits, 0.01f)
    }

    @Test
    fun `visiblePageRange culls to visible plus adjacent plus-minus 1 pages`() {
        val pages = List(10) { idx ->
            VerticalPageSpec("p$idx", idx, widthUnits = WorldUnits.A4_WIDTH_UNITS, heightUnits = WorldUnits.A4_HEIGHT_UNITS)
        }
        val layout = VerticalStackLayout.build(pages, pageGapUnits = 80f)
        val scale = 0.5f // 1 page = 1485 px tall
        val viewportHeight = 1600f

        // Scrolled so page 4 starts cleanly at viewport top (y = 0)
        val panY = layout.computeScrollPanYForPage(pageIndex = 4, scale = scale, topMarginPx = 0f)
        val visible = layout.visiblePageRange(viewportHeightPx = viewportHeight, scale = scale, panY = panY, overscanPages = 1)
        val dominant = layout.dominantPageIndex(viewportHeightPx = viewportHeight, scale = scale, panY = panY)

        assertEquals(4, dominant)
        assertEquals(3, visible.first)
        assertTrue("End of visible range should be 5 or 6, got ${visible.last}", visible.last in 5..6)
    }

    @Test
    fun `hitTestScreenPoint maps touch and stylus coordinates accurately to target page and local 0_1mm coords`() {
        val pages = List(4) { idx ->
            VerticalPageSpec("page-$idx", idx, widthUnits = 2100f, heightUnits = 2970f)
        }
        val layout = VerticalStackLayout.build(pages, pageGapUnits = 80f)
        val pxPerUnit = 1.0f
        val panX = 120f
        val panY = -5000f

        for (zoom in listOf(0.25f, 1.0f, 2.5f, 5.0f)) {
            val targetPageIdx = 2
            val localX = 845.5f
            val localY = 1234.25f
            val tx = layout.pageViewportTransform(targetPageIdx, panX, panY, pxPerUnit, zoom)
            assertNotNull(tx)
            val screenPt = tx!!.worldToScreen(localX, localY)

            val hit = layout.hitTestScreenPoint(
                screenX = screenPt.x,
                screenY = screenPt.y,
                panX = panX,
                panY = panY,
                pxPerUnit = pxPerUnit,
                zoom = zoom,
            )
            assertNotNull(hit)
            assertEquals("page-$targetPageIdx", hit!!.pageId)
            assertEquals(targetPageIdx, hit.pageIndex)
            assertEquals(localX, hit.localWorldPoint.x, 0.05f)
            assertEquals(localY, hit.localWorldPoint.y, 0.05f)
        }
    }
}
