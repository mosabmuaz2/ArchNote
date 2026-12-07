package com.archnote.feature.canvas

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.archnote.core.designsystem.ArchNoteGlassSurface
import android.view.HapticFeedbackConstants
import androidx.compose.ui.platform.LocalView
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.ui.motion.ArchMotion
import com.archnote.core.designsystem.ui.motion.LocalArchMotionConfig
import com.archnote.core.designsystem.ui.motion.tactilePress
import com.archnote.core.math.ClassWizHistoryItem
import com.archnote.core.math.ClassWizKey
import com.archnote.core.math.ClassWizMode
import com.archnote.core.math.ClassWizState
import com.archnote.core.math.EngineeringUnit
import com.archnote.core.math.EngineeringUnitConverter
import com.archnote.core.math.EqnSolution
import com.archnote.core.math.EqnSubMode
import com.archnote.core.math.SlotPath
import com.archnote.core.math.TableFocus
import com.archnote.core.math.UnitCategory

/**
 * Non-blocking, translucent floating side-docked Casio fx-991DEX ClassWiz Engineering Calculator.
 *
 * - Strictly ZERO Android soft keyboard (IME): explicitly hides IME on open and uses only
 *   custom focusable math/number slots driven 100% by [ClassWizKeypad].
 * - Responsive to both stylus and finger ("Stylus Works Everywhere").
 */
