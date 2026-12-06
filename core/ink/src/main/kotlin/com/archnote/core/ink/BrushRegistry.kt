package com.archnote.core.ink

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.ink.brush.Brush
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.ExperimentalInkCustomBrushApi
import androidx.ink.brush.SelfOverlap
import androidx.ink.brush.StockBrushes
import androidx.ink.brush.compose.createWithComposeColor
import androidx.ink.storage.AndroidBrushFamilySerialization
import androidx.ink.storage.BrushFamilyDecodeCallback
import com.archnote.core.model.BrushKind
import com.archnote.core.model.LineStyle
import com.archnote.core.model.PenSlot
import com.archnote.core.model.PressureSensitivity
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure mathematical pressure-to-width profile mirrored 1:1 by the binary `.brush` assets generated
 * in `:tools:brushgen` (`ArchNoteBrushGenerator`). Used for documentation and JVM verification tests.
 */
data class BrushPressureProfile(
    val minSizeMultiplier: Float,
    val maxSizeMultiplier: Float,
    val pressureMin: Float = 0.05f,
    val pressureMax: Float = 0.95f,
    val bezierX1: Float = 0.32f,
    val bezierY1: Float = 0.05f,
    val bezierX2: Float = 0.45f,
    val bezierY2: Float = 0.98f,
) {
    val isConstantWidth: Boolean get() = minSizeMultiplier == maxSizeMultiplier

    /**
     * Evaluates the normalized width multiplier at stylus [pressure] in `[0, 1]`.
     */
    fun widthMultiplierAt(pressure: Float): Float {
        if (isConstantWidth) return minSizeMultiplier
        val u = ((pressure - pressureMin) / (pressureMax - pressureMin)).coerceIn(0f, 1f)
        val eased = evaluateCubicBezierY(u, bezierX1, bezierY1, bezierX2, bezierY2)
        return minSizeMultiplier + (maxSizeMultiplier - minSizeMultiplier) * eased
    }

    companion object {
        fun forBrush(
            kind: BrushKind,
            sensitivity: PressureSensitivity = PressureSensitivity.NATURAL,
        ): BrushPressureProfile = when (kind) {
            BrushKind.FOUNTAIN -> when (sensitivity) {
                PressureSensitivity.LOW -> BrushPressureProfile(
                    minSizeMultiplier = 0.68f,
                    maxSizeMultiplier = 1.40f,
                    bezierX1 = 0.35f,
                    bezierY1 = 0.08f,
                    bezierX2 = 0.50f,
                    bezierY2 = 0.96f,
                )
                PressureSensitivity.NATURAL -> BrushPressureProfile(
                    minSizeMultiplier = 0.52f,
                    maxSizeMultiplier = 1.75f,
                    bezierX1 = 0.35f,
                    bezierY1 = 0.08f,
                    bezierX2 = 0.50f,
                    bezierY2 = 0.96f,
                )
                PressureSensitivity.HIGH -> BrushPressureProfile(
                    minSizeMultiplier = 0.42f,
                    maxSizeMultiplier = 2.15f,
                    bezierX1 = 0.35f,
                    bezierY1 = 0.08f,
                    bezierX2 = 0.50f,
                    bezierY2 = 0.96f,
                )
            }
            BrushKind.GRAPHITE -> BrushPressureProfile(
                minSizeMultiplier = 0.38f,
                maxSizeMultiplier = 2.45f,
                bezierX1 = 0.30f,
                bezierY1 = 0.08f,
                bezierX2 = 0.48f,
                bezierY2 = 0.96f,
            )
            BrushKind.BALLPOINT -> BrushPressureProfile(
                minSizeMultiplier = 0.82f,
                maxSizeMultiplier = 1.15f,
                bezierX1 = 0.35f,
                bezierY1 = 0.10f,
                bezierX2 = 0.55f,
                bezierY2 = 0.95f,
            )
            BrushKind.FINELINER, BrushKind.HIGHLIGHTER -> BrushPressureProfile(1.0f, 1.0f)
        }

        private fun evaluateCubicBezierY(x: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
            if (x <= 0f) return 0f
            if (x >= 1f) return 1f
            // Solve B_x(t) = x via binary search (monotonic on [0, 1])
            var lo = 0f
            var hi = 1f
            repeat(20) {
                val mid = (lo + hi) * 0.5f
                val bx = cubic(mid, x1, x2)
                if (bx < x) lo = mid else hi = mid
            }
            val t = (lo + hi) * 0.5f
            return cubic(t, y1, y2).coerceIn(0f, 1f)
        }

        private fun cubic(t: Float, p1: Float, p2: Float): Float {
            val inv = 1f - t
            return 3f * inv * inv * t * p1 + 3f * inv * t * t * p2 + t * t * t
        }
    }
}

