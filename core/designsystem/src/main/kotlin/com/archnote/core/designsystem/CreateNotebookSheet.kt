package com.archnote.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.archnote.core.designsystem.ui.motion.glassPopoverEnterExit
import com.archnote.core.model.CoverCategory
import com.archnote.core.model.NotebookCoverCatalog
import com.archnote.core.model.NotebookCoverSpec
import com.archnote.core.model.PaperOrientation
import com.archnote.core.model.PaperSize
import com.archnote.core.model.PaperSpacingConfig
import com.archnote.core.model.PaperType
import com.archnote.core.model.SeedIds
import com.archnote.core.model.Subject
import com.archnote.core.model.TemplateSpacingFamily
import com.archnote.core.model.TemplateType
import kotlin.math.abs

data class CreateNotebookRequest(
    val title: String,
    val subjectId: String,
    val coverStyleId: String,
    val paperType: PaperType,
    val paperSize: PaperSize,
    val orientation: PaperOrientation,
    val template: TemplateType,
    val lineSpacingMm: Float,
    val gridSpacingMm: Float,
)

/**
 * Unified Cover & Paper Setup Sheet (Phase 6B).
 *
 * Supports both:
 * - **Create Notebook mode** (`+ New Notebook` in Library or Tab Bar): Title, Folder, 4-column visual
 *   Cover Gallery, Paper Color, Paper Size & Orientation, Template, and Line/Grid Spacing.
 * - **Change Cover mode** (`Change Cover` in notebook overflow menu): Focused cover gallery for
 *   updating an existing notebook's cover in one tap.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateNotebookSheet(
    subjects: List<Subject>,
    initialSubjectId: String? = null,
    initialTitle: String = "",
    initialCoverStyleId: String = NotebookCoverCatalog.DEFAULT_NOTEBOOK_COVER_ID,
    initialPaperType: PaperType = PaperType.WARM_IVORY,
    initialPaperSize: PaperSize = PaperSize.A4,
    initialOrientation: PaperOrientation = PaperOrientation.PORTRAIT,
    initialTemplate: TemplateType = TemplateType.GRID_5MM,
    initialLineSpacingMm: Float = PaperSpacingConfig.DEFAULT_RULED_MM,
    initialGridSpacingMm: Float = PaperSpacingConfig.DEFAULT_GRID_MM,
    coverOnlyMode: Boolean = false,
    onDismiss: () -> Unit,
    onConfirmCreate: (CreateNotebookRequest) -> Unit = {},
    onConfirmCoverOnly: (String) -> Unit = {},
) {
    val colors = LocalArchNoteColors.current
    var title by remember { mutableStateOf(initialTitle) }
    var selectedSubjectId by remember {
        mutableStateOf(
            initialSubjectId
                ?: subjects.firstOrNull { !it.isInbox }?.id
                ?: subjects.firstOrNull()?.id
                ?: SeedIds.SUBJECT_INBOX,
        )
    }
    var selectedCoverId by remember { mutableStateOf(initialCoverStyleId) }
    var selectedCategory by remember {
        mutableStateOf(
            when (NotebookCoverCatalog.resolve(initialCoverStyleId).category) {
                CoverCategory.ARTISTIC -> CoverCategory.ARTISTIC
                else -> CoverCategory.CLASSIC
            },
        )
    }
    var selectedPaperType by remember { mutableStateOf(initialPaperType) }
    var selectedPaperSize by remember { mutableStateOf(initialPaperSize) }
    var selectedOrientation by remember { mutableStateOf(initialOrientation) }
    var selectedTemplate by remember { mutableStateOf(initialTemplate) }
    var lineSpacingMm by remember { mutableFloatStateOf(initialLineSpacingMm) }
    var gridSpacingMm by remember { mutableFloatStateOf(initialGridSpacingMm) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        ArchNoteGlassSurface(
            modifier = Modifier
                .padding(20.dp)
                .widthIn(min = 420.dp, max = 660.dp)
                .heightIn(max = 720.dp)
                .glassPopoverEnterExit(),
            shape = RoundedCornerShape(ArchNoteRadius.radiusLg),
            surfaceColor = colors.surfacePopover,
            elevation = 18.dp,
            enableBackdropBlur = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(ArchNoteSpacing.space4),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (coverOnlyMode) "Change Notebook Cover" else "New Notebook",
                        style = ArchNoteTypography.titleMedium,
                        color = colors.onSurface,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDismiss) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                if (coverOnlyMode) {
                                    onConfirmCoverOnly(selectedCoverId)
                                } else {
                                    onConfirmCreate(
                                        CreateNotebookRequest(
                                            title = title.trim().ifBlank { "Untitled Notebook" },
                                            subjectId = selectedSubjectId,
                                            coverStyleId = selectedCoverId,
                                            paperType = selectedPaperType,
                                            paperSize = selectedPaperSize,
                                            orientation = selectedOrientation,
                                            template = selectedTemplate,
                                            lineSpacingMm = lineSpacingMm,
                                            gridSpacingMm = gridSpacingMm,
                                        ),
                                    )
                                }
                            },
                        ) {
                            Text(if (coverOnlyMode) "Save Cover" else "Create")
                        }
                    }
                }

                // Scrollable Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (!coverOnlyMode) {
                        // Title + Live Cover Preview Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            NotebookCoverPreview(
                                coverStyleId = selectedCoverId,
                                title = title.ifBlank { "Notebook" },
                                paperType = selectedPaperType,
                                template = selectedTemplate,
                                modifier = Modifier
                                    .width(74.dp)
                                    .aspectRatio(0.74f),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = title,
                                    onValueChange = { title = it },
                                    label = { Text("Notebook Title") },
                                    placeholder = { Text("e.g. Technische Mechanik II") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                // Folder picker row
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    subjects.forEach { subj ->
                                        val active = subj.id == selectedSubjectId
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (active) colors.primaryContainer else colors.desk.copy(alpha = 0.55f))
                                                .border(
                                                    1.dp,
                                                    if (active) colors.primary else colors.outlineHairline,
                                                    RoundedCornerShape(10.dp),
                                                )
                                                .clickable { selectedSubjectId = subj.id }
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(subj.colorArgb)),
                                            )
                                            Text(
                                                text = subj.name,
                                                style = ArchNoteTypography.labelMedium,
                                                color = if (active) colors.onPrimaryContainer else colors.onSurface,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Cover Gallery Section
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Cover Style", style = ArchNoteTypography.labelLarge, color = colors.onSurface)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CoverCategoryChip(
                                label = "No Cover",
                                selected = selectedCoverId == NotebookCoverCatalog.NONE_ID,
                                onClick = { selectedCoverId = NotebookCoverCatalog.NONE_ID },
                            )
                            CoverCategoryChip(
                                label = "Classic",
                                selected = selectedCoverId != NotebookCoverCatalog.NONE_ID && selectedCategory == CoverCategory.CLASSIC,
                                onClick = {
                                    selectedCategory = CoverCategory.CLASSIC
                                    if (selectedCoverId == NotebookCoverCatalog.NONE_ID) {
                                        selectedCoverId = NotebookCoverCatalog.CLASSIC_BLUEPRINT_NAVY
                                    }
                                },
                            )
                            CoverCategoryChip(
                                label = "Artistic",
                                selected = selectedCoverId != NotebookCoverCatalog.NONE_ID && selectedCategory == CoverCategory.ARTISTIC,
                                onClick = {
                                    selectedCategory = CoverCategory.ARTISTIC
                                    if (selectedCoverId == NotebookCoverCatalog.NONE_ID) {
                                        selectedCoverId = NotebookCoverCatalog.ARTISTIC_BLUE_MOUNTAINS
                                    }
                                },
                            )
                        }
                    }

                    val displayedCovers: List<NotebookCoverSpec> = when {
                        selectedCategory == CoverCategory.ARTISTIC -> NotebookCoverCatalog.ARTISTIC_COVERS
                        else -> NotebookCoverCatalog.CLASSIC_COVERS
                    }

                    // Crisp 4-column visual cover grid
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        displayedCovers.chunked(4).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                rowItems.forEach { spec ->
                                    val isSelected = selectedCoverId == spec.id
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { selectedCoverId = spec.id }
                                            .padding(2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(0.76f)
                                                .border(
                                                    width = if (isSelected) 2.5.dp else 0.dp,
                                                    color = if (isSelected) colors.primary else Color.Transparent,
                                                    shape = RoundedCornerShape(10.dp),
                                                )
                                                .padding(if (isSelected) 2.dp else 0.dp),
                                        ) {
                                            NotebookCoverPreview(
                                                coverStyleId = spec.id,
                                                title = "",
                                                showTitleStrip = false,
                                                modifier = Modifier.fillMaxWidth().aspectRatio(0.76f),
                                            )
                                            if (isSelected) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(5.dp)
                                                        .size(20.dp)
                                                        .clip(CircleShape)
                                                        .background(colors.primary),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        imageVector = ArchNoteIcons.Check,
                                                        contentDescription = "Selected",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(13.dp),
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = spec.displayName,
                                            style = ArchNoteTypography.labelSmall.copy(
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            ),
                                            color = if (isSelected) colors.primary else colors.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                repeat(4 - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    if (!coverOnlyMode) {
                        // Paper Size & Orientation
                        Text("Paper Size & Orientation", style = ArchNoteTypography.labelLarge, color = colors.onSurface)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PaperSize.entries.forEach { size ->
                                CoverCategoryChip(
                                    label = size.shortLabel,
                                    selected = selectedPaperSize == size,
                                    onClick = { selectedPaperSize = size },
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            PaperOrientation.entries.forEach { orient ->
                                CoverCategoryChip(
                                    label = orient.displayName,
                                    selected = selectedOrientation == orient,
                                    onClick = { selectedOrientation = orient },
                                )
                            }
                        }

                        // Paper Color
                        Text("Paper Color", style = ArchNoteTypography.labelLarge, color = colors.onSurface)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PaperType.entries.forEach { paper ->
                                val pal = PaperPalettes.forPaper(paper)
                                val active = selectedPaperType == paper
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (active) colors.primaryContainer else colors.desk.copy(alpha = 0.5f))
                                        .border(
                                            if (active) 1.5.dp else 1.dp,
                                            if (active) colors.primary else colors.outlineHairline,
                                            RoundedCornerShape(10.dp),
                                        )
                                        .clickable { selectedPaperType = paper }
                                        .padding(horizontal = 8.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(pal.background)
                                            .border(1.dp, colors.outlineHairline, CircleShape),
                                    )
                                    Text(
                                        text = when (paper) {
                                            PaperType.WARM_IVORY -> "Ivory"
                                            PaperType.CLASSIC_CREAM -> "Cream"
                                            PaperType.PURE_WHITE -> "White"
                                            PaperType.SMART_DARK -> "Dark"
                                        },
                                        style = ArchNoteTypography.labelSmall,
                                        color = if (active) colors.onPrimaryContainer else colors.onSurface,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        // Template — live vector miniature preview cards
                        Text("Paper Template", style = ArchNoteTypography.labelLarge, color = colors.onSurface)
                        PaperTemplatePreviewGrid(
                            templates = TemplateType.entries,
                            selectedTemplate = selectedTemplate,
                            paperType = selectedPaperType,
                            paperSize = selectedPaperSize,
                            orientation = selectedOrientation,
                            lineSpacingMm = lineSpacingMm,
                            gridSpacingMm = gridSpacingMm,
                            columns = 4,
                            previewBoxHeight = 86.dp,
                            onSelectTemplate = { selectedTemplate = it },
                        )

                        // Line / Grid Spacing Presets
                        val spacingFamily = PaperSpacingConfig.familyFor(selectedTemplate)
                        if (spacingFamily != TemplateSpacingFamily.NONE) {
                            val currentVal = if (spacingFamily == TemplateSpacingFamily.RULED) lineSpacingMm else gridSpacingMm
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (spacingFamily == TemplateSpacingFamily.RULED) {
                                        "Line Spacing (${PaperSpacingConfig.formatMm(currentVal)})"
                                    } else {
                                        "Grid Scale (${PaperSpacingConfig.formatMm(currentVal)})"
                                    },
                                    style = ArchNoteTypography.labelLarge,
                                    color = colors.onSurface,
                                )
                                if (spacingFamily == TemplateSpacingFamily.RULED) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        CoverCategoryChip(
                                            label = "−0.5 mm",
                                            selected = false,
                                            onClick = {
                                                lineSpacingMm = PaperSpacingConfig.clampSpacingMm(
                                                    selectedTemplate,
                                                    lineSpacingMm - PaperSpacingConfig.RULED_FINE_STEP_MM,
                                                )
                                            },
                                        )
                                        CoverCategoryChip(
                                            label = "+0.5 mm",
                                            selected = false,
                                            onClick = {
                                                lineSpacingMm = PaperSpacingConfig.clampSpacingMm(
                                                    selectedTemplate,
                                                    lineSpacingMm + PaperSpacingConfig.RULED_FINE_STEP_MM,
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PaperSpacingConfig.presetsFor(selectedTemplate).forEach { preset ->
                                    val active = abs(currentVal - preset.spacingMm) < 0.05f
                                    CoverCategoryChip(
                                        label = preset.label,
                                        selected = active,
                                        onClick = {
                                            if (spacingFamily == TemplateSpacingFamily.RULED) {
                                                lineSpacingMm = preset.spacingMm
                                            } else {
                                                gridSpacingMm = preset.spacingMm
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverCategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val shape = RoundedCornerShape(ArchNoteRadius.radiusSm)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) colors.primaryContainer else colors.desk.copy(alpha = 0.55f))
            .border(
                width = 1.dp,
                color = if (selected) colors.primary else colors.outlineHairline,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = ArchNoteTypography.labelMedium,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            maxLines = 1,
        )
    }
}
