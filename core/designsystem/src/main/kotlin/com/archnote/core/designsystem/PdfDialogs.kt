package com.archnote.core.designsystem

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.archnote.core.designsystem.ui.components.ArchGlassSurface
import com.archnote.core.designsystem.ui.motion.glassPopoverEnterExit
import com.archnote.core.model.PdfExportProgress
import com.archnote.core.model.PdfImportPreview
import com.archnote.core.model.PdfImportRequest
import com.archnote.core.model.PdfMarginExpansionMode
import com.archnote.core.model.PdfMarginPattern
import com.archnote.core.model.SeedIds
import com.archnote.core.model.Subject

/**
 * Stylus- and finger-friendly PDF import configuration dialog shared by LibraryScreen and EditorScreen.
 */
@Composable
fun PdfImportConfigDialog(
    preview: PdfImportPreview,
    subjects: List<Subject>,
    initialSubjectId: String?,
    isImporting: Boolean,
    importStatusText: String?,
    onDismiss: () -> Unit,
    onConfirmImport: (PdfImportRequest) -> Unit,
    initialMarginMode: PdfMarginExpansionMode = PdfMarginExpansionMode.ORIGINAL,
) {
    val colors = LocalArchNoteColors.current
    var title by remember(preview.uriString) { mutableStateOf(preview.suggestedTitle) }
    var selectedSubjectId by remember(preview.uriString, initialSubjectId) {
        mutableStateOf(
            initialSubjectId
                ?: subjects.firstOrNull { it.isInbox }?.id
                ?: subjects.firstOrNull()?.id
                ?: SeedIds.SUBJECT_INBOX,
        )
    }
    var marginMode by remember(preview.uriString, initialMarginMode) { mutableStateOf(initialMarginMode) }
    var marginPattern by remember(preview.uriString) { mutableStateOf(PdfMarginPattern.GRID_5MM) }

    AlertDialog(
        onDismissRequest = { if (!isImporting) onDismiss() },
        title = {
            Column {
                Text(
                    text = "Import PDF",
                    style = ArchNoteTypography.titleMedium,
                    color = colors.onSurface,
                )
                Text(
                    text = "${preview.originalFileName} · ${preview.pageCount} ${if (preview.pageCount == 1) "page" else "pages"}",
                    style = ArchNoteTypography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Notebook Title") },
                    singleLine = true,
                    enabled = !isImporting,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (subjects.isNotEmpty()) {
                    Text(
                        text = "Folder / Subject",
                        style = ArchNoteTypography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        subjects.forEach { subject ->
                            val selected = subject.id == selectedSubjectId
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.primaryContainer else colors.surface)
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) colors.primary else colors.outlineHairline,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable(enabled = !isImporting, role = Role.RadioButton) {
                                        selectedSubjectId = subject.id
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(subject.colorArgb)),
                                )
                                Text(
                                    text = subject.name,
                                    style = ArchNoteTypography.labelMedium,
                                    color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Margin Expansion Mode",
                    style = ArchNoteTypography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PdfMarginExpansionMode.entries.forEach { mode ->
                        val selected = mode == marginMode
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
                                .background(if (selected) colors.primaryContainer else colors.surface)
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) colors.primary else colors.outlineHairline,
                                    shape = RoundedCornerShape(ArchNoteRadius.radiusSm),
                                )
                                .clickable(enabled = !isImporting, role = Role.RadioButton) {
                                    marginMode = mode
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MarginModeMiniPreview(
                                mode = mode,
                                accentColor = if (selected) colors.primary else colors.onSurfaceVariant,
                            )
                            Text(
                                text = mode.shortLabel,
                                style = ArchNoteTypography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }

                if (marginMode != PdfMarginExpansionMode.ORIGINAL) {
                    Text(
                        text = "Margin Background Pattern",
                        style = ArchNoteTypography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PdfMarginPattern.entries.forEach { pattern ->
                            val selected = pattern == marginPattern
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.primaryContainer else colors.surface)
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) colors.primary else colors.outlineHairline,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable(enabled = !isImporting, role = Role.RadioButton) {
                                        marginPattern = pattern
                                    }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = pattern.displayName,
                                    style = ArchNoteTypography.labelMedium,
                                    color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                )
                            }
                        }
                    }
                }

                if (isImporting) {
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = importStatusText ?: "Importing PDF…",
                        style = ArchNoteTypography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isImporting,
                onClick = {
                    onConfirmImport(
                        PdfImportRequest(
                            sourceUriString = preview.uriString,
                            notebookTitle = title.trim().ifBlank { preview.suggestedTitle },
                            subjectId = selectedSubjectId,
                            marginMode = marginMode,
                            marginPattern = marginPattern,
                        ),
                    )
                },
            ) {
                Text(if (isImporting) "Importing…" else "Import PDF")
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isImporting,
                onClick = onDismiss,
            ) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun MarginModeMiniPreview(
    mode: PdfMarginExpansionMode,
    accentColor: Color,
) {
    val slideColor = Color(0xFFFFFFFF)
    val marginColor = accentColor.copy(alpha = 0.22f)
    val borderColor = accentColor.copy(alpha = 0.7f)
    val shape = RoundedCornerShape(4.dp)

    when (mode) {
        PdfMarginExpansionMode.ORIGINAL -> {
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .height(30.dp)
                    .clip(shape)
                    .background(slideColor)
                    .border(1.dp, borderColor, shape),
            )
        }
        PdfMarginExpansionMode.EXPAND_RIGHT_50 -> {
            Row(
                modifier = Modifier
                    .width(52.dp)
                    .height(30.dp)
                    .clip(shape)
                    .border(1.dp, borderColor, shape),
            ) {
                Box(
                    modifier = Modifier
                        .weight(2f)
                        .fillMaxHeight()
                        .background(slideColor),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(borderColor),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(marginColor),
                )
            }
        }
        PdfMarginExpansionMode.EXPAND_BOTTOM_50 -> {
            Column(
                modifier = Modifier
                    .width(36.dp)
                    .height(34.dp)
                    .clip(shape)
                    .border(1.dp, borderColor, shape),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(2f)
                        .background(slideColor),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(borderColor),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(marginColor),
                )
            }
        }
    }
}

