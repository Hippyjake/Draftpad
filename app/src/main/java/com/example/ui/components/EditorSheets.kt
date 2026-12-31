package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.BacklinkItem
import com.example.data.NoteTemplate
import com.example.data.OutgoingLinkItem
import com.example.data.StarterWikiContent
import com.example.markdown.ExtractedHeading

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplatePickerSheet(
    customTemplates: List<NoteTemplate>,
    builtInTemplates: List<NoteTemplate> = StarterWikiContent.templates,
    onSelectTemplate: (NoteTemplate) -> Unit,
    onDailyNote: () -> Unit,
    onManageTemplates: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    var selectionSubmitted by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Create new note",
                    style = MaterialTheme.typography.headlineMedium,
                )
                TextButton(
                    onClick = {
                        onDismiss()
                        onManageTemplates()
                    },
                    modifier = Modifier.testTag("template_picker_manage_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text("Manage")
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "daily_note_hero") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            if (selectionSubmitted) return@clickable
                            selectionSubmitted = true
                            onDismiss()
                            onDailyNote()
                        }
                        .testTag("template_daily_note"),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.CalendarToday,
                            contentDescription = null,
                            tint = colorScheme.onPrimaryContainer,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Daily Note (Today)",
                                style = MaterialTheme.typography.titleSmall,
                                color = colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = "Open or create today's journal entry",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                        }
                    }
                }
            }

            if (customTemplates.isNotEmpty()) {
                item(key = "picker_custom_header") {
                    Text(
                        text = "My Templates (${customTemplates.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                    )
                }
                items(customTemplates, key = { "picker_custom_${it.id}" }) { tpl ->
                    TemplatePickerCard(
                        template = tpl,
                        highlightCustom = true,
                        onClick = {
                            if (selectionSubmitted) return@TemplatePickerCard
                            selectionSubmitted = true
                            onDismiss()
                            onSelectTemplate(tpl)
                        },
                    )
                }
                item(key = "picker_builtin_header") {
                    Text(
                        text = "Built-In Starters",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                    )
                }
            }

            items(builtInTemplates, key = { "picker_builtin_${it.id}" }) { tpl ->
                TemplatePickerCard(
                    template = tpl,
                    highlightCustom = false,
                    onClick = {
                        if (selectionSubmitted) return@TemplatePickerCard
                        selectionSubmitted = true
                        onDismiss()
                        onSelectTemplate(tpl)
                    },
                )
            }
        }
    }
}

