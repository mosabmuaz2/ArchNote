package com.archnote.tools.brushgen

import androidx.ink.brush.BrushBehavior
import androidx.ink.brush.BrushCoat
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.BrushPaint
import androidx.ink.brush.BrushTip
import androidx.ink.brush.SelfOverlap
import androidx.ink.brush.TextureBitmapStore
import androidx.ink.brush.behavior.DampingNode
import androidx.ink.brush.behavior.NoiseNode
import androidx.ink.brush.behavior.OutOfRange
import androidx.ink.brush.behavior.ProgressDomain
import androidx.ink.brush.behavior.SourceNode
import androidx.ink.brush.behavior.TargetNode
import androidx.ink.storage.encode
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * ADR-01: Build-only programmatic custom BrushFamily generator using androidx.ink 1.1.0-alpha03+.
 * Produces binary `.brush` assets decoded at runtime by androidx.ink 1.0.0 stable.
 */
object ArchNoteBrushGenerator {

    const val TEXTURE_PENCIL_GRAIN = "pencil_grain"

    /**
     * Graphite Pencil with tilt-shading and seamless paper grain texture (PROJECT_SPEC §7 Phase 1).
     * - TILT_IN_RADIANS [0, 1.1] -> WIDTH_MULTIPLIER [1.0, 3.5]
     * - TILT_IN_RADIANS [0, 1.1] -> OPACITY_MULTIPLIER [0.9, 0.35]
     * - NORMALIZED_PRESSURE [0, 1] -> OPACITY_MULTIPLIER [0.55, 1.0] (15 ms damping)
     * - Subtle grain noise wobble + TilingTexture("pencil_grain", BlendMode.MODULATE)
     */
    fun createGraphiteTiltFamily(): BrushFamily {
        val tiltWidth = BrushBehavior(
            terminalNode = TargetNode(
                target = TargetNode.Target.WIDTH_MULTIPLIER,
                targetModifierRangeStart = 1.0f,
                targetModifierRangeEnd = 3.5f,
                input = DampingNode(
                    dampingSource = ProgressDomain.TIME_IN_SECONDS,
                    dampingGap = 0.02f,
                    input = SourceNode(
                        source = SourceNode.Source.TILT_IN_RADIANS,
                        sourceValueRangeStart = 0.0f,
                        sourceValueRangeEnd = 1.1f,
                        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                    ),
                ),
            ),
        )

        val tiltOpacity = BrushBehavior(
            terminalNode = TargetNode(
                target = TargetNode.Target.OPACITY_MULTIPLIER,
                targetModifierRangeStart = 0.9f,
                targetModifierRangeEnd = 0.35f,
                input = DampingNode(
                    dampingSource = ProgressDomain.TIME_IN_SECONDS,
                    dampingGap = 0.02f,
                    input = SourceNode(
                        source = SourceNode.Source.TILT_IN_RADIANS,
                        sourceValueRangeStart = 0.0f,
                        sourceValueRangeEnd = 1.1f,
                        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                    ),
                ),
            ),
        )

        val pressureOpacity = BrushBehavior(
            terminalNode = TargetNode(
                target = TargetNode.Target.OPACITY_MULTIPLIER,
                targetModifierRangeStart = 0.55f,
                targetModifierRangeEnd = 1.0f,
                input = DampingNode(
                    dampingSource = ProgressDomain.TIME_IN_SECONDS,
                    dampingGap = 0.015f,
                    input = SourceNode(
                        source = SourceNode.Source.NORMALIZED_PRESSURE,
                        sourceValueRangeStart = 0.0f,
                        sourceValueRangeEnd = 1.0f,
                        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                    ),
                ),
            ),
        )

        val microGrain = BrushBehavior(
            terminalNode = TargetNode(
                target = TargetNode.Target.OPACITY_MULTIPLIER,
                targetModifierRangeStart = 0.85f,
                targetModifierRangeEnd = 1.0f,
                input = NoiseNode(
                    seed = 73,
                    varyOver = ProgressDomain.DISTANCE_IN_CENTIMETERS,
                    basePeriod = 0.12f,
                ),
            ),
        )

        val tip = BrushTip(
            scaleX = 1.0f,
            scaleY = 1.0f,
            cornerRounding = 1.0f,
            behaviors = listOf(tiltWidth, tiltOpacity, pressureOpacity, microGrain),
        )

        val paint = BrushPaint(
            selfOverlap = SelfOverlap.ANY,
            textureLayers = listOf(
                BrushPaint.TilingTexture(
                    clientTextureId = TEXTURE_PENCIL_GRAIN,
                    sizeX = 40f, // 4.0 mm in 0.1 mm stroke units
                    sizeY = 40f,
                    sizeUnit = BrushPaint.TextureLayer.SizeUnit.STROKE_COORDINATES,
                    blendMode = BrushPaint.TextureLayer.BlendMode.MODULATE,
                ),
            ),
        )

        return BrushFamily(
            coats = listOf(BrushCoat(tip = tip, paint = paint)),
        )
    }

