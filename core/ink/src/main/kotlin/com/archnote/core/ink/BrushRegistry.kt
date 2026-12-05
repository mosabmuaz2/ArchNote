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
import java.util.concurrent.ConcurrentHashMap

/**
 * Versioned brush registry (PROJECT_SPEC §4.4, ADR-01).
 *
 * - Never references "LATEST" semantics; pins explicit V1 stock families.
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

    fun resolveFamilyId(kind: BrushKind, lineStyle: LineStyle): String {
        val supportsPattern = kind == BrushKind.BALLPOINT || kind == BrushKind.FINELINER
        if (supportsPattern && lineStyle != LineStyle.SOLID) {
            return when (lineStyle) {
                LineStyle.DASHED -> if (isAssetLoaded(FAMILY_DASHED_ISO_ASSET)) FAMILY_DASHED_ISO_ASSET else FAMILY_DASHED_STOCK
                LineStyle.DOTTED -> if (isAssetLoaded(FAMILY_DOTTED_ASSET)) FAMILY_DOTTED_ASSET else FAMILY_DASHED_STOCK
                LineStyle.DASH_DOT -> if (isAssetLoaded(FAMILY_DASHDOT_ASSET)) FAMILY_DASHDOT_ASSET else FAMILY_DASHED_STOCK
                LineStyle.SOLID -> FAMILY_MARKER
            }
        }
        return when (kind) {
            BrushKind.FOUNTAIN -> FAMILY_PRESSURE_PEN
            BrushKind.BALLPOINT -> FAMILY_MARKER
            BrushKind.FINELINER -> FAMILY_MARKER
            BrushKind.GRAPHITE -> if (isAssetLoaded(FAMILY_GRAPHITE_ASSET)) FAMILY_GRAPHITE_ASSET else FAMILY_GRAPHITE_FALLBACK
            BrushKind.HIGHLIGHTER -> FAMILY_HIGHLIGHTER
        }
    }

    fun familyForId(familyId: String): BrushFamily = when (familyId) {
        FAMILY_PRESSURE_PEN -> pressurePenV1
        FAMILY_MARKER -> markerV1
        FAMILY_HIGHLIGHTER -> highlighterV1
        FAMILY_DASHED_STOCK -> dashedLineV1
        FAMILY_GRAPHITE_ASSET -> decodedAssets[FAMILY_GRAPHITE_ASSET] ?: markerV1
        FAMILY_GRAPHITE_FALLBACK -> markerV1
        FAMILY_DASHED_ISO_ASSET -> decodedAssets[FAMILY_DASHED_ISO_ASSET] ?: dashedLineV1
        FAMILY_DOTTED_ASSET -> decodedAssets[FAMILY_DOTTED_ASSET] ?: dashedLineV1
        FAMILY_DASHDOT_ASSET -> decodedAssets[FAMILY_DASHDOT_ASSET] ?: dashedLineV1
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
    ): Pair<String, Brush> {
        val safeSize = sizeUnits.coerceAtLeast(0.5f)
        val familyId = resolveFamilyId(kind, lineStyle)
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

    fun createBrushFromSlot(slot: PenSlot): Pair<String, Brush> =
        createBrush(
            kind = slot.brushKind,
            lineStyle = slot.effectiveLineStyle(),
            colorArgb = slot.colorArgb,
            sizeUnits = slot.sizeUnits,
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
