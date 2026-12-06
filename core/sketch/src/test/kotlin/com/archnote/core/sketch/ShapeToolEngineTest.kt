package com.archnote.core.sketch

import com.archnote.core.model.ShapeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ShapeToolEngineTest {

    private fun sampleSegment(a: Point2D, b: Point2D, steps: Int = 20): List<Point2D> =
        (0..steps).map { i ->
            val t = i.toFloat() / steps.toFloat()
            Point2D(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
        }

    @Test
    fun `detectCornerPolyline splits an L-corner into two crisp 90-degree joined segments`() {
        // Slightly hand-wobbly L-corner: horizontal leg (~400 units) + vertical leg (~350 units)
        val p0 = Point2D(100f, 100f)
        val corner = Point2D(500f, 108f) // ~1.1 deg off horizontal
        val p2 = Point2D(492f, 458f)     // ~1.3 deg off vertical
        val raw = sampleSegment(p0, corner, 24) + sampleSegment(corner, p2, 24).drop(1)

        val recognized = ShapeToolEngine.detectCornerPolyline(raw, angleSnapEnabled = true)
        assertNotNull("Expected L-corner to be recognized as POLYLINE", recognized)
        assertEquals(ShapeKind.POLYLINE, recognized!!.kind)
        assertEquals(3, recognized.points.size)

        val v0 = recognized.points[0]
        val v1 = recognized.points[1]
        val v2 = recognized.points[2]

        // Leg 1 snapped cleanly to 0 deg (horizontal)
        assertEquals(v0.y, v1.y, 1.0f)
        // Leg 2 snapped cleanly to 90 deg (vertical)
        assertEquals(v1.x, v2.x, 1.0f)
        val interiorDeg = PolylineMath.angleBetweenDeg(v0.x - v1.x, v0.y - v1.y, v2.x - v1.x, v2.y - v1.y)
        assertEquals(90f, interiorDeg, 1.0f)
    }

    @Test
    fun `detectCornerPolyline splits a U-bracket into three crisp joined segments`() {
        val a = Point2D(100f, 100f)
        val b = Point2D(104f, 420f)
        val c = Point2D(520f, 415f)
        val d = Point2D(515f, 105f)
        val raw = sampleSegment(a, b, 20) +
            sampleSegment(b, c, 20).drop(1) +
            sampleSegment(c, d, 20).drop(1)

        val recognized = ShapeToolEngine.detectCornerPolyline(raw, angleSnapEnabled = true)
        assertNotNull("Expected U-bracket to be recognized as POLYLINE", recognized)
        assertEquals(ShapeKind.POLYLINE, recognized!!.kind)
        assertEquals(4, recognized.points.size)

        // Check both interior corners are exact 90 degrees
        val pts = recognized.points
        val angle1 = PolylineMath.angleBetweenDeg(
            pts[0].x - pts[1].x, pts[0].y - pts[1].y,
            pts[2].x - pts[1].x, pts[2].y - pts[1].y,
        )
        val angle2 = PolylineMath.angleBetweenDeg(
            pts[1].x - pts[2].x, pts[1].y - pts[2].y,
            pts[3].x - pts[2].x, pts[3].y - pts[2].y,
        )
        assertEquals(90f, angle1, 1.5f)
        assertEquals(90f, angle2, 1.5f)
    }

    @Test
    fun `magnetic vertex snap snaps endpoints within snap radius to neighboring shape vertices`() {
        val existingRect = ShapeState(
            kind = ShapeKind.RECTANGLE,
            points = listOf(
                Point2D(200f, 200f),
                Point2D(600f, 200f),
                Point2D(600f, 500f),
                Point2D(200f, 500f),
            ),
        )

        // Endpoint 20 units away from top-right vertex (600, 200) -> should snap cleanly
        val nearVertex = Point2D(618f, 208f)
        val match = ShapeToolEngine.findMagneticSnap(nearVertex, listOf(existingRect), vertexSnapRadiusUnits = 45f)
        assertNotNull(match)
        assertEquals(SnapAnchorKind.VERTEX, match!!.kind)
        assertEquals(600f, match.snappedPoint.x, 0.01f)
        assertEquals(200f, match.snappedPoint.y, 0.01f)

        // Endpoint far away -> should NOT snap
        val farPoint = Point2D(900f, 900f)
        assertNull(ShapeToolEngine.findMagneticSnap(farPoint, listOf(existingRect), vertexSnapRadiusUnits = 45f))

        // Full shape snap connects a new line directly onto the rectangle's vertex with indicator
        val line = RecognizedShape(ShapeKind.LINE, listOf(nearVertex, Point2D(900f, 200f)))
        val snapped = ShapeToolEngine.snapShapeToNeighbors(line, listOf(existingRect))
        assertEquals(600f, snapped.shape.points[0].x, 0.01f)
        assertEquals(200f, snapped.shape.points[0].y, 0.01f)
        assertTrue(snapped.snapIndicators.size == 1)
    }

    @Test
    fun `computeFillArgb preserves RGB and applies 18 percent alpha`() {
        val fill = ShapeToolEngine.computeFillArgb(0xFF2449A8.toInt())
        val alpha = (fill ushr 24) and 0xFF
        val rgb = fill and 0x00FFFFFF
        assertEquals(0x2449A8, rgb)
        assertTrue("Expected ~45 alpha (~18%), got $alpha", abs(alpha - 45) <= 2)
    }
}
