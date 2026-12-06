package com.archnote.feature.canvas

import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.archnote.core.designsystem.ArchNoteGlassSurface
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteSpacing
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.math.ForceDecompositionResult
import com.archnote.core.math.ForceSolveOutcome
import com.archnote.core.math.ForceUnit
import com.archnote.core.math.MechanicsSolver
import com.archnote.core.math.RightTriangleOutcome
import com.archnote.core.math.RightTriangleResult
import com.archnote.core.model.MathAngleMode
import com.archnote.core.model.TriangleLabelOutputMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private enum class HelperTab(val label: String) {
    FORCES("Forces (Fx/Fy)"),
    TRIANGLE("Triangle (a,b,c)"),
}

private enum class ForceInputMode(val label: String) {
    FROM_FORCE_ANGLE("F, α → Fx, Fy"),
    FROM_COMPONENTS("Fx, Fy → F, α"),
}

@Composable
fun TriangleHelperPopover(
    angleMode: MathAngleMode,
    outputMode: TriangleLabelOutputMode,
    onSelectOutputMode: (TriangleLabelOutputMode) -> Unit,
    onToggleAngleMode: () -> Unit,
    onInsertForce: (ForceDecompositionResult, TriangleLabelOutputMode) -> Unit,
    onInsertTriangle: (RightTriangleResult, TriangleLabelOutputMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    var activeTab by rememberSaveable { mutableStateOf(HelperTab.FORCES) }

    // Forces state
    var forceInputMode by rememberSaveable { mutableStateOf(ForceInputMode.FROM_FORCE_ANGLE) }
    var forceUnit by rememberSaveable { mutableStateOf(ForceUnit.N) }
    var forceFText by rememberSaveable { mutableStateOf("100") }
    var forceAlphaText by rememberSaveable { mutableStateOf("30") }
    var forceFxText by rememberSaveable { mutableStateOf("30") }
    var forceFyText by rememberSaveable { mutableStateOf("40") }

    // Right Triangle state
    var triAText by rememberSaveable { mutableStateOf("3") }
    var triBText by rememberSaveable { mutableStateOf("4") }
    var triCText by rememberSaveable { mutableStateOf("") }
    var triAlphaText by rememberSaveable { mutableStateOf("") }
    var triBetaText by rememberSaveable { mutableStateOf("") }

    val forceOutcome = remember(
        forceInputMode,
        forceFText,
        forceAlphaText,
        forceFxText,
        forceFyText,
        forceUnit,
        angleMode,
    ) {
        when (forceInputMode) {
            ForceInputMode.FROM_FORCE_ANGLE -> {
                val f = parseDecimalInput(forceFText)
                val a = parseDecimalInput(forceAlphaText)
                if (f == null || a == null) {
                    ForceSolveOutcome.Invalid("Enter F and α")
                } else {
                    MechanicsSolver.solveForceFromMagnitudeAndAngle(f, a, angleMode, forceUnit)
                }
            }
            ForceInputMode.FROM_COMPONENTS -> {
                val fx = parseDecimalInput(forceFxText)
                val fy = parseDecimalInput(forceFyText)
                if (fx == null || fy == null) {
                    ForceSolveOutcome.Invalid("Enter Fx and Fy")
                } else {
                    MechanicsSolver.solveForceFromComponents(fx, fy, angleMode, forceUnit)
                }
            }
        }
    }

    val triangleOutcome = remember(
        triAText,
        triBText,
        triCText,
        triAlphaText,
        triBetaText,
        angleMode,
    ) {
        MechanicsSolver.solveRightTriangle(
            a = parseOptionalDecimalInput(triAText),
            b = parseOptionalDecimalInput(triBText),
            c = parseOptionalDecimalInput(triCText),
            alphaInput = parseOptionalDecimalInput(triAlphaText),
            betaInput = parseOptionalDecimalInput(triBetaText),
            angleMode = angleMode,
        )
    }

    ArchNoteGlassSurface(
        modifier = modifier.widthIn(min = 324.dp, max = 368.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Header + DEG/RAD badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Mechanics & Geometry",
                    style = ArchNoteTypography.labelLarge,
                    color = colors.onSurface,
                )
                HelperChip(
                    label = angleMode.label,
                    selected = true,
                    onClick = onToggleAngleMode,
                )
            }

            // Two main tabs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HelperTab.entries.forEach { tab ->
                    HelperChip(
                        label = tab.label,
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            when (activeTab) {
                HelperTab.FORCES -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ForceInputMode.entries.forEach { mode ->
                            HelperChip(
                                label = mode.label,
                                selected = forceInputMode == mode,
                                onClick = { forceInputMode = mode },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Unit",
                            style = ArchNoteTypography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                        ForceUnit.entries.forEach { unit ->
                            HelperChip(
                                label = unit.label,
                                selected = forceUnit == unit,
                                onClick = { forceUnit = unit },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    if (forceInputMode == ForceInputMode.FROM_FORCE_ANGLE) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HelperNumberField(
                                value = forceFText,
                                onValueChange = { forceFText = it },
                                label = if (forceUnit == ForceUnit.NONE) "F" else "F (${forceUnit.label})",
                                modifier = Modifier.weight(1f),
                            )
                            HelperNumberField(
                                value = forceAlphaText,
                                onValueChange = { forceAlphaText = it },
                                label = "α (${angleMode.label})",
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HelperNumberField(
                                value = forceFxText,
                                onValueChange = { forceFxText = it },
                                label = if (forceUnit == ForceUnit.NONE) "Fx" else "Fx (${forceUnit.label})",
                                modifier = Modifier.weight(1f),
                            )
                            HelperNumberField(
                                value = forceFyText,
                                onValueChange = { forceFyText = it },
                                label = if (forceUnit == ForceUnit.NONE) "Fy" else "Fy (${forceUnit.label})",
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    ForceVectorPreviewCanvas(
                        solved = (forceOutcome as? ForceSolveOutcome.Solved)?.result,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp)
                            .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
                            .background(colors.desk.copy(alpha = 0.6f))
                            .border(1.dp, colors.outlineHairline, RoundedCornerShape(ArchNoteRadius.radiusSm)),
                    )

                    when (forceOutcome) {
                        is ForceSolveOutcome.Solved -> {
                            val r = forceOutcome.result
                            ReadoutBox(
                                lines = listOf(
                                    "Fx = ${fmt(r.fx)}${r.unit.suffix}   ·   Fy = ${fmt(r.fy)}${r.unit.suffix}",
                                    "F = ${fmt(r.magnitudeF)}${r.unit.suffix}   ·   α = ${fmt(r.displayAngle())}${r.angleSymbol()}",
                                ),
                            )
                        }
                        is ForceSolveOutcome.Invalid -> {
                            Text(
                                text = forceOutcome.message,
                                style = ArchNoteTypography.labelMedium,
                                color = colors.destructive,
                            )
                        }
                    }
                }

                HelperTab.TRIANGLE -> {
                    val solvedTri = (triangleOutcome as? RightTriangleOutcome.Solved)?.result
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Enter any 2 values (right angle at C)",
                            style = ArchNoteTypography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                        HelperChip(
                            label = "Clear",
                            selected = false,
                            onClick = {
                                triAText = ""
                                triBText = ""
                                triCText = ""
                                triAlphaText = ""
                                triBetaText = ""
                            },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HelperNumberField(
                            value = triAText,
                            onValueChange = { triAText = it },
                            label = "a",
                            placeholder = solvedTri?.let { fmt(it.a) },
                            modifier = Modifier.weight(1f),
                        )
                        HelperNumberField(
                            value = triBText,
                            onValueChange = { triBText = it },
                            label = "b",
                            placeholder = solvedTri?.let { fmt(it.b) },
                            modifier = Modifier.weight(1f),
                        )
                        HelperNumberField(
                            value = triCText,
                            onValueChange = { triCText = it },
                            label = "c (hyp)",
                            placeholder = solvedTri?.let { fmt(it.c) },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HelperNumberField(
                            value = triAlphaText,
                            onValueChange = { triAlphaText = it },
                            label = "α (${angleMode.label})",
                            placeholder = solvedTri?.let { fmt(it.alphaDisplay()) },
                            modifier = Modifier.weight(1f),
                        )
                        HelperNumberField(
                            value = triBetaText,
                            onValueChange = { triBetaText = it },
                            label = "β (${angleMode.label})",
                            placeholder = solvedTri?.let { fmt(it.betaDisplay()) },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    RightTrianglePreviewCanvas(
                        solved = solvedTri,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp)
                            .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
                            .background(colors.desk.copy(alpha = 0.6f))
                            .border(1.dp, colors.outlineHairline, RoundedCornerShape(ArchNoteRadius.radiusSm)),
                    )

                    when (triangleOutcome) {
                        is RightTriangleOutcome.Solved -> {
                            val t = triangleOutcome.result
                            ReadoutBox(
                                lines = listOf(
                                    "a = ${fmt(t.a)}   ·   b = ${fmt(t.b)}   ·   c = ${fmt(t.c)}",
                                    "α = ${fmt(t.alphaDisplay())}${t.angleSymbol()}   ·   β = ${fmt(t.betaDisplay())}${t.angleSymbol()}   ·   A = ${fmt(t.area)}",
                                ),
                            )
                        }
                        RightTriangleOutcome.Incomplete -> {
                            Text(
                                text = "Enter 2 known values (at least 1 side) to solve.",
                                style = ArchNoteTypography.labelMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        is RightTriangleOutcome.Invalid -> {
                            Text(
                                text = triangleOutcome.message,
                                style = ArchNoteTypography.labelMedium,
                                color = colors.destructive,
                            )
                        }
                    }
                }
            }

            // 3-way Label Output Mode selector + Primary "Insert onto Page" action
            val canInsert = when (activeTab) {
                HelperTab.FORCES -> forceOutcome is ForceSolveOutcome.Solved
                HelperTab.TRIANGLE -> triangleOutcome is RightTriangleOutcome.Solved
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Values & Labels",
                    style = ArchNoteTypography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TriangleLabelOutputMode.entries.forEach { mode ->
                        HelperChip(
                            label = mode.label,
                            selected = outputMode == mode,
                            onClick = { onSelectOutputMode(mode) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            val insertShape = RoundedCornerShape(ArchNoteRadius.radiusSm)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(insertShape)
                    .background(if (canInsert) colors.primary else colors.desk)
                    .clickable(enabled = canInsert) {
                        when (activeTab) {
                            HelperTab.FORCES -> {
                                val r = (forceOutcome as? ForceSolveOutcome.Solved)?.result ?: return@clickable
                                onInsertForce(r, outputMode)
                            }
                            HelperTab.TRIANGLE -> {
                                val r = (triangleOutcome as? RightTriangleOutcome.Solved)?.result ?: return@clickable
                                onInsertTriangle(r, outputMode)
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Insert onto Page",
                    style = ArchNoteTypography.labelLarge,
                    color = if (canInsert) colors.onPrimary else colors.onSurfaceDisabled,
                )
            }
        }
    }
}

@Composable
private fun ForceVectorPreviewCanvas(
    solved: ForceDecompositionResult?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val primaryArgb = colors.primary.toArgb()
    val textArgb = colors.onSurface.toArgb()
    val subTextArgb = colors.onSurfaceVariant.toArgb()
    val primaryPaint = remember(primaryArgb) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = primaryArgb
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }
    val subPaint = remember(subTextArgb) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = subTextArgb
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
    }
    val originPaint = remember(textArgb) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = textArgb
            textSize = 24f
        }
    }

    Canvas(modifier = modifier) {
        val padX = 28.dp.toPx()
        val padY = 20.dp.toPx()
        val angleRad = solved?.angleRad ?: (PI / 6.0)
        val ux = cos(angleRad).toFloat()
        val uy = -sin(angleRad).toFloat() // screen Y points down

        val rawPoints = listOf(
            Offset(0f, 0f),
            Offset(ux, 0f),
            Offset(ux, uy),
        )
        val minX = rawPoints.minOf { it.x }
        val maxX = rawPoints.maxOf { it.x }
        val minY = rawPoints.minOf { it.y }
        val maxY = rawPoints.maxOf { it.y }
        val spanX = (maxX - minX).coerceAtLeast(0.35f)
        val spanY = (maxY - minY).coerceAtLeast(0.35f)
        val availW = (size.width - padX * 2f).coerceAtLeast(24f)
        val availH = (size.height - padY * 2f).coerceAtLeast(24f)
        val scale = min(availW / spanX, availH / spanY)

        val offsetX = (size.width - spanX * scale) * 0.5f - minX * scale
        val offsetY = (size.height - spanY * scale) * 0.5f - minY * scale
        fun toScreen(x: Float, y: Float) = Offset(offsetX + x * scale, offsetY + y * scale)

        val origin = toScreen(0f, 0f)
        val fxEnd = toScreen(ux, 0f)
        val fTip = toScreen(ux, uy)

        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f), 0f)
        // Fx horizontal component
        if (abs(fxEnd.x - origin.x) > 4f) {
            drawLine(
                color = colors.onSurfaceVariant,
                start = origin,
                end = fxEnd,
                strokeWidth = 2.dp.toPx(),
                pathEffect = dashEffect,
            )
            drawContext.canvas.nativeCanvas.drawText(
                "Fx",
                (origin.x + fxEnd.x) * 0.5f - 10f,
                origin.y + if (uy <= 0f) 22f else -10f,
                subPaint,
            )
        }
        // Fy vertical component
        if (abs(fTip.y - fxEnd.y) > 4f) {
            drawLine(
                color = colors.onSurfaceVariant,
                start = fxEnd,
                end = fTip,
                strokeWidth = 2.dp.toPx(),
                pathEffect = dashEffect,
            )
            drawContext.canvas.nativeCanvas.drawText(
                "Fy",
                fxEnd.x + if (ux >= 0f) 8f else -34f,
                (fxEnd.y + fTip.y) * 0.5f + 8f,
                subPaint,
            )
        }

        // Resultant F arrow
        drawArrowSegment(
            color = colors.primary,
            start = origin,
            end = fTip,
            strokeWidth = 2.8.dp.toPx(),
            headLength = 10.dp.toPx(),
        )
        drawCircle(color = colors.onSurface, radius = 3.dp.toPx(), center = origin)

        // Small α arc when angle is non-trivial
        if (abs(ux) > 0.08f && abs(uy) > 0.08f) {
            val arcR = min(22.dp.toPx(), hypot((fTip.x - origin.x).toDouble(), (fTip.y - origin.y).toDouble()).toFloat() * 0.4f)
            val sweepDeg = -Math.toDegrees(atan2(-uy.toDouble(), ux.toDouble())).toFloat()
            drawArc(
                color = colors.snapGuide,
                startAngle = 0f,
                sweepAngle = sweepDeg,
                useCenter = false,
                topLeft = Offset(origin.x - arcR, origin.y - arcR),
                size = Size(arcR * 2f, arcR * 2f),
                style = Stroke(width = 1.6.dp.toPx()),
            )
            drawContext.canvas.nativeCanvas.drawText(
                "α",
                origin.x + arcR * 0.85f * (if (ux >= 0f) 1f else -1.4f),
                origin.y + if (uy <= 0f) -8f else 22f,
                originPaint,
            )
        }

        val midF = Offset((origin.x + fTip.x) * 0.5f, (origin.y + fTip.y) * 0.5f)
        drawContext.canvas.nativeCanvas.drawText(
            "F",
            midF.x + if (ux >= 0f) -24f else 10f,
            midF.y + if (uy <= 0f) -8f else 22f,
            primaryPaint,
        )
    }
}

@Composable
private fun RightTrianglePreviewCanvas(
    solved: RightTriangleResult?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val primaryArgb = colors.primary.toArgb()
    val textArgb = colors.onSurface.toArgb()
    val subTextArgb = colors.onSurfaceVariant.toArgb()
    val sidePaint = remember(textArgb) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = textArgb
            textSize = 25f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }
    val hypPaint = remember(primaryArgb) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = primaryArgb
            textSize = 25f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }
    val anglePaint = remember(subTextArgb) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = subTextArgb
            textSize = 22f
        }
    }

    Canvas(modifier = modifier) {
        val ratio = if (solved != null && solved.b > 1e-6) {
            (solved.a / solved.b).toFloat().coerceIn(0.38f, 2.5f)
        } else {
            0.75f
        }

        val padX = 34.dp.toPx()
        val padY = 20.dp.toPx()
        val availW = (size.width - padX * 2f).coerceAtLeast(32f)
        val availH = (size.height - padY * 2f).coerceAtLeast(24f)

        var triW = availW * 0.72f
        var triH = triW * ratio
        if (triH > availH) {
            triH = availH
            triW = triH / ratio
        }

        val left = (size.width - triW) * 0.5f
        val bottom = (size.height + triH) * 0.5f
        val top = bottom - triH
        val right = left + triW

        val pA = Offset(left, bottom)   // angle α
        val pC = Offset(right, bottom)  // 90° right angle
        val pB = Offset(right, top)     // angle β

        val path = Path().apply {
            moveTo(pA.x, pA.y)
            lineTo(pC.x, pC.y)
            lineTo(pB.x, pB.y)
            close()
        }
        drawPath(
            path = path,
            color = colors.primary,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        // Right angle square at C
        val sq = min(14.dp.toPx(), min(triW, triH) * 0.25f)
        drawLine(colors.onSurfaceVariant, Offset(pC.x - sq, pC.y), Offset(pC.x - sq, pC.y - sq), 1.5.dp.toPx())
        drawLine(colors.onSurfaceVariant, Offset(pC.x - sq, pC.y - sq), Offset(pC.x, pC.y - sq), 1.5.dp.toPx())

        val canvas = drawContext.canvas.nativeCanvas
        // Side labels: b (bottom), a (right vertical), c (hypotenuse)
        canvas.drawText("b", (pA.x + pC.x) * 0.5f - 6f, pC.y + 22f, sidePaint)
        canvas.drawText("a", pC.x + 10f, (pC.y + pB.y) * 0.5f + 6f, sidePaint)
        canvas.drawText("c", (pA.x + pB.x) * 0.5f - 22f, (pA.y + pB.y) * 0.5f - 6f, hypPaint)
        // Angle labels: α near pA, β near pB
        canvas.drawText("α", pA.x + 18f, pA.y - 8f, anglePaint)
        canvas.drawText("β", pB.x - 22f, pB.y + 28f, anglePaint)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawArrowSegment(
    color: Color,
    start: Offset,
    end: Offset,
    strokeWidth: Float,
    headLength: Float,
) {
    drawLine(
        color = color,
        start = start,
        end = end,
        strokeWidth = strokeWidth,
        cap = StrokeCap.Round,
    )
    val dx = start.x - end.x
    val dy = start.y - end.y
    val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
    if (len < 6f) return
    val ux = dx / len
    val uy = dy / len
    val wingRad = Math.toRadians(28.0)
    val c = cos(wingRad).toFloat()
    val s = sin(wingRad).toFloat()
    val p1 = Offset(end.x + (ux * c - uy * s) * headLength, end.y + (ux * s + uy * c) * headLength)
    val p2 = Offset(end.x + (ux * c + uy * s) * headLength, end.y + (-ux * s + uy * c) * headLength)
    drawLine(color = color, start = end, end = p1, strokeWidth = strokeWidth, cap = StrokeCap.Round)
    drawLine(color = color, start = end, end = p2, strokeWidth = strokeWidth, cap = StrokeCap.Round)
}

@Composable
private fun HelperNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        label = { Text(label, style = ArchNoteTypography.labelSmall, maxLines = 1) },
        placeholder = placeholder?.let { ph ->
            { Text(ph, style = ArchNoteTypography.bodyMedium, maxLines = 1) }
        },
        textStyle = ArchNoteTypography.bodyMedium.copy(fontFeatureSettings = "tnum"),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

@Composable
private fun HelperChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val shape = RoundedCornerShape(ArchNoteRadius.radiusXs)
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(shape)
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) colors.primary else colors.outlineHairline,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = ArchNoteTypography.labelSmall,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun ReadoutBox(lines: List<String>) {
    val colors = LocalArchNoteColors.current
    val shape = RoundedCornerShape(ArchNoteRadius.radiusSm)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.primaryContainer.copy(alpha = 0.45f))
            .border(1.dp, colors.outlineHairline, shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        lines.forEach { line ->
            Text(
                text = line,
                style = ArchNoteTypography.labelMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = colors.onSurface,
            )
        }
    }
}

private fun parseDecimalInput(raw: String): Double? {
    val normalized = raw.trim().replace(',', '.')
    if (normalized.isEmpty()) return null
    return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
}

private fun parseOptionalDecimalInput(raw: String): Double? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    return parseDecimalInput(trimmed) ?: Double.NaN
}

private fun fmt(v: Double): String = MechanicsSolver.formatDiagramValue(v)
