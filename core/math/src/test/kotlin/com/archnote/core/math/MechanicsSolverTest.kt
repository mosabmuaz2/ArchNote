package com.archnote.core.math

import com.archnote.core.model.MathAngleMode
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.PI

class MechanicsSolverTest {

    @Test
    fun decomposesForceFromMagnitudeAndAngleInDeg() {
        val outcome = MechanicsSolver.solveForceFromMagnitudeAndAngle(
            magnitudeF = 100.0,
            angleInput = 30.0,
            angleMode = MathAngleMode.DEG,
            unit = ForceUnit.N,
        )
        assertThat(outcome).isInstanceOf(ForceSolveOutcome.Solved::class.java)
        val solved = (outcome as ForceSolveOutcome.Solved).result
        assertThat(solved.fx).isWithin(1e-4).of(86.6025)
        assertThat(solved.fy).isWithin(1e-9).of(50.0)
        assertThat(solved.formatSummaryText()).contains("F = 100 N, α = 30°")
        assertThat(solved.formatSummaryText()).contains("Fx = 86.6025 N")
        assertThat(solved.formatSummaryText()).contains("Fy = 50 N")
    }

    @Test
    fun decomposesForceInRadMode() {
        val outcome = MechanicsSolver.solveForceFromMagnitudeAndAngle(
            magnitudeF = 20.0,
            angleInput = PI / 3.0,
            angleMode = MathAngleMode.RAD,
            unit = ForceUnit.KN,
        )
        val solved = (outcome as ForceSolveOutcome.Solved).result
        assertThat(solved.fx).isWithin(1e-9).of(10.0)
        assertThat(solved.fy).isWithin(1e-4).of(17.3205)
        assertThat(solved.angleSymbol()).isEqualTo(" rad")
    }

    @Test
    fun solvesResultantForceAndAngleFromComponents() {
        val outcome = MechanicsSolver.solveForceFromComponents(
            fx = 30.0,
            fy = 40.0,
            angleMode = MathAngleMode.DEG,
            unit = ForceUnit.N,
        )
        assertThat(outcome).isInstanceOf(ForceSolveOutcome.Solved::class.java)
        val solved = (outcome as ForceSolveOutcome.Solved).result
        assertThat(solved.magnitudeF).isWithin(1e-9).of(50.0)
        assertThat(solved.angleDeg).isWithin(1e-2).of(53.13)
    }

    @Test
    fun normalizesNegativeComponentsAngleToPositiveQuadrant() {
        val outcome = MechanicsSolver.solveForceFromComponents(
            fx = -10.0,
            fy = -10.0,
            angleMode = MathAngleMode.DEG,
        )
        val solved = (outcome as ForceSolveOutcome.Solved).result
        assertThat(solved.angleDeg).isWithin(1e-6).of(225.0)
    }

    @Test
    fun rejectsNegativeForceMagnitude() {
        val outcome = MechanicsSolver.solveForceFromMagnitudeAndAngle(
            magnitudeF = -5.0,
            angleInput = 30.0,
        )
        assertThat(outcome).isInstanceOf(ForceSolveOutcome.Invalid::class.java)
    }

    @Test
    fun solvesRightTriangleAcrossAllValidTwoInputPairs() {
        // 3-4-5 triangle: alpha ≈ 36.8699°, beta ≈ 53.1301°, area = 6
        val expectedA = 3.0
        val expectedB = 4.0
        val expectedC = 5.0
        val expectedAlpha = Math.toDegrees(kotlin.math.atan2(3.0, 4.0))
        val expectedBeta = 90.0 - expectedAlpha

        val cases = listOf(
            MechanicsSolver.solveRightTriangle(a = expectedA, b = expectedB),
            MechanicsSolver.solveRightTriangle(a = expectedA, c = expectedC),
            MechanicsSolver.solveRightTriangle(b = expectedB, c = expectedC),
            MechanicsSolver.solveRightTriangle(a = expectedA, alphaInput = expectedAlpha),
            MechanicsSolver.solveRightTriangle(a = expectedA, betaInput = expectedBeta),
            MechanicsSolver.solveRightTriangle(b = expectedB, alphaInput = expectedAlpha),
            MechanicsSolver.solveRightTriangle(b = expectedB, betaInput = expectedBeta),
            MechanicsSolver.solveRightTriangle(c = expectedC, alphaInput = expectedAlpha),
            MechanicsSolver.solveRightTriangle(c = expectedC, betaInput = expectedBeta),
        )

        for (outcome in cases) {
            assertThat(outcome).isInstanceOf(RightTriangleOutcome.Solved::class.java)
            val tri = (outcome as RightTriangleOutcome.Solved).result
            assertThat(tri.a).isWithin(1e-6).of(expectedA)
            assertThat(tri.b).isWithin(1e-6).of(expectedB)
            assertThat(tri.c).isWithin(1e-6).of(expectedC)
            assertThat(tri.alphaDeg).isWithin(1e-6).of(expectedAlpha)
            assertThat(tri.betaDeg).isWithin(1e-6).of(expectedBeta)
            assertThat(tri.area).isWithin(1e-6).of(6.0)
        }
    }

    @Test
    fun guardsInvalidRightTriangleInputs() {
        // a >= c
        assertThat(MechanicsSolver.solveRightTriangle(a = 5.0, c = 5.0))
            .isInstanceOf(RightTriangleOutcome.Invalid::class.java)
        assertThat(MechanicsSolver.solveRightTriangle(a = 7.0, c = 5.0))
            .isInstanceOf(RightTriangleOutcome.Invalid::class.java)
        // b >= c
        assertThat(MechanicsSolver.solveRightTriangle(b = 6.0, c = 5.0))
            .isInstanceOf(RightTriangleOutcome.Invalid::class.java)
        // alpha >= 90° or <= 0°
        assertThat(MechanicsSolver.solveRightTriangle(a = 3.0, alphaInput = 90.0))
            .isInstanceOf(RightTriangleOutcome.Invalid::class.java)
        assertThat(MechanicsSolver.solveRightTriangle(a = 3.0, alphaInput = 0.0))
            .isInstanceOf(RightTriangleOutcome.Invalid::class.java)
        // Only angles, no side
        assertThat(MechanicsSolver.solveRightTriangle(alphaInput = 30.0, betaInput = 60.0))
            .isInstanceOf(RightTriangleOutcome.Invalid::class.java)
        // Fewer or more than 2 inputs
        assertThat(MechanicsSolver.solveRightTriangle(a = 3.0))
            .isEqualTo(RightTriangleOutcome.Incomplete)
        assertThat(MechanicsSolver.solveRightTriangle(a = 3.0, b = 4.0, c = 5.0))
            .isInstanceOf(RightTriangleOutcome.Invalid::class.java)
    }
}
