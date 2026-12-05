package com.archnote.core.ink

import androidx.compose.ui.geometry.Offset
import com.archnote.core.model.WorldUnits
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.Rect2D
import com.archnote.core.sketch.SketchGeometry
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Mathematical proofs for the unified Wet/Dry/Eraser/Lasso [PageViewportTransform] pipeline
 * and Lasso coordinate + bounding-box translation.
 */
class PageViewportTransformTest {

    @Test
    fun screenToWorldAndWorldToScreenRoundTripWithinToleranceAcrossPortraitZoomsAndPans() {
        val densitiesXdpi = listOf(220f, 264f, 290f, 320f)
        val zoomLevels = listOf(0.5f, 0.75f, 1.0f, 1.5f, 2.0f, 3.0f, 4.0f)
        val panOffsets = listOf(
            Offset(0f, 0f),
            Offset(180.25f, 96f),
            Offset(-420.5f, -910.75f),
            Offset(640f, 240.5f),
        )
        val screenPoints = listOf(
            Offset(0f, 0f),
            Offset(123.45f, 678.9f),
            Offset(920f, 1472f),
            Offset(1799.5f, 2899.25f),
            Offset(42.1f, 2048.7f),
        )

        for (xdpi in densitiesXdpi) {
            val pxPerUnit = xdpi / 254f
            for (zoom in zoomLevels) {
                for (pan in panOffsets) {
                    val transform = PageViewportTransform(
                        pageLeftPx = pan.x,
                        pageTopPx = pan.y,
                        pxPerUnit = pxPerUnit,
                        zoom = zoom,
                        pageWidthUnits = WorldUnits.A4_WIDTH_UNITS,
                        pageHeightUnits = WorldUnits.A4_HEIGHT_UNITS,
                    )
                    val camera = CameraState(
                        pxPerUnit = pxPerUnit,
                        initialZoom = zoom,
                        initialPanX = pan.x,
                        initialPanY = pan.y,
                    )

                    for (pt in screenPoints) {
                        val world = transform.screenToWorld(pt.x, pt.y)
                        val back = transform.worldToScreen(world.x, world.y)
                        assertThat(back.x).isWithin(0.01f).of(pt.x)
                        assertThat(back.y).isWithin(0.01f).of(pt.y)

                        val camWorld = camera.screenToWorld(pt.x, pt.y)
                        val camBack = camera.worldToScreen(camWorld.x, camWorld.y)
                        assertThat(camBack.x).isWithin(0.01f).of(pt.x)
                        assertThat(camBack.y).isWithin(0.01f).of(pt.y)
                    }
                }
            }
        }
    }

    @Test
    fun wetInkPointerEventToWorldMatrixMatchesDryInkWorldToScreenInverseWithinTolerance() {
        // Centered portrait A4 page on a MagicPad-class tablet (1840x2944 @ 290 xdpi)
        val pxPerUnit = 290f / 254f
        val baseFitted = PageViewportTransform.fitPageToWidth(
            viewportWidth = 1840f,
            viewportHeight = 2944f,
            pxPerUnit = pxPerUnit,
        )

        // Verify symmetric horizontal centering of the portrait page
        assertThat(baseFitted.pageLeftPx).isWithin(0.01f).of(1840f - baseFitted.pageRightPx)

        val testPoints = listOf(
            Offset(baseFitted.pageLeftPx, baseFitted.pageTopPx),
            Offset(baseFitted.pageRightPx, baseFitted.pageBottomPx),
            Offset(920f, 1200f),
            Offset(512.75f, 1875.25f),
            Offset(1320.4f, 640.8f),
        )

        val zooms = listOf(0.5f, 1.0f, 2.0f, 4.0f)
        for (zoom in zooms) {
            val transform = baseFitted.copy(
                zoom = zoom,
                pageLeftPx = (1840f - WorldUnits.A4_WIDTH_UNITS * zoom * pxPerUnit) * 0.5f,
                pageTopPx = 96f - (zoom - 1f) * 200f,
            )
            val wetMatrix = transform.toPointerEventToWorldComposeMatrix()

            for (screenPt in testPoints) {
                // Wet ink converts screen px -> world units via pointerEventToWorldTransform
                val wetWorld = wetMatrix.map(screenPt)
                val expectedWorld = transform.screenToWorld(screenPt.x, screenPt.y)

                assertThat(wetWorld.x).isWithin(0.01f).of(expectedWorld.x)
                assertThat(wetWorld.y).isWithin(0.01f).of(expectedWorld.y)

                // Dry ink maps world units back -> screen px via worldToScreen
                val dryScreen = transform.worldToScreen(wetWorld.x, wetWorld.y)
                assertThat(dryScreen.x).isWithin(0.01f).of(screenPt.x)
                assertThat(dryScreen.y).isWithin(0.01f).of(screenPt.y)
            }
        }
    }

