package com.archnote.feature.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.archnote.core.domain.BackupRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import kotlin.math.roundToInt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.archnote.core.designsystem.ArchNoteIcons
import com.archnote.core.designsystem.ArchNoteRadius
import com.archnote.core.designsystem.ArchNoteSpacing
import com.archnote.core.designsystem.ArchNoteToolbarCustomizationDialog
import com.archnote.core.designsystem.ArchNoteTypography
import com.archnote.core.designsystem.LocalArchNoteColors
import com.archnote.core.domain.MathModelManager
import com.archnote.core.domain.SettingsRepository
import com.archnote.core.model.AppSettings
import com.archnote.core.model.DockAnchor
import com.archnote.core.model.EraserSize
import com.archnote.core.model.Handedness
import com.archnote.core.model.MathAngleMode
import com.archnote.core.model.MathAnswerInsertMode
import com.archnote.core.model.MathModelStatus
import com.archnote.core.model.PressureSensitivity
import com.archnote.core.model.ToolbarCustomization
import com.archnote.core.model.TriangleLabelOutputMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface BackupUiState {
    data object Idle : BackupUiState
    data class Working(val message: String) : BackupUiState
    data class ExportSuccess(val fileCount: Int, val totalBytes: Long) : BackupUiState
    data class RestoreSuccess(val fileCount: Int) : BackupUiState
    data class Error(val message: String) : BackupUiState
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val mathModelManager: MathModelManager,
    private val backupRepository: BackupRepository,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppSettings(),
    )

    val mathModelStatus: StateFlow<MathModelStatus> = mathModelManager.modelStatus

    private val _backupState = MutableStateFlow<BackupUiState>(BackupUiState.Idle)
    val backupState: StateFlow<BackupUiState> = _backupState.asStateFlow()

    init {
        viewModelScope.launch {
            mathModelManager.refreshModelStatus()
        }
    }

    fun setHandedness(handedness: Handedness) = viewModelScope.launch {
        settingsRepository.setHandedness(handedness)
    }

    fun setDockAnchor(anchor: DockAnchor) = viewModelScope.launch {
        settingsRepository.setDockAnchor(anchor)
    }

    fun setPaperFollowsSystemNight(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setPaperFollowsSystemNight(enabled)
    }

    fun setEraserSize(size: EraserSize) = viewModelScope.launch {
        settingsRepository.setEraserSize(size)
    }

    fun setScribbleToErase(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setScribbleToErase(enabled)
    }

    fun setHoldToShapeEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setHoldToShapeEnabled(enabled)
    }

    fun setMultiFingerTapUndoRedoEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setMultiFingerTapUndoRedoEnabled(enabled)
    }

    fun setTwoFingerPanInEditMode(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setTwoFingerPanInEditMode(enabled)
    }

    fun setAllowTwoFingerPanInWritingLock(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setAllowTwoFingerPanInWritingLock(enabled)
    }

    fun setAutoHideTopBarOnStylus(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setAutoHideTopBarOnStylus(enabled)
    }

    fun setPressureSensitivity(sensitivity: PressureSensitivity) = viewModelScope.launch {
        settingsRepository.setPressureSensitivity(sensitivity)
    }

    fun setStrokeStabilization(percent: Int) = viewModelScope.launch {
        settingsRepository.setStrokeStabilization(percent.coerceIn(0, 100))
    }

    fun setAutoMathSolverEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setAutoMathSolverEnabled(enabled)
    }

    fun setMathAngleMode(mode: MathAngleMode) = viewModelScope.launch {
        settingsRepository.setMathAngleMode(mode)
    }

    fun setMathAnswerInsertMode(mode: MathAnswerInsertMode) = viewModelScope.launch {
        settingsRepository.setMathAnswerInsertMode(mode)
    }

    fun setTriangleLabelOutputMode(mode: TriangleLabelOutputMode) = viewModelScope.launch {
        settingsRepository.setTriangleLabelOutputMode(mode)
    }

    fun setAlignObjectsEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setAlignObjectsEnabled(enabled)
    }

    fun setToolbarCustomization(customization: ToolbarCustomization) = viewModelScope.launch {
        settingsRepository.setToolbarCustomization(customization.normalize())
    }

    fun resetToolbarCustomization() = viewModelScope.launch {
        settingsRepository.setToolbarCustomization(ToolbarCustomization.default())
    }

    fun downloadMathModel() = viewModelScope.launch {
        mathModelManager.downloadModel()
    }

    fun defaultBackupFileName(): String = backupRepository.defaultBackupFileName()

    fun exportBackup(uriString: String) = viewModelScope.launch {
        _backupState.value = BackupUiState.Working("Preparing backup…")
        val result = backupRepository.exportBackup(uriString) { msg ->
            _backupState.value = BackupUiState.Working(msg)
        }
        _backupState.value = result.fold(
            onSuccess = { manifest ->
                BackupUiState.ExportSuccess(
                    fileCount = manifest.fileCount,
                    totalBytes = manifest.totalBytes,
                )
            },
            onFailure = { err ->
                BackupUiState.Error(err.message ?: "Backup export failed.")
            },
        )
    }

    fun restoreBackup(uriString: String) = viewModelScope.launch {
        _backupState.value = BackupUiState.Working("Validating archive…")
        val result = backupRepository.restoreBackup(uriString) { msg ->
            _backupState.value = BackupUiState.Working(msg)
        }
        _backupState.value = result.fold(
            onSuccess = { manifest ->
                BackupUiState.RestoreSuccess(fileCount = manifest.fileCount)
            },
            onFailure = { err ->
                BackupUiState.Error(err.message ?: "Restore failed. Your existing library is untouched.")
            },
        )
    }

    fun clearBackupStatus() {
        _backupState.value = BackupUiState.Idle
    }
}

