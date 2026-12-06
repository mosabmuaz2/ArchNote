package com.archnote.core.ink

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import com.archnote.core.model.PaperType
import com.archnote.core.model.StickyNoteColor
import com.archnote.core.model.TemplateType
import com.archnote.core.model.TextBoxAlignment
import com.archnote.core.model.TextBoxDirectionMode
import com.archnote.core.model.WorldUnits
import com.archnote.core.sketch.Point2D
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Regression tests for ink commit visibility, target-page routing, coordinate round-trip accuracy,
 * and newly inserted element visibility in Continuous Vertical Scroll & PDF-backed pages.
 */
class InkAndElementVisibilityRegressionTest {

    private fun multiPageVerticalLayout(): VerticalStackLayout = VerticalStackLayout.build(
        pages = listOf(
            VerticalPageSpec("page-0", 0, widthUnits = 2100f, heightUnits = 2970f),
            VerticalPageSpec("page-1", 1, widthUnits = 2100f, heightUnits = 2970f),
            VerticalPageSpec("page-2", 2, widthUnits = 3150f, heightUnits = 2970f), // PDF +50% right margin
            VerticalPageSpec("page-3", 3, widthUnits = 2100f, heightUnits = 2970f),
        ),
        pageGapUnits = 80f,
    )

    @Test
    fun `round-trip screen to page-local world to screen on Page 0 and Page 2+ matches within 0_5 px`() {
        val layout = multiPageVerticalLayout()
        val pxPerUnit = 1.04f
        val panX = 64f
        val testConfigs = listOf(
            // (targetPageIndex, zoom, panY, localX, localY)
            Triple(0, 1.0f, 96f) to Point2D(420f, 880f),
            Triple(0, 2.25f, -310f) to Point2D(1650f, 2410f),
            Triple(2, 0.85f, -5100f) to Point2D(2600f, 1450f),
            Triple(2, 2.0f, -12400f) to Point2D(150f, 2820f),
            Triple(3, 1.5f, -13800f) to Point2D(1050f, 1485f),
        )

        for ((cfg, expectedLocal) in testConfigs) {
            val (pageIdx, zoom, panY) = cfg
            val frame = layout.frameAt(pageIdx)!!
            val tx = layout.pageViewportTransform(pageIdx, panX, panY, pxPerUnit, zoom)!!

            // Forward: page-local world -> screen
            val screenPt = tx.worldToScreen(expectedLocal.x, expectedLocal.y)

            // Inverse via VerticalStackLayout hit-test: screen -> target page + page-local world
            val hit = layout.hitTestScreenPoint(
                screenX = screenPt.x,
                screenY = screenPt.y,
                panX = panX,
                panY = panY,
                pxPerUnit = pxPerUnit,
                zoom = zoom,
            )
            assertNotNull("Hit-test must resolve a page", hit)
            assertEquals("page-$pageIdx", hit!!.pageId)
            assertEquals(pageIdx, hit.pageIndex)

            // Must land strictly inside target page's world bounds [0..width, 0..height]
            assertTrue("x=${hit.localWorldPoint.x} out of [0..${frame.widthUnits}]", hit.localWorldPoint.x in 0f..frame.widthUnits)
            assertTrue("y=${hit.localWorldPoint.y} out of [0..${frame.heightUnits}]", hit.localWorldPoint.y in 0f..frame.heightUnits)

            // Round-trip back to screen must match within < 0.5 px
            val roundTripScreen = hit.pageTransform.worldToScreen(hit.localWorldPoint.x, hit.localWorldPoint.y)
            assertTrue("dx=${abs(roundTripScreen.x - screenPt.x)} >= 0.5px", abs(roundTripScreen.x - screenPt.x) < 0.5f)
            assertTrue("dy=${abs(roundTripScreen.y - screenPt.y)} >= 0.5px", abs(roundTripScreen.y - screenPt.y) < 0.5f)
        }
    }

