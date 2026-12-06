package com.archnote.core.sketch

import com.archnote.core.model.BrushKind
import com.archnote.core.model.LineStyle
import com.archnote.core.model.StampKind
import com.archnote.core.model.StampParams
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class StampPolyline(
    val points: List<Point2D>,
    val widthMultiplier: Float = 1.0f,
    val lineStyleOverride: LineStyle? = null,
)

data class StampTextLabel(
    val text: String,
    val position: Point2D,
    val rotationDeg: Float,
    val fontSizeUnits: Float,
    val isInteractiveLabel: Boolean = false,
    val useHighContrastColor: Boolean = false,
)

enum class StampHandleKind {
    ENDPOINT_START,
    ENDPOINT_END,
    HEIGHT,
    ORIGIN,
    AXIS_X,
    AXIS_Y,
    RADIUS,
    SCALE_CORNER,
}

data class StampHandle(
    val kind: StampHandleKind,
    val position: Point2D,
)

data class StampTransformState(
    val kind: StampKind,
    val anchor: Point2D,
    val rotationDeg: Float,
    val scale: Float,
    val mirrored: Boolean,
    val params: StampParams,
)

/**
 * Parametric architectural & mechanics vector stamp definitions (PROJECT_SPEC §7 Phase 2, ADR-09).
 *
 * - Parametric tools (`STRECKENLAST`, `MASSLINIE`, `AXES`, `MOMENT`) drive geometry independently
 *   from stroke width (`params.sizeUnits`), so stretching across an entire page never bloats lines.
 * - Support & section symbols scale freely without cramped caps while keeping line widths constant.
 */
object StampLibrary {
    private const val CIRCLE_SEGMENTS = 32
    private const val ARC_SEGMENTS = 36

    const val DEFAULT_STRECKENLAST_SPAN = 240f
    const val DEFAULT_STRECKENLAST_HEIGHT = 80f
    const val DEFAULT_MASSLINIE_SPAN = 240f
    const val DEFAULT_AXIS_LENGTH = 220f
    const val DEFAULT_MOMENT_RADIUS = 55f
    const val AXES_TICK_STEP_UNITS = 50f // 5 mm per tick

    fun defaultParamsFor(
        kind: StampKind,
        brushKind: BrushKind,
        sizeUnits: Float,
    ): StampParams = when (kind) {
        StampKind.STRECKENLAST -> StampParams(
            brushKind = brushKind,
            sizeUnits = sizeUnits,
            lineStyle = LineStyle.SOLID,
            spanUnits = DEFAULT_STRECKENLAST_SPAN,
            heightUnits = DEFAULT_STRECKENLAST_HEIGHT,
        )
        StampKind.MASSLINIE -> StampParams(
            brushKind = brushKind,
            sizeUnits = sizeUnits,
            lineStyle = LineStyle.SOLID,
            spanUnits = DEFAULT_MASSLINIE_SPAN,
        )
        StampKind.AXES -> StampParams(
            brushKind = brushKind,
            sizeUnits = sizeUnits,
            lineStyle = LineStyle.SOLID,
            xLengthUnits = DEFAULT_AXIS_LENGTH,
            yLengthUnits = DEFAULT_AXIS_LENGTH,
            showTicks = false,
        )
        StampKind.MOMENT -> StampParams(
            brushKind = brushKind,
            sizeUnits = sizeUnits,
            lineStyle = LineStyle.SOLID,
            radiusUnits = DEFAULT_MOMENT_RADIUS,
            clockwise = true,
        )
        else -> StampParams(
            brushKind = brushKind,
            sizeUnits = sizeUnits,
            lineStyle = LineStyle.SOLID,
        )
    }

    /** Dynamic arrow count for `Streckenlast`: ~9 mm (90 units) spacing across the span. */
    fun streckenlastArrowCount(spanUnits: Float): Int =
        ((spanUnits.coerceAtLeast(40f) / 90f).roundToInt().coerceAtLeast(1)) + 1

