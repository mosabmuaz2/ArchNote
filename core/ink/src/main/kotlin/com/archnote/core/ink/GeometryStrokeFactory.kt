package com.archnote.core.ink

import androidx.ink.brush.Brush
import androidx.ink.brush.ExperimentalInkCustomBrushApi
import androidx.ink.brush.InputToolType
import androidx.ink.geometry.ImmutableBox
import androidx.ink.geometry.ImmutableVec
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import com.archnote.core.model.BrushKind
import com.archnote.core.model.LineStyle
import com.archnote.core.model.WorldUnits
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.SketchGeometry
import com.archnote.core.sketch.StampPolyline
import com.archnote.core.sketch.StrokeStabilizer
import com.archnote.core.sketch.TimedPoint2D
import kotlin.math.hypot

data class ProjectedStrokeSample(
    val x: Float,
    val y: Float,
    val pressure: Float,
    val elapsedTimeMs: Long,
)

data class TimedStrokePoint(
    val x: Float,
    val y: Float,
    val elapsedTimeMs: Long,
)

/**
 * Synthesizes immutable Ink [Stroke]s from parametric geometry or translated input batches
 * (PROJECT_SPEC §4.10, ADR-09).
 */
object GeometryStrokeFactory {
    private fun safePressure(pressure: Float): Float =
        if (pressure.isFinite()) pressure.coerceIn(0.05f, 1f) else 0.6f

    fun createStraightSegmentStroke(
        start: Point2D,
        end: Point2D,
        brush: Brush,
        pressure: Float = 0.6f,
    ): Stroke {
        val safeP = safePressure(pressure)
        val points = SketchGeometry.sampleLineSegment(start, end, stepUnits = 5f)
        val batch = MutableStrokeInputBatch()
        var lastX = Float.NaN
        var lastY = Float.NaN
        var lastTimeMs = -4L
        for (p in points) {
            if (!p.x.isFinite() || !p.y.isFinite()) continue
            if (lastX.isFinite() && hypot((p.x - lastX).toDouble(), (p.y - lastY).toDouble()) < 1e-3) {
                continue
            }
            lastTimeMs += 4L
            batch.add(
                type = InputToolType.STYLUS,
                x = p.x,
                y = p.y,
                elapsedTimeMillis = lastTimeMs,
                strokeUnitLengthCm = WorldUnits.STROKE_UNIT_LENGTH_CM,
                pressure = safeP,
            )
            lastX = p.x
            lastY = p.y
        }
        return Stroke(brush = brush, inputs = batch.toImmutable())
    }

    /**
     * Synthesizes a continuous stroke through [vertices], sampled every [stepUnits] (ADR-09).
     * Used for vector shapes (line, arrow, circle, triangle, rectangle…).
     * Strictly enforces finite coordinates, deduplicates zero-length consecutive points,
     * and guarantees strictly increasing `elapsedTimeMillis` so `androidx.ink` never throws.
     */
    fun createPolylineStroke(
        vertices: List<Point2D>,
        brush: Brush,
        pressure: Float = 0.6f,
        stepUnits: Float = 5f,
    ): Stroke {
        val safeP = safePressure(pressure)
        val safeStep = if (stepUnits.isFinite() && stepUnits > 0.1f) stepUnits else 5f
        val finiteVertices = vertices.filter { it.x.isFinite() && it.y.isFinite() }
        val batch = MutableStrokeInputBatch()
        var lastX = Float.NaN
        var lastY = Float.NaN
        var lastTimeMs = -4L
        fun add(p: Point2D) {
            if (!p.x.isFinite() || !p.y.isFinite()) return
            if (lastX.isFinite() && hypot((p.x - lastX).toDouble(), (p.y - lastY).toDouble()) < 1e-3) {
                return
            }
            lastTimeMs += 4L
            batch.add(
                type = InputToolType.STYLUS,
                x = p.x,
                y = p.y,
                elapsedTimeMillis = lastTimeMs,
                strokeUnitLengthCm = WorldUnits.STROKE_UNIT_LENGTH_CM,
                pressure = safeP,
            )
            lastX = p.x
            lastY = p.y
        }
        for (i in 1 until finiteVertices.size) {
            val seg = SketchGeometry.sampleLineSegment(finiteVertices[i - 1], finiteVertices[i], safeStep)
            for (k in seg.indices) add(seg[k])
        }
        if (batch.isEmpty() && finiteVertices.isNotEmpty()) {
            add(finiteVertices.first())
        }
        return Stroke(brush = brush, inputs = batch.toImmutable())
    }

