package com.archnote.core.ink

import androidx.ink.geometry.ImmutableBox
import kotlin.math.floor

/**
 * Uniform 50 mm (500 world units) spatial grid for fast viewport culling and eraser/lasso queries
 * (PROJECT_SPEC §4.6).
 */
class SpatialIndex(
    private val cellSizeUnits: Float = 500f,
) {
    private val cells = HashMap<Long, MutableList<String>>()
    private val boxes = HashMap<String, ImmutableBox>()

    fun rebuild(items: List<Pair<String, ImmutableBox>>) {
        cells.clear()
        boxes.clear()
        for ((id, box) in items) {
            insert(id, box)
        }
    }

    fun insert(id: String, box: ImmutableBox) {
        boxes[id] = box
        val minCx = cellCoord(box.xMin)
        val maxCx = cellCoord(box.xMax)
        val minCy = cellCoord(box.yMin)
        val maxCy = cellCoord(box.yMax)
        for (cy in minCy..maxCy) {
            for (cx in minCx..maxCx) {
                cells.getOrPut(cellKey(cx, cy)) { ArrayList(8) }.add(id)
            }
        }
    }

    fun query(minX: Float, minY: Float, maxX: Float, maxY: Float): Set<String> {
        val result = HashSet<String>()
        val minCx = cellCoord(minX)
        val maxCx = cellCoord(maxX)
        val minCy = cellCoord(minY)
        val maxCy = cellCoord(maxY)
        for (cy in minCy..maxCy) {
            for (cx in minCx..maxCx) {
                val bucket = cells[cellKey(cx, cy)] ?: continue
                for (id in bucket) {
                    val b = boxes[id] ?: continue
                    if (b.xMax >= minX && b.xMin <= maxX && b.yMax >= minY && b.yMin <= maxY) {
                        result.add(id)
                    }
                }
            }
        }
        return result
    }

    private fun cellCoord(worldCoord: Float): Int = floor(worldCoord / cellSizeUnits).toInt()

    private fun cellKey(cx: Int, cy: Int): Long =
        (cx.toLong() shl 32) or (cy.toLong() and 0xFFFFFFFFL)
}
