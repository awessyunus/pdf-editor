package com.folioedit.app.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.folioedit.app.data.DocumentStorageManager
import com.folioedit.app.data.RecentDocumentsRepository
import com.folioedit.app.model.AddedImageElement
import com.folioedit.app.model.AddedTextBox
import com.folioedit.app.model.AnnotationElement
import com.folioedit.app.model.AnnotationKind
import com.folioedit.app.model.CleanDraftExportConfig
import com.folioedit.app.model.CleanDraftState
import com.folioedit.app.model.DetectedTextBlock
import com.folioedit.app.model.DocumentEditSnapshot
import com.folioedit.app.model.EditorTool
import com.folioedit.app.model.FontFamilyOption
import com.folioedit.app.model.OpenDocumentInfo
import com.folioedit.app.model.PdfVisualRect
import com.folioedit.app.model.RecentDocument
import com.folioedit.app.model.SelectedElement
import com.folioedit.app.model.ShapeElement
import com.folioedit.app.model.ShapeKind
import com.folioedit.app.model.TextAlignmentOption
import com.folioedit.app.model.TextBlockEdit
import com.folioedit.app.model.TextStyleSpec
import com.folioedit.app.model.ThemeMode
import com.folioedit.app.model.WorkspaceMode
import com.folioedit.app.model.PdfFontMetadata
import com.folioedit.app.pdf.AutoFontResolver
import com.folioedit.app.pdf.PdfContentExporter
import com.folioedit.app.pdf.PdfPageOrganizerEngine
import com.folioedit.app.pdf.PdfPageRenderer
import com.folioedit.app.pdf.PdfTypographyExtractor
import com.folioedit.app.pdf.SamplePdfGenerator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class FolioEditUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val recentDocuments: List<RecentDocument> = emptyList(),
    val openDocument: OpenDocumentInfo? = null,
    val workspaceMode: WorkspaceMode = WorkspaceMode.EDITOR,
    val activePageIndex: Int = 0,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val activeTool: EditorTool = EditorTool.HAND,
    val isFocusMode: Boolean = false,
    val isThumbnailRailVisible: Boolean = true,
    val isInspectorPanelVisible: Boolean = true,
    val isPortraitInspectorOpen: Boolean = false,
    val detectedBlocksByPage: Map<Int, List<DetectedTextBlock>> = emptyMap(),
    val isExtractingTextBlocks: Boolean = false,
    val currentSnapshot: DocumentEditSnapshot = DocumentEditSnapshot(),
    val undoStack: List<DocumentEditSnapshot> = emptyList(),
    val redoStack: List<DocumentEditSnapshot> = emptyList(),
    val selectedElement: SelectedElement? = null,
    val inlineEditingElementId: String? = null,
    val cleanDraftState: CleanDraftState = CleanDraftState(),
    val isBusy: Boolean = false,
    val busyMessage: String? = null,
    val snackbarMessage: String? = null
) {
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val hasUnsavedEdits: Boolean get() = currentSnapshot.hasAnyEdits || cleanDraftState.isDirty
    val activePageMetadata get() = openDocument?.pages?.getOrNull(activePageIndex)
}

/**
 * Single source of truth surviving tablet configuration changes (landscape <-> portrait rotation),
 * holding the open PDF, current page, zoom/pan viewport, detected text blocks with full typography
 * metadata, undo/redo history, Clean Draft state, and Page Organizer operations.
 */
class FolioEditViewModel(application: Application) : AndroidViewModel(application) {

    private val recentsRepo = RecentDocumentsRepository(application)
    private val storageManager = DocumentStorageManager(application)
    private val pageRenderer = PdfPageRenderer()
    private val autoFontResolver = AutoFontResolver(application)
    private val typographyExtractor = PdfTypographyExtractor(
        extractedFontsCacheDir = File(application.cacheDir, "extracted_pdf_fonts")
    )
    private val contentExporter = PdfContentExporter(autoFontResolver)
    private val organizerEngine = PdfPageOrganizerEngine()
    private val sampleGenerator = SamplePdfGenerator()

    fun resolveComposeFont(
        metadata: PdfFontMetadata?,
        text: String,
        style: TextStyleSpec
    ): AutoFontResolver.ResolvedComposeFont {
        return autoFontResolver.resolveForCompose(metadata, text, style)
    }

    private val _uiState = MutableStateFlow(
        FolioEditUiState(
            themeMode = recentsRepo.loadThemeMode(),
            recentDocuments = recentsRepo.loadRecentDocuments()
        )
    )
    val uiState: StateFlow<FolioEditUiState> = _uiState.asStateFlow()

    init {
        ensureSampleDocumentReady()
    }

    private fun ensureSampleDocumentReady() {
        viewModelScope.launch {
            try {
                val sampleFile = sampleGenerator.ensureSamplePdfExists(storageManager.getSamplePdfFile())
                val recents = recentsRepo.loadRecentDocuments()
                if (recents.none { it.isSample }) {
                    val sampleRecent = RecentDocument(
                        id = SAMPLE_DOC_ID,
                        title = "FolioEdit Sample Brief.pdf",
                        uriString = null,
                        localFilePath = sampleFile.absolutePath,
                        lastModifiedMillis = sampleFile.lastModified(),
                        pageCount = 3,
                        isSample = true
                    )
                    val updated = recentsRepo.upsertRecentDocument(sampleRecent)
                    _uiState.update { it.copy(recentDocuments = updated) }
                }
            } catch (t: Throwable) {
                showMessage("Could not prepare sample PDF: ${t.localizedMessage ?: "Unknown error"}")
            }
        }
    }