    @Test
    fun ensureInitializedForPageSynchronouslyCentersNewPageViewport() {
        val camera = CameraState(pxPerUnit = 290f / 254f)
        camera.ensureInitializedForPage(
            pageId = "page-1",
            viewportWidth = 1840f,
            viewportHeight = 2944f,
        )
        val firstFitLeft = camera.panX
        val firstFitZoom = camera.zoom

        // User pans far away and zooms in on page-1
        camera.applyPanZoom(
            centroid = Offset(900f, 1200f),
            panDelta = Offset(-600f, -900f),
            zoomFactor = 2.5f,
            viewportWidth = 1840f,
            viewportHeight = 2944f,
            pageWidthUnits = WorldUnits.A4_WIDTH_UNITS,
            pageHeightUnits = WorldUnits.A4_HEIGHT_UNITS,
        )
        assertThat(camera.zoom).isGreaterThan(firstFitZoom)

        // Switching to newly created page-2 synchronously resets to centered fit-to-width bounds
        camera.ensureInitializedForPage(
            pageId = "page-2",
            viewportWidth = 1840f,
            viewportHeight = 2944f,
        )
        assertThat(camera.panX).isWithin(0.01f).of(firstFitLeft)
        assertThat(camera.zoom).isWithin(0.01f).of(firstFitZoom)
    }

    @Test
    fun lassoTranslationUpdatesStrokeCoordinatesAndBoundingBoxesAcrossViewportTransform() {
        val transform = PageViewportTransform.fitPageToWidth(
            viewportWidth = 1840f,
            viewportHeight = 2944f,
            pxPerUnit = 290f / 254f,
        ).copy(zoom = 1.5f)

        // Stroke points in world space (0.1 mm)
        val strokePoints = listOf(
            Point2D(300f, 400f),
            Point2D(400f, 420f),
            Point2D(500f, 480f),
            Point2D(600f, 520f),
        )
        val originalBounds = requireNotNull(SketchGeometry.boundsOf(strokePoints))

        // Lasso polygon drawn around the stroke in screen coordinates, mapped via unified transform
        val lassoScreen = listOf(
            transform.worldToScreen(250f, 350f),
            transform.worldToScreen(650f, 350f),
            transform.worldToScreen(650f, 570f),
            transform.worldToScreen(250f, 570f),
        )
        val lassoWorld = lassoScreen.map { transform.screenToWorld(it.x, it.y) }
        assertThat(SketchGeometry.isStrokeSelectedByLasso(strokePoints, lassoWorld)).isTrue()

        // Drag selection by (+240 px, -120 px) on screen
        val dragStartScreen = transform.worldToScreen(450f, 460f)
        val dragEndScreen = Point2D(dragStartScreen.x + 240f, dragStartScreen.y - 120f)
        val dragStartWorld = transform.screenToWorld(dragStartScreen.x, dragStartScreen.y)
        val dragEndWorld = transform.screenToWorld(dragEndScreen.x, dragEndScreen.y)
        val dxWorld = dragEndWorld.x - dragStartWorld.x
        val dyWorld = dragEndWorld.y - dragStartWorld.y

        // Apply Lasso translation to coordinates and bounding box
        val movedPoints = SketchGeometry.translatePoints(strokePoints, dxWorld, dyWorld)
        val movedBounds = requireNotNull(SketchGeometry.boundsOf(movedPoints))
        val expectedBounds = originalBounds.translated(dxWorld, dyWorld)

        assertThat(movedBounds.left).isWithin(0.01f).of(expectedBounds.left)
        assertThat(movedBounds.top).isWithin(0.01f).of(expectedBounds.top)
        assertThat(movedBounds.right).isWithin(0.01f).of(expectedBounds.right)
        assertThat(movedBounds.bottom).isWithin(0.01f).of(expectedBounds.bottom)

        // Every moved point projects to the exact screen position shifted by (+240 px, -120 px)
        for (i in strokePoints.indices) {
            val oldScreen = transform.worldToScreen(strokePoints[i].x, strokePoints[i].y)
            val newScreen = transform.worldToScreen(movedPoints[i].x, movedPoints[i].y)
            assertThat(newScreen.x).isWithin(0.01f).of(oldScreen.x + 240f)
            assertThat(newScreen.y).isWithin(0.01f).of(oldScreen.y - 120f)
        }

        // Old lasso polygon no longer contains the moved stroke; translated lasso polygon does
        val translatedLassoWorld = SketchGeometry.translatePoints(lassoWorld, dxWorld, dyWorld)
        assertThat(SketchGeometry.isStrokeSelectedByLasso(movedPoints, translatedLassoWorld)).isTrue()
        assertThat(
            Rect2D.unionOf(listOf(movedBounds)),
        ).isEqualTo(movedBounds)
    }

