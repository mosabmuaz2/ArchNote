package com.archnote.core.sketch

import com.archnote.core.model.BrushKind
import com.archnote.core.model.StampKind
import com.archnote.core.model.StampParams
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

class StampLibraryTest {

    @Test
    fun allTenStampsProduceValidNonEmptyPolylinesAndPositiveBounds() {
        assertThat(StampKind.entries).hasSize(10)
        for (kind in StampKind.entries) {
            val polylines = StampLibrary.localPolylines(kind)
            assertThat(polylines).isNotEmpty()
            for (poly in polylines) {
                assertThat(poly.points.size).isAtLeast(2)
                assertThat(poly.widthMultiplier).isGreaterThan(0f)
            }
            val bounds = StampLibrary.localBounds(kind)
            assertThat(bounds.width).isGreaterThan(10f)
            assertThat(bounds.height).isGreaterThan(10f)
        }
    }

    @Test
    fun worldTransformScalesRotatesMirrorsAndHitsCorrectly() {
        val anchor = Point2D(600f, 900f)
        val p = Point2D(40f, 0f)

        val rotated = StampLibrary.transformPoint(p, anchor, rotationDeg = 90f, scale = 2f, mirrored = false)
        assertThat(rotated.x).isWithin(1e-3f).of(600f)
        assertThat(rotated.y).isWithin(1e-3f).of(980f)

        val mirrored = StampLibrary.transformPoint(p, anchor, rotationDeg = 0f, scale = 1.5f, mirrored = true)
        assertThat(mirrored.x).isWithin(1e-3f).of(540f)
        assertThat(mirrored.y).isWithin(1e-3f).of(900f)

        val worldPolys = StampLibrary.worldPolylines(
            kind = StampKind.FESTLAGER,
            anchor = anchor,
            rotationDeg = 45f,
            scale = 1.25f,
            mirrored = false,
        )
        val firstVertex = worldPolys.first().points.first()
        val dist = StampLibrary.distanceToStamp(
            kind = StampKind.FESTLAGER,
            anchor = anchor,
            rotationDeg = 45f,
            scale = 1.25f,
            mirrored = false,
            worldPoint = firstVertex,
        )
        assertThat(dist).isLessThan(1e-3f)
    }

    @Test
    fun streckenlastScalesArrowCountWithSpanIndependentlyOfHeightAndStrokeWidth() {
        val baseParams = StampLibrary.defaultParamsFor(
            kind = StampKind.STRECKENLAST,
            brushKind = BrushKind.FINELINER,
            sizeUnits = 3.5f,
        )
        var state = StampTransformState(
            kind = StampKind.STRECKENLAST,
            anchor = Point2D(500f, 500f),
            rotationDeg = 0f,
            scale = 1f,
            mirrored = false,
            params = baseParams,
        )

        val shortPolys = StampLibrary.worldPolylines(
            state.kind, state.anchor, state.rotationDeg, state.scale, state.mirrored, state.params,
        )
        val shortCount = StampLibrary.streckenlastArrowCount(state.params.spanUnits!!)

        // Stretch end handle out to a 1200-unit (120 mm) beam
        state = StampLibrary.dragHandle(state, handleIndex = 1, targetWorld = Point2D(1580f, 500f))
        val longSpan = state.params.spanUnits!!
        assertThat(longSpan).isWithin(1f).of(1200f)
        val longCount = StampLibrary.streckenlastArrowCount(longSpan)
        assertThat(longCount).isGreaterThan(shortCount * 2)
        val longPolys = StampLibrary.worldPolylines(
            state.kind, state.anchor, state.rotationDeg, state.scale, state.mirrored, state.params,
        )
        assertThat(longPolys.size).isGreaterThan(shortPolys.size)
        // Stroke width stays strictly constant!
        assertThat(state.params.sizeUnits).isWithin(1e-4f).of(3.5f)

        // Drag independent height handle without altering span or arrow count
        val beforeHeightDragSpan = state.params.spanUnits!!
        state = StampLibrary.dragHandle(state, handleIndex = 2, targetWorld = Point2D(state.anchor.x, state.anchor.y - 180f))
        assertThat(state.params.heightUnits).isWithin(1f).of(180f)
        assertThat(state.params.spanUnits).isWithin(1e-3f).of(beforeHeightDragSpan)
    }