    fun cycleThemeMode() {
        val next = _uiState.value.themeMode.next()
        recentsRepo.saveThemeMode(next)
        _uiState.update { it.copy(themeMode = next) }
    }

    fun setThemeMode(mode: ThemeMode) {
        recentsRepo.saveThemeMode(mode)
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    // -------------------------------------------------------------------------
    // Document Opening, Closing & Recents
    // -------------------------------------------------------------------------

    fun openSampleDocument() {
        viewModelScope.launch {
            setBusy("Preparing sample PDF...")
            try {
                val sampleFile = sampleGenerator.ensureSamplePdfExists(storageManager.getSamplePdfFile())
                val workingFile = storageManager.copyLocalFileToWorkingFile(sampleFile, SAMPLE_DOC_ID)
                openWorkingDocument(
                    docId = SAMPLE_DOC_ID,
                    title = "FolioEdit Sample Brief.pdf",
                    sourceUriString = null,
                    workingFile = workingFile,
                    isSample = true
                )
            } catch (t: Throwable) {
                showMessage("Failed to open sample: ${t.localizedMessage ?: "Error"}")
            } finally {
                clearBusy()
            }
        }
    }

    fun openDocumentFromUri(uri: Uri) {
        viewModelScope.launch {
            setBusy("Opening PDF...")
            try {
                storageManager.takePersistableUriPermission(uri)
                val title = storageManager.resolveDisplayName(uri)
                val docId = "doc_${uri.toString().hashCode().toUInt().toString(16)}"
                val workingFile = storageManager.copyUriToWorkingFile(uri, docId)
                openWorkingDocument(
                    docId = docId,
                    title = title,
                    sourceUriString = uri.toString(),
                    workingFile = workingFile,
                    isSample = false
                )
            } catch (t: Throwable) {
                showMessage("Could not open PDF: ${t.localizedMessage ?: "Access denied or invalid file"}")
            } finally {
                clearBusy()
            }
        }
    }

    fun openRecentDocument(recent: RecentDocument) {
        if (recent.isSample) {
            openSampleDocument()
            return
        }
        val uriStr = recent.uriString
        if (!uriStr.isNullOrBlank()) {
            openDocumentFromUri(Uri.parse(uriStr))
            return
        }
        val localPath = recent.localFilePath
        if (!localPath.isNullOrBlank() && File(localPath).exists()) {
            viewModelScope.launch {
                setBusy("Opening PDF...")
                try {
                    val workingFile = storageManager.copyLocalFileToWorkingFile(File(localPath), recent.id)
                    openWorkingDocument(
                        docId = recent.id,
                        title = recent.title,
                        sourceUriString = null,
                        workingFile = workingFile,
                        isSample = false
                    )
                } catch (t: Throwable) {
                    showMessage("Could not open local PDF: ${t.localizedMessage}")
                } finally {
                    clearBusy()
                }
            }
        } else {
            showMessage("File is no longer accessible. Please re-open it from storage.")
        }
    }

    fun removeRecentDocument(id: String) {
        val updated = recentsRepo.removeRecentDocument(id)
        _uiState.update { it.copy(recentDocuments = updated) }
    }

    fun closeDocumentToHome() {
        viewModelScope.launch {
            pageRenderer.close()
            _uiState.update {
                it.copy(
                    openDocument = null,
                    workspaceMode = WorkspaceMode.EDITOR,
                    activePageIndex = 0,
                    zoom = 1f,
                    panX = 0f,
                    panY = 0f,
                    activeTool = EditorTool.HAND,
                    isFocusMode = false,
                    detectedBlocksByPage = emptyMap(),
                    currentSnapshot = DocumentEditSnapshot(),
                    undoStack = emptyList(),
                    redoStack = emptyList(),
                    selectedElement = null,
                    inlineEditingElementId = null,
                    cleanDraftState = CleanDraftState(),
                    isPortraitInspectorOpen = false
                )
            }
        }
    }

    private suspend fun openWorkingDocument(
        docId: String,
        title: String,
        sourceUriString: String?,
        workingFile: File,
        isSample: Boolean
    ) {
        val pages = pageRenderer.openDocument(workingFile.absolutePath, revision = 0)
        val openInfo = OpenDocumentInfo(
            id = docId,
            title = title,
            sourceUriString = sourceUriString,
            workingFilePath = workingFile.absolutePath,
            isSample = isSample,
            pages = pages,
            revision = 0
        )

        val recent = RecentDocument(
            id = docId,
            title = title,
            uriString = sourceUriString,
            localFilePath = if (isSample) storageManager.getSamplePdfFile().absolutePath else workingFile.absolutePath,
            lastModifiedMillis = System.currentTimeMillis(),
            pageCount = pages.size,
            isSample = isSample
        )
        val updatedRecents = recentsRepo.upsertRecentDocument(recent)

        _uiState.update {
            it.copy(
                recentDocuments = updatedRecents,
                openDocument = openInfo,
                workspaceMode = WorkspaceMode.EDITOR,
                activePageIndex = 0,
                zoom = 1f,
                panX = 0f,
                panY = 0f,
                activeTool = EditorTool.HAND,
                isFocusMode = false,
                detectedBlocksByPage = emptyMap(),
                currentSnapshot = DocumentEditSnapshot(),
                undoStack = emptyList(),
                redoStack = emptyList(),
                selectedElement = null,
                inlineEditingElementId = null,
                cleanDraftState = CleanDraftState(
                    documentTitle = title.removeSuffix(".pdf"),
                    config = CleanDraftExportConfig(title = title.removeSuffix(".pdf"))
                )
            )
        }
    }

    // -------------------------------------------------------------------------
    // High-DPI Page & Thumbnail Rendering
    // -------------------------------------------------------------------------

    suspend fun renderPageBitmap(pageIndex: Int, targetLongEdgePx: Int = 2048): Bitmap? {
        return pageRenderer.renderPage(pageIndex, targetLongEdgePx)
    }

    suspend fun renderThumbnailBitmap(pageIndex: Int, maxDimensionPx: Int = 340): Bitmap? {
        return pageRenderer.renderThumbnail(pageIndex, maxDimensionPx)
    }

    // -------------------------------------------------------------------------
    // Navigation, Viewport, Modes & Layout Toggles
    // -------------------------------------------------------------------------

    fun selectPage(index: Int) {
        val doc = _uiState.value.openDocument ?: return
        val clamped = index.coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0))
        _uiState.update {
            it.copy(
                activePageIndex = clamped,
                selectedElement = null,
                inlineEditingElementId = null,
                panX = 0f,
                panY = 0f
            )
        }
        if (_uiState.value.activeTool == EditorTool.EDIT_TEXT) {
            ensureTextBlocksExtracted(clamped)
        }
    }

    fun updateViewport(zoom: Float, panX: Float, panY: Float) {
        _uiState.update {
            it.copy(
                zoom = zoom.coerceIn(0.6f, 4.5f),
                panX = panX,
                panY = panY
            )
        }
    }

    fun resetViewport() {
        _uiState.update { it.copy(zoom = 1f, panX = 0f, panY = 0f) }
    }

    fun zoomBy(factor: Float) {
        _uiState.update {
            val nextZoom = (it.zoom * factor).coerceIn(0.6f, 4.5f)
            it.copy(
                zoom = nextZoom,
                panX = if (nextZoom <= 1.01f) 0f else it.panX,
                panY = if (nextZoom <= 1.01f) 0f else it.panY
            )
        }
    }

    fun toggleFocusMode() {
        _uiState.update { it.copy(isFocusMode = !it.isFocusMode) }
    }

    fun toggleThumbnailRail() {
        _uiState.update { it.copy(isThumbnailRailVisible = !it.isThumbnailRailVisible) }
    }

    fun toggleInspectorPanel() {
        _uiState.update { it.copy(isInspectorPanelVisible = !it.isInspectorPanelVisible) }
    }

    fun setPortraitInspectorOpen(open: Boolean) {
        _uiState.update { it.copy(isPortraitInspectorOpen = open) }
    }

    fun setEditorTool(tool: EditorTool) {
        _uiState.update {
            it.copy(
                activeTool = tool,
                inlineEditingElementId = null
            )
        }
        if (tool == EditorTool.EDIT_TEXT) {
            ensureTextBlocksExtracted(_uiState.value.activePageIndex)
        }
    }

    fun setWorkspaceMode(mode: WorkspaceMode) {
        if (mode == WorkspaceMode.CLEAN_DRAFT) {
            enterCleanDraftMode()
        } else {
            _uiState.update {
                it.copy(
                    workspaceMode = mode,
                    inlineEditingElementId = null
                )
            }
        }
    }

    private fun enterCleanDraftMode() {
        val doc = _uiState.value.openDocument ?: return
        viewModelScope.launch {
            setBusy("Extracting document prose for Clean Draft...")
            try {
                val baseText = typographyExtractor.extractCleanDraftText(doc.workingFilePath)
                val existingDraft = _uiState.value.cleanDraftState
                val nextText = if (existingDraft.isDirty && existingDraft.draftText.isNotBlank()) {
                    existingDraft.draftText
                } else {
                    baseText.ifBlank { "# ${doc.title.removeSuffix(".pdf")}\n\nStart writing your revised draft here." }
                }
                _uiState.update {
                    it.copy(
                        workspaceMode = WorkspaceMode.CLEAN_DRAFT,
                        cleanDraftState = existingDraft.copy(
                            documentTitle = doc.title.removeSuffix(".pdf"),
                            draftText = nextText,
                            config = existingDraft.config.copy(
                                title = existingDraft.config.title.ifBlank { doc.title.removeSuffix(".pdf") }
                            )
                        )
                    )
                }
            } catch (t: Throwable) {
                showMessage("Failed to extract draft text: ${t.localizedMessage}")
            } finally {
                clearBusy()
            }
        }
    }

    // -------------------------------------------------------------------------
    // Undo / Redo History Stack
    // -------------------------------------------------------------------------

    private fun commitSnapshot(transform: (DocumentEditSnapshot) -> DocumentEditSnapshot) {
        _uiState.update { state ->
            val next = transform(state.currentSnapshot)
            if (next == state.currentSnapshot) {
                state
            } else {
                val nextUndo = (state.undoStack + state.currentSnapshot).takeLast(MAX_UNDO_DEPTH)
                state.copy(
                    currentSnapshot = next,
                    undoStack = nextUndo,
                    redoStack = emptyList()
                )
            }
        }
    }

    fun undo() {
        _uiState.update { state ->
            val previous = state.undoStack.lastOrNull() ?: return@update state
            state.copy(
                currentSnapshot = previous,
                undoStack = state.undoStack.dropLast(1),
                redoStack = state.redoStack + state.currentSnapshot,
                inlineEditingElementId = null
            )
        }
    }

    fun redo() {
        _uiState.update { state ->
            val next = state.redoStack.lastOrNull() ?: return@update state
            state.copy(
                currentSnapshot = next,
                undoStack = state.undoStack + state.currentSnapshot,
                redoStack = state.redoStack.dropLast(1),
                inlineEditingElementId = null
            )
        }
    }

    // -------------------------------------------------------------------------
    // Edit Existing Text Mode (Acrobat-style inline PDF text editing)
    // -------------------------------------------------------------------------

    fun ensureTextBlocksExtracted(pageIndex: Int) {
        val doc = _uiState.value.openDocument ?: return
        if (_uiState.value.detectedBlocksByPage.containsKey(pageIndex)) return

        viewModelScope.launch {
            _uiState.update { it.copy(isExtractingTextBlocks = true) }
            try {
                val blocks = typographyExtractor.extractBlocksForPage(doc.workingFilePath, pageIndex)
                _uiState.update { state ->
                    state.copy(
                        detectedBlocksByPage = state.detectedBlocksByPage + (pageIndex to blocks),
                        isExtractingTextBlocks = false
                    )
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(isExtractingTextBlocks = false) }
                showMessage("Text detection failed: ${t.localizedMessage}")
            }
        }
    }

    fun selectExistingTextBlock(block: DetectedTextBlock, openInlineEditor: Boolean = true) {
        val pageIndex = block.pageIndex
        val existingEdit = _uiState.value.currentSnapshot.editsForPage(pageIndex).textEdits[block.id]

        if (existingEdit == null) {
            // Sample local background color around tight glyph ascent/descent bounds and auto-match typography
            val pageMeta = _uiState.value.openDocument?.pages?.getOrNull(pageIndex)
            viewModelScope.launch {
                val sampledColor = if (pageMeta != null) {
                    pageRenderer.sampleLocalBackgroundColor(
                        pageIndex = pageIndex,
                        bounds = block.tightGlyphBounds,
                        pageWidthPt = pageMeta.visualWidthPt,
                        pageHeightPt = pageMeta.visualHeightPt
                    )
                } else {
                    0xFFFFFFFF.toInt()
                }
                val newEdit = TextBlockEdit(
                    blockId = block.id,
                    originalBounds = block.bounds,
                    tightMaskBounds = block.tightGlyphBounds,
                    editedBounds = block.bounds,
                    originalText = block.originalText,
                    editedText = block.originalText,
                    style = block.inferredStyle.copy(matchOriginalFont = true),
                    originalTypography = block.typography,
                    sampledBackgroundArgb = sampledColor
                )
                commitSnapshot { snap ->
                    snap.updatePage(pageIndex) { page ->
                        page.copy(textEdits = page.textEdits + (block.id to newEdit))
                    }
                }
                _uiState.update {
                    it.copy(
                        selectedElement = SelectedElement.ExistingText(pageIndex, block.id),
                        inlineEditingElementId = if (openInlineEditor) block.id else null
                    )
                }
            }
        } else {
            _uiState.update {
                it.copy(
                    selectedElement = SelectedElement.ExistingText(pageIndex, block.id),
                    inlineEditingElementId = if (openInlineEditor) block.id else null
                )
            }
        }
    }

    fun updateExistingTextContent(pageIndex: Int, blockId: String, newText: String) {
        commitSnapshot { snap ->
            snap.updatePage(pageIndex) { page ->
                val current = page.textEdits[blockId] ?: return@updatePage page
                if (current.editedText == newText) return@updatePage page
                page.copy(textEdits = page.textEdits + (blockId to current.copy(editedText = newText)))
            }
        }
    }

    fun updateExistingTextStyle(pageIndex: Int, blockId: String, transform: (TextStyleSpec) -> TextStyleSpec) {
        commitSnapshot { snap ->
            snap.updatePage(pageIndex) { page ->
                val current = page.textEdits[blockId] ?: return@updatePage page
                page.copy(textEdits = page.textEdits + (blockId to current.copy(style = transform(current.style))))
            }
        }
    }

    fun revertExistingTextEdit(pageIndex: Int, blockId: String) {
        commitSnapshot { snap ->
            snap.updatePage(pageIndex) { page ->
                page.copy(textEdits = page.textEdits - blockId)
            }
        }
        _uiState.update {
            it.copy(
                selectedElement = null,
                inlineEditingElementId = null
            )
        }
    }

    // -------------------------------------------------------------------------
    // Insert & Manipulate Elements (Text Boxes, Images, Shapes, Highlights/Underlines)
    // -------------------------------------------------------------------------

    fun addTextBoxAt(pageIndex: Int, centerXPt: Float, centerYPt: Float) {
        val pageMeta = _uiState.value.openDocument?.pages?.getOrNull(pageIndex) ?: return
        val boxW = 210f
        val boxH = 52f
        val rect = PdfVisualRect(
            left = centerXPt - boxW * 0.5f,
            top = centerYPt - boxH * 0.5f,
            width = boxW,
            height = boxH
        ).clampedTo(pageMeta.visualWidthPt, pageMeta.visualHeightPt)

        val newBox = AddedTextBox(
            pageIndex = pageIndex,
            bounds = rect,
            text = "Tap to edit text",
            style = TextStyleSpec(
                fontFamily = FontFamilyOption.SANS,
                fontSizePt = 13f,
                alignment = TextAlignmentOption.LEFT
            )
        )
        commitSnapshot { snap ->
            snap.updatePage(pageIndex) { page ->
                page.copy(addedTextBoxes = page.addedTextBoxes + newBox)
            }
        }
        _uiState.update {
            it.copy(
                selectedElement = SelectedElement.NewTextBox(pageIndex, newBox.id),
                inlineEditingElementId = newBox.id,
                activeTool = EditorTool.HAND
            )
        }
    }

    fun insertImageFromUri(uri: Uri) {
        val state = _uiState.value
        val pageIndex = state.activePageIndex
        val pageMeta = state.openDocument?.pages?.getOrNull(pageIndex) ?: return

        viewModelScope.launch {
            setBusy("Inserting image...")
            try {
                val (file, aspectRatio) = storageManager.importGalleryImage(uri)
                val targetW = (pageMeta.visualWidthPt * 0.38f).coerceIn(100f, 260f)
                val targetH = (targetW / aspectRatio.coerceIn(0.25f, 4f)).coerceIn(60f, pageMeta.visualHeightPt * 0.45f)
                val rect = PdfVisualRect(
                    left = (pageMeta.visualWidthPt - targetW) * 0.5f,
                    top = (pageMeta.visualHeightPt - targetH) * 0.4f,
                    width = targetW,
                    height = targetH
                ).clampedTo(pageMeta.visualWidthPt, pageMeta.visualHeightPt)

                val imageEl = AddedImageElement(
                    pageIndex = pageIndex,
                    bounds = rect,
                    imageFilePath = file.absolutePath
                )
                commitSnapshot { snap ->
                    snap.updatePage(pageIndex) { page ->
                        page.copy(addedImages = page.addedImages + imageEl)
                    }
                }
                _uiState.update {
                    it.copy(
                        selectedElement = SelectedElement.Image(pageIndex, imageEl.id),
                        activeTool = EditorTool.HAND
                    )
                }
            } catch (t: Throwable) {
                showMessage("Failed to insert image: ${t.localizedMessage}")
            } finally {
                clearBusy()
            }
        }
    }

    fun addShapeAt(
        pageIndex: Int,
        centerXPt: Float,
        centerYPt: Float,
        kind: ShapeKind = ShapeKind.REDACTION
    ) {
        val pageMeta = _uiState.value.openDocument?.pages?.getOrNull(pageIndex) ?: return
        val w = if (kind == ShapeKind.REDACTION) 170f else 150f
        val h = if (kind == ShapeKind.REDACTION) 26f else 84f
        val rect = PdfVisualRect(
            left = centerXPt - w * 0.5f,
            top = centerYPt - h * 0.5f,
            width = w,
            height = h
        ).clampedTo(pageMeta.visualWidthPt, pageMeta.visualHeightPt)

        val shape = ShapeElement(
            pageIndex = pageIndex,
            bounds = rect,
            kind = kind,
            fillArgb = if (kind == ShapeKind.REDACTION) 0xFF141517.toInt() else 0xFFE9E5DB.toInt(),
            strokeArgb = 0xFF263849.toInt()
        )
        commitSnapshot { snap ->
            snap.updatePage(pageIndex) { page ->
                page.copy(shapes = page.shapes + shape)
            }
        }
        _uiState.update {
            it.copy(
                selectedElement = SelectedElement.Shape(pageIndex, shape.id),
                activeTool = EditorTool.HAND
            )
        }
    }

    fun addAnnotationAt(
        pageIndex: Int,
        centerXPt: Float,
        centerYPt: Float,
        kind: AnnotationKind
    ) {
        val pageMeta = _uiState.value.openDocument?.pages?.getOrNull(pageIndex) ?: return
        val w = 180f
        val h = if (kind == AnnotationKind.HIGHLIGHT) 20f else 14f
        val rect = PdfVisualRect(
            left = centerXPt - w * 0.5f,
            top = centerYPt - h * 0.5f,
            width = w,
            height = h
        ).clampedTo(pageMeta.visualWidthPt, pageMeta.visualHeightPt)

        val annotation = AnnotationElement(
            pageIndex = pageIndex,
            bounds = rect,
            kind = kind,
            colorArgb = if (kind == AnnotationKind.HIGHLIGHT) 0xFFF7D96F.toInt() else 0xFFC65D3B.toInt(),
            opacity = if (kind == AnnotationKind.HIGHLIGHT) 0.42f else 0.92f
        )
        commitSnapshot { snap ->
            snap.updatePage(pageIndex) { page ->
                page.copy(annotations = page.annotations + annotation)
            }
        }
        _uiState.update {
            it.copy(
                selectedElement = SelectedElement.Annotation(pageIndex, annotation.id),
                activeTool = EditorTool.HAND
            )
        }
    }

    fun selectElement(selection: SelectedElement?, openInlineEditor: Boolean = false) {
        _uiState.update {
            it.copy(
                selectedElement = selection,
                inlineEditingElementId = if (openInlineEditor && selection != null) selection.id else null
            )
        }
    }

    fun finishInlineEditing() {
        _uiState.update { it.copy(inlineEditingElementId = null) }
    }

    fun updateAddedTextBox(pageIndex: Int, id: String, transform: (AddedTextBox) -> AddedTextBox) {
        commitSnapshot { snap ->
            snap.updatePage(pageIndex) { page ->
                page.copy(
                    addedTextBoxes = page.addedTextBoxes.map { if (it.id == id) transform(it) else it }
                )
            }
        }
    }

    fun updateImageElement(pageIndex: Int, id: String, transform: (AddedImageElement) -> AddedImageElement) {
        commitSnapshot { snap ->
            snap.updatePage(pageIndex) { page ->
                page.copy(
                    addedImages = page.addedImages.map { if (it.id == id) transform(it) else it }
                )
            }
        }
    }

    fun updateShapeElement(pageIndex: Int, id: String, transform: (ShapeElement) -> ShapeElement) {
        commitSnapshot { snap ->
            snap.updatePage(pageIndex) { page ->
                page.copy(
                    shapes = page.shapes.map { if (it.id == id) transform(it) else it }
                )
            }
        }
    }

    fun updateAnnotationElement(
        pageIndex: Int,
        id: String,
        transform: (AnnotationElement) -> AnnotationElement
    ) {
        commitSnapshot { snap ->
            snap.updatePage(pageIndex) { page ->
                page.copy(
                    annotations = page.annotations.map { if (it.id == id) transform(it) else it }
                )
            }
        }
    }

    /**
     * Live drag/resize update without flooding the undo stack on every drag frame;
     * call [pushUndoCheckpoint] when a drag gesture begins.
     */
    fun pushUndoCheckpoint() {
        _uiState.update { state ->
            val nextUndo = (state.undoStack + state.currentSnapshot).takeLast(MAX_UNDO_DEPTH)
            state.copy(undoStack = nextUndo, redoStack = emptyList())
        }
    }

    fun updateSelectedBoundsLive(selection: SelectedElement, newBounds: PdfVisualRect) {
        val pageMeta = _uiState.value.openDocument?.pages?.getOrNull(selection.pageIndex) ?: return
        val clamped = newBounds.clampedTo(pageMeta.visualWidthPt, pageMeta.visualHeightPt)
        _uiState.update { state ->
            val updated = state.currentSnapshot.updatePage(selection.pageIndex) { page ->
                when (selection) {
                    is SelectedElement.ExistingText -> {
                        val existing = page.textEdits[selection.id] ?: return@updatePage page
                        page.copy(textEdits = page.textEdits + (selection.id to existing.copy(editedBounds = clamped)))
                    }

                    is SelectedElement.NewTextBox -> page.copy(
                        addedTextBoxes = page.addedTextBoxes.map {
                            if (it.id == selection.id) it.copy(bounds = clamped) else it
                        }
                    )

                    is SelectedElement.Image -> page.copy(
                        addedImages = page.addedImages.map {
                            if (it.id == selection.id) it.copy(bounds = clamped) else it
                        }
                    )

                    is SelectedElement.Shape -> page.copy(
                        shapes = page.shapes.map {
                            if (it.id == selection.id) it.copy(bounds = clamped) else it
                        }
                    )

                    is SelectedElement.Annotation -> page.copy(
                        annotations = page.annotations.map {
                            if (it.id == selection.id) it.copy(bounds = clamped) else it
                        }
                    )
                }
            }
            state.copy(currentSnapshot = updated)
        }
    }

    fun deleteSelectedElement() {
        val sel = _uiState.value.selectedElement ?: return
        commitSnapshot { snap ->
            snap.updatePage(sel.pageIndex) { page ->
                when (sel) {
                    is SelectedElement.ExistingText -> page.copy(textEdits = page.textEdits - sel.id)
                    is SelectedElement.NewTextBox -> page.copy(addedTextBoxes = page.addedTextBoxes.filterNot { it.id == sel.id })
                    is SelectedElement.Image -> page.copy(addedImages = page.addedImages.filterNot { it.id == sel.id })
                    is SelectedElement.Shape -> page.copy(shapes = page.shapes.filterNot { it.id == sel.id })
                    is SelectedElement.Annotation -> page.copy(annotations = page.annotations.filterNot { it.id == sel.id })
                }
            }
        }
        _uiState.update {
            it.copy(
                selectedElement = null,
                inlineEditingElementId = null,
                isPortraitInspectorOpen = false
            )
        }
    }

    // -------------------------------------------------------------------------
    // Clean Draft Writing Workspace
    // -------------------------------------------------------------------------

    fun updateCleanDraftText(text: String) {
        _uiState.update { state ->
            state.copy(
                cleanDraftState = state.cleanDraftState.copy(
                    draftText = text,
                    isDirty = true
                )
            )
        }
    }

    fun updateCleanDraftConfig(transform: (CleanDraftExportConfig) -> CleanDraftExportConfig) {
        _uiState.update { state ->
            state.copy(
                cleanDraftState = state.cleanDraftState.copy(
                    config = transform(state.cleanDraftState.config)
                )
            )
        }
    }

    fun exportCleanDraftToUri(destinationUri: Uri) {
        val draft = _uiState.value.cleanDraftState
        viewModelScope.launch {
            setBusy("Typesetting & exporting Clean Draft PDF...")
            try {
                val tempOut = storageManager.createWorkingFile("clean_draft_export")
                contentExporter.exportCleanDraftPdf(
                    draftText = draft.draftText,
                    config = draft.config,
                    destinationPdfFile = tempOut
                )
                storageManager.writeFileToUri(tempOut, destinationUri)
                tempOut.delete()
                _uiState.update {
                    it.copy(cleanDraftState = it.cleanDraftState.copy(isDirty = false))
                }
                showMessage("Clean Draft exported as a freshly typeset PDF.")
            } catch (t: Throwable) {
                showMessage("Clean Draft export failed: ${t.localizedMessage}")
            } finally {
                clearBusy()
            }
        }
    }

    fun applyCleanDraftToWorkspace() {
        val doc = _uiState.value.openDocument ?: return
        val draft = _uiState.value.cleanDraftState
        viewModelScope.launch {
            setBusy("Typesetting Clean Draft into workspace...")
            try {
                val workingFile = File(doc.workingFilePath)
                contentExporter.exportCleanDraftPdf(
                    draftText = draft.draftText,
                    config = draft.config,
                    destinationPdfFile = workingFile
                )
                reloadWorkingFileAfterMutation(keepPageIndex = 0)
                _uiState.update {
                    it.copy(
                        workspaceMode = WorkspaceMode.EDITOR,
                        cleanDraftState = it.cleanDraftState.copy(isDirty = false)
                    )
                }
                showMessage("Workspace updated with freshly typeset PDF.")
            } catch (t: Throwable) {
                showMessage("Failed to typeset Clean Draft: ${t.localizedMessage}")
            } finally {
                clearBusy()
            }
        }
    }

    // -------------------------------------------------------------------------
    // Page Organizer (Reorder, Rotate, Duplicate, Delete, Insert Blank, Merge)
    // -------------------------------------------------------------------------

    fun reorderPage(fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        mutatePdfStructure("Reordering pages...") { workingFile ->
            organizerEngine.reorderPage(workingFile, fromIndex, toIndex)
            toIndex
        }
    }

    fun rotatePage(pageIndex: Int, deltaDegrees: Int = 90) {
        mutatePdfStructure("Rotating page...") { workingFile ->
            organizerEngine.rotatePage(workingFile, pageIndex, deltaDegrees)
            pageIndex
        }
    }

    fun duplicatePage(pageIndex: Int) {
        mutatePdfStructure("Duplicating page...") { workingFile ->
            organizerEngine.duplicatePage(workingFile, pageIndex)
            pageIndex + 1
        }
    }

    fun deletePage(pageIndex: Int) {
        val doc = _uiState.value.openDocument ?: return
        if (doc.pageCount <= 1) {
            showMessage("A PDF must contain at least one page.")
            return
        }
        mutatePdfStructure("Deleting page...") { workingFile ->
            organizerEngine.deletePage(workingFile, pageIndex)
            (pageIndex - 1).coerceAtLeast(0)
        }
    }

    fun insertBlankPage(afterIndex: Int) {
        mutatePdfStructure("Inserting blank page...") { workingFile ->
            organizerEngine.insertBlankPage(workingFile, afterIndex)
            afterIndex + 1
        }
    }

    fun mergePdfFromUri(otherPdfUri: Uri) {
        mutatePdfStructure("Merging pages from selected PDF...") { workingFile ->
            val tempOther = storageManager.copyUriToTempPdf(otherPdfUri)
            try {
                organizerEngine.mergePdfInto(workingFile, tempOther)
            } finally {
                tempOther.delete()
            }
            _uiState.value.activePageIndex
        }
    }

    private fun mutatePdfStructure(
        busyText: String,
        action: suspend (File) -> Int
    ) {
        val doc = _uiState.value.openDocument ?: return
        viewModelScope.launch {
            setBusy(busyText)
            try {
                val workingFile = File(doc.workingFilePath)
                // Flatten pending canvas edits before mutating page order/rotation so nothing is lost
                val snapshot = _uiState.value.currentSnapshot
                if (snapshot.hasAnyEdits) {
                    contentExporter.exportEditedPdf(workingFile, workingFile, snapshot)
                }
                val targetPageIndex = action(workingFile)
                reloadWorkingFileAfterMutation(keepPageIndex = targetPageIndex)
            } catch (t: Throwable) {
                showMessage("Page operation failed: ${t.localizedMessage}")
            } finally {
                clearBusy()
            }
        }
    }

    // -------------------------------------------------------------------------
    // Saving & Exporting (Save in-place or Save As Copy via SAF)
    // -------------------------------------------------------------------------

    fun saveInPlace(onNeedSaveAsDestination: () -> Unit) {
        val doc = _uiState.value.openDocument ?: return
        val sourceUri = doc.sourceUriString
        if (doc.isSample || sourceUri.isNullOrBlank()) {
            // For the bundled sample PDF or local-only docs, prompt "Save As Copy" to keep sample clean
            onNeedSaveAsDestination()
            return
        }
        viewModelScope.launch {
            setBusy("Saving PDF edits...")
            try {
                val workingFile = File(doc.workingFilePath)
                val snapshot = _uiState.value.currentSnapshot
                if (snapshot.hasAnyEdits) {
                    contentExporter.exportEditedPdf(workingFile, workingFile, snapshot)
                }
                storageManager.writeFileToUri(workingFile, Uri.parse(sourceUri))
                reloadWorkingFileAfterMutation(keepPageIndex = _uiState.value.activePageIndex)
                showMessage("Saved changes to ${doc.title}")
            } catch (t: Throwable) {
                showMessage("Direct save unavailable (${t.localizedMessage ?: "read-only"}). Choose Save As Copy.")
                onNeedSaveAsDestination()
            } finally {
                clearBusy()
            }
        }
    }

    fun saveAsCopyToUri(destinationUri: Uri) {
        val doc = _uiState.value.openDocument ?: return
        viewModelScope.launch {
            setBusy("Exporting PDF copy...")
            try {
                storageManager.takePersistableUriPermission(destinationUri)
                val workingFile = File(doc.workingFilePath)
                val snapshot = _uiState.value.currentSnapshot
                val exportTemp = storageManager.createWorkingFile("export_copy")
                try {
                    if (snapshot.hasAnyEdits) {
                        contentExporter.exportEditedPdf(workingFile, exportTemp, snapshot)
                        exportTemp.copyTo(workingFile, overwrite = true)
                    } else {
                        workingFile.copyTo(exportTemp, overwrite = true)
                    }
                    storageManager.writeFileToUri(exportTemp, destinationUri)
                } finally {
                    exportTemp.delete()
                }

                val newTitle = storageManager.resolveDisplayName(destinationUri)
                reloadWorkingFileAfterMutation(
                    keepPageIndex = _uiState.value.activePageIndex,
                    updatedTitle = newTitle,
                    updatedSourceUri = destinationUri.toString(),
                    markNotSample = true
                )
                showMessage("Saved copy as $newTitle")
            } catch (t: Throwable) {
                showMessage("Save As failed: ${t.localizedMessage}")
            } finally {
                clearBusy()
            }
        }
    }

    private suspend fun reloadWorkingFileAfterMutation(
        keepPageIndex: Int,
        updatedTitle: String? = null,
        updatedSourceUri: String? = null,
        markNotSample: Boolean = false
    ) {
        val doc = _uiState.value.openDocument ?: return
        val nextRevision = doc.revision + 1
        val pages = pageRenderer.openDocument(doc.workingFilePath, revision = nextRevision)
        val safePageIndex = keepPageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))

        val nextDoc = doc.copy(
            title = updatedTitle ?: doc.title,
            sourceUriString = updatedSourceUri ?: doc.sourceUriString,
            isSample = if (markNotSample) false else doc.isSample,
            pages = pages,
            revision = nextRevision
        )

        val updatedRecents = recentsRepo.upsertRecentDocument(
            RecentDocument(
                id = if (markNotSample) "doc_${nextDoc.sourceUriString.hashCode().toUInt().toString(16)}" else nextDoc.id,
                title = nextDoc.title,
                uriString = nextDoc.sourceUriString,
                localFilePath = if (nextDoc.isSample) storageManager.getSamplePdfFile().absolutePath else nextDoc.workingFilePath,
                lastModifiedMillis = System.currentTimeMillis(),
                pageCount = pages.size,
                isSample = nextDoc.isSample
            )
        )

        _uiState.update {
            it.copy(
                openDocument = nextDoc,
                recentDocuments = updatedRecents,
                activePageIndex = safePageIndex,
                detectedBlocksByPage = emptyMap(),
                currentSnapshot = DocumentEditSnapshot(),
                undoStack = emptyList(),
                redoStack = emptyList(),
                selectedElement = null,
                inlineEditingElementId = null
            )
        }

        if (_uiState.value.activeTool == EditorTool.EDIT_TEXT) {
            ensureTextBlocksExtracted(safePageIndex)
        }
    }

    private fun setBusy(message: String) {
        _uiState.update { it.copy(isBusy = true, busyMessage = message) }
    }

    private fun clearBusy() {
        _uiState.update { it.copy(isBusy = false, busyMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        viewModelScope.launch {
            pageRenderer.close()
        }
    }

    companion object {
        private const val SAMPLE_DOC_ID = "folioedit_sample_brief"
        private const val MAX_UNDO_DEPTH = 40
    }
}
