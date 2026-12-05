package com.archnote.core.sketch

import com.archnote.core.model.StampKind
import com.google.common.truth.Truth.assertThat
import org.junit.Test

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
}
