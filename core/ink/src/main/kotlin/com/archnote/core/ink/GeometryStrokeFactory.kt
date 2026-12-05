package com.archnote.core.ink

import androidx.ink.brush.Brush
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
     * Produces a translated copy of [stroke] in world coordinates (used by Lasso move).
     */
    fun translateStroke(stroke: Stroke, dxWorld: Float, dyWorld: Float): Stroke {
        val src = stroke.inputs
        val dst = MutableStrokeInputBatch()
        val scratch = StrokeInput()
        for (i in 0 until src.size) {
            src.populate(i, scratch)
            dst.add(
                type = scratch.toolType,
                x = scratch.x + dxWorld,
                y = scratch.y + dyWorld,
                elapsedTimeMillis = scratch.elapsedTimeMillis,
                strokeUnitLengthCm = scratch.strokeUnitLengthCm,
                pressure = scratch.pressure,
                tiltRadians = scratch.tiltRadians,
                orientationRadians = scratch.orientationRadians,
            )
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