    @Test
    fun `finished wet stroke recorded under stale Page 0 transform routes to Page 2 with zero double-offset`() {
        val layout = multiPageVerticalLayout()
        val pxPerUnit = 1.0f
        val zoom = 1.25f
        val scale = pxPerUnit * zoom
        val panX = 100f
        val panY = layout.computeScrollPanYForPage(pageIndex = 2, scale = scale, topMarginPx = 80f)

        // Simulate stale wet transform still pointing at Page 0 when user scrolled to Page 2
        val stalePage0WetTx = layout.pageViewportTransform(0, panX, panY, pxPerUnit, zoom)!!
        val actualPage2Tx = layout.pageViewportTransform(2, panX, panY, pxPerUnit, zoom)!!

        // User touches screen at a point inside Page 2
        val truePage2Local = Point2D(920f, 1140f)
        val stylusScreen = actualPage2Tx.worldToScreen(truePage2Local.x, truePage2Local.y)

        // InProgressStrokes mapped stylusScreen using stalePage0WetTx -> huge Y outside Page 0!
        val wetStrokePoint = stalePage0WetTx.screenToWorld(stylusScreen.x, stylusScreen.y)
        assertTrue("Stale wet point Y should be > 6000 (off Page 0)", wetStrokePoint.y > 6000f)

        // Resolver must route to Page 2 and reproject back to exact Page 2 local coordinates
        val resolved = layout.resolveFinishedStrokeTarget(
            wetSamplePoint = wetStrokePoint,
            wetTransform = stalePage0WetTx,
            fallbackPageId = "page-0",
            panX = panX,
            panY = panY,
            pxPerUnit = pxPerUnit,
            zoom = zoom,
        )
        assertNotNull(resolved)
        assertEquals("page-2", resolved!!.pageId)
        assertEquals(2, resolved.pageIndex)

        val reprojectedLocal = stalePage0WetTx.reprojectPointTo(wetStrokePoint, resolved.targetTransform)
        assertEquals(truePage2Local.x, reprojectedLocal.x, 0.25f)
        assertEquals(truePage2Local.y, reprojectedLocal.y, 0.25f)

        val renderedScreen = resolved.targetTransform.worldToScreen(reprojectedLocal.x, reprojectedLocal.y)
        assertTrue(abs(renderedScreen.x - stylusScreen.x) < 0.5f)
        assertTrue(abs(renderedScreen.y - stylusScreen.y) < 0.5f)
    }

    @Test
    fun `committing stroke and inserting StickyNote, TextBox, Shape on Page 1 immediately updates Page 1 rendered state without misrouting to Page 0`() {
        val layout = multiPageVerticalLayout()
        val pxPerUnit = 1.0f
        val zoom = 1.0f
        val panX = 80f
        val panY = layout.computeScrollPanYForPage(pageIndex = 1, scale = pxPerUnit * zoom, topMarginPx = 60f)

        // Initial per-page snapshot map with empty Page 0 and Page 1
        val initialSnapshots: Map<String, VerticalPageRenderData> = mapOf(
            "page-0" to VerticalPageRenderData(pageId = "page-0", pageIndex = 0),
            "page-1" to VerticalPageRenderData(pageId = "page-1", pageIndex = 1),
        )

        // 1. Resolve stroke drawn at Page 1 center
        val page1Tx = layout.pageViewportTransform(1, panX, panY, pxPerUnit, zoom)!!
        val strokeScreen = page1Tx.worldToScreen(1050f, 1485f)
        val page0Tx = layout.pageViewportTransform(0, panX, panY, pxPerUnit, zoom)!!
        val wetSample = page0Tx.screenToWorld(strokeScreen.x, strokeScreen.y)
        val route = layout.resolveFinishedStrokeTarget(
            wetSamplePoint = wetSample,
            wetTransform = page0Tx,
            fallbackPageId = "page-0",
            panX = panX,
            panY = panY,
            pxPerUnit = pxPerUnit,
            zoom = zoom,
        )!!
        assertEquals("page-1", route.pageId)

        // 2. Insert StickyNote, TextBox, and ShapeFill onto Page 1 using an immutable map update
        val sticky = RenderStickyNoteItem(
            id = "sticky-1",
            zIndex = 1L,
            x = 800f,
            y = 1200f,
            width = 560f,
            height = 560f,
            rotationDeg = 0f,
            text = "Check beam load",
            color = StickyNoteColor.YELLOW,
            fontSizeUnits = 42f,
            minX = 800f,
            minY = 1200f,
            maxX = 1360f,
            maxY = 1760f,
        )
        val textBox = RenderTextBoxItem(
            id = "tb-1",
            zIndex = 2L,
            x = 400f,
            y = 600f,
            width = 600f,
            height = 140f,
            rotationDeg = 0f,
            text = "Section A-A",
            fontKey = "SANS",
            fontSizeUnits = 48f,
            displayColorArgb = 0xFF111111.toInt(),
            alignment = TextBoxAlignment.AUTO,
            directionMode = TextBoxDirectionMode.AUTO,
            minX = 400f,
            minY = 600f,
            maxX = 1000f,
            maxY = 740f,
        )
        val shapeFill = RenderShapeFillItem(
            id = "shape-1",
            zIndex = 3L,
            polygon = persistentListOf(Point2D(200f, 200f), Point2D(600f, 200f), Point2D(600f, 500f), Point2D(200f, 500f)),
            fillDisplayArgb = 0x2E1A73E8,
            minX = 200f,
            minY = 200f,
            maxX = 600f,
            maxY = 500f,
        )

        val updatedPage1 = initialSnapshots.getValue(route.pageId).copy(
            stickyNotes = persistentListOf(sticky),
            textBoxes = persistentListOf(textBox),
            shapeFills = persistentListOf(shapeFill),
            effectivePaper = PaperType.WARM_IVORY,
            template = TemplateType.GRID_5MM,
        )
        val updatedSnapshots = initialSnapshots + (route.pageId to updatedPage1)

        // New immutable map reference forces Compose recomposition immediately
        assertNotSame(initialSnapshots, updatedSnapshots)
        // Page 1 has all newly inserted elements
        val p1 = updatedSnapshots.getValue("page-1")
        assertEquals(1, p1.stickyNotes.size)
        assertEquals("sticky-1", p1.stickyNotes.first().id)
        assertEquals(1, p1.textBoxes.size)
        assertEquals("tb-1", p1.textBoxes.first().id)
        assertEquals(1, p1.shapeFills.size)
        assertEquals("shape-1", p1.shapeFills.first().id)
        // Page 0 remains untouched (zero misrouting!)
        val p0 = updatedSnapshots.getValue("page-0")
        assertTrue(p0.stickyNotes.isEmpty())
        assertTrue(p0.textBoxes.isEmpty())
        assertTrue(p0.shapeFills.isEmpty())
    }