    /**
     * ISO 128-20 Dotted line (dot 0.5d, gap 3d -> particleGapDistanceScale = 3.5).
     */
    fun createDottedIsoFamily(): BrushFamily {
        val tip = BrushTip(
            scaleX = 1.0f,
            scaleY = 1.0f,
            cornerRounding = 1.0f,
            particleGapDistanceScale = 3.5f,
        )
        return BrushFamily(
            coats = listOf(BrushCoat(tip = tip, paint = BrushPaint(selfOverlap = SelfOverlap.DISCARD))),
        )
    }

    /**
     * ISO 128-20 Dashed line (dash 12d, gap 3d) using discrete elongated capsules.
     */
    fun createDashedIsoFamily(): BrushFamily {
        val tip = BrushTip(
            scaleX = 6.0f,
            scaleY = 1.0f,
            cornerRounding = 0.2f,
            particleGapDistanceScale = 9.0f,
        )
        return BrushFamily(
            coats = listOf(BrushCoat(tip = tip, paint = BrushPaint(selfOverlap = SelfOverlap.DISCARD))),
        )
    }

    /**
     * ISO 128-20 Dash-Dot line (long dash coat + alternating dot coat).
     */
    fun createDashDotIsoFamily(): BrushFamily {
        val dashCoat = BrushCoat(
            tip = BrushTip(
                scaleX = 10.0f,
                scaleY = 1.0f,
                cornerRounding = 0.2f,
                particleGapDistanceScale = 16.0f,
            ),
            paint = BrushPaint(selfOverlap = SelfOverlap.DISCARD),
        )
        val dotCoat = BrushCoat(
            tip = BrushTip(
                scaleX = 1.0f,
                scaleY = 1.0f,
                cornerRounding = 1.0f,
                particleGapDistanceScale = 16.0f,
            ),
            paint = BrushPaint(selfOverlap = SelfOverlap.DISCARD),
        )
        return BrushFamily(coats = listOf(dashCoat, dotCoat))
    }

    fun encodeFamily(
        family: BrushFamily,
        textureStore: TextureBitmapStore = TextureBitmapStore { null },
    ): ByteArray = ByteArrayOutputStream().use { out ->
        family.encode(out, textureStore)
        out.toByteArray()
    }

    fun writeAllAssets(outputDir: File) {
        outputDir.mkdirs()
        val assets = mapOf(
            "graphite_tilt_v1.brush" to createGraphiteTiltFamily(),
            "dashed_iso_v1.brush" to createDashedIsoFamily(),
            "dotted_v1.brush" to createDottedIsoFamily(),
            "dashdot_v1.brush" to createDashDotIsoFamily(),
        )
        assets.forEach { (filename, family) ->
            File(outputDir, filename).writeBytes(encodeFamily(family))
        }
    }
}
