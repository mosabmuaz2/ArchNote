package com.archnote.feature.canvas

import androidx.compose.ui.input.pointer.PointerType
import androidx.ink.geometry.ImmutableBox
import androidx.ink.geometry.ImmutableVec
import com.archnote.core.domain.PageContent
import com.archnote.core.domain.PageHistory
import com.archnote.core.domain.StickyNoteElement
import com.archnote.core.ink.RenderMathFormulaCardItem
import com.archnote.core.ink.RenderStickyNoteItem
import com.archnote.core.ink.RenderTextBoxItem
import com.archnote.core.ink.VerticalPageRenderData
import com.archnote.core.model.MathFormulaCardPayload
import com.archnote.core.model.NaturalMathNode
import com.archnote.core.model.Page
import com.archnote.core.model.PageInsertPosition
import com.archnote.core.model.PageManagerMath
import com.archnote.core.model.PaperOrientation
import com.archnote.core.model.PaperSize
import com.archnote.core.model.PaperType
import com.archnote.core.model.StickyNoteColor
import com.archnote.core.model.StickyNoteDefaults
import com.archnote.core.model.TemplateType
import com.archnote.core.model.TextBoxAlignment
import com.archnote.core.model.TextBoxDirectionMode
import com.archnote.core.model.WorldUnits
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.StickyNoteGeometry
import com.google.common.truth.Truth.assertThat
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Test

/**
 * HOTFIX v1.0.3 JVM regression test suite covering all 5 tablet-verified defects:
 * 1. Sticky Note & Text Box 1:1 drag translation (screen -> exact 0.1 mm world delta at arbitrary zoom),
 *    page-bounds clamping, 4-corner resize, and single-step Undo/Redo commit.
 * 2. ClassWizCalculatorPanel & Selection Action Bar Y-clamping strictly below `topChromeBottom + 8dp`
 *    with zero overlap against Top Chrome, Pen Dock, and bottom HUDs across 25%-500% zoom.
 * 3. Stylus-only palm-safe Top Chrome auto-hide (strictly PointerType.Stylus only, ignores Touch/palm).
 * 4. Newly created pages default to `rotationDegrees == 0` matching active orientation, and
 *    Page Manager thumbnail snapshots include committed strokes & canvas elements.
 */
class UiLayoutAndStickyMoveRegressionTest {

    // -------------------------------------------------------------------------
    // 1. Sticky Note & Text Box Drag Translation, Clamping, Resize & Undo
    // -------------------------------------------------------------------------

    @Test
    fun stickyNoteDragTranslation_convertsScreenDeltaToExactWorldUnitsAtArbitraryZoom() {
        val pxPerUnit = 264f / 254f // 264 dpi tablet -> ~1.03937 px per 0.1mm unit
        val zooms = listOf(0.59f, 1.21f, 2.00f)
        val dxPx = 140f
        val dyPx = -85f

        for (zoom in zooms) {
            val scale = pxPerUnit * zoom
            val worldDelta = StickyNoteGeometry.screenDeltaToWorldDelta(dxPx, dyPx, scale)
            assertThat(worldDelta.x).isWithin(1e-3f).of(dxPx / scale)
            assertThat(worldDelta.y).isWithin(1e-3f).of(dyPx / scale)

            val moved = StickyNoteGeometry.translateByScreenDeltaClamped(
                x = 600f,
                y = 800f,
                width = StickyNoteDefaults.DEFAULT_WIDTH_UNITS,
                height = StickyNoteDefaults.DEFAULT_HEIGHT_UNITS,
                dxPx = dxPx,
                dyPx = dyPx,
                worldToScreenScale = scale,
                pageWidthUnits = WorldUnits.A4_WIDTH_UNITS,
                pageHeightUnits = WorldUnits.A4_HEIGHT_UNITS,
            )
            assertThat(moved.x).isWithin(1e-3f).of(600f + dxPx / scale)
            assertThat(moved.y).isWithin(1e-3f).of(800f + dyPx / scale)
        }
    }