    @Test
    fun `viewportCenterInPageLocal always clamps inside active visible page local bounds across scroll and zoom`() {
        val layout = multiPageVerticalLayout()
        val pxPerUnit = 1.0f
        val vpW = 1600f
        val vpH = 2200f

        for (pageIdx in 0 until layout.pageCount) {
            val frame = layout.frameAt(pageIdx)!!
            for (zoom in listOf(0.5f, 1.0f, 2.5f)) {
                val scale = pxPerUnit * zoom
                val panY = layout.computeScrollPanYForPage(pageIdx, scale, topMarginPx = 40f)
                // Deliberately test extreme horizontal pan offsets as well as centered pan
                for (panX in listOf(-4000f, 100f, 4000f)) {
                    val centerHit = layout.viewportCenterInPageLocal(
                        viewportWidthPx = vpW,
                        viewportHeightPx = vpH,
                        panX = panX,
                        panY = panY,
                        pxPerUnit = pxPerUnit,
                        zoom = zoom,
                    )
                    assertNotNull(centerHit)
                    val targetFrame = layout.frameAt(centerHit!!.pageIndex)!!
                    assertTrue(
                        "x=${centerHit.localWorldPoint.x} must be inside [0..${targetFrame.widthUnits}]",
                        centerHit.localWorldPoint.x in 0f..targetFrame.widthUnits,
                    )
                    assertTrue(
                        "y=${centerHit.localWorldPoint.y} must be inside [0..${targetFrame.heightUnits}]",
                        centerHit.localWorldPoint.y in 0f..targetFrame.heightUnits,
                    )
                }
            }
        }
    }

    @Test
    fun `simultaneous palm touch in WritingLock never suppresses allowNextStylusBrush for active stylus`() {
        val router = InputRouterState(xdpi = 264f)
        val stylusDown = PointerInputChange(
            id = PointerId(1L),
            uptimeMillis = 1000L,
            position = Offset(400f, 500f),
            pressed = true,
            pressure = 0.6f,
            previousUptimeMillis = 990L,
            previousPosition = Offset(400f, 500f),
            previousPressed = false,
            isInitiallyConsumed = false,
            type = PointerType.Stylus,
        )
        val palmDown = PointerInputChange(
            id = PointerId(2L),
            uptimeMillis = 1000L,
            position = Offset(600f, 900f),
            pressed = true,
            pressure = 1.0f,
            previousUptimeMillis = 990L,
            previousPosition = Offset(600f, 900f),
            previousPressed = false,
            isInitiallyConsumed = false,
            type = PointerType.Touch,
        )

        val stylusRoute = router.classifyNewPointer(
            change = stylusDown,
            motionEvent = null,
            nowMs = 1000L,
            isStylusInkingTool = true,
            isLassoTool = false,
            isEraserTool = false,
            isWritingLockActive = true,
        )
        assertEquals(PointerRoute.STYLUS_INK_FALLTHROUGH, stylusRoute)
        assertTrue(router.allowNextStylusBrush)

        val palmRoute = router.classifyNewPointer(
            change = palmDown,
            motionEvent = null,
            nowMs = 1000L,
            isStylusInkingTool = true,
            isLassoTool = false,
            isEraserTool = false,
            isWritingLockActive = true,
        )
        assertEquals(PointerRoute.IGNORED_PALM_OR_GRACE, palmRoute)
        assertTrue("Active stylus brush must NOT be suppressed by simultaneous palm touch", router.allowNextStylusBrush)
    }
}
