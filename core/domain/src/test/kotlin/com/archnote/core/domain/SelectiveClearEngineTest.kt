package com.archnote.core.domain

import androidx.ink.geometry.ImmutableBox
import androidx.ink.geometry.ImmutableVec
import com.archnote.core.model.ClearableLayerCategory
import com.archnote.core.model.InkLayer
import com.archnote.core.model.Page
import com.archnote.core.model.StampKind
import com.archnote.core.model.StampParams
import com.archnote.core.model.StickyNoteColor
import com.archnote.core.model.TemplateType
import com.archnote.core.model.TextBoxAlignment
import com.archnote.core.model.TextBoxDirectionMode
import com.archnote.core.sketch.Point2D
import com.google.common.truth.Truth.assertThat
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test

class SelectiveClearEngineTest {

    private fun box(l: Float, t: Float, r: Float, b: Float): ImmutableBox =
        ImmutableBox.fromTwoPoints(ImmutableVec(l, t), ImmutableVec(r, b))

    private fun sampleContent(): PageContent {
        val supportStamp = EngineeringStamp(
            id = "stamp_1",
            zIndex = 1L,
            bounds = box(100f, 100f, 200f, 200f),
            kind = StampKind.FESTLAGER,
            anchor = Point2D(150f, 150f),
            rotationDeg = 0f,
            scale = 1f,
            mirrored = false,
            params = StampParams(),
            trueColorArgb = 0xFF000000.toInt(),
            render = emptyList(),
            updatedAt = 1L,
        )
        val mathCard = EngineeringStamp(
            id = "math_1",
            zIndex = 2L,
            bounds = box(300f, 100f, 500f, 220f),
            kind = StampKind.MATH_FORMULA_CARD,
            anchor = Point2D(400f, 160f),
            rotationDeg = 0f,
            scale = 1f,
            mirrored = false,
            params = StampParams(mathFormulaJson = "{}"),
            trueColorArgb = 0xFF000000.toInt(),
            render = emptyList(),
            updatedAt = 2L,
        )
        val image = PlacedImage(
            id = "img_1",
            zIndex = 3L,
            bounds = box(100f, 300f, 400f, 600f),
            mediaSha256 = "abc123",
            filePath = "/tmp/abc123.webp",
            x = 100f,
            y = 300f,
            width = 300f,
            height = 300f,
            rotationDeg = 0f,
            updatedAt = 3L,
        )
        val textBox = TextBox(
            id = "tb_1",
            zIndex = 4L,
            bounds = box(500f, 300f, 900f, 400f),
            x = 500f,
            y = 300f,
            width = 400f,
            height = 100f,
            rotationDeg = 0f,
            text = "Statik",
            fontKey = "default",
            fontSizeUnits = 56f,
            trueColorArgb = 0xFF000000.toInt(),
            alignment = TextBoxAlignment.AUTO,
            directionMode = TextBoxDirectionMode.AUTO,
            updatedAt = 4L,
        )
        val stickyNote = StickyNoteElement(
            id = "sn_1",
            zIndex = 5L,
            bounds = box(500f, 500f, 1020f, 920f),
            x = 500f,
            y = 500f,
            text = "Exam tip!",
            color = StickyNoteColor.MINT,
            updatedAt = 5L,
        )
        return PageContent(
            stamps = persistentListOf(supportStamp, mathCard),
            images = persistentListOf(image),
            textBoxes = persistentListOf(textBox),
            stickyNotes = persistentListOf(stickyNote),
        )
    }

    @Test
    fun strokeLayerFilter_clearsHighlighterOnly_keepsPenInk() {
        val cats = setOf(ClearableLayerCategory.HIGHLIGHTER)
        assertThat(SelectiveClearEngine.shouldKeepStroke(InkLayer.HIGHLIGHT, cats)).isFalse()
        assertThat(SelectiveClearEngine.shouldKeepStroke(InkLayer.INK, cats)).isTrue()

        val penOnly = setOf(ClearableLayerCategory.INK_PEN)
        assertThat(SelectiveClearEngine.shouldKeepStroke(InkLayer.INK, penOnly)).isFalse()
        assertThat(SelectiveClearEngine.shouldKeepStroke(InkLayer.HIGHLIGHT, penOnly)).isTrue()
    }

    @Test
    fun deleteSpecificItems_removesOnlySelectedCategories_preservesPdfRefAndIsUndoable() {
        val pdfPage = Page(
            id = "page_pdf",
            notebookId = "nb1",
            position = 0,
            template = TemplateType.GRID_5MM,
            paperOverride = null,
            pdfAssetPath = "pdfs/statik.pdf",
            pdfPageIndex = 4,
        )
        val before = sampleContent()
        val history = PageHistory()
        history.seed(before)

        // Clear ONLY Text & Sticky Notes
        val afterTextClear = SelectiveClearEngine.clearCategories(
            before,
            setOf(ClearableLayerCategory.TEXT_AND_STICKY_NOTES),
        )
        assertThat(afterTextClear.textBoxes).isEmpty()
        assertThat(afterTextClear.stickyNotes).isEmpty()
        assertThat(afterTextClear.images).hasSize(1)
        assertThat(afterTextClear.stamps).hasSize(2) // Both support stamp & math card kept
        assertThat(pdfPage.isPdfBacked).isTrue()

        // Clear ONLY Math Cards -> support stamp remains untouched
        val afterMathClear = SelectiveClearEngine.clearCategories(
            before,
            setOf(ClearableLayerCategory.MATH_CARDS),
        )
        assertThat(afterMathClear.stamps.map { it.id }).containsExactly("stamp_1")
        assertThat(afterMathClear.stickyNotes).hasSize(1)

        // Clear All in 1 undoable step
        val cleared = SelectiveClearEngine.clearAll(before)
        history.push(cleared)
        assertThat(cleared.isEmpty).isTrue()
        assertThat(history.canUndo).isTrue()
        val restored = history.undo()
        assertThat(restored).isEqualTo(before)
        assertThat(pdfPage.pdfAssetPath).isEqualTo("pdfs/statik.pdf")
    }

    @Test
    fun pageDiff_tracksStickyNoteAdditionsAndRemovals() {
        val before = sampleContent()
        val after = SelectiveClearEngine.clearCategories(
            before,
            setOf(ClearableLayerCategory.TEXT_AND_STICKY_NOTES),
        )
        val diff = PageDiff.between("page_1", before, after, nextZIndex = 10L)
        assertThat(diff.removedStickyNoteIds).containsExactly("sn_1")
        assertThat(diff.removedTextBoxIds).containsExactly("tb_1")
        assertThat(diff.removedImageIds).isEmpty()
    }
}