    /**
     * Builds a crisp [Stroke] from projected ruler samples, deduplicating sub-0.5-unit jitter,
     * subdividing long straight spans every 5 world units (0.5 mm) with interpolated pressure/time,
     * and ensuring strictly increasing timestamps for `androidx.ink`.
     */
    fun createProjectedStroke(
        samples: List<ProjectedStrokeSample>,
        brush: Brush,
    ): Stroke {
        val deduped = ArrayList<ProjectedStrokeSample>(samples.size)
        for (i in samples.indices) {
            val s = samples[i]
            if (!s.x.isFinite() || !s.y.isFinite()) continue
            val prev = deduped.lastOrNull()
            if (prev == null ||
                i == samples.lastIndex ||
                hypot((s.x - prev.x).toDouble(), (s.y - prev.y).toDouble()) >= 0.5
            ) {
                deduped.add(s)
            }
        }
        val batch = MutableStrokeInputBatch()
        var lastTimeMs = -1L
        var lastAddedX = Float.NaN
        var lastAddedY = Float.NaN
        fun addSample(x: Float, y: Float, pressure: Float, desiredTimeMs: Long) {
            if (!x.isFinite() || !y.isFinite()) return
            if (lastAddedX.isFinite() && hypot((x - lastAddedX).toDouble(), (y - lastAddedY).toDouble()) < 1e-3) {
                return
            }
            val t = maxOf(desiredTimeMs.coerceAtLeast(0L), lastTimeMs + 1L)
            lastTimeMs = t
            lastAddedX = x
            lastAddedY = y
            batch.add(
                type = InputToolType.STYLUS,
                x = x,
                y = y,
                elapsedTimeMillis = t,
                strokeUnitLengthCm = WorldUnits.STROKE_UNIT_LENGTH_CM,
                pressure = safePressure(pressure),
            )
        }
        if (deduped.size == 1) {
            val s = deduped.first()
            addSample(s.x, s.y, s.pressure, s.elapsedTimeMs)
        } else if (deduped.size >= 2) {
            val first = deduped.first()
            addSample(first.x, first.y, first.pressure, first.elapsedTimeMs)
            for (i in 1 until deduped.size) {
                val a = deduped[i - 1]
                val b = deduped[i]
                val dist = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
                val steps = (dist / 5f).toInt().coerceAtLeast(1)
                for (k in 1..steps) {
                    val frac = k.toFloat() / steps.toFloat()
                    val x = a.x + (b.x - a.x) * frac
                    val y = a.y + (b.y - a.y) * frac
                    val p = a.pressure + (b.pressure - a.pressure) * frac
                    val dt = (b.elapsedTimeMs - a.elapsedTimeMs).coerceAtLeast(steps.toLong())
                    val t = a.elapsedTimeMs + (dt * k) / steps
                    addSample(x, y, p, t)
                }
            }
        }
        return Stroke(brush = brush, inputs = batch.toImmutable())
    }

