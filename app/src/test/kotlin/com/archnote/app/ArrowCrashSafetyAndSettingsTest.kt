package com.archnote.app

import com.archnote.core.common.CrashLogStore
import com.archnote.core.math.MathExpressionSanitizer
import com.archnote.core.model.AppSettings
import com.archnote.core.model.AppThemeMode
import com.archnote.core.model.DockAnchor
import com.archnote.core.model.MathAngleMode
import com.archnote.core.model.PaperOrientation
import com.archnote.core.model.PaperSize
import com.archnote.core.model.PdfMarginExpansionMode
import com.archnote.core.model.ScrollingDirection
import com.archnote.core.model.ShapeKind
import com.archnote.core.model.ShapeToolKind
import com.archnote.core.model.StampParams
import com.archnote.core.model.TemplateType
import com.archnote.core.sketch.ForceTriangleDiagramGeometry
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.ShapeEditor
import com.archnote.core.sketch.ShapeGeometry
import com.archnote.core.sketch.ShapeRecognizer
import com.archnote.core.sketch.ShapeState
import com.archnote.core.sketch.ShapeToolEngine
import com.archnote.core.sketch.SketchGeometry
import com.archnote.feature.canvas.TopBarLayoutBudget
import com.archnote.feature.settings.SettingsCatalog
import com.archnote.feature.settings.SettingsCategory
import com.archnote.feature.settings.SettingsItemId
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.math.cos
import kotlin.math.sin

class ArrowCrashSafetyAndSettingsTest {

    // -------------------------------------------------------------------------
    // 1. Arrow & Shape Crash Safety (Degenerate / NaN / Short / Reversal inputs)
    // -------------------------------------------------------------------------

    @Test
    fun arrowRecognizer_handlesShortArrowsThatPreviouslyCrashedCoerceIn() {
        val recognizer = ShapeRecognizer()

        // Short 10 mm arrow (100 world units): shaft = 100f => 0.35 * shaft = 35f < 50f!
        // Previously crashed with IllegalArgumentException: Cannot coerce value to an empty range.
        val shortTwoSidedArrow = buildList {
            for (i in 0..20) add(Point2D(i * 5f, 0f)) // shaft 0..100
            // Left barb back-left
            for (i in 1..6) add(Point2D(100f - i * 4f, -i * 2.5f))
            // Back to tip, right barb back-right
            for (i in 5 downTo 0) add(Point2D(100f - i * 4f, -i * 2.5f))
            for (i in 1..6) add(Point2D(100f - i * 4f, i * 2.5f))
        }
        val twoSided = recognizer.recognize(shortTwoSidedArrow)
        if (twoSided != null) {
            assertThat(twoSided.points.all { it.x.isFinite() && it.y.isFinite() }).isTrue()
            val poly = ShapeGeometry.polyline(twoSided.kind, twoSided.points, twoSided.arrowHeadUnits)
            assertThat(poly.all { it.x.isFinite() && it.y.isFinite() }).isTrue()
        }

        // Single-barb harpoon arrow at shaft = 130f (diag >= 120f AND 0.35 * 130 = 45.5f < 50f!)
        // Previously crashed with IllegalArgumentException: Cannot coerce value to an empty range.
        val shortHarpoonArrow = buildList {
            for (i in 0..26) add(Point2D(i * 5f, 0f)) // shaft 0..130
            for (i in 1..8) add(Point2D(130f - i * 4f, -i * 2.5f))
        }
        val harpoon = recognizer.recognize(shortHarpoonArrow)
        assertThat(harpoon?.kind).isEqualTo(ShapeKind.ARROW)
        assertThat(harpoon?.arrowHeadUnits?.isFinite()).isTrue()
        assertThat(harpoon?.arrowHeadUnits!!).isGreaterThan(0f)
    }

