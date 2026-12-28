package com.folioedit.app.ui.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folioedit.app.model.AddedImageElement
import com.folioedit.app.model.AnnotationKind
import com.folioedit.app.model.DetectedTextBlock
import com.folioedit.app.model.EditorTool
import com.folioedit.app.model.PdfFontMetadata
import com.folioedit.app.model.PdfVisualRect
import com.folioedit.app.model.SelectedElement
import com.folioedit.app.model.ShapeKind
import com.folioedit.app.model.TextAlignmentOption
import com.folioedit.app.model.TextStyleSpec
import com.folioedit.app.pdf.AutoFontResolver
import com.folioedit.app.ui.theme.LocalFolioWorkspacePalette
import com.folioedit.app.viewmodel.FolioEditUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun PdfCanvasView(
    uiState: FolioEditUiState,
    isCompactOrMedium: Boolean,
    renderPage: suspend (pageIndex: Int, targetLongEdgePx: Int) -> Bitmap?,
    resolveComposeFont: (PdfFontMetadata?, String, TextStyleSpec) -> AutoFontResolver.ResolvedComposeFont,
    onViewportChange: (zoom: Float, panX: Float, panY: Float) -> Unit,
    onResetViewport: () -> Unit,
    onZoomBy: (Float) -> Unit,
    onSelectPage: (Int) -> Unit,
    onSelectExistingTextBlock: (DetectedTextBlock, Boolean) -> Unit,
    onUpdateExistingText: (Int, String, String) -> Unit,
    onUpdateAddedTextBoxText: (Int, String, String) -> Unit,
    onAddTextBoxAt: (Int, Float, Float) -> Unit,
    onAddShapeAt: (Int, Float, Float) -> Unit,
    onAddAnnotationAt: (Int, Float, Float, AnnotationKind) -> Unit,
    onSelectElement: (SelectedElement?, Boolean) -> Unit,
    onFinishInlineEditing: () -> Unit,
    onBeginBoundsDrag: () -> Unit,
    onUpdateBoundsLive: (SelectedElement, PdfVisualRect) -> Unit,
    onDeleteSelected: () -> Unit,
    onOpenPortraitInspector: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalFolioWorkspacePalette.current
    val doc = uiState.openDocument ?: return
    val pageIndex = uiState.activePageIndex
    val pageMeta = doc.pages.getOrNull(pageIndex) ?: return
    val pageEdits = uiState.currentSnapshot.editsForPage(pageIndex)
    val detectedBlocks = uiState.detectedBlocksByPage[pageIndex].orEmpty()

    val currentZoom by rememberUpdatedState(uiState.zoom)
    val currentPanX by rememberUpdatedState(uiState.panX)
    val currentPanY by rememberUpdatedState(uiState.panY)
    val currentTool by rememberUpdatedState(uiState.activeTool)

    val targetDpiEdge = if (uiState.zoom > 1.85f) 2800 else 2048
    val pageBitmap by produceState<Bitmap?>(
        initialValue = null,
        key1 = doc.revision,
        key2 = pageIndex,
        key3 = targetDpiEdge
    ) {
        value = renderPage(pageIndex, targetDpiEdge)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvasSurround)
            .pointerInput(doc.revision, pageIndex) {
                detectTransformGestures { _, pan, zoomChange, _ ->
                    val nextZoom = (currentZoom * zoomChange).coerceIn(0.6f, 4.5f)
                    val maxPanX = size.width * 0.75f * nextZoom
                    val maxPanY = size.height * 0.75f * nextZoom
                    val nextPanX = if (nextZoom <= 1.0f) 0f else (currentPanX + pan.x).coerceIn(-maxPanX, maxPanX)
                    val nextPanY = if (nextZoom <= 1.0f) 0f else (currentPanY + pan.y).coerceIn(-maxPanY, maxPanY)
                    onViewportChange(nextZoom, nextPanX, nextPanY)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val padPx = with(density) { (if (uiState.isFocusMode) 18.dp else 32.dp).toPx() }
        val availW = (constraints.maxWidth - padPx * 2f).coerceAtLeast(160f)
        val availH = (constraints.maxHeight - padPx * 2f).coerceAtLeast(160f)

        val pageAspect = pageMeta.visualWidthPt / pageMeta.visualHeightPt.coerceAtLeast(1f)
        val (basePageW, basePageH) = if (availW / availH > pageAspect) {
            val h = availH
            (h * pageAspect) to h
        } else {
            val w = availW
            w to (w / pageAspect)
        }

        val pointsToBasePx = basePageW / pageMeta.visualWidthPt.coerceAtLeast(1f)
        val basePageWDp = with(density) { basePageW.toDp() }
        val basePageHDp = with(density) { basePageH.toDp() }

        Box(
            modifier = Modifier
                .size(basePageWDp, basePageHDp)
                .graphicsLayer {
                    scaleX = uiState.zoom
                    scaleY = uiState.zoom
                    translationX = uiState.panX
                    translationY = uiState.panY
                }
                .shadow(
                    elevation = 10.dp,
                    shape = RoundedCornerShape(3.dp),
                    ambientColor = Color.Black.copy(alpha = 0.22f),
                    spotColor = Color.Black.copy(alpha = 0.28f)
                )
                .background(Color.White, RoundedCornerShape(3.dp))
                .border(1.dp, palette.pageBorder, RoundedCornerShape(3.dp))
                .pointerInput(doc.revision, pageIndex, pointsToBasePx, detectedBlocks) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (currentZoom > 1.35f) {
                                onResetViewport()
                            } else {
                                onViewportChange(2.0f, 0f, 0f)
                            }
                        },
                        onTap = { tapOffset ->
                            val pdfX = tapOffset.x / pointsToBasePx
                            val pdfY = tapOffset.y / pointsToBasePx
                            when (currentTool) {
                                EditorTool.EDIT_TEXT -> {
                                    val hit = detectedBlocks.firstOrNull { block ->
                                        block.bounds.contains(pdfX, pdfY, padding = 6f)
                                    }
                                    if (hit != null) {
                                        onSelectExistingTextBlock(hit, true)
                                    } else {
                                        onSelectElement(null, false)
                                    }
                                }

                                EditorTool.ADD_TEXT -> onAddTextBoxAt(pageIndex, pdfX, pdfY)
                                EditorTool.REDACT_SHAPE -> onAddShapeAt(pageIndex, pdfX, pdfY)
                                EditorTool.HIGHLIGHT -> onAddAnnotationAt(pageIndex, pdfX, pdfY, AnnotationKind.HIGHLIGHT)
                                EditorTool.UNDERLINE -> onAddAnnotationAt(pageIndex, pdfX, pdfY, AnnotationKind.UNDERLINE)
                                EditorTool.HAND, EditorTool.ADD_IMAGE -> onSelectElement(null, false)
                            }
                        }
                    )
                }
        ) {
            // 1. Rendered crisp PDF page bitmap
            val bmp = pageBitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "PDF Page ${pageIndex + 1}",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(28.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // 2. Subtle dashed outlines over detected text blocks when Edit Text mode is active
            if (uiState.activeTool == EditorTool.EDIT_TEXT && detectedBlocks.isNotEmpty()) {
                val dashColor = palette.dashedTextOutline
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                    for (block in detectedBlocks) {
                        val isEdited = pageEdits.textEdits.containsKey(block.id)
                        val isSelected = uiState.selectedElement == SelectedElement.ExistingText(pageIndex, block.id)
                        val r = block.bounds
                        val left = r.left * pointsToBasePx
                        val top = r.top * pointsToBasePx
                        val w = r.width * pointsToBasePx
                        val h = r.height * pointsToBasePx
                        if (!isSelected) {
                            drawRect(
                                color = if (isEdited) dashColor.copy(alpha = 0.08f) else dashColor.copy(alpha = 0.045f),
                                topLeft = Offset(left, top),
                                size = Size(w, h)
                            )
                            drawRect(
                                color = dashColor.copy(alpha = if (isEdited) 0.7f else 0.45f),
                                topLeft = Offset(left, top),
                                size = Size(w, h),
                                style = Stroke(width = 1.25f, pathEffect = dashEffect)
                            )
                        }
                    }
                }
            }

            // 3. Highlight & Underline Annotations
            for (annotation in pageEdits.annotations) {
                val selectionKey = SelectedElement.Annotation(pageIndex, annotation.id)
                val isSelected = uiState.selectedElement == selectionKey
                EditableOverlayFrame(
                    bounds = annotation.bounds,
                    pointsToBasePx = pointsToBasePx,
                    isSelected = isSelected,
                    accentColor = palette.selectionAccent,
                    onTap = { onSelectElement(selectionKey, false) },
                    onBeginDrag = {
                        onSelectElement(selectionKey, false)
                        onBeginBoundsDrag()
                    },
                    onUpdateBounds = { onUpdateBoundsLive(selectionKey, it) },
                    onDelete = onDeleteSelected
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .let { mod ->
                                if (annotation.kind == AnnotationKind.HIGHLIGHT) {
                                    mod.background(Color(annotation.colorArgb).copy(alpha = annotation.opacity))
                                } else {
                                    mod
                                }
                            }
                    ) {
                        if (annotation.kind == AnnotationKind.UNDERLINE) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxSize()
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    drawLine(
                                        color = Color(annotation.colorArgb).copy(alpha = annotation.opacity),
                                        start = Offset(0f, size.height - 2f),
                                        end = Offset(size.width, size.height - 2f),
                                        strokeWidth = (2.2f * pointsToBasePx).coerceAtLeast(2f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Inserted Images
            for (imageEl in pageEdits.addedImages) {
                val selectionKey = SelectedElement.Image(pageIndex, imageEl.id)
                val isSelected = uiState.selectedElement == selectionKey
                InsertedImageOverlay(
                    imageEl = imageEl,
                    pointsToBasePx = pointsToBasePx,
                    isSelected = isSelected,
                    accentColor = palette.selectionAccent,
                    onTap = { onSelectElement(selectionKey, false) },
                    onBeginDrag = {
                        onSelectElement(selectionKey, false)
                        onBeginBoundsDrag()
                    },
                    onUpdateBounds = { onUpdateBoundsLive(selectionKey, it) },
                    onDelete = onDeleteSelected
                )
            }

            // 5. Shapes & Redaction Boxes
            for (shape in pageEdits.shapes) {
                val selectionKey = SelectedElement.Shape(pageIndex, shape.id)
                val isSelected = uiState.selectedElement == selectionKey
                EditableOverlayFrame(
                    bounds = shape.bounds,
                    pointsToBasePx = pointsToBasePx,
                    isSelected = isSelected,
                    accentColor = palette.selectionAccent,
                    onTap = { onSelectElement(selectionKey, false) },
                    onBeginDrag = {
                        onSelectElement(selectionKey, false)
                        onBeginBoundsDrag()
                    },
                    onUpdateBounds = { onUpdateBoundsLive(selectionKey, it) },
                    onDelete = onDeleteSelected
                ) {
                    val fillColor = when (shape.kind) {
                        ShapeKind.REDACTION, ShapeKind.FILLED_BOX -> Color(shape.fillArgb).copy(alpha = shape.opacity)
                        ShapeKind.OUTLINE_BOX -> Color.Transparent
                    }
                    val borderStroke = when (shape.kind) {
                        ShapeKind.REDACTION -> null
                        ShapeKind.FILLED_BOX, ShapeKind.OUTLINE_BOX -> BorderStroke(
                            width = (shape.strokeWidthPt * pointsToBasePx / density.density).coerceAtLeast(1f).dp,
                            color = Color(shape.strokeArgb).copy(alpha = shape.opacity)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(fillColor)
                            .let { m -> if (borderStroke != null) m.border(borderStroke) else m }
                    )
                }
            }

            // 6. Edited Existing PDF Text Blocks (tightened glyph mask + auto-matched live font)
            for (edit in pageEdits.textEdits.values) {
                val selectionKey = SelectedElement.ExistingText(pageIndex, edit.blockId)
                val isSelected = uiState.selectedElement == selectionKey
                val isInlineEditing = uiState.inlineEditingElementId == edit.blockId

                // Tightened background mask matching exact glyph ascent/descent bounds
                val maskRect = edit.tightMaskBounds
                val maskLeftPx = (maskRect.left * pointsToBasePx).roundToInt()
                val maskTopPx = (maskRect.top * pointsToBasePx).roundToInt()
                val maskWDp = with(density) { (maskRect.width * pointsToBasePx).toDp() }
                val maskHDp = with(density) { (maskRect.height * pointsToBasePx).toDp() }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(maskLeftPx, maskTopPx) }
                        .size(maskWDp, maskHDp)
                        .background(Color(edit.sampledBackgroundArgb))
                )

                val resolvedFont = remember(
                    edit.originalTypography.rawPdfFontName,
                    edit.originalTypography.extractedEmbeddedTtfPath,
                    edit.editedText,
                    edit.style
                ) {
                    resolveComposeFont(edit.originalTypography, edit.editedText, edit.style)
                }

                val sizeRatio = (edit.style.fontSizePt / edit.originalTypography.renderedFontSizePt.coerceAtLeast(4f))
                    .coerceIn(0.4f, 4f)
                val lineHeightPt = (edit.originalTypography.lineSpacingPt * sizeRatio)
                    .coerceAtLeast(edit.style.fontSizePt * 1.12f)

                EditableOverlayFrame(
                    bounds = edit.editedBounds,
                    pointsToBasePx = pointsToBasePx,
                    isSelected = isSelected,
                    accentColor = palette.selectionAccent,
                    allowDrag = !isInlineEditing,
                    onTap = { onSelectElement(selectionKey, true) },
                    onBeginDrag = {
                        onSelectElement(selectionKey, false)
                        onBeginBoundsDrag()
                    },
                    onUpdateBounds = { onUpdateBoundsLive(selectionKey, it) },
                    onDelete = onDeleteSelected,
                    extraActionIcon = if (isInlineEditing) Icons.Outlined.Check else Icons.Outlined.Edit,
                    onExtraAction = {
                        if (isInlineEditing) onFinishInlineEditing()
                        else onSelectElement(selectionKey, true)
                    }
                ) {
                    InlineStyledTextContent(
                        text = edit.editedText,
                        style = edit.style,
                        resolvedFont = resolvedFont,
                        lineHeightPt = lineHeightPt,
                        pointsToBasePx = pointsToBasePx,
                        isInlineEditing = isInlineEditing,
                        onTextChange = { onUpdateExistingText(pageIndex, edit.blockId, it) }
                    )
                }
            }

            // 7. Newly Added Movable, Resizable Text Boxes
            for (textBox in pageEdits.addedTextBoxes) {
                val selectionKey = SelectedElement.NewTextBox(pageIndex, textBox.id)
                val isSelected = uiState.selectedElement == selectionKey
                val isInlineEditing = uiState.inlineEditingElementId == textBox.id

                val resolvedFont = remember(textBox.text, textBox.style) {
                    resolveComposeFont(null, textBox.text, textBox.style)
                }

                EditableOverlayFrame(
                    bounds = textBox.bounds,
                    pointsToBasePx = pointsToBasePx,
                    isSelected = isSelected,
                    accentColor = palette.selectionAccent,
                    allowDrag = !isInlineEditing,
                    onTap = { onSelectElement(selectionKey, isSelected) },
                    onBeginDrag = {
                        onSelectElement(selectionKey, false)
                        onBeginBoundsDrag()
                    },
                    onUpdateBounds = { onUpdateBoundsLive(selectionKey, it) },
                    onDelete = onDeleteSelected,
                    extraActionIcon = if (isInlineEditing) Icons.Outlined.Check else Icons.Outlined.Edit,
                    onExtraAction = {
                        if (isInlineEditing) onFinishInlineEditing()
                        else onSelectElement(selectionKey, true)
                    }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .let { m ->
                                val bg = textBox.backgroundArgb
                                if (bg != null) m.background(Color(bg)) else m
                            }
                            .padding(horizontal = 3.dp, vertical = 2.dp)
                    ) {
                        InlineStyledTextContent(
                            text = textBox.text,
                            style = textBox.style,
                            resolvedFont = resolvedFont,
                            lineHeightPt = textBox.style.fontSizePt * 1.28f,
                            pointsToBasePx = pointsToBasePx,
                            isInlineEditing = isInlineEditing,
                            onTextChange = { onUpdateAddedTextBoxText(pageIndex, textBox.id, it) }
                        )
                    }
                }
            }
        }

        if (uiState.isExtractingTextBlocks) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                shadowElevation = 3.dp,
                border = BorderStroke(1.dp, palette.hairlineBorder),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Detecting PDF typography & blocks…", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        if (isCompactOrMedium && uiState.selectedElement != null && !uiState.isFocusMode) {
            Surface(
                onClick = onOpenPortraitInspector,
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = "Format selected",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Format",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }

        if (!uiState.isFocusMode) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                shadowElevation = 4.dp,
                border = BorderStroke(1.dp, palette.hairlineBorder),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    IconButton(
                        onClick = { onSelectPage(pageIndex - 1) },
                        enabled = pageIndex > 0,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Outlined.ChevronLeft,
                            contentDescription = "Previous page",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = "${pageIndex + 1} / ${doc.pageCount}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                    IconButton(
                        onClick = { onSelectPage(pageIndex + 1) },
                        enabled = pageIndex < doc.pageCount - 1,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Outlined.ChevronRight,
                            contentDescription = "Next page",
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .size(width = 1.dp, height = 18.dp)
                            .background(palette.hairlineBorder)
                    )

                    IconButton(
                        onClick = { onZoomBy(0.85f) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Remove,
                            contentDescription = "Zoom out",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = "${(uiState.zoom * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onResetViewport() }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                    IconButton(
                        onClick = { onZoomBy(1.18f) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Add,
                            contentDescription = "Zoom in",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineStyledTextContent(
    text: String,
    style: TextStyleSpec,
    resolvedFont: AutoFontResolver.ResolvedComposeFont,
    lineHeightPt: Float,
    pointsToBasePx: Float,
    isInlineEditing: Boolean,
    onTextChange: (String) -> Unit
) {
    val density = LocalDensity.current
    val scaledSp = ((style.fontSizePt * pointsToBasePx) / density.density).coerceIn(6f, 84f).sp
    val lineHeightSp = ((lineHeightPt * pointsToBasePx) / density.density).coerceIn(scaledSp.value * 1.05f, 110f).sp
    val textAlign = when (style.alignment) {
        TextAlignmentOption.LEFT -> TextAlign.Start
        TextAlignmentOption.CENTER -> TextAlign.Center
        TextAlignmentOption.RIGHT -> TextAlign.End
    }
    val geometricTransform = if (abs(style.horizontalScalingPercent - 100f) > 1.5f) {
        TextGeometricTransform(scaleX = (style.horizontalScalingPercent / 100f).coerceIn(0.6f, 1.5f))
    } else {
        TextGeometricTransform.None
    }

    val composeTextStyle = TextStyle(
        fontFamily = resolvedFont.fontFamily,
        fontSize = scaledSp,
        lineHeight = lineHeightSp,
        fontWeight = resolvedFont.fontWeight,
        fontStyle = resolvedFont.fontStyle,
        color = Color(style.colorArgb),
        textAlign = textAlign,
        textGeometricTransform = geometricTransform
    )

    if (isInlineEditing) {
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            try {
                focusRequester.requestFocus()
            } catch (_: Throwable) {
            }
        }
        BasicTextField(
            value = text,
            onValueChange = onTextChange,
            textStyle = composeTextStyle,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(focusRequester)
        )
    } else {
        Text(
            text = text,
            style = composeTextStyle,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun InsertedImageOverlay(
    imageEl: AddedImageElement,
    pointsToBasePx: Float,
    isSelected: Boolean,
    accentColor: Color,
    onTap: () -> Unit,
    onBeginDrag: () -> Unit,
    onUpdateBounds: (PdfVisualRect) -> Unit,
    onDelete: () -> Unit
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = imageEl.imageFilePath) {
        value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(imageEl.imageFilePath)
        }
    }

    EditableOverlayFrame(
        bounds = imageEl.bounds,
        pointsToBasePx = pointsToBasePx,
        isSelected = isSelected,
        accentColor = accentColor,
        onTap = onTap,
        onBeginDrag = onBeginDrag,
        onUpdateBounds = onUpdateBounds,
        onDelete = onDelete
    ) {
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Inserted image",
                contentScale = ContentScale.FillBounds,
                alpha = imageEl.opacity,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFEAE7E0))
            )
        }
    }
}

@Composable
private fun EditableOverlayFrame(
    bounds: PdfVisualRect,
    pointsToBasePx: Float,
    isSelected: Boolean,
    accentColor: Color,
    allowDrag: Boolean = true,
    onTap: () -> Unit,
    onBeginDrag: () -> Unit,
    onUpdateBounds: (PdfVisualRect) -> Unit,
    onDelete: () -> Unit,
    extraActionIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onExtraAction: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val currentBounds by rememberUpdatedState(bounds)
    val leftPx = (bounds.left * pointsToBasePx).roundToInt()
    val topPx = (bounds.top * pointsToBasePx).roundToInt()
    val widthDp = with(density) { (bounds.width * pointsToBasePx).coerceAtLeast(18f).toDp() }
    val heightDp = with(density) { (bounds.height * pointsToBasePx).coerceAtLeast(16f).toDp() }

    Box(
        modifier = Modifier
            .offset { IntOffset(leftPx, topPx) }
            .size(widthDp, heightDp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .let { m ->
                    if (isSelected) {
                        m.border(1.5.dp, accentColor, RoundedCornerShape(2.dp))
                    } else {
                        m
                    }
                }
                .pointerInput(allowDrag, pointsToBasePx) {
                    detectTapGestures(onTap = { onTap() })
                }
                .let { m ->
                    if (allowDrag) {
                        m.pointerInput(pointsToBasePx) {
                            detectDragGestures(
                                onDragStart = { onBeginDrag() },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val dxPt = dragAmount.x / pointsToBasePx
                                    val dyPt = dragAmount.y / pointsToBasePx
                                    val b = currentBounds
                                    onUpdateBounds(
                                        b.copy(left = b.left + dxPt, top = b.top + dyPt)
                                    )
                                }
                            )
                        }
                    } else {
                        m
                    }
                }
        ) {
            content()
        }

        if (isSelected) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(y = (-24).dp)
            ) {
                if (extraActionIcon != null && onExtraAction != null) {
                    Surface(
                        onClick = onExtraAction,
                        shape = CircleShape,
                        color = accentColor,
                        shadowElevation = 2.dp,
                        modifier = Modifier.size(20.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = extraActionIcon,
                                contentDescription = "Edit text",
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
                Surface(
                    onClick = onDelete,
                    shape = CircleShape,
                    color = Color(0xFFB3261E),
                    shadowElevation = 2.dp,
                    modifier = Modifier.size(20.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Delete element",
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 7.dp, y = 7.dp)
                    .size(16.dp)
                    .shadow(2.dp, CircleShape)
                    .background(Color.White, CircleShape)
                    .border(2.dp, accentColor, CircleShape)
                    .pointerInput(pointsToBasePx) {
                        detectDragGestures(
                            onDragStart = { onBeginDrag() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val dwPt = dragAmount.x / pointsToBasePx
                                val dhPt = dragAmount.y / pointsToBasePx
                                val b = currentBounds
                                onUpdateBounds(
                                    b.copy(
                                        width = (b.width + dwPt).coerceAtLeast(24f),
                                        height = (b.height + dhPt).coerceAtLeast(16f)
                                    )
                                )
                            }
                        )
                    }
            )
        }
    }
}
