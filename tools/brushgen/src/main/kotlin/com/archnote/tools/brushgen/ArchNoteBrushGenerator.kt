package com.archnote.tools.brushgen

import androidx.ink.brush.BrushBehavior
import androidx.ink.brush.BrushCoat
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.BrushPaint
import androidx.ink.brush.BrushTip
import androidx.ink.brush.SelfOverlap
import androidx.ink.brush.TextureBitmapStore
import androidx.ink.brush.behavior.DampingNode
import androidx.ink.brush.behavior.EasingFunction
import androidx.ink.brush.behavior.NoiseNode
import androidx.ink.brush.behavior.OutOfRange
import androidx.ink.brush.behavior.ProgressDomain
import androidx.ink.brush.behavior.ResponseNode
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

    private fun expressiveInputModel() = BrushFamily.InputModel.SlidingWindowModel(
        windowDurationMillis = 20L,
        upsamplingFrequencyHz = 240,
    )

    private fun precisionInputModel() = BrushFamily.InputModel.SlidingWindowModel(
        windowDurationMillis = 14L,
        upsamplingFrequencyHz = 240,
    )

    /**
     * Expressive Fountain Pen with organic non-linear pressure swell (light hairline -> bold press),
     * subtle velocity tapering for silky curves, and slightly elliptical nib geometry.
     *
     * Default (Natural): `0.30x` -> `2.80x` (~2.6x-3.0x firm swell, matching Honor Notes fluidity).
     */
    fun createFountainExpressiveFamily(
        minSizeMultiplier: Float = 0.30f,
        maxSizeMultiplier: Float = 2.80f,
    ): BrushFamily {
        val pressureSize = BrushBehavior(
            terminalNode = TargetNode(
                target = TargetNode.Target.SIZE_MULTIPLIER,
                targetModifierRangeStart = minSizeMultiplier,
                targetModifierRangeEnd = maxSizeMultiplier,
                input = DampingNode(
                    dampingSource = ProgressDomain.TIME_IN_SECONDS,
                    dampingGap = 0.014f,
                    input = ResponseNode(
                        responseCurve = EasingFunction.CubicBezier(0.32f, 0.05f, 0.45f, 0.98f),
                        input = SourceNode(
                            source = SourceNode.Source.NORMALIZED_PRESSURE,
                            sourceValueRangeStart = 0.05f,
                            sourceValueRangeEnd = 0.95f,
                            sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                        ),
                    ),
                ),
            ),
        )

        val velocityTaper = BrushBehavior(
            terminalNode = TargetNode(
                target = TargetNode.Target.SIZE_MULTIPLIER,
                targetModifierRangeStart = 1.0f,
                targetModifierRangeEnd = 0.82f,
                input = DampingNode(
                    dampingSource = ProgressDomain.TIME_IN_SECONDS,
                    dampingGap = 0.025f,
                    input = SourceNode(
                        source = SourceNode.Source.SPEED_IN_CENTIMETERS_PER_SECOND,
                        sourceValueRangeStart = 10.0f,
                        sourceValueRangeEnd = 65.0f,
                        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                    ),
                ),
            ),
        )

        val tip = BrushTip(
            scaleX = 1.12f,
            scaleY = 0.88f,
            cornerRounding = 1.0f,
            behaviors = listOf(pressureSize, velocityTaper),
        )

        return BrushFamily(
            coats = listOf(BrushCoat(tip = tip, paint = BrushPaint(selfOverlap = SelfOverlap.ANY))),
            inputModel = expressiveInputModel(),
        )
    }

    /**
     * Natural Ballpoint Pen: subtle, controlled pressure modulation (`0.65x` -> `1.35x`) with
     * smooth input filtering and slight ink-flow opacity response.
     */
    fun createBallpointNaturalFamily(): BrushFamily {
        val pressureSize = BrushBehavior(
            terminalNode = TargetNode(
                target = TargetNode.Target.SIZE_MULTIPLIER,
                targetModifierRangeStart = 0.65f,
                targetModifierRangeEnd = 1.35f,
                input = DampingNode(
                    dampingSource = ProgressDomain.TIME_IN_SECONDS,
                    dampingGap = 0.015f,
                    input = ResponseNode(
                        responseCurve = EasingFunction.CubicBezier(0.35f, 0.10f, 0.55f, 0.95f),
                        input = SourceNode(
                            source = SourceNode.Source.NORMALIZED_PRESSURE,
                            sourceValueRangeStart = 0.05f,
                            sourceValueRangeEnd = 0.95f,
                            sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                        ),
                    ),
                ),
            ),
        )

        val pressureOpacity = BrushBehavior(
            terminalNode = TargetNode(
                target = TargetNode.Target.OPACITY_MULTIPLIER,
                targetModifierRangeStart = 0.84f,
                targetModifierRangeEnd = 1.0f,
                input = DampingNode(
                    dampingSource = ProgressDomain.TIME_IN_SECONDS,
                    dampingGap = 0.015f,
                    input = SourceNode(
                        source = SourceNode.Source.NORMALIZED_PRESSURE,
                        sourceValueRangeStart = 0.0f,
                        sourceValueRangeEnd = 0.85f,
                        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                    ),
                ),
            ),
        )

        val tip = BrushTip(
            scaleX = 1.0f,
            scaleY = 1.0f,
            cornerRounding = 1.0f,
            behaviors = listOf(pressureSize, pressureOpacity),
        )

        return BrushFamily(
            coats = listOf(BrushCoat(tip = tip, paint = BrushPaint(selfOverlap = SelfOverlap.ANY))),
            inputModel = expressiveInputModel(),
        )
    }

    /**
     * DIN Technical Fineliner: strictly constant engineering line width (ZERO pressure variation)
     * with crisp precision curve smoothing.
     */
    fun createFinelinerDinFamily(): BrushFamily {
        val tip = BrushTip(
            scaleX = 1.0f,
            scaleY = 1.0f,
            cornerRounding = 1.0f,
            behaviors = emptyList(),
        )
        return BrushFamily(
            coats = listOf(BrushCoat(tip = tip, paint = BrushPaint(selfOverlap = SelfOverlap.ANY))),
            inputModel = precisionInputModel(),
        )
    }

    /**
     * Graphite Pencil with expressive pressure + tilt shading and seamless paper grain texture.
     * - NORMALIZED_PRESSURE [0.05, 0.95] -> SIZE_MULTIPLIER [0.38, 2.45] (organic curve)
     * - NORMALIZED_PRESSURE [0.0, 1.0] -> OPACITY_MULTIPLIER [0.40, 1.0] (15 ms damping)
     * - TILT_IN_RADIANS [0.15, 1.1] -> WIDTH_MULTIPLIER [1.0, 3.2]
     * - TILT_IN_RADIANS [0.15, 1.1] -> OPACITY_MULTIPLIER [0.95, 0.40]
     * - Subtle grain noise wobble + TilingTexture("pencil_grain", BlendMode.MODULATE)
     */
    fun createGraphiteTiltFamily(): BrushFamily {
        val pressureSize = BrushBehavior(
            terminalNode = TargetNode(
                target = TargetNode.Target.SIZE_MULTIPLIER,
                targetModifierRangeStart = 0.38f,
                targetModifierRangeEnd = 2.45f,
                input = DampingNode(
                    dampingSource = ProgressDomain.TIME_IN_SECONDS,
                    dampingGap = 0.015f,
                    input = ResponseNode(
                        responseCurve = EasingFunction.CubicBezier(0.30f, 0.08f, 0.48f, 0.96f),
                        input = SourceNode(
                            source = SourceNode.Source.NORMALIZED_PRESSURE,
                            sourceValueRangeStart = 0.05f,
                            sourceValueRangeEnd = 0.95f,
                            sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                        ),
                    ),
                ),
            ),
        )

        val tiltWidth = BrushBehavior(
            terminalNode = TargetNode(
                target = TargetNode.Target.WIDTH_MULTIPLIER,
                targetModifierRangeStart = 1.0f,
                targetModifierRangeEnd = 3.2f,
                input = DampingNode(
                    dampingSource = ProgressDomain.TIME_IN_SECONDS,
                    dampingGap = 0.02f,
                    input = SourceNode(
                        source = SourceNode.Source.TILT_IN_RADIANS,
                        sourceValueRangeStart = 0.15f,
                        sourceValueRangeEnd = 1.1f,
                        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                    ),
                ),
            ),
        )

        val tiltOpacity = BrushBehavior(
            terminalNode = TargetNode(
                target = TargetNode.Target.OPACITY_MULTIPLIER,
                targetModifierRangeStart = 0.95f,
                targetModifierRangeEnd = 0.40f,
                input = DampingNode(
                    dampingSource = ProgressDomain.TIME_IN_SECONDS,
                    dampingGap = 0.02f,
                    input = SourceNode(
                        source = SourceNode.Source.TILT_IN_RADIANS,
                        sourceValueRangeStart = 0.15f,
                        sourceValueRangeEnd = 1.1f,
                        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                    ),
                ),
            ),
        )

        val pressureOpacity = BrushBehavior(
            terminalNode = TargetNode(
                target = TargetNode.Target.OPACITY_MULTIPLIER,
                targetModifierRangeStart = 0.40f,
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
                targetModifierRangeStart = 0.82f,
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
            behaviors = listOf(pressureSize, tiltWidth, tiltOpacity, pressureOpacity, microGrain),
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
            inputModel = expressiveInputModel(),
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
            inputModel = precisionInputModel(),
        )
    }

    /**
     * Rotates elongated nibs (`scaleX > 1`) along the stroke's travel direction so dashes never
     * turn into horizontal rungs when drawing vertically or at steep angles.
     */
    private fun travelDirectionRotationBehavior(): BrushBehavior = BrushBehavior(
        terminalNode = TargetNode(
            target = TargetNode.Target.ROTATION_OFFSET_IN_RADIANS,
            targetModifierRangeStart = -Math.PI.toFloat(),
            targetModifierRangeEnd = Math.PI.toFloat(),
            input = SourceNode(
                source = SourceNode.Source.DIRECTION_ABOUT_ZERO_IN_RADIANS,
                sourceValueRangeStart = -Math.PI.toFloat(),
                sourceValueRangeEnd = Math.PI.toFloat(),
                sourceOutOfRangeBehavior = OutOfRange.CLAMP,
            ),
        ),
    )

    /**
     * ISO 128-20 Dashed line (dash 12d, gap 3d) using discrete elongated capsules
     * aligned strictly along stroke travel direction.
     */
    fun createDashedIsoFamily(): BrushFamily {
        val tip = BrushTip(
            scaleX = 6.0f,
            scaleY = 1.0f,
            cornerRounding = 0.2f,
            particleGapDistanceScale = 9.0f,
            behaviors = listOf(travelDirectionRotationBehavior()),
        )
        return BrushFamily(
            coats = listOf(BrushCoat(tip = tip, paint = BrushPaint(selfOverlap = SelfOverlap.DISCARD))),
            inputModel = precisionInputModel(),
        )
    }

    /**
     * ISO 128-20 Dash-Dot line (long dash coat + alternating dot coat),
     * aligned strictly along stroke travel direction.
     */
    fun createDashDotIsoFamily(): BrushFamily {
        val dashCoat = BrushCoat(
            tip = BrushTip(
                scaleX = 10.0f,
                scaleY = 1.0f,
                cornerRounding = 0.2f,
                particleGapDistanceScale = 16.0f,
                behaviors = listOf(travelDirectionRotationBehavior()),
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
        return BrushFamily(
            coats = listOf(dashCoat, dotCoat),
            inputModel = precisionInputModel(),
        )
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
            "fountain_low_v1.brush" to createFountainExpressiveFamily(minSizeMultiplier = 0.55f, maxSizeMultiplier = 1.75f),
            "fountain_natural_v1.brush" to createFountainExpressiveFamily(minSizeMultiplier = 0.30f, maxSizeMultiplier = 2.80f),
            "fountain_high_v1.brush" to createFountainExpressiveFamily(minSizeMultiplier = 0.22f, maxSizeMultiplier = 3.20f),
            "ballpoint_natural_v1.brush" to createBallpointNaturalFamily(),
            "fineliner_din_v1.brush" to createFinelinerDinFamily(),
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
