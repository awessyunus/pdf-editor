package com.folioedit.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.folioedit.app.ui.editor.EditorWorkspaceScreen
import com.folioedit.app.ui.home.HomeRecentsScreen
import com.folioedit.app.ui.theme.FolioEditTheme
import com.folioedit.app.viewmodel.FolioEditViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: FolioEditViewModel by viewModels()

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingPdfIntent(intent)

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val uiState by viewModel.uiState.collectAsState()

            FolioEditTheme(themeMode = uiState.themeMode) {
                FolioEditAppRoot(
                    widthSizeClass = windowSizeClass.widthSizeClass,
                    viewModel = viewModel
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingPdfIntent(intent)
    }

    private fun handleIncomingPdfIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val dataUri: Uri? = intent.data
            if (dataUri != null) {
                viewModel.openDocumentFromUri(dataUri)
            }
        }
    }
}

@Composable
private fun FolioEditAppRoot(
    widthSizeClass: WindowWidthSizeClass,
    viewModel: FolioEditViewModel
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    // SAF Open Document launcher for opening local PDFs
    val openPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.openDocumentFromUri(uri)
        }
    }

    // SAF Open Document launcher for merging another local PDF in Page Organizer
    val mergePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.mergePdfFromUri(uri)
        }
    }

    // SAF Create Document launcher for Save As Copy
    val saveAsCopyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            viewModel.saveAsCopyToUri(uri)
        }
    }

    // SAF Create Document launcher for Clean Draft PDF export
    val exportCleanDraftLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            viewModel.exportCleanDraftToUri(uri)
        }
    }

    // Android Photo Picker for inserting images onto PDF pages
    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.insertImageFromUri(uri)
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearSnackbar()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            if (uiState.openDocument == null) {
                HomeRecentsScreen(
                    recentDocuments = uiState.recentDocuments,
                    themeMode = uiState.themeMode,
                    isExpandedWidth = widthSizeClass == WindowWidthSizeClass.Expanded,
                    onOpenLocalPdf = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                    onOpenSamplePdf = { viewModel.openSampleDocument() },
                    onOpenRecent = { viewModel.openRecentDocument(it) },
                    onRemoveRecent = { viewModel.removeRecentDocument(it) },
                    onToggleTheme = { viewModel.cycleThemeMode() }
                )
            } else {
                val suggestedCopyName = remember(uiState.openDocument?.title) {
                    val raw = uiState.openDocument?.title?.removeSuffix(".pdf") ?: "Document"
                    "${raw}_edited.pdf"
                }
                val suggestedCleanDraftName = remember(uiState.cleanDraftState.config.title) {
                    val raw = uiState.cleanDraftState.config.title.ifBlank { "Clean_Draft" }
                        .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
                    "${raw}_clean.pdf"
                }

                EditorWorkspaceScreen(
                    uiState = uiState,
                    widthSizeClass = widthSizeClass,
                    viewModel = viewModel,
                    onPickImage = {
                        pickImageLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onSaveAsCopy = { saveAsCopyLauncher.launch(suggestedCopyName) },
                    onExportCleanDraftPdf = { exportCleanDraftLauncher.launch(suggestedCleanDraftName) },
                    onPickMergePdf = { mergePdfLauncher.launch(arrayOf("application/pdf")) }
                )
            }

            // Clean non-jarring progress overlay for heavy PDFBox operations
            if (uiState.isBusy) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.24f)),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 6.dp
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(14.dp))
                            Text(
                                text = uiState.busyMessage ?: "Working…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