    /**
     * Synthesizes one TRUE-color [Stroke] per [StampPolyline] (ADR-09).
     * Hatching sub-strokes (`widthMultiplier < 0.9f`) always use [LineStyle.SOLID] so ground hatches stay crisp.
     */
    fun createStampStrokes(
        polylines: List<StampPolyline>,
        brushKind: BrushKind,
        lineStyle: LineStyle,
        trueColorArgb: Int,
        baseSizeUnits: Float,
        brushRegistry: BrushRegistry,
    ): List<Stroke> = polylines.mapNotNull { poly ->
        if (poly.points.size < 2) return@mapNotNull null
        val effectiveStyle = poly.lineStyleOverride
            ?: if (poly.widthMultiplier < 0.9f) LineStyle.SOLID else lineStyle
        val size = (baseSizeUnits * poly.widthMultiplier).coerceAtLeast(1.8f)
        val brush = brushRegistry.createBrush(
            kind = brushKind,
            lineStyle = effectiveStyle,
            colorArgb = trueColorArgb,
            sizeUnits = size,
        ).second
        createPolylineStroke(poly.points, brush)
    }

    fun unionBounds(strokes: List<Stroke>, fallback: ImmutableBox): ImmutableBox {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var any = false
        for (s in strokes) {
            val box = s.shape.computeBoundingBox() ?: continue
            if (box.xMin < minX) minX = box.xMin
            if (box.yMin < minY) minY = box.yMin
            if (box.xMax > maxX) maxX = box.xMax
            if (box.yMax > maxY) maxY = box.yMax
            any = true
        }
        return if (any) {
            ImmutableBox.fromTwoPoints(ImmutableVec(minX, minY), ImmutableVec(maxX, maxY))
        } else {
            fallback
        }
    }

    /** Returns all stroke input positions in world coordinates (no down-sampling). */
    fun strokeInputPoints(stroke: Stroke): List<Point2D> {
        val inputs = stroke.inputs
        val scratch = StrokeInput()
        return List(inputs.size) { i ->
            inputs.populate(i, scratch)
            Point2D(scratch.x, scratch.y)
        }
    }

    /** Returns all stroke input positions + elapsed timestamps in world coordinates. */
    fun strokeTimedPoints(stroke: Stroke): List<TimedStrokePoint> {
        val inputs = stroke.inputs
        val scratch = StrokeInput()
        return List(inputs.size) { i ->
            inputs.populate(i, scratch)
            TimedStrokePoint(scratch.x, scratch.y, scratch.elapsedTimeMillis)
        }
    }

    /**
     * Produces a translated copy of [stroke] in world coordinates (used by Lasso move).
     * Preserves all stylus telemetry (pressure, tilt, orientation, unit length, timestamps, noiseSeed).
     */
    @OptIn(ExperimentalInkCustomBrushApi::class)
    fun translateStroke(stroke: Stroke, dxWorld: Float, dyWorld: Float): Stroke {
        if (dxWorld == 0f && dyWorld == 0f) return stroke
        val src = stroke.inputs
        if (src.isEmpty()) return stroke
        val dst = MutableStrokeInputBatch()
        dst.setNoiseSeed(src.getNoiseSeed())
        val scratch = StrokeInput()
        for (i in 0 until src.size) {
            src.populate(i, scratch)
            scratch.update(
                x = scratch.x + dxWorld,
                y = scratch.y + dyWorld,
                elapsedTimeMillis = scratch.elapsedTimeMillis,
                toolType = scratch.toolType,
                strokeUnitLengthCm = scratch.strokeUnitLengthCm,
                pressure = scratch.pressure,
                tiltRadians = scratch.tiltRadians,
                orientationRadians = scratch.orientationRadians,
            )
            dst.add(scratch)
        }
        return Stroke(brush = stroke.brush, inputs = dst.toImmutable())
    }

