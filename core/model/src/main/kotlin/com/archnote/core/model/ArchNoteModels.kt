package com.archnote.core.model

import kotlinx.serialization.Serializable

/**
 * World coordinate system: 1.0 world unit = 0.1 mm (ADR-02).
 * A4 portrait = 210 mm x 297 mm = 2100 x 2970 world units.
 */
object WorldUnits {
    const val UNITS_PER_MM: Float = 10f
    const val STROKE_UNIT_LENGTH_CM: Float = 0.01f
    const val A4_WIDTH_UNITS: Float = 2100f
    const val A4_HEIGHT_UNITS: Float = 2970f
}

/**
 * ISO 128 / DIN 15 technical fineliner widths in world units (0.1 mm).
 */
object DinFinelinerWidths {
    val ALL_MM: List<Float> = listOf(0.13f, 0.18f, 0.25f, 0.35f, 0.50f, 0.70f)
    val ALL_UNITS: List<Float> = ALL_MM.map { it * WorldUnits.UNITS_PER_MM }
    const val DEFAULT_UNITS: Float = 3.5f // 0.35 mm
}

@Serializable
enum class BrushKind {
    FOUNTAIN,
    BALLPOINT,
    FINELINER,
    GRAPHITE,
    HIGHLIGHTER,
}

@Serializable
enum class LineStyle {
    SOLID,
    DASHED,
    DOTTED,
    DASH_DOT,
}

@Serializable
enum class GraphiteHardness(val label: String, val defaultColorArgb: Int) {
    H2("2H", 0xFF6B6B70.toInt()),
    HB("HB", 0xFF4A4A4F.toInt()),
    B2("2B", 0xFF2E2E33.toInt()),
}

@Serializable
enum class ShapeKind {
    LINE,
    ARROW,
    CIRCLE,
    ELLIPSE,
    TRIANGLE,
    RECTANGLE,
    DIAMOND,
    POLYLINE,
}

@Serializable
enum class ScrollingDirection(val displayName: String) {
    VERTICAL("Vertical"),
    HORIZONTAL("Horizontal"),
}

@Serializable
enum class LaserPointerMode(val label: String) {
    DOT("Dot"),
    LINE("Line"),
}

@Serializable
enum class ShapeToolKind(val label: String) {
    FREEFORM("Freeform"),
    LINE("Line"),
    CORNER_POLYLINE("Corner"),
    RECTANGLE("Rect"),
    TRIANGLE("Triangle"),
    CIRCLE_ELLIPSE("Circle"),
    DIAMOND("Diamond"),
}

@Serializable
enum class StampCategory {
    SUPPORTS,
    LOADS_DRAFTING,
    DIAGRAMS,
}

@Serializable
enum class StampKind(
    val germanName: String,
    val englishName: String,
    val category: StampCategory,
) {
    FESTLAGER("Festlager", "Fixed Support", StampCategory.SUPPORTS),
    LOSLAGER("Loslager", "Roller Support", StampCategory.SUPPORTS),
    EINSPANNUNG("Einspannung", "Fixed-End", StampCategory.SUPPORTS),
    GELENK("Gelenk", "Hinge", StampCategory.SUPPORTS),
    STUETZE("Stütze", "Column/Strut", StampCategory.SUPPORTS),
    STRECKENLAST("Streckenlast", "Dist. Load", StampCategory.LOADS_DRAFTING),
    MOMENT("Moment", "Moment Arrow", StampCategory.LOADS_DRAFTING),
    MASSLINIE("Maßlinie", "Dimension Line", StampCategory.LOADS_DRAFTING),
    AXES("X-Y Achsen", "X-Y Axes", StampCategory.LOADS_DRAFTING),
    SCHNITT("Schnitt", "Section Cut", StampCategory.LOADS_DRAFTING),
    FORCE_DIAGRAM("Kräftedreieck", "Force Diagram", StampCategory.DIAGRAMS),
    RIGHT_TRIANGLE_DIAGRAM("Dreieck", "Right Triangle", StampCategory.DIAGRAMS),
    MATH_FORMULA_CARD("Mathe-Formel", "Math Formula", StampCategory.DIAGRAMS),
}

