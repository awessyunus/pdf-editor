package com.folioedit.app.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatAlignLeft
import androidx.compose.material.icons.automirrored.outlined.FormatAlignRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FormatAlignCenter
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.folioedit.app.model.AddedImageElement
import com.folioedit.app.model.AddedTextBox
import com.folioedit.app.model.AnnotationElement
import com.folioedit.app.model.AnnotationKind
import com.folioedit.app.model.EditorTool
import com.folioedit.app.model.FontFamilyOption
import com.folioedit.app.model.OpenDocumentInfo
import com.folioedit.app.model.SelectedElement
import com.folioedit.app.model.ShapeElement
import com.folioedit.app.model.ShapeKind
import com.folioedit.app.model.TextAlignmentOption
import com.folioedit.app.model.TextBlockEdit
import com.folioedit.app.model.TextStyleSpec
import com.folioedit.app.ui.components.ColorSwatchRow
import com.folioedit.app.ui.components.HairlineDivider
import com.folioedit.app.ui.components.MinimalSegmentedRow
import com.folioedit.app.ui.components.SectionLabel
import com.folioedit.app.ui.theme.EditorialHighlightColors
import com.folioedit.app.ui.theme.EditorialShapeColors
import com.folioedit.app.ui.theme.EditorialTextColors
import com.folioedit.app.ui.theme.LocalFolioWorkspacePalette
import com.folioedit.app.viewmodel.FolioEditUiState
import kotlin.math.roundToInt

@Composable
fun InspectorPanel(
    uiState: FolioEditUiState,
    onUpdateExistingText: (Int, String, String) -> Unit,
    onUpdateExistingTextStyle: (Int, String, (TextStyleSpec) -> TextStyleSpec) -> Unit,
    onRevertExistingText: (Int, String) -> Unit,
    onUpdateAddedTextBox: (Int, String, (AddedTextBox) -> AddedTextBox) -> Unit,
    onUpdateImage: (Int, String, (AddedImageElement) -> AddedImageElement) -> Unit,
    onUpdateShape: (Int, String, (ShapeElement) -> ShapeElement) -> Unit,
    onUpdateAnnotation: (Int, String, (AnnotationElement) -> AnnotationElement) -> Unit,
    onDeleteSelected: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selection = uiState.selectedElement
    val pageEdits = selection?.let { uiState.currentSnapshot.editsForPage(it.pageIndex) }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        val headerTitle = when (selection) {
            is SelectedElement.ExistingText -> "Edit PDF Text"
            is SelectedElement.NewTextBox -> "Text Box"
            is SelectedElement.Image -> "Image"
            is SelectedElement.Shape -> "Shape & Redaction"
            is SelectedElement.Annotation -> "Annotation"
            null -> "Inspector"
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SectionLabel(headerTitle)
        }
        HairlineDivider()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (selection) {
                is SelectedElement.ExistingText -> {
                    val edit = pageEdits?.textEdits?.get(selection.id)
                    if (edit != null) {
                        ExistingTextInspector(
                            edit = edit,
                            onTextChange = { onUpdateExistingText(selection.pageIndex, selection.id, it) },
                            onStyleChange = { transform ->
                                onUpdateExistingTextStyle(selection.pageIndex, selection.id, transform)
                            },
                            onRevert = { onRevertExistingText(selection.pageIndex, selection.id) }
                        )
                    }
                }

                is SelectedElement.NewTextBox -> {
                    val box = pageEdits?.addedTextBoxes?.firstOrNull { it.id == selection.id }
                    if (box != null) {
                        AddedTextBoxInspector(
                            box = box,
                            onUpdate = { transform ->
                                onUpdateAddedTextBox(selection.pageIndex, selection.id, transform)
                            },
                            onDelete = onDeleteSelected
                        )
                    }
                }

                is SelectedElement.Image -> {
                    val img = pageEdits?.addedImages?.firstOrNull { it.id == selection.id }
                    if (img != null) {
                        ImageInspector(
                            image = img,
                            onUpdate = { transform ->
                                onUpdateImage(selection.pageIndex, selection.id, transform)
                            },
                            onDelete = onDeleteSelected
                        )
                    }
                }

                is SelectedElement.Shape -> {
                    val shape = pageEdits?.shapes?.firstOrNull { it.id == selection.id }
                    if (shape != null) {
                        ShapeInspector(
                            shape = shape,
                            onUpdate = { transform ->
                                onUpdateShape(selection.pageIndex, selection.id, transform)
                            },
                            onDelete = onDeleteSelected
                        )
                    }
                }

                is SelectedElement.Annotation -> {
                    val ann = pageEdits?.annotations?.firstOrNull { it.id == selection.id }
                    if (ann != null) {
                        AnnotationInspector(
                            annotation = ann,
                            onUpdate = { transform ->
                                onUpdateAnnotation(selection.pageIndex, selection.id, transform)
                            },
                            onDelete = onDeleteSelected
                        )
                    }
                }

                null -> {
                    EmptySelectionOverview(
                        doc = uiState.openDocument,
                        activePageIndex = uiState.activePageIndex,
                        activeTool = uiState.activeTool,
                        detectedBlockCount = uiState.detectedBlocksByPage[uiState.activePageIndex]?.size ?: 0,
                        hasUnsavedEdits = uiState.hasUnsavedEdits
                    )
                }
            }
        }
    }
}