/**
 * Clean progress modal shown during non-flattening vector PDF export.
 */
@Composable
fun PdfExportProgressDialog(
    progress: PdfExportProgress,
) {
    val colors = LocalArchNoteColors.current
    val fraction = if (progress.totalPages > 0) {
        (progress.currentPage.toFloat() / progress.totalPages.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
    ) {
        ArchGlassSurface(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 440.dp)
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
                Text(
                    text = "Exporting Vector PDF",
                    style = ArchNoteTypography.titleMedium,
                    color = colors.onSurface,
                )
                if (progress.currentPage > 0) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Text(
                    text = progress.stage,
                    style = ArchNoteTypography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Completion dialog offering one-tap Open or Share for the newly exported vector PDF.
 */
@Composable
fun PdfExportCompletedDialog(
    exportedUriString: String,
    context: Context,
    onDismiss: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Dialog(onDismissRequest = onDismiss) {
        ArchGlassSurface(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 460.dp)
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
                Text(
                    text = "PDF Export Complete",
                    style = ArchNoteTypography.titleMedium,
                    color = colors.onSurface,
                )
                Text(
                    text = "Your notebook was exported as a crisp vector PDF with original slides and true light-paper colors preserved.",
                    style = ArchNoteTypography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Done")
                    }
                    OutlinedButton(
                        onClick = {
                            shareExportedPdf(context, exportedUriString)
                            onDismiss()
                        },
                    ) {
                        Text("Share")
                    }
                    Button(
                        onClick = {
                            openExportedPdf(context, exportedUriString)
                            onDismiss()
                        },
                    ) {
                        Text("Open PDF")
                    }
                }
            }
        }
    }
}

fun openExportedPdf(context: Context, uriString: String) {
    val uri = Uri.parse(uriString)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/pdf")
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val chooser = Intent.createChooser(intent, "Open PDF").apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(chooser) }
}

fun shareExportedPdf(context: Context, uriString: String) {
    val uri = Uri.parse(uriString)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(intent, "Share PDF").apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(chooser) }
}