@Composable
fun ClassWizCalculatorPanel(
    state: ClassWizState,
    canInsert2D: Boolean,
    canInsertResult: Boolean,
    onSelectMode: (ClassWizMode) -> Unit,
    onKey: (ClassWizKey) -> Unit,
    onFocusCalcSlot: (SlotPath, Int?) -> Unit,
    onLoadHistory: (ClassWizHistoryItem) -> Unit,
    onSelectEqnSubMode: (EqnSubMode) -> Unit,
    onFocusEqnCell: (Int) -> Unit,
    onFocusTableSlot: (TableFocus) -> Unit,
    onFocusTableFxSlot: (SlotPath, Int?) -> Unit,
    onSelectConvCategory: (UnitCategory) -> Unit = {},
    onSelectConvFromUnit: (EngineeringUnit) -> Unit = {},
    onSelectConvToUnit: (EngineeringUnit) -> Unit = {},
    onSwapConvUnits: () -> Unit = {},
    onSendConvToCalc: () -> Unit = {},
    onInsert2D: () -> Unit,
    onInsertInkResult: () -> Unit,
    onCopyResult: () -> Unit,
    onFlipSide: () -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    onHeaderDrag: (Offset) -> Unit = {},
    hapticFeedbackEnabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val latestOnHeaderDrag by rememberUpdatedState(onHeaderDrag)
    val dispatchKey: (ClassWizKey) -> Unit = remember(onKey, hapticFeedbackEnabled, view) {
        { key ->
            if (hapticFeedbackEnabled) {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            }
            onKey(key)
        }
    }

    // Strict Zero-IME guarantee: immediately hide soft keyboard whenever calculator opens.
    LaunchedEffect(Unit) {
        keyboardController?.hide()
    }

    ArchNoteGlassSurface(
        modifier = modifier.width(376.dp),
        shape = RoundedCornerShape(20.dp),
        surfaceColor = colors.surfacePopover,
        elevation = 18.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Draggable top header bar (works with both stylus and finger; always stays visible & tappable)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            latestOnHeaderDrag(dragAmount)
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.onSurfaceVariant.copy(alpha = 0.35f)),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
                    val density = LocalDensity.current
                    val modes = ClassWizMode.entries
                    val selectedIdx = modes.indexOf(state.mode).coerceAtLeast(0)
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceRecessed)
                            .border(1.dp, colors.outlineHairline, RoundedCornerShape(12.dp))
                            .padding(3.dp),
                    ) {
                        val segmentWidth = maxWidth / modes.size.coerceAtLeast(1)
                        val indicatorOffset by animateDpAsState(
                            targetValue = segmentWidth * selectedIdx,
                            animationSpec = ArchMotion.spatialSnappy(reducedMotion),
                            label = "classWizSegmentOffset",
                        )
                        val pillBrush = remember(colors.primary) {
                            Brush.verticalGradient(
                                colors = listOf(
                                    colors.primary,
                                    colors.primary.copy(alpha = 0.88f),
                                ),
                            )
                        }
                        // Gliding Liquid Glass segmented pill behind the active mode label
                        Box(
                            modifier = Modifier
                                .graphicsLayer {
                                    translationX = with(density) { indicatorOffset.toPx() }
                                }
                                .width(segmentWidth)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(9.dp))
                                .background(pillBrush)
                                .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(9.dp)),
                        )
                        Row(modifier = Modifier.fillMaxWidth()) {
                            modes.forEach { mode ->
                                val selected = state.mode == mode
                                val textColor by animateColorAsState(
                                    targetValue = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                                    animationSpec = ArchMotion.effectsSmooth(reducedMotion),
                                    label = "classWizTabText",
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(9.dp))
                                        .tactilePress(scale = 0.94f, haptic = false)
                                        .clickable { onSelectMode(mode) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = mode.label,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = textColor,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }

                    PanelIconAction(label = "⇄", onClick = onFlipSide)
                    PanelIconAction(label = "—", onClick = onMinimize)
                    PanelIconAction(label = "×", onClick = onClose)
                }
            }

            // Scrollable display + action strip + keypad body (prevents bottom key clipping on short viewports)
            val reducedMotionForBody = LocalArchMotionConfig.current.isReducedMotion
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {

            // Active Mode Display Screen (CALC / EQN / TABLE / CONV) with smooth crossfade
            AnimatedContent(
                targetState = state.mode,
                transitionSpec = {
                    fadeIn(ArchMotion.effectsSmooth(reducedMotionForBody)) togetherWith
                        fadeOut(ArchMotion.effectsSmooth(reducedMotionForBody))
                },
                label = "classWizModeContent",
            ) { activeMode ->
                when (activeMode) {
                    ClassWizMode.CALC -> CalcScreenSection(
                        state = state,
                        onFocusCalcSlot = onFocusCalcSlot,
                        onLoadHistory = onLoadHistory,
                    )
                    ClassWizMode.EQN -> EqnScreenSection(
                        state = state,
                        onSelectSubMode = onSelectEqnSubMode,
                        onFocusCell = onFocusEqnCell,
                    )
                    ClassWizMode.TABLE -> TableScreenSection(
                        state = state,
                        onFocusTableSlot = onFocusTableSlot,
                        onFocusTableFxSlot = onFocusTableFxSlot,
                    )
                    ClassWizMode.CONV -> ConvScreenSection(
                        state = state,
                        onSelectCategory = onSelectConvCategory,
                        onSelectFromUnit = onSelectConvFromUnit,
                        onSelectToUnit = onSelectConvToUnit,
                        onSwapUnits = onSwapConvUnits,
                    )
                }
            }

            // Clean single-row, non-wrapping Action Strip (+ Insert 2D, + Result, S⇔D / → CALC, Copy)
            SmartInsertActionRow(
                showSendToCalc = state.mode == ClassWizMode.CONV,
                canSendToCalc = state.mode == ClassWizMode.CONV && state.convOutputValue != null,
                showStoD = state.mode == ClassWizMode.CALC,
                isExactActive = state.showExact,
                canInsert2D = canInsert2D,
                canInsertResult = canInsertResult,
                onSendToCalc = onSendConvToCalc,
                onToggleStoD = { dispatchKey(ClassWizKey.S_TO_D) },
                onInsert2D = onInsert2D,
                onInsertInkResult = onInsertInkResult,
                onCopyResult = onCopyResult,
            )

            if (state.mode == ClassWizMode.CONV) {
                Spacer(Modifier.height(2.dp))
            }

            // Built-in Zero-IME Casio ClassWiz Custom Keypad (auto-collapses to clean numpad in CONV)
            ClassWizKeypad(
                shiftState = state.shiftState,
                angleMode = state.angleMode,
                showExact = state.showExact,
                showHistory = state.showHistory,
                compactNumpadOnly = state.mode == ClassWizMode.CONV,
                onKey = dispatchKey,
            )
            }
        }
    }
}

@Composable
fun ClassWizMinimizedChip(
    onExpand: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    ArchNoteGlassSurface(
        modifier = modifier.tactilePress(scale = 0.94f),
        shape = RoundedCornerShape(20.dp),
        surfaceColor = colors.surfacePopover.copy(alpha = 0.96f),
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onExpand)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = ArchNoteIcons.Calculator,
                contentDescription = "Open ClassWiz Calculator",
                tint = colors.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "ClassWiz",
                style = ArchNoteTypography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
            )
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(colors.desk.copy(alpha = 0.7f))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Text("✕", fontSize = 11.sp, color = colors.onSurfaceVariant)
            }
        }
    }
}

