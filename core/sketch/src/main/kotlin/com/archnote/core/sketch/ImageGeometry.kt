package com.archnote.core.sketch

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Normalized `[0, 1] x [0, 1]` crop parameters for a placed image.
 * [freehandPolygon] (when non-null with >= 3 points) defines a closed normalized freehand clip
 * inside the bounding box `[left, top, right, bottom]`.
 */
data class ImageCrop(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
    val freehandPolygon: List<Point2D>? = null,
) {
    val isFullImage: Boolean
        get() = left <= 0.001f && top <= 0.001f && right >= 0.999f && bottom >= 0.999f && freehandPolygon.isNullOrEmpty()
}

/**
 * World-space frame of a placed image (center `[x + width/2, y + height/2]`, rotated by [rotationDeg]).
 */
data class ImageFrame(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float = 0f,
)

/**
 * Pure-JVM math for placed image transforms, aspect-ratio-preserving corner resize,
 * hit testing, and non-destructive Rect / Freehand crop adjustments.
 */
object ImageGeometry {
    const val ROTATION_SNAP_WINDOW_DEG: Float = 3.0f
    const val ROTATION_MIN_RADIUS_UNITS: Float = 16f

    fun center(frame: ImageFrame): Point2D =
        Point2D(frame.x + frame.width * 0.5f, frame.y + frame.height * 0.5f)

    /**
     * Computes pointer angle in degrees around [center] in unrotated world/screen coordinates.
     * Returns `null` inside [minRadius] so tiny cursor crossings near the pivot never cause jitter.
     */
    fun computePointerAngleDeg(
        center: Point2D,
        pointer: Point2D,
        minRadius: Float = ROTATION_MIN_RADIUS_UNITS,
    ): Float? {
        val dx = (pointer.x - center.x).toDouble()
        val dy = (pointer.y - center.y).toDouble()
        if (hypot(dx, dy) < minRadius.toDouble()) return null
        return Math.toDegrees(atan2(dy, dx)).toFloat()
    }

    /**
     * Rotates [base] purely around its center without modifying `x`, `y`, `width`, or `height`,
     * snapping to multiples of 15° within ±[snapWindowDeg].
     */
    fun rotateFrame(
        base: ImageFrame,
        startAngleDeg: Float,
        currentAngleDeg: Float,
        snapWindowDeg: Float = ROTATION_SNAP_WINDOW_DEG,
    ): Pair<ImageFrame, AngleSnapResult> {
        val delta = RulerMath.normalizeDeltaDeg(currentAngleDeg - startAngleDeg)
        val snap = RulerMath.snapAngle(base.rotationDeg + delta, windowDeg = snapWindowDeg)
        return base.copy(rotationDeg = snap.angleDeg) to snap
    }

    /** Returns the world position of the top-center rotation handle at [offsetUnits] above the rotated frame. */
    fun rotationHandleWorld(frame: ImageFrame, offsetUnits: Float): Point2D {
        val c = center(frame)
        val dist = frame.height * 0.5f + offsetUnits
        val rad = Math.toRadians(frame.rotationDeg.toDouble())
        val sinA = sin(rad).toFloat()
        val cosA = cos(rad).toFloat()
        return Point2D(
            x = c.x + sinA * dist,
            y = c.y - cosA * dist,
        )
    }

