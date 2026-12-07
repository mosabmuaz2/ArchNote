package com.archnote.core.designsystem.ui.motion

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import com.archnote.core.model.MotionAppearanceMode
import kotlinx.coroutines.launch

/**
 * Global runtime motion & haptic preference propagated through [LocalArchMotionConfig].
 */
@Immutable
data class ArchMotionConfig(
    val mode: MotionAppearanceMode = MotionAppearanceMode.FULL,
    val hapticsEnabled: Boolean = true,
) {
    val isReducedMotion: Boolean
        get() = mode == MotionAppearanceMode.REDUCED_MOTION
}

val LocalArchMotionConfig = staticCompositionLocalOf { ArchMotionConfig() }

/**
 * Resolved pure-value motion tokens for JVM verification and Compose animations.
 * When [mode] is [MotionAppearanceMode.REDUCED_MOTION], all bouncy overshoots and
 * scale transforms are disabled cleanly (`allowsOvershoot = false`, `allowsScaleTransforms = false`,
 * damping ratio = `1.0f`, scales = `1.0f`).
 */
@Immutable
data class ArchMotionResolvedTokens(
    val mode: MotionAppearanceMode,
    val isReducedMotion: Boolean,
    val snappyDampingRatio: Float,
    val snappyStiffness: Float,
    val expressiveDampingRatio: Float,
    val expressiveStiffness: Float,
    val gentleDampingRatio: Float,
    val gentleStiffness: Float,
    val effectsDurationMs: Int,
    val mathSolveFadeDurationMs: Int,
    val allowsOvershoot: Boolean,
    val allowsScaleTransforms: Boolean,
    val popoverInitialScale: Float,
    val screenBookOpenInitialScale: Float,
    val screenLibraryBackScale: Float,
    val pageManagerInitialScale: Float,
) {
    fun resolvePressScale(targetScale: Float = 0.94f): Float =
        if (allowsScaleTransforms) targetScale.coerceIn(0.85f, 1.0f) else 1.0f
}

/**
 * Unified 2026 Motion Physics Engine for ArchNote.
 *
 * Powered exclusively by physics-based `spring(...)` specs for spatial movement and
 * smooth hardware-accelerated `graphicsLayer` transforms — zero stiff linear snaps and
 * zero overhead inside the active stylus ink hot path.
 */
object ArchMotion {
    const val SPATIAL_SNAPPY_DAMPING = 0.78f
    const val SPATIAL_SNAPPY_STIFFNESS = 520f

    const val SPATIAL_EXPRESSIVE_DAMPING = 0.72f
    const val SPATIAL_EXPRESSIVE_STIFFNESS = 360f

    const val SPATIAL_GENTLE_DAMPING = 0.88f
    const val SPATIAL_GENTLE_STIFFNESS = 260f

    const val EFFECTS_SMOOTH_DURATION_MS = 220
    const val POPOVER_EXIT_STYLUS_MS = 85
    const val MATH_SOLVE_FADE_MS = 260
    const val MATH_SOLVE_PULSE_MS = 520

    val SpatialSnappy: SpringSpec<Float> = spring(
        dampingRatio = SPATIAL_SNAPPY_DAMPING,
        stiffness = SPATIAL_SNAPPY_STIFFNESS,
    )

    val SpatialExpressive: SpringSpec<Float> = spring(
        dampingRatio = SPATIAL_EXPRESSIVE_DAMPING,
        stiffness = SPATIAL_EXPRESSIVE_STIFFNESS,
    )

    val SpatialGentle: SpringSpec<Float> = spring(
        dampingRatio = SPATIAL_GENTLE_DAMPING,
        stiffness = SPATIAL_GENTLE_STIFFNESS,
    )

    val EffectsSmooth: TweenSpec<Float> = tween(
        durationMillis = EFFECTS_SMOOTH_DURATION_MS,
        easing = FastOutSlowInEasing,
    )

