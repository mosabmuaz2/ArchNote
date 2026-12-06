package com.archnote.feature.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.window.core.layout.WindowWidthSizeClass
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteSpacing
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.designsystem.PaperPalettes
import com.archnote.core.designsystem.PdfExportCompletedDialog
import com.archnote.core.designsystem.PdfExportProgressDialog
import com.archnote.core.designsystem.PdfImportConfigDialog
import com.archnote.core.domain.NotebookRepository
import com.archnote.core.domain.PdfRepository
import com.archnote.core.model.Notebook
import com.archnote.core.model.PaperType
import com.archnote.core.model.PdfExportProgress
import com.archnote.core.model.PdfImportPreview
import com.archnote.core.model.PdfImportRequest
import com.archnote.core.model.SeedIds
import com.archnote.core.model.Subject
import com.archnote.core.model.TemplateType
import com.archnote.core.model.WorkspaceMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

/**
 * Formats default auto-generated quick-note titles using [Locale.ENGLISH] while app UI strings
 * are English, preventing mixed Arabic/English BiDi scrambling on RTL system locales.
 */
fun formatDefaultNoteTitle(date: Date = Date()): String =
    "Note · ${SimpleDateFormat("dd MMM, HH:mm", Locale.ENGLISH).format(date)}"

@Immutable
data class LibraryUiState(
    val subjects: ImmutableList<Subject> = persistentListOf(),
    val selectedSubjectId: String? = null,
    val notebooks: ImmutableList<Notebook> = persistentListOf(),
    val pdfImportPreview: PdfImportPreview? = null,
    val isImportingPdf: Boolean = false,
    val pdfImportStatusText: String? = null,
    val pdfExportProgress: PdfExportProgress? = null,
    val completedPdfExportUri: String? = null,
    val statusMessage: String? = null,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val notebookRepository: NotebookRepository,
    private val pdfRepository: PdfRepository,
) : ViewModel() {

    private val _selectedSubjectId = MutableStateFlow<String?>(null)
    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            notebookRepository.ensureSeeded()
        }
        viewModelScope.launch {
            notebookRepository.observeSubjects().collectLatest { subjects ->
                _uiState.update { it.copy(subjects = subjects.toImmutableList()) }
            }
        }
        viewModelScope.launch {
            @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
            _selectedSubjectId.flatMapLatest { subjectId ->
                notebookRepository.observeNotebooks(subjectId)
            }.collectLatest { notebooks ->
                _uiState.update {
                    it.copy(
                        selectedSubjectId = _selectedSubjectId.value,
                        notebooks = notebooks.toImmutableList(),
                    )
                }
            }
        }
    }

    fun selectSubject(subjectId: String?) {
        _selectedSubjectId.value = subjectId
    }

    fun createQuickNote(onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val subjectId = _selectedSubjectId.value ?: SeedIds.SUBJECT_INBOX
            val subject = _uiState.value.subjects.firstOrNull { it.id == subjectId }
            val nb = notebookRepository.createNotebook(
                subjectId = subjectId,
                title = formatDefaultNoteTitle(Date()),
                paperType = PaperType.WARM_IVORY,
                template = subject?.defaultTemplate ?: TemplateType.GRID_5MM,
                mode = subject?.defaultMode ?: WorkspaceMode.STUDY,
                isQuickNote = true,
            )
            onCreated(nb.id)
        }
    }

    fun createNotebook(
        title: String,
        paperType: PaperType,
        template: TemplateType,
        mode: WorkspaceMode,
        onCreated: (String) -> Unit,
    ) {
        viewModelScope.launch {
            val subjectId = _selectedSubjectId.value ?: SeedIds.SUBJECT_INBOX
            val nb = notebookRepository.createNotebook(
                subjectId = subjectId,
                title = title,
                paperType = paperType,
                template = template,
                mode = mode,
                isQuickNote = false,
            )
            onCreated(nb.id)
        }
    }

    fun renameNotebook(notebookId: String, newTitle: String) {
        viewModelScope.launch { notebookRepository.renameNotebook(notebookId, newTitle) }
    }

    fun deleteNotebook(notebookId: String) {
        viewModelScope.launch { notebookRepository.deleteNotebook(notebookId) }
    }

    fun inspectPdfForImport(uriString: String) {
        viewModelScope.launch {
            val result = pdfRepository.inspectPdfUri(uriString)
            result.onSuccess { preview ->
                _uiState.update { it.copy(pdfImportPreview = preview) }
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: "Could not open PDF.") }
            }
        }
    }

    fun dismissPdfImportDialog() {
        _uiState.update {
            it.copy(
                pdfImportPreview = null,
                isImportingPdf = false,
                pdfImportStatusText = null,
            )
        }
    }

    fun confirmPdfImport(request: PdfImportRequest, onImported: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImportingPdf = true,
                    pdfImportStatusText = "Importing PDF…",
                )
            }
            val result = pdfRepository.importPdf(request) { status ->
                _uiState.update { it.copy(pdfImportStatusText = status) }
            }
            result.onSuccess { imported ->
                _uiState.update {
                    it.copy(
                        pdfImportPreview = null,
                        isImportingPdf = false,
                        pdfImportStatusText = null,
                    )
                }
                onImported(imported.notebookId)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isImportingPdf = false,
                        pdfImportStatusText = null,
                        statusMessage = err.message ?: "PDF import failed.",
                    )
                }
            }
        }
    }

    fun exportNotebookToPdf(notebookId: String, destinationUriString: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pdfExportProgress = PdfExportProgress(0, 1, "Preparing PDF export…"),
                    completedPdfExportUri = null,
                )
            }
            val result = pdfRepository.exportNotebookToPdf(
                notebookId = notebookId,
                destinationUriString = destinationUriString,
            ) { progress ->
                _uiState.update { it.copy(pdfExportProgress = progress) }
            }
            result.onSuccess { count ->
                _uiState.update {
                    it.copy(
                        pdfExportProgress = null,
                        completedPdfExportUri = destinationUriString,
                        statusMessage = "Exported $count pages as vector PDF",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        pdfExportProgress = null,
                        statusMessage = err.message ?: "PDF export failed.",
                    )
                }
            }
        }
    }

    fun dismissPdfExportCompleted() {
        _uiState.update { it.copy(completedPdfExportUri = null) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}

/**
 * Adaptive Library screen (DESIGN_SYSTEM §4.9).
 * 280 dp subjects pane + adaptive 3:4 notebook cover grid with 6 dp subject spine + single Quick Note FAB.
 */
@Composable
fun LibraryScreen(
    onOpenNotebook: (String) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalArchNoteColors.current
    val context = LocalContext.current
    val widthClass = currentWindowAdaptiveInfo().windowSizeClass.windowWidthSizeClass
    val showSidePane = widthClass != WindowWidthSizeClass.COMPACT

    var renamingNotebook by remember { mutableStateOf<Notebook?>(null) }
    var deletingNotebook by remember { mutableStateOf<Notebook?>(null) }
    var pendingExportNotebookId by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    val pdfImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.inspectPdfForImport(uri.toString())
        }
    }

    val pdfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        val nbId = pendingExportNotebookId
        pendingExportNotebookId = null
        if (uri != null && nbId != null) {
            viewModel.exportNotebookToPdf(nbId, uri.toString())
        }
    }

    val subjectsById = remember(state.subjects) { state.subjects.associateBy { it.id } }

    Scaffold(
        containerColor = colors.desk,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            // The ONLY FAB in ArchNote (DESIGN_SYSTEM §4.9)
            FloatingActionButton(
                onClick = { viewModel.createQuickNote(onOpenNotebook) },
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
                shape = RoundedCornerShape(ArchNoteRadius.radiusMd),
            ) {
                Icon(
                    imageVector = ArchNoteIcons.Add,
                    contentDescription = "New note",
                    modifier = Modifier.size(24.dp),
                )
            }
        },
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding(),
        ) {
            if (showSidePane) {
                SubjectsPane(
                    subjects = state.subjects,
                    selectedSubjectId = state.selectedSubjectId,
                    onSelectSubject = viewModel::selectSubject,
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier
                        .width(280.dp)
                        .fillMaxHeight()
                        .background(colors.surface)
                        .border(width = 1.dp, color = colors.outlineHairline),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = ArchNoteSpacing.space6, vertical = ArchNoteSpacing.space4),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val heading = state.selectedSubjectId?.let { subjectsById[it]?.name } ?: "All Notebooks"
                    Text(
                        text = heading,
                        style = ArchNoteTypography.titleLarge,
                        color = colors.onSurface,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { pdfImportLauncher.launch(arrayOf("application/pdf")) },
                            shape = RoundedCornerShape(ArchNoteRadius.radiusSm),
                        ) {
                            Icon(
                                imageVector = ArchNoteIcons.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Import PDF", style = ArchNoteTypography.labelMedium)
                        }
                        if (!showSidePane) {
                            IconButton(onClick = onOpenSettings) {
                                Icon(
                                    imageVector = ArchNoteIcons.Settings,
                                    contentDescription = "Settings",
                                    tint = colors.onSurface,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(ArchNoteSpacing.space4))

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 168.dp),
                    contentPadding = PaddingValues(bottom = 88.dp),
                    horizontalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space6),
                    verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space6),
                ) {
                    items(state.notebooks, key = { it.id }) { nb ->
                        val spineColor = Color(subjectsById[nb.subjectId]?.colorArgb ?: 0xFF33598C.toInt())
                        NotebookCoverCard(
                            notebook = nb,
                            spineColor = spineColor,
                            onClick = { onOpenNotebook(nb.id) },
                            onExportPdfClick = {
                                pendingExportNotebookId = nb.id
                                val safeName = nb.title
                                    .trim()
                                    .ifBlank { "ArchNote" }
                                    .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
                                pdfExportLauncher.launch("$safeName.pdf")
                            },
                            onDeleteClick = { deletingNotebook = nb },
                            onRenameClick = { renamingNotebook = nb },
                        )
                    }
                }
            }
        }
    }

    renamingNotebook?.let { nb ->
        var text by remember(nb.id) { mutableStateOf(nb.title) }
        AlertDialog(
            onDismissRequest = { renamingNotebook = null },
            title = { Text("Rename Notebook", style = ArchNoteTypography.titleMedium) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameNotebook(nb.id, text)
                        renamingNotebook = null
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingNotebook = null }) { Text("Cancel") }
            },
        )
    }

    deletingNotebook?.let { nb ->
        AlertDialog(
            onDismissRequest = { deletingNotebook = null },
            title = { Text("Delete Notebook", style = ArchNoteTypography.titleMedium) },
            text = { Text("Delete \"${nb.title}\" and all its pages? This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteNotebook(nb.id)
                        deletingNotebook = null
                    },
                ) { Text("Delete", color = colors.destructive) }
            },
            dismissButton = {
                TextButton(onClick = { deletingNotebook = null }) { Text("Cancel") }
            },
        )
    }

    state.pdfImportPreview?.let { preview ->
        PdfImportConfigDialog(
            preview = preview,
            subjects = state.subjects,
            initialSubjectId = state.selectedSubjectId,
            isImporting = state.isImportingPdf,
            importStatusText = state.pdfImportStatusText,
            onDismiss = viewModel::dismissPdfImportDialog,
            onConfirmImport = { request ->
                viewModel.confirmPdfImport(request, onImported = onOpenNotebook)
            },
        )
    }

    state.pdfExportProgress?.let { progress ->
        PdfExportProgressDialog(progress = progress)
    }

    state.completedPdfExportUri?.let { uriStr ->
        PdfExportCompletedDialog(
            exportedUriString = uriStr,
            context = context,
            onDismiss = viewModel::dismissPdfExportCompleted,
        )
    }
}

