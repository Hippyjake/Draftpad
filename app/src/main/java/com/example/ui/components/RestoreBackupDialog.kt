package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ConflictPolicy
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.viewmodel.RestorePreviewState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RestoreBackupDialog(
    preview: RestorePreviewState,
    onSelectPolicy: (ConflictPolicy) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val archive = preview.archive

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.Archive,
                contentDescription = null,
                tint = colorScheme.primary,
            )
        },
        title = {
            Text(
                text = "Restore Vault Backup",
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = archive.sourceName,
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val metaSummary = buildList {
                            if (archive.notes.isNotEmpty()) {
                                add("${archive.notes.size} ${if (archive.notes.size == 1) "note" else "notes"}")
                                if (archive.collections.isNotEmpty()) {
                                    add("${archive.collections.size} ${if (archive.collections.size == 1) "collection" else "collections"}")
                                }
                            }
                            if (archive.templates.isNotEmpty()) {
                                add("${archive.templates.size} ${if (archive.templates.size == 1) "template" else "templates"}")
                            }
                            if (archive.attachments.isNotEmpty()) {
                                add("${archive.attachments.size} ${if (archive.attachments.size == 1) "photo" else "photos"}")
                            }
                            if (archive.hasManifest) {
                                add("v${archive.schemaVersion} metadata")
                            }
                        }.joinToString(" · ")
                        Text(
                            text = metaSummary.ifEmpty { "Empty archive" },
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (preview.newCount > 0) {
                                StatPill(
                                    text = "${preview.newCount} new ${if (preview.newCount == 1) "note" else "notes"}",
                                    bg = colorScheme.primaryContainer,
                                    fg = colorScheme.onPrimaryContainer,
                                )
                            }
                            if (preview.newTemplatesCount > 0) {
                                StatPill(
                                    text = "${preview.newTemplatesCount} new ${if (preview.newTemplatesCount == 1) "template" else "templates"}",
                                    bg = colorScheme.secondaryContainer,
                                    fg = colorScheme.onSecondaryContainer,
                                )
                            }
                            if (preview.newAttachmentsCount > 0) {
                                StatPill(
                                    text = "${preview.newAttachmentsCount} ${if (preview.newAttachmentsCount == 1) "photo" else "photos"}",
                                    bg = colorScheme.surfaceContainerHighest,
                                    fg = colorScheme.onSurface,
                                )
                            }
                        }
                        if (preview.totalConflictCount > 0 || preview.existingAttachmentsCount > 0) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (preview.conflictCount > 0) {
                                    StatPill(
                                        text = "${preview.conflictCount} existing ${if (preview.conflictCount == 1) "note" else "notes"}",
                                        bg = colorScheme.tertiaryContainer,
                                        fg = colorScheme.onTertiaryContainer,
                                    )
                                }
                                if (preview.conflictTemplatesCount > 0) {
                                    StatPill(
                                        text = "${preview.conflictTemplatesCount} existing ${if (preview.conflictTemplatesCount == 1) "template" else "templates"}",
                                        bg = colorScheme.tertiaryContainer,
                                        fg = colorScheme.onTertiaryContainer,
                                    )
                                }
                                if (preview.existingAttachmentsCount > 0) {
                                    StatPill(
                                        text = "${preview.existingAttachmentsCount} existing ${if (preview.existingAttachmentsCount == 1) "photo" else "photos"}",
                                        bg = colorScheme.surfaceContainerHigh,
                                        fg = colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                if (archive.skippedNonMarkdown > 0 || archive.rejectedUnsafeEntries > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = colorScheme.tertiary,
                            modifier = Modifier.size(16.dp),
                        )
                        val skippedTotal = archive.skippedNonMarkdown + archive.rejectedUnsafeEntries
                        Text(
                            text = "$skippedTotal unsupported or unsafe ${if (skippedTotal == 1) "entry" else "entries"} ignored.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (preview.totalConflictCount > 0) {
                    Text(
                        text = "How should matching notes or templates be handled?",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.onSurface,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ConflictPolicy.entries.forEach { policy ->
                            val selected = preview.selectedPolicy == policy
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) colorScheme.secondaryContainer.copy(alpha = 0.55f) else colorScheme.surface,
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.65f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectPolicy(policy) }
                                    .testTag("restore_policy_${policy.name.lowercase()}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = selected,
                                        onClick = { onSelectPolicy(policy) },
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = policy.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = colorScheme.onSurface,
                                        )
                                        Text(
                                            text = policy.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.testTag("restore_confirm_button"),
            ) {
                val actionLabel = when {
                    preview.totalConflictCount == 0 -> "Import ${preview.totalArchiveItems}"
                    preview.selectedPolicy == ConflictPolicy.SKIP && preview.totalNewCount == 0 -> "Done"
                    preview.selectedPolicy == ConflictPolicy.SKIP -> "Import ${preview.totalNewCount} new"
                    else -> "Restore ${preview.totalArchiveItems}"
                }
                Text(actionLabel)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("restore_cancel_button"),
            ) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun StatPill(
    text: String,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