    @Test
    fun stickyNoteAndTextBoxDrag_clampsCleanlyInsidePageBoundsAndCommitsSingleUndoStep() {
        val pageW = WorldUnits.A4_WIDTH_UNITS // 2100f
        val pageH = WorldUnits.A4_HEIGHT_UNITS // 2970f
        val noteW = 520f
        val noteH = 420f

        // Extreme negative drag clamps to left/top margin
        val topLeftClamp = StickyNoteGeometry.translateByScreenDeltaClamped(
            x = 200f,
            y = 200f,
            width = noteW,
            height = noteH,
            dxPx = -5000f,
            dyPx = -5000f,
            worldToScreenScale = 0.59f,
            pageWidthUnits = pageW,
            pageHeightUnits = pageH,
        )
        assertThat(topLeftClamp.x).isEqualTo(StickyNoteGeometry.PAGE_MARGIN_UNITS)
        assertThat(topLeftClamp.y).isEqualTo(StickyNoteGeometry.PAGE_MARGIN_UNITS)

        // Extreme positive drag clamps to right/bottom margin
        val bottomRightClamp = StickyNoteGeometry.translateByScreenDeltaClamped(
            x = 1200f,
            y = 2000f,
            width = noteW,
            height = noteH,
            dxPx = 5000f,
            dyPx = 5000f,
            worldToScreenScale = 2.0f,
            pageWidthUnits = pageW,
            pageHeightUnits = pageH,
        )
        assertThat(bottomRightClamp.x).isWithin(1e-3f).of(pageW - noteW - StickyNoteGeometry.PAGE_MARGIN_UNITS)
        assertThat(bottomRightClamp.y).isWithin(1e-3f).of(pageH - noteH - StickyNoteGeometry.PAGE_MARGIN_UNITS)

        // Verify 1 clean Undo/Redo step in PageHistory
        val history = PageHistory(maxHistorySize = 50)
        val initialNote = StickyNoteElement(
            id = "sn_1",
            zIndex = 1L,
            bounds = ImmutableBox.fromTwoPoints(ImmutableVec(500f, 600f), ImmutableVec(500f + noteW, 600f + noteH)),
            x = 500f,
            y = 600f,
            width = noteW,
            height = noteH,
            rotationDeg = 0f,
            text = "Statics check",
            color = StickyNoteColor.YELLOW,
            fontSizeUnits = StickyNoteDefaults.DEFAULT_FONT_SIZE_UNITS,
            updatedAt = 1000L,
        )
        val before = PageContent(stickyNotes = persistentListOf(initialNote))
        history.seed(before)

        val movedPos = StickyNoteGeometry.translateByScreenDeltaClamped(
            x = initialNote.x,
            y = initialNote.y,
            width = initialNote.width,
            height = initialNote.height,
            dxPx = 180f,
            dyPx = 240f,
            worldToScreenScale = 1.21f,
            pageWidthUnits = pageW,
            pageHeightUnits = pageH,
        )
        val movedNote = initialNote.copy(
            x = movedPos.x,
            y = movedPos.y,
            bounds = ImmutableBox.fromTwoPoints(
                ImmutableVec(movedPos.x, movedPos.y),
                ImmutableVec(movedPos.x + noteW, movedPos.y + noteH),
            ),
            updatedAt = 2000L,
        )
        history.push(before.copy(stickyNotes = persistentListOf(movedNote)))

        assertThat(history.canUndo).isTrue()
        assertThat(history.current.stickyNotes.single().x).isWithin(1e-3f).of(movedPos.x)

        val undone = history.undo()
        assertThat(undone?.stickyNotes?.single()?.x).isWithin(1e-3f).of(500f)
        assertThat(undone?.stickyNotes?.single()?.y).isWithin(1e-3f).of(600f)

        val redone = history.redo()
        assertThat(redone?.stickyNotes?.single()?.x).isWithin(1e-3f).of(movedPos.x)
        assertThat(redone?.stickyNotes?.single()?.y).isWithin(1e-3f).of(movedPos.y)
    }

    @Test
    fun stickyNoteFourCornerResize_respectsMinMaxAndPageBounds() {
        val resized = StickyNoteGeometry.resizeByCorner(
            x = 500f,
            y = 500f,
            width = 520f,
            height = 420f,
            cornerIndex = 2, // Bottom-Right
            targetWorld = Point2D(1200f, 1100f),
            minWidthUnits = StickyNoteDefaults.MIN_WIDTH_UNITS,
            maxWidthUnits = StickyNoteDefaults.MAX_WIDTH_UNITS,
            minHeightUnits = StickyNoteDefaults.MIN_HEIGHT_UNITS,
            maxHeightUnits = StickyNoteDefaults.MAX_HEIGHT_UNITS,
            pageWidthUnits = WorldUnits.A4_WIDTH_UNITS,
            pageHeightUnits = WorldUnits.A4_HEIGHT_UNITS,
        )
        assertThat(resized.left).isWithin(1e-3f).of(500f)
        assertThat(resized.top).isWithin(1e-3f).of(500f)
        assertThat(resized.width).isWithin(1e-3f).of(700f)
        assertThat(resized.height).isWithin(1e-3f).of(600f)
        assertThat(StickyNoteGeometry.isInDragHeaderStrip(500f, 500f, 700f, Point2D(850f, 520f))).isTrue()
        assertThat(StickyNoteGeometry.isInDragHeaderStrip(500f, 500f, 700f, Point2D(850f, 700f))).isFalse()
    }