    fun localPolylines(
        kind: StampKind,
        scale: Float = 1f,
        mirrored: Boolean = false,
        params: StampParams = StampParams(),
        forPreviewTile: Boolean = false,
    ): List<StampPolyline> = when (kind) {
        StampKind.FESTLAGER -> buildFestlager(scale)
        StampKind.LOSLAGER -> buildLoslager(scale)
        StampKind.EINSPANNUNG -> buildEinspannung(scale)
        StampKind.GELENK -> buildGelenk(scale)
        StampKind.STUETZE -> buildStuetze(scale)
        StampKind.STRECKENLAST -> buildStreckenlast(scale, mirrored, params)
        StampKind.MOMENT -> buildMoment(scale, mirrored, params)
        StampKind.MASSLINIE -> buildMasslinie(scale, mirrored, params)
        StampKind.AXES -> buildAxes(scale, params, includeGlyphVectors = forPreviewTile)
        StampKind.SCHNITT -> buildSchnitt(scale)
        StampKind.FORCE_DIAGRAM -> ForceTriangleDiagramGeometry.buildForcePolylines(scale, params)
        StampKind.RIGHT_TRIANGLE_DIAGRAM -> ForceTriangleDiagramGeometry.buildRightTrianglePolylines(scale, params)
        StampKind.MATH_FORMULA_CARD -> emptyList()
    }

    fun localPolylines(kind: StampKind): List<StampPolyline> =
        localPolylines(kind, scale = 1f, mirrored = false, params = StampParams(), forPreviewTile = true)

