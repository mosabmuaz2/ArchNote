package com.archnote.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import com.archnote.core.model.BrushKind
import com.archnote.core.model.DockAnchor

/**
 * Realistic, custom-drawn vertical pen/tool illustrations for the Honor Notes style floating
 * pen case dock. Drawn in Compose Canvas with subtle metallic shading, distinct nib silhouettes,
 * and live ink-color tinting so each tool is unmistakable in 0.1 seconds.
 *
 * Automatically rotates to point inward toward the paper:
 * - [DockAnchor.BOTTOM]: points UP (0°)
 * - [DockAnchor.LEFT]: points RIGHT (+90°)
 * - [DockAnchor.RIGHT]: points LEFT (-90°)
 */
@Composable
fun IllustratedPenTool(
    brushKind: BrushKind,
    inkColor: Color,
    anchor: DockAnchor,
    isDarkChrome: Boolean,
    modifier: Modifier = Modifier,
) {
    val rotationDeg = when (anchor) {
        DockAnchor.BOTTOM -> 0f
        DockAnchor.LEFT -> 90f
        DockAnchor.RIGHT -> -90f
    }

    val nibPath = remember { Path() }
    val bodyPath = remember { Path() }
    val tipPath = remember { Path() }

    val barrelDark = if (isDarkChrome) Color(0xFF34373E) else Color(0xFF2D3038)
    val barrelMid = if (isDarkChrome) Color(0xFF4B4F5A) else Color(0xFF454954)
    val barrelHighlight = if (isDarkChrome) Color(0xFF6B707D) else Color(0xFF676C79)
    val metalLight = Color(0xFFF0F2F5)
    val metalMid = Color(0xFFC4C9D2)
    val metalDark = Color(0xFF8C929E)

    Canvas(modifier = modifier.size(width = 34.dp, height = 56.dp)) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f

        withTransform({
            if (rotationDeg != 0f) {
                rotate(degrees = rotationDeg, pivot = Offset(cx, h * 0.5f))
            }
        }) {
            when (brushKind) {
                BrushKind.FOUNTAIN -> {
                    // Metallic split fountain nib (top 30%)
                    nibPath.reset()
                    nibPath.moveTo(cx, h * 0.05f)
                    nibPath.lineTo(cx + w * 0.19f, h * 0.23f)
                    nibPath.lineTo(cx + w * 0.14f, h * 0.35f)
                    nibPath.lineTo(cx - w * 0.14f, h * 0.35f)
                    nibPath.lineTo(cx - w * 0.19f, h * 0.23f)
                    nibPath.close()

                    drawPath(
                        path = nibPath,
                        brush = Brush.horizontalGradient(
                            colors = listOf(metalMid, metalLight, metalDark),
                            startX = cx - w * 0.19f,
                            endX = cx + w * 0.19f,
                        ),
                    )
                    // Nib center slit + breather hole + subtle ink tip dot
                    drawLine(
                        color = Color(0xFF25282F),
                        start = Offset(cx, h * 0.07f),
                        end = Offset(cx, h * 0.25f),
                        strokeWidth = w * 0.035f,
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        color = inkColor,
                        radius = w * 0.045f,
                        center = Offset(cx, h * 0.255f),
                    )

                    // Sculpted grip collar + active ink color ring
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(barrelDark, barrelMid, barrelDark),
                            startX = cx - w * 0.20f,
                            endX = cx + w * 0.20f,
                        ),
                        topLeft = Offset(cx - w * 0.17f, h * 0.34f),
                        size = Size(w * 0.34f, h * 0.12f),
                        cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
                    )
                    // Prominent active ink color band
                    drawRect(
                        color = inkColor,
                        topLeft = Offset(cx - w * 0.21f, h * 0.45f),
                        size = Size(w * 0.42f, h * 0.095f),
                    )
                    // Metallic ring accent
                    drawRect(
                        color = metalLight.copy(alpha = 0.85f),
                        topLeft = Offset(cx - w * 0.21f, h * 0.545f),
                        size = Size(w * 0.42f, h * 0.025f),
                    )

                    // Sculpted fountain pen barrel
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(barrelDark, barrelHighlight, barrelMid, barrelDark),
                            startX = cx - w * 0.21f,
                            endX = cx + w * 0.21f,
                        ),
                        topLeft = Offset(cx - w * 0.21f, h * 0.57f),
                        size = Size(w * 0.42f, h * 0.43f),
                        cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
                    )
                }

                BrushKind.BALLPOINT -> {
                    // Fine ink tip ball
                    drawCircle(
                        color = inkColor,
                        radius = w * 0.045f,
                        center = Offset(cx, h * 0.075f),
                    )
                    // Tapered conical metal nose
                    tipPath.reset()
                    tipPath.moveTo(cx, h * 0.08f)
                    tipPath.lineTo(cx + w * 0.18f, h * 0.34f)
                    tipPath.lineTo(cx - w * 0.18f, h * 0.34f)
                    tipPath.close()
                    drawPath(
                        path = tipPath,
                        brush = Brush.horizontalGradient(
                            colors = listOf(metalDark, metalLight, metalMid),
                            startX = cx - w * 0.18f,
                            endX = cx + w * 0.18f,
                        ),
                    )

                    // Colored grip band
                    drawRect(
                        color = inkColor,
                        topLeft = Offset(cx - w * 0.19f, h * 0.34f),
                        size = Size(w * 0.38f, h * 0.14f),
                    )
                    // Satin pen barrel with subtle colored trim
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(barrelDark, barrelHighlight, barrelMid, barrelDark),
                            startX = cx - w * 0.19f,
                            endX = cx + w * 0.19f,
                        ),
                        topLeft = Offset(cx - w * 0.19f, h * 0.48f),
                        size = Size(w * 0.38f, h * 0.52f),
                        cornerRadius = CornerRadius(w * 0.05f, w * 0.05f),
                    )
                    // Side ink accent stripe
                    drawRoundRect(
                        color = inkColor.copy(alpha = 0.85f),
                        topLeft = Offset(cx - w * 0.03f, h * 0.56f),
                        size = Size(w * 0.06f, h * 0.34f),
                        cornerRadius = CornerRadius(w * 0.03f, w * 0.03f),
                    )
                }

                BrushKind.FINELINER -> {
                    // Technical needle tube tip (Rotring / Staedtler DIN style)
                    drawLine(
                        color = metalLight,
                        start = Offset(cx, h * 0.06f),
                        end = Offset(cx, h * 0.19f),
                        strokeWidth = w * 0.075f,
                        cap = StrokeCap.Round,
                    )
                    // Tiny ink dot at needle tip
                    drawCircle(
                        color = inkColor,
                        radius = w * 0.035f,
                        center = Offset(cx, h * 0.06f),
                    )
                    // Stepped metallic collar tier 1 & tier 2
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(metalDark, metalLight, metalMid),
                            startX = cx - w * 0.09f,
                            endX = cx + w * 0.09f,
                        ),
                        topLeft = Offset(cx - w * 0.085f, h * 0.18f),
                        size = Size(w * 0.17f, h * 0.08f),
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(metalDark, metalLight, metalMid),
                            startX = cx - w * 0.15f,
                            endX = cx + w * 0.15f,
                        ),
                        topLeft = Offset(cx - w * 0.145f, h * 0.26f),
                        size = Size(w * 0.29f, h * 0.09f),
                    )

                    // Technical shoulder
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(barrelDark, barrelMid, barrelDark),
                            startX = cx - w * 0.18f,
                            endX = cx + w * 0.18f,
                        ),
                        topLeft = Offset(cx - w * 0.18f, h * 0.35f),
                        size = Size(w * 0.36f, h * 0.09f),
                    )
                    // ISO DIN color coding ring (prominent & crisp!)
                    drawRect(
                        color = inkColor,
                        topLeft = Offset(cx - w * 0.19f, h * 0.44f),
                        size = Size(w * 0.38f, h * 0.10f),
                    )
                    // Matte technical barrel
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color(0xFF23252B), Color(0xFF424650), Color(0xFF23252B)),
                            startX = cx - w * 0.19f,
                            endX = cx + w * 0.19f,
                        ),
                        topLeft = Offset(cx - w * 0.19f, h * 0.54f),
                        size = Size(w * 0.38f, h * 0.46f),
                        cornerRadius = CornerRadius(w * 0.04f, w * 0.04f),
                    )
                }

                BrushKind.GRAPHITE -> {
                    // Sharpened natural cedar wood cone
                    tipPath.reset()
                    tipPath.moveTo(cx, h * 0.06f)
                    tipPath.lineTo(cx + w * 0.19f, h * 0.34f)
                    tipPath.lineTo(cx - w * 0.19f, h * 0.34f)
                    tipPath.close()
                    drawPath(
                        path = tipPath,
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color(0xFFC29568), Color(0xFFEBD0AC), Color(0xFFB5865A)),
                            startX = cx - w * 0.19f,
                            endX = cx + w * 0.19f,
                        ),
                    )
                    // Sharpened dark graphite lead point
                    nibPath.reset()
                    nibPath.moveTo(cx, h * 0.06f)
                    nibPath.lineTo(cx + w * 0.07f, h * 0.17f)
                    nibPath.lineTo(cx - w * 0.07f, h * 0.17f)
                    nibPath.close()
                    drawPath(path = nibPath, color = inkColor)

                    // 3-facet hexagonal graphite pencil barrel (distinct classic look!)
                    val bw = w * 0.38f
                    val left = cx - bw * 0.5f
                    val top = h * 0.34f
                    val bh = h * 0.66f
                    val facetW = bw / 3f
                    // Left shadow facet
                    drawRect(color = Color(0xFF4C5059), topLeft = Offset(left, top), size = Size(facetW, bh))
                    // Center lit facet
                    drawRect(color = Color(0xFF727784), topLeft = Offset(left + facetW, top), size = Size(facetW, bh))
                    // Right mid facet
                    drawRect(color = Color(0xFF5D626E), topLeft = Offset(left + facetW * 2f, top), size = Size(facetW, bh))
                    // Subtle ink/hardness color band
                    drawRect(
                        color = inkColor,
                        topLeft = Offset(left, h * 0.45f),
                        size = Size(bw, h * 0.075f),
                    )
                }

                BrushKind.HIGHLIGHTER -> {
                    val vivid = inkColor.copy(alpha = 0.95f)
                    val bright = Color(
                        red = (vivid.red * 0.85f + 0.15f).coerceIn(0f, 1f),
                        green = (vivid.green * 0.85f + 0.15f).coerceIn(0f, 1f),
                        blue = (vivid.blue * 0.85f + 0.15f).coerceIn(0f, 1f),
                        alpha = 1f,
                    )
                    // Broad angled chisel felt tip
                    tipPath.reset()
                    tipPath.moveTo(cx - w * 0.15f, h * 0.14f)
                    tipPath.lineTo(cx + w * 0.15f, h * 0.06f)
                    tipPath.lineTo(cx + w * 0.16f, h * 0.27f)
                    tipPath.lineTo(cx - w * 0.16f, h * 0.27f)
                    tipPath.close()
                    drawPath(
                        path = tipPath,
                        brush = Brush.horizontalGradient(
                            colors = listOf(vivid, bright, vivid),
                            startX = cx - w * 0.16f,
                            endX = cx + w * 0.16f,
                        ),
                    )

                    // Tapered translucent collar
                    bodyPath.reset()
                    bodyPath.moveTo(cx - w * 0.18f, h * 0.27f)
                    bodyPath.lineTo(cx + w * 0.18f, h * 0.27f)
                    bodyPath.lineTo(cx + w * 0.26f, h * 0.42f)
                    bodyPath.lineTo(cx - w * 0.26f, h * 0.42f)
                    bodyPath.close()
                    drawPath(
                        path = bodyPath,
                        brush = Brush.horizontalGradient(
                            colors = listOf(metalDark, metalLight, metalMid),
                            startX = cx - w * 0.26f,
                            endX = cx + w * 0.26f,
                        ),
                    )

                    // Broad highlighter barrel with bold color band
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(barrelDark, barrelHighlight, barrelMid, barrelDark),
                            startX = cx - w * 0.26f,
                            endX = cx + w * 0.26f,
                        ),
                        topLeft = Offset(cx - w * 0.26f, h * 0.42f),
                        size = Size(w * 0.52f, h * 0.58f),
                        cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    )
                    drawRect(
                        color = vivid,
                        topLeft = Offset(cx - w * 0.26f, h * 0.46f),
                        size = Size(w * 0.52f, h * 0.14f),
                    )
                }
            }
        }
    }
}