// -----------------------------------------------------------------------------
// CALC Screen (2D Natural Display + Result Line + Quick History Strip)
// -----------------------------------------------------------------------------

@Composable
private fun CalcScreenSection(
    state: ClassWizState,
    onFocusCalcSlot: (SlotPath, Int?) -> Unit,
    onLoadHistory: (ClassWizHistoryItem) -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val lcdShape = RoundedCornerShape(14.dp)
    val shiftAccent = if (colors.isDarkChrome) Color(0xFFF59E0B) else Color(0xFFD97706)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(lcdShape)
            .background(colors.surfaceRecessed)
            .border(1.dp, colors.outlineHairline, lcdShape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Compact precision instrument status badges (DEG/RAD, SHIFT, EXACT/DEC)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LcdStatusPill(state.angleMode.label, colors.primary)
                if (state.isShifted) {
                    LcdStatusPill("SHIFT", shiftAccent)
                }
                if (state.calcResult?.exactText != null) {
                    LcdStatusPill(
                        if (state.showExact) "EXACT" else "DEC",
                        colors.accentTeal,
                    )
                }
            }
            if (state.lastAns != null) {
                Text(
                    text = "Ans ready",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurfaceVariant.copy(alpha = 0.72f),
                )
            }
        }

        // Spacious scrollable 2D Natural Display
        NaturalMathDisplay(
            document = state.calcDoc,
            isFocused = true,
            onFocusSlot = onFocusCalcSlot,
            modifier = Modifier.heightIn(min = 52.dp, max = 100.dp),
        )

        // Right-aligned crisp bold result line
        val res = state.calcResult
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 30.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            if (res != null) {
                val isErr = res.errorMessage != null
                Text(
                    text = res.displayText(state.showExact),
                    fontSize = if (isErr) 13.sp else 22.sp,
                    fontFamily = if (isErr) FontFamily.SansSerif else FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    color = if (isErr) colors.destructive else colors.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                )
            }
        }

        // Quick History Strip (toggled by HIST)
        if (state.showHistory && state.history.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.outlineHairline),
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 104.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(state.history, key = { it.id }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.surfacePopover.copy(alpha = 0.6f))
                            .clickable { onLoadHistory(item) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = item.expressionPreview,
                            fontSize = 11.5.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "= ${item.resultText}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// EQN Screen (2×2, 3×3 Linear Systems + Quadratic & Cubic — Zero IME)
// -----------------------------------------------------------------------------

@Composable
private fun EqnScreenSection(
    state: ClassWizState,
    onSelectSubMode: (EqnSubMode) -> Unit,
    onFocusCell: (Int) -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val lcdShape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(lcdShape)
            .background(colors.surfaceRecessed)
            .border(1.dp, colors.outlineHairline, lcdShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Sub-mode chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val chips = listOf(
                EqnSubMode.LINEAR_2X2 to "2×2",
                EqnSubMode.LINEAR_3X3 to "3×3",
                EqnSubMode.QUADRATIC to "ax²+bx+c",
                EqnSubMode.CUBIC to "ax³+…",
            )
            chips.forEach { (sub, lbl) ->
                val sel = state.eqnSubMode == sub
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (sel) colors.primaryContainer else colors.surfacePopover.copy(alpha = 0.65f))
                        .border(
                            1.dp,
                            if (sel) colors.primary else colors.outlineHairline,
                            RoundedCornerShape(7.dp),
                        )
                        .clickable { onSelectSubMode(sub) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = lbl,
                        fontSize = 11.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        color = if (sel) colors.onPrimaryContainer else colors.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }

        // Coefficient Grid (zero-IME focusable boxes)
        when (state.eqnSubMode) {
            EqnSubMode.LINEAR_2X2 -> {
                EqnLinearRow(
                    cells = state.eqnCells,
                    startIdx = 0,
                    varSuffixes = listOf("x +", "y ="),
                    focusedCell = state.eqnFocusedCell,
                    onFocusCell = onFocusCell,
                )
                EqnLinearRow(
                    cells = state.eqnCells,
                    startIdx = 3,
                    varSuffixes = listOf("x +", "y ="),
                    focusedCell = state.eqnFocusedCell,
                    onFocusCell = onFocusCell,
                )
            }
            EqnSubMode.LINEAR_3X3 -> {
                for (row in 0 until 3) {
                    EqnLinearRow(
                        cells = state.eqnCells,
                        startIdx = row * 4,
                        varSuffixes = listOf("x+", "y+", "z="),
                        focusedCell = state.eqnFocusedCell,
                        onFocusCell = onFocusCell,
                    )
                }
            }
            EqnSubMode.QUADRATIC -> {
                EqnPolyRow(
                    cells = state.eqnCells,
                    labels = listOf("a (x²)", "b (x)", "c"),
                    focusedCell = state.eqnFocusedCell,
                    onFocusCell = onFocusCell,
                )
            }
            EqnSubMode.CUBIC -> {
                EqnPolyRow(
                    cells = state.eqnCells,
                    labels = listOf("a (x³)", "b (x²)", "c (x)", "d"),
                    focusedCell = state.eqnFocusedCell,
                    onFocusCell = onFocusCell,
                )
            }
        }

        // Solution Output
        state.eqnSolution?.let { sol ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surfacePopover.copy(alpha = 0.85f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                when (sol) {
                    is EqnSolution.UniqueValues -> {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            sol.entries.forEach { (k, v) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "$k =",
                                        fontSize = 14.sp,
                                        fontFamily = FontFamily.Serif,
                                        color = colors.onSurfaceVariant,
                                    )
                                    Text(
                                        text = v,
                                        fontSize = 15.sp,
                                        fontFamily = FontFamily.Serif,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.primary,
                                    )
                                }
                            }
                        }
                    }
                    is EqnSolution.InfiniteSolutions -> Text(
                        text = sol.message,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFFD97706),
                    )
                    is EqnSolution.NoSolution -> Text(
                        text = sol.message,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFFDC2626),
                    )
                    is EqnSolution.Error -> Text(
                        text = sol.message,
                        fontSize = 12.5.sp,
                        color = Color(0xFFDC2626),
                    )
                }
            }
        }
    }
}

