package com.archnote.core.ink

import androidx.ink.brush.Brush
import androidx.ink.brush.ExperimentalInkCustomBrushApi
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import com.archnote.core.model.WorldUnits
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.SketchGeometry

/**
 * Synthesizes immutable Ink [Stroke]s from parametric geometry or translated input batches
 * (PROJECT_SPEC §4.10, ADR-09).
 */
object GeometryStrokeFactory {
    fun createStraightSegmentStroke(
        start: Point2D,
        end: Point2D,
        brush: Brush,
        pressure: Float = 0.6f,
    ): Stroke {
        val points = SketchGeometry.sampleLineSegment(start, end, stepUnits = 5f)
        val batch = MutableStrokeInputBatch()
        points.forEachIndexed { idx, p ->
            batch.add(
                type = InputToolType.STYLUS,
                x = p.x,
                y = p.y,
                elapsedTimeMillis = idx * 4L,
                strokeUnitLengthCm = WorldUnits.STROKE_UNIT_LENGTH_CM,
                pressure = pressure,
            )
        }
        return Stroke(brush = brush, inputs = batch.toImmutable())
    }

    /**
     * Synthesizes a continuous stroke through [vertices], sampled every [stepUnits] (ADR-09).
     * Used for vector shapes (line, arrow, circle, triangle, rectangle…).
     */
    fun createPolylineStroke(
        vertices: List<Point2D>,
        brush: Brush,
        pressure: Float = 0.6f,
        stepUnits: Float = 5f,
    ): Stroke {
        val batch = MutableStrokeInputBatch()
        var idx = 0L
        fun add(p: Point2D) {
            batch.add(
                type = InputToolType.STYLUS,
                x = p.x,
                y = p.y,
                elapsedTimeMillis = idx * 4L,
                strokeUnitLengthCm = WorldUnits.STROKE_UNIT_LENGTH_CM,
                pressure = pressure,
            )
            idx++
        }
        for (i in 1 until vertices.size) {
            val seg = SketchGeometry.sampleLineSegment(vertices[i - 1], vertices[i], stepUnits)
            // skip the first point of every segment after the first to avoid duplicate inputs
            val from = if (i == 1) 0 else 1
            for (k in from until seg.size) add(seg[k])
        }
        if (idx == 0L && vertices.isNotEmpty()) add(vertices.first())
        return Stroke(brush = brush, inputs = batch.toImmutable())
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
