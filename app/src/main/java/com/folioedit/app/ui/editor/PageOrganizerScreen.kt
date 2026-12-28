package com.folioedit.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DragIndicator
import androidx.compose.material.icons.outlined.MergeType
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.folioedit.app.model.PageMetadata
import com.folioedit.app.ui.components.HairlineDivider
import com.folioedit.app.ui.theme.LocalFolioWorkspacePalette

/**
 * Visual grid view of all PDF page thumbnails supporting drag-and-drop reordering,
 * 90-degree rotation, duplicating, deleting, inserting blank pages, and merging another local PDF.
 */
@Composable
fun PageOrganizerScreen(
    pages: List<PageMetadata>,
    revision: Int,
    activePageIndex: Int,
    isExpandedWidth: Boolean,
    renderThumbnail: suspend (Int) -> Bitmap?,
    onOpenPage: (Int) -> Unit,
    onReorderPage: (fromIndex: Int, toIndex: Int) -> Unit,
    onRotatePage: (Int) -> Unit,
    onDuplicatePage: (Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onInsertBlankPage: (afterIndex: Int) -> Unit,
    onMergePdf: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalFolioWorkspacePalette.current
    val gridState = rememberLazyGridState()
    var draggedIndex by remember(revision) { mutableStateOf<Int?>(null) }
    var dragOffset by remember(revision) { mutableStateOf(Offset.Zero) }
    var hoverTargetIndex by remember(revision) { mutableStateOf<Int?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvasSurround)
    ) {
        // Organizer action bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = if (isExpandedWidth) 24.dp else 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Page Organizer (${pages.size} ${if (pages.size == 1) "page" else "pages"})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Long-press & drag a page card to reorder, or use quick actions below each sheet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onInsertBlankPage(pages.lastIndex.coerceAtLeast(0)) },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Icon(Icons.Outlined.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isExpandedWidth) "Insert Blank" else "Blank")
                }

                OutlinedButton(
                    onClick = onMergePdf,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Icon(Icons.Outlined.MergeType, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isExpandedWidth) "Merge PDF…" else "Merge")
                }

                Button(
                    onClick = onDone,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp)
                ) {
                    Text("Done")
                }
            }
        }
        HairlineDivider()

        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = if (isExpandedWidth) 210.dp else 170.dp),
            contentPadding = PaddingValues(if (isExpandedWidth) 28.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(revision, pages.size) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { startOffset ->
                            val hitItem = gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                startOffset.x >= item.offset.x &&
                                    startOffset.x <= item.offset.x + item.size.width &&
                                    startOffset.y >= item.offset.y &&
                                    startOffset.y <= item.offset.y + item.size.height
                            }
                            if (hitItem != null) {
                                draggedIndex = hitItem.index
                                hoverTargetIndex = hitItem.index
                                dragOffset = Offset.Zero
                            }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val currentIdx = draggedIndex ?: return@detectDragGesturesAfterLongPress
                            dragOffset += dragAmount
                            val draggedInfo = gridState.layoutInfo.visibleItemsInfo
                                .firstOrNull { it.index == currentIdx } ?: return@detectDragGesturesAfterLongPress
                            val centerX = draggedInfo.offset.x + draggedInfo.size.width * 0.5f + dragOffset.x
                            val centerY = draggedInfo.offset.y + draggedInfo.size.height * 0.5f + dragOffset.y
                            val target = gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                centerX >= item.offset.x &&
                                    centerX <= item.offset.x + item.size.width &&
                                    centerY >= item.offset.y &&
                                    centerY <= item.offset.y + item.size.height
                            }
                            if (target != null) {
                                hoverTargetIndex = target.index
                            }
                        },
                        onDragEnd = {
                            val from = draggedIndex
                            val to = hoverTargetIndex
                            draggedIndex = null
                            hoverTargetIndex = null
                            dragOffset = Offset.Zero
                            if (from != null && to != null && from != to) {
                                onReorderPage(from, to)
                            }
                        },
                        onDragCancel = {
                            draggedIndex = null
                            hoverTargetIndex = null
                            dragOffset = Offset.Zero
                        }
                    )
                }
        ) {
            itemsIndexed(pages, key = { _, p -> "${revision}_org_${p.index}" }) { index, page ->
                val isDragging = draggedIndex == index
                val isDropTarget = hoverTargetIndex == index && draggedIndex != null && draggedIndex != index
                val isActive = index == activePageIndex
                val aspect = (page.visualWidthPt / page.visualHeightPt.coerceAtLeast(1f))
                    .coerceIn(0.6f, 1.6f)

                val bitmap by produceState<Bitmap?>(
                    initialValue = null,
                    key1 = revision,
                    key2 = page.index
                ) {
                    value = renderThumbnail(page.index)
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = if (isDragging) 12.dp else 2.dp,
                    border = BorderStroke(
                        width = when {
                            isDragging || isDropTarget -> 2.dp
                            isActive -> 1.5.dp
                            else -> 1.dp
                        },
                        color = when {
                            isDragging || isDropTarget -> MaterialTheme.colorScheme.primary
                            isActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                            else -> palette.hairlineBorder
                        }
                    ),
                    modifier = Modifier
                        .zIndex(if (isDragging) 10f else 0f)
                        .graphicsLayer {
                            if (isDragging) {
                                translationX = dragOffset.x
                                translationY = dragOffset.y
                                scaleX = 1.04f
                                scaleY = 1.04f
                                alpha = 0.94f
                            }
                        }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Top page badge + drag handle indicator
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Page ${index + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Icon(
                                imageVector = Icons.Outlined.DragIndicator,
                                contentDescription = "Long-press to drag",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        // Page Thumbnail Sheet (tap to jump into editor on this page)
                        Surface(
                            onClick = { onOpenPage(index) },
                            shape = RoundedCornerShape(6.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, palette.pageBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(aspect)
                        ) {
                            val bmp = bitmap
                            if (bmp != null && !bmp.isRecycled) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Page ${index + 1} preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(5.dp))
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0xFFFAF9F6))
                                )
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        HairlineDivider()
                        Spacer(Modifier.height(4.dp))

                        // Per-page quick actions: Move Left/Right, Rotate 90°, Duplicate, Delete
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onReorderPage(index, index - 1) },
                                enabled = index > 0,
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = "Move page earlier",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = { onReorderPage(index, index + 1) },
                                enabled = index < pages.lastIndex,
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.ArrowForward,
                                    contentDescription = "Move page later",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = { onRotatePage(index) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.RotateRight,
                                    contentDescription = "Rotate 90 degrees",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = { onDuplicatePage(index) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.ContentCopy,
                                    contentDescription = "Duplicate page",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = { onDeletePage(index) },
                                enabled = pages.size > 1,
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete page",
                                    modifier = Modifier.size(16.dp),
                                    tint = if (pages.size > 1) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
