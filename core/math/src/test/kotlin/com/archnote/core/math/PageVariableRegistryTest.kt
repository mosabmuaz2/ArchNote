package com.archnote.core.math

import com.archnote.core.model.MathAngleMode
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PageVariableRegistryTest {

    private val evaluator = OfflineMathEvaluator()

    @Test
    fun bindsAndReusesForceVariableOnSamePage() {
        val registry = PageVariableRegistry()
        val pageId = "page-1"

        val assignResult = evaluator.evaluateForPage(
            pageId = pageId,
            rawExpression = "F = 100",
            registry = registry,
            angleMode = MathAngleMode.DEG,
        )
        assertThat(assignResult).isNotNull()
        assertThat(assignResult!!.boundVariable?.name).isEqualTo("F")
        assertThat(assignResult.boundVariable?.formattedValue).isEqualTo("100")

        val exprResult = evaluator.evaluateForPage(
            pageId = pageId,
            rawExpression = "F * cos(30) =",
            registry = registry,
            angleMode = MathAngleMode.DEG,
        )
        assertThat(exprResult).isNotNull()
        assertThat(exprResult!!.formattedResult).isEqualTo("86.6025")
        assertThat(exprResult.usedVariables.map { "${it.name}=${it.formattedValue}" })
            .containsExactly("F=100")
    }

    @Test
    fun supportsGermanDecimalVariablesAndBeamMomentFormula() {
        val registry = PageVariableRegistry()
        val pageId = "page-tm"

        evaluator.evaluateForPage(pageId, "a = 4,5", registry, MathAngleMode.DEG)
        evaluator.evaluateForPage(pageId, "q = 12", registry, MathAngleMode.DEG)

        val moment = evaluator.evaluateForPage(pageId, "q * a^2 / 8 =", registry, MathAngleMode.DEG)
        assertThat(moment).isNotNull()
        assertThat(moment!!.formattedResult).isEqualTo("30.375")
        assertThat(moment.usedVariables.map { it.name }).containsExactly("q", "a").inOrder()
    }

    @Test
    fun handlesImplicitMultiplicationWithVariablesWithoutCorruptingFunctions() {
        val registry = PageVariableRegistry()
        val pageId = "page-funcs"

        // Bind letters that appear inside cos/sin/tan/abs/sqrt ('a', 'c', 's', 't')
        registry.register(pageId, "a", 2.0)
        registry.register(pageId, "c", 10.0)
        registry.register(pageId, "F", 50.0)

        val r1 = evaluator.evaluateForPage(pageId, "2F + a * cos(60)", registry, MathAngleMode.DEG)
        assertThat(r1).isNotNull()
        assertThat(r1!!.formattedResult).isEqualTo("101")

        val r2 = evaluator.evaluateForPage(pageId, "c*cos(60)", registry, MathAngleMode.DEG)
        assertThat(r2).isNotNull()
        assertThat(r2!!.formattedResult).isEqualTo("5")

        val r3 = evaluator.evaluateForPage(pageId, "Fcos(60)", registry, MathAngleMode.DEG)
        assertThat(r3).isNotNull()
        assertThat(r3!!.formattedResult).isEqualTo("25")
    }

    @Test
    fun rejectsReservedConstantsAndIsolatesPages() {
        val registry = PageVariableRegistry()
        assertThat(registry.register("p1", "e", 99.0)).isFalse()
        assertThat(registry.parseAssignment("e = 5")).isNull()

        registry.register("p1", "F", 100.0)
        assertThat(registry.get("p2", "F")).isNull()

        val p2Eval = evaluator.evaluateForPage("p2", "F * 2", registry, MathAngleMode.DEG)
        assertThat(p2Eval).isNull()
    }

    @Test
    fun extractsVariablesFromInsertedSummaryTextBox() {
        val registry = PageVariableRegistry()
        val extracted = registry.extractVariablesFromText("F = 100 N, α = 30°\nFx = 86.6025 N\nFy = 50 N")
        assertThat(extracted["F"]).isEqualTo(100.0)
    }
}