/**
 * Realistic angled two-tone block eraser illustration (rubber tip + drafting blue sleeve).
 */
@Composable
fun IllustratedEraserTool(
    anchor: DockAnchor,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val rotationDeg = when (anchor) {
        DockAnchor.BOTTOM -> 0f
        DockAnchor.LEFT -> 90f
        DockAnchor.RIGHT -> -90f
    }
    val tipPath = remember { Path() }

    Canvas(modifier = modifier.size(width = 34.dp, height = 56.dp)) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f

        withTransform({
            if (rotationDeg != 0f) {
                rotate(degrees = rotationDeg, pivot = Offset(cx, h * 0.5f))
            }
        }) {
            val left = cx - w * 0.25f
            val bw = w * 0.50f

            // Angled warm-white rubber eraser tip
            tipPath.reset()
            tipPath.moveTo(left + bw * 0.05f, h * 0.16f)
            tipPath.lineTo(left + bw * 0.95f, h * 0.11f)
            tipPath.lineTo(left + bw, h * 0.42f)
            tipPath.lineTo(left, h * 0.42f)
            tipPath.close()
            drawPath(
                path = tipPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFFDDDAD3), Color(0xFFF7F5F0), Color(0xFFD2CEC5)),
                    startX = left,
                    endX = left + bw,
                ),
            )
            // Pink/peach subtle top edge sheen
            drawLine(
                color = Color(0xFFE5B3B3).copy(alpha = 0.65f),
                start = Offset(left + bw * 0.08f, h * 0.17f),
                end = Offset(left + bw * 0.92f, h * 0.12f),
                strokeWidth = w * 0.06f,
                cap = StrokeCap.Round,
            )

            // Protective cardboard drafting sleeve
            val sleeveLight = if (selected) Color(0xFF4F7AB5) else Color(0xFF425C80)
            val sleeveDark = if (selected) Color(0xFF2B4B78) else Color(0xFF263852)
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(sleeveDark, sleeveLight, sleeveDark),
                    startX = left,
                    endX = left + bw,
                ),
                topLeft = Offset(left - w * 0.02f, h * 0.41f),
                size = Size(bw + w * 0.04f, h * 0.59f),
                cornerRadius = CornerRadius(w * 0.07f, w * 0.07f),
            )
            // Crisp white sleeve stripe
            drawRect(
                color = Color(0xCCFFFFFF),
                topLeft = Offset(left - w * 0.02f, h * 0.48f),
                size = Size(bw + w * 0.04f, h * 0.04f),
            )
        }
    }
}

