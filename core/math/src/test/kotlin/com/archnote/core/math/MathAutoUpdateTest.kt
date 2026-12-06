package com.archnote.core.math

import com.archnote.core.model.MathAngleMode
import com.archnote.core.sketch.Point2D
import com.archnote.core.sketch.Rect2D
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MathAutoUpdateTest {

    private fun bar(
        id: String,
        x0: Float,
        x1: Float,
        y: Float,
        t: Long,
    ): MathStrokeGeometry = MathStrokeGeometry(
        id = id,
        points = listOf(Point2D(x0, y), Point2D((x0 + x1) * 0.5f, y), Point2D(x1, y)),
        bounds = Rect2D(x0, y - 2f, x1, y + 2f),
        createdAtMs = t,
    )

    private fun glyph(
        id: String,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        t: Long,
    ): MathStrokeGeometry = MathStrokeGeometry(
        id = id,
        points = listOf(Point2D(left, top), Point2D((left + right) * 0.5f, (top + bottom) * 0.5f), Point2D(right, bottom)),
        bounds = Rect2D(left, top, right, bottom),
        createdAtMs = t,
    )

    @Test
    fun editingLeftHandSideReplacesOldLinkedAnswerStrokes() {
        val manager = MathEquationLinkManager()
        val evaluator = OfflineMathEvaluator()
        val pageId = "page_1"

        // Initial handwritten equation: "1 + 2 ="
        val digit1 = glyph("d_1", 300f, 300f, 330f, 380f, 1000L)
        val plusH = bar("p_h", 360f, 405f, 340f, 1200L)
        val plusV = glyph("p_v", 380f, 315f, 385f, 365f, 1300L)
        val digit2 = glyph("d_2", 435f, 300f, 475f, 380f, 1500L)
        val eqTop = bar("eq_1", 510f, 560f, 330f, 1800L)
        val eqBot = bar("eq_2", 512f, 562f, 355f, 1900L)

        val initialStrokes = listOf(digit1, plusH, plusV, digit2, eqTop, eqBot)
        val detected = EqualsSignDetector.detectTrailingEquals(initialStrokes)
        assertThat(detected).isNotNull()

        val initialEval = evaluator.evaluate("1 + 2", MathAngleMode.DEG, requireOperator = true)
        assertThat(initialEval?.formattedResult).isEqualTo("3")

        val ans3 = glyph("ans_3", 590f, 300f, 635f, 380f, 2500L)
        val link = MathEquationLink(
            groupId = "grp_1",
            pageId = pageId,
            equalsStrokeIds = detected!!.equalsStrokeIds,
            expressionStrokeIds = detected.expressionStrokeIds.toSet(),
            answerStrokeIds = setOf(ans3.id),
            equalsBounds = detected.equalsBounds,
            expressionBounds = detected.expressionBounds,
            lastEvaluatedExpression = "1 + 2",
            lastFormattedResult = "3",
        )
        manager.registerLink(link)

        // Step 1: User erases "2" on the LHS -> link stays alive and reports itself for re-eval
        val affected = manager.onStrokesRemoved(pageId, setOf(digit2.id))
        assertThat(affected).hasSize(1)
        assertThat(affected.first().answerStrokeIds).containsExactly("ans_3")

        // Step 2: User writes "5" in place of "2" on the LHS
        val digit5 = glyph("d_5", 438f, 300f, 478f, 380f, 3500L)
        val updatedStrokes = listOf(digit1, plusH, plusV, eqTop, eqBot, ans3, digit5)
        val editedLink = manager.findLinkEditedByNewStrokes(
            pageId = pageId,
            newStrokes = listOf(digit5),
            allStrokeIds = updatedStrokes.map { it.id }.toSet(),
        )
        assertThat(editedLink).isNotNull()
        assertThat(editedLink!!.groupId).isEqualTo("grp_1")

        // Step 3: Gather LHS strokes excluding old answer "ans_3"
        val regathered = EqualsSignDetector.gatherExpressionForEquals(
            strokesInOrder = updatedStrokes,
            equalsStrokeIds = editedLink.equalsStrokeIds,
            excludeStrokeIds = editedLink.answerStrokeIds,
        )
        assertThat(regathered).isNotNull()
        assertThat(regathered!!.expressionStrokeIds).containsExactly("d_1", "p_h", "p_v", "d_5")
        assertThat(regathered.expressionStrokeIds).doesNotContain("ans_3")

        // Step 4: Evaluate new LHS "1 + 5" -> "6", replace old answer stroke with new "ans_6"
        val updatedEval = evaluator.evaluate("1 + 5", MathAngleMode.DEG, requireOperator = true)
        assertThat(updatedEval?.formattedResult).isEqualTo("6")

        val ans6 = glyph("ans_6", 590f, 300f, 635f, 380f, 4200L)
        manager.registerLink(
            editedLink.copy(
                expressionStrokeIds = regathered.expressionStrokeIds.toSet(),
                answerStrokeIds = setOf(ans6.id),
                lastEvaluatedExpression = "1 + 5",
                lastFormattedResult = "6",
            ),
        )

        val finalLinks = manager.linksForPage(pageId)
        assertThat(finalLinks).hasSize(1)
        assertThat(finalLinks.first().answerStrokeIds).containsExactly("ans_6")
        assertThat(finalLinks.first().answerStrokeIds).doesNotContain("ans_3")
    }

    @Test
    fun explicitlyErasingAnswerStrokesDoesNotResurrectAnswer() {
        val manager = MathEquationLinkManager()
        val pageId = "page_1"

        val link = MathEquationLink(
            groupId = "grp_1",
            pageId = pageId,
            equalsStrokeIds = listOf("eq_1", "eq_2"),
            expressionStrokeIds = setOf("d_1", "p_h", "p_v", "d_2"),
            answerStrokeIds = setOf("ans_3a", "ans_3b"),
            equalsBounds = Rect2D(510f, 328f, 562f, 357f),
            expressionBounds = Rect2D(300f, 300f, 475f, 380f),
            lastEvaluatedExpression = "1 + 2",
            lastFormattedResult = "3",
        )
        manager.registerLink(link)

        // User erases one of the synthesized answer strokes (with Eraser or Scribble)
        val affected = manager.onStrokesRemoved(pageId, setOf("ans_3a"))
        assertThat(affected).isEmpty()
        assertThat(manager.linksForPage(pageId)).isEmpty()
    }

    @Test
    fun erasingEqualsSignUnlinksAndDoesNotTriggerUpdate() {
        val manager = MathEquationLinkManager()
        val pageId = "page_1"

        val link = MathEquationLink(
            groupId = "grp_1",
            pageId = pageId,
            equalsStrokeIds = listOf("eq_1", "eq_2"),
            expressionStrokeIds = setOf("d_1", "p_h", "p_v", "d_2"),
            answerStrokeIds = setOf("ans_3"),
            equalsBounds = Rect2D(510f, 328f, 562f, 357f),
            expressionBounds = Rect2D(300f, 300f, 475f, 380f),
            lastEvaluatedExpression = "1 + 2",
            lastFormattedResult = "3",
        )
        manager.registerLink(link)

        val affected = manager.onStrokesRemoved(pageId, setOf("eq_1"))
        assertThat(affected).isEmpty()
        assertThat(manager.linksForPage(pageId)).isEmpty()

        // Writing on that line afterward does not match any stale link
        val newStroke = glyph("d_9", 440f, 300f, 480f, 380f, 5000L)
        val matched = manager.findLinkEditedByNewStrokes(pageId, listOf(newStroke), setOf("d_1", "d_9"))
        assertThat(matched).isNull()
    }

    @Test
    fun pruneToPresentStrokesDropsLinksWhoseAnswersWereUndone() {
        val manager = MathEquationLinkManager()
        val pageId = "page_1"

        manager.registerLink(
            MathEquationLink(
                groupId = "grp_1",
                pageId = pageId,
                equalsStrokeIds = listOf("eq_1", "eq_2"),
                expressionStrokeIds = setOf("d_1", "p_h", "p_v", "d_2"),
                answerStrokeIds = setOf("ans_3"),
                equalsBounds = Rect2D(510f, 328f, 562f, 357f),
                expressionBounds = Rect2D(300f, 300f, 475f, 380f),
                lastEvaluatedExpression = "1 + 2",
                lastFormattedResult = "3",
            ),
        )

        // Undo removes "ans_3" while keeping the equation
        manager.pruneToPresentStrokes(pageId, setOf("d_1", "p_h", "p_v", "d_2", "eq_1", "eq_2"))
        assertThat(manager.linksForPage(pageId)).isEmpty()
    }
}