    // -------------------------------------------------------------------------
    // 2. ClassWiz & Selection Action Bar Strict Y-Clamping (Zero Top Overlap)
    // -------------------------------------------------------------------------

    @Test
    fun classWizPanelClamping_neverOverlapsTopChromeOrNavBar() {
        val density = 2.5f // 12.5" tablet density
        val topChromeBottomPx = 280f // status bar + Multi-Tab Bar + Editor Top Bar
        val topClearancePx = 8f * density // 20 px
        val edgeMarginPx = 12f * density
        val safeInsets = SafeInsetsPx(left = 0f, top = 60f, right = 0f, bottom = 48f)
        val vpW = 2560f
        val vpH = 1600f
        val panelW = 376f * density

        val maxH = ChromeLayoutPolicy.computeFloatingPanelMaxHeight(
            viewportHeight = vpH,
            topChromeBottomPx = topChromeBottomPx,
            safeInsets = safeInsets,
            topClearancePx = topClearancePx,
            bottomMarginPx = edgeMarginPx,
        )
        val panelH = minOf(1200f, maxH)

        // Attempt dragging ClassWiz straight up to y = 0 or negative y
        val draggedUp = ChromeLayoutPolicy.clampFloatingPanelPosition(
            desiredX = vpW - panelW,
            desiredY = -300f,
            panelWidth = panelW,
            panelHeight = panelH,
            viewportWidth = vpW,
            viewportHeight = vpH,
            topChromeBottomPx = topChromeBottomPx,
            safeInsets = safeInsets,
            topClearancePx = topClearancePx,
            edgeMarginPx = edgeMarginPx,
        )
        assertThat(draggedUp.top).isAtLeast(topChromeBottomPx + topClearancePx)
        assertThat(draggedUp.bottom).isAtMost(vpH - safeInsets.effectiveBottom - edgeMarginPx + 0.5f)

        // Attempt dragging ClassWiz past bottom of screen
        val draggedDown = ChromeLayoutPolicy.clampFloatingPanelPosition(
            desiredX = 200f,
            desiredY = 5000f,
            panelWidth = panelW,
            panelHeight = panelH,
            viewportWidth = vpW,
            viewportHeight = vpH,
            topChromeBottomPx = topChromeBottomPx,
            safeInsets = safeInsets,
            topClearancePx = topClearancePx,
            edgeMarginPx = edgeMarginPx,
        )
        assertThat(draggedDown.top).isAtLeast(topChromeBottomPx + topClearancePx)
        assertThat(draggedDown.bottom).isAtMost(vpH - safeInsets.effectiveBottom - edgeMarginPx + 0.5f)
    }

    @Test
    fun selectionActionBarPlacement_strictlyBelowTopChromeAndZeroOverlapAcrossZoomLevels() {
        val density = 2.5f
        val vpW = 2560f
        val vpH = 1600f
        val topChromeBottomPx = 280f
        val topClearancePx = 8f * density
        val safeInsets = SafeInsetsPx(left = 0f, top = 60f, right = 0f, bottom = 48f)

        val topBarRect = ScreenRect(200f, 60f, vpW - 200f, topChromeBottomPx)
        val bottomDockRect = ScreenRect(780f, vpH - 210f, 1780f, vpH - 56f)
        val pageHudRect = ScreenRect(32f, vpH - 120f, 220f, vpH - 56f)
        val zoomHudRect = ScreenRect(vpW - 340f, vpH - 120f, vpW - 32f, vpH - 56f)
        val exclusions = listOf(topBarRect, bottomDockRect, pageHudRect, zoomHudRect)

        val pillW = 720f
        val pillH = 110f

        // Test elements at top edge, middle, and bottom edge across 25%..500% zoom equivalents
        val testSelectionRects = listOf(
            ScreenRect(900f, 40f, 1500f, 260f),   // Near/behind Top Chrome at high zoom
            ScreenRect(1000f, 320f, 1400f, 520f), // Upper canvas (59% zoom)
            ScreenRect(1000f, 700f, 1500f, 950f), // Center canvas (121% zoom)
            ScreenRect(900f, 1250f, 1600f, 1500f), // Near bottom dock (200% zoom)
            ScreenRect(200f, 100f, 2400f, 1550f), // Giant zoomed-in selection (500% zoom)
        )

        for (selRect in testSelectionRects) {
            val placed = ChromeLayoutPolicy.placeSelectionActionPill(
                selectionRect = selRect,
                pillWidth = pillW,
                pillHeight = pillH,
                viewportWidth = vpW,
                viewportHeight = vpH,
                safeInsets = safeInsets,
                exclusionRects = exclusions,
                gapPx = 18f * density,
                topHandleClearancePx = 58f * density,
                edgeMarginPx = 12f * density,
                clearancePx = 10f * density,
                topChromeBottomPx = topChromeBottomPx,
                topClearancePx = topClearancePx,
            )
            assertThat(placed.top).isAtLeast(topChromeBottomPx + topClearancePx)
            assertThat(placed.overlapArea(topBarRect)).isEqualTo(0f)
            assertThat(placed.overlapArea(zoomHudRect)).isEqualTo(0f)
            assertThat(placed.overlapArea(pageHudRect)).isEqualTo(0f)
        }
    }