    fun resolve(mode: MotionAppearanceMode): ArchMotionResolvedTokens = when (mode) {
        MotionAppearanceMode.FULL -> ArchMotionResolvedTokens(
            mode = mode,
            isReducedMotion = false,
            snappyDampingRatio = SPATIAL_SNAPPY_DAMPING,
            snappyStiffness = SPATIAL_SNAPPY_STIFFNESS,
            expressiveDampingRatio = SPATIAL_EXPRESSIVE_DAMPING,
            expressiveStiffness = SPATIAL_EXPRESSIVE_STIFFNESS,
            gentleDampingRatio = SPATIAL_GENTLE_DAMPING,
            gentleStiffness = SPATIAL_GENTLE_STIFFNESS,
            effectsDurationMs = EFFECTS_SMOOTH_DURATION_MS,
            mathSolveFadeDurationMs = MATH_SOLVE_FADE_MS,
            allowsOvershoot = true,
            allowsScaleTransforms = true,
            popoverInitialScale = 0.92f,
            screenBookOpenInitialScale = 0.95f,
            screenLibraryBackScale = 0.98f,
            pageManagerInitialScale = 0.94f,
        )
        MotionAppearanceMode.REDUCED_MOTION -> ArchMotionResolvedTokens(
            mode = mode,
            isReducedMotion = true,
            snappyDampingRatio = 1.0f,
            snappyStiffness = 1500f,
            expressiveDampingRatio = 1.0f,
            expressiveStiffness = 1500f,
            gentleDampingRatio = 1.0f,
            gentleStiffness = 1500f,
            effectsDurationMs = 90,
            mathSolveFadeDurationMs = 0,
            allowsOvershoot = false,
            allowsScaleTransforms = false,
            popoverInitialScale = 1.0f,
            screenBookOpenInitialScale = 1.0f,
            screenLibraryBackScale = 1.0f,
            pageManagerInitialScale = 1.0f,
        )
    }

    /** Press bounce, tool selection, active indicators, and keycaps. */
    fun <T> spatialSnappy(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = SPATIAL_SNAPPY_DAMPING,
                stiffness = SPATIAL_SNAPPY_STIFFNESS,
            )
        }

    /** Sheets, popovers, ClassWiz panel, magnetic dock snapping, and screen transitions. */
    fun <T> spatialExpressive(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = SPATIAL_EXPRESSIVE_DAMPING,
                stiffness = SPATIAL_EXPRESSIVE_STIFFNESS,
            )
        }

    /** Top Chrome auto-hide glide, Writing Lock exit/entry, and ambient state transitions. */
    fun <T> spatialGentle(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = SPATIAL_GENTLE_DAMPING,
                stiffness = SPATIAL_GENTLE_STIFFNESS,
            )
        }

    /** Alpha, glass tint, and theme color crossfades. */
    fun <T> effectsSmooth(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) {
            tween(durationMillis = 90, easing = FastOutSlowInEasing)
        } else {
            tween(durationMillis = EFFECTS_SMOOTH_DURATION_MS, easing = FastOutSlowInEasing)
        }

    /** Crisp spring scale (`0.92f -> 1f`) + fade anchored toward [transformOrigin]. */
    fun popoverEnterTransition(
        transformOrigin: TransformOrigin = TransformOrigin.Center,
        reducedMotion: Boolean = false,
    ): EnterTransition = if (reducedMotion) {
        fadeIn(animationSpec = effectsSmooth(reducedMotion = true))
    } else {
        fadeIn(animationSpec = effectsSmooth(reducedMotion = false)) + scaleIn(
            initialScale = 0.92f,
            transformOrigin = transformOrigin,
            animationSpec = spatialExpressive(reducedMotion = false),
        )
    }

    /** Crisp exit transition; ultra-fast fade when dismissed by stylus touch-down on canvas. */
    fun popoverExitTransition(
        transformOrigin: TransformOrigin = TransformOrigin.Center,
        dismissedByStylus: Boolean = false,
        reducedMotion: Boolean = false,
    ): ExitTransition = when {
        reducedMotion -> fadeOut(animationSpec = effectsSmooth(reducedMotion = true))
        dismissedByStylus -> fadeOut(animationSpec = tween(POPOVER_EXIT_STYLUS_MS))
        else -> fadeOut(animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)) + scaleOut(
            targetScale = 0.92f,
            transformOrigin = transformOrigin,
            animationSpec = spatialSnappy(reducedMotion = false),
        )
    }
}

