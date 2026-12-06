package com.archnote.feature.canvas

import androidx.compose.runtime.Composable
import com.archnote.core.designsystem.ArchNoteToolbarCustomizationDialog
import com.archnote.core.model.ToolbarCustomization

/**
 * Full Toolbar Customization modal for the Editor (delegates to shared [ArchNoteToolbarCustomizationDialog]
 * so `More (⋯) -> Toolbar Customization` and `Settings` share one single source of truth).
 */
@Composable
fun ToolbarCustomizationDialog(
    customization: ToolbarCustomization,
    onUpdateCustomization: (ToolbarCustomization) -> Unit,
    onResetToDefault: () -> Unit,
    onDismiss: () -> Unit,
) {
    ArchNoteToolbarCustomizationDialog(
        customization = customization,
        onUpdateCustomization = onUpdateCustomization,
        onResetToDefault = onResetToDefault,
        onDismiss = onDismiss,
    )
}
