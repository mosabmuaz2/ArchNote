package com.archnote.feature.canvas

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.archnote.core.designsystem.ArchNoteGlassSurface
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteSpacing
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.ui.motion.ArchMotion
import com.archnote.core.designsystem.ui.motion.LocalArchMotionConfig
import com.archnote.core.designsystem.ui.motion.tactilePress
import com.archnote.core.model.Notebook
import kotlinx.collections.immutable.ImmutableList

/**
 * Slim GoodNotes-style horizontal Multi-Tab Notebook Bar integrated cleanly into the top chrome.
 *
 * - Single tap (stylus or finger) switches instantaneously between open notebooks.
 * - Each tab shows a subject color accent dot, notebook title, and crisp `×` close button.
 * - Trailing `+` button opens [TabPickerPopover] to open another notebook or create a new one.
 */
@Composable
fun NotebookTabBar(
    tabsState: NotebookTabsState,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onOpenTabPicker: () -> Unit,
    onNavigateHome: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current

    ArchNoteGlassSurface(
        modifier = modifier
            .padding(horizontal = 8.dp)
            .height(38.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
        elevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (onNavigateHome != null) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.outlineHairline, RoundedCornerShape(10.dp))
                        .semantics { contentDescription = "Return to Library" }
                        .clickable(role = Role.Button, onClick = onNavigateHome),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ArchNoteIcons.Home,
                        contentDescription = null,
                        tint = colors.onSurface,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(colors.outlineHairline),
                )
            }

            // Horizontally scrollable LazyRow with capped tab widths (max 180 dp) so long PDF
            // filenames never break the tab bar or push Home / `+` buttons off-screen.
            LazyRow(
                modifier = Modifier.weight(1f, fill = false),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                items(
                    items = tabsState.tabs,
                    key = { it.notebookId },
                ) { tab ->
                    val isActive = tab.notebookId == tabsState.activeNotebookId
                    val reducedMotion = LocalArchMotionConfig.current.isReducedMotion
                    val pillShape = RoundedCornerShape(12.dp)
                    val tabBg by animateColorAsState(
                        targetValue = if (isActive) colors.primaryContainer else colors.surfaceElevated.copy(alpha = 0.65f),
                        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
                        label = "tabBg",
                    )
                    val tabBorder by animateColorAsState(
                        targetValue = if (isActive) colors.primary.copy(alpha = 0.55f) else colors.outlineHairline,
                        animationSpec = ArchMotion.effectsSmooth(reducedMotion),
                        label = "tabBorder",
                    )
                    Row(
                        modifier = Modifier
                            .height(30.dp)
                            .widthIn(min = 96.dp, max = 180.dp)
                            .tactilePress(scale = 0.95f)
                            .clip(pillShape)
                            .background(tabBg)
                            .border(
                                width = 1.dp,
                                color = tabBorder,
                                shape = pillShape,
                            )
                            .clickable(
                                role = Role.Tab,
                                onClick = { onSelectTab(tab.notebookId) },
                            )
                            .padding(start = 10.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color(tab.subjectColorArgb)),
                        )
                        Text(
                            text = tab.title.ifBlank { "Untitled" },
                            style = ArchNoteTypography.labelMedium.copy(
                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (isActive) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .semantics { contentDescription = "Close ${tab.title}" }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = { onCloseTab(tab.notebookId) },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "×",
                                style = ArchNoteTypography.labelLarge,
                                color = if (isActive) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Pinned `+` button to quickly open another existing notebook or create a new one
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.outlineHairline, RoundedCornerShape(10.dp))
                    .semantics { contentDescription = "Open or create notebook tab" }
                    .clickable(role = Role.Button, onClick = onOpenTabPicker),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ArchNoteIcons.Add,
                    contentDescription = null,
                    tint = colors.onSurface,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * Compact popover opened by the `+` tab button: lets the user jump to any existing notebook
 * as a tab or create a brand-new notebook without leaving the editor.
 */
@Composable
fun TabPickerPopover(
    notebooks: ImmutableList<Notebook>,
    openTabIds: Set<String>,
    subjectColorsById: Map<String, Int>,
    onOpenExistingNotebook: (String) -> Unit,
    onCreateNewNotebook: () -> Unit,
    onImportPdf: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    ArchNoteGlassSurface(
        modifier = modifier
            .widthIn(min = 260.dp, max = 330.dp)
            .heightIn(max = 380.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
    ) {
        Column(
            modifier = Modifier.padding(ArchNoteSpacing.space3),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Open Notebook Tab",
                    style = ArchNoteTypography.labelLarge,
                    color = colors.onSurface,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.outlineHairline, RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClick = onImportPdf)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "Import PDF",
                            style = ArchNoteTypography.labelMedium,
                            color = colors.onSurface,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.primaryContainer)
                            .border(1.dp, colors.primary, RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClick = onCreateNewNotebook)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "+ New Note",
                            style = ArchNoteTypography.labelMedium,
                            color = colors.onPrimaryContainer,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                notebooks.forEach { nb ->
                    val alreadyOpen = nb.id in openTabIds
                    val dotColor = Color(subjectColorsById[nb.subjectId] ?: 0xFF33598C.toInt())
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (alreadyOpen) colors.primaryContainer.copy(alpha = 0.45f) else Color.Transparent)
                            .border(1.dp, colors.outlineHairline, RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button) { onOpenExistingNotebook(nb.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                        Text(
                            text = nb.title,
                            style = ArchNoteTypography.bodyMedium,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (alreadyOpen) {
                            Text(
                                text = "Open",
                                style = ArchNoteTypography.labelSmall,
                                color = colors.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact Page Jump / Overview popover anchored to the fixed non-shifting top page badge (`2 / 5`).
 */
@Composable
fun PageOverviewPopover(
    pageIndex: Int,
    pageCount: Int,
    onJumpToPage: (Int) -> Unit,
    onAddPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    ArchNoteGlassSurface(
        modifier = modifier
            .widthIn(min = 220.dp, max = 280.dp)
            .heightIn(max = 320.dp),
        shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
        surfaceColor = colors.surfacePopover,
    ) {
        Column(
            modifier = Modifier.padding(ArchNoteSpacing.space3),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Pages ($pageCount)",
                    style = ArchNoteTypography.labelLarge,
                    color = colors.onSurface,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.primaryContainer)
                        .border(1.dp, colors.primary, RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onAddPage)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "+ Add Page",
                        style = ArchNoteTypography.labelMedium,
                        color = colors.onPrimaryContainer,
                    )
                }
            }
            Text(
                text = "Swipe horizontally with one finger to flip pages, or pull left on the last page to add one.",
                style = ArchNoteTypography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (i in 0 until pageCount) {
                    val selected = i == pageIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) colors.primaryContainer else Color.Transparent)
                            .border(
                                1.dp,
                                if (selected) colors.primary else colors.outlineHairline,
                                RoundedCornerShape(10.dp),
                            )
                            .clickable(role = Role.Button) { onJumpToPage(i) }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Page ${i + 1}",
                            style = ArchNoteTypography.bodyMedium,
                            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                        )
                        if (selected) {
                            Text(
                                text = "Current",
                                style = ArchNoteTypography.labelSmall,
                                color = colors.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}