    /**
     * Reprojects a finished wet [stroke] recorded under [fromTransform] into exact page-local
     * `0.1 mm` coordinates of [toTransform] via `screen = fromTransform.worldToScreen(w)` then
     * `w' = toTransform.screenToWorld(screen)`. Zero double-offset and preserves all stylus telemetry.
     */
    @OptIn(ExperimentalInkCustomBrushApi::class)
    fun reprojectStrokeBetweenTransforms(
        stroke: Stroke,
        fromTransform: PageViewportTransform,
        toTransform: PageViewportTransform,
    ): Stroke {
        val fromScale = fromTransform.scale
        val toScale = toTransform.scale
        val sameScale = kotlin.math.abs(fromScale - toScale) < 1e-4f
        if (sameScale) {
            val dxWorld = (fromTransform.pageLeftPx - toTransform.pageLeftPx) / toScale
            val dyWorld = (fromTransform.pageTopPx - toTransform.pageTopPx) / toScale
            if (kotlin.math.abs(dxWorld) < 1e-3f && kotlin.math.abs(dyWorld) < 1e-3f) {
                return stroke
            }
            return translateStroke(stroke, dxWorld, dyWorld)
        }
        val src = stroke.inputs
        if (src.isEmpty()) return stroke
        val dst = MutableStrokeInputBatch()
        dst.setNoiseSeed(src.getNoiseSeed())
        val scratch = StrokeInput()
        for (i in 0 until src.size) {
            src.populate(i, scratch)
            val screenPt = fromTransform.worldToScreen(scratch.x, scratch.y)
            val targetPt = toTransform.screenToWorld(screenPt.x, screenPt.y)
            scratch.update(
                x = targetPt.x,
                y = targetPt.y,
                elapsedTimeMillis = scratch.elapsedTimeMillis,
                toolType = scratch.toolType,
                strokeUnitLengthCm = scratch.strokeUnitLengthCm,
                pressure = scratch.pressure,
                tiltRadians = scratch.tiltRadians,
                orientationRadians = scratch.orientationRadians,
            )
            dst.add(scratch)
        }
        return Stroke(brush = stroke.brush, inputs = dst.toImmutable())
    }

    /**
     * Applies zero-phase adaptive 1€ stroke stabilization to a completed [stroke] while preserving
     * noise seed, tool type, unit length, timestamps, tilt, and orientation.
     */
    @OptIn(ExperimentalInkCustomBrushApi::class)
    fun stabilizeStroke(stroke: Stroke, stabilizationPercent: Int): Stroke {
        val src = stroke.inputs
        if (stabilizationPercent <= 0 || src.size < 4) return stroke
        val scratch = StrokeInput()
        val rawTimed = ArrayList<TimedPoint2D>(src.size)
        for (i in 0 until src.size) {
            src.populate(i, scratch)
            rawTimed.add(
                TimedPoint2D(
                    x = scratch.x,
                    y = scratch.y,
                    elapsedTimeMillis = scratch.elapsedTimeMillis,
                    pressure = scratch.pressure,
                ),
            )
        }
        val stabilized = StrokeStabilizer.stabilize(rawTimed, stabilizationPercent)
        val dst = MutableStrokeInputBatch()
        dst.setNoiseSeed(src.getNoiseSeed())
        for (i in 0 until src.size) {
            src.populate(i, scratch)
            val sp = stabilized[i]
            scratch.update(
                x = sp.x,
                y = sp.y,
                elapsedTimeMillis = scratch.elapsedTimeMillis,
                toolType = scratch.toolType,
                strokeUnitLengthCm = scratch.strokeUnitLengthCm,
                pressure = sp.pressure,
                tiltRadians = scratch.tiltRadians,
                orientationRadians = scratch.orientationRadians,
            )
            dst.add(scratch)
        }
        return Stroke(brush = stroke.brush, inputs = dst.toImmutable())
    }

    /**
     * Samples up to [maxSamples] world points from a stroke for fast Lasso polygon hit testing.
     */
    fun sampleStrokePoints(stroke: Stroke, maxSamples: Int = 40): List<Point2D> {
        val inputs = stroke.inputs
        val count = inputs.size
        if (count == 0) return emptyList()
        val step = (count / maxSamples).coerceAtLeast(1)
        val scratch = StrokeInput()
        val result = ArrayList<Point2D>((count / step) + 2)
        var i = 0
        while (i < count) {
            inputs.populate(i, scratch)
            result.add(Point2D(scratch.x, scratch.y))
            i += step
        }
        if ((count - 1) % step != 0) {
            inputs.populate(count - 1, scratch)
            result.add(Point2D(scratch.x, scratch.y))
        }
        return result
    }
}