@Composable
private fun ExistingTextInspector(
    edit: TextBlockEdit,
    onTextChange: (String) -> Unit,
    onStyleChange: ((TextStyleSpec) -> TextStyleSpec) -> Unit,
    onRevert: () -> Unit
) {
    SectionLabel("Content")
    OutlinedTextField(
        value = edit.editedText,
        onValueChange = onTextChange,
        textStyle = MaterialTheme.typography.bodyMedium,
        minLines = 3,
        maxLines = 7,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    )

    TypographyControls(
        style = edit.style,
        onStyleChange = onStyleChange
    )

    HairlineDivider()

    OutlinedButton(
        onClick = onRevert,
        shape = RoundedCornerShape(9.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Revert to Original Text")
    }
}

@Composable
private fun AddedTextBoxInspector(
    box: AddedTextBox,
    onUpdate: ((AddedTextBox) -> AddedTextBox) -> Unit,
    onDelete: () -> Unit
) {
    SectionLabel("Text Box Content")
    OutlinedTextField(
        value = box.text,
        onValueChange = { text -> onUpdate { it.copy(text = text) } },
        textStyle = MaterialTheme.typography.bodyMedium,
        minLines = 2,
        maxLines = 6,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    )

    TypographyControls(
        style = box.style,
        onStyleChange = { transform -> onUpdate { it.copy(style = transform(it.style)) } }
    )

    HairlineDivider()
    DeleteElementButton(onDelete = onDelete)
}

@Composable
private fun TypographyControls(
    style: TextStyleSpec,
    onStyleChange: ((TextStyleSpec) -> TextStyleSpec) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionLabel("Typeface")
        MinimalSegmentedRow(
            options = FontFamilyOption.entries,
            selected = style.fontFamily,
            labelFor = { it.displayName },
            onSelect = { family -> onStyleChange { it.copy(fontFamily = family) } }
        )

        SectionLabel("Size & Style")
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        onStyleChange { it.copy(fontSizePt = (it.fontSizePt - 1f).coerceAtLeast(7f)) }
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Outlined.Remove, contentDescription = "Decrease font size", modifier = Modifier.size(16.dp))
                }
                Text(
                    text = "${style.fontSizePt.roundToInt()} pt",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                IconButton(
                    onClick = {
                        onStyleChange { it.copy(fontSizePt = (it.fontSizePt + 1f).coerceAtMost(64f)) }
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Increase font size", modifier = Modifier.size(16.dp))
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StyleToggleSquare(
                    icon = Icons.Outlined.FormatBold,
                    contentDescription = "Bold",
                    checked = style.isBold,
                    onClick = { onStyleChange { it.copy(isBold = !it.isBold) } }
                )
                StyleToggleSquare(
                    icon = Icons.Outlined.FormatItalic,
                    contentDescription = "Italic",
                    checked = style.isItalic,
                    onClick = { onStyleChange { it.copy(isItalic = !it.isItalic) } }
                )
            }
        }

        Slider(
            value = style.fontSizePt.coerceIn(7f, 48f),
            onValueChange = { v -> onStyleChange { it.copy(fontSizePt = v) } },
            valueRange = 7f..48f
        )

        SectionLabel("Alignment")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AlignmentToggle(
                icon = Icons.AutoMirrored.Outlined.FormatAlignLeft,
                label = "Left",
                selected = style.alignment == TextAlignmentOption.LEFT,
                onClick = { onStyleChange { it.copy(alignment = TextAlignmentOption.LEFT) } },
                modifier = Modifier.weight(1f)
            )
            AlignmentToggle(
                icon = Icons.Outlined.FormatAlignCenter,
                label = "Center",
                selected = style.alignment == TextAlignmentOption.CENTER,
                onClick = { onStyleChange { it.copy(alignment = TextAlignmentOption.CENTER) } },
                modifier = Modifier.weight(1f)
            )
            AlignmentToggle(
                icon = Icons.AutoMirrored.Outlined.FormatAlignRight,
                label = "Right",
                selected = style.alignment == TextAlignmentOption.RIGHT,
                onClick = { onStyleChange { it.copy(alignment = TextAlignmentOption.RIGHT) } },
                modifier = Modifier.weight(1f)
            )
        }

        SectionLabel("Ink Color")
        ColorSwatchRow(
            colorsArgb = EditorialTextColors,
            selectedArgb = style.colorArgb,
            onSelect = { argb -> onStyleChange { it.copy(colorArgb = argb) } }
        )
    }
}