    @Test
    fun viewportClampingAutoCentersHorizontallyWhenPageFitsAndPreventsVoidOverscrollWhenZoomedIn() {
        val viewportW = 1840f
        val viewportH = 2944f
        val pxPerUnit = 290f / 254f

        // 1. Page narrower than viewport -> horizontal pan ALWAYS auto-centers regardless of extreme drag
        val zoomOutScale = 0.55f * pxPerUnit
        val expectedCenteredX = (viewportW - WorldUnits.A4_WIDTH_UNITS * zoomOutScale) * 0.5f
        val draggedFarRight = PageViewportTransform.clampPan(
            panX = 1500f,
            panY = 5000f,
            scale = zoomOutScale,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            pageWidthUnits = WorldUnits.A4_WIDTH_UNITS,
            pageHeightUnits = WorldUnits.A4_HEIGHT_UNITS,
        )
        val draggedFarLeft = PageViewportTransform.clampPan(
            panX = -1500f,
            panY = -5000f,
            scale = zoomOutScale,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            pageWidthUnits = WorldUnits.A4_WIDTH_UNITS,
            pageHeightUnits = WorldUnits.A4_HEIGHT_UNITS,
        )
        assertThat(draggedFarRight.x).isWithin(0.01f).of(expectedCenteredX)
        assertThat(draggedFarLeft.x).isWithin(0.01f).of(expectedCenteredX)
        // Vertically clamped cleanly between top margin and vertical center (zero huge voids!)
        val expectedCenteredY = (viewportH - WorldUnits.A4_HEIGHT_UNITS * zoomOutScale) * 0.5f
        assertThat(draggedFarRight.y).isWithin(0.01f).of(expectedCenteredY)
        assertThat(draggedFarLeft.y).isWithin(0.01f).of(PageViewportTransform.DEFAULT_TOP_MARGIN_PX)

        // 2. Zoomed in wider than viewport -> cannot drag paper far off-screen in either direction
        val zoomInScale = 2.5f * pxPerUnit
        val pageScreenW = WorldUnits.A4_WIDTH_UNITS * zoomInScale
        val pageScreenH = WorldUnits.A4_HEIGHT_UNITS * zoomInScale
        assertThat(pageScreenW).isGreaterThan(viewportW)

        val overscrollTopLeft = PageViewportTransform.clampPan(
            panX = 9999f,
            panY = 9999f,
            scale = zoomInScale,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            pageWidthUnits = WorldUnits.A4_WIDTH_UNITS,
            pageHeightUnits = WorldUnits.A4_HEIGHT_UNITS,
        )
        val overscrollBottomRight = PageViewportTransform.clampPan(
            panX = -9999f,
            panY = -9999f,
            scale = zoomInScale,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            pageWidthUnits = WorldUnits.A4_WIDTH_UNITS,
            pageHeightUnits = WorldUnits.A4_HEIGHT_UNITS,
        )
        assertThat(overscrollTopLeft.x).isWithin(0.01f).of(PageViewportTransform.DEFAULT_ZOOMED_EDGE_PADDING_PX)
        assertThat(overscrollBottomRight.x).isWithin(0.01f)
            .of(viewportW - pageScreenW - PageViewportTransform.DEFAULT_ZOOMED_EDGE_PADDING_PX)
        assertThat(overscrollTopLeft.y).isWithin(0.01f).of(PageViewportTransform.DEFAULT_TOP_MARGIN_PX)
        assertThat(overscrollBottomRight.y).isWithin(0.01f)
            .of(viewportH - pageScreenH - PageViewportTransform.DEFAULT_BOTTOM_MARGIN_PX)
    }

