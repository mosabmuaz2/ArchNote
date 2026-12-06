package com.archnote.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Unified thin-stroke 24 dp icon library (DESIGN_SYSTEM §5.3: 24dp grid, 1.5dp stroke, round caps & joins).
 */
object ArchNoteIcons {
    private val strokeBrush = SolidColor(Color.Black)

    private inline fun icon(
        name: String,
        crossinline block: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()

    private inline fun ImageVector.Builder.strokePath(
        strokeWidth: Float = 1.5f,
        fill: Boolean = false,
        crossinline pathBuilder: PathBuilder.() -> Unit,
    ) {
        path(
            fill = if (fill) strokeBrush else null,
            stroke = strokeBrush,
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = pathBuilder,
        )
    }

    val StudyMode: ImageVector by lazy {
        icon("StudyMode") {
            strokePath {
                moveTo(3f, 6f)
                curveTo(6f, 5f, 9f, 5.5f, 12f, 7f)
                curveTo(15f, 5.5f, 18f, 5f, 21f, 6f)
                verticalLineTo(18f)
                curveTo(18f, 17f, 15f, 17.5f, 12f, 19f)
                curveTo(9f, 17.5f, 6f, 17f, 3f, 18f)
                close()
                moveTo(12f, 7f)
                verticalLineTo(19f)
            }
        }
    }

    val EngineeringMode: ImageVector by lazy {
        icon("EngineeringMode") {
            // Drafting compass glyph
            strokePath {
                moveTo(12f, 3f)
                verticalLineTo(5f)
                moveTo(12f, 7f)
                lineTo(6.5f, 20.5f)
                moveTo(12f, 7f)
                lineTo(17.5f, 20.5f)
                moveTo(8.5f, 15f)
                curveTo(10.5f, 16.2f, 13.5f, 16.2f, 15.5f, 15f)
            }
            strokePath {
                moveTo(14f, 6.5f)
                arcTo(2f, 2f, 0f, true, true, 10f, 6.5f)
                arcTo(2f, 2f, 0f, true, true, 14f, 6.5f)
            }
        }
    }

    val FountainPen: ImageVector by lazy {
        icon("FountainPen") {
            strokePath {
                moveTo(12f, 3f)
                lineTo(17f, 11.5f)
                lineTo(14.5f, 18f)
                horizontalLineTo(9.5f)
                lineTo(7f, 11.5f)
                close()
                moveTo(12f, 3f)
                verticalLineTo(11f)
                moveTo(9f, 20.5f)
                horizontalLineTo(15f)
            }
        }
    }

    val BallpointPen: ImageVector by lazy {
        icon("BallpointPen") {
            strokePath {
                moveTo(17.5f, 3.5f)
                lineTo(20.5f, 6.5f)
                lineTo(8.5f, 18.5f)
                lineTo(4f, 20f)
                lineTo(5.5f, 15.5f)
                close()
                moveTo(14.5f, 6.5f)
                lineTo(17.5f, 9.5f)
            }
        }
    }

    val FinelinerPen: ImageVector by lazy {
        icon("FinelinerPen") {
            // Technical drafting pen with stepped collar & needle nib
            strokePath {
                moveTo(12f, 2.5f)
                verticalLineTo(5.5f)
                moveTo(10.5f, 5.5f)
                horizontalLineTo(13.5f)
                lineTo(14.5f, 9.5f)
                horizontalLineTo(9.5f)
                close()
                moveTo(9.5f, 9.5f)
                verticalLineTo(20.5f)
                horizontalLineTo(14.5f)
                verticalLineTo(9.5f)
                moveTo(9.5f, 13.5f)
                horizontalLineTo(14.5f)
            }
        }
    }

    val GraphitePencil: ImageVector by lazy {
        icon("GraphitePencil") {
            // Classic sharpened pencil with distinct ferrule + lead tip (visually distinct from BallpointPen)
            strokePath {
                moveTo(15.5f, 3.5f)
                lineTo(20.5f, 8.5f)
                lineTo(10f, 19f)
                lineTo(4f, 20f)
                lineTo(5f, 14f)
                close()
                // Tip wood collar
                moveTo(5f, 14f)
                lineTo(10f, 19f)
                // Center barrel ridge line
                moveTo(7.5f, 16.5f)
                lineTo(16f, 8f)
                // Eraser ferrule double band
                moveTo(13.5f, 5.5f)
                lineTo(18.5f, 10.5f)
            }
        }
    }

    val Highlighter: ImageVector by lazy {
        icon("Highlighter") {
            strokePath {
                moveTo(15f, 4f)
                lineTo(20f, 9f)
                lineTo(11f, 18f)
                lineTo(6f, 13f)
                close()
                moveTo(6f, 13f)
                lineTo(4f, 19f)
                lineTo(9f, 19f)
                lineTo(11f, 18f)
                moveTo(4f, 21f)
                horizontalLineTo(18f)
            }
        }
    }

    val Eraser: ImageVector by lazy {
        icon("Eraser") {
            strokePath {
                moveTo(14.5f, 4.5f)
                lineTo(20f, 10f)
                lineTo(11f, 19f)
                horizontalLineTo(6.5f)
                lineTo(4f, 16.5f)
                lineTo(14.5f, 4.5f)
                close()
                moveTo(9.5f, 9.5f)
                lineTo(15f, 15f)
                moveTo(6.5f, 19f)
                horizontalLineTo(19f)
            }
        }
    }

    val Lasso: ImageVector by lazy {
        icon("Lasso") {
            strokePath {
                moveTo(7f, 16f)
                curveTo(3.5f, 14f, 3.5f, 8.5f, 7.5f, 6f)
                curveTo(11.5f, 3.5f, 18f, 4.5f, 19.5f, 8.5f)
                curveTo(21f, 12.5f, 17f, 17f, 12f, 16.5f)
                moveTo(9.5f, 17f)
                arcTo(2f, 2f, 0f, true, true, 5.5f, 17f)
                arcTo(2f, 2f, 0f, true, true, 9.5f, 17f)
                moveTo(8f, 19f)
                curveTo(8.5f, 20.5f, 10.5f, 21f, 12f, 20.5f)
            }
        }
    }

    val LineSolid: ImageVector by lazy {
        icon("LineSolid") {
            strokePath(strokeWidth = 2f) {
                moveTo(3f, 12f)
                horizontalLineTo(21f)
            }
        }
    }

    val LineDashed: ImageVector by lazy {
        icon("LineDashed") {
            strokePath(strokeWidth = 2f) {
                moveTo(3f, 12f)
                horizontalLineTo(7.5f)
                moveTo(10f, 12f)
                horizontalLineTo(14.5f)
                moveTo(17f, 12f)
                horizontalLineTo(21f)
            }
        }
    }

    val LineDotted: ImageVector by lazy {
        icon("LineDotted") {
            strokePath(strokeWidth = 2.4f) {
                moveTo(4f, 12f); lineTo(4.01f, 12f)
                moveTo(9.3f, 12f); lineTo(9.31f, 12f)
                moveTo(14.6f, 12f); lineTo(14.61f, 12f)
                moveTo(20f, 12f); lineTo(20.01f, 12f)
            }
        }
    }

    val LineDashDot: ImageVector by lazy {
        icon("LineDashDot") {
            strokePath(strokeWidth = 2f) {
                moveTo(3f, 12f); horizontalLineTo(9.5f)
                moveTo(13f, 12f); lineTo(13.01f, 12f)
                moveTo(16.5f, 12f); horizontalLineTo(21f)
            }
        }
    }

    val PinOutline: ImageVector by lazy {
        icon("PinOutline") {
            strokePath {
                moveTo(9f, 4f)
                horizontalLineTo(15f)
                lineTo(14f, 10f)
                lineTo(17f, 13f)
                verticalLineTo(14.5f)
                horizontalLineTo(7f)
                verticalLineTo(13f)
                lineTo(10f, 10f)
                close()
                moveTo(12f, 14.5f)
                verticalLineTo(20.5f)
            }
        }
    }

    val PinFilled: ImageVector by lazy {
        icon("PinFilled") {
            strokePath(fill = true) {
                moveTo(9f, 4f)
                horizontalLineTo(15f)
                lineTo(14f, 10f)
                lineTo(17f, 13f)
                verticalLineTo(14.5f)
                horizontalLineTo(7f)
                verticalLineTo(13f)
                lineTo(10f, 10f)
                close()
            }
            strokePath {
                moveTo(12f, 14.5f)
                verticalLineTo(20.5f)
            }
        }
    }

    val Undo: ImageVector by lazy {
        icon("Undo") {
            strokePath {
                moveTo(9f, 7f)
                lineTo(4.5f, 11.5f)
                lineTo(9f, 16f)
                moveTo(5f, 11.5f)
                horizontalLineTo(14.5f)
                curveTo(17.5f, 11.5f, 19.5f, 13.5f, 19.5f, 16f)
                curveTo(19.5f, 17.5f, 18.8f, 18.5f, 17.8f, 19f)
            }
        }
    }

    val Redo: ImageVector by lazy {
        icon("Redo") {
            strokePath {
                moveTo(15f, 7f)
                lineTo(19.5f, 11.5f)
                lineTo(15f, 16f)
                moveTo(19f, 11.5f)
                horizontalLineTo(9.5f)
                curveTo(6.5f, 11.5f, 4.5f, 13.5f, 4.5f, 16f)
                curveTo(4.5f, 17.5f, 5.2f, 18.5f, 6.2f, 19f)
            }
        }
    }

    val Back: ImageVector by lazy {
        icon("Back") {
            strokePath {
                moveTo(15f, 5f)
                lineTo(8f, 12f)
                lineTo(15f, 19f)
            }
        }
    }

    val PaperSettings: ImageVector by lazy {
        icon("PaperSettings") {
            strokePath {
                moveTo(6f, 3.5f)
                horizontalLineTo(15f)
                lineTo(18.5f, 7f)
                verticalLineTo(20.5f)
                horizontalLineTo(6f)
                close()
                moveTo(15f, 3.5f)
                verticalLineTo(7f)
                horizontalLineTo(18.5f)
                moveTo(9f, 11f); horizontalLineTo(15.5f)
                moveTo(9f, 14.5f); horizontalLineTo(15.5f)
                moveTo(9f, 18f); horizontalLineTo(13f)
            }
        }
    }

    val Add: ImageVector by lazy {
        icon("Add") {
            strokePath {
                moveTo(12f, 5f); verticalLineTo(19f)
                moveTo(5f, 12f); horizontalLineTo(19f)
            }
        }
    }

    val Delete: ImageVector by lazy {
        icon("Delete") {
            strokePath {
                moveTo(4.5f, 7f); horizontalLineTo(19.5f)
                moveTo(9.5f, 4f); horizontalLineTo(14.5f)
                moveTo(6.5f, 7f); lineTo(7.5f, 19.5f); horizontalLineTo(16.5f); lineTo(17.5f, 7f)
                moveTo(10f, 11f); verticalLineTo(16.5f)
                moveTo(14f, 11f); verticalLineTo(16.5f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            strokePath {
                moveTo(15f, 12f)
                arcTo(3f, 3f, 0f, true, true, 9f, 12f)
                arcTo(3f, 3f, 0f, true, true, 15f, 12f)
                moveTo(12f, 3.5f); verticalLineTo(5.5f)
                moveTo(12f, 18.5f); verticalLineTo(20.5f)
                moveTo(3.5f, 12f); horizontalLineTo(5.5f)
                moveTo(18.5f, 12f); horizontalLineTo(20.5f)
                moveTo(6f, 6f); lineTo(7.5f, 7.5f)
                moveTo(16.5f, 16.5f); lineTo(18f, 18f)
                moveTo(18f, 6f); lineTo(16.5f, 7.5f)
                moveTo(7.5f, 16.5f); lineTo(6f, 18f)
            }
        }
    }

    val MoreHoriz: ImageVector by lazy {
        icon("MoreHoriz") {
            strokePath(strokeWidth = 2.4f) {
                moveTo(6f, 12f); lineTo(6.01f, 12f)
                moveTo(12f, 12f); lineTo(12.01f, 12f)
                moveTo(18f, 12f); lineTo(18.01f, 12f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            strokePath {
                moveTo(5f, 12.5f)
                lineTo(9.5f, 17f)
                lineTo(19f, 7.5f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock") {
            strokePath {
                moveTo(6f, 11f)
                horizontalLineTo(18f)
                verticalLineTo(20f)
                horizontalLineTo(6f)
                close()
                moveTo(8.5f, 11f)
                verticalLineTo(8f)
                curveTo(8.5f, 5.8f, 10f, 4.5f, 12f, 4.5f)
                curveTo(14f, 4.5f, 15.5f, 5.8f, 15.5f, 8f)
                verticalLineTo(11f)
            }
        }
    }

    val LockOpen: ImageVector by lazy {
        icon("LockOpen") {
            strokePath {
                moveTo(6f, 11f)
                horizontalLineTo(18f)
                verticalLineTo(20f)
                horizontalLineTo(6f)
                close()
                moveTo(8.5f, 11f)
                verticalLineTo(8f)
                curveTo(8.5f, 5.8f, 10f, 4.5f, 12f, 4.5f)
                curveTo(13.8f, 4.5f, 15f, 5.5f, 15.4f, 7f)
            }
        }
    }

    val Ruler: ImageVector by lazy {
        icon("Ruler") {
            strokePath {
                moveTo(3.5f, 15.5f)
                lineTo(15.5f, 3.5f)
                lineTo(20.5f, 8.5f)
                lineTo(8.5f, 20.5f)
                close()
                moveTo(13f, 6f)
                lineTo(14.8f, 7.8f)
                moveTo(10.5f, 8.5f)
                lineTo(12f, 10f)
                moveTo(8f, 11f)
                lineTo(9.8f, 12.8f)
                moveTo(5.5f, 13.5f)
                lineTo(7f, 15f)
            }
        }
    }

    val Stamps: ImageVector by lazy {
        icon("Stamps") {
            // Fixed-support triangle + hatched ground glyph
            strokePath {
                moveTo(12f, 5f)
                lineTo(6.5f, 15f)
                horizontalLineTo(17.5f)
                close()
                moveTo(4f, 15f)
                horizontalLineTo(20f)
                moveTo(7f, 15f)
                lineTo(5f, 18.5f)
                moveTo(11f, 15f)
                lineTo(9f, 18.5f)
                moveTo(15f, 15f)
                lineTo(13f, 18.5f)
                moveTo(19f, 15f)
                lineTo(17f, 18.5f)
            }
        }
    }

    val Image: ImageVector by lazy {
        icon("Image") {
            strokePath {
                moveTo(4f, 5f)
                horizontalLineTo(20f)
                verticalLineTo(19f)
                horizontalLineTo(4f)
                close()
                moveTo(4.5f, 16.5f)
                lineTo(9.5f, 11.5f)
                lineTo(13.5f, 15.5f)
                lineTo(16f, 13f)
                lineTo(19.5f, 16.5f)
            }
            strokePath(fill = true) {
                moveTo(10f, 8.5f)
                arcTo(1.2f, 1.2f, 0f, true, true, 7.6f, 8.5f)
                arcTo(1.2f, 1.2f, 0f, true, true, 10f, 8.5f)
            }
        }
    }

    val Camera: ImageVector by lazy {
        icon("Camera") {
            strokePath {
                moveTo(4f, 8f)
                horizontalLineTo(7.5f)
                lineTo(9f, 5.5f)
                horizontalLineTo(15f)
                lineTo(16.5f, 8f)
                horizontalLineTo(20f)
                verticalLineTo(18.5f)
                horizontalLineTo(4f)
                close()
                moveTo(15f, 13f)
                arcTo(3f, 3f, 0f, true, true, 9f, 13f)
                arcTo(3f, 3f, 0f, true, true, 15f, 13f)
            }
        }
    }

    val Paste: ImageVector by lazy {
        icon("Paste") {
            strokePath {
                moveTo(9f, 4.5f)
                horizontalLineTo(15f)
                verticalLineTo(7f)
                horizontalLineTo(9f)
                close()
                moveTo(9f, 5.5f)
                horizontalLineTo(6f)
                verticalLineTo(20f)
                horizontalLineTo(18f)
                verticalLineTo(5.5f)
                horizontalLineTo(15f)
                moveTo(9f, 11.5f)
                horizontalLineTo(15f)
                moveTo(9f, 15f)
                horizontalLineTo(13.5f)
            }
        }
    }

    val Crop: ImageVector by lazy {
        icon("Crop") {
            strokePath {
                moveTo(7f, 3.5f)
                verticalLineTo(17f)
                horizontalLineTo(20.5f)
                moveTo(3.5f, 7f)
                horizontalLineTo(17f)
                verticalLineTo(20.5f)
            }
        }
    }

    val TextBox: ImageVector by lazy {
        icon("TextBox") {
            strokePath {
                moveTo(5f, 6f)
                horizontalLineTo(19f)
                moveTo(5f, 6f)
                verticalLineTo(8.5f)
                moveTo(19f, 6f)
                verticalLineTo(8.5f)
                moveTo(12f, 6f)
                verticalLineTo(18.5f)
                moveTo(9f, 18.5f)
                horizontalLineTo(15f)
            }
        }
    }

    val Copy: ImageVector by lazy {
        icon("Copy") {
            strokePath {
                moveTo(9f, 8.5f)
                horizontalLineTo(19f)
                verticalLineTo(20f)
                horizontalLineTo(9f)
                close()
                moveTo(15f, 8.5f)
                verticalLineTo(5f)
                horizontalLineTo(5f)
                verticalLineTo(16.5f)
                horizontalLineTo(9f)
            }
        }
    }

    val Cut: ImageVector by lazy {
        icon("Cut") {
            strokePath {
                moveTo(8.5f, 7.5f)
                arcTo(2.5f, 2.5f, 0f, true, true, 3.5f, 7.5f)
                arcTo(2.5f, 2.5f, 0f, true, true, 8.5f, 7.5f)
                moveTo(8.5f, 16.5f)
                arcTo(2.5f, 2.5f, 0f, true, true, 3.5f, 16.5f)
                arcTo(2.5f, 2.5f, 0f, true, true, 8.5f, 16.5f)
                moveTo(8f, 9f)
                lineTo(20f, 17f)
                moveTo(8f, 15f)
                lineTo(20f, 7f)
            }
        }
    }

    val Duplicate: ImageVector by lazy {
        icon("Duplicate") {
            strokePath {
                moveTo(8f, 8f)
                horizontalLineTo(19.5f)
                verticalLineTo(19.5f)
                horizontalLineTo(8f)
                close()
                moveTo(13.75f, 11.25f)
                verticalLineTo(16.25f)
                moveTo(11.25f, 13.75f)
                horizontalLineTo(16.25f)
                moveTo(15.5f, 8f)
                verticalLineTo(4.5f)
                horizontalLineTo(4.5f)
                verticalLineTo(15.5f)
                horizontalLineTo(8f)
            }
        }
    }

    val BulletList: ImageVector by lazy {
        icon("BulletList") {
            strokePath(strokeWidth = 2f) {
                moveTo(5f, 7f); lineTo(5.05f, 7f)
                moveTo(5f, 12f); lineTo(5.05f, 12f)
                moveTo(5f, 17f); lineTo(5.05f, 17f)
            }
            strokePath {
                moveTo(9.5f, 7f); horizontalLineTo(19.5f)
                moveTo(9.5f, 12f); horizontalLineTo(19.5f)
                moveTo(9.5f, 17f); horizontalLineTo(19.5f)
            }
        }
    }

    val AlignLeft: ImageVector by lazy {
        icon("AlignLeft") {
            strokePath {
                moveTo(4f, 6.5f); horizontalLineTo(20f)
                moveTo(4f, 10.5f); horizontalLineTo(14f)
                moveTo(4f, 14.5f); horizontalLineTo(20f)
                moveTo(4f, 18.5f); horizontalLineTo(15f)
            }
        }
    }

    val AlignCenter: ImageVector by lazy {
        icon("AlignCenter") {
            strokePath {
                moveTo(4f, 6.5f); horizontalLineTo(20f)
                moveTo(7f, 10.5f); horizontalLineTo(17f)
                moveTo(4f, 14.5f); horizontalLineTo(20f)
                moveTo(6.5f, 18.5f); horizontalLineTo(17.5f)
            }
        }
    }

    val AlignRight: ImageVector by lazy {
        icon("AlignRight") {
            strokePath {
                moveTo(4f, 6.5f); horizontalLineTo(20f)
                moveTo(10f, 10.5f); horizontalLineTo(20f)
                moveTo(4f, 14.5f); horizontalLineTo(20f)
                moveTo(9f, 18.5f); horizontalLineTo(20f)
            }
        }
    }

    val Keyboard: ImageVector by lazy {
        icon("Keyboard") {
            strokePath {
                moveTo(3f, 6.5f)
                horizontalLineTo(21f)
                verticalLineTo(17.5f)
                horizontalLineTo(3f)
                close()
                // Top key row
                moveTo(6f, 9.5f); horizontalLineTo(7.5f)
                moveTo(10f, 9.5f); horizontalLineTo(11.5f)
                moveTo(14f, 9.5f); horizontalLineTo(15.5f)
                moveTo(17.5f, 9.5f); horizontalLineTo(18.5f)
                // Middle key row
                moveTo(6f, 12.25f); horizontalLineTo(7.5f)
                moveTo(10f, 12.25f); horizontalLineTo(11.5f)
                moveTo(14f, 12.25f); horizontalLineTo(15.5f)
                moveTo(17.5f, 12.25f); horizontalLineTo(18.5f)
                // Spacebar
                moveTo(7.5f, 15f); horizontalLineTo(16.5f)
            }
        }
    }

    val MathEquals: ImageVector by lazy {
        icon("MathEquals") {
            strokePath(strokeWidth = 1.75f) {
                moveTo(5f, 9f); horizontalLineTo(19f)
                moveTo(5f, 15f); horizontalLineTo(19f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            strokePath {
                moveTo(6f, 6f); lineTo(18f, 18f)
                moveTo(18f, 6f); lineTo(6f, 18f)
            }
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            strokePath {
                moveTo(12f, 4.5f); verticalLineTo(15f)
                moveTo(8f, 11f); lineTo(12f, 15f); lineTo(16f, 11f)
                moveTo(5f, 16.5f); verticalLineTo(19f); horizontalLineTo(19f); verticalLineTo(16.5f)
            }
        }
    }

    val TriangleHelper: ImageVector by lazy {
        icon("TriangleHelper") {
            strokePath {
                // Right triangle outline + right-angle corner mark
                moveTo(5f, 19f)
                lineTo(19f, 19f)
                lineTo(5f, 5f)
                close()
                moveTo(5f, 15.2f)
                horizontalLineTo(8.8f)
                verticalLineTo(19f)
            }
        }
    }

    val ToolsGrid: ImageVector by lazy {
        icon("ToolsGrid") {
            strokePath {
                // Clean 2x2 toolbox grid
                moveTo(4.5f, 4.5f); horizontalLineTo(10.5f); verticalLineTo(10.5f); horizontalLineTo(4.5f); close()
                moveTo(13.5f, 4.5f); horizontalLineTo(19.5f); verticalLineTo(10.5f); horizontalLineTo(13.5f); close()
                moveTo(4.5f, 13.5f); horizontalLineTo(10.5f); verticalLineTo(19.5f); horizontalLineTo(4.5f); close()
                moveTo(13.5f, 13.5f); horizontalLineTo(19.5f); verticalLineTo(19.5f); horizontalLineTo(13.5f); close()
            }
        }
    }

    val Calculator: ImageVector by lazy {
        icon("Calculator") {
            strokePath {
                // Sleek ClassWiz calculator outline + LCD screen + keypad dots
                moveTo(6f, 3f); horizontalLineTo(18f); verticalLineTo(21f); horizontalLineTo(6f); close()
                moveTo(8.5f, 5.5f); horizontalLineTo(15.5f); verticalLineTo(9.5f); horizontalLineTo(8.5f); close()
                moveTo(9f, 13f); horizontalLineTo(10.5f)
                moveTo(13.5f, 13f); horizontalLineTo(15f)
                moveTo(9f, 16f); horizontalLineTo(10.5f)
                moveTo(13.5f, 16f); horizontalLineTo(15f)
                moveTo(9f, 18.8f); horizontalLineTo(15f)
            }
        }
    }

    val LaserPointer: ImageVector by lazy {
        icon("LaserPointer") {
            strokePath {
                // Sleek laser pointer wand + glowing tip rays
                moveTo(4f, 20f); lineTo(14.5f, 9.5f)
                moveTo(17.5f, 6.5f); lineTo(19.5f, 4.5f)
                moveTo(15.5f, 4f); lineTo(15.5f, 2.2f)
                moveTo(20f, 8.5f); lineTo(21.8f, 8.5f)
                moveTo(12.2f, 5.2f); lineTo(11f, 4f)
                moveTo(18.8f, 11.8f); lineTo(20f, 13f)
            }
        }
    }

    val ShapesTool: ImageVector by lazy {
        icon("ShapesTool") {
            strokePath {
                // Triangle + overlapping square/circle icon for precision shapes
                moveTo(11f, 4f); lineTo(17f, 14f); lineTo(5f, 14f); close()
                moveTo(13f, 13f); horizontalLineTo(20f); verticalLineTo(20f); horizontalLineTo(13f); close()
            }
        }
    }

    val DragGrip: ImageVector by lazy {
        icon("DragGrip") {
            strokePath {
                // 6-dot tactile grip handle (⋮⋮)
                moveTo(9f, 6f); horizontalLineTo(9.1f)
                moveTo(15f, 6f); horizontalLineTo(15.1f)
                moveTo(9f, 12f); horizontalLineTo(9.1f)
                moveTo(15f, 12f); horizontalLineTo(15.1f)
                moveTo(9f, 18f); horizontalLineTo(9.1f)
                moveTo(15f, 18f); horizontalLineTo(15.1f)
            }
        }
    }

    val ScrollVertical: ImageVector by lazy {
        icon("ScrollVertical") {
            strokePath {
                moveTo(12f, 4f); verticalLineTo(20f)
                moveTo(8.5f, 7.5f); lineTo(12f, 4f); lineTo(15.5f, 7.5f)
                moveTo(8.5f, 16.5f); lineTo(12f, 20f); lineTo(15.5f, 16.5f)
            }
        }
    }

    val ScrollHorizontal: ImageVector by lazy {
        icon("ScrollHorizontal") {
            strokePath {
                moveTo(4f, 12f); horizontalLineTo(20f)
                moveTo(7.5f, 8.5f); lineTo(4f, 12f); lineTo(7.5f, 15.5f)
                moveTo(16.5f, 8.5f); lineTo(20f, 12f); lineTo(16.5f, 15.5f)
            }
        }
    }

    val BookmarkOutline: ImageVector by lazy {
        icon("BookmarkOutline") {
            strokePath {
                moveTo(6.5f, 4f)
                horizontalLineTo(17.5f)
                verticalLineTo(20f)
                lineTo(12f, 16f)
                lineTo(6.5f, 20f)
                close()
            }
        }
    }

    val BookmarkFilled: ImageVector by lazy {
        icon("BookmarkFilled") {
            strokePath(fill = true) {
                moveTo(6.5f, 4f)
                horizontalLineTo(17.5f)
                verticalLineTo(20f)
                lineTo(12f, 16f)
                lineTo(6.5f, 20f)
                close()
            }
        }
    }

    val StickyNote: ImageVector by lazy {
        icon("StickyNote") {
            strokePath {
                moveTo(4.5f, 4.5f)
                horizontalLineTo(19.5f)
                verticalLineTo(15f)
                lineTo(15f, 19.5f)
                horizontalLineTo(4.5f)
                close()
                moveTo(15f, 19.5f)
                verticalLineTo(15f)
                horizontalLineTo(19.5f)
                moveTo(8f, 9f); horizontalLineTo(16f)
                moveTo(8f, 12.5f); horizontalLineTo(13.5f)
            }
        }
    }

    val RotateCw: ImageVector by lazy {
        icon("RotateCw") {
            strokePath {
                moveTo(19.5f, 12f)
                arcTo(7.5f, 7.5f, 0f, true, true, 17f, 6.4f)
                moveTo(17.5f, 3.5f)
                verticalLineTo(7f)
                horizontalLineTo(14f)
            }
        }
    }

    val RotateCcw: ImageVector by lazy {
        icon("RotateCcw") {
            strokePath {
                moveTo(4.5f, 12f)
                arcTo(7.5f, 7.5f, 0f, true, false, 7f, 6.4f)
                moveTo(6.5f, 3.5f)
                verticalLineTo(7f)
                horizontalLineTo(10f)
            }
        }
    }

    val OutlineList: ImageVector by lazy {
        icon("OutlineList") {
            strokePath {
                moveTo(4f, 6.5f); horizontalLineTo(20f)
                moveTo(7f, 12f); horizontalLineTo(20f)
                moveTo(7f, 17.5f); horizontalLineTo(17f)
                moveTo(4f, 12f); lineTo(4.1f, 12f)
                moveTo(4f, 17.5f); lineTo(4.1f, 17.5f)
            }
        }
    }

    val Sliders: ImageVector by lazy {
        icon("Sliders") {
            strokePath {
                moveTo(4f, 7f); horizontalLineTo(20f)
                moveTo(4f, 12f); horizontalLineTo(20f)
                moveTo(4f, 17f); horizontalLineTo(20f)
                moveTo(9f, 5f); verticalLineTo(9f)
                moveTo(15f, 10f); verticalLineTo(14f)
                moveTo(10.5f, 15f); verticalLineTo(19f)
            }
        }
    }

    val AlignObjects: ImageVector by lazy {
        icon("AlignObjects") {
            strokePath {
                moveTo(12f, 3.5f); verticalLineTo(20.5f)
                moveTo(6f, 6.5f); horizontalLineTo(18f); verticalLineTo(10.5f); horizontalLineTo(6f); close()
                moveTo(8f, 13.5f); horizontalLineTo(16f); verticalLineTo(17.5f); horizontalLineTo(8f); close()
            }
        }
    }

    val ReadOnlyEye: ImageVector by lazy {
        icon("ReadOnlyEye") {
            strokePath {
                moveTo(2.5f, 12f)
                curveTo(5f, 7.5f, 8.5f, 5.5f, 12f, 5.5f)
                curveTo(15.5f, 5.5f, 19f, 7.5f, 21.5f, 12f)
                curveTo(19f, 16.5f, 15.5f, 18.5f, 12f, 18.5f)
                curveTo(8.5f, 18.5f, 5f, 16.5f, 2.5f, 12f)
                close()
                moveTo(14.5f, 12f)
                arcTo(2.5f, 2.5f, 0f, true, true, 9.5f, 12f)
                arcTo(2.5f, 2.5f, 0f, true, true, 14.5f, 12f)
            }
        }
    }

    val ReorderBars: ImageVector by lazy {
        icon("ReorderBars") {
            strokePath {
                moveTo(5f, 8f); horizontalLineTo(19f)
                moveTo(5f, 12f); horizontalLineTo(19f)
                moveTo(5f, 16f); horizontalLineTo(19f)
            }
        }
    }

    val ChevronLeft: ImageVector by lazy {
        icon("ChevronLeft") {
            strokePath {
                moveTo(15f, 6f); lineTo(9f, 12f); lineTo(15f, 18f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight") {
            strokePath {
                moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f)
            }
        }
    }

    val EditPencil: ImageVector by lazy {
        icon("EditPencil") {
            strokePath {
                moveTo(4f, 20f); lineTo(8.5f, 19f); lineTo(19.5f, 8f)
                curveTo(20.3f, 7.2f, 20.3f, 5.9f, 19.5f, 5.1f)
                lineTo(18.9f, 4.5f)
                curveTo(18.1f, 3.7f, 16.8f, 3.7f, 16f, 4.5f)
                lineTo(5f, 15.5f); close()
                moveTo(14.5f, 6f); lineTo(18f, 9.5f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        icon("ChevronDown") {
            strokePath {
                moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f)
            }
        }
    }

    val ArrowUp: ImageVector by lazy {
        icon("ArrowUp") {
            strokePath {
                moveTo(12f, 19f); verticalLineTo(5f)
                moveTo(7f, 10f); lineTo(12f, 5f); lineTo(17f, 10f)
            }
        }
    }

    val ArrowDown: ImageVector by lazy {
        icon("ArrowDown") {
            strokePath {
                moveTo(12f, 5f); verticalLineTo(19f)
                moveTo(7f, 14f); lineTo(12f, 19f); lineTo(17f, 14f)
            }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            strokePath {
                moveTo(11f, 4f)
                arcTo(7f, 7f, 0f, isMoreThanHalf = true, isPositiveArc = true, 10.99f, 4f)
                moveTo(16.2f, 16.2f)
                lineTo(20.5f, 20.5f)
            }
        }
    }

    val StarOutline: ImageVector by lazy {
        icon("StarOutline") {
            strokePath {
                moveTo(12f, 3.2f)
                lineTo(14.7f, 8.7f)
                lineTo(20.8f, 9.6f)
                lineTo(16.4f, 13.9f)
                lineTo(17.4f, 20f)
                lineTo(12f, 17.1f)
                lineTo(6.6f, 20f)
                lineTo(7.6f, 13.9f)
                lineTo(3.2f, 9.6f)
                lineTo(9.3f, 8.7f)
                close()
            }
        }
    }

    val StarFilled: ImageVector by lazy {
        icon("StarFilled") {
            path(fill = strokeBrush, stroke = strokeBrush, strokeLineWidth = 1.2f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3.2f)
                lineTo(14.7f, 8.7f)
                lineTo(20.8f, 9.6f)
                lineTo(16.4f, 13.9f)
                lineTo(17.4f, 20f)
                lineTo(12f, 17.1f)
                lineTo(6.6f, 20f)
                lineTo(7.6f, 13.9f)
                lineTo(3.2f, 9.6f)
                lineTo(9.3f, 8.7f)
                close()
            }
        }
    }

    val Folder: ImageVector by lazy {
        icon("Folder") {
            strokePath {
                moveTo(3f, 7f)
                verticalLineTo(18f)
                quadTo(3f, 19.5f, 4.5f, 19.5f)
                horizontalLineTo(19.5f)
                quadTo(21f, 19.5f, 21f, 18f)
                verticalLineTo(9.5f)
                quadTo(21f, 8f, 19.5f, 8f)
                horizontalLineTo(12f)
                lineTo(10f, 5.5f)
                horizontalLineTo(4.5f)
                quadTo(3f, 5.5f, 3f, 7f)
                close()
            }
        }
    }

    val Restore: ImageVector by lazy {
        icon("Restore") {
            strokePath {
                moveTo(4f, 12f)
                arcTo(8f, 8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 6.4f, 17.7f)
                moveTo(4f, 7f)
                verticalLineTo(12f)
                horizontalLineTo(9f)
            }
        }
    }

    /** Crisp 4-square grid icon for Thumbnail Page Manager. */
    val PageGrid: ImageVector by lazy {
        icon("PageGrid") {
            strokePath {
                // Top-left square
                moveTo(4f, 4f); horizontalLineTo(10f); verticalLineTo(10f); horizontalLineTo(4f); close()
                // Top-right square
                moveTo(14f, 4f); horizontalLineTo(20f); verticalLineTo(10f); horizontalLineTo(14f); close()
                // Bottom-left square
                moveTo(4f, 14f); horizontalLineTo(10f); verticalLineTo(20f); horizontalLineTo(4f); close()
                // Bottom-right square
                moveTo(14f, 14f); horizontalLineTo(20f); verticalLineTo(20f); horizontalLineTo(14f); close()
            }
        }
    }

    /** Clean vector printer icon for Native Vector Printing. */
    val Print: ImageVector by lazy {
        icon("Print") {
            strokePath {
                moveTo(6f, 9f); verticalLineTo(4f); horizontalLineTo(18f); verticalLineTo(9f)
                moveTo(6f, 17f); horizontalLineTo(4f); verticalLineTo(11f)
                quadTo(4f, 9f, 6f, 9f); horizontalLineTo(18f)
                quadTo(20f, 9f, 20f, 11f); verticalLineTo(17f); horizontalLineTo(18f)
                moveTo(6f, 14f); horizontalLineTo(18f); verticalLineTo(20f); horizontalLineTo(6f); close()
            }
        }
    }

    val CoverBook: ImageVector by lazy {
        icon("CoverBook") {
            strokePath {
                moveTo(5f, 3.5f); horizontalLineTo(18f)
                quadTo(19.5f, 3.5f, 19.5f, 5f); verticalLineTo(19f)
                quadTo(19.5f, 20.5f, 18f, 20.5f); horizontalLineTo(5f)
                close()
                moveTo(8.5f, 3.5f); verticalLineTo(20.5f)
                moveTo(11.5f, 8.5f); horizontalLineTo(16.5f)
                moveTo(11.5f, 11.5f); horizontalLineTo(15f)
            }
        }
    }

    /** Crisp GoodNotes-style Home icon for Multi-Tab Bar. */
    val Home: ImageVector by lazy {
        icon("Home") {
            strokePath {
                moveTo(3.5f, 10.5f); lineTo(12f, 3.5f); lineTo(20.5f, 10.5f)
                moveTo(5.5f, 9f); verticalLineTo(19.5f); horizontalLineTo(18.5f); verticalLineTo(9f)
                moveTo(9.5f, 19.5f); verticalLineTo(14f); horizontalLineTo(14.5f); verticalLineTo(19.5f)
            }
        }
    }

    /** Clean stacked documents icon for Library sidebar. */
    val Documents: ImageVector by lazy {
        icon("Documents") {
            strokePath {
                moveTo(6.5f, 4f); horizontalLineTo(14.5f); lineTo(18.5f, 8f)
                verticalLineTo(20f); horizontalLineTo(6.5f); close()
                moveTo(14.5f, 4f); verticalLineTo(8f); horizontalLineTo(18.5f)
                moveTo(9.5f, 12f); horizontalLineTo(15.5f)
                moveTo(9.5f, 15.5f); horizontalLineTo(14f)
            }
        }
    }

    /** Multi-select check-circle icon for Library header. */
    val CheckCircle: ImageVector by lazy {
        icon("CheckCircle") {
            strokePath {
                moveTo(20.5f, 12f)
                arcTo(8.5f, 8.5f, 0f, true, true, 3.5f, 12f)
                arcTo(8.5f, 8.5f, 0f, true, true, 20.5f, 12f)
                moveTo(8.5f, 12.2f); lineTo(11f, 14.8f); lineTo(15.8f, 9.6f)
            }
        }
    }

    /** Subtle sort icon for Library header. */
    val Sort: ImageVector by lazy {
        icon("Sort") {
            strokePath {
                moveTo(4f, 7f); horizontalLineTo(16f)
                moveTo(4f, 12f); horizontalLineTo(12f)
                moveTo(4f, 17f); horizontalLineTo(9f)
                moveTo(18f, 10f); verticalLineTo(18f)
                moveTo(15.5f, 15.5f); lineTo(18f, 18f); lineTo(20.5f, 15.5f)
            }
        }
    }

    /** Clean menu icon for narrow-width Library navigation drawer. */
    val Menu: ImageVector by lazy {
        icon("Menu") {
            strokePath {
                moveTo(4f, 7f); horizontalLineTo(20f)
                moveTo(4f, 12f); horizontalLineTo(20f)
                moveTo(4f, 17f); horizontalLineTo(20f)
            }
        }
    }
}
