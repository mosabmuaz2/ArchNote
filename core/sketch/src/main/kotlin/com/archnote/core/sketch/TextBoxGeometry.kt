package com.archnote.core.sketch

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

data class TextBoxFrame(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float = 0f,
)

/**
 * Pure-JVM geometry for world-space editable RTL/LTR text boxes (hit testing, rotated corners,
 * width-reflow edge handles, and initial height estimation).
 */
object TextBoxGeometry {

    fun center(frame: TextBoxFrame): Point2D =
        Point2D(frame.x + frame.width * 0.5f, frame.y + frame.height * 0.5f)

    /** Returns `[TL, TR, BR, BL]` corners in world coordinates. */
    fun cornersWorld(frame: TextBoxFrame): List<Point2D> {
        val c = center(frame)
        val hw = frame.width * 0.5f
        val hh = frame.height * 0.5f
        val rad = Math.toRadians(frame.rotationDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        fun pt(lx: Float, ly: Float) = Point2D(
            c.x + lx * cosA - ly * sinA,
            c.y + lx * sinA + ly * cosA,
        )
        return listOf(pt(-hw, -hh), pt(hw, -hh), pt(hw, hh), pt(-hw, hh))
    }

    fun worldBounds(frame: TextBoxFrame): Rect2D =
        SketchGeometry.boundsOf(cornersWorld(frame))
            ?: Rect2D(frame.x, frame.y, frame.x + frame.width, frame.y + frame.height)

    fun hitTestWorld(
        frame: TextBoxFrame,
        worldPoint: Point2D,
        marginUnits: Float = 18f,
    ): Boolean {
        val c = center(frame)
        val dx = worldPoint.x - c.x
        val dy = worldPoint.y - c.y
        val rad = Math.toRadians((-frame.rotationDeg).toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val lx = dx * cosA - dy * sinA
        val ly = dx * sinA + dy * cosA
        return abs(lx) <= frame.width * 0.5f + marginUnits &&
            abs(ly) <= frame.height * 0.5f + marginUnits
    }

    /** Returns `[leftMidWorld, rightMidWorld]` width-resize handles along the box's rotated X axis. */
    fun widthResizeHandles(frame: TextBoxFrame): List<Point2D> {
        val c = center(frame)
        val hw = frame.width * 0.5f
        val rad = Math.toRadians(frame.rotationDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val leftMid = Point2D(c.x - hw * cosA, c.y - hw * sinA)
        val rightMid = Point2D(c.x + hw * cosA, c.y + hw * sinA)
        return listOf(leftMid, rightMid)
    }

    /**
     * Resizes [frame] horizontally while keeping the opposite edge anchored in rotated world space.
     * Height is kept as-is until the caller re-measures wrapped lines for [TextBoxFrame.width].
     */
    fun resizeWidthByHandle(
        frame: TextBoxFrame,
        isRightHandle: Boolean,
        targetWorld: Point2D,
        minWidth: Float = 220f,
        maxWidth: Float = 1900f,
    ): TextBoxFrame {
        val c = center(frame)
        val hw = frame.width * 0.5f
        val rad = Math.toRadians(frame.rotationDeg.toDouble())
        val ux = cos(rad).toFloat()
        val uy = sin(rad).toFloat()

        val anchorEdge = if (isRightHandle) {
            Point2D(c.x - hw * ux, c.y - hw * uy)
        } else {
            Point2D(c.x + hw * ux, c.y + hw * uy)
        }
        val sign = if (isRightHandle) 1f else -1f
        val dx = targetWorld.x - anchorEdge.x
        val dy = targetWorld.y - anchorEdge.y
        val projected = (dx * ux + dy * uy) * sign
        val newW = projected.coerceIn(minWidth, maxWidth)

        val newCenterX = anchorEdge.x + ux * (sign * newW * 0.5f)
        val newCenterY = anchorEdge.y + uy * (sign * newW * 0.5f)
        return frame.copy(
            x = newCenterX - newW * 0.5f,
            y = newCenterY - frame.height * 0.5f,
            width = newW,
        )
    }

    fun estimateHeightUnits(
        text: String,
        widthUnits: Float,
        fontSizeUnits: Float,
    ): Float {
        val safeW = (widthUnits - 24f).coerceAtLeast(fontSizeUnits)
        val avgCharW = (fontSizeUnits * 0.55f).coerceAtLeast(1f)
        val charsPerLine = (safeW / avgCharW).toInt().coerceAtLeast(1)
        val paragraphs = if (text.isEmpty()) listOf("") else text.split('\n')
        var totalLines = 0
        for (p in paragraphs) {
            totalLines += if (p.isEmpty()) 1 else ceil(p.length.toDouble() / charsPerLine).toInt().coerceAtLeast(1)
        }
        return maxOf(fontSizeUnits * 1.8f, totalLines * fontSizeUnits * 1.45f + 24f)
    }
}
