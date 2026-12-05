package com.archnote.core.sketch

import com.archnote.core.model.ClipboardPayload
import kotlinx.serialization.json.Json

/**
 * Pure-JVM engine for serializing mixed-object clipboard payloads (`strokes`, `shapes`, `stamps`,
 * `images`, `textBoxes`), computing cross-page paste offsets, preserving relative geometry, and
 * reallocating monotonic z-indices.
 */
object ClipboardEngine {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun serialize(payload: ClipboardPayload): String =
        json.encodeToString(ClipboardPayload.serializer(), payload)

    fun deserialize(raw: String): ClipboardPayload? =
        runCatching { json.decodeFromString(ClipboardPayload.serializer(), raw) }.getOrNull()

    fun computePasteTranslation(
        payload: ClipboardPayload,
        samePage: Boolean,
        targetCenterWorld: Point2D,
        pageWidthUnits: Float,
        pageHeightUnits: Float,
        samePageOffsetUnits: Float = 50f,
    ): Point2D {
        if (payload.isEmpty) return Point2D(0f, 0f)
        val bw = (payload.boundsRight - payload.boundsLeft).coerceAtLeast(0f)
        val bh = (payload.boundsBottom - payload.boundsTop).coerceAtLeast(0f)
        val rawDx: Float
        val rawDy: Float
        if (samePage) {
            rawDx = samePageOffsetUnits
            rawDy = samePageOffsetUnits
        } else {
            val curCx = (payload.boundsLeft + payload.boundsRight) * 0.5f
            val curCy = (payload.boundsTop + payload.boundsBottom) * 0.5f
            rawDx = targetCenterWorld.x - curCx
            rawDy = targetCenterWorld.y - curCy
        }

        val margin = 20f
        val minLeft = margin
        val maxLeft = (pageWidthUnits - margin - bw).coerceAtLeast(margin)
        val minTop = margin
        val maxTop = (pageHeightUnits - margin - bh).coerceAtLeast(margin)

        val desiredLeft = payload.boundsLeft + rawDx
        val desiredTop = payload.boundsTop + rawDy

        val clampedLeft = if (bw <= pageWidthUnits - 2f * margin) {
            desiredLeft.coerceIn(minLeft, maxLeft)
        } else {
            desiredLeft
        }
        val clampedTop = if (bh <= pageHeightUnits - 2f * margin) {
            desiredTop.coerceIn(minTop, maxTop)
        } else {
            desiredTop
        }
        return Point2D(clampedLeft - payload.boundsLeft, clampedTop - payload.boundsTop)
    }

    fun translatePayload(
        payload: ClipboardPayload,
        dx: Float,
        dy: Float,
    ): ClipboardPayload = payload.copy(
        boundsLeft = payload.boundsLeft + dx,
        boundsTop = payload.boundsTop + dy,
        boundsRight = payload.boundsRight + dx,
        boundsBottom = payload.boundsBottom + dy,
        shapes = payload.shapes.map { s ->
            s.copy(controlPoints = s.controlPoints.map { pt -> pt.copy(x = pt.x + dx, y = pt.y + dy) })
        },
        stamps = payload.stamps.map { st ->
            st.copy(anchorX = st.anchorX + dx, anchorY = st.anchorY + dy)
        },
        images = payload.images.map { img ->
            img.copy(x = img.x + dx, y = img.y + dy)
        },
        textBoxes = payload.textBoxes.map { tb ->
            tb.copy(x = tb.x + dx, y = tb.y + dy)
        },
    )

    /**
     * Maps every unique `zOrder` in [payload] in ascending order onto contiguous z-indices starting
     * at [startingZ], returning `(oldZ -> newZ map, updatedNextZIndex)`.
     */
    fun reallocateZIndices(
        payload: ClipboardPayload,
        startingZ: Long,
    ): Pair<Map<Long, Long>, Long> {
        val uniqueZ = ArrayList<Long>()
        val seen = HashSet<Long>()
        fun collect(z: Long) {
            if (seen.add(z)) uniqueZ.add(z)
        }
        payload.strokes.forEach { collect(it.zOrder) }
        payload.shapes.forEach { collect(it.zOrder) }
        payload.stamps.forEach { collect(it.zOrder) }
        payload.images.forEach { collect(it.zOrder) }
        payload.textBoxes.forEach { collect(it.zOrder) }
        uniqueZ.sort()

        val map = LinkedHashMap<Long, Long>(uniqueZ.size)
        var cursor = startingZ
        for (oldZ in uniqueZ) {
            map[oldZ] = cursor++
        }
        return map to cursor
    }
}
