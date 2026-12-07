package com.archnote.core.designsystem

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.dp

/**
 * Spacing, Radius & Motion tokens (DESIGN_SYSTEM §4.1 & §7.1).
 */
object ArchNoteSpacing {
    val space1 = 4.dp
    val space2 = 8.dp
    val space3 = 12.dp
    val space4 = 16.dp
    val space6 = 24.dp
    val space8 = 32.dp
    val space12 = 48.dp

    val dockThickness = 56.dp
    val dockMaxLength = 720.dp
    val topBarHeight = 48.dp
    val selectionBarHeight = 44.dp
    val minTouchTarget = 48.dp
    val edgeHandleLength = 40.dp
    val edgeHandleThickness = 4.dp
    val edgeHandleHitLength = 72.dp
    val edgeHandleHitThickness = 32.dp
    val edgeHandleBottomClearance = 8.dp
    val popoverMinWidth = 288.dp
    val popoverMaxWidth = 360.dp
    val popoverGap = 12.dp
    val pageCornerRadius = 2.dp
    val pageGap = 24.dp
}

object ArchNoteRadius {
    val radiusXs = 8.dp
    val radiusSm = 12.dp
    val radiusMd = 16.dp
    val radiusLg = 20.dp
    val radiusXl = 28.dp
}

object ArchNoteMotion {
    const val RETREAT_DEBOUNCE_MS = 300L
    const val RETREAT_DURATION_MS = 220
    const val HANDLE_FADE_IN_MS = 150
    const val HANDLE_FADE_IN_DELAY_MS = 120
    const val HANDLE_FADE_OUT_MS = 100
    const val RECALL_ALPHA_MS = 140
    const val POPOVER_ENTER_MS = 140
    const val POPOVER_EXIT_STYLUS_MS = 80
    const val POPOVER_EXIT_NORMAL_MS = 110
    const val ERASE_FADE_MS = 150
    const val STYLUS_GRACE_WINDOW_MS = 1200L
    const val HIGHLIGHTER_HOLD_MS = 350L

    fun <T> dockRetreat(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else tween(RETREAT_DURATION_MS, easing = FastOutLinearInEasing)

    fun <T> dockRecall(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)

    fun <T> dockRecallAlpha(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else tween(RECALL_ALPHA_MS, easing = LinearOutSlowInEasing)

    fun <T> handleFadeIn(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else tween(HANDLE_FADE_IN_MS, delayMillis = HANDLE_FADE_IN_DELAY_MS)

    fun <T> handleFadeOut(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else tween(HANDLE_FADE_OUT_MS)

    fun <T> popoverEnter(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else tween(POPOVER_ENTER_MS, easing = LinearOutSlowInEasing)

    fun <T> popoverExitStylus(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else tween(POPOVER_EXIT_STYLUS_MS)

    fun <T> popoverExitNormal(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else tween(POPOVER_EXIT_NORMAL_MS)

    fun <T> modeMorph(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else spring(dampingRatio = 0.9f, stiffness = 500f)

    fun <T> zoomSettle(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else spring(dampingRatio = 1.0f, stiffness = 600f)
}