@Composable
private fun EqnLinearRow(
    cells: List<String>,
    startIdx: Int,
    varSuffixes: List<String>,
    focusedCell: Int,
    onFocusCell: (Int) -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val count = varSuffixes.size + 1
        for (c in 0 until count) {
            val idx = startIdx + c
            NumericSlotBox(
                value = cells.getOrElse(idx) { "" },
                focused = focusedCell == idx,
                placeholder = "0",
                onClick = { onFocusCell(idx) },
                modifier = Modifier.weight(1f),
            )
            if (c < varSuffixes.size) {
                Text(
                    text = varSuffixes[c],
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Serif,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EqnPolyRow(
    cells: List<String>,
    labels: List<String>,
    focusedCell: Int,
    onFocusCell: (Int) -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        labels.forEachIndexed { idx, lbl ->
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = lbl,
                    fontSize = 10.5.sp,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
                NumericSlotBox(
                    value = cells.getOrElse(idx) { "" },
                    focused = focusedCell == idx,
                    placeholder = "0",
                    onClick = { onFocusCell(idx) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------
// TABLE Screen (f(x) 2D Display + Start/End/Step Slots + Scrollable Table)
// -----------------------------------------------------------------------------

@Composable
private fun TableScreenSection(
    state: ClassWizState,
    onFocusTableSlot: (TableFocus) -> Unit,
    onFocusTableFxSlot: (SlotPath, Int?) -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val lcdShape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(lcdShape)
            .background(colors.surfaceRecessed)
            .border(1.dp, colors.outlineHairline, lcdShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // f(x) = [2D Natural Display]
        val fxFocused = state.tableFocus == TableFocus.FX
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(if (fxFocused) colors.primaryContainer.copy(alpha = 0.25f) else colors.surfacePopover.copy(alpha = 0.65f))
                .border(
                    width = if (fxFocused) 1.4.dp else 1.dp,
                    color = if (fxFocused) colors.primary else colors.outlineHairline,
                    shape = RoundedCornerShape(8.dp),
                )
                .clickable { onFocusTableSlot(TableFocus.FX) }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "f(x) = ",
                fontSize = 14.sp,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceVariant,
            )
            NaturalMathDisplay(
                document = state.tableDoc,
                isFocused = fxFocused,
                onFocusSlot = onFocusTableFxSlot,
                baseFontSize = 16.sp,
                placeholder = "x² + 1",
                modifier = Modifier.weight(1f),
            )
        }

        // Start / End / Step zero-IME numeric slots
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TableParamSlot(
                label = "Start",
                value = state.tableStart,
                focused = state.tableFocus == TableFocus.START,
                onClick = { onFocusTableSlot(TableFocus.START) },
                modifier = Modifier.weight(1f),
            )
            TableParamSlot(
                label = "End",
                value = state.tableEnd,
                focused = state.tableFocus == TableFocus.END,
                onClick = { onFocusTableSlot(TableFocus.END) },
                modifier = Modifier.weight(1f),
            )
            TableParamSlot(
                label = "Step",
                value = state.tableStep,
                focused = state.tableFocus == TableFocus.STEP,
                onClick = { onFocusTableSlot(TableFocus.STEP) },
                modifier = Modifier.weight(1f),
            )
        }

        val tableErr = state.tableError
        if (tableErr != null) {
            Text(
                text = tableErr,
                fontSize = 12.sp,
                color = Color(0xFFDC2626),
            )
        } else if (state.tableRows.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surfacePopover.copy(alpha = 0.85f))
                    .border(1.dp, colors.outlineHairline, RoundedCornerShape(8.dp)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.desk.copy(alpha = 0.5f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "x",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "f(x)",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1.2f),
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 112.dp),
                ) {
                    items(state.tableRows) { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = row.xText,
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Serif,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = row.fxText,
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primary,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(1.2f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TableParamSlot(
    label: String,
    value: String,
    focused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, fontSize = 10.sp, color = colors.onSurfaceVariant)
        NumericSlotBox(
            value = value,
            focused = focused,
            placeholder = "0",
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun NumericSlotBox(
    value: String,
    focused: Boolean,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val shape = RoundedCornerShape(7.dp)
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(shape)
            .background(if (focused) colors.primaryContainer.copy(alpha = 0.45f) else colors.surfacePopover.copy(alpha = 0.85f))
            .border(
                width = if (focused) 1.5.dp else 1.dp,
                color = if (focused) colors.primary else colors.outlineHairline,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Text(
            text = value.ifEmpty { placeholder },
            fontSize = 13.sp,
            fontFamily = FontFamily.Serif,
            fontWeight = if (value.isNotEmpty()) FontWeight.SemiBold else FontWeight.Normal,
            color = if (value.isNotEmpty()) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.45f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// -----------------------------------------------------------------------------
// CONV Screen (18 Strictly Separated Civil & Engineering Unit Domains — Zero IME)
// -----------------------------------------------------------------------------

private enum class ConvUnitPickerTarget {
    NONE,
    FROM,
    TO,
}

@Composable
private fun ConvScreenSection(
    state: ClassWizState,
    onSelectCategory: (UnitCategory) -> Unit,
    onSelectFromUnit: (EngineeringUnit) -> Unit,
    onSelectToUnit: (EngineeringUnit) -> Unit,
    onSwapUnits: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val lcdShape = RoundedCornerShape(14.dp)
    val categoryUnits = remember(state.convCategory) {
        EngineeringUnitConverter.unitsFor(state.convCategory)
    }
    var pickerTarget by remember(state.convCategory) { mutableStateOf(ConvUnitPickerTarget.NONE) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(lcdShape)
            .background(colors.surfaceRecessed)
            .border(1.dp, colors.outlineHairline, lcdShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Sleek horizontal scrollable pill chips for the 18 categories
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(UnitCategory.entries, key = { it.name }) { category ->
                val selected = state.convCategory == category
                val chipShape = RoundedCornerShape(16.dp)
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(chipShape)
                        .background(if (selected) colors.primary else colors.surfaceElevated)
                        .border(
                            width = 1.dp,
                            color = if (selected) colors.primary else colors.outlineHairline,
                            shape = chipShape,
                        )
                        .clickable {
                            pickerTarget = ConvUnitPickerTarget.NONE
                            onSelectCategory(category)
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = category.label,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) colors.onPrimary else colors.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        // Two clean stacked From & To surface cards with centered floating ⇅ swap circle overlapping their seam
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ConvUnitCard(
                    roleLabel = "FROM",
                    unitLabel = state.convFromUnit.displayLabel,
                    valueText = state.convInput.ifEmpty { "0" },
                    isPlaceholder = state.convInput.isEmpty(),
                    isPickerOpen = pickerTarget == ConvUnitPickerTarget.FROM,
                    isOutputAccent = false,
                    onTogglePicker = {
                        pickerTarget = if (pickerTarget == ConvUnitPickerTarget.FROM) {
                            ConvUnitPickerTarget.NONE
                        } else {
                            ConvUnitPickerTarget.FROM
                        }
                    },
                )

                ConvUnitCard(
                    roleLabel = "TO",
                    unitLabel = state.convToUnit.displayLabel,
                    valueText = state.convOutputFormatted,
                    isPlaceholder = state.convOutputValue == null,
                    isPickerOpen = pickerTarget == ConvUnitPickerTarget.TO,
                    isOutputAccent = true,
                    onTogglePicker = {
                        pickerTarget = if (pickerTarget == ConvUnitPickerTarget.TO) {
                            ConvUnitPickerTarget.NONE
                        } else {
                            ConvUnitPickerTarget.TO
                        }
                    },
                )
            }

            // Centered floating ⇅ swap circle button overlapping the seam between From & To cards
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(34.dp)
                    .shadow(6.dp, CircleShape)
                    .clip(CircleShape)
                    .background(colors.primary)
                    .border(2.dp, colors.surfaceRecessed, CircleShape)
                    .clickable(onClick = onSwapUnits),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "⇅",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onPrimary,
                )
            }
        }

        if (pickerTarget == ConvUnitPickerTarget.FROM) {
            ConvUnitChipStrip(
                units = categoryUnits,
                selectedUnit = state.convFromUnit,
                onSelectUnit = { unit ->
                    onSelectFromUnit(unit)
                    pickerTarget = ConvUnitPickerTarget.NONE
                },
            )
        } else if (pickerTarget == ConvUnitPickerTarget.TO) {
            ConvUnitChipStrip(
                units = categoryUnits,
                selectedUnit = state.convToUnit,
                onSelectUnit = { unit ->
                    onSelectToUnit(unit)
                    pickerTarget = ConvUnitPickerTarget.NONE
                },
            )
        }
    }
}

@Composable
private fun ConvUnitCard(
    roleLabel: String,
    unitLabel: String,
    valueText: String,
    isPlaceholder: Boolean,
    isPickerOpen: Boolean,
    isOutputAccent: Boolean,
    onTogglePicker: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val cardShape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(
                if (isOutputAccent) colors.primaryContainer.copy(alpha = if (colors.isDarkChrome) 0.36f else 0.42f)
                else colors.surfaceElevated,
            )
            .border(
                width = if (isPickerOpen || isOutputAccent) 1.2.dp else 1.dp,
                color = if (isPickerOpen || isOutputAccent) colors.primary.copy(alpha = 0.55f) else colors.outlineHairline,
                shape = cardShape,
            )
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(if (isPickerOpen) colors.primary else colors.surfaceRecessed)
                .border(
                    width = 1.dp,
                    color = if (isPickerOpen) colors.primary else colors.outlineHairline,
                    shape = RoundedCornerShape(9.dp),
                )
                .clickable(onClick = onTogglePicker)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = roleLabel,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = if (isPickerOpen) colors.onPrimary.copy(alpha = 0.82f) else colors.onSurfaceVariant,
            )
            Text(
                text = "$unitLabel ▾",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isPickerOpen) colors.onPrimary else colors.onSurface,
                maxLines = 1,
                softWrap = false,
            )
        }

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Text(
                text = valueText,
                fontSize = if (isOutputAccent) 20.sp else 19.sp,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                color = when {
                    isPlaceholder -> colors.onSurfaceVariant.copy(alpha = 0.45f)
                    isOutputAccent -> colors.primary
                    else -> colors.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun ConvUnitChipStrip(
    units: List<EngineeringUnit>,
    selectedUnit: EngineeringUnit,
    onSelectUnit: (EngineeringUnit) -> Unit,
) {
    val colors = LocalArchNoteColors.current
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surfacePopover.copy(alpha = 0.78f))
            .border(1.dp, colors.outlineHairline, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        items(units, key = { it.id }) { unit ->
            val selected = unit.id == selectedUnit.id
            Box(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (selected) colors.primaryContainer else colors.desk.copy(alpha = 0.6f))
                    .border(
                        width = 1.dp,
                        color = if (selected) colors.primary else colors.outlineHairline,
                        shape = RoundedCornerShape(7.dp),
                    )
                    .clickable { onSelectUnit(unit) }
                    .padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = unit.displayLabel,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                    maxLines = 1,
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------
// Smart Insert Strip & Small Chrome Helpers
// -----------------------------------------------------------------------------

@Composable
private fun SmartInsertActionRow(
    showSendToCalc: Boolean = false,
    canSendToCalc: Boolean = false,
    showStoD: Boolean = false,
    isExactActive: Boolean = false,
    canInsert2D: Boolean,
    canInsertResult: Boolean,
    onSendToCalc: () -> Unit = {},
    onToggleStoD: () -> Unit = {},
    onInsert2D: () -> Unit,
    onInsertInkResult: () -> Unit,
    onCopyResult: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val pillShape = RoundedCornerShape(11.dp)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Primary: + Insert 2D (Smart Textbook Vector Insert)
        Box(
            modifier = Modifier
                .weight(1.22f)
                .height(38.dp)
                .clip(pillShape)
                .background(if (canInsert2D) colors.primary else colors.surfaceRecessed)
                .border(
                    width = 1.dp,
                    color = if (canInsert2D) colors.primary else colors.outlineHairline,
                    shape = pillShape,
                )
                .clickable(enabled = canInsert2D, onClick = onInsert2D)
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "+ Insert 2D",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (canInsert2D) colors.onPrimary else colors.onSurfaceVariant.copy(alpha = 0.45f),
                maxLines = 1,
                softWrap = false,
            )
        }

        // Secondary: + Result (Quick Handwritten Ink Insert)
        Box(
            modifier = Modifier
                .weight(0.95f)
                .height(38.dp)
                .clip(pillShape)
                .background(if (canInsertResult) colors.primaryContainer else colors.surfaceRecessed)
                .border(
                    width = 1.dp,
                    color = if (canInsertResult) colors.primary.copy(alpha = 0.45f) else colors.outlineHairline,
                    shape = pillShape,
                )
                .clickable(enabled = canInsertResult, onClick = onInsertInkResult)
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "+ Result",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (canInsertResult) colors.onPrimaryContainer else colors.onSurfaceVariant.copy(alpha = 0.45f),
                maxLines = 1,
                softWrap = false,
            )
        }

        if (showStoD) {
            Box(
                modifier = Modifier
                    .weight(0.72f)
                    .height(38.dp)
                    .clip(pillShape)
                    .background(if (isExactActive) colors.accentTeal.copy(alpha = 0.16f) else colors.surfaceElevated)
                    .border(
                        width = 1.dp,
                        color = if (isExactActive) colors.accentTeal.copy(alpha = 0.55f) else colors.outlineHairline,
                        shape = pillShape,
                    )
                    .clickable(onClick = onToggleStoD)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "S⇔D",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isExactActive) colors.accentTeal else colors.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        } else if (showSendToCalc) {
            Box(
                modifier = Modifier
                    .weight(0.88f)
                    .height(38.dp)
                    .clip(pillShape)
                    .background(if (canSendToCalc) colors.surfaceElevated else colors.surfaceRecessed)
                    .border(
                        width = 1.dp,
                        color = if (canSendToCalc) colors.accentTeal.copy(alpha = 0.55f) else colors.outlineHairline,
                        shape = pillShape,
                    )
                    .clickable(enabled = canSendToCalc, onClick = onSendToCalc)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "→ CALC",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (canSendToCalc) colors.accentTeal else colors.onSurfaceVariant.copy(alpha = 0.45f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        // Compact icon-only Copy button
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(pillShape)
                .background(colors.surfaceElevated)
                .border(1.dp, colors.outlineHairline, pillShape)
                .clickable(enabled = canInsertResult, onClick = onCopyResult),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ArchNoteIcons.Copy,
                contentDescription = "Copy result",
                tint = if (canInsertResult) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun PanelIconAction(
    label: String,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceRecessed)
            .border(1.dp, colors.outlineHairline, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun LcdStatusPill(
    text: String,
    color: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(
            text = text,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            color = color,
        )
    }
}