@Serializable
data class StampParams(
    val brushKind: BrushKind = BrushKind.FINELINER,
    val sizeUnits: Float = DinFinelinerWidths.DEFAULT_UNITS,
    val lineStyle: LineStyle = LineStyle.SOLID,
    val label: String? = null,
    val spanUnits: Float? = null,
    val heightUnits: Float? = null,
    val xLengthUnits: Float? = null,
    val yLengthUnits: Float? = null,
    val showTicks: Boolean = false,
    val radiusUnits: Float? = null,
    val clockwise: Boolean = true,
    // Unified parametric Force & Right-Triangle diagram fields (backwards-compatible defaults)
    val diagramWidthUnits: Float? = null,
    val diagramHeightUnits: Float? = null,
    val diagramSignX: Float? = null,
    val diagramSignY: Float? = null,
    val showEdgeLabels: Boolean = true,
    val labelHypotenuse: String? = null,
    val labelHorizontal: String? = null,
    val labelVertical: String? = null,
    val labelAlpha: String? = null,
    val labelBeta: String? = null,
    // ClassWiz 2D Math Formula Card payload (JSON-encoded MathFormulaCardPayload)
    val mathFormulaJson: String? = null,
)

@Serializable
enum class InkLayer {
    HIGHLIGHT,
    INK,
}

@Serializable
enum class PaperType(val displayName: String) {
    WARM_IVORY("Warm Ivory"),
    CLASSIC_CREAM("Classic Cream"),
    PURE_WHITE("Pure White"),
    SMART_DARK("Smart Dark"),
}

@Serializable
enum class TemplateType(val displayName: String) {
    BLANK("Blank"),
    GRID_5MM("5 mm Grid"),
    DOT_5MM("Dotted"),
    LINED_8MM("Ruled"),
    ISOMETRIC_30("Isometric 30°"),
    MILLIMETER("Millimeter"),
    CORNELL("Cornell"),
    VOCAB_2COL("2-Column Vocab"),
}

@Serializable
enum class WorkspaceMode(val displayName: String) {
    STUDY("Study & Languages"),
    ENGINEERING("Engineering & Math"),
}

@Serializable
enum class EraserSize(val label: String, val radiusUnits: Float) {
    PRECISE("2 mm", 20f),
    STANDARD("5 mm", 50f),
    WIDE("10 mm", 100f),
}

@Serializable
enum class DockAnchor {
    BOTTOM,
    LEFT,
    RIGHT,
}

@Serializable
enum class Handedness {
    RIGHT,
    LEFT,
}

@Serializable
enum class PressureSensitivity(val label: String) {
    LOW("Low"),
    NATURAL("Natural"),
    HIGH("High"),
}

@Serializable
enum class MathAngleMode(val label: String) {
    DEG("DEG"),
    RAD("RAD"),
}

@Serializable
enum class MathAnswerInsertMode(val label: String) {
    INSERT_AUTOMATICALLY("Insert Automatically"),
    SUGGEST_PREVIEW("Suggest Preview"),
}

@Serializable
enum class TriangleLabelOutputMode(val label: String) {
    ON_TRIANGLE("On Triangle"),
    SEPARATE_TEXT("Separate Text"),
    BOTH("Both"),
}

sealed interface MathModelStatus {
    data object NotDownloaded : MathModelStatus
    data object Downloading : MathModelStatus
    data object Ready : MathModelStatus
    data class Error(val message: String) : MathModelStatus
}

@Serializable
enum class ActiveTool {
    PEN_SLOT_0,
    PEN_SLOT_1,
    PEN_SLOT_2,
    HIGHLIGHTER,
    ERASER,
    LASSO,
    TEXT,
    LASER,
    SHAPES,
}

@Serializable
enum class TextBoxAlignment {
    AUTO,
    LEFT,
    CENTER,
    RIGHT,
}

@Serializable
enum class TextBoxDirectionMode {
    AUTO,
    RTL,
    LTR,
}

/**
 * Encodes bold/italic flags inside the existing Room `font_key` TEXT column without schema changes.
 */
object TextBoxFontStyle {
    data class Style(
        val family: String = DEFAULT_FAMILY,
        val bold: Boolean = false,
        val italic: Boolean = false,
    )

    const val DEFAULT_FAMILY = "default"

    fun encode(
        family: String = DEFAULT_FAMILY,
        bold: Boolean = false,
        italic: Boolean = false,
    ): String {
        val base = family.substringBefore('|').ifBlank { DEFAULT_FAMILY }
        val flags = buildString {
            if (bold) append('b')
            if (italic) append('i')
        }
        return if (flags.isEmpty()) base else "$base|$flags"
    }

    fun decode(fontKey: String): Style {
        val parts = fontKey.split('|', limit = 2)
        val family = parts.firstOrNull()?.takeIf { it.isNotBlank() } ?: DEFAULT_FAMILY
        val flags = parts.getOrNull(1).orEmpty()
        return Style(
            family = family,
            bold = 'b' in flags,
            italic = 'i' in flags,
        )
    }
}