/**
 * Smooth spring press-down compression + spring release bounce with subtle haptic tick.
 *
 * - Runs exclusively on the GPU RenderThread via lambda `graphicsLayer { ... }` (zero layout thrash).
 * - Observes pointer events on [PointerEventPass.Initial] WITHOUT consuming them so child/sibling
 *   `clickable` and drag handlers work identically with both stylus and finger ("Stylus Works Everywhere").
 * - Respects [LocalArchMotionConfig] Reduced Motion & Haptics preferences.
 */
fun Modifier.tactilePress(
    scale: Float = 0.94f,
    haptic: Boolean = true,
    enabled: Boolean = true,
): Modifier = composed {
    val motionConfig = LocalArchMotionConfig.current
    val hapticFeedback = LocalHapticFeedback.current
    val tokens = remember(motionConfig.mode) { ArchMotion.resolve(motionConfig.mode) }
    var isPressed by remember { mutableStateOf(false) }

    val animatedScale by animateFloatAsState(
        targetValue = if (enabled && isPressed) tokens.resolvePressScale(scale) else 1f,
        animationSpec = ArchMotion.spatialSnappy(motionConfig.isReducedMotion),
        label = "tactilePressScale",
    )

    val pointerMod = if (enabled && !motionConfig.isReducedMotion) {
        Modifier.pointerInput(enabled, haptic, motionConfig.hapticsEnabled, motionConfig.isReducedMotion) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val anyPressed = event.changes.any { it.pressed }
                    if (anyPressed && !isPressed) {
                        isPressed = true
                        if (haptic && motionConfig.hapticsEnabled && !motionConfig.isReducedMotion) {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    } else if (!anyPressed && isPressed) {
                        isPressed = false
                    }
                }
            }
        }
    } else {
        Modifier
    }

    this
        .then(pointerMod)
        .graphicsLayer {
            val s = animatedScale
            scaleX = s
            scaleY = s
        }
}

/**
 * Hardware-accelerated spring popover reveal (`0.92f -> 1f` + fade) anchored toward [transformOrigin].
 * Ideal for floating popovers, modal sheets, and dialogs that appear directly in composition.
 */
fun Modifier.glassPopoverEnterExit(
    transformOrigin: TransformOrigin = TransformOrigin.Center,
): Modifier = composed {
    val motionConfig = LocalArchMotionConfig.current
    val tokens = remember(motionConfig.mode) { ArchMotion.resolve(motionConfig.mode) }
    val scaleAnim = remember { Animatable(tokens.popoverInitialScale) }
    val alphaAnim = remember { Animatable(if (motionConfig.isReducedMotion) 1f else 0f) }

    LaunchedEffect(motionConfig.isReducedMotion) {
        if (motionConfig.isReducedMotion) {
            scaleAnim.snapTo(1f)
            alphaAnim.snapTo(1f)
        } else {
            launch {
                scaleAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = ArchMotion.spatialExpressive(reducedMotion = false),
                )
            }
            launch {
                alphaAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = ArchMotion.effectsSmooth(reducedMotion = false),
                )
            }
        }
    }

    this.graphicsLayer {
        this.transformOrigin = transformOrigin
        val s = scaleAnim.value
        scaleX = s
        scaleY = s
        alpha = alphaAnim.value.coerceIn(0f, 1f)
    }
}