    @Test
    fun cameraStatePreservesZoomAndPanAcrossSamePageReentryAndPerPageSwitches() {
        val camera = CameraState(pxPerUnit = 290f / 254f)
        camera.ensureInitializedForPage(
            pageId = "page-1",
            viewportWidth = 1840f,
            viewportHeight = 2944f,
        )
        camera.applyPanZoom(
            centroid = Offset(920f, 1200f),
            panDelta = Offset(-120f, -240f),
            zoomFactor = 2.0f,
            viewportWidth = 1840f,
            viewportHeight = 2944f,
            pageWidthUnits = WorldUnits.A4_WIDTH_UNITS,
            pageHeightUnits = WorldUnits.A4_HEIGHT_UNITS,
        )
        val savedZoom = camera.zoom
        val savedPanX = camera.panX
        val savedPanY = camera.panY

        // Returning from SettingsScreen calls ensureInitializedForPage for same page-1 -> exact pose preserved
        camera.ensureInitializedForPage(
            pageId = "page-1",
            viewportWidth = 1840f,
            viewportHeight = 2944f,
        )
        assertThat(camera.zoom).isWithin(0.001f).of(savedZoom)
        assertThat(camera.panX).isWithin(0.01f).of(savedPanX)
        assertThat(camera.panY).isWithin(0.01f).of(savedPanY)

        // Switching to page-2 initializes centered, then switching back to page-1 restores saved pose
        camera.ensureInitializedForPage("page-2", 1840f, 2944f)
        assertThat(camera.zoom).isLessThan(savedZoom)
        camera.ensureInitializedForPage("page-1", 1840f, 2944f)
        assertThat(camera.zoom).isWithin(0.001f).of(savedZoom)
        assertThat(camera.panX).isWithin(0.01f).of(savedPanX)
        assertThat(camera.panY).isWithin(0.01f).of(savedPanY)
    }

    @Test
    fun focalPointZoomInvarianceHoldsWithin001PxAcross05xTo50xAndZoomLock() {
        val viewportW = 1840f
        val viewportH = 2944f
        val camera = CameraState(pxPerUnit = 290f / 254f)
        camera.ensureInitializedForPage("page-zoom", viewportW, viewportH)

        // Sweep from fit zoom (~0.73x) up to 5.0x and back down to 0.5x across multiple focal points
        val focalPoints = listOf(
            Offset(420f, 680f),
            Offset(920f, 1472f),
            Offset(1380f, 2100f),
        )
        val zoomFactors = listOf(1.25f, 1.35f, 1.40f, 1.50f, 1.30f, 0.70f, 0.65f, 0.60f, 0.50f)

        camera.beginGesture()
        for (focal in focalPoints) {
            for (factor in zoomFactors) {
                val prevCentroid = focal
                val newCentroid = Offset(focal.x + 12f, focal.y - 8f)
                val worldUnderPrevCentroid = camera.screenToWorld(prevCentroid.x, prevCentroid.y)

                camera.applyFocalPanZoom(
                    prevCentroid = prevCentroid,
                    newCentroid = newCentroid,
                    zoomFactor = factor,
                    viewportWidth = viewportW,
                    viewportHeight = viewportH,
                    pageWidthUnits = WorldUnits.A4_WIDTH_UNITS,
                    pageHeightUnits = WorldUnits.A4_HEIGHT_UNITS,
                )

                val projected = camera.worldToScreen(worldUnderPrevCentroid.x, worldUnderPrevCentroid.y)
                assertThat(projected.x).isWithin(0.01f).of(newCentroid.x)
                assertThat(projected.y).isWithin(0.01f).of(newCentroid.y)
            }
        }
        camera.endGesture()

        // Zoom lock freezes zoom level while still allowing smooth pan
        camera.toggleZoomLock()
        assertThat(camera.isZoomLocked).isTrue()
        val lockedZoom = camera.zoom
        camera.applyFocalPanZoom(
            prevCentroid = Offset(920f, 1400f),
            newCentroid = Offset(940f, 1410f),
            zoomFactor = 1.5f,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            pageWidthUnits = WorldUnits.A4_WIDTH_UNITS,
            pageHeightUnits = WorldUnits.A4_HEIGHT_UNITS,
        )
        assertThat(camera.zoom).isWithin(0.0001f).of(lockedZoom)
    }
}