object TextBoxDefaults {
    /** 1 pt = 25.4/72 mm = 3.527778 world units (where 1 unit = 0.1 mm). */
    const val UNITS_PER_PT: Float = 3.527778f
    val PRESET_PT: List<Float> = listOf(12f, 14f, 16f, 20f, 24f, 32f)
    const val DEFAULT_FONT_SIZE_PT: Float = 16f
    const val DEFAULT_FONT_SIZE_UNITS: Float = DEFAULT_FONT_SIZE_PT * UNITS_PER_PT
    const val MIN_FONT_SIZE_PT: Float = 8f
    const val MAX_FONT_SIZE_PT: Float = 72f
    const val DEFAULT_WIDTH_UNITS: Float = 760f
    const val DEFAULT_HEIGHT_UNITS: Float = 110f

    fun ptToUnits(pt: Float): Float = pt.coerceIn(MIN_FONT_SIZE_PT, MAX_FONT_SIZE_PT) * UNITS_PER_PT
    fun unitsToPt(units: Float): Float = (units / UNITS_PER_PT).coerceIn(MIN_FONT_SIZE_PT, MAX_FONT_SIZE_PT)
}

data class PenSlot(
    val id: String,
    val mode: WorkspaceMode,
    val slotIndex: Int,
    val brushKind: BrushKind,
    val colorArgb: Int,
    val sizeUnits: Float,
    val lineStyle: LineStyle,
    val graphiteHardness: GraphiteHardness? = null,
) {
    fun supportsLineStyle(): Boolean =
        brushKind == BrushKind.BALLPOINT || brushKind == BrushKind.FINELINER

    fun effectiveLineStyle(): LineStyle =
        if (supportsLineStyle()) lineStyle else LineStyle.SOLID
}

data class Subject(
    val id: String,
    val name: String,
    val shortName: String,
    val colorArgb: Int,
    val iconKey: String,
    val defaultMode: WorkspaceMode,
    val defaultTemplate: TemplateType,
    val isInbox: Boolean,
    val sortOrder: Int,
    val parentId: String? = null,
)

data class Notebook(
    val id: String,
    val subjectId: String,
    val title: String,
    val paperType: PaperType,
    val alwaysLight: Boolean,
    val defaultTemplate: TemplateType,
    val workspaceMode: WorkspaceMode,
    val scrollingDirection: ScrollingDirection = ScrollingDirection.HORIZONTAL,
    val coverStyleId: String = NotebookCoverCatalog.DEFAULT_NOTEBOOK_COVER_ID,
    val defaultPaperSize: PaperSize = PaperSize.A4,
    val defaultPaperOrientation: PaperOrientation = PaperOrientation.PORTRAIT,
    val defaultLineSpacingMm: Float = PaperSpacingConfig.DEFAULT_RULED_MM,
    val defaultGridSpacingMm: Float = PaperSpacingConfig.DEFAULT_GRID_MM,
    val sourcePdfId: String? = null,
    val isQuickNote: Boolean,
    val isArchived: Boolean,
    val isFavorite: Boolean = false,
    val deletedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val lastOpenedAt: Long,
)

data class Page(
    val id: String,
    val notebookId: String,
    val position: Int,
    val template: TemplateType,
    val paperOverride: PaperType?,
    val widthUnits: Float = WorldUnits.A4_WIDTH_UNITS,
    val heightUnits: Float = WorldUnits.A4_HEIGHT_UNITS,
    val spacingMm: Float? = null,
    val pdfId: String? = null,
    val pdfAssetPath: String? = null,
    val pdfPageIndex: Int? = null,
    val marginRightUnits: Float = 0f,
    val marginBottomUnits: Float = 0f,
    val isBookmarked: Boolean = false,
    val rotationDegrees: Int = 0,
    val nextZIndex: Long = 1L,
    val contentVersion: Long = 0L,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val isPdfBacked: Boolean
        get() = !pdfAssetPath.isNullOrBlank() && pdfPageIndex != null

    fun effectiveSpacingMm(notebook: Notebook? = null): Float =
        PaperSpacingConfig.effectiveSpacingMm(
            template = template,
            pageSpacingMm = spacingMm,
            notebookLineSpacingMm = notebook?.defaultLineSpacingMm ?: PaperSpacingConfig.DEFAULT_RULED_MM,
            notebookGridSpacingMm = notebook?.defaultGridSpacingMm ?: PaperSpacingConfig.DEFAULT_GRID_MM,
        )

    val logicalWidthUnits: Float
        get() = PageRotationMath.effectiveDimensions(
            baseWidthUnits = widthUnits + marginRightUnits.coerceAtLeast(0f),
            baseHeightUnits = heightUnits + marginBottomUnits.coerceAtLeast(0f),
            rotationDegrees = rotationDegrees,
        ).first

    val logicalHeightUnits: Float
        get() = PageRotationMath.effectiveDimensions(
            baseWidthUnits = widthUnits + marginRightUnits.coerceAtLeast(0f),
            baseHeightUnits = heightUnits + marginBottomUnits.coerceAtLeast(0f),
            rotationDegrees = rotationDegrees,
        ).second

    val unrotatedLogicalWidthUnits: Float
        get() = widthUnits + marginRightUnits.coerceAtLeast(0f)

    val unrotatedLogicalHeightUnits: Float
        get() = heightUnits + marginBottomUnits.coerceAtLeast(0f)

    val marginExpansionMode: PdfMarginExpansionMode
        get() = PdfPageLayoutMath.detectMode(marginRightUnits, marginBottomUnits)

    fun pdfLayout(): PdfPageLayout = PdfPageLayoutMath.fromBaseAndMargins(
        slideWidthUnits = widthUnits,
        slideHeightUnits = heightUnits,
        marginRightUnits = marginRightUnits,
        marginBottomUnits = marginBottomUnits,
    )
}

