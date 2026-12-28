package com.folioedit.app.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SaveAs
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewSidebar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folioedit.app.model.EditorTool
import com.folioedit.app.model.ThemeMode
import com.folioedit.app.model.WorkspaceMode
import com.folioedit.app.ui.components.HairlineDivider
import com.folioedit.app.ui.components.ThemeToggleButton
import com.folioedit.app.ui.theme.LocalFolioWorkspacePalette

@Composable
fun EditorTopBar(
    documentTitle: String,
    hasUnsavedEdits: Boolean,
    isExpandedWidth: Boolean,
    workspaceMode: WorkspaceMode,
    activeTool: EditorTool,
    canUndo: Boolean,
    canRedo: Boolean,
    themeMode: ThemeMode,
    isThumbnailRailVisible: Boolean,
    isInspectorPanelVisible: Boolean,
    onNavigateHome: () -> Unit,
    onToggleThumbnails: () -> Unit,
    onToggleInspector: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSelectTool: (EditorTool) -> Unit,
    onPickImage: () -> Unit,
    onSetWorkspaceMode: (WorkspaceMode) -> Unit,
    onToggleFocusMode: () -> Unit,
    onToggleTheme: () -> Unit,
    onSave: () -> Unit,
    onSaveAsCopy: () -> Unit
) {
    var saveMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
    ) {
        // Primary editorial header row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onNavigateHome) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back to Home",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            if (workspaceMode == WorkspaceMode.EDITOR) {
                IconButton(onClick = onToggleThumbnails) {
                    Icon(
                        imageVector = if (isExpandedWidth) Icons.Outlined.ViewSidebar else Icons.Outlined.Menu,
                        contentDescription = "Toggle page thumbnails",
                        tint = if (isExpandedWidth && isThumbnailRailVisible) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            // Document Title + Unsaved dot
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = documentTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (hasUnsavedEdits) {
                    Spacer(Modifier.width(7.dp))
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(99.dp))
                    )
                }
            }

            // Workspace Mode Switcher pills (Clean Draft / Page Organizer)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ModePillButton(
                    icon = Icons.AutoMirrored.Outlined.Article,
                    label = if (isExpandedWidth) "Clean Draft" else null,
                    selected = workspaceMode == WorkspaceMode.CLEAN_DRAFT,
                    onClick = {
                        onSetWorkspaceMode(
                            if (workspaceMode == WorkspaceMode.CLEAN_DRAFT) WorkspaceMode.EDITOR else WorkspaceMode.CLEAN_DRAFT
                        )
                    }
                )
                ModePillButton(
                    icon = Icons.Outlined.GridView,
                    label = if (isExpandedWidth) "Pages" else null,
                    selected = workspaceMode == WorkspaceMode.PAGE_ORGANIZER,
                    onClick = {
                        onSetWorkspaceMode(
                            if (workspaceMode == WorkspaceMode.PAGE_ORGANIZER) WorkspaceMode.EDITOR else WorkspaceMode.PAGE_ORGANIZER
                        )
                    }
                )
            }

            Spacer(Modifier.width(6.dp))

            // Undo / Redo (when in Editor mode)
            if (workspaceMode == WorkspaceMode.EDITOR) {
                IconButton(onClick = onUndo, enabled = canUndo) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Undo,
                        contentDescription = "Undo",
                        tint = if (canUndo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    )
                }
                IconButton(onClick = onRedo, enabled = canRedo) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Redo,
                        contentDescription = "Redo",
                        tint = if (canRedo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    )
                }
            }

            // Theme toggle directly accessible from top toolbar
            ThemeToggleButton(
                themeMode = themeMode,
                onToggle = onToggleTheme,
                showLabel = false
            )

            // Focus Mode toggle
            IconButton(onClick = onToggleFocusMode) {
                Icon(
                    imageVector = Icons.Outlined.CenterFocusWeak,
                    contentDescription = "Focus Mode",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Inspector toggle
            if (workspaceMode == WorkspaceMode.EDITOR) {
                IconButton(onClick = onToggleInspector) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = "Inspector",
                        tint = if (isExpandedWidth && isInspectorPanelVisible) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            // Save & Save As menu
            Box {
                if (isExpandedWidth) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            onClick = onSave,
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Save,
                                    contentDescription = "Save",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Save",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                        IconButton(onClick = { saveMenuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "More save options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    IconButton(onClick = { saveMenuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Outlined.Save,
                            contentDescription = "Save options",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                DropdownMenu(
                    expanded = saveMenuExpanded,
                    onDismissRequest = { saveMenuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Save Edits") },
                        leadingIcon = { Icon(Icons.Outlined.Save, contentDescription = null) },
                        onClick = {
                            saveMenuExpanded = false
                            onSave()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Save As Copy…") },
                        leadingIcon = { Icon(Icons.Outlined.SaveAs, contentDescription = null) },
                        onClick = {
                            saveMenuExpanded = false
                            onSaveAsCopy()
                        }
                    )
                }
            }
        }

        // Secondary compact tools bar when in PDF Editor mode
        if (workspaceMode == WorkspaceMode.EDITOR) {
            HairlineDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolChip(
                    icon = Icons.Outlined.PanTool,
                    label = "Pan & Select",
                    selected = activeTool == EditorTool.HAND,
                    onClick = { onSelectTool(EditorTool.HAND) }
                )
                ToolChip(
                    icon = Icons.Outlined.TextFields,
                    label = "Edit Text",
                    selected = activeTool == EditorTool.EDIT_TEXT,
                    onClick = { onSelectTool(EditorTool.EDIT_TEXT) }
                )
                ToolChip(
                    icon = Icons.Outlined.Title,
                    label = "Add Text",
                    selected = activeTool == EditorTool.ADD_TEXT,
                    onClick = { onSelectTool(EditorTool.ADD_TEXT) }
                )
                ToolChip(
                    icon = Icons.Outlined.AddPhotoAlternate,
                    label = "Image",
                    selected = activeTool == EditorTool.ADD_IMAGE,
                    onClick = onPickImage
                )
                ToolChip(
                    icon = Icons.Outlined.CropSquare,
                    label = "Redact / Box",
                    selected = activeTool == EditorTool.REDACT_SHAPE,
                    onClick = { onSelectTool(EditorTool.REDACT_SHAPE) }
                )
                ToolChip(
                    icon = Icons.Outlined.BorderColor,
                    label = "Highlight",
                    selected = activeTool == EditorTool.HIGHLIGHT,
                    onClick = { onSelectTool(EditorTool.HIGHLIGHT) }
                )
                ToolChip(
                    icon = Icons.Outlined.FormatUnderlined,
                    label = "Underline",
                    selected = activeTool == EditorTool.UNDERLINE,
                    onClick = { onSelectTool(EditorTool.UNDERLINE) }
                )
            }
        }

        HairlineDivider()
    }
}

@Composable
private fun ModePillButton(
    icon: ImageVector,
    label: String?,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalFolioWorkspacePalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else palette.hairlineBorder
        )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = if (label != null) 10.dp else 8.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label ?: "Workspace mode",
                modifier = Modifier.size(16.dp),
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (label != null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun ToolChip(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalFolioWorkspacePalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else palette.hairlineBorder
        )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(15.dp),
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