/**
 * Crisp dashed Lasso loop illustration protruding cleanly alongside the pen case tools.
 */
@Composable
fun IllustratedLassoTool(
    selected: Boolean,
    accentColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier,
) {
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f) }
    val loopPath = remember { Path() }

    Canvas(modifier = modifier.size(width = 34.dp, height = 56.dp)) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.42f
        val strokeColor = if (selected) accentColor else inactiveColor

        if (selected) {
            drawOval(
                color = accentColor.copy(alpha = 0.18f),
                topLeft = Offset(cx - w * 0.34f, cy - h * 0.16f),
                size = Size(w * 0.68f, h * 0.30f),
            )
        }

        loopPath.reset()
        loopPath.moveTo(cx - w * 0.30f, cy + h * 0.04f)
        loopPath.cubicTo(
            cx - w * 0.40f, cy - h * 0.18f,
            cx + w * 0.38f, cy - h * 0.20f,
            cx + w * 0.32f, cy + h * 0.02f,
        )
        loopPath.cubicTo(
            cx + w * 0.26f, cy + h * 0.16f,
            cx - w * 0.18f, cy + h * 0.16f,
            cx - w * 0.30f, cy + h * 0.04f,
        )

        drawPath(
            path = loopPath,
            color = strokeColor,
            style = Stroke(
                width = w * 0.075f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = dashEffect,
            ),
        )
        // Lasso knot & trailing tail
        drawCircle(
            color = strokeColor,
            radius = w * 0.085f,
            center = Offset(cx - w * 0.16f, cy + h * 0.15f),
            style = Stroke(width = w * 0.065f),
        )
        drawLine(
            color = strokeColor,
            start = Offset(cx - w * 0.12f, cy + h * 0.21f),
            end = Offset(cx + w * 0.06f, cy + h * 0.34f),
            strokeWidth = w * 0.065f,
            cap = StrokeCap.Round,
        )
    }
}