data class PersistedOpenTab(
    val notebookId: String,
    val position: Int,
    val lastPageId: String?,
    val lastScrollY: Float = 0f,
    val lastZoom: Float = 1.0f,
)

enum class AppThemeMode(val displayName: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light"),
}

@Serializable
enum class MotionAppearanceMode(val displayName: String) {
    FULL("Full"),
    REDUCED_MOTION("Reduced Motion"),
}

data class AppSettings(
    val handedness: Handedness = Handedness.RIGHT,
    val dockAnchor: DockAnchor = DockAnchor.BOTTOM,
    val paperFollowsSystemNight: Boolean = true,
    val hideSystemBarsWhileWriting: Boolean = false,
    val eraserSize: EraserSize = EraserSize.STANDARD,
    val pressureSensitivity: PressureSensitivity = PressureSensitivity.NATURAL,
    val strokeStabilization: Int = 35,
    val scribbleToEraseEnabled: Boolean = true,
    val holdToShapeEnabled: Boolean = true,
    val holdToShapeDelayMs: Int = 400,
    val stylusHoverPreviewEnabled: Boolean = true,
    val palmCooldownMs: Int = 650,
    val multiFingerTapUndoRedoEnabled: Boolean = true,
    val twoFingerPanInEditMode: Boolean = false,
    val allowTwoFingerPanInWritingLock: Boolean = false,
    val autoHideTopBarOnStylus: Boolean = true,
    val autoMathSolverEnabled: Boolean = true,
    val mathAngleMode: MathAngleMode = MathAngleMode.DEG,
    val mathAnswerInsertMode: MathAnswerInsertMode = MathAnswerInsertMode.INSERT_AUTOMATICALLY,
    val mathPreferExactOutput: Boolean = true,
    val mathDecimalPlaces: Int = 4,
    val calculatorHapticFeedbackEnabled: Boolean = true,
    val triangleLabelOutputMode: TriangleLabelOutputMode = TriangleLabelOutputMode.ON_TRIANGLE,
    val appThemeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val motionAppearanceMode: MotionAppearanceMode = MotionAppearanceMode.FULL,
    val invertPdfInDarkMode: Boolean = true,
    val defaultPaperSize: PaperSize = PaperSize.A4,
    val defaultPaperOrientation: PaperOrientation = PaperOrientation.PORTRAIT,
    val defaultTemplate: TemplateType = TemplateType.GRID_5MM,
    val defaultLineSpacingMm: Float = PaperSpacingConfig.DEFAULT_RULED_MM,
    val defaultGridSpacingMm: Float = PaperSpacingConfig.DEFAULT_GRID_MM,
    val defaultScrollDirection: ScrollingDirection = ScrollingDirection.HORIZONTAL,
    val defaultPdfMarginExpansion: PdfMarginExpansionMode = PdfMarginExpansionMode.ORIGINAL,
    val lastBackupAtEpochMs: Long = 0L,
    val pinnedLaserToDock: Boolean = false,
    val pinnedShapesToDock: Boolean = false,
    val alignObjectsEnabled: Boolean = true,
    val toolbarCustomization: ToolbarCustomization = ToolbarCustomization.default(),
)

object SeedIds {
    const val SUBJECT_INBOX = "00000000-0000-7000-8000-000000000001"
    const val SUBJECT_TM = "00000000-0000-7000-8000-000000000002"
    const val SUBJECT_BSK = "00000000-0000-7000-8000-000000000003"
    const val SUBJECT_GEO = "00000000-0000-7000-8000-000000000004"
    const val SUBJECT_PHY = "00000000-0000-7000-8000-000000000005"
    const val SUBJECT_SPR = "00000000-0000-7000-8000-000000000006"
    const val STARTER_NOTEBOOK = "00000000-0000-7000-8000-000000000101"
    const val STARTER_PAGE = "00000000-0000-7000-8000-000000000201"
}
