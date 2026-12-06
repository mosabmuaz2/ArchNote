package com.archnote.core.sketch

import com.archnote.core.model.LineStyle
import com.archnote.core.model.PaperType
import com.archnote.core.model.StampKind
import com.archnote.core.model.StampParams
import com.archnote.core.model.TriangleLabelOutputMode
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ForceTriangleDiagramTest {

    @Test
    fun contrastPolicyNeverMatchesDiagramStrokeAcrossAllPalettesAndDarkPaper() {
        val diagramColors = listOf(
            0xFF0E1014.toInt(), // Ink Black
            0xFF2E2E33.toInt(), // Dark Charcoal (2B)
            0xFF4A4A4F.toInt(), // Graphite HB
            0xFF1D4ED8.toInt(), // Engineering Royal Blue
            0xFF2449A8.toInt(), // Ballpoint Royal Blue
            0xFF166534.toInt(), // Engineering Green
            0xFF1F7A72.toInt(), // Teal Green
            0xFFC62828.toInt(), // Crimson Red
            0xFFB91C1C.toInt(), // Deep Red
            0xFFD97706.toInt(), // Engineering Orange
        )
        val papers = listOf(
            PaperType.PURE_WHITE,
            PaperType.WARM_IVORY,
            PaperType.CLASSIC_CREAM,
            PaperType.SMART_DARK,
        )

        for (strokeColor in diagramColors) {
            for (paper in papers) {
                val strokeDisplay = DisplayInkMath.mapArgb(strokeColor, paper)
                val labelDisplay = TriangleLabelColorPolicy.displayLabelColorFor(strokeColor, paper)
                assertThat(labelDisplay).isNotEqualTo(strokeDisplay)
                assertThat(TriangleLabelColorPolicy.colorDistanceScore(labelDisplay, strokeDisplay))
                    .isAtLeast(0.14)

                val bg = if (paper == PaperType.SMART_DARK) {
                    DisplayInkMath.SMART_DARK_BACKGROUND_ARGB
                } else {
                    0xFFFAF8F5.toInt()
                }
                assertThat(DisplayInkMath.contrastRatio(labelDisplay, bg)).isAtLeast(4.5)
            }
        }
    }

    @Test
    fun forceDiagramHasGenerousDefaultWidthDashedComponentsAndRespectsOutputModes() {
        val dims = ForceTriangleDiagramGeometry.computeForceDimensions(Math.toRadians(45.0))
        assertThat(dims.widthUnits).isWithin(50f).of(600f)

        val baseParams = StampParams(
            diagramWidthUnits = dims.widthUnits,
            diagramHeightUnits = dims.heightUnits,
            diagramSignX = dims.signX,
            diagramSignY = dims.signY,
            showEdgeLabels = true,
            labelHypotenuse = "F = 50 N",
            labelHorizontal = "Fx = 35.36 N",
            labelVertical = "Fy = 35.36 N",
            labelAlpha = "α = 45°",
        )

        val polylines = StampLibrary.localPolylines(
            kind = StampKind.FORCE_DIAGRAM,
            scale = 1f,
            mirrored = false,
            params = baseParams,
        )
        assertThat(polylines.any { it.lineStyleOverride == LineStyle.DASHED }).isTrue()
        assertThat(polylines.any { it.lineStyleOverride == LineStyle.SOLID }).isTrue()

        // ON_TRIANGLE & BOTH show edge labels; SEPARATE_TEXT suppresses diagram edge labels
        for (mode in TriangleLabelOutputMode.entries) {
            val showLabels = mode != TriangleLabelOutputMode.SEPARATE_TEXT
            val labels = StampLibrary.worldLabels(
                kind = StampKind.FORCE_DIAGRAM,
                anchor = Point2D(1050f, 1485f),
                rotationDeg = 0f,
                scale = 1f,
                mirrored = false,
                params = baseParams.copy(showEdgeLabels = showLabels),
            )
            if (showLabels) {
                assertThat(labels.map { it.text }).containsExactly(
                    "F = 50 N",
                    "Fx = 35.36 N",
                    "Fy = 35.36 N",
                    "α = 45°",
                )
                assertThat(labels.all { it.useHighContrastColor }).isTrue()
            } else {
                assertThat(labels).isEmpty()
            }
        }
    }

    @Test
    fun edgeLabelsStayUprightAcrossScaleRotationAndHorizontalFlip() {
        val dims = ForceTriangleDiagramGeometry.computeRightTriangleDimensions(a = 3.0, b = 4.0)
        val params = StampParams(
            diagramWidthUnits = dims.widthUnits,
            diagramHeightUnits = dims.heightUnits,
            diagramSignX = dims.signX,
            diagramSignY = dims.signY,
            showEdgeLabels = true,
            labelHypotenuse = "c = 5",
            labelHorizontal = "b = 4",
            labelVertical = "a = 3",
            labelAlpha = "α = 36.87°",
            labelBeta = "β = 53.13°",
        )

        val rotations = listOf(0f, 30f, 45f, 90f, 135f, 180f, 225f, 270f, 315f)
        val scales = listOf(0.5f, 1.0f, 2.0f)
        val mirrors = listOf(false, true)

        for (rot in rotations) {
            for (scale in scales) {
                for (mirrored in mirrors) {
                    val labels = StampLibrary.worldLabels(
                        kind = StampKind.RIGHT_TRIANGLE_DIAGRAM,
                        anchor = Point2D(900f, 1200f),
                        rotationDeg = rot,
                        scale = scale,
                        mirrored = mirrored,
                        params = params,
                    )
                    assertThat(labels).hasSize(5)
                    for (lbl in labels) {
                        assertThat(lbl.rotationDeg).isGreaterThan(-90.001f)
                        assertThat(lbl.rotationDeg).isAtMost(90.001f)
                        assertThat(lbl.position.x.isFinite()).isTrue()
                        assertThat(lbl.position.y.isFinite()).isTrue()
                    }
                }
            }
        }
    }
}
