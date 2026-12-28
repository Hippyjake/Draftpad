package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.markdown.ExportFontStyle
import com.example.markdown.ExportFormat
import com.example.markdown.ExportOptions
import com.example.markdown.ExportTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportBottomSheet(
    options: ExportOptions,
    hasHeadings: Boolean,
    hasBacklinks: Boolean,
    onUpdateOptions: ((ExportOptions) -> ExportOptions) -> Unit,
    onSaveFile: () -> Unit,
    onPrintPdf: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Export document",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            // Format selector
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ExportFormat.entries.forEachIndexed { idx, fmt ->
                    SegmentedButton(
                        selected = options.format == fmt,
                        onClick = { onUpdateOptions { it.copy(format = fmt) } },
                        shape = SegmentedButtonDefaults.itemShape(idx, ExportFormat.entries.size),
                        modifier = Modifier.testTag("export_format_${fmt.name.lowercase()}"),
                    ) {
                        Text(fmt.label)
                    }
                }
            }

            if (options.format != ExportFormat.MARKDOWN) {
                // Visual theme presets
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Document style",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ExportTheme.entries.forEach { preset ->
                            FilterChip(
                                selected = options.theme == preset,
                                onClick = { onUpdateOptions { it.copy(theme = preset) } },
                                label = { Text(preset.label) },
                            )
                        }
                    }
                }

                // Typography toggle
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Typography",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportFontStyle.entries.forEach { font ->
                            FilterChip(
                                selected = options.fontStyle == font,
                                onClick = { onUpdateOptions { it.copy(fontStyle = font) } },
                                label = { Text(font.label) },
                            )
                        }
                    }
                }

                // Optional sections
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (hasHeadings) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Include Table of Contents", style = MaterialTheme.typography.bodyLarge)
                            Switch(
                                checked = options.includeToc,
                                onCheckedChange = { checked -> onUpdateOptions { it.copy(includeToc = checked) } },
                            )
                        }
                    }
                    if (hasBacklinks) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Include Connected Backlinks", style = MaterialTheme.typography.bodyLarge)
                            Switch(
                                checked = options.includeBacklinks,
                                onCheckedChange = { checked -> onUpdateOptions { it.copy(includeBacklinks = checked) } },
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "Exports your clean UTF-8 Markdown source file (.md) including GFM tables, checklists, code blocks, tags, and [[wiki links]].",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(4.dp))

            // Primary actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (options.format) {
                    ExportFormat.PDF -> {
                        Button(
                            onClick = {
                                onDismiss()
                                onPrintPdf()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_pdf_button"),
                        ) {
                            Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save / Print PDF")
                        }
                    }
                    ExportFormat.HTML -> {
                        Button(
                            onClick = {
                                onDismiss()
                                onSaveFile()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_save_html_button"),
                        ) {
                            Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save HTML")
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onShare()
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("export_share_button"),
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share")
                        }
                    }
                    ExportFormat.MARKDOWN -> {
                        Button(
                            onClick = {
                                onDismiss()
                                onSaveFile()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_save_md_button"),
                        ) {
                            Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save .md")
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onShare()
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("export_share_button"),
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share")
                        }
                    }
                }
            }
        }
    }
}
