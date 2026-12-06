package com.archnote.core.sketch

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class ScribbleDetectorTest {
    private val detector = ScribbleDetector()

    /**
     * True overlapping back-and-forth scribble: [passes] sweeps of [width] units oscillating across
     * the same central band (tiny vertical drift [rise] so passes cross back over earlier passes).
     */
    private fun scribbleOverlapping(
        passes: Int,
        width: Float = 200f,
        rise: Float = 4f,
        step: Float = 5f,
    ): List<Point2D> {
        val pts = ArrayList<Point2D>()
        for (pass in 0 until passes) {
            val y0 = if (pass % 2 == 0) pass * rise else (pass + 1) * rise
            val y1 = if (pass % 2 == 0) (pass + 1) * rise else (pass - 0.5f) * rise
            val n = (width / step).toInt()
            for (i in 0..n) {
                val t = i / n.toFloat()
                val x = if (pass % 2 == 0) width * t else width * (1f - t)
                val jitterY = sin(t * PI).toFloat() * 14f * if (pass % 2 == 0) 1f else -1f
                pts.add(Point2D(x, y0 + (y1 - y0) * t + jitterY))
            }
        }
        return pts
    }

    /** Rotates a polyline by [angleDeg] around the origin. */
    private fun rotatePoints(points: List<Point2D>, angleDeg: Float): List<Point2D> {
        val rad = angleDeg * PI / 180.0
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        return points.map { p -> Point2D(p.x * c - p.y * s, p.x * s + p.y * c) }
    }

    /** Generates a smooth cursive loop / wave sequence progressing rightward along X. */
    private fun cursiveConnectedHallo(): List<Point2D> {
        val pts = ArrayList<Point2D>()
        // 'H' crossbar exit into 'a' loop, then tall 'l', 'l', and 'o'
        fun addArc(cx: Float, cy: Float, rx: Float, ry: Float, startDeg: Float, endDeg: Float, steps: Int = 24) {
            for (i in 0..steps) {
                val a = (startDeg + (endDeg - startDeg) * (i / steps.toFloat())) * PI / 180.0
                pts.add(Point2D(cx + rx * cos(a).toFloat(), cy + ry * sin(a).toFloat()))
            }
        }
        // Horizontal connector from H crossbar into 'a'
        pts.addAll(PolylineMath.resample(listOf(Point2D(0f, 50f), Point2D(40f, 50f)), 4f))
        // 'a' counter-clockwise oval + downstroke
        addArc(cx = 65f, cy = 50f, rx = 25f, ry = 25f, startDeg = -20f, endDeg = 340f)
        pts.addAll(PolylineMath.resample(listOf(Point2D(90f, 50f), Point2D(95f, 75f), Point2D(120f, 65f)), 4f))
        // Tall 'l' loop #1
        addArc(cx = 140f, cy = 25f, rx = 20f, ry = 65f, startDeg = 90f, endDeg = -250f, steps = 32)
        // Tall 'l' loop #2
        addArc(cx = 190f, cy = 25f, rx = 20f, ry = 65f, startDeg = 90f, endDeg = -250f, steps = 32)
        // 'o' loop + exit tail
        addArc(cx = 245f, cy = 55f, rx = 24f, ry = 24f, startDeg = 180f, endDeg = -170f)
        pts.addAll(PolylineMath.resample(listOf(Point2D(268f, 50f), Point2D(295f, 45f)), 4f))
        return PolylineMath.resample(pts, 4f)
    }

    /** Connected cursive "Ha" where the 'a' stroke loops back and briefly grazes the 'H' crossbar. */
    private fun cursiveHaTouchingH(): Pair<List<Point2D>, List<Point2D>> {
        // Stroke 1: 'H' left stem, right stem, crossbar
        val hLeft = PolylineMath.resample(listOf(Point2D(20f, 0f), Point2D(20f, 90f)), 4f)
        val hBar = PolylineMath.resample(listOf(Point2D(20f, 45f), Point2D(65f, 45f)), 4f)
        // Stroke 2: cursive 'a' that grazes x=60,y=45 of H crossbar once and continues
        val aPts = ArrayList<Point2D>()
        for (i in 0..36) {
            val a = (-30.0 + 360.0 * i / 36.0) * PI / 180.0
            // Leftmost point of loop touches x=58, y=45 (single graze on H crossbar!)
            aPts.add(Point2D(83f + 26f * cos(a).toFloat(), 48f + 24f * sin(a).toFloat()))
        }
        aPts.addAll(PolylineMath.resample(listOf(Point2D(108f, 48f), Point2D(115f, 75f), Point2D(140f, 65f)), 4f))
        return (hLeft + hBar) to PolylineMath.resample(aPts, 4f)
    }

    @Test
    fun denseZigzagIsScribble() {
        val result = detector.detect(scribbleOverlapping(passes = 8))
        assertThat(result).isNotNull()
        assertThat(result!!.reversals).isAtLeast(4)
        assertThat(result.selfIntersections).isAtLeast(3)
        assertThat(result.centralBandPasses).isAtLeast(3)
        assertThat(result.pathToMaxDimension).isAtLeast(4.2f)
        assertThat(result.overlapDensity).isAtLeast(0.4f)
    }

    @Test
    fun diagonalAndVerticalScribblesAreDetectedViaPcaAxis() {
        val diag = rotatePoints(scribbleOverlapping(passes = 8), angleDeg = 38f)
        assertThat(detector.detect(diag)).isNotNull()

        val vert = rotatePoints(scribbleOverlapping(passes = 8), angleDeg = 90f)
        assertThat(detector.detect(vert)).isNotNull()
    }

    @Test
    fun noisyScribbleIsStillDetected() {
        val noisy = scribbleOverlapping(passes = 9).mapIndexed { i, p ->
            Point2D(p.x + ((i * 7) % 5 - 2), p.y + ((i * 11) % 5 - 2))
        }
        assertThat(detector.detect(noisy)).isNotNull()
    }

    @Test
    fun cursiveHaTouchingHDoesNotTriggerErase() {
        val (hStroke, aStroke) = cursiveHaTouchingH()
        assertThat(detector.detect(aStroke)).isNull()

        val hBounds = SketchGeometry.boundsOf(hStroke)!!
        val targets = listOf(ScribbleTarget(id = "H", polylines = listOf(hStroke), bounds = hBounds))
        assertThat(detector.evaluateScribbleErase(aStroke, targets)).isEmpty()
        // Even if findScrubbedTargetIds is queried directly, a single grazing touch MUST NOT erase H
        assertThat(detector.findScrubbedTargetIds(aStroke, targets)).isEmpty()
    }

    @Test
    fun cursiveHalloWithTallLoopsDoesNotTriggerScribble() {
        val hallo = cursiveConnectedHallo()
        assertThat(detector.detect(hallo)).isNull()
    }

    @Test
    fun rapidMmmAndWwwWavesDoNotTriggerScribble() {
        // Rounded "mmmm" (4 humps progressing rightward)
        val mWave = List(160) { i ->
            val t = i / 159f
            val x = t * 320f
            val y = 50f - kotlin.math.abs(sin(t * 4.0 * PI)).toFloat() * 45f
            Point2D(x, y)
        }
        assertThat(detector.detect(mWave)).isNull()

        // Spiky "wwww" progressing rightward
        val wWave = PolylineMath.resample(
            listOf(
                Point2D(0f, 0f), Point2D(25f, 70f), Point2D(50f, 10f), Point2D(75f, 70f),
                Point2D(100f, 10f), Point2D(125f, 70f), Point2D(150f, 10f), Point2D(175f, 70f),
                Point2D(200f, 0f),
            ),
            4f,
        )
        assertThat(detector.detect(wWave)).isNull()
    }

    @Test
    fun arabicConnectedTeethTouchingAdjacentLetterDoesNotTriggerErase() {
        // Right-to-left Arabic Seen/Sheen (س): 3 compact rounded teeth + final bowl touching an adjacent Alef
        val alef = PolylineMath.resample(listOf(Point2D(230f, -40f), Point2D(230f, 60f)), 4f)
        val seenPts = ArrayList<Point2D>()
        // Initial stroke grazing near Alef at x=228, then 3 RTL teeth, then deep bowl
        seenPts.addAll(PolylineMath.resample(listOf(Point2D(228f, 35f), Point2D(210f, 35f)), 4f))
        for (tooth in 0 until 3) {
            val startX = 210f - tooth * 32f
            for (k in 0..16) {
                val t = k / 16f
                val x = startX - t * 32f
                val y = 35f - sin(t * PI).toFloat() * 24f
                seenPts.add(Point2D(x, y))
            }
        }
        // Final rounded bowl sweeping down and left
        for (k in 0..24) {
            val a = (0.0 + 180.0 * k / 24.0) * PI / 180.0
            seenPts.add(Point2D(82f - 34f * cos(a).toFloat(), 35f + 42f * sin(a).toFloat()))
        }
        val seen = PolylineMath.resample(seenPts, 4f)
        assertThat(detector.detect(seen)).isNull()

        val targets = listOf(ScribbleTarget(id = "alef", polylines = listOf(alef), bounds = SketchGeometry.boundsOf(alef)!!))
        assertThat(detector.evaluateScribbleErase(seen, targets)).isEmpty()
    }

    @Test
    fun tightSignatureWithLoopsAndUnderlineDoesNotTriggerScribble() {
        val sig = ArrayList<Point2D>()
        // 3 slanted cursive signature loops + return underline flourish
        for (loop in 0 until 3) {
            val cx = 40f + loop * 55f
            for (k in 0..28) {
                val a = (k / 28.0) * 2.0 * PI
                sig.add(Point2D(cx + 22f * cos(a).toFloat() + k * 0.5f, 40f + 35f * sin(a).toFloat()))
            }
        }
        sig.addAll(PolylineMath.resample(listOf(Point2D(190f, 75f), Point2D(30f, 88f)), 4f))
        val resampledSig = PolylineMath.resample(sig, 4f)
        assertThat(detector.detect(resampledSig)).isNull()
    }

    @Test
    fun scribbleErasesOnlyScrubbedWordAndLeavesNearbyAndGrazedWordsIntact() {
        // Target 1: word inside scribble zone (crossed repeatedly)
        val scrubbedStroke = PolylineMath.resample(
            listOf(Point2D(30f, 20f), Point2D(170f, 20f), Point2D(100f, 0f), Point2D(100f, 45f)),
            4f,
        )
        // Target 2: adjacent letter only grazed ONCE at a single bottom edge (y=30)
        val grazedStroke = PolylineMath.resample(
            listOf(Point2D(200f, 30f), Point2D(200f, 95f), Point2D(250f, 95f)),
            4f,
        )
        // Target 3: nearby word well outside the scribble
        val nearbyWord = PolylineMath.resample(
            listOf(Point2D(320f, 0f), Point2D(420f, 40f)),
            4f,
        )

        val scribble = scribbleOverlapping(passes = 8, width = 200f, rise = 4f, step = 4f)
        val targets = listOf(
            ScribbleTarget("scrubbed", listOf(scrubbedStroke), SketchGeometry.boundsOf(scrubbedStroke)!!),
            ScribbleTarget("grazed", listOf(grazedStroke), SketchGeometry.boundsOf(grazedStroke)!!),
            ScribbleTarget("nearby", listOf(nearbyWord), SketchGeometry.boundsOf(nearbyWord)!!),
        )

        val erased = detector.evaluateScribbleErase(scribble, targets)
        assertThat(erased).containsExactly("scrubbed")
    }

    @Test
    fun straightLineIsNotScribble() {
        val line = List(60) { Point2D(it * 10f, it * 2f) }
        assertThat(detector.detect(line)).isNull()
    }

    @Test
    fun circleIsNotScribble() {
        val circle = List(121) {
            val a = 2.0 * PI * it / 120
            Point2D(300f + 150f * cos(a).toFloat(), 300f + 150f * sin(a).toFloat())
        }
        assertThat(detector.detect(circle)).isNull()
    }

    @Test
    fun pointedWLetterIsNotScribble() {
        val w = listOf(
            Point2D(0f, 0f), Point2D(40f, 60f), Point2D(80f, 0f), Point2D(120f, 60f), Point2D(160f, 0f),
        )
        val dense = PolylineMath.resample(w, 4f)
        assertThat(detector.detect(dense)).isNull()
    }

    @Test
    fun slowWaveHandwritingIsNotScribble() {
        val wave = List(200) {
            val x = it * 5f
            Point2D(x, 40f * sin(x / 40f))
        }
        assertThat(detector.detect(wave)).isNull()
    }

    @Test
    fun fewerThanFourReversalsAreNotEnough() {
        // 4 passes = 3 reversals (< 4 required)
        assertThat(detector.detect(scribbleOverlapping(passes = 4))).isNull()
    }

    @Test
    fun tinyMarkIsIgnored() {
        assertThat(detector.detect(scribbleOverlapping(passes = 8, width = 20f, rise = 2f, step = 2f))).isNull()
    }

    @Test
    fun oversizedZigzagIsNotCompact() {
        assertThat(detector.detect(scribbleOverlapping(passes = 8, width = 1800f, rise = 20f, step = 10f))).isNull()
    }
}