/**
 * Minimal Phase 1 Settings screen (PROJECT_SPEC §7 Phase 1 item 12):
 * Handedness, Dock Anchor, Paper follows system night, Eraser size.
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.settings.collectAsStateWithLifecycle()
    val mathModelStatus by viewModel.mathModelStatus.collectAsStateWithLifecycle()
    val backupState by viewModel.backupState.collectAsStateWithLifecycle()
    val colors = LocalArchNoteColors.current
    val context = LocalContext.current

    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var showToolbarCustomization by remember { mutableStateOf(false) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackup(uri.toString())
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            pendingRestoreUri = uri
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.desk)
            .statusBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(ArchNoteSpacing.space6),
            verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space4),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space2),
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = ArchNoteIcons.Back,
                        contentDescription = "Back",
                        tint = colors.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text("Settings", style = ArchNoteTypography.titleLarge, color = colors.onSurface)
            }

            SettingsCard(title = "Writing Handedness") {
                SegmentedChoiceRow(
                    options = listOf(Handedness.RIGHT to "Right-Handed", Handedness.LEFT to "Left-Handed"),
                    selected = state.handedness,
                    onSelect = viewModel::setHandedness,
                )
            }

            SettingsCard(title = "Floating Pen Dock Position") {
                SegmentedChoiceRow(
                    options = listOf(
                        DockAnchor.BOTTOM to "Bottom",
                        DockAnchor.LEFT to "Left Edge",
                        DockAnchor.RIGHT to "Right Edge",
                    ),
                    selected = state.dockAnchor,
                    onSelect = viewModel::setDockAnchor,
                )
            }

            SettingsCard(title = "Default Stroke Eraser Size") {
                SegmentedChoiceRow(
                    options = EraserSize.entries.map { it to "${it.name.lowercase().replaceFirstChar { c -> c.uppercase() }} (${it.label})" },
                    selected = state.eraserSize,
                    onSelect = viewModel::setEraserSize,
                )
            }

            SettingsCard(title = "Stylus Pressure Sensitivity") {
                SegmentedChoiceRow(
                    options = PressureSensitivity.entries.map { it to it.label },
                    selected = state.pressureSensitivity,
                    onSelect = viewModel::setPressureSensitivity,
                )
            }

            SettingsCard(title = "Stroke Stabilization") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Smooth cursive curves",
                        style = ArchNoteTypography.bodyLarge,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "${state.strokeStabilization}%",
                        style = ArchNoteTypography.titleMedium,
                        color = colors.primary,
                    )
                }
                Slider(
                    value = state.strokeStabilization.coerceIn(0, 100).toFloat(),
                    onValueChange = { raw ->
                        val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(0, 100)
                        viewModel.setStrokeStabilization(snapped)
                    },
                    valueRange = 0f..100f,
                    steps = 19,
                )
                Text(
                    text = "Reduces micro-jitter on fast handwriting while keeping corners and lift-off tails crisp.",
                    style = ArchNoteTypography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }

            SettingsCard(title = "Gestures") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "2-Finger Pan & Zoom in Edit Mode",
                            style = ArchNoteTypography.bodyLarge,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "Use 2 fingers to glide and zoom while writing so a resting palm or wrist never shifts the page. Read-Only Mode always allows 1-finger scrolling.",
                            style = ArchNoteTypography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Switch(
                        checked = state.twoFingerPanInEditMode,
                        onCheckedChange = viewModel::setTwoFingerPanInEditMode,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Scribble to erase",
                            style = ArchNoteTypography.bodyLarge,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "Scribble back and forth over ink or shapes with the pen to erase them. Works fully offline.",
                            style = ArchNoteTypography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Switch(
                        checked = state.scribbleToEraseEnabled,
                        onCheckedChange = viewModel::setScribbleToErase,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hold-to-Shape Auto-Snap",
                            style = ArchNoteTypography.bodyLarge,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "Hold stylus still at the end of a larger stroke to snap lines, circles, triangles, and rectangles. Ignores tiny writing strokes.",
                            style = ArchNoteTypography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Switch(
                        checked = state.holdToShapeEnabled,
                        onCheckedChange = viewModel::setHoldToShapeEnabled,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Two/Three-Finger Tap Undo & Redo",
                            style = ArchNoteTypography.bodyLarge,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "Crisp 2-finger tap to Undo and 3-finger tap to Redo, with strict palm & stylus hover rejection.",
                            style = ArchNoteTypography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Switch(
                        checked = state.multiFingerTapUndoRedoEnabled,
                        onCheckedChange = viewModel::setMultiFingerTapUndoRedoEnabled,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Allow 2-Finger Pan & Zoom in Writing Lock",
                            style = ArchNoteTypography.bodyLarge,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "Keep off for a 100% frozen page in Writing Lock. When on, allows only palm-rejected 2-finger pinch/pan outside stylus hover and 1200 ms cooldown.",
                            style = ArchNoteTypography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Switch(
                        checked = state.allowTwoFingerPanInWritingLock,
                        onCheckedChange = viewModel::setAllowTwoFingerPanInWritingLock,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-hide Top Bar while writing with Stylus",
                            style = ArchNoteTypography.bodyLarge,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "Smoothly slides the Top Bar up during stylus writing strokes only (ignores palm and finger contact). Tap the top grab pill to bring it back.",
                            style = ArchNoteTypography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Switch(
                        checked = state.autoHideTopBarOnStylus,
                        onCheckedChange = viewModel::setAutoHideTopBarOnStylus,
                    )
                }
            }

            SettingsCard(title = "Eye-Comfort Paper") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Follow system dark theme at night",
                            style = ArchNoteTypography.bodyLarge,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "Displays Smart Dark Paper (#1A1B1E) with screen-only ink luminance inversion while preserving true ink colors.",
                            style = ArchNoteTypography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Switch(
                        checked = state.paperFollowsSystemNight,
                        onCheckedChange = viewModel::setPaperFollowsSystemNight,
                    )
                }
            }

            SettingsCard(title = "Offline Math Solver") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto '=' math solver",
                            style = ArchNoteTypography.bodyLarge,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "Automatically evaluate handwritten expressions ending with '=' in Engineering & Math Mode.",
                            style = ArchNoteTypography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Switch(
                        checked = state.autoMathSolverEnabled,
                        onCheckedChange = viewModel::setAutoMathSolverEnabled,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Handwritten Answer Insertion",
                        style = ArchNoteTypography.bodyLarge,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "Write answers directly beside '=' as erasable handwritten ink, or show a translucent preview you can tap to confirm.",
                        style = ArchNoteTypography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    SegmentedChoiceRow(
                        options = listOf(
                            MathAnswerInsertMode.INSERT_AUTOMATICALLY to "Insert Automatically",
                            MathAnswerInsertMode.SUGGEST_PREVIEW to "Suggest Preview",
                        ),
                        selected = state.mathAnswerInsertMode,
                        onSelect = viewModel::setMathAnswerInsertMode,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Trigonometry Angle Mode",
                        style = ArchNoteTypography.bodyLarge,
                        color = colors.onSurface,
                    )
                    SegmentedChoiceRow(
                        options = listOf(
                            MathAngleMode.DEG to "DEG (Degrees)",
                            MathAngleMode.RAD to "RAD (Radians)",
                        ),
                        selected = state.mathAngleMode,
                        onSelect = viewModel::setMathAngleMode,
                    )
                }

                val modelStatusLabel = when (mathModelStatus) {
                    MathModelStatus.NotDownloaded -> "Not Downloaded"
                    MathModelStatus.Downloading -> "Downloading..."
                    MathModelStatus.Ready -> "Ready"
                    is MathModelStatus.Error -> (mathModelStatus as MathModelStatus.Error).message
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Offline Math & Handwriting Model",
                            style = ArchNoteTypography.bodyLarge,
                            color = colors.onSurface,
                        )
                        Text(
                            text = modelStatusLabel,
                            style = ArchNoteTypography.bodyMedium,
                            color = if (mathModelStatus == MathModelStatus.Ready) colors.primary else colors.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    val isDownloading = mathModelStatus == MathModelStatus.Downloading
                    val isReady = mathModelStatus == MathModelStatus.Ready
                    val btnShape = RoundedCornerShape(ArchNoteRadius.radiusSm)
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(btnShape)
                            .background(if (isDownloading || isReady) colors.desk else colors.primaryContainer)
                            .border(
                                width = 1.dp,
                                color = if (isDownloading || isReady) colors.outlineHairline else colors.primary,
                                shape = btnShape,
                            )
                            .clickable(enabled = !isDownloading) { viewModel.downloadMathModel() }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = when {
                                isDownloading -> "Downloading..."
                                isReady -> "Redownload"
                                mathModelStatus is MathModelStatus.Error -> "Retry"
                                else -> "Download"
                            },
                            style = ArchNoteTypography.labelMedium,
                            color = when {
                                isDownloading -> colors.onSurfaceVariant
                                isReady -> colors.onSurface
                                else -> colors.onPrimaryContainer
                            },
                        )
                    }
                }
            }

            SettingsCard(title = "Engineering Tools") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Force & Triangle Diagram Labels",
                        style = ArchNoteTypography.bodyLarge,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "Choose whether solved values appear directly along the diagram edges, in a separate text box, or both.",
                        style = ArchNoteTypography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    SegmentedChoiceRow(
                        options = listOf(
                            TriangleLabelOutputMode.ON_TRIANGLE to "On Triangle",
                            TriangleLabelOutputMode.SEPARATE_TEXT to "Separate Text",
                            TriangleLabelOutputMode.BOTH to "Both",
                        ),
                        selected = state.triangleLabelOutputMode,
                        onSelect = viewModel::setTriangleLabelOutputMode,
                    )
                }
            }

            SettingsCard(title = "Backup & Restore (100% Offline)") {
                val isBusy = backupState is BackupUiState.Working
                val lastBackupText = remember(state.lastBackupAtEpochMs) {
                    if (state.lastBackupAtEpochMs > 0L) {
                        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.getDefault())
                            .withZone(ZoneId.systemDefault())
                        "Last backup: ${fmt.format(Instant.ofEpochMilli(state.lastBackupAtEpochMs))}"
                    } else {
                        "No local backup created yet."
                    }
                }
                Text(
                    text = "Export all notebooks, pages, ink strokes, and local media into a single .archnote.zip archive using Android Storage Access Framework — zero cloud dependencies.",
                    style = ArchNoteTypography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                Text(
                    text = lastBackupText,
                    style = ArchNoteTypography.labelMedium,
                    color = colors.onSurface,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val btnShape = RoundedCornerShape(ArchNoteRadius.radiusSm)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(btnShape)
                            .background(if (isBusy) colors.desk else colors.primaryContainer)
                            .border(
                                width = 1.dp,
                                color = if (isBusy) colors.outlineHairline else colors.primary,
                                shape = btnShape,
                            )
                            .clickable(enabled = !isBusy) {
                                exportBackupLauncher.launch(viewModel.defaultBackupFileName())
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Export .archnote.zip",
                            style = ArchNoteTypography.labelMedium,
                            color = if (isBusy) colors.onSurfaceVariant else colors.onPrimaryContainer,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(btnShape)
                            .background(colors.desk)
                            .border(1.dp, colors.outlineHairline, btnShape)
                            .clickable(enabled = !isBusy) {
                                restoreBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Restore from .archnote.zip",
                            style = ArchNoteTypography.labelMedium,
                            color = if (isBusy) colors.onSurfaceVariant else colors.onSurface,
                        )
                    }
                }

                when (val bState = backupState) {
                    BackupUiState.Idle -> Unit
                    is BackupUiState.Working -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = colors.primary,
                            )
                            Text(
                                text = bState.message,
                                style = ArchNoteTypography.bodyMedium,
                                color = colors.onSurface,
                            )
                        }
                    }
                    is BackupUiState.ExportSuccess -> {
                        val kb = (bState.totalBytes / 1024L).coerceAtLeast(1L)
                        Text(
                            text = "Backup exported cleanly (${bState.fileCount} files, $kb KB).",
                            style = ArchNoteTypography.bodyMedium,
                            color = colors.primary,
                        )
                    }
                    is BackupUiState.RestoreSuccess -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Backup restored cleanly (${bState.fileCount} files). Reload ArchNote to load your restored library.",
                                style = ArchNoteTypography.bodyMedium,
                                color = colors.primary,
                            )
                            val reloadShape = RoundedCornerShape(ArchNoteRadius.radiusSm)
                            Box(
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(reloadShape)
                                    .background(colors.primary)
                                    .clickable {
                                        val launchIntent = context.packageManager
                                            .getLaunchIntentForPackage(context.packageName)
                                            ?.apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                            }
                                        if (launchIntent != null) {
                                            context.startActivity(launchIntent)
                                            Runtime.getRuntime().exit(0)
                                        } else {
                                            onBack()
                                        }
                                    }
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Reload Library Now",
                                    style = ArchNoteTypography.labelMedium,
                                    color = colors.onPrimary,
                                )
                            }
                        }
                    }
                    is BackupUiState.Error -> {
                        Text(
                            text = bState.message,
                            style = ArchNoteTypography.bodyMedium,
                            color = colors.destructive,
                        )
                    }
                }
            }

            SettingsCard(title = "Toolbar & Object Alignment") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Align Objects", style = ArchNoteTypography.bodyMedium, color = colors.onSurface)
                        Text(
                            text = "Magnetic edge & center alignment guides while dragging objects",
                            style = ArchNoteTypography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.alignObjectsEnabled,
                        onCheckedChange = viewModel::setAlignObjectsEnabled,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(ArchNoteRadius.radiusSm))
                        .background(colors.desk.copy(alpha = 0.6f))
                        .border(1.dp, colors.outlineHairline, RoundedCornerShape(ArchNoteRadius.radiusSm))
                        .clickable { showToolbarCustomization = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Toolbar Customization", style = ArchNoteTypography.bodyMedium, color = colors.onSurface)
                        Text(
                            text = "${state.toolbarCustomization.visibleCount()} tools visible on floating dock",
                            style = ArchNoteTypography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = ArchNoteIcons.ChevronRight,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        if (showToolbarCustomization) {
            ArchNoteToolbarCustomizationDialog(
                customization = state.toolbarCustomization,
                onUpdateCustomization = viewModel::setToolbarCustomization,
                onResetToDefault = viewModel::resetToolbarCustomization,
                onDismiss = { showToolbarCustomization = false },
            )
        }

        // Destructive Confirmation Dialog before restoring backup (DESIGN_SYSTEM Law L-3)
        val pendingUri = pendingRestoreUri
        if (pendingUri != null) {
            AlertDialog(
                onDismissRequest = { pendingRestoreUri = null },
                title = { Text("Restore Backup?") },
                text = {
                    Text(
                        "Restoring this .archnote.zip archive will replace your current notebooks and local media. " +
                            "The archive and checksums are validated first, and a rollback copy is kept safely if anything fails.",
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pendingRestoreUri = null
                            viewModel.restoreBackup(pendingUri.toString())
                        },
                    ) {
                        Text("Restore", color = colors.destructive)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingRestoreUri = null }) {
                        Text("Cancel")
                    }
                },
            )
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val shape = RoundedCornerShape(ArchNoteRadius.radiusMd)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.outlineHairline, shape)
            .padding(ArchNoteSpacing.space4),
        verticalArrangement = Arrangement.spacedBy(ArchNoteSpacing.space3),
    ) {
        Text(title, style = ArchNoteTypography.titleMedium, color = colors.onSurface)
        content()
    }
}

@Composable
private fun <T> SegmentedChoiceRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val colors = LocalArchNoteColors.current
    val trackShape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(trackShape)
            .background(colors.surfaceRecessed)
            .border(1.dp, colors.outlineHairline, trackShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            val shape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(shape)
                    .background(if (isSelected) colors.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                    .border(
                        width = if (isSelected) 1.dp else 0.dp,
                        color = if (isSelected) colors.primary.copy(alpha = 0.55f) else androidx.compose.ui.graphics.Color.Transparent,
                        shape = shape,
                    )
                    .clickable { onSelect(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = ArchNoteTypography.labelMedium,
                    color = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                )
            }
        }
    }
}