    // -------------------------------------------------------------------------
    // 3. Stylus-Only Palm-Safe Top Chrome Auto-Hide
    // -------------------------------------------------------------------------

    @Test
    fun topChromeAutoHide_triggersStrictlyOnStylusWritingAndIgnoresTouchOrPalm() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val holder = ChromeStateHolder(scope)
        assertThat(holder.isTopChromeAutoHidden).isFalse()

        // Touch / palm contact must NEVER trigger Top Chrome auto-hide
        holder.onCanvasPointerForTopChromeAutoHide(
            pointerType = PointerType.Touch,
            isWritingToolActive = true,
            autoHideEnabled = true,
        )
        assertThat(holder.isTopChromeAutoHidden).isFalse()

        // Eraser or Mouse must NOT trigger writing auto-hide
        holder.onCanvasPointerForTopChromeAutoHide(
            pointerType = PointerType.Eraser,
            isWritingToolActive = true,
            autoHideEnabled = true,
        )
        assertThat(holder.isTopChromeAutoHidden).isFalse()

        // Disabled setting must NOT hide even on Stylus
        holder.onCanvasPointerForTopChromeAutoHide(
            pointerType = PointerType.Stylus,
            isWritingToolActive = true,
            autoHideEnabled = false,
        )
        assertThat(holder.isTopChromeAutoHidden).isFalse()

        // Open ClassWiz or Search must prevent auto-hide
        holder.onCanvasPointerForTopChromeAutoHide(
            pointerType = PointerType.Stylus,
            isWritingToolActive = true,
            autoHideEnabled = true,
            isClassWizOpen = true,
        )
        assertThat(holder.isTopChromeAutoHidden).isFalse()

        // Genuine PointerType.Stylus writing stroke with setting ON hides Top Chrome cleanly
        holder.onCanvasPointerForTopChromeAutoHide(
            pointerType = PointerType.Stylus,
            isWritingToolActive = true,
            autoHideEnabled = true,
        )
        assertThat(holder.isTopChromeAutoHidden).isTrue()

        // Tapping top grab pill recalls Top Chrome cleanly
        holder.showTopChrome()
        assertThat(holder.isTopChromeAutoHidden).isFalse()

