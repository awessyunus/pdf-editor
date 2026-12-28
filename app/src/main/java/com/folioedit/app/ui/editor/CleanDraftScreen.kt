package com.folioedit.app.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folioedit.app.model.CleanDraftExportConfig
import com.folioedit.app.model.CleanDraftState
import com.folioedit.app.model.FontFamilyOption
import com.folioedit.app.ui.components.HairlineDivider
import com.folioedit.app.ui.components.MinimalSegmentedRow
import com.folioedit.app.ui.components.SectionLabel
import com.folioedit.app.ui.components.toComposeFontFamily
import com.folioedit.app.ui.theme.LocalFolioWorkspacePalette
import kotlin.math.roundToInt

/**
 * Distraction-free, reflowable prose writing workspace ("Clean Draft") that extracts PDF text
 * for heavy rewriting and exports a freshly typeset, cleanly formatted multi-page PDF.
 */
@Composable
fun CleanDraftScreen(
    draftState: CleanDraftState,
    isFocusMode: Boolean,
    isExpandedWidth: Boolean,
    onTextChange: (String) -> Unit,
    onUpdateConfig: ((CleanDraftExportConfig) -> CleanDraftExportConfig) -> Unit,
    onApplyToWorkspace: () -> Unit,
    onExportCleanPdf: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalFolioWorkspacePalette.current
    var showTypesettingOptions by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        if (!isFocusMode) {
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
                        text = "Clean Draft Studio",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${draftState.wordCount} words · ~${draftState.estimatedPages} ${if (draftState.estimatedPages == 1) "page" else "pages"} · Use # Heading, ## Subheading, --- Page Break",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { showTypesettingOptions = !showTypesettingOptions },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                        if (isExpandedWidth) {
                            Spacer(Modifier.width(6.dp))
                            Text("Typesetting")
                        }
                    }

                    OutlinedButton(
                        onClick = onApplyToWorkspace,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isExpandedWidth) "Rebuild PDF" else "Rebuild")
                    }

                    Button(
                        onClick = onExportCleanPdf,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isExpandedWidth) "Export Clean PDF" else "Export")
                    }
                }
            }
            HairlineDivider()

            if (showTypesettingOptions) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1.2f)) {
                            SectionLabel("Export Title")
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = draftState.config.title,
                                onValueChange = { t -> onUpdateConfig { it.copy(title = t) } },
                                singleLine = true,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            SectionLabel("Typeface")
                            Spacer(Modifier.height(6.dp))
                            MinimalSegmentedRow(
                                options = FontFamilyOption.entries,
                                selected = draftState.config.fontFamily,
                                labelFor = { it.displayName },
                                onSelect = { f -> onUpdateConfig { it.copy(fontFamily = f) } }
                            )
                        }

                        Column(modifier = Modifier.weight(0.9f)) {
                            SectionLabel("Body Size (${draftState.config.bodyFontSizePt.roundToInt()} pt)")
                            Slider(
                                value = draftState.config.bodyFontSizePt,
                                onValueChange = { v -> onUpdateConfig { it.copy(bodyFontSizePt = v) } },
                                valueRange = 9.5f..15f
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = draftState.config.includePageNumbers,
                                onCheckedChange = { checked ->
                                    onUpdateConfig { it.copy(includePageNumbers = checked) }
                                }
                            )
                            Text("Page numbers", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                HairlineDivider()
            }
        }

        // Centered, distraction-free editorial writing column
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, palette.hairlineBorder.copy(alpha = 0.6f)),
                modifier = Modifier
                    .padding(
                        horizontal = if (isExpandedWidth) 36.dp else 16.dp,
                        vertical = if (isFocusMode) 36.dp else 24.dp
                    )
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
            ) {
                BasicTextField(
                    value = draftState.draftText,
                    onValueChange = onTextChange,
                    textStyle = TextStyle(
                        fontFamily = draftState.config.fontFamily.toComposeFontFamily(),
                        fontSize = 17.sp,
                        lineHeight = 28.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (isExpandedWidth) 44.dp else 22.dp, vertical = 34.dp)
                )
            }
        }
    }
}
