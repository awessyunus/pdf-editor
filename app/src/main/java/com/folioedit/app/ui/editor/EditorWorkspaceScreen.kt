package com.folioedit.app.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.folioedit.app.model.WorkspaceMode
import com.folioedit.app.ui.theme.LocalFolioWorkspacePalette
import com.folioedit.app.viewmodel.FolioEditUiState
import com.folioedit.app.viewmodel.FolioEditViewModel
import kotlinx.coroutines.launch

/**
 * Adaptive tablet workspace switching seamlessly between:
 * - Expanded width (Landscape): 3-pane workspace — collapsible 160dp left Page Thumbnails rail,
 *   centered zoomable/pannable PDF canvas, and contextual 280dp right Inspector panel.
 * - Medium / Compact width (Portrait): Full-bleed PDF canvas with compact top action bar,
 *   slide-over ModalNavigationDrawer for page thumbnails, and compact ModalBottomSheet for Inspector.
 * - Focus Mode: Hides all rails, panels, and toolbars for distraction-free reading and writing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorWorkspaceScreen(
    uiState: FolioEditUiState,
    widthSizeClass: WindowWidthSizeClass,
    viewModel: FolioEditViewModel,
    onPickImage: () -> Unit,
    onSaveAsCopy: () -> Unit,
    onExportCleanDraftPdf: () -> Unit,
    onPickMergePdf: () -> Unit
) {
    val doc = uiState.openDocument ?: return
    val isExpanded = widthSizeClass == WindowWidthSizeClass.Expanded
    val palette = LocalFolioWorkspacePalette.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    val mainContent: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (!uiState.isFocusMode) {
                    EditorTopBar(
                        documentTitle = doc.title,
                        hasUnsavedEdits = uiState.hasUnsavedEdits,
                        isExpandedWidth = isExpanded,
                        workspaceMode = uiState.workspaceMode,
                        activeTool = uiState.activeTool,
                        canUndo = uiState.canUndo,
                        canRedo = uiState.canRedo,
                        themeMode = uiState.themeMode,
                        isThumbnailRailVisible = uiState.isThumbnailRailVisible,
                        isInspectorPanelVisible = uiState.isInspectorPanelVisible,
                        onNavigateHome = { viewModel.closeDocumentToHome() },
                        onToggleThumbnails = {
                            if (isExpanded) {
                                viewModel.toggleThumbnailRail()
                            } else {
                                scope.launch {
                                    if (drawerState.isOpen) drawerState.close() else drawerState.open()
                                }
                            }
                        },
                        onToggleInspector = {
                            if (isExpanded) {
                                viewModel.toggleInspectorPanel()
                            } else {
                                viewModel.setPortraitInspectorOpen(!uiState.isPortraitInspectorOpen)
                            }
                        },
                        onUndo = { viewModel.undo() },
                        onRedo = { viewModel.redo() },
                        onSelectTool = { viewModel.setEditorTool(it) },
                        onPickImage = onPickImage,
                        onSetWorkspaceMode = { viewModel.setWorkspaceMode(it) },
                        onToggleFocusMode = { viewModel.toggleFocusMode() },
                        onToggleTheme = { viewModel.cycleThemeMode() },
                        onSave = { viewModel.saveInPlace(onNeedSaveAsDestination = onSaveAsCopy) },
                        onSaveAsCopy = onSaveAsCopy
                    )
                }

                // Active workspace pane body
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (uiState.workspaceMode) {
                        WorkspaceMode.EDITOR -> {
                            Row(modifier = Modifier.fillMaxSize()) {
                                // Landscape collapsible 160dp left Page Thumbnails rail
                                if (isExpanded && !uiState.isFocusMode) {
                                    AnimatedVisibility(
                                        visible = uiState.isThumbnailRailVisible,
                                        enter = expandHorizontally() + fadeIn(),
                                        exit = shrinkHorizontally() + fadeOut()
                                    ) {
                                        Row(modifier = Modifier.fillMaxHeight()) {
                                            PageThumbnailsRail(
                                                pages = doc.pages,
                                                revision = doc.revision,
                                                activePageIndex = uiState.activePageIndex,
                                                snapshot = uiState.currentSnapshot,
                                                renderThumbnail = { idx -> viewModel.renderThumbnailBitmap(idx) },
                                                onSelectPage = { viewModel.selectPage(it) },
                                                modifier = Modifier.width(160.dp)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .width(1.dp)
                                                    .background(palette.hairlineBorder)
                                            )
                                        }
                                    }
                                }

                                // Centered zoomable/pannable PDF canvas
                                PdfCanvasView(
                                    uiState = uiState,
                                    isCompactOrMedium = !isExpanded,
                                    renderPage = { pageIdx, edgePx -> viewModel.renderPageBitmap(pageIdx, edgePx) },
                                    resolveComposeFont = { meta, txt, style ->
                                        viewModel.resolveComposeFont(meta, txt, style)
                                    },
                                    onViewportChange = { z, px, py -> viewModel.updateViewport(z, px, py) },
                                    onResetViewport = { viewModel.resetViewport() },
                                    onZoomBy = { viewModel.zoomBy(it) },
                                    onSelectPage = { viewModel.selectPage(it) },
                                    onSelectExistingTextBlock = { block, inline ->
                                        viewModel.selectExistingTextBlock(block, inline)
                                    },
                                    onUpdateExistingText = { pIdx, id, txt ->
                                        viewModel.updateExistingTextContent(pIdx, id, txt)
                                    },
                                    onUpdateAddedTextBoxText = { pIdx, id, txt ->
                                        viewModel.updateAddedTextBox(pIdx, id) { it.copy(text = txt) }
                                    },
                                    onAddTextBoxAt = { pIdx, x, y -> viewModel.addTextBoxAt(pIdx, x, y) },
                                    onAddShapeAt = { pIdx, x, y -> viewModel.addShapeAt(pIdx, x, y) },
                                    onAddAnnotationAt = { pIdx, x, y, kind -> viewModel.addAnnotationAt(pIdx, x, y, kind) },
                                    onSelectElement = { sel, inline -> viewModel.selectElement(sel, inline) },
                                    onFinishInlineEditing = { viewModel.finishInlineEditing() },
                                    onBeginBoundsDrag = { viewModel.pushUndoCheckpoint() },
                                    onUpdateBoundsLive = { sel, rect -> viewModel.updateSelectedBoundsLive(sel, rect) },
                                    onDeleteSelected = { viewModel.deleteSelectedElement() },
                                    onOpenPortraitInspector = { viewModel.setPortraitInspectorOpen(true) },
                                    modifier = Modifier.weight(1f)
                                )

                                // Landscape contextual 280dp right Inspector panel
                                if (isExpanded && !uiState.isFocusMode) {
                                    val showInspector = uiState.isInspectorPanelVisible || uiState.selectedElement != null
                                    AnimatedVisibility(
                                        visible = showInspector,
                                        enter = expandHorizontally(expandFrom = Alignment.End) + fadeIn(),
                                        exit = shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut()
                                    ) {
                                        Row(modifier = Modifier.fillMaxHeight()) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .width(1.dp)
                                                    .background(palette.hairlineBorder)
                                            )
                                            InspectorPanel(
                                                uiState = uiState,
                                                resolveComposeFont = { meta, txt, style ->
                                                    viewModel.resolveComposeFont(meta, txt, style)
                                                },
                                                onUpdateExistingText = { pIdx, id, txt ->
                                                    viewModel.updateExistingTextContent(pIdx, id, txt)
                                                },
                                                onUpdateExistingTextStyle = { pIdx, id, fn ->
                                                    viewModel.updateExistingTextStyle(pIdx, id, fn)
                                                },
                                                onRevertExistingText = { pIdx, id ->
                                                    viewModel.revertExistingTextEdit(pIdx, id)
                                                },
                                                onUpdateAddedTextBox = { pIdx, id, fn ->
                                                    viewModel.updateAddedTextBox(pIdx, id, fn)
                                                },
                                                onUpdateImage = { pIdx, id, fn ->
                                                    viewModel.updateImageElement(pIdx, id, fn)
                                                },
                                                onUpdateShape = { pIdx, id, fn ->
                                                    viewModel.updateShapeElement(pIdx, id, fn)
                                                },
                                                onUpdateAnnotation = { pIdx, id, fn ->
                                                    viewModel.updateAnnotationElement(pIdx, id, fn)
                                                },
                                                onDeleteSelected = { viewModel.deleteSelectedElement() },
                                                modifier = Modifier.width(280.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        WorkspaceMode.CLEAN_DRAFT -> {
                            CleanDraftScreen(
                                draftState = uiState.cleanDraftState,
                                isFocusMode = uiState.isFocusMode,
                                isExpandedWidth = isExpanded,
                                onTextChange = { viewModel.updateCleanDraftText(it) },
                                onUpdateConfig = { viewModel.updateCleanDraftConfig(it) },
                                onApplyToWorkspace = { viewModel.applyCleanDraftToWorkspace() },
                                onExportCleanPdf = onExportCleanDraftPdf
                            )
                        }

                        WorkspaceMode.PAGE_ORGANIZER -> {
                            PageOrganizerScreen(
                                pages = doc.pages,
                                revision = doc.revision,
                                activePageIndex = uiState.activePageIndex,
                                isExpandedWidth = isExpanded,
                                renderThumbnail = { idx -> viewModel.renderThumbnailBitmap(idx, maxDimensionPx = 420) },
                                onOpenPage = { idx ->
                                    viewModel.selectPage(idx)
                                    viewModel.setWorkspaceMode(WorkspaceMode.EDITOR)
                                },
                                onReorderPage = { from, to -> viewModel.reorderPage(from, to) },
                                onRotatePage = { idx -> viewModel.rotatePage(idx, 90) },
                                onDuplicatePage = { idx -> viewModel.duplicatePage(idx) },
                                onDeletePage = { idx -> viewModel.deletePage(idx) },
                                onInsertBlankPage = { after -> viewModel.insertBlankPage(after) },
                                onMergePdf = onPickMergePdf,
                                onDone = { viewModel.setWorkspaceMode(WorkspaceMode.EDITOR) }
                            )
                        }
                    }
                }
            }

            // Discreet floating exit pill when Focus Mode is active
            if (uiState.isFocusMode) {
                Surface(
                    onClick = { viewModel.toggleFocusMode() },
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    shadowElevation = 4.dp,
                    border = BorderStroke(1.dp, palette.hairlineBorder),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FullscreenExit,
                            contentDescription = "Exit Focus Mode",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Exit Focus",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }

    // Portrait / Medium-width adaptive wrapper: slide-over navigation drawer + bottom sheet inspector
    if (!isExpanded && uiState.workspaceMode == WorkspaceMode.EDITOR) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = !uiState.isFocusMode && uiState.zoom <= 1.05f,
            drawerContent = {
                ModalDrawerSheet(
                    modifier = Modifier.width(220.dp),
                    drawerContainerColor = MaterialTheme.colorScheme.surface
                ) {
                    PageThumbnailsRail(
                        pages = doc.pages,
                        revision = doc.revision,
                        activePageIndex = uiState.activePageIndex,
                        snapshot = uiState.currentSnapshot,
                        renderThumbnail = { idx -> viewModel.renderThumbnailBitmap(idx) },
                        onSelectPage = { idx ->
                            viewModel.selectPage(idx)
                            scope.launch { drawerState.close() }
                        }
                    )
                }
            }
        ) {
            mainContent()
        }

        if (uiState.isPortraitInspectorOpen && !uiState.isFocusMode) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
            ModalBottomSheet(
                onDismissRequest = { viewModel.setPortraitInspectorOpen(false) },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Box(modifier = Modifier.heightIn(min = 240.dp, max = 520.dp)) {
                    InspectorPanel(
                        uiState = uiState,
                        resolveComposeFont = { meta, txt, style ->
                            viewModel.resolveComposeFont(meta, txt, style)
                        },
                        onUpdateExistingText = { pIdx, id, txt ->
                            viewModel.updateExistingTextContent(pIdx, id, txt)
                        },
                        onUpdateExistingTextStyle = { pIdx, id, fn ->
                            viewModel.updateExistingTextStyle(pIdx, id, fn)
                        },
                        onRevertExistingText = { pIdx, id ->
                            viewModel.revertExistingTextEdit(pIdx, id)
                        },
                        onUpdateAddedTextBox = { pIdx, id, fn ->
                            viewModel.updateAddedTextBox(pIdx, id, fn)
                        },
                        onUpdateImage = { pIdx, id, fn ->
                            viewModel.updateImageElement(pIdx, id, fn)
                        },
                        onUpdateShape = { pIdx, id, fn ->
                            viewModel.updateShapeElement(pIdx, id, fn)
                        },
                        onUpdateAnnotation = { pIdx, id, fn ->
                            viewModel.updateAnnotationElement(pIdx, id, fn)
                        },
                        onDeleteSelected = { viewModel.deleteSelectedElement() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    } else {
        mainContent()
    }
}