    /** Returns `[TL, TR, BR, BL]` corners in world coordinates. */
    fun cornersWorld(frame: ImageFrame): List<Point2D> {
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

    fun worldBounds(frame: ImageFrame): Rect2D =
        SketchGeometry.boundsOf(cornersWorld(frame))
            ?: Rect2D(frame.x, frame.y, frame.x + frame.width, frame.y + frame.height)

    fun hitTestWorld(
        frame: ImageFrame,
        worldPoint: Point2D,
        marginUnits: Float = 0f,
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

    /**
     * Resizes [frame] by dragging corner [cornerIndex] (`0=TL, 1=TR, 2=BR, 3=BL`) to [targetWorld]
     * while preserving aspect ratio and keeping the opposite corner anchored in world space.
     */
    fun resizeByCorner(
        frame: ImageFrame,
        cornerIndex: Int,
        targetWorld: Point2D,
        minSizeUnits: Float = 80f,
    ): ImageFrame {
        val corners = cornersWorld(frame)
        val idx = cornerIndex.coerceIn(0, 3)
        val oppIdx = (idx + 2) % 4
        val opp = corners[oppIdx]

        val rad = Math.toRadians(frame.rotationDeg.toDouble())
        val ux = cos(rad).toFloat()
        val uy = sin(rad).toFloat()
        val vx = -uy
        val vy = ux

        val sx = if (idx == 1 || idx == 2) 1f else -1f
        val sy = if (idx == 2 || idx == 3) 1f else -1f

        val dx = targetWorld.x - opp.x
        val dy = targetWorld.y - opp.y
        val projW = (dx * ux + dy * uy) * sx
        val projH = (dx * vx + dy * vy) * sy

        val aspect = (frame.width / frame.height.coerceAtLeast(1f)).coerceIn(0.05f, 20f)
        val minW = if (aspect >= 1f) minSizeUnits * aspect else minSizeUnits
        val minH = if (aspect >= 1f) minSizeUnits else minSizeUnits / aspect

        val candW = max(projW, projH * aspect).coerceIn(minW, 6000f)
        val newW = candW
        val newH = (newW / aspect).coerceIn(minH, 6000f)
        val finalW = newH * aspect

        val newCenterX = opp.x + ux * (sx * finalW * 0.5f) + vx * (sy * newH * 0.5f)
        val newCenterY = opp.y + uy * (sx * finalW * 0.5f) + vy * (sy * newH * 0.5f)
        return ImageFrame(
            x = newCenterX - finalW * 0.5f,
            y = newCenterY - newH * 0.5f,
            width = finalW,
            height = newH,
            rotationDeg = frame.rotationDeg,
        )
    }

    fun normalizeCropRect(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        minSpan: Float = 0.08f,
    ): ImageCrop {
        val l = min(left, right).coerceIn(0f, 1f - minSpan)
        val t = min(top, bottom).coerceIn(0f, 1f - minSpan)
        val r = max(left, right).coerceIn(l + minSpan, 1f)
        val b = max(top, bottom).coerceIn(t + minSpan, 1f)
        return ImageCrop(left = l, top = t, right = r, bottom = b, freehandPolygon = null)
    }

    /**
     * Clamps a normalized freehand loop to `[0, 1] x [0, 1]` and simplifies via RDP so persistence
     * stays compact while keeping curved boundaries smooth. Returns null if the loop is degenerate.
     */
    fun simplifyAndNormalizeFreehandPolygon(pointsNormalized: List<Point2D>): List<Point2D>? {
        if (pointsNormalized.size < 3) return null
        val clamped = pointsNormalized.map {
            Point2D(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f))
        }
        val deduped = ArrayList<Point2D>(clamped.size)
        for (p in clamped) {
            if (deduped.isEmpty() || hypot((p.x - deduped.last().x).toDouble(), (p.y - deduped.last().y).toDouble()) > 0.004) {
                deduped.add(p)
            }
        }
        if (deduped.size < 3) return null
        val keptIndices = PolylineMath.rdpIndices(deduped, epsilon = 0.008f)
        val simplified = keptIndices.map { deduped[it] }
        if (simplified.size < 3) return null
        val bounds = SketchGeometry.boundsOf(simplified) ?: return null
        if (bounds.width < 0.04f || bounds.height < 0.04f) return null
        return simplified
    }

    fun polygonBounds(polygon: List<Point2D>): Rect2D =
        SketchGeometry.boundsOf(polygon) ?: Rect2D(0f, 0f, 1f, 1f)

    /**
     * Tightly trims normalized crop bounds to the freehand polygon's bounding box so zero empty
     * transparent margins remain around a freehand cutout.
     */
    fun trimFreehandCrop(crop: ImageCrop): ImageCrop {
        val poly = crop.freehandPolygon
        if (poly == null || poly.size < 3) return crop
        val b = polygonBounds(poly)
        val l = b.left.coerceIn(0f, 0.96f)
        val t = b.top.coerceIn(0f, 0.96f)
        val r = b.right.coerceIn((l + 0.04f).coerceAtMost(1f), 1f)
        val bot = b.bottom.coerceIn((t + 0.04f).coerceAtMost(1f), 1f)
        return crop.copy(left = l, top = t, right = r, bottom = bot)
    }

    /**
     * Given the current displayed [frame] (showing [oldCrop]) and a [newCrop] in full-image `[0, 1]`
     * normalized coordinates, updates [ImageFrame] so uncropped pixels stay anchored at their exact
     * world size and position while preserving the bitmap's natural aspect ratio.
     */
    fun applyCropAdjustingFrame(
        frame: ImageFrame,
        oldCrop: ImageCrop,
        newCrop: ImageCrop,
        naturalBitmapWidthPx: Int? = null,
        naturalBitmapHeightPx: Int? = null,
    ): Pair<ImageFrame, ImageCrop> {
        val trimmedOld = trimFreehandCrop(oldCrop)
        val trimmedNew = trimFreehandCrop(newCrop)
        val oldWFrac = (trimmedOld.right - trimmedOld.left).coerceIn(0.04f, 1f)
        val oldHFrac = (trimmedOld.bottom - trimmedOld.top).coerceIn(0.04f, 1f)
        val fullW = frame.width / oldWFrac
        val fullH = if (naturalBitmapWidthPx != null && naturalBitmapWidthPx > 0 &&
            naturalBitmapHeightPx != null && naturalBitmapHeightPx > 0
        ) {
            fullW / (naturalBitmapWidthPx.toFloat() / naturalBitmapHeightPx.toFloat())
        } else {
            frame.height / oldHFrac
        }

        val rad = Math.toRadians(frame.rotationDeg.toDouble())
        val ux = cos(rad).toFloat()
        val uy = sin(rad).toFloat()
        val vx = -uy
        val vy = ux

        val oldCenter = center(frame)
        val oldCropCenterX = (trimmedOld.left + trimmedOld.right) * 0.5f
        val oldCropCenterY = (trimmedOld.top + trimmedOld.bottom) * 0.5f
        val newCropCenterX = (trimmedNew.left + trimmedNew.right) * 0.5f
        val newCropCenterY = (trimmedNew.top + trimmedNew.bottom) * 0.5f

        val deltaLocalX = (newCropCenterX - oldCropCenterX) * fullW
        val deltaLocalY = (newCropCenterY - oldCropCenterY) * fullH

        val newCenterX = oldCenter.x + ux * deltaLocalX + vx * deltaLocalY
        val newCenterY = oldCenter.y + uy * deltaLocalX + vy * deltaLocalY

        val newW = fullW * (trimmedNew.right - trimmedNew.left).coerceIn(0.04f, 1f)
        val newH = fullH * (trimmedNew.bottom - trimmedNew.top).coerceIn(0.04f, 1f)

        return ImageFrame(
            x = newCenterX - newW * 0.5f,
            y = newCenterY - newH * 0.5f,
            width = newW,
            height = newH,
            rotationDeg = frame.rotationDeg,
        ) to trimmedNew
    }

    /**
     * Returns the full uncropped image rectangle in frame-centered local coordinates
     * (where the visible cropped frame is `[-width/2, -height/2, +width/2, +height/2]`).
     */
    fun fullSourceRectInFrameLocal(
        width: Float,
        height: Float,
        crop: ImageCrop,
    ): Rect2D {
        val trimmed = trimFreehandCrop(crop)
        val wFrac = (trimmed.right - trimmed.left).coerceIn(0.04f, 1f)
        val hFrac = (trimmed.bottom - trimmed.top).coerceIn(0.04f, 1f)
        val fullW = width / wFrac
        val fullH = height / hFrac
        val cropCenterX = (trimmed.left + trimmed.right) * 0.5f
        val cropCenterY = (trimmed.top + trimmed.bottom) * 0.5f
        val originX = -cropCenterX * fullW
        val originY = -cropCenterY * fullH
        return Rect2D(originX, originY, originX + fullW, originY + fullH)
    }

    /**
     * `ContentScale.Fit` destination rectangle inside [srcRect] preserving exact bitmap aspect ratio.
     */
    fun fitDestRectPreservingAspect(
        srcRect: Rect2D,
        bitmapWidth: Int,
        bitmapHeight: Int,
    ): Rect2D {
        if (bitmapWidth <= 0 || bitmapHeight <= 0 || srcRect.width <= 0f || srcRect.height <= 0f) {
            return srcRect
        }
        val bmpAspect = bitmapWidth.toFloat() / bitmapHeight.toFloat()
        val rectAspect = srcRect.width / srcRect.height
        if (abs(bmpAspect - rectAspect) <= 1e-3f) return srcRect
        return if (bmpAspect > rectAspect) {
            val fitW = srcRect.width
            val fitH = fitW / bmpAspect
            val top = (srcRect.top + srcRect.bottom) * 0.5f - fitH * 0.5f
            Rect2D(srcRect.left, top, srcRect.right, top + fitH)
        } else {
            val fitH = srcRect.height
            val fitW = fitH * bmpAspect
            val left = (srcRect.left + srcRect.right) * 0.5f - fitW * 0.5f
            Rect2D(left, srcRect.top, left + fitW, srcRect.bottom)
        }
    }
}
