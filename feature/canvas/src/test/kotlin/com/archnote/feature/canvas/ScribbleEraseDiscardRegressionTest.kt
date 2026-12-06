package com.archnote.feature.canvas

import com.archnote.core.ink.dispatchFinishedWetStrokes
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.Rect2D
import com.archnote.core.sketch.ScribbleDetector
import com.archnote.core.sketch.ScribbleTarget
import com.archnote.core.sketch.SketchGeometry
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * Regression tests for Hotfix v1.0.2:
 * 1. Scribble-to-Erase MUST discard the scribble stroke completely (never fall through to
 *    `onStrokesFinished`, never persist or add to committed strokes, and Undo restores ONLY
 *    the erased target strokes).
 * 2. Side-docked vertical `FloatingPenDock` safe-zone bounds keep `top >= statusBar + 48dp`
 *    and `bottom <= screenHeight - navBar - 48dp` even when many tools are pinned.
 */
class ScribbleEraseDiscardRegressionTest {

    private data class FakeStroke(
        val id: String,
        val points: List<Point2D>,
    ) {
        val bounds: Rect2D get() = SketchGeometry.boundsOf(points) ?: Rect2D(0f, 0f, 1f, 1f)
    }

    private fun makeOverlappingScribble(
        originX: Float,
        originY: Float,
        passes: Int = 6,
        width: Float = 200f,
        rise: Float = 4f,
        step: Float = 5f,
    ): List<Point2D> {
        val pts = ArrayList<Point2D>()
        for (pass in 0 until passes) {
            val y0 = originY + if (pass % 2 == 0) pass * rise else (pass + 1) * rise
            val y1 = originY + if (pass % 2 == 0) (pass + 1) * rise else (pass - 0.5f) * rise
            val n = (width / step).toInt()
            for (i in 0..n) {
                val t = i / n.toFloat()
                val x = originX + if (pass % 2 == 0) width * t else width * (1f - t)
                val jitterY = sin(t * PI).toFloat() * 14f * if (pass % 2 == 0) 1f else -1f
                pts.add(Point2D(x, y0 + (y1 - y0) * t + jitterY))
            }
        }
        return pts
    }

    @Test
    fun `scribble erase removes target strokes, discards scribble, and undo restores only erased strokes`() {
        val detector = ScribbleDetector()
        val word1 = FakeStroke(
            id = "word-1",
            points = listOf(
                Point2D(120f, 185f),
                Point2D(170f, 215f),
                Point2D(220f, 190f),
                Point2D(260f, 218f),
            ),
        )
        val word2 = FakeStroke(
            id = "word-2",
            points = listOf(
                Point2D(520f, 200f),
                Point2D(620f, 210f),
            ),
        )
        val committedStrokes = mutableListOf(word1, word2)
        val persistedIds = mutableListOf(word1.id, word2.id)
        val undoStack = ArrayDeque<List<FakeStroke>>()
        var fallbackCalls = 0

        fun handleFinish(finished: List<FakeStroke>): List<FakeStroke>? {
            if (finished.size == 1) {
                val candidate = finished.first()
                val targets = committedStrokes.map { s ->
                    ScribbleTarget(id = s.id, polylines = listOf(s.points), bounds = s.bounds)
                }
                val hits = detector.evaluateScribbleErase(candidate.points, targets)
                if (hits.isNotEmpty()) {
                    undoStack.addLast(committedStrokes.toList())
                    committedStrokes.removeAll { it.id in hits }
                    persistedIds.removeAll { it in hits }
                    // Discard scribble completely
                    return null
                }
            }
            undoStack.addLast(committedStrokes.toList())
            committedStrokes.addAll(finished)
            persistedIds.addAll(finished.map { it.id })
            return finished
        }

        val scribbleStroke = FakeStroke(
            id = "scribble-gesture",
            points = makeOverlappingScribble(originX = 100f, originY = 190f),
        )

        // Dispatch with BOTH callbacks wired (exact EditorScreen -> DrawingSurface setup)
        val returnedDisplay = dispatchFinishedWetStrokes(
            strokes = listOf(scribbleStroke),
            targetPageId = "page-1",
            onStrokesFinishedForPage = { strokes, _ -> handleFinish(strokes) },
            onStrokesFinished = { strokes ->
                fallbackCalls++
                handleFinish(strokes)
            },
        )

        // 1. Returned display is null (nothing added to pendingStrokes) and fallback was NEVER called
        assertThat(returnedDisplay).isNull()
        assertThat(fallbackCalls).isEqualTo(0)

        // 2. Target word-1 is erased, word-2 stays, and scribble-gesture is NOT committed or persisted
        assertThat(committedStrokes.map { it.id }).containsExactly("word-2")
        assertThat(persistedIds).containsExactly("word-2")
        assertThat(committedStrokes.none { it.id == scribbleStroke.id }).isTrue()

        // 3. Single Undo step restores ONLY the erased word-1 (never adds the scribble stroke)
        assertThat(undoStack).hasSize(1)
        val restored = undoStack.removeLast()
        assertThat(restored.map { it.id }).containsExactly("word-1", "word-2").inOrder()
        assertThat(restored.none { it.id == scribbleStroke.id }).isTrue()
    }

