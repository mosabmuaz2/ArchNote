package com.archnote.feature.canvas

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.archnote.core.designsystem.ArchNoteGlassSurface
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.math.ClassWizHistoryItem
import com.archnote.core.math.ClassWizKey
import com.archnote.core.math.ClassWizMode
import com.archnote.core.math.ClassWizState
import com.archnote.core.math.EqnSolution
import com.archnote.core.math.EqnSubMode
import com.archnote.core.math.SlotPath
import com.archnote.core.math.TableFocus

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
    onInsert2D: () -> Unit,
    onInsertInkResult: () -> Unit,
    onCopyResult: () -> Unit,
    onFlipSide: () -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // Strict Zero-IME guarantee: immediately hide soft keyboard whenever calculator opens.
    LaunchedEffect(Unit) {
        keyboardController?.hide()
    }

    ArchNoteGlassSurface(
        modifier = modifier.width(356.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover.copy(alpha = 0.96f),
    ) {
        Column(
            modifier = Modifier
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Top bar: Mode Segmented Switch + Flip Side ⇄ + Minimize — + Close ✕
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.desk.copy(alpha = 0.65f))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    ClassWizMode.entries.forEach { mode ->
                        val selected = state.mode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) colors.primary else Color.Transparent)
                                .clickable { onSelectMode(mode) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = mode.label,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }

                PanelIconAction(label = "⇄", onClick = onFlipSide)
                PanelIconAction(label = "—", onClick = onMinimize)
                PanelIconAction(label = "✕", onClick = onClose)
            }

            // Active Mode Display Screen (CALC / EQN / TABLE)
            when (state.mode) {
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
            }

            // Smart Insert Action Strip (+ Insert 2D | + Result | Copy)
            SmartInsertActionRow(
                canInsert2D = canInsert2D,
                canInsertResult = canInsertResult,
                onInsert2D = onInsert2D,
                onInsertInkResult = onInsertInkResult,
                onCopyResult = onCopyResult,
            )

            // Built-in Zero-IME Casio ClassWiz Custom Keypad
            ClassWizKeypad(
                shiftState = state.shiftState,
                angleMode = state.angleMode,
                showExact = state.showExact,
                showHistory = state.showHistory,
                onKey = onKey,
            )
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
        modifier = modifier,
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
    val lcdShape = RoundedCornerShape(12.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(lcdShape)
            .background(colors.desk.copy(alpha = 0.55f))
            .border(1.dp, colors.outlineHairline, lcdShape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Status micro-badges (DEG/RAD, SHIFT, S⇔D)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LcdStatusPill(state.angleMode.label, colors.primary)
                if (state.isShifted) {
                    LcdStatusPill("SHIFT", Color(0xFFD97706))
                }
                if (state.calcResult?.exactText != null) {
                    LcdStatusPill(
                        if (state.showExact) "EXACT" else "DEC",
                        colors.onSurfaceVariant,
                    )
                }
            }
            if (state.lastAns != null) {
                Text(
                    text = "Ans",
                    fontSize = 10.sp,
                    color = colors.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }
        }

        // Interactive 2D Natural Display
        NaturalMathDisplay(
            document = state.calcDoc,
            isFocused = true,
            onFocusSlot = onFocusCalcSlot,
            modifier = Modifier.heightIn(min = 48.dp, max = 96.dp),
        )

        // Right-aligned crisp bold result line
        val res = state.calcResult
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 28.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            if (res != null) {
                val isErr = res.errorMessage != null
                Text(
                    text = res.displayText(state.showExact),
                    fontSize = if (isErr) 13.sp else 20.sp,
                    fontFamily = if (isErr) FontFamily.SansSerif else FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    color = if (isErr) Color(0xFFDC2626) else colors.primary,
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
    val lcdShape = RoundedCornerShape(12.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(lcdShape)
            .background(colors.desk.copy(alpha = 0.55f))
            .border(1.dp, colors.outlineHairline, lcdShape)
            .padding(10.dp),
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
    val lcdShape = RoundedCornerShape(12.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(lcdShape)
            .background(colors.desk.copy(alpha = 0.55f))
            .border(1.dp, colors.outlineHairline, lcdShape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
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
// Smart Insert Strip & Small Chrome Helpers
// -----------------------------------------------------------------------------

@Composable
private fun SmartInsertActionRow(
    canInsert2D: Boolean,
    canInsertResult: Boolean,
    onInsert2D: () -> Unit,
    onInsertInkResult: () -> Unit,
    onCopyResult: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Primary: + Insert 2D (Smart Textbook Vector Insert)
        Box(
            modifier = Modifier
                .weight(1.35f)
                .height(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (canInsert2D) colors.primary else colors.desk.copy(alpha = 0.5f))
                .clickable(enabled = canInsert2D, onClick = onInsert2D),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "+ Insert 2D",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (canInsert2D) colors.onPrimary else colors.onSurfaceVariant.copy(alpha = 0.45f),
                maxLines = 1,
            )
        }

        // Secondary: + Result (Quick Handwritten Ink Insert)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (canInsertResult) colors.primaryContainer else colors.desk.copy(alpha = 0.4f))
                .border(
                    width = 1.dp,
                    color = if (canInsertResult) colors.primary.copy(alpha = 0.5f) else colors.outlineHairline,
                    shape = RoundedCornerShape(10.dp),
                )
                .clickable(enabled = canInsertResult, onClick = onInsertInkResult),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "+ Result",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (canInsertResult) colors.onPrimaryContainer else colors.onSurfaceVariant.copy(alpha = 0.45f),
                maxLines = 1,
            )
        }

        // Tiny Copy Icon
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.desk.copy(alpha = 0.6f))
                .border(1.dp, colors.outlineHairline, RoundedCornerShape(10.dp))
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
            .clip(RoundedCornerShape(8.dp))
            .background(colors.desk.copy(alpha = 0.65f))
            .border(1.dp, colors.outlineHairline, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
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