    fun transformPoint(
        p: Point2D,
        anchor: Point2D,
        rotationDeg: Float,
        scale: Float,
        mirrored: Boolean,
    ): Point2D {
        val sx = (if (mirrored) -p.x else p.x) * scale
        val sy = p.y * scale
        val rad = Math.toRadians(rotationDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        return Point2D(
            anchor.x + sx * c - sy * s,
            anchor.y + sx * s + sy * c,
        )
    }

    private fun transformLocalPoint(
        p: Point2D,
        anchor: Point2D,
        rotationDeg: Float,
        mirrored: Boolean,
    ): Point2D {
        val lx = if (mirrored) -p.x else p.x
        val ly = p.y
        val rad = Math.toRadians(rotationDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        return Point2D(
            anchor.x + lx * c - ly * s,
            anchor.y + lx * s + ly * c,
        )
    }

    fun isParametricStamp(kind: StampKind): Boolean = when (kind) {
        StampKind.STRECKENLAST,
        StampKind.MASSLINIE,
        StampKind.AXES,
        StampKind.MOMENT,
        -> true
        else -> false
    }

    fun worldPolylines(
        kind: StampKind,
        anchor: Point2D,
        rotationDeg: Float,
        scale: Float,
        mirrored: Boolean,
        params: StampParams = StampParams(),
    ): List<StampPolyline> {
        val useMirrorTransform = !isParametricStamp(kind) && mirrored
        val local = localPolylines(
            kind = kind,
            scale = scale,
            mirrored = mirrored,
            params = params,
            forPreviewTile = false,
        )
        return local.map { poly ->
            poly.copy(
                points = poly.points.map {
                    transformLocalPoint(it, anchor, rotationDeg, useMirrorTransform)
                },
            )
        }
    }

    fun worldLabels(
        kind: StampKind,
        anchor: Point2D,
        rotationDeg: Float,
        scale: Float,
        mirrored: Boolean,
        params: StampParams = StampParams(),
    ): List<StampTextLabel> {
        val rad = Math.toRadians(rotationDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        fun toWorld(lx: Float, ly: Float): Point2D = Point2D(
            anchor.x + lx * c - ly * s,
            anchor.y + lx * s + ly * c,
        )
        val normRot = RulerMath.normalizeAngleDeg(rotationDeg)
        val uprightRot = when {
            normRot > 90f -> normRot - 180f
            normRot < -90f -> normRot + 180f
            else -> normRot
        }

        return when (kind) {
            StampKind.MASSLINIE -> {
                val span = (params.spanUnits ?: (DEFAULT_MASSLINIE_SPAN * scale)).coerceIn(30f, 5000f)
                val text = params.label?.takeIf { it.isNotBlank() } ?: RulerMath.formatLengthLabel(span)
                // Offset perpendicular above the line (in upright readable side)
                val flipSign = if (normRot > 90f || normRot < -90f) 1f else -1f
                val labelPos = toWorld(0f, 24f * flipSign)
                listOf(
                    StampTextLabel(
                        text = text,
                        position = labelPos,
                        rotationDeg = uprightRot,
                        fontSizeUnits = 34f,
                        isInteractiveLabel = true,
                    ),
                )
            }
            StampKind.AXES -> {
                val xLen = (params.xLengthUnits ?: (DEFAULT_AXIS_LENGTH * scale)).coerceIn(50f, 4000f)
                val yLen = (params.yLengthUnits ?: (DEFAULT_AXIS_LENGTH * scale)).coerceIn(50f, 4000f)
                val out = ArrayList<StampTextLabel>()
                out.add(
                    StampTextLabel(
                        text = "x",
                        position = toWorld(xLen + 20f, 24f),
                        rotationDeg = 0f,
                        fontSizeUnits = 34f,
                    ),
                )
                out.add(
                    StampTextLabel(
                        text = "y",
                        position = toWorld(-24f, -yLen - 14f),
                        rotationDeg = 0f,
                        fontSizeUnits = 34f,
                    ),
                )
                if (params.showTicks) {
                    var idx = 1
                    var tx = AXES_TICK_STEP_UNITS
                    while (tx <= xLen - 26f) {
                        out.add(
                            StampTextLabel(
                                text = idx.toString(),
                                position = toWorld(tx, 26f),
                                rotationDeg = 0f,
                                fontSizeUnits = 24f,
                            ),
                        )
                        tx += AXES_TICK_STEP_UNITS
                        idx++
                    }
                    idx = 1
                    var ty = AXES_TICK_STEP_UNITS
                    while (ty <= yLen - 26f) {
                        out.add(
                            StampTextLabel(
                                text = idx.toString(),
                                position = toWorld(-24f, -ty),
                                rotationDeg = 0f,
                                fontSizeUnits = 24f,
                            ),
                        )
                        ty += AXES_TICK_STEP_UNITS
                        idx++
                    }
                }
                out
            }
            StampKind.FORCE_DIAGRAM -> ForceTriangleDiagramGeometry.buildWorldLabels(
                isForceDiagram = true,
                anchor = anchor,
                rotationDeg = rotationDeg,
                scale = scale,
                mirrored = mirrored,
                params = params,
            )
            StampKind.RIGHT_TRIANGLE_DIAGRAM -> ForceTriangleDiagramGeometry.buildWorldLabels(
                isForceDiagram = false,
                anchor = anchor,
                rotationDeg = rotationDeg,
                scale = scale,
                mirrored = mirrored,
                params = params,
            )
            else -> emptyList()
        }
    }

    fun handles(state: StampTransformState): List<StampHandle> {
        val useMirror = !isParametricStamp(state.kind) && state.mirrored
        fun toWorld(lx: Float, ly: Float): Point2D =
            transformLocalPoint(Point2D(lx, ly), state.anchor, state.rotationDeg, useMirror)

        return when (state.kind) {
            StampKind.STRECKENLAST -> {
                val span = (state.params.spanUnits ?: (DEFAULT_STRECKENLAST_SPAN * state.scale)).coerceIn(40f, 5000f)
                val height = (state.params.heightUnits ?: (DEFAULT_STRECKENLAST_HEIGHT * state.scale)).coerceIn(30f, 2000f)
                val dir = if (state.mirrored) 1f else -1f
                listOf(
                    StampHandle(StampHandleKind.ENDPOINT_START, toWorld(-span * 0.5f, 0f)),
                    StampHandle(StampHandleKind.ENDPOINT_END, toWorld(span * 0.5f, 0f)),
                    StampHandle(StampHandleKind.HEIGHT, toWorld(0f, dir * height)),
                )
            }
            StampKind.MASSLINIE -> {
                val span = (state.params.spanUnits ?: (DEFAULT_MASSLINIE_SPAN * state.scale)).coerceIn(30f, 5000f)
                listOf(
                    StampHandle(StampHandleKind.ENDPOINT_START, toWorld(-span * 0.5f, 0f)),
                    StampHandle(StampHandleKind.ENDPOINT_END, toWorld(span * 0.5f, 0f)),
                )
            }
            StampKind.AXES -> {
                val xLen = (state.params.xLengthUnits ?: (DEFAULT_AXIS_LENGTH * state.scale)).coerceIn(50f, 4000f)
                val yLen = (state.params.yLengthUnits ?: (DEFAULT_AXIS_LENGTH * state.scale)).coerceIn(50f, 4000f)
                listOf(
                    StampHandle(StampHandleKind.ORIGIN, toWorld(0f, 0f)),
                    StampHandle(StampHandleKind.AXIS_X, toWorld(xLen, 0f)),
                    StampHandle(StampHandleKind.AXIS_Y, toWorld(0f, -yLen)),
                )
            }
            StampKind.MOMENT -> {
                val r = (state.params.radiusUnits ?: (DEFAULT_MOMENT_RADIUS * state.scale)).coerceIn(25f, 800f)
                listOf(
                    StampHandle(StampHandleKind.RADIUS, toWorld(r, 0f)),
                )
            }
            else -> {
                val b = worldBounds(
                    kind = state.kind,
                    anchor = state.anchor,
                    rotationDeg = state.rotationDeg,
                    scale = state.scale,
                    mirrored = state.mirrored,
                    params = state.params,
                )
                listOf(
                    StampHandle(StampHandleKind.SCALE_CORNER, Point2D(b.left, b.top)),
                    StampHandle(StampHandleKind.SCALE_CORNER, Point2D(b.right, b.top)),
                    StampHandle(StampHandleKind.SCALE_CORNER, Point2D(b.right, b.bottom)),
                    StampHandle(StampHandleKind.SCALE_CORNER, Point2D(b.left, b.bottom)),
                )
            }
        }
    }

    fun dragHandle(
        state: StampTransformState,
        handleIndex: Int,
        targetWorld: Point2D,
        snapAngle: Boolean = true,
    ): StampTransformState {
        val currentHandles = handles(state)
        val handle = currentHandles.getOrNull(handleIndex) ?: return state

        return when (handle.kind) {
            StampHandleKind.ENDPOINT_START, StampHandleKind.ENDPOINT_END -> {
                val pStart = currentHandles.firstOrNull { it.kind == StampHandleKind.ENDPOINT_START }?.position
                    ?: return state
                val pEnd = currentHandles.firstOrNull { it.kind == StampHandleKind.ENDPOINT_END }?.position
                    ?: return state
                val fixed = if (handle.kind == StampHandleKind.ENDPOINT_START) pEnd else pStart
                val moved = if (snapAngle) ShapeRecognizer.snapEndpoint(fixed, targetWorld, 2f) else targetWorld
                val newP1 = if (handle.kind == StampHandleKind.ENDPOINT_START) moved else pStart
                val newP2 = if (handle.kind == StampHandleKind.ENDPOINT_END) moved else pEnd
                val dx = newP2.x - newP1.x
                val dy = newP2.y - newP1.y
                val newSpan = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceIn(30f, 5000f)
                val rawDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                val newRot = RulerMath.normalizeAngleDeg(rawDeg)
                val mid = Point2D((newP1.x + newP2.x) * 0.5f, (newP1.y + newP2.y) * 0.5f)
                state.copy(
                    anchor = mid,
                    rotationDeg = newRot,
                    params = state.params.copy(spanUnits = newSpan),
                )
            }
            StampHandleKind.HEIGHT -> {
                val rad = Math.toRadians(state.rotationDeg.toDouble())
                // Local +y normal in world space
                val nyX = -sin(rad).toFloat()
                val nyY = cos(rad).toFloat()
                val localY = (targetWorld.x - state.anchor.x) * nyX + (targetWorld.y - state.anchor.y) * nyY
                val nextMirrored = localY >= 0f
                val nextHeight = abs(localY).coerceIn(30f, 2000f)
                state.copy(
                    mirrored = nextMirrored,
                    params = state.params.copy(heightUnits = nextHeight),
                )
            }
            StampHandleKind.ORIGIN -> {
                state.copy(anchor = targetWorld)
            }
            StampHandleKind.AXIS_X -> {
                val dx = targetWorld.x - state.anchor.x
                val dy = targetWorld.y - state.anchor.y
                val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceIn(50f, 4000f)
                val rawDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                val rot = if (snapAngle) RulerMath.snapAngle(rawDeg, windowDeg = 3f).angleDeg else RulerMath.normalizeAngleDeg(rawDeg)
                state.copy(
                    rotationDeg = rot,
                    params = state.params.copy(xLengthUnits = len),
                )
            }
            StampHandleKind.AXIS_Y -> {
                val rad = Math.toRadians(state.rotationDeg.toDouble())
                // Local -y axis vector in world space is (sin(rad), -cos(rad))
                val ux = sin(rad).toFloat()
                val uy = -cos(rad).toFloat()
                val dx = targetWorld.x - state.anchor.x
                val dy = targetWorld.y - state.anchor.y
                val proj = (dx * ux + dy * uy).coerceIn(50f, 4000f)
                state.copy(
                    params = state.params.copy(yLengthUnits = proj),
                )
            }
            StampHandleKind.RADIUS -> {
                val r = hypot(
                    (targetWorld.x - state.anchor.x).toDouble(),
                    (targetWorld.y - state.anchor.y).toDouble(),
                ).toFloat().coerceIn(25f, 800f)
                state.copy(
                    params = state.params.copy(radiusUnits = r),
                )
            }
            StampHandleKind.SCALE_CORNER -> state
        }
    }

    fun flip(state: StampTransformState): StampTransformState = when (state.kind) {
        StampKind.MOMENT -> {
            val effectiveCw = state.params.clockwise xor state.mirrored
            state.copy(
                mirrored = false,
                params = state.params.copy(clockwise = !effectiveCw),
            )
        }
        else -> state.copy(mirrored = !state.mirrored)
    }

    fun localBounds(kind: StampKind): Rect2D {
        val allPts = localPolylines(kind).flatMap { it.points }
        return SketchGeometry.boundsOf(allPts) ?: Rect2D(-50f, -50f, 50f, 50f)
    }

    fun worldBounds(
        kind: StampKind,
        anchor: Point2D,
        rotationDeg: Float,
        scale: Float,
        mirrored: Boolean,
        params: StampParams = StampParams(),
    ): Rect2D {
        if (kind == StampKind.MATH_FORMULA_CARD) {
            val hw = ((params.diagramWidthUnits ?: 360f) * scale * 0.5f).coerceAtLeast(40f)
            val hh = ((params.diagramHeightUnits ?: 140f) * scale * 0.5f).coerceAtLeast(30f)
            val corners = listOf(
                Point2D(-hw, -hh),
                Point2D(hw, -hh),
                Point2D(hw, hh),
                Point2D(-hw, hh),
            ).map { transformLocalPoint(it, anchor, rotationDeg, mirrored = false) }
            return SketchGeometry.boundsOf(corners) ?: Rect2D(anchor.x - hw, anchor.y - hh, anchor.x + hw, anchor.y + hh)
        }
        val allPts = worldPolylines(kind, anchor, rotationDeg, scale, mirrored, params).flatMap { it.points }
        return SketchGeometry.boundsOf(allPts) ?: Rect2D(anchor.x - 50f, anchor.y - 50f, anchor.x + 50f, anchor.y + 50f)
    }

    fun distanceToStamp(
        kind: StampKind,
        anchor: Point2D,
        rotationDeg: Float,
        scale: Float,
        mirrored: Boolean,
        worldPoint: Point2D,
        params: StampParams = StampParams(),
    ): Float {
        if (kind == StampKind.MATH_FORMULA_CARD) {
            val b = worldBounds(kind, anchor, rotationDeg, scale, mirrored, params)
            val dx = when {
                worldPoint.x < b.left -> b.left - worldPoint.x
                worldPoint.x > b.right -> worldPoint.x - b.right
                else -> 0f
            }
            val dy = when {
                worldPoint.y < b.top -> b.top - worldPoint.y
                worldPoint.y > b.bottom -> worldPoint.y - b.bottom
                else -> 0f
            }
            return hypot(dx.toDouble(), dy.toDouble()).toFloat()
        }
        var best = Float.MAX_VALUE
        for (poly in worldPolylines(kind, anchor, rotationDeg, scale, mirrored, params)) {
            val pts = poly.points
            for (i in 1 until pts.size) {
                best = min(best, PolylineMath.distancePointToSegment(worldPoint, pts[i - 1], pts[i]))
            }
        }
        return best
    }

    // ---- Helpers ----

    private fun circle(cx: Float, cy: Float, r: Float, segments: Int = CIRCLE_SEGMENTS): List<Point2D> =
        List(segments + 1) { i ->
            val a = 2.0 * Math.PI * i / segments
            Point2D(cx + r * cos(a).toFloat(), cy + r * sin(a).toFloat())
        }

    private fun hatchLinesBelow(
        xStart: Float,
        xEnd: Float,
        yGround: Float,
        drop: Float = 22f,
        step: Float = 20f,
    ): List<StampPolyline> {
        val out = ArrayList<StampPolyline>()
        var x = xStart
        while (x <= xEnd + 0.5f) {
            out.add(
                StampPolyline(
                    points = listOf(Point2D(x, yGround), Point2D(x - drop, yGround + drop)),
                    widthMultiplier = 0.7f,
                ),
            )
            x += step
        }
        return out
    }

    private fun arrowHeadV(tip: Point2D, backUnitX: Float, backUnitY: Float, headLen: Float): StampPolyline {
        val angle = Math.toRadians(28.0)
        val c = cos(angle).toFloat()
        val s = sin(angle).toFloat()
        val left = Point2D(
            tip.x + (backUnitX * c - backUnitY * s) * headLen,
            tip.y + (backUnitX * s + backUnitY * c) * headLen,
        )
        val right = Point2D(
            tip.x + (backUnitX * c + backUnitY * s) * headLen,
            tip.y + (-backUnitX * s + backUnitY * c) * headLen,
        )
        return StampPolyline(listOf(left, tip, right))
    }

    // ---- 10 Engineering Stamps ----

    private fun buildFestlager(scale: Float): List<StampPolyline> = buildList {
        val hatchStep = (20f * scale).coerceAtLeast(14f)
        val hatchDrop = (22f * scale).coerceAtLeast(14f)
        add(StampPolyline(circle(0f, -45f * scale, 12.5f * scale)))
        add(
            StampPolyline(
                listOf(
                    Point2D(0f, -32.5f * scale),
                    Point2D(-50f * scale, 45f * scale),
                    Point2D(50f * scale, 45f * scale),
                    Point2D(0f, -32.5f * scale),
                ),
            ),
        )
        add(StampPolyline(listOf(Point2D(-70f * scale, 45f * scale), Point2D(70f * scale, 45f * scale))))
        addAll(hatchLinesBelow(-52f * scale, 68f * scale, 45f * scale, drop = hatchDrop, step = hatchStep))
    }

    private fun buildLoslager(scale: Float): List<StampPolyline> = buildList {
        val hatchStep = (20f * scale).coerceAtLeast(14f)
        val hatchDrop = (22f * scale).coerceAtLeast(14f)
        add(StampPolyline(circle(0f, -50f * scale, 12.5f * scale)))
        add(
            StampPolyline(
                listOf(
                    Point2D(0f, -37.5f * scale),
                    Point2D(-48f * scale, 32f * scale),
                    Point2D(48f * scale, 32f * scale),
                    Point2D(0f, -37.5f * scale),
                ),
            ),
        )
        add(StampPolyline(listOf(Point2D(-70f * scale, 47f * scale), Point2D(70f * scale, 47f * scale))))
        addAll(hatchLinesBelow(-52f * scale, 68f * scale, 47f * scale, drop = hatchDrop, step = hatchStep))
    }

    private fun buildEinspannung(scale: Float): List<StampPolyline> = buildList {
        val halfH = 80f * scale
        val step = (20f * scale).coerceAtLeast(14f)
        val drop = (24f * scale).coerceAtLeast(14f)
        add(StampPolyline(listOf(Point2D(0f, -halfH), Point2D(0f, halfH)), widthMultiplier = 1.3f))
        var y = -halfH + 8f * scale
        while (y <= halfH - 8f * scale) {
            add(StampPolyline(listOf(Point2D(0f, y), Point2D(-drop, y + drop)), widthMultiplier = 0.7f))
            y += step
        }
    }

    private fun buildGelenk(scale: Float): List<StampPolyline> {
        val r = 20f * scale
        val arm = 45f * scale
        return listOf(
            StampPolyline(circle(0f, 0f, r)),
            StampPolyline(listOf(Point2D(-arm, 0f), Point2D(-r, 0f))),
            StampPolyline(listOf(Point2D(r, 0f), Point2D(arm, 0f))),
        )
    }

    private fun buildStuetze(scale: Float): List<StampPolyline> = buildList {
        val r = 15f * scale
        val hatchStep = (20f * scale).coerceAtLeast(14f)
        val hatchDrop = (20f * scale).coerceAtLeast(14f)
        add(StampPolyline(circle(0f, -85f * scale, r)))
        add(StampPolyline(listOf(Point2D(0f, -70f * scale), Point2D(0f, 50f * scale))))
        add(StampPolyline(circle(0f, 65f * scale, r)))
        add(StampPolyline(listOf(Point2D(-60f * scale, 80f * scale), Point2D(60f * scale, 80f * scale))))
        addAll(hatchLinesBelow(-42f * scale, 58f * scale, 80f * scale, drop = hatchDrop, step = hatchStep))
    }

    private fun buildStreckenlast(
        scale: Float,
        mirrored: Boolean,
        params: StampParams,
    ): List<StampPolyline> = buildList {
        val span = (params.spanUnits ?: (DEFAULT_STRECKENLAST_SPAN * scale)).coerceIn(40f, 5000f)
        val height = (params.heightUnits ?: (DEFAULT_STRECKENLAST_HEIGHT * scale)).coerceIn(30f, 2000f)
        val halfSpan = span * 0.5f
        val barY = if (mirrored) height else -height
        val backUnitY = if (mirrored) -1f else 1f
        val arrowHead = min(20f, height * 0.38f).coerceAtLeast(10f)

        // Top load bar + beam contact line (y = 0)
        add(StampPolyline(listOf(Point2D(-halfSpan, barY), Point2D(halfSpan, barY))))
        add(StampPolyline(listOf(Point2D(-halfSpan, 0f), Point2D(halfSpan, 0f))))

        val arrowCount = streckenlastArrowCount(span)
        for (i in 0 until arrowCount) {
            val x = if (arrowCount <= 1) 0f else -halfSpan + span * (i.toFloat() / (arrowCount - 1).toFloat())
            add(StampPolyline(listOf(Point2D(x, barY), Point2D(x, 0f))))
            add(arrowHeadV(Point2D(x, 0f), backUnitX = 0f, backUnitY = backUnitY, headLen = arrowHead))
        }
    }

    private fun buildMoment(
        scale: Float,
        mirrored: Boolean,
        params: StampParams,
    ): List<StampPolyline> {
        val r = (params.radiusUnits ?: (DEFAULT_MOMENT_RADIUS * scale)).coerceIn(25f, 800f)
        val effectiveClockwise = params.clockwise xor mirrored
        val startDeg = if (effectiveClockwise) -130.0 else 130.0
        val sweepDeg = if (effectiveClockwise) 260.0 else -260.0
        val arc = List(ARC_SEGMENTS + 1) { i ->
            val a = Math.toRadians(startDeg + sweepDeg * i / ARC_SEGMENTS)
            Point2D(r * cos(a).toFloat(), r * sin(a).toFloat())
        }
        val endRad = Math.toRadians(startDeg + sweepDeg)
        val sign = if (effectiveClockwise) 1f else -1f
        val backX = sign * sin(endRad).toFloat()
        val backY = -sign * cos(endRad).toFloat()
        val headLen = min(24f, r * 0.45f).coerceAtLeast(12f)
        return listOf(
            StampPolyline(arc),
            arrowHeadV(arc.last(), backX, backY, headLen = headLen),
            StampPolyline(listOf(Point2D(-8f, 0f), Point2D(8f, 0f)), widthMultiplier = 0.7f),
            StampPolyline(listOf(Point2D(0f, -8f), Point2D(0f, 8f)), widthMultiplier = 0.7f),
        )
    }

    private fun buildMasslinie(
        scale: Float,
        mirrored: Boolean,
        params: StampParams,
    ): List<StampPolyline> {
        val span = (params.spanUnits ?: (DEFAULT_MASSLINIE_SPAN * scale)).coerceIn(30f, 5000f)
        val halfSpan = span * 0.5f
        val tickTop = if (mirrored) -45f else -25f
        val tickBottom = if (mirrored) 25f else 45f
        val slash = 13f
        return listOf(
            StampPolyline(listOf(Point2D(-halfSpan - 16f, 0f), Point2D(halfSpan + 16f, 0f))),
            StampPolyline(listOf(Point2D(-halfSpan, tickTop), Point2D(-halfSpan, tickBottom)), widthMultiplier = 0.75f),
            StampPolyline(listOf(Point2D(halfSpan, tickTop), Point2D(halfSpan, tickBottom)), widthMultiplier = 0.75f),
            StampPolyline(listOf(Point2D(-halfSpan - slash, slash), Point2D(-halfSpan + slash, -slash)), widthMultiplier = 1.3f),
            StampPolyline(listOf(Point2D(halfSpan - slash, slash), Point2D(halfSpan + slash, -slash)), widthMultiplier = 1.3f),
        )
    }

    private fun buildAxes(
        scale: Float,
        params: StampParams,
        includeGlyphVectors: Boolean,
    ): List<StampPolyline> = buildList {
        if (includeGlyphVectors) {
            // Compact preview icon centered for the stamp tray thumbnail
            add(StampPolyline(listOf(Point2D(-75f, 55f), Point2D(95f, 55f))))
            add(arrowHeadV(Point2D(95f, 55f), backUnitX = -1f, backUnitY = 0f, headLen = 20f))
            add(StampPolyline(listOf(Point2D(80f, 75f), Point2D(96f, 95f)), widthMultiplier = 0.8f))
            add(StampPolyline(listOf(Point2D(96f, 75f), Point2D(80f, 95f)), widthMultiplier = 0.8f))
            add(StampPolyline(listOf(Point2D(-55f, 75f), Point2D(-55f, -95f))))
            add(arrowHeadV(Point2D(-55f, -95f), backUnitX = 0f, backUnitY = 1f, headLen = 20f))
            add(StampPolyline(listOf(Point2D(-95f, -95f), Point2D(-85f, -80f), Point2D(-75f, -95f)), widthMultiplier = 0.8f))
            add(StampPolyline(listOf(Point2D(-85f, -80f), Point2D(-93f, -65f)), widthMultiplier = 0.8f))
            return@buildList
        }

        val xLen = (params.xLengthUnits ?: (DEFAULT_AXIS_LENGTH * scale)).coerceIn(50f, 4000f)
        val yLen = (params.yLengthUnits ?: (DEFAULT_AXIS_LENGTH * scale)).coerceIn(50f, 4000f)
        val tail = 30f
        add(StampPolyline(listOf(Point2D(-tail, 0f), Point2D(xLen, 0f))))
        add(arrowHeadV(Point2D(xLen, 0f), backUnitX = -1f, backUnitY = 0f, headLen = 20f))
        add(StampPolyline(listOf(Point2D(0f, tail), Point2D(0f, -yLen))))
        add(arrowHeadV(Point2D(0f, -yLen), backUnitX = 0f, backUnitY = 1f, headLen = 20f))

        if (params.showTicks) {
            var tx = AXES_TICK_STEP_UNITS
            while (tx <= xLen - 26f) {
                add(StampPolyline(listOf(Point2D(tx, -8f), Point2D(tx, 8f)), widthMultiplier = 0.75f))
                tx += AXES_TICK_STEP_UNITS
            }
            var ty = AXES_TICK_STEP_UNITS
            while (ty <= yLen - 26f) {
                add(StampPolyline(listOf(Point2D(-8f, -ty), Point2D(8f, -ty)), widthMultiplier = 0.75f))
                ty += AXES_TICK_STEP_UNITS
            }
        }
    }

    private fun buildSchnitt(scale: Float): List<StampPolyline> {
        val s = scale.coerceAtLeast(0.3f)
        return listOf(
            StampPolyline(listOf(Point2D(-105f * s, 0f), Point2D(-55f * s, 0f)), widthMultiplier = 1.3f),
            StampPolyline(listOf(Point2D(-25f * s, 0f), Point2D(25f * s, 0f)), widthMultiplier = 0.85f),
            StampPolyline(listOf(Point2D(55f * s, 0f), Point2D(105f * s, 0f)), widthMultiplier = 1.3f),
            StampPolyline(listOf(Point2D(-105f * s, 0f), Point2D(-105f * s, -45f * s)), widthMultiplier = 1.2f),
            arrowHeadV(Point2D(-105f * s, -45f * s), backUnitX = 0f, backUnitY = 1f, headLen = min(22f, 18f * s).coerceAtLeast(12f)),
            StampPolyline(listOf(Point2D(105f * s, 0f), Point2D(105f * s, -45f * s)), widthMultiplier = 1.2f),
            arrowHeadV(Point2D(105f * s, -45f * s), backUnitX = 0f, backUnitY = 1f, headLen = min(22f, 18f * s).coerceAtLeast(12f)),
        )
    }
}