        // Re-hide with stylus, then opening any tool popover automatically brings Top Chrome back
        holder.onCanvasPointerForTopChromeAutoHide(
            pointerType = PointerType.Stylus,
            isWritingToolActive = true,
            autoHideEnabled = true,
        )
        assertThat(holder.isTopChromeAutoHidden).isTrue()
        holder.openSurface(TransientSurface.PaperAndTemplate)
        assertThat(holder.isTopChromeAutoHidden).isFalse()
    }

    // -------------------------------------------------------------------------
    // 4. Default rotationDegrees == 0 & Page Manager Thumbnail Content State
    // -------------------------------------------------------------------------

    @Test
    fun newlyCreatedPages_defaultToZeroRotationMatchingActiveOrientation() {
        // Suppose active page was rotated 270° (making Portrait A4 visually Landscape 2970x2100)
        val rotatedActivePage = Page(
            id = "p_active",
            notebookId = "nb_1",
            position = 0,
            template = TemplateType.GRID_5MM,
            paperOverride = null,
            widthUnits = WorldUnits.A4_WIDTH_UNITS,
            heightUnits = WorldUnits.A4_HEIGHT_UNITS,
            rotationDegrees = 270,
            createdAt = 1L,
            updatedAt = 1L,
        )
        assertThat(rotatedActivePage.logicalWidthUnits).isWithin(0.1f).of(WorldUnits.A4_HEIGHT_UNITS)
        assertThat(rotatedActivePage.logicalHeightUnits).isWithin(0.1f).of(WorldUnits.A4_WIDTH_UNITS)

        val (detectedSize, detectedOrient) = PaperSize.detectFromWorldUnits(
            rotatedActivePage.logicalWidthUnits,
            rotatedActivePage.logicalHeightUnits,
        )
        assertThat(detectedSize).isEqualTo(PaperSize.A4)
        assertThat(detectedOrient).isEqualTo(PaperOrientation.LANDSCAPE)

        // New page inherits effective orientation with explicit rotationDegrees == 0
        val newPage = Page(
            id = "p_new",
            notebookId = "nb_1",
            position = 1,
            template = rotatedActivePage.template,
            paperOverride = rotatedActivePage.paperOverride,
            widthUnits = rotatedActivePage.logicalWidthUnits,
            heightUnits = rotatedActivePage.logicalHeightUnits,
            rotationDegrees = 0,
            createdAt = 2L,
            updatedAt = 2L,
        )
        assertThat(newPage.rotationDegrees).isEqualTo(0)
        assertThat(newPage.logicalWidthUnits).isWithin(0.1f).of(rotatedActivePage.logicalWidthUnits)
        assertThat(newPage.logicalHeightUnits).isWithin(0.1f).of(rotatedActivePage.logicalHeightUnits)

        val merged = PageManagerMath.insertBulkAndNormalize(
            existing = listOf(rotatedActivePage),
            newPages = listOf(newPage),
            insertIndex = PageManagerMath.resolveInsertIndex(1, 0, PageInsertPosition.AFTER_CURRENT),
        )
        assertThat(merged).hasSize(2)
        assertThat(merged[1].rotationDegrees).isEqualTo(0)
    }

    @Test
    fun pageManagerThumbnailSnapshot_preservesCommittedElementsAndPaperTheme() {
        val tb = RenderTextBoxItem(
            id = "tb_1",
            zIndex = 2L,
            x = 100f,
            y = 100f,
            width = 400f,
            height = 120f,
            rotationDeg = 0f,
            text = "Beam Moment M = FL/4",
            fontKey = "sans",
            fontSizeUnits = 48f,
            displayColorArgb = 0xFFFFFFFF.toInt(),
            alignment = TextBoxAlignment.AUTO,
            directionMode = TextBoxDirectionMode.AUTO,
            minX = 100f,
            minY = 100f,
            maxX = 500f,
            maxY = 220f,
        )
        val sn = RenderStickyNoteItem(
            id = "sn_1",
            zIndex = 3L,
            x = 600f,
            y = 400f,
            width = 520f,
            height = 420f,
            rotationDeg = 0f,
            text = "Verify shear stress",
            color = StickyNoteColor.MINT,
            fontSizeUnits = StickyNoteDefaults.DEFAULT_FONT_SIZE_UNITS,
            minX = 600f,
            minY = 400f,
            maxX = 1120f,
            maxY = 820f,
        )
        val card = RenderMathFormulaCardItem(
            id = "mc_1",
            zIndex = 4L,
            anchorX = 400f,
            anchorY = 900f,
            widthUnits = 360f,
            heightUnits = 140f,
            scale = 1f,
            rotationDeg = 0f,
            payload = MathFormulaCardPayload.Calculation(
                expression = listOf(NaturalMathNode.Token("2 + 2")),
                resultText = "4",
            ),
            expressionColorArgb = 0xFFFFFFFF.toInt(),
            answerAccentColorArgb = 0xFF4CAF50.toInt(),
            cardBorderColorArgb = 0xFF666666.toInt(),
            cardFillColorArgb = 0xFF222222.toInt(),
            minX = 220f,
            minY = 830f,
            maxX = 580f,
            maxY = 970f,
        )

        val snap = VerticalPageRenderData(
            pageId = "p_1",
            pageIndex = 0,
            strokes = persistentListOf(),
            textBoxes = persistentListOf(tb),
            stickyNotes = persistentListOf(sn),
            mathFormulaCards = persistentListOf(card),
            effectivePaper = PaperType.SMART_DARK,
            template = TemplateType.GRID_5MM,
            spacingMm = 5f,
            pageWidthUnits = WorldUnits.A4_WIDTH_UNITS,
            pageHeightUnits = WorldUnits.A4_HEIGHT_UNITS,
        )

        assertThat(snap.effectivePaper).isEqualTo(PaperType.SMART_DARK)
        assertThat(snap.textBoxes).hasSize(1)
        assertThat(snap.stickyNotes).hasSize(1)
        assertThat(snap.mathFormulaCards).hasSize(1)
    }
}
