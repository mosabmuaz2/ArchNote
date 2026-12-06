package com.archnote.core.data

import androidx.ink.geometry.ImmutableBox
import androidx.ink.geometry.ImmutableVec
import com.archnote.core.domain.PageContent
import com.archnote.core.domain.TextBox
import com.archnote.core.model.Page
import com.archnote.core.model.PaperType
import com.archnote.core.model.PdfMarginExpansionMode
import com.archnote.core.model.PdfPageLayoutMath
import com.archnote.core.model.TemplateType
import com.archnote.core.model.TextBoxAlignment
import com.archnote.core.model.TextBoxDirectionMode
import com.archnote.core.model.WorldUnits
import com.google.common.truth.Truth.assertThat
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File

class PdfExportEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun exportPages_preservesExpandedMediaBoxAndVectorOverlaysAcrossMultiplePages() {
        // 1. Build a real 2-page source vector PDF (landscape 600x400 pt slides)
        val slideWidthPt = 600f
        val slideHeightPt = 400f
        val srcPdf = File(tempFolder.root, "lecture_slides.pdf")
        PDDocument().use { srcDoc ->
            repeat(2) { idx ->
                val p = PDPage(PDRectangle(0f, 0f, slideWidthPt, slideHeightPt))
                srcDoc.addPage(p)
                PDPageContentStream(srcDoc, p).use { cs ->
                    cs.setStrokingColor(30, 60, 120)
                    cs.setLineWidth(2f)
                    cs.addRect(20f, 20f, slideWidthPt - 40f, slideHeightPt - 40f)
                    cs.stroke()
                    cs.moveTo(40f, 40f)
                    cs.lineTo(slideWidthPt - 40f, slideHeightPt - 40f)
                    cs.stroke()
                }
            }
            srcDoc.save(srcPdf)
        }

        val slideWUnits = PdfPageLayoutMath.pointsToWorldUnits(slideWidthPt)
        val slideHUnits = PdfPageLayoutMath.pointsToWorldUnits(slideHeightPt)
        val rightLayout = PdfPageLayoutMath.computeLayout(slideWUnits, slideHUnits, PdfMarginExpansionMode.EXPAND_RIGHT_50)
        val bottomLayout = PdfPageLayoutMath.computeLayout(slideWUnits, slideHUnits, PdfMarginExpansionMode.EXPAND_BOTTOM_50)

        val marginNote = TextBox(
            id = "tb-1",
            zIndex = 10L,
            bounds = ImmutableBox.fromTwoPoints(
                ImmutableVec(slideWUnits + 40f, 100f),
                ImmutableVec(slideWUnits + 700f, 240f),
            ),
            x = slideWUnits + 40f,
            y = 100f,
            width = 660f,
            height = 140f,
            rotationDeg = 0f,
            text = "Statik: sum(Fx) = 0, M = F * l",
            fontKey = "default|b",
            fontSizeUnits = 56f,
            trueColorArgb = 0xFF0E1014.toInt(),
            alignment = TextBoxAlignment.LEFT,
            directionMode = TextBoxDirectionMode.LTR,
            updatedAt = 1L,
        )

        val pages = listOf(
            ExportPageInput(
                page = Page(
                    id = "p-0",
                    notebookId = "nb-1",
                    position = 0,
                    template = TemplateType.GRID_5MM,
                    paperOverride = null,
                    widthUnits = slideWUnits,
                    heightUnits = slideHUnits,
                    pdfId = "pdf-1",
                    pdfAssetPath = srcPdf.absolutePath,
                    pdfPageIndex = 0,
                    marginRightUnits = rightLayout.marginRightUnits,
                    marginBottomUnits = 0f,
                ),
                resolvedPdfFile = srcPdf,
                effectivePaper = PaperType.SMART_DARK, // Must still export in crisp light-paper colors!
                content = PageContent(textBoxes = persistentListOf(marginNote)),
            ),
            ExportPageInput(
                page = Page(
                    id = "p-1",
                    notebookId = "nb-1",
                    position = 1,
                    template = TemplateType.LINED_8MM,
                    paperOverride = null,
                    widthUnits = slideWUnits,
                    heightUnits = slideHUnits,
                    pdfId = "pdf-1",
                    pdfAssetPath = srcPdf.absolutePath,
                    pdfPageIndex = 1,
                    marginRightUnits = 0f,
                    marginBottomUnits = bottomLayout.marginBottomUnits,
                ),
                resolvedPdfFile = srcPdf,
                effectivePaper = PaperType.WARM_IVORY,
                content = PageContent(),
            ),
            ExportPageInput(
                page = Page(
                    id = "p-2",
                    notebookId = "nb-1",
                    position = 2,
                    template = TemplateType.GRID_5MM,
                    paperOverride = null,
                    widthUnits = WorldUnits.A4_WIDTH_UNITS,
                    heightUnits = WorldUnits.A4_HEIGHT_UNITS,
                ),
                resolvedPdfFile = null,
                effectivePaper = PaperType.WARM_IVORY,
                content = PageContent(),
            ),
        )

        val outBytes = ByteArrayOutputStream()
        val exportedCount = PdfExportEngine.exportPages(
            context = null,
            pages = pages,
            outputStream = outBytes,
        )

        assertThat(exportedCount).isEqualTo(3)
        val pdfBytes = outBytes.toByteArray()
        assertThat(pdfBytes.size).isGreaterThan(500)
        assertThat(String(pdfBytes, 0, 5, Charsets.US_ASCII)).isEqualTo("%PDF-")

        // 2. Reload exported PDF and verify exact MediaBox dimensions & preserved Form XObjects
        PDDocument.load(pdfBytes).use { doc ->
            assertThat(doc.numberOfPages).isEqualTo(3)

            // Page 0: Expand Right (+50%) => 900 x 400 pt
            val box0 = doc.getPage(0).mediaBox
            assertThat(box0.width).isWithin(0.5f).of(slideWidthPt * 1.5f)
            assertThat(box0.height).isWithin(0.5f).of(slideHeightPt)
            assertThat(doc.getPage(0).resources.xObjectNames.iterator().hasNext()).isTrue()

            // Page 1: Expand Bottom (+50%) => 600 x 600 pt
            val box1 = doc.getPage(1).mediaBox
            assertThat(box1.width).isWithin(0.5f).of(slideWidthPt)
            assertThat(box1.height).isWithin(0.5f).of(slideHeightPt * 1.5f)
            assertThat(doc.getPage(1).resources.xObjectNames.iterator().hasNext()).isTrue()

            // Page 2: Standard A4 => ~595.28 x 841.89 pt
            val box2 = doc.getPage(2).mediaBox
            assertThat(box2.width).isWithin(0.5f).of(PdfPageLayoutMath.worldUnitsToPoints(WorldUnits.A4_WIDTH_UNITS))
            assertThat(box2.height).isWithin(0.5f).of(PdfPageLayoutMath.worldUnitsToPoints(WorldUnits.A4_HEIGHT_UNITS))
        }
    }
}