    @Test
    fun `scribble over empty canvas or regular ink commits normally`() {
        val detector = ScribbleDetector()
        val committedStrokes = mutableListOf<FakeStroke>()

        fun handleFinish(finished: List<FakeStroke>): List<FakeStroke>? {
            if (finished.size == 1) {
                val candidate = finished.first()
                val targets = committedStrokes.map { s ->
                    ScribbleTarget(id = s.id, polylines = listOf(s.points), bounds = s.bounds)
                }
                val hits = detector.evaluateScribbleErase(candidate.points, targets)
                if (hits.isNotEmpty()) return null
            }
            committedStrokes.addAll(finished)
            return finished
        }

        val regularStroke = FakeStroke(
            id = "normal-ink-1",
            points = listOf(Point2D(50f, 50f), Point2D(150f, 60f), Point2D(250f, 55f)),
        )
        val returned = dispatchFinishedWetStrokes(
            strokes = listOf(regularStroke),
            targetPageId = "page-1",
            onStrokesFinishedForPage = { strokes, _ -> handleFinish(strokes) },
            onStrokesFinished = { strokes -> handleFinish(strokes) },
        )

        assertThat(returned).containsExactly(regularStroke)
        assertThat(committedStrokes).containsExactly(regularStroke)
    }

    @Test
    fun `vertical dock safe-zone bounds keep top at least statusBar plus 48dp and bottom at most screenHeight minus navBar minus 48dp`() {
        // 12.5" tablet landscape (e.g. HONOR MagicPad)
        val landscapeScreenH = 800f
        val statusBarH = 24f
        val navBarH = 24f

        val compactBounds = DockDragPolicy.computeVerticalDockSafeBounds(
            screenHeightDp = landscapeScreenH,
            statusBarHeightDp = statusBarH,
            navBarHeightDp = navBarH,
            desiredDockHeightDp = 420f,
        )
        assertThat(compactBounds.top).isAtLeast(statusBarH + 48f)
        assertThat(compactBounds.bottom).isAtMost(landscapeScreenH - navBarH - 48f)
        // Vertically centered inside safe zone [72, 728] -> center = 400 -> [190, 610]
        assertThat(compactBounds.top).isWithin(0.01f).of(190f)
        assertThat(compactBounds.bottom).isWithin(0.01f).of(610f)

        // Many pinned tools overflowing the safe zone -> clamped cleanly so verticalScroll takes over
        val overflowingBounds = DockDragPolicy.computeVerticalDockSafeBounds(
            screenHeightDp = landscapeScreenH,
            statusBarHeightDp = statusBarH,
            navBarHeightDp = navBarH,
            desiredDockHeightDp = 960f,
        )
        assertThat(overflowingBounds.top).isAtLeast(statusBarH + 48f)
        assertThat(overflowingBounds.bottom).isAtMost(landscapeScreenH - navBarH - 48f)
        assertThat(overflowingBounds.maxHeight).isWithin(0.01f).of(landscapeScreenH - statusBarH - navBarH - 96f)

        // Portrait tablet
        val portraitBounds = DockDragPolicy.computeVerticalDockSafeBounds(
            screenHeightDp = 1280f,
            statusBarHeightDp = 32f,
            navBarHeightDp = 48f,
            desiredDockHeightDp = 1400f,
        )
        assertThat(portraitBounds.top).isAtLeast(32f + 48f)
        assertThat(portraitBounds.bottom).isAtMost(1280f - 48f - 48f)
    }
}