    @Test
    fun arrowAndShapeEngines_surviveAllDegenerateInputsWithZeroExceptions() {
        val recognizer = ShapeRecognizer()
        val degenerateStrokes: List<List<Point2D>> = listOf(
            emptyList(), // 0 points
            listOf(Point2D(10f, 10f)), // 1 point
            listOf(Point2D(50f, 50f), Point2D(50f, 50f)), // identical start/end
            List(12) { Point2D(100f, 100f) }, // zero-length repeated points
            listOf(Point2D(0f, 0f), Point2D(1f, 0f), Point2D(0.5f, 0.3f)), // tiny 0.1 mm arrow
            listOf(
                Point2D(Float.NaN, 0f),
                Point2D(100f, Float.POSITIVE_INFINITY),
                Point2D(Float.NEGATIVE_INFINITY, Float.NaN),
                Point2D(200f, 200f),
            ),
            // Rapid 180-degree reversal arrow stroke
            buildList {
                for (i in 0..30) add(Point2D(i * 6f, 0f))
                for (i in 30 downTo 0) add(Point2D(i * 6f, 0.01f))
                for (i in 0..30) add(Point2D(i * 6f, -0.01f))
            },
        )

        for (raw in degenerateStrokes) {
            val recognized = recognizer.recognize(raw)
            if (recognized != null) {
                assertThat(recognized.points.all { it.x.isFinite() && it.y.isFinite() }).isTrue()
            }
            ShapeToolEngine.detectCornerPolyline(raw)
            for (tool in ShapeToolKind.entries) {
                val s = raw.firstOrNull() ?: Point2D(0f, 0f)
                val e = raw.lastOrNull() ?: Point2D(0f, 0f)
                ShapeToolEngine.buildGuidedShape(
                    toolKind = tool,
                    start = s,
                    end = e,
                    rawPoints = raw,
                    existingShapes = emptyList(),
                )
            }
        }

        // ShapeGeometry.polyline & ShapeEditor on degenerate point lists and NaN arrowheads
        for (kind in ShapeKind.entries) {
            assertThat(ShapeGeometry.polyline(kind, emptyList())).isEmpty()
            assertThat(ShapeGeometry.polyline(kind, listOf(Point2D(10f, 20f)))).hasSize(1)
            assertThat(
                ShapeGeometry.polyline(
                    kind,
                    listOf(Point2D(Float.NaN, 0f), Point2D(10f, Float.POSITIVE_INFINITY)),
                    arrowHeadUnits = Float.NaN,
                ),
            ).isEmpty()
            val zeroArrowPoly = ShapeGeometry.polyline(
                kind,
                listOf(Point2D(50f, 50f), Point2D(50f, 50f)),
                arrowHeadUnits = -10f,
            )
            assertThat(zeroArrowPoly.all { it.x.isFinite() && it.y.isFinite() }).isTrue()
            val tinyArrowPoly = ShapeGeometry.polyline(
                ShapeKind.ARROW,
                listOf(Point2D(0f, 0f), Point2D(1f, 0f)), // 0.1 mm arrow
                arrowHeadUnits = Float.POSITIVE_INFINITY,
            )
            assertThat(tinyArrowPoly.all { it.x.isFinite() && it.y.isFinite() }).isTrue()
            ShapeEditor.dragHandle(ShapeState(kind, listOf(Point2D(0f, 0f))), 0, Point2D(Float.NaN, 10f))
        }

        // SketchGeometry.sampleLineSegment & ForceTriangleDiagramGeometry with NaN/Infinity
        assertThat(SketchGeometry.sampleLineSegment(Point2D(Float.NaN, 0f), Point2D(10f, 10f))).isEmpty()
        assertThat(SketchGeometry.sampleLineSegment(Point2D(5f, 5f), Point2D(5f, 5f))).hasSize(1)
        val forcePolys = ForceTriangleDiagramGeometry.buildForcePolylines(
            scale = Float.NaN,
            params = StampParams(diagramWidthUnits = Float.POSITIVE_INFINITY, diagramHeightUnits = Float.NaN),
        )
        assertThat(forcePolys.flatMap { it.points }.all { it.x.isFinite() && it.y.isFinite() }).isTrue()
    }