    @Test
    fun masslinieTwoPointMathAndCustomLabelWorkAtAnyAngle() {
        val params = StampLibrary.defaultParamsFor(StampKind.MASSLINIE, BrushKind.FINELINER, 3.5f)
        var state = StampTransformState(
            kind = StampKind.MASSLINIE,
            anchor = Point2D(500f, 500f),
            rotationDeg = 0f,
            scale = 1f,
            mirrored = false,
            params = params,
        )
        // Initial handles at (380, 500) and (620, 500). Drag P2 to (380, 800) -> vertical 300 units (30 mm)
        state = StampLibrary.dragHandle(state, handleIndex = 1, targetWorld = Point2D(380f, 800f))
        assertThat(state.params.spanUnits).isWithin(1f).of(300f)
        assertThat(state.rotationDeg).isWithin(0.5f).of(90f)
        assertThat(state.anchor.x).isWithin(1f).of(380f)
        assertThat(state.anchor.y).isWithin(1f).of(650f)

        val autoLabels = StampLibrary.worldLabels(
            state.kind, state.anchor, state.rotationDeg, state.scale, state.mirrored, state.params,
        )
        assertThat(autoLabels).hasSize(1)
        assertThat(autoLabels.first().text).isEqualTo("30.0 mm")

        // Custom text override
        val custom = state.copy(params = state.params.copy(label = "l = 4.5 m"))
        val customLabels = StampLibrary.worldLabels(
            custom.kind, custom.anchor, custom.rotationDeg, custom.scale, custom.mirrored, custom.params,
        )
        assertThat(customLabels.first().text).isEqualTo("l = 4.5 m")
    }

    @Test
    fun axesIndependentLengthsAndOptionalTicks() {
        val params = StampLibrary.defaultParamsFor(StampKind.AXES, BrushKind.FINELINER, 3.5f)
        var state = StampTransformState(
            kind = StampKind.AXES,
            anchor = Point2D(400f, 800f),
            rotationDeg = 0f,
            scale = 1f,
            mirrored = false,
            params = params,
        )
        // Drag X handle (index 1) to 600 units right; Y must stay unchanged at 220
        state = StampLibrary.dragHandle(state, handleIndex = 1, targetWorld = Point2D(1000f, 800f))
        assertThat(state.params.xLengthUnits).isWithin(1f).of(600f)
        assertThat(state.params.yLengthUnits).isWithin(1f).of(220f)

        // Drag Y handle (index 2) to 450 units up; X must stay 600
        state = StampLibrary.dragHandle(state, handleIndex = 2, targetWorld = Point2D(400f, 350f))
        assertThat(state.params.yLengthUnits).isWithin(1f).of(450f)
        assertThat(state.params.xLengthUnits).isWithin(1f).of(600f)

        val noTickPolys = StampLibrary.worldPolylines(
            state.kind, state.anchor, state.rotationDeg, state.scale, state.mirrored, state.params,
        )
        val noTickLabels = StampLibrary.worldLabels(
            state.kind, state.anchor, state.rotationDeg, state.scale, state.mirrored, state.params,
        )
        assertThat(noTickLabels.map { it.text }).containsExactly("x", "y")

        val ticked = state.copy(params = state.params.copy(showTicks = true))
        val tickPolys = StampLibrary.worldPolylines(
            ticked.kind, ticked.anchor, ticked.rotationDeg, ticked.scale, ticked.mirrored, ticked.params,
        )
        val tickLabels = StampLibrary.worldLabels(
            ticked.kind, ticked.anchor, ticked.rotationDeg, ticked.scale, ticked.mirrored, ticked.params,
        )
        assertThat(tickPolys.size).isGreaterThan(noTickPolys.size)
        assertThat(tickLabels.map { it.text }).containsAtLeast("x", "y", "1", "2", "3")
    }

    @Test
    fun momentFlipTogglesClockwiseAndCounterClockwiseAndRadiusAdjustsCleanly() {
        val params = StampLibrary.defaultParamsFor(StampKind.MOMENT, BrushKind.FINELINER, 3.5f)
        val cwState = StampTransformState(
            kind = StampKind.MOMENT,
            anchor = Point2D(500f, 500f),
            rotationDeg = 0f,
            scale = 1f,
            mirrored = false,
            params = params,
        )
        assertThat(cwState.params.clockwise).isTrue()
        val cwPolys = StampLibrary.worldPolylines(
            cwState.kind, cwState.anchor, cwState.rotationDeg, cwState.scale, cwState.mirrored, cwState.params,
        )

        val ccwState = StampLibrary.flip(cwState)
        assertThat(ccwState.params.clockwise).isFalse()
        assertThat(ccwState.mirrored).isFalse()
        val ccwPolys = StampLibrary.worldPolylines(
            ccwState.kind, ccwState.anchor, ccwState.rotationDeg, ccwState.scale, ccwState.mirrored, ccwState.params,
        )
        // Arc start and end points swap sides when flipped CW <-> CCW
        val cwStart = cwPolys.first().points.first()
        val ccwStart = ccwPolys.first().points.first()
        assertThat(abs(cwStart.y - ccwStart.y)).isGreaterThan(20f)

        val resized = StampLibrary.dragHandle(ccwState, handleIndex = 0, targetWorld = Point2D(640f, 500f))
        assertThat(resized.params.radiusUnits).isWithin(1f).of(140f)
        assertThat(resized.params.sizeUnits).isWithin(1e-4f).of(3.5f)
    }
}