@Composable
private fun ImageInspector(
    image: AddedImageElement,
    onUpdate: ((AddedImageElement) -> AddedImageElement) -> Unit,
    onDelete: () -> Unit
) {
    SectionLabel("Dimensions")
    Text(
        text = "${image.bounds.width.roundToInt()} × ${image.bounds.height.roundToInt()} pt",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface
    )

    SectionLabel("Opacity (${(image.opacity * 100).roundToInt()}%)")
    Slider(
        value = image.opacity,
        onValueChange = { v -> onUpdate { it.copy(opacity = v) } },
        valueRange = 0.2f..1f
    )

    Text(
        text = "Drag the image on the page to reposition, or drag its bottom-right handle to resize.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    HairlineDivider()
    DeleteElementButton(onDelete = onDelete)
}

@Composable
private fun ShapeInspector(
    shape: ShapeElement,
    onUpdate: ((ShapeElement) -> ShapeElement) -> Unit,
    onDelete: () -> Unit
) {
    SectionLabel("Box Style")
    MinimalSegmentedRow(
        options = ShapeKind.entries,
        selected = shape.kind,
        labelFor = { it.displayName },
        onSelect = { kind ->
            onUpdate {
                it.copy(
                    kind = kind,
                    fillArgb = if (kind == ShapeKind.REDACTION) 0xFF141517.toInt() else it.fillArgb
                )
            }
        }
    )

    if (shape.kind != ShapeKind.OUTLINE_BOX) {
        SectionLabel("Fill Color")
        ColorSwatchRow(
            colorsArgb = EditorialShapeColors,
            selectedArgb = shape.fillArgb,
            onSelect = { argb -> onUpdate { it.copy(fillArgb = argb) } }
        )
    }

    if (shape.kind != ShapeKind.REDACTION) {
        SectionLabel("Border Color")
        ColorSwatchRow(
            colorsArgb = EditorialTextColors,
            selectedArgb = shape.strokeArgb,
            onSelect = { argb -> onUpdate { it.copy(strokeArgb = argb) } }
        )
    }

    SectionLabel("Opacity (${(shape.opacity * 100).roundToInt()}%)")
    Slider(
        value = shape.opacity,
        onValueChange = { v -> onUpdate { it.copy(opacity = v) } },
        valueRange = 0.2f..1f
    )

    HairlineDivider()
    DeleteElementButton(onDelete = onDelete)
}

@Composable
private fun AnnotationInspector(
    annotation: AnnotationElement,
    onUpdate: ((AnnotationElement) -> AnnotationElement) -> Unit,
    onDelete: () -> Unit
) {
    SectionLabel("Annotation Type")
    MinimalSegmentedRow(
        options = AnnotationKind.entries,
        selected = annotation.kind,
        labelFor = { it.displayName },
        onSelect = { kind ->
            onUpdate {
                it.copy(
                    kind = kind,
                    opacity = if (kind == AnnotationKind.HIGHLIGHT) 0.42f else 0.92f
                )
            }
        }
    )

    SectionLabel("Color")
    ColorSwatchRow(
        colorsArgb = EditorialHighlightColors + listOf(0xFFC65D3B.toInt()),
        selectedArgb = annotation.colorArgb,
        onSelect = { argb -> onUpdate { it.copy(colorArgb = argb) } }
    )

    SectionLabel("Intensity (${(annotation.opacity * 100).roundToInt()}%)")
    Slider(
        value = annotation.opacity,
        onValueChange = { v -> onUpdate { it.copy(opacity = v) } },
        valueRange = 0.2f..1f
    )

    HairlineDivider()
    DeleteElementButton(onDelete = onDelete)
}

@Composable
private fun EmptySelectionOverview(
    doc: OpenDocumentInfo?,
    activePageIndex: Int,
    activeTool: EditorTool,
    detectedBlockCount: Int,
    hasUnsavedEdits: Boolean
) {
    val palette = LocalFolioWorkspacePalette.current
    val activePage = doc?.pages?.getOrNull(activePageIndex)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, palette.hairlineBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionLabel("Active Tool")
            Text(
                text = when (activeTool) {
                    EditorTool.HAND -> "Pan & Select"
                    EditorTool.EDIT_TEXT -> "Edit Existing Text ($detectedBlockCount blocks)"
                    EditorTool.ADD_TEXT -> "Add Text Box"
                    EditorTool.ADD_IMAGE -> "Insert Image"
                    EditorTool.REDACT_SHAPE -> "Redact / Shape Box"
                    EditorTool.HIGHLIGHT -> "Highlight"
                    EditorTool.UNDERLINE -> "Underline"
                },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = when (activeTool) {
                    EditorTool.HAND -> "Pinch to zoom, double-tap to zoom in, or tap any placed element to edit its properties."
                    EditorTool.EDIT_TEXT -> "Tap any dashed text block on the page to edit wording, font, size, color, and alignment directly in place."
                    EditorTool.ADD_TEXT -> "Tap anywhere on the page to insert a movable, resizable text box."
                    EditorTool.ADD_IMAGE -> "Choose an image from your tablet gallery to place and resize on the page."
                    EditorTool.REDACT_SHAPE -> "Tap anywhere on the page to place a redaction or callout box."
                    EditorTool.HIGHLIGHT -> "Tap anywhere on the page to add a translucent highlight strip."
                    EditorTool.UNDERLINE -> "Tap anywhere on the page to place a clean underline annotation."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (doc != null && activePage != null) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, palette.hairlineBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SectionLabel("Page Details")
                DetailRow("Page", "${activePageIndex + 1} of ${doc.pageCount}")
                DetailRow(
                    "Canvas",
                    "${activePage.visualWidthPt.roundToInt()} × ${activePage.visualHeightPt.roundToInt()} pt"
                )
                DetailRow("Status", if (hasUnsavedEdits) "Unsaved edits" else "Up to date")
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun StyleToggleSquare(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    checked: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalFolioWorkspacePalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (checked) MaterialTheme.colorScheme.primary else palette.hairlineBorder
        ),
        modifier = Modifier.size(34.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(7.dp)
        )
    }
}

@Composable
private fun AlignmentToggle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalFolioWorkspacePalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else palette.hairlineBorder
        ),
        modifier = modifier.height(34.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(16.dp),
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DeleteElementButton(onDelete: () -> Unit) {
    OutlinedButton(
        onClick = onDelete,
        shape = RoundedCornerShape(9.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.error
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Delete Element")
    }
}