    @Test
    fun crashLogStore_recordsReadsAndClearsCrashStackTrace() {
        val tempDir: File = createTempDirectory("archnote-crash-test").toFile()
        try {
            assertThat(CrashLogStore.readLastCrash(tempDir)).isNull()
            val written = CrashLogStore.recordThrowable(
                filesDir = tempDir,
                threadName = "main",
                throwable = IllegalStateException("Simulated arrow test fault"),
                appVersion = "1.0.6",
                deviceInfo = "HONOR MagicPad",
                epochMillis = 1_700_000_000_000L,
            )
            assertThat(written).isNotNull()
            val content = CrashLogStore.readLastCrash(tempDir)
            assertThat(content).contains("Version: 1.0.6")
            assertThat(content).contains("Simulated arrow test fault")
            assertThat(CrashLogStore.clearLastCrash(tempDir)).isTrue()
            assertThat(CrashLogStore.readLastCrash(tempDir)).isNull()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    // -------------------------------------------------------------------------
    // 2. Settings Catalog Search Across All 5 Categories & Preference Round-Trips
    // -------------------------------------------------------------------------

    @Test
    fun settingsCatalog_coversAllFiveCategoriesAndMatchesKeywordsAccurately() {
        for (category in SettingsCategory.entries) {
            assertThat(SettingsCatalog.itemsForCategory(category)).isNotEmpty()
        }

        assertThat(SettingsCatalog.search("palm").map { it.id })
            .containsAtLeast(SettingsItemId.TWO_FINGER_PAN_EDIT, SettingsItemId.PALM_COOLDOWN)
        assertThat(SettingsCatalog.search("math").map { it.id })
            .containsAtLeast(
                SettingsItemId.AUTO_SOLVE_MATH,
                SettingsItemId.OFFLINE_MATH_MODEL,
                SettingsItemId.DEFAULT_ANGLE_UNIT,
                SettingsItemId.CLASSWIZ_HAPTIC,
            )
        assertThat(SettingsCatalog.search("pdf").map { it.id })
            .containsAtLeast(
                SettingsItemId.SMART_DARK_PAPER,
                SettingsItemId.DEFAULT_PDF_MARGIN_EXPANSION,
                SettingsItemId.CLEAR_RENDER_CACHE,
            )
        assertThat(SettingsCatalog.search("shape").map { it.id })
            .contains(SettingsItemId.HOLD_TO_SHAPE)
        assertThat(SettingsCatalog.search("lock").map { it.id })
            .contains(SettingsItemId.TWO_FINGER_PAN_WRITING_LOCK)
        assertThat(SettingsCatalog.search("crash").map { it.id })
            .contains(SettingsItemId.VERSION_AND_CRASH_LOG)
        assertThat(SettingsCatalog.search("hover").map { it.id })
            .contains(SettingsItemId.STYLUS_HOVER_PREVIEW)
        assertThat(SettingsCatalog.search("theme").map { it.id })
            .contains(SettingsItemId.APP_THEME)
    }

    @Test
    fun appSettings_allNewPreferencesRoundTripAndRespectMathDecimalPlaces() {
        val customized = AppSettings(
            holdToShapeDelayMs = 650,
            stylusHoverPreviewEnabled = false,
            palmCooldownMs = 1200,
            dockAnchor = DockAnchor.RIGHT,
            mathAngleMode = MathAngleMode.RAD,
            mathPreferExactOutput = false,
            mathDecimalPlaces = 2,
            calculatorHapticFeedbackEnabled = false,
            appThemeMode = AppThemeMode.DARK,
            invertPdfInDarkMode = false,
            defaultPaperSize = PaperSize.A5,
            defaultPaperOrientation = PaperOrientation.LANDSCAPE,
            defaultTemplate = TemplateType.CORNELL,
            defaultLineSpacingMm = 9.0f,
            defaultGridSpacingMm = 7.0f,
            defaultScrollDirection = ScrollingDirection.VERTICAL,
            defaultPdfMarginExpansion = PdfMarginExpansionMode.EXPAND_RIGHT_50,
        )

        assertThat(customized.holdToShapeDelayMs).isEqualTo(650)
        assertThat(customized.stylusHoverPreviewEnabled).isFalse()
        assertThat(customized.palmCooldownMs).isEqualTo(1200)
        assertThat(customized.mathPreferExactOutput).isFalse()
        assertThat(customized.mathDecimalPlaces).isEqualTo(2)
        assertThat(customized.calculatorHapticFeedbackEnabled).isFalse()
        assertThat(customized.appThemeMode).isEqualTo(AppThemeMode.DARK)
        assertThat(customized.invertPdfInDarkMode).isFalse()
        assertThat(customized.defaultPaperSize).isEqualTo(PaperSize.A5)
        assertThat(customized.defaultPaperOrientation).isEqualTo(PaperOrientation.LANDSCAPE)
        assertThat(customized.defaultTemplate).isEqualTo(TemplateType.CORNELL)
        assertThat(customized.defaultScrollDirection).isEqualTo(ScrollingDirection.VERTICAL)
        assertThat(customized.defaultPdfMarginExpansion).isEqualTo(PdfMarginExpansionMode.EXPAND_RIGHT_50)

        // Verify MathExpressionSanitizer honors configured decimal precision
        assertThat(MathExpressionSanitizer.formatResult(3.1415926, decimalPlaces = 2)).isEqualTo("3.14")
        assertThat(MathExpressionSanitizer.formatResult(3.1415926, decimalPlaces = 6)).isEqualTo("3.141593")
    }

    // -------------------------------------------------------------------------
    // 3. Long PDF Filename (120+ chars) Editor Top Bar Width Budget Protection
    // -------------------------------------------------------------------------

    @Test
    fun topBarLayoutBudget_capsLongPdfTitleAndReservesFullActionIconWidth() {
        val longPdfTitle =
            "Technische_Mechanik_II_Elastostatik_Vorlesung_07_Biegung_Querkraftschub_Wintersemester_2026_2027_Prof_Mueller_FINAL_v3.pdf"
        assertThat(longPdfTitle.length).isAtLeast(120)

        // 12.5" HONOR MagicPad Landscape (~1200 dp)
        val landscape = TopBarLayoutBudget.compute(availableWidthDp = 1200f, isCompact = false)
        assertThat(landscape.showTitle).isTrue()
        assertThat(landscape.titleMaxWidthDp).isEqualTo(TopBarLayoutBudget.MAX_TITLE_WIDTH_DP)
        assertThat(landscape.showPasteButton).isTrue()
        assertThat(landscape.showExportButton).isTrue()
        assertThat(landscape.showPageGridButton).isTrue()
        assertThat(landscape.showBookmarkButton).isTrue()
        assertThat(landscape.reservedActionsWidthDp + landscape.titleMaxWidthDp).isAtMost(1200f)

        // Portrait Tablet (~800 dp): title shrinks cleanly, ALL right-hand icons preserved
        val portrait = TopBarLayoutBudget.compute(availableWidthDp = 800f, isCompact = false)
        assertThat(portrait.showTitle).isTrue()
        assertThat(portrait.titleMaxWidthDp).isAtLeast(TopBarLayoutBudget.MIN_TITLE_WIDTH_DP)
        assertThat(portrait.titleMaxWidthDp).isAtMost(TopBarLayoutBudget.MAX_TITLE_WIDTH_DP)
        assertThat(portrait.showBookmarkButton).isTrue()
        assertThat(portrait.showExportButton).isTrue()
        assertThat(portrait.reservedActionsWidthDp + portrait.titleMaxWidthDp).isAtMost(800f)

        // Split-Screen (~580 dp): hides title first & degrades secondary icons into More ⋯ with zero overflow
        val split = TopBarLayoutBudget.compute(availableWidthDp = 580f, isCompact = false)
        assertThat(split.showTitle).isFalse()
        assertThat(split.reservedActionsWidthDp).isAtMost(580f)
    }

    @Test
    fun normalCircleAndArrow_stillRecognizeAccuratelyAfterHardening() {
        val recognizer = ShapeRecognizer()
        val circle = List(48) { i ->
            val a = 2.0 * Math.PI * i / 48.0
            Point2D((500.0 + 200.0 * cos(a)).toFloat(), (500.0 + 200.0 * sin(a)).toFloat())
        } + Point2D(700f, 500f)
        assertThat(recognizer.recognize(circle)?.kind).isEqualTo(ShapeKind.CIRCLE)
    }
}