@Composable
private fun TemplatePickerCard(
    template: NoteTemplate,
    highlightCustom: Boolean,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (highlightCustom) colorScheme.primary.copy(alpha = 0.28f)
            else colorScheme.outlineVariant.copy(alpha = 0.5f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("template_${template.id}"),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (highlightCustom) colorScheme.primaryContainer.copy(alpha = 0.7f)
                else colorScheme.surfaceContainerHigh,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = templateIconFor(template),
                        contentDescription = null,
                        tint = if (highlightCustom) colorScheme.onPrimaryContainer
                        else colorScheme.primary,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(template.name, style = MaterialTheme.typography.titleSmall)
                if (template.description.isNotBlank()) {
                    Text(
                        template.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(3.dp))
                TemplatePlaceholderBadges(template = template)
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = template.collection,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutlineAndLinksSheet(
    headings: List<ExtractedHeading>,
    backlinks: List<BacklinkItem>,
    outgoingLinks: List<OutgoingLinkItem>,
    onJumpToLine: (Int) -> Unit,
    onOpenBacklink: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text("Outline & Links", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(6.dp))
            }
            item {
                Text(
                    "Headings (${headings.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (headings.isEmpty()) {
                item {
                    Text(
                        "Add # headings to build an interactive outline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(headings) { h ->
                    val indent = ((h.level - 1) * 14).dp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onDismiss()
                                onJumpToLine(h.lineIndex)
                            }
                            .padding(start = indent, top = 8.dp, bottom = 8.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "H${h.level}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(26.dp),
                        )
                        Text(
                            text = h.text,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }

            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                Text(
                    "Backlinks (${backlinks.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (backlinks.isEmpty()) {
                item {
                    Text(
                        "No other notes link here yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(backlinks) { b ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onDismiss()
                                onOpenBacklink(b.sourceDocId)
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(b.sourceTitle, style = MaterialTheme.typography.titleSmall)
                            if (b.snippet.isNotBlank()) {
                                Text(
                                    b.snippet,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            if (outgoingLinks.isNotEmpty()) {
                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    Text(
                        "Outgoing Links (${outgoingLinks.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(outgoingLinks) { out ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onDismiss()
                                onWikiLinkClick(out.targetTitle)
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            out.targetTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (out.resolvedDocId != null) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.tertiary,
                        )
                        Text(
                            if (out.resolvedDocId != null) "Open" else "Create",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (out.resolvedDocId != null) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FindReplaceBar(
    findQuery: String,
    replaceQuery: String,
    matchCount: Int,
    activeIndex: Int,
    onFindChange: (String) -> Unit,
    onReplaceChange: (String) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onReplace: () -> Unit,
    onReplaceAll: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = findQuery,
                    onValueChange = onFindChange,
                    placeholder = { Text("Find…") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("find_input"),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (matchCount == 0) "0/0" else "${activeIndex + 1}/$matchCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                IconButton(onClick = onPrev) {
                    Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Previous match")
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Next match")
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close find bar")
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = replaceQuery,
                    onValueChange = onReplaceChange,
                    placeholder = { Text("Replace with…") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("replace_input"),
                )
                Spacer(Modifier.width(6.dp))
                TextButton(onClick = onReplace, enabled = matchCount > 0) { Text("One") }
                TextButton(onClick = onReplaceAll, enabled = matchCount > 0) { Text("All") }
            }
        }
    }
}

@Composable
fun RenameNoteDialog(
    currentTitle: String,
    defaultUpdateLinks: Boolean,
    onConfirm: (newTitle: String, updateLinks: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember(currentTitle) { mutableStateOf(currentTitle) }
    var updateLinks by remember(defaultUpdateLinks) { mutableStateOf(defaultUpdateLinks) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename note") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Note title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("rename_title_input"),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { updateLinks = !updateLinks },
                ) {
                    Checkbox(checked = updateLinks, onCheckedChange = { updateLinks = it })
                    Text(
                        "Update matching [[wiki links]] across library",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(title.trim(), updateLinks) },
                enabled = title.trim().isNotEmpty(),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun MoveCollectionDialog(
    currentCollection: String,
    existingCollections: List<String>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var custom by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to collection") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                existingCollections.forEach { col ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onConfirm(col)
                                onDismiss()
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Folder,
                            contentDescription = null,
                            tint = if (col == currentCollection) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            col,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (col == currentCollection) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (col == currentCollection) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = custom,
                    onValueChange = { custom = it },
                    label = { Text("Or create new collection") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(custom.trim())
                    onDismiss()
                },
                enabled = custom.trim().isNotEmpty(),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
fun ImportModeDialog(
    onLinkInPlace: () -> Unit,
    onImportCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Smartphone, contentDescription = null) },
        title = { Text("Open device file") },
        text = {
            Text(
                "Would you like to link this file directly (edits sync back when permissions allow), or import an independent copy into your Draftpad library?",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(onClick = onImportCopy) { Text("Import copy") }
        },
        dismissButton = {
            OutlinedButton(onClick = onLinkInPlace) { Text("Link in place") }
        },
    )
}

@Composable
fun CreateWikiPageDialog(
    title: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create wiki page?") },
        text = {
            Text("\"$title\" does not exist yet. Create this page in your library and open it now?")
        },
        confirmButton = {
            Button(onClick = onConfirm, modifier = Modifier.testTag("confirm_create_wiki_button")) {
                Text("Create & Open")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