/**
 * Versioned brush registry (PROJECT_SPEC §4.4, ADR-01).
 *
 * - Never references "LATEST" semantics; pins explicit V1 stock families and custom `.brush` assets.
 * - Loads pre-serialized `.brush` assets from `assets/brushes/` under
 *   `@OptIn(ExperimentalInkCustomBrushApi::class)`, falling back safely to
 *   documented V1 stock families if an asset is missing or fails to decode on Ink 1.0.0.
 * - Enforces `0 < epsilon <= size` invariant on every created Brush.
 */
class BrushRegistry(
    context: Context,
    private val textureStore: AppTextureBitmapStore,
) {
    private val assetManager = context.applicationContext.assets
    private val decodedAssets = ConcurrentHashMap<String, BrushFamily>()
    private val assetLoadStatus = ConcurrentHashMap<String, Boolean>()

    // Explicitly versioned V1 stock families (never LATEST)
    private val pressurePenV1: BrushFamily = StockBrushes.pressurePen(StockBrushes.PressurePenVersion.V1)
    private val markerV1: BrushFamily = StockBrushes.marker(StockBrushes.MarkerVersion.V1)
    private val highlighterV1: BrushFamily =
        StockBrushes.highlighter(SelfOverlap.DISCARD, StockBrushes.HighlighterVersion.V1)
    private val dashedLineV1: BrushFamily = StockBrushes.dashedLine(StockBrushes.DashedLineVersion.V1)

    init {
        preloadCustomAssets()
    }

    @OptIn(ExperimentalInkCustomBrushApi::class)
    private fun preloadCustomAssets() {
        val assetMap = mapOf(
            FAMILY_FOUNTAIN_LOW_ASSET to "brushes/fountain_low_v1.brush",
            FAMILY_FOUNTAIN_NATURAL_ASSET to "brushes/fountain_natural_v1.brush",
            FAMILY_FOUNTAIN_HIGH_ASSET to "brushes/fountain_high_v1.brush",
            FAMILY_BALLPOINT_NATURAL_ASSET to "brushes/ballpoint_natural_v1.brush",
            FAMILY_FINELINER_DIN_ASSET to "brushes/fineliner_din_v1.brush",
            FAMILY_GRAPHITE_ASSET to "brushes/graphite_tilt_v1.brush",
            FAMILY_DASHED_ISO_ASSET to "brushes/dashed_iso_v1.brush",
            FAMILY_DOTTED_ASSET to "brushes/dotted_v1.brush",
            FAMILY_DASHDOT_ASSET to "brushes/dashdot_v1.brush",
        )
        for ((familyId, assetPath) in assetMap) {
            val loaded = runCatching {
                assetManager.open(assetPath).use { stream ->
                    AndroidBrushFamilySerialization.decode(
                        stream,
                        BrushFamilyDecodeCallback { textureId, bitmap ->
                            if (bitmap != null) {
                                textureStore.registerTexture(textureId, bitmap)
                            }
                            textureId
                        },
                    )
                }
            }.getOrNull()

            if (loaded != null) {
                decodedAssets[familyId] = loaded
                assetLoadStatus[familyId] = true
            } else {
                assetLoadStatus[familyId] = false
            }
        }
    }

    fun isAssetLoaded(familyId: String): Boolean = assetLoadStatus[familyId] == true

    fun resolveFamilyId(
        kind: BrushKind,
        lineStyle: LineStyle,
        pressureSensitivity: PressureSensitivity = PressureSensitivity.NATURAL,
    ): String {
        val supportsPattern = kind == BrushKind.BALLPOINT || kind == BrushKind.FINELINER
        if (supportsPattern && lineStyle != LineStyle.SOLID) {
            return when (lineStyle) {
                LineStyle.DASHED, LineStyle.DASH_DOT -> FAMILY_DASHED_STOCK
                LineStyle.DOTTED -> if (isAssetLoaded(FAMILY_DOTTED_ASSET)) FAMILY_DOTTED_ASSET else FAMILY_DASHED_STOCK
                LineStyle.SOLID -> FAMILY_MARKER
            }
        }
        return when (kind) {
            BrushKind.FOUNTAIN -> {
                val desired = when (pressureSensitivity) {
                    PressureSensitivity.LOW -> FAMILY_FOUNTAIN_LOW_ASSET
                    PressureSensitivity.NATURAL -> FAMILY_FOUNTAIN_NATURAL_ASSET
                    PressureSensitivity.HIGH -> FAMILY_FOUNTAIN_HIGH_ASSET
                }
                if (isAssetLoaded(desired)) desired else FAMILY_PRESSURE_PEN
            }
            BrushKind.BALLPOINT -> if (isAssetLoaded(FAMILY_BALLPOINT_NATURAL_ASSET)) FAMILY_BALLPOINT_NATURAL_ASSET else FAMILY_MARKER
            BrushKind.FINELINER -> if (isAssetLoaded(FAMILY_FINELINER_DIN_ASSET)) FAMILY_FINELINER_DIN_ASSET else FAMILY_MARKER
            BrushKind.GRAPHITE -> if (isAssetLoaded(FAMILY_GRAPHITE_ASSET)) FAMILY_GRAPHITE_ASSET else FAMILY_GRAPHITE_FALLBACK
            BrushKind.HIGHLIGHTER -> FAMILY_HIGHLIGHTER
        }
    }

    fun familyForId(familyId: String): BrushFamily = when (familyId) {
        FAMILY_FOUNTAIN_LOW_ASSET -> decodedAssets[FAMILY_FOUNTAIN_LOW_ASSET] ?: pressurePenV1
        FAMILY_FOUNTAIN_NATURAL_ASSET -> decodedAssets[FAMILY_FOUNTAIN_NATURAL_ASSET] ?: pressurePenV1
        FAMILY_FOUNTAIN_HIGH_ASSET -> decodedAssets[FAMILY_FOUNTAIN_HIGH_ASSET] ?: pressurePenV1
        FAMILY_BALLPOINT_NATURAL_ASSET -> decodedAssets[FAMILY_BALLPOINT_NATURAL_ASSET] ?: markerV1
        FAMILY_FINELINER_DIN_ASSET -> decodedAssets[FAMILY_FINELINER_DIN_ASSET] ?: markerV1
        FAMILY_PRESSURE_PEN -> pressurePenV1
        FAMILY_MARKER -> markerV1
        FAMILY_HIGHLIGHTER -> highlighterV1
        FAMILY_DASHED_STOCK -> dashedLineV1
        FAMILY_GRAPHITE_ASSET -> decodedAssets[FAMILY_GRAPHITE_ASSET] ?: markerV1
        FAMILY_GRAPHITE_FALLBACK -> markerV1
        FAMILY_DASHED_ISO_ASSET -> dashedLineV1
        FAMILY_DOTTED_ASSET -> decodedAssets[FAMILY_DOTTED_ASSET] ?: dashedLineV1
        FAMILY_DASHDOT_ASSET -> dashedLineV1
        else -> markerV1
    }

    fun epsilonFor(kind: BrushKind, sizeUnits: Float): Float {
        val desired = when (kind) {
            BrushKind.FINELINER -> 0.01f
            BrushKind.GRAPHITE -> 0.05f
            BrushKind.FOUNTAIN, BrushKind.BALLPOINT, BrushKind.HIGHLIGHTER -> 0.1f
        }
        // Invariant: 0 < epsilon <= size
        return desired.coerceIn(0.01f, sizeUnits.coerceAtLeast(0.02f))
    }

    fun createBrush(
        kind: BrushKind,
        lineStyle: LineStyle,
        colorArgb: Int,
        sizeUnits: Float,
        pressureSensitivity: PressureSensitivity = PressureSensitivity.NATURAL,
    ): Pair<String, Brush> {
        val safeSize = sizeUnits.coerceAtLeast(0.5f)
        val familyId = resolveFamilyId(kind, lineStyle, pressureSensitivity)
        val family = familyForId(familyId)
        val epsilon = epsilonFor(kind, safeSize)

        // ADR-01 fallback: if graphite asset is not loaded, render marker at 85% alpha
        val effectiveColor = if (kind == BrushKind.GRAPHITE && familyId == FAMILY_GRAPHITE_FALLBACK) {
            val base = Color(colorArgb)
            base.copy(alpha = (base.alpha * 0.85f).coerceIn(0.1f, 1f))
        } else {
            Color(colorArgb)
        }

        val brush = Brush.createWithComposeColor(
            family = family,
            color = effectiveColor,
            size = safeSize,
            epsilon = epsilon,
        )
        return familyId to brush
    }

    fun createBrushFromSlot(
        slot: PenSlot,
        pressureSensitivity: PressureSensitivity = PressureSensitivity.NATURAL,
    ): Pair<String, Brush> =
        createBrush(
            kind = slot.brushKind,
            lineStyle = slot.effectiveLineStyle(),
            colorArgb = slot.colorArgb,
            sizeUnits = slot.sizeUnits,
            pressureSensitivity = pressureSensitivity,
        )

    fun createBrushByPersistedColumns(
        familyId: String,
        colorArgb: Int,
        sizeUnits: Float,
        epsilon: Float,
    ): Brush {
        val safeSize = sizeUnits.coerceAtLeast(0.5f)
        val safeEpsilon = epsilon.coerceIn(0.01f, safeSize)
        return Brush.createWithComposeColor(
            family = familyForId(familyId),
            color = Color(colorArgb),
            size = safeSize,
            epsilon = safeEpsilon,
        )
    }

    companion object {
        const val FAMILY_FOUNTAIN_LOW_ASSET = "asset.fountain_low.v1"
        const val FAMILY_FOUNTAIN_NATURAL_ASSET = "asset.fountain_natural.v1"
        const val FAMILY_FOUNTAIN_HIGH_ASSET = "asset.fountain_high.v1"
        const val FAMILY_BALLPOINT_NATURAL_ASSET = "asset.ballpoint_natural.v1"
        const val FAMILY_FINELINER_DIN_ASSET = "asset.fineliner_din.v1"
        const val FAMILY_PRESSURE_PEN = "stock.pressurePen.v1"
        const val FAMILY_MARKER = "stock.marker.v1"
        const val FAMILY_HIGHLIGHTER = "stock.highlighter.v1"
        const val FAMILY_DASHED_STOCK = "stock.dashedLine.v1"
        const val FAMILY_GRAPHITE_ASSET = "asset.graphite_tilt.v1"
        const val FAMILY_GRAPHITE_FALLBACK = "fallback.graphite.marker.v1"
        const val FAMILY_DASHED_ISO_ASSET = "asset.dashed_iso.v1"
        const val FAMILY_DOTTED_ASSET = "asset.dotted.v1"
        const val FAMILY_DASHDOT_ASSET = "asset.dashdot.v1"
    }
}
