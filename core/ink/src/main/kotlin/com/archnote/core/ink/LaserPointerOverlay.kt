package com.archnote.core.ink

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import com.archnote.core.model.LaserPointerMode

/**
 * Pure ephemeral state holder for the Dual-Mode Laser Pointer (Phase 5C).
 *
 * Strict guarantees:
 * - Read ONLY inside the draw phase of [LaserPointerOverlay] (zero recompositions during 120Hz input).
 * - Ephemeral by design: NEVER persisted to Room and NEVER pushed to the undo/redo stack.
 * - `DOT` mode: glowing red laser dot with soft halo directly under stylus/finger tip; vanishes on lift.
 * - `LINE` mode: glowing red laser ribbon trail that smoothly fades out over ~1.5 s after lifting.
 */
@Stable
class LaserPointerState(
    val fadeDurationMs: Long = DEFAULT_FADE_DURATION_MS,
) {
    internal data class TrailPoint(
        val position: Offset,
        val timestampMs: Long,
        val strokeId: Long,
    )

    var activeDotPosition: Offset? by mutableStateOf(null)
        private set

    internal val trailPoints = ArrayList<TrailPoint>(256)

    /** Monotonic tick bumped in draw/frame loop only while active or fading. */
    var frameTick: Long by mutableLongStateOf(0L)
        private set

    var hasActiveTrail: Boolean by mutableStateOf(false)
        private set

    private var currentStrokeId: Long = 0L

    fun onDown(position: Offset, mode: LaserPointerMode, nowMs: Long) {
        when (mode) {
            LaserPointerMode.DOT -> {
                activeDotPosition = position
                frameTick++
            }
            LaserPointerMode.LINE -> {
                currentStrokeId++
                activeDotPosition = position
                trailPoints.add(TrailPoint(position, nowMs, currentStrokeId))
                hasActiveTrail = true
                frameTick++
            }
        }
    }

    fun onMove(position: Offset, mode: LaserPointerMode, nowMs: Long) {
        activeDotPosition = position
        if (mode == LaserPointerMode.LINE) {
            val last = trailPoints.lastOrNull()
            if (last == null || last.strokeId != currentStrokeId || (position - last.position).getDistanceSquared() >= 4f) {
                trailPoints.add(TrailPoint(position, nowMs, currentStrokeId))
                hasActiveTrail = true
            }
        }
        frameTick++
    }

    fun onUp(mode: LaserPointerMode) {
        activeDotPosition = null
        if (mode == LaserPointerMode.DOT) {
            frameTick++
        } else {
            // Line mode keeps trailPoints so they fade out smoothly over fadeDurationMs
            frameTick++
        }
    }

    fun pruneExpired(nowMs: Long): Boolean {
        if (trailPoints.isEmpty()) {
            hasActiveTrail = false
            return false
        }
        val cutoff = nowMs - fadeDurationMs
        var firstValid = 0
        while (firstValid < trailPoints.size && trailPoints[firstValid].timestampMs < cutoff) {
            firstValid++
        }
        if (firstValid > 0) {
            trailPoints.subList(0, firstValid).clear()
        }
        val stillActive = trailPoints.isNotEmpty()
        hasActiveTrail = stillActive
        frameTick++
        return stillActive
    }

    fun clear() {
        activeDotPosition = null
        trailPoints.clear()
        hasActiveTrail = false
        frameTick++
    }

    companion object {
        const val DEFAULT_FADE_DURATION_MS: Long = 1500L
    }
}

/**
 * Draw-phase-only Laser Pointer overlay rendering crisp glowing red Dot and fading Line trails.
 */
@Composable
fun LaserPointerOverlay(
    state: LaserPointerState,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current

    // Run a lightweight frame loop ONLY while a Line trail is actively fading (0% idle CPU)
    LaunchedEffect(state.hasActiveTrail) {
        if (!state.hasActiveTrail) return@LaunchedEffect
        while (state.hasActiveTrail) {
            withFrameNanos {
                state.pruneExpired(System.currentTimeMillis())
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        @Suppress("UNUSED_VARIABLE")
        val tick = state.frameTick
        val nowMs = System.currentTimeMillis()
        val dpPx = density.density

        // 1. Line mode glowing ribbon trail with smooth ~1.5s fade-out
        val pts = state.trailPoints
        if (pts.size >= 2) {
            val fadeMs = state.fadeDurationMs.coerceAtLeast(100L).toFloat()
            val outerWidth = 14f * dpPx
            val midWidth = 7f * dpPx
            val coreWidth = 2.8f * dpPx
            for (i in 1 until pts.size) {
                val p0 = pts[i - 1]
                val p1 = pts[i]
                if (p0.strokeId != p1.strokeId) continue
                val ageMs = (nowMs - p1.timestampMs).coerceAtLeast(0L).toFloat()
                val life = (1f - ageMs / fadeMs).coerceIn(0f, 1f)
                if (life <= 0.01f) continue

                val smoothAlpha = life * life
                drawLine(
                    color = LASER_GLOW_RED.copy(alpha = 0.24f * smoothAlpha),
                    start = p0.position,
                    end = p1.position,
                    strokeWidth = outerWidth * (0.65f + 0.35f * life),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = LASER_BRIGHT_RED.copy(alpha = 0.72f * smoothAlpha),
                    start = p0.position,
                    end = p1.position,
                    strokeWidth = midWidth * (0.70f + 0.30f * life),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = LASER_CORE_WHITE_RED.copy(alpha = 0.96f * smoothAlpha),
                    start = p0.position,
                    end = p1.position,
                    strokeWidth = coreWidth,
                    cap = StrokeCap.Round,
                )
            }
        }

        // 2. Active glowing red laser dot under tip (Dot mode, and leading tip in Line mode)
        val dot = state.activeDotPosition
        if (dot != null) {
            val haloRadius = 22f * dpPx
            val midRadius = 9f * dpPx
            val coreRadius = 4.2f * dpPx
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        LASER_BRIGHT_RED.copy(alpha = 0.48f),
                        LASER_GLOW_RED.copy(alpha = 0.16f),
                        Color.Transparent,
                    ),
                    center = dot,
                    radius = haloRadius,
                ),
                radius = haloRadius,
                center = dot,
            )
            drawCircle(
                color = LASER_BRIGHT_RED.copy(alpha = 0.92f),
                radius = midRadius,
                center = dot,
            )
            drawCircle(
                color = LASER_CORE_WHITE_RED,
                radius = coreRadius,
                center = dot,
            )
        }
    }
}

private val LASER_GLOW_RED = Color(0xFFFF1744)
private val LASER_BRIGHT_RED = Color(0xFFFF2D2D)
private val LASER_CORE_WHITE_RED = Color(0xFFFFECEC)