@Composable
private fun SubjectsPane(
    subjects: List<Subject>,
    selectedSubjectId: String?,
    onSelectSubject: (String?) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalArchNoteColors.current
    Column(
        modifier = modifier.padding(ArchNoteSpacing.space4),
        verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space1),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = ArchNoteSpacing.space3),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "ArchNote",
                style = ArchNoteTypography.titleLarge,
                color = colors.onSurface,
            )
            IconButton(onClick = onOpenSettings) {
                Icon(
                    imageVector = ArchNoteIcons.Settings,
                    contentDescription = "Settings",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        SubjectRow(
            name = "All Notebooks",
            dotColor = colors.primary,
            selected = selectedSubjectId == null,
            onClick = { onSelectSubject(null) },
        )

        Spacer(Modifier.height(ArchNoteSpacing.space2))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(subjects, key = { it.id }) { subject ->
                SubjectRow(
                    name = subject.name,
                    dotColor = Color(subject.colorArgb),
                    selected = selectedSubjectId == subject.id,
                    onClick = { onSelectSubject(subject.id) },
                )
            }
        }
    }
}

@Composable
private fun SubjectRow(
    name: String,
    dotColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(50))
                .background(dotColor),
        )
        Text(
            text = name,
            style = ArchNoteTypography.bodyMedium,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NotebookCoverCard(
    notebook: Notebook,
    spineColor: Color,
    onClick: () -> Unit,
    onExportPdfClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val paperBg = PaperPalettes.forPaper(notebook.paperType).background
    val cardTextColor = if (notebook.paperType == PaperType.SMART_DARK) Color(0xFFE6E4E1) else Color(0xFF1F1F22)
    val subTextColor = if (notebook.paperType == PaperType.SMART_DARK) Color(0xFFA3A1A8) else Color(0xFF5E5E66)
    val shape = RoundedCornerShape(ArchNoteRadius.radiusMd)
    val dateStr = remember(notebook.updatedAt) {
        SimpleDateFormat("dd MMM", Locale.ENGLISH).format(Date(notebook.updatedAt))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.75f) // 3:4 notebook cover (DESIGN_SYSTEM §4.9)
            .shadow(4.dp, shape)
            .clip(shape)
            .background(paperBg)
            .border(1.dp, colors.outlineHairline, shape)
            .clickable(onClick = onClick),
    ) {
        // 6 dp subject-color spine on leading edge
        Box(
            modifier = Modifier
                .width(6.dp)
                .fillMaxHeight()
                .background(spineColor),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(ArchNoteSpacing.space3),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = notebook.title,
                    style = ArchNoteTypography.titleMedium,
                    color = cardTextColor,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${notebook.workspaceMode.displayName} · ${notebook.defaultTemplate.displayName}",
                    style = ArchNoteTypography.labelSmall,
                    color = subTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = dateStr,
                    style = ArchNoteTypography.labelMedium,
                    color = subTextColor,
                )
                Row {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clickable(onClick = onExportPdfClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ArchNoteIcons.Download,
                            contentDescription = "Export PDF",
                            tint = subTextColor,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clickable(onClick = onRenameClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ArchNoteIcons.BallpointPen,
                            contentDescription = "Rename",
                            tint = subTextColor,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clickable(onClick = onDeleteClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ArchNoteIcons.Delete,
                            contentDescription = "Delete",
                            tint = subTextColor,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}
